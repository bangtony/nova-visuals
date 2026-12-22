package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import static org.lwjgl.sdl.SDLKeycode.*;
import static org.lwjgl.sdl.SDLScancode.*;

public final class MenuKey {
    private static MenuShortcut shortcut;
    private static boolean chordDown;
    // SDL reports the modifier snapshot at the instant of the press. Reading
    // these later from the keyboard can miss a fast chord between two frames.
    private static final int[] MODIFIERS={SDL_KMOD_LCTRL,SDL_KMOD_LSHIFT,SDL_KMOD_LALT,SDL_KMOD_LGUI,
            SDL_KMOD_RCTRL,SDL_KMOD_RSHIFT,SDL_KMOD_RALT,SDL_KMOD_RGUI};

    private MenuKey() {}

    private static Path config() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/nova-visuals-shortcut.properties");
    }

    private static MenuShortcut binding() {
        if (shortcut==null) shortcut=MenuShortcut.load(config());
        return shortcut;
    }

    public static List<Integer> current() { return binding().keys(); }

    static boolean isColorInput(int key) {
        return (key>=SDL_SCANCODE_A && key<=SDL_SCANCODE_F)
                || (key>=SDL_SCANCODE_1 && key<=SDL_SCANCODE_0)
                || (key>=SDL_SCANCODE_KP_1 && key<=SDL_SCANCODE_KP_0)
                || key==SDL_SCANCODE_BACKSPACE || key==SDL_SCANCODE_DELETE;
    }

    public static boolean save(List<Integer> keys) {
        try {
            var next=new MenuShortcut(keys);
            next.save(config());
            shortcut=next;
            chordDown=false;
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("[Nova Visuals] Cannot save menu shortcut: "+ex);
            return false;
        }
    }

    public static boolean handle(long window, int action, KeyEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc==null || mc.gui==null) return false;
        if (window != 0 && window != mc.getWindow().handle()) return false;
        int key=event.key();
        if (action==InputConstants.RELEASE && chordDown && shortcut.keys().contains(key)) chordDown=false;
        if (mc.gui.overlay() != null) return false;
        Screen current = mc.gui.screen();
        if (current instanceof NovaScreen menu) {
            if (menu.blocksShortcut(key)) return false;
        } else if (!(current instanceof TitleScreen || current instanceof PauseScreen
                || (current==null && mc.level!=null))) {
            return false;
        }
        if (action!=InputConstants.PRESS || !binding().matches(key,other ->
                other>=SDL_SCANCODE_LCTRL && other<=SDL_SCANCODE_RGUI
                        ? (event.modifiers()&MODIFIERS[other-SDL_SCANCODE_LCTRL])!=0
                        : InputConstants.isKeyDown(other)))
            return current instanceof NovaScreen menu && menu.captureShortcut(key,action);

        // SDL can report all keys as down before dispatching the first press
        // from a batch. Toggle once until a member of the chord is released.
        if (chordDown) return true;
        chordDown=shortcut.keys().size()>1;
        if (current instanceof NovaScreen) current.onClose();
        else mc.gui.setScreen(new NovaScreen(current));
        return true;
    }
}

