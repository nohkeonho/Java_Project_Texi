package taxi.algorithm.sim;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import taxi.algorithm.RuleBasedMatcher;
import taxi.algorithm.ScoreBasedMatcher;

/**
 * 성능 비교 결과표 만들기 (계획서 4주차 알고리즘)
 *
 * [실행] Eclipse 에서 이 파일 Run As > Java Application. DB 는 필요 없다.
 * [결과] Console 에 표가 나오고, 프로젝트 폴더에 performance_result.csv 가 생긴다. (엑셀로 열림)
 *
 * [방법]
 *  - 수요 3단계(한산·보통·혼잡) x 씨앗 값 20개 = 60가지 가상 상황
 *  - 상황마다 "같은" 가상 사용자들로 세 가지 방식을 각각 돌린다
 *      규칙 기반(시간창 5분), 규칙 기반(시간창 10분), 점수 기반
 *  - 지표는 20번을 모두 합쳐서 평균을 낸다 (한 번만 돌리면 운에 따라 결과가 크게 흔들리므로)
 *
 * [규칙 기반을 두 가지로 돌리는 이유]
 *  규칙 기반의 매칭 성공률은 시간창 값에 크게 좌우된다. (3분 47.7% / 5분 61.3% / 10분 77.9%, 혼잡 기준)
 *  시간창을 최대 대기 시간(10분)과 같게 두면 성공률은 점수 기반과 거의 같아지고,
 *  차이는 "우회" 쪽(점수 기반이 더 적게 돌아감)에서만 남는다.
 *  한 가지 설정만 보여 주면 결론이 과장될 수 있어서 두 설정을 나란히 둔다.
 */
public class PerformanceComparison {

    static final int DURATION_MIN = 120;                       // 2시간 동안 호출이 들어온다
    static final int SEEDS = 20;                               // 씨앗 값 1~20
    static final double[] CALLS_PER_HOUR = {20, 40, 80};       // 수요
    static final String[] DEMAND_NAMES = {"한산 (시간당 20건)", "보통 (시간당 40건)", "혼잡 (시간당 80건)"};
    static final String CSV_FILE = "performance_result.csv";
    static final String[] METHOD_NAMES = {"규칙(5분)", "규칙(10분)", "점수 기반"};

    public static void main(String[] args) throws IOException {
        RuleBasedMatcher rule5 = new RuleBasedMatcher(5 * 60_000L);
        RuleBasedMatcher rule10 = new RuleBasedMatcher(10 * 60_000L);
        ScoreBasedMatcher score = new ScoreBasedMatcher();
        MatchingStrategy[] strategies = {rule5::match, rule10::match, score::match};
        MatchingSimulator simulator = new MatchingSimulator();
        long start = 1_800_000_000_000L;   // 시뮬레이션 시작 시각 (아무 값이나 고정)

        SimulationResult[][] results = new SimulationResult[CALLS_PER_HOUR.length][strategies.length];
        for (int d = 0; d < CALLS_PER_HOUR.length; d++) {
            for (int m = 0; m < strategies.length; m++) {
                results[d][m] = new SimulationResult();
            }
            for (int seed = 1; seed <= SEEDS; seed++) {
                // 같은 seed → 같은 사용자. 세 방식에 똑같은 목록을 넘긴다
                List<VirtualUser> users = new VirtualUserGenerator(seed).generate(start, DURATION_MIN, CALLS_PER_HOUR[d]);
                for (int m = 0; m < strategies.length; m++) {
                    results[d][m].add(simulator.run(users, strategies[m]));
                }
            }
        }

        printTable(results);
        writeCsv(results);
    }

    private static void printTable(SimulationResult[][] results) {
        System.out.println("===== 규칙 기반 vs 점수 기반 매칭 성능 비교 =====");
        System.out.printf("조건: %d분 동안 호출, 씨앗 값 %d개 평균, 최대 대기 %d분, 동성끼리만, 정원 4명%n%n",
                DURATION_MIN, SEEDS, MatchingSimulator.MAX_WAIT_MINUTES);
        for (int d = 0; d < results.length; d++) {
            SimulationResult[] r = results[d];
            System.out.println("[" + DEMAND_NAMES[d] + "]  요청 " + r[0].totalRequests + "건");
            row("지표", METHOD_NAMES[0], METHOD_NAMES[1], METHOD_NAMES[2]);
            row("매칭 성공률", pct(r[0].successRate()), pct(r[1].successRate()), pct(r[2].successRate()));
            row("평균 대기시간", min(r[0].avgWaitMin()), min(r[1].avgWaitMin()), min(r[2].avgWaitMin()));
            row("평균 우회 거리", km(r[0].avgDetourKm()), km(r[1].avgDetourKm()), km(r[2].avgDetourKm()));
            row("평균 우회율", pct(r[0].avgDetourRatio()), pct(r[1].avgDetourRatio()), pct(r[2].avgDetourRatio()));
            row("우회율 30% 초과", pct(r[0].overDetourRate()), pct(r[1].overDetourRate()), pct(r[2].overDetourRate()));
            row("요금 절감률(매칭)", pct(r[0].savingMatched()), pct(r[1].savingMatched()), pct(r[2].savingMatched()));
            row("요금 절감률(전체)", pct(r[0].savingAll()), pct(r[1].savingAll()), pct(r[2].savingAll()));
            row("평균 합승 인원", ppl(r[0].avgGroupPassengers()), ppl(r[1].avgGroupPassengers()),
                    ppl(r[2].avgGroupPassengers()));
            System.out.println();
        }
    }

    private static void row(String name, String a, String b, String c) {
        System.out.printf("  %-16s %10s %10s %10s%n", name, a, b, c);
    }

    /** 엑셀에서 한글이 깨지지 않도록 맨 앞에 BOM(﻿) 을 붙인 UTF-8 로 저장 */
    private static void writeCsv(SimulationResult[][] results) throws IOException {
        try (PrintWriter out = new PrintWriter(new OutputStreamWriter(
                Files.newOutputStream(Path.of(CSV_FILE)), StandardCharsets.UTF_8))) {
            out.print('﻿');
            out.println("수요,방식,요청 수,매칭 성공률(%),평균 대기시간(분),평균 우회 거리(km),평균 우회율(%),"
                    + "우회율 30% 초과(%),요금 절감률-매칭(%),요금 절감률-전체(%),평균 합승 인원(명)");
            for (int d = 0; d < results.length; d++) {
                for (int m = 0; m < METHOD_NAMES.length; m++) {
                    SimulationResult r = results[d][m];
                    out.printf("%s,%s,%d,%.1f,%.2f,%.2f,%.1f,%.1f,%.1f,%.1f,%.2f%n",
                            DEMAND_NAMES[d], METHOD_NAMES[m], r.totalRequests,
                            r.successRate() * 100, r.avgWaitMin(), r.avgDetourKm(), r.avgDetourRatio() * 100,
                            r.overDetourRate() * 100, r.savingMatched() * 100, r.savingAll() * 100,
                            r.avgGroupPassengers());
                }
            }
        }
        System.out.println("CSV 저장: " + Path.of(CSV_FILE).toAbsolutePath());
    }

    private static String pct(double v) { return String.format("%.1f%%", v * 100); }
    private static String min(double v) { return String.format("%.2f분", v); }
    private static String km(double v) { return String.format("%.2fkm", v); }
    private static String ppl(double v) { return String.format("%.2f명", v); }
}
