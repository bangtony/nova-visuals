package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.resources.Identifier;

/** Starlight on the blocks around a constellation. It is added to the finished surfaces,
 * so chunks are never rebuilt and the light moves with the stars. */
final class ConstellationLight {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/constellation_light");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/constellation_light"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Figure",UniformType.UNIFORM_BUFFER)
                    .withUniform("Swarm",UniformType.UNIFORM_BUFFER)
                    .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();

    private static GpuTexture scene;
    private static GpuTextureView view;

    private ConstellationLight() {}

    /** A shader cannot read the image it draws into. Copy the scene, but only while there is something to light. */
    static void capture(RenderTarget target) { capture(target,Integer.MAX_VALUE,Integer.MAX_VALUE); }
    /** Only the corner of the screen up to this pixel. A copy cannot start anywhere else, see ShatterRenderer. */
    static void capture(RenderTarget target,int right,int top) {
        var source=target.getColorTexture();
        int w=source.getWidth(0),h=source.getHeight(0);
        var device=RenderSystem.getDevice();
        if(scene==null || scene.getWidth(0)!=w || scene.getHeight(0)!=h || scene.getFormat()!=source.getFormat()) {
            close();
            scene=device.createTexture("Nova starlight",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    source.getFormat(),w,h,1,1);
            view=device.createTextureView(scene);
        }
        device.createCommandEncoder().copyTextureToTexture(source,scene,0,0,0,0,0,Math.min(w,right),Math.min(h,top));
    }
    static void bind(RenderPass pass,RenderTarget target) { bind(pass,view,target.getDepthTextureView()); }
    /** With a copy of the scene that belongs to somebody else. */
    static void bind(RenderPass pass,GpuTextureView view,GpuTextureView depth) {
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Scene",view,sampler);
        pass.setUniform("WorldDepth",depth,sampler);
    }
    /** The last copy of the scene. Broken glass bends it. */
    static GpuTextureView scene() { return view; }
    static void close() {
        if(scene==null) return;
        view.close();
        scene.close();
        scene=null;
        view=null;
    }
}
