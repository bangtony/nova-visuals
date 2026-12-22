package nova.visuals;

import java.util.Properties;

/** Smooth UI animations for hotbar slot sliding and chat message slide-in. */
public final class SmoothUi {
    static final String[] CHIPS={"Smooth hotbar","Smooth chat"};
    static final String[] LABELS={"Hotbar speed","Chat speed","Chat slide"};
    static final int[] MIN={5,5,4};
    static final int[] MAX={40,35,40};
    static final int[] INIT={20,16,16};
    static final String[] UNITS={"",""," px"};

    static final int DIALOG_H=442, CHIP_Y=150;
    static final int CHIP=7300, TRACK=7310, LESS=7320, MORE=7330;

    static volatile boolean enabled;
    static volatile boolean hotbar=true, chat=true;
    static final int[] values=INIT.clone();

    private static float hotbarSlot=-1f;
    private static long lastHotbar, lastChat;
    private static float chatSlide;

    private SmoothUi() {}

    static int chipX(int i) { return 206+348*i; }
    static int rowY(int i) { return 242+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    public static boolean hotbarActive() { return enabled && hotbar; }
    public static boolean chatActive() { return enabled && chat; }

    public static int smoothHotbarX(int baseLeft,int targetSlot) {
        long now=System.nanoTime();
        if (hotbarSlot<0f || lastHotbar==0 || now-lastHotbar>1_000_000_000L) {
            hotbarSlot=targetSlot;
        } else {
            float dt=Math.clamp((now-lastHotbar)*1e-9f,0f,.1f);
            float alpha=(float)-Math.expm1(-dt*values[0]);
            hotbarSlot+=(targetSlot-hotbarSlot)*alpha;
            if (Math.abs(targetSlot-hotbarSlot)<0.002f) hotbarSlot=targetSlot;
        }
        lastHotbar=now;
        return baseLeft+Math.round(hotbarSlot*20f);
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

    static int hit(double x,double y) {
        if (Math.abs(y-CHIP_Y)<=30) {
            for (int i=0;i<CHIPS.length;i++) if (Math.abs(x-chipX(i))<168) return CHIP+i;
        }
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
