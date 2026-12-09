package taxi.algorithm.sim;

import taxi.algorithm.ScoreBasedMatcher.UserRequest;

/**
 * 시뮬레이션용 가상 사용자 한 명 (= 합승 요청 한 건).
 * 매칭 알고리즘에 넘기는 UserRequest 에, 앱 규칙에 필요한 성별을 더했다. (같은 성별끼리만 매칭)
 */
public class VirtualUser {
    public final UserRequest request;
    public final String gender;   // "M" 또는 "F"

    public VirtualUser(UserRequest request, String gender) {
        this.request = request;
        this.gender = gender;
    }

    public String id() {
        return request.userId;
    }
}
