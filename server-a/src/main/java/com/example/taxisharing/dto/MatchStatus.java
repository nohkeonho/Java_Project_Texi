package com.example.taxisharing.dto;

/** 1주차 합의 상태값(대기중/매칭됨/탑승중/완료) + 서버 내부용 EXPIRED/CANCELED/ERROR */
public enum MatchStatus {
    WAITING("대기중"),
    MATCHED("매칭됨"),
    IN_RIDE("탑승중"),
    COMPLETED("완료"),
    EXPIRED("만료"),
    CANCELED("취소"),
    ERROR("오류");

    private final String label;

    MatchStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 매칭된 그룹의 상태 전이 규칙: MATCHED -> IN_RIDE -> COMPLETED */
    public boolean canTransitionTo(MatchStatus next) {
        return switch (this) {
            case MATCHED -> next == IN_RIDE || next == CANCELED;
            case IN_RIDE -> next == COMPLETED;
            default -> false;
        };
    }
}
