package com.example.taxisharing.dto;

/** 동승자 조건. ANY: 누구나, SAME_TYPE: 같은 회원 유형(memberType)끼리만 */
public enum PartnerType {
    ANY("누구나"),
    SAME_TYPE("같은 유형끼리");

    private final String label;

    PartnerType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 문자열 -> enum. 없으면 null, 잘못된 값이면 IllegalArgumentException */
    public static PartnerType parse(String value) {
        if (value == null || value.isBlank()) return null;
        return PartnerType.valueOf(value.trim().toUpperCase());
    }
}
