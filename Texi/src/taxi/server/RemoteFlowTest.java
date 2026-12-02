package taxi.server;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import taxi.app.AppException;
import taxi.app.MatchView;
import taxi.app.RemoteAppService;
import taxi.app.RideReceipt;
import taxi.model.Member;
import taxi.model.RatingSummary;
import taxi.model.Report;
import taxi.model.RideMatch;

/**
 * 서버 모드(3계층) 통합 테스트: TaxiServer 를 켜고, 앱 역할(RemoteAppService) 두 명이 HTTP 로만 합승 전체 흐름을 진행한다.
 *
 * [실행 방법]
 *   1) 시드 넣기: source C:/Users/사용자이름/git/Java_Project_Texi/Texi/integration_seed.sql
 *   2) 이 파일 Run As → Java Application
 *      - 인자 없이 실행하면 서버를 이 프로그램 안에서 직접 켠다 (빈 포트 자동 선택).
 *      - 인자로 서버 주소를 주면(예: http://localhost:8090) 이미 켜 둔 서버에 접속만 한다.
 *        → db.properties 가 없는 폴더에서 실행해 "앱이 DB 없이도 동작한다" 를 확인할 때 쓴다.
 *
 * [확인하는 것]
 *   - 합승 흐름: 가입 → 로그인 → 호출 → 매칭 → 둘 다 수락 → 둘 다 하차 → 영수증 → 평점·신고
 *   - 보안: 토큰 없이·가짜 토큰으로 요청하면 거절, 로그아웃한 토큰은 다시 못 씀, 남의 정보로 평가 불가
 */
public class RemoteFlowTest {

    private static int pass = 0;
    private static int fail = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
        } else {
            fail++;
        }
        System.out.println((ok ? "[통과] " : "[실패] ") + name);
    }

    private interface Action {
        void run() throws Exception;
    }

    /** 실패해야 하는 동작이 정말 AppException 으로 실패하고, 문구에 expected 가 들어 있는지 */
    private static void expectFail(String name, Action a, String expected) {
        try {
            a.run();
            check(name + " (실패해야 하는데 성공함)", false);
        } catch (AppException e) {
            boolean ok = e.getMessage() != null && e.getMessage().contains(expected);
            check(name + " → \"" + e.getMessage().replace("\n", " ") + "\"", ok);
        } catch (Exception e) {
            check(name + " (다른 예외: " + e + ")", false);
        }
    }

    public static void main(String[] args) throws Exception {
        TaxiServer server = null;
        String url;
        if (args.length > 0) {
            url = args[0];
            System.out.println("이미 켜진 서버에 접속: " + url);
        } else {
            server = new TaxiServer(0);   // 0 = 비어 있는 포트를 아무거나
            server.start();
            url = "http://localhost:" + server.getPort();
            System.out.println("테스트용 서버 시작: " + url);
        }
        try {
            run(url);
        } catch (Throwable t) {
            fail++;
            System.out.println("예상하지 못한 오류로 테스트를 끝까지 진행하지 못했습니다: " + t);
            t.printStackTrace();
        } finally {
            if (server != null) {
                server.stop();
            }
        }
        System.out.println("\n결과: 통과 " + pass + "개 / 실패 " + fail + "개");
        System.exit(fail == 0 ? 0 : 1);
    }

    private static void run(String url) throws Exception {
        String stamp = String.valueOf(System.currentTimeMillis() % 1_000_000);

        System.out.println("===== 1. 연결·로그인 =====");
        RemoteAppService a = new RemoteAppService(url);
        check("서버 연결 확인 (checkBackend == null)", a.checkBackend() == null);
        check("서버 꺼진 주소면 안내 문구",
                new RemoteAppService("http://localhost:1").checkBackend().contains("서버에 연결하지 못했습니다"));
        expectFail("틀린 비밀번호", () -> a.login("minami@sunmoon.test", "wrong1234"), "올바르지 않습니다");
        expectFail("SQL 인젝션 로그인", () -> a.login("' OR '1'='1", "' OR '1'='1"), "올바르지 않습니다");
        expectFail("정지 회원 로그인", () -> a.login("wonyi@sunmoon.test", "test1234"), "정지");

        RemoteAppService warned = new RemoteAppService(url);
        warned.login("kyungeun@sunmoon.test", "test1234");
        String notice = warned.getLoginNotice();
        check("신고 누적 경고 문구 → " + notice, notice != null && notice.contains("신고"));
        warned.logout();

        System.out.println("===== 2. 가입·로그인 (남성 두 명) =====");
        RemoteAppService b = new RemoteAppService(url);
        String emailA = "ra" + stamp + "@sunmoon.test";
        String emailB = "rb" + stamp + "@sunmoon.test";
        long idA = a.signUp(emailA, "abc12345", "abc12345", "원격A" + stamp.substring(0, 4), "M",
                "조용히 갈래요", true, true);
        long idB = b.signUp(emailB, "abc12345", "abc12345", "원격B" + stamp.substring(0, 4), "M",
                null, true, true);
        check("두 명 가입 (번호 " + idA + ", " + idB + ")", idA > 0 && idB > 0 && idA != idB);
        expectFail("위치정보 미동의 가입", () -> b.signUp("x" + stamp + "@sunmoon.test", "abc12345", "abc12345",
                "미동의" + stamp.substring(0, 3), "M", null, true, false), "동의");
        Member ma = a.login(emailA, "abc12345");
        b.login(emailB, "abc12345");
        check("로그인하면 앱 Session 에 회원 저장", a.getSession().isLoggedIn() && a.getSession().getMemberId() == idA);
        check("서버가 비밀번호 해시를 보내지 않음", ma.getPasswordHash() == null);
        check("동승 스타일 저장", "조용히 갈래요".equals(a.getMyProfile().getRideStyle()));

        System.out.println("===== 3. 호출 → 매칭 → 수락 =====");
        long reqA = a.requestRide("선문대학교", "천안아산역", 1);
        check("A 호출 → 앱 Session 에 요청 번호", a.getSession().getRequestId() != null
                && a.getSession().getRequestId() == reqA);
        expectFail("같은 시간대 중복 호출", () -> a.requestRide("선문대학교", "천안아산역", 1), "이미");
        check("A 혼자면 매칭 없음", a.findMatch() == null);
        b.requestRide("선문대학교", "천안아산역", 1);
        MatchView byB = b.findMatch();
        check("B 호출 → 둘이 매칭", byB != null && byB.getRiders().size() == 2 && byB.getTotalPassengers() == 2);
        MatchView seenByA = a.findMatch();   // 화면: '찾는 중' 상태에서 5초마다 다시 찾기 → B 가 만든 매칭을 받음
        check("A 도 같은 매칭을 받음 (계속 '찾는 중' 에 머물지 않음)",
                seenByA != null && byB != null && seenByA.getMatchId() == byB.getMatchId());
        check("A 화면에서 '나' 표시가 A", seenByA != null && seenByA.getRiders().stream()
                .anyMatch(r -> r.isMe() && r.getMemberId() == idA));
        check("분담금 합 = 총 요금", byB != null && byB.getRiders().stream()
                .mapToInt(MatchView.Rider::getFareShare).sum() == byB.getTotalFare());

        MatchView afterA = a.acceptMatch();
        check("A 수락 → 아직 B 대기", afterA.getStatus() == RideMatch.Status.PROPOSED && afterA.getPendingCount() == 1);
        MatchView afterB = b.acceptMatch();
        check("B 수락 → 탑승중", afterB.getStatus() == RideMatch.Status.CONFIRMED);
        check("A 의 3초 확인에도 탑승중", a.getCurrentMatch().getStatus() == RideMatch.Status.CONFIRMED);

        System.out.println("===== 4. 하차 → 영수증 → 평점·신고 =====");
        check("A 하차", a.completeRide().getStatus() == RideMatch.Status.COMPLETED);
        check("B 도 하차 (먼저 내린 사람 뒤에 눌러도 성공)", b.completeRide().getStatus() == RideMatch.Status.COMPLETED);
        RideReceipt receipt = a.getRideReceipt();
        check("영수증: 2명, 내 몫 < 혼자 요금, 동승자 1명", receipt.getRiderCount() == 2
                && receipt.getMyFare() < receipt.getSoloFare() && receipt.getPartners().size() == 1);
        check("A → B 평점 5점", a.rate(idB, 5));
        check("B → A 평점 4점", b.rate(idA, 4));
        expectFail("같은 사람에게 평점 두 번", () -> a.rate(idB, 3), "이미");
        expectFail("같이 타지 않은 사람(회원 1번)에게 평점", () -> a.rate(1, 1), "");
        check("A → B 신고 (사유 선택)", a.report(idB, Report.Reason.NO_SHOW, "테스트 신고"));
        RatingSummary bRating = b.getMyRating();
        check("B 평균 평점 5.0 (1개)", bRating.getRatingCount() == 1 && Math.abs(bRating.getAvgRating() - 5.0) < 0.01);
        a.finishRide();
        b.finishRide();
        check("하차 정리 후 앱 Session 비움", a.getSession().getRequestId() == null && a.getSession().getMatchId() == null);
        check("하차 직후 다시 호출 가능", a.requestRide("선문대학교", "천안역", 1) > 0);
        a.cancelRequest();

        System.out.println("===== 5. 프로필 =====");
        Member updated = a.updateProfile("바뀐A" + stamp.substring(0, 4), "음악 들으며 갈래요");
        check("닉네임·스타일 수정", updated.getNickname().startsWith("바뀐A")
                && a.getSession().getMember().getNickname().startsWith("바뀐A"));
        expectFail("현재 비밀번호 틀리고 변경", () -> a.changePassword("wrong1234", "new12345", "new12345"), "");
        a.changePassword("abc12345", "new12345", "new12345");
        RemoteAppService again = new RemoteAppService(url);
        check("새 비밀번호로 로그인", again.login(emailA, "new12345").getMemberId() == idA);
        again.logout();

        System.out.println("===== 6. 보안: 토큰 =====");
        HttpClient raw = HttpClient.newHttpClient();
        check("토큰 없이 프로필 요청 → 401", post(raw, url, "getMyProfile", null, "{}").statusCode() == 401);
        check("가짜 토큰 → 401", post(raw, url, "getMyProfile", "fake-token-123", "{}").statusCode() == 401);
        check("로그인 전에는 없는 기능도 401 (기능 목록을 알려 주지 않음)",
                post(raw, url, "dropAllTables", null, "{}").statusCode() == 401);
        String loginJson = post(raw, url, "login", null,
                "{\"email\":\"" + emailB + "\",\"password\":\"abc12345\"}").body();
        String token = loginJson.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
        check("로그인 후 없는 기능 → 404", post(raw, url, "dropAllTables", token, "{}").statusCode() == 404);
        check("요청 본문에 남의 회원 번호를 넣어도 무시 (토큰 주인 B 의 프로필)",
                post(raw, url, "getMyProfile", token, "{\"memberId\":" + idA + "}").body()
                        .contains("\"memberId\":" + idB));
        post(raw, url, "logout", token, "{}");
        check("로그아웃한 토큰은 다시 못 씀 → 401", post(raw, url, "getMyProfile", token, "{}").statusCode() == 401);
        HttpResponse<String> bigBody = post(raw, url, "login", null, "{\"email\":\"" + "x".repeat(70_000) + "\"}");
        check("아주 큰 요청 → 413 거절", bigBody.statusCode() == 413);
        check("잘못된 JSON → 400", post(raw, url, "login", null, "{이건 JSON 아님").statusCode() == 400);

        a.logout();
        check("로그아웃하면 앱 Session 비움", !a.getSession().isLoggedIn());
        expectFail("로그아웃 후 요청", a::getMyProfile, "로그인");
        b.logout();

        System.out.println("===== 7. 보안: 로그인 실패 잠금 (10분 안에 5번 → 5분 잠금) =====");
        RemoteAppService guess = new RemoteAppService(url);
        for (int i = 1; i <= 4; i++) {
            final int n = i;
            expectFail("A 비밀번호 틀림 " + n + "번째", () -> guess.login(emailA, "guess000" + n), "올바르지 않습니다");
        }
        expectFail("5번째 틀리면 잠금 안내", () -> guess.login(emailA, "guess0005"), "잠겼습니다");
        expectFail("잠긴 동안에는 맞는 비밀번호도 거절", () -> guess.login(emailA, "new12345"), "잠겼습니다");
        check("잠금 응답은 HTTP 429", post(raw, url, "login", null,
                "{\"email\":\"" + emailA + "\",\"password\":\"new12345\"}").statusCode() == 429);
        check("다른 아이디(B)는 영향 없음", guess.login(emailB, "abc12345").getMemberId() == idB);
        guess.logout();
        for (int i = 1; i <= 5; i++) {
            try {
                guess.login("nobody" + stamp + "@sunmoon.test", "x");
            } catch (AppException ignore) {
                // 없는 아이디도 똑같이 센다
            }
        }
        expectFail("없는 아이디도 같은 방식으로 잠김 (가입 여부를 알 수 없게)",
                () -> guess.login("nobody" + stamp + "@sunmoon.test", "x"), "잠겼습니다");
    }

    private static HttpResponse<String> post(HttpClient c, String url, String name, String token, String body)
            throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(url + "/api/" + name))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (token != null) {
            r.header("Authorization", "Bearer " + token);
        }
        return c.send(r.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
