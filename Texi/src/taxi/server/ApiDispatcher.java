package taxi.server;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import taxi.app.ApiJson;
import taxi.app.AppException;
import taxi.app.AppService;
import taxi.app.Session;
import taxi.model.Member;
import taxi.model.Report;

/**
 * 서버의 "두뇌": 요청 한 건(기능 이름 + 토큰 + JSON 본문)을 받아 처리하고, 응답(HTTP 상태 + JSON)을 돌려준다.
 *
 * [왜 따로 떼어 냈나]
 *   HTTP 를 받는 방법은 여러 가지다. JDK 내장 서버(TaxiServer)일 수도 있고, Spring(서버 A)일 수도 있다.
 *   그런데 "토큰으로 사람 찾기 → 그 사람의 AppService 호출 → 결과를 JSON 으로" 하는 일은 어느 쪽이든 같다.
 *   그 공통 부분을 이 클래스에 모아 두면, 서버 종류마다 같은 로직을 두 번 짤 필요가 없다.
 *
 *     TaxiServer (JDK HTTP)  ──┐
 *                              ├──▶ ApiDispatcher.handle(...) ──▶ 사람별 AppService ──▶ DB
 *     ApiController (Spring) ──┘
 *
 * [사용법]
 *   ApiDispatcher d = new ApiDispatcher();               // 서버 하나에 하나만 만든다 (로그인 정보를 들고 있음)
 *   ApiResult r = d.handle("login", "POST", null, "{\"email\":...}");
 *   → r.status() 를 HTTP 상태로, r.json() 을 응답 본문으로 보낸다.
 *   그리고 1분마다 d.housekeeping() 을 불러 준다 (만료 처리, 오래된 로그인 정리).
 *
 * [주고받는 형식]  응답 = {"ok":true, "data":..., "session":{...}}  또는  {"ok":false, "error":"문구", "code":...}
 */
public class ApiDispatcher {

    /** 요청 하나의 처리 결과: HTTP 상태 번호(200, 400, 401 ...)와 응답 JSON */
    public record ApiResult(int status, String json) {
    }

    /** 이 시간 동안 아무 요청이 없으면 로그인을 끊는다 (앱을 그냥 꺼 버린 사람 정리). */
    private static final long SESSION_IDLE_MILLIS = 2L * 60 * 60 * 1000;   // 2시간

    /** 요청 본문 최대 크기. 아주 큰 요청으로 서버 메모리를 채우는 공격을 막는다. */
    public static final int MAX_BODY_BYTES = 64 * 1024;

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

    /** 지금 로그인해 있는 사람 수 (서버 콘솔 표시용) */
    public int getSessionCount() {
        return sessions.size();
    }

    // =================================================================
    // 1분마다 할 일
    // =================================================================

    /** 시간이 지난 대기 호출을 만료 처리하고, 2시간 동안 요청이 없던 로그인을 정리한다. */
    public void housekeeping() {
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

    /**
     * @param name                기능 이름 (주소 /api/ 뒤의 부분. 예: "login")
     * @param httpMethod          "POST" 등
     * @param authorizationHeader "Authorization" 머리글 값 (없으면 null). "Bearer 토큰" 형식
     * @param body                요청 본문 JSON (없으면 null 또는 빈 문자열)
     */
    public ApiResult handle(String name, String httpMethod, String authorizationHeader, String body) {
        long started = System.currentTimeMillis();
        String who = "-";
        ApiResult result;
        try {
            if (!"POST".equalsIgnoreCase(httpMethod) && !"ping".equals(name)) {
                throw new BadRequest(405, "POST 로 요청해 주세요.");
            }
            if (body != null && body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
                throw new BadRequest(413, "요청이 너무 큽니다.");
            }
            Map<String, Object> args = ApiJson.parseObject(body);

            if (isPublic(name)) {
                result = new ApiResult(200, handlePublic(name, args));
            } else {
                String token = bearerToken(authorizationHeader);
                UserSession us = findSession(token);
                who = String.valueOf(us.app.getSession().getMemberId());
                // 한 사람의 요청은 한 번에 하나씩: 3초 폴링과 버튼 클릭이 동시에 와도 Session 이 꼬이지 않게
                synchronized (us.app) {
                    us.lastSeen = System.currentTimeMillis();
                    String data = handleUser(name, args, us, token);
                    result = new ApiResult(200, ok(data, us.app.getSession()));
                }
            }
        } catch (AppException e) {
            result = new ApiResult(400, fail(e.getMessage(), null));   // 사용자가 고칠 수 있는 문제 (비밀번호 틀림 ...)
        } catch (BadRequest e) {
            result = new ApiResult(e.status, fail(e.getMessage(), e.status == 401 ? "AUTH" : null));
        } catch (IllegalArgumentException e) {
            result = new ApiResult(400, fail("요청 형식이 올바르지 않습니다: " + e.getMessage(), null));
        } catch (Exception e) {
            e.printStackTrace();   // 서버 코드의 문제 → 자세한 내용은 서버 콘솔에만, 사용자에게는 짧게
            result = new ApiResult(500, fail("서버에서 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.", null));
        }
        // 3초 폴링 요청은 너무 많아서 로그에서 뺀다 (비밀번호 같은 요청 내용은 절대 남기지 않는다)
        if (!"getCurrentMatch".equals(name) && !"ping".equals(name)) {
            log(name, who, result.status() + " (" + (System.currentTimeMillis() - started) + "ms)");
        }
        return result;
    }

    /** 로그인 없이 쓸 수 있는 기능 */
    private static boolean isPublic(String name) {
        return "ping".equals(name) || "login".equals(name) || "signUp".equals(name);
    }

    private String handlePublic(String name, Map<String, Object> args) throws Exception {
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
    private String handleUser(String name, Map<String, Object> args, UserSession us, String token) throws Exception {
        AppService app = us.app;
        switch (name) {
            case "logout":
                app.logout();
                sessions.remove(token);
                return "null";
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

    /** 토큰으로 로그인한 사람을 찾는다. 없거나 틀리면 401 */
    private UserSession findSession(String token) {
        UserSession us = (token == null) ? null : sessions.get(token);
        if (us == null || !us.app.getSession().isLoggedIn()) {
            throw new BadRequest(401, "로그인이 필요합니다. 다시 로그인해 주세요.");
        }
        return us;
    }

    /** "Bearer 토큰" 에서 토큰만 꺼낸다. 형식이 다르면 null */
    private static String bearerToken(String header) {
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
}
