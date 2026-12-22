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

    static final MenuIcon[] ICONS={MenuIcon.DOT,MenuIcon.RING,MenuIcon.PULSE,MenuIcon.TARGET};

    /** STYLE_Y is the top of the live tiles. */
    static final int STYLE_Y=112, STYLE_H=196, ART_H=146, TILE_Y=362, COLOR_Y=452, DIALOG_H=846;
    static final int STYLE=7200, CHIP=7210, TRACK=7220, LESS=7230, MORE=7240;

    public static volatile boolean enabled;
    static volatile int style;     // 0=Cross, 1=T-Shape, 2=Circle
    static volatile int custom=-1; // -1 = menu accent, otherwise 0xRRGGBB
    static final boolean[] chips={true,true,true,true};
    static final int[] values=INIT.clone();

    private static float spread;
    private static long lastFrame;

    private CrosshairHud() {}

    static int styleX(int i) { return Menu.optionX(i,STYLES.length); }
    static int rowY(int i) { return 540+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static int hit(double x,double y) {
        if (y>=STYLE_Y && y<STYLE_Y+STYLE_H)
            for (int i=0;i<STYLES.length;i++) if (Math.abs(x-styleX(i))<=112) return STYLE+i;
        int option=Menu.optionAt(x,y,TILE_Y,CHIPS.length);
        if (option>=0) return CHIP+option;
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

        boolean targeting=false;
        if (chips[3] && mc.hitResult instanceof EntityHitResult hit) {
            targeting=hit.getEntity() instanceof Player || hit.getEntity() instanceof LivingEntity;
        }
        g.nextStratum();
        draw(g,style,g.guiWidth()/2,g.guiHeight()/2,spread,targeting,1);
    }

    /** Every shape with the chosen sizes and colors. It answers a swing, and later a target. */
    static void preview(GuiGraphicsExtractor g,double opacity) {
        double t=System.nanoTime()%3_400_000_000L*1e-9;
        float open=chips[2] && t>.5 && t<.95?(float)Math.sin((t-.5)/.45*Math.PI):0;
        boolean target=chips[3] && t>1.7 && t<3;
        int reach=values[2]+(chips[2]?values[3]:0)+values[0]+1;
        float s=Math.min(4f,(ART_H*.5f-8)/reach);
        var pose=g.pose();
        g.nextStratum();
        for (int i=0;i<STYLES.length;i++) {
            pose.pushMatrix();
            pose.translate(styleX(i),STYLE_Y+8+ART_H*.5f).scale(s,s);
            draw(g,i,0,0,open,target,opacity);
            pose.popMatrix();
        }
    }

    private static void draw(GuiGraphicsExtractor g,int style,int cx,int cy,float spread,boolean targeting,double opacity) {
        int len=values[0], thick=values[1], gap=values[2]+Math.round(spread*values[3]);
        int alpha=(int)Math.round(values[4]*2.55*opacity);
        int baseRgb=custom>=0?custom:0xffffff;
        int rgb=targeting?HudSettings.style().visibleAccent():baseRgb;
        int color=(alpha<<24)|(rgb&0xffffff);
        int outline=(alpha<<24)|0x0d0e14;
        boolean hasOutline=chips[1];
        int halfLo=thick/2, halfHi=thick-halfLo;

        if (style==2) { // Circle (octagonal crisp ring)
            int r=Math.max(2,gap+len/2);
            if (hasOutline) ring(g,cx,cy,r,-halfLo-1,halfHi+1,outline);
            ring(g,cx,cy,r,-halfLo,halfHi,color);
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

    /** One row at a time, so that the parts never lie over each other. */
    private static void ring(GuiGraphicsExtractor g,int cx,int cy,int r,int inner,int outer,int color) {
        double in=Math.max(0,r+inner),out=r+outer,span=Math.ceil(out);
        for (int y=(int)-span;y<span;y++) {
            double dy=y+.5;
            if (Math.abs(dy)>=out) continue;
            int far=(int)Math.round(Math.sqrt(out*out-dy*dy));
            int near=Math.abs(dy)>=in?0:(int)Math.round(Math.sqrt(in*in-dy*dy));
            if (near==0) g.fill(cx-far,cy+y,cx+far,cy+y+1,color);
            else {
                g.fill(cx-far,cy+y,cx-near,cy+y+1,color);
                g.fill(cx+near,cy+y,cx+far,cy+y+1,color);
            }
        }
    }

    private static void drawRect(GuiGraphicsExtractor g,int x0,int y0,int x1,int y1,int color,int outline,boolean border) {
        if (border) g.fill(x0-1,y0-1,x1+1,y1+1,outline);
        g.fill(x0,y0,x1,y1,color);
    }
}
