package taxi.server;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * 택시 합승 서버 - JDK 내장 HTTP 서버 버전 (3계층 구조의 가운데).
 *
 * [왜 서버를 두는가]
 *   예전에는 Swing 앱이 MySQL 에 바로 접속했다. 그러면 앱 안에 DB 아이디·비밀번호가 있어야 해서,
 *   앱을 가진 사람이 그 계정으로 DB 에 직접 들어가 앱의 검사(동성 합승, 정지 회원 등)를 모두 건너뛸 수 있었다.
 *   이제는   앱 ──HTTP──▶ 서버 ──JDBC──▶ MySQL   이라서, DB 계정은 서버 PC 에만 있다.
 *
 * [이 클래스가 하는 일] HTTP 요청을 받아 ApiDispatcher 에 넘기고, 돌려받은 응답을 보내는 것뿐이다.
 *   실제 처리(토큰 확인, 기능 실행, 오류 변환)는 ApiDispatcher 가 한다.
 *   같은 ApiDispatcher 를 Spring 서버(server-a 의 ApiController)도 쓴다.
 *   → Spring 서버가 안 될 때 이 서버로 바꿔 켜면 앱은 똑같이 동작한다. (비상용·개발용)
 *
 * [라이브러리] JDK 에 들어 있는 com.sun.net.httpserver 만 쓴다. (추가 설치 없음)
 *
 * [실행] 이 클래스의 main 을 실행 → 콘솔에 "서버 시작" 이 나오면 앱을 켠다.
 *        db.properties, map.properties 는 서버를 실행하는 폴더(Texi)에 있어야 한다.
 */
public class TaxiServer {

    /** 기본 포트. server.properties 의 server.port 로 바꿀 수 있다. */
    public static final int DEFAULT_PORT = 8090;

    private final ApiDispatcher dispatcher = new ApiDispatcher();
    private final HttpServer http;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public TaxiServer(int port) throws IOException {
        // 0.0.0.0 = 이 PC 의 모든 주소에서 받는다 → 같은 와이파이의 다른 PC 에서도 접속 가능
        http = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        http.createContext("/api/", this::handle);
        // 요청을 동시에 8개까지 처리 (폴링 3초 × 여러 명이 몰려도 줄을 덜 서게)
        http.setExecutor(Executors.newFixedThreadPool(8));
    }

    public void start() {
        http.start();
        // 1분마다: 시간이 지난 대기 호출을 만료 처리하고, 오래 쉰 로그인을 정리한다
        scheduler.scheduleWithFixedDelay(dispatcher::housekeeping, 0, 60, TimeUnit.SECONDS);
    }

    public void stop() {
        scheduler.shutdownNow();
        http.stop(0);
    }

    /** 실제로 열린 포트 (테스트에서 0 번 포트 = 빈 포트를 자동으로 받았을 때 확인용) */
    public int getPort() {
        return http.getAddress().getPort();
    }

    /** HTTP 요청 하나: 읽기 → ApiDispatcher → 쓰기 */
    private void handle(HttpExchange ex) throws IOException {
        String name = ex.getRequestURI().getPath().substring("/api/".length());
        ApiDispatcher.ApiResult r;
        String body = readBody(ex);
        if (body == null) {
            r = new ApiDispatcher.ApiResult(413, "{\"ok\":false,\"error\":\"요청이 너무 큽니다.\",\"code\":null}");
        } else {
            r = dispatcher.handle(name, ex.getRequestMethod(),
                    ex.getRequestHeaders().getFirst("Authorization"), body);
        }
        byte[] bytes = r.json().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(r.status(), bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** 본문을 읽는다. 최대 크기를 넘으면 더 읽지 않고 null (메모리를 지키기 위해 끝까지 읽지 않는다) */
    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) != -1) {
                buf.write(chunk, 0, n);
                if (buf.size() > ApiDispatcher.MAX_BODY_BYTES) {
                    return null;
                }
            }
            return buf.toString(StandardCharsets.UTF_8);
        }
    }

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        Properties p = new Properties();
        try (InputStream in = new FileInputStream("server.properties")) {
            p.load(in);
            port = Integer.parseInt(p.getProperty("server.port", String.valueOf(DEFAULT_PORT)).trim());
        } catch (IOException e) {
            // server.properties 가 없으면 기본 포트
        }
        TaxiServer server = new TaxiServer(port);
        server.start();
        System.out.println("서버 시작 (JDK 내장 서버): http://localhost:" + server.getPort() + "/api/   (끄려면 Eclipse 콘솔의 빨간 네모)");
        System.out.println("다른 PC 의 앱에서는 client.properties 에 server.url=http://이PC의IP:" + server.getPort() + " 를 적으세요.");
    }
}
