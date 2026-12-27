package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Properties;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import static org.lwjgl.sdl.SDLScancode.*;

/** Free third-person camera look without rotating the player body. */
final class Freelook {
    static final String[] OPTIONS={"Toggle mode","Auto F5","Clamp pitch"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.SWITCH,MenuIcon.PERSON,MenuIcon.EXPAND};
    static final int STAGE_H=MiniWorld.H, OPT_Y=Menu.STAGE_Y+STAGE_H+66, KEY_Y=OPT_Y+124, HEIGHT=KEY_Y+60;
    static final int OPT=8200, KEY=8210;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.FREELOOK); }
    static final boolean[] options={false,true,true}; // 0=toggle, 1=autoF5, 2=clampPitch
    static volatile int keyCode=SDL_SCANCODE_LALT;
    static volatile boolean listening;

    private static boolean active;
    private static float camYaw, camPitch;
    private static CameraType savedType;

    private Freelook() {}

    static boolean active() { return effective() && active; }

    /** Every tick. The game does not hear a key that is let go in another window or on a screen. */
    static void tick(Minecraft game) {
        if (active && (!effective() || game.player==null || !options[0]
                && (game.gui.screen()!=null || !game.isWindowActive() || !InputConstants.isKeyDown(keyCode)))) stop(game);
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
        if (!effective() || event.key()!=keyCode) return false;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.gui.screen()!=null || mc.gui.overlay()!=null) {
            if (action==InputConstants.RELEASE) stop(mc);
            return false;
        }
        if (options[0]) {
            if (action==InputConstants.PRESS) {
                if (active) stop(mc);
                else begin(mc);
            }
        } else {
            if (action==InputConstants.PRESS && !active) begin(mc);
            else if (action==InputConstants.RELEASE && active) stop(mc);
        }
        return true;
    }

    private static void begin(Minecraft mc) {
        if (mc.player==null) return;
        camYaw=mc.player.getYRot();
        camPitch=mc.player.getXRot();
        active=true;
        if (options[1] && mc.options.getCameraType().isFirstPerson()) {
            savedType=mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    private static void stop(Minecraft mc) {
        active=false;
        if (savedType!=null && mc!=null && mc.options!=null) {
            mc.options.setCameraType(savedType);
        }
        savedType=null;
    }

    /** The mouse turns the camera instead of the player. One step of the mouse is as large as in the game. */
    static boolean turn(double dyaw,double dpitch) {
        if (!active()) return false;
        camYaw+=(float)(dyaw*.15);
        camPitch+=(float)(dpitch*.15);
        if (options[2]) camPitch=Math.clamp(camPitch,-90f,90f);
        return true;
    }

    static float yaw(float vanillaYaw) {
        if (!active()) return vanillaYaw;
        var mc=Minecraft.getInstance();
        return mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT?camYaw+180f:camYaw;
    }

    static float pitch(float vanillaPitch) {
        if (!active()) return vanillaPitch;
        var mc=Minecraft.getInstance();
        return mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT?-camPitch:camPitch;
    }

    static void release() {
        stop(Minecraft.getInstance());
        listening=false;
    }

    static int hit(double x,double y) {
        int opt=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (opt>=0) return OPT+opt;
        if (Math.abs(y-KEY_Y)<=32 && x>=TrackerDialog.EDIT_X && x<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W) return KEY;
        return -1;
    }

    static void reset() {
        options[0]=false; options[1]=true; options[2]=true;
        keyCode=SDL_SCANCODE_LALT;
        listening=false;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("freelook","false"));
        boolean[] def={false,true,true};
        for (int i=0;i<OPTIONS.length;i++)
            options[i]=Boolean.parseBoolean(p.getProperty("freelook.opt"+i,Boolean.toString(def[i])));
        keyCode=read(p,"freelook.key",SDL_SCANCODE_LALT,1,512);
    }

    static void save(Properties p) {
        p.setProperty("freelook",Boolean.toString(enabled));
        for (int i=0;i<OPTIONS.length;i++) p.setProperty("freelook.opt"+i,Boolean.toString(options[i]));
        p.setProperty("freelook.key",Integer.toString(keyCode));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
