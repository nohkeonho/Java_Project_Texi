package taxi;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

public class SignupPanel extends JPanel {
    private static final String STYLE_PLACEHOLDER = "예: 스쳐 지나가는 바람처럼 고요하게, 가벼운 인사 정도만 나누어요";

    private UIComponents.RoundedTextField idField;
    private UIComponents.RoundedTextField pwField;
    private JLabel pwRuleLabel;
    private JToggleButton maleBtn;
    private JToggleButton femaleBtn;
    private ButtonGroup genderGroup;
    private JTextArea styleArea;
    private JCheckBox locationCheckBox;
    private UIComponents.RoundedButton submitBtn;

    public SignupPanel(TaxiSharePrototype mainFrame) {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(TaxiSharePrototype.BG_WHITE);
        setBorder(new EmptyBorder(25, 25, 25, 25));

        // 상단 뒤로가기
        JLabel backBtn = UIComponents.createLabel("←  로그인으로 돌아가기", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                resetForm();
                mainFrame.showScreen("LOGIN");
            }
        });

        JPanel backWrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        backWrapper.setOpaque(false);
        backWrapper.setMaximumSize(new Dimension(350, 25));
        backWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);
        backWrapper.add(backBtn);
        add(backWrapper);
        add(Box.createVerticalStrut(12));

        // 타이틀
        JPanel titlePanel = new JPanel();
        titlePanel.setLayout(new BoxLayout(titlePanel, BoxLayout.Y_AXIS));
        titlePanel.setOpaque(false);
        titlePanel.setMaximumSize(new Dimension(350, 56));
        titlePanel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel title = UIComponents.createLabel("회원가입", 26, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(title);
        titlePanel.add(Box.createVerticalStrut(4));

        JLabel subtitle = UIComponents.createLabel("안전한 택시 합승을 위해 정보를 입력해주세요", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(subtitle);

        add(titlePanel);
        add(Box.createVerticalStrut(14));

        // 아이디
        idField = new UIComponents.RoundedTextField("아이디를 입력하세요");
        addFormField("아이디", idField, 66);
        add(Box.createVerticalStrut(8));

        // 비밀번호 + 실시간 검사 안내
        pwField = new UIComponents.RoundedTextField("비밀번호를 입력하세요 (9자 이상)");
        JPanel pwWrapper = new JPanel();
        pwWrapper.setLayout(new BoxLayout(pwWrapper, BoxLayout.Y_AXIS));
        pwWrapper.setOpaque(false);
        pwWrapper.setMaximumSize(new Dimension(350, 84));
        pwWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel pwLbl = UIComponents.createLabel("비밀번호", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        pwLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        pwWrapper.add(pwLbl);
        pwWrapper.add(Box.createVerticalStrut(4));

        pwField.setAlignmentX(Component.LEFT_ALIGNMENT);
        pwWrapper.add(pwField);
        pwWrapper.add(Box.createVerticalStrut(3));

        pwRuleLabel = UIComponents.createLabel("비밀번호는 9자 이상이어야 합니다. (현재 0자 · 8자 이하 불가)", 11, Font.BOLD, TaxiSharePrototype.DISCOUNT_RED);
        pwRuleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        pwWrapper.add(pwRuleLabel);

        add(pwWrapper);
        add(Box.createVerticalStrut(8));

        // 성별 선택 (아이콘 + 토글 버튼)
        JPanel genderWrapper = new JPanel();
        genderWrapper.setLayout(new BoxLayout(genderWrapper, BoxLayout.Y_AXIS));
        genderWrapper.setOpaque(false);
        genderWrapper.setMaximumSize(new Dimension(350, 68));
        genderWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel genderLbl = UIComponents.createLabel("성별", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        genderLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        genderWrapper.add(genderLbl);
        genderWrapper.add(Box.createVerticalStrut(5));

        JPanel genderRow = new JPanel(new GridLayout(1, 2, 10, 0));
        genderRow.setOpaque(false);
        genderRow.setMaximumSize(new Dimension(350, 42));
        genderRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        genderGroup = new ButtonGroup();
        maleBtn = createGenderToggle("남성", true);
        femaleBtn = createGenderToggle("여성", false);
        genderGroup.add(maleBtn);
        genderGroup.add(femaleBtn);

        genderRow.add(maleBtn);
        genderRow.add(femaleBtn);
        genderWrapper.add(genderRow);

        add(genderWrapper);
        add(Box.createVerticalStrut(8));

        // 동승 스타일
        JPanel styleWrapper = new JPanel();
        styleWrapper.setLayout(new BoxLayout(styleWrapper, BoxLayout.Y_AXIS));
        styleWrapper.setOpaque(false);
        styleWrapper.setMaximumSize(new Dimension(350, 96));
        styleWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel styleLbl = UIComponents.createLabel("나의 동승 스타일", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        styleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleWrapper.add(styleLbl);
        styleWrapper.add(Box.createVerticalStrut(5));

        styleArea = new JTextArea(3, 20);
        styleArea.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        styleArea.setForeground(TaxiSharePrototype.TEXT_GRAY);
        styleArea.setText(STYLE_PLACEHOLDER);
        styleArea.setLineWrap(true);
        styleArea.setWrapStyleWord(true);
        styleArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(7, 11, 7, 11)
        ));
        styleArea.setMaximumSize(new Dimension(350, 66));
        styleArea.setPreferredSize(new Dimension(350, 66));
        styleArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                if (styleArea.getText().equals(STYLE_PLACEHOLDER)) {
                    styleArea.setText("");
                    styleArea.setForeground(TaxiSharePrototype.TEXT_DARK);
                }
            }

            @Override
            public void focusLost(FocusEvent e) {
                if (styleArea.getText().trim().isEmpty()) {
                    styleArea.setText(STYLE_PLACEHOLDER);
                    styleArea.setForeground(TaxiSharePrototype.TEXT_GRAY);
                }
            }
        });
        styleWrapper.add(styleArea);

        add(styleWrapper);
        add(Box.createVerticalStrut(10));

        // 위치정보 동의
        locationCheckBox = new JCheckBox(" 위치정보 수집 및 활용에 동의합니다");
        locationCheckBox.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        locationCheckBox.setForeground(TaxiSharePrototype.TEXT_DARK);
        locationCheckBox.setOpaque(true);
        locationCheckBox.setBackground(new Color(248, 249, 252));
        locationCheckBox.setFocusPainted(false);
        locationCheckBox.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        locationCheckBox.setMaximumSize(new Dimension(350, 38));
        locationCheckBox.setPreferredSize(new Dimension(350, 38));
        locationCheckBox.setAlignmentX(Component.CENTER_ALIGNMENT);
        add(locationCheckBox);

        add(Box.createVerticalGlue());

        // 가입 버튼 (초기 비활성화)
        submitBtn = new UIComponents.RoundedButton("가입하기", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        submitBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        submitBtn.setEnabled(false);

        pwField.getDocument().addDocumentListener(new DocumentListener() {
            private void checkPassword() {
                String raw = pwField.getText();
                String pw = "비밀번호를 입력하세요 (9자 이상)".equals(raw) ? "" : raw;
                int len = (pw == null) ? 0 : pw.length();
                if (len > 8) {
                    pwRuleLabel.setText("사용 가능한 비밀번호입니다. (" + len + "자)");
                    pwRuleLabel.setForeground(new Color(34, 160, 85));
                    submitBtn.setEnabled(true);
                } else {
                    pwRuleLabel.setText("비밀번호는 9자 이상이어야 합니다. (현재 " + len + "자 · 8자 이하 불가)");
                    pwRuleLabel.setForeground(TaxiSharePrototype.DISCOUNT_RED);
                    submitBtn.setEnabled(false);
                }
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                checkPassword();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                checkPassword();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                checkPassword();
            }
        });

        submitBtn.addActionListener(e -> {
            String newId = idField.getText().trim();
            String newPw = pwField.getText().trim();
            String rawStyle = styleArea.getText().trim();
            String finalStyle = rawStyle.equals(STYLE_PLACEHOLDER) ? "" : rawStyle;

            if (newId.isEmpty() || "아이디를 입력하세요".equals(newId)) {
                JOptionPane.showMessageDialog(this, "아이디를 입력해주세요.", "필수 입력 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (newPw.length() <= 8 || "비밀번호를 입력하세요 (9자 이상)".equals(newPw)) {
                JOptionPane.showMessageDialog(this, "비밀번호는 9자 이상 입력해주세요.", "비밀번호 규칙 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!maleBtn.isSelected() && !femaleBtn.isSelected()) {
                JOptionPane.showMessageDialog(this, "성별을 선택해주세요.", "필수 선택 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!locationCheckBox.isSelected()) {
                JOptionPane.showMessageDialog(this, "위치정보 수집 및 활용에 동의해야 합니다.", "필수 동의 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }

            String selectedGender = maleBtn.isSelected() ? "남성" : "여성";
            mainFrame.registerAccount(newId, newPw, selectedGender, finalStyle, locationCheckBox.isSelected());

            JOptionPane.showMessageDialog(
                    this,
                    "회원가입이 완료되었습니다!\n가입하신 아이디와 비밀번호로 로그인해주세요.",
                    "가입 완료",
                    JOptionPane.INFORMATION_MESSAGE
            );
            resetForm();
            mainFrame.showScreen("LOGIN");
        });
        add(submitBtn);
    }

    private void addFormField(String labelText, JComponent field, int maxHeight) {
        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setOpaque(false);
        wrapper.setMaximumSize(new Dimension(350, maxHeight));
        wrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lbl = UIComponents.createLabel(labelText, 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.add(lbl);
        wrapper.add(Box.createVerticalStrut(4));

        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.add(field);

        add(wrapper);
    }

    private JToggleButton createGenderToggle(String text, boolean isMale) {
        Icon genderIcon = new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                boolean selected = (c instanceof AbstractButton) && ((AbstractButton) c).isSelected();
                Color iconColor = selected
                        ? (isMale ? TaxiSharePrototype.PRIMARY_BLUE : new Color(225, 70, 120))
                        : TaxiSharePrototype.TEXT_GRAY;

                g2.setColor(iconColor);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

                if (isMale) {
                    // ♂ 아이콘
                    g2.drawOval(x + 2, y + 6, 9, 9);
                    g2.drawLine(x + 10, y + 7, x + 15, y + 2);
                    g2.drawLine(x + 11, y + 2, x + 15, y + 2);
                    g2.drawLine(x + 15, y + 2, x + 15, y + 6);
                } else {
                    // ♀ 아이콘
                    g2.drawOval(x + 4, y + 1, 9, 9);
                    g2.drawLine(x + 8, y + 10, x + 8, y + 16);
                    g2.drawLine(x + 5, y + 13, x + 11, y + 13);
                }

                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 18;
            }

            @Override
            public int getIconHeight() {
                return 18;
            }
        };

        JToggleButton btn = new JToggleButton(text, genderIcon);
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        btn.setIconTextGap(6);
        btn.setFocusPainted(false);
        btn.setBackground(TaxiSharePrototype.BG_WHITE);
        btn.setForeground(TaxiSharePrototype.TEXT_DARK);
        btn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> refreshGenderStyles());
        return btn;
    }

    private void refreshGenderStyles() {
        if (maleBtn == null || femaleBtn == null) return;

        maleBtn.setBackground(maleBtn.isSelected() ? TaxiSharePrototype.HERO_CIRCLE_BG : TaxiSharePrototype.BG_WHITE);
        maleBtn.setForeground(maleBtn.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
        maleBtn.setBorder(BorderFactory.createLineBorder(
                maleBtn.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.BORDER_GRAY, 1, true));

        femaleBtn.setBackground(femaleBtn.isSelected() ? new Color(255, 240, 245) : TaxiSharePrototype.BG_WHITE);
        femaleBtn.setForeground(femaleBtn.isSelected() ? new Color(225, 70, 120) : TaxiSharePrototype.TEXT_DARK);
        femaleBtn.setBorder(BorderFactory.createLineBorder(
                femaleBtn.isSelected() ? new Color(225, 70, 120) : TaxiSharePrototype.BORDER_GRAY, 1, true));
    }

    public void resetForm() {
        if (idField != null) idField.setText("");
        if (pwField != null) pwField.setText("");
        if (genderGroup != null) genderGroup.clearSelection();
        refreshGenderStyles();
        if (styleArea != null) {
            styleArea.setText(STYLE_PLACEHOLDER);
            styleArea.setForeground(TaxiSharePrototype.TEXT_GRAY);
        }
        if (locationCheckBox != null) locationCheckBox.setSelected(false);
        if (pwRuleLabel != null) {
            pwRuleLabel.setText("비밀번호는 9자 이상이어야 합니다. (현재 0자 · 8자 이하 불가)");
            pwRuleLabel.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        }
        if (submitBtn != null) submitBtn.setEnabled(false);
    }
}