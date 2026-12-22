package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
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
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","notifications_atlas");
    private static final EquipmentSlot[] ARMOR_SLOTS={
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] SLOT_NAMES={"Helmet","Chestplate","Leggings","Boots"};

    private static final class Toast {
        final String title, subtitle;
        final int accent;
        final long startNs, durationNs;
        Toast(String title,String subtitle,int accent,long startNs,long durationNs) {
            this.title=title;
            this.subtitle=subtitle;
            this.accent=accent;
            this.startNs=startNs;
            this.durationNs=durationNs;
        }
    }

    private static final ArrayDeque<Toast> active=new ArrayDeque<>(MAX_SLOTS);
    private static final boolean[] warnedArmor=new boolean[4];
    private static int armorTick;
    private static ToastAtlas atlas;
    private static String lastAtlasKey="";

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

    private static synchronized void push(String title,String subtitle,int accent) {
        long now=System.nanoTime();
        long dur=values[0]*1_000_000_000L;
        int limit=values[1];
        while (active.size()>=limit) active.removeFirst();
        active.addLast(new Toast(title,subtitle,accent,now,dur));
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!enabled) return;
        if (chips[1] && ++armorTick>=20) {
            armorTick=0;
            checkLowArmor();
        }
        long now=System.nanoTime();
        Toast[] list;
        synchronized (NotificationsHud.class) {
            active.removeIf(t -> now-t.startNs>=t.durationNs);
            if (active.isEmpty()) return;
            list=active.toArray(Toast[]::new);
        }

        boolean light=HudSettings.style().light();
        var keyBuilder=new StringBuilder(128).append(light?'L':'D');
        for (var t:list) keyBuilder.append('|').append(t.title).append(':').append(t.subtitle).append(':').append(t.accent);
        String key=keyBuilder.toString();
        if (atlas==null) atlas=new ToastAtlas();
        if (!key.equals(lastAtlasKey)) {
            atlas.repaint(list,light);
            lastAtlasKey=key;
        }

        int gw=g.guiWidth(), gh=g.guiHeight();
        float s=EnemyHud.unit(gw,gh)*values[2]/100f;
        boolean top=chips[2];
        float marginX=14f*s, marginY=14f*s;
        float stepY=(CARD_H+GAP)*s;
        var pose=g.pose();

        for (int i=0;i<list.length;i++) {
            var t=list[i];
            float age=(now-t.startNs)*1e-9f;
            float total=t.durationNs*1e-9f;
            float in=Math.clamp(age/0.24f,0f,1f);
            float out=Math.clamp((total-age)/0.28f,0f,1f);
            float easeIn=1f-(1f-in)*(1f-in)*(1f-in);
            float easeOut=out*out*(3f-2f*out);
            float vis=Math.min(easeIn,easeOut);

            float slide=(1f-vis)*(CARD_W+24f)*s;
            float x=gw-marginX-CARD_W*s+slide;
            float y=top ? marginY+i*stepY : gh-marginY-CARD_H*s-i*stepY;
            int alpha=Math.clamp(Math.round(vis*255f),0,255);
            if (alpha<=2) continue;

            pose.pushMatrix();
            pose.translate(x,y).scale(s,s);
            g.blit(TrackerPipelines.text,ID,0,0,0,i*CARD_H,CARD_W,CARD_H,CARD_W,CARD_H,CARD_W,CARD_H*MAX_SLOTS,(alpha<<24)|0xffffff);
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

    public static void resetRender() {
        synchronized (NotificationsHud.class) { active.clear(); }
        for (int i=0;i<4;i++) warnedArmor[i]=false;
        if (atlas!=null) Minecraft.getInstance().getTextureManager().release(ID);
        atlas=null;
        lastAtlasKey="";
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

    private static final class ToastAtlas extends DynamicTexture {
        private final BufferedImage image=new BufferedImage(CARD_W*2,CARD_H*MAX_SLOTS*2,BufferedImage.TYPE_INT_ARGB_PRE);
        private final int[] abgr=new int[CARD_W*2*CARD_H*MAX_SLOTS*2];

        ToastAtlas() {
            super("Nova notifications",CARD_W*2,CARD_H*MAX_SLOTS*2,false);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            Minecraft.getInstance().getTextureManager().register(ID,this);
        }

        void repaint(Toast[] list,boolean light) {
            var g=image.createGraphics();
            try {
                g.setComposite(AlphaComposite.Clear);
                g.fillRect(0,0,image.getWidth(),image.getHeight());
                g.setComposite(AlphaComposite.SrcOver);
                g.scale(2,2);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);

                Font titleFont=Menu.SEMIBOLD.deriveFont(14.5f);
                Font subFont=Menu.REGULAR.deriveFont(12.5f);
                int bg=light?0xeef4f6fb:0xe213141c;
                int border=light?0x88c8cde0:0x6636384a;
                int titleInk=light?0x1c1e2c:0xf4f5fa;
                int subInk=light?0x575b70:0x9ea3b8;

                for (int i=0;i<Math.min(list.length,MAX_SLOTS);i++) {
                    var t=list[i];
                    int y0=i*CARD_H;
                    g.setColor(new Color(bg,true));
                    g.fillRoundRect(1,y0+1,CARD_W-2,CARD_H-2,16,16);
                    g.setColor(new Color(border,true));
                    g.setStroke(new BasicStroke(1.2f));
                    g.drawRoundRect(1,y0+1,CARD_W-2,CARD_H-2,16,16);

                    // Accent glow + left indicator bar
                    g.setPaint(new RadialGradientPaint(14f,y0+CARD_H*.5f,24f,new float[]{0f,1f},
                            new Color[]{new Color(0x55000000|(t.accent&0xffffff),true),new Color(t.accent&0xffffff,true)}));
                    g.fillRoundRect(2,y0+2,44,CARD_H-4,14,14);
                    g.setColor(new Color(t.accent));
                    g.fillRoundRect(10,y0+12,4,CARD_H-24,4,4);

                    g.setFont(titleFont);
                    g.setColor(new Color(titleInk));
                    g.drawString(t.title,24,y0+24);
                    g.setFont(subFont);
                    g.setColor(new Color(subInk));
                    g.drawString(t.subtitle,24,y0+42);
                }
            } finally { g.dispose(); }

            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for (int i=0;i<pixels.length;i++) {
                int c=pixels[i];
                int a=(c>>>24)&255, r=(c>>>16)&255, gr=(c>>>8)&255, b=c&255;
                abgr[i]=(a<<24)|(b<<16)|(gr<<8)|r;
            }
            getPixels().getPixelBytes().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(abgr);
            upload();
        }
    }
}
