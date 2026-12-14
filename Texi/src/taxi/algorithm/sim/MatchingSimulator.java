package taxi.algorithm.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import taxi.algorithm.ScoreBasedMatcher;
import taxi.algorithm.ScoreBasedMatcher.MatchResult;
import taxi.algorithm.ScoreBasedMatcher.StopType;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;
import taxi.algorithm.ScoreBasedMatcher.Waypoint;

/**
 * 시간 흐름 시뮬레이터 (계획서 3주차 알고리즘: "시뮬레이터로 규칙 기반 대 점수 기반 비교")
 *
 * 시계를 30초씩 움직이면서
 *  1) 그 사이 호출한 가상 사용자를 대기열에 넣고
 *  2) 같은 성별끼리 나눠서 매칭 방식(규칙/점수)에 대기열을 넘기고   ← 앱의 "동성만 합승" 규칙
 *  3) 매칭된 사람은 대기열에서 빼면서 지표를 기록하고
 *  4) 최대 대기 시간(10분)이 지난 사람은 "매칭 실패" 로 뺀다.
 *
 * 앱(AppService)도 호출 후 몇 초마다 다시 매칭을 시도하므로, 그 흐름을 시간 단위로 흉내 낸 것이다.
 */
public class MatchingSimulator {

    public static final int TICK_SECONDS = 30;
    public static final int MAX_WAIT_MINUTES = 10;   // 가정: 10분 동안 못 찾으면 혼자 탄다

    private final ScoreBasedMatcher calc = new ScoreBasedMatcher();   // 거리·요금 계산 (두 방식 공통)

    public SimulationResult run(List<VirtualUser> users, MatchingStrategy strategy) {
        SimulationResult r = new SimulationResult();
        r.totalRequests = users.size();
        if (users.isEmpty()) {
            return r;
        }

        Map<String, VirtualUser> byId = new HashMap<>();
        for (VirtualUser u : users) {
            byId.put(u.id(), u);
        }
        List<VirtualUser> pending = new ArrayList<>(users);   // 아직 호출 전 (시간순)
        pending.sort((a, b) -> Long.compare(a.request.requestTimeMillis, b.request.requestTimeMillis));
        List<VirtualUser> waiting = new ArrayList<>();

        long start = pending.get(0).request.requestTimeMillis;
        long end = pending.get(pending.size() - 1).request.requestTimeMillis + MAX_WAIT_MINUTES * 60_000L;
        long maxWaitMillis = MAX_WAIT_MINUTES * 60_000L;

        for (long now = start; now <= end + TICK_SECONDS * 1000L; now += TICK_SECONDS * 1000L) {
            // 1) 새 호출을 대기열로
            Iterator<VirtualUser> it = pending.iterator();
            while (it.hasNext()) {
                VirtualUser u = it.next();
                if (u.request.requestTimeMillis > now) {
                    break;
                }
                waiting.add(u);
                it.remove();
            }

            // 2) 성별마다 매칭
            for (String gender : new String[]{"M", "F"}) {
                List<UserRequest> pool = new ArrayList<>();
                for (VirtualUser u : waiting) {
                    if (u.gender.equals(gender)) {
                        pool.add(u.request);
                    }
                }
                if (pool.size() < 2) {
                    continue;
                }
                for (MatchResult m : strategy.match(pool, now)) {
                    record(r, m, now);
                    for (UserRequest matched : m.users) {
                        waiting.remove(byId.get(matched.userId));
                    }
                }
            }

            // 4) 너무 오래 기다린 사람은 포기 (매칭 실패로 남는다)
            final long t = now;
            waiting.removeIf(u -> t - u.request.requestTimeMillis >= maxWaitMillis);
        }
        return r;
    }

    /** 매칭된 그룹 하나의 지표를 더한다 */
    private void record(SimulationResult r, MatchResult m, long now) {
        r.groups++;
        int passengers = 0;
        for (UserRequest u : m.users) {
            passengers += u.passengerCount;
            double solo = calc.calculateDistanceKm(u.origin, u.destination);
            double ride = rideDistanceKm(m.route, u.userId);
            int soloFare = calc.estimateTaxiFare(solo);
            int paid = m.fareSplit.getOrDefault(u.userId, soloFare);

            r.matchedRequests++;
            r.sumWaitMin += (now - u.requestTimeMillis) / 60_000.0;
            r.sumDetourKm += Math.max(0, ride - solo);
            double detourRatio = solo > 0 ? Math.max(0, ride / solo - 1) : 0;
            r.sumDetourRatio += detourRatio;
            if (detourRatio > 0.30 + 1e-9) {
                r.overDetourLimit++;
            }
            r.sumSavingMatched += soloFare > 0 ? 1.0 - (double) paid / soloFare : 0;
        }
        r.sumGroupPassengers += passengers;
    }

    /** 경로(탑승 순서)에서 이 사람이 탄 지점부터 목적지까지 이동한 거리 */
    private double rideDistanceKm(List<Waypoint> route, String userId) {
        double d = 0;
        boolean onBoard = false;
        for (int i = 0; i + 1 < route.size(); i++) {
            Waypoint w = route.get(i);
            if (w.type == StopType.PICKUP && w.userId.equals(userId)) {
                onBoard = true;
            }
            if (onBoard) {
                d += calc.calculateDistanceKm(w.location, route.get(i + 1).location);
            }
        }
        return d;
    }
}
