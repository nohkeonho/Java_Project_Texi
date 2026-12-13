package taxi.model;

import java.time.LocalDateTime;

/**
 * favorite_place 테이블의 한 행(즐겨찾기 장소 1개)을 담는 클래스.
 *
 * 예) 별칭 "집" / 구역 이름 "선문대 기숙사 앞" / 좌표 (36.800500, 127.077000)
 * 호출 화면에서 즐겨찾기를 고르면 placeName·lat·lng 를 그대로 출발지나 도착지 칸에 넣으면 된다.
 *
 * 계획서의 개인정보 대책에 맞춰, 정확한 주소가 아니라 "구역 이름 + 좌표"만 저장한다.
 */
public class FavoritePlace {

    private long favoriteId;
    private long memberId;
    private String alias;        // 사용자가 붙인 이름 (예: "집", "학교")
    private String placeName;    // 구역 이름 (예: "선문대 기숙사 앞")
    private double lat;
    private double lng;
    private LocalDateTime createdAt;

    public FavoritePlace() {
    }

    /** 새로 저장할 때 쓰는 편의 생성자 (번호·생성시각은 DB 가 정해 준다) */
    public FavoritePlace(long memberId, String alias, String placeName, double lat, double lng) {
        this.memberId = memberId;
        this.alias = alias;
        this.placeName = placeName;
        this.lat = lat;
        this.lng = lng;
    }

    public long getFavoriteId() { return favoriteId; }
    public void setFavoriteId(long favoriteId) { this.favoriteId = favoriteId; }
    public long getMemberId() { return memberId; }
    public void setMemberId(long memberId) { this.memberId = memberId; }
    public String getAlias() { return alias; }
    public void setAlias(String alias) { this.alias = alias; }
    public String getPlaceName() { return placeName; }
    public void setPlaceName(String placeName) { this.placeName = placeName; }
    public double getLat() { return lat; }
    public void setLat(double lat) { this.lat = lat; }
    public double getLng() { return lng; }
    public void setLng(double lng) { this.lng = lng; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    /** JComboBox 등에 그대로 넣으면 이 문자열이 보인다. 예) "집 - 선문대 기숙사 앞" */
    @Override
    public String toString() {
        return alias + " - " + placeName;
    }
}
