package taxi.gui;

import taxi.app.AppException;

/**
 * 예외(Throwable)를 사용자에게 보여 줄 문장으로 바꾼다. (통합 8단계: 오류 처리 정리)
 *
 * 예전에는 예상하지 못한 오류가 나면 "java.lang.NoClassDefFoundError: Could not initialize class ..." 같은
 * 개발자용 문구가 그대로 알림창에 떴다. 사용자는 무엇을 해야 할지 알 수 없으므로,
 *  - 우리가 만든 AppException 은 그 메시지를 그대로 보여 주고
 *  - 자주 나는 설정 문제(db.properties 없음)는 고치는 방법을 알려 주고
 *  - 나머지는 짧게 안내한 뒤 자세한 내용은 Console 에 찍는다.
 */
public final class ErrorMessages {

    private ErrorMessages() {
    }

    public static String toUserMessage(Throwable t) {
        if (t instanceof AppException) {
            return t.getMessage();
        }
        if (isDbConfigProblem(t)) {
            return "DB 설정 파일(db.properties)을 읽지 못했습니다.\n"
                    + "프로그램을 끄고, Texi 프로젝트 폴더에 db.properties 가 있는지 확인한 뒤 다시 실행해 주세요.";
        }
        return "예상하지 못한 오류가 발생했습니다. 같은 작업을 다시 시도해 주세요.\n(자세한 내용은 Eclipse 의 Console 창에 있습니다)";
    }

    /**
     * DBConnection 의 static 블록에서 설정 파일을 못 읽으면
     *  - 처음에는 ExceptionInInitializerError
     *  - 그 뒤로는 NoClassDefFoundError("Could not initialize class taxi.db.DBConnection")
     * 가 난다. 둘 다 같은 원인이므로 같은 안내를 한다.
     */
    static boolean isDbConfigProblem(Throwable t) {
        if (t instanceof ExceptionInInitializerError) {
            return true;
        }
        return t instanceof NoClassDefFoundError
                && String.valueOf(t.getMessage()).contains("DBConnection");
    }
}
