package taxi.gui;

import javax.swing.*;
import java.awt.*;

import java.util.HashMap;
import java.util.Map;

import taxi.app.AppService;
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

        try {
            ImageIcon icon = new ImageIcon("C:/Temp2/taxi_icon.png");
            setIconImage(icon.getImage());
        } catch (Exception e) {
            System.out.println("아이콘을 불러오지 못했습니다: " + e.getMessage());
        }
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
        SwingUtilities.invokeLater(() -> {
            new TaxiSharePrototype().setVisible(true);
        });
    }
}