package taxi.algorithm.sim;

import java.util.List;

import taxi.algorithm.ScoreBasedMatcher.MatchResult;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;

/**
 * 시뮬레이터가 쓰는 "매칭 방식" 의 공통 모양.
 * 규칙 기반과 점수 기반은 서로 다른 클래스지만, 이 인터페이스로 감싸면 시뮬레이터 코드는 하나로 충분하다.
 * (메서드가 하나뿐인 인터페이스라 람다로 만들 수 있다: (queue, now) -> matcher.match(queue, now))
 */
@FunctionalInterface
public interface MatchingStrategy {
    List<MatchResult> match(List<UserRequest> waiting, long nowMillis);
}
