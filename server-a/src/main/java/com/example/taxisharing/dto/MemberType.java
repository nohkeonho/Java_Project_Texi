package com.example.taxisharing.dto;

/** 회원 유형. 실제 값은 서버 B(회원 DB)와 맞출 것 */
public enum MemberType {
    STUDENT("학생"),
    GENERAL("일반");

    private final String label;

    MemberType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
