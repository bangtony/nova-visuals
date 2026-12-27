package nova.visuals;

import java.util.Properties;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static org.lwjgl.sdl.SDLScancode.*;

/** Radial wheel and hotkey settings for player emotes (Studio -> Emotes). */
final class EmotePanel extends Panel {
    static final int MODE_HOLD=0,MODE_TOGGLE=1;
    static final int OPT_AUDIO=0,OPT_HIDE_HUD=1,OPT_CANCEL_MOVE=2;

    final Choice wheelMode=add(new Choice("wheelMode",names("Hold","Toggle"),
            icons(MenuIcon.HANDS,MenuIcon.SWITCH),MODE_HOLD));
    final Choice slotCount=add(new Choice("slotsCount",names("3 slots","4 slots","6 slots","8 slots"),null,1));
    final Options playback=add(new Options("playback",names("Audio","Hide HUD","Cancel on move"),
            icons(MenuIcon.SPEAKER,MenuIcon.EYE_OFF,MenuIcon.WALK),true,true,false));
    final Slider volume=add(new Slider("volume","Volume","%",0,100,75,5));
    final Slider size=add(new Slider("size","Wheel size","%",70,130,100,5));
    final Key wheelKeyPart=add(new Key("wheelKey","Emote wheel",SDL_SCANCODE_G));
    final Action openAction=add(new Action("Open wheel",MenuIcon.EMOTE,MenuIcon.OPEN,()->"Open",this::openFromMenu));
    final Action resetSlots=add(new Action("Reset slots",MenuIcon.RESET,MenuIcon.RESET,()->"Reset",this::restoreSlots));

    private final int[] assigned=EmoteWheel.DEFAULT_SLOTS.clone();

    EmotePanel() {
        super("emotes","Emotes",MenuIcon.EMOTE,
                "Radial wheel for 3D player emotes with camera dolly, audio and customizable slots.",
                "emotes emote wheel animation radial menu cigar terminator johnny cage middle finger эмоции эмоция колесо анимации сигара терминатор джонни кейдж");
        enabled=true;
    }

    boolean holdMode() { return wheelMode.value==MODE_HOLD; }
    int slotCount() { return EmoteWheel.SLOT_COUNTS[Math.clamp(slotCount.value,0,EmoteWheel.SLOT_COUNTS.length-1)]; }
    boolean audio() { return playback.on(OPT_AUDIO); }
    boolean hideHud() { return playback.on(OPT_HIDE_HUD); }
    boolean cancelOnMove() { return playback.on(OPT_CANCEL_MOVE); }
    float volume() { return volume.value*.01f; }
    float wheelScale() { return size.value*.01f; }
    int wheelKey() { return wheelKeyPart.code; }
    int[] slots() { return assigned; }
    int slot(int index) { return index>=0 && index<assigned.length?assigned[index]:EmoteWheel.NONE; }

    void cycleSlot(int index) {
        if (index<0 || index>=assigned.length) return;
        assigned[index]=(assigned[index]+1)%EmoteWheel.EMOTE_COUNT;
        EmoteWheel.markDirty();
        HudSettings.save();
    }

    /** What lies on this place of the wheel from now on. */
    void assign(int index,int emote) {
        if (index<0 || index>=assigned.length || assigned[index]==emote) return;
        assigned[index]=emote;
        EmoteWheel.markDirty();
        HudSettings.save();
    }

    private void openFromMenu() {
        EmoteWheel.open(false);
    }

    void restoreSlots() {
        System.arraycopy(EmoteWheel.DEFAULT_SLOTS,0,assigned,0,assigned.length);
        EmoteWheel.markDirty();
        HudSettings.save();
    }

    @Override void changed() { EmoteWheel.markDirty(); }
    @Override void switched() {
        if (!enabled) {
            EmoteWheel.close();
            Emotes.stop();
        }
    }
    @Override void restored() {
        System.arraycopy(EmoteWheel.DEFAULT_SLOTS,0,assigned,0,assigned.length);
        EmoteWheel.markDirty();
    }
    @Override void loaded(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty(id,"true"));
        for (int i=0;i<assigned.length;i++) {
            assigned[i]=number(p,id+".slot."+i,EmoteWheel.DEFAULT_SLOTS[i],0,EmoteWheel.EMOTE_COUNT-1);
        }
        EmoteWheel.markDirty();
    }
    @Override void saved(Properties p) {
        for (int i=0;i<assigned.length;i++) p.setProperty(id+".slot."+i,Integer.toString(assigned[i]));
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        EmoteWheel.preview(g,opacity,style);
    }
    @Override void previewClosed() { EmoteWheel.previewClosed(); }
}
