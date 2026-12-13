package taxi;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.GeneralPath;

public class MatchingResultPanel extends JPanel {
    private JLabel statusTitleLabel;
    private JLabel statusDescLabel;
    private JPanel partnerInfoCard;
    private JLabel partnerNameLabel;
    private JLabel partnerTypeBadge;
    private JLabel partnerRatingLabel;
    private JLabel partnerStyleLabel;
    private UIComponents.RoundedButton actionBtn;
    private JPanel bottomSheet;

    private Timer matchTimer;
    private boolean isMatched = false;

    public MatchingResultPanel(TaxiSharePrototype mainFrame) {
        setLayout(new BorderLayout());
        setBackground(TaxiSharePrototype.BG_WHITE);

        JPanel mapCanvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(new Color(242, 240, 232));
                g2.fillRect(0, 0, getWidth(), getHeight());

                g2.setColor(new Color(216, 232, 205));
                g2.fillRoundRect(12, 85, 165, 115, 16, 16);
                g2.fillRoundRect(225, 210, 145, 110, 18, 18);

                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(85, 0, 105, getHeight());
                g2.drawLine(255, 0, 265, getHeight());
                g2.drawLine(0, 110, getWidth(), 95);
                g2.drawLine(0, 310, 145, 300);
                g2.drawLine(145, 300, getWidth(), 185);

                GeneralPath routePath = new GeneralPath();
                routePath.moveTo(95, 305);
                routePath.quadTo(185, 250, 265, 130);

                g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
                g2.setStroke(new BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(routePath);

                g2.setColor(Color.WHITE);
                g2.fillOval(83, 293, 24, 24);
                g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
                g2.setStroke(new BasicStroke(4f));
                g2.drawOval(87, 297, 16, 16);

                g2.setColor(Color.WHITE);
                g2.fillOval(253, 118, 24, 24);
                g2.setColor(TaxiSharePrototype.TEXT_DARK);
                g2.setStroke(new BasicStroke(4f));
                g2.drawOval(257, 122, 16, 16);

                g2.dispose();
            }
        };
        add(mapCanvas, BorderLayout.CENTER);

        bottomSheet = new JPanel();
        bottomSheet.setLayout(new BoxLayout(bottomSheet, BoxLayout.Y_AXIS));
        bottomSheet.setBackground(TaxiSharePrototype.BG_WHITE);
        bottomSheet.setBorder(new EmptyBorder(14, 24, 24, 24));

        JPanel handleBar = new JPanel();
        handleBar.setBackground(new Color(215, 215, 215));
        handleBar.setMaximumSize(new Dimension(40, 4));
        handleBar.setPreferredSize(new Dimension(40, 4));
        handleBar.setAlignmentX(Component.CENTER_ALIGNMENT);
        bottomSheet.add(handleBar);
        bottomSheet.add(Box.createVerticalStrut(14));

        statusTitleLabel = UIComponents.createLabel("주변 이웃을 찾는 중입니다...", 18, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        statusTitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(statusTitleLabel);
        bottomSheet.add(Box.createVerticalStrut(6));

        statusDescLabel = UIComponents.createLabel("같은 경로로 이동하는 탑승자를 매칭하고 있어요.", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        statusDescLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(statusDescLabel);
        bottomSheet.add(Box.createVerticalStrut(14));

        partnerInfoCard = new JPanel();
        partnerInfoCard.setLayout(new BoxLayout(partnerInfoCard, BoxLayout.Y_AXIS));
        partnerInfoCard.setBackground(new Color(248, 249, 252));
        partnerInfoCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(12, 14, 12, 14)
        ));
        partnerInfoCard.setMaximumSize(new Dimension(350, 96));
        partnerInfoCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        partnerInfoCard.setVisible(false);

        JPanel partnerHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        partnerHeader.setOpaque(false);
        partnerHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel avatarIcon = createPartnerAvatarIcon();
        partnerNameLabel = UIComponents.createLabel("매칭 대기 중...", 14, Font.BOLD, TaxiSharePrototype.TEXT_DARK);

        partnerTypeBadge = new JLabel(" 학생 ");
        partnerTypeBadge.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        partnerTypeBadge.setForeground(TaxiSharePrototype.PRIMARY_BLUE);
        partnerTypeBadge.setBackground(TaxiSharePrototype.HERO_CIRCLE_BG);
        partnerTypeBadge.setOpaque(true);
        partnerTypeBadge.setVisible(false);

        partnerRatingLabel = UIComponents.createLabel("", 12, Font.BOLD, new Color(215, 155, 0));
        partnerRatingLabel.setVisible(false);

        partnerHeader.add(avatarIcon);
        partnerHeader.add(partnerNameLabel);
        partnerHeader.add(partnerTypeBadge);
        partnerHeader.add(partnerRatingLabel);

        partnerStyleLabel = UIComponents.createLabel("", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        partnerStyleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        partnerInfoCard.add(partnerHeader);
        partnerInfoCard.add(Box.createVerticalStrut(6));
        partnerInfoCard.add(partnerStyleLabel);

        bottomSheet.add(partnerInfoCard);
        bottomSheet.add(Box.createVerticalStrut(18));

        actionBtn = new UIComponents.RoundedButton("매칭 취소", TaxiSharePrototype.BORDER_GRAY, TaxiSharePrototype.TEXT_DARK);
        actionBtn.addActionListener(e -> {
            if (!isMatched) {
                stopMatchTimer();
                resetMatchingState();
                mainFrame.showScreen("CALL");
            } else {
                mainFrame.showScreen("PAYMENT");
                resetMatchingState();
            }
        });
        bottomSheet.add(actionBtn);

        add(bottomSheet, BorderLayout.SOUTH);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        startMatchingSimulation();
    }

    @Override
    public void removeNotify() {
        stopMatchTimer();
        super.removeNotify();
    }

    public void startMatchingSimulation() {
        stopMatchTimer();
        resetMatchingState();

        matchTimer = new Timer(2500, e -> updateMatchCompleteState("김이웃", "스쳐 지나가는 바람처럼 고요하게, 가벼운 인사 정도만 나누어요", "학생", 4.9));
        matchTimer.setRepeats(false);
        matchTimer.start();
    }

    public void updateMatchCompleteState(String partnerId, String partnerStyle) {
        updateMatchCompleteState(partnerId, partnerStyle, "일반", 4.8);
    }

    public void updateMatchCompleteState(String partnerId, String partnerStyle, String partnerType, double averageRating) {
        stopMatchTimer();
        isMatched = true;

        statusTitleLabel.setText("동승 매칭이 완료되었습니다!");
        statusDescLabel.setText("같은 경로 이웃과 연결되었어요. 탑승 후 결제를 진행하세요.");

        partnerNameLabel.setText(partnerId + " 님");

        String safeType = (partnerType == null || partnerType.trim().isEmpty()) ? "일반" : partnerType.trim();
        partnerTypeBadge.setText(" " + safeType + " ");
        partnerTypeBadge.setVisible(true);

        partnerRatingLabel.setText(String.format("★ %.1f", averageRating));
        partnerRatingLabel.setVisible(true);

        partnerStyleLabel.setText("<html><body style='width:270px;'>\"" + partnerStyle + "\"</body></html>");
        partnerInfoCard.setVisible(true);

        actionBtn.setText("결제 화면으로 이동");
        actionBtn.setBackground(TaxiSharePrototype.PRIMARY_BLUE);
        actionBtn.setForeground(Color.WHITE);

        bottomSheetRevalidate();
    }

    public void resetMatchingState() {
        isMatched = false;
        statusTitleLabel.setText("주변 이웃을 찾는 중입니다...");
        statusDescLabel.setText("같은 경로로 이동하는 탑승자를 매칭하고 있어요.");

        partnerInfoCard.setVisible(false);
        partnerNameLabel.setText("매칭 대기 중...");
        partnerTypeBadge.setVisible(false);
        partnerRatingLabel.setVisible(false);
        partnerStyleLabel.setText("");

        actionBtn.setText("매칭 취소");
        actionBtn.setBackground(TaxiSharePrototype.BORDER_GRAY);
        actionBtn.setForeground(TaxiSharePrototype.TEXT_DARK);

        bottomSheetRevalidate();
    }

    private void stopMatchTimer() {
        if (matchTimer != null && matchTimer.isRunning()) {
            matchTimer.stop();
        }
    }
    
    private JPanel createPartnerAvatarIcon() {
        JPanel icon = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int size = Math.min(getWidth(), getHeight()) - 2;
                int x = (getWidth() - size) / 2;
                int y = (getHeight() - size) / 2;

                Color bg = TaxiSharePrototype.HERO_CIRCLE_BG;
                Color fg = TaxiSharePrototype.PRIMARY_BLUE;

                g2.setColor(bg);
                g2.fillOval(x, y, size, size);

                Shape oldClip = g2.getClip();
                g2.clip(new java.awt.geom.Ellipse2D.Double(x, y, size, size));

                double headR = size * 0.20;
                double headCx = x + size / 2.0;
                double headCy = y + size * 0.36;

                double shoulderW = size * 0.68;
                double shoulderH = size * 0.42;
                double shoulderX = x + (size - shoulderW) / 2.0;
                double shoulderY = y + size * 0.64;

                g2.setColor(fg);
                g2.fill(new java.awt.geom.Ellipse2D.Double(shoulderX, shoulderY, shoulderW, shoulderH));
                g2.fill(new java.awt.geom.Ellipse2D.Double(headCx - headR, headCy - headR, headR * 2, headR * 2));

                g2.setClip(oldClip);
                g2.dispose();
            }
        };
        icon.setOpaque(false);
        Dimension d = new Dimension(20, 20);
        icon.setPreferredSize(d);
        icon.setMinimumSize(d);
        icon.setMaximumSize(d);
        return icon;
    }

    private void bottomSheetRevalidate() {
        if (bottomSheet != null) {
            bottomSheet.revalidate();
            bottomSheet.repaint();
        }
    }
}