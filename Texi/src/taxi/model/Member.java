package taxi.model;

import java.time.LocalDateTime;

/** member 테이블의 한 행(회원 1명)을 담는 클래스. */
public class Member {

    /** 회원 상태: 정상 / 이용정지 / 탈퇴 */
    public enum Status { ACTIVE, SUSPENDED, WITHDRAWN }

    /**
     * 회원 유형: 일반 회원 / 관리자  (DB 의 member_type 컬럼과 이름이 같아야 한다)
     *  - USER  : 회원가입으로 만들어지는 모든 회원 (기본값)
     *  - ADMIN : 신고 검토·이용정지 해제 같은 관리 기능을 쓰는 계정
     * 관리자는 회원가입 화면으로 만들지 않고 MemberDAO.updateMemberType() 이나 SQL 로만 지정한다.
     * (가입 화면에서 고를 수 있으면 누구나 관리자가 될 수 있으니까!)
     */
    public enum Type {
        USER("일반"), ADMIN("관리자");

        private final String label;   // 화면에 보여 줄 한글 이름

        Type(String label) { this.label = label; }

        public String getLabel() { return label; }
    }

    /**
     * 신분: 학생 / 일반  (DB 의 identity 컬럼과 이름이 같아야 한다)
     *  - 회원가입 화면에서 본인이 고른다. (이메일 인증을 빼서 학생 확인 절차는 없다 = 자기 신고 방식)
     *  - 합승 요청의 동승자 유형({@link RideRequest.PartnerType})과 비교해서 매칭을 거른다.
     *  - 위의 회원 유형(Type: 일반/관리자)은 "권한" 이고, 이건 "신분" 이라 서로 다른 값이다.
     */
    public enum Identity {
        STUDENT("학생"), GENERAL("일반");

        private final String label;

        Identity(String label) { this.label = label; }

        public String getLabel() { return label; }
    }

    private long memberId;
    private String email;
    private String passwordHash;      // 비밀번호 "해시값" (원문 아님!)
    private String nickname;
    private String gender;            // "M" 또는 "F"
    private Type memberType = Type.USER;   // 회원 유형 (기본은 일반 회원)
    private Identity identity = Identity.GENERAL;   // 신분 (기본은 일반)
    private LocalDateTime locationAgreedAt;   // 위치정보 동의 시각 (null이면 미동의)
    private String rideStyle;         // 나의 동승 스타일 (자유 입력, 최대 100자, 없으면 null)
    private boolean virtual;          // 시뮬레이터용 가상 사용자 여부
    private double avgRating;
    private int ratingCount;
    private Status status = Status.ACTIVE;
    private LocalDateTime createdAt;

    public long getMemberId() { return memberId; }
    public void setMemberId(long memberId) { this.memberId = memberId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public Type getMemberType() { return memberType; }
    public void setMemberType(Type memberType) { this.memberType = memberType; }

    public Identity getIdentity() { return identity; }
    public void setIdentity(Identity identity) { this.identity = identity; }

    /** 관리자 여부. 화면에서 if (me.isAdmin()) { 관리자 메뉴 보이기 } 처럼 쓰면 된다. */
    public boolean isAdmin() { return memberType == Type.ADMIN; }
    public LocalDateTime getLocationAgreedAt() { return locationAgreedAt; }
    public void setLocationAgreedAt(LocalDateTime locationAgreedAt) { this.locationAgreedAt = locationAgreedAt; }
    public String getRideStyle() { return rideStyle; }
    public void setRideStyle(String rideStyle) { this.rideStyle = rideStyle; }
    public boolean isVirtual() { return virtual; }
    public void setVirtual(boolean virtual) { this.virtual = virtual; }
    public double getAvgRating() { return avgRating; }
    public void setAvgRating(double avgRating) { this.avgRating = avgRating; }
    public int getRatingCount() { return ratingCount; }
    public void setRatingCount(int ratingCount) { this.ratingCount = ratingCount; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return "Member{id=" + memberId + ", email=" + email + ", nickname=" + nickname
                + ", type=" + memberType + ", identity=" + identity + ", avgRating=" + avgRating + ", status=" + status + "}";
    }
}
