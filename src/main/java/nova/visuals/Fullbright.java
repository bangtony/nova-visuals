package nova.visuals;

import java.util.Properties;
import net.minecraft.client.renderer.state.LightmapRenderState;

/** Light in the dark: the numbers behind the light map of the game are changed, the options of the game are not touched. */
final class Fullbright {
    static final String[] MODES={"Gamma","Night vision"};
    static final MenuIcon[] MODE_ICONS={MenuIcon.SUN,MenuIcon.EYE};
    static final int STAGE_H=MiniWorld.H, MODE_Y=Menu.STAGE_Y+STAGE_H+52, OPT_Y=MODE_Y+92, STRENGTH_Y=OPT_Y+78, HEIGHT=STRENGTH_Y+56;
    static final int MODE=8000, OPT=8010, TRACK=8020, LESS=8021, MORE=8022;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.FULLBRIGHT); }
    static volatile int mode; // 0=Gamma, 1=Night vision
    static volatile boolean noDarkness=true;
    static volatile int strength=100; // 25..150%

    private Fullbright() {}

    /** The game fills these numbers once per tick and draws the light map only then. */
    static void apply(LightmapRenderState state) {
        if (!effective() || !state.needsUpdate) return;
        if (ServerPolicy.limited(TrackerDialog.Widget.FULLBRIGHT) && state.darknessEffectScale>0) return;
        if (noDarkness && !ServerPolicy.limited(TrackerDialog.Widget.FULLBRIGHT)) state.darknessEffectScale=state.bossOverlayWorldDarkening=0;
        state.brightness=brightness(state.brightness);
        state.nightVisionEffectIntensity=nightVision(state.nightVisionEffectIntensity);
    }
    /** The slider of the game ends at 1, there the darkest caves are still almost black. */
    static float brightness(float now) { return mode==0?Math.max(now,.08f*strength):now; }
    static float nightVision(float now) { return mode==1?Math.max(now,Math.min(1.5f,.01f*strength)):now; }

    static boolean setStrength(int next) {
        next=Math.clamp(next,25,150);
        if (strength==next) return false;
        strength=next;
        return true;
    }

    static int hit(double x,double y) {
        if (Math.abs(y-MODE_Y)<=34 && x>=32 && x<728) return MODE+Menu.segmentAt(x,32,696,MODES.length);
        if (!ServerPolicy.limited(TrackerDialog.Widget.FULLBRIGHT) && Math.abs(y-OPT_Y)<=30 && x>=32 && x<=728) return OPT;
        if (Math.abs(y-STRENGTH_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        return -1;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setStrength(25+(int)Math.round(t*125));
    }

    static boolean adjust(int delta) { return setStrength(strength+delta*5); }

    static void reset() {
        mode=0;
        noDarkness=true;
        strength=100;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("fullbright","false"));
        mode=read(p,"fullbright.mode",0,0,MODES.length-1);
        noDarkness=Boolean.parseBoolean(p.getProperty("fullbright.noDarkness","true"));
        strength=read(p,"fullbright.strength",100,25,150);
    }

    static void save(Properties p) {
        p.setProperty("fullbright",Boolean.toString(enabled));
        p.setProperty("fullbright.mode",Integer.toString(mode));
        p.setProperty("fullbright.noDarkness",Boolean.toString(noDarkness));
        p.setProperty("fullbright.strength",Integer.toString(strength));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
