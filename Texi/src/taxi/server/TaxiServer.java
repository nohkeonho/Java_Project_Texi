package taxi.server;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import taxi.app.ApiJson;
import taxi.app.AppException;
import taxi.app.AppService;
import taxi.app.Session;
import taxi.model.Member;
import taxi.model.Report;

/**
 * 택시 합승 서버 (3계층 구조의 가운데 = 서버 A 역할).
 *
 * [왜 서버를 두는가]
 *   예전에는 Swing 앱이 MySQL 에 바로 접속했다. 그러면 앱 안에 DB 아이디·비밀번호가 있어야 해서,
 *   앱을 가진 사람이 그 계정으로 DB 에 직접 들어가 앱의 검사(동성 합승, 정지 회원 등)를 모두 건너뛸 수 있었다.
 *   이제는   앱 ──HTTP──▶ 서버 ──JDBC──▶ MySQL   이라서, DB 계정은 서버 PC 에만 있다.
 *   앱은 서버가 열어 둔 기능(로그인, 호출, 수락 ...)만 쓸 수 있고, 서버가 매번 "누가 보냈는지" 확인한다.
 *
 * [주고받는 방식]
 *   - 요청 : POST http://서버주소:8090/api/기능이름   본문 = JSON (예: {"email":"...","password":"..."})
 *   - 응답 : {"ok":true, "data":..., "session":{...}}   또는   {"ok":false, "error":"사용자에게 보여 줄 문구"}
 *   - 로그인하면 서버가 무작위 토큰(긴 비밀 문자열)을 준다. 그다음 요청부터는
 *     "Authorization: Bearer 토큰" 머리글을 붙여야 하고, 서버는 토큰으로 "누구인지" 를 찾는다.
 *     → 요청 본문에 회원 번호를 적어 보내도 무시한다. (서버 A 의 "userId 를 그대로 믿는" 문제를 피함)
 *
 * [사람마다 AppService 하나]
 *   AppService 는 원래 앱 하나 = 사용자 한 명을 위해 만든 클래스라, 안에 Session(로그인한 회원, 진행 중인 호출)이 있다.
 *   서버는 로그인한 사람마다 AppService 를 하나씩 만들어 토큰과 짝지어 둔다. 그래서 매칭·요금 로직은
 *   예전 코드를 그대로 쓰고, 서버는 "누구의 AppService 를 부를지" 만 정한다.
 *
 * [라이브러리] JDK 에 들어 있는 com.sun.net.httpserver 만 쓴다. (Spring 등 추가 설치 없음)
 *
 * [실행] 이 클래스의 main 을 실행 → 콘솔에 "서버 시작" 이 나오면 앱을 켠다.
 *        db.properties, map.properties 는 서버를 실행하는 폴더(Texi)에 있어야 한다.
 */
public class TaxiServer {

    /** 기본 포트. server.properties 의 server.port 로 바꿀 수 있다. */
    public static final int DEFAULT_PORT = 8090;

    /** 이 시간 동안 아무 요청이 없으면 로그인을 끊는다 (앱을 그냥 꺼 버린 사람 정리). */
    private static final long SESSION_IDLE_MILLIS = 2L * 60 * 60 * 1000;   // 2시간

    /** 요청 본문 최대 크기. 아주 큰 요청으로 서버 메모리를 채우는 공격을 막는다. */
    private static final int MAX_BODY_BYTES = 64 * 1024;

    private static final SecureRandom RANDOM = new SecureRandom();   // 토큰은 예측할 수 없어야 하므로 SecureRandom
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** 로그인한 사람 한 명의 서버 쪽 정보 */
    private static final class UserSession {
        final AppService app = AppService.newServerSession();
        volatile long lastSeen = System.currentTimeMillis();   // 여러 스레드가 읽으므로 volatile
    }

    /** 토큰 → 로그인한 사람. 여러 요청이 동시에 들어오므로 스레드 안전한 ConcurrentHashMap */
    private final Map<String, UserSession> sessions = new ConcurrentHashMap<>();

    /** 만료 처리처럼 "누구의 요청도 아닌" 일을 하는 AppService */
    private final AppService systemApp = AppService.newServerSession();

    private final HttpServer http;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public TaxiServer(int port) throws IOException {
        // 0.0.0.0 = 이 PC 의 모든 주소에서 받는다 → 같은 와이파이의 다른 PC 에서도 접속 가능
        http = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        http.createContext("/api/", this::handle);
        // 요청을 동시에 8개까지 처리 (폴링 3초 × 여러 명이 몰려도 줄을 덜 서게)
        http.setExecutor(Executors.newFixedThreadPool(8));
    }

    public void start() {
        http.start();
        // 1분마다: 시간이 지난 대기 호출을 만료 처리하고, 오래 쉰 로그인을 정리한다
        // (예전에는 앱마다 타이머를 돌렸지만, 이제는 서버 한 곳에서 한다)
        scheduler.scheduleWithFixedDelay(this::housekeeping, 0, 60, TimeUnit.SECONDS);
    }

    public void stop() {
        scheduler.shutdownNow();
        http.stop(0);
    }

    /** 실제로 열린 포트 (테스트에서 0 번 포트 = 빈 포트를 자동으로 받았을 때 확인용) */
    public int getPort() {
        return http.getAddress().getPort();
    }

    private void housekeeping() {
        try {
            int expired = systemApp.expireOldRequests();
            if (expired > 0) {
                log("만료", "-", "대기 호출 " + expired + "건 만료 처리");
            }
        } catch (Exception e) {
            log("만료", "-", "실패: " + e.getMessage());
        }
        long now = System.currentTimeMillis();
        sessions.entrySet().removeIf(entry -> {
            if (now - entry.getValue().lastSeen < SESSION_IDLE_MILLIS) {
                return false;
            }
            synchronized (entry.getValue().app) {
                entry.getValue().app.logout();   // 대기 중인 호출도 같이 취소
            }
            return true;
        });
    }

    // =================================================================
    // 요청 한 건 처리
    // =================================================================

    private void handle(HttpExchange ex) throws IOException {
        long started = System.currentTimeMillis();
        String name = ex.getRequestURI().getPath().substring("/api/".length());
        String who = "-";
        int code;
        String body;
        try {
            if (!"POST".equals(ex.getRequestMethod()) && !"ping".equals(name)) {
                throw new BadRequest(405, "POST 로 요청해 주세요.");
            }
            Map<String, Object> args = ApiJson.parseObject(readBody(ex));

            if (isPublic(name)) {
                body = handlePublic(name, args, ex);
            } else {
                UserSession us = findSession(ex);
                who = String.valueOf(us.app.getSession().getMemberId());
                // 한 사람의 요청은 한 번에 하나씩: 3초 폴링과 버튼 클릭이 동시에 와도 Session 이 꼬이지 않게
                synchronized (us.app) {
                    us.lastSeen = System.currentTimeMillis();
                    String data = handleUser(name, args, us, ex);
                    body = ok(data, us.app.getSession());
                }
            }
            code = 200;
        } catch (AppException e) {
            code = 400;   // 사용자가 고칠 수 있는 문제 (비밀번호 틀림, 이미 호출함 ...)
            body = fail(e.getMessage(), null);
        } catch (BadRequest e) {
            code = e.status;
            body = fail(e.getMessage(), e.status == 401 ? "AUTH" : null);
        } catch (IllegalArgumentException e) {
            code = 400;   // 값이 빠졌거나 종류가 틀린 요청
            body = fail("요청 형식이 올바르지 않습니다: " + e.getMessage(), null);
        } catch (Exception e) {
            code = 500;   // 서버 코드의 문제 → 자세한 내용은 서버 콘솔에만, 사용자에게는 짧게
            e.printStackTrace();
            body = fail("서버에서 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.", null);
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
        // 3초 폴링 요청은 너무 많아서 로그에서 뺀다 (비밀번호 같은 요청 내용은 절대 남기지 않는다)
        if (!"getCurrentMatch".equals(name) && !"ping".equals(name)) {
            log(name, who, code + " (" + (System.currentTimeMillis() - started) + "ms)");
        }
    }

    /** 로그인 없이 쓸 수 있는 기능 */
    private static boolean isPublic(String name) {
        return "ping".equals(name) || "login".equals(name) || "signUp".equals(name);
    }

    private String handlePublic(String name, Map<String, Object> args, HttpExchange ex) throws Exception {
        switch (name) {
            case "ping":
                return ok(new ApiJson.Obj().put("server", "taxi-share").toString(), null);
            case "signUp": {
                AppService temp = AppService.newServerSession();   // 가입은 로그인 상태가 필요 없다
                long id = temp.signUp(req(args, "email"), req(args, "password"), req(args, "passwordConfirm"),
                        req(args, "nickname"), req(args, "gender"), ApiJson.str(args, "rideStyle"),
                        ApiJson.bool(args, "privacyAgreed"), ApiJson.bool(args, "locationAgreed"));
                return ok(String.valueOf(id), null);
            }
            case "login": {
                UserSession us = new UserSession();
                Member m = us.app.login(req(args, "email"), req(args, "password"));   // 실패하면 AppException
                String token = newToken();
                sessions.put(token, us);
                log("login", String.valueOf(m.getMemberId()), "로그인 (접속 중 " + sessions.size() + "명)");
                String data = new ApiJson.Obj()
                        .put("token", token)
                        .putRaw("member", ApiJson.toJson(m))
                        .toString();
                return ok(data, us.app.getSession());
            }
            default:
                throw new BadRequest(404, "없는 기능입니다: " + name);
        }
    }

    /** 로그인한 사람의 기능. us.app 은 그 사람 전용 AppService 다. */
    private String handleUser(String name, Map<String, Object> args, UserSession us, HttpExchange ex)
            throws Exception {
        AppService app = us.app;
        switch (name) {
            case "logout": {
                app.logout();
                sessions.remove(bearerToken(ex));
                return "null";
            }
            case "getLoginNotice":
                return json(app.getLoginNotice());
            case "requestRide":
                return String.valueOf(app.requestRide(req(args, "origin"), req(args, "destination"),
                        ApiJson.integer(args, "passengers")));
            case "cancelRequest":
                app.cancelRequest();
                return "null";
            case "findMatch":
                return ApiJson.toJson(app.findMatch());
            case "getCurrentMatch":
                return ApiJson.toJson(app.getCurrentMatch());
            case "acceptMatch":
                return ApiJson.toJson(app.acceptMatch());
            case "rejectMatch":
                app.rejectMatch();
                return "null";
            case "completeRide":
                return ApiJson.toJson(app.completeRide());
            case "getRideReceipt":
                return ApiJson.toJson(app.getRideReceipt());
            case "rate":
                return String.valueOf(app.rate(ApiJson.lng(args, "partnerId"), ApiJson.integerOrNull(args, "score")));
            case "report":
                return String.valueOf(app.report(ApiJson.lng(args, "partnerId"),
                        Report.Reason.valueOf(req(args, "reason")), ApiJson.str(args, "detail")));
            case "finishRide":
                app.finishRide();
                return "null";
            case "getMyProfile":
                return ApiJson.toJson(app.getMyProfile());
            case "updateProfile":
                return ApiJson.toJson(app.updateProfile(req(args, "nickname"), ApiJson.str(args, "rideStyle")));
            case "changePassword":
                app.changePassword(req(args, "currentPassword"), req(args, "newPassword"),
                        req(args, "newPasswordConfirm"));
                return "null";
            case "getMyRating":
                return ApiJson.toJson(app.getMyRating());
            default:
                throw new BadRequest(404, "없는 기능입니다: " + name);
        }
    }

    // =================================================================
    // 도우미
    // =================================================================

    /** "Authorization: Bearer 토큰" 으로 로그인한 사람을 찾는다. 없거나 틀리면 401 */
    private UserSession findSession(HttpExchange ex) {
        String token = bearerToken(ex);
        UserSession us = (token == null) ? null : sessions.get(token);
        if (us == null || !us.app.getSession().isLoggedIn()) {
            throw new BadRequest(401, "로그인이 필요합니다. 다시 로그인해 주세요.");
        }
        return us;
    }

    private static String bearerToken(HttpExchange ex) {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        return header.substring("Bearer ".length()).trim();
    }

    /** 32바이트(256비트) 무작위 토큰. 맞혀서 남의 로그인을 가로챌 수 없을 만큼 길다. */
    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) != -1) {
                buf.write(chunk, 0, n);
                if (buf.size() > MAX_BODY_BYTES) {
                    throw new BadRequest(413, "요청이 너무 큽니다.");
                }
            }
            return buf.toString(StandardCharsets.UTF_8);
        }
    }

    /** 꼭 있어야 하는 글자 값. 없으면 IllegalArgumentException → 400 */
    private static String req(Map<String, Object> args, String key) {
        String v = ApiJson.str(args, key);
        if (v == null) {
            throw new IllegalArgumentException(key + " 값이 없습니다.");
        }
        return v;
    }

    private static String json(String s) {
        return s == null ? "null" : ApiJson.quote(s);
    }

    /** 성공 응답. session 이 있으면 앱이 화면 상태를 맞출 수 있게 진행 중인 호출·매칭 번호를 같이 보낸다. */
    private static String ok(String dataJson, Session session) {
        ApiJson.Obj o = new ApiJson.Obj().put("ok", true).putRaw("data", dataJson);
        if (session != null) {
            o.putRaw("session", new ApiJson.Obj()
                    .put("requestId", session.getRequestId())
                    .put("matchId", session.getMatchId())
                    .toString());
        }
        return o.toString();
    }

    private static String fail(String message, String code) {
        return new ApiJson.Obj().put("ok", false).put("error", message).put("code", code).toString();
    }

    private static void log(String what, String who, String result) {
        System.out.println("[" + LocalTime.now().format(LOG_TIME) + "] " + what + " 회원=" + who + " → " + result);
    }

    /** HTTP 상태 번호와 함께 던지는 예외 (401 로그인 필요, 404 없는 기능 ...) */
    private static final class BadRequest extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int status;

        BadRequest(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    // =================================================================
    // 실행
    // =================================================================

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        Properties p = new Properties();
        try (InputStream in = new FileInputStream("server.properties")) {
            p.load(in);
            port = Integer.parseInt(p.getProperty("server.port", String.valueOf(DEFAULT_PORT)).trim());
        } catch (IOException e) {
            // server.properties 가 없으면 기본 포트
        }
        TaxiServer server = new TaxiServer(port);
        server.start();
        System.out.println("서버 시작: http://localhost:" + server.getPort() + "/api/   (끄려면 Eclipse 콘솔의 빨간 네모)");
        System.out.println("다른 PC 의 앱에서는 client.properties 에 server.url=http://이PC의IP:" + server.getPort() + " 를 적으세요.");
    }
}
