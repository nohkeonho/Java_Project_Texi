package taxi.map;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 아주 작은 JSON 해석기.
 *
 * 카카오 API 응답(JSON 글자)을 자바 객체로 바꾼다. 외부 라이브러리(jar)를 추가하지 않으려고 직접 만들었다.
 *   JSON 객체 {...} → Map<String, Object>
 *   JSON 배열 [...] → List<Object>
 *   문자열 → String, 숫자 → Double, true/false → Boolean, null → null
 *
 * 방식: "재귀 하강 파싱". 지금 글자를 보고 무엇이 올지 정한 뒤, 객체·배열 안에서는 같은 메서드를 다시 부른다.
 * (자료구조 수업의 "괄호 짝 맞추기" 를 확장한 것이라고 생각하면 된다)
 */
public final class SimpleJson {

    private final String text;
    private int pos = 0;   // 지금 읽고 있는 위치

    private SimpleJson(String text) {
        this.text = text;
    }

    /** JSON 글자를 해석한다. 형식이 틀리면 IllegalArgumentException. */
    public static Object parse(String json) {
        if (json == null) {
            throw new IllegalArgumentException("JSON 이 비어 있습니다.");
        }
        SimpleJson p = new SimpleJson(json);
        Object value = p.readValue();
        p.skipSpaces();
        if (p.pos != json.length()) {
            throw p.error("JSON 뒤에 필요 없는 글자가 있습니다");
        }
        return value;
    }

    // ------------------------------------------------------------------
    // 꺼내 쓰기 편하게 만든 도우미 (형이 다르면 null)
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return (o instanceof Map) ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        return (o instanceof List) ? (List<Object>) o : null;
    }

    /** 숫자 값. 카카오는 좌표를 "127.1" 처럼 문자열로 줄 때도 있어서 둘 다 받는다. */
    public static Double num(Object o) {
        if (o instanceof Double) {
            return (Double) o;
        }
        if (o instanceof String) {
            try {
                return Double.parseDouble((String) o);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public static String str(Object o) {
        return (o instanceof String) ? (String) o : null;
    }

    // ------------------------------------------------------------------
    // 해석 (재귀 하강)
    // ------------------------------------------------------------------

    private Object readValue() {
        skipSpaces();
        if (pos >= text.length()) {
            throw error("값이 와야 하는데 글이 끝났습니다");
        }
        char c = text.charAt(pos);
        switch (c) {
            case '{': return readObject();
            case '[': return readArray();
            case '"': return readString();
            case 't': expectWord("true"); return Boolean.TRUE;
            case 'f': expectWord("false"); return Boolean.FALSE;
            case 'n': expectWord("null"); return null;
            default:  return readNumber();
        }
    }

    private Map<String, Object> readObject() {
        Map<String, Object> map = new LinkedHashMap<>();
        pos++;   // '{'
        skipSpaces();
        if (peek() == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipSpaces();
            String key = readString();
            skipSpaces();
            expectChar(':');
            map.put(key, readValue());
            skipSpaces();
            char c = next();
            if (c == '}') {
                return map;
            }
            if (c != ',') {
                throw error("객체 안에서 ',' 또는 '}' 가 와야 합니다");
            }
        }
    }

    private List<Object> readArray() {
        List<Object> list = new ArrayList<>();
        pos++;   // '['
        skipSpaces();
        if (peek() == ']') {
            pos++;
            return list;
        }
        while (true) {
            list.add(readValue());
            skipSpaces();
            char c = next();
            if (c == ']') {
                return list;
            }
            if (c != ',') {
                throw error("배열 안에서 ',' 또는 ']' 가 와야 합니다");
            }
        }
    }

    private String readString() {
        expectChar('"');
        StringBuilder sb = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') {
                return sb.toString();
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            char esc = next();   // 역슬래시 다음 글자: \" \\ \/ \n \t A 등
            switch (esc) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    if (pos + 4 > text.length()) {
                        throw error("\\u 뒤에 16진수 4자리가 필요합니다");
                    }
                    sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                    pos += 4;
                    break;
                default:
                    throw error("알 수 없는 이스케이프 문자 \\" + esc);
            }
        }
    }

    private Double readNumber() {
        int start = pos;
        while (pos < text.length() && "+-0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
        if (start == pos) {
            throw error("알 수 없는 글자 '" + text.charAt(pos) + "'");
        }
        try {
            return Double.parseDouble(text.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("숫자 형식이 틀렸습니다");
        }
    }

    private void expectWord(String word) {
        if (!text.startsWith(word, pos)) {
            throw error("'" + word + "' 가 와야 합니다");
        }
        pos += word.length();
    }

    private void expectChar(char c) {
        if (next() != c) {
            throw error("'" + c + "' 가 와야 합니다");
        }
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private char next() {
        if (pos >= text.length()) {
            throw error("JSON 이 중간에 끝났습니다");
        }
        return text.charAt(pos++);
    }

    private void skipSpaces() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private IllegalArgumentException error(String msg) {
        return new IllegalArgumentException("JSON 해석 실패 (" + pos + "번째 글자): " + msg);
    }
}
