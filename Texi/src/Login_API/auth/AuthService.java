package Login_API.auth;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.regex.Pattern;

import taxi.dao.MemberDAO;
import taxi.model.Member;

/**
 * 회원가입 / 로그인 / 중복검사를 담당하는 "인증 API" 클래스.
 *
 * [계층 구조]  Swing 화면  →  AuthService(규칙 검사)  →  MemberDAO(SQL 실행)  →  MySQL member 테이블
 *   - 화면은 AuthService 만 부르고, SQL 은 전혀 모른다.
 *   - AuthService 는 "입력이 올바른지, 중복인지, 비밀번호가 맞는지" 같은 규칙만 판단한다.
 *   - 실제 DB 작업은 기존 MemberDAO 가 그대로 담당한다. (MemberDAO 는 수정하지 않음)
 *
 * [schema.sql 에 맞춘 부분]
 *   - 로그인 ID는 member.email 컬럼 (UNIQUE) → 아이디 중복검사 = 이메일 중복검사
 *   - nickname(UNIQUE, NOT NULL), gender('M'/'F', NOT NULL) 도 가입 때 받아야 한다.
 *   - 솔트 컬럼이 없으므로 PasswordHasher 가 솔트+해시를 password_hash 한 칸에 합쳐 저장한다.
 *   - status 가 SUSPENDED(이용정지), WITHDRAWN(탈퇴)인 회원은 로그인을 막는다.
 */
public class AuthService {

    // ===== 입력 규칙 (정규식) =====
    // 이메일: 아이디@도메인.최상위도메인 형태 (간단한 형식 검사)
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final int EMAIL_MAX = 100;   // schema: email VARCHAR(100)

    // 비밀번호 길이: 8자 이상 16자 이하
    //   public 으로 열어 둔 이유: 경계값 테스트(PasswordBoundaryTest)와 화면 안내 문구에서 같은 숫자를 쓰기 위해.
    //   길이를 바꾸고 싶으면 이 두 숫자만 바꾸면 검사·메시지·테스트가 모두 따라 바뀐다.
    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 16;

    // 비밀번호 문자 규칙: 영문+숫자만, 두 종류 모두 포함
    //   (?=.*[A-Za-z]) 영문 최소 1개 / (?=.*\\d) 숫자 최소 1개 / [A-Za-z\\d]+ 영문·숫자로만 구성
    //   길이는 정규식에 넣지 않고 따로 검사한다. → "너무 짧음 / 너무 김 / 문자 규칙 위반"을 다른 메시지로 알려 줄 수 있다.
    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)[A-Za-z\\d]+$");

    // 닉네임: 한글·영문·숫자 2~10자 (schema 는 30자까지지만 화면에 보이기 좋게 10자로 제한)
    private static final Pattern NICKNAME_PATTERN = Pattern.compile("^[가-힣A-Za-z0-9]{2,10}$");

    // 동승 스타일: schema 의 ride_style VARCHAR(100)
    public static final int RIDE_STYLE_MAX = 100;

    private final MemberDAO memberDAO;

    /** 실제 프로그램에서 쓰는 생성자 */
    public AuthService() {
        this(new MemberDAO());
    }

    /** 테스트 때 가짜 DAO 를 넣을 수 있도록 열어 둔 생성자 */
    public AuthService(MemberDAO memberDAO) {
        this.memberDAO = memberDAO;
    }

    // =================================================================
    // 1. 중복검사 (회원가입 화면의 "중복확인" 버튼)
    // =================================================================

    /** 아이디(이메일) 사용 가능 여부. 사용 가능하면 true. */
    public boolean isEmailAvailable(String email) throws AuthException {
        String normalized = normalizeEmail(email);
        validateEmail(normalized);
        try {
            return !memberDAO.existsByEmail(normalized);
        } catch (SQLException e) {
            throw dbError(e);
        }
    }

    /** 닉네임 사용 가능 여부. schema 에서 nickname 도 UNIQUE 라서 같이 검사한다. */
    public boolean isNicknameAvailable(String nickname) throws AuthException {
        String trimmed = trim(nickname);
        validateNickname(trimmed);
        try {
            return !memberDAO.existsByNickname(trimmed);
        } catch (SQLException e) {
            throw dbError(e);
        }
    }

    // =================================================================
    // 2. 회원가입
    // =================================================================

    /**
     * 회원가입. 성공하면 새로 만들어진 member_id 를 돌려준다.
     *
     * @param gender "M" 또는 "F"
     */
    public long signUp(String email, String password, String passwordConfirm,
                       String nickname, String gender) throws AuthException {
        // 신분을 받지 않는 예전 방식 → "일반" 으로 가입 (기존 테스트·코드가 그대로 동작하도록 남겨 둔다)
        return signUp(email, password, passwordConfirm, nickname, gender, Member.Identity.GENERAL);
    }

    /**
     * 신분(학생/일반)까지 받는 회원가입.
     *
     * @param identity 학생(STUDENT) 또는 일반(GENERAL). 매칭할 때 상대의 "동승자 유형" 조건과 비교된다.
     *                 학생 확인 절차는 없다(자기 신고 방식). 이메일 인증을 계획에서 뺐기 때문.
     */
    public long signUp(String email, String password, String passwordConfirm,
                       String nickname, String gender, Member.Identity identity) throws AuthException {
        // (1) 입력값 정리 + 형식 검사 : DB 에 가기 전에 걸러서 불필요한 쿼리를 줄인다.
        String normalizedEmail = normalizeEmail(email);
        String trimmedNickname = trim(nickname);

        validateEmail(normalizedEmail);
        validatePassword(password);
        if (!password.equals(passwordConfirm)) {
            throw new AuthException("비밀번호 확인이 일치하지 않습니다.");
        }
        validateNickname(trimmedNickname);
        if (!"M".equals(gender) && !"F".equals(gender)) {
            throw new AuthException("성별을 선택해주세요.");
        }
        if (identity == null) {
            throw new AuthException("신분(학생/일반)을 선택해주세요.");
        }

        try {
            // (2) 중복검사 : "중복확인" 버튼을 눌렀더라도 가입 직전에 한 번 더 확인한다.
            if (memberDAO.existsByEmail(normalizedEmail)) {
                throw new AuthException("이미 사용 중인 아이디(이메일)입니다.");
            }
            if (memberDAO.existsByNickname(trimmedNickname)) {
                throw new AuthException("이미 사용 중인 닉네임입니다.");
            }

            // (3) Member 객체를 만들어 기존 MemberDAO.insert() 로 저장
            Member m = new Member();
            m.setEmail(normalizedEmail);
            m.setPasswordHash(PasswordHasher.encode(password)); // 원문 대신 해시 저장
            m.setNickname(trimmedNickname);
            m.setGender(gender);
            m.setIdentity(identity);                            // 신분 (학생/일반)
            m.setVirtual(false);                                // 실제 사용자
            return memberDAO.insert(m);

        } catch (SQLIntegrityConstraintViolationException e) {
            // (4) 마지막 안전장치: (2)와 (3) 사이에 누가 같은 값으로 먼저 가입하면
            //     DB 의 UNIQUE 제약조건이 INSERT 를 막고 이 예외가 발생한다.
            //     MySQL 메시지 예: "Duplicate entry 'a@b.com' for key 'member.uk_member_email'"
            String msg = String.valueOf(e.getMessage());
            if (msg.contains("uk_member_nickname")) {
                throw new AuthException("이미 사용 중인 닉네임입니다.", e);
            }
            throw new AuthException("이미 사용 중인 아이디(이메일)입니다.", e);
        } catch (SQLException e) {
            throw dbError(e);
        }
    }

    // =================================================================
    // 3. 로그인
    // =================================================================

    /**
     * 로그인. 성공하면 회원 정보(Member)를 돌려준다.
     * 돌려준 Member 의 memberId 를 합승 요청(RideRequestDAO) 등 다른 DAO 에 넘기면 된다.
     */
    public Member login(String email, String password) throws AuthException {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isEmpty() || password == null || password.isEmpty()) {
            throw new AuthException("아이디(이메일)와 비밀번호를 입력해주세요.");
        }

        Member member;
        try {
            member = memberDAO.findByEmail(normalizedEmail);
        } catch (SQLException e) {
            throw dbError(e);
        }

        // 보안: "아이디 없음"과 "비밀번호 틀림"을 같은 메시지로 보여준다.
        // (다르게 알려주면 어떤 이메일이 가입돼 있는지 알아낼 수 있다.)
        if (member == null || !PasswordHasher.matches(password, member.getPasswordHash())) {
            throw new AuthException("아이디 또는 비밀번호가 올바르지 않습니다.");
        }

        // 비밀번호가 맞는 사람에게만 계정 상태를 알려준다.
        if (member.getStatus() == Member.Status.SUSPENDED) {
            throw new AuthException("신고 누적으로 이용이 정지된 계정입니다.");
        }
        if (member.getStatus() == Member.Status.WITHDRAWN) {
            throw new AuthException("탈퇴한 계정입니다.");
        }

        // 로그인 이후에는 해시값이 필요 없으므로 지워서 화면 쪽에 넘기지 않는다.
        member.setPasswordHash(null);
        return member;
    }

    // =================================================================
    // 4. 프로필 수정 · 비밀번호 변경 (프로필 화면)
    // =================================================================

    /**
     * 닉네임과 동승 스타일 수정. 아이디(이메일)·성별은 바꿀 수 없다.
     *
     * @param rideStyle 비우면 "스타일 없음"(null)으로 저장
     * @return 실제로 저장된 닉네임 (앞뒤 공백 제거된 값)
     */
    public String updateProfile(long memberId, String nickname, String rideStyle) throws AuthException {
        String trimmedNickname = trim(nickname);
        validateNickname(trimmedNickname);
        String style = normalizeRideStyle(rideStyle);
        try {
            // 내 닉네임을 그대로 두는 건 괜찮고, "다른 사람" 이 쓰는 닉네임만 막는다
            if (memberDAO.existsByNicknameExcept(trimmedNickname, memberId)) {
                throw new AuthException("이미 사용 중인 닉네임입니다.");
            }
            if (!memberDAO.updateProfile(memberId, trimmedNickname, style)) {
                throw new AuthException("회원 정보를 찾을 수 없습니다.");
            }
            return trimmedNickname;
        } catch (SQLIntegrityConstraintViolationException e) {
            // 검사와 저장 사이에 다른 사람이 같은 닉네임으로 바꾼 경우 (UNIQUE 제약이 막아 줌)
            throw new AuthException("이미 사용 중인 닉네임입니다.", e);
        } catch (SQLException e) {
            throw dbError(e);
        }
    }

    /**
     * 비밀번호 변경. 현재 비밀번호가 맞아야 바꿀 수 있다.
     * (로그인한 채로 자리를 비운 사이에 다른 사람이 비밀번호를 바꾸는 것을 막기 위해)
     */
    public void changePassword(long memberId, String currentPassword, String newPassword,
                               String newPasswordConfirm) throws AuthException {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new AuthException("현재 비밀번호를 입력해주세요.");
        }
        validatePassword(newPassword);
        if (!newPassword.equals(newPasswordConfirm)) {
            throw new AuthException("새 비밀번호 확인이 일치하지 않습니다.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new AuthException("새 비밀번호가 현재 비밀번호와 같습니다.");
        }
        try {
            Member member = memberDAO.findById(memberId);
            if (member == null) {
                throw new AuthException("회원 정보를 찾을 수 없습니다.");
            }
            if (!PasswordHasher.matches(currentPassword, member.getPasswordHash())) {
                throw new AuthException("현재 비밀번호가 올바르지 않습니다.");
            }
            memberDAO.updatePasswordHash(memberId, PasswordHasher.encode(newPassword));
        } catch (SQLException e) {
            throw dbError(e);
        }
    }

    /** 동승 스타일 정리: 앞뒤 공백 제거, 비었으면 null, 100자 넘으면 오류. */
    public static String normalizeRideStyle(String rideStyle) throws AuthException {
        String style = (rideStyle == null) ? "" : rideStyle.trim();
        if (style.length() > RIDE_STYLE_MAX) {
            throw new AuthException("동승 스타일은 " + RIDE_STYLE_MAX + "자 이하로 입력해주세요. (지금 " + style.length() + "자)");
        }
        return style.isEmpty() ? null : style;
    }

    // =================================================================
    // 내부 도우미 메서드
    // =================================================================

    /** 앞뒤 공백 제거 + 소문자 변환 → "A@b.com" 과 "a@b.com" 이 따로 가입되는 것을 막는다. */
    private String normalizeEmail(String email) {
        return trim(email).toLowerCase();
    }

    private String trim(String s) {
        return (s == null) ? "" : s.trim();
    }

    private void validateEmail(String email) throws AuthException {
        if (email.isEmpty()) {
            throw new AuthException("아이디(이메일)를 입력해주세요.");
        }
        if (email.length() > EMAIL_MAX || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new AuthException("이메일 형식으로 입력해주세요. (예: taxi@sunmoon.ac.kr)");
        }
    }

    /**
     * 비밀번호 규칙 검사. 통과하면 아무 일도 없고, 어기면 AuthException 을 던진다.
     *
     * public static 으로 바꾼 이유
     *  - DB 를 전혀 쓰지 않는 순수한 규칙 검사라서 객체(memberDAO)가 필요 없다.
     *  - 그래서 DB 없이도 경계값 테스트를 돌릴 수 있고, 화면에서 입력 중에 미리 검사하는 데도 쓸 수 있다.
     *
     * 검사 순서: 빈 값 → 길이(짧음/김) → 문자 규칙
     *  길이를 먼저 보는 이유: "abc"처럼 짧고 숫자도 없는 경우, 사용자에게 더 고치기 쉬운 "길이" 문제를 먼저 알려 준다.
     */
    public static void validatePassword(String password) throws AuthException {
        if (password == null || password.isEmpty()) {
            throw new AuthException("비밀번호를 입력해주세요.");
        }
        if (password.length() < PASSWORD_MIN) {
            throw new AuthException("비밀번호는 " + PASSWORD_MIN + "자 이상이어야 합니다. (현재 " + password.length() + "자)");
        }
        if (password.length() > PASSWORD_MAX) {
            throw new AuthException("비밀번호는 " + PASSWORD_MAX + "자 이하여야 합니다. (현재 " + password.length() + "자)");
        }
        if (!PASSWORD_PATTERN.matcher(password).matches()) {
            throw new AuthException("비밀번호는 영문과 숫자를 모두 포함해야 합니다. (특수문자·공백 불가)");
        }
    }

    private void validateNickname(String nickname) throws AuthException {
        if (nickname.isEmpty()) {
            throw new AuthException("닉네임을 입력해주세요.");
        }
        if (!NICKNAME_PATTERN.matcher(nickname).matches()) {
            throw new AuthException("닉네임은 한글·영문·숫자 2~10자로 입력해주세요.");
        }
    }

    /** DB 오류는 사용자에게 자세한 SQL 내용을 보여주지 않고, 원인은 cause 에 담아 둔다. */
    private AuthException dbError(SQLException e) {
        return new AuthException("서버(DB) 연결에 문제가 발생했습니다. 잠시 후 다시 시도해주세요.", e);
    }
}
