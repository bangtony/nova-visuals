package nova.visuals;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Cached panel labels and a live layer of the same effect icons and clocks as the HUD. */
final class PotionPreview {
    static final int W=568,TOP=262,ROW=64,LIMIT=4,H=TOP+ROW*LIMIT+22,FIRST=100,PREV=90,NEXT=91;
    private final ArrayList<PotionHud.Effect> rows=new ArrayList<>();
    private int page;
    int revision;

    void open() { page=0; refresh(); revision++; }
    void refresh() {
        var live=PotionHud.active();
        if (live.size()==rows.size() && rows.containsAll(live)) return;
        rows.clear();
        rows.addAll(live);
        reorder();
    }
    private void reorder() {
        rows.sort(Comparator.comparing(PotionHud.Effect::split).thenComparing(e->e.id));
        page=Math.min(page,pages()-1);
        revision++;
    }
    private int pages() { return Math.max(1,(rows.size()+LIMIT-1)/LIMIT); }
    private int count() { return Math.min(LIMIT,rows.size()-page*LIMIT); }
    int height() { return rows.isEmpty()?364:TOP+count()*ROW+22; }
    private PotionHud.Effect entry(int index) { return rows.get(page*LIMIT+index); }
    void turn(int direction) {
        int next=Math.clamp(page+direction,0,pages()-1);
        if (next!=page) { page=next; revision++; }
    }
    int hit(double x,double y) {
        if (y>=202 && y<TOP && pages()>1) {
            if (page>0 && Math.abs(x-392)<30) return PREV;
            if (page+1<pages() && Math.abs(x-519)<30) return NEXT;
        }
        if (x>=24 && x<W-24 && y>=TOP && y<TOP+count()*ROW) {
            int i=(int)(y-TOP)/ROW;
            double local=y-TOP-i*ROW;
            if ((i==0 || entry(i).split()) && local<4) return -1;
            if ((i==count()-1 || entry(i+1).split()) && local>=ROW-4) return -1;
            return FIRST+i;
        }
        return -1;
    }
    String key(int hit) {
        int i=hit-FIRST;
        return i>=0 && i<count()?entry(i).id:null;
    }
    void select(int hit,String downId) {
        if (hit==PREV || hit==NEXT) turn(hit==PREV?-1:1);
        else if (downId!=null && downId.equals(key(hit))) {
            PotionHud.toggle(downId);
            reorder();
        }
    }

    private static void text(Graphics2D g,String title,Font font,int color,int x,int cy,int width,boolean centered) {
        if (font.canDisplayUpTo(title)>=0) font=new Font(Font.SANS_SERIF,Font.PLAIN,font.getSize());
        var metrics=g.getFontMetrics(font);
        int w=metrics.stringWidth(title);
        AffineTransform before=g.getTransform();
        g.translate(x+(centered?Math.max(0,width-w)/2:0),cy+(metrics.getAscent()-metrics.getDescent())/2);
        g.scale(Math.min(1,width/(double)Math.max(1,w)),1);
        g.setColor(new Color(color));
        g.setFont(font);
        g.drawString(title,0,0);
        g.setTransform(before);
    }

    void paint(Graphics2D g,Appearance style,int hover) {
        boolean light=style.light();
        int ink=light?0x20212c:0xf2f2f5, muted=light?0x656879:0xa2a2ac;
        int accent=style.visibleAccent(), panel=light?0xe5e7ef:0x26262b;
        var title=Menu.SEMIBOLD.deriveFont(27f);
        var small=Menu.MEDIUM.deriveFont(21f);
        g.setColor(new Color(light?0xd5d7e1:0x27272c));
        g.fillRect(24,196,W-48,2);
        text(g,Lang.of("Live preview"),title,ink,28,230,335,false);
        if (pages()>1) {
            text(g,(page+1)+" / "+pages(),small,muted,414,230,84,true);
            for (int side:new int[]{-1,1}) {
                int cx=side<0?392:519;
                boolean available=side<0?page>0:page+1<pages();
                if (hover==(side<0?PREV:NEXT)) {
                    g.setColor(new Color(panel));
                    g.fillRoundRect(cx-24,206,48,48,24,24);
                }
                g.setColor(new Color(available?ink:muted));
                g.setStroke(new java.awt.BasicStroke(3f,1,1));
                g.drawLine(cx-4*side,222,cx+4*side,230);
                g.drawLine(cx-4*side,238,cx+4*side,230);
            }
        } else if (!rows.isEmpty()) {
            g.setColor(new Color(panel));
            g.fillRoundRect(412,211,132,38,38,38);
            g.setColor(new Color(accent));
            g.fillOval(427,225,10,10);
            text(g,Lang.with("{0} active",rows.size()),small,ink,442,230,90,true);
        }
        if (rows.isEmpty()) {
            g.setColor(new Color(panel));
            g.fillRoundRect(24,TOP,520,78,24,24);
            MenuIcon.POTION.draw(g,168,TOP+39,32,accent);
            text(g,Lang.of("No active effects"),small,muted,202,TOP+39,310,false);
            return;
        }

        // One continuous card for the stack, a separate capsule per detached effect.
        int grouped=0;
        while (grouped<count() && !entry(grouped).split()) grouped++;
        if (grouped>0) {
            g.setColor(new Color(light?0xedeef4:0x202023));
            g.fillRoundRect(24,TOP+4,W-48,ROW*grouped-8,26,26);
            g.setColor(new Color(light?0xdcdde6:0x313135));
            for (int i=1;i<grouped;i++) g.fillRect(90,TOP+i*ROW-1,430,2);
        }
        var name=Menu.MEDIUM.deriveFont(24f);
        var action=Menu.SEMIBOLD.deriveFont(21f);
        for(int i=0;i<count();i++) {
            var effect=entry(i);
            int cy=TOP+i*ROW+ROW/2;
            boolean split=effect.split(),hot=hover==FIRST+i;
            if (hot || split) {
                g.setColor(new Color(((hot?46:26)<<24)|accent,true));
                g.fillRoundRect(24,cy-28,W-48,56,26,26);
            }
            String label=effect.title+(effect.level>1?" "+effect.rank:"");
            text(g,label,name,ink,90,cy,233,false);
            g.setColor(new Color(((split?56:27)<<24)|accent,true));
            g.fillRoundRect(419,cy-20,112,40,20,20);
            int actionInk=light?ink:accent;
            g.setColor(new Color(actionInk));
            g.setStroke(new java.awt.BasicStroke(2.6f,1,1));
            // Two opposite arrows point apart for Split and together for Join.
            for (int side=-1;side<=1;side+=2) {
                int tip=445+side*(split?3:11),tail=445+side*(split?11:3);
                int wing=tip+side*(split?5:-5);
                g.drawLine(tip,cy,tail,cy);
                g.drawLine(tip,cy,wing,cy-5);
                g.drawLine(tip,cy,wing,cy+5);
            }
            text(g,split?Lang.sense("Join","Join effects"):Lang.of("Split"),action,actionInk,462,cy,57,true);
        }
    }

    void draw(GuiGraphicsExtractor g,Appearance style,int alpha) {
        if (count()==0) return;
        g.nextStratum();
        for(int i=0;i<count();i++)
            PotionArt.preview(g,entry(i),58,370,TOP+i*ROW+ROW/2,style.light(),alpha);
    }
}
