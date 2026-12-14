package com.example.taxisharing.service;

import com.example.taxisharing.dto.MemberType;
import org.springframework.stereotype.Component;

/**
 * 서버 B 연동 전 임시 구현: 모두 학생, 평점 없음.
 * 통합 4단계부터는 DbMemberProfileProvider(@Primary)가 대신 쓰인다. DB 없이 서버 A 만 시험할 때를 위해 남겨 둔다.
 */
@Component
public class StubMemberProfileProvider implements MemberProfileProvider {

    @Override
    public MemberProfile get(String userId) {
        return new MemberProfile(MemberType.STUDENT, null);
    }
}
