package taxi.server;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import taxi.app.ApiJson;
import taxi.app.AppException;
import taxi.app.AppService;
import taxi.app.Session;
import taxi.model.RideRequest;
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
 *
 * [로그인 잠금] 같은 아이디로 10분 안에 5번 틀리면 5분 동안 로그인을 막는다 (LoginGuard).
 *
 * [푸시 알림] (Spring 서버처럼 STOMP 를 쓸 수 있을 때만, setPushNotifier 로 켠다)
 *   누가 매칭을 만들거나 수락·거절·하차하면, 같은 매칭의 "다른 사람들" 에게 "매칭이 바뀌었어요" 신호를 보낸다.
 *   → 그 사람들의 앱은 3초 폴링을 기다리지 않고 바로 화면을 새로 고친다.
 *   신호에는 개인정보를 넣지 않는다 ({"type":"MATCH_CHANGED","matchId":7} 뿐). 실제 내용은 토큰이 있어야 볼 수 있는
 *   기존 API(getCurrentMatch 등)로 다시 가져온다. 구독 주소도 로그인마다 무작위로 만든 푸시 키라 남이 맞힐 수 없다.
 */
public class ApiDispatcher {

    /** 요청 하나의 처리 결과: HTTP 상태 번호(200, 400, 401 ...)와 응답 JSON */
    public record ApiResult(int status, String json) {
    }

    /**
     * 푸시를 실제로 보내는 방법. 서버 종류마다 다르다 (Spring 은 SimpMessagingTemplate).
     * 람다로 넘길 수 있게 메서드 하나짜리 인터페이스로 만들었다.
     */
    public interface PushNotifier {
        /** @param topic 보낼 주소 (예: /sub/app/무작위키)  @param json 보낼 내용 */
        void send(String topic, String json);
    }

    /** 앱이 STOMP 로 접속할 주소 (Spring 서버 A 의 WebSocketConfig 에서 정한 /ws) */
    public static final String PUSH_ENDPOINT = "/ws";

    /** 푸시를 받는 주소 앞부분. 조원의 SimpleBroker 가 /sub 로 시작하는 주소를 처리한다 */
    public static final String PUSH_TOPIC_PREFIX = "/sub/app/";

    /** 매칭 상태를 바꿀 수 있는 기능들: 이 요청 뒤에 같은 매칭의 다른 사람에게 알린다 */
    private static final Set<String> MATCH_CHANGING = Set.of("findMatch", "acceptMatch", "rejectMatch", "completeRide");

    /** 이 시간 동안 아무 요청이 없으면 로그인을 끊는다 (앱을 그냥 꺼 버린 사람 정리). */
    private static final long SESSION_IDLE_MILLIS = 2L * 60 * 60 * 1000;   // 2시간

    /** 요청 본문 최대 크기. 아주 큰 요청으로 서버 메모리를 채우는 공격을 막는다. */
    public static final int MAX_BODY_BYTES = 64 * 1024;

    private static final SecureRandom RANDOM = new SecureRandom();   // 토큰은 예측할 수 없어야 하므로 SecureRandom
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** 로그인한 사람 한 명의 서버 쪽 정보 */
    private static final class UserSession {
        final AppService app = AppService.newServerSession();
        final String pushKey = newToken();                     // 이 사람만 아는 푸시 구독 주소 (토큰과는 다른 값)
        volatile long lastSeen = System.currentTimeMillis();   // 여러 스레드가 읽으므로 volatile
        volatile long memberId;                                // 로그인한 회원 번호 (푸시 대상 찾기용)
    }

    /** 토큰 → 로그인한 사람. 여러 요청이 동시에 들어오므로 스레드 안전한 ConcurrentHashMap */
    private final Map<String, UserSession> sessions = new ConcurrentHashMap<>();

    /** 만료 처리처럼 "누구의 요청도 아닌" 일을 하는 AppService */
    private final AppService systemApp = AppService.newServerSession();

    private final LoginGuard loginGuard;

    /** 회원 번호 → 그 회원이 로그인한 세션들 (같은 사람이 창 두 개로 로그인할 수도 있다) */
    private final Map<Long, Set<UserSession>> sessionsByMember = new ConcurrentHashMap<>();

    /** null 이면 푸시를 쓰지 않는다 (JDK 내장 TaxiServer). 앱은 3초 폴링만으로 동작한다 */
    private volatile PushNotifier pushNotifier;

    public ApiDispatcher() {
        this(new LoginGuard());
    }

    /** 테스트에서 잠금 시간을 짧게 바꿔 쓰기 위한 생성자 */
    public ApiDispatcher(LoginGuard loginGuard) {
        this.loginGuard = loginGuard;
    }

    /** 푸시를 켠다 (Spring 서버가 시작할 때 부른다) */
    public void setPushNotifier(PushNotifier notifier) {
        this.pushNotifier = notifier;
    }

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
            forgetMember(entry.getValue());
            return true;
        });
        loginGuard.cleanup();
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
                Long matchBefore;
                Long matchAfter;
                // 한 사람의 요청은 한 번에 하나씩: 3초 폴링과 버튼 클릭이 동시에 와도 Session 이 꼬이지 않게
                synchronized (us.app) {
                    us.lastSeen = System.currentTimeMillis();
                    matchBefore = us.app.getSession().getMatchId();
                    String data = handleUser(name, args, us, token);
                    matchAfter = us.app.getSession().getMatchId();
                    result = new ApiResult(200, ok(data, us.app.getSession()));
                }
                // 알림은 잠금(synchronized) 밖에서: 다른 사람에게 보내는 동안 이 사람의 다음 요청을 막지 않게
                if (MATCH_CHANGING.contains(name)) {
                    notifyMatchChanged(name, us.memberId, matchBefore, matchAfter);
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
                        identityOrGeneral(args), ApiJson.bool(args, "privacyAgreed"), ApiJson.bool(args, "locationAgreed"));
                return ok(String.valueOf(id), null);
            }
            case "login": {
                String email = req(args, "email");
                String locked = loginGuard.checkLocked(email);
                if (locked != null) {
                    throw new BadRequest(429, locked);   // 429 = 너무 많은 요청
                }
                UserSession us = new UserSession();
                Member m;
                try {
                    m = us.app.login(email, req(args, "password"));
                } catch (AppException e) {
                    if (loginGuard.recordFailure(email)) {
                        throw new AppException(e.getMessage() + "\n" + LoginGuard.DEFAULT_MAX_FAILS
                                + "번 실패해서 잠시 로그인이 잠겼습니다. 몇 분 뒤에 다시 시도해 주세요.", e);
                    }
                    throw e;
                }
                loginGuard.recordSuccess(email);
                String token = newToken();
                us.memberId = m.getMemberId();
                sessions.put(token, us);
                sessionsByMember.computeIfAbsent(us.memberId, k -> ConcurrentHashMap.newKeySet()).add(us);
                log("login", String.valueOf(m.getMemberId()), "로그인 (접속 중 " + sessions.size() + "명)");
                ApiJson.Obj data = new ApiJson.Obj()
                        .put("token", token)
                        .putRaw("member", ApiJson.toJson(m));
                if (pushNotifier != null) {
                    // 앱이 STOMP 로 구독할 곳을 알려 준다. 푸시를 못 쓰는 서버면 이 칸이 없고, 앱은 폴링만 한다
                    data.putRaw("push", new ApiJson.Obj()
                            .put("endpoint", PUSH_ENDPOINT)
                            .put("topic", PUSH_TOPIC_PREFIX + us.pushKey)
                            .toString());
                }
                return ok(data.toString(), us.app.getSession());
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
                forgetMember(us);
                return "null";
            case "getLoginNotice":
                return json(app.getLoginNotice());
            case "requestRide": {
                // desiredRiders·partnerType·ridePref 는 4주차에 추가된 칸. 예전 앱이 보내지 않으면 "정원까지·상관없음"
                Integer desired = ApiJson.integerOrNull(args, "desiredRiders");
                RideRequest.PartnerType pref = ApiJson.partnerTypeFrom(ApiJson.str(args, "partnerType"));
                RideRequest.RidePref ridePref = ApiJson.ridePrefFrom(ApiJson.str(args, "ridePref"));
                return String.valueOf(app.requestRide(req(args, "origin"), req(args, "destination"),
                        ApiJson.integer(args, "passengers"),
                        desired == null ? RideRequest.TAXI_SEATS : desired,
                        pref == null ? RideRequest.PartnerType.ANY : pref,
                        ridePref == null ? RideRequest.RidePref.ANY : ridePref));
            }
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
            case "getFavorites":
                return ApiJson.toJson(app.getFavorites());
            case "addFavorite":
                return ApiJson.toJson(app.addFavorite(req(args, "alias"), req(args, "placeName")));
            case "deleteFavorite":
                app.deleteFavorite(ApiJson.lng(args, "favoriteId"));
                return "null";
            default:
                throw new BadRequest(404, "없는 기능입니다: " + name);
        }
    }

    // =================================================================
    // 푸시 알림
    // =================================================================

    /**
     * 매칭이 바뀌었을 수 있는 요청 뒤에 부른다. 요청 전·후의 매칭에 탄 사람들 중 요청한 본인을 뺀 사람에게 신호를 보낸다.
     *  - findMatch : 새로 매칭이 생겼을 때만 (전에는 없었고 지금은 있음). 계속 찾는 중이면 보낼 게 없다
     *  - acceptMatch / rejectMatch / completeRide : 항상
     */
    private void notifyMatchChanged(String name, long requester, Long before, Long after) {
        PushNotifier notifier = pushNotifier;
        if (notifier == null) {
            return;
        }
        if ("findMatch".equals(name) && (after == null || after.equals(before))) {
            return;
        }
        Set<Long> matchIds = new LinkedHashSet<>();
        if (before != null) {
            matchIds.add(before);
        }
        if (after != null) {
            matchIds.add(after);
        }
        for (Long matchId : matchIds) {
            try {
                String json = new ApiJson.Obj().put("type", "MATCH_CHANGED").put("matchId", matchId).toString();
                for (Long memberId : systemApp.memberIdsOfMatch(matchId)) {
                    if (memberId == requester) {
                        continue;   // 버튼을 누른 본인은 응답으로 이미 결과를 받았다
                    }
                    for (UserSession other : sessionsByMember.getOrDefault(memberId, Set.of())) {
                        notifier.send(PUSH_TOPIC_PREFIX + other.pushKey, json);
                    }
                }
            } catch (Exception e) {
                // 알림 실패는 치명적이지 않다: 상대 앱은 3초 폴링으로 곧 알게 된다
                log("push", String.valueOf(requester), "알림 실패: " + e.getMessage());
            }
        }
    }

    /** 로그아웃·만료된 세션을 푸시 대상에서 뺀다 */
    private void forgetMember(UserSession us) {
        Set<UserSession> set = sessionsByMember.get(us.memberId);
        if (set != null) {
            set.remove(us);
            if (set.isEmpty()) {
                sessionsByMember.remove(us.memberId, set);
            }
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

    /**
     * 회원가입의 신분 값. 칸이 없으면(예전 앱) "일반", 이상한 값이면 400 으로 거절한다.
     * (이상한 값을 조용히 "일반" 으로 바꾸면, 학생으로 가입한 줄 아는 사용자가 매칭에서 이유 없이 빠질 수 있다)
     */
    private static Member.Identity identityOrGeneral(Map<String, Object> args) {
        String v = ApiJson.str(args, "identity");
        if (v == null) {
            return Member.Identity.GENERAL;
        }
        Member.Identity identity = ApiJson.identityFrom(v);
        if (identity == null) {
            throw new IllegalArgumentException("identity 는 STUDENT 또는 GENERAL 이어야 합니다.");
        }
        return identity;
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
