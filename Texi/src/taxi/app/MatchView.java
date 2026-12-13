package taxi.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import taxi.model.RideMatch;
import taxi.model.Member;
import taxi.model.RideRequest;

/**
 * 매칭 결과 화면·결제 완료 화면에 보여 줄 내용을 한 번에 담은 클래스.
 *
 * DB 에서는 매칭(ride_match), 참여자(match_member), 요청(ride_request), 회원(member) 이
 * 테이블 4개에 나뉘어 있다. 화면이 그걸 직접 조합하지 않도록 AppService 가 모아서 이 객체로 준다.
 */
public class MatchView {

    /** 같이 타는 사람 한 명 (나 포함) */
    public static class Rider {
        private final long memberId;
        private final String nickname;
        private final String originName;   // 이 사람이 타는 곳
        private final int pickupOrder;     // 몇 번째로 타는지 (1부터)
        private final int fareShare;       // 이 사람이 낼 금액 (원)
        private final boolean me;          // 로그인한 본인인지
        private final boolean accepted;    // 매칭 제안을 수락했는지
        private final double avgRating;    // 평균 평점 (평점이 없으면 0.0)
        private final int ratingCount;     // 받은 평점 개수
        private final double originLat;    // 타는 곳 좌표 (지도에 마커를 찍을 때 사용)
        private final double originLng;
        private final int passengerCount;  // 이 요청으로 함께 타는 인원 (본인 포함, 1~3). 카드 1줄 = 요청 1건이므로 따로 보여 줘야 한다
        private final Member.Identity identity;   // 이 사람의 신분 (학생/일반). 매칭 결과 화면에 배지로 표시
        private final RideRequest.RidePref ridePref;   // 탑승 선호 (조용히/대화). 매칭 결과 화면에 표출

        Rider(long memberId, String nickname, String originName, int pickupOrder,
              int fareShare, boolean me, boolean accepted, double avgRating, int ratingCount,
              double originLat, double originLng, int passengerCount, Member.Identity identity,
              RideRequest.RidePref ridePref) {
            this.memberId = memberId;
            this.nickname = nickname;
            this.originName = originName;
            this.pickupOrder = pickupOrder;
            this.fareShare = fareShare;
            this.me = me;
            this.accepted = accepted;
            this.avgRating = avgRating;
            this.ratingCount = ratingCount;
            this.originLat = originLat;
            this.originLng = originLng;
            this.passengerCount = passengerCount;
            // 예전 서버가 보낸 JSON 처럼 값이 없으면 기본값(일반)으로 본다 (회원가입 기본값과 같음)
            this.identity = (identity == null) ? Member.Identity.GENERAL : identity;
            // 예전 서버가 보낸 JSON 처럼 값이 없으면 "상관없어요" 로 본다
            this.ridePref = (ridePref == null) ? RideRequest.RidePref.ANY : ridePref;
        }

        public long getMemberId() { return memberId; }
        public String getNickname() { return nickname; }
        public String getOriginName() { return originName; }
        public int getPickupOrder() { return pickupOrder; }
        public int getFareShare() { return fareShare; }
        public boolean isMe() { return me; }
        public boolean isAccepted() { return accepted; }
        public double getAvgRating() { return avgRating; }
        public int getRatingCount() { return ratingCount; }
        public double getOriginLat() { return originLat; }
        public double getOriginLng() { return originLng; }
        public int getPassengerCount() { return passengerCount; }
        public Member.Identity getIdentity() { return identity; }

        /** 화면 표시용 신분 문구. 예) "학생" / "일반" */
        public String getIdentityText() { return identity.getLabel(); }
        public RideRequest.RidePref getRidePref() { return ridePref; }

        /** 화면 표시용 탑승 선호 문구. 예) "조용히 가고 싶어요" */
        public String getRidePrefText() { return ridePref.getLabel(); }

        /** 화면 표시용 평점 문구. 예) "★4.8 (5)" / 평점이 없으면 "신규" */
        public String getRatingText() {
            return ratingCount == 0 ? "신규" : String.format("★%.1f (%d)", avgRating, ratingCount);
        }
    }

    private final long matchId;
    private final RideMatch.Status status;
    private final String destinationName;
    private final int totalFare;
    private final int totalDistanceM;
    private final Double matchScore;
    private final List<Rider> riders;   // 탑승 순서대로
    private final double destLat;       // 목적지 좌표 (지도용)
    private final double destLng;

    MatchView(long matchId, RideMatch.Status status, String destinationName, int totalFare,
              int totalDistanceM, Double matchScore, List<Rider> riders, double destLat, double destLng) {
        this.matchId = matchId;
        this.status = status;
        this.destinationName = destinationName;
        this.totalFare = totalFare;
        this.totalDistanceM = totalDistanceM;
        this.matchScore = matchScore;
        this.riders = Collections.unmodifiableList(new ArrayList<>(riders));   // 화면에서 목록을 못 바꾸게
        this.destLat = destLat;
        this.destLng = destLng;
    }

    public long getMatchId() { return matchId; }
    public RideMatch.Status getStatus() { return status; }
    public String getDestinationName() { return destinationName; }
    public int getTotalFare() { return totalFare; }
    public double getDestLat() { return destLat; }
    public double getDestLng() { return destLng; }
    public int getTotalDistanceM() { return totalDistanceM; }
    public Double getMatchScore() { return matchScore; }
    public List<Rider> getRiders() { return riders; }

    /** 1주차에 합의한 상태 이름 (대기중 / 매칭됨 / 탑승중 / 완료) 으로 바꿔 준다. */
    public String getStatusLabel() {
        switch (status) {
            case PROPOSED:  return "매칭됨 (수락 대기)";
            case CONFIRMED: return "탑승중";
            case COMPLETED: return "완료";
            default:        return "취소됨";
        }
    }

    /** 내가 낼 금액. (나는 반드시 참여자 중 한 명이다) */
    public int getMyFare() {
        for (Rider r : riders) {
            if (r.isMe()) {
                return r.getFareShare();
            }
        }
        return 0;
    }

    /** 내가 이미 수락했는지 */
    public boolean isAcceptedByMe() {
        for (Rider r : riders) {
            if (r.isMe()) {
                return r.isAccepted();
            }
        }
        return false;
    }

    /** 아직 수락하지 않은 사람 수 (나 포함) */
    public int getPendingCount() {
        int count = 0;
        for (Rider r : riders) {
            if (!r.isAccepted()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 이 택시에 실제로 타는 사람 수 (모든 요청의 일행 인원 합).
     * getRiders().size() 는 "요청 건수" 라서, 2명 일행이 있으면 사람 수보다 작다.
     */
    public int getTotalPassengers() {
        int total = 0;
        for (Rider r : riders) {
            total += r.getPassengerCount();
        }
        return total;
    }

    /** 나를 뺀 동승자 목록 (평점·신고 대상) */
    public List<Rider> getPartners() {
        List<Rider> list = new ArrayList<>();
        for (Rider r : riders) {
            if (!r.isMe()) {
                list.add(r);
            }
        }
        return list;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("매칭 ").append(matchId).append(" [").append(getStatusLabel()).append("] → ")
          .append(destinationName).append(", 총 ").append(totalFare).append("원, 점수 ").append(matchScore);
        for (Rider r : riders) {
            sb.append("\n   ").append(r.getPickupOrder()).append(". ").append(r.getNickname())
              .append(r.isMe() ? "(나)" : "").append(" - ").append(r.getOriginName())
              .append(", ").append(r.getFareShare()).append("원").append(r.isAccepted() ? " ✔" : " (대기)");
        }
        return sb.toString();
    }
}
