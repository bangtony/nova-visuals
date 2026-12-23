package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import static org.lwjgl.sdl.SDLScancode.*;

/** Smooth cinematic zoom with scroll adjustment and optional sensitivity scaling. */
final class Zoom {
    static final String[] OPTIONS={"Toggle mode","Scroll zoom","Scale look"};
    static final String[] LABELS={"Zoom level","Smooth speed"};
    static final int[] MIN={2,4};
    static final int[] MAX={10,30};
    static final int[] INIT={4,14};
    static final String[] UNITS={"x",""};

    static final MenuIcon[] OPT_ICONS={MenuIcon.SWITCH,MenuIcon.CURSOR,MenuIcon.SPEED};
    static final int STAGE_H=MiniWorld.H, OPT_Y=Menu.STAGE_Y+STAGE_H+66, KEY_Y=OPT_Y+276, HEIGHT=KEY_Y+60;
    static final int OPT=8100, TRACK=8110, LESS=8120, MORE=8130, KEY=8140;

    static volatile boolean enabled;
    static final boolean[] options={false,true,true}; // 0=toggle, 1=scroll, 2=scaleLook
    static final int[] values=INIT.clone();
    static volatile int keyCode=SDL_SCANCODE_C;
    static volatile boolean listening;

    private static boolean active;
    private static double scrollOffset;
    private static final Lens lens=new Lens();

    /** How much of the usual angle one sees. It runs after the wanted part, in the world and on the stage of the window. */
    static final class Lens {
        float part=1;
        private long last;
        float follow(double level,long now) {
            float dt=last==0?0:Math.clamp((now-last)*1e-9f,0f,.1f),to=(float)(1/level);
            last=now;
            part+=(to-part)*(float)-Math.expm1(-dt*values[1]);
            if (Math.abs(to-part)<.0005f) part=to;
            return part;
        }
    }

    private Zoom() {}

    static int rowY(int i) { return OPT_Y+110+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    /** Every tick. The game does not hear a key that is let go in another window or on a screen. */
    static void tick(Minecraft game) {
        if (active && !options[0] && (game.gui.screen()!=null || !game.isWindowActive() || !InputConstants.isKeyDown(keyCode))) active=false;
    }

    static String keyLabel() {
        if (listening) return "Press key...";
        return ShortcutDialog.key(keyCode);
    }

    static boolean key(long window,int action,KeyEvent event) {
        if (listening) {
            if (action==InputConstants.PRESS) {
                if (event.key()!=InputConstants.KEY_ESCAPE) {
                    keyCode=event.key();
                    HudSettings.save();
                }
                listening=false;
            }
            return true;
        }
        if (!enabled || event.key()!=keyCode) return false;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.gui.screen()!=null || mc.gui.overlay()!=null) {
            if (action==InputConstants.RELEASE) active=false;
            return false;
        }
        if (options[0]) {
            if (action==InputConstants.PRESS) {
                active=!active;
                if (active) scrollOffset=0;
            }
        } else {
            if (action==InputConstants.PRESS) {
                if (!active) scrollOffset=0;
                active=true;
            } else if (action==InputConstants.RELEASE) {
                active=false;
            }
        }
        return true;
    }

    static boolean scroll(double vertical) {
        if (!enabled || !active || !options[1] || vertical==0) return false;
        var mc=Minecraft.getInstance();
        if (mc.gui.screen()!=null) return false;
        scrollOffset=Math.clamp(scrollOffset+vertical*0.6,-values[0]+1.3,12.0);
        return true;
    }

    static float fov(float vanillaFov) {
        if (!enabled) {
            lens.part=1;
            active=false;
            return vanillaFov;
        }
        return vanillaFov*lens.follow(active?Math.max(1.2,values[0]+scrollOffset):1,System.nanoTime());
    }

    static float sensitivityScale() {
        return enabled && options[2] && lens.part<.99f?Math.max(.12f,lens.part):1;
    }

    static void release() {
        active=false;
        listening=false;
        scrollOffset=0;
        lens.part=1;
    }

    static int hit(double x,double y) {
        int opt=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (opt>=0) return OPT+opt;
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        if (Math.abs(y-KEY_Y)<=32 && x>=TrackerDialog.EDIT_X && x<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W) return KEY;
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        return set(i,values[i]+delta);
    }

    static void reset() {
        options[0]=false; options[1]=true; options[2]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
        keyCode=SDL_SCANCODE_C;
        listening=false;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("zoom","false"));
        boolean[] def={false,true,true};
        for (int i=0;i<OPTIONS.length;i++)
            options[i]=Boolean.parseBoolean(p.getProperty("zoom.opt"+i,Boolean.toString(def[i])));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"zoom.p"+i,INIT[i],MIN[i],MAX[i]);
        keyCode=read(p,"zoom.key",SDL_SCANCODE_C,1,512);
    }

    static void save(Properties p) {
        p.setProperty("zoom",Boolean.toString(enabled));
        for (int i=0;i<OPTIONS.length;i++) p.setProperty("zoom.opt"+i,Boolean.toString(options[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("zoom.p"+i,Integer.toString(values[i]));
        p.setProperty("zoom.key",Integer.toString(keyCode));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
