package taxi.app;

import java.sql.SQLException;

/**
 * 화면(GUI)에 그대로 보여 줄 수 있는 오류.
 *
 * 서버 B 는 상황에 따라 여러 종류의 예외를 던진다.
 *   - AuthException            : 로그인·가입 실패
 *   - IllegalArgumentException : 입력값이 잘못됨 (예: 6점 평점)
 *   - IllegalStateException    : 지금 상태에서 불가 (예: 정지된 회원의 호출)
 *   - SQLException             : DB 연결 문제
 * 화면에서 이걸 전부 따로 catch 하면 복잡하므로, AppService 가 모두 AppException 하나로 바꿔서 던진다.
 *
 * 화면에서는 이렇게만 쓰면 된다.
 *   try { app.login(id, pw); }
 *   catch (AppException e) { JOptionPane.showMessageDialog(this, e.getMessage()); }
 */
public class AppException extends Exception {

    public AppException(String message) {
        super(message);
    }

    public AppException(String message, Throwable cause) {
        super(message, cause);
    }

    /** DB 오류용. 사용자에게는 SQL 내용 대신 쉬운 문장을 보여 주고, 원인은 cause 에 남겨 둔다. */
    static AppException db(SQLException e) {
        return new AppException("서버(DB) 연결에 문제가 생겼습니다. 잠시 후 다시 시도해 주세요.", e);
    }
}
