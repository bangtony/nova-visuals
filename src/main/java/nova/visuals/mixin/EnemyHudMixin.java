package nova.visuals.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import nova.visuals.EnemyHud;
import nova.visuals.PlayerArrows;
import nova.visuals.PotionHud;
import nova.visuals.ArmorHud;
import nova.visuals.InventoryHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class EnemyHudMixin {
    @Inject(method="extractRenderState",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/gui/Hud;extractBossOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            shift=At.Shift.AFTER))
    private void novaVisuals$enemy(GuiGraphicsExtractor graphics,DeltaTracker delta,CallbackInfo ci) {
        PlayerArrows.render(graphics,delta);
        nova.visuals.Minimap.render(graphics);
        InventoryHud.render(graphics);
        ArmorHud.render(graphics);
        EnemyHud.render(graphics);
        PotionHud.render(graphics);
    }

    @Inject(method="onDisconnected",at=@At("HEAD"))
    private void novaVisuals$reset(CallbackInfo ci) { nova.visuals.Minimap.release(); PlayerArrows.reset(); EnemyHud.reset(); ArmorHud.reset(); InventoryHud.reset(); PotionHud.reset(); }
}
