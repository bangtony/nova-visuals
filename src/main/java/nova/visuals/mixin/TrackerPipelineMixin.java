package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import nova.visuals.TrackerPipelines;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderPipelines.class)
abstract class TrackerPipelineMixin {
    @Shadow @Final private static RenderPipeline.Snippet GUI_TEXTURED_SNIPPET;
    @Shadow private static RenderPipeline register(RenderPipeline pipeline) { throw new AssertionError(); }

    @Inject(method="<clinit>",at=@At("TAIL"))
    private static void novaVisuals$registerTracker(CallbackInfo ci) {
        TrackerPipelines.init(GUI_TEXTURED_SNIPPET);
        register(nova.visuals.NebulaSky.PIPELINE);
        register(nova.visuals.NebulaSky.POLAR);
        register(nova.visuals.NebulaSky.FIELD);
        register(nova.visuals.NebulaSky.PIPELINE_BEHIND);
        register(nova.visuals.NebulaSky.POLAR_BEHIND);
        register(nova.visuals.AmbientParticles.PIPELINE);
        register(nova.visuals.AtmosphericFog.PIPELINE);
        register(nova.visuals.PlayerTrails.PIPELINE);
        register(nova.visuals.PlayerTrails.MODELS);
        register(nova.visuals.PlayerAuras.PIPELINE);
        register(nova.visuals.ConstellationRenderer.PIPELINE);
        register(nova.visuals.ConstellationRenderer.LIGHT_PIPELINE);
        register(nova.visuals.JumpPulseRenderer.PIPELINE);
        register(nova.visuals.BlockOutline.FILL);
        register(nova.visuals.BlockOutline.PREVIEW);
        register(nova.visuals.EffectPreviews.AVATAR);
        register(nova.visuals.Hands.PIPELINE);
        register(nova.visuals.HandLayer.RESOLVE);
        register(nova.visuals.EffectPreviews.BACKLIGHT);
        register(TrackerPipelines.capture);
        register(TrackerPipelines.blur);
        register(TrackerPipelines.glass);
        register(TrackerPipelines.arrows);
        register(TrackerPipelines.menuGlass);
        register(nova.visuals.Minimap.TERRAIN);
        register(nova.visuals.Minimap.MARKER);
        register(TrackerPipelines.minimap);
        register(TrackerPipelines.grid);
        register(TrackerPipelines.potion);
        register(TrackerPipelines.text);
        register(TrackerPipelines.trailPreview);
        register(TrackerPipelines.face);
        register(TrackerPipelines.health);
        register(TrackerPipelines.gear);
    }
}
