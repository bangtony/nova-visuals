package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Smooth UI animations for hotbar slot sliding and chat message slide-in. */
public final class SmoothUi {
    static final String[] CHIPS={"Smooth hotbar","Smooth chat"};
    static final String[] LABELS={"Hotbar speed","Chat speed","Chat slide"};
    static final int[] MIN={5,5,4};
    static final int[] MAX={40,35,40};
    static final int[] INIT={20,16,16};
    static final String[] UNITS={"",""," px"};

    /** Two live tiles, each with its own switch. */
    static final int TILE_Y=112, TILE_H=206, ART_H=138, TILE_W=342, DIALOG_H=552;
    static final int CHIP=7300, TRACK=7310, LESS=7320, MORE=7330;

    static volatile boolean enabled;
    static volatile boolean hotbar=true, chat=true;
    static final int[] values=INIT.clone();

    private static float hotbarSlot=-1f;
    private static long lastHotbar, lastChat;
    private static float chatSlide;

    private SmoothUi() {}

    static int tileX(int i) { return 32+354*i; }
    static int rowY(int i) { return 368+64*i; }
    static boolean on(int i) { return i==0?hotbar:chat; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    public static boolean hotbarActive() { return enabled && hotbar; }
    public static boolean chatActive() { return enabled && chat; }

    public static int smoothHotbarX(int baseLeft,int targetSlot) { return baseLeft+Math.round(place(targetSlot,values[0])*20f); }
    /** Where the choice of the hotbar is on its way to this slot, in slots. */
    static float place(int targetSlot,int speed) {
        long now=System.nanoTime();
        if (hotbarSlot<0f || lastHotbar==0 || now-lastHotbar>1_000_000_000L) {
            hotbarSlot=targetSlot;
        } else {
            float dt=Math.clamp((now-lastHotbar)*1e-9f,0f,.1f);
            float alpha=(float)-Math.expm1(-dt*speed);
            hotbarSlot+=(targetSlot-hotbarSlot)*alpha;
            if (Math.abs(targetSlot-hotbarSlot)<0.002f) hotbarSlot=targetSlot;
        }
        lastHotbar=now;
        return hotbarSlot;
    }

    public static void onChatMessage() {
        if (!chatActive()) return;
        chatSlide=1f;
        lastChat=System.nanoTime();
    }

    public static float chatOffsetY() {
        if (!chatActive() || chatSlide<=0.001f) return 0f;
        long now=System.nanoTime();
        float dt=lastChat==0?0f:Math.clamp((now-lastChat)*1e-9f,0f,.1f);
        lastChat=now;
        chatSlide*=(float)Math.exp(-dt*values[1]);
        if (chatSlide<0.002f) chatSlide=0f;
        return chatSlide*values[2];
    }

    private static final Identifier HOTBAR=Identifier.withDefaultNamespace("hud/hotbar"),
            SELECTION=Identifier.withDefaultNamespace("hud/hotbar_selection");
    private static final int[] SLOTS={0,3,4,8,6,2};
    private static final String[] LINES={"<Nova> Smooth, right?","Steve joined the game","<Alex> gg","<Steve> One more round?","Alex joined the game","<Nova> Let's go!"};
    private static final int CHAT_ROWS=5;
    private static long shown,turned,said;
    private static int turn,line;
    private static float place,rise;
    /** The game's own hotbar and chat, moving with the chosen speeds. */
    static void preview(GuiGraphicsExtractor g,double opacity) {
        long now=System.nanoTime();
        float dt=Math.clamp((now-shown)*1e-9f,0f,.1f);
        shown=now;
        if (now-turned>950_000_000L) { turned=now; turn++; }
        if (now-said>1_500_000_000L) { said=now; line++; rise=1; }
        int slot=SLOTS[turn%SLOTS.length];
        place=hotbar?place+(slot-place)*(float)-Math.expm1(-dt*values[0]):slot;
        rise=chat?rise*(float)Math.exp(-dt*values[1]):0;

        int alpha=(int)Math.round(255*opacity);
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        float s=1.68f;
        pose.translate(tileX(0)+TILE_W*.5f-91*s,TILE_Y+ART_H*.5f-11*s).scale(s,s);
        g.blitSprite(RenderPipelines.GUI_TEXTURED,HOTBAR,0,0,182,22,alpha<<24|0xffffff);
        pose.translate(place*20,0);
        g.blitSprite(RenderPipelines.GUI_TEXTURED,SELECTION,-1,-1,24,23,alpha<<24|0xffffff);
        pose.popMatrix();

        int left=tileX(1);
        g.enableScissor(left+16,TILE_Y+14,left+TILE_W-16,TILE_Y+ART_H-8);
        pose.pushMatrix();
        s=1.9f;
        pose.translate(left+20,TILE_Y+ART_H-14+rise*values[2]*s).scale(s,s);
        var font=Minecraft.getInstance().font;
        for (int i=0;i<CHAT_ROWS;i++) {
            int at=-9*(i+1);
            g.fill(-2,at,160,at+9,alpha/2<<24);
            g.text(font,LINES[Math.floorMod(line-i,LINES.length)],0,at+1,alpha<<24|0xffffff);
        }
        pose.popMatrix();
        g.disableScissor();
    }

    static int hit(double x,double y) {
        if (y>=TILE_Y && y<TILE_Y+TILE_H)
            for (int i=0;i<CHIPS.length;i++) if (x>=tileX(i) && x<tileX(i)+TILE_W) return CHIP+i;
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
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

    static void toggle(int i) {
        if (i==0) hotbar=!hotbar;
        else if (i==1) chat=!chat;
    }

    static void reset() {
        hotbar=true;
        chat=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("smoothUi","false"));
        hotbar=Boolean.parseBoolean(p.getProperty("smoothUi.hotbar","true"));
        chat=Boolean.parseBoolean(p.getProperty("smoothUi.chat","true"));
        for (int i=0;i<LABELS.length;i++) values[i]=read(p,"smoothUi.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("smoothUi",Boolean.toString(enabled));
        p.setProperty("smoothUi.hotbar",Boolean.toString(hotbar));
        p.setProperty("smoothUi.chat",Boolean.toString(chat));
        for (int i=0;i<LABELS.length;i++) p.setProperty("smoothUi.p"+i,Integer.toString(values[i]));
    }
}
