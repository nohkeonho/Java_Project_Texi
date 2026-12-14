package taxi.algorithm.sim;

/**
 * 시뮬레이션 한 번의 성능 지표 (계획서 4주차: 매칭 성공률, 평균 대기시간, 평균 우회 거리, 요금 절감률)
 *
 * 모든 값은 "요청 한 건" 단위로 센다. (2명 일행도 요청 1건)
 */
public class SimulationResult {
    public int totalRequests;
    public int matchedRequests;
    public int groups;
    public double sumWaitMin;          // 매칭된 요청의 (매칭 시각 - 호출 시각)
    public double sumDetourKm;         // 매칭된 요청의 (실제 탄 거리 - 혼자 갈 거리)
    public double sumDetourRatio;      // 매칭된 요청의 (실제 탄 거리 / 혼자 갈 거리 - 1)
    public int overDetourLimit;        // 우회율이 30% 를 넘은 요청 수 (앱의 허용 우회율 1.3 기준)
    public double sumSavingMatched;    // 매칭된 요청의 (1 - 낸 돈 / 혼자 탔을 때 요금)
    public int sumGroupPassengers;     // 그룹별 총 탑승 인원의 합

    public double successRate() { return ratio(matchedRequests, totalRequests); }
    public double avgWaitMin() { return ratio(sumWaitMin, matchedRequests); }
    public double avgDetourKm() { return ratio(sumDetourKm, matchedRequests); }
    public double avgDetourRatio() { return ratio(sumDetourRatio, matchedRequests); }
    public double overDetourRate() { return ratio(overDetourLimit, matchedRequests); }
    /** 매칭된 요청만 본 요금 절감률 */
    public double savingMatched() { return ratio(sumSavingMatched, matchedRequests); }
    /** 전체 요청 기준 요금 절감률 (매칭 실패 = 혼자 탐 = 절감 0) */
    public double savingAll() { return ratio(sumSavingMatched, totalRequests); }
    public double avgGroupPassengers() { return ratio(sumGroupPassengers, groups); }

    /** 0 으로 나누는 경우 0 */
    private static double ratio(double a, double b) {
        return b == 0 ? 0.0 : a / b;
    }

    /** 여러 번(시드별) 돌린 결과를 합친다. 합계끼리 더한 뒤 비율을 내므로 "전체 평균" 이 된다. */
    public void add(SimulationResult o) {
        totalRequests += o.totalRequests;
        matchedRequests += o.matchedRequests;
        groups += o.groups;
        sumWaitMin += o.sumWaitMin;
        sumDetourKm += o.sumDetourKm;
        sumDetourRatio += o.sumDetourRatio;
        overDetourLimit += o.overDetourLimit;
        sumSavingMatched += o.sumSavingMatched;
        sumGroupPassengers += o.sumGroupPassengers;
    }
}
