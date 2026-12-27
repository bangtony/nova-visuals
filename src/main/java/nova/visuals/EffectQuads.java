package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

/** All four corners are evaluated once, including for procedural geometry.
 * Grow the engine-owned index buffer only outside render passes. */
public final class EffectQuads {
    private EffectQuads() {}

    public static void prepareWorld() {
        if(Auras.enabled || HudSettings.active(WorldEffect.PARTICLES)) prepare(6*2048);
        else if(Constellations.enabled || PearlHelper.effective())
            prepare(Constellations.enabled?Math.max(ConstellationRenderer.INDICES,PearlRenderer.INDICES):PearlRenderer.INDICES);
    }

    static void prepare(int indices) {
        if(indices>0) RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(indices);
    }

    static void draw(RenderPass pass,int indices) {
        var quads=RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setIndexBuffer(quads.getBuffer(),quads.type());
        pass.drawIndexed(indices,1,0,0,0);
    }
    /** Some of the quads of a buffer. */
    static void draw(RenderPass pass,int first,int count) {
        var quads=RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setIndexBuffer(quads.getBuffer(),quads.type());
        pass.drawIndexed(6*count,1,6*first,0,0);
    }
}
