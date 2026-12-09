package taxi.server;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 로그인 실패 잠금: 같은 아이디로 짧은 시간에 여러 번 틀리면 잠시 로그인을 막는다.
 *
 * [왜 필요한가] 무차별 대입 공격 = 비밀번호를 자동으로 수천 번 바꿔 가며 넣어 보는 공격.
 *   잠금이 없으면 시간만 있으면 언젠가 맞힌다. "10분 안에 5번 틀리면 5분 잠금" 이면
 *   1시간에 많아야 수십 번밖에 시도할 수 없다.
 *
 * [기준] 아이디(이메일, 소문자로 통일)마다 센다. 없는 아이디도 똑같이 센다
 *        → 잠금 문구만 보고 "이 아이디가 가입돼 있구나" 를 알아낼 수 없게.
 *
 * [한계] 서버 메모리에 저장하므로 서버를 다시 켜면 초기화된다. 아이디를 바꿔 가며 시도하는 공격은 못 막는다(IP 기준 제한이 필요).
 */
public class LoginGuard {

    public static final int DEFAULT_MAX_FAILS = 5;
    public static final long DEFAULT_WINDOW_MILLIS = 10L * 60 * 1000;   // 10분 안에
    public static final long DEFAULT_LOCK_MILLIS = 5L * 60 * 1000;      // 5분 잠금

    /** 아이디 하나의 실패 기록 */
    private static final class Record {
        int fails;
        long firstFailAt;   // 이번 "10분 창" 의 첫 실패 시각
        long lockedUntil;   // 0 이면 잠기지 않음
    }

    private final int maxFails;
    private final long windowMillis;
    private final long lockMillis;
    private final Map<String, Record> records = new ConcurrentHashMap<>();

    public LoginGuard() {
        this(DEFAULT_MAX_FAILS, DEFAULT_WINDOW_MILLIS, DEFAULT_LOCK_MILLIS);
    }

    /** 테스트에서 시간을 짧게 바꿔 쓰기 위한 생성자 */
    public LoginGuard(int maxFails, long windowMillis, long lockMillis) {
        this.maxFails = maxFails;
        this.windowMillis = windowMillis;
        this.lockMillis = lockMillis;
    }

    /** 지금 잠겨 있으면 사용자에게 보여 줄 문구, 아니면 null */
    public String checkLocked(String email) {
        Record r = records.get(key(email));
        if (r == null) {
            return null;
        }
        synchronized (r) {
            long left = r.lockedUntil - System.currentTimeMillis();
            if (left <= 0) {
                return null;
            }
            long minutes = Math.max(1, (left + 59_999) / 60_000);   // 올림: 20초 남아도 "1분"
            return "로그인을 " + maxFails + "번 실패해서 잠시 잠겼습니다. 약 " + minutes + "분 뒤에 다시 시도해 주세요.";
        }
    }

    /** 로그인 실패 1번 기록. 이번 실패로 잠기면 true */
    public boolean recordFailure(String email) {
        Record r = records.computeIfAbsent(key(email), k -> new Record());
        synchronized (r) {
            long now = System.currentTimeMillis();
            if (r.fails == 0 || now - r.firstFailAt > windowMillis) {
                r.fails = 0;               // 10분이 지났으면 새로 센다
                r.firstFailAt = now;
            }
            r.fails++;
            if (r.fails >= maxFails) {
                r.lockedUntil = now + lockMillis;
                r.fails = 0;               // 잠금이 풀린 뒤에는 다시 5번의 기회
                return true;
            }
            return false;
        }
    }

    /** 로그인 성공: 기록을 지운다 */
    public void recordSuccess(String email) {
        records.remove(key(email));
    }

    /** 오래된 기록 정리 (메모리가 계속 늘지 않게, 1분마다 서버가 부른다) */
    public void cleanup() {
        long now = System.currentTimeMillis();
        records.entrySet().removeIf(e -> {
            Record r = e.getValue();
            synchronized (r) {
                return r.lockedUntil < now && now - r.firstFailAt > windowMillis;
            }
        });
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
