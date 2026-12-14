package taxi.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.List;

import taxi.algorithm.ScoreBasedMatcher.LatLng;

/**
 * 지도 이미지 위에 경로 선을 그린다. (통합 9단계)
 *
 * 받은 이미지는 캐시에도 들어 있으므로 직접 고치지 않고 복사본에 그린다.
 * 선은 "흰 테두리 + 파란 선" 두 번 그려서, 어두운 도로 위에서도 잘 보이게 한다.
 */
public final class RouteOverlay {

    private static final Color ROUTE_COLOR = new Color(47, 107, 255);     // 앱의 파란색과 비슷하게
    private static final Color OUTLINE_COLOR = new Color(255, 255, 255, 230);
    // [GUI 담당 12/09 디자인] 출발 = 초록, 도착 = 빨강 원형 마커
    private static final Color START_COLOR = new Color(34, 160, 85);
    private static final Color END_COLOR = new Color(225, 65, 45);

    private RouteOverlay() {
    }

    public static BufferedImage draw(BufferedImage map, List<LatLng> path, MapProjection projection) {
        BufferedImage out = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(map, 0, 0, null);
        if (path.size() < 2) {
            g.dispose();
            return out;
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 좌표들을 픽셀로 바꿔 하나의 선(Path2D)으로 잇는다
        Path2D.Double line = new Path2D.Double();
        for (int i = 0; i < path.size(); i++) {
            Point2D.Double p = projection.toImagePixel(path.get(i), out.getWidth(), out.getHeight());
            if (i == 0) {
                line.moveTo(p.x, p.y);
            } else {
                line.lineTo(p.x, p.y);
            }
        }

        // 이미지가 2배 크기라 선 굵기도 배율에 맞춘다
        float scale = out.getWidth() / 400f;
        g.setStroke(new BasicStroke(9f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE_COLOR);
        g.draw(line);
        g.setStroke(new BasicStroke(5f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ROUTE_COLOR);
        g.draw(line);

        // 경로의 처음(출발)과 끝(도착)에 색이 다른 원형 마커를 그린다
        drawEndpoint(g, projection.toImagePixel(path.get(0), out.getWidth(), out.getHeight()), START_COLOR, scale);
        drawEndpoint(g, projection.toImagePixel(path.get(path.size() - 1), out.getWidth(), out.getHeight()), END_COLOR, scale);
        g.dispose();
        return out;
    }

    /** 흰 바탕 원 + 색 테두리 + 가운데 점. (GUI 담당 화면의 drawPinMarker 와 같은 모양) */
    private static void drawEndpoint(Graphics2D g, Point2D.Double p, Color color, float scale) {
        double r = 12 * scale;        // 바깥 흰 원 반지름
        double ring = 10 * scale;     // 색 테두리 반지름
        double dot = 4 * scale;       // 가운데 점 반지름
        g.setColor(Color.WHITE);
        g.fill(new java.awt.geom.Ellipse2D.Double(p.x - r, p.y - r, r * 2, r * 2));
        g.setColor(color);
        g.setStroke(new BasicStroke(3.5f * scale));
        g.draw(new java.awt.geom.Ellipse2D.Double(p.x - ring, p.y - ring, ring * 2, ring * 2));
        g.fill(new java.awt.geom.Ellipse2D.Double(p.x - dot, p.y - dot, dot * 2, dot * 2));
    }
}
