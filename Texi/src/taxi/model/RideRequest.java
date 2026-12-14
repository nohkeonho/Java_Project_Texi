package taxi.model;

import java.time.LocalDateTime;

/**
 * ride_request 테이블의 한 행(합승 요청 1건)을 담는 클래스.
 *
 * [동성 합승만 허용]
 *   이 앱은 같은 성별끼리만 합승할 수 있다. (계획서: 여객자동차 운수사업법령상 동성 합승 요건)
 *   그래서 요청마다 "동성만 / 혼성 허용" 을 고르는 칸이 없다.
 *   성별은 요청이 아니라 회원(member.gender)에 저장되어 있고, 매칭할 때 DAO 가 회원 성별을 비교한다.
 */
public class RideRequest {

    /** 요청 상태: 대기중 / 매칭됨 / 취소 / 시간 만료 */
    public enum Status { WAITING, MATCHED, CANCELLED, EXPIRED }

    /** 택시 한 대의 승객 좌석 수 (일반 중형 택시 기준) */
    public static final int TAXI_SEATS = 4;

    /** 요청 1건의 최대 인원. 합승 상대가 최소 1명은 타야 하므로 좌석 수 - 1 */
    public static final int MAX_PASSENGERS = TAXI_SEATS - 1;

    /** 동승인원(택시 전체 희망 인원)의 최소값. 나 혼자면 합승이 아니므로 2명부터 */
    public static final int MIN_DESIRED_RIDERS = 2;

    /**
     * 동승자 유형 (= 호출 화면의 "탑승 선호") : "이런 신분의 사람과 타고 싶어요" 를 고르는 값.
     *  - ANY     : 상관없음 (학생·일반 누구나)
     *  - STUDENT : 학생하고만
     *  - GENERAL : 일반인하고만
     * [매칭 조건] 화면에 보여 주기만 하는 값이 아니라 매칭을 "거르는" 조건이다. 그리고 서로의 조건을 모두 만족해야 한다.
     *   예) 나(학생)가 STUDENT 를 골랐고 상대(일반)가 ANY 를 골랐다 → 내 조건을 상대가 못 맞추므로 매칭 안 됨
     *   비교할 신분은 회원 정보(member.identity, {@link Member.Identity})에 있다.
     * DB 의 partner_type ENUM 값과 이름이 같아야 한다. 값을 추가하려면 여기와 DB ENUM 을 같이 바꿀 것.
     */
    /**
     * 탑승 선호 유형 (성향) : 합승 상대에게 "나는 이렇게 가고 싶어요"를 알려 주는 값.
     * 매칭 결과 화면에 동승자의 선호를 보여 준다(표출). 매칭 조건(거르기)에는 쓰지 않는다.
     * (위의 동승자 유형 PartnerType 은 매칭 조건이고, 이건 보여 주기만 하는 값이라 서로 다르다)
     * DB 의 ride_pref ENUM 값과 이름이 같아야 한다.
     */
    public enum RidePref {
        ANY("상관없어요"),
        QUIET("조용히 가고 싶어요"),
        TALK("대화해도 좋아요");

        private final String label;   // 화면에 보여 줄 문구

        RidePref(String label) { this.label = label; }

        public String getLabel() { return label; }
    }

    public enum PartnerType {
        ANY("상관없음"),
        STUDENT("학생"),
        GENERAL("일반");

        private final String label;   // 화면에 보여 줄 문구

        PartnerType(String label) { this.label = label; }

        public String getLabel() { return label; }

        /**
         * 이 조건을 고른 사람이 신분이 identity 인 상대와 탈 수 있는지.
         * 예) STUDENT.accepts(GENERAL) == false,  ANY.accepts(무엇이든) == true
         */
        public boolean accepts(Member.Identity identity) {
            if (this == ANY) {
                return true;
            }
            // 신분을 모르면(null) 조건을 만족한다고 볼 수 없다 → 안전하게 거절
            return identity != null && this.name().equals(identity.name());
        }
    }

    private long requestId;
    private long memberId;

    private String originName;        // 예: "선문대 정문 앞" (정확한 주소가 아니라 구역 이름)
    private double originLat;
    private double originLng;
    private String destName;
    private double destLat;
    private double destLng;

    private int passengerCount = 1;   // 본인 포함 탑승 인원 (1 ~ MAX_PASSENGERS) = "내 일행" 수

    // 동승인원 : 합승 상대까지 합쳐서 "택시 한 대에 총 몇 명까지 타고 싶은지" (나 포함, 2 ~ TAXI_SEATS)
    //   호출 화면의 "2인 / 3인 / 4인 매칭" 선택값이 여기에 들어간다.
    //   예) passengerCount=1, desiredRiders=2  → 나 + 상대 1명
    //       passengerCount=2, desiredRiders=4  → 나와 친구 + 상대 최대 2명
    //   기본값 4 = 좌석이 허락하는 만큼 (이 컬럼이 생기기 전과 똑같이 동작)
    private int desiredRiders = TAXI_SEATS;

    private PartnerType partnerType = PartnerType.ANY;   // 동승자 유형 (기본: 상관없음) = 매칭 조건
    private RidePref ridePref = RidePref.ANY;            // 탑승 선호 유형 (기본: 상관없어요) = 표출만

    private LocalDateTime departFrom;   // 가장 이른 출발 시각
    private LocalDateTime departUntil;  // 가장 늦은 출발 시각

    private int maxDetourM = 2000;      // 우회 허용 거리(m)

    // 지도 API 계산 결과. 아직 계산 전이면 null 이므로 int 가 아니라 Integer 를 쓴다.
    private Integer estDistanceM;
    private Integer estFare;

    private Status status = Status.WAITING;
    private LocalDateTime createdAt;

    public long getRequestId() { return requestId; }
    public void setRequestId(long requestId) { this.requestId = requestId; }
    public long getMemberId() { return memberId; }
    public void setMemberId(long memberId) { this.memberId = memberId; }
    public String getOriginName() { return originName; }
    public void setOriginName(String originName) { this.originName = originName; }
    public double getOriginLat() { return originLat; }
    public void setOriginLat(double originLat) { this.originLat = originLat; }
    public double getOriginLng() { return originLng; }
    public void setOriginLng(double originLng) { this.originLng = originLng; }
    public String getDestName() { return destName; }
    public void setDestName(String destName) { this.destName = destName; }
    public double getDestLat() { return destLat; }
    public void setDestLat(double destLat) { this.destLat = destLat; }
    public double getDestLng() { return destLng; }
    public void setDestLng(double destLng) { this.destLng = destLng; }
    public int getPassengerCount() { return passengerCount; }
    public void setPassengerCount(int passengerCount) { this.passengerCount = passengerCount; }
    public int getDesiredRiders() { return desiredRiders; }
    public void setDesiredRiders(int desiredRiders) { this.desiredRiders = desiredRiders; }
    public PartnerType getPartnerType() { return partnerType; }
    public void setPartnerType(PartnerType partnerType) { this.partnerType = partnerType; }
    public RidePref getRidePref() { return ridePref; }
    public void setRidePref(RidePref ridePref) { this.ridePref = ridePref; }
    public LocalDateTime getDepartFrom() { return departFrom; }
    public void setDepartFrom(LocalDateTime departFrom) { this.departFrom = departFrom; }
    public LocalDateTime getDepartUntil() { return departUntil; }
    public void setDepartUntil(LocalDateTime departUntil) { this.departUntil = departUntil; }
    public int getMaxDetourM() { return maxDetourM; }
    public void setMaxDetourM(int maxDetourM) { this.maxDetourM = maxDetourM; }
    public Integer getEstDistanceM() { return estDistanceM; }
    public void setEstDistanceM(Integer estDistanceM) { this.estDistanceM = estDistanceM; }
    public Integer getEstFare() { return estFare; }
    public void setEstFare(Integer estFare) { this.estFare = estFare; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return "RideRequest{id=" + requestId + ", member=" + memberId + ", " + originName + " -> " + destName
                + ", " + passengerCount + "명(희망 " + desiredRiders + "인), " + partnerType + ", " + ridePref + ", " + departFrom + "~" + departUntil + ", status=" + status + "}";
    }
}
