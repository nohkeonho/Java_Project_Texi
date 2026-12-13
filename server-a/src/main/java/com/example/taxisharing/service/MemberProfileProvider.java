package com.example.taxisharing.service;

/**
 * 회원 유형·평균 평점 조회.
 * TODO(3주차): [필요 연동] 서버 B의 평점 조회 API / 회원 DB
 *  - 입력: userId / 출력: memberType, 평균 평점(없으면 null)
 *  - 서버 B가 준비되면 이 인터페이스를 구현한 클래스를 @Primary로 등록해 StubMemberProfileProvider 대체.
 */
public interface MemberProfileProvider {
    MemberProfile get(String userId);
}
