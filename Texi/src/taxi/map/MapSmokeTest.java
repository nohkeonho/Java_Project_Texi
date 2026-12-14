package taxi.map;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import taxi.algorithm.ScoreBasedMatcher.LatLng;

/**
 * 지도 API 키가 제대로 동작하는지 확인하는 프로그램. (DbSmokeTest 의 지도 버전)
 *
 * [실행 전] Texi 프로젝트 폴더에 map.properties 를 만들고 REST API 키를 넣는다. (map.properties.example 참고)
 * [실행]    Eclipse 에서 이 파일을 열고 Run As > Java Application
 *
 * 세 가지 API 를 한 번씩 불러 보고, 지도 이미지를 map_test.png 로 저장한다.
 * 모두 성공하면 경로 선 보정 이미지 map_route_test.png 도 만든다. (통합 9단계)
 * (map_test.png 는 Texi 프로젝트 폴더에 생긴다. F5 로 새로고침하면 Eclipse 에서도 보인다)
 */
public class MapSmokeTest {

    /**
     * 경로 선이 실제 지도와 맞는지 눈으로 확인하는 이미지 (map_route_test.png).
     *  - 카카오가 그린 핀 : 실제 위치
     *  - 빨간 동그라미     : 우리 계산(MapProjection)으로 구한 같은 위치
     * 핀 끝(뾰족한 아래쪽)이 빨간 동그라미 가운데에 오면 계산이 맞는 것이다.
     */
    private static void saveRouteCalibration(KakaoMapClient client, MapConfig config, LatLng from, LatLng to) {
        try {
            KakaoMapClient.DriveResult r = client.driving(from, List.of(), to);
            List<LatLng> all = new java.util.ArrayList<>(r.path);
            all.add(from);
            all.add(to);
            MapProjection proj = MapProjection.fit(all, 400, 420, config.getScaleAdjust());
            BufferedImage map = client.staticMap(List.of(from, to), 400, 420, proj.getCenter(), proj.getLevel());
            BufferedImage img = RouteOverlay.draw(map, r.path, proj);

            java.awt.Graphics2D g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(java.awt.Color.RED);
            g.setStroke(new java.awt.BasicStroke(4f));
            for (LatLng p : List.of(from, to)) {
                java.awt.geom.Point2D.Double px = proj.toImagePixel(p, img.getWidth(), img.getHeight());
                g.drawOval((int) px.x - 14, (int) px.y - 14, 28, 28);
            }
            g.dispose();

            File out = new File("map_route_test.png");
            ImageIO.write(img, "png", out);
            System.out.println("5) 경로 선 보정 이미지 (도로 좌표 " + r.path.size() + "개, 레벨 " + proj.getLevel()
                    + ", 보정값 " + config.getScaleAdjust() + ") → " + out.getAbsolutePath());
            System.out.println("   핀 끝이 빨간 동그라미 가운데에 오면 정상입니다. 어긋나면 이 이미지를 보여 주세요.");
            if (r.path.isEmpty()) {
                System.out.println("   (길찾기 응답에 도로 좌표가 없어 선은 그려지지 않았습니다)");
            }
        } catch (MapApiException | IOException e) {
            System.out.println("5) 경로 선 보정 이미지 실패: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        MapConfig config = MapConfig.load();
        System.out.println("1) 설정: " + config.describe());
        if (!config.isUsable()) {
            System.out.println("   → map.properties 에 kakao.rest.key 를 넣고 다시 실행하세요.");
            return;
        }
        KakaoMapClient client = new KakaoMapClient(config);
        LatLng cheonan = new LatLng(36.805, 127.115);
        int ok = 0;

        // 2) 장소 검색
        try {
            KakaoMapClient.FoundPlace p = client.searchKeyword("선문대학교", cheonan, 20000);
            System.out.println("2) 장소 검색 '선문대학교' → " + (p == null ? "결과 없음" : p + " / " + p.address));
            ok++;
        } catch (MapApiException e) {
            System.out.println("2) 장소 검색 실패: " + e.getMessage());
        }

        // 3) 자동차 길찾기 (선문대 정문 → 천안종합버스터미널)
        LatLng sunmoon = new LatLng(36.799000, 127.075000);
        LatLng terminal = new LatLng(36.819700, 127.156300);
        try {
            KakaoMapClient.DriveResult r = client.driving(sunmoon, List.of(), terminal);
            System.out.println("3) 길찾기 선문대 → 천안터미널 : " + r);
            ok++;
        } catch (MapApiException e) {
            System.out.println("3) 길찾기 실패: " + e.getMessage());
            System.out.println("   → 401/403 이면 카카오 디벨로퍼스에서 '카카오내비' 사용 설정도 켜져 있는지 확인하세요.");
        }

        // 4) 정적 지도 이미지
        try {
            BufferedImage img = client.staticMap(List.of(sunmoon, terminal), 400, 420);
            File out = new File("map_test.png");
            ImageIO.write(img, "png", out);
            System.out.println("4) 지도 이미지 " + img.getWidth() + "x" + img.getHeight() + " → " + out.getAbsolutePath());
            ok++;
        } catch (MapApiException | IOException e) {
            System.out.println("4) 지도 이미지 실패: " + e.getMessage());
        }

        // 5) 경로 선 보정 이미지 (통합 9단계)
        if (ok == 3) {
            saveRouteCalibration(client, config, sunmoon, terminal);
        }

        System.out.println();
        System.out.println(ok == 3 ? "결과: 3개 모두 성공! 앱에서 실제 지도·도로 거리를 사용합니다."
                : "결과: " + ok + "/3 성공. 실패한 기능은 앱에서 예전 방식(그림 지도·직선거리)으로 동작합니다.");
    }
}
