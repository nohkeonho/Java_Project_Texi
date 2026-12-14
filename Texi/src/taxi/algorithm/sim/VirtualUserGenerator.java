package taxi.algorithm.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import taxi.algorithm.ScoreBasedMatcher.LatLng;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;

/**
 * 가상 사용자 생성기 (계획서 2주차 알고리즘: "시뮬레이터용 가상 사용자 생성기")
 *
 * 선문대 주변에서 천안 시내로 가는 합승 요청을 무작위로 만든다.
 * 같은 seed(씨앗 값)를 주면 항상 똑같은 사용자들이 나온다 → 두 매칭 방식을 "같은 조건" 에서 비교할 수 있다.
 *
 * [가정] 실제 이용 데이터가 없어서 아래 값은 우리가 정한 가정이다. 보고서에 그대로 적는다.
 *  - 호출 간격: 평균 (60 / 시간당 호출 수) 분인 지수분포 (= 포아송 도착, 대기열 수업에서 쓰는 모델)
 *  - 출발지: 선문대 정문 45%, 기숙사 25%, 탕정역 15%, 천안아산역 15%, 각 지점에서 반경 300m 안 무작위
 *  - 목적지: 천안터미널 40%, 천안역 35%, 천안아산역 25% (출발지와 같으면 다시 뽑음)
 *  - 인원: 1명 85%, 2명 15% / 성별: 남녀 반반 / 평점: 2.5~5.0 사이 무작위, 20%는 신규(3.5)
 *  - 허용 우회율: 1.3 (앱 기본값)
 */
public class VirtualUserGenerator {

    /** 장소 하나: 이름, 좌표, 뽑힐 비율 */
    private static final class Spot {
        final String name;
        final LatLng at;
        final double weight;

        Spot(String name, double lat, double lng, double weight) {
            this.name = name;
            this.at = new LatLng(lat, lng);
            this.weight = weight;
        }
    }

    // 좌표는 앱의 PlaceDirectory(시연 장소)와 같다
    private static final Spot[] ORIGINS = {
            new Spot("선문대학교 정문 앞", 36.799000, 127.075000, 0.45),
            new Spot("선문대 기숙사 앞", 36.800500, 127.077000, 0.25),
            new Spot("탕정역 앞", 36.788400, 127.084500, 0.15),
            new Spot("천안아산역 앞", 36.794600, 127.104600, 0.15),
    };
    private static final Spot[] DESTINATIONS = {
            new Spot("천안종합버스터미널 앞", 36.819700, 127.156300, 0.40),
            new Spot("천안역 동부광장 앞", 36.809500, 127.146200, 0.35),
            new Spot("천안아산역 앞", 36.794600, 127.104600, 0.25),
    };
    private static final double JITTER_METERS = 300;

    private final Random random;

    public VirtualUserGenerator(long seed) {
        this.random = new Random(seed);
    }

    /**
     * @param startMillis   시뮬레이션 시작 시각
     * @param durationMin   몇 분 동안 호출이 들어오는지
     * @param callsPerHour  시간당 평균 호출 수 (수요)
     */
    public List<VirtualUser> generate(long startMillis, int durationMin, double callsPerHour) {
        List<VirtualUser> users = new ArrayList<>();
        double meanGapMin = 60.0 / callsPerHour;
        double t = 0;
        int n = 0;
        while (true) {
            // 지수분포 난수: -평균 x ln(U)  (U 는 0~1 균등분포)
            t += -meanGapMin * Math.log(1.0 - random.nextDouble());
            if (t > durationMin) {
                break;
            }
            Spot from = pick(ORIGINS);
            Spot to;
            do {
                to = pick(DESTINATIONS);
            } while (to.name.equals(from.name));

            double rating = random.nextDouble() < 0.2 ? 0.0 : 2.5 + random.nextDouble() * 2.5;   // 0 = 신규 → 3.5
            UserRequest req = new UserRequest(
                    "V" + (++n), from.name, jitter(from.at), to.name, to.at,
                    1.3, random.nextDouble() < 0.85 ? 1 : 2,
                    startMillis + Math.round(t * 60_000), rating, false);
            users.add(new VirtualUser(req, random.nextBoolean() ? "M" : "F"));
        }
        return users;
    }

    /** 비율(weight)에 따라 하나 뽑기 */
    private Spot pick(Spot[] spots) {
        double r = random.nextDouble();
        double acc = 0;
        for (Spot s : spots) {
            acc += s.weight;
            if (r < acc) {
                return s;
            }
        }
        return spots[spots.length - 1];
    }

    /** 지점 주변 반경 300m 안의 무작위 위치 (원 안에 고르게 퍼지도록 반지름에 sqrt 를 씌운다) */
    private LatLng jitter(LatLng p) {
        double dist = JITTER_METERS * Math.sqrt(random.nextDouble());
        double angle = random.nextDouble() * 2 * Math.PI;
        double dLat = dist * Math.cos(angle) / 110_540.0;
        double dLng = dist * Math.sin(angle) / (111_320.0 * Math.cos(Math.toRadians(p.lat)));
        return new LatLng(p.lat + dLat, p.lng + dLng);
    }
}
