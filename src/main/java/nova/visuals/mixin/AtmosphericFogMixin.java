package nova.visuals.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class AtmosphericFogMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow @Final private GameRenderer gameRenderer;
    @Shadow @Final private CloudRenderer cloudRenderer;
    @Unique private CloudStatus novaVisuals$clouds;

    // Classic clouds write depth. Draw them after the fog so that the shader
    // sees water and terrain depth, even with clouds immediately overhead.
    @Redirect(method="executeClassicTransparency",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/renderer/CloudRenderer;render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    private void novaVisuals$deferClouds(CloudRenderer renderer,CloudStatus status,RenderPass pass) {
        if (Boot.mod.delaysClouds(levelRenderState,gameRenderer.mainRenderTarget())) novaVisuals$clouds=status;
        else renderer.render(status,pass);
    }

    // In OIT mode this point precedes the separate transparency and cloud passes.
    @Inject(method="lambda$addMainPass$0",at=@At(value="INVOKE",ordinal=0,shift=At.Shift.AFTER,
            target="Lcom/mojang/renderpearl/api/commands/RenderPass;close()V"))
    private void novaVisuals$drawFog(CallbackInfo ci) {
        var target=gameRenderer.mainRenderTarget();
        Boot.mod.surfaces(levelRenderState,target);
        if (novaVisuals$clouds!=null) {
            var status=novaVisuals$clouds;
            novaVisuals$clouds=null;
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    ()->"Nova native clouds",target.getColorTextureView(),Optional.empty(),
                    target.getDepthTextureView(),OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                cloudRenderer.render(status,pass);
            }
        }
        Boot.mod.effects(levelRenderState,target);
    }

    @Inject(method={"resetLevelRenderData","close"},at=@At("HEAD"))
    private void novaVisuals$resetFog(CallbackInfo ci) {
        novaVisuals$clouds=null;
    }
}
