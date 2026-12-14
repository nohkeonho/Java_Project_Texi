package taxi.gui;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/**
 * 지도 영역의 공통 부모 클래스 (통합 7단계).
 *
 *  - 카카오 정적 지도 이미지를 받으면 그 이미지를 그린다.
 *  - 이미지가 없으면(키 없음, 인터넷 끊김, 아직 받는 중) 자식 클래스의 paintFallback() 으로 예전 그림 지도를 그린다.
 *
 * 이미지를 받는 일은 SwingWorker 로 뒤에서 한다. (인터넷 요청 동안 화면이 멈추지 않게)
 * 경로를 빠르게 여러 번 바꾸면 요청이 여러 개 동시에 갈 수 있는데,
 * "가장 마지막 요청" 의 결과만 쓰도록 번호(requestSeq)를 매겨서 확인한다. → 늦게 온 옛날 지도가 덮어쓰지 않는다.
 */
public abstract class MapCanvas extends JPanel {

    private BufferedImage mapImage;   // null 이면 그림 지도
    private int requestSeq = 0;       // 지도 요청 번호 (EDT 에서만 읽고 쓴다)

    /** 지도 이미지를 뒤에서 받아 온다. loader 가 null 을 돌려주면 그림 지도를 보여 준다. */
    public void requestMap(Supplier<BufferedImage> loader) {
        final int mySeq = ++requestSeq;
        new SwingWorker<BufferedImage, Void>() {
            @Override
            protected BufferedImage doInBackground() {
                return loader.get();
            }

            @Override
            protected void done() {
                if (mySeq != requestSeq) {
                    return;   // 그 사이에 새 요청이 있었다 → 이 결과는 버린다
                }
                try {
                    setMapImage(get());
                } catch (InterruptedException | ExecutionException e) {
                    setMapImage(null);   // 지도는 부가 기능이라 오류창 없이 그림 지도로 돌아간다
                }
            }
        }.execute();
    }

    /** 지도 이미지를 지우고 그림 지도로 돌아간다. (진행 중인 요청 결과도 무시하게 번호를 올린다) */
    public void clearMap() {
        requestSeq++;
        setMapImage(null);
    }

    public boolean hasMapImage() {
        return mapImage != null;
    }

    private void setMapImage(BufferedImage image) {
        this.mapImage = image;
        onMapChanged(image != null);
        repaint();
    }

    /** 지도가 바뀌었을 때 자식 클래스가 할 일 (예: "예시 지도" 표시 끄기). 기본은 아무것도 안 함. */
    protected void onMapChanged(boolean realMap) {
    }

    /** 이미지가 없을 때 그릴 그림 지도 */
    protected abstract void paintFallback(Graphics2D g2);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (mapImage == null) {
            paintFallback(g2);
        } else {
            drawCover(g2, mapImage);
        }
        g2.dispose();
    }

    /**
     * 이미지를 영역에 꽉 차게 그린다. 비율은 유지하고 넘치는 부분은 잘라 낸다 (CSS 의 background-size: cover 와 같음).
     * 받은 이미지는 2배 크기(scale=2)라서 줄여 그리면 선명하다.
     */
    private void drawCover(Graphics2D g2, BufferedImage img) {
        double scale = Math.max((double) getWidth() / img.getWidth(), (double) getHeight() / img.getHeight());
        int w = (int) Math.round(img.getWidth() * scale);
        int h = (int) Math.round(img.getHeight() * scale);
        int x = (getWidth() - w) / 2;
        int y = (getHeight() - h) / 2;
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(img, x, y, w, h, null);
    }

    /** 지도 요청에 쓸 크기. 화면이 아직 배치되지 않아 0 이면 기본값. */
    protected Dimension mapRequestSize(int defaultWidth, int defaultHeight) {
        int w = getWidth() > 0 ? getWidth() : defaultWidth;
        int h = getHeight() > 0 ? getHeight() : defaultHeight;
        return new Dimension(w, h);
    }
}
