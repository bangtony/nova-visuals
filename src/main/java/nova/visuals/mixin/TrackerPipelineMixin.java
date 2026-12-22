package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import nova.boot.Boot;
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

    // New pipelines go into Core.pipelines.
    @Inject(method="<clinit>",at=@At("TAIL"))
    private static void novaVisuals$register(CallbackInfo ci) {
        for (var pipeline:Boot.pipelines(GUI_TEXTURED_SNIPPET)) register(pipeline);
    }
}
