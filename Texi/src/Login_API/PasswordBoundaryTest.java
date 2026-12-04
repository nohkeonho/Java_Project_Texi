package Login_API;

import Login_API.auth.AuthException;
import Login_API.auth.AuthService;

/**
 * 비밀번호 길이 규칙(8~16자)의 "경계값 테스트".
 *
 * [경계값 테스트란?]
 *   버그는 보통 규칙의 "끝자리"에서 생긴다. (예: < 와 <= 를 헷갈리는 실수)
 *   그래서 경계 바로 안쪽과 바로 바깥쪽 값을 골라 확인한다.
 *     7자(최소-1) 거부 / 8자(최소) 통과 / 16자(최대) 통과 / 17자(최대+1) 거부
 *   여기에 문자 규칙(영문만, 숫자만, 특수문자)도 함께 확인한다.
 *
 * DB 를 쓰지 않으므로 MySQL 이 꺼져 있어도, db.properties 가 없어도 실행된다.
 * 마지막 줄이 "결과: 통과 N개 / 실패 0개" 이면 정상.
 */
public class PasswordBoundaryTest {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        int min = AuthService.PASSWORD_MIN;   // 8
        int max = AuthService.PASSWORD_MAX;   // 16

        System.out.println("=== 비밀번호 길이 경계값 (" + min + "~" + max + "자) ===");
        expectReject("최소-1 (" + (min - 1) + "자)", makePassword(min - 1));
        expectAccept("최소   (" + min + "자)",       makePassword(min));
        expectAccept("최소+1 (" + (min + 1) + "자)", makePassword(min + 1));
        expectAccept("최대-1 (" + (max - 1) + "자)", makePassword(max - 1));
        expectAccept("최대   (" + max + "자)",       makePassword(max));
        expectReject("최대+1 (" + (max + 1) + "자)", makePassword(max + 1));

        System.out.println("=== 빈 값 / 문자 규칙 ===");
        expectReject("null",                    null);
        expectReject("빈 문자열",               "");
        expectReject("영문만 8자",              "abcdefgh");
        expectReject("숫자만 8자",              "12345678");
        expectReject("특수문자 포함",           "abcd123!");
        expectReject("공백 포함",               "abcd 1234");
        expectReject("한글 포함",               "abcd123가");

        // 실제 회원가입 메서드에서도 규칙이 적용되는지 확인.
        // signUp 은 DB 에 가기 전에 비밀번호를 먼저 검사하므로, 여기서는 DB 연결 없이 예외가 나야 한다.
        System.out.println("=== signUp() 에서도 막히는지 ===");
        AuthService auth = new AuthService();
        String tooLong = makePassword(max + 1);
        try {
            auth.signUp("boundary@test.com", tooLong, tooLong, "경계값", "M");
            fail("signUp 17자", "가입이 진행되면 안 되는데 통과함");
        } catch (AuthException e) {
            // DB 오류 메시지가 아니라 "길이" 메시지여야 한다.
            if (e.getMessage().contains(max + "자 이하")) {
                ok("signUp 17자", e.getMessage());
            } else {
                fail("signUp 17자", "다른 이유로 막힘: " + e.getMessage());
            }
        }

        System.out.println();
        System.out.println("결과: 통과 " + pass + "개 / 실패 " + fail + "개");
    }

    /**
     * 원하는 길이의 "규칙에 맞는" 비밀번호를 만든다. 예) 8 → "a1234567"
     * 영문 1개 + 숫자로 채워서, 길이 말고는 문자 규칙을 항상 만족하게 한다.
     * (그래야 실패했을 때 "길이 때문"이라는 걸 확실히 알 수 있다)
     */
    private static String makePassword(int length) {
        StringBuilder sb = new StringBuilder("a");
        for (int i = 1; i < length; i++) {
            sb.append(i % 10);
        }
        return sb.toString();
    }

    private static void expectAccept(String name, String pw) {
        try {
            AuthService.validatePassword(pw);
            ok(name, "통과");
        } catch (AuthException e) {
            fail(name, "통과해야 하는데 거부됨: " + e.getMessage());
        }
    }

    private static void expectReject(String name, String pw) {
        try {
            AuthService.validatePassword(pw);
            fail(name, "거부돼야 하는데 통과함");
        } catch (AuthException e) {
            ok(name, "거부 → " + e.getMessage());
        }
    }

    private static void ok(String name, String detail) {
        pass++;
        System.out.println("[통과] " + name + " : " + detail);
    }

    private static void fail(String name, String detail) {
        fail++;
        System.out.println("[실패] " + name + " : " + detail);
    }
}
