package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.util.Locale;
import static nova.visuals.SwingEditor.*;

/** The blade and playback position are drawn separately from the cached dialog. */
final class SwingArt {
    private static final String[] TABS_TEXT={"Styles","Curve","Pose","Saved"};
    private static final MenuIcon[] TABS_ICONS={MenuIcon.SWORDS,MenuIcon.ARC,MenuIcon.MOVE,MenuIcon.STAR};
    private static final String[] FRAMES={"Start","End"},GROUPS={"Pivot","Offset","Rotation"};
    private static final MenuIcon[] GROUP_ICONS={MenuIcon.TARGET,MenuIcon.MOVE,MenuIcon.TURN};
    private final Menu m;
    private final Graphics2D g;
    private final SwingEditor ed=Panels.HANDS_3D.editor;
    private final Panel.Choice styles=Panels.HANDS_3D.swingStyle;
    private final int hot,accent;

    SwingArt(Menu menu,int hover) {
        m=menu;
        g=m.g;
        hot=hover;
        accent=m.style.visibleAccent();
    }

    void paint() {
        m.stage(PY,PH);
        m.zone(50,PY+18,268,50);
        styles.icons[ed.style()].draw(g,77,PY+43,29,accent);
        m.label(styles.names[ed.style()],105,PY+43,24,Menu.SEMIBOLD,0xffffff,231);
        m.box(370,PY+PH/2-1,20,2,1,0xc0c0c0);
        m.box(379,PY+PH/2-10,2,20,1,0xc0c0c0);
        playback();
        m.segments(32,TABS,696,TABS_TEXT,TABS_ICONS,22,ed.tab,hot-TAB);
        if(ed.tab==3) library();
        else if(ed.tab==0 || ed.style()<2) presets();
        else if(ed.tab==1) curve();
        else pose();
    }

    private void button(MenuIcon icon,int id,int x,boolean enabled) {
        m.box(x-30,BAR-30,60,60,18,hot==id?m.hotTile():m.tile());
        m.zone(x-30,BAR-30,60,60);
        icon.draw(g,x,BAR,28,enabled?(hot==id?accent:m.text):m.muted);
    }

    private void playback() {
        m.box(32,BAR-30,60,60,18,hot==PLAY?m.hotTile():m.tile());
        if(ed.paused) {
            g.setColor(new Color(accent));
            g.fillPolygon(new int[]{54,54,75},new int[]{BAR-13,BAR+13,BAR},3);
        } else {
            for(int x:new int[]{53,65}) m.box(x,BAR-12,6,24,3,accent);
        }
        m.box(LEFT,BAR-4,RIGHT-LEFT,8,4,hot==TIME?m.secondary:m.line);
        m.centeredControl(String.format(Locale.ROOT,"%.2f",ed.seconds())+(Lang.cyrillic()?" с":" s"),535,BAR,22,m.secondary,98);
        button(MenuIcon.UNDO,UNDO,626,ed.canUndo());
        button(MenuIcon.REDO,REDO,698,ed.canRedo());
    }

    private void presets() {
        if(ed.tab!=0) m.centeredControl("Choose a two-frame swing",380,FIRST,25,m.secondary,660);
        for(int r=ed.tab==0?0:1;r<3;r++) {
            for(int col=0;col<rowSize(r);col++) {
                int i=rowBase(r)+col;
                m.option(col,rowSize(r),row(r),styles.icons[i],styles.names[i],ed.style()==i,hot==i);
            }
        }
        m.separator(912);
        if(ed.tab!=0) m.centeredControl("Vanilla and Combo use fixed poses",380,DURATION_Y,22,m.muted,676);
        else if(ed.style()==0) m.centeredControl("Minecraft controls the timing",380,DURATION_Y,23,m.secondary,672);
        else slider(9,"Duration",String.format(Locale.ROOT,"%.2f×",ed.active.speed()),
                    Math.round(ed.active.speed()*20),10,80,DURATION_Y);
    }

    private void slider(int i,String name,String value,int number,int min,int max,int y) {
        int over=hot==LESS+i?AuroraPanel.LESS-AuroraPanel.TRACK:hot==MORE+i?AuroraPanel.MORE-AuroraPanel.TRACK:
                hot==(i==9?DURATION:SLIDER+i)?0:-1;
        m.parameterSlider(name,value,number,min,max,y,over,m.hotTile(),accent);
    }

    private void pose() {
        m.segments(32,646,696,FRAMES,null,24,ed.frame,hot-START);
        m.segments(32,735,696,GROUPS,GROUP_ICONS,22,ed.group,hot-GROUP);
        var values=values(ed.frame==0?ed.active.from():ed.active.to());
        for(int i=ed.group*3;i<ed.group*3+3;i++) {
            int scale=i>=6?1:100,max=(int)limit(i)*scale;
            slider(i,"XYZ".substring(i%3,i%3+1),String.format(Locale.ROOT,i>=6?"%.0f°":"%.2f",values[i]),
                    Math.round(values[i]*scale),-max,max,sy(i));
            m.zone(32,sy(i)-24,180,48);
            MenuIcon.RESET.draw(g,94,sy(i),24,hot==ZERO+i?accent:m.muted);
        }
    }

    private void curve() {
        var p=ed.active;
        m.box(32,606,696,274,22,m.tile());
        for(int i=0;i<=12;i++) m.box(GX+GW*i/12,GY,1,GH,0,m.line);
        for(int i=0;i<=4;i++) m.box(GX,GY+GH*i/4,GW,1,1,m.line);
        var path=new Path2D.Float();
        path.moveTo(GX,cy(0));
        path.curveTo(cx(p.x1()),cy(p.y1()),cx(p.x2()),cy(p.y2()),cx(1),cy(1));
        g.setColor(new Color(accent));g.setStroke(new BasicStroke(5));g.draw(path);
        if(p.back()) {
            var trace=new Path2D.Float();trace.moveTo(GX,cy(0));
            for(int i=1;i<=100;i++) {
                float t=i/100f;
                trace.lineTo(cx(t),cy(Hands3d.bezier(1-Math.abs(2*t-1),p.x1(),p.y1(),p.x2(),p.y2())));
            }
            g.setColor(new Color(m.muted));g.setStroke(new BasicStroke(2,0,0,1,new float[]{9,7},0));g.draw(trace);
        }
        for(int i=0;i<2;i++) {
            int x=cx(i==0?p.x1():p.x2()),y=cy(i==0?p.y1():p.y2());
            g.setColor(new Color(m.secondary));g.setStroke(new BasicStroke(2));g.drawLine(cx(i),cy(i),x,y);
            m.box(cx(i)-6,cy(i)-6,12,12,6,accent);
            m.box(x-13,y-13,26,26,13,hot==POINT+i?accent:m.text);
            m.box(x-7,y-7,14,14,7,m.tile());
        }
        m.separator(901);
        m.zone(32,913,696,64);
        MenuIcon.TURN.draw(g,54,945,34,hot==BACK?accent:m.secondary);
        m.label("Return",88,945,28,Menu.MEDIUM,m.text,495);
        ed.returning.draw(g,688,945,1,m.style);
    }

    private void library() {
        if(ed.count()==0) {
            m.box(32,608,696,276,22,m.tile());
            m.zone(340,671,80,74);
            MenuIcon.STAR.draw(g,380,708,58,accent);
            m.centeredControl("Save your first swing",380,790,26,m.secondary,645);
        }
        for(int i=0;i<3 && ed.offset+i<ed.count();i++) {
            var v=ed.entry(i);
            int y=row(i);
            boolean selected=v.preset().equals(ed.active) && ed.style()==v.style();
            m.box(32,y-41,601,82,20,hot==LOAD+i?m.hotTile():m.tile());
            m.zone(32,y-41,601,82);
            styles.icons[v.style()].draw(g,78,y,34,selected?accent:m.secondary);
            var font=HudPaint.font(Menu.SEMIBOLD,25,v.name());
            float width=HudPaint.width(g,font,v.name());
            HudPaint.text(g,font.deriveFont(25*Math.min(1,438/Math.max(1,width))),v.name(),m.text,118,y);
            if(selected) MenuIcon.CHECK.draw(g,590,y,30,accent);
            m.box(646,y-41,82,82,20,hot==DELETE+i?m.hotTile():m.tile());
            m.zone(646,y-41,82,82);
            MenuIcon.TRASH.draw(g,687,y,32,hot==DELETE+i?HudPaint.warning(m.light):m.secondary);
        }
        m.separator(901);
        m.box(32,912,489,72,20,ed.typing || hot==NAME?m.hotTile():m.tile());
        m.zone(32,912,489,72);
        MenuIcon.KEYBOARD.draw(g,75,948,30,ed.typing?accent:m.secondary);
        if(ed.name.isEmpty() && !ed.typing) m.label("Name",110,948,24,Menu.MEDIUM,m.muted);
        else {
            String name=ed.name+(ed.typing?"│":"");
            var font=HudPaint.font(Menu.MEDIUM,24,name);
            HudPaint.text(g,font.deriveFont(24*Math.min(1,386/Math.max(1,HudPaint.width(g,font,name)))),name,m.text,110,948);
        }
        m.box(533,912,195,72,20,hot==ADD?m.hotTile():m.tile());
        m.zone(533,912,195,72);
        MenuIcon.STAR.draw(g,570,948,29,accent);
        m.centeredControl("Save",653,948,23,m.text,124);
    }
}
