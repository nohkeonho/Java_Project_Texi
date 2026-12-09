package taxi.map;

/**
 * 지도 API 호출이 실패했을 때 쓰는 예외. (인터넷 끊김, 키 오류, 사용량 초과, 응답 형식 이상 등)
 * 화면에 바로 보여 주기보다는, MapService 가 받아서 "예전 방식으로 계산" 하는 데 쓴다.
 */
public class MapApiException extends Exception {
    public MapApiException(String message) {
        super(message);
    }

    public MapApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
