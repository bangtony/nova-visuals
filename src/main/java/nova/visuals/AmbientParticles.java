package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.FogType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Camera-facing quads in the solid world pass, depth tested without writing depth. */
public final class AmbientParticles {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/ambient_particles");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/ambient_particles"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .build();
    private static final Matrix4f[] MODES={new Matrix4f().m00(0),new Matrix4f(),new Matrix4f().m00(2)};
    private AmbientParticles() {}

    public static void draw(LevelRenderState state,RenderPass pass) {
        var settings=WorldEffect.PARTICLES;
        var camera=state.cameraRenderState;
        if (!HudSettings.active(settings) || camera.fogType!=FogType.NONE
                || camera.entityRenderState.doesMobEffectBlockSky) return;
        var pos=camera.pos;
        // Wrap in world space, keeping the full particle field stable at tile boundaries.
        var origin=new Vector3f((float)(pos.x%48),(float)(pos.y%48),(float)(pos.z%48));
        var transform=RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                new Vector4f(settings.tint(),settings.time()),origin,MODES[settings.mode]);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("DynamicTransforms",transform);
        EffectQuads.draw(pass,6*1024);
    }
}
