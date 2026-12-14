package taxi.map;

import java.awt.geom.Point2D;
import java.util.List;

import taxi.algorithm.ScoreBasedMatcher.LatLng;

/**
 * 위도·경도 ↔ 지도 이미지의 픽셀 위치 변환 (통합 9단계: 경로 선 그리기).
 *
 * 카카오 정적 지도 API 는 선(경로)을 그려 주지 않는다. 그래서
 *  1) 지도 중심과 확대 레벨을 "우리가" 정해서 이미지를 받고
 *  2) 길찾기 API 가 준 도로 좌표를 이 클래스로 픽셀 위치로 바꾼 뒤
 *  3) 이미지 위에 직접 선을 그린다. (RouteOverlay)
 *
 * [계산 방법] 지도 한 장은 몇 km 정도로 좁아서, 지구를 평면으로 봐도 오차가 아주 작다.
 *   가로(동서) 거리 = 경도 차이 x (1도당 111,320m) x cos(위도)   ← 위도가 높을수록 경도 1도가 짧아진다
 *   세로(남북) 거리 = 위도 차이 x (1도당 110,540m)
 *   픽셀 = 거리(m) / (1픽셀이 몇 m 인지)
 *
 * [1픽셀 = 몇 m] 카카오 지도는 레벨이 1 오를 때마다 2배씩 넓게 보인다.
 *   레벨 1 에서 1픽셀 = 0.25m 로 잡았다. (레벨 3 = 1m, 레벨 8 = 32m)
 *   카카오가 이 값을 문서로 공개하지 않아서, 실제 지도와 선이 어긋나면
 *   map.properties 의 kakao.map.scale.adjust 로 보정한다. (MapSmokeTest 의 보정 이미지로 확인)
 */
public final class MapProjection {

    static final double BASE_METERS_PER_PIXEL = 0.25;   // 레벨 1 기준
    static final int MIN_LEVEL = 1;
    static final int MAX_LEVEL = 14;
    private static final double METERS_PER_DEG_LAT = 110_540.0;
    private static final double METERS_PER_DEG_LNG = 111_320.0;   // 적도 기준, cos(위도) 를 곱해서 쓴다

    // 점들이 이미지 가장자리에 붙지 않게 남기는 여백 (가로 80%, 세로 70% 안에 들어오게)
    // 세로를 더 남기는 이유: 마커 핀은 좌표보다 위쪽으로 솟아 있어서 위가 잘리기 쉽다
    private static final double FILL_X = 0.80;
    private static final double FILL_Y = 0.70;

    private final LatLng center;
    private final int level;
    private final double metersPerPixel;   // "요청한 크기" 기준 1픽셀의 거리
    private final int requestWidth;

    MapProjection(LatLng center, int level, double metersPerPixel, int requestWidth) {
        this.center = center;
        this.level = level;
        this.metersPerPixel = metersPerPixel;
        this.requestWidth = requestWidth;
    }

    /** 레벨별 1픽셀의 거리(m). adjust 는 보정값 (기본 1.0) */
    public static double metersPerPixel(int level, double adjust) {
        return BASE_METERS_PER_PIXEL * Math.pow(2, level - 1) * adjust;
    }

    /**
     * 주어진 점들이 모두 여백 안에 들어오는 "가장 확대된" 레벨과 중심을 고른다.
     *
     * @param width  요청할 이미지 가로 (px)
     * @param height 요청할 이미지 세로 (px)
     */
    public static MapProjection fit(List<LatLng> points, int width, int height, double adjust) {
        if (points.isEmpty()) {
            throw new IllegalArgumentException("점이 하나도 없습니다.");
        }
        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (LatLng p : points) {
            minLat = Math.min(minLat, p.lat);
            maxLat = Math.max(maxLat, p.lat);
            minLng = Math.min(minLng, p.lng);
            maxLng = Math.max(maxLng, p.lng);
        }
        LatLng center = new LatLng((minLat + maxLat) / 2, (minLng + maxLng) / 2);
        double spanX = (maxLng - minLng) * METERS_PER_DEG_LNG * Math.cos(Math.toRadians(center.lat));
        double spanY = (maxLat - minLat) * METERS_PER_DEG_LAT;

        int level = MAX_LEVEL;
        for (int lv = MIN_LEVEL; lv <= MAX_LEVEL; lv++) {   // 확대된 레벨부터 차례로 맞춰 본다
            double mpp = metersPerPixel(lv, adjust);
            if (spanX / mpp <= width * FILL_X && spanY / mpp <= height * FILL_Y) {
                level = lv;
                break;
            }
        }
        return new MapProjection(center, level, metersPerPixel(level, adjust), width);
    }

    /**
     * 좌표 → 받은 이미지 위의 픽셀 위치.
     * 받은 이미지는 요청 크기의 몇 배(scale=2)일 수 있어서, 실제 이미지 크기로 배율을 계산한다.
     */
    public Point2D.Double toImagePixel(LatLng p, int imageWidth, int imageHeight) {
        double scale = (double) imageWidth / requestWidth;
        double dx = (p.lng - center.lng) * METERS_PER_DEG_LNG * Math.cos(Math.toRadians(center.lat));
        double dy = (p.lat - center.lat) * METERS_PER_DEG_LAT;
        double x = imageWidth / 2.0 + dx / metersPerPixel * scale;
        double y = imageHeight / 2.0 - dy / metersPerPixel * scale;   // 화면은 아래로 갈수록 y 가 커진다 → 북쪽은 빼기
        return new Point2D.Double(x, y);
    }

    public LatLng getCenter() { return center; }
    public int getLevel() { return level; }
    public double getMetersPerPixel() { return metersPerPixel; }
}
