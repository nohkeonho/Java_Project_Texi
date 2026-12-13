package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.GeneralPath;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import java.util.List;

import taxi.app.AppService;
import taxi.model.FavoritePlace;
import taxi.model.RideRequest;

/**
 * 택시(합승) 호출 화면.
 * [통합 4단계]
 *   - 예상 요금: 고정 12,000원 대신 알고리즘의 거리·요금 계산(AppService.estimateSoloFare)을 쓴다.
 *   - 탑승 인원: 서버 B 규칙상 한 요청은 1~3명 (합승 상대가 최소 1명은 타야 하므로 4인 버튼은 비활성화)
 *   - 호출 버튼: AppService.requestRide() 로 DB 에 요청을 저장한 뒤 매칭 화면으로 이동한다.
 * [4주차 피드백]
 *   - 동승인원(나 포함 택시 전체 희망 인원), 동승자 유형(상관없음/학생/일반 = 매칭 조건),
 *     탑승 선호(상관없어요/조용히/대화 = 동승자에게 보여 주기만)를 골라서 호출한다.
 *   - 경로 입력창 옆 ★ 버튼 : 즐겨찾기 장소(최대 5개)를 출발지·도착지로 넣거나 추가·삭제한다.
 */
public class CallTaxiPanel extends JPanel implements ScreenListener {
    private static final String DEFAULT_ORIGIN = "선문대학교";
    private static final String DEFAULT_DEST = "천안터미널";
    private static final int MAX_PAX = 3;   // 서버 B 의 RideRequest.MAX_PASSENGERS 와 같음

    private final TaxiSharePrototype mainFrameRef;
    private final AppService app = AppService.getInstance();
    private JLabel originalPriceLabel;      // 혼자 탈 때 요금 (취소선)

    private int selectedPax = 0;
    private JLabel priceLabel;
    private JLabel saveInfoLabel;
    private JToggleButton[] paxButtons = new JToggleButton[4];
    private JTextField originField;
    private JTextField destField;
    private ButtonGroup paxGroup;
    private boolean isLoading = false;
    private Consumer<String[]> onRouteChangedCallback;

    // [7단계] 지도 API 연동
    private SampleMapCanvas mapCanvas;
    private Timer routeChangeTimer;    // 입력이 멈추고 0.5초 뒤에 한 번만 지도·요금을 다시 구한다
    private int fareRequestSeq = 0;    // 요금 요청 번호 (늦게 도착한 옛날 결과는 버리기 위해)
    private int lastSharedFare = 0;    // 마지막으로 계산한 "합승 시 예상 금액" (호출할 때 다음 화면에 넘김)

    // [4주차 피드백] 동승인원·동승자 유형·탑승 선호
    //   동승자 유형(상관없음/학생/일반) = 매칭 조건 (서로 맞아야 매칭)
    //   탑승 선호(상관없어요/조용히/대화)  = 매칭 결과에서 동승자에게 보여 주기만 함
    private JComboBox<DesiredOption> desiredCombo;
    private JComboBox<RideRequest.PartnerType> partnerCombo;
    private JComboBox<RideRequest.RidePref> ridePrefCombo;

    /** 동승인원 선택지 하나. 콤보박스에는 toString() 글자가 보인다. */
    private static final class DesiredOption {
        final int riders;
        final String text;

        DesiredOption(int riders, String text) {
            this.riders = riders;
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    public CallTaxiPanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
        setLayout(new BorderLayout());
        setBackground(TaxiSharePrototype.BG_WHITE);

        mapCanvas = new SampleMapCanvas();
        mapCanvas.setLayout(null);

        // 뒤로 가기 아이콘 버튼
        JPanel backButtonPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(245, 246, 248));
                g2.fillOval(0, 0, getWidth(), getHeight());
                g2.setColor(TaxiSharePrototype.TEXT_DARK);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(14, getHeight() / 2, 26, getHeight() / 2);
                g2.drawLine(14, getHeight() / 2, 19, getHeight() / 2 - 5);
                g2.drawLine(14, getHeight() / 2, 19, getHeight() / 2 + 5);
                g2.dispose();
            }
        };
        backButtonPanel.setOpaque(false);
        backButtonPanel.setBounds(15, 12, 40, 40);
        backButtonPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backButtonPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                mainFrame.showScreen("HOME");
            }
        });
        mapCanvas.add(backButtonPanel);

        // 출발지 / 도착지 검색 바
        JPanel routeBar = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 8)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 40, 40);
                g2.setColor(new Color(230, 230, 230));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 40, 40);
                g2.dispose();
            }
        };
        routeBar.setOpaque(false);
        routeBar.setBounds(62, 12, 274, 40);   // 오른쪽에 ★(즐겨찾기) 버튼 자리를 남긴다

        JLabel originDot = UIComponents.createLabel("◉", 12, Font.BOLD, TaxiSharePrototype.PRIMARY_BLUE);
        originField = new JTextField(DEFAULT_ORIGIN, 7);
        originField.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        originField.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

        JLabel arrowText = UIComponents.createLabel("→", 14, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);

        JLabel destDot = UIComponents.createLabel("◉", 12, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        destField = new JTextField(DEFAULT_DEST, 7);
        destField.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        destField.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

        // 출발지·도착지를 바꾸면 지도와 예상 요금을 다시 구한다.
        // 글자를 칠 때마다 지도 API 를 부르면 사용량이 금방 바닥나므로,
        // 타이머를 다시 시작(restart)해서 "입력이 0.5초 멈췄을 때" 한 번만 부른다. (디바운스)
        routeChangeTimer = new Timer(500, e -> refreshRoute());
        routeChangeTimer.setRepeats(false);
        DocumentListener routeChanged = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { routeChangeTimer.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { routeChangeTimer.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { routeChangeTimer.restart(); }
        };
        originField.getDocument().addDocumentListener(routeChanged);
        destField.getDocument().addDocumentListener(routeChanged);

        routeBar.add(originDot);
        routeBar.add(originField);
        routeBar.add(arrowText);
        routeBar.add(destDot);
        routeBar.add(destField);
        mapCanvas.add(routeBar);

        // [4주차 피드백] 즐겨찾기 버튼 : 누르면 즐겨찾기 메뉴(출발지로·도착지로·추가·삭제)가 열린다
        JButton favButton = new JButton("★");
        favButton.setFont(new Font("맑은 고딕", Font.BOLD, 16));
        favButton.setForeground(new Color(245, 180, 0));
        favButton.setBackground(Color.WHITE);
        favButton.setFocusPainted(false);
        favButton.setBorder(BorderFactory.createLineBorder(new Color(230, 230, 230), 1, true));
        favButton.setToolTipText("즐겨찾기 장소 (최대 " + taxi.dao.FavoritePlaceDAO.MAX_PER_MEMBER + "개)");
        favButton.setBounds(342, 12, 42, 40);
        favButton.addActionListener(e -> openFavoriteMenu(favButton));
        mapCanvas.add(favButton);

        // 실제 지도가 안 나올 때(키 없음·인터넷 끊김)만 보이는 안내 표시
        JLabel apiTag = new JLabel("예시 지도 (지도 API 미연결)", SwingConstants.CENTER);
        apiTag.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        apiTag.setForeground(TaxiSharePrototype.TEXT_GRAY);
        apiTag.setOpaque(true);
        apiTag.setBackground(new Color(255, 255, 255, 220));
        apiTag.setBounds(18, 360, 160, 24);
        mapCanvas.add(apiTag);
        mapCanvas.statusTag = apiTag;

        add(mapCanvas, BorderLayout.CENTER);

        JPanel bottomSheet = new JPanel();
        bottomSheet.setLayout(new BoxLayout(bottomSheet, BoxLayout.Y_AXIS));
        bottomSheet.setBackground(TaxiSharePrototype.BG_WHITE);
        bottomSheet.setBorder(new EmptyBorder(12, 24, 24, 24));

        JPanel handleBar = new JPanel();
        handleBar.setBackground(new Color(215, 215, 215));
        handleBar.setMaximumSize(new Dimension(40, 4));
        handleBar.setPreferredSize(new Dimension(40, 4));
        handleBar.setAlignmentX(Component.CENTER_ALIGNMENT);
        bottomSheet.add(handleBar);
        bottomSheet.add(Box.createVerticalStrut(14));

        // "인원" 을 택시 전체 인원으로 오해하지 않게: 나를 포함한 "우리 일행" 수다. 나머지 자리는 합승 상대로 채운다
        JLabel paxTitle = UIComponents.createLabel("탑승 인원 (나 포함 일행)", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        paxTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(paxTitle);
        bottomSheet.add(Box.createVerticalStrut(8));

        JPanel paxGrid = new JPanel(new GridLayout(1, 4, 8, 0));
        paxGrid.setOpaque(false);
        paxGrid.setMaximumSize(new Dimension(350, 44));
        paxGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        paxGroup = new ButtonGroup();
        for (int i = 0; i < 4; i++) {
            int count = i + 1;

            Icon personIcon = new Icon() {
                @Override
                public void paintIcon(Component c, Graphics g, int x, int y) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(c instanceof JToggleButton && ((JToggleButton) c).isSelected()
                            ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
                    g2.fillOval(x + 4, y + 1, 8, 8);
                    g2.fillArc(x, y + 10, 16, 12, 0, 180);
                    g2.dispose();
                }

                @Override
                public int getIconWidth() { return 16; }

                @Override
                public int getIconHeight() { return 16; }
            };

            JToggleButton btn = new JToggleButton(count + "인", personIcon);
            btn.setHorizontalTextPosition(SwingConstants.RIGHT);
            btn.setIconTextGap(6);
            btn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
            btn.setFocusPainted(false);
            btn.setBackground(TaxiSharePrototype.BG_WHITE);
            btn.setForeground(TaxiSharePrototype.TEXT_DARK);
            btn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));

            btn.addActionListener(e -> updatePaxSelectionWithLoading(count));
            if (count > MAX_PAX) {
                // 4명이면 택시가 꽉 차서 합승 상대가 탈 자리가 없다
                btn.setEnabled(false);
                btn.setToolTipText("합승 상대가 탈 자리가 있어야 해서 최대 " + MAX_PAX + "명까지 호출할 수 있어요");
            }
            paxButtons[i] = btn;
            paxGroup.add(btn);
            paxGrid.add(btn);
        }
        paxGroup.clearSelection();

        bottomSheet.add(paxGrid);
        bottomSheet.add(Box.createVerticalStrut(12));

        // [4주차 피드백] 동승인원 + 동승자 유형 (한 줄에 두 개), 그 아래 줄에 탑승 선호
        JPanel optionRow = new JPanel(new GridLayout(2, 2, 8, 4));
        optionRow.setOpaque(false);
        optionRow.setMaximumSize(new Dimension(350, 52));
        optionRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        optionRow.add(UIComponents.createLabel("동승인원 (나 포함 택시 전체)", 12, Font.BOLD, TaxiSharePrototype.TEXT_GRAY));
        optionRow.add(UIComponents.createLabel("동승자 유형", 12, Font.BOLD, TaxiSharePrototype.TEXT_GRAY));

        desiredCombo = new JComboBox<>(new DesiredOption[] {
                new DesiredOption(RideRequest.TAXI_SEATS, "상관없음 (최대 4인)"),
                new DesiredOption(2, "2인 매칭"),
                new DesiredOption(3, "3인 매칭"),
        });
        desiredCombo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        desiredCombo.setToolTipText("나와 일행을 포함해서 택시에 최대 몇 명이 탈지 고르세요");
        optionRow.add(desiredCombo);

        partnerCombo = new JComboBox<>(RideRequest.PartnerType.values());
        partnerCombo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        // enum 이름(STUDENT) 대신 한글 문구("학생")가 보이게 그리는 방법을 바꾼다
        partnerCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof RideRequest.PartnerType) {
                    setText(((RideRequest.PartnerType) value).getLabel());
                }
                return this;
            }
        });
        // 매칭 조건이라서, "학생" 을 고르면 학생 신분의 동승자와만 매칭된다 (상대가 고른 조건에도 내가 맞아야 함)
        partnerCombo.setToolTipText("이 신분의 동승자와만 매칭돼요 (상관없음 = 누구나)");
        optionRow.add(partnerCombo);

        bottomSheet.add(optionRow);
        bottomSheet.add(Box.createVerticalStrut(6));

        // 탑승 선호 (성향) : 문구가 길어서("조용히 가고 싶어요") 한 줄을 통째로 쓴다
        JPanel ridePrefRow = new JPanel(new BorderLayout(8, 0));
        ridePrefRow.setOpaque(false);
        ridePrefRow.setMaximumSize(new Dimension(350, 26));
        ridePrefRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        ridePrefRow.add(UIComponents.createLabel("탑승 선호", 12, Font.BOLD, TaxiSharePrototype.TEXT_GRAY), BorderLayout.WEST);
        ridePrefCombo = new JComboBox<>(RideRequest.RidePref.values());
        ridePrefCombo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        // enum 이름(QUIET) 대신 한글 문구("조용히 가고 싶어요")가 보이게 한다
        ridePrefCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof RideRequest.RidePref) {
                    setText(((RideRequest.RidePref) value).getLabel());
                }
                return this;
            }
        });
        ridePrefCombo.setToolTipText("매칭된 동승자에게 보여요 (매칭 조건은 아니에요)");
        ridePrefRow.add(ridePrefCombo, BorderLayout.CENTER);
        bottomSheet.add(ridePrefRow);
        bottomSheet.add(Box.createVerticalStrut(14));

        JPanel fareHeader = new JPanel(new BorderLayout());
        fareHeader.setOpaque(false);
        fareHeader.setMaximumSize(new Dimension(350, 26));
        fareHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        fareHeader.add(UIComponents.createLabel("예상 요금", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY), BorderLayout.WEST);

        JLabel badge = new JLabel(" 합승 할인 적용 ");
        badge.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        badge.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        badge.setOpaque(true);
        badge.setBackground(TaxiSharePrototype.DISCOUNT_BG);
        fareHeader.add(badge, BorderLayout.EAST);
        bottomSheet.add(fareHeader);
        bottomSheet.add(Box.createVerticalStrut(4));

        originalPriceLabel = new JLabel(" ");
        originalPriceLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 14));
        originalPriceLabel.setForeground(TaxiSharePrototype.TEXT_GRAY);
        originalPriceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(originalPriceLabel);

        JPanel finalPriceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        finalPriceRow.setOpaque(false);
        finalPriceRow.setMaximumSize(new Dimension(350, 42));
        finalPriceRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        priceLabel = UIComponents.createLabel("-", 30, Font.BOLD, TaxiSharePrototype.DISCOUNT_RED);
        JLabel wonLabel = UIComponents.createLabel("원", 16, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        finalPriceRow.add(priceLabel);
        finalPriceRow.add(wonLabel);
        bottomSheet.add(finalPriceRow);

        saveInfoLabel = UIComponents.createLabel("탑승 인원을 선택해주세요", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        saveInfoLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(saveInfoLabel);
        bottomSheet.add(Box.createVerticalStrut(18));

        UIComponents.RoundedButton callBtn = new UIComponents.RoundedButton("택시 호출", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        callBtn.addActionListener(e -> {
            String origin = getOriginText();
            String dest = getDestinationText();

            if (origin.isEmpty() || dest.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "출발지와 도착지를 모두 입력해주세요.",
                        "경로 입력 안내",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }

            if (selectedPax == 0) {
                JOptionPane.showMessageDialog(this,
                        "탑승 인원을 선택해주세요.",
                        "필수 선택 안내",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }

            if (origin.equals(dest)) {
                JOptionPane.showMessageDialog(this,
                        "출발지와 도착지가 동일합니다. 올바른 경로를 입력해주세요.",
                        "경로 오류",
                        JOptionPane.ERROR_MESSAGE);
                return;
            }

            if (isLoading) {
                JOptionPane.showMessageDialog(this,
                        "요금을 계산 중입니다. 잠시만 기다려주세요.",
                        "안내",
                        JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            int pax = selectedPax;
            int desired = ((DesiredOption) desiredCombo.getSelectedItem()).riders;
            RideRequest.PartnerType pref = (RideRequest.PartnerType) partnerCombo.getSelectedItem();
            RideRequest.RidePref ridePref = (RideRequest.RidePref) ridePrefCombo.getSelectedItem();
            // 내 일행만으로 동승인원이 꽉 차면 합승 상대가 탈 자리가 없다 (서버도 막지만, 미리 알려 주면 덜 헷갈린다)
            if (desired <= pax) {
                JOptionPane.showMessageDialog(this,
                        "동승인원(" + desired + "인)이 우리 일행(" + pax + "명)보다 많아야 합승 상대가 탈 수 있어요.\n"
                                + "동승인원을 늘리거나 '상관없음'을 골라 주세요.",
                        "동승인원 확인",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            int estimate = lastSharedFare;   // 화면에 보이던 예상 금액 (다시 API 를 부르지 않는다)
            // DB 에 요청 저장 (정지 회원·위치 미동의·같은 시간대 중복 요청은 여기서 막히고 안내창이 뜬다)
            BackgroundTask.run(this, callBtn,
                    () -> app.requestRide(origin, dest, pax, desired, pref, ridePref),
                    requestId -> {
                        mainFrame.setTripInfo(origin, dest, estimate);
                        mainFrame.showScreen("MATCHING");
                        resetCallForm();
                    });
        });
        bottomSheet.add(callBtn);

        add(bottomSheet, BorderLayout.SOUTH);
    }

    // 외부 입력(지도 핀 선택, 자동완성, API/소켓 데이터 등)으로 출발지/도착지 주입
    public void setRoute(String origin, String dest) {
        if (origin != null && originField != null) {
            originField.setText(origin.trim());
        }
        if (dest != null && destField != null) {
            destField.setText(dest.trim());
        }
        // 코드로 경로를 넣을 때는 기다릴 필요가 없으니 타이머를 멈추고 바로 지도·요금을 구한다
        routeChangeTimer.stop();
        refreshRoute();
    }

    /** 지도 이미지와 예상 요금을 다시 구한다. (경로가 바뀌었을 때) */
    private void refreshRoute() {
        String origin = getOriginText();
        String dest = getDestinationText();
        mapCanvas.setRouteNames(origin, dest);   // 그림 지도(지도 API 없음)의 마커 글자 "출발: ○○" 에 쓴다
        if (origin.isEmpty() || dest.isEmpty()) {
            mapCanvas.clearMap();
        } else {
            Dimension size = mapCanvas.mapRequestSize(400, 420);
            mapCanvas.requestMap(() -> app.loadRouteMap(origin, dest, size.width, size.height));
        }
        recalculateFareIfSelected();
        notifyRouteChanged();
    }

    public void setOriginText(String origin) {
        if (origin != null && originField != null) {
            originField.setText(origin.trim());   // DocumentListener 가 지도·요금 갱신을 예약한다
        }
    }

    public void setDestinationText(String dest) {
        if (dest != null && destField != null) {
            destField.setText(dest.trim());   // DocumentListener 가 지도·요금 갱신을 예약한다
        }
    }

    public String getOriginText() {
        return originField != null ? originField.getText().trim() : "";
    }

    public String getDestinationText() {
        return destField != null ? destField.getText().trim() : "";
    }

    public void setOnRouteChangedCallback(Consumer<String[]> callback) {
        this.onRouteChangedCallback = callback;
    }

    private void notifyRouteChanged() {
        if (onRouteChangedCallback != null) {
            onRouteChangedCallback.accept(new String[]{getOriginText(), getDestinationText()});
        }
    }

    private void recalculateFareIfSelected() {
        if (!isLoading && selectedPax > 0 && priceLabel != null && saveInfoLabel != null) {
            updateFareLabels(selectedPax);
        }
    }

    /**
     * 예상 요금 표시.
     *   - 취소선 금액 : 우리 일행끼리만 탈 때 요금 (지도 API 의 실제 도로 거리 + 알고리즘의 요금 계산식)
     *   - 빨간 금액   : 동승자 1명과 나눠 낼 때 우리 일행 몫 (인원 비례) - 실제 금액은 매칭 결과에서 확정된다
     *
     * [7단계] 지도 API 를 부르면 시간이 걸릴 수 있어서 SwingWorker 로 뒤에서 계산한다. (화면이 멈추지 않게)
     */
    private void updateFareLabels(int pax) {
        final int mySeq = ++fareRequestSeq;
        final String origin = getOriginText();
        final String dest = getDestinationText();
        lastSharedFare = 0;
        priceLabel.setText("...");
        saveInfoLabel.setText("요금 산정 및 거리 계산 중...");

        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return app.estimateSoloFare(origin, dest);
            }

            @Override
            protected void done() {
                if (mySeq != fareRequestSeq) {
                    return;   // 그 사이 경로나 인원이 바뀌었다 → 옛날 결과는 버린다
                }
                try {
                    showFare(get(), pax);
                } catch (ExecutionException e) {
                    // 찾을 수 없는 장소를 입력한 경우 (AppException)
                    originalPriceLabel.setText(" ");
                    priceLabel.setText("-");
                    saveInfoLabel.setText("장소를 찾을 수 없어요. 이름을 확인해 주세요 (예: 선문대학교, 천안터미널)");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private void showFare(int soloFare, int pax) {
        int shared = sharedFare(soloFare, pax);
        lastSharedFare = shared;
        originalPriceLabel.setText("<html><strike>" + String.format("%,d", soloFare) + "원</strike></html>");
        priceLabel.setText(String.format("%,d", shared));
        saveInfoLabel.setText("동승자 1명과 합승 시 예상 · " + String.format("%,d", soloFare - shared) + "원 절약");
    }

    /** 동승자 1명(1인)과 합승할 때 우리 일행(pax 명)이 낼 예상 금액. 10원 단위 반올림 */
    private static int sharedFare(int soloFare, int pax) {
        double myShare = (double) pax / (pax + 1);
        return (int) (Math.round(soloFare * myShare / 10.0) * 10);
    }

    /** 화면이 열릴 때마다: 홈 화면에서 고른 경로(자주 찾는 경로)가 있으면 채워 넣는다 */
    @Override
    public void onShow() {
        setRoute(mainFrameRef.getCurrentOrigin(), mainFrameRef.getCurrentDestination());
    }

    private void updatePaxSelectionWithLoading(int count) {
        if (isLoading) return;
        isLoading = true;
        selectedPax = count;

        priceLabel.setText("...");
        saveInfoLabel.setText("요금 산정 및 거리 계산 중...");

        Timer loadingTimer = new Timer(300, evt -> {
            for (int i = 0; i < 4; i++) {
                boolean isSel = (i + 1 == count);
                paxButtons[i].setBackground(isSel ? TaxiSharePrototype.HERO_CIRCLE_BG : TaxiSharePrototype.BG_WHITE);
                paxButtons[i].setForeground(isSel ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
                paxButtons[i].setBorder(BorderFactory.createLineBorder(isSel ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.BORDER_GRAY, 1, true));
                paxButtons[i].repaint();
            }

            isLoading = false;
            updateFareLabels(count);
        });
        loadingTimer.setRepeats(false);
        loadingTimer.start();
    }

    public void resetCallForm() {
        selectedPax = 0;
        if (paxGroup != null) {
            paxGroup.clearSelection();
        }
        for (int i = 0; i < 4; i++) {
            paxButtons[i].setBackground(TaxiSharePrototype.BG_WHITE);
            paxButtons[i].setForeground(TaxiSharePrototype.TEXT_DARK);
            paxButtons[i].setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
            paxButtons[i].repaint();
        }
        if (originField != null) originField.setText(DEFAULT_ORIGIN);
        if (destField != null) destField.setText(DEFAULT_DEST);
        if (priceLabel != null) priceLabel.setText("-");
        if (originalPriceLabel != null) originalPriceLabel.setText(" ");
        if (saveInfoLabel != null) saveInfoLabel.setText("탑승 인원을 선택해주세요");
        if (desiredCombo != null) desiredCombo.setSelectedIndex(0);
        if (partnerCombo != null) partnerCombo.setSelectedItem(RideRequest.PartnerType.ANY);
        if (ridePrefCombo != null) ridePrefCombo.setSelectedItem(RideRequest.RidePref.ANY);
    }

    // =================================================================
    // [4주차 피드백] 즐겨찾기 메뉴
    // =================================================================

    /** ★ 버튼을 누르면: 서버에서 즐겨찾기를 불러온 뒤 버튼 아래에 메뉴를 띄운다. */
    private void openFavoriteMenu(JButton button) {
        BackgroundTask.run(this, button, app::getFavorites, list -> showFavoriteMenu(button, list));
    }

    private void showFavoriteMenu(JButton button, List<FavoritePlace> favorites) {
        JPopupMenu menu = new JPopupMenu();
        if (favorites.isEmpty()) {
            JMenuItem empty = new JMenuItem("저장된 즐겨찾기가 없어요");
            empty.setEnabled(false);
            menu.add(empty);
        }
        // 즐겨찾기 하나마다 하위 메뉴: 출발지로 / 도착지로 / 삭제
        for (FavoritePlace f : favorites) {
            JMenu item = new JMenu(f.toString());   // "집 - 선문대학교"
            JMenuItem asOrigin = new JMenuItem("출발지로 설정");
            asOrigin.addActionListener(e -> setRoute(f.getPlaceName(), getDestinationText()));
            JMenuItem asDest = new JMenuItem("도착지로 설정");
            asDest.addActionListener(e -> setRoute(getOriginText(), f.getPlaceName()));
            JMenuItem delete = new JMenuItem("삭제");
            delete.addActionListener(e -> deleteFavorite(button, f));
            item.add(asOrigin);
            item.add(asDest);
            item.addSeparator();
            item.add(delete);
            menu.add(item);
        }
        menu.addSeparator();

        boolean full = favorites.size() >= taxi.dao.FavoritePlaceDAO.MAX_PER_MEMBER;
        String suffix = full ? " (최대 " + taxi.dao.FavoritePlaceDAO.MAX_PER_MEMBER + "개, 먼저 삭제해 주세요)" : "";
        JMenuItem addOrigin = new JMenuItem("현재 출발지를 즐겨찾기에 추가" + suffix);
        addOrigin.addActionListener(e -> addFavorite(button, getOriginText()));
        JMenuItem addDest = new JMenuItem("현재 도착지를 즐겨찾기에 추가" + suffix);
        addDest.addActionListener(e -> addFavorite(button, getDestinationText()));
        // 5개면 메뉴를 막아 두지만, 서버(FavoritePlaceDAO)도 6번째를 거부하므로 이중으로 안전하다
        addOrigin.setEnabled(!full);
        addDest.setEnabled(!full);
        menu.add(addOrigin);
        menu.add(addDest);

        menu.show(button, 0, button.getHeight());
    }

    private void addFavorite(JButton button, String placeName) {
        if (placeName.isEmpty()) {
            JOptionPane.showMessageDialog(this, "먼저 장소를 입력해 주세요.", "즐겨찾기", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String alias = JOptionPane.showInputDialog(this,
                "'" + placeName + "' 을(를) 어떤 이름으로 저장할까요? (예: 집, 학교)", "즐겨찾기 추가",
                JOptionPane.QUESTION_MESSAGE);
        if (alias == null) {
            return;   // 취소
        }
        BackgroundTask.run(this, button, () -> app.addFavorite(alias, placeName),
                saved -> JOptionPane.showMessageDialog(this, "'" + saved + "' 즐겨찾기에 저장했어요.",
                        "즐겨찾기", JOptionPane.INFORMATION_MESSAGE));
    }

    private void deleteFavorite(JButton button, FavoritePlace f) {
        int answer = JOptionPane.showConfirmDialog(this, "'" + f + "' 즐겨찾기를 삭제할까요?", "즐겨찾기 삭제",
                JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        BackgroundTask.run(this, button, () -> {
            app.deleteFavorite(f.getFavoriteId());
            return null;
        }, ignored -> { });
    }

    /** 호출 화면 지도: 카카오 지도 이미지가 없을 때는 아래의 그림 지도를 그린다. */
    static class SampleMapCanvas extends MapCanvas {
        JLabel statusTag;   // "예시 지도" 표시 (실제 지도가 나오면 숨긴다)
        private String originName = "";   // 마커 옆에 적을 출발지 이름
        private String destName = "";     // 마커 옆에 적을 도착지 이름

        /** 마커 글자용 출발지·도착지 이름을 바꾸고 다시 그린다. */
        void setRouteNames(String origin, String dest) {
            this.originName = (origin == null) ? "" : origin;
            this.destName = (dest == null) ? "" : dest;
            repaint();
        }

        /**
         * [GUI 담당 12/09 디자인] 원형 마커 + 옆에 "출발: 선문대학교" 같은 글자.
         * 흰 원 → 색 테두리 → 가운데 점 순서로 그려서, 어떤 바탕 위에서도 잘 보이게 한다.
         */
        private void drawPinMarker(Graphics2D g2, int x, int y, Color fillColor, String tag) {
            g2.setColor(Color.WHITE);
            g2.fillOval(x - 12, y - 12, 24, 24);
            g2.setColor(fillColor);
            g2.setStroke(new BasicStroke(3.5f));
            g2.drawOval(x - 10, y - 10, 20, 20);
            g2.fillOval(x - 4, y - 4, 8, 8);

            g2.setFont(new Font("맑은 고딕", Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            // 글자가 화면 오른쪽 밖으로 나가면 마커 왼쪽에 쓴다 (도착 마커가 오른쪽 끝 가까이에 있어서)
            int textX = x + 15;
            if (textX + fm.stringWidth(tag) > getWidth() - 4) {
                textX = x - 15 - fm.stringWidth(tag);
            }
            // 글자 뒤에 반투명 흰 바탕을 깔아서 도로·녹지 위에서도 읽히게 한다
            g2.setColor(new Color(255, 255, 255, 210));
            g2.fillRoundRect(textX - 3, y - fm.getAscent() + 1, fm.stringWidth(tag) + 6, fm.getHeight(), 6, 6);
            g2.setColor(fillColor);
            g2.drawString(tag, textX, y + 4);
        }

        @Override
        protected void onMapChanged(boolean realMap) {
            if (statusTag != null) {
                statusTag.setVisible(!realMap);
            }
        }

        @Override
        protected void paintFallback(Graphics2D g2) {

            g2.setColor(new Color(242, 240, 232));
            g2.fillRect(0, 0, getWidth(), getHeight());

            g2.setColor(new Color(216, 232, 205));
            g2.fillRoundRect(-10, 100, 75, 95, 16, 16);
            g2.fillRoundRect(120, 195, 110, 80, 18, 18);
            g2.fillRoundRect(325, 235, 80, 110, 18, 18);

            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(75, 0, 110, 420);
            g2.drawLine(250, 0, 260, 420);
            g2.drawLine(310, 0, 300, 420);
            g2.drawLine(0, 95, 400, 75);
            g2.drawLine(0, 325, 130, 315);
            g2.drawLine(130, 315, 400, 175);

            GeneralPath routePath = new GeneralPath();
            routePath.moveTo(85, 318);
            routePath.quadTo(185, 255, 295, 188);
            routePath.lineTo(308, 135);

            g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
            g2.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(routePath);

            // 출발(초록) · 도착(빨강) 마커. 경로 선의 시작점(85, 318)과 끝점(308, 135)에 맞춘다
            // (GUI 담당 화면의 "경유" 마커는 경유지 기능을 이번에 넣지 않아서 그리지 않는다)
            drawPinMarker(g2, 85, 318, new Color(34, 160, 85), "출발: " + (originName.isEmpty() ? "-" : originName));
            drawPinMarker(g2, 308, 135, TaxiSharePrototype.DISCOUNT_RED, "도착: " + (destName.isEmpty() ? "-" : destName));
        }
    }
}