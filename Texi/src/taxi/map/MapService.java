package taxi.map;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import taxi.algorithm.ScoreBasedMatcher.LatLng;

/**
 * 지도 기능의 "창구". 앱의 다른 코드는 KakaoMapClient 대신 이 클래스만 쓴다.
 *
 * 하는 일
 *  1) 키가 없거나 API 가 실패하면 null 을 돌려준다 → 부르는 쪽(AppService, 화면)이 예전 방식으로 계산한다.
 *     (시연 중 인터넷이 끊겨도 앱이 멈추지 않게 하는 것이 가장 중요하다)
 *  2) 같은 질문은 한 번만 API 에 묻는다 (캐시). 무료 사용량을 아끼고, 화면도 더 빨리 뜬다.
 *     캐시는 프로그램이 켜져 있는 동안 메모리에만 두고 파일·DB 에 저장하지 않는다.
 *
 * 여러 스레드(화면의 SwingWorker 등)에서 동시에 불릴 수 있어서 캐시를 쓰는 메서드는 synchronized 로 막았다.
 */
public class MapService {

    // 장소 검색 기준점: 천안·아산 일대 (선문대와 천안터미널 사이 즈음), 반경 20km
    private static final LatLng SEARCH_CENTER = new LatLng(36.805, 127.115);
    private static final int SEARCH_RADIUS_M = 20000;
    private static final int CACHE_LIMIT = 100;   // 캐시 최대 개수 (넘으면 가장 오래 안 쓴 것부터 버림)

    private static MapService instance;

    private final MapConfig config;
    private final KakaoMapClient client;   // 키가 없으면 null

    // 캐시: Optional.empty() 는 "물어봤는데 결과가 없었다" 를 뜻한다 (실패와 구분하려고)
    private final Map<String, Optional<KakaoMapClient.FoundPlace>> placeCache = lruMap();
    private final Map<String, KakaoMapClient.DriveResult> driveCache = lruMap();
    private final Map<String, BufferedImage> imageCache = lruMap();

    private volatile String lastError;   // 마지막 실패 이유 (상태 확인용)

    public MapService(MapConfig config) {
        this.config = config;
        this.client = config.isUsable() ? new KakaoMapClient(config) : null;
    }

    /** 프로그램 전체에서 하나만 쓴다. 처음 부를 때 map.properties 를 읽는다. */
    public static synchronized MapService getInstance() {
        if (instance == null) {
            instance = new MapService(MapConfig.load());
            System.out.println("[지도] " + instance.config.describe());
        }
        return instance;
    }

    /** 테스트에서 가짜 서버 설정으로 바꿔 끼울 때 사용 */
    public static synchronized void setInstance(MapService service) {
        instance = service;
    }

    public boolean isApiEnabled() {
        return client != null;
    }

    public String getStatusText() {
        return config.describe() + (lastError == null ? "" : " / 최근 오류: " + lastError);
    }

    // =================================================================
    // 기능
    // =================================================================

    /** 장소 검색. 키가 없거나 결과가 없거나 실패하면 null. */
    public synchronized KakaoMapClient.FoundPlace searchPlace(String query) {
        if (client == null || query == null || query.isBlank()) {
            return null;
        }
        String key = query.replaceAll("\\s+", "");
        Optional<KakaoMapClient.FoundPlace> cached = placeCache.get(key);
        if (cached != null) {
            return cached.orElse(null);
        }
        try {
            KakaoMapClient.FoundPlace found = client.searchKeyword(query.trim(), SEARCH_CENTER, SEARCH_RADIUS_M);
            placeCache.put(key, Optional.ofNullable(found));   // "없음" 도 저장해서 같은 오타를 다시 묻지 않는다
            return found;
        } catch (MapApiException e) {
            fail(e);
            return null;   // 실패는 캐시하지 않는다 → 인터넷이 돌아오면 다시 시도
        }
    }

    /** 출발지 → 경유지들 → 도착지 실제 도로 거리. 키가 없거나 실패하면 null. */
    public synchronized KakaoMapClient.DriveResult drive(LatLng origin, List<LatLng> waypoints, LatLng dest) {
        if (client == null) {
            return null;
        }
        String key = pointsKey(origin, waypoints, dest);
        KakaoMapClient.DriveResult cached = driveCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            KakaoMapClient.DriveResult result = client.driving(origin, waypoints, dest);
            driveCache.put(key, result);
            return result;
        } catch (MapApiException e) {
            fail(e);
            return null;
        }
    }

    /**
     * 마커 + 경로 선이 그려진 지도 이미지. (통합 9단계)
     *  - path 가 있으면: 마커와 경로가 모두 들어오게 중심·레벨을 계산해서 받고, 그 위에 경로 선을 그린다.
     *  - path 가 비었으면(길찾기 실패 등): 예전처럼 마커만 있는 지도.
     * 키가 없거나 실패하면 null.
     */
    public synchronized BufferedImage routeMap(List<LatLng> markers, List<LatLng> path, int width, int height) {
        if (client == null || markers.isEmpty()) {
            return null;
        }
        if (path.size() < 2) {
            return staticMap(markers, width, height);
        }
        List<LatLng> all = new ArrayList<>(markers);
        all.addAll(path);
        MapProjection projection = MapProjection.fit(all, width, height, config.getScaleAdjust());

        // 경로 전체를 열쇠로 쓰면 너무 길어서, 마커 + 경로의 점 개수·처음·끝으로 열쇠를 만든다
        String key = "route:" + width + "x" + height + ":" + pointsKey(null, markers, null)
                + path.size() + ":" + pointsKey(path.get(0), List.of(), path.get(path.size() - 1));
        BufferedImage cached = imageCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            BufferedImage map = client.staticMap(markers, width, height,
                    projection.getCenter(), projection.getLevel());
            BufferedImage withRoute = RouteOverlay.draw(map, path, projection);
            imageCache.put(key, withRoute);
            return withRoute;
        } catch (MapApiException e) {
            fail(e);
            return null;
        }
    }

    /** 마커가 찍힌 지도 이미지. 키가 없거나 실패하면 null (화면은 예전 그림 지도를 그린다). */
    public synchronized BufferedImage staticMap(List<LatLng> markers, int width, int height) {
        if (client == null || markers.isEmpty()) {
            return null;
        }
        String key = width + "x" + height + ":" + pointsKey(null, markers, null);
        BufferedImage cached = imageCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            BufferedImage image = client.staticMap(markers, width, height);
            imageCache.put(key, image);
            return image;
        } catch (MapApiException e) {
            fail(e);
            return null;
        }
    }

    // =================================================================
    // 내부 도우미
    // =================================================================

    private void fail(MapApiException e) {
        // 같은 오류를 계속 찍지 않도록 이유가 바뀌었을 때만 출력
        if (!e.getMessage().equals(lastError)) {
            System.err.println("[지도] API 실패 → 예전 방식으로 계산합니다: " + e.getMessage());
        }
        lastError = e.getMessage();
    }

    /** 좌표 목록을 캐시 열쇠 문자열로. 소수점 6자리(약 10cm)까지만 써서 같은 장소는 같은 열쇠가 되게 한다. */
    private static String pointsKey(LatLng origin, List<LatLng> middle, LatLng dest) {
        List<LatLng> all = new ArrayList<>();
        if (origin != null) {
            all.add(origin);
        }
        all.addAll(middle);
        if (dest != null) {
            all.add(dest);
        }
        StringBuilder sb = new StringBuilder();
        for (LatLng p : all) {
            sb.append(String.format("%.6f,%.6f;", p.lat, p.lng));
        }
        return sb.toString();
    }

    /**
     * 크기 제한이 있는 캐시용 Map.
     * LinkedHashMap 의 "접근 순서" 모드 + removeEldestEntry 로, 가장 오래 안 쓴 항목부터 지운다 (LRU).
     */
    private static <K, V> Map<K, V> lruMap() {
        return Collections.synchronizedMap(new LinkedHashMap<K, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > CACHE_LIMIT;
            }
        });
    }
}
