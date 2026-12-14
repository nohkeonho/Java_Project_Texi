package taxi.app;

import taxi.model.Member;

/**
 * 지금 앱을 쓰고 있는 사람의 상태를 기억하는 클래스.
 *
 * 화면(Panel)들이 서로 값을 넘겨주지 않아도 되도록, 공통으로 필요한 값을 여기에 모아 둔다.
 *   - 로그인한 회원
 *   - 지금 진행 중인 합승 요청 번호
 *   - 지금 진행 중인(또는 방금 끝난) 매칭 번호  → 결제·평점·신고 화면에서 사용
 *
 * 값이 없는 상태를 표현하려고 long 대신 Long(null 가능)을 쓴다.
 */
public class Session {

    private Member member;
    private Long requestId;
    private Long matchId;

    public boolean isLoggedIn() {
        return member != null;
    }

    public Member getMember() { return member; }
    public Long getRequestId() { return requestId; }
    public Long getMatchId() { return matchId; }

    /** 로그인한 회원 번호. 로그인 전이면 IllegalStateException. */
    public long getMemberId() {
        if (member == null) {
            throw new IllegalStateException("로그인이 필요합니다.");
        }
        return member.getMemberId();
    }

    void setMember(Member member) { this.member = member; }
    void setRequestId(Long requestId) { this.requestId = requestId; }
    void setMatchId(Long matchId) { this.matchId = matchId; }

    /** 합승 하나가 끝나서 새로 호출할 수 있게 요청·매칭 번호만 비운다. */
    void clearRide() {
        requestId = null;
        matchId = null;
    }

    /** 로그아웃: 모든 값을 비운다. */
    void clear() {
        member = null;
        clearRide();
    }
}
