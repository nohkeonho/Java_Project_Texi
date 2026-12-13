package com.example.taxisharing.dto;

import java.time.LocalDateTime;

public class RideRequestDto {
    private long requestId;
    private String userId;
    private String departure;
    private String destination;
    private double startLat;
    private double startLng;
    private double endLat;
    private double endLng;
    private LocalDateTime departureTime;
    private int passengerCount;
    private LocalDateTime createdAt; // 서버가 설정
    private String partnerType;      // ANY(기본) | SAME_TYPE
    private Integer maxPassengers;   // 이 합승의 최대 총 탑승 인원 (1~4, 기본 4)

    public static final int DEFAULT_MAX_PASSENGERS = 4;

    /** 입력 검증. 문제가 없으면 null, 있으면 오류 메시지 반환 */
    public String validationError() {
        if (userId == null || userId.isBlank()) return "userId가 필요합니다.";
        if (!validCoord(startLat, startLng)) return "출발 좌표가 올바르지 않습니다.";
        if (!validCoord(endLat, endLng)) return "도착 좌표가 올바르지 않습니다.";
        // 택시 정원은 4명이므로 한 요청은 최대 3명까지만 받습니다.
        // (4명이 한 번에 요청하면 다른 사람이 탈 자리가 없어 절대 매칭되지 않음. Swing 앱과 같은 규칙)
        if (passengerCount < 1 || passengerCount > 3) return "탑승 인원은 1~3명이어야 합니다.";
        // [4주차 서버 A + 통합] maxPassengers = 나 포함 택시 전체 희망 인원 (Swing 앱의 "동승인원" 과 같은 뜻)
        //   Swing 앱 규칙과 맞춰 2~4명, 그리고 내 일행 수보다 커야 합승 상대가 탈 자리가 생긴다.
        if (maxPassengers != null && (maxPassengers < 2 || maxPassengers > 4)) {
            return "maxPassengers는 2~4 사이여야 합니다.";
        }
        if (passengerCount >= resolveMaxPassengers()) {
            return "maxPassengers(" + resolveMaxPassengers() + ")는 탑승 인원(" + passengerCount + ")보다 커야 합니다.";
        }
        try {
            PartnerType.parse(partnerType);
        } catch (IllegalArgumentException e) {
            return "partnerType은 ANY 또는 SAME_TYPE이어야 합니다.";
        }
        return null;
    }

    /** 미지정이면 ANY */
    public PartnerType resolvePartnerType() {
        PartnerType t = PartnerType.parse(partnerType);
        return t != null ? t : PartnerType.ANY;
    }

    /** 미지정이면 4 */
    public int resolveMaxPassengers() {
        return maxPassengers != null ? maxPassengers : DEFAULT_MAX_PASSENGERS;
    }

    private static boolean validCoord(double lat, double lng) {
        if (lat == 0.0 && lng == 0.0) return false; // 누락된 값
        return lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
    }

    /** 알고리즘 모듈 입력용 배열: [id, 출발위도, 출발경도, 도착위도, 도착경도, 인원] */
    public double[] toAlgorithmArray(Long id) {
        return new double[]{
                id != null ? id.doubleValue() : (double) requestId,
                startLat,
                startLng,
                endLat,
                endLng,
                (double) Math.max(1, passengerCount)
        };
    }

    public long getRequestId() { return requestId; }
    public void setRequestId(long requestId) { this.requestId = requestId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getDeparture() { return departure; }
    public void setDeparture(String departure) { this.departure = departure; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public double getStartLat() { return startLat; }
    public void setStartLat(double startLat) { this.startLat = startLat; }
    public double getStartLng() { return startLng; }
    public void setStartLng(double startLng) { this.startLng = startLng; }
    public double getEndLat() { return endLat; }
    public void setEndLat(double endLat) { this.endLat = endLat; }
    public double getEndLng() { return endLng; }
    public void setEndLng(double endLng) { this.endLng = endLng; }
    public LocalDateTime getDepartureTime() { return departureTime; }
    public void setDepartureTime(LocalDateTime departureTime) { this.departureTime = departureTime; }
    public int getPassengerCount() { return passengerCount; }
    public void setPassengerCount(int passengerCount) { this.passengerCount = passengerCount; }
    public String getPartnerType() { return partnerType; }
    public void setPartnerType(String partnerType) { this.partnerType = partnerType; }
    public Integer getMaxPassengers() { return maxPassengers; }
    public void setMaxPassengers(Integer maxPassengers) { this.maxPassengers = maxPassengers; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
