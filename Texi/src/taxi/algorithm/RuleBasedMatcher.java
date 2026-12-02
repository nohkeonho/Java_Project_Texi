package taxi.algorithm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import taxi.algorithm.ScoreBasedMatcher.MatchResult;
import taxi.algorithm.ScoreBasedMatcher.StopType;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;
import taxi.algorithm.ScoreBasedMatcher.Waypoint;

/**
 * 규칙 기반 매칭 (계획서 1~2주차: "반경 + 시간창" 규칙 기반 매칭)
 *
 * 성능 비교에서 점수 기반 매칭(ScoreBasedMatcher)의 "비교 대상" 으로 쓴다.
 * 점수를 계산하지 않고, 정해진 규칙에 맞으면 "먼저 호출한 사람부터" 묶는다.
 *
 * [규칙]
 *  1) 목적지가 같을 것 (이름이 같거나 좌표가 50m 이내) - 점수 기반과 같음
 *  2) 출발지가 기준 사람(가장 먼저 호출한 사람)에서 1.5km 이내 (반경)
 *  3) 호출 시각이 기준 사람과 5분 이내 (시간창, 생성자로 바꿀 수 있음)
 *  4) 정원 4명 이내
 *  → 조건을 만족하는 사람을 호출 순서대로 채운다. (더 나은 조합이 있는지 따지지 않음)
 *
 * [점수 기반과 다른 점]
 *  - 우회율(maxDetourRatio) 검사를 하지 않는다 → 많이 돌아가는 사람이 생길 수 있다.
 *  - 태우는 순서도 호출 순서 그대로다 → 경로를 최적화하지 않는다.
 *  - 요금 계산·분담은 비교를 공정하게 하려고 점수 기반과 같은 함수를 쓴다. (매칭 방식만 다르게)
 */
public class RuleBasedMatcher {

    public static final double PICKUP_RADIUS_KM = 1.5;
    public static final long DEFAULT_TIME_WINDOW_MILLIS = 5 * 60 * 1000L;   // 기본 5분
    private static final int MAX_TAXI_CAPACITY = 4;
    private static final double SAME_DESTINATION_TOLERANCE_KM = 0.05;

    // 거리·요금 계산은 점수 기반 매칭의 공개 메서드를 그대로 빌려 쓴다 (같은 계산식으로 비교하기 위해)
    private final ScoreBasedMatcher calc = new ScoreBasedMatcher();
    private final long timeWindowMillis;

    public RuleBasedMatcher() {
        this(DEFAULT_TIME_WINDOW_MILLIS);
    }

    /**
     * @param timeWindowMillis 시간창: 기준 사람과 호출 시각이 이만큼 이내인 사람만 묶는다.
     *                         성능 비교에서 이 값에 따라 결과가 크게 달라져서 바꿀 수 있게 했다.
     */
    public RuleBasedMatcher(long timeWindowMillis) {
        this.timeWindowMillis = timeWindowMillis;
    }

    /**
     * 대기 중인 요청들을 규칙에 따라 묶는다.
     * 결과 형식(MatchResult)은 점수 기반과 같게 맞춰서, 시뮬레이터가 두 방식을 똑같이 다룰 수 있게 했다.
     */
    public List<MatchResult> match(List<UserRequest> queue, long currentTimeMillis) {
        List<MatchResult> results = new ArrayList<>();

        // 제한된 회원 제외, 먼저 호출한 순서대로
        List<UserRequest> unmatched = new ArrayList<>();
        for (UserRequest u : queue) {
            if (!u.isRestricted) {
                unmatched.add(u);
            }
        }
        unmatched.sort(Comparator.comparingLong(u -> u.requestTimeMillis));

        while (unmatched.size() >= 2) {
            UserRequest anchor = unmatched.remove(0);   // 가장 오래 기다린 사람이 기준
            List<UserRequest> group = new ArrayList<>();
            group.add(anchor);
            int passengers = anchor.passengerCount;

            // 호출 순서대로 보면서 규칙에 맞으면 바로 태운다 (먼저 온 사람 우선)
            for (int i = 0; i < unmatched.size() && passengers < MAX_TAXI_CAPACITY; ) {
                UserRequest c = unmatched.get(i);
                boolean ok = passengers + c.passengerCount <= MAX_TAXI_CAPACITY
                        && isSameDestination(anchor, c)
                        && calc.calculateDistanceKm(anchor.origin, c.origin) <= PICKUP_RADIUS_KM
                        && Math.abs(c.requestTimeMillis - anchor.requestTimeMillis) <= timeWindowMillis;
                if (ok) {
                    group.add(c);
                    passengers += c.passengerCount;
                    unmatched.remove(i);   // 지웠으므로 i 는 그대로 (다음 사람이 i 자리로 당겨짐)
                } else {
                    i++;
                }
            }

            if (group.size() >= 2) {
                results.add(buildResult(group));
            }
        }
        return results;
    }

    /** 호출 순서대로 태우고 목적지로 가는 경로, 요금, 분담금, 개인별 우회율을 만든다. */
    private MatchResult buildResult(List<UserRequest> group) {
        List<Waypoint> route = new ArrayList<>();
        for (UserRequest u : group) {
            route.add(new Waypoint(u.userId, StopType.PICKUP, u.originName, u.origin));
        }
        UserRequest first = group.get(0);
        route.add(new Waypoint("ALL", StopType.DROPOFF, first.destinationName, first.destination));

        double total = 0.0;
        for (int i = 0; i + 1 < route.size(); i++) {
            total += calc.calculateDistanceKm(route.get(i).location, route.get(i + 1).location);
        }
        int totalFare = calc.estimateTaxiFare(total);
        Map<String, Integer> fareSplit = calc.calculateProportionalFare(group, totalFare);

        Map<String, Double> detourRatios = new LinkedHashMap<>();
        for (UserRequest u : group) {
            double solo = calc.calculateDistanceKm(u.origin, u.destination);
            double ride = rideDistanceKm(route, u.userId);
            detourRatios.put(u.userId, solo > 0 ? Math.round(ride / solo * 100.0) / 100.0 : 1.0);
        }
        return new MatchResult(UUID.randomUUID().toString().substring(0, 8), first.destinationName, group, route,
                Math.round(total * 100.0) / 100.0, totalFare, fareSplit, detourRatios, 0.0);
    }

    /** 경로에서 이 사람이 탄 지점부터 목적지까지 실제로 이동한 거리 */
    private double rideDistanceKm(List<Waypoint> route, String userId) {
        double d = 0.0;
        boolean onBoard = false;
        for (int i = 0; i + 1 < route.size(); i++) {
            if (route.get(i).userId.equals(userId)) {
                onBoard = true;
            }
            if (onBoard) {
                d += calc.calculateDistanceKm(route.get(i).location, route.get(i + 1).location);
            }
        }
        return d;
    }

    private boolean isSameDestination(UserRequest a, UserRequest b) {
        if (a.destinationName != null && b.destinationName != null
                && a.destinationName.replaceAll("\\s+", "").equalsIgnoreCase(b.destinationName.replaceAll("\\s+", ""))) {
            return true;
        }
        // 직선거리 (도로 보정 x1.25 를 하지 않은 값) 50m 이내
        return calc.calculateDistanceKm(a.destination, b.destination) / 1.25 <= SAME_DESTINATION_TOLERANCE_KM;
    }
}
