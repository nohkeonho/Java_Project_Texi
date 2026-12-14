package com.example.taxisharing.service;

import java.sql.SQLException;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.example.taxisharing.dto.MemberType;

import taxi.dao.MemberDAO;
import taxi.model.Member;

/**
 * 회원 유형(학생/일반)·평균 평점을 실제 회원 DB(서버 B 의 member 테이블)에서 읽는 구현.  (통합 4단계)
 *
 * [왜 만들었나]
 *   서버 A 4주차 코드는 서버 B 연동 전이라 StubMemberProfileProvider(모두 "학생", 평점 없음)를 썼다.
 *   그러면 partnerType = SAME_TYPE("같은 유형끼리") 조건이 항상 통과해서 의미가 없다.
 *   통합본에는 member.identity(학생/일반) 컬럼이 생겼으므로 그 값을 그대로 쓴다.
 *
 * [@Primary]
 *   MemberProfileProvider 를 구현한 빈이 두 개(Stub, 이 클래스)라서, Spring 이 이쪽을 우선해서 넣어 주도록 표시한다.
 *   (Stub 은 DB 없이 서버 A 만 따로 돌려 볼 때를 위해 지우지 않고 남겨 둔다)
 *
 * [userId 해석]  STOMP 테스트 페이지(stomp_test.html)는 아이디 칸에 아무 글자나 넣을 수 있으므로
 *   - 숫자면 회원 번호(member_id), "@" 가 있으면 이메일로 찾는다.
 *   - DB 에 없는 아이디(예: "user1")이거나 DB 연결에 실패하면 기본값(일반, 평점 없음)으로 본다.
 *     → 기본값을 "일반" 으로 둔 이유: 회원가입 기본값(Member.Identity.GENERAL)과 같게 하려고.
 */
@Primary
@Component
public class DbMemberProfileProvider implements MemberProfileProvider {

    private static final MemberProfile UNKNOWN = new MemberProfile(MemberType.GENERAL, null);

    private final MemberDAO memberDAO = new MemberDAO();

    @Override
    public MemberProfile get(String userId) {
        Member m;
        try {
            m = findMember(userId);
        } catch (SQLException | RuntimeException e) {
            // 매칭 도중 DB 문제로 전체가 멈추지 않게, 조건 비교만 기본값으로 하고 계속 진행한다
            System.err.println("[서버 A] 회원 정보 조회 실패 (" + userId + "): " + e.getMessage());
            return UNKNOWN;
        }
        if (m == null) {
            return UNKNOWN;
        }
        // 이름이 같아서(STUDENT/GENERAL) 바로 바꿀 수 있다. 신분이 비어 있으면 기본값(일반)
        MemberType type = (m.getIdentity() == null) ? MemberType.GENERAL : MemberType.valueOf(m.getIdentity().name());
        // 받은 평점이 하나도 없으면 평균 0.0 이 아니라 "평점 없음(null)" 으로 보내야 화면이 "신규" 로 보여 줄 수 있다
        Double avg = (m.getRatingCount() == 0) ? null : m.getAvgRating();
        return new MemberProfile(type, avg);
    }

    /** userId → 회원. 숫자면 회원 번호, "@" 가 있으면 이메일, 그 밖에는 찾지 않음(null) */
    private Member findMember(String userId) throws SQLException {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        String id = userId.trim();
        if (id.matches("\\d{1,18}")) {
            return memberDAO.findById(Long.parseLong(id));
        }
        if (id.contains("@")) {
            return memberDAO.findByEmail(id);
        }
        return null;
    }
}
