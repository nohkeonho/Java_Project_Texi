package taxi.app;

/**
 * 매칭 후보 한 명. "평점이 매칭 점수에 반영되는지" 를 화면이나 테스트에서 보여 줄 때 쓴다.
 *
 *  - ratingScore : 서버 B 가 계산한 평점 점수 (0~100, 평점 개수까지 반영한 보정값)
 *  - matchScore  : 알고리즘이 "나 + 이 사람" 두 명을 묶었을 때 매긴 점수 (0~100)
 *                  경로가 안 맞는 등으로 묶을 수 없으면 null
 */
public class CandidateView {

    private final long memberId;
    private final String nickname;
    private final double avgRating;
    private final int ratingCount;
    private final double ratingScore;
    private final Double matchScore;

    CandidateView(long memberId, String nickname, double avgRating, int ratingCount,
                  double ratingScore, Double matchScore) {
        this.memberId = memberId;
        this.nickname = nickname;
        this.avgRating = avgRating;
        this.ratingCount = ratingCount;
        this.ratingScore = ratingScore;
        this.matchScore = matchScore;
    }

    public long getMemberId() { return memberId; }
    public String getNickname() { return nickname; }
    public double getAvgRating() { return avgRating; }
    public int getRatingCount() { return ratingCount; }
    public double getRatingScore() { return ratingScore; }
    public Double getMatchScore() { return matchScore; }

    @Override
    public String toString() {
        return nickname + " (평균 " + avgRating + "점/" + ratingCount + "개 → 평점점수 " + ratingScore
                + ", 매칭점수 " + (matchScore == null ? "묶을 수 없음" : matchScore) + ")";
    }
}
