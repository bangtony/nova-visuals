package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import static java.lang.Math.*;

/** One reversible path from the sun (0) to the moon (1). */
final class ThemeIcon {
    private ThemeIcon() {}

    static void draw(Graphics2D parent, double cx, double cy, double progress) {
        Graphics2D g = (Graphics2D)parent.create();
        try {
            g.translate(cx, cy);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            double t = clamp(progress, 0.0, 1.0);
            double spin = ease(t, 0, 0.87);
            double retract = ease(t, 0.06, 0.46);
            double eclipse = ease(t, 0.29, 0.88);
            double dusk = ease(t, 0.37, 0.80);
            double pulse = pow(sin(PI * t), 2);
            Color top = mix(0xffdf79, 0x9388ff, dusk);
            Color bottom = mix(0xffa020, 0x4a3add, dusk);

            // The two trailing arcs pass outside the retracting rays.
            if (pulse > 0.01) {
                double r = 26 + 5 * pulse;
                g.setColor(new Color(bottom.getRGB() & 0xffffff | (int)(150 * pulse) << 24, true));
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 2; i++) {
                    g.draw(new Arc2D.Double(-r, -r, r*2, r*2,
                            165 - 230*spin + i*180, 58*pulse, Arc2D.OPEN));
                }
            }

            g.setPaint(new GradientPaint(-9, -15, top, 10, 18, bottom));
            if (retract < 1) {
                g.setStroke(new BasicStroke(3.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double inner = 18.1 - 7.5 * retract;
                double outer = inner + 6.3 * (1 - retract);
                for (int i = 0; i < 8; i++) {
                    double angle = PI * (i/4.0 + spin);
                    double x = cos(angle), y = sin(angle);
                    g.draw(new Line2D.Double(inner*x, inner*y, outer*x, outer*y));
                }
            }

            // Subtract the moving shadow so the real button surface shows through.
            double radius = 12.7 + 9.7 * ease(t, 0.14, 0.75) + 1.8 * pulse;
            double x = -1.5 * eclipse, y = 1.5 * eclipse;
            Area disk = new Area(new Ellipse2D.Double(x-radius, y-radius, 2*radius, 2*radius));
            if (eclipse > 0) {
                double cut = radius * 0.88;
                double distance = radius * (1.88 - 1.18 * eclipse);
                double angle = -PI/4 - 0.75 * (1 - eclipse);
                disk.subtract(new Area(new Ellipse2D.Double(
                        x + cos(angle)*distance - cut, y + sin(angle)*distance - cut, 2*cut, 2*cut)));
            }
            g.fill(disk);
            g.setColor(mix(0x6950dc, 0x5744d4, dusk));
            sparkle(g, 8.5, -14.5, 6.5, ease(t, 0.58, 0.90));
            sparkle(g, 19.6, -4.2, 4.1, ease(t, 0.68, 1));
        } finally {
            g.dispose();
        }
    }

    private static void sparkle(Graphics2D parent, double x, double y, double size, double t) {
        if (t == 0) return;
        Graphics2D g = (Graphics2D)parent.create();
        try {
            g.translate(x, y);
            g.rotate((t - 1) * PI/2);
            double r = size * (t + 0.43*sin(PI*t));
            g.scale(r, r);
            Path2D star = new Path2D.Double();
            star.moveTo(0, -1);
            star.quadTo(0.14, -0.14, 0.9, 0);
            star.quadTo(0.14, 0.14, 0, 1);
            star.quadTo(-0.14, 0.14, -0.9, 0);
            star.quadTo(-0.14, -0.14, 0, -1);
            g.fill(star);
        } finally {
            g.dispose();
        }
    }

    private static double ease(double t, double from, double to) {
        double f = clamp((t - from)/(to - from), 0.0, 1.0);
        return f*f*(3 - 2*f);
    }

    private static Color mix(int a, int b, double t) {
        return new Color((int)round((a>>16)*(1-t) + (b>>16)*t),
                (int)round(((a>>8)&255)*(1-t) + ((b>>8)&255)*t),
                (int)round((a&255)*(1-t) + (b&255)*t));
    }
}
