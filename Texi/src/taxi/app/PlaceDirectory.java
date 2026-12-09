package taxi.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 장소 이름 → 좌표 표.
 *
 * 지도 API(장소 검색)를 붙이기 전까지, 시연에 쓰는 장소들의 좌표를 여기에 직접 적어 둔다.
 * 계획서의 개인정보 대책대로 정확한 주소가 아니라 "OO 앞" 같은 구역 이름만 쓴다.
 *
 * 화면에서 "선문대학교", "천안터미널" 처럼 짧게 입력해도 찾을 수 있도록 별명(alias)도 등록한다.
 * 찾으면 항상 "정식 이름" 으로 돌려준다. (알고리즘이 목적지 이름이 같은지 비교하기 때문에 이름을 통일해야 한다)
 *
 * 나중에 지도 API 를 붙이면 find() 안만 API 호출로 바꾸면 되고, 다른 코드는 그대로 둬도 된다.
 */
public final class PlaceDirectory {

    /** 장소 하나 (정식 이름 + 좌표) */
    public static final class Place {
        private final String name;
        private final double lat;
        private final double lng;

        Place(String name, double lat, double lng) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
        }

        public String getName() { return name; }
        public double getLat() { return lat; }
        public double getLng() { return lng; }

        @Override
        public String toString() { return name; }
    }

    // 정식 이름 목록 (화면의 콤보박스 등에 보여 줄 순서대로) - integration_seed.sql 의 좌표와 같다
    private static final List<Place> PLACES = new ArrayList<>();
    // 검색용: 공백을 지운 이름·별명 -> 장소
    private static final Map<String, Place> INDEX = new LinkedHashMap<>();

    static {
        add("선문대학교 정문 앞",     36.799000, 127.075000, "선문대학교", "선문대", "선문대 정문");
        add("선문대 기숙사 앞",       36.800500, 127.077000, "선문대 기숙사", "성화학숙");
        add("천안종합버스터미널 앞",  36.819700, 127.156300, "천안터미널", "천안종합터미널", "천안종합버스터미널", "천안버스터미널");
        add("천안역 동부광장 앞",     36.809500, 127.146200, "천안역", "천안역 동부광장");
        add("천안역 서부광장 앞",     36.808500, 127.144000, "천안역 서부광장");
        add("천안아산역 앞",          36.794600, 127.104600, "천안아산역", "KTX천안아산역");
        add("탕정역 앞",              36.788400, 127.084500, "탕정역");
    }

    private PlaceDirectory() {
    }

    private static Place add(String name, double lat, double lng, String... aliases) {
        Place p = new Place(name, lat, lng);
        PLACES.add(p);
        INDEX.put(key(name), p);
        for (String alias : aliases) {
            INDEX.put(key(alias), p);
        }
        return p;
    }

    /** 비교용 키: 공백을 모두 지운다. ("천안 터미널" 과 "천안터미널" 을 같게 보기 위해) */
    private static String key(String s) {
        return s.replaceAll("\\s+", "");
    }

    /**
     * 이름(또는 별명)으로 장소를 찾는다.
     * @return 찾은 장소. 등록되지 않은 이름이거나 빈 값이면 null
     */
    public static Place find(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return INDEX.get(key(name));
    }

    /** 등록된 장소 전체 (화면의 선택 목록용). 바깥에서 목록을 고치지 못하게 복사본을 준다. */
    public static List<Place> all() {
        return new ArrayList<>(PLACES);
    }
}
