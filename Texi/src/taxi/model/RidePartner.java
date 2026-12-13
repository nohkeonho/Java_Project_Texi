package taxi.model;

/**
 * 매칭 결과 화면에 보여 줄 "같이 타는 사람" 1명의 정보.
 *
 * 왜 Member 를 그대로 쓰지 않나?
 *  - Member 에는 이메일, 비밀번호 해시 같은 개인정보가 들어 있다.
 *  - 상대방 화면에는 닉네임·인원·탑승 선호 유형만 보이면 되므로, 필요한 것만 담은 작은 클래스를 따로 둔다.
 *    (계획서의 개인정보 대책: 꼭 필요한 정보만 노출)
 */
public class RidePartner {

    private final long memberId;
    private final String nickname;
    private final int passengerCount;              // 상대 일행 수 (본인 포함)
    private final RideRequest.RidePref ridePref;   // 상대의 탑승 선호 유형

    public RidePartner(long memberId, String nickname, int passengerCount, RideRequest.RidePref ridePref) {
        this.memberId = memberId;
        this.nickname = nickname;
        this.passengerCount = passengerCount;
        this.ridePref = ridePref;
    }

    public long getMemberId() { return memberId; }
    public String getNickname() { return nickname; }
    public int getPassengerCount() { return passengerCount; }
    public RideRequest.RidePref getRidePref() { return ridePref; }

    /**
     * 화면에 바로 붙일 수 있는 한 줄 문구.
     * 예) "최민준 (1명) · 조용히 가고 싶어요"
     */
    public String toDisplayText() {
        return nickname + " (" + passengerCount + "명) · " + ridePref.getLabel();
    }

    @Override
    public String toString() {
        return "RidePartner{" + toDisplayText() + "}";
    }
}
