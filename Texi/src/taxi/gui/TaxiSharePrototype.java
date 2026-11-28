package taxi.gui;

import javax.swing.*;
import java.awt.*;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import taxi.app.AppService;
import taxi.db.DBConnection;
import taxi.model.Member;

public class TaxiSharePrototype extends JFrame {

    public static final Color PRIMARY_BLUE = new Color(37, 83, 244);     // #2553F4
    public static final Color BG_WHITE = Color.WHITE;
    public static final Color BORDER_GRAY = new Color(224, 224, 224);
    public static final Color TEXT_DARK = new Color(30, 30, 30);
    public static final Color TEXT_GRAY = new Color(120, 120, 120);
    public static final Color DISCOUNT_RED = new Color(225, 65, 45);
    public static final Color DISCOUNT_BG = new Color(253, 237, 235);
    public static final Color HERO_CIRCLE_BG = new Color(238, 242, 255);

    private CardLayout cardLayout;
    private JPanel mainContainer;
    private HomePanel homePanel;
    private final Map<String, Component> screens = new HashMap<>();   // 화면 이름 -> 화면 (onShow 호출용)

    // 경로 및 요금 상태값
    private String currentOrigin = "선문대학교";
    private String currentDestination = "천안터미널";
    private int currentPaidFare = 6000;

    // 로그인 여부 (회원 정보 자체는 AppService 의 Session 이 들고 있다)
    // [통합 6단계] 예전의 registeredUserId / registeredUserPw(비밀번호 원문!) 등은 지웠다.
    //              프로필 화면이 DB 에서 직접 읽기 때문에 화면 쪽에 복사본을 둘 필요가 없다.
    private boolean isLoggedIn = false;

    public TaxiSharePrototype() {
        setTitle("택시 합승 어플리케이션");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(400, 820);
        setResizable(false);
        setLocationRelativeTo(null);

        cardLayout = new CardLayout();
        mainContainer = new JPanel(cardLayout);
        homePanel = new HomePanel(this);

        addScreen(new LoginPanel(this), "LOGIN");
        // 회원가입 화면은 입력칸이 많아 창보다 길어서, 세로 스크롤이 되게 감싼다
        addScreen(createScroll(new SignupPanel(this)), "SIGNUP");
        addScreen(homePanel, "HOME");
        addScreen(new CallTaxiPanel(this), "CALL");
        addScreen(new MatchingResultPanel(this), "MATCHING");
        addScreen(new PaymentCompletePanel(this), "PAYMENT");
        // 프로필 화면도 비밀번호 변경 칸까지 있어 창보다 길어서 스크롤로 감싼다
        addScreen(createScroll(new ProfilePanel(this)), "PROFILE");

        add(mainContainer);
        cardLayout.show(mainContainer, "LOGIN");

        loadWindowIcon();
        startExpireTimer();
    }

    // =================================================================
    // [통합 8단계] 창 아이콘 · 요청 만료 타이머 · 시작할 때 DB 확인
    // =================================================================

    /** 창 아이콘 파일: 프로그램을 실행하는 폴더(Texi 프로젝트 폴더)에서 찾는다. */
    private static final String ICON_FILE = "taxi_icon.png";

    /**
     * 창 아이콘. 예전에는 "C:/Temp2/taxi_icon.png" 처럼 한 사람의 PC 경로를 직접 적어서
     * 다른 PC 에서는 아이콘이 안 나왔다. 이제 프로젝트 폴더에 파일이 있으면 쓰고, 없으면 기본 아이콘을 쓴다.
     */
    private void loadWindowIcon() {
        File file = new File(ICON_FILE);
        if (file.isFile()) {
            setIconImage(new ImageIcon(file.getPath()).getImage());
        }
    }

    /** 만료 타이머 간격: 1분 */
    private static final int EXPIRE_INTERVAL_MS = 60_000;
    private boolean expireRunning = false;   // 이전 만료 작업이 아직 안 끝났으면 겹쳐서 돌리지 않는다

    /**
     * 출발 가능 시간(30분)이 지난 대기 요청을 1분마다 "만료" 로 바꾼다. (계획서 2주차 서버 A: 요청 만료 처리)
     * → 앱을 끄고 나간 사람의 요청이 다른 사람과 계속 매칭되는 것을 막는다.
     *
     * javax.swing.Timer 는 EDT 에서 실행되므로, DB 작업은 SwingWorker 로 넘겨서 화면이 멈추지 않게 한다.
     * 만료 처리는 사용자가 신경 쓸 일이 아니라서, 실패해도 알림창 없이 Console 에만 남긴다.
     */
    private void startExpireTimer() {
        Timer timer = new Timer(EXPIRE_INTERVAL_MS, e -> expireOldRequests());
        timer.setInitialDelay(0);   // 프로그램을 켜자마자 한 번 정리
        timer.start();
    }

    private void expireOldRequests() {
        if (expireRunning) {
            return;
        }
        expireRunning = true;
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return AppService.getInstance().expireOldRequests();
            }

            @Override
            protected void done() {
                expireRunning = false;
                try {
                    int count = get();
                    if (count > 0) {
                        System.out.println("[만료 타이머] 시간이 지난 대기 요청 " + count + "건을 만료 처리했습니다.");
                    }
                } catch (java.util.concurrent.ExecutionException e) {
                    System.err.println("[만료 타이머] 실패: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /**
     * 프로그램을 켜자마자 DB 에 연결되는지 확인한다.
     * 로그인 버튼을 누른 뒤에야 "DB 오류" 를 보는 것보다, 처음에 무엇을 고쳐야 하는지 알려 주는 편이 낫다.
     */
    private void checkDatabaseOnStartup() {
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                try (Connection con = DBConnection.getConnection()) {
                    return null;   // 문제 없음
                } catch (SQLException e) {
                    System.err.println("[시작 확인] DB 연결 실패: " + e.getMessage());
                    return "MySQL 에 연결하지 못했습니다.\n"
                            + "· MySQL 서버가 켜져 있는지\n"
                            + "· db.properties 의 주소·아이디·비밀번호가 맞는지 확인해 주세요.\n\n"
                            + "(DB 를 고친 뒤 다시 로그인하면 됩니다)";
                } catch (ExceptionInInitializerError | NoClassDefFoundError e) {
                    return ErrorMessages.toUserMessage(e);
                }
            }

            @Override
            protected void done() {
                try {
                    String problem = get();
                    if (problem != null) {
                        JOptionPane.showMessageDialog(TaxiSharePrototype.this, problem,
                                "시작 확인", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ignore) {
                    // 확인 작업 자체의 오류는 무시 (로그인할 때 다시 안내된다)
                }
            }
        }.execute();
    }

    /**
     * 로그인에 성공했을 때 LoginPanel 이 부른다.
     * 홈 화면 인사말을 닉네임으로 바꾼 뒤 홈으로 이동한다.
     */
    public void onLoginSuccess(Member member) {
        this.isLoggedIn = true;
        updateGreeting(member.getNickname());
        showScreen("HOME");
    }

    /** 홈 화면 인사말 바꾸기 (프로필에서 닉네임을 바꿨을 때도 부른다) */
    public void updateGreeting(String nickname) {
        homePanel.setUserGreeting(nickname);
    }

    /** 로그아웃: 로그인 정보를 지우고 로그인 화면으로 */
    public void logout() {
        AppService.getInstance().logout();
        this.isLoggedIn = false;
        showScreen("LOGIN");
    }

    public boolean isLoggedIn() {
        return isLoggedIn;
    }

    public void setLoggedIn(boolean loggedIn) {
        this.isLoggedIn = loggedIn;
    }

    public void showHomeOrLogin() {
        if (isLoggedIn) {
            showScreen("CALL");
        } else {
            showScreen("LOGIN");
        }
    }

    /** 창보다 긴 화면을 세로 스크롤로 감싼다 (회원가입, 프로필) */
    private static JScrollPane createScroll(JPanel panel) {
        JScrollPane scroll = new JScrollPane(panel,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);   // 마우스 휠 한 번에 조금 더 많이 내려가게
        return scroll;
    }

    private void addScreen(Component screen, String name) {
        mainContainer.add(screen, name);
        screens.put(name, screen);
    }

    /** 화면 전환. 그 화면이 ScreenListener 를 구현했으면 onShow() 도 불러서 최신 내용으로 채우게 한다. */
    public void showScreen(String screenName) {
        cardLayout.show(mainContainer, screenName);
        Component screen = screens.get(screenName);
        if (screen instanceof JScrollPane) {   // 스크롤로 감싼 화면이면 안쪽 화면을 꺼낸다
            screen = ((JScrollPane) screen).getViewport().getView();
        }
        if (screen instanceof ScreenListener) {
            ((ScreenListener) screen).onShow();
        }
    }

    public void setTripInfo(String origin, String dest, int fare) {
        this.currentOrigin = origin;
        this.currentDestination = dest;
        this.currentPaidFare = fare;
    }

    public String getCurrentOrigin() {
        return currentOrigin;
    }

    public String getCurrentDestination() {
        return currentDestination;
    }

    public int getCurrentPaidFare() {
        return currentPaidFare;
    }

    public static void main(String[] args) {
        installUncaughtExceptionHandler();
        SwingUtilities.invokeLater(() -> {
            TaxiSharePrototype frame = new TaxiSharePrototype();
            frame.setVisible(true);
            frame.checkDatabaseOnStartup();
        });
    }

    /**
     * 어디에서도 잡지 않은 예외(버튼 이벤트 안에서 난 NullPointerException 등)를 마지막으로 받는 곳.
     * 이게 없으면 Console 에만 빨간 글씨가 찍히고 화면에서는 아무 반응이 없어서 사용자는 멈춘 줄 안다.
     */
    private static void installUncaughtExceptionHandler() {
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            e.printStackTrace();
            SwingUtilities.invokeLater(() ->
                    JOptionPane.showMessageDialog(null, ErrorMessages.toUserMessage(e), "오류",
                            JOptionPane.ERROR_MESSAGE));
        });
    }
}