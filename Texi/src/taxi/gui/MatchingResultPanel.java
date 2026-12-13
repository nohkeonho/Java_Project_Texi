package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import taxi.app.AppService;
import taxi.app.MatchView;
import taxi.model.RideMatch;

/**
 * 매칭 결과 화면.
 * [통합 4단계] 2.5초 뒤 가짜 매칭 대신, AppService.findMatch() 로 실제 알고리즘 매칭을 한다.
 *
 * 화면 상태 (State) 와 아래 버튼이 하는 일
 *   SEARCHING : 같이 탈 사람을 찾는 중. 없으면 5초마다 다시 찾는다.  → [매칭 취소하기]
 *   FAILED    : 1분 동안 못 찾음 (매칭 실패 안내)                    → [다시 찾기] / 아래 링크로 호출 취소
 *   PROPOSED  : 매칭됨. 동승자·내 금액을 보여 주고 수락을 기다림       → [수락하고 탑승하기] / 아래 링크로 거절
 *   RIDING    : 모두 수락 = 탑승중                                     → [하차 완료 · 결제하기]
 */
public class MatchingResultPanel extends JPanel implements ScreenListener {

    private enum State { SEARCHING, FAILED, PROPOSED, RIDING }

    private static final int RETRY_DELAY_MS = 5000;   // 못 찾으면 5초 뒤 다시
    private static final int MAX_RETRY = 12;          // 5초 x 12번 = 1분
    private static final int STATUS_POLL_MS = 3000;   // 매칭 제안 중에는 3초마다 다른 동승자의 응답을 확인

    private JLabel statusTitleLabel;
    private JLabel statusDescLabel;
    private JLabel tripSummaryLabel;
    private JLabel partnerNameLabel;
    private JLabel partnerStyleLabel;
    private JPanel partnerInfoCard;
    private UIComponents.RoundedButton actionBtn;
    private JLabel subActionLink;                     // 버튼 아래 작은 링크 (거절하기 / 호출 취소)
    private final TaxiSharePrototype mainFrameRef;
    private final AppService app = AppService.getInstance();

    private State state = State.SEARCHING;
    private Timer retryTimer;
    private int retryCount = 0;
    private boolean searching = false;                // findMatch 가 실행 중인지 (중복 실행 방지)

    // [9단계] 다른 동승자의 수락·거절을 알아채기 위한 상태 확인 타이머
    // (계획서의 WebSocket 푸시 대신, 같은 프로그램 안에서 DB 를 주기적으로 확인하는 "폴링" 방식)
    private Timer statusTimer;
    private boolean polling = false;      // 확인 작업이 아직 끝나지 않았으면 겹쳐서 하지 않는다
    private int viewVersion = 0;          // 화면을 새로 그릴 때마다 +1 → 늦게 도착한 옛날 결과를 버리는 데 사용
    private boolean waitingOthers = false;   // 나는 수락했고 다른 사람을 기다리는 중

    private MatchingMapCanvas mapCanvas;   // [7단계] 매칭되면 탑승 위치·목적지가 찍힌 카카오 지도를 보여 준다

    public MatchingResultPanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
        // 서버 A 의 푸시: "내 매칭이 바뀌었어요" 신호가 오면 바로 확인한다.
        // 신호는 다른 스레드에서 오므로 invokeLater 로 화면 스레드(EDT)에 넘긴다. (Swing 은 EDT 에서만 만져야 한다)
        app.addMatchChangeListener(() -> SwingUtilities.invokeLater(this::onPushSignal));
        setLayout(new BorderLayout());
        setBackground(TaxiSharePrototype.BG_WHITE);

        mapCanvas = new MatchingMapCanvas();
        mapCanvas.setLayout(null);
        add(mapCanvas, BorderLayout.CENTER);

        JPanel bottomSheet = new JPanel();
        bottomSheet.setLayout(new BoxLayout(bottomSheet, BoxLayout.Y_AXIS));
        bottomSheet.setBackground(TaxiSharePrototype.BG_WHITE);
        bottomSheet.setBorder(new EmptyBorder(12, 24, 20, 24));

        JPanel handleBar = new JPanel();
        handleBar.setBackground(new Color(215, 215, 215));
        handleBar.setMaximumSize(new Dimension(40, 4));
        handleBar.setPreferredSize(new Dimension(40, 4));
        handleBar.setAlignmentX(Component.CENTER_ALIGNMENT);
        bottomSheet.add(handleBar);
        bottomSheet.add(Box.createVerticalStrut(14));

        statusTitleLabel = createLeftLabel("주변 이웃을 찾는 중입니다...", 20, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        bottomSheet.add(statusTitleLabel);
        bottomSheet.add(Box.createVerticalStrut(4));

        statusDescLabel = createLeftLabel("같은 방향으로 가는 동승자를 매칭하고 있어요", 13, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        bottomSheet.add(statusDescLabel);
        bottomSheet.add(Box.createVerticalStrut(6));

        tripSummaryLabel = createLeftLabel("", 12, Font.BOLD, TaxiSharePrototype.PRIMARY_BLUE);
        bottomSheet.add(tripSummaryLabel);
        bottomSheet.add(Box.createVerticalStrut(14));

        // 동승자 카드: 동승자 목록(평점 포함)과 탑승 순서, 금액을 보여 준다
        partnerInfoCard = new JPanel();
        partnerInfoCard.setLayout(new BoxLayout(partnerInfoCard, BoxLayout.Y_AXIS));
        partnerInfoCard.setBackground(new Color(248, 249, 252));
        partnerInfoCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TaxiSharePrototype.BORDER_GRAY, 1, true),
                new EmptyBorder(12, 16, 12, 16)
        ));
        partnerInfoCard.setMaximumSize(new Dimension(350, 230));   // 동승자마다 탑승 선호 한 줄이 더 붙어서(최대 3명) 170 → 230
        partnerInfoCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        partnerNameLabel = createLeftLabel("", 14, Font.BOLD, TaxiSharePrototype.TEXT_DARK);
        partnerInfoCard.add(partnerNameLabel);
        partnerInfoCard.add(Box.createVerticalStrut(6));
        partnerStyleLabel = createLeftLabel("", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        partnerInfoCard.add(partnerStyleLabel);

        partnerInfoCard.setVisible(false);
        bottomSheet.add(partnerInfoCard);
        bottomSheet.add(Box.createVerticalStrut(14));

        actionBtn = new UIComponents.RoundedButton("매칭 취소하기", new Color(240, 240, 240), TaxiSharePrototype.TEXT_DARK);
        actionBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        actionBtn.addActionListener(e -> onActionButton());
        bottomSheet.add(actionBtn);
        bottomSheet.add(Box.createVerticalStrut(8));

        subActionLink = createLeftLabel(" ", 12, Font.PLAIN, TaxiSharePrototype.TEXT_GRAY);
        subActionLink.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        subActionLink.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                onSubAction();
            }
        });
        bottomSheet.add(subActionLink);

        add(bottomSheet, BorderLayout.SOUTH);
    }

    // =================================================================
    // 화면이 열릴 때 / 버튼 동작
    // =================================================================

    /** 호출 화면에서 넘어올 때마다: 처음 상태로 돌리고 매칭을 시작한다 */
    @Override
    public void onShow() {
        tripSummaryLabel.setText(String.format("%s → %s · 1인 예상 %,d원",
                mainFrameRef.getCurrentOrigin(), mainFrameRef.getCurrentDestination(),
                mainFrameRef.getCurrentPaidFare()));
        retryCount = 0;
        showSearching();
        findMatch();
    }

    private void onActionButton() {
        switch (state) {
            case SEARCHING:   // 매칭 취소하기
                cancelRequest();
                break;
            case FAILED:      // 다시 찾기
                retryCount = 0;
                showSearching();
                findMatch();
                break;
            case PROPOSED:    // 수락하고 탑승하기
                BackgroundTask.run(this, actionBtn, app::acceptMatch, this::showMatch);
                break;
            case RIDING:      // 하차 완료 · 결제하기
                BackgroundTask.run(this, actionBtn, app::completeRide, done -> {
                    // 결제 완료 화면이 읽을 값: 실제 경로(정식 장소 이름)와 "내가 낼 금액"
                    mainFrameRef.setTripInfo(myOrigin(done), done.getDestinationName(), done.getMyFare());
                    mainFrameRef.showScreen("PAYMENT");
                });
                break;
            default:
                break;
        }
    }

    /** 버튼 아래 작은 링크 */
    private void onSubAction() {
        if (state == State.PROPOSED && !waitingOthers) {            // 거절하기
            int ok = JOptionPane.showConfirmDialog(this, "이 매칭을 거절할까요?\n호출이 취소되고 처음부터 다시 호출해야 해요.",
                    "매칭 거절", JOptionPane.YES_NO_OPTION);
            if (ok == JOptionPane.YES_OPTION) {
                BackgroundTask.run(this, actionBtn, () -> { app.rejectMatch(); return true; },
                        r -> {
                            stopRetryTimer();   // 상태 확인 타이머도 함께 멈춘다
                            mainFrameRef.showScreen("CALL");
                        });
            }
        } else if (state == State.FAILED) {       // 호출 취소
            cancelRequest();
        }
    }

    private void cancelRequest() {
        stopRetryTimer();
        BackgroundTask.run(this, actionBtn, () -> { app.cancelRequest(); return true; },
                r -> mainFrameRef.showScreen("CALL"));
    }

    // =================================================================
    // 매칭 (알고리즘 호출)
    // =================================================================

    /** AppService.findMatch() 를 뒤에서 실행. 못 찾으면 5초 뒤 다시, 1분 동안 못 찾으면 실패 안내. */
    private void findMatch() {
        if (searching) {
            return;
        }
        searching = true;
        BackgroundTask.run(this, null, app::findMatch,
                match -> {
                    searching = false;
                    if (state != State.SEARCHING) {
                        return;   // 그 사이에 사용자가 취소했으면 무시
                    }
                    if (match != null) {
                        showMatch(match);
                    } else if (++retryCount >= MAX_RETRY) {
                        showFailed();
                    } else {
                        statusDescLabel.setText("아직 같은 방향 이웃이 없어요. 계속 찾는 중... (" + retryCount + "/" + MAX_RETRY + ")");
                        scheduleRetry();
                    }
                },
                () -> {
                    searching = false;
                    // 요청이 만료·취소되어 진행 중인 호출이 없어졌으면 호출 화면으로 돌아간다
                    // (안내창은 BackgroundTask 가 이미 보여 줬다)
                    if (app.getSession().getRequestId() == null) {
                        stopRetryTimer();
                        mainFrameRef.showScreen("CALL");
                    } else {
                        showFailed();
                    }
                });
    }

    private void scheduleRetry() {
        stopRetryTimer();
        retryTimer = new Timer(RETRY_DELAY_MS, e -> findMatch());
        retryTimer.setRepeats(false);
        retryTimer.start();
    }

    private void stopRetryTimer() {
        if (retryTimer != null && retryTimer.isRunning()) {
            retryTimer.stop();
        }
        stopStatusPolling();   // 다른 상태로 넘어가면 응답 확인도 멈춘다
    }

    // =================================================================
    // [9단계] 매칭 제안 중 상태 확인 (다른 동승자의 수락·거절 반영)
    // =================================================================

    private void startStatusPolling() {
        if (statusTimer == null) {
            statusTimer = new Timer(STATUS_POLL_MS, e -> pollMatchStatus());
        }
        if (!statusTimer.isRunning()) {
            statusTimer.start();
        }
    }

    private void stopStatusPolling() {
        if (statusTimer != null) {
            statusTimer.stop();
        }
    }

    /**
     * DB 에서 매칭을 다시 읽어, 상태가 바뀌었으면(모두 수락 → 탑승중, 누가 거절 → 취소, 수락한 사람 수 변화)
     * 화면을 새로 그린다. 실패해도 알림창은 띄우지 않는다. (3초 뒤 다시 확인하면 되므로)
     */
    private void pollMatchStatus() {
        if (polling || state != State.PROPOSED) {
            return;
        }
        polling = true;
        final int versionAtStart = viewVersion;
        new SwingWorker<MatchView, Void>() {
            @Override
            protected MatchView doInBackground() throws Exception {
                return app.getCurrentMatch();
            }

            @Override
            protected void done() {
                polling = false;
                // 그 사이 사용자가 버튼을 눌러 화면이 바뀌었으면, 이 결과는 이미 옛날 것이다
                // (SwingWorker 안에서는 State 가 다른 클래스의 이름과 겹쳐서 바깥 클래스 이름을 붙여 쓴다)
                if (versionAtStart != viewVersion || state != MatchingResultPanel.State.PROPOSED) {
                    return;
                }
                try {
                    MatchView latest = get();
                    if (latest != null && hasChanged(latest)) {
                        showMatch(latest);
                    }
                } catch (Exception e) {
                    System.err.println("[매칭 상태 확인] 실패: " + e.getMessage());
                }
            }
        }.execute();
    }

    /**
     * [4주차] 서버 A 의 STOMP 푸시 신호를 받았을 때 (화면 스레드에서 실행).
     * 폴링(찾는 중 5초, 매칭 제안 중 3초)을 기다리지 않고 지금 바로 확인한다.
     *  - 찾는 중   : 다른 사람이 나를 포함해 매칭을 만들었을 수 있다 → 바로 다시 찾기
     *  - 매칭 제안 : 상대가 수락·거절했을 수 있다 → 바로 상태 확인
     * 폴링은 그대로 두었다. 푸시가 끊겨도(서버 재시작, 와이파이) 화면은 폴링으로 계속 동작한다.
     */
    private void onPushSignal() {
        if (!isShowing()) {
            return;   // 매칭 화면이 아닐 때 온 신호는 무시 (다음에 화면에 들어오면 어차피 새로 읽는다)
        }
        if (state == State.SEARCHING && !searching) {
            if (retryTimer != null) {
                retryTimer.stop();   // 예약해 둔 5초 뒤 다시 찾기를 취소하고 지금 찾는다
            }
            findMatch();
        } else if (state == State.PROPOSED) {
            pollMatchStatus();
        }
    }

    private RideMatch.Status shownStatus;
    private int shownPending = -1;

    private boolean hasChanged(MatchView latest) {
        return latest.getStatus() != shownStatus || latest.getPendingCount() != shownPending;
    }

    // =================================================================
    // 상태별 화면 표시
    // =================================================================

    private void showSearching() {
        stopRetryTimer();
        mapCanvas.clearMap();   // 찾는 동안은 레이더 그림
        state = State.SEARCHING;
        statusTitleLabel.setText("주변 이웃을 찾는 중입니다...");
        statusDescLabel.setText("같은 방향으로 가는 동승자를 매칭하고 있어요");
        partnerNameLabel.setText("");   // 이전 매칭 내용이 남지 않게
        partnerStyleLabel.setText("");
        partnerInfoCard.setVisible(false);
        setButton("매칭 취소하기", false);
        subActionLink.setText(" ");
        refresh();
    }

    private void showFailed() {
        stopRetryTimer();
        mapCanvas.clearMap();
        state = State.FAILED;
        statusTitleLabel.setText("지금은 같이 탈 이웃이 없어요");
        statusDescLabel.setText("잠시 뒤 다시 찾거나, 출발 시간·경로를 바꿔 다시 호출해 보세요.");
        partnerInfoCard.setVisible(false);
        setButton("다시 찾기", true);
        subActionLink.setText("<html><u>호출 취소하고 돌아가기</u></html>");
        refresh();
    }

    /** 매칭 결과(MatchView)의 상태에 맞게 화면을 채운다 */
    private void showMatch(MatchView match) {
        stopRetryTimer();
        // 탑승 순서대로 타는 곳 + 목적지를 지도에 찍는다 (지도 API 를 못 쓰면 그림 지도 그대로)
        // 같은 매칭을 다시 그릴 때(수락 → 탑승중)는 MapService 캐시에서 바로 나온다
        if (!mapCanvas.hasMapImage()) {
            Dimension size = mapCanvas.mapRequestSize(400, 360);
            mapCanvas.requestMap(() -> app.loadMatchMap(match, size.width, size.height));
        }
        int partnerCount = match.getPartners().size();

        // 동승자 목록: "1. 회원06 ★4.8 (5)" 처럼 탑승 순서·평점과 함께
        // 한 줄 = 요청 1건이라, 2~3명 일행이면 "· 일행 2명" 을 붙여야 실제 인원이 보인다
        StringBuilder names = new StringBuilder("<html>");
        for (MatchView.Rider r : match.getRiders()) {
            names.append(r.getPickupOrder()).append(". ").append(r.getNickname());
            // [학생/일반] 동승자의 신분 배지. 학생은 파란색, 일반은 초록색으로 구분한다. (나 자신은 표시하지 않음)
            //   매칭 조건(동승자 유형)을 만족한 사람끼리만 묶이므로, 여기서는 "누가 어떤 신분인지" 확인용으로 보여 준다.
            if (!r.isMe()) {
                String badgeColor = (r.getIdentity() == taxi.model.Member.Identity.STUDENT) ? "#2E6BE6" : "#1E8C5A";
                names.append(" <font color='").append(badgeColor).append("'><b>[").append(r.getIdentityText()).append("]</b></font>");
            }
            names.append(r.isMe() ? " (나)" : " <font color='#787878'>" + r.getRatingText() + "</font>");
            if (r.getPassengerCount() > 1) {
                names.append(" · 일행 ").append(r.getPassengerCount()).append("명");
            }
            // [4주차 피드백] 동승자의 탑승 선호(성향) 표출. "상관없어요" 도 표시한다
            //   (생략하면 "선호가 없는 것"인지 "화면이 못 받아 온 것"인지 구분할 수 없으므로)
            if (!r.isMe()) {
                names.append("<br>&nbsp;&nbsp;&nbsp;<font color='#2E6BE6'>“").append(r.getRidePrefText()).append("”</font>");
            }
            if (!r.isMe() && !r.isAccepted()) {
                names.append(" <font color='#E1412D'>수락 대기</font>");
            }
            names.append("<br>");
        }
        names.append("</html>");
        partnerNameLabel.setText(names.toString());
        // 한 줄로 쓰면 카드 폭을 넘어 "매칭 점 / 수" 처럼 단어 중간에서 끊겨서 두 줄로 나눈다
        partnerStyleLabel.setText(String.format("<html>총 %d명 탑승 · %.1fkm · 매칭 점수 %.1f점<br>총 %,d원 중 <b>내 몫 %,d원</b></html>",
                match.getTotalPassengers(), match.getTotalDistanceM() / 1000.0,
                match.getMatchScore() == null ? 0.0 : match.getMatchScore(),
                match.getTotalFare(), match.getMyFare()));
        partnerInfoCard.setVisible(true);
        tripSummaryLabel.setText(String.format("%s → %s · 내 결제 금액 %,d원",
                myOrigin(match), match.getDestinationName(), match.getMyFare()));

        viewVersion++;
        shownStatus = match.getStatus();
        shownPending = match.getPendingCount();
        waitingOthers = false;

        switch (match.getStatus()) {
            case PROPOSED:
                state = State.PROPOSED;
                if (match.isAcceptedByMe()) {
                    // 나는 수락했고, 아직 수락하지 않은 동승자가 있다
                    waitingOthers = true;
                    statusTitleLabel.setText("다른 동승자를 기다리고 있어요");
                    // 한 줄에 들어가도록 짧게 (모두 수락하면 화면이 자동으로 "탑승중" 으로 바뀐다)
                    statusDescLabel.setText("아직 수락하지 않은 동승자 " + match.getPendingCount() + "명");
                    setButton("수락 완료 · 대기 중", false);
                    actionBtn.setEnabled(false);   // 이미 수락했으므로 다시 누를 수 없다
                    subActionLink.setText(" ");    // 수락한 뒤에는 거절할 수 없다 (DB 규칙: 응답은 한 번만)
                } else {
                    statusTitleLabel.setText("동승 매칭이 완료되었습니다!");
                    statusDescLabel.setText("같은 방향 이웃 " + partnerCount + "명을 찾았어요. 수락하면 탑승이 확정돼요.");
                    setButton("수락하고 탑승하기", true);
                    subActionLink.setText("<html><u>이 매칭 거절하기</u></html>");
                }
                startStatusPolling();   // 다른 사람의 수락·거절을 3초마다 확인
                break;
            case CONFIRMED:
                stopStatusPolling();
                state = State.RIDING;
                statusTitleLabel.setText("탑승중이에요");
                statusDescLabel.setText("모두 수락했어요. 목적지에 도착하면 아래 버튼을 눌러 주세요.");
                setButton("하차 완료 · 결제하기", true);
                subActionLink.setText(" ");
                break;
            default:   // 취소된 매칭 (다른 동승자가 거절한 경우)
                stopStatusPolling();
                state = State.FAILED;
                statusTitleLabel.setText("매칭이 취소되었어요");
                statusDescLabel.setText("다른 동승자가 거절했어요. 같은 경로로 다시 찾을 수 있어요.");
                setButton("다시 찾기", true);
                subActionLink.setText("<html><u>호출 취소</u></html>");
                partnerInfoCard.setVisible(false);   // 거절한 사람이 "수락 대기" 로 보이지 않게 카드를 숨긴다
                mapCanvas.clearMap();
                break;
        }
        refresh();
    }

    /** 매칭 결과에서 내가 타는 곳 (정식 장소 이름) */
    private static String myOrigin(MatchView match) {
        for (MatchView.Rider r : match.getRiders()) {
            if (r.isMe()) {
                return r.getOriginName();
            }
        }
        return "";
    }

    /** primary = true 면 파란 버튼, false 면 회색 버튼 */
    private void setButton(String text, boolean primary) {
        actionBtn.setEnabled(true);   // 대기 중 잠갔던 버튼을 다시 풀어 둔다 (잠글 때는 setButton 다음에 따로 잠근다)
        actionBtn.setText(text);
        actionBtn.setBackground(primary ? TaxiSharePrototype.PRIMARY_BLUE : new Color(240, 240, 240));
        actionBtn.setForeground(primary ? Color.WHITE : TaxiSharePrototype.TEXT_DARK);
    }

    private JLabel createLeftLabel(String text, int size, int style, Color color) {
        JLabel lbl = UIComponents.createLabel(text, size, style, color);
        lbl.setHorizontalAlignment(SwingConstants.LEFT);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        return lbl;
    }

    private void refresh() {
        revalidate();
        repaint();
    }

    /** 매칭 화면 지도: 카카오 지도 이미지가 없을 때(찾는 중, API 미연결)는 레이더 그림을 그린다. */
    static class MatchingMapCanvas extends MapCanvas {
        @Override
        protected void paintFallback(Graphics2D g2) {

            g2.setColor(new Color(242, 240, 232));
            g2.fillRect(0, 0, getWidth(), getHeight());

            g2.setColor(new Color(216, 232, 205));
            g2.fillRoundRect(30, 80, 80, 100, 16, 16);
            g2.fillRoundRect(220, 150, 120, 90, 18, 18);

            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(0, 120, 400, 150);
            g2.drawLine(150, 0, 180, 400);

            g2.setColor(new Color(37, 83, 244, 45));
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(120, 140, 160, 160);
            g2.drawOval(80, 100, 240, 240);

            g2.setColor(TaxiSharePrototype.PRIMARY_BLUE);
            g2.fillOval(192, 212, 16, 16);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(3f));
            g2.drawOval(192, 212, 16, 16);

        }
    }
}
