package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Arrays;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Matrix3x2f;

/**
 * A crosshair of whole pixels, ready-made or drawn by hand (see CrosshairPad). Like the one of the game it turns the colors
 * behind it into their opposites, so it can be seen everywhere. It opens with a swing or a sprint and lights up on a target.
 */
public final class CrosshairHud {
    static final String[] STYLES={"Cross","T-Shape","Circle","Custom"};
    static final int CUSTOM=3;
    static final String[] CHIPS={"Dot","Outline","Dynamic","Target tint"};
    static final String[] LABELS={"Length","Thickness","Gap","Expand","Opacity","Size"};
    static final int[] MIN={2,1,0,0,20,50};
    static final int[] MAX={16,4,12,12,100,300};
    static final int[] INIT={6,2,3,5,95,100};
    static final String[] UNITS={" px"," px"," px"," px","%","%"};
    /** The sliders of a ready-made crosshair and of a drawn one, from top to bottom. */
    private static final int[] READY={0,1,2,3,4},DRAWN={5,3,4};

    static final MenuIcon[] ICONS={MenuIcon.DOT,MenuIcon.RING,MenuIcon.PULSE,MenuIcon.TARGET};

    /** STYLE_Y is the top of the live tiles. */
    static final int STYLE_Y=112, STYLE_H=196, ART_H=146, TILE_Y=362, COLOR_Y=452;
    static final int STYLE=7200, CHIP=7210, TRACK=7220, LESS=7230, MORE=7240;

    public static volatile boolean enabled;
    static volatile int style;     // Of STYLES.
    static volatile int custom=-1; // -1 = menu accent, otherwise 0xRRGGBB
    static final boolean[] chips={true,false,true,true};
    static final int[] values=INIT.clone();

    private static float spread;
    private static long lastFrame;

    private CrosshairHud() {}

    static int styleX(int i) { return Menu.optionX(i,STYLES.length); }
    static boolean drawn() { return style==CUSTOM; }
    static int[] rows() { return drawn()?DRAWN:READY; }
    private static int firstY() { return drawn()?470:540; }
    static int rowY(int param) {
        var rows=rows();
        for (int i=0;i<rows.length;i++) if (rows[i]==param) return firstY()+64*i;
        return firstY();
    }
    static int height() { return firstY()+64*(rows().length-1)+50; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static int hit(double x,double y) {
        if (y>=STYLE_Y && y<STYLE_Y+STYLE_H)
            for (int i=0;i<STYLES.length;i++) if (Math.abs(x-styleX(i))<=Menu.optionW(STYLES.length)/2) return STYLE+i;
        int option=Menu.optionAt(x,y,TILE_Y,CHIPS.length);
        if (option>=0) return CHIP+option;
        if (!drawn() && Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
        }
        for (int i:rows()) {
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
        int step=i>=4?5:1;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        style=0;
        custom=-1;
        chips[0]=chips[2]=chips[3]=true;
        chips[1]=false;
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
            chips[i]=Boolean.parseBoolean(p.getProperty("crosshair.chip"+i,i==1?"false":"true"));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"crosshair.p"+i,INIT[i],MIN[i],MAX[i]);
        CrosshairPad.load(p.getProperty("crosshair.drawing"));
    }

    static void save(Properties p) {
        p.setProperty("crosshair",Boolean.toString(enabled));
        p.setProperty("crosshair.style",Integer.toString(style));
        p.setProperty("crosshair.custom",Integer.toString(custom));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("crosshair.chip"+i,Boolean.toString(chips[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("crosshair.p"+i,Integer.toString(values[i]));
        p.setProperty("crosshair.drawing",CrosshairPad.saved());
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
        var shape=live=shape(live,style,spread);
        // A pixel of the drawing covers whole pixels of the screen.
        var window=mc.getWindow();
        int gui=window.getGuiScale(),cell=Math.max(1,Math.round(gui*values[5]/100f));
        var pose=new Matrix3x2f(g.pose());
        if (drawn()) pose.scale(1f/gui).translate((window.getWidth()-cell)/2,(window.getHeight()-cell)/2).scale(cell);
        else pose.translate(g.guiWidth()/2,g.guiHeight()/2);
        submit(shape,pose,targeting,1);
    }
    private static Shape live;
    private static final Shape[] tiles=new Shape[STYLES.length];

    /** Every shape with the chosen sizes and colors. It answers a swing, and later a target. The window has this zoom now. */
    static void preview(GuiGraphicsExtractor g,double opacity,double zoom) {
        double t=System.nanoTime()%3_400_000_000L*1e-9;
        float open=chips[2] && t>.5 && t<.95?(float)Math.sin((t-.5)/.45*Math.PI):0;
        boolean target=chips[3] && t>1.7 && t<3;
        int reach=values[2]+(chips[2]?values[3]:0)+values[0]+1,gui=Minecraft.getInstance().getWindow().getGuiScale();
        g.nextStratum();
        for (int i=0;i<STYLES.length;i++) {
            var shape=tiles[i]=shape(tiles[i],i,open);
            // Whole pixels of the screen once the window stands still.
            double unit=g.pose().m00*gui/zoom,fit=Math.min(i==CUSTOM?6:4,(ART_H*.5-8)/(i==CUSTOM?CrosshairPad.reach()+(chips[2]?values[3]:0)+.5:reach));
            double cell=Math.max(1,i==CUSTOM?Math.floor(fit*unit+.01):Math.round(fit*unit))/unit;
            var pose=new Matrix3x2f(g.pose()).translate(styleX(i),STYLE_Y+8+ART_H*.5f).scale((float)cell);
            if (i==CUSTOM) pose.translate(-.5f,-.5f);
            if (zoom==1) {
                pose.m20=Math.round(pose.m20*gui)/(float)gui;
                pose.m21=Math.round(pose.m21*gui)/(float)gui;
            }
            submit(shape,pose,target,opacity);
        }
    }

    /** Five numbers for a rectangle of one color: left, top, right, bottom and the color. Never changed again: the game may still read it. */
    record Shape(Key key,int[] body,int[] edge) {}
    record Key(int style,int length,int thick,int gap,int color,boolean dot,boolean outline,int drawing) {}

    /** The last shape again if it is still the same one. */
    private static Shape shape(Shape last,int style,float spread) {
        int open=Math.round(spread*values[3]);
        var key=style==CUSTOM?new Key(style,0,0,open,0,false,chips[1],CrosshairPad.revision):
                new Key(style,values[0],values[1],values[2]+open,custom>=0?custom:0xffffff,chips[0],chips[1],0);
        return last!=null && last.key.equals(key)?last:build(key);
    }

    // The pixels while a shape is being put together. Zero is empty.
    private static int[] pixels=new int[0];
    private static int side,middle;
    private static Shape build(Key key) {
        int lo=key.thick/2,hi=key.thick-lo,gap=key.gap,far=gap+key.length;
        middle=key.style==CUSTOM?CrosshairPad.N/2+gap+2:far+key.thick+3;
        side=2*middle+1;
        pixels=new int[side*side];
        int color=0xff000000|key.color;
        if (key.style==CUSTOM) {
            int half=CrosshairPad.N/2;
            for (int y=-half;y<=half;y++) for (int x=-half;x<=half;x++)
                // The four sides move apart, like the arms of the others.
                put(x+gap*Integer.signum(x),y+gap*Integer.signum(y),CrosshairPad.cells[(y+half)*CrosshairPad.N+x+half]);
        } else if (key.style==2) ring(Math.max(2,gap+key.length/2),-lo,hi,color);
        else {
            fill(-far,-lo,-gap,hi,color);
            fill(gap,-lo,far,hi,color);
            fill(-lo,gap,hi,far,color);
            if (key.style==0) fill(-lo,-far,hi,-gap,color);
        }
        if (key.dot) fill(-lo,-lo,hi,hi,color);
        int[] edge=NOTHING;
        if (key.outline) {
            var body=pixels;
            var around=new int[body.length];
            for (int y=1;y<side-1;y++) for (int x=1;x<side-1;x++) {
                if (body[y*side+x]==0) continue;
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) if (body[(y+dy)*side+x+dx]==0) around[(y+dy)*side+x+dx]=0xff0d0e14;
            }
            edge=rectangles(around);
        }
        return new Shape(key,rectangles(pixels),edge);
    }
    private static final int[] NOTHING={};
    private static void put(int x,int y,int color) { if (color!=0) pixels[(y+middle)*side+x+middle]=color; }
    private static void fill(int x0,int y0,int x1,int y1,int color) { for (int y=y0;y<y1;y++) for (int x=x0;x<x1;x++) put(x,y,color); }
    private static void ring(int r,int inner,int outer,int color) {
        double in=Math.max(0,r+inner),out=r+outer,span=Math.ceil(out);
        for (int y=(int)-span;y<span;y++) {
            double dy=y+.5;
            if (Math.abs(dy)>=out) continue;
            int far=(int)Math.round(Math.sqrt(out*out-dy*dy)),near=Math.abs(dy)>=in?0:(int)Math.round(Math.sqrt(in*in-dy*dy));
            fill(-far,y,-near,y+1,color);
            fill(near,y,far,y+1,color);
        }
    }
    /** As few rectangles as easily possible. They never lie over each other, so nothing is inverted twice. */
    private static int[] rectangles(int[] from) {
        var left=from.clone();
        var out=new int[40];
        int count=0;
        for (int y=0;y<side;y++) for (int x=0;x<side;x++) {
            int color=left[y*side+x],w=1,h=1;
            if (color==0) continue;
            while (x+w<side && left[y*side+x+w]==color) w++;
            grow: while (y+h<side) {
                for (int i=0;i<w;i++) if (left[(y+h)*side+x+i]!=color) break grow;
                h++;
            }
            for (int i=0;i<h;i++) Arrays.fill(left,(y+i)*side+x,(y+i)*side+x+w,0);
            if (count+5>out.length) out=Arrays.copyOf(out,2*out.length);
            out[count++]=x-middle;
            out[count++]=y-middle;
            out[count++]=x-middle+w;
            out[count++]=y-middle+h;
            out[count++]=color;
        }
        return Arrays.copyOf(out,count);
    }

    /** On a target it is lit in the accent color. Otherwise it inverts what is behind it. */
    private static void submit(Shape shape,Matrix3x2f pose,boolean targeting,double opacity) {
        int strength=(int)Math.round(values[4]*2.55*opacity);
        if (strength<=0) return;
        rectangles(shape.edge,pose,RenderPipelines.GUI,-1,strength);
        if (targeting) rectangles(shape.body,pose,RenderPipelines.GUI,HudSettings.style().visibleAccent()&0xffffff,strength);
        else rectangles(shape.body,pose,RenderPipelines.GUI_INVERT,-1,strength);
    }
    /** All of them in one draw call, with their own colors or with this one. */
    static void rectangles(int[] places,Matrix3x2f pose,RenderPipeline pipeline,int tint,int strength) {
        if (places.length==0 || strength<=0) return;
        int l=places[0],t=places[1],r=places[2],b=places[3];
        for (int i=5;i<places.length;i+=5) {
            l=Math.min(l,places[i]);
            t=Math.min(t,places[i+1]);
            r=Math.max(r,places[i+2]);
            b=Math.max(b,places[i+3]);
        }
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new Element(pose,new ScreenRectangle(l,t,r-l,b-t).transformMaxBounds(pose),pipeline,places,tint,strength));
    }
    private record Element(Matrix3x2f pose,ScreenRectangle bounds,RenderPipeline pipeline,int[] places,int tint,int strength) implements GuiElementRenderState {
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            boolean invert=pipeline==RenderPipelines.GUI_INVERT;
            for (int i=0;i<places.length;i+=5) {
                int rgb=(tint<0?places[i+4]:tint)&0xffffff;
                // The light of an inverting color says how much it inverts.
                int color=invert?0xff000000|(rgb>>16)*strength/255<<16|(rgb>>8&255)*strength/255<<8|(rgb&255)*strength/255:strength<<24|rgb;
                out.addVertexWith2DPose(pose,places[i],places[i+1]).setColor(color);
                out.addVertexWith2DPose(pose,places[i],places[i+3]).setColor(color);
                out.addVertexWith2DPose(pose,places[i+2],places[i+3]).setColor(color);
                out.addVertexWith2DPose(pose,places[i+2],places[i+1]).setColor(color);
            }
        }
    }
}
