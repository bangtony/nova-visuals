package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.util.Optional;
import java.util.OptionalDouble;

import static nova.visuals.Auras.Param.*;

/** A single depth-tested batch, local to this level's third-person avatar. */
public final class PlayerAuras {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/player_auras");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/player_auras"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private static RenderPipeline.Builder bats(String name) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/bats");
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    /** Small models that cover each other, so they write their depth. */
    public static final RenderPipeline BATS=bats("bats")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();
    /** Only the depth, so that nothing inside a translucent bat shows through. */
    public static final RenderPipeline BATS_DEPTH=bats("bats_depth")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_NONE)).build();
    public static final RenderPipeline BATS_GLOW=bats("bats_glow")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
    private static final int BAT_COUNT=20,BAT_QUADS=21;

    /** The light on the blocks around the player, added to the finished surfaces. */
    public static final RenderPipeline LIGHTS=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/aura_light"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/aura_light"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/aura_light"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();

    // The aura of this frame, while it is on the screen.
    private static PlayerAuras seen;
    private final Matrix4f lightView=new Matrix4f();
    private final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private float ambient=-1;
    private long lastFrame;
    private boolean shown,copied;

    private final Matrix4f params=new Matrix4f(),halo=new Matrix4f();
    private final Vector4f core=new Vector4f();
    private final Vector3f origin=new Vector3f();
    private double previous=Double.NaN,phase;

    private boolean visible(LevelRenderState state) {
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if (camera.isFirstPerson || !Auras.enabled || OPACITY.value==0 ||
                !state.playerRenderState.hasPlayer || player==null || player.isSpectator ||
                player.isInvisible || player.deathTime>0 || camera.entityRenderState.doesMobEffectBlockSky) {
            previous=Double.NaN;
            return false;
        }
        return true;
    }

    /** Moves the aura on, so that the light and the aura itself show the same moment. */
    public void prepare(LevelRenderState state) {
        shown=visible(state);
        seen=shown?this:null;
        if (!shown) {
            ambient=-1;
            if (copied && !Auras.enabled) close();
            return;
        }
        double now=state.gameTime+(double)state.worldPartialTicks;
        if (Double.isFinite(previous)) phase+=Math.clamp(now-previous,0.,4.)*.0005*SPEED.value;
        previous=now;
        var level=Minecraft.getInstance().level;
        if (LIGHT.value==0 || level==null) return;
        long time=System.nanoTime();
        float dt=(float)Math.clamp((time-lastFrame)*1e-9,0.,.1);
        lastFrame=time;
        var player=state.playerRenderState.avatarRenderState;
        float bright=ConstellationRenderer.brightness(level,spot.set(player.x,player.y+.5,player.z),state);
        ambient=ambient<0?bright:ambient+(bright-ambient)*(1-(float)Math.exp(-dt*4));
    }

    /** Runs after the surfaces are drawn and before the clouds. */
    public static void lightBlocks(LevelRenderState state,RenderTarget target) {
        if (seen!=null && LIGHT.value>0 && seen.ambient>=0 && target.getDepthTextureView()!=null) seen.light(state,target);
    }
    private void light(LevelRenderState state,RenderTarget target) {
        var device=RenderSystem.getDevice();
        ConstellationLight.capture(target);
        copied=true;
        var eye=state.cameraRenderState.pos;
        var player=state.playerRenderState.avatarRenderState;
        int style=Auras.style;
        lightView.set(state.cameraRenderState.viewRotationMatrix)
                .m03(.12f+.88f*ambient).m13(device.getDeviceInfo().isZZeroToOne()?1:2);
        origin.set((float)(player.x-eye.x),(float)(player.y-eye.y),(float)(player.z-eye.z));
        settings(style,(float)phase);
        if (style==Auras.NOCTURNE) {
            int rgb=Auras.light(style,0);
            core.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,core.w);
        }
        params.m11(1.7f*LIGHT.value*.01f*OPACITY.value*.01f*(1-.8f*ambient));
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova aura light",
                target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LIGHTS));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(lightView,core,origin,params));
            pass.draw(3,1,0,0);
        }
    }
    public void close() {
        seen=null;
        shown=false;
        if (copied) ConstellationLight.close();
        copied=false;
    }

    public void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if (!shown) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova auras",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            render(state,pass);
        }
    }

    public void draw(LevelRenderState state,RenderPass pass) {
        if (shown) render(state,pass);
    }

    private void render(LevelRenderState state,RenderPass pass) {
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        var eye=camera.pos;
        origin.set((float)(player.x-eye.x),(float)(player.y-eye.y),(float)(player.z-eye.z));
        drawStyle(pass,Auras.style,(float)phase,RenderSystem.getModelViewMatrixCopy(),origin);
    }

    static float scale(int style) {
        float radius=RADIUS.value*.01f;
        // At the smallest setting the sphere still needs room for the head and hands.
        return style==5 && radius<1f ? 1f+(radius-1f)*.19f : radius;
    }

    static float lift(int style,float scale) {
        if (style==5) return Math.max(1f-scale,.13f*(scale-1f));
        if (style==0) return Math.max(0f,1f-scale);
        return 0f;
    }

    private void settings(int style,float time) {
        int a=Auras.swatch(style,0),b=Auras.swatch(style,1);
        float scale=scale(style);
        core.set((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,time);
        params.m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(style)
              .m10(scale).m11(OPACITY.value*.01f).m12(GLOW.value*.01f).m13(lift(style,scale));
    }

    void drawStyle(RenderPass pass,int style,float time,Matrix4f view,Vector3f offset) {
        settings(style,time);
        if (style==Auras.NOCTURNE) { bats(pass,view,offset); return; }
        int quads=switch(style) {
            case 0 -> 3*192*2+3+68;
            case 1 -> 1+40+25+144; // hearth, volume slices, flame fronts, embers
            case 2 -> 1+8+8*8+52;
            case 3 -> 6*(24+2*8)+6+36; // bolts, forks, flashes, motes
            case 4 -> 12+72+36; // flowers, petals, pollen
            case 5 -> 64*32; // shield
            default -> 0;
        };
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms()
                .writeTransform(view,core,offset,params));
        EffectQuads.draw(pass,6*quads);
    }

    private void bats(RenderPass pass,Matrix4f view,Vector3f offset) {
        var uniforms=RenderSystem.getDynamicUniforms();
        params.m23(0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(OPACITY.value<90?BATS_DEPTH:BATS));
        pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,core,offset,params));
        EffectQuads.draw(pass,6*BAT_COUNT*BAT_QUADS);
        if (OPACITY.value<90) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BATS));
            EffectQuads.draw(pass,6*BAT_COUNT*BAT_QUADS);
        }
        // Dark wings do not shine by themselves, only bright ones and a glow above the usual one.
        int skin=Auras.swatch(Auras.NOCTURNE,1),light=Auras.light(Auras.NOCTURNE,1);
        float g=GLOW.value*.01f,seen=OPACITY.value*.01f/255;
        float own=.32f*g*seen*Math.max(skin>>16&255,Math.max(skin>>8&255,skin&255))/255,common=.18f*Math.max(0,g-1)*seen;
        // Another matrix, because the game takes a changed one for the same uniform.
        halo.set(params);
        halo.m20(Math.max((skin>>16&255)*own,(light>>16&255)*common))
            .m21(Math.max((skin>>8&255)*own,(light>>8&255)*common))
            .m22(Math.max((skin&255)*own,(light&255)*common)).m23(1);
        if (Math.max(halo.m20(),Math.max(halo.m21(),halo.m22()))<.006f) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(BATS_GLOW));
        pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,core,offset,halo));
        EffectQuads.draw(pass,6*BAT_COUNT);
    }
}
