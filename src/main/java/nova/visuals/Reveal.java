package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/**
 * A picture that is cut by the circle of ThemeTransition, for everything that lies over a page: one theme is drawn outside of the
 * circle and the other one inside. RevealSlice does the same for the page itself. All numbers are in the units of the pose.
 */
record Reveal(TextureSetup textureSetup,ScreenRectangle bounds,Matrix3x2f pose,float left,float top,float width,float height,
              float u0,float v0,float u1,float v1,float x,float y,float radius,boolean outside,int color) implements GuiElementRenderState {
    static void draw(TextureSetup setup,Matrix3x2f matrix,float left,float top,float width,float height,float u0,float v0,float u1,float v1,
                     float x,float y,float radius,boolean outside,int color) {
        if (color>>>24==0 || width<=0 || height<=0) return;
        var pose=new Matrix3x2f(matrix);
        var bounds=new ScreenRectangle((int)left,(int)top,(int)Math.ceil(width)+1,(int)Math.ceil(height)+1).transformMaxBounds(pose);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new Reveal(setup,bounds,pose,left,top,width,height,u0,v0,u1,v1,x,y,radius,outside,color));
    }
    @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
    @Override public ScreenRectangle scissorArea() { return null; }
    @Override public void buildVertices(VertexConsumer out) {
        float bottom=top+height,right=left+width;
        double from=Math.clamp(y-radius,top,bottom),to=Math.clamp(y+radius,top,bottom);
        if (outside) {
            band(out,left,left,right,right,top,(float)from);
            band(out,left,left,right,right,(float)to,bottom);
        }
        if (radius<=0 || from>=to) return;
        // In steps of the angle, so that the circle is round above and below as well.
        double start=Math.asin(Math.clamp((from-y)/radius,-1.,1.)),end=Math.asin(Math.clamp((to-y)/radius,-1.,1.));
        int steps=Math.max(1,(int)Math.ceil((end-start)*Math.sqrt(radius)*1.5));
        float y0=(float)from,half0=(float)(radius*Math.cos(start));
        for (int i=1;i<=steps;i++) {
            double a=start+(end-start)*i/steps;
            float y1=i==steps?(float)to:(float)(y+radius*Math.sin(a)),half1=(float)(radius*Math.cos(a));
            float l0=Math.clamp(x-half0,left,right),r0=Math.clamp(x+half0,left,right),l1=Math.clamp(x-half1,left,right),r1=Math.clamp(x+half1,left,right);
            if (outside) {
                band(out,left,left,l0,l1,y0,y1);
                band(out,r0,r1,right,right,y0,y1);
            } else band(out,l0,l1,r0,r1,y0,y1);
            y0=y1;
            half0=half1;
        }
    }
    private void band(VertexConsumer out,float l0,float l1,float r0,float r1,float y0,float y1) {
        if (y1<=y0 || r0<=l0 && r1<=l1) return;
        vertex(out,l0,y0);
        vertex(out,l1,y1);
        vertex(out,r1,y1);
        vertex(out,r0,y0);
    }
    private void vertex(VertexConsumer out,float px,float py) {
        out.addVertexWith2DPose(pose,px,py).setUv(u0+(u1-u0)*(px-left)/width,v0+(v1-v0)*(py-top)/height).setColor(color);
    }
}
