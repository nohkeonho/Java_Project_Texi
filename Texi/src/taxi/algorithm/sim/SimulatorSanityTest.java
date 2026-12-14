package taxi.algorithm.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import taxi.algorithm.RuleBasedMatcher;
import taxi.algorithm.ScoreBasedMatcher;
import taxi.algorithm.ScoreBasedMatcher.MatchResult;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;

/**
 * 시뮬레이터가 "규칙을 어기지 않고" 돌았는지 확인하는 테스트. (DB 필요 없음)
 * 결과표의 숫자를 믿으려면, 숫자를 만든 과정이 앱의 규칙대로였는지부터 확인해야 한다.
 *
 *  - 같은 seed 면 같은 가상 사용자
 *  - 한 사람이 두 번 매칭되지 않음
 *  - 그룹은 같은 성별·같은 목적지·정원 4명 이하
 *  - 규칙 기반: 기준 사람에서 1.5km, 5분 이내만
 *  - 점수 기반: 모든 사람의 우회율 1.3 이하
 */
public class SimulatorSanityTest {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        long start = 1_800_000_000_000L;
        ScoreBasedMatcher calc = new ScoreBasedMatcher();

        List<VirtualUser> a = new VirtualUserGenerator(7).generate(start, 120, 80);
        List<VirtualUser> b = new VirtualUserGenerator(7).generate(start, 120, 80);
        check("같은 seed → 같은 사용자 (" + a.size() + "명)", a.size() == b.size()
                && a.get(a.size() - 1).request.origin.lat == b.get(b.size() - 1).request.origin.lat);

        Map<String, VirtualUser> byId = new HashMap<>();
        for (VirtualUser u : a) {
            byId.put(u.id(), u);
        }

        RuleBasedMatcher rule = new RuleBasedMatcher();
        ScoreBasedMatcher score = new ScoreBasedMatcher();
        String[] names = {"규칙 기반", "점수 기반"};
        MatchingStrategy[] strategies = {rule::match, score::match};

        for (int m = 0; m < 2; m++) {
            // 매칭 결과를 옆에서 모아 두는 "감싸기" 전략 (시뮬레이터는 그대로 두고 결과만 엿본다)
            List<MatchResult> seen = new ArrayList<>();
            MatchingStrategy inner = strategies[m];
            MatchingStrategy recording = (queue, now) -> {
                List<MatchResult> r = inner.match(queue, now);
                seen.addAll(r);
                return r;
            };
            SimulationResult result = new MatchingSimulator().run(a, recording);

            Set<String> matchedIds = new HashSet<>();
            boolean noDuplicate = true;
            boolean rulesOk = true;
            boolean detourOk = true;
            for (MatchResult g : seen) {
                int passengers = 0;
                UserRequest anchor = g.users.get(0);
                for (UserRequest u : g.users) {
                    noDuplicate &= matchedIds.add(u.userId);
                    passengers += u.passengerCount;
                    rulesOk &= byId.get(u.userId).gender.equals(byId.get(anchor.userId).gender);
                    rulesOk &= u.destinationName.equals(anchor.destinationName);
                    if (m == 0) {   // 규칙 기반: 반경 + 시간창
                        rulesOk &= calc.calculateDistanceKm(anchor.origin, u.origin) <= RuleBasedMatcher.PICKUP_RADIUS_KM;
                        rulesOk &= Math.abs(u.requestTimeMillis - anchor.requestTimeMillis)
                                <= RuleBasedMatcher.DEFAULT_TIME_WINDOW_MILLIS;
                    } else {        // 점수 기반: 개인 허용 우회율
                        detourOk &= g.personalDetourRatios.get(u.userId) <= u.maxDetourRatio + 1e-9;
                    }
                }
                rulesOk &= passengers <= 4 && g.users.size() >= 2;
            }
            System.out.println("[" + names[m] + "] 그룹 " + seen.size() + "개, 매칭 " + result.matchedRequests
                    + " / " + result.totalRequests + "건");
            check(names[m] + ": 한 사람이 두 번 매칭되지 않음", noDuplicate);
            check(names[m] + ": 기록된 매칭 수 = 그룹에 들어간 사람 수",
                    result.matchedRequests == matchedIds.size() && result.groups == seen.size());
            check(names[m] + ": 같은 성별·같은 목적지·정원 4명 이하"
                    + (m == 0 ? "·반경 1.5km·시간창 5분" : ""), rulesOk);
            if (m == 1) {
                check(names[m] + ": 모든 사람 우회율 1.3 이하", detourOk);
            }
            check(names[m] + ": 요금 절감률은 0~100% 사이",
                    result.savingMatched() >= 0 && result.savingMatched() <= 1);
        }

        System.out.println();
        System.out.println("결과: 통과 " + pass + "개 / 실패 " + fail + "개");
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "[통과] " : "[실패] ") + name);
        if (ok) {
            pass++;
        } else {
            fail++;
        }
    }
}
