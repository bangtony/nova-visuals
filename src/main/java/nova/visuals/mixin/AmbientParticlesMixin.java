package nova.visuals.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.visuals.AmbientParticles;
import nova.visuals.ConstellationRenderer;
import nova.visuals.JumpPulseRenderer;
import nova.visuals.PlayerTrails;
import nova.visuals.PlayerAuras;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class AmbientParticlesMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow @Final private GameRenderer gameRenderer;
    @Unique private final PlayerTrails novaVisuals$trails=new PlayerTrails();
    @Unique private final PlayerAuras novaVisuals$auras=new PlayerAuras();
    @Unique private final JumpPulseRenderer novaVisuals$pulses=new JumpPulseRenderer();

    @Inject(method="render",at=@At("HEAD"))
    private void novaVisuals$sampleTrails(CallbackInfo ci) {
        nova.visuals.EffectQuads.prepareWorld();
        novaVisuals$trails.prepare(levelRenderState);
        novaVisuals$pulses.prepare(levelRenderState);
        ConstellationRenderer.prepare(levelRenderState);
    }

    @Inject(method="executeSolid",at=@At(value="INVOKE",shift=At.Shift.AFTER,
            target="Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V"))
    private void novaVisuals$sky(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                 RenderPass pass, CallbackInfo ci) {
        nova.visuals.NebulaSky.drawBehind(pass);
    }

    @Inject(method="executeSolid",at=@At("TAIL"))
    private void novaVisuals$ambient(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                     RenderPass pass, CallbackInfo ci) {
        novaVisuals$pulses.draw(levelRenderState,pass);
        AmbientParticles.draw(levelRenderState,pass);
        novaVisuals$trails.draw(pass);
    }

    // The skin and held items can be translucent draws. Composite the aura
    // after those draws, with the level depth buffer still attached.
    @Inject(method="executeClassicTransparency",at=@At("TAIL"))
    private void novaVisuals$aurasClassic(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame frame,
                                         RenderPass pass, CallbackInfo ci) {
        novaVisuals$auras.draw(levelRenderState,pass);
        ConstellationRenderer.defer();
    }

    @Inject(method="executeOit",at=@At("TAIL"))
    private void novaVisuals$aurasOit(CallbackInfo ci) {
        novaVisuals$auras.drawAfterOit(levelRenderState,gameRenderer.mainRenderTarget());
        ConstellationRenderer.drawAfterOit(levelRenderState,gameRenderer.mainRenderTarget());
    }

    @Inject(method="render",at=@At("RETURN"))
    private void novaVisuals$finishTrails(CallbackInfo ci) {
        novaVisuals$trails.finish();
        ConstellationRenderer.finishFrame();
    }

    @Inject(method={"resetLevelRenderData","close"},at=@At("HEAD"))
    private void novaVisuals$clearTrails(CallbackInfo ci) {
        novaVisuals$trails.close();
        novaVisuals$pulses.close();
        ConstellationRenderer.close();
    }
}
