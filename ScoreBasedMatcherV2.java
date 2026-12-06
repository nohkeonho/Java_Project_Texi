// 1. 신분 및 희망 동승자 유형 열거형 (클래스 상단에 추가)
public enum MemberType {
    STUDENT, GENERAL
}

public enum PartnerType {
    ANY, STUDENT, GENERAL
}

// 2. 상호 동승자 유형 조건 필수 필터 메서드
public boolean isPartnerTypeCompatible(List<UserRequest> group, UserRequest candidate) {
    for (UserRequest member : group) {
        // 기존 그룹원이 새 후보의 신분을 허용하는지 확인
        if (!matchesCondition(member.partnerType, candidate.memberType)) {
            return false;
        }
        // 새 후보가 기존 그룹원의 신분을 허용하는지 확인
        if (!matchesCondition(candidate.partnerType, member.memberType)) {
            return false;
        }
    }
    return true;
}

private boolean matchesCondition(PartnerType desiredPartner, MemberType actualMember) {
    if (desiredPartner == PartnerType.ANY) {
        return true;
    }
    if (desiredPartner == PartnerType.STUDENT) {
        return actualMember == MemberType.STUDENT;
    }
    if (desiredPartner == PartnerType.GENERAL) {
        return actualMember == MemberType.GENERAL;
    }
    return false;
}
// 11번 항목: 그룹 내 maxPassengers 최솟값 계산
public int getGroupAllowedMaxPassengers(List<UserRequest> users) {
    int minAllowed = 4; // 택시 시스템 기본 최대 정원
    for (UserRequest u : users) {
        if (u.maxPassengers < minAllowed) {
            minAllowed = u.maxPassengers;
        }
    }
    return minAllowed;
}

// 매칭 후보 검사 시 적용 예시
// 새 후보를 넣었을 때의 그룹 허용 최대 인원을 계산해 초과하면 탈락
List<UserRequest> tempGroup = new ArrayList<>(group);
tempGroup.add(candidate);
int allowedMax = getGroupAllowedMaxPassengers(tempGroup);

if (currentPassengers + candidate.passengerCount > allowedMax) {
    continue; // 누군가 희망한 최대 인원(예: 2명)을 넘기므로 매칭 불가
}
// 1. 반경 확장 관련 상수 설정
private static final double BASE_PICKUP_RADIUS_KM = 1.5;      // 0단계 기본 반경 (1.5km)
private static final double RADIUS_STEP_INCREMENT_KM = 0.7;   // 단계당 확장 거리 (+0.7km)
private static final double RADIUS_STEP_PENALTY_SCORE = 5.0;  // 단계당 감점 (-5.0점)

// 2. 반경 단계(expansionStep)를 받아 동적으로 반경을 넓혀 매칭하는 메서드
public List<MatchResult> match(List<UserRequest> queue, long currentTimeMillis, int expansionStep) {
    int safeStep = Math.max(0, Math.min(2, expansionStep)); // 0~2단계 제한
    double dynamicPickupRadiusKm = BASE_PICKUP_RADIUS_KM + (safeStep * RADIUS_STEP_INCREMENT_KM);
    
    // 계산된 dynamicPickupRadiusKm 반경으로 매칭 실행
    return matchWithRadius(queue, currentTimeMillis, dynamicPickupRadiusKm, safeStep);
}

// 3. 점수 산출 시 확장 단계별 감점 적용
double stepPenalty = Math.max(0, expansionStep) * RADIUS_STEP_PENALTY_SCORE;
double finalScore = Math.max(0.0, (overlapScore + detourScore + waitScore + ratingScore) - stepPenalty);
// 7번 항목: 지도 URL 마커 파라미터 생성 (첫 출발=초록, 중간 경유=파랑, 최종 도착=빨강)
public String buildRouteMapUrl(List<Waypoint> waypoints) {
    if (waypoints == null || waypoints.isEmpty()) {
        return "";
    }
    StringBuilder sb = new StringBuilder("https://maps.example.com/staticmap?");
    List<String> markerParams = new ArrayList<>();

    for (int i = 0; i < waypoints.size(); i++) {
        Waypoint wp = waypoints.get(i);
        String color;
        String label;

        if (i == 0) {
            color = "green"; // 첫 출발지: 초록 마커
            label = "S";
        } else if (wp.type == StopType.DROPOFF || i == waypoints.size() - 1) {
            color = "red";   // 최종 도착지: 빨강 마커
            label = "E";
        } else {
            color = "blue";  // 중간 경유 픽업지: 파랑 마커
            label = "W" + i;
        }

        String markerValue = String.format(
                "color:%s|label:%s|%.6f,%.6f",
                color, label, wp.location.lat, wp.location.lng
        );
        markerParams.add("markers=" + encodeUrlParam(markerValue));
    }

    // 지도 중심 좌표는 첫 출발지와 최종 도착지의 중간 지점으로 설정
    Waypoint first = waypoints.get(0);
    Waypoint last = waypoints.get(waypoints.size() - 1);
    double centerLat = (first.location.lat + last.location.lat) / 2.0;
    double centerLng = (first.location.lng + last.location.lng) / 2.0;

    sb.append(String.format("center=%.6f,%.6f&zoom=14&size=600x400&", centerLat, centerLng));
    sb.append(String.join("&", markerParams));
    return sb.toString();
}
// 8번 선택 항목: 픽셀 <-> 위경도 양방향 변환 유틸리티
public static class GeoPixelConverter {
    private final double centerLat;
    private final double centerLng;
    private final int zoom;
    private final int mapWidthPx;
    private final int mapHeightPx;

    public GeoPixelConverter(double centerLat, double centerLng, int zoom, int mapWidthPx, int mapHeightPx) {
        this.centerLat = centerLat;
        this.centerLng = centerLng;
        this.zoom = zoom;
        this.mapWidthPx = mapWidthPx;
        this.mapHeightPx = mapHeightPx;
    }

    // 위경도(lat, lng) -> 지도 화면 픽셀(x, y) 변환
    public int[] latLngToPixel(double lat, double lng) {
        double scale = 256.0 * Math.pow(2, zoom);
        double centerWorldX = (centerLng + 180.0) / 360.0 * scale;
        double centerSinLat = Math.sin(Math.toRadians(centerLat));
        double centerWorldY = (0.5 - Math.log((1 + centerSinLat) / (1 - centerSinLat)) / (4 * Math.PI)) * scale;

        double worldX = (lng + 180.0) / 360.0 * scale;
        double sinLat = Math.sin(Math.toRadians(lat));
        double worldY = (0.5 - Math.log((1 + sinLat) / (1 - sinLat)) / (4 * Math.PI)) * scale;

        int px = (int) Math.round((mapWidthPx / 2.0) + (worldX - centerWorldX));
        int py = (int) Math.round((mapHeightPx / 2.0) + (worldY - centerWorldY));
        return new int[]{px, py};
    }

    // 지도 화면 픽셀(x, y) -> 위경도(LatLng) 변환
    public LatLng pixelToLatLng(int px, int py) {
        double scale = 256.0 * Math.pow(2, zoom);
        double centerWorldX = (centerLng + 180.0) / 360.0 * scale;
        double centerSinLat = Math.sin(Math.toRadians(centerLat));
        double centerWorldY = (0.5 - Math.log((1 + centerSinLat) / (1 - centerSinLat)) / (4 * Math.PI)) * scale;

        double worldX = centerWorldX + (px - (mapWidthPx / 2.0));
        double worldY = centerWorldY + (py - (mapHeightPx / 2.0));

        double lng = (worldX / scale) * 360.0 - 180.0;
        double n = Math.PI - 2.0 * Math.PI * (worldY / scale);
        double lat = Math.toDegrees(Math.atan(0.5 * (Math.exp(n) - Math.exp(-n))));
        return new LatLng(lat, lng);
    }
}
