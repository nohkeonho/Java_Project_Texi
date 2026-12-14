package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import Login_API.auth.AuthService;
import taxi.app.AppService;
import taxi.model.Member;
import taxi.model.RatingSummary;

/**
 * 내 프로필 화면 (통합 6단계에서 DB 연동)
 *
 * 화면이 보일 때마다(onShow) DB 에서 내 정보와 평점을 읽어 온다.
 *
 *  - 아이디(이메일) : 보기만 가능 (로그인 ID 라서 바꾸지 않는다)
 *  - 성별           : 보기만 가능 (바꿀 수 있으면 "동성만 합승" 규칙을 피해 갈 수 있다)
 *  - 신분(학생/일반) : 보기만 가능 (회원가입 때 고른 값. 매칭 조건에 쓰이므로 화면에서 바꾸지 않는다)
 *  - 닉네임, 동승 스타일 : 수정 가능 → member 테이블에 저장
 *  - 비밀번호 변경  : 세 칸을 모두 채웠을 때만 바꾼다 (현재 비밀번호 확인 필요)
 *  - 내 평점        : 평균 평점, 받은 개수, 매칭 점수에 반영되는 점수
 *
 * 예전에는 화면 쪽(TaxiSharePrototype)에 비밀번호 "원문" 을 저장해 두고 보여 줬는데,
 * 보안상 위험해서 지웠다. 비밀번호는 DB 에 해시값으로만 있다.
 */
public class ProfilePanel extends JPanel implements ScreenListener {
    private final TaxiSharePrototype mainFrameRef;
    private final AppService app = AppService.getInstance();

    private JLabel ratingValueLabel;
    private JLabel ratingDescLabel;
    private JLabel emailValue;
    private JLabel genderValue;
    private JLabel identityValue;
    private UIComponents.RoundedTextField nicknameField;
    private JTextArea styleArea;
    private JLabel styleCounter;
    private UIComponents.RoundedPasswordField currentPwField;
    private UIComponents.RoundedPasswordField newPwField;
    private UIComponents.RoundedPasswordField newPwConfirmField;
    private UIComponents.RoundedButton saveBtn;

    public ProfilePanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(TaxiSharePrototype.BG_WHITE);
        setBorder(new EmptyBorder(25, 25, 25, 25));

        // 상단 뒤로가기 (홈으로) - 저장하지 않은 내용은 버린다
        JLabel backBtn = UIComponents.createLabel("←  홈으로", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                mainFrameRef.showScreen("HOME");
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
        JLabel title = UIComponents.createLabel("내 프로필", 26, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(title);
        titlePanel.add(Box.createVerticalStrut(4));
        JLabel subtitle = UIComponents.createLabel("계정 정보와 동승 프로필을 확인하고 수정하세요", 13, Font.PLAIN,
                TaxiSharePrototype.TEXT_GRAY);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        titlePanel.add(subtitle);
        add(titlePanel);
        add(Box.createVerticalStrut(16));

        add(createRatingCard());
        add(Box.createVerticalStrut(16));

        // 바꿀 수 없는 정보
        emailValue = createReadOnlyValue();
        addFormField("아이디(이메일)", emailValue);
        add(Box.createVerticalStrut(10));

        genderValue = createReadOnlyValue();
        addFormField("성별 (동성 합승 규칙 때문에 변경할 수 없어요)", genderValue);
        add(Box.createVerticalStrut(10));

        identityValue = createReadOnlyValue();
        addFormField("신분 (학생/일반, 가입할 때 고른 값)", identityValue);
        add(Box.createVerticalStrut(10));

        // 바꿀 수 있는 정보
        nicknameField = new UIComponents.RoundedTextField("한글·영문·숫자 2~10자");
        addFormField("닉네임 (동승자에게 보이는 이름)", nicknameField);
        add(Box.createVerticalStrut(10));

        add(createStyleField());
        add(Box.createVerticalStrut(18));

        // 비밀번호 변경 (선택)
        JLabel pwTitle = UIComponents.createLabel("비밀번호 변경 (바꿀 때만 입력)", 14, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        JPanel pwTitleWrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pwTitleWrapper.setOpaque(false);
        pwTitleWrapper.setMaximumSize(new Dimension(350, 22));
        pwTitleWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);
        pwTitleWrapper.add(pwTitle);
        add(pwTitleWrapper);
        add(Box.createVerticalStrut(8));

        currentPwField = new UIComponents.RoundedPasswordField("현재 비밀번호");
        addFormField("현재 비밀번호", currentPwField);
        add(Box.createVerticalStrut(8));
        newPwField = new UIComponents.RoundedPasswordField("영문+숫자 8~16자");
        addFormField("새 비밀번호", newPwField);
        add(Box.createVerticalStrut(8));
        newPwConfirmField = new UIComponents.RoundedPasswordField("새 비밀번호 한 번 더");
        addFormField("새 비밀번호 확인", newPwConfirmField);
        add(Box.createVerticalStrut(22));

        saveBtn = new UIComponents.RoundedButton("변경사항 저장", TaxiSharePrototype.PRIMARY_BLUE, Color.WHITE);
        saveBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        saveBtn.addActionListener(e -> save());
        add(saveBtn);
        add(Box.createVerticalStrut(16));

        // 로그아웃 (통합 8단계) - 실수로 누르는 것을 막으려고 눈에 덜 띄는 글자 링크 + 확인창
        JLabel logoutLink = UIComponents.createLabel("<html><u>로그아웃</u></html>", 13, Font.PLAIN,
                TaxiSharePrototype.TEXT_GRAY);
        logoutLink.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        logoutLink.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int answer = JOptionPane.showConfirmDialog(ProfilePanel.this,
                        "로그아웃할까요?", "로그아웃", JOptionPane.YES_NO_OPTION);
                if (answer == JOptionPane.YES_OPTION) {
                    clearPasswordFields();
                    mainFrameRef.logout();
                }
            }
        });
        // BoxLayout 에서 라벨 하나만 가운데 두면 다른 칸들과 정렬 기준이 섞여 왼쪽으로 붙기 때문에,
        // 가운데 정렬(FlowLayout.CENTER) 패널로 한 번 감싼다
        JPanel logoutRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        logoutRow.setOpaque(false);
        logoutRow.setMaximumSize(new Dimension(350, 24));
        logoutRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        logoutRow.add(logoutLink);
        add(logoutRow);
    }

    // =================================================================
    // 화면 표시 / 저장
    // =================================================================

    /** 화면이 보일 때마다 DB 에서 내 정보와 평점을 새로 읽는다. */
    @Override
    public void onShow() {
        clearPasswordFields();
        ratingValueLabel.setText("불러오는 중...");
        ratingDescLabel.setText(" ");

        // 두 가지를 한 번에 읽어 오기 위해 작은 묶음(ProfileData)으로 돌려받는다
        BackgroundTask.run(this, saveBtn,
                () -> new ProfileData(app.getMyProfile(), app.getMyRating()),
                this::showProfile);
    }

    /** 뒤에서 읽어 온 회원 정보 + 평점 묶음 */
    private static class ProfileData {
        final Member member;
        final RatingSummary rating;

        ProfileData(Member member, RatingSummary rating) {
            this.member = member;
            this.rating = rating;
        }
    }

    private void showProfile(ProfileData data) {
        Member m = data.member;
        emailValue.setText(m.getEmail());
        // GUI 담당 디자인처럼 ♂ / ♀ 기호를 앞에 붙인다 (읽기 전용이라 토글 버튼 대신 글자로)
        genderValue.setText("F".equals(m.getGender()) ? "♀  여성" : "♂  남성");
        identityValue.setText(m.getIdentity() == null ? Member.Identity.GENERAL.getLabel() : m.getIdentity().getLabel());
        nicknameField.setText(m.getNickname());
        styleArea.setText(m.getRideStyle() == null ? "" : m.getRideStyle());
        styleArea.setCaretPosition(0);

        RatingSummary r = data.rating;
        if (r.hasRatings()) {
            ratingValueLabel.setText(String.format("★ %.1f  (%d개)", r.getAvgRating(), r.getRatingCount()));
            ratingDescLabel.setText(String.format("매칭 점수에 반영되는 평점 점수: %.0f / 100", r.getRatingScore()));
        } else {
            ratingValueLabel.setText("아직 받은 평점이 없어요");
            ratingDescLabel.setText(String.format("신규 회원은 기본 %.1f점으로 계산돼요", RatingSummary.PRIOR_MEAN));
        }
    }

    /**
     * "변경사항 저장" 버튼.
     * 1) 닉네임·동승 스타일 저장  2) 비밀번호 칸을 채웠으면 비밀번호도 변경
     * 비밀번호 칸이 일부만 채워졌으면 저장 전에 알려 준다. (실수로 반만 입력한 경우)
     */
    private void save() {
        String nickname = nicknameField.getText().trim();
        String style = styleArea.getText();
        String currentPw = currentPwField.getPasswordText();
        String newPw = newPwField.getPasswordText();
        String newPwConfirm = newPwConfirmField.getPasswordText();

        int filled = (currentPw.isEmpty() ? 0 : 1) + (newPw.isEmpty() ? 0 : 1) + (newPwConfirm.isEmpty() ? 0 : 1);
        if (filled != 0 && filled != 3) {
            JOptionPane.showMessageDialog(this,
                    "비밀번호를 바꾸려면 현재 비밀번호, 새 비밀번호, 새 비밀번호 확인을 모두 입력해주세요.\n"
                            + "바꾸지 않으려면 세 칸을 모두 비워 두세요.",
                    "입력 안내", JOptionPane.WARNING_MESSAGE);
            return;
        }
        boolean changePw = (filled == 3);

        BackgroundTask.run(this, saveBtn, () -> {
            // 비밀번호를 먼저 바꾼다: 현재 비밀번호가 틀렸으면 프로필도 저장하지 않고 멈추는 게 덜 헷갈린다
            if (changePw) {
                app.changePassword(currentPw, newPw, newPwConfirm);
            }
            return app.updateProfile(nickname, style);
        }, updated -> {
            clearPasswordFields();
            mainFrameRef.updateGreeting(updated.getNickname());   // 홈 화면 인사말도 새 닉네임으로
            JOptionPane.showMessageDialog(this,
                    changePw ? "프로필과 비밀번호가 저장되었습니다." : "프로필이 저장되었습니다.",
                    "저장 완료", JOptionPane.INFORMATION_MESSAGE);
            mainFrameRef.showScreen("HOME");
        }, this::clearPasswordFields);   // 실패하면 비밀번호 칸은 비운다 (화면에 남겨 두지 않기)
    }

    private void clearPasswordFields() {
        currentPwField.setText("");
        newPwField.setText("");
        newPwConfirmField.setText("");
    }

    // =================================================================
    // 화면 조각 만들기
    // =================================================================

    private JPanel createRatingCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(TaxiSharePrototype.HERO_CIRCLE_BG);
        card.setBorder(new EmptyBorder(12, 16, 12, 16));
        card.setMaximumSize(new Dimension(340, 76));
        card.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel caption = UIComponents.createLabel("내가 받은 평점", 12, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        ratingValueLabel = UIComponents.createLabel(" ", 18, Font.BOLD, TaxiSharePrototype.PRIMARY_BLUE);
        ratingDescLabel = UIComponents.createLabel(" ", 11, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        for (JLabel l : new JLabel[]{caption, ratingValueLabel, ratingDescLabel}) {
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            card.add(l);
        }
        return card;
    }

    private JPanel createStyleField() {
        JPanel styleWrapper = new JPanel();
        styleWrapper.setLayout(new BoxLayout(styleWrapper, BoxLayout.Y_AXIS));
        styleWrapper.setOpaque(false);
        styleWrapper.setMaximumSize(new Dimension(350, 110));
        styleWrapper.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel styleLbl = UIComponents.createLabel("나의 동승 스타일", 13, Font.BOLD, TaxiSharePrototype.TEXT_GRAY);
        styleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleWrapper.add(styleLbl);
        styleWrapper.add(Box.createVerticalStrut(6));

        styleArea = new JTextArea(3, 20);
        styleArea.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        styleArea.setForeground(TaxiSharePrototype.TEXT_DARK);
        styleArea.setLineWrap(true);
        styleArea.setWrapStyleWord(true);
        styleArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)));
        styleArea.setMaximumSize(new Dimension(350, 70));
        styleArea.setPreferredSize(new Dimension(350, 70));
        styleArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleWrapper.add(styleArea);

        // 글자 수 표시: 100자를 넘으면 빨간색 (저장할 때 AuthService 가 막는다)
        styleCounter = UIComponents.createLabel("0 / " + AuthService.RIDE_STYLE_MAX, 11, Font.PLAIN,
                TaxiSharePrototype.TEXT_GRAY);
        JPanel counterRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        counterRow.setOpaque(false);
        counterRow.setMaximumSize(new Dimension(350, 20));
        counterRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        counterRow.add(styleCounter);
        styleWrapper.add(counterRow);

        styleArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateStyleCounter(); }
            @Override public void removeUpdate(DocumentEvent e) { updateStyleCounter(); }
            @Override public void changedUpdate(DocumentEvent e) { updateStyleCounter(); }
        });
        return styleWrapper;
    }

    private void updateStyleCounter() {
        int len = styleArea.getText().trim().length();
        styleCounter.setText(len + " / " + AuthService.RIDE_STYLE_MAX);
        styleCounter.setForeground(len > AuthService.RIDE_STYLE_MAX
                ? TaxiSharePrototype.DISCOUNT_RED : TaxiSharePrototype.TEXT_GRAY);
    }

    /** 바꿀 수 없는 값을 보여 주는 회색 칸 */
    private JLabel createReadOnlyValue() {
        JLabel value = UIComponents.createLabel(" ", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        value.setOpaque(true);
        value.setBackground(new Color(246, 247, 249));
        value.setBorder(new EmptyBorder(0, 18, 0, 18));
        Dimension size = new Dimension(340, 42);
        value.setPreferredSize(size);
        value.setMaximumSize(size);
        return value;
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
}
