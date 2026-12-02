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
        g.dispose();
        return out;
    }
}
