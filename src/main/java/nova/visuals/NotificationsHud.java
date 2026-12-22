package nova.visuals;

import java.awt.*;
import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Smooth animated toast notifications for module toggles and low armor warnings. */
public final class NotificationsHud {
    static final String[] CHIPS={"Modules","Low armor","Top corner"};
    static final String[] LABELS={"Duration","Max toasts","Scale"};
    static final int[] MIN={1,1,60};
    static final int[] MAX={8,6,150};
    static final int[] INIT={3,4,100};
    static final String[] UNITS={" s","","%"};

    static final int DIALOG_H=522, CHIP_Y=150, TEST_Y=460;
    static final int CHIP=7400, TEST=7405, TRACK=7410, LESS=7420, MORE=7430;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,false}; // 0=modules, 1=lowArmor, 2=topCorner
    static final int[] values=INIT.clone();

    private static final int CARD_W=272, CARD_H=54, GAP=8, MAX_SLOTS=6;
    private static final EquipmentSlot[] ARMOR_SLOTS={
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] SLOT_NAMES={"Helmet","Chestplate","Leggings","Boots"};

    private static final class Toast {
        final String title, subtitle;
        final int accent;
        final long durationNs;
        PaintedTexture card;
        Look look;
        // Zero until its picture is ready.
        long startNs;
        // The place in the stack. It glides when an older one leaves.
        float place=-1;
        Toast(String title,String subtitle,int accent,long durationNs) {
            this.title=title;
            this.subtitle=subtitle;
            this.accent=accent;
            this.durationNs=durationNs;
        }
    }
    private record Look(String title,String subtitle,int accent,boolean light) {}

    // Main thread only.
    private static final ArrayList<Toast> active=new ArrayList<>(MAX_SLOTS);
    private static final ArrayList<PaintedTexture> spare=new ArrayList<>(MAX_SLOTS);
    private static final boolean[] warnedArmor=new boolean[4];
    private static final long ARMOR_CHECK=250_000_000L;
    private static long armorAt,lastFrame;

    private NotificationsHud() {}

    static int chipX(int i) { return 148+232*i; }
    static int rowY(int i) { return 242+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    private static int accentColor() {
        return Minecraft.getInstance()==null?0xC989FA:HudSettings.style().visibleAccent();
    }

    public static void module(String name,boolean on) {
        if (!enabled || !chips[0]) return;
        int accent=on?accentColor():0x8a8f9e;
        push(name,on?"Enabled":"Disabled",accent);
    }

    public static void info(String title,String subtitle) {
        if (!enabled) return;
        push(title,subtitle,accentColor());
    }

    public static void testToast() {
        push("Nova Visuals","Notifications active",accentColor());
    }

    private static void push(String title,String subtitle,int accent) {
        while (active.size()>=values[1]) drop(0);
        active.add(new Toast(title,subtitle,accent,values[0]*1_000_000_000L));
        UiSounds.play(UiSounds.Kind.NOTIFY);
    }
    private static void drop(int index) {
        var card=active.remove(index).card;
        if (card!=null) spare.add(card);
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!enabled) {
            if (!active.isEmpty() || !spare.isEmpty()) resetRender();
            return;
        }
        long now=System.nanoTime();
        float dt=Math.clamp((now-lastFrame)*1e-9f,0f,.1f);
        lastFrame=now;
        if (chips[1] && now-armorAt>=ARMOR_CHECK) {
            armorAt=now;
            checkLowArmor();
        }
        for (int i=active.size()-1;i>=0;i--) {
            var t=active.get(i);
            if (t.startNs!=0 && now-t.startNs>=t.durationNs) drop(i);
        }
        if (active.isEmpty()) return;

        boolean light=HudSettings.style().light();
        int gw=g.guiWidth(), gh=g.guiHeight();
        float s=EnemyHud.unit(gw,gh)*values[2]/100f;
        boolean top=chips[2];
        float marginX=14f*s, marginY=14f*s;
        float stepY=(CARD_H+GAP)*s;
        marginY+=armorRoom(gw,gh,gw-marginX-CARD_W*s,top,marginY,CARD_H*s);
        var pose=g.pose();

        for (int i=0;i<active.size();i++) {
            var t=active.get(i);
            if (t.card==null) t.card=spare.isEmpty()?new PaintedTexture("notification",CARD_W,CARD_H):spare.removeLast();
            if (t.look==null || t.look.light!=light) t.look=new Look(t.title,t.subtitle,t.accent,light);
            var look=t.look;
            t.card.request(look,paper->paint(paper,look));
            if (t.startNs==0) {
                if (!t.card.shows(look)) continue;
                t.startNs=now;
            }
            t.place=t.place<0?i:t.place+(i-t.place)*(float)-Math.expm1(-dt*14f);
            float age=(now-t.startNs)*1e-9f;
            float total=t.durationNs*1e-9f;
            float in=Math.clamp(age/0.24f,0f,1f);
            float out=Math.clamp((total-age)/0.28f,0f,1f);
            float easeIn=1f-(1f-in)*(1f-in)*(1f-in);
            float easeOut=out*out*(3f-2f*out);
            float vis=Math.min(easeIn,easeOut);

            float slide=(1f-vis)*(CARD_W+24f)*s;
            float x=gw-marginX-CARD_W*s+slide;
            float y=top ? marginY+t.place*stepY : gh-marginY-CARD_H*s-t.place*stepY;
            int alpha=Math.clamp(Math.round(vis*255f),0,255);
            if (alpha<=2) continue;

            pose.pushMatrix();
            pose.translate(x,y).scale(s,s);
            t.card.draw(g,CARD_W,CARD_H,alpha);
            pose.popMatrix();
        }
    }

    private static void checkLowArmor() {
        var player=Minecraft.getInstance().player;
        if (player==null || player.isSpectator()) return;
        for (int i=0;i<ARMOR_SLOTS.length;i++) {
            ItemStack stack=player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                warnedArmor[i]=false;
                continue;
            }
            int pct=ArmorHud.durability(stack);
            if (pct<=20 && !warnedArmor[i]) {
                warnedArmor[i]=true;
                push("Low armor",SLOT_NAMES[i]+" at "+pct+"%",0xff5a65);
            } else if (pct>25) {
                warnedArmor[i]=false;
            }
        }
    }

    /** How far the stack moves so that the armor widget in the same corner stays readable. */
    private static float armorRoom(int gw,int gh,float left,boolean top,float margin,float card) {
        if (!HudSettings.armor() || Minecraft.getInstance().gui.screen()!=null) return 0;
        int count=ArmorHud.equipped();
        if (count==0) return 0;
        float s=ArmorHud.scale(gw,gh);
        if (ArmorHud.center(gw,s)+ArmorHud.W*.5f*s<=left) return 0;
        float from=ArmorHud.top(gh,s,0,count),to=from+ArmorHud.height(count)*s;
        // Only an armor widget that reaches into the first card moves the stack.
        if (top) return from<margin+card?to:0;
        return to>gh-margin-card?gh-from:0;
    }

    public static void resetRender() {
        while (!active.isEmpty()) drop(active.size()-1);
        for (var card:spare) card.release();
        spare.clear();
        for (int i=0;i<4;i++) warnedArmor[i]=false;
    }

    static int hit(double x,double y) {
        if (Math.abs(y-CHIP_Y)<=28) {
            for (int i=0;i<CHIPS.length;i++) if (Math.abs(x-chipX(i))<110) return CHIP+i;
        }
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        if (Math.abs(y-TEST_Y)<=32 && x>=230 && x<=530) return TEST;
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
        int step=i==2?5:1;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        chips[0]=true; chips[1]=true; chips[2]=false;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("notifications","false"));
        boolean[] def={true,true,false};
        for (int i=0;i<CHIPS.length;i++)
            chips[i]=Boolean.parseBoolean(p.getProperty("notifications.chip"+i,Boolean.toString(def[i])));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"notifications.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("notifications",Boolean.toString(enabled));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("notifications.chip"+i,Boolean.toString(chips[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("notifications.p"+i,Integer.toString(values[i]));
    }

    /** Artwork thread. */
    private static int paint(Graphics2D g,Look look) {
        boolean light=look.light;
        int accent=look.accent&0xffffff;
        g.setColor(new Color(light?0xeef4f6fb:0xe213141c,true));
        g.fillRoundRect(1,1,CARD_W-2,CARD_H-2,16,16);
        g.setColor(new Color(light?0x88c8cde0:0x6636384a,true));
        g.setStroke(new BasicStroke(1.2f));
        g.drawRoundRect(1,1,CARD_W-2,CARD_H-2,16,16);

        // Accent glow + left indicator bar
        g.setPaint(new RadialGradientPaint(14f,CARD_H*.5f,24f,new float[]{0f,1f},
                new Color[]{new Color(0x55000000|accent,true),new Color(accent,true)}));
        g.fillRoundRect(2,2,44,CARD_H-4,14,14);
        g.setColor(new Color(accent));
        g.fillRoundRect(10,12,4,CARD_H-24,4,4);

        g.setFont(Menu.SEMIBOLD.deriveFont(14.5f));
        g.setColor(new Color(light?0x1c1e2c:0xf4f5fa));
        g.drawString(look.title,24,24);
        g.setFont(Menu.REGULAR.deriveFont(12.5f));
        g.setColor(new Color(light?0x575b70:0x9ea3b8));
        g.drawString(look.subtitle,24,42);
        return 0;
    }
}
