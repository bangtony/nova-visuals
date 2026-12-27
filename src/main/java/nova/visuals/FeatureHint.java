package nova.visuals;

import java.awt.*;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.text.AttributedString;
import java.util.ArrayList;

/** Dwell time belongs to the row, even while the pointer moves over its controls. */
final class FeatureHint {
    static final int WIDTH=644, MAX_HEIGHT=324;
    private static final int GAP=32, MARGIN=18, RIGHT_LIMIT=Menu.WIDTH-WIDTH-MARGIN;
    private static final long SLIDE=260_000_000L;
    private static final long DELAY=1_500_000_000L, ENTER=185_000_000L, EXIT=155_000_000L;
    private Menu.Row target,shown;
    private long since,exitSince;
    private double x,y,alpha,exitAlpha;
    private boolean onLeft;
    private double side,fromSide;
    private long slideStart;

    void clear() {
        target=shown=null;
        alpha=exitAlpha=0;
    }

    void advance(Menu.Row hit,double mx,double my,long now) {
        if (hit!=target) {
            target=hit;
            since=now;
            if (shown!=null && exitAlpha==0) {
                exitAlpha=alpha;
                exitSince=now;
            }
        }
        long elapsed=now-since;
        if (target!=null && elapsed>=DELAY) {
            position(mx,now,shown!=target);
            shown=target;
            exitAlpha=0;
            x=mx;
            y=my;
            alpha=ease((elapsed-DELAY)/(double)ENTER);
        } else if (shown!=null) {
            // Fade the previous description in place while the new row starts its timer.
            alpha=exitAlpha*(1-ease((now-exitSince)/(double)EXIT));
            if (alpha==0) shown=null;
        }
    }

    private static double ease(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    Menu.Row row() { return shown; }
    /** The row the pointer has settled on. Its card is painted before the delay ends. */
    Menu.Row next(long now) { return now-since>=DELAY/4?target:null; }
    double opacity() { return alpha; }
    private void position(double mx,long now,boolean first) {
        // Leave a little room before switching back to avoid jitter at the threshold.
        boolean next=mx+GAP>RIGHT_LIMIT-(!first && onLeft?48:0);
        if (first) {
            onLeft=next;
            side=fromSide=next?1:0;
            slideStart=now;
            return;
        }
        double goal=onLeft?1:0;
        if (side!=goal) side=fromSide+(goal-fromSide)*ease((now-slideStart)/(double)SLIDE);
        if (next!=onLeft) {
            fromSide=side;
            slideStart=now;
            onLeft=next;
        }
    }

    double left() {
        double right=Math.min(RIGHT_LIMIT,x+GAP);
        double left=Math.max(MARGIN,x-WIDTH-GAP);
        return right+(left-right)*side;
    }
    double top(int height) {
        return Math.clamp(y-49+10*(1-alpha),MARGIN,Menu.HEIGHT-height-MARGIN);
    }

    static int paint(BufferedImage image,Menu.Row row,Appearance style) {
        Graphics2D g=image.createGraphics();
        var places=IconLayer.begin(image,WIDTH,MAX_HEIGHT);
        try {
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,image.getWidth(),image.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            g.scale((double)image.getWidth()/WIDTH,(double)image.getHeight()/MAX_HEIGHT);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            String about=Lang.of(row.description());
            var text=new AttributedString(about);
            text.addAttribute(TextAttribute.FONT,Menu.REGULAR.deriveFont(26f));
            var measure=new LineBreakMeasurer(text.getIterator(),g.getFontRenderContext());
            var lines=new ArrayList<java.awt.font.TextLayout>();
            while (measure.getPosition()<about.length())
                lines.add(measure.nextLayout(WIDTH-60));
            int height=112+lines.size()*38;
            boolean light=style.light();
            int accent=style.visibleAccent();
            // WindowFrame rounds the corners and draws the outline.
            g.setColor(new Color(light?0xfafbff:0x19191b));
            g.fillRect(0,0,WIDTH,height+4);
            g.setColor(new Color(0x20000000|accent,true));
            g.fillRoundRect(28,23,52,52,26,26);
            row.icon().draw(g,54,49,35,accent);
            g.setColor(new Color(light?0x202129:0xf5f5f7));
            g.setFont(Menu.SEMIBOLD.deriveFont(31f));
            String title=Lang.of(row.title());
            double room=WIDTH-96-30,wide=g.getFontMetrics().stringWidth(title);
            if (wide>room) g.setFont(Menu.SEMIBOLD.deriveFont((float)(31*room/wide)));
            g.drawString(title,96,60);
            g.setColor(new Color(light?0x535868:0xc9c9d0));
            int baseline=116;
            for (var line:lines) {
                line.draw(g,30,baseline);
                baseline+=38;
            }
            return height;
        } finally {
            IconLayer.end(places);
            g.dispose();
        }
    }
}
