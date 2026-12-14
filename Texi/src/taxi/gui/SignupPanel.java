package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import taxi.app.AppService;
import taxi.model.Member;

/**
 * 회원가입 화면.
 * [통합 3단계] 임시 저장(registerAccount) 대신 AppService.signUp() 으로 DB 에 가입한다.
 *   서버 B 가 요구하는 항목에 맞춰 추가한 것:
 *   - 닉네임 (매칭 상대에게 보이는 이름, 중복 불가)
 *   - 비밀번호 확인
 *   - 개인정보 수집·이용 동의 (위치정보 동의와 함께 필수, 계획서의 동의 절차)
 *   아이디는 이메일 형식이어야 한다. (서버 B 규칙)
 */
public class SignupPanel extends JPanel {
    private UIComponents.RoundedTextField idField;
    private UIComponents.RoundedTextField nicknameField;
    private UIComponents.RoundedPasswordField pwField;
    private UIComponents.RoundedPasswordField pwConfirmField;
    private JLabel pwRuleLabel;   // 비밀번호 규칙을 입력하는 동안 바로 알려 주는 안내 (GUI 담당 12/09 디자인)
    private JToggleButton maleCheck;
    private JToggleButton femaleCheck;
    private ButtonGroup genderGroup;
    // [학생/일반] 신분 선택. 호출 화면의 "탑승 선호(동승자 유형)" 조건과 비교되어 매칭을 거른다
    private JToggleButton studentCheck;
    private JToggleButton generalCheck;
    private ButtonGroup identityGroup;
    private JTextArea styleArea;
    private JCheckBox privacyCheckBox;
    private JCheckBox locationCheckBox;

    private final AppService app = AppService.getInstance();

    private final String STYLE_PLACEHOLDER = "예) 스쳐 지나가는 바람처럼 고요하게, 때로는 작은 별빛 같은 따뜻한 인사를 나누며";

    public SignupPanel(TaxiSharePrototype mainFrame) {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(TaxiSharePrototype.BG_WHITE);
        setBorder(new EmptyBorder(25, 25, 25, 25));

        // 뒤로가기 헤더
        JLabel backBtn = UIComponents.createLabel("←  로그인으로 돌아가기", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                clearForm();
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

        // 타이틀 및 서브타이틀
        JPanel titlePanel = new JPanel();
        titlePanel.setLayout(new BoxLayout(titlePanel, BoxLayout.Y_AXIS));
        titlePanel.setOpaque(false);
        titlePanel.setMaximumSize(new Dimension(350, 60));
        titlePanel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel title = UIComponents.createLabel("회원가입", 26, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(title);
        titlePanel.add(Box.createVerticalStrut(4));

        JLabel subtitle = UIComponents.createLabel("안전한 택시 합승을 위해 정보를 입력해주세요", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(subtitle);

        add(titlePanel);
        add(Box.createVerticalStrut(18));

        // 아이디 (이메일)
        idField = new UIComponents.RoundedTextField("예) taxi@sunmoon.ac.kr");
        addFormField("아이디 (이메일)", idField);
        add(Box.createVerticalStrut(10));

        // 닉네임
        nicknameField = new UIComponents.RoundedTextField("한글·영문·숫자 2~10자");
        addFormField("닉네임 (동승자에게 보이는 이름)", nicknameField);
        add(Box.createVerticalStrut(10));

        // 비밀번호
        pwField = new UIComponents.RoundedPasswordField("영문+숫자 8~16자");
        addFormField("비밀번호", pwField);

        // [GUI 담당 디자인 반영] 비밀번호 실시간 검사 안내
        //   GUI 담당 화면은 "9자 이상" 으로 되어 있었지만, 실제 규칙은 서버 B 의 "영문+숫자 8~16자" 이므로
        //   규칙을 화면에 따로 적지 않고 AuthService.validatePassword() 를 그대로 불러서 같은 문구를 보여 준다.
        //   (규칙이 바뀌어도 화면과 서버가 어긋나지 않는다. 이 검사는 DB 를 쓰지 않아서 서버 모드에서도 괜찮다)
        pwRuleLabel = UIComponents.createLabel(" ", 11, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        JPanel pwRuleWrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        pwRuleWrapper.setOpaque(false);
        pwRuleWrapper.setMaximumSize(new Dimension(350, 18));
        pwRuleWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);
        pwRuleWrapper.add(pwRuleLabel);
        add(pwRuleWrapper);
        pwField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updatePasswordRule(); }
            @Override public void removeUpdate(DocumentEvent e) { updatePasswordRule(); }
            @Override public void changedUpdate(DocumentEvent e) { updatePasswordRule(); }
        });
        add(Box.createVerticalStrut(6));

        // 비밀번호 확인
        pwConfirmField = new UIComponents.RoundedPasswordField("비밀번호를 한 번 더 입력하세요");
        addFormField("비밀번호 확인", pwConfirmField);
        add(Box.createVerticalStrut(10));

        // 성별 선택
        JPanel genderWrapper = new JPanel();
        genderWrapper.setLayout(new BoxLayout(genderWrapper, BoxLayout.Y_AXIS));
        genderWrapper.setOpaque(false);
        genderWrapper.setMaximumSize(new Dimension(350, 70));
        genderWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel genderLbl = UIComponents.createLabel("성별", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        genderLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        genderWrapper.add(genderLbl);
        genderWrapper.add(Box.createVerticalStrut(6));

        JPanel genderGrid = new JPanel(new GridLayout(1, 2, 10, 0));
        genderGrid.setOpaque(false);
        genderGrid.setMaximumSize(new Dimension(350, 44));
        genderGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        genderGroup = new ButtonGroup();
        maleCheck = createGenderToggleButton("남성", true);
        femaleCheck = createGenderToggleButton("여성", false);

        genderGroup.add(maleCheck);
        genderGroup.add(femaleCheck);

        genderGrid.add(maleCheck);
        genderGrid.add(femaleCheck);
        genderWrapper.add(genderGrid);

        add(genderWrapper);
        add(Box.createVerticalStrut(10));

        // [학생/일반] 신분 선택 (성별과 같은 모양의 토글 버튼 두 개)
        //   학생 확인 절차는 없다(자기 신고). 이메일 인증을 계획에서 뺐기 때문에 본인이 고른 값을 그대로 쓴다.
        JPanel identityWrapper = new JPanel();
        identityWrapper.setLayout(new BoxLayout(identityWrapper, BoxLayout.Y_AXIS));
        identityWrapper.setOpaque(false);
        identityWrapper.setMaximumSize(new Dimension(350, 70));
        identityWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel identityLbl = UIComponents.createLabel("신분 (학생 / 일반)", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        identityLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        identityWrapper.add(identityLbl);
        identityWrapper.add(Box.createVerticalStrut(6));

        JPanel identityGrid = new JPanel(new GridLayout(1, 2, 10, 0));
        identityGrid.setOpaque(false);
        identityGrid.setMaximumSize(new Dimension(350, 44));
        identityGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        identityGroup = new ButtonGroup();
        studentCheck = createChoiceToggleButton(Member.Identity.STUDENT.getLabel());
        generalCheck = createChoiceToggleButton(Member.Identity.GENERAL.getLabel());
        identityGroup.add(studentCheck);
        identityGroup.add(generalCheck);
        // 둘 중 하나를 누르면 두 버튼의 색을 모두 다시 칠한다 (선택된 쪽만 파란색)
        studentCheck.addActionListener(e -> paintIdentityButtons());
        generalCheck.addActionListener(e -> paintIdentityButtons());

        identityGrid.add(studentCheck);
        identityGrid.add(generalCheck);
        identityWrapper.add(identityGrid);

        add(identityWrapper);
        add(Box.createVerticalStrut(10));

        // 나의 동승 스타일
        JPanel styleWrapper = new JPanel();
        styleWrapper.setLayout(new BoxLayout(styleWrapper, BoxLayout.Y_AXIS));
        styleWrapper.setOpaque(false);
        styleWrapper.setMaximumSize(new Dimension(350, 115));
        styleWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel styleLbl = UIComponents.createLabel("나의 동승 스타일", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        styleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleWrapper.add(styleLbl);
        styleWrapper.add(Box.createVerticalStrut(6));

        styleArea = new JTextArea(STYLE_PLACEHOLDER);
        styleArea.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        styleArea.setForeground(TaxiSharePrototype.TEXT_GRAY);
        styleArea.setLineWrap(true);
        styleArea.setWrapStyleWord(true);
        styleArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        styleArea.setMaximumSize(new Dimension(350, 70));
        styleArea.setPreferredSize(new Dimension(350, 70));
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
        add(Box.createVerticalStrut(4));

        JPanel hintWrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        hintWrapper.setOpaque(false);
        hintWrapper.setMaximumSize(new Dimension(350, 20));
        hintWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel hintLabel = UIComponents.createLabel("매칭된 동승자에게 보여요 · 최대 60자", 11, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        hintWrapper.add(hintLabel);
        add(hintWrapper);
        add(Box.createVerticalStrut(12));

        // 필수 동의 체크박스 2개 (둘 다 체크해야 가입 가능)
        privacyCheckBox = createConsentCheckBox(" [필수] 개인정보 수집·이용에 동의합니다");
        add(privacyCheckBox);
        add(Box.createVerticalStrut(6));
        locationCheckBox = createConsentCheckBox(" [필수] 위치정보 수집·이용에 동의합니다");
        add(locationCheckBox);
        add(Box.createVerticalStrut(14));

        add(Box.createVerticalGlue());

        // 가입하기 버튼
        UIComponents.RoundedButton submitBtn = new UIComponents.RoundedButton("가입하기", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        submitBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        submitBtn.addActionListener(e -> {
            String newId = idField.getText().trim();
            String nickname = nicknameField.getText().trim();
            String newPw = pwField.getPasswordText();
            String newPwConfirm = pwConfirmField.getPasswordText();

            // 빈칸은 화면에서 바로 알려 준다. (형식·중복 같은 자세한 검사는 서버 B 가 한다)
            if (newId.isEmpty()) {
                JOptionPane.showMessageDialog(this, "아이디(이메일)를 입력해주세요.", "필수 입력 안내", JOptionPane.WARNING_MESSAGE);
                idField.requestFocus();
                return;
            }
            if (nickname.isEmpty()) {
                JOptionPane.showMessageDialog(this, "닉네임을 입력해주세요.", "필수 입력 안내", JOptionPane.WARNING_MESSAGE);
                nicknameField.requestFocus();
                return;
            }
            if (newPw.isEmpty()) {
                JOptionPane.showMessageDialog(this, "비밀번호를 입력해주세요.", "필수 입력 안내", JOptionPane.WARNING_MESSAGE);
                pwField.requestFocus();
                return;
            }
            if (!maleCheck.isSelected() && !femaleCheck.isSelected()) {
                JOptionPane.showMessageDialog(this, "성별을 선택해주세요.", "필수 선택 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!studentCheck.isSelected() && !generalCheck.isSelected()) {
                JOptionPane.showMessageDialog(this, "신분(학생/일반)을 선택해주세요.", "필수 선택 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!privacyCheckBox.isSelected() || !locationCheckBox.isSelected()) {
                JOptionPane.showMessageDialog(this, "개인정보와 위치정보 수집·이용에 모두 동의해야 가입이 가능합니다.", "필수 동의 안내", JOptionPane.WARNING_MESSAGE);
                return;
            }

            // 서버 B 는 성별을 "M" / "F" 로 저장한다
            String gender = maleCheck.isSelected() ? "M" : "F";
            Member.Identity identity = studentCheck.isSelected() ? Member.Identity.STUDENT : Member.Identity.GENERAL;
            boolean agreedPrivacy = privacyCheckBox.isSelected();
            boolean agreedLocation = locationCheckBox.isSelected();
            // 안내 문구(placeholder)가 그대로 있으면 입력하지 않은 것으로 본다
            String rideStyle = styleArea.getText().equals(STYLE_PLACEHOLDER) ? "" : styleArea.getText();

            BackgroundTask.run(this, submitBtn,
                    () -> app.signUp(newId, newPw, newPwConfirm, nickname, gender, rideStyle, identity, agreedPrivacy, agreedLocation),
                    memberId -> {
                        JOptionPane.showMessageDialog(
                                this,
                                "회원가입이 완료되었습니다.\n가입하신 아이디(이메일)와 비밀번호로 로그인해주세요.",
                                "가입 완료",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                        clearForm();
                        mainFrame.showScreen("LOGIN");
                    });
        });
        add(submitBtn);
    }

    private void addFormField(String labelText, JComponent field) {
        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setOpaque(false);
        wrapper.setMaximumSize(new Dimension(350, 70));
        wrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lbl = UIComponents.createLabel(labelText, 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.add(lbl);
        wrapper.add(Box.createVerticalStrut(6));

        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.add(field);

        add(wrapper);
    }

    /**
     * 비밀번호 칸이 바뀔 때마다 규칙을 검사해서 안내 문구를 바꾼다.
     *  - 비어 있으면 안내 문구를 지운다 (아직 아무것도 입력하지 않았는데 빨간 글씨가 보이면 불편하므로)
     *  - 규칙에 맞으면 초록색 "사용 가능", 아니면 빨간색으로 무엇이 문제인지
     */
    private void updatePasswordRule() {
        String pw = pwField.getPasswordText();
        if (pw.isEmpty()) {
            pwRuleLabel.setText(" ");
            return;
        }
        try {
            Login_API.auth.AuthService.validatePassword(pw);
            pwRuleLabel.setText("사용 가능한 비밀번호입니다. (" + pw.length() + "자)");
            pwRuleLabel.setForeground(new Color(34, 160, 85));
        } catch (Login_API.auth.AuthException e) {
            pwRuleLabel.setText(e.getMessage());
            pwRuleLabel.setForeground(TaxiSharePrototype.DISCOUNT_RED);
        }
    }

    private void clearForm() {
        if (idField != null) idField.setText("");
        if (nicknameField != null) nicknameField.setText("");
        if (pwField != null) pwField.setText("");
        if (pwConfirmField != null) pwConfirmField.setText("");
        if (pwRuleLabel != null) pwRuleLabel.setText(" ");
        if (genderGroup != null) genderGroup.clearSelection();
        if (maleCheck != null) {
            maleCheck.setBackground(TaxiSharePrototype.BG_WHITE);
            maleCheck.setForeground(TaxiSharePrototype.TEXT_DARK);
            maleCheck.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        }
        if (femaleCheck != null) {
            femaleCheck.setBackground(TaxiSharePrototype.BG_WHITE);
            femaleCheck.setForeground(TaxiSharePrototype.TEXT_DARK);
            femaleCheck.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        }
        if (identityGroup != null) {
            identityGroup.clearSelection();
            paintIdentityButtons();
        }
        if (styleArea != null) {
            styleArea.setText(STYLE_PLACEHOLDER);
            styleArea.setForeground(TaxiSharePrototype.TEXT_GRAY);
        }
        if (privacyCheckBox != null) privacyCheckBox.setSelected(false);
        if (locationCheckBox != null) locationCheckBox.setSelected(false);
    }

    /** 동의 체크박스 모양 (원래 위치정보 체크박스와 같은 디자인) */
    private JCheckBox createConsentCheckBox(String text) {
        JCheckBox box = new JCheckBox(text);
        box.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        box.setForeground(TaxiSharePrototype.TEXT_DARK);
        box.setOpaque(true);
        box.setBackground(new Color(248, 249, 252));
        box.setFocusPainted(false);
        box.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        box.setBorderPainted(true);
        box.setMaximumSize(new Dimension(350, 40));
        box.setPreferredSize(new Dimension(350, 40));
        box.setAlignmentX(Component.CENTER_ALIGNMENT);
        return box;
    }

    /** 아이콘 없는 선택 버튼 (신분 학생/일반). 모양은 성별 버튼과 같게 맞춘다. */
    private JToggleButton createChoiceToggleButton(String text) {
        JToggleButton btn = new JToggleButton(text);
        btn.setFont(new Font("맑은 고딕", Font.PLAIN, 14));
        btn.setForeground(TaxiSharePrototype.TEXT_DARK);
        btn.setBackground(TaxiSharePrototype.BG_WHITE);
        btn.setHorizontalAlignment(SwingConstants.CENTER);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        btn.setBorderPainted(true);
        return btn;
    }

    /** 신분 버튼 두 개의 색을 선택 상태에 맞게 칠한다. (성별 버튼과 같은 색 규칙) */
    private void paintIdentityButtons() {
        for (JToggleButton b : new JToggleButton[] { studentCheck, generalCheck }) {
            if (b == null) {
                continue;
            }
            boolean on = b.isSelected();
            b.setBackground(on ? TaxiSharePrototype.HERO_CIRCLE_BG : TaxiSharePrototype.BG_WHITE);
            b.setForeground(on ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
            b.setBorder(BorderFactory.createLineBorder(on ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.BORDER_GRAY, 1, true));
        }
    }

    private JToggleButton createGenderToggleButton(String text, boolean isMale) {
        Icon genderIcon = new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(c instanceof JToggleButton && ((JToggleButton) c).isSelected()
                        ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

                if (isMale) {
                    g2.drawOval(x, y + 4, 10, 10);
                    g2.drawLine(x + 8, y + 6, x + 15, y + 1);
                    g2.drawLine(x + 11, y + 1, x + 15, y + 1);
                    g2.drawLine(x + 15, y + 1, x + 15, y + 5);
                } else {
                    g2.drawOval(x + 3, y, 10, 10);
                    g2.drawLine(x + 8, y + 10, x + 8, y + 16);
                    g2.drawLine(x + 5, y + 13, x + 11, y + 13);
                }
                g2.dispose();
            }

            @Override
            public int getIconWidth() { return 18; }

            @Override
            public int getIconHeight() { return 18; }
        };

        JToggleButton btn = new JToggleButton(text, genderIcon);
        btn.setHorizontalTextPosition(SwingConstants.RIGHT);
        btn.setIconTextGap(8);
        btn.setFont(new Font("맑은 고딕", Font.PLAIN, 14));
        btn.setForeground(TaxiSharePrototype.TEXT_DARK);
        btn.setBackground(TaxiSharePrototype.BG_WHITE);
        btn.setHorizontalAlignment(SwingConstants.CENTER);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true));
        btn.setBorderPainted(true);

        btn.addActionListener(e -> {
            maleCheck.setBackground(maleCheck.isSelected() ? TaxiSharePrototype.HERO_CIRCLE_BG : TaxiSharePrototype.BG_WHITE);
            maleCheck.setForeground(maleCheck.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
            maleCheck.setBorder(BorderFactory.createLineBorder(maleCheck.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.BORDER_GRAY, 1, true));

            femaleCheck.setBackground(femaleCheck.isSelected() ? TaxiSharePrototype.HERO_CIRCLE_BG : TaxiSharePrototype.BG_WHITE);
            femaleCheck.setForeground(femaleCheck.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.TEXT_DARK);
            femaleCheck.setBorder(BorderFactory.createLineBorder(femaleCheck.isSelected() ? TaxiSharePrototype.PRIMARY_BLUE : TaxiSharePrototype.BORDER_GRAY, 1, true));
        });

        return btn;
    }
}