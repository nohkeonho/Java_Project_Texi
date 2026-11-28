package taxi.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import taxi.app.AppService;
import taxi.app.MatchView;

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

    private MatchingMapCanvas mapCanvas;   // [7단계] 매칭되면 탑승 위치·목적지가 찍힌 카카오 지도를 보여 준다

    public MatchingResultPanel(TaxiSharePrototype mainFrame) {
        this.mainFrameRef = mainFrame;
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
        partnerInfoCard.setMaximumSize(new Dimension(350, 170));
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
        if (state == State.PROPOSED) {            // 거절하기
            int ok = JOptionPane.showConfirmDialog(this, "이 매칭을 거절할까요?\n호출이 취소되고 처음부터 다시 호출해야 해요.",
                    "매칭 거절", JOptionPane.YES_NO_OPTION);
            if (ok == JOptionPane.YES_OPTION) {
                BackgroundTask.run(this, actionBtn, () -> { app.rejectMatch(); return true; },
                        r -> mainFrameRef.showScreen("CALL"));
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

        // 동승자 목록: "1. 이예빈 ★4.8 (5)" 처럼 탑승 순서·평점과 함께
        StringBuilder names = new StringBuilder("<html>");
        for (MatchView.Rider r : match.getRiders()) {
            names.append(r.getPickupOrder()).append(". ").append(r.getNickname());
            names.append(r.isMe() ? " (나)" : " <font color='#787878'>" + r.getRatingText() + "</font>");
            if (!r.isMe() && !r.isAccepted()) {
                names.append(" <font color='#E1412D'>수락 대기</font>");
            }
            names.append("<br>");
        }
        names.append("</html>");
        partnerNameLabel.setText(names.toString());
        partnerStyleLabel.setText(String.format("<html>총 %,d원 중 <b>내 몫 %,d원</b> · %.1fkm · 매칭 점수 %.1f점</html>",
                match.getTotalFare(), match.getMyFare(), match.getTotalDistanceM() / 1000.0,
                match.getMatchScore() == null ? 0.0 : match.getMatchScore()));
        partnerInfoCard.setVisible(true);
        tripSummaryLabel.setText(String.format("%s → %s · 내 결제 금액 %,d원",
                myOrigin(match), match.getDestinationName(), match.getMyFare()));

        switch (match.getStatus()) {
            case PROPOSED:
                state = State.PROPOSED;
                statusTitleLabel.setText("동승 매칭이 완료되었습니다!");
                statusDescLabel.setText("같은 방향 이웃 " + partnerCount + "명을 찾았어요. 수락하면 탑승이 확정돼요.");
                setButton("수락하고 탑승하기", true);
                subActionLink.setText("<html><u>이 매칭 거절하기</u></html>");
                break;
            case CONFIRMED:
                state = State.RIDING;
                statusTitleLabel.setText("탑승중이에요");
                statusDescLabel.setText("모두 수락했어요. 목적지에 도착하면 아래 버튼을 눌러 주세요.");
                setButton("하차 완료 · 결제하기", true);
                subActionLink.setText(" ");
                break;
            default:   // 취소된 매칭 (상대가 거절한 경우 등)
                state = State.FAILED;
                statusTitleLabel.setText("매칭이 취소되었어요");
                statusDescLabel.setText("다시 호출해 주세요.");
                setButton("다시 찾기", true);
                subActionLink.setText(" ");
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
