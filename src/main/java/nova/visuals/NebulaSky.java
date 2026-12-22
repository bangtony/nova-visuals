package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.pipeline.*;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

public final class NebulaSky {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/nebula");
    private static final Identifier FIELD_SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/aurora_field");
    public static final RenderPipeline PIPELINE=pipeline("nebula",false,false,false);
    public static final RenderPipeline POLAR=pipeline("aurora",true,false,false);
    public static final RenderPipeline FIELD=pipeline("aurora_field",false,true,false);
    // The same sky at the far plane, for the gaps left by opaque terrain.
    public static final RenderPipeline PIPELINE_BEHIND=pipeline("nebula_behind",false,false,true);
    public static final RenderPipeline POLAR_BEHIND=pipeline("aurora_behind",true,false,true);
    private static GpuTexture curtain;
    private static GpuTextureView view;
    private static GpuBufferSlice deferred;
    private static boolean deferredPolar;
    private static final org.joml.Matrix4f drawn=new org.joml.Matrix4f();
    private static float drawnPhase=Float.NaN;

    private static RenderPipeline pipeline(String name,boolean polar,boolean field,boolean behind) {
        var layout=BindGroupLayout.builder()
                .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER);
        var builder=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(SHADER).withFragmentShader(field?FIELD_SHADER:SHADER)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(field?new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,
                        ColorTargetState.WRITE_COLOR):ColorTargetState.DEFAULT);
        if (behind) builder.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false));
        if (polar) {
            builder.withShaderDefine("NOVA_AURORA");
            layout.withUniform("Curtain",UniformType.COMBINED_IMAGE_SAMPLER);
        }
        return builder.withBindGroupLayout(layout.build()).build();
    }

    // The extracted color belongs to this frame. Keep the cloud, fog and sky passes in sync
    // even when the menu toggles the effect between extraction and rendering.
    private static final Vector3fc HORIZON=new Vector3f(.025f,.022f,.036f);
    private static final Vector3fc POLAR_HORIZON=new Vector3f(.073f,.109f,.143f);
    private static final org.joml.Matrix4f IDENTITY=new org.joml.Matrix4f();

    private NebulaSky() {}

    public static void prepare(LevelRenderState state) {
        var camera=state.cameraRenderState;
        if (!HudSettings.active(WorldEffect.SKY) || state.skyRenderState.skybox!=DimensionType.Skybox.OVERWORLD
                || camera.fogType!=FogType.NONE || camera.entityRenderState.doesMobEffectBlockSky) return;
        state.cloudColor=0;
        state.skyRenderState.skyColor=WorldEffect.SKY.mode==1?POLAR_HORIZON:HORIZON;
        var fog=camera.fogData.color;
        if (state.skyRenderState.skyColor==POLAR_HORIZON) {
            int color=Aurora.colors[4];
            fog.set((color>>16)/255f,((color>>8)&255)/255f,(color&255)/255f,fog.w);
        } else fog.set(HORIZON,fog.w);
    }

    // The field does not depend on the camera. Keep it while its controls are
    // unchanged and no strand could have moved by a tenth of a texel.
    private static boolean curtainCurrent(org.joml.Matrix4f uniforms) {
        float phase=uniforms.m30();
        if (curtain!=null) {
            double rate=6*(.12*Aurora.Param.DRIFT.get()+.014*Aurora.Param.RIPPLE.get()+.017*Aurora.Param.SHIMMER.get())*.01;
            double texel=6.51/1024;
            if (Math.abs(phase-drawnPhase)*rate<.1*texel && drawn.set(3,0,phase).equals(uniforms)) return true;
        }
        drawn.set(uniforms);
        drawnPhase=phase;
        return false;
    }

    // Evaluate the magnetic sheet once per texel, then integrate it at display
    // resolution. No readback or resizing of the world framebuffer is needed.
    private static void drawCurtain(GpuBufferSlice transform,org.joml.Matrix4f uniforms) {
        if (curtainCurrent(uniforms)) return;
        var device=RenderSystem.getDevice();
        if (curtain==null) {
            curtain=device.createTexture("Nova aurora",GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM,1024,1024,1,1);
            view=device.createTextureView(curtain);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova curtain",view,Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(FIELD));
            pass.setUniform("DynamicTransforms",transform);
            pass.draw(3,1,0,0);
        }
    }

    public static void release() {
        if (view!=null) view.close();
        if (curtain!=null) curtain.close();
        view=null;
        curtain=null;
        deferred=null;
    }

    // Rotate and wrap in double precision before sending the eye position to the GPU.
    // The field repeats along its slanted strands, including at negative world coords.
    private static Vector3f observer() {
        var pos=Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos;
        double angle=Math.toRadians(Aurora.Param.DIRECTION.get());
        double c=Math.cos(angle),s=Math.sin(angle);
        double x=(pos.x*c+pos.z*s)/256.;
        double z=(pos.z*c-pos.x*s)/256.;
        double period=6.51+5.10*(Aurora.Param.LAYERS.get()-1);
        return new Vector3f((float)(x%16.),(float)((pos.y-64.)/256.),(float)((z+.27*x)%period));
    }

    public static boolean render(RenderTarget target,GpuBufferSlice fog,SkyRenderState state) {
        deferred=null;
        if ((state.skyColor!=HORIZON && state.skyColor!=POLAR_HORIZON)
                || state.skybox!=DimensionType.Skybox.OVERWORLD) return false;
        RenderSystem.setShaderFog(fog);
        var sky=WorldEffect.SKY;
        int mode=state.skyColor==POLAR_HORIZON?1:(sky.mode==1?0:sky.mode);
        var uniforms=mode==1?Aurora.uniforms():IDENTITY;
        var transform=RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                new Vector4f(sky.time(),state.rainBrightness,mode,sky.stars?1:0),
                mode==1?observer():sky.tint(),uniforms);
        if (mode==1) drawCurtain(transform,uniforms);
        // The next pass draws opaque terrain first. Fill only what it leaves open,
        // instead of integrating the sky behind every hill and wall.
        if (RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()) {
            deferred=transform;
            deferredPolar=mode==1;
            return true;
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova nebula",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            draw(pass,mode==1?POLAR:PIPELINE,mode==1,transform);
        }
        return true;
    }

    /** Called right after the opaque terrain, before entities and particles. */
    public static void drawBehind(RenderPass pass) {
        var transform=deferred;
        if (transform==null) return;
        deferred=null;
        draw(pass,deferredPolar?POLAR_BEHIND:PIPELINE_BEHIND,deferredPolar,transform);
    }

    private static void draw(RenderPass pass,RenderPipeline pipeline,boolean polar,GpuBufferSlice transform) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        if (polar) pass.setUniform("Curtain",view,RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",transform);
        pass.draw(3,1,0,0);
    }
}
