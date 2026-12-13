package taxi.app;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import taxi.map.SimpleJson;
import taxi.model.FavoritePlace;
import taxi.model.Member;
import taxi.model.RideRequest;
import taxi.model.RatingSummary;
import taxi.model.RideMatch;

/**
 * 서버와 앱이 주고받는 데이터를 JSON 글자로 바꾸고(쓰기), 다시 객체로 되돌리는(읽기) 도구.
 *
 * [왜 필요한가]
 *   앱(Swing)과 서버는 서로 다른 프로그램이라 자바 객체를 그대로 넘길 수 없다.
 *   그래서 HTTP 로 보낼 때는 {"nickname":"회원01", ...} 같은 JSON 글자로 바꾸고,
 *   받는 쪽에서 다시 Member, MatchView 같은 객체로 만든다.
 *
 * [라이브러리를 쓰지 않은 이유]
 *   Gson·Jackson 같은 라이브러리를 쓰면 짧아지지만 jar 를 하나 더 받아야 한다.
 *   주고받는 종류가 4가지뿐이라 직접 만들고, 읽기는 지도 모듈의 SimpleJson 을 재사용한다.
 *
 * [보안] Member 를 보낼 때 비밀번호 해시는 절대 넣지 않는다.
 */
public final class ApiJson {

    private ApiJson() {
    }

    // =================================================================
    // 쓰기: 객체 → JSON 글자
    // =================================================================

    /**
     * JSON 객체를 한 칸씩 만드는 작은 도구.
     * 예) new Obj().put("a", 1).put("b", "x").toString()  →  {"a":1,"b":"x"}
     */
    public static final class Obj {
        private final StringBuilder sb = new StringBuilder("{");
        private boolean first = true;

        /** 값의 종류(글자·숫자·참거짓·null·다른 JSON)에 맞게 써 넣는다. */
        public Obj put(String key, Object value) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(quote(key)).append(':').append(value(value));
            return this;
        }

        /** 이미 JSON 글자로 만들어 둔 값(객체·배열)을 그대로 넣는다. */
        public Obj putRaw(String key, String json) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(quote(key)).append(':').append(json == null ? "null" : json);
            return this;
        }

        @Override
        public String toString() {
            return sb.toString() + "}";
        }
    }

    private static String value(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Number || v instanceof Boolean) {
            return v.toString();
        }
        return quote(v.toString());
    }

    /**
     * 글자를 JSON 문자열로 감싼다. 따옴표·역슬래시·줄바꿈 같은 특수 문자는 \ 를 붙여 바꾼다.
     * (이걸 안 하면 닉네임이나 신고 내용에 " 가 들어갔을 때 JSON 이 깨진다)
     */
    public static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));   // 눈에 안 보이는 제어 문자
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /** 회원 정보. 비밀번호 해시는 넣지 않는다. */
    public static String toJson(Member m) {
        if (m == null) {
            return "null";
        }
        return new Obj()
                .put("memberId", m.getMemberId())
                .put("email", m.getEmail())
                .put("nickname", m.getNickname())
                .put("gender", m.getGender())
                .put("memberType", m.getMemberType() == null ? null : m.getMemberType().name())
                .put("identity", m.getIdentity() == null ? null : m.getIdentity().name())
                .put("rideStyle", m.getRideStyle())
                .put("locationAgreedAt", m.getLocationAgreedAt())
                .put("virtual", m.isVirtual())
                .put("avgRating", m.getAvgRating())
                .put("ratingCount", m.getRatingCount())
                .put("status", m.getStatus() == null ? null : m.getStatus().name())
                .put("createdAt", m.getCreatedAt())
                .toString();
    }

    public static String toJson(MatchView v) {
        if (v == null) {
            return "null";
        }
        StringBuilder riders = new StringBuilder("[");
        for (MatchView.Rider r : v.getRiders()) {
            if (riders.length() > 1) {
                riders.append(',');
            }
            riders.append(toJson(r));
        }
        riders.append(']');
        return new Obj()
                .put("matchId", v.getMatchId())
                .put("status", v.getStatus().name())
                .put("destinationName", v.getDestinationName())
                .put("totalFare", v.getTotalFare())
                .put("totalDistanceM", v.getTotalDistanceM())
                .put("matchScore", v.getMatchScore())
                .put("destLat", v.getDestLat())
                .put("destLng", v.getDestLng())
                .putRaw("riders", riders.toString())
                .toString();
    }

    private static String toJson(MatchView.Rider r) {
        return new Obj()
                .put("memberId", r.getMemberId())
                .put("nickname", r.getNickname())
                .put("originName", r.getOriginName())
                .put("pickupOrder", r.getPickupOrder())
                .put("fareShare", r.getFareShare())
                .put("me", r.isMe())
                .put("accepted", r.isAccepted())
                .put("avgRating", r.getAvgRating())
                .put("ratingCount", r.getRatingCount())
                .put("originLat", r.getOriginLat())
                .put("originLng", r.getOriginLng())
                .put("passengerCount", r.getPassengerCount())
                .put("identity", r.getIdentity().name())
                .put("ridePref", r.getRidePref().name())
                .toString();
    }

    public static String toJson(RideReceipt r) {
        if (r == null) {
            return "null";
        }
        StringBuilder partners = new StringBuilder("[");
        for (MatchView.Rider p : r.getPartners()) {
            if (partners.length() > 1) {
                partners.append(',');
            }
            partners.append(toJson(p));
        }
        partners.append(']');
        return new Obj()
                .put("originName", r.getOriginName())
                .put("destinationName", r.getDestinationName())
                .put("myFare", r.getMyFare())
                .put("totalFare", r.getTotalFare())
                .put("soloFare", r.getSoloFare())
                .put("riderCount", r.getRiderCount())
                .put("totalDistanceM", r.getTotalDistanceM())
                .putRaw("partners", partners.toString())
                .toString();
    }

    public static String toJson(RatingSummary s) {
        if (s == null) {
            return "null";
        }
        return new Obj()
                .put("memberId", s.getMemberId())
                .put("avgRating", s.getAvgRating())
                .put("ratingCount", s.getRatingCount())
                .toString();
    }

    // =================================================================
    // 읽기: JSON 에서 꺼낸 Map → 객체
    // =================================================================

    public static Member memberFrom(Object json) {
        Map<String, Object> o = SimpleJson.obj(json);
        if (o == null) {
            return null;
        }
        Member m = new Member();
        m.setMemberId(lng(o, "memberId"));
        m.setEmail(str(o, "email"));
        m.setNickname(str(o, "nickname"));
        m.setGender(str(o, "gender"));
        String type = str(o, "memberType");
        m.setMemberType(type == null ? Member.Type.USER : Member.Type.valueOf(type));   // 예전 서버면 칸이 없음 → 일반
        Member.Identity identity = identityFrom(str(o, "identity"));
        m.setIdentity(identity == null ? Member.Identity.GENERAL : identity);   // 예전 서버면 칸이 없음 → 일반
        m.setRideStyle(str(o, "rideStyle"));
        m.setLocationAgreedAt(time(o, "locationAgreedAt"));
        m.setVirtual(bool(o, "virtual"));
        m.setAvgRating(dbl(o, "avgRating"));
        m.setRatingCount(integer(o, "ratingCount"));
        String status = str(o, "status");
        m.setStatus(status == null ? null : Member.Status.valueOf(status));
        m.setCreatedAt(time(o, "createdAt"));
        return m;
    }

    public static MatchView matchViewFrom(Object json) {
        Map<String, Object> o = SimpleJson.obj(json);
        if (o == null) {
            return null;
        }
        Double score = SimpleJson.num(o.get("matchScore"));   // 점수는 없을 수도 있다(null)
        return new MatchView(lng(o, "matchId"), RideMatch.Status.valueOf(str(o, "status")),
                str(o, "destinationName"), integer(o, "totalFare"), integer(o, "totalDistanceM"),
                score, ridersFrom(o.get("riders")), dbl(o, "destLat"), dbl(o, "destLng"));
    }

    public static RideReceipt receiptFrom(Object json) {
        Map<String, Object> o = SimpleJson.obj(json);
        if (o == null) {
            return null;
        }
        return new RideReceipt(str(o, "originName"), str(o, "destinationName"), integer(o, "myFare"),
                integer(o, "totalFare"), integer(o, "soloFare"), integer(o, "riderCount"),
                integer(o, "totalDistanceM"), ridersFrom(o.get("partners")));
    }

    public static RatingSummary ratingFrom(Object json) {
        Map<String, Object> o = SimpleJson.obj(json);
        if (o == null) {
            return null;
        }
        return new RatingSummary(lng(o, "memberId"), dbl(o, "avgRating"), integer(o, "ratingCount"));
    }

    private static List<MatchView.Rider> ridersFrom(Object json) {
        List<MatchView.Rider> list = new ArrayList<>();
        List<Object> arr = SimpleJson.arr(json);
        if (arr == null) {
            return list;
        }
        for (Object item : arr) {
            Map<String, Object> r = SimpleJson.obj(item);
            list.add(new MatchView.Rider(lng(r, "memberId"), str(r, "nickname"), str(r, "originName"),
                    integer(r, "pickupOrder"), integer(r, "fareShare"), bool(r, "me"), bool(r, "accepted"),
                    dbl(r, "avgRating"), integer(r, "ratingCount"), dbl(r, "originLat"), dbl(r, "originLng"),
                    integer(r, "passengerCount"), identityFrom(str(r, "identity")), ridePrefFrom(str(r, "ridePref"))));
        }
        return list;
    }

    /** 글자 → 동승자 유형 enum. 없거나 모르는 값이면 null (서버가 "상관없음" 으로 처리) */
    public static RideRequest.PartnerType partnerTypeFrom(String s) {
        if (s == null) {
            return null;
        }
        try {
            return RideRequest.PartnerType.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 글자 → 탑승 선호 enum. 없거나 모르는 값이면 null (Rider 가 "상관없어요" 로 바꿔 준다) */
    public static RideRequest.RidePref ridePrefFrom(String s) {
        if (s == null) {
            return null;
        }
        try {
            return RideRequest.RidePref.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 글자 → 신분 enum. 없거나 모르는 값이면 null (받는 쪽에서 기본값 "일반" 으로 처리) */
    public static Member.Identity identityFrom(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Member.Identity.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 즐겨찾기 목록 → JSON 배열 */
    public static String toJson(List<FavoritePlace> list) {
        StringBuilder sb = new StringBuilder("[");
        for (FavoritePlace f : list) {
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append(toJson(f));
        }
        return sb.append(']').toString();
    }

    public static String toJson(FavoritePlace f) {
        if (f == null) {
            return "null";
        }
        return new Obj()
                .put("favoriteId", f.getFavoriteId())
                .put("alias", f.getAlias())
                .put("placeName", f.getPlaceName())
                .put("lat", f.getLat())
                .put("lng", f.getLng())
                .toString();
    }

    public static FavoritePlace favoriteFrom(Object json) {
        Map<String, Object> o = SimpleJson.obj(json);
        if (o == null) {
            return null;
        }
        FavoritePlace f = new FavoritePlace();
        f.setFavoriteId(lng(o, "favoriteId"));
        f.setAlias(str(o, "alias"));
        f.setPlaceName(str(o, "placeName"));
        f.setLat(dbl(o, "lat"));
        f.setLng(dbl(o, "lng"));
        return f;
    }

    public static List<FavoritePlace> favoritesFrom(Object json) {
        List<FavoritePlace> list = new ArrayList<>();
        List<Object> arr = SimpleJson.arr(json);
        if (arr != null) {
            for (Object item : arr) {
                list.add(favoriteFrom(item));
            }
        }
        return list;
    }

    // ---- Map 에서 종류별로 값 꺼내기 (없으면 0 / false / null) ----
    // JSON 숫자는 모두 Double 로 읽히므로 long·int 로 바꿔 준다.

    public static String str(Map<String, Object> o, String key) {
        return SimpleJson.str(o.get(key));
    }

    public static long lng(Map<String, Object> o, String key) {
        Double d = SimpleJson.num(o.get(key));
        return d == null ? 0L : Math.round(d);
    }

    /** 값이 없으면(null) null 을 돌려주는 long. 예) 진행 중인 요청 번호가 없을 때 */
    public static Long lngOrNull(Map<String, Object> o, String key) {
        Double d = SimpleJson.num(o.get(key));
        return d == null ? null : Math.round(d);
    }

    public static int integer(Map<String, Object> o, String key) {
        return (int) lng(o, key);
    }

    public static Integer integerOrNull(Map<String, Object> o, String key) {
        Long v = lngOrNull(o, key);
        return v == null ? null : v.intValue();
    }

    public static double dbl(Map<String, Object> o, String key) {
        Double d = SimpleJson.num(o.get(key));
        return d == null ? 0.0 : d;
    }

    public static boolean bool(Map<String, Object> o, String key) {
        return Boolean.TRUE.equals(o.get(key));
    }

    private static LocalDateTime time(Map<String, Object> o, String key) {
        String s = str(o, key);
        return s == null ? null : LocalDateTime.parse(s);   // toString() 으로 쓴 ISO 형식 (2026-11-30T09:50:00)
    }

    /** 요청 본문 JSON 을 Map 으로. 비어 있으면 빈 Map. */
    public static Map<String, Object> parseObject(String body) {
        if (body == null || body.isBlank()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> o = SimpleJson.obj(SimpleJson.parse(body));
        if (o == null) {
            throw new IllegalArgumentException("JSON 객체가 아닙니다.");
        }
        return o;
    }
}
