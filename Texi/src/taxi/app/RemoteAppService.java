package taxi.app;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import taxi.map.SimpleJson;
import taxi.model.FavoritePlace;
import taxi.model.RideRequest;
import taxi.model.Member;
import taxi.model.RatingSummary;
import taxi.model.Report;

/**
 * 서버 모드의 AppService: DB 를 직접 쓰지 않고 TaxiServer 에 HTTP 로 부탁한다.
 *
 * [왜 상속인가]
 *   화면(gui)은 전부 AppService 를 부르도록 만들어져 있다. AppService 를 상속해서 같은 메서드를
 *   "서버에 요청 보내기" 로 바꾸면(오버라이드), 화면 코드는 한 줄도 바꾸지 않고 서버 모드가 된다.
 *   (다형성: 화면은 AppService 라고 알고 부르지만 실제로는 RemoteAppService 의 메서드가 실행된다)
 *
 * [바꾸지 않은 메서드]
 *   예상 요금(estimateSoloFare), 지도 그리기(loadRouteMap, loadMatchMap)는 DB 를 쓰지 않아서
 *   부모 클래스 것을 그대로 쓴다. 지도 API 는 앱 PC 에서 바로 부른다.
 *
 * [푸시]
 *   로그인 응답에 "push" 정보가 있으면(Spring 서버 A) PushClient 로 STOMP 구독을 시작한다.
 *   신호가 오면 화면이 등록한 리스너를 불러서 바로 새로 고치게 한다. 없으면(TaxiServer) 폴링만 한다.
 *
 * [Session]
 *   진짜 로그인 상태는 서버에 있다. 앱의 Session 은 화면이 참고하는 "복사본" 이고,
 *   서버가 응답마다 보내 주는 session 정보(진행 중인 호출·매칭 번호)로 맞춘다.
 */
public class RemoteAppService extends AppService {

    private final String baseUrl;          // 예) http://localhost:8090
    private final HttpClient http;
    private volatile String token;         // 로그인하면 서버가 준 토큰. 다른 스레드(폴링)도 읽으므로 volatile
    private volatile PushClient push;      // 푸시 구독 (로그인 중에만)
    // 화면이 등록한 리스너. 푸시 스레드가 읽는 동안 화면이 추가해도 안전한 목록
    private final List<Runnable> matchListeners = new CopyOnWriteArrayList<>();

    public RemoteAppService(String serverUrl) {
        this.baseUrl = serverUrl.endsWith("/") ? serverUrl.substring(0, serverUrl.length() - 1) : serverUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))   // 서버가 꺼져 있으면 3초 안에 알려 준다
                .build();
    }

    public String getServerUrl() {
        return baseUrl;
    }

    @Override
    public boolean isRemote() {
        return true;
    }

    @Override
    public void addMatchChangeListener(Runnable listener) {
        matchListeners.add(listener);
    }

    @Override
    public boolean isPushConnected() {
        PushClient p = push;
        return p != null && p.isConnected();
    }

    /** 앱을 켤 때 서버가 켜져 있는지 확인. 문제가 없으면 null. */
    @Override
    public String checkBackend() {
        try {
            call("ping", null);
            return null;
        } catch (AppException e) {
            return e.getMessage();
        }
    }

    // =================================================================
    // 1. 회원
    // =================================================================

    @Override
    public Member login(String email, String password) throws AppException {
        Object data = call("login", new ApiJson.Obj().put("email", email).put("password", password));
        Map<String, Object> o = SimpleJson.obj(data);
        stopPush();   // 다른 사람으로 다시 로그인하는 경우 이전 구독을 끊는다
        token = ApiJson.str(o, "token");
        Member m = ApiJson.memberFrom(o.get("member"));
        getSession().clear();
        getSession().setMember(m);
        startPush(SimpleJson.obj(o.get("push")));
        return m;
    }

    /** 서버가 알려 준 주소로 STOMP 구독 시작. 서버가 푸시를 안 쓰면(push 정보 없음) 아무것도 안 한다 */
    private void startPush(Map<String, Object> info) {
        if (info == null) {
            return;
        }
        // http://localhost:8081 → ws://localhost:8081/ws  (https 면 wss)
        String wsBase = baseUrl.replaceFirst("^http", "ws");
        URI uri = URI.create(wsBase + ApiJson.str(info, "endpoint"));
        PushClient p = new PushClient(uri, ApiJson.str(info, "topic"), this::fireMatchChanged);
        push = p;
        p.start();
    }

    private void stopPush() {
        PushClient p = push;
        push = null;
        if (p != null) {
            p.stop();
        }
    }

    private void fireMatchChanged() {
        for (Runnable r : matchListeners) {
            r.run();
        }
    }

    @Override
    public String getLoginNotice() throws AppException {
        return SimpleJson.str(call("getLoginNotice", null));
    }

    @Override
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       boolean privacyAgreed, boolean locationAgreed) throws AppException {
        return signUp(email, password, passwordConfirm, nickname, gender, null, privacyAgreed, locationAgreed);
    }

    @Override
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       String rideStyle, boolean privacyAgreed, boolean locationAgreed) throws AppException {
        return signUp(email, password, passwordConfirm, nickname, gender, rideStyle, Member.Identity.GENERAL,
                privacyAgreed, locationAgreed);
    }

    @Override
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       String rideStyle, Member.Identity identity, boolean privacyAgreed, boolean locationAgreed)
            throws AppException {
        Object data = call("signUp", new ApiJson.Obj()
                .put("email", email).put("password", password).put("passwordConfirm", passwordConfirm)
                .put("nickname", nickname).put("gender", gender).put("rideStyle", rideStyle)
                .put("identity", identity == null ? null : identity.name())
                .put("privacyAgreed", privacyAgreed).put("locationAgreed", locationAgreed));
        return Math.round(SimpleJson.num(data));
    }

    /** 로그아웃은 실패해도 앱에서는 로그아웃시킨다. (서버가 대기 호출을 정리하지 못하면 만료 처리가 정리) */
    @Override
    public void logout() {
        if (token != null) {
            try {
                call("logout", null);
            } catch (AppException e) {
                System.err.println("[로그아웃] 서버 알림 실패: " + e.getMessage());
            }
        }
        token = null;
        stopPush();
        getSession().clear();
    }

    // =================================================================
    // 2. 호출 → 매칭 → 하차
    // =================================================================

    @Override
    public long requestRide(String originName, String destName, int passengers) throws AppException {
        return requestRide(originName, destName, passengers, RideRequest.TAXI_SEATS, RideRequest.PartnerType.ANY);
    }

    @Override
    public long requestRide(String originName, String destName, int passengers,
                            int desiredRiders, RideRequest.PartnerType partnerType) throws AppException {
        return requestRide(originName, destName, passengers, desiredRiders, partnerType, RideRequest.RidePref.ANY);
    }

    @Override
    public long requestRide(String originName, String destName, int passengers, int desiredRiders,
                            RideRequest.PartnerType partnerType, RideRequest.RidePref ridePref) throws AppException {
        Object data = call("requestRide", new ApiJson.Obj()
                .put("origin", originName).put("destination", destName).put("passengers", passengers)
                .put("desiredRiders", desiredRiders)
                .put("partnerType", partnerType == null ? null : partnerType.name())
                .put("ridePref", ridePref == null ? null : ridePref.name()));
        return Math.round(SimpleJson.num(data));
    }

    // ---- 즐겨찾기 (4주차 피드백) ----

    @Override
    public List<FavoritePlace> getFavorites() throws AppException {
        return ApiJson.favoritesFrom(call("getFavorites", null));
    }

    @Override
    public FavoritePlace addFavorite(String alias, String placeName) throws AppException {
        return ApiJson.favoriteFrom(call("addFavorite", new ApiJson.Obj()
                .put("alias", alias).put("placeName", placeName)));
    }

    @Override
    public void deleteFavorite(long favoriteId) throws AppException {
        call("deleteFavorite", new ApiJson.Obj().put("favoriteId", favoriteId));
    }

    @Override
    public void cancelRequest() throws AppException {
        call("cancelRequest", null);
    }

    /** 화면에서 쓰지 않는 개발용 기능이라 서버 모드에서는 열어 두지 않았다. */
    @Override
    public List<CandidateView> previewCandidates() throws AppException {
        throw new AppException("서버 모드에서는 후보 미리보기를 쓸 수 없습니다.");
    }

    @Override
    public MatchView findMatch() throws AppException {
        return ApiJson.matchViewFrom(call("findMatch", null));
    }

    @Override
    public MatchView getCurrentMatch() throws AppException {
        return ApiJson.matchViewFrom(call("getCurrentMatch", null));
    }

    @Override
    public MatchView acceptMatch() throws AppException {
        return ApiJson.matchViewFrom(call("acceptMatch", null));
    }

    @Override
    public void rejectMatch() throws AppException {
        call("rejectMatch", null);
    }

    @Override
    public MatchView completeRide() throws AppException {
        return ApiJson.matchViewFrom(call("completeRide", null));
    }

    @Override
    public RideReceipt getRideReceipt() throws AppException {
        return ApiJson.receiptFrom(call("getRideReceipt", null));
    }

    @Override
    public boolean rate(long partnerId, Integer score) throws AppException {
        return Boolean.TRUE.equals(call("rate", new ApiJson.Obj().put("partnerId", partnerId).put("score", score)));
    }

    @Override
    public boolean report(long partnerId, String detail) throws AppException {
        return report(partnerId, Report.Reason.OTHER, detail);
    }

    @Override
    public boolean report(long partnerId, Report.Reason reason, String detail) throws AppException {
        return Boolean.TRUE.equals(call("report", new ApiJson.Obj()
                .put("partnerId", partnerId).put("reason", reason.name()).put("detail", detail)));
    }

    @Override
    public void finishRide() {
        try {
            call("finishRide", null);
        } catch (AppException e) {
            System.err.println("[하차 정리] 서버 알림 실패: " + e.getMessage());
        }
        getSession().clearRide();
    }

    /** 만료 처리는 서버가 1분마다 한다. 앱에서는 할 일이 없다. */
    @Override
    public int expireOldRequests() {
        return 0;
    }

    // =================================================================
    // 3. 프로필
    // =================================================================

    @Override
    public Member getMyProfile() throws AppException {
        return ApiJson.memberFrom(call("getMyProfile", null));
    }

    @Override
    public Member updateProfile(String nickname, String rideStyle) throws AppException {
        Member m = ApiJson.memberFrom(call("updateProfile",
                new ApiJson.Obj().put("nickname", nickname).put("rideStyle", rideStyle)));
        getSession().setMember(m);   // 인사말이 바뀐 닉네임을 쓰도록
        return m;
    }

    @Override
    public void changePassword(String currentPassword, String newPassword, String newPasswordConfirm)
            throws AppException {
        call("changePassword", new ApiJson.Obj().put("currentPassword", currentPassword)
                .put("newPassword", newPassword).put("newPasswordConfirm", newPasswordConfirm));
    }

    @Override
    public RatingSummary getMyRating() throws AppException {
        return ApiJson.ratingFrom(call("getMyRating", null));
    }

    // =================================================================
    // HTTP 요청 보내기
    // =================================================================

    /**
     * 서버의 기능 하나를 부르고, 응답의 data 부분을 돌려준다.
     * 실패 응답({"ok":false,"error":"..."})이면 그 문구로 AppException 을 던진다 → 화면이 그대로 보여 준다.
     */
    private Object call(String name, ApiJson.Obj args) throws AppException {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/" + name))
                .timeout(Duration.ofSeconds(20))   // 매칭은 지도 API 를 여러 번 불러서 몇 초 걸릴 수 있다
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(args == null ? "{}" : args.toString(),
                        StandardCharsets.UTF_8));
        String t = token;
        if (t != null) {
            req.header("Authorization", "Bearer " + t);
        }
        HttpResponse<String> res;
        try {
            res = http.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AppException("서버에 연결하지 못했습니다.\n"
                    + "· 서버(TaxiServer)가 켜져 있는지\n"
                    + "· client.properties 의 server.url (" + baseUrl + ") 이 맞는지 확인해 주세요.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException("서버 요청이 중단되었습니다.", e);
        }

        Map<String, Object> body;
        try {
            body = ApiJson.parseObject(res.body());
        } catch (IllegalArgumentException e) {
            throw new AppException("서버 응답을 읽지 못했습니다. (HTTP " + res.statusCode() + ")", e);
        }
        if (!ApiJson.bool(body, "ok")) {
            if ("AUTH".equals(ApiJson.str(body, "code"))) {
                // 서버를 다시 켰거나 오래 쉬어서 로그인이 끊겼다 → 앱도 로그아웃 상태로 맞춘다
                token = null;
                stopPush();
                getSession().clear();
            }
            String msg = ApiJson.str(body, "error");
            throw new AppException(msg != null ? msg : "서버 오류 (HTTP " + res.statusCode() + ")");
        }
        syncSession(SimpleJson.obj(body.get("session")));
        return body.get("data");
    }

    /** 서버가 알려 준 진행 중인 호출·매칭 번호로 앱의 Session 복사본을 맞춘다. */
    private void syncSession(Map<String, Object> s) {
        if (s == null) {
            return;
        }
        getSession().setRequestId(ApiJson.lngOrNull(s, "requestId"));
        getSession().setMatchId(ApiJson.lngOrNull(s, "matchId"));
    }
}
