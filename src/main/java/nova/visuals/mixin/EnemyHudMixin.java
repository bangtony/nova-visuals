package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class EnemyHudMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private static Identifier HOTBAR_SELECTION_SPRITE;
    @Shadow private boolean canRenderCrosshairForSpectator(HitResult hitResult) { throw new AssertionError(); }

    @Inject(method="extractRenderState",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/gui/Hud;extractBossOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            shift=At.Shift.AFTER))
    private void novaVisuals$enemy(GuiGraphicsExtractor graphics,DeltaTracker delta,CallbackInfo ci) {
        Boot.mod.hud(graphics,delta);
    }

    @Inject(method="extractCrosshair",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$crosshair(GuiGraphicsExtractor graphics,DeltaTracker delta,CallbackInfo ci) {
        if (!minecraft.options.getCameraType().isFirstPerson()) return;
        if (minecraft.gameMode!=null && minecraft.gameMode.getPlayerMode()==GameType.SPECTATOR
                && !canRenderCrosshairForSpectator(minecraft.hitResult)) return;
        if (Boot.mod.crosshair(graphics)) ci.cancel();
    }

    @Redirect(method="extractItemHotbar",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void novaVisuals$smoothHotbar(GuiGraphicsExtractor graphics,RenderPipeline pipeline,
                                          Identifier sprite,int x,int y,int width,int height) {
        if (HOTBAR_SELECTION_SPRITE.equals(sprite) && minecraft.player!=null) {
            x=Boot.mod.hotbarSelectionX(x,minecraft.player.getInventory().getSelectedSlot());
        }
        graphics.blitSprite(pipeline,sprite,x,y,width,height);
    }

    @Inject(method="onDisconnected",at=@At("HEAD"))
    private void novaVisuals$reset(CallbackInfo ci) { Boot.mod.disconnected(); }
}
