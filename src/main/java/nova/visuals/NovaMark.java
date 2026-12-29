package nova.visuals;

import java.awt.*;
import java.awt.geom.Path2D;

/** The outline of the original logo. */
final class NovaMark {
    // Curves around the middle of the logo. It is 3200 wide.
    private static final String OUTSIDE =
        "1588,-621 1577,-585 1591,-597 1553,-557 1497,-496 1247,-330 1164,-272 1063,-202 956,-123 863,-43 853,-35 " +
        "795,14 791,19 783,29 772,33 767,48 767,49 764,112 762,123 755,175 732,266 713,315 574,679 221,911 " +
        "-168,889 -325,880 -553,823 -659,702 -657,699 -654,689 -651,685 -641,672 -590,642 -573,632 -542,614 " +
        "-488,583 -454,575 -304,538 -136,702 171,536 329,450 453,282 481,105 485,80 489,-21 491,-27 498,-49 " +
        "497,-43 510,-59 520,-72 571,-103 587,-114 649,-154 716,-197 781,-233 858,-276 1330,-512 1356,-540 " +
        "1360,-544 1362,-553 1363,-554 1305,-544 1284,-531 1230,-509 776,-327 280,-30 -154,210 -292,286 -446,377 " +
        "-587,444 -780,535 -1044,636 -1250,695 -1328,718 -1398,739 -1481,743 -1546,746 -1549,753 -1591,711 " +
        "-1589,678 -1599,704 -1581,657 -1551,579 -1158,194 -1067,90 -1055,77 -1021,37 -1016,23 -1013,16 -1015,-47 " +
        "-1013,-62 -997,-241 -933,-416 -820,-557 -574,-862 -150,-977 213,-828 279,-801 353,-758 410,-716 506,-644 " +
        "604,-535 731,-526 756,-525 783,-533 806,-536 954,-558 1432,-686 1540,-650 1578,-637 1566,-637 1588,-621";
    private static final String INSIDE =
        "-674,250 -472,314 -12,18 170,-86 254,-135 366,-183 437,-244 189,-801 -624,-699 -724,-97 -744,18 -734,149 " +
        "-674,250";
    private static final Path2D SHAPE = shape();

    private NovaMark() {}

    private static Path2D shape() {
        var path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (String line : new String[]{OUTSIDE,INSIDE}) {
            String[] points = line.split("[ ,]");
            double[] at = new double[points.length];
            for (int i=0;i<at.length;i++) at[i] = Integer.parseInt(points[i]);
            path.moveTo(at[0],at[1]);
            for (int i=2;i<at.length;i+=6) path.curveTo(at[i],at[i+1],at[i+2],at[i+3],at[i+4],at[i+5]);
            path.closePath();
        }
        return path;
    }

    /** The first line begins at the tip of the ring. */
    static Shape outline(double cx,double cy,double width) {
        var place=java.awt.geom.AffineTransform.getTranslateInstance(cx,cy);
        place.scale(width/3200,width/3200);
        return place.createTransformedShape(SHAPE);
    }

    static void draw(Graphics2D parent, double cx, double cy, double width, boolean light) {
        fill(parent,cx,cy,width,new LinearGradientPaint(-500,-900,500,900,new float[]{0,.45f,1},light
                ?new Color[]{new Color(0xa45ff2),new Color(0x7c3cd8),new Color(0x5225ad)}
                :new Color[]{new Color(0xfcf6ff),new Color(0xdcbcff),new Color(0xa259f8)}));
    }

    static void fill(Graphics2D parent, double cx, double cy, double width, Paint paint) {
        Graphics2D g = (Graphics2D)parent.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            g.translate(cx,cy);
            g.scale(width/3200,width/3200);
            g.setPaint(paint);
            g.fill(SHAPE);
        } finally {
            g.dispose();
        }
    }
}
