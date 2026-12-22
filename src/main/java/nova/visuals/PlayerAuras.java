package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.client.renderer.state.level.LevelRenderState;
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

    private final Matrix4f params=new Matrix4f();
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

    public void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if (!visible(state)) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova auras",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            render(state,pass);
        }
    }

    public void draw(LevelRenderState state,RenderPass pass) {
        if (visible(state)) render(state,pass);
    }

    private void render(LevelRenderState state,RenderPass pass) {
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        double now=state.gameTime+(double)state.worldPartialTicks;
        if (Double.isFinite(previous)) phase+=Math.clamp(now-previous,0.,4.)*.0005*SPEED.value;
        previous=now;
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

    void drawStyle(RenderPass pass,int style,float time,Matrix4f view,Vector3f offset) {
        int a=Auras.swatch(style,0),b=Auras.swatch(style,1);
        float scale=scale(style);
        core.set((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,time);
        params.m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(style)
              .m10(scale).m11(OPACITY.value*.01f).m12(GLOW.value*.01f).m13(lift(style,scale));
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
}
