package taxi.map;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 지도 API 설정 (map.properties) 을 읽는다.
 *
 * db.properties 와 같은 방식: 프로그램을 실행하는 폴더(Eclipse 에서는 Texi 프로젝트 폴더)에 있는 파일을 읽는다.
 * API 키는 코드에 직접 쓰지 않는다. → GitHub 에 키가 올라가는 사고를 막기 위해서.
 *
 * DB 설정과 다른 점: 파일이 없어도 프로그램이 멈추지 않는다.
 * 지도 API 는 "있으면 더 좋은 기능" 이라서, 없으면 예전 방식(고정 장소·직선거리)으로 동작하면 되기 때문이다.
 */
public final class MapConfig {

    public static final String CONFIG_FILE = "map.properties";

    // 실제 카카오 서버 주소. 테스트 때는 가짜 서버 주소로 바꿀 수 있게 설정 파일에서도 받는다.
    private static final String DEFAULT_LOCAL_URL = "https://dapi.kakao.com";               // 장소 검색·정적 지도
    private static final String DEFAULT_NAVI_URL = "https://apis-navi.kakaomobility.com";   // 자동차 길찾기

    private final String restKey;
    private final boolean enabled;
    private final int timeoutMs;
    private final String localBaseUrl;
    private final String naviBaseUrl;
    private final double scaleAdjust;   // 경로 선 보정값: 지도 1픽셀의 거리에 곱한다 (기본 1.0)

    public MapConfig(String restKey, boolean enabled, int timeoutMs, String localBaseUrl, String naviBaseUrl) {
        this(restKey, enabled, timeoutMs, localBaseUrl, naviBaseUrl, 1.0);
    }

    public MapConfig(String restKey, boolean enabled, int timeoutMs, String localBaseUrl, String naviBaseUrl,
                     double scaleAdjust) {
        this.restKey = (restKey == null) ? "" : restKey.trim();
        this.enabled = enabled;
        this.timeoutMs = timeoutMs;
        this.localBaseUrl = localBaseUrl;
        this.naviBaseUrl = naviBaseUrl;
        this.scaleAdjust = (scaleAdjust > 0) ? scaleAdjust : 1.0;   // 0 이하는 말이 안 되므로 기본값
    }

    /** map.properties 를 읽는다. 파일이 없거나 읽을 수 없으면 "API 사용 안 함" 설정을 돌려준다. */
    public static MapConfig load() {
        Properties p = new Properties();
        // 한글 주석이 있어도 깨지지 않게 UTF-8 로 읽는다
        try (InputStreamReader in = new InputStreamReader(new FileInputStream(taxi.db.ConfigFiles.file(CONFIG_FILE)), StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (IOException e) {
            return disabled();
        }
        int timeout;
        try {
            timeout = Integer.parseInt(p.getProperty("kakao.timeout.ms", "3000").trim());
        } catch (NumberFormatException e) {
            timeout = 3000;
        }
        double adjust;
        try {
            adjust = Double.parseDouble(p.getProperty("kakao.map.scale.adjust", "1.0").trim());
        } catch (NumberFormatException e) {
            adjust = 1.0;
        }
        return new MapConfig(
                p.getProperty("kakao.rest.key", ""),
                !"false".equalsIgnoreCase(p.getProperty("kakao.enabled", "true").trim()),
                timeout,
                p.getProperty("kakao.local.url", DEFAULT_LOCAL_URL).trim(),
                p.getProperty("kakao.navi.url", DEFAULT_NAVI_URL).trim(),
                adjust);
    }

    /** 설정 파일이 없을 때: 키가 비어 있으므로 isUsable() 이 false → "키 없음" 으로 안내된다. */
    public static MapConfig disabled() {
        return new MapConfig("", true, 3000, DEFAULT_LOCAL_URL, DEFAULT_NAVI_URL);
    }

    /** 키가 있고, 꺼 두지 않았으면 API 를 쓴다. 예시 파일 문구를 그대로 둔 경우도 "키 없음" 으로 본다. */
    public boolean isUsable() {
        return enabled && !restKey.isEmpty() && !restKey.startsWith("여기에");
    }

    String getRestKey() { return restKey; }   // 키는 같은 패키지(KakaoMapClient)에서만 읽는다
    public int getTimeoutMs() { return timeoutMs; }
    public String getLocalBaseUrl() { return localBaseUrl; }
    public String getNaviBaseUrl() { return naviBaseUrl; }
    public double getScaleAdjust() { return scaleAdjust; }

    /** 상태 확인용 문구. 키 값 자체는 절대 출력하지 않는다. */
    public String describe() {
        if (!enabled) {
            return "지도 API 꺼짐 (kakao.enabled=false)";
        }
        if (!isUsable()) {
            return "지도 API 키 없음 (" + CONFIG_FILE + " 확인)";
        }
        return "지도 API 사용 (키 " + restKey.length() + "자리)";
    }
}
