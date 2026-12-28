package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Paints the words on the cards of StudioHub on the artwork thread. The glass below them belongs to the scene. */
final class HubPaint {
    private static final int LEFT=30,TITLE=548,LINE=602,FOOT=704,BUTTON=60;
    private HubPaint() {}

    static void paint(BufferedImage image,StudioHub.Face face) {
        Menu.render(image,StudioHub.CARD_W,StudioHub.CARD_H,face.style(),m->{
            var g=m.g;
            g.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL,java.awt.RenderingHints.VALUE_STROKE_PURE);
            int accent=m.style.visibleAccent(),w=StudioHub.CARD_W,card=face.card();
            m.zone(0,0,w,StudioHub.CARD_H);
            StudioHub.ICONS[card].draw(g,LEFT+18,TITLE,36,m.gearColor(face.hot()));
            m.label(StudioHub.NAMES[card],LEFT+50,TITLE,34,Menu.SEMIBOLD,m.text,w-2*LEFT-50);
            // Two lines at most.
            g.setFont(Menu.REGULAR.deriveFont(20f));
            var metrics=g.getFontMetrics();
            String rest=Lang.of(StudioHub.WORDS[card]);
            int wide=w-2*LEFT;
            for (int i=0;i<2 && !rest.isEmpty();i++) {
                String part=rest;
                while (metrics.stringWidth(part)>wide && part.lastIndexOf(' ')>0) part=part.substring(0,part.lastIndexOf(' '));
                m.plain(part,LEFT,LINE+i*28,20,Menu.REGULAR,m.secondary);
                rest=rest.substring(part.length()).trim();
            }
            // What is on right now, and the way in.
            g.setFont(Menu.SEMIBOLD.deriveFont(20f));
            String now=face.now();
            int most=w-2*LEFT-BUTTON-72;
            while (now.length()>4 && g.getFontMetrics().stringWidth(now)>most) now=now.substring(0,now.length()-2).trim()+"…";
            int own=g.getFontMetrics().stringWidth(now)+58;
            g.setColor(face.on()?new Color(0x38000000|accent&0xffffff,true):new Color(m.light?0x16000000:0x1affffff,true));
            g.fillRoundRect(LEFT,FOOT-22,own,44,44,44);
            g.setColor(new Color(face.on()?m.gearColor(false):m.muted));
            g.fillOval(LEFT+19,FOOT-5,10,10);
            m.plain(now,LEFT+40,FOOT,20,Menu.SEMIBOLD,face.on()?m.text:m.secondary);
            int x=w-LEFT-BUTTON,cx=x+BUTTON/2;
            m.box(x,FOOT-BUTTON/2,BUTTON,BUTTON,BUTTON/2,face.hot()?accent:m.hotTile());
            g.setStroke(new BasicStroke(4.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(new Color(face.hot()?0xffffff:m.text));
            var arrow=new Path2D.Double();
            double s=face.hot()?3:0;
            arrow.moveTo(cx-10+s*.3,FOOT);
            arrow.lineTo(cx+10+s,FOOT);
            arrow.moveTo(cx+2+s,FOOT-9);
            arrow.lineTo(cx+11+s,FOOT);
            arrow.lineTo(cx+2+s,FOOT+9);
            g.draw(arrow);
        });
    }
}
