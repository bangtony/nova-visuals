package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/** Many tinted pieces of one picture in one draw call. The picture has premultiplied colors, like every PaintedTexture. */
final class Quads {
    private static final int SIZE=8;
    /** Never changed again: the game may still read it. */
    record Shape(float[] places,int[] colors) {}
    static final Shape NONE=new Shape(new float[0],new int[0]);

    private float[] places=new float[48*SIZE];
    private int[] colors=new int[48*2];
    private int count;

    void clear() { count=0; }
    void add(float l,float t,float r,float b,float u0,float v0,float u1,float v1,int color) { add(l,t,r,b,u0,v0,u1,v1,color,color); }
    /** The two colors belong to the left and to the right side. */
    void add(float l,float t,float r,float b,float u0,float v0,float u1,float v1,int left,int right) {
        if ((left|right)>>>24==0) return;
        int at=count*SIZE;
        if (at==places.length) {
            places=Arrays.copyOf(places,2*places.length);
            colors=Arrays.copyOf(colors,2*colors.length);
        }
        places[at]=l; places[at+1]=t; places[at+2]=r; places[at+3]=b;
        places[at+4]=u0; places[at+5]=v0; places[at+6]=u1; places[at+7]=v1;
        colors[2*count]=left;
        colors[2*count+1]=right;
        count++;
    }
    Shape shape() { return count==0?NONE:new Shape(Arrays.copyOf(places,count*SIZE),Arrays.copyOf(colors,count*2)); }

    /** The color with this much of its opacity. */
    static int fade(int rgb,double opacity) { return (int)Math.round(255*Math.clamp(opacity,0,1))<<24|rgb&0xffffff; }

    /** Draws it with this pose, inside these bounds. */
    static void draw(Shape shape,TextureSetup picture,Matrix3x2f pose,int left,int top,int width,int height,double opacity) {
        int alpha=(int)Math.round(255*opacity);
        if (alpha<=0 || shape.colors.length==0) return;
        var matrix=new Matrix3x2f(pose);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new Element(picture,matrix,new ScreenRectangle(left,top,width,height).transformMaxBounds(matrix),shape,alpha));
    }

    private record Element(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,Shape shape,int alpha) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return TrackerPipelines.text; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            var p=shape.places;
            for (int i=0,at=0;at<p.length;i+=2,at+=SIZE) {
                int left=tint(shape.colors[i]),right=tint(shape.colors[i+1]);
                out.addVertexWith2DPose(pose,p[at],p[at+1]).setUv(p[at+4],p[at+5]).setColor(left);
                out.addVertexWith2DPose(pose,p[at],p[at+3]).setUv(p[at+4],p[at+7]).setColor(left);
                out.addVertexWith2DPose(pose,p[at+2],p[at+3]).setUv(p[at+6],p[at+7]).setColor(right);
                out.addVertexWith2DPose(pose,p[at+2],p[at+1]).setUv(p[at+6],p[at+5]).setColor(right);
            }
        }
        private int tint(int color) { return ((color>>>24)*alpha+127)/255<<24|color&0xffffff; }
    }
}
