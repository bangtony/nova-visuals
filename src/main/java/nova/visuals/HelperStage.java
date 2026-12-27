package nova.visuals;

import java.util.function.DoubleFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

/**
 * The stage in the windows of everything that sends a command by itself. The upper card shows what it waits for, with the
 * numbers from the window. Then the lower card writes the real command and sends it.
 */
final class HelperStage {
    /**
     * The level runs from the first number to the second one, both from 0 to 1, and the words tell its value.
     * The mark is where it starts the command, below 0 without one. With a key there is only the key.
     */
    record Trigger(MenuIcon icon,float from,float to,float mark,DoubleFunction<String> words,String key) {
        Trigger(MenuIcon icon,float from,float to,float mark,DoubleFunction<String> words) { this(icon,from,to,mark,words,null); }
        static Trigger key(String name) { return new Trigger(null,0,0,-1,null,name); }
    }
    private static final int H=WatermarkHud.H;
    private static final float S=1.3f,GAP=15,TEXT=17;
    private static final double RUN=1.9;
    private static final Quads pen=new Quads();
    private static long last;
    private static double time;
    private static int round;

    private HelperStage() {}

    /** Grows with every command. For a window with several of them. */
    static int round() { return System.nanoTime()-last>400_000_000L?0:round; }

    static void draw(GuiGraphicsExtractor g,double opacity,Appearance style,Trigger trigger,String command,boolean blocked) {
        draw(g,opacity,style,trigger,command,blocked,0);
    }
    /** The cards stand this much higher. */
    static void draw(GuiGraphicsExtractor g,double opacity,Appearance style,Trigger trigger,String command,boolean blocked,float lift) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            round=0;
        }
        time+=Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        if (!HudText.ready()) return;
        boolean empty=command.isBlank();
        double typing=Math.clamp(.045*command.length(),.35,1.3),start=RUN+.15,send=start+typing+.35,whole=send+2.1;
        if (time>=whole) {
            time-=whole;
            round++;
        }
        float top=Menu.STAGE_Y+Panel.STAGE_H*.5f-(H*S+GAP*.5f)-lift;
        if (trigger.key!=null) key(g,opacity,style,trigger.key,top);
        else level(g,opacity,style,trigger,top,send);
        line(g,opacity,style,empty?Lang.of("Write a command"):command,empty,blocked,top+H*S+GAP,start,typing,send,whole);
    }

    private static void level(GuiGraphicsExtractor g,double opacity,Appearance style,Trigger trigger,float top,double send) {
        int ink=HudPaint.ink(style.light()),accent=HudTag.accent(style);
        double way=time<RUN?HudText.smooth((float)(time/RUN)):1-HudText.smooth((float)Math.clamp((time-send-.35)/.9,0.,1.));
        float level=(float)(trigger.from+(trigger.to-trigger.from)*way),flash=(float)IconMotion.arch((time-RUN+.12)/.6);
        int w=340;
        var pose=card(g,w,top,opacity,1);
        String words=trigger.words.apply(level);
        float left=48,right=w-92;
        pen.clear();
        HudText.bar(pen,left,right,H*.5f,6,Quads.fade(ink,.14));
        if (level>.01f) HudText.bar(pen,left,left+(right-left)*level,H*.5f,6,Quads.fade(accent,.55),Quads.fade(accent,1));
        if (trigger.mark>=0) upright(left+(right-left)*trigger.mark,H*.5f,7+2*flash,2.2f,Quads.fade(ink,.95));
        HudText.put(pen,words,w-46-HudText.width(words,TEXT)*.5f,H*.5f,TEXT,Quads.fade(Wings.mix(ink,accent,flash),1));
        HudText.draw(g,pen.shape(),0,0,w,H,opacity);
        HudText.icons(g,new IconLayer.Icon[]{HudText.icon(trigger.icon,26,H*.5f,23*(1+.24f*flash),accent)},0,0,w,H,opacity);
        pose.popMatrix();
    }
    /** A thin upright line. */
    private static void upright(float x,float cy,float half,float thick,int color) {
        for (int i=0;i<=8;i++) HudText.bar(pen,x-thick*.5f,x+thick*.5f,cy-half+half*i/4f,thick,color);
    }
    private static void key(GuiGraphicsExtractor g,double opacity,Appearance style,String name,float top) {
        cap(g,opacity,style,name,top,0,(float)IconMotion.arch((time-RUN+.32)/.5));
    }
    /** A key of the keyboard, this far from the middle of the stage and pressed from 0 to 1. */
    static void cap(GuiGraphicsExtractor g,double opacity,Appearance style,String name,float top,float aside,float down) {
        int ink=HudPaint.ink(style.light()),accent=HudTag.accent(style);
        name=Lang.of(name);
        float size=19,wide=HudText.width(name,size);
        int w=TrackerGlass.Card.BAR.fit((int)Math.ceil(Math.max(wide+36,H+8)));
        var pose=card(g,w,top+5*down,opacity,1-.07f*down,aside);
        pen.clear();
        HudText.put(pen,name,(w-wide)*.5f,H*.5f-2,size,Quads.fade(Wings.mix(ink,accent,down),1));
        HudText.bar(pen,w*(.34f-.18f*down),w*(.66f+.18f*down),H-8,3,Quads.fade(accent,.45+.55*down));
        HudText.draw(g,pen.shape(),0,0,w,H,opacity);
        pose.popMatrix();
    }
    private static void line(GuiGraphicsExtractor g,double opacity,Appearance style,String command,boolean empty,boolean blocked,float top,
                             double start,double typing,double send,double whole) {
        boolean light=style.light();
        int ink=HudPaint.ink(light),accent=HudTag.accent(style),stop=HudPaint.warning(light);
        float size=TEXT,wide=HudText.width(command,size);
        final float most=400;
        if (wide>most) {
            size*=Math.max(.6f,most/wide);
            while (HudText.width(command,size)>most) command=command.substring(0,command.length()-1);
            wide=most;
        }
        int w=TrackerGlass.Card.BAR.fit((int)Math.ceil(Math.max(wide+74,230)));
        float gone=empty?0:(float)Math.clamp((time-send)/.26,0.,1.),
                done=empty?0:(float)(Math.clamp((time-send-.16)/.24,0.,1.)*Math.clamp((whole-.12-time)/.3,0.,1.)),
                pulse=empty?0:(float)IconMotion.arch((time-send+.08)/.5);
        // A command that may not go shakes its head.
        float shake=blocked?(float)(6*Math.sin((time-send)*38)*IconMotion.arch((time-send+.02)/.5)):0;
        var pose=card(g,w,top,opacity,1+(blocked?0:.035f*pulse),shake);
        pen.clear();
        int count=empty?command.length():(int)Math.round(command.length()*Math.clamp((time-start)/typing,0.,1.));
        float at=46,cy=H*.5f;
        if (gone<1) {
            float up=blocked?0:-13*gone*gone;
            int color=empty?HudPaint.dim(light):blocked?Wings.mix(ink,stop,Math.min(1,pulse*2)):ink;
            float end=HudText.put(pen,command.substring(0,count),at,cy+up,size,Quads.fade(color,1-gone));
            if (!empty && time>start-.45 && time<send && (count<command.length() || time%.5<.32)) upright(end+3,cy,7,2,Quads.fade(accent,1));
        }
        if (done>0) HudText.put(pen,Lang.of(blocked?"Blocked":"Sent"),at,cy+(1-done)*9,TEXT,Quads.fade(blocked?stop:accent,done));
        HudText.draw(g,pen.shape(),0,0,w,H,opacity);
        HudText.icons(g,new IconLayer.Icon[]{HudText.icon(blocked?MenuIcon.LOCK:MenuIcon.CHAT,25,cy,22*(1+.24f*pulse),blocked && (pulse>0 || done>0)?stop:accent)},
                0,0,w,H,opacity);
        pose.popMatrix();
    }
    private static Matrix3x2fStack card(GuiGraphicsExtractor g,int w,float top,double opacity,float zoom) { return card(g,w,top,opacity,zoom,0); }
    /** Glass in the middle of the stage. The pose is that of the card, whoever calls takes it back. */
    private static Matrix3x2fStack card(GuiGraphicsExtractor g,int w,float top,double opacity,float zoom,float aside) {
        var pose=g.pose();
        pose.pushMatrix();
        float s=S*zoom;
        pose.translate(TrackerDialog.W*.5f-w*.5f*s+aside,top+H*.5f*(S-s)).scale(s,s);
        g.nextStratum();
        TrackerGlass.card(pose,TrackerGlass.Card.BAR,null,w,opacity);
        g.nextStratum();
        return pose;
    }
}
