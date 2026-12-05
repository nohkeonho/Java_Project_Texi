package com.example.taxisharing.service;

import com.example.taxisharing.dto.MemberType;

/** 회원 프로필. avgRating은 평점이 없으면 null */
public record MemberProfile(MemberType memberType, Double avgRating) {
}
