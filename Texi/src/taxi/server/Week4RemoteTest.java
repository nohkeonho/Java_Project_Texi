package taxi.server;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import taxi.app.AppException;
import taxi.app.MatchView;
import taxi.app.RemoteAppService;
import taxi.model.FavoritePlace;
import taxi.model.Member;
import taxi.model.RideRequest;

/**
 * 4주차 피드백 기능을 "서버 모드(3계층)" 로 확인하는 테스트.
 * 앱 역할(RemoteAppService)이 HTTP 로만 서버에 부탁해서, 새 기능이 서버를 거쳐서도 동작하는지 본다.
 *
 *  1번 비밀번호 8~16자   : 서버로 가입할 때 7자·17자 거부
 *  2번 회원 유형        : 로그인 응답에 memberType(USER)이 실려 오는지
 *  3·11 동승인원·유형   : 2인 희망자는 2명으로만 매칭, "학생만" 조건이 서버를 거쳐도 지켜지는지,
 *                        매칭 결과에 동승자의 신분(학생/일반)과 탑승 선호(조용히/대화)가 실려 오는지
 *  4번 즐겨찾기        : 5개까지 저장, 6번째 거부, 별칭 중복·없는 장소 거부, 남의 것 삭제 불가
 *
 * [실행 방법] integration_seed.sql 을 넣은 뒤 Run As → Java Application (서버는 이 프로그램이 직접 켠다)
 * 시드의 대기 요청(선문대 → 천안터미널)과 섞이지 않도록 "선문대 기숙사 → 탕정역" 경로를 쓴다.
 */
public class Week4RemoteTest {

    private static int pass = 0;
    private static int fail = 0;

    private interface Action {
        void run() throws Exception;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
        } else {
            fail++;
        }
        System.out.println((ok ? "[통과] " : "[실패] ") + name);
    }

    /** AppException 으로 실패하고, 문구에 expected 가 들어 있어야 통과 */
    private static void expectFail(String name, Action a, String expected) {
        try {
            a.run();
            check(name + " (실패해야 하는데 성공함)", false);
        } catch (AppException e) {
            check(name + " → \"" + e.getMessage().replace("\n", " ") + "\"",
                    e.getMessage() != null && e.getMessage().contains(expected));
        } catch (Exception e) {
            check(name + " (다른 예외: " + e + ")", false);
        }
    }

    public static void main(String[] args) {
        TaxiServer server = null;
        try {
            server = new TaxiServer(0);   // 비어 있는 포트 아무거나
            server.start();
            run("http://localhost:" + server.getPort());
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
        String tag = stamp.substring(0, 4);

        // ------------------------------------------------------------
        System.out.println("===== 1. 비밀번호 8~16자 (서버로 가입) =====");
        RemoteAppService a = new RemoteAppService(url);
        expectFail("7자 비밀번호 가입 거부", () -> a.signUp("p7" + stamp + "@sunmoon.test", "abc1234", "abc1234",
                "칠자" + tag, "M", null, true, true), "8자 이상");
        expectFail("17자 비밀번호 가입 거부", () -> a.signUp("p17" + stamp + "@sunmoon.test",
                "abcd1234567890123", "abcd1234567890123", "십칠" + tag, "M", null, true, true), "16자 이하");

        String emailA = "wa" + stamp + "@sunmoon.test";
        String emailB = "wb" + stamp + "@sunmoon.test";
        String emailC = "wc" + stamp + "@sunmoon.test";
        // A 는 학생으로 가입 (신분까지 받는 signUp → 서버로 identity 가 전달되는지도 함께 확인)
        long idA = a.signUp(emailA, "abcd123456789012", "abcd123456789012", "사주A" + tag, "M", null,
                Member.Identity.STUDENT, true, true);
        check("16자 비밀번호로 가입 성공 (번호 " + idA + ")", idA > 0);

        // ------------------------------------------------------------
        System.out.println("===== 2. 회원 유형 =====");
        Member me = a.login(emailA, "abcd123456789012");
        check("로그인 응답의 회원 유형 = USER (일반)", me.getMemberType() == Member.Type.USER && !me.isAdmin());
        check("로그인 응답의 신분 = 학생 (가입할 때 고른 값)", me.getIdentity() == Member.Identity.STUDENT);

        // ------------------------------------------------------------
        System.out.println("===== 4. 즐겨찾기 (서버 모드) =====");
        String[][] places = {
                {"학교", "선문대학교"}, {"기숙사", "선문대 기숙사"}, {"터미널", "천안터미널"},
                {"천안역", "천안역"}, {"탕정", "탕정역"}};
        for (String[] p : places) {
            a.addFavorite(p[0], p[1]);
        }
        List<FavoritePlace> favs = a.getFavorites();
        check("5개 저장 후 목록 5개 → " + favs, favs.size() == 5);
        expectFail("6번째 저장 거부", () -> a.addFavorite("아산역", "천안아산역"), "최대 5개");
        long firstId = favs.get(0).getFavoriteId();

        RemoteAppService b = new RemoteAppService(url);
        b.signUp(emailB, "abc12345", "abc12345", "사주B" + tag, "M", null, Member.Identity.STUDENT, true, true);
        b.login(emailB, "abc12345");
        expectFail("남의 즐겨찾기 삭제 불가", () -> b.deleteFavorite(firstId), "없는 즐겨찾기");
        a.deleteFavorite(firstId);
        check("내 즐겨찾기 삭제 → 4개", a.getFavorites().size() == 4);
        expectFail("별칭 중복 거부", () -> a.addFavorite("기숙사", "천안아산역"), "이미 있습니다");
        expectFail("없는 장소 거부", () -> a.addFavorite("어딘가", "없는장소이름xyz"), "찾을 수 없습니다");

        // ------------------------------------------------------------
        System.out.println("===== 3·11. 동승인원·동승자 유형 (서버 모드) =====");
        RemoteAppService c = new RemoteAppService(url);
        // C 는 신분을 고르지 않는 예전 방식으로 가입 → 일반
        c.signUp(emailC, "abc12345", "abc12345", "사주C" + tag, "M", null, true, true);
        c.login(emailC, "abc12345");

        expectFail("일행 2명 + 2인 매칭 거부", () -> a.requestRide("선문대 기숙사", "탕정역", 2, 2,
                RideRequest.PartnerType.ANY), "동승인원");

        // B(학생), C(일반)는 4인까지 괜찮다고 먼저 호출. A(학생)는 "2인만, 학생만"
        //   → C 는 일반이라 A 의 조건에 안 맞고, 2인이라 한 명만 → A 의 상대는 B 여야 한다
        Map<Long, Member.Identity> identityOf = new HashMap<>();
        b.requestRide("선문대 기숙사", "탕정역", 1, 4, RideRequest.PartnerType.ANY, RideRequest.RidePref.TALK);
        identityOf.put(b.getSession().getMemberId(), Member.Identity.STUDENT);
        c.requestRide("선문대 기숙사", "탕정역", 1, 4, RideRequest.PartnerType.ANY);
        identityOf.put(c.getSession().getMemberId(), Member.Identity.GENERAL);
        a.requestRide("선문대 기숙사", "탕정역", 1, 2, RideRequest.PartnerType.STUDENT, RideRequest.RidePref.QUIET);
        identityOf.put(idA, Member.Identity.STUDENT);

        MatchView m = a.findMatch();
        check("A 매칭 성공", m != null);
        if (m == null) {
            return;
        }
        check("2인 희망자 A 의 매칭 인원 = 2명 (실제 " + m.getTotalPassengers() + "명)", m.getTotalPassengers() == 2);
        check("학생만 원한 A 의 상대 = 학생 B (일반 C 는 빠짐)",
                m.getPartners().size() == 1 && m.getPartners().get(0).getMemberId() == b.getSession().getMemberId());
        boolean identityShown = true;
        for (MatchView.Rider r : m.getRiders()) {
            System.out.println("    " + r.getNickname() + " · " + r.getIdentityText());
            identityShown &= r.getIdentity() == identityOf.get(r.getMemberId());
        }
        check("매칭 결과에 각자의 신분(학생/일반)이 실려 옴", identityShown);
        boolean prefShown = true;
        for (MatchView.Rider r : m.getRiders()) {
            System.out.println("    " + r.getNickname() + " · " + r.getRidePrefText());
            RideRequest.RidePref expected = (r.getMemberId() == idA) ? RideRequest.RidePref.QUIET : RideRequest.RidePref.TALK;
            prefShown &= r.getRidePref() == expected;
        }
        check("매칭 결과에 각자 고른 탑승 선호가 실려 옴 (A 조용히, B 대화)", prefShown);

        // 상대(B) 화면에서도 A 의 신분 "학생" 이 보이는지
        RemoteAppService partner = b;
        MatchView pm = partner.findMatch();
        boolean partnerSeesStudent = false;
        for (MatchView.Rider r : pm.getRiders()) {
            partnerSeesStudent |= r.getMemberId() == idA && r.getIdentity() == Member.Identity.STUDENT;
        }
        check("상대 화면에 A 의 신분 '학생' 표출", partnerSeesStudent);
        boolean partnerSeesQuiet = false;
        for (MatchView.Rider r : pm.getRiders()) {
            partnerSeesQuiet |= r.getMemberId() == idA && r.getRidePref() == RideRequest.RidePref.QUIET;
        }
        check("상대 화면에 A 의 탑승 선호 '조용히 가고 싶어요' 표출", partnerSeesQuiet);

        // 정리 : 매칭 거절 + 남은 사람 호출 취소 (다음 실행에 섞이지 않게)
        a.rejectMatch();
        RemoteAppService leftover = (partner == b) ? c : b;
        try {
            leftover.cancelRequest();
        } catch (AppException ignored) {
            // 이미 정리됐으면 괜찮다
        }
        for (RemoteAppService s : new RemoteAppService[] {a, b, c}) {
            s.logout();
        }
    }
}
