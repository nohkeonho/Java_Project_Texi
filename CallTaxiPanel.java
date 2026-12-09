package taxi;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.GeneralPath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public class CallTaxiPanel extends JPanel {
    private static final String DEFAULT_ORIGIN = "선문대학교";
    private static final String DEFAULT_DEST = "천안터미널";
    private static final String DEFAULT_WAYPOINT = "아산역";
    private static final int BASE_FARE = 12000;
    private static final int MIN_PAX = 2;
    private static final int MAX_PAX = 4;
    private static final int MAX_FAVORITES = 5;

    private static final List<String> PLACE_CANDIDATES = Arrays.asList(
            "선문대학교",
            "아산역",
            "천안아산역",
            "천안터미널",
            "배방역",
            "온양온천역",
            "신세계백화점 천안아산점",
            "단국대학교 천안캠퍼스"
    );

    private int paxCount = MIN_PAX;
    private JLabel paxValueLabel;
    private JButton minusPaxBtn;
    private JButton plusPaxBtn;
    private JComboBox<String> partnerTypeCombo;
    private JLabel priceLabel;
    private JLabel saveInfoLabel;
    private JTextField originField;
    private JTextField destField;
    private JButton favStarBtn;
    private JButton favListBtn;
    private boolean isLoading = false;
    private Consumer<String[]> onRouteChangedCallback;
    private SampleMapCanvas mapCanvas;

    // 최대 5개 즐겨찾기 경로 저장 ("출발지 → 도착지")
    private final List<String[]> favoriteRoutes = new ArrayList<>();

    public CallTaxiPanel(TaxiSharePrototype mainFrame) {
        setLayout(new BorderLayout());
        setBackground(TaxiSharePrototype.BG_WHITE);

        // 기본 즐겨찾기 샘플 1개
        favoriteRoutes.add(new String[]{DEFAULT_ORIGIN, DEFAULT_DEST});

        mapCanvas = new SampleMapCanvas(this);
        mapCanvas.setLayout(null);

        // 뒤로 가기 버튼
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
        backButtonPanel.setBounds(12, 12, 38, 38);
        backButtonPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backButtonPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                mainFrame.showScreen("HOME");
            }
        });
        mapCanvas.add(backButtonPanel);

        // 출발지 / 도착지 검색 바
        JPanel routeBar = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 7)) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 36, 36);
                g2.setColor(new Color(230, 230, 230));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 36, 36);
                g2.dispose();
            }
        };
        routeBar.setOpaque(false);
        routeBar.setBounds(54, 12, 274, 38);

        JPanel originDot = createColorDot(new Color(34, 160, 85));
        originField = new JTextField(DEFAULT_ORIGIN, 7);
        originField.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        originField.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

        JLabel arrowText = UIComponents.createLabel("→", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);

        JPanel destDot = createColorDot(TaxiSharePrototype.DISCOUNT_RED);
        destField = new JTextField(DEFAULT_DEST, 7);
        destField.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        destField.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

        routeBar.add(originDot);
        routeBar.add(originField);
        routeBar.add(arrowText);
        routeBar.add(destDot);
        routeBar.add(destField);
        mapCanvas.add(routeBar);

        // 출발지 / 도착지 장소 자동완성 연결
        attachAutocomplete(originField);
        attachAutocomplete(destField);

        // 출발/도착 옆 ★ 즐겨찾기 저장 & 목록 버튼
        favStarBtn = new JButton("★");
        favStarBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        favStarBtn.setToolTipText("현재 경로 즐겨찾기 저장 (최대 5개)");
        favStarBtn.setMargin(new Insets(0, 0, 0, 0));
        favStarBtn.setFocusPainted(false);
        favStarBtn.setBackground(Color.WHITE);
        favStarBtn.setForeground(new Color(245, 180, 0));
        favStarBtn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        favStarBtn.setBounds(332, 12, 26, 38);
        favStarBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        favStarBtn.addActionListener(e -> saveCurrentRouteToFavorites());
        mapCanvas.add(favStarBtn);

        favListBtn = new JButton("목록");
        favListBtn.setFont(new Font("맑은 고딕", Font.BOLD, 10));
        favListBtn.setToolTipText("저장된 즐겨찾기 경로 불러오기");
        favListBtn.setMargin(new Insets(0, 0, 0, 0));
        favListBtn.setFocusPainted(false);
        favListBtn.setBackground(new Color(248, 249, 252));
        favListBtn.setForeground(TaxiSharePrototype.TEXT_DARK);
        favListBtn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        favListBtn.setBounds(360, 12, 28, 38);
        favListBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        favListBtn.addActionListener(e -> showFavoritesPopup());
        mapCanvas.add(favListBtn);

        updateFavoriteStarVisual();
        add(mapCanvas, BorderLayout.CENTER);

        // 하단 시트
        JPanel bottomSheet = new JPanel();
        bottomSheet.setLayout(new BoxLayout(bottomSheet, BoxLayout.Y_AXIS));
        bottomSheet.setBackground(TaxiSharePrototype.BG_WHITE);
        bottomSheet.setBorder(new EmptyBorder(10, 24, 22, 24));

        JPanel handleBar = new JPanel();
        handleBar.setBackground(new Color(215, 215, 215));
        handleBar.setMaximumSize(new Dimension(40, 4));
        handleBar.setPreferredSize(new Dimension(40, 4));
        handleBar.setAlignmentX(Component.CENTER_ALIGNMENT);
        bottomSheet.add(handleBar);
        bottomSheet.add(Box.createVerticalStrut(12));

        // 동승자 유형: 라벨 바로 옆에 콤보박스 수직 중앙 정렬 배치
        JPanel typeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        typeRow.setOpaque(false);
        typeRow.setMaximumSize(new Dimension(350, 36));
        typeRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel typeLabel = UIComponents.createLabel("동승자 유형", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        partnerTypeCombo = new JComboBox<>(new String[]{"상관없음", "학생", "일반"});
        partnerTypeCombo.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        partnerTypeCombo.setBackground(Color.WHITE);
        partnerTypeCombo.setForeground(TaxiSharePrototype.TEXT_DARK);
        partnerTypeCombo.setPreferredSize(new Dimension(112, 32));
        partnerTypeCombo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        typeRow.add(typeLabel);
        typeRow.add(Box.createHorizontalStrut(12));
        typeRow.add(partnerTypeCombo);
        bottomSheet.add(typeRow);
        bottomSheet.add(Box.createVerticalStrut(12));

        // 탑승 인원: [-  2명  +] 스테퍼 컨트롤 + "나 포함" (수직 정렬 통일)
        JPanel paxRow = new JPanel();
        paxRow.setLayout(new BoxLayout(paxRow, BoxLayout.X_AXIS));
        paxRow.setOpaque(false);
        paxRow.setMaximumSize(new Dimension(350, 34));
        paxRow.setPreferredSize(new Dimension(350, 34));
        paxRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel paxTitle = UIComponents.createLabel("탑승 인원", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        paxTitle.setAlignmentY(Component.CENTER_ALIGNMENT);
        paxRow.add(paxTitle);
        paxRow.add(Box.createHorizontalStrut(12));

        JPanel stepperBox = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(248, 250, 255));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g2.setColor(new Color(218, 224, 236));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.dispose();
            }
        };
        stepperBox.setLayout(new BoxLayout(stepperBox, BoxLayout.X_AXIS));
        stepperBox.setOpaque(false);
        stepperBox.setBorder(new EmptyBorder(3, 6, 3, 6));
        stepperBox.setPreferredSize(new Dimension(116, 32));
        stepperBox.setMaximumSize(new Dimension(116, 32));
        stepperBox.setAlignmentY(Component.CENTER_ALIGNMENT);

        minusPaxBtn = createStepperButton(false);
        minusPaxBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        minusPaxBtn.addActionListener(e -> changePaxBy(-1));

        paxValueLabel = UIComponents.createLabel(paxCount + "명", 13, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        paxValueLabel.setPreferredSize(new Dimension(36, 24));
        paxValueLabel.setMaximumSize(new Dimension(36, 24));
        paxValueLabel.setHorizontalAlignment(SwingConstants.CENTER);
        paxValueLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

        plusPaxBtn = createStepperButton(true);
        plusPaxBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        plusPaxBtn.addActionListener(e -> changePaxBy(1));

        stepperBox.add(minusPaxBtn);
        stepperBox.add(paxValueLabel);
        stepperBox.add(plusPaxBtn);

        paxRow.add(stepperBox);
        paxRow.add(Box.createHorizontalStrut(8));

        JLabel includedMeLbl = UIComponents.createLabel("나 포함", 12, Font.BOLD, TaxiSharePrototype.PRIMARY_BLUE);
        includedMeLbl.setAlignmentY(Component.CENTER_ALIGNMENT);
        paxRow.add(includedMeLbl);

        bottomSheet.add(paxRow);
        bottomSheet.add(Box.createVerticalStrut(14));

        // 예상 요금 영역
        JPanel fareHeader = new JPanel(new BorderLayout());
        fareHeader.setOpaque(false);
        fareHeader.setMaximumSize(new Dimension(350, 24));
        fareHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        fareHeader.add(UIComponents.createLabel("예상 요금", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY), BorderLayout.WEST);

        JLabel badge = new JLabel(" 합승 할인 적용 ");
        badge.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        badge.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        badge.setOpaque(true);
        badge.setBackground(TaxiSharePrototype.DISCOUNT_BG);
        fareHeader.add(badge, BorderLayout.EAST);
        bottomSheet.add(fareHeader);
        bottomSheet.add(Box.createVerticalStrut(2));

        JLabel originalPrice = new JLabel("<html><strike>12,000원</strike></html>");
        originalPrice.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
        originalPrice.setForeground(TaxiSharePrototype.TEXT_GRAY);
        originalPrice.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(originalPrice);

        JPanel finalPriceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        finalPriceRow.setOpaque(false);
        finalPriceRow.setMaximumSize(new Dimension(350, 40));
        finalPriceRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        priceLabel = UIComponents.createLabel("-", 28, Font.BOLD, TaxiSharePrototype.DISCOUNT_RED);
        JLabel wonLabel = UIComponents.createLabel("원", 15, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        finalPriceRow.add(priceLabel);
        finalPriceRow.add(wonLabel);
        bottomSheet.add(finalPriceRow);

        saveInfoLabel = UIComponents.createLabel("나 포함 인원(2~4명) 기준 요금 안내", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        saveInfoLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomSheet.add(saveInfoLabel);
        bottomSheet.add(Box.createVerticalStrut(14));

        // 초기 인원(2명)에 맞춘 요금 및 버튼 상태 반영
        syncStepperButtons();
        updatePaxSelection(paxCount);

        // 호출 버튼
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

            int currentFare = FeeCalculator.calculateStaticFare(paxCount);
            mainFrame.setTripInfo(origin, dest, currentFare);

            mainFrame.showScreen("MATCHING");
            resetCallForm();
        });
        bottomSheet.add(callBtn);

        add(bottomSheet, BorderLayout.SOUTH);
    }

    // 폰트 글리프 깨짐 방지를 위해 -, + 기호를 Graphics2D 선으로 직접 그림
    private JButton createStepperButton(boolean isPlus) {
        JButton btn = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int d = Math.min(getWidth(), getHeight()) - 2;
                int x = (getWidth() - d) / 2;
                int y = (getHeight() - d) / 2;

                if (!isEnabled()) {
                    g2.setColor(new Color(238, 240, 244));
                } else if (getModel().isPressed()) {
                    g2.setColor(TaxiSharePrototype.HERO_CIRCLE_BG);
                } else {
                    g2.setColor(Color.WHITE);
                }
                g2.fillOval(x, y, d, d);

                Color strokeColor = isEnabled() ? TaxiSharePrototype.PRIMARY_BLUE : new Color(185, 190, 200);
                g2.setColor(strokeColor);
                g2.setStroke(new BasicStroke(1.3f));
                g2.drawOval(x, y, d, d);

                int cx = getWidth() / 2;
                int cy = getHeight() / 2;
                int arm = 4;
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(cx - arm, cy, cx + arm, cy);
                if (isPlus) {
                    g2.drawLine(cx, cy - arm, cx, cy + arm);
                }
                g2.dispose();
            }
        };
        Dimension btnSize = new Dimension(24, 24);
        btn.setPreferredSize(btnSize);
        btn.setMinimumSize(btnSize);
        btn.setMaximumSize(btnSize);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private void changePaxBy(int delta) {
        if (isLoading) return;
        int next = paxCount + delta;
        if (next < MIN_PAX || next > MAX_PAX) return;
        paxCount = next;
        paxValueLabel.setText(paxCount + "명");
        syncStepperButtons();
        updatePaxSelection(paxCount);
    }

    private void syncStepperButtons() {
        if (minusPaxBtn != null) {
            minusPaxBtn.setEnabled(paxCount > MIN_PAX);
            minusPaxBtn.repaint();
        }
        if (plusPaxBtn != null) {
            plusPaxBtn.setEnabled(paxCount < MAX_PAX);
            plusPaxBtn.repaint();
        }
    }

    // 입력 필드에 실시간 장소 자동완성 팝업 연결
    private void attachAutocomplete(JTextField field) {
        JPopupMenu popup = new JPopupMenu();
        popup.setFocusable(false);

        field.getDocument().addDocumentListener(new DocumentListener() {
            private void filterPopup() {
                SwingUtilities.invokeLater(() -> {
                    if (!field.isShowing() || !field.hasFocus()) {
                        popup.setVisible(false);
                        return;
                    }
                    String text = field.getText().trim().toLowerCase();
                    popup.removeAll();

                    List<String> matched = new ArrayList<>();
                    for (String candidate : PLACE_CANDIDATES) {
                        if (text.isEmpty() || candidate.toLowerCase().contains(text)) {
                            matched.add(candidate);
                        }
                    }

                    if (matched.isEmpty()) {
                        popup.setVisible(false);
                        return;
                    }

                    for (String item : matched) {
                        JMenuItem menuItem = new JMenuItem(item);
                        menuItem.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
                        menuItem.addActionListener(ev -> {
                            field.setText(item);
                            popup.setVisible(false);
                            recalculateFareIfSelected();
                            updateFavoriteStarVisual();
                            notifyRouteChanged();
                            if (mapCanvas != null) {
                                mapCanvas.repaint();
                            }
                        });
                        popup.add(menuItem);
                    }

                    popup.pack();
                    popup.show(field, 0, field.getHeight());
                });
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                filterPopup();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterPopup();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterPopup();
            }
        });
    }

    // 현재 출발/도착 경로를 즐겨찾기에 저장 (최대 5개)
    private void saveCurrentRouteToFavorites() {
        String origin = getOriginText();
        String dest = getDestinationText();

        if (origin.isEmpty() || dest.isEmpty()) {
            JOptionPane.showMessageDialog(this, "출발지와 도착지를 입력해주세요.", "안내", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (origin.equals(dest)) {
            JOptionPane.showMessageDialog(this, "출발지와 도착지가 같습니다.", "안내", JOptionPane.WARNING_MESSAGE);
            return;
        }

        for (int i = 0; i < favoriteRoutes.size(); i++) {
            String[] r = favoriteRoutes.get(i);
            if (r[0].equals(origin) && r[1].equals(dest)) {
                favoriteRoutes.remove(i);
                updateFavoriteStarVisual();
                JOptionPane.showMessageDialog(this, "즐겨찾기에서 삭제되었습니다.", "즐겨찾기", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
        }

        if (favoriteRoutes.size() >= MAX_FAVORITES) {
            JOptionPane.showMessageDialog(this,
                    "즐겨찾기는 최대 " + MAX_FAVORITES + "개까지 저장할 수 있습니다.\n기존 항목을 삭제한 뒤 추가해주세요.",
                    "한도 초과",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        favoriteRoutes.add(new String[]{origin, dest});
        updateFavoriteStarVisual();
        JOptionPane.showMessageDialog(this,
                "즐겨찾기에 저장되었습니다 (" + favoriteRoutes.size() + "/" + MAX_FAVORITES + ")",
                "저장 완료",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void showFavoritesPopup() {
        JPopupMenu menu = new JPopupMenu();
        if (favoriteRoutes.isEmpty()) {
            JMenuItem emptyItem = new JMenuItem("저장된 즐겨찾기가 없습니다");
            emptyItem.setEnabled(false);
            menu.add(emptyItem);
        } else {
            for (int i = 0; i < favoriteRoutes.size(); i++) {
                String[] route = favoriteRoutes.get(i);
                String label = (i + 1) + ". " + route[0] + " → " + route[1];
                JMenuItem item = new JMenuItem(label);
                item.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
                item.addActionListener(e -> setRoute(route[0], route[1]));
                menu.add(item);
            }
        }
        menu.show(favListBtn, 0, favListBtn.getHeight());
    }

    private void updateFavoriteStarVisual() {
        if (favStarBtn == null) return;
        String origin = getOriginText();
        String dest = getDestinationText();
        boolean saved = false;
        for (String[] r : favoriteRoutes) {
            if (r[0].equals(origin) && r[1].equals(dest)) {
                saved = true;
                break;
            }
        }
        favStarBtn.setBackground(saved ? new Color(255, 250, 230) : Color.WHITE);
    }

    // 외부 입력(지도 핀 선택, 자동완성, API/소켓 데이터 등)으로 출발지/도착지 주입
    public void setRoute(String origin, String dest) {
        if (origin != null && originField != null) {
            originField.setText(origin.trim());
        }
        if (dest != null && destField != null) {
            destField.setText(dest.trim());
        }
        recalculateFareIfSelected();
        updateFavoriteStarVisual();
        notifyRouteChanged();
        if (mapCanvas != null) {
            mapCanvas.repaint();
        }
    }

    public void setOriginText(String origin) {
        if (origin != null && originField != null) {
            originField.setText(origin.trim());
            recalculateFareIfSelected();
            updateFavoriteStarVisual();
            notifyRouteChanged();
            if (mapCanvas != null) {
                mapCanvas.repaint();
            }
        }
    }

    public void setDestinationText(String dest) {
        if (dest != null && destField != null) {
            destField.setText(dest.trim());
            recalculateFareIfSelected();
            updateFavoriteStarVisual();
            notifyRouteChanged();
            if (mapCanvas != null) {
                mapCanvas.repaint();
            }
        }
    }

    private JPanel createColorDot(Color color) {
        JPanel dot = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int size = 10;
                int x = (getWidth() - size) / 2;
                int y = (getHeight() - size) / 2;
                g2.setColor(color);
                g2.fillOval(x, y, size, size);
                g2.dispose();
            }
        };
        dot.setOpaque(false);
        dot.setPreferredSize(new Dimension(14, 14));
        return dot;
    }

    public String getOriginText() {
        return originField != null ? originField.getText().trim() : "";
    }

    public String getDestinationText() {
        return destField != null ? destField.getText().trim() : "";
    }

    public String getSelectedPartnerType() {
        return partnerTypeCombo != null ? (String) partnerTypeCombo.getSelectedItem() : "상관없음";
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
        if (!isLoading && priceLabel != null && saveInfoLabel != null) {
            int perPersonFare = FeeCalculator.calculateStaticFare(paxCount);
            int savedAmount = BASE_FARE - perPersonFare;
            priceLabel.setText(String.format("%,d", perPersonFare));
            saveInfoLabel.setText("나 포함 " + paxCount + "인 기준 · " + String.format("%,d", savedAmount) + "원 절약");
        }
    }

    private void updatePaxSelection(int count) {
        if (isLoading) return;
        isLoading = true;

        priceLabel.setText("...");
        saveInfoLabel.setText("요금 산정 및 거리 계산 중...");

        Timer loadingTimer = new Timer(200, evt -> {
            int perPersonFare = FeeCalculator.calculateStaticFare(count);
            int savedAmount = BASE_FARE - perPersonFare;

            priceLabel.setText(String.format("%,d", perPersonFare));
            saveInfoLabel.setText("나 포함 " + count + "인 기준 · " + String.format("%,d", savedAmount) + "원 절약");
            isLoading = false;
        });
        loadingTimer.setRepeats(false);
        loadingTimer.start();
    }

    public void resetCallForm() {
        paxCount = MIN_PAX;
        if (paxValueLabel != null) {
            paxValueLabel.setText(paxCount + "명");
        }
        syncStepperButtons();
        if (partnerTypeCombo != null) {
            partnerTypeCombo.setSelectedIndex(0);
        }
        if (originField != null) originField.setText(DEFAULT_ORIGIN);
        if (destField != null) destField.setText(DEFAULT_DEST);
        updateFavoriteStarVisual();
        if (mapCanvas != null) mapCanvas.resetOffset();
        recalculateFareIfSelected();
    }

    // 출발(초록)·도착(빨강)·경유(파랑) 마커 + 지도 드래그 지원
    static class SampleMapCanvas extends JPanel {
        private int offsetX = 0;
        private int offsetY = 0;
        private Point lastDragPoint = null;
        private boolean dragged = false;

        private final CallTaxiPanel ownerPanel;
        private final JLabel coordBadge;
        private final JButton modeBtn;
        private boolean selectDestinationMode = true; // true: 도착지 지정, false: 출발지 지정

        private static class Landmark {
            final String name;
            final int mapX;
            final int mapY;

            Landmark(String name, int mapX, int mapY) {
                this.name = name;
                this.mapX = mapX;
                this.mapY = mapY;
            }
        }

        private final Landmark[] landmarks = {
                new Landmark("선문대학교", 85, 318),
                new Landmark(DEFAULT_WAYPOINT, 195, 225),
                new Landmark("천안터미널", 308, 135),
                new Landmark("천안아산역", 240, 275),
                new Landmark("배방역", 130, 145)
        };

        public SampleMapCanvas(CallTaxiPanel ownerPanel) {
            this.ownerPanel = ownerPanel;
            setLayout(null);
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));

            coordBadge = new JLabel("드래그로 지도 이동 · 클릭/버튼으로 지정", SwingConstants.CENTER);
            coordBadge.setFont(new Font("맑은 고딕", Font.BOLD, 10));
            coordBadge.setForeground(TaxiSharePrototype.TEXT_DARK);
            coordBadge.setOpaque(true);
            coordBadge.setBackground(new Color(255, 255, 255, 235));
            coordBadge.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
            coordBadge.setBounds(14, 355, 212, 26);
            add(coordBadge);

            modeBtn = new JButton("도착");
            modeBtn.setFont(new Font("맑은 고딕", Font.BOLD, 11));
            modeBtn.setMargin(new Insets(0, 0, 0, 0));
            modeBtn.setBackground(new Color(240, 242, 248));
            modeBtn.setForeground(TaxiSharePrototype.TEXT_DARK);
            modeBtn.setFocusPainted(false);
            modeBtn.setBounds(230, 355, 76, 26);
            modeBtn.addActionListener(e -> {
                selectDestinationMode = !selectDestinationMode;
                modeBtn.setText(selectDestinationMode ? "도착" : "출발");
            });
            add(modeBtn);

            JButton pickBtn = new JButton("적용");
            pickBtn.setFont(new Font("맑은 고딕", Font.BOLD, 11));
            pickBtn.setMargin(new Insets(0, 0, 0, 0));
            pickBtn.setBackground(TaxiSharePrototype.PRIMARY_BLUE);
            pickBtn.setForeground(Color.WHITE);
            pickBtn.setFocusPainted(false);
            pickBtn.setBounds(310, 355, 72, 26);
            pickBtn.addActionListener(e -> applyCenterLocation());
            add(pickBtn);

            MouseAdapter dragAdapter = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastDragPoint = e.getPoint();
                    dragged = false;
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (lastDragPoint == null) return;
                    int dx = e.getX() - lastDragPoint.x;
                    int dy = e.getY() - lastDragPoint.y;
                    if (Math.abs(dx) > 1 || Math.abs(dy) > 1) {
                        dragged = true;
                    }
                    offsetX += dx;
                    offsetY += dy;
                    lastDragPoint = e.getPoint();
                    updateStatusBadge();
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (!dragged && e.getY() > 56 && e.getY() < 348) {
                        String pickedName = resolveLocationName(e.getX() - offsetX, e.getY() - offsetY);
                        applyPickedName(pickedName);
                    }
                    lastDragPoint = null;
                }
            };

            addMouseListener(dragAdapter);
            addMouseMotionListener(dragAdapter);
        }

        public void resetOffset() {
            offsetX = 0;
            offsetY = 0;
            coordBadge.setText("드래그로 지도 이동 · 클릭/버튼으로 지정");
            repaint();
        }

        private void applyCenterLocation() {
            int centerMapX = (getWidth() / 2) - offsetX;
            int centerMapY = (getHeight() / 2) - offsetY;
            applyPickedName(resolveLocationName(centerMapX, centerMapY));
        }

        private void applyPickedName(String name) {
            if (ownerPanel == null) return;
            if (selectDestinationMode) {
                ownerPanel.setDestinationText(name);
                coordBadge.setText("도착지 설정됨: " + name);
            } else {
                ownerPanel.setOriginText(name);
                coordBadge.setText("출발지 설정됨: " + name);
            }
        }

        private String resolveLocationName(int mapX, int mapY) {
            Landmark nearest = null;
            double minDist = 55.0;
            for (Landmark lm : landmarks) {
                double dist = Math.hypot(mapX - lm.mapX, mapY - lm.mapY);
                if (dist < minDist) {
                    minDist = dist;
                    nearest = lm;
                }
            }
            if (nearest != null) {
                return nearest.name;
            }
            int latIdx = Math.max(1, (mapY + 100) / 40);
            int lonIdx = Math.max(1, (mapX + 100) / 40);
            return "지정위치(" + lonIdx + "-" + latIdx + ")";
        }

        private void updateStatusBadge() {
            int centerMapX = (getWidth() / 2) - offsetX;
            int centerMapY = (getHeight() / 2) - offsetY;
            String preview = resolveLocationName(centerMapX, centerMapY);
            coordBadge.setText("중앙: " + preview + " (" + offsetX + "," + offsetY + ")");
        }

        private void drawPinMarker(Graphics2D g2, int x, int y, Color fillColor, String tag) {
            g2.setColor(Color.WHITE);
            g2.fillOval(x - 12, y - 12, 24, 24);
            g2.setColor(fillColor);
            g2.setStroke(new BasicStroke(3.5f));
            g2.drawOval(x - 10, y - 10, 20, 20);
            g2.fillOval(x - 4, y - 4, 8, 8);

            g2.setFont(new Font("맑은 고딕", Font.BOLD, 10));
            g2.drawString(tag, x + 13, y + 4);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            g2.setColor(new Color(242, 240, 232));
            g2.fillRect(0, 0, getWidth(), getHeight());

            g2.translate(offsetX, offsetY);

            // 녹지 블록
            g2.setColor(new Color(216, 232, 205));
            g2.fillRoundRect(-120, 60, 185, 135, 16, 16);
            g2.fillRoundRect(120, 195, 110, 80, 18, 18);
            g2.fillRoundRect(325, 235, 140, 130, 18, 18);

            // 도로망
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(75, -200, 110, 700);
            g2.drawLine(250, -200, 260, 700);
            g2.drawLine(310, -200, 300, 700);
            g2.drawLine(-300, 95, 700, 75);
            g2.drawLine(-300, 325, 130, 315);
            g2.drawLine(130, 315, 700, 175);

            // 경로선 (출발 → 경유 → 도착)
            GeneralPath routePath = new GeneralPath();
            routePath.moveTo(85, 318);
            routePath.quadTo(140, 270, 195, 225);
            routePath.quadTo(255, 180, 308, 135);

            g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(routePath);

            // 출발(초록) · 경유(파랑) · 도착(빨강) 마커
            String originName = ownerPanel != null ? ownerPanel.getOriginText() : DEFAULT_ORIGIN;
            String destName = ownerPanel != null ? ownerPanel.getDestinationText() : DEFAULT_DEST;

            drawPinMarker(g2, 85, 318, new Color(34, 160, 85), "출발: " + (originName.isEmpty() ? DEFAULT_ORIGIN : originName));
            drawPinMarker(g2, 195, 225, TaxiSharePrototype.PRIMARY_BLUE, "경유: " + DEFAULT_WAYPOINT);
            drawPinMarker(g2, 308, 135, TaxiSharePrototype.DISCOUNT_RED, "도착: " + (destName.isEmpty() ? DEFAULT_DEST : destName));

            g2.dispose();
        }
    }
}