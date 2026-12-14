package taxi.gui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * 별점 입력 칸 (★★★☆☆). 클릭하거나 드래그해서 0~5점을 고른다.
 *
 * 원래 PaymentCompletePanel 안에 한 개만 있던 코드를 별도 클래스로 뺐다.
 * → 동승자가 여러 명이면 사람마다 하나씩 만들어 쓸 수 있다. (같은 코드를 복사하지 않아도 됨)
 */
public class StarRating extends JPanel {

    private static final Color STAR_ON = new Color(255, 193, 7);

    private final JLabel[] stars = new JLabel[5];
    private int rating = 0;          // 0 이면 "아직 안 고름"
    private boolean editable = true; // 저장한 뒤에는 false 로 바꿔서 못 바꾸게 한다

    /** @param starSize 별 글자 크기 (px) */
    public StarRating(int starSize) {
        setLayout(new FlowLayout(FlowLayout.CENTER, 4, 0));
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        for (int i = 0; i < 5; i++) {
            stars[i] = new JLabel("☆");
            stars[i].setFont(new Font("SansSerif", Font.PLAIN, starSize));
            stars[i].setForeground(TaxiSharePrototype.TEXT_GRAY);
            add(stars[i]);
        }

        // 클릭(mousePressed)과 드래그(mouseDragged) 둘 다 같은 계산을 한다
        MouseAdapter adapter = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                updateFromMouse(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                updateFromMouse(e);
            }
        };
        addMouseListener(adapter);
        addMouseMotionListener(adapter);
    }

    /** 마우스 x 좌표가 몇 번째 별까지 왔는지 세서 점수로 바꾼다. 맨 왼쪽 별보다 왼쪽이면 0점. */
    private void updateFromMouse(MouseEvent e) {
        if (!editable) {
            return;
        }
        Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), this);
        int calculated = 0;
        for (int i = 0; i < 5; i++) {
            if (p.x >= stars[i].getX() - 3) {
                calculated = i + 1;
            }
        }
        setRating(calculated);
    }

    /** 0~5 점으로 설정하고 별 모양을 다시 그린다. */
    public void setRating(int rating) {
        this.rating = Math.max(0, Math.min(5, rating));
        for (int i = 0; i < 5; i++) {
            boolean on = i < this.rating;
            stars[i].setText(on ? "★" : "☆");
            stars[i].setForeground(on ? STAR_ON : TaxiSharePrototype.TEXT_GRAY);
        }
    }

    public int getRating() {
        return rating;
    }

    /** 고르지 않았으면(0점) null. AppService.rate() 가 null 을 "평점 없음" 으로 처리한다. */
    public Integer getRatingOrNull() {
        return rating == 0 ? null : rating;
    }

    public void setEditable(boolean editable) {
        this.editable = editable;
        setCursor(Cursor.getPredefinedCursor(editable ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    public boolean isEditable() {
        return editable;
    }
}
