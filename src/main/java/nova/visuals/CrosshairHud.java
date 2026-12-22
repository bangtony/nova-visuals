package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/** Dynamic customizable crosshair with swing/sprint expansion and target highlight. */
public final class CrosshairHud {
    static final String[] STYLES={"Cross","T-Shape","Circle"};
    static final String[] CHIPS={"Dot","Outline","Dynamic","Target tint"};
    static final String[] LABELS={"Length","Thickness","Gap","Expand","Opacity"};
    static final int[] MIN={2,1,0,0,20};
    static final int[] MAX={16,4,12,12,100};
    static final int[] INIT={6,2,3,5,95};
    static final String[] UNITS={" px"," px"," px"," px","%"};

    static final int DIALOG_H=704, STYLE_Y=148, CHIP_Y=222, COLOR_Y=298;
    static final int STYLE=7200, CHIP=7210, TRACK=7220, LESS=7230, MORE=7240;

    public static volatile boolean enabled;
    static volatile int style;     // 0=Cross, 1=T-Shape, 2=Circle
    static volatile int custom=-1; // -1 = menu accent, otherwise 0xRRGGBB
    static final boolean[] chips={true,true,true,true};
    static final int[] values=INIT.clone();

    private static float spread;
    private static long lastFrame;

    private CrosshairHud() {}

    static int styleX(int i) { return 148+232*i; }
    static int chipX(int i) { return 119+174*i; }
    static int rowY(int i) { return 382+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static int hit(double x,double y) {
        if (Math.abs(y-STYLE_Y)<=30) {
            for (int i=0;i<STYLES.length;i++) if (Math.abs(x-styleX(i))<110) return STYLE+i;
        }
        if (Math.abs(y-CHIP_Y)<=28) {
            for (int i=0;i<CHIPS.length;i++) if (Math.abs(x-chipX(i))<82) return CHIP+i;
        }
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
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
        int step=i==4?5:1;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        style=0;
        custom=-1;
        chips[0]=chips[1]=chips[2]=chips[3]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("crosshair","false"));
        style=read(p,"crosshair.style",0,0,STYLES.length-1);
        custom=read(p,"crosshair.custom",-1,-1,0xffffff);
        for (int i=0;i<CHIPS.length;i++)
            chips[i]=Boolean.parseBoolean(p.getProperty("crosshair.chip"+i,"true"));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"crosshair.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("crosshair",Boolean.toString(enabled));
        p.setProperty("crosshair.style",Integer.toString(style));
        p.setProperty("crosshair.custom",Integer.toString(custom));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("crosshair.chip"+i,Boolean.toString(chips[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("crosshair.p"+i,Integer.toString(values[i]));
    }

    public static void render(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if (player==null) return;

        long now=System.nanoTime();
        float dt=lastFrame==0?0f:Math.clamp((now-lastFrame)*1e-9f,0f,.1f);
        lastFrame=now;

        float targetSpread=0f;
        if (chips[2]) { // Dynamic
            float swing=player.getSwingAnimation(0f);
            if (swing>0f) targetSpread+=Math.sin(swing*Math.PI);
            if (player.isSprinting()) targetSpread+=0.55f;
            if (!player.onGround()) targetSpread+=0.45f;
            targetSpread=Math.min(targetSpread,1.5f);
        }
        spread+=(targetSpread-spread)*(float)-Math.expm1(-dt*18f);

        int cx=g.guiWidth()/2, cy=g.guiHeight()/2;
        int len=values[0], thick=values[1], gap=values[2]+Math.round(spread*values[3]);
        int alpha=Math.round(values[4]*2.55f);

        boolean targeting=false;
        if (chips[3] && mc.hitResult instanceof EntityHitResult hit) {
            targeting=hit.getEntity() instanceof Player || hit.getEntity() instanceof LivingEntity;
        }
        int baseRgb=custom>=0?custom:0xffffff;
        int rgb=targeting?HudSettings.style().visibleAccent():baseRgb;
        int color=(alpha<<24)|(rgb&0xffffff);
        int outline=(Math.min(255,alpha)<<24)|0x0d0e14;
        boolean hasOutline=chips[1];

        g.nextStratum();
        int halfLo=thick/2, halfHi=thick-halfLo;

        if (style==2) { // Circle (octagonal crisp ring)
            int r=Math.max(2,gap+len/2);
            for (int a=0;a<24;a++) {
                double ang=a*(Math.PI*2.0/24.0);
                int px=cx+(int)Math.round(Math.cos(ang)*r);
                int py=cy+(int)Math.round(Math.sin(ang)*r);
                drawRect(g,px-halfLo,py-halfLo,px+halfHi,py+halfHi,color,outline,hasOutline);
            }
        } else {
            // Left, Right, Bottom
            drawRect(g,cx-gap-len,cy-halfLo,cx-gap,cy+halfHi,color,outline,hasOutline);
            drawRect(g,cx+gap,cy-halfLo,cx+gap+len,cy+halfHi,color,outline,hasOutline);
            drawRect(g,cx-halfLo,cy+gap,cx+halfHi,cy+gap+len,color,outline,hasOutline);
            // Top (skip for T-Shape)
            if (style==0) {
                drawRect(g,cx-halfLo,cy-gap-len,cx+halfHi,cy-gap,color,outline,hasOutline);
            }
        }
        if (chips[0]) { // Center dot
            drawRect(g,cx-halfLo,cy-halfLo,cx+halfHi,cy+halfHi,color,outline,hasOutline);
        }
    }

    private static void drawRect(GuiGraphicsExtractor g,int x0,int y0,int x1,int y1,int color,int outline,boolean border) {
        if (border) g.fill(x0-1,y0-1,x1+1,y1+1,outline);
        g.fill(x0,y0,x1,y1,color);
    }
}
