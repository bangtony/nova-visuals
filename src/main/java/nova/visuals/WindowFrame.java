package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/** The background of a window. window.fsh rounds it and adds an outline of whole pixels, the texture is painted without both. */
record WindowFrame(TextureSetup textureSetup,ScreenRectangle bounds,Matrix3x2f pose,int inset,int w,int h,
                   int textureW,int textureH,int radius,int alpha) implements GuiElementRenderState {
    static void draw(TextureSetup setup,Matrix3x2f matrix,int inset,int w,int h,int textureW,int textureH,int radius,int alpha) {
        if (alpha<=0) return;
        var pose=new Matrix3x2f(matrix);
        var bounds=new ScreenRectangle(0,0,w,h).transformMaxBounds(pose);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new WindowFrame(setup,bounds,pose,inset,w,h,textureW,textureH,radius,alpha));
    }
    @Override public RenderPipeline pipeline() { return TrackerPipelines.window; }
    @Override public ScreenRectangle scissorArea() { return null; }
    @Override public void buildVertices(VertexConsumer out) {
        vertex(out,0,0);
        vertex(out,0,1);
        vertex(out,1,1);
        vertex(out,1,0);
    }
    private void vertex(VertexConsumer out,int right,int bottom) {
        int x=right==0?inset:w-inset,y=bottom==0?inset:h-inset;
        // Blue carries the radius as a part of the width, up to a quarter.
        int curve=Math.min(255,Math.round(1020f*radius/(w-2*inset)));
        out.addVertexWith2DPose(pose,x,y).setUv((float)x/textureW,(float)y/textureH)
           .setColor(alpha<<24|right*255<<16|bottom*255<<8|curve);
    }
}
