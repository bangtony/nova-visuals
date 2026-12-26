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
    private static final int SIZE=192;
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
    private GpuTexture horizontal,soft;
    private GpuTextureView horizontalView,view;
    private boolean ready;
    private final Matrix4f crop=new Matrix4f(),identity=new Matrix4f(),toBody=new Matrix4f();
    private final Vector3f middle=new Vector3f();
    private final Vector4f shape=new Vector4f(),across=new Vector4f(),down=new Vector4f();

    /** Outside of a pass. The wings have been set up already, together with their matrix from the model to the eye. */
    void prepare(WingRenderer.Wearer wearer,boolean perspective) {
        ready=false;
        var wings=wearer.place();
        float size=wearer.look().size()*.01f;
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
            sharp=new TextureTarget("Nova wing glow",SIZE,SIZE,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
            horizontal=blurTarget("Nova wings horizontal");
            horizontalView=device.createTextureView(horizontal);
            soft=blurTarget("Nova wing glow");
            view=device.createTextureView(soft);
        }
        var uniforms=RenderSystem.getDynamicUniforms();
        var encoder=device.createCommandEncoder();
        try(var pass=encoder.createRenderPass(()->"Nova wing glow",sharp.getColorTextureView(),EMPTY,
                sharp.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(crop).slice(0,64));
            wearer.shape(pass);
        }
        float reach=REACH*SIZE/(2*half);
        // DynamicUniforms can retain the last vector for equality checks between passes.
        blur(sharp.getColorTextureView(),horizontalView,across.set(1f/SIZE,0,reach,0));
        blur(horizontalView,view,down.set(0,1f/SIZE,reach,0));
        if(perspective) wings.invertAffine(toBody);
        shape.set(half,half,wearer.look().glow()*.01f,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
        ready=true;
    }

    private static GpuTexture blurTarget(String name) {
        return RenderSystem.getDevice().createTexture(name,GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA16_FLOAT,SIZE,SIZE,1,1);
    }
    private void blur(GpuTextureView from,GpuTextureView to,Vector4f direction) {
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova wing blur",to,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BLUR));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(identity,direction));
            pass.setUniform("InSampler",from,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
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
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(identity,shape,middle,toBody));
        pass.draw(6,1,0,0);
    }

    void close() {
        ready=false;
        if(sharp==null) return;
        sharp.destroyBuffers();
        horizontalView.close();
        horizontal.close();
        horizontalView=null;
        horizontal=null;
        view.close();
        soft.close();
        sharp=null;
        view=null;
        soft=null;
    }
}
