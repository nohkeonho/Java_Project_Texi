package taxi.gui;

import java.awt.Component;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.AbstractButton;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;

import taxi.app.AppException;

/**
 * DB 를 쓰는 작업을 화면이 멈추지 않게 "뒤에서" 실행해 주는 도우미.
 *
 * [왜 필요한가]
 *   Swing 은 버튼 클릭·화면 그리기를 모두 "이벤트 처리 스레드(EDT)" 하나로 한다.
 *   버튼 안에서 바로 DB 를 부르면, DB 응답을 기다리는 동안 EDT 가 멈춰서 화면이 얼어 버린다.
 *   SwingWorker 를 쓰면 DB 작업은 다른 스레드에서 하고, 끝난 결과만 EDT 로 돌아와서 화면에 반영한다.
 *
 * [사용법]
 *   BackgroundTask.run(this, loginBtn,
 *       () -> app.login(id, pw),                 // 뒤에서 할 일 (DB 사용 가능)
 *       member -> mainFrame.showScreen("HOME")); // 성공하면 화면에서 할 일
 *   실패(AppException)하면 오류 문구를 알림창으로 자동으로 보여 준다.
 */
public final class BackgroundTask {

    /** 뒤에서 실행할 작업. AppException 을 던질 수 있다. */
    @FunctionalInterface
    public interface Work<T> {
        T run() throws AppException;
    }

    private BackgroundTask() {
    }

    /**
     * @param parent    알림창을 띄울 기준 화면
     * @param button    작업 중에 다시 못 누르게 잠글 버튼 (없으면 null)
     * @param work      뒤에서 할 일
     * @param onSuccess 성공했을 때 화면에서 할 일 (EDT 에서 실행됨)
     */
    public static <T> void run(Component parent, AbstractButton button, Work<T> work, Consumer<T> onSuccess) {
        run(parent, button, work, onSuccess, null);
    }

    /** onError : 실패했을 때 알림창을 띄운 뒤 추가로 할 일 (예: 비밀번호 칸 비우기). 없으면 null. */
    public static <T> void run(Component parent, AbstractButton button, Work<T> work,
                               Consumer<T> onSuccess, Runnable onError) {
        if (button != null) {
            button.setEnabled(false);   // 두 번 클릭 방지
        }

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.run();      // 여기는 EDT 가 아닌 스레드에서 실행된다
            }

            @Override
            protected void done() {     // 여기부터는 다시 EDT 에서 실행된다
                if (button != null) {
                    button.setEnabled(true);
                }
                try {
                    onSuccess.accept(get());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = (cause instanceof AppException)
                            ? cause.getMessage()
                            : "예상하지 못한 오류가 발생했습니다: " + cause;
                    if (!(cause instanceof AppException)) {
                        cause.printStackTrace();   // 개발 중 원인 확인용
                    }
                    JOptionPane.showMessageDialog(parent, message, "안내", JOptionPane.WARNING_MESSAGE);
                    if (onError != null) {
                        onError.run();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }
}
