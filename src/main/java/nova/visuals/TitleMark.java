package nova.visuals;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/**
 * The title of the menu: the logo, the name and the version of the mod. Their shapes are painted once. title_mark.fsh
 * lets the color flow through them and the light breathe around them.
 */
final class TitleMark {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/title_mark");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/title_mark"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0,DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    /** The part of the window with the title and its light. title_mark.fsh knows these numbers. */
    static final int X=8,Y=12,W=512,H=106;
    /** In the menu it is a little smaller, so the picture has fewer points. The middle of its height stays. */
    private static final float OWN=.83f,OWN_X=15,OWN_Y=62;
    static final int OWN_W=Math.round(W*OWN),OWN_H=Math.round(H*OWN);
    // The logo ends here, and the name begins.
    private static final int NAME=129;
    // Where the name ends and the version begins. The font decides.
    private static volatile int version;

    private TitleMark() {}

    /** On a bar of the HUD the logo is this wide, and everything else shrinks with it. The name begins there at SMALL_NAME. */
    static final int SMALL_LOGO=34;
    private static final float SMALL=SMALL_LOGO/88f,SMALL_NAME=66+(SMALL_LOGO*.5f+WatermarkHud.LOGO_GAP)/SMALL;
    static final int SMALL_W=Math.round(W*SMALL),SMALL_H=Math.round(H*SMALL);

    /** Artwork thread. The logo and the name of a bar on the HUD, without the version. Returns where the name ends. */
    static int paintSmall(Graphics2D parent,Font font,String name) {
        var image=new BufferedImage(SMALL_W*2,SMALL_H*2,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        int end;
        try {
            g.setRenderingHints(parent.getRenderingHints());
            g.scale(image.getWidth()/(double)W,image.getHeight()/(double)H);
            NovaMark.fill(g,66,50,88,Color.WHITE);
            end=(int)Math.ceil(SMALL_NAME+HudPaint.text(g,font.deriveFont(font.getSize2D()/SMALL),name,0xffffff,SMALL_NAME,50)+3);
        } finally { g.dispose(); }
        shade(image,W);
        parent.drawImage(image,0,0,SMALL_W,SMALL_H,null);
        return end;
    }

    /** Red is the shape of everything. Blue is the light around the logo and the wide one around the digits, green the close one. */
    static void paint(BufferedImage image) {
        version=Menu.paintTitle(image,nova.boot.Boot.version())-X;
        shade(image,version);
    }
    private static void shade(BufferedImage image,int end) {
        int w=image.getWidth(),h=image.getHeight();
        float unit=(float)w/W;
        int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        float[] logo=new float[w*h],digits=new float[w*h];
        for (int i=0;i<pixels.length;i++) {
            float x=i%w/unit;
            if (x<NAME) logo[i]=pixels[i]>>>24;
            else if (x>=end) digits[i]=pixels[i]>>>24;
        }
        var around=light(logo,w,h,5.2f*unit);
        var near=light(digits,w,h,3.8f*unit);
        var wide=light(digits,w,h,8.5f*unit);
        for (int i=0;i<pixels.length;i++) {
            // The light is over before the edge of the picture.
            float x=Math.min(i%w,w-1-i%w)/(18*unit),y=Math.min(i/w,h-1-i/w)/(18*unit),edge=Math.min(1,x)*Math.min(1,y);
            boolean mark=i%w/unit<NAME;
            pixels[i]=0xff000000|pixels[i]>>>24<<16|(mark?0:Math.round(255*edge*near[i])<<8)|Math.round(255*edge*(mark?around:wide)[i]);
        }
    }
    /** Three passes of a box are close to a Gaussian. The brightest place becomes 1. */
    private static float[] light(float[] from,int w,int h,float sigma) {
        int radius=Math.max(1,Math.round((float)(Math.sqrt(4*sigma*sigma+1)-1)/2));
        for (int pass=0;pass<3;pass++) {
            from=blur(from,w,h,radius,1,w);
            from=blur(from,h,w,radius,w,1);
        }
        float most=1e-3f;
        for (float v:from) most=Math.max(most,v);
        for (int i=0;i<from.length;i++) from[i]=Math.clamp(from[i]/most,0f,1f);
        return from;
    }
    private static float[] blur(float[] from,int length,int lines,int radius,int step,int next) {
        var to=new float[from.length];
        for (int line=0;line<lines;line++) {
            int start=line*next;
            float sum=0;
            for (int i=0;i<Math.min(radius,length);i++) sum+=from[start+i*step];
            for (int i=0;i<length;i++) {
                if (i+radius<length) sum+=from[start+(i+radius)*step];
                if (i-radius-1>=0) sum-=from[start+(i-radius-1)*step];
                to[start+i*step]=sum/(2*radius+1);
            }
        }
        return to;
    }

    // The menu goes softly from violet to the accent and back.
    private static final long DYE=260_000_000L;
    private static long dyeing;

    /** The menu shows its title in the accent, or in the violet of the logo. */
    static void accent(boolean on) {
        if (HudSettings.titleAccent()==on) return;
        HudSettings.titleAccent(on);
        dyeing=System.nanoTime();
    }
    private static double dye() {
        double on=1;
        if (dyeing!=0) {
            on=Math.clamp((System.nanoTime()-dyeing)/(double)DYE,0,1);
            if (on==1) dyeing=0;
            on=on*on*(3-2*on);
        }
        return HudSettings.titleAccent()?on:1-on;
    }

    /** With the pose of the window. Everything left of the edge belongs to the other theme. */
    static void draw(Matrix3x2f matrix,TextureSetup shapes,Appearance style,double opacity,double edge) {
        var pose=new Matrix3x2f(matrix).translate(OWN_X,OWN_Y).scale(OWN,OWN).translate(-X,-OWN_Y);
        add(pose,shapes,style,opacity,(float)Math.max(X,X+(edge-OWN_X)/OWN),X+W,version,dye());
    }
    /** The logo, the name or both on a bar, always in the accent. The pose begins at the left end and in the middle of the height. */
    static void drawSmall(Matrix3x2f matrix,TextureSetup shapes,Appearance style,double opacity,boolean logo,boolean name,int end) {
        var pose=new Matrix3x2f(matrix).scale(SMALL,SMALL).translate(-X-(logo?66-44:SMALL_NAME),-Y-50);
        add(pose,shapes,style,opacity,logo?X:X+NAME,name?X+end:X+NAME,end,1);
    }
    private static void add(Matrix3x2f pose,TextureSetup shapes,Appearance style,double opacity,float left,float right,int end,double dye) {
        int alpha=(int)Math.round(255*opacity);
        if (alpha<=0 || left>=right || shapes==null) return;
        // The time repeats after 64 seconds, and so does every motion.
        int phase=(int)(System.nanoTime()/976_562L&0xffff);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new Quad(shapes,pose,
                new ScreenRectangle(X,Y,W,H).transformMaxBounds(pose),left,right,
                alpha<<24|style.visibleAccent(),phase,end<<5|(int)Math.round(15*dye)<<1|(style.light()?1:0)));
    }

    private record Quad(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float left,float right,int color,int phase,int more)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            vertex(out,left,Y);
            vertex(out,left,Y+H);
            vertex(out,right,Y+H);
            vertex(out,right,Y);
        }
        private void vertex(VertexConsumer out,float x,int y) {
            out.addVertexWith2DPose(pose,x,y).setColor(color).setUv(x-X,y-Y).setUv2(phase,more);
        }
    }
}
