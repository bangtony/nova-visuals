package nova.visuals.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class AmbientParticlesMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow @Final private GameRenderer gameRenderer;

    @Inject(method="render",at=@At("HEAD"))
    private void novaVisuals$frame(CallbackInfo ci) { Boot.mod.frame(levelRenderState); }

    @Inject(method="executeSolid",at=@At(value="INVOKE",shift=At.Shift.AFTER,
            target="Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V"))
    private void novaVisuals$sky(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                 RenderPass pass, CallbackInfo ci) {
        Boot.mod.behindTerrain(pass);
    }
    @Inject(method="executeSolid",at=@At("TAIL"))
    private void novaVisuals$solid(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                   RenderPass pass, CallbackInfo ci) {
        Boot.mod.solid(levelRenderState,pass);
    }
    // The skin and held items can be translucent draws. Composite the aura
    // after those draws, with the level depth buffer still attached.
    @Inject(method="executeClassicTransparency",at=@At("TAIL"))
    private void novaVisuals$translucent(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                         RenderPass pass, CallbackInfo ci) {
        Boot.mod.translucent(levelRenderState,pass);
    }
    @Inject(method="executeOit",at=@At("TAIL"))
    private void novaVisuals$afterOit(CallbackInfo ci) { Boot.mod.afterOit(levelRenderState,gameRenderer.mainRenderTarget()); }

    @Inject(method="render",at=@At("RETURN"))
    private void novaVisuals$frameEnd(CallbackInfo ci) { Boot.mod.frameEnd(); }

    @Inject(method={"resetLevelRenderData","close"},at=@At("HEAD"))
    private void novaVisuals$closed(CallbackInfo ci) { Boot.mod.worldClosed(); }
}
