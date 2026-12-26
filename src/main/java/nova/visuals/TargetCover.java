package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** A small cutout over the card. Keep the world depth before hands clear it, but the
 * final colour after hands and post processing. Both passes stay inside the card bounds. */
final class TargetCover {
    static final RenderPipeline MASK=pipeline("target_mask",ColorTargetState.WRITE_ALPHA);
    static final RenderPipeline COLOR=pipeline("target_color",ColorTargetState.WRITE_COLOR);
    private static RenderPipeline pipeline(String name,int write) {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/hand_resolve"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/target_cover"))
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,write)).build();
    }

    private static final Matrix4f identity=new Matrix4f();
    private static final Vector4f region=new Vector4f();
    private static final Vector3f zero=new Vector3f();
    private static GpuTexture image;
    private static GpuTextureView view;
    private static TextureSetup setup;
    private static int left,bottom,width,height;
    private static boolean queued,masked;
    private static float plane;

    static boolean active() { return TargetCard.anchored && TargetCard.behind; }

    static void queue(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        var window=mc.getWindow();
        int scale=window.getGuiScale(),w=window.getWidth(),h=window.getHeight();
        float s=TargetCard.zoom*scale,cos=(float)Math.cos(TargetCard.angle),sin=Math.abs((float)Math.sin(TargetCard.angle));
        float dx=s*(186*cos+96*sin*TargetCard.tilt)+2,dy=s*(186*sin+96*cos*TargetCard.tilt)+2;
        float x=TargetCard.x*scale,y=TargetCard.y*scale;
        left=Math.max(0,(int)(x-dx));
        int top=Math.max(0,(int)(y-dy));
        width=Math.min(w,(int)Math.ceil(x+dx))-left;
        height=Math.min(h,(int)Math.ceil(y+dy))-top;
        if (width<=0 || height<=0) return;
        bottom=h-top-height;
        plane=TargetCard.worldDepth+.40f;
        if (image==null || image.getWidth(0)<width || image.getHeight(0)<height) {
            int rw=Math.max(image==null?0:image.getWidth(0),(width+255)&~255);
            int rh=Math.max(image==null?0:image.getHeight(0),(height+127)&~127);
            release();
            var device=RenderSystem.getDevice();
            image=device.createTexture("Nova target foreground",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA16_FLOAT,rw,rh,1,1);
            view=device.createTextureView(image);
            setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        }
        queued=true;
        masked=false;
        g.nextStratum();
        var pose=new Matrix3x2f(g.pose()).scale(1f/scale);
        mc.gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED,setup,pose,left,top,left+width,top+height,
                0,(float)width/image.getWidth(0),(float)height/image.getHeight(0),0,-1,null));
        g.nextStratum();
    }

    static void depth(RenderTarget target,Matrix4f projection) {
        if (!queued || target.getDepthTextureView()==null) return;
        float z=projection.m32()/plane-projection.m22();
        if (!RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()) z=z*.5f+.5f;
        pass(MASK,target.getDepthTextureView(),z);
        masked=true;
    }

    static void finish() {
        if (!queued) {
            if (image!=null && (!active() || !TargetCard.inWorld())) release();
            return;
        }
        var target=Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (!masked) {
            // No depth pass, for example during a world transition. Never reuse an old silhouette.
            try (var clear=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    ()->"Nova clear foreground",view,Optional.of(region.zero()))) {}
        } else pass(COLOR,target.getColorTextureView(),0);
        queued=false;
    }

    private static void pass(RenderPipeline pipeline,GpuTextureView source,float threshold) {
        float light=Minecraft.getInstance().gui.screen() instanceof EnemyEditor?1-EnemyEditor.SHADE/255f:1;
        var data=RenderSystem.getDynamicUniforms().writeTransform(identity,region.set(left,bottom,threshold,light),zero,identity);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova target foreground",view,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("DynamicTransforms",data);
            pass.setUniform("Scene",source,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.enableScissor(0,0,width,height);
            pass.draw(3,1,0,0);
        }
    }

    static void release() {
        queued=masked=false;
        if (view!=null) view.close();
        if (image!=null) image.close();
        setup=null;
        view=null;
        image=null;
    }
}
