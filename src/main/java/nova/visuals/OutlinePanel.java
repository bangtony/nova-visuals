package nova.visuals;

import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;

final class OutlinePanel {
    enum Mode {
        OUTLINE("Outline"), STARS("Stars"), PLASMA("Plasma"), NEBULA("Nebula"), COBWEB("Cobweb"),
        RIPPLE("Ripple"), HEX("Hex"), AURORA("Aurora"), BOLT("Bolt"), MATRIX("Matrix");

        final String label;
        Mode(String label) { this.label=label; }
    }
    enum Param {
        WIDTH("Line width",50,300), FILL("Fill strength",0,150), SPEED("Effect speed",0,300),
        FOLLOW("Follow speed",25,300);

        final int min,max;
        final String label,key;
        int value=100;
        Param(String label,int min,int max) {
            this.label=label;
            this.min=min;
            this.max=max;
            key="blockOutline."+name().toLowerCase(Locale.ROOT);
        }
        boolean set(int next) {
            int previous=value;
            value=Math.clamp(next,min,max);
            return value!=previous;
        }
    }
    static final Mode[] MODES=Mode.values();
    static final Param[] PARAMS=Param.values();
    static Mode mode=Mode.OUTLINE;
    static boolean smooth=true;
    static final int HEIGHT=884, TOP=116, TILE_W=130, TILE_H=154, COLOR_Y=490, FOLLOW_Y=774;
    static final int STYLE=4000, TRACK=4010, LESS=4020, MORE=4030, SMOOTH=4040;
    static int center(int i) { return 96+142*(i%5); }
    static int top(int i) { return TOP+164*(i/5); }
    static int rowY(int i) { return i==Param.FOLLOW.ordinal()?FOLLOW_Y+62:574+60*i; }

    static void load(Properties p) {
        smooth=Boolean.parseBoolean(p.getProperty("blockOutline.smooth","true"));
        try { mode=Mode.valueOf(p.getProperty("blockOutline.mode","OUTLINE")); }
        catch (IllegalArgumentException e) { mode=Mode.OUTLINE; }
        for (var param:PARAMS) {
            try { param.set(Integer.parseInt(p.getProperty(param.key,"100"))); }
            catch (NumberFormatException e) { param.set(100); }
        }
    }
    static void save(Properties p) {
        p.setProperty("blockOutline.smooth",Boolean.toString(smooth));
        p.setProperty("blockOutline.mode",mode.name());
        for (var param:PARAMS) p.setProperty(param.key,Integer.toString(param.value));
    }

    static int hit(double x,double y) {
        for (int i=0;i<MODES.length;i++)
            if (y>=top(i) && y<top(i)+TILE_H && Math.abs(x-center(i))<TILE_W/2) return STYLE+i;
        if (Math.abs(y-FOLLOW_Y)<29 && x>=32 && x<=728) return SMOOTH;
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
        }
        for (int i=0;i<PARAMS.length;i++) {
            if (Math.abs(y-rowY(i))>28) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }
    static boolean track(int id) { return id>=TRACK && id<TRACK+PARAMS.length; }
    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=PARAMS.length) return false;
        var p=PARAMS[i];
        return p.set(p.value+delta*5);
    }
    static boolean drag(int id,double x) {
        var p=PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0,1);
        return p.set(p.min+(int)Math.round(t*(p.max-p.min)));
    }

    // The menu and the world share the clock, even while the game is paused.
    private static long last;
    private static double cycle;
    static int phase() {
        long now=System.nanoTime();
        cycle=(cycle+Math.clamp((now-last)*1e-9,0.,.1)*Param.SPEED.value/1600.)%1.;
        last=now;
        return (int)(cycle*4096);
    }
    // The stock GUI and world batches both carry two UV floats. Use their integer
    // parts for a 12-bit clock and mode, leaving room for block-local coordinates.
    static int u(int phase) { return (phase>>6)*4; }
    static int v(int phase,int mode) { return ((phase&63)*16+mode)*4; }
    static void previews(GuiGraphicsExtractor g,int alpha,int color) {
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        int phase=phase(), u=u(phase);
        for (int i=0;i<MODES.length;i++) {
            int x=center(i)-44,y=top(i)+16,v=v(phase,i);
            gui.addGuiElement(new BlitRenderState(BlockOutline.PREVIEW,TextureSetup.noTexture(),pose,
                    x,y,x+88,y+88,u,u+1,v+1,v,(alpha*Param.FILL.value/150)<<24|color,null));
        }
    }
    private OutlinePanel() {}
}
