package com.example.taxisharing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 매칭 결과에 포함되는 동승자 정보 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MemberInfoDto(String userId, MemberType memberType, Double avgRating) {
}
