package taxi;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import taxi.algorithm.ScoreBasedMatcher;
import taxi.dao.FavoritePlaceDAO;
import taxi.dao.MemberDAO;
import taxi.dao.RideMatchDAO;
import taxi.dao.RideRequestDAO;
import taxi.model.FavoritePlace;
import taxi.model.MatchMember;
import taxi.model.Member;
import taxi.model.RideMatch;
import taxi.model.RideRequest;

/**
 * 4주차 추가 기능 확인용 main. (week4_migration.sql 또는 integration_seed.sql 을 먼저 실행해 둘 것)
 *
 *  2번  member_type     : 가입 기본값 USER, 관리자 지정, 조회 시 enum 으로 읽히는지
 *  3·11 동승인원·선호   : 입력 검사, 후보 검색에서 희망 인원 반영, 매칭 저장 검사, 상대 선호 표출
 *  4번  favorite_place  : 5개까지 저장, 6번째 거부, 별칭 중복 거부, 남의 것 삭제 불가, 삭제 후 다시 추가 가능
 *
 * 실행할 때마다 새 가상 회원(is_virtual = 1)을 만들어 쓰므로 여러 번 돌려도 된다.
 * 마지막 줄이 "결과: 통과 N개 / 실패 0개" 이면 정상.
 */
public class Week4FeatureTest {

    private static final MemberDAO memberDAO = new MemberDAO();
    private static final RideRequestDAO requestDAO = new RideRequestDAO();
    private static final RideMatchDAO matchDAO = new RideMatchDAO();
    private static final FavoritePlaceDAO favoriteDAO = new FavoritePlaceDAO();

    private static int pass = 0;
    private static int fail = 0;

    /** 예외가 날 수 있는 테스트 코드를 람다로 넘기기 위한 작은 인터페이스 */
    private interface Action {
        void run() throws Exception;
    }

    public static void main(String[] args) throws SQLException {
        long stamp = System.currentTimeMillis() % 1_000_000_000L;   // 이메일·닉네임이 겹치지 않게

        testMemberType(stamp);
        testRideColumns(stamp);
        testFavoritePlace(stamp);

        System.out.println();
        System.out.println("결과: 통과 " + pass + "개 / 실패 " + fail + "개");
    }

    // =================================================================
    // 2. member_type
    // =================================================================
    private static void testMemberType(long stamp) throws SQLException {
        System.out.println("=== 2. member_type ===");
        long id = createVirtualMember("t" + stamp, "M");

        Member m = memberDAO.findById(id);
        check("가입 기본값은 USER", m.getMemberType() == Member.Type.USER && !m.isAdmin());
        check("isAdmin(id) = false", !memberDAO.isAdmin(id));

        check("관리자로 변경 성공", memberDAO.updateMemberType(id, Member.Type.ADMIN));
        m = memberDAO.findById(id);
        check("다시 읽으면 ADMIN", m.getMemberType() == Member.Type.ADMIN && m.isAdmin());
        check("isAdmin(id) = true", memberDAO.isAdmin(id));
        check("없는 회원 변경은 false", !memberDAO.updateMemberType(-1, Member.Type.ADMIN));
    }

    // =================================================================
    // 3·11. 동승인원(desired_riders) + 탑승 선호 유형(ride_pref)
    // =================================================================
    private static void testRideColumns(long stamp) throws SQLException {
        System.out.println("=== 3·11. 동승인원 / 탑승 선호 유형 ===");
        long a = createVirtualMember("ra" + stamp, "F");
        long b = createVirtualMember("rb" + stamp, "F");
        long c = createVirtualMember("rc" + stamp, "F");
        LocalDateTime base = LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0);

        // (1) 입력 검사
        expectFail("동승인원 1인 거부", () -> requestDAO.insert(newRequest(a, 1, 1, RideRequest.RidePref.ANY, base)));
        expectFail("동승인원 5인 거부", () -> requestDAO.insert(newRequest(a, 1, 5, RideRequest.RidePref.ANY, base)));
        expectFail("일행 2명 + 2인 희망 거부", () -> requestDAO.insert(newRequest(a, 2, 2, RideRequest.RidePref.ANY, base)));
        expectFail("선호 유형 null 거부", () -> requestDAO.insert(newRequest(a, 1, 2, null, base)));

        // (2) 정상 저장 + 다시 읽기
        //   A : 1명, 2인 희망, 조용히 / B : 1명, 4인 희망, 대화 OK / C : 2명, 4인 희망, 상관없음
        RideRequest ra = newRequest(a, 1, 2, RideRequest.RidePref.QUIET, base);
        RideRequest rb = newRequest(b, 1, 4, RideRequest.RidePref.TALK, base);
        RideRequest rc = newRequest(c, 2, 4, RideRequest.RidePref.ANY, base);
        requestDAO.insert(ra);
        requestDAO.insert(rb);
        requestDAO.insert(rc);
        RideRequest readA = requestDAO.findById(ra.getRequestId());
        check("저장 후 다시 읽기 (2인, QUIET)",
                readA.getDesiredRiders() == 2 && readA.getRidePref() == RideRequest.RidePref.QUIET);

        // (3) 후보 검색 : A 는 2인만 원하므로 1명짜리 B 만 후보, 2명짜리 C 는 빠져야 함
        List<RideRequest> candA = requestDAO.findCandidates(ra.getRequestId());
        check("A(2인 희망) 후보에 B 있음", containsRequest(candA, rb.getRequestId()));
        check("A(2인 희망) 후보에 C(2명) 없음", !containsRequest(candA, rc.getRequestId()));
        // B 는 4인 희망 → C(2명)와 합쳐 3명이므로 후보, A 는 A 쪽이 2인이라 합계 2명 OK → 후보
        List<RideRequest> candB = requestDAO.findCandidates(rb.getRequestId());
        check("B(4인 희망) 후보에 A, C 모두 있음",
                containsRequest(candB, ra.getRequestId()) && containsRequest(candB, rc.getRequestId()));

        // (4) 매칭 저장 검사 : A(2인 희망) + B + C = 4명 → A 의 희망 인원 초과로 거부돼야 함
        expectFail("매칭 저장 시 희망 인원 초과 거부", () -> matchDAO.createMatch(newMatch(9000),
                List.of(mm(ra, 1, 1, 3000), mm(rb, 2, 2, 3000), mm(rc, 3, 3, 3000))));

        // (5) A + B 정상 매칭 → 매칭 결과 화면(MatchView)이 읽는 선호 유형이 그대로 저장돼 있는지
        long matchId = matchDAO.createMatch(newMatch(9000), List.of(mm(ra, 1, 1, 4400), mm(rb, 2, 2, 4600)));
        check("A+B 매칭 저장 (match_id=" + matchId + ")", matchId > 0);
        check("매칭 후 B 의 선호 = 대화해도 좋아요",
                requestDAO.findById(rb.getRequestId()).getRidePref() == RideRequest.RidePref.TALK);

        // (6) 알고리즘도 동승인원을 지키는지 : 2인 희망자 1명 + 4인 희망자 3명 → 2인 희망자가 든 그룹은 2명 이하
        testMatcherGroupSize();

        requestDAO.cancel(rc.getRequestId());   // 다음 실행에 방해되지 않게 C 요청은 취소
    }

    /** ScoreBasedMatcher 가 maxGroupSize(동승인원)를 넘는 그룹을 만들지 않는지 (DB 불필요) */
    private static void testMatcherGroupSize() {
        ScoreBasedMatcher matcher = new ScoreBasedMatcher();
        ScoreBasedMatcher.LatLng origin = new ScoreBasedMatcher.LatLng(36.7990, 127.0750);
        ScoreBasedMatcher.LatLng dest = new ScoreBasedMatcher.LatLng(36.8197, 127.1563);
        long now = System.currentTimeMillis();
        List<ScoreBasedMatcher.UserRequest> queue = List.of(
                // 가장 오래 기다린 사람(기준)이 2인 희망
                new ScoreBasedMatcher.UserRequest("two", "선문대", origin, "터미널", dest, 1.3, 1, now - 60_000, 4.0, false, 2),
                new ScoreBasedMatcher.UserRequest("x1", "선문대", origin, "터미널", dest, 1.3, 1, now - 50_000, 4.0, false, 4),
                new ScoreBasedMatcher.UserRequest("x2", "선문대", origin, "터미널", dest, 1.3, 1, now - 40_000, 4.0, false, 4),
                new ScoreBasedMatcher.UserRequest("x3", "선문대", origin, "터미널", dest, 1.3, 1, now - 30_000, 4.0, false, 4));
        boolean ok = true;
        boolean foundTwo = false;
        for (ScoreBasedMatcher.MatchResult res : matcher.match(queue)) {
            boolean hasTwo = false;
            for (ScoreBasedMatcher.UserRequest u : res.users) {
                hasTwo |= u.userId.equals("two");
            }
            if (hasTwo) {
                foundTwo = true;
                ok &= res.users.size() <= 2;
                System.out.println("    2인 희망자가 든 그룹 인원 = " + res.users.size());
            }
        }
        check("알고리즘: 2인 희망자는 2명 그룹으로만 매칭", foundTwo && ok);
    }

    // =================================================================
    // 4. favorite_place (최대 5개)
    // =================================================================
    private static void testFavoritePlace(long stamp) throws SQLException {
        System.out.println("=== 4. favorite_place ===");
        long me = createVirtualMember("f" + stamp, "M");
        long other = createVirtualMember("g" + stamp, "M");

        String[] aliases = {"집", "학교", "천안역", "터미널", "알바"};
        long firstId = 0;
        for (int i = 0; i < aliases.length; i++) {
            long id = favoriteDAO.insert(new FavoritePlace(me, aliases[i], "테스트 구역 " + (i + 1),
                    36.80 + i * 0.001, 127.07 + i * 0.001));
            if (i == 0) {
                firstId = id;
            }
        }
        check("5개까지 저장됨", favoriteDAO.countByMemberId(me) == 5);

        expectFail("6번째 저장 거부", () -> favoriteDAO.insert(new FavoritePlace(me, "카페", "테스트 구역 6", 36.81, 127.08)));
        check("거부 후에도 5개 그대로", favoriteDAO.countByMemberId(me) == 5);

        // 다른 회원은 내 개수와 상관없이 저장 가능 (개수는 회원별)
        favoriteDAO.insert(new FavoritePlace(other, "집", "다른 사람 집 앞", 36.79, 127.06));
        check("다른 회원은 같은 별칭 '집'도 저장 가능", favoriteDAO.countByMemberId(other) == 1);

        final long targetId = firstId;
        check("남의 즐겨찾기는 삭제 안 됨", !favoriteDAO.delete(targetId, other));
        check("내 즐겨찾기 삭제", favoriteDAO.delete(targetId, me));
        check("삭제 후 4개", favoriteDAO.countByMemberId(me) == 4);

        expectFail("별칭 중복 거부 ('학교')", () -> favoriteDAO.insert(new FavoritePlace(me, "학교", "다른 곳", 36.82, 127.09)));
        expectFail("빈 별칭 거부", () -> favoriteDAO.insert(new FavoritePlace(me, "  ", "어딘가", 36.82, 127.09)));
        expectFail("좌표 범위 밖 거부", () -> favoriteDAO.insert(new FavoritePlace(me, "이상한곳", "어딘가", 95.0, 127.09)));

        favoriteDAO.insert(new FavoritePlace(me, "카페", "테스트 구역 6", 36.81, 127.08));
        check("한 자리 비면 다시 추가 가능 (5개)", favoriteDAO.countByMemberId(me) == 5);
        System.out.println("    목록: " + favoriteDAO.findByMemberId(me));
    }

    // =================================================================
    // 도우미
    // =================================================================

    /** 위치정보 동의까지 마친 가상 회원을 만든다. (합승 요청은 위치정보 동의가 있어야 가능) */
    private static long createVirtualMember(String key, String gender) throws SQLException {
        Member m = new Member();
        m.setEmail(key + "@week4.test");
        m.setPasswordHash("test-only-hash");   // 로그인하지 않는 테스트 회원이라 실제 해시가 아니어도 된다
        m.setNickname("w4" + key);
        m.setGender(gender);
        m.setVirtual(true);
        long id = memberDAO.insert(m);
        memberDAO.agreeLocation(id);
        return id;
    }

    /** 선문대 → 천안역 요청 (출발지·목적지·시간이 같아서 인원·희망 인원만 결과에 영향을 준다) */
    private static RideRequest newRequest(long memberId, int pax, int desired, RideRequest.RidePref pref,
                                          LocalDateTime from) {
        RideRequest r = new RideRequest();
        r.setMemberId(memberId);
        r.setOriginName("선문대 정문 앞");
        r.setOriginLat(36.7990);
        r.setOriginLng(127.0750);
        r.setDestName("천안역 동부광장 앞");
        r.setDestLat(36.8095);
        r.setDestLng(127.1462);
        r.setPassengerCount(pax);
        r.setDesiredRiders(desired);
        r.setRidePref(pref);
        r.setDepartFrom(from);
        r.setDepartUntil(from.plusMinutes(20));
        return r;
    }

    private static RideMatch newMatch(int totalFare) {
        RideMatch m = new RideMatch();
        m.setMatchScore(80.0);
        m.setTotalDistanceM(8000);
        m.setTotalFare(totalFare);
        return m;
    }

    private static MatchMember mm(RideRequest r, int pickup, int dropoff, int fare) {
        MatchMember x = new MatchMember();
        x.setRequestId(r.getRequestId());
        x.setPickupOrder(pickup);
        x.setDropoffOrder(dropoff);
        x.setOwnDistanceM(7600);
        x.setDetourM(0);
        x.setMatchScore(80.0);
        x.setFareShare(fare);
        return x;
    }

    private static boolean containsRequest(List<RideRequest> list, long requestId) {
        for (RideRequest r : list) {
            if (r.getRequestId() == requestId) {
                return true;
            }
        }
        return false;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
            System.out.println("[통과] " + name);
        } else {
            fail++;
            System.out.println("[실패] " + name);
        }
    }

    /** 예외가 나야 정상인 경우. 예외 메시지(화면에 보일 문구)도 함께 출력한다. */
    private static void expectFail(String name, Action action) {
        try {
            action.run();
            fail++;
            System.out.println("[실패] " + name + " : 막혀야 하는데 통과함");
        } catch (Exception e) {
            pass++;
            System.out.println("[통과] " + name + " → " + e.getMessage());
        }
    }
}
