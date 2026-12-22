package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;

/** Text and small parts of the glass cards on the HUD. Artwork thread. The glass itself comes from TrackerGlass. */
final class HudPaint {
    private HudPaint() {}

    static int ink(boolean light) { return light?0x20212c:0xffffff; }
    static int dim(boolean light) { return light?0x5b5e70:0xb6b8c4; }
    static int warning(boolean light) { return light?0xb41932:0xff777a; }

    static Font font(Font face,float size,String text) {
        return face.canDisplayUpTo(text)<0?face.deriveFont(size):new Font(Font.SANS_SERIF,Font.PLAIN,Math.round(size)).deriveFont(size);
    }
    private static float digit(Graphics2D g,Font font) {
        float widest=0;
        for (char c='0';c<='9';c++)
            widest=Math.max(widest,(float)font.getStringBounds(new char[]{c},0,1,g.getFontRenderContext()).getWidth());
        return widest;
    }
    /** Every digit takes the same room, so a running number does not shake what stands next to it. */
    static float width(Graphics2D g,Font font,String text) { return line(g,font,text,0,0,false); }
    /** Centers the capital letters on cy. Returns the width. */
    static float text(Graphics2D g,Font font,String text,int rgb,double x,double cy) {
        g.setFont(font);
        g.setColor(new Color(rgb));
        var capital=font.createGlyphVector(g.getFontRenderContext(),"H").getVisualBounds();
        return line(g,font,text,(float)x,(float)(cy-capital.getCenterY()),true);
    }
    private static float line(Graphics2D g,Font font,String text,float x,float y,boolean paint) {
        var context=g.getFontRenderContext();
        float digit=digit(g,font),at=x;
        for (int from=0;from<text.length();) {
            boolean number=isDigit(text.charAt(from));
            int to=from+1;
            while (!number && to<text.length() && !isDigit(text.charAt(to))) to++;
            String part=text.substring(from,to);
            float width=(float)font.getStringBounds(part,context).getWidth();
            if (paint) g.drawString(part,number?at+(digit-width)*.5f:at,y);
            at+=number?digit:width;
            from=to;
        }
        return at-x;
    }
    private static boolean isDigit(char c) { return c>='0' && c<='9'; }

    /** A thin slash between two parts of a line, a little lower than the capital letters next to it. */
    static void slash(Graphics2D g,boolean light,double x,double cy,double height) {
        g.setColor(new Color(light?0x591c1e2c:0x57ffffff,true));
        g.setStroke(new BasicStroke(1.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(x-height*.18,cy+height*.5,x+height*.18,cy-height*.5));
    }
}
