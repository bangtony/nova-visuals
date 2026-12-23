package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * The light around wings that glow. The wings are drawn once more into a small picture that they fill, whatever their
 * distance is, and it is blurred there. So the glow costs the same everywhere and is as wide as the wings need.
 */
final class WingHalo {
    private static final int SHARP=144,SOFT=96;
    /** How far the light reaches, in blocks. */
    private static final float REACH=.62f;
    private static final Optional<Vector4fc> EMPTY=Optional.of(new Vector4f(0,0,0,0));

    static final RenderPipeline BLUR=RenderPipeline.builder()
            .withLocation(id("pipeline/wing_blur"))
            .withVertexShader("core/screenquad").withFragmentShader(id("core/wing_blur"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("InSampler",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build();
    /** Behind a model in the menu. */
    // The brighter something already is, the less light it takes. So white wings keep their feathers.
    private static final BlendFunction SCREEN=new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE);
    static final RenderPipeline STAGE=pipeline("wing_halo").build();
    /** In the world, where what stands in front of the wings hides the light softly. */
    static final RenderPipeline WORLD=pipeline("wing_halo_world")
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withShaderDefine("WORLD").build();
    private static RenderPipeline.Builder pipeline(String name) {
        return RenderPipeline.builder()
                .withLocation(id("pipeline/"+name))
                .withVertexShader(id("core/wing_halo")).withFragmentShader(id("core/wing_halo"))
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Halo",UniformType.COMBINED_IMAGE_SAMPLER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(SCREEN)).withCull(false);
    }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }

    private TextureTarget sharp;
    private GpuTexture soft;
    private GpuTextureView view;
    private boolean ready;
    private final Matrix4f crop=new Matrix4f(),identity=new Matrix4f();
    private final Vector3f middle=new Vector3f();
    private final Vector4f shape=new Vector4f(),wide=new Vector4f();

    /** Outside of a pass. The wings have been set up in WingRenderer with this matrix, from their model to the eye. */
    void prepare(Matrix4f wings,int style,float size,boolean perspective) {
        ready=false;
        if(!WingRenderer.loaded(style)) return;
        wings.transformPosition(middle.set(0,22,3));
        float radius=(3+27*size)/16+REACH,away=-middle.z,half=radius;
        crop.zero().m22(.02f).m32(.5f);
        if(perspective) {
            if(away<.4f) return;
            // The nearer half of the wings looks larger.
            half=radius*away/(float)Math.sqrt(Math.max(away*away-radius*radius,.12f*away*away));
            crop.m00(away/half).m11(away/half).m20(middle.x/half).m21(middle.y/half).m23(-1);
            // Depth that grows towards the eye.
            crop.m22(0).m32(.05f);
        } else crop.m00(1/half).m11(1/half).m30(-middle.x/half).m31(-middle.y/half).m33(1);
        var device=RenderSystem.getDevice();
        if(sharp==null) {
            sharp=new TextureTarget("Nova wing glow",SHARP,SHARP,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
            soft=device.createTexture("Nova wing glow",GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA16_FLOAT,SOFT,SOFT,1,1);
            view=device.createTextureView(soft);
        }
        var uniforms=RenderSystem.getDynamicUniforms();
        var encoder=device.createCommandEncoder();
        try(var pass=encoder.createRenderPass(()->"Nova wing glow",sharp.getColorTextureView(),EMPTY,
                sharp.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(crop).slice(0,64));
            WingRenderer.shape(pass,style);
        }
        wide.set(REACH/(2*half),0,0,0);
        try(var pass=encoder.createRenderPass(()->"Nova wing blur",view,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BLUR));
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(identity,wide));
            pass.setUniform("InSampler",sharp.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
        shape.set(half,half,Wings.Param.GLOW.value*.01f,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
        ready=true;
    }

    /** First in the pass of a preview, whose projection is already set. */
    void draw(RenderPass pass) {
        if(!ready) return;
        ready=false;
        pass.setPipeline(RenderSystem.getCompiledPipeline(STAGE));
        submit(pass);
    }
    void draw(RenderTarget target) {
        if(!ready) return;
        ready=false;
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova wing glow",
                target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(WORLD));
            pass.setUniform("WorldDepth",target.getDepthTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            submit(pass);
        }
    }
    private void submit(RenderPass pass) {
        pass.setUniform("Halo",view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(identity,shape,middle,identity));
        pass.draw(6,1,0,0);
    }

    void close() {
        ready=false;
        if(sharp==null) return;
        sharp.destroyBuffers();
        view.close();
        soft.close();
        sharp=null;
        view=null;
        soft=null;
    }
}
