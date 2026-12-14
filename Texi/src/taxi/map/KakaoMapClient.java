package taxi.map;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import javax.imageio.ImageIO;

import taxi.algorithm.ScoreBasedMatcher.LatLng;

/**
 * 카카오 REST API 를 실제로 호출하는 클래스. (HTTP 요청 → 응답 해석까지만 한다)
 *
 *   1) 키워드로 장소 검색 : GET dapi.kakao.com/v2/local/search/keyword.json
 *   2) 자동차 길찾기      : GET apis-navi.kakaomobility.com/v1/directions   (실제 도로 거리·시간)
 *   3) 정적 지도 이미지   : GET dapi.kakao.com/v2/maps/staticmap           (마커가 찍힌 지도 PNG)
 *
 * 세 API 모두 요청 헤더에 "Authorization: KakaoAK {REST API 키}" 를 넣어야 한다.
 * 좌표는 카카오 규칙대로 "경도(x),위도(y)" 순서로 보낸다. (우리 코드의 LatLng 는 위도, 경도 순서라 뒤집어야 함!)
 *
 * 실패하면 MapApiException 을 던진다. "그럼 어떻게 할지(예전 방식으로 계산)" 는 MapService 가 정한다.
 */
public class KakaoMapClient {

    /** 정적 지도의 배율: 요청한 크기의 2배 픽셀로 받는다 (경로 선을 그릴 때도 이 배율을 쓴다) */
    public static final int IMAGE_SCALE = 2;

    private final MapConfig config;
    private final HttpClient http;

    public KakaoMapClient(MapConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.getTimeoutMs()))
                .build();
    }

    // =================================================================
    // 결과를 담는 작은 클래스들
    // =================================================================

    /** 장소 검색 결과 한 개 */
    public static final class FoundPlace {
        public final String name;      // 카카오의 장소 이름 (예: "천안아산역")
        public final double lat;
        public final double lng;
        public final String address;   // 도로명 주소 (없으면 지번 주소)

        FoundPlace(String name, double lat, double lng, String address) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
            this.address = address;
        }

        @Override
        public String toString() {
            return name + " (" + lat + ", " + lng + ")";
        }
    }

    /** 자동차 길찾기 결과 (요약) */
    public static final class DriveResult {
        public final int distanceM;     // 전체 이동 거리 (미터)
        public final int durationSec;   // 예상 이동 시간 (초)
        public final List<LatLng> path; // 도로를 따라가는 좌표들 (지도에 경로 선을 그릴 때 사용, 없으면 빈 목록)

        DriveResult(int distanceM, int durationSec, List<LatLng> path) {
            this.distanceM = distanceM;
            this.durationSec = durationSec;
            this.path = List.copyOf(path);
        }

        @Override
        public String toString() {
            return String.format("%.1fkm, %d분", distanceM / 1000.0, Math.round(durationSec / 60.0));
        }
    }

    // =================================================================
    // 1) 키워드로 장소 검색
    // =================================================================

    /**
     * 장소 이름으로 검색해서 가장 정확한 결과 1개를 돌려준다. 결과가 없으면 null.
     *
     * @param near    이 좌표 근처에서 찾는다 (같은 이름의 다른 지역 장소가 먼저 나오지 않게)
     * @param radiusM 검색 반경 (미터, 최대 20000)
     */
    public FoundPlace searchKeyword(String query, LatLng near, int radiusM) throws MapApiException {
        String url = config.getLocalBaseUrl() + "/v2/local/search/keyword.json"
                + "?query=" + enc(query)
                + "&x=" + near.lng + "&y=" + near.lat
                + "&radius=" + Math.min(radiusM, 20000)
                + "&size=1";   // 정확도 순 1등만 필요
        Map<String, Object> body = SimpleJson.obj(parseJson(getText(url)));
        List<Object> docs = SimpleJson.arr(body == null ? null : body.get("documents"));
        if (docs == null) {
            throw new MapApiException("장소 검색 응답에 documents 가 없습니다.");
        }
        if (docs.isEmpty()) {
            return null;
        }
        Map<String, Object> d = SimpleJson.obj(docs.get(0));
        Double x = SimpleJson.num(d.get("x"));
        Double y = SimpleJson.num(d.get("y"));
        String name = SimpleJson.str(d.get("place_name"));
        if (x == null || y == null || name == null) {
            throw new MapApiException("장소 검색 응답에 좌표나 이름이 없습니다.");
        }
        String road = SimpleJson.str(d.get("road_address_name"));
        String addr = (road != null && !road.isEmpty()) ? road : SimpleJson.str(d.get("address_name"));
        return new FoundPlace(name, y, x, addr);   // 카카오: x = 경도, y = 위도
    }

    // =================================================================
    // 2) 자동차 길찾기 (경유지 최대 5곳)
    // =================================================================

    /**
     * 출발지 → (경유지들) → 도착지 순서로 가는 실제 도로 거리와 시간.
     *
     * @param waypoints 들르는 순서대로. 없으면 빈 목록. (카카오 GET 방식은 최대 5개)
     */
    public DriveResult driving(LatLng origin, List<LatLng> waypoints, LatLng dest) throws MapApiException {
        if (waypoints.size() > 5) {
            throw new MapApiException("경유지는 최대 5곳까지 넣을 수 있습니다.");
        }
        StringBuilder url = new StringBuilder(config.getNaviBaseUrl()).append("/v1/directions")
                .append("?origin=").append(xy(origin))
                .append("&destination=").append(xy(dest))
                .append("&summary=false");   // 지도에 경로 선을 그리려고 도로별 좌표(vertexes)까지 받는다
        if (!waypoints.isEmpty()) {
            StringJoiner joiner = new StringJoiner("|");
            for (LatLng w : waypoints) {
                joiner.add(xy(w));
            }
            url.append("&waypoints=").append(enc(joiner.toString()));
        }

        Map<String, Object> body = SimpleJson.obj(parseJson(getText(url.toString())));
        List<Object> routes = SimpleJson.arr(body == null ? null : body.get("routes"));
        if (routes == null || routes.isEmpty()) {
            throw new MapApiException("길찾기 응답에 경로(routes)가 없습니다.");
        }
        Map<String, Object> route = SimpleJson.obj(routes.get(0));
        Double code = SimpleJson.num(route.get("result_code"));
        if (code == null || code.intValue() != 0) {
            // 예: 102 출발지 주변에 도로 없음, 104 출발지와 도착지가 같음
            throw new MapApiException("길찾기 실패 (코드 " + (code == null ? "?" : code.intValue()) + "): "
                    + SimpleJson.str(route.get("result_msg")));
        }
        Map<String, Object> summary = SimpleJson.obj(route.get("summary"));
        Double distance = SimpleJson.num(summary == null ? null : summary.get("distance"));
        Double duration = SimpleJson.num(summary == null ? null : summary.get("duration"));
        if (distance == null || duration == null) {
            throw new MapApiException("길찾기 응답에 거리(distance)·시간(duration)이 없습니다.");
        }
        return new DriveResult(distance.intValue(), duration.intValue(), readPath(route));
    }

    /**
     * 길찾기 응답에서 도로 좌표를 꺼낸다.
     * 구조: routes[0].sections[] (출발→경유지, 경유지→도착 구간들) → roads[] → vertexes [x1, y1, x2, y2, ...]
     * vertexes 는 경도·위도가 번갈아 들어 있는 한 줄짜리 배열이라 두 개씩 묶어서 읽는다.
     * 좌표가 없어도(형식이 달라도) 오류로 보지 않는다: 경로 선만 안 그리면 되기 때문이다.
     */
    private static List<LatLng> readPath(Map<String, Object> route) {
        List<LatLng> path = new ArrayList<>();
        List<Object> sections = SimpleJson.arr(route.get("sections"));
        if (sections == null) {
            return path;
        }
        for (Object sectionObj : sections) {
            Map<String, Object> section = SimpleJson.obj(sectionObj);
            List<Object> roads = SimpleJson.arr(section == null ? null : section.get("roads"));
            if (roads == null) {
                continue;
            }
            for (Object roadObj : roads) {
                Map<String, Object> road = SimpleJson.obj(roadObj);
                List<Object> v = SimpleJson.arr(road == null ? null : road.get("vertexes"));
                if (v == null) {
                    continue;
                }
                for (int i = 0; i + 1 < v.size(); i += 2) {
                    Double x = SimpleJson.num(v.get(i));
                    Double y = SimpleJson.num(v.get(i + 1));
                    if (x != null && y != null) {
                        path.add(new LatLng(y, x));   // x = 경도, y = 위도
                    }
                }
            }
        }
        return path;
    }

    // =================================================================
    // 3) 정적 지도 이미지
    // =================================================================

    /**
     * 마커를 찍은 지도 이미지. 지도 중심과 확대 수준은 카카오가 마커가 모두 보이게 자동으로 정한다.
     *
     * @param markers 최대 5개 (넘으면 앞의 5개만 사용)
     * @param width   이미지 가로 (px, 최대 2048)
     * @param height  이미지 세로 (px, 최대 1024)
     */
    public BufferedImage staticMap(List<LatLng> markers, int width, int height) throws MapApiException {
        return staticMap(markers, width, height, null, 0);
    }

    /**
     * 중심 좌표와 확대 레벨을 우리가 정해서 지도 이미지를 받는다. (경로 선을 그리려면 지도의 범위를 알아야 하므로)
     *
     * @param center null 이면 카카오가 마커에 맞춰 자동으로 정한다
     * @param level  확대 레벨 1~14 (작을수록 확대). center 가 null 이면 무시
     */
    public BufferedImage staticMap(List<LatLng> markers, int width, int height, LatLng center, int level)
            throws MapApiException {
        if (markers.isEmpty() && center == null) {
            throw new MapApiException("마커도 중심 좌표도 없습니다.");
        }
        StringBuilder url = new StringBuilder(config.getLocalBaseUrl()).append("/v2/maps/staticmap")
                .append("?size=").append(Math.min(width, 2048)).append('x').append(Math.min(height, 1024))
                .append("&scale=").append(IMAGE_SCALE)   // 2배 크기로 받아서 줄여 그리면 더 선명하다
                .append("&format=png");
        if (center != null) {
            url.append("&center=").append(xy(center)).append("&lv=").append(level);
        }
        for (LatLng m : markers.subList(0, Math.min(5, markers.size()))) {
            url.append("&markers=").append(enc("location:" + xy(m) + "|option:false"));
        }

        byte[] bytes = getBytes(url.toString());
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new MapApiException("지도 이미지 형식을 읽을 수 없습니다.");
            }
            return image;
        } catch (IOException e) {
            throw new MapApiException("지도 이미지를 읽지 못했습니다.", e);
        }
    }

    // =================================================================
    // HTTP 공통 처리
    // =================================================================

    private String getText(String url) throws MapApiException {
        return new String(getBytes(url), StandardCharsets.UTF_8);
    }

    /** GET 요청을 보내고 응답 본문(바이트)을 돌려준다. 200 이 아니면 이유를 담아 예외. */
    private byte[] getBytes(String url) throws MapApiException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(config.getTimeoutMs()))
                .header("Authorization", "KakaoAK " + config.getRestKey())
                .GET()
                .build();
        HttpResponse<byte[]> res;
        try {
            res = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            // 연결 실패 예외는 메시지가 null 인 경우가 있어서, 그때는 예외 종류 이름을 보여 준다
            String detail = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            throw new MapApiException("지도 서버에 연결하지 못했습니다. (인터넷 연결 확인) " + detail, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // 중단 신호를 지우지 않고 다시 표시해 둔다
            throw new MapApiException("지도 요청이 중단되었습니다.", e);
        }
        if (res.statusCode() != 200) {
            throw new MapApiException(explainHttpError(res.statusCode(), new String(res.body(), StandardCharsets.UTF_8)));
        }
        return res.body();
    }

    /** 자주 나오는 오류 코드를 고칠 방법이 보이는 문구로 바꾼다. */
    private static String explainHttpError(int status, String body) {
        String reason;
        switch (status) {
            case 400: reason = "요청 형식 오류"; break;
            case 401: reason = "REST API 키가 올바르지 않습니다 (map.properties 의 kakao.rest.key 확인)"; break;
            case 403: reason = "권한 없음 (카카오 디벨로퍼스 > 앱 > 카카오맵 > 사용 설정 ON 확인)"; break;
            case 429: reason = "오늘 무료 사용량을 넘었습니다"; break;
            default:  reason = "서버 오류";
        }
        // 카카오가 보내 준 자세한 메시지가 있으면 덧붙인다 (형식: {"msg": "..."} 또는 {"message": "..."})
        try {
            Map<String, Object> err = SimpleJson.obj(SimpleJson.parse(body));
            if (err != null) {
                String msg = SimpleJson.str(err.containsKey("msg") ? err.get("msg") : err.get("message"));
                if (msg != null) {
                    reason += " - " + msg;
                }
            }
        } catch (IllegalArgumentException ignore) {
            // 본문이 JSON 이 아니면 상태 코드 설명만 쓴다
        }
        return "지도 API 오류 " + status + ": " + reason;
    }

    private static Object parseJson(String text) throws MapApiException {
        try {
            return SimpleJson.parse(text);
        } catch (IllegalArgumentException e) {
            throw new MapApiException("지도 API 응답을 해석하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 카카오 좌표 형식 "경도,위도" */
    private static String xy(LatLng p) {
        return p.lng + "," + p.lat;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
