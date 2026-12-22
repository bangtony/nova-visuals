package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/** A circular clip on a cached GUI texture. No full-window pixel copies during playback. */
record RevealSlice(TextureSetup textureSetup, ScreenRectangle bounds, Matrix3x2f pose,
                   PageMotion.Surface surface, int sourceY, int height, float left, float top,
                   float zoom,double radius,int color) implements GuiElementRenderState {
    @Override public RenderPipeline pipeline() { return TrackerGlass.menuPipeline(textureSetup); }
    @Override public ScreenRectangle scissorArea() { return null; }

    @Override public void buildVertices(VertexConsumer out) {
        if (radius<=0) return;
        float right=left+surface.width*zoom, bottom=top+height*zoom;
        double dx=Math.max(0,Math.max(left-Menu.THEME_X,Menu.THEME_X-right));
        double dy=Math.max(0,Math.max(top-Menu.THEME_Y,Menu.THEME_Y-bottom));
        if (dx*dx+dy*dy>=radius*radius) return;
        double farX=Math.max(Math.abs(left-Menu.THEME_X),Math.abs(right-Menu.THEME_X));
        double farY=Math.max(Math.abs(top-Menu.THEME_Y),Math.abs(bottom-Menu.THEME_Y));
        if (farX*farX+farY*farY<=radius*radius) {
            vertex(out,left,top);
            vertex(out,left,bottom);
            vertex(out,right,bottom);
            vertex(out,right,top);
            return;
        }
        double from=Math.max(top-Menu.THEME_Y,-radius);
        double to=Math.min(top+height*zoom-Menu.THEME_Y,radius);
        if (from>=to) return;
        // Sample by angle so the upper and lower tangents stay smooth too.
        double start=Math.asin(from/radius), end=Math.asin(to/radius);
        int steps=Math.max(1,(int)Math.ceil((end-start)*Math.sqrt(radius)));
        float y0=(float)(Menu.THEME_Y+from);
        double half=Math.sqrt(Math.max(0,radius*radius-from*from));
        float l0=clipX(Menu.THEME_X-half), r0=clipX(Menu.THEME_X+half);
        for (int i=1;i<=steps;i++) {
            double a=start+(end-start)*i/steps;
            float y1=(float)(Menu.THEME_Y+(i==steps?to:radius*Math.sin(a)));
            half=radius*Math.cos(a);
            float l1=clipX(Menu.THEME_X-half), r1=clipX(Menu.THEME_X+half);
            if (r0>l0 || r1>l1) {
                vertex(out,l0,y0);
                vertex(out,l1,y1);
                vertex(out,r1,y1);
                vertex(out,r0,y0);
            }
            l0=l1;
            r0=r1;
            y0=y1;
        }
    }

    private float clipX(double x) {
        return (float)Math.clamp(x,left,left+surface.width*zoom);
    }

    private void vertex(VertexConsumer out,float x,float y) {
        out.addVertexWith2DPose(pose,x,y)
           .setUv((x-left)/(surface.width*zoom),(sourceY+(y-top)/zoom)/surface.height)
           .setColor(TrackerGlass.menuColor(textureSetup,color));
    }
}
