package taxi.app;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 서버 A 의 STOMP 브로커에 접속해서 "매칭이 바뀌었어요" 신호를 받는 아주 작은 STOMP 클라이언트.
 *
 * [STOMP 란] WebSocket 위에서 쓰는 간단한 글자 약속이다. 한 메시지(프레임)는 이렇게 생겼다.
 *     명령어\n
 *     머리글이름:값\n
 *     \n
 *     본문\0          ← 끝을 표시하는 NUL 문자
 *   우리가 쓰는 명령어는 3개뿐: CONNECT(접속) → 서버가 CONNECTED, SUBSCRIBE(이 주소 구독) → 서버가 MESSAGE 로 보내 줌.
 *   그래서 라이브러리 없이 자바 기본 WebSocket(java.net.http)으로 직접 만들었다.
 *
 * [끊겼을 때] 서버를 다시 켜거나 와이파이가 잠깐 끊기면 5초 뒤에 다시 접속한다.
 *   그 사이에도 화면은 3초 폴링으로 동작하므로 사용자는 차이를 거의 못 느낀다. (푸시는 "더 빨리" 알려 주는 보조 수단)
 *
 * [보안] 받는 내용은 "바뀌었다" 는 신호뿐이고, 실제 매칭 정보는 토큰이 필요한 API 로 다시 가져온다.
 */
public class PushClient {

    private static final long RECONNECT_DELAY_SECONDS = 5;

    private final URI wsUri;            // 예) ws://localhost:8081/ws
    private final String topic;         // 예) /sub/app/무작위키
    private final Runnable onSignal;    // 신호가 오면 부를 일
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    // 다시 접속하기 예약용. 데몬 스레드라 프로그램을 끌 때 이 스레드 때문에 안 꺼지는 일이 없다
    private final ScheduledExecutorService reconnector = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "push-reconnect");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean running;     // stop() 을 부르면 false → 더 이상 다시 접속하지 않는다
    private volatile boolean subscribed;  // CONNECTED 를 받고 구독까지 끝났는지
    private volatile WebSocket socket;
    // 끊길 때 onError 와 onClose 가 둘 다 불릴 수 있다 → 다시 접속은 한 번만 예약
    private final AtomicBoolean reconnectPending = new AtomicBoolean(false);

    public PushClient(URI wsUri, String topic, Runnable onSignal) {
        this.wsUri = wsUri;
        this.topic = topic;
        this.onSignal = onSignal;
    }

    public void start() {
        running = true;
        connect();
    }

    public void stop() {
        running = false;
        subscribed = false;
        WebSocket ws = socket;
        if (ws != null) {
            ws.abort();
        }
        reconnector.shutdownNow();
    }

    /** 지금 신호를 받을 수 있는 상태인지 (화면 표시·테스트용) */
    public boolean isConnected() {
        return subscribed;
    }

    private void connect() {
        reconnectPending.set(false);
        if (!running) {
            return;
        }
        http.newWebSocketBuilder()
                .buildAsync(wsUri, new Listener())
                .whenComplete((ws, error) -> {
                    if (error != null) {
                        scheduleReconnect();
                    } else {
                        socket = ws;
                        // 1) 접속 인사. heart-beat:0,0 = 살아 있는지 확인하는 빈 메시지는 주고받지 않음
                        ws.sendText(frame("CONNECT", "accept-version:1.2", "host:" + wsUri.getHost(), "heart-beat:0,0"), true);
                    }
                });
    }

    private void scheduleReconnect() {
        subscribed = false;
        if (running && reconnectPending.compareAndSet(false, true)) {
            try {
                reconnector.schedule(this::connect, RECONNECT_DELAY_SECONDS, TimeUnit.SECONDS);
            } catch (Exception ignore) {
                // stop() 으로 예약기가 이미 꺼졌으면 다시 접속하지 않는다
            }
        }
    }

    /** STOMP 프레임 하나를 글자로 만든다: 명령어, 머리글들, 빈 줄, (본문 없음), NUL */
    private static String frame(String command, String... headers) {
        StringBuilder sb = new StringBuilder(command).append('\n');
        for (String h : headers) {
            sb.append(h).append('\n');
        }
        return sb.append('\n').append('\0').toString();
    }

    /** 서버에서 온 프레임 하나 처리 */
    private void handleFrame(WebSocket ws, String frame) {
        String text = frame.replace("\r", "").trim();   // 앞뒤의 빈 줄(하트비트)은 버린다
        if (text.isEmpty()) {
            return;
        }
        String command = text.substring(0, text.indexOf('\n') < 0 ? text.length() : text.indexOf('\n'));
        switch (command) {
            case "CONNECTED":
                // 2) 접속 성공 → 내 주소 구독
                ws.sendText(frame("SUBSCRIBE", "id:sub-0", "destination:" + topic), true);
                subscribed = true;
                break;
            case "MESSAGE":
                // 3) 신호 도착 → 화면에 알림 (본문을 굳이 읽지 않아도 "무언가 바뀌었다" 는 뜻)
                try {
                    onSignal.run();
                } catch (RuntimeException e) {
                    System.err.println("[푸시] 처리 중 오류: " + e.getMessage());
                }
                break;
            case "ERROR":
                System.err.println("[푸시] 서버 오류 프레임: " + text.replace('\n', ' '));
                break;
            default:
                break;
        }
    }

    /** WebSocket 에서 글자가 도착할 때마다 불리는 리스너 */
    private final class Listener implements WebSocket.Listener {
        // 큰 메시지는 여러 조각으로 나뉘어 올 수 있어서, 끝(last=true)이 올 때까지 모은다
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String all = buffer.toString();
                buffer.setLength(0);
                for (String frame : all.split("\0")) {   // 한 번에 프레임 여러 개가 올 수도 있다
                    handleFrame(ws, frame);
                }
            }
            ws.request(1);   // 다음 메시지를 받겠다고 알림 (안 하면 더 이상 안 온다)
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            scheduleReconnect();
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            scheduleReconnect();
        }
    }
}
