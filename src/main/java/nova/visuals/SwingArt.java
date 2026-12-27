package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.Locale;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;
import static nova.visuals.SwingEditor.*;

/** The window of the swings. The preview, the curve and everything that moves with the swing are drawn over the cached dialog. */
final class SwingArt {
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
        header();
        m.box(LINE,PY,2,H-PY-32,1,m.line);
        list();
        m.stage(PX,PY,PW,PH);
        m.box(PX+PW/2-10,PY+PH/2-1,20,2,1,0xc0c0c0);
        m.box(PX+PW/2-1,PY+PH/2-10,2,20,1,0xc0c0c0);
        playback();
        curveSide();
        frames();
    }

    private void header() {
        int ink=hot==RESET?m.text:m.secondary;
        m.box(RESET_X-60,21,120,50,16,hot==RESET?m.hotTile():m.tile());
        m.zone(RESET_X-60,21,120,50);
        MenuIcon.RESET.draw(g,RESET_X-40,46,25,ink);
        m.centeredControl("Reset",RESET_X+17,46,22,ink,70);
        step(MenuIcon.UNDO,UNDO,UNDO_X,ed.canUndo());
        step(MenuIcon.REDO,REDO,REDO_X,ed.canRedo());
    }
    private void step(MenuIcon icon,int id,int x,boolean enabled) {
        boolean over=enabled && hot==id;
        m.box(x-28,21,56,50,16,over?m.hotTile():m.tile());
        if(enabled) m.zone(x-28,21,56,50);
        g.setComposite(java.awt.AlphaComposite.SrcOver.derive(enabled?1f:.4f));
        icon.draw(g,x,46,27,over?m.text:m.secondary);
        g.setComposite(java.awt.AlphaComposite.SrcOver);
    }

    // ---- The swings on the left ----
    private void row(int cy,MenuIcon icon,String name,boolean own,boolean on,boolean over,int room) {
        if(on) m.chosen(LX,cy-ROW_H/2,LW,ROW_H,14);
        else if(over) m.box(LX,cy-ROW_H/2,LW,ROW_H,14,m.hotTile());
        m.zone(LX,cy-ROW_H/2,LW,ROW_H);
        icon.draw(g,LX+28,cy,26,on?accent:m.secondary);
        int ink=on || over?m.text:m.secondary;
        if(!own) { m.label(name,LX+56,cy,22,Menu.MEDIUM,ink,room); return; }
        var font=HudPaint.font(Menu.MEDIUM,22,name);
        HudPaint.text(g,font.deriveFont(22*Math.min(1,room/Math.max(1,HudPaint.width(g,font,name)))),name,ink,LX+56,cy);
    }
    private void list() {
        m.label("Styles",LX+4,128,20,Menu.SEMIBOLD,m.muted,LW);
        for(int i=0;i<STYLES;i++) row(styleY(i),styles.icons[i],styles.names[i],false,ed.style()==i,hot==i,LW-72);
        int count=ed.count(),shown=Math.min(SAVED,count-ed.offset);
        m.label("Saved",LX+4,652,20,Menu.SEMIBOLD,m.muted,LW-90);
        if(count>SAVED) {
            String part=(ed.offset+1)+"–"+(ed.offset+shown)+" / "+count;
            var font=Menu.MEDIUM.deriveFont(18f);
            HudPaint.text(g,font,part,m.muted,LX+LW-4-HudPaint.width(g,font,part),652);
        }
        for(int i=0;i<shown;i++) {
            var v=ed.entry(i);
            boolean on=ed.style()==v.style() && v.preset().equals(ed.active);
            row(savedY(i),styles.icons[v.style()],v.name(),true,on,hot==LOAD+i || hot==DELETE+i,LW-112);
            int x=LX+LW-26;
            m.zone(x-22,savedY(i)-22,44,44);
            MenuIcon.TRASH.draw(g,x,savedY(i),24,hot==DELETE+i?HudPaint.warning(m.light):m.muted);
        }
        if(count==0) m.label("Save your first swing",LX+4,690,20,Menu.REGULAR,m.muted,LW-8);
        m.box(LX,FIELD_Y-28,FIELD_W,56,16,ed.typing || hot==NAME?m.hotTile():m.tile());
        if(ed.typing) m.outline(LX,FIELD_Y-28,FIELD_W,56,16);
        m.zone(LX,FIELD_Y-28,FIELD_W,56);
        MenuIcon.KEYBOARD.draw(g,LX+30,FIELD_Y,26,ed.typing?accent:m.secondary);
        if(ed.name.isEmpty() && !ed.typing) m.label("Name",LX+58,FIELD_Y,22,Menu.MEDIUM,m.muted,FIELD_W-70);
        else {
            String name=ed.name+(ed.typing?"│":"");
            var font=HudPaint.font(Menu.MEDIUM,22,name);
            HudPaint.text(g,font.deriveFont(22*Math.min(1,(FIELD_W-74)/Math.max(1,HudPaint.width(g,font,name)))),name,m.text,LX+58,FIELD_Y);
        }
        m.box(ADD_X,FIELD_Y-28,ADD_W,56,16,hot==ADD?m.hotTile():m.tile());
        m.zone(ADD_X,FIELD_Y-28,ADD_W,56);
        MenuIcon.STAR.draw(g,ADD_X+ADD_W/2,FIELD_Y,28,ed.name.isBlank()?m.secondary:accent);
    }

    // ---- The swing in the middle ----
    private void playback() {
        m.box(PX,BAR-30,60,60,18,hot==PLAY?m.hotTile():m.tile());
        if(ed.paused) {
            g.setColor(new Color(accent));
            g.fill(new java.awt.Polygon(new int[]{PX+22,PX+22,PX+43},new int[]{BAR-13,BAR+13,BAR},3));
        } else for(int x:new int[]{PX+20,PX+34}) m.box(x,BAR-12,6,24,3,accent);
        m.box(LEFT,BAR-4,RIGHT-LEFT,8,4,m.light?0xced3e0:0x454547);
        String time=ed.style()==0?"—":String.format(Locale.ROOT,"%.2f",ed.seconds())+(Lang.cyrillic()?" с":" s");
        m.centeredControl(time,(RIGHT+PX+PW)/2+6,BAR,22,m.secondary,92);
    }
    private void frames() {
        boolean free=ed.free();
        if(!free) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.38f));
        m.segments(PX,FRAMES_Y,FRAMES_W,FRAMES,null,24,free?ed.frame:-1,free?hot-START:-1);
        if(free) {
            m.box(RX,FRAMES_Y-20,RW,40,20,m.tile());
            m.centeredControl("Shift: both frames",RX+RW/2,FRAMES_Y,19,m.secondary,RW-28);
        }
        var values=SwingEditor.values(ed.frame==0?ed.active.from():ed.active.to());
        for(int group=0;group<3;group++) {
            int x=groupX(group);
            m.zone(x,HEADINGS-18,200,36);
            GROUP_ICONS[group].draw(g,x+13,HEADINGS,24,m.secondary);
            m.label(GROUPS[group],x+36,HEADINGS,21,Menu.SEMIBOLD,m.secondary,220);
            for(int i=group*3;i<group*3+3;i++) {
                boolean changed=free && values[i]!=ed.original(i);
                slider(x,axisY(i),groupW(group),"XYZ".substring(i%3,i%3+1),String.format(Locale.ROOT,i>=6?"%.0f°":"%.2f",values[i]),
                        (values[i]/limit(i)+1)*.5,hot==SLIDER+i,free);
                if(!changed) continue;
                m.zone(x+20,axisY(i)-17,60,34);
                MenuIcon.RESET.draw(g,x+38,axisY(i),21,hot==ZERO+i?accent:m.muted);
            }
        }
        g.setComposite(java.awt.AlphaComposite.SrcOver);
        if(!free) m.label(ed.style()==0?"Minecraft controls the timing":"Vanilla and Combo use fixed poses",PX+FRAMES_W+24,FRAMES_Y,22,Menu.MEDIUM,m.secondary,PW-FRAMES_W-24);
    }
    /** The name and the value above the track. */
    private void slider(int x,int y,int w,String name,String value,double amount,boolean over,boolean on) {
        m.label(name,x+2,y,23,Menu.MEDIUM,m.text,w-110);
        m.box(x+w-88,y-17,88,34,17,over?m.hotTile():m.tile());
        m.centeredControl(value,x+w-44,y,20,on?m.gearColor(false):m.secondary,78);
        m.sliderTrack(x+4,x+w-4,y+TRACK,amount,over,10);
    }

    // ---- The curve on the right ----
    private void curveSide() {
        boolean free=ed.free(),timed=ed.style()!=0;
        if(!free) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.38f));
        m.zone(RX,BACK_Y-26,RW,52);
        MenuIcon.TURN.draw(g,RX+14,BACK_Y,28,hot==BACK?accent:m.secondary);
        m.label("Return",RX+42,BACK_Y,24,Menu.MEDIUM,m.text,RW-150);
        ed.returning.draw(g,RX+RW-40,BACK_Y,1,m.style);
        g.setComposite(java.awt.AlphaComposite.SrcOver.derive(timed?1f:.38f));
        slider(RX,DURATION_Y,RW,"Duration",String.format(Locale.ROOT,"%.2f×",ed.active.speed()),(ed.active.speed()-.5)/3.5,hot==DURATION,timed);
        g.setComposite(java.awt.AlphaComposite.SrcOver);
    }

    // ---- What moves: a small picture for the curve and round marks over it ----
    private record Curve(float x1,float y1,float x2,float y2,boolean back,boolean light,int accent,int over,boolean free)
            implements ToIntFunction<Graphics2D> {
        @Override public int applyAsInt(Graphics2D g) { paintCurve(g,this); return 0; }
    }
    private static PaintedTexture picture;
    private static Curve last;
    private static final Quads pen=new Quads();

    static void live(GuiGraphicsExtractor g,double opacity,Appearance style,int hover) {
        var ed=Panels.HANDS_3D.editor;
        ed.advance(hover);
        var p=ed.active;
        boolean light=style.light(),free=ed.free();
        int accent=style.visibleAccent()&0xffffff,over=ed.drag==POINT || ed.drag==POINT+1?ed.drag-POINT:hover==POINT || hover==POINT+1?hover-POINT:-1;
        if(last==null || last.x1!=p.x1() || last.y1!=p.y1() || last.x2!=p.x2() || last.y2!=p.y2() || last.back!=p.back()
                || last.light!=light || last.accent!=accent || last.over!=over || last.free!=free)
            last=new Curve(p.x1(),p.y1(),p.x2(),p.y2(),p.back(),light,accent,over,free);
        if(picture==null) picture=new PaintedTexture("swing_curve",RW,CH);
        picture.request(last,last);
        if(picture.ready()) WindowFrame.draw(picture.setup(),new Matrix3x2f(g.pose()).translate(RX,CY),0,RW,CH,RW,CH,22,(int)Math.round(255*opacity));
        if(!HudText.ready()) return;
        pen.clear();
        int ink=light?0x202129:0xffffff;
        float at=LEFT+ed.phase*(RIGHT-LEFT),room=hover==TIME || ed.drag==TIME?26:22;
        if(ed.style()!=0) {
            HudText.bar(pen,LEFT,Math.max(LEFT+8,at),BAR,8,Quads.fade(accent,1));
            HudText.bar(pen,at-room/2,at+room/2,BAR,room,Quads.fade(accent,1));
            HudText.bar(pen,at-room/4,at+room/4,BAR,room/2,Quads.fade(0xffffff,1));
        }
        // Where the swing is now. The picture of a point that is being dragged comes a moment later, so do the marks.
        if(free && picture.shown() instanceof Curve c) {
            float s=ed.phase,raw=way(p,s),value=Hands3d.bezier(raw,c.x1,c.y1,c.x2,c.y2),x=RX+GX+s*GW;
            HudText.column(pen,x,CY+GY,CY+GY+GH,2,Quads.fade(light?0x8d92a3:0x77777c,.55));
            float y=CY+GY+(1.5f-value)*GH/2;
            if(c.back) {
                HudText.bar(pen,x-8,x+8,y,16,Quads.fade(light?0x696b77:0xb9b9bd,1));
                HudText.bar(pen,x-5,x+5,y,10,Quads.fade(light?0xeceef6:0x222226,1));
            }
            float cx=RX+GX+raw*GW;
            HudText.bar(pen,cx-7,cx+7,y,14,Quads.fade(ink,1));
        }
        HudText.draw(g,pen.shape(),0,0,W,H,opacity);
    }
    /** Main thread, with the window or the mod. */
    static void release() {
        if(picture!=null) picture.release();
        picture=null;
        last=null;
    }

    private static void line(Graphics2D g,double x0,double y0,double x1,double y1) { g.draw(new Line2D.Double(x0,y0,x1,y1)); }
    private static void paintCurve(Graphics2D g,Curve c) {
        boolean light=c.light;
        g.setColor(new Color(light?0xeceef6:0x1b1b1d));
        g.fillRect(0,0,RW,CH);
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(light?0xdcdfea:0x28282b));
        for(int i=0;i<=8;i++) line(g,GX+GW*i/8.,GY,GX+GW*i/8.,GY+GH);
        for(int i=0;i<=8;i++) line(g,GX,GY+GH*i/8.,GX+GW,GY+GH*i/8.);
        // From where to where: solid at the start, dashed at the end.
        g.setStroke(new BasicStroke(1.6f));
        g.setColor(new Color(light?0xb4b9c9:0x55555a));
        line(g,GX,GY,GX,GY+GH);
        line(g,GX,cy(0),GX+GW,cy(0));
        g.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND,1,new float[]{6,6},0));
        line(g,GX+GW,GY,GX+GW,GY+GH);
        line(g,GX,cy(1),GX+GW,cy(1));
        if(!c.free) return;
        g.clipRect(6,6,RW-12,CH-12);
        if(c.back) {
            // There and back over the whole time, exactly what the item does.
            var trace=new Path2D.Double();
            for(int i=0;i<=160;i++) {
                float t=i/160f;
                double x=GX+t*GW,y=GY+(1.5-Hands3d.bezier(1-Math.abs(2*t-1),c.x1,c.y1,c.x2,c.y2))*GH/2;
                if(i==0) trace.moveTo(x,y); else trace.lineTo(x,y);
            }
            g.setColor(new Color(light?0x8d92a3:0x88888d));
            g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND,1,new float[]{8,7},0));
            g.draw(trace);
        }
        double ax=GX+c.x1*GW,ay=GY+(1.5-c.y1)*GH/2,bx=GX+c.x2*GW,by=GY+(1.5-c.y2)*GH/2,y0=GY+.75*GH,y1=GY+.25*GH;
        var path=new Path2D.Double();
        path.moveTo(GX,y0);
        path.curveTo(ax,ay,bx,by,GX+GW,y1);
        g.setColor(new Color(0x28000000|c.accent,true));
        g.setStroke(new BasicStroke(11,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setColor(new Color(c.accent));
        g.setStroke(new BasicStroke(4.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setClip(null);
        g.setColor(new Color(light?0x696b77:0xa5a5a5));
        g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        line(g,GX,y0,ax,ay);
        line(g,GX+GW,y1,bx,by);
        handle(g,ax,ay,c.over==0,c);
        handle(g,bx,by,c.over==1,c);
    }
    private static void handle(Graphics2D g,double x,double y,boolean over,Curve c) {
        double r=over?12:10;
        if(over) {
            g.setColor(new Color(0x38000000|c.accent,true));
            g.fill(new java.awt.geom.Ellipse2D.Double(x-19,y-19,38,38));
        }
        g.setColor(new Color(over?c.accent:c.light?0x202129:0xf2f2f4));
        g.fill(new java.awt.geom.Ellipse2D.Double(x-r,y-r,2*r,2*r));
        g.setColor(new Color(c.light?0xffffff:0x1b1b1d));
        g.fill(new java.awt.geom.Ellipse2D.Double(x-4,y-4,8,8));
    }
}
