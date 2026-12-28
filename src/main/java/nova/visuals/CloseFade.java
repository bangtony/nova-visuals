package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Vector4f;
import java.util.Optional;

/** Crossfade the last composite (including blur) over the live destination. */
final class CloseFade implements AutoCloseable {
    private static final long DURATION=145_000_000L;
    // A presented frame is opaque. Its alpha channel can still contain different
    // values for sky, foliage and terrain. Copy only RGB onto a solid target.
    static final RenderPipeline CAPTURE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/close_capture"))
            .withVertexShader("core/screenquad")
            .withFragmentShader("core/blit_screen")
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,
                    ColorTargetState.WRITE_COLOR))
            .build();
    private final GpuTexture frame;
    private final GpuTextureView view;
    private final TextureSetup setup;
    private long since;

    private CloseFade(GpuTexture frame,GpuTextureView view) {
        this.frame=frame;
        this.view=view;
        setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    static CloseFade capture(Minecraft mc) {
        var target=mc.gameRenderer.mainRenderTarget();
        GpuTexture source=target.getColorTexture();
        if (source==null || source.isClosed() || target.getColorTextureView()==null
                || (source.usage()&GpuTexture.USAGE_TEXTURE_BINDING)==0) return null;
        int w=source.getWidth(0), h=source.getHeight(0);
        var device=RenderSystem.getDevice();
        var pipeline=RenderSystem.getCompiledPipelineNullable(CAPTURE);
        if (pipeline==null) return null;
        var frame=device.createTexture("Nova menu close",GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM,w,h,1,1);
        GpuTextureView view=null;
        try {
            view=device.createTextureView(frame);
            try (var pass=device.createCommandEncoder().createRenderPass(
                    () -> "Nova close capture",view,Optional.of(new Vector4f(0,0,0,1)))) {
                pass.setPipeline(pipeline);
                pass.setUniform("InSampler",target.getColorTextureView(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3,1,0,0);
            }
            return new CloseFade(frame,view);
        } catch (RuntimeException e) {
            if (view!=null) view.close();
            frame.close();
            throw e;
        }
    }

    /** A part of the frame, as far as the circle of a new theme has not reached it. All numbers are in the units of the pose. */
    void outside(Minecraft mc,Matrix3x2f pose,Matrix3x2f then,float left,float top,float width,float height,ThemeShot.Circle circle,int alpha) {
        float scale=mc.getWindow().getGuiScale(),w=frame.getWidth(0),h=frame.getHeight(0);
        var a=then.transformPosition(new org.joml.Vector2f(left,top)).mul(scale);
        var b=then.transformPosition(new org.joml.Vector2f(left+width,top+height)).mul(scale);
        Reveal.draw(setup,pose,left,top,width,height,a.x/w,1-a.y/h,b.x/w,1-b.y/h,circle.x,circle.y,circle.radius,true,alpha<<24|0xffffff);
    }

    boolean finished() { return since!=0 && System.nanoTime()-since>=DURATION; }

    void draw(Minecraft mc,GuiGraphicsExtractor graphics) {
        long now=System.nanoTime();
        if (since==0) since=now;
        double p=Math.clamp((now-since)/(double)DURATION,0.0,1.0);
        int alpha=(int)Math.round(255*(1-p*p*(3-2*p)));
        if (alpha==0) return;
        var pose=new Matrix3x2f(graphics.pose()).scale(1f/mc.getWindow().getGuiScale());
        mc.gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED,setup,pose,0,0,frame.getWidth(0),frame.getHeight(0),
                0,1,1,0,(alpha<<24)|0xffffff,null));
    }

    @Override public void close() {
        view.close();
        frame.close();
    }
}
