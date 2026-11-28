package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import taxi.app.AppService;
import taxi.app.RideReceipt;

/**
 * 결제 완료 화면 (5단계에서 실제 데이터 연동)
 *
 * 화면이 보일 때마다(onShow) AppService.getRideReceipt() 로
 * "방금 끝난 합승" 의 요금 정보를 DB 에서 읽어 와 영수증 카드에 채운다.
 *  - 내 결제 금액   : 매칭할 때 알고리즘이 계산해 DB 에 저장한 분담 금액
 *  - 혼자 탔다면    : 내 출발지 → 목적지를 같은 요금 공식으로 계산한 값
 *  - 아낀 금액      : 혼자 요금 - 내 결제 금액
 *
 * 별점·신고는 아직 화면만 있고, 실제 저장은 6단계에서 연동한다.
 */
public class PaymentCompletePanel extends JPanel implements ScreenListener {
    private final AppService app = AppService.getInstance();

    private int currentRating = 0; // 기본 별점 0점 고정
    private JLabel[] stars = new JLabel[5];
    private JLabel summaryLabel;
    private TaxiSharePrototype mainFrameRef;

    // 영수증 카드의 값 라벨들 (onShow 에서 채운다)
    private JLabel totalFareValue;
    private JLabel soloFareValue;
    private JLabel myFareValue;
    private JLabel savedLabel;

    public PaymentCompletePanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(TaxiSharePrototype.BG_WHITE);
        setBorder(new EmptyBorder(65, 28, 30, 28));

        JPanel checkIconPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int size = 68;
                int x = (getWidth() - size) / 2;
                g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
                g2.fillOval(x, 5, size, size);

                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 20, 40, x + 31, 51);
                g2.drawLine(x + 31, 51, x + 49, 29);
                g2.dispose();
            }
        };
        checkIconPanel.setOpaque(false);
        checkIconPanel.setMaximumSize(new Dimension(350, 80));
        checkIconPanel.setPreferredSize(new Dimension(350, 80));
        add(checkIconPanel);
        add(Box.createVerticalStrut(18));

        JLabel title = UIComponents.createLabel("결제되었습니다", 24, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(title);
        add(Box.createVerticalStrut(8));

        summaryLabel = UIComponents.createLabel("", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        summaryLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(summaryLabel);
        add(Box.createVerticalStrut(18));

        add(createReceiptCard());
        add(Box.createVerticalStrut(26));

        JLabel question = UIComponents.createLabel("이번 동승은 어떠셨나요?", 15, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        question.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(question);
        add(Box.createVerticalStrut(14));

        JPanel starPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        starPanel.setOpaque(false);
        starPanel.setMaximumSize(new Dimension(350, 45));
        starPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        for (int i = 0; i < 5; i++) {
            JLabel star = new JLabel("☆");
            star.setFont(new Font("SansSerif", Font.PLAIN, 34));
            star.setForeground(TaxiSharePrototype.TEXT_GRAY);
            stars[i] = star;
            starPanel.add(star);
        }

        // =========================================================================
        // 클릭 및 드래그(Drag & Slide)로 별점을 자유롭게 선택할 수 있는 마우스 리스너
        // =========================================================================
        MouseAdapter starDragAdapter = new MouseAdapter() {
            private void updateRating(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), starPanel);
                int calculatedRating = 0;
                
                for (int i = 0; i < 5; i++) {
                    Rectangle bounds = stars[i].getBounds();
                    // 마우스 X 좌표가 해당 별의 위치에 걸치거나 우측에 있으면 해당 별점 이상으로 산정
                    if (p.x >= bounds.x - 5) {
                        calculatedRating = i + 1;
                    }
                }
                // 맨 왼쪽 밖으로 나가면 0점 처리
                if (p.x < stars[0].getBounds().x) {
                    calculatedRating = 0;
                }
                setRating(calculatedRating);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                updateRating(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                updateRating(e);
            }
        };

        starPanel.addMouseListener(starDragAdapter);
        starPanel.addMouseMotionListener(starDragAdapter);

        add(starPanel);
        add(Box.createVerticalStrut(8));

        JLabel starHint = UIComponents.createLabel("별을 누르거나 드래그하여 평가해 주세요", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        starHint.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(starHint);
        add(Box.createVerticalStrut(26));

        Icon sirenIcon = new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(TaxiSharePrototype.DISCOUNT_RED);
                g2.fillArc(x + 2, y + 4, 16, 16, 0, 180);
                g2.setColor(new Color(160, 160, 160));
                g2.fillRoundRect(x, y + 12, 20, 5, 3, 3);
                g2.dispose();
            }
            @Override
            public int getIconWidth() { return 20; }
            @Override
            public int getIconHeight() { return 18; }
        };

        JButton reportBtn = new JButton("신고하기", sirenIcon) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(TaxiSharePrototype.BG_WHITE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 40, 40);
                g2.setColor(TaxiSharePrototype.BORDER_GRAY);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 40, 40);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        reportBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        reportBtn.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        reportBtn.setIconTextGap(8);
        reportBtn.setHorizontalTextPosition(SwingConstants.RIGHT);
        reportBtn.setContentAreaFilled(false);
        reportBtn.setBorderPainted(false);
        reportBtn.setFocusPainted(false);
        reportBtn.setMaximumSize(new Dimension(155, 42));
        reportBtn.setPreferredSize(new Dimension(155, 42));
        reportBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        reportBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        reportBtn.addActionListener(e -> openReportDialog());
        add(reportBtn);

        add(Box.createVerticalGlue());

        UIComponents.RoundedButton doneBtn = new UIComponents.RoundedButton("완료", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        doneBtn.addActionListener(e -> {
            // TODO(6단계): 고른 별점을 app.rate(...) 로 동승자들에게 저장
            JOptionPane.showMessageDialog(this, "이용해 주셔서 감사합니다!");
            goHome();
        });
        add(doneBtn);
    }

    /**
     * 화면이 보일 때마다 호출된다. (TaxiSharePrototype.showScreen 이 불러 줌)
     * 예전 addNotify() 는 프로그램 시작 때 한 번만 불려서 두 번째 합승부터는 금액이 안 바뀌었다.
     */
    @Override
    public void onShow() {
        setRating(0);
        // DB 를 읽는 동안 화면이 비어 보이지 않게, 하차 직전에 받아 둔 값으로 먼저 채운다
        summaryLabel.setText(String.format("%,d원 · %s → %s", mainFrameRef.getCurrentPaidFare(),
                mainFrameRef.getCurrentOrigin(), mainFrameRef.getCurrentDestination()));
        setReceiptLoading();

        // DB 작업은 BackgroundTask 로 (화면이 멈추지 않게). 실패하면 안내창을 띄우고 카드는 "-" 로 둔다.
        BackgroundTask.run(this, null, app::getRideReceipt, this::showReceipt, this::setReceiptUnavailable);
    }

    /** 영수증 값으로 화면 채우기 */
    private void showReceipt(RideReceipt r) {
        summaryLabel.setText(String.format("%,d원 · %s → %s",
                r.getMyFare(), r.getOriginName(), r.getDestinationName()));
        totalFareValue.setText(String.format("%,d원 (%d명 · %.1fkm)",
                r.getTotalFare(), r.getRiderCount(), r.getTotalDistanceM() / 1000.0));
        soloFareValue.setText(String.format("%,d원", r.getSoloFare()));
        myFareValue.setText(String.format("%,d원", r.getMyFare()));
        if (r.getSavedAmount() > 0) {
            savedLabel.setText(String.format("혼자 탈 때보다 %,d원 (%d%%) 아꼈어요!",
                    r.getSavedAmount(), r.getSavedPercent()));
        } else {
            savedLabel.setText("이번에는 우회 때문에 절약된 금액이 없어요.");
        }
    }

    private void setReceiptLoading() {
        totalFareValue.setText("불러오는 중...");
        soloFareValue.setText("-");
        myFareValue.setText("-");
        savedLabel.setText(" ");
    }

    private void setReceiptUnavailable() {
        totalFareValue.setText("-");
        savedLabel.setText("요금 정보를 불러오지 못했어요.");
    }

    /**
     * 영수증 카드: [항목 이름 | 값] 을 한 줄씩 쌓는다.
     * GridBagLayout 대신 줄마다 BorderLayout(왼쪽=이름, 오른쪽=값)을 써서 단순하게 만들었다.
     */
    private JPanel createReceiptCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(new Color(248, 249, 252));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(12, 16, 12, 16)));
        card.setMaximumSize(new Dimension(344, 130));
        card.setAlignmentX(Component.CENTER_ALIGNMENT);

        totalFareValue = UIComponents.createLabel("-", 13, Font.PLAIN, TaxiSharePrototype.TEXT_DARK);
        soloFareValue = UIComponents.createLabel("-", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        myFareValue = UIComponents.createLabel("-", 15, Font.BOLD, TaxiSharePrototype.PRIMARY_BLUE);

        card.add(createReceiptRow("택시 전체 요금", totalFareValue));
        card.add(Box.createVerticalStrut(6));
        card.add(createReceiptRow("혼자 탔다면", soloFareValue));
        card.add(Box.createVerticalStrut(6));
        card.add(createReceiptRow("내 결제 금액", myFareValue));
        card.add(Box.createVerticalStrut(8));

        savedLabel = UIComponents.createLabel(" ", 12, Font.BOLD, TaxiSharePrototype.DISCOUNT_RED);
        JPanel savedRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        savedRow.setOpaque(false);
        savedRow.add(savedLabel);
        card.add(savedRow);
        return card;
    }

    private JPanel createReceiptRow(String name, JLabel valueLabel) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(UIComponents.createLabel(name, 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY), BorderLayout.WEST);
        row.add(valueLabel, BorderLayout.EAST);
        return row;
    }

    /**
     * 홈으로 돌아가기. app.finishRide() 로 "진행 중인 합승" 정보를 비워야
     * 다음 호출 때 지난 매칭이 섞이지 않는다.
     */
    private void goHome() {
        setRating(0);
        app.finishRide();
        mainFrameRef.showScreen("HOME");
    }
    
    private void openReportDialog() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, "동승자 신고", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(340, 360);
        dialog.setLocationRelativeTo(this);
        dialog.setResizable(false);

        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(TaxiSharePrototype.BG_WHITE);
        root.setBorder(new EmptyBorder(20, 20, 20, 20));

        JLabel titleLbl = UIComponents.createLabel("신고 사유 입력", 18, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(titleLbl);
        root.add(Box.createVerticalStrut(6));

        JLabel subLbl = UIComponents.createLabel("접수된 내용은 운영팀에 전달됩니다.", 11, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        subLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(subLbl);
        root.add(Box.createVerticalStrut(14));

        // 빠른 선택용 사유 콤보박스
        String[] presets = {
                "직접 입력",
                "노쇼 / 약속 시간 미준수",
                "경로 무단 변경 또는 하차 요구",
                "불쾌한 언행 및 매너 부족",
                "요금 정산 분쟁"
        };
        JComboBox<String> reasonCombo = new JComboBox<>(presets);
        reasonCombo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        reasonCombo.setBackground(Color.WHITE);
        reasonCombo.setMaximumSize(new Dimension(300, 34));
        reasonCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(reasonCombo);
        root.add(Box.createVerticalStrut(10));

        // 상세 신고 사유 입력란
        JTextArea detailArea = new JTextArea(4, 20);
        detailArea.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        detailArea.setLineWrap(true);
        detailArea.setWrapStyleWord(true);
        detailArea.setBorder(new EmptyBorder(8, 10, 8, 10));

        JScrollPane scrollPane = new JScrollPane(detailArea);
        scrollPane.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        scrollPane.setMaximumSize(new Dimension(300, 105));
        scrollPane.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(scrollPane);
        root.add(Box.createVerticalStrut(16));

        // 콤보박스 선택 시 기본 문구 채우기
        reasonCombo.addActionListener(e -> {
            String selected = (String) reasonCombo.getSelectedItem();
            if (selected != null && !"직접 입력".equals(selected) && detailArea.getText().trim().isEmpty()) {
                detailArea.setText(selected);
            }
        });

        // 하단 취소 / 제출 버튼
        JPanel btnRow = new JPanel(new GridLayout(1, 2, 10, 0));
        btnRow.setOpaque(false);
        btnRow.setMaximumSize(new Dimension(300, 42));
        btnRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton cancelBtn = new JButton("취소");
        cancelBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        cancelBtn.setBackground(new Color(240, 240, 240));
        cancelBtn.setForeground(TaxiSharePrototype.TEXT_DARK);
        cancelBtn.setFocusPainted(false);
        cancelBtn.setBorderPainted(false);
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cancelBtn.addActionListener(e -> dialog.dispose());

        JButton submitBtn = new JButton("신고 제출");
        submitBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        submitBtn.setBackground(TaxiSharePrototype.PRIMARY_BLUE);
        submitBtn.setForeground(Color.WHITE);
        submitBtn.setFocusPainted(false);
        submitBtn.setBorderPainted(false);
        submitBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        submitBtn.addActionListener(e -> {
            String reasonText = detailArea.getText().trim();
            if (reasonText.isEmpty()) {
                JOptionPane.showMessageDialog(dialog,
                        "신고 사유를 입력해주세요.",
                        "입력 안내",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }

            JOptionPane.showMessageDialog(dialog,
                    "신고가 정상적으로 접수되었습니다.",
                    "접수 완료",
                    JOptionPane.INFORMATION_MESSAGE);
            dialog.dispose();
            // TODO(6단계): app.report(...) 로 실제 신고 저장
            goHome();
        });

        btnRow.add(cancelBtn);
        btnRow.add(submitBtn);
        root.add(btnRow);

        dialog.setContentPane(root);
        dialog.setVisible(true);
    }

    private void setRating(int rating) {
        this.currentRating = rating;
        for (int i = 0; i < 5; i++) {
            if (i < rating) {
                stars[i].setText("★");
                stars[i].setForeground(new Color(255, 193, 7));
            } else {
                stars[i].setText("☆");
                stars[i].setForeground(TaxiSharePrototype.TEXT_GRAY);
            }
        }
    }
}