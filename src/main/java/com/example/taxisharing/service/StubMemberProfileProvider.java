package com.example.taxisharing.service;

import com.example.taxisharing.dto.MemberType;
import org.springframework.stereotype.Component;

/** 서버 B 연동 전 임시 구현: 모두 학생, 평점 없음 */
@Component
public class StubMemberProfileProvider implements MemberProfileProvider {

    @Override
    public MemberProfile get(String userId) {
        return new MemberProfile(MemberType.STUDENT, null);
    }
}
