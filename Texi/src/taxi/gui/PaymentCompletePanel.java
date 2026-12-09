package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import taxi.app.AppException;
import taxi.app.AppService;
import taxi.app.MatchView;
import taxi.app.RideReceipt;
import taxi.model.Report;

/**
 * 결제 완료 화면 (5단계: 실제 요금, 6단계: 평점·신고 저장)
 *
 * 화면이 보일 때마다(onShow) AppService.getRideReceipt() 로
 * "방금 끝난 합승" 의 요금 정보와 동승자 목록을 DB 에서 읽어 온다.
 *
 *  - 영수증 카드 : 내 결제 금액, 혼자 탔다면 요금, 아낀 금액
 *  - 평점       : 동승자마다 별점 한 줄씩. "완료" 를 누르면 고른 사람만 저장 (안 고르면 건너뜀)
 *  - 신고       : 누구를, 어떤 사유로 신고할지 고르는 창. 저장되면 신고 누적 검사도 자동으로 된다.
 */
public class PaymentCompletePanel extends JPanel implements ScreenListener {
    private final AppService app = AppService.getInstance();
    private final TaxiSharePrototype mainFrameRef;

    private JLabel summaryLabel;

    // 영수증 카드의 값 라벨들 (onShow 에서 채운다)
    private JLabel totalFareValue;
    private JLabel soloFareValue;
    private JLabel myFareValue;
    private JLabel savedLabel;

    // 동승자별 별점 줄이 들어가는 영역
    private JPanel ratingListPanel;
    private final Map<MatchView.Rider, StarRating> ratingInputs = new LinkedHashMap<>(); // 화면 순서 유지
    private final Set<Long> reportedIds = new HashSet<>();   // 이번 합승에서 이미 신고한 동승자

    private UIComponents.RoundedButton doneBtn;
    private JButton reportBtn;

    // 신고 사유: 화면 문구 → DB 에 저장할 사유 코드 (Report.Reason)
    private static final Map<String, Report.Reason> REPORT_REASONS = new LinkedHashMap<>();
    static {
        REPORT_REASONS.put("노쇼 / 약속 시간 미준수", Report.Reason.NO_SHOW);
        REPORT_REASONS.put("경로 무단 변경 또는 하차 요구", Report.Reason.ROUTE_DEVIATION);
        REPORT_REASONS.put("불쾌한 언행 및 매너 부족", Report.Reason.ABUSE);
        REPORT_REASONS.put("요금 정산 분쟁", Report.Reason.FARE_DISPUTE);
        REPORT_REASONS.put("기타 (직접 입력)", Report.Reason.OTHER);
    }

    public PaymentCompletePanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(TaxiSharePrototype.BG_WHITE);
        setBorder(new EmptyBorder(45, 28, 30, 28));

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
        add(Box.createVerticalStrut(14));

        JLabel title = UIComponents.createLabel("결제되었습니다", 24, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(title);
        add(Box.createVerticalStrut(8));

        summaryLabel = UIComponents.createLabel(" ", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        summaryLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(summaryLabel);
        add(Box.createVerticalStrut(16));

        add(createReceiptCard());
        add(Box.createVerticalStrut(22));

        JLabel question = UIComponents.createLabel("이번 동승은 어떠셨나요?", 15, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        question.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(question);
        add(Box.createVerticalStrut(4));

        JLabel starHint = UIComponents.createLabel("동승자별로 별을 누르거나 드래그해 주세요 (선택)", 12, Font.PLAIN,
                TaxiSharePrototype.TEXT_GRAY);
        starHint.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(starHint);
        add(Box.createVerticalStrut(10));

        // 동승자 수(1~3명)에 따라 onShow 에서 줄을 채운다
        ratingListPanel = new JPanel();
        ratingListPanel.setLayout(new BoxLayout(ratingListPanel, BoxLayout.Y_AXIS));
        ratingListPanel.setOpaque(false);
        ratingListPanel.setMaximumSize(new Dimension(344, 130));
        ratingListPanel.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(ratingListPanel);
        add(Box.createVerticalStrut(16));

        reportBtn = createReportButton();
        add(reportBtn);

        add(Box.createVerticalGlue());

        doneBtn = new UIComponents.RoundedButton("평가 완료", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        doneBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        doneBtn.addActionListener(e -> submitRatings());
        add(doneBtn);
    }

    // =================================================================
    // 화면 표시
    // =================================================================

    /**
     * 화면이 보일 때마다 호출된다. (TaxiSharePrototype.showScreen 이 불러 줌)
     * 예전 addNotify() 는 프로그램 시작 때 한 번만 불려서 두 번째 합승부터는 금액이 안 바뀌었다.
     */
    @Override
    public void onShow() {
        // 지난 합승의 별점·신고 기록이 남지 않게 비운다
        ratingInputs.clear();
        reportedIds.clear();
        ratingListPanel.removeAll();
        ratingListPanel.revalidate();
        ratingListPanel.repaint();

        // DB 를 읽는 동안 화면이 비어 보이지 않게, 하차 직전에 받아 둔 값으로 먼저 채운다
        summaryLabel.setText(String.format("%,d원 · %s → %s", mainFrameRef.getCurrentPaidFare(),
                mainFrameRef.getCurrentOrigin(), mainFrameRef.getCurrentDestination()));
        setReceiptLoading();

        // DB 작업은 BackgroundTask 로 (화면이 멈추지 않게). 실패하면 안내창을 띄우고 카드는 "-" 로 둔다.
        BackgroundTask.run(this, doneBtn, app::getRideReceipt, this::showReceipt, this::setReceiptUnavailable);
    }

    /** 영수증 값과 동승자 별점 줄로 화면 채우기 */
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

        for (MatchView.Rider partner : r.getPartners()) {
            StarRating stars = new StarRating(24);
            ratingInputs.put(partner, stars);
            ratingListPanel.add(createRatingRow(partner, stars));
        }
        ratingListPanel.revalidate();
        ratingListPanel.repaint();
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

    // =================================================================
    // 평점 저장
    // =================================================================

    /** 한 사람의 평점 저장 결과 (뒤에서 저장한 뒤 화면에 알려 주기 위한 작은 묶음) */
    private static class RateResult {
        final List<MatchView.Rider> saved = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    /**
     * "평가 완료" 버튼.
     * 별점을 고른 동승자에게만 평점을 저장한다. 아무도 고르지 않았으면 확인만 받고 홈으로.
     * 한 명이 실패해도 나머지는 저장하고, 저장된 사람의 별점은 잠가서 다시 보내지 않게 한다.
     */
    private void submitRatings() {
        // 아직 저장 안 했고(editable) 별점을 고른 사람만 모은다
        Map<MatchView.Rider, Integer> toSave = new LinkedHashMap<>();
        for (Map.Entry<MatchView.Rider, StarRating> e : ratingInputs.entrySet()) {
            if (e.getValue().isEditable() && e.getValue().getRatingOrNull() != null) {
                toSave.put(e.getKey(), e.getValue().getRating());
            }
        }

        if (toSave.isEmpty()) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "평점을 남기지 않고 끝낼까요?\n평점은 다음 매칭 때 좋은 동승자를 찾는 데 쓰여요.",
                    "평가 건너뛰기", JOptionPane.YES_NO_OPTION);
            if (answer == JOptionPane.YES_OPTION) {
                goHome();
            }
            return;
        }

        // 뒤에서 한 명씩 저장. 실패한 사람은 오류 문구만 모아 두고 다음 사람으로 넘어간다.
        BackgroundTask.run(this, doneBtn, () -> {
            RateResult result = new RateResult();
            for (Map.Entry<MatchView.Rider, Integer> e : toSave.entrySet()) {
                MatchView.Rider partner = e.getKey();
                try {
                    app.rate(partner.getMemberId(), e.getValue());
                    result.saved.add(partner);
                } catch (AppException ex) {
                    result.errors.add(partner.getNickname() + ": " + ex.getMessage());
                }
            }
            return result;
        }, result -> {
            for (MatchView.Rider partner : result.saved) {
                ratingInputs.get(partner).setEditable(false);   // 저장된 별점은 잠근다
            }
            if (result.errors.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "동승자 " + result.saved.size() + "명에게 평점을 남겼어요.\n이용해 주셔서 감사합니다!");
                goHome();
            } else {
                // 일부 실패: 화면에 남아서 다시 시도하거나 건너뛸 수 있게 한다
                JOptionPane.showMessageDialog(this,
                        "일부 평점을 저장하지 못했어요.\n" + String.join("\n", result.errors),
                        "평점 저장", JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    /**
     * 홈으로 돌아가기. app.finishRide() 로 "진행 중인 합승" 정보를 비워야
     * 다음 호출 때 지난 매칭이 섞이지 않는다.
     */
    private void goHome() {
        app.finishRide();
        mainFrameRef.showScreen("HOME");
    }

    // =================================================================
    // 신고
    // =================================================================

    private void openReportDialog() {
        // 신고할 수 있는 사람 = 아직 신고하지 않은 동승자
        List<MatchView.Rider> targets = new ArrayList<>();
        for (MatchView.Rider partner : ratingInputs.keySet()) {
            if (!reportedIds.contains(partner.getMemberId())) {
                targets.add(partner);
            }
        }
        if (targets.isEmpty()) {
            JOptionPane.showMessageDialog(this, ratingInputs.isEmpty()
                    ? "동승자 정보를 불러오지 못해 신고할 수 없어요."
                    : "이번 합승의 동승자는 모두 신고했어요.");
            return;
        }

        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, "동승자 신고", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(340, 420);
        dialog.setLocationRelativeTo(this);
        dialog.setResizable(false);

        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(TaxiSharePrototype.BG_WHITE);
        root.setBorder(new EmptyBorder(20, 20, 20, 20));

        JLabel titleLbl = UIComponents.createLabel("동승자 신고", 18, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(titleLbl);
        root.add(Box.createVerticalStrut(6));

        JLabel subLbl = UIComponents.createLabel("서로 다른 3명에게 신고가 쌓이면 이용이 정지됩니다.", 11, Font.PLAIN,
                TaxiSharePrototype.TEXT_GRAY);
        subLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(subLbl);
        root.add(Box.createVerticalStrut(14));

        // 1) 누구를
        root.add(createDialogLabel("신고할 동승자"));
        JComboBox<String> targetCombo = new JComboBox<>();
        for (MatchView.Rider t : targets) {
            targetCombo.addItem(t.getNickname());
        }
        styleCombo(targetCombo);
        root.add(targetCombo);
        root.add(Box.createVerticalStrut(10));

        // 2) 왜
        root.add(createDialogLabel("신고 사유"));
        JComboBox<String> reasonCombo = new JComboBox<>(REPORT_REASONS.keySet().toArray(new String[0]));
        styleCombo(reasonCombo);
        root.add(reasonCombo);
        root.add(Box.createVerticalStrut(10));

        // 3) 상세 내용
        JTextArea detailArea = new JTextArea(4, 20);
        detailArea.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        detailArea.setLineWrap(true);
        detailArea.setWrapStyleWord(true);
        detailArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        detailArea.setText((String) reasonCombo.getSelectedItem());

        JScrollPane scrollPane = new JScrollPane(detailArea);
        scrollPane.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        scrollPane.setMaximumSize(new Dimension(300, 95));
        scrollPane.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(scrollPane);
        root.add(Box.createVerticalStrut(16));

        // 사유를 바꾸면, 사용자가 직접 쓴 내용이 없을 때만 기본 문구로 바꿔 준다
        reasonCombo.addActionListener(e -> {
            String text = detailArea.getText().trim();
            if (text.isEmpty() || REPORT_REASONS.containsKey(text)) {
                String selected = (String) reasonCombo.getSelectedItem();
                detailArea.setText(REPORT_REASONS.get(selected) == Report.Reason.OTHER ? "" : selected);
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
        cancelBtn.addActionListener(e -> dialog.dispose());

        JButton submitBtn = new JButton("신고 제출");
        submitBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        submitBtn.setBackground(TaxiSharePrototype.PRIMARY_BLUE);
        submitBtn.setForeground(Color.WHITE);
        submitBtn.setFocusPainted(false);
        submitBtn.setBorderPainted(false);
        submitBtn.addActionListener(e -> {
            String detail = detailArea.getText().trim();
            if (detail.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "신고 사유를 입력해주세요.", "입력 안내",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            MatchView.Rider target = targets.get(targetCombo.getSelectedIndex());
            Report.Reason reason = REPORT_REASONS.get((String) reasonCombo.getSelectedItem());

            BackgroundTask.run(dialog, submitBtn,
                    () -> app.report(target.getMemberId(), reason, detail),
                    saved -> {
                        reportedIds.add(target.getMemberId());
                        JOptionPane.showMessageDialog(dialog,
                                target.getNickname() + "님 신고가 접수되었습니다.\n운영팀이 확인 후 처리합니다.",
                                "접수 완료", JOptionPane.INFORMATION_MESSAGE);
                        dialog.dispose();
                        // 신고 후에도 이 화면에 남는다 → 다른 동승자 평점은 계속 남길 수 있다
                    });
        });

        btnRow.add(cancelBtn);
        btnRow.add(submitBtn);
        root.add(btnRow);

        dialog.setContentPane(root);
        dialog.setVisible(true);
    }

    // =================================================================
    // 화면 조각 만들기
    // =================================================================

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

    /** 동승자 한 명의 별점 줄: [닉네임 ★4.8 (5)] .......... [☆☆☆☆☆] */
    private JPanel createRatingRow(MatchView.Rider partner, StarRating stars) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(344, 40));
        row.setBorder(new EmptyBorder(2, 4, 2, 0));

        JLabel name = UIComponents.createLabel(
                "<html><b>" + partner.getNickname() + "</b> <font color='#888888'>"
                        + partner.getRatingText() + "</font></html>",
                13, Font.PLAIN, TaxiSharePrototype.TEXT_DARK);
        row.add(name, BorderLayout.WEST);
        row.add(stars, BorderLayout.EAST);
        return row;
    }

    private JButton createReportButton() {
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

        JButton btn = new JButton("신고하기", sirenIcon) {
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
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        btn.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        btn.setIconTextGap(8);
        btn.setHorizontalTextPosition(SwingConstants.RIGHT);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setMaximumSize(new Dimension(155, 42));
        btn.setPreferredSize(new Dimension(155, 42));
        btn.setAlignmentX(Component.CENTER_ALIGNMENT);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> openReportDialog());
        return btn;
    }

    private JLabel createDialogLabel(String text) {
        JLabel lbl = UIComponents.createLabel(text, 12, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        lbl.setBorder(new EmptyBorder(0, 0, 4, 0));
        return lbl;
    }

    private static void styleCombo(JComboBox<String> combo) {
        combo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        combo.setBackground(Color.WHITE);
        combo.setMaximumSize(new Dimension(300, 34));
        combo.setAlignmentX(Component.LEFT_ALIGNMENT);
    }
}
