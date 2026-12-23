package nova.visuals;

import java.util.Properties;
import net.minecraft.client.renderer.state.LightmapRenderState;

/** Client-side fullbright overriding the lightmap state directly without touching options.txt. */
final class Fullbright {
    static final String[] MODES={"Gamma","Night vision"};
    static final String[] OPTIONS={"No darkness"};
    static final int HEIGHT=360, MODE_Y=148, OPT_Y=238, STRENGTH_Y=314;
    static final int MODE=8000, OPT=8010, TRACK=8020, LESS=8021, MORE=8022;

    static volatile boolean enabled;
    static volatile int mode; // 0=Gamma, 1=Night vision
    static volatile boolean noDarkness=true;
    static volatile int strength=100; // 25..150%
    private static boolean wasEnabled;

    private Fullbright() {}

    static void apply(LightmapRenderState state) {
        if (state==null) return;
        if (!enabled) {
            if (wasEnabled) {
                wasEnabled=false;
                state.needsUpdate=true;
            }
            return;
        }
        wasEnabled=true;
        float k=strength*0.01f;
        state.needsUpdate=true;
        if (noDarkness) {
            state.darknessEffectScale=0f;
            state.bossOverlayWorldDarkening=0f;
        }
        if (mode==1) {
            state.nightVisionEffectIntensity=Math.max(state.nightVisionEffectIntensity,Math.min(1f,k));
        } else {
            state.brightness=Math.max(state.brightness,k);
            state.blockFactor=Math.max(state.blockFactor,Math.min(1f,k));
            state.skyFactor=Math.max(state.skyFactor,Math.min(1f,k));
        }
    }

    static boolean setStrength(int next) {
        next=Math.clamp(next,25,150);
        if (strength==next) return false;
        strength=next;
        return true;
    }

    static int hit(double x,double y) {
        if (Math.abs(y-MODE_Y)<=30) {
            for (int i=0;i<MODES.length;i++) if (Math.abs(x-(206+348*i))<170) return MODE+i;
        }
        if (Math.abs(y-OPT_Y)<=30 && x>=32 && x<=728) return OPT;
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
