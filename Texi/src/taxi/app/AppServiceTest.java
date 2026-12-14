package taxi.app;

import java.util.List;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import taxi.dao.MemberDAO;
import taxi.db.DBConnection;
import taxi.model.Member;
import taxi.model.Report;
import taxi.model.RideMatch;

/**
 * 통합 2단계 확인용 테스트: 화면 없이 AppService 만으로 앱 전체 흐름이 도는지 본다.
 *   로그인 → 호출 → 후보 미리보기(평점 반영) → 매칭(알고리즘) → 수락 → 완료(결제 금액) → 평점·신고
 *
 * [실행 전] MySQL 에서 integration_seed.sql 을 실행해 DB 를 초기 상태로 만들 것.
 *          (이 테스트는 DB 를 바꾸므로, 다시 돌릴 때도 시드 파일부터 다시 실행)
 * 마지막 줄이 "결과: 통과 N개 / 실패 0개" 면 정상이다.
 */
public class AppServiceTest {

    private static int passCount = 0;
    private static int failCount = 0;
    private static final MemberDAO memberDAO = new MemberDAO();

    public static void main(String[] args) {
        // 시드 상태부터 확인한다. 다른 테스트를 먼저 돌렸거나 시드를 넣은 지 오래되면
        // 매칭 상대(시드의 대기 호출)가 없어져서, 엉뚱한 곳에서 IndexOutOfBounds 오류가 나기 때문.
        try {
            String problem = checkSeedState();
            if (problem != null) {
                System.out.println("[중단] 시드 데이터가 테스트를 시작할 수 있는 상태가 아닙니다.");
                System.out.println("  이유: " + problem);
                System.out.println("  해결: MySQL 에서 integration_seed.sql 을 다시 실행한 뒤, 이 테스트를 바로 다시 돌리세요.");
                System.out.println("        (다른 테스트를 먼저 돌리면 시드가 바뀌므로 AppServiceTest 는 시드 직후에 실행)");
                return;
            }
        } catch (Exception e) {
            System.out.println("[중단] DB 에 연결하지 못했습니다: " + e.getMessage());
            System.out.println("  MySQL 이 켜져 있는지, db.properties 가 맞는지 확인하세요.");
            return;
        }

        try {
            femaleFlow();
            maleFlow();
            blockedAccounts();
            signUpFlow();
            profileFlow();
            requestStateFlow();
        } catch (Exception e) {
            System.out.println("예상하지 못한 오류로 테스트를 끝까지 진행하지 못했습니다: " + e);
            e.printStackTrace();
            failCount++;
        }
        System.out.println();
        System.out.println("결과: 통과 " + passCount + "개 / 실패 " + failCount + "개");
    }

    /** 회원03(여성)가 선문대학교 → 천안터미널 호출 → 끝까지 */
    private static void femaleFlow() throws Exception {
        System.out.println("===== 1. 회원03 : 호출부터 평점·신고까지 =====");
        AppService app = new AppService();
        app.login("user03@sunmoon.test", "test1234");
        check("로그인", app.getSession().isLoggedIn());
        check("경고 문구 없음 (신고받은 적 없음)", app.getLoginNotice() == null);

        long requestId = app.requestRide("선문대학교", "천안터미널", 1);   // 별명으로 입력해도 찾아야 함
        check("호출 저장 (요청 " + requestId + ")", requestId > 0);

        List<CandidateView> candidates = app.previewCandidates();
        System.out.println("  후보 (점수 높은 순):");
        for (CandidateView c : candidates) {
            System.out.println("    " + c);
        }
        check("후보는 여성 3명 (회원06·회원09·회원05)", candidates.size() == 3 && allGender(candidates, "F"));
        check("평점 높은 회원06이 1등", "회원06".equals(candidates.get(0).getNickname()));
        check("평점 낮은 회원05이 꼴등", "회원05".equals(candidates.get(2).getNickname()));

        MatchView match = app.findMatch();
        System.out.println("  " + match);
        check("매칭 성공", match != null);
        check("매칭된 사람이 모두 여성", allRidersGender(match, "F"));
        check("상태: 매칭됨(수락 대기)", match.getStatus() == RideMatch.Status.PROPOSED);
        check("가상 회원(동승자)은 자동 수락", match.getPartners().stream().allMatch(MatchView.Rider::isAccepted));
        check("분담금 합계 = 총 요금",
                match.getRiders().stream().mapToInt(MatchView.Rider::getFareShare).sum() == match.getTotalFare());

        match = app.acceptMatch();
        check("내가 수락하면 탑승중", match.getStatus() == RideMatch.Status.CONFIRMED);
        try {
            app.getRideReceipt();
            check("하차 전에는 영수증 거절", false);
        } catch (AppException e) {
            check("하차 전에는 영수증 거절 (" + e.getMessage() + ")", true);
        }

        match = app.completeRide();
        check("완료 처리, 내 결제 금액 " + match.getMyFare() + "원", match.getStatus() == RideMatch.Status.COMPLETED
                && match.getMyFare() > 0);

        RideReceipt receipt = app.getRideReceipt();
        System.out.println("  " + receipt);
        check("영수증 내 몫 = 매칭 분담금", receipt.getMyFare() == match.getMyFare());
        check("영수증: 혼자 탈 때보다 절약", receipt.getSavedAmount() > 0
                && receipt.getSavedAmount() == receipt.getSoloFare() - receipt.getMyFare());

        MatchView.Rider partner = match.getPartners().get(0);
        check(partner.getNickname() + " 에게 평점 5점", app.rate(partner.getMemberId(), 5));
        check("평점 미선택(null)은 저장 안 함", !app.rate(partner.getMemberId(), null));
        check(partner.getNickname() + " 신고 저장", app.report(partner.getMemberId(), "통합 테스트 신고입니다."));
        MatchView.Rider partner2 = match.getPartners().get(1);
        check(partner2.getNickname() + " 신고 (사유: 불쾌한 언행)",
                app.report(partner2.getMemberId(), Report.Reason.ABUSE, "불쾌한 언행 및 매너 부족"));
        check("신고 사유가 ABUSE 로 저장됨",
                "ABUSE".equals(reportReason(match.getMatchId(), partner2.getMemberId())));
        try {
            app.rate(partner.getMemberId(), 4);
            check("같은 사람 두 번 평점은 거절", false);
        } catch (AppException e) {
            check("같은 사람 두 번 평점은 거절 (" + e.getMessage() + ")", true);
        }
        app.finishRide();
        check("끝나면 진행 중 정보 비움", app.getSession().getMatchId() == null);
    }

    /** 회원01(남성) 호출 → 남성 후보끼리만, 평점 순서 */
    private static void maleFlow() throws Exception {
        System.out.println("\n===== 2. 회원01 : 남성끼리만 매칭 =====");
        AppService app = new AppService();
        app.login("user01@sunmoon.test", "test1234");
        app.requestRide("선문대학교 정문 앞", "천안종합버스터미널 앞", 1);

        List<CandidateView> candidates = app.previewCandidates();
        for (CandidateView c : candidates) {
            System.out.println("    " + c);
        }
        check("후보는 남성 2명 (회원07·회원08)", candidates.size() == 2 && allGender(candidates, "M"));
        check("평점 높은 회원07이 1등", "회원07".equals(candidates.get(0).getNickname()));

        MatchView match = app.findMatch();
        System.out.println("  " + match);
        check("매칭된 사람이 모두 남성", match != null && allRidersGender(match, "M"));
    }

    /** 정지·탈퇴·위치 미동의·잘못된 장소 */
    private static void blockedAccounts() throws Exception {
        System.out.println("\n===== 3. 막혀야 하는 경우 =====");
        AppService app = new AppService();
        expectFail("정지 회원(회원02) 로그인", () -> app.login("user02@sunmoon.test", "test1234"), "정지");
        expectFail("탈퇴 회원(회원10) 로그인", () -> app.login("user10@sunmoon.test", "test1234"), "탈퇴");

        app.login("user04@sunmoon.test", "test1234");
        String notice = app.getLoginNotice();
        check("경고 대상(회원04) 로그인 시 안내: " + notice, notice != null);
        expectFail("없는 장소로 호출", () -> app.requestRide("부산역", "천안터미널", 1), "찾을 수 없습니다");
        expectFail("로그인 없이 호출", () -> new AppService().requestRide("선문대학교", "천안터미널", 1), "로그인");
    }

    /** 새 회원가입 → 동의 저장 → 바로 호출 가능 */
    private static void signUpFlow() throws Exception {
        System.out.println("\n===== 4. 회원가입 =====");
        AppService app = new AppService();
        String stamp = String.valueOf(System.currentTimeMillis() % 100000);
        String email = "new" + stamp + "@sunmoon.test";

        expectFail("위치정보 미동의 가입은 차단",
                () -> app.signUp(email, "abc12345", "abc12345", "신규" + stamp, "F", true, false), "동의");
        long id = app.signUp(email, "abc12345", "abc12345", "신규" + stamp, "F", true, true);
        check("동의 후 가입 성공 (회원 " + id + ")", id > 0);
        app.login(email, "abc12345");
        check("가입한 계정으로 로그인 후 바로 호출 가능 (위치정보 동의 저장됨)",
                app.requestRide("선문대학교", "천안터미널", 1) > 0);
    }

    /** 6단계: 동승 스타일 저장, 프로필 수정, 비밀번호 변경 */
    private static void profileFlow() throws Exception {
        System.out.println("\n===== 5. 프로필 =====");
        AppService app = new AppService();
        String stamp = String.valueOf(System.currentTimeMillis() % 100000);
        String email = "pf" + stamp + "@sunmoon.test";

        String tooLong = "가".repeat(101);
        expectFail("동승 스타일 101자 가입은 차단",
                () -> app.signUp(email, "abc12345", "abc12345", "프로필" + stamp, "M", tooLong, true, true), "100자");
        check("스타일 오류면 회원도 만들어지지 않음", memberDAO.findByEmail(email) == null);

        app.signUp(email, "abc12345", "abc12345", "프로필" + stamp, "M", "  조용히 가는 걸 좋아해요  ", true, true);
        app.login(email, "abc12345");
        Member me = app.getMyProfile();
        check("가입 때 쓴 동승 스타일 저장 (앞뒤 공백 제거): " + me.getRideStyle(),
                "조용히 가는 걸 좋아해요".equals(me.getRideStyle()));
        check("프로필 조회 결과에 비밀번호 해시 없음", me.getPasswordHash() == null);

        expectFail("다른 사람 닉네임(회원06)으로 변경", () -> app.updateProfile("회원06", "아무거나"), "이미 사용 중");
        expectFail("닉네임 1글자", () -> app.updateProfile("가", ""), "2~10자");
        check("내 닉네임 그대로 + 스타일만 변경",
                "음악 들으며 가요".equals(app.updateProfile("프로필" + stamp, "음악 들으며 가요").getRideStyle()));
        Member renamed = app.updateProfile("새이름" + stamp, "   ");
        check("닉네임 변경 + 스타일 비우면 null", renamed.getNickname().equals("새이름" + stamp)
                && renamed.getRideStyle() == null);
        check("세션의 닉네임도 바뀜", ("새이름" + stamp).equals(app.getSession().getMember().getNickname()));

        expectFail("현재 비밀번호 틀림", () -> app.changePassword("wrong999", "newpass12", "newpass12"), "현재 비밀번호");
        expectFail("새 비밀번호 확인 불일치", () -> app.changePassword("abc12345", "newpass12", "newpass13"), "일치");
        expectFail("새 비밀번호 규칙 위반(숫자 없음)", () -> app.changePassword("abc12345", "onlyletters", "onlyletters"),
                "영문과 숫자");
        app.changePassword("abc12345", "newpass12", "newpass12");
        expectFail("바꾼 뒤 옛 비밀번호로 로그인", () -> new AppService().login(email, "abc12345"), "올바르지");
        check("새 비밀번호로 로그인", new AppService().login(email, "newpass12") != null);
    }

    /** 8단계: 요청 만료, 다른 사람이 먼저 매칭한 경우, 로그아웃 시 호출 취소 */
    private static void requestStateFlow() throws Exception {
        System.out.println("\n===== 6. 요청 상태 (만료·먼저 매칭됨·로그아웃) =====");
        String stamp = String.valueOf(System.currentTimeMillis() % 100000);

        // (1) 만료: 출발 가능 시간이 지난 요청 → 만료 처리 → 매칭 찾기에서 안내
        AppService a = newMember("ex" + stamp, "만료" + stamp);
        long expiredId = a.requestRide("선문대학교", "천안아산역", 1);
        execute("UPDATE ride_request SET depart_from = NOW() - INTERVAL 40 MINUTE, "
                + "depart_until = NOW() - INTERVAL 10 MINUTE WHERE request_id = " + expiredId);
        check("만료 처리 1건 이상", a.expireOldRequests() >= 1);
        expectFail("만료된 요청으로 매칭 찾기", a::findMatch, "만료");
        check("만료되면 진행 중 호출 정보 비움", a.getSession().getRequestId() == null);

        // (2) 다른 사람이 먼저 나를 넣어 매칭: B 가 매칭을 찾으면 A 도 같은 매칭을 보게 된다
        AppService first = newMember("fa" + stamp, "먼저" + stamp);
        first.requestRide("선문대학교", "천안아산역", 1);
        AppService second = newMember("fb" + stamp, "나중" + stamp);
        second.requestRide("선문대학교", "천안아산역", 1);
        MatchView bySecond = second.findMatch();
        check("나중에 호출한 사람이 매칭 생성", bySecond != null);
        MatchView seenByFirst = first.findMatch();
        check("먼저 호출한 사람도 같은 매칭을 받음 (계속 '찾는 중' 에 머물지 않음)",
                seenByFirst != null && bySecond != null && seenByFirst.getMatchId() == bySecond.getMatchId());

        // (2-1) [9단계 버그 수정] 하차가 끝난 뒤에는 바로 다시 호출할 수 있어야 한다
        first.acceptMatch();
        MatchView riding = second.acceptMatch();
        check("두 사람 모두 수락 → 탑승중", riding.getStatus() == RideMatch.Status.CONFIRMED);
        first.completeRide();
        // [4주차 버그 수정] 먼저 내린 사람이 완료 처리한 뒤, 나중 사람이 [하차 완료]를 눌러도 결제로 넘어가야 한다
        MatchView secondDone = second.completeRide();
        check("나중에 하차를 누른 사람도 완료 처리 (오류 없이 결제 화면으로)",
                secondDone.getStatus() == RideMatch.Status.COMPLETED && secondDone.getMyFare() > 0);
        check("나중 사람도 영수증을 받을 수 있음", second.getRideReceipt().getMyFare() == secondDone.getMyFare());
        second.finishRide();
        first.finishRide();
        check("하차 직후 같은 시간대에 다시 호출 가능", first.requestRide("선문대학교", "천안역", 1) > 0);
        first.cancelRequest();

        // (2-2) [9단계 버그 수정] 상대가 거절하면 나는 다시 대기 → [다시 찾기] 로 이어서 찾는다
        AppService stay = newMember("st" + stamp, "남음" + stamp);
        stay.requestRide("선문대학교", "천안역", 1);
        AppService leave = newMember("lv" + stamp, "떠남" + stamp);
        leave.requestRide("선문대학교", "천안역", 1);
        MatchView pair = leave.findMatch();
        check("두 사람 매칭", pair != null && pair.getRiders().size() == 2);
        stay.findMatch();   // 남는 사람도 매칭을 받아 둔 상태
        leave.rejectMatch();
        MatchView cancelled = stay.getCurrentMatch();
        check("상대가 거절하면 매칭 취소로 보임", cancelled.getStatus() == RideMatch.Status.CANCELLED);
        MatchView again = stay.findMatch();
        check("다시 찾기: 취소된 매칭을 버리고 새로 찾음 (후보 없으면 null)",
                again == null && stay.getSession().getMatchId() == null
                        && "WAITING".equals(queryString("SELECT status FROM ride_request WHERE request_id = "
                        + stay.getSession().getRequestId())));
        stay.cancelRequest();

        // (2-3) [4주차 버그 수정] 일행 인원: "2명" 으로 호출하면 카드는 2줄이어도 실제 탑승은 3명,
        //       요금은 사람 수에 비례해야 한다 (예전에는 2명 일행과 혼자 탄 사람이 같은 금액을 냈다)
        AppService group = newMember("gp" + stamp, "일행" + stamp);
        group.requestRide("선문대학교", "천안아산역", 2);
        AppService single = newMember("sg" + stamp, "혼자" + stamp);
        single.requestRide("선문대학교", "천안아산역", 1);
        MatchView party = single.findMatch();
        int groupFare = 0;
        int singleFare = 0;
        for (MatchView.Rider r : party.getRiders()) {
            if (r.getPassengerCount() == 2) groupFare = r.getFareShare();
            else singleFare = r.getFareShare();
        }
        check("카드는 요청 2건(2줄), 실제 탑승은 3명",
                party.getRiders().size() == 2 && party.getTotalPassengers() == 3);
        check("2명 일행이 혼자 탄 사람의 약 2배를 냄 (같은 출발지·목적지)",
                Math.abs(groupFare - 2 * singleFare) <= 20 && groupFare + singleFare == party.getTotalFare());
        single.rejectMatch();
        group.cancelRequest();

        // (3) 로그아웃하면 대기 중인 호출 취소
        AppService c = newMember("lo" + stamp, "로그" + stamp);
        long waitingId = c.requestRide("선문대학교", "천안역", 1);
        c.logout();
        check("로그아웃하면 대기 중 호출은 CANCELLED", "CANCELLED".equals(queryString(
                "SELECT status FROM ride_request WHERE request_id = " + waitingId)));
    }

    /** 테스트용 남성 회원을 만들고 로그인한 AppService 를 돌려준다 */
    private static AppService newMember(String id, String nickname) throws Exception {
        AppService app = new AppService();
        app.signUp(id + "@sunmoon.test", "abc12345", "abc12345", nickname, "M", true, true);
        app.login(id + "@sunmoon.test", "abc12345");
        return app;
    }

    private static void execute(String sql) throws Exception {
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    /**
     * 시드 직후 상태인지 확인한다. 문제가 없으면 null, 있으면 이유를 돌려준다.
     *  - 시드의 대기 호출 20~24번(회원06·회원05·회원09·회원07·회원08)이 아직 WAITING 이고 시간이 남아 있어야 한다.
     *  - 시드에 없는 대기 호출(다른 테스트가 만든 것)이 없어야 한다. 있으면 후보로 끼어들어 결과가 달라진다.
     */
    private static String checkSeedState() throws Exception {
        String seedWaiting = queryString("SELECT COUNT(*) FROM ride_request "
                + "WHERE request_id BETWEEN 20 AND 24 AND status = 'WAITING' AND depart_until > NOW()");
        if (!"5".equals(seedWaiting)) {
            return "시드의 대기 호출 5건 중 " + seedWaiting + "건만 남아 있습니다 "
                    + "(이미 다른 테스트에서 매칭되었거나, 시드를 넣은 지 6시간이 지나 만료됨).";
        }
        String extraWaiting = queryString("SELECT COUNT(*) FROM ride_request "
                + "WHERE status = 'WAITING' AND request_id NOT BETWEEN 20 AND 25");
        if (!"0".equals(extraWaiting)) {
            return "시드에 없는 대기 호출이 " + extraWaiting + "건 있습니다 (다른 테스트나 앱 실행으로 생긴 호출).";
        }
        return null;
    }

    private static String queryString(String sql) throws Exception {
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    // ------------------------------------------------------------------

    /** 신고 사유를 DB 에서 직접 읽어 확인 */
    private static String reportReason(long matchId, long reportedId) throws Exception {
        String sql = "SELECT reason FROM report WHERE match_id = ? AND reported_id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, matchId);
            ps.setLong(2, reportedId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static boolean allGender(List<CandidateView> list, String gender) throws Exception {
        for (CandidateView c : list) {
            if (!gender.equals(memberDAO.findById(c.getMemberId()).getGender())) {
                return false;
            }
        }
        return true;
    }

    private static boolean allRidersGender(MatchView match, String gender) throws Exception {
        for (MatchView.Rider r : match.getRiders()) {
            Member m = memberDAO.findById(r.getMemberId());
            if (!gender.equals(m.getGender())) {
                return false;
            }
        }
        return true;
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    /** 실패해야 하는 동작: AppException 이 나고, 메시지에 keyword 가 들어 있으면 통과 */
    private static void expectFail(String name, Action action, String keyword) {
        try {
            action.run();
            check(name + " (막히지 않음!)", false);
        } catch (AppException e) {
            check(name + " → " + e.getMessage(), e.getMessage().contains(keyword));
        } catch (Exception e) {
            check(name + " (다른 오류: " + e + ")", false);
        }
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "[통과] " : "[실패] ") + name);
        if (ok) {
            passCount++;
        } else {
            failCount++;
        }
    }
}
