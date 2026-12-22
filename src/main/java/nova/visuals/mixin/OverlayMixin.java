package nova.visuals.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws above the HUD and every screen. */
@Mixin(Gui.class)
abstract class OverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GuiRenderState guiRenderState;

    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void novaVisuals$overlay(DeltaTracker delta,boolean level,boolean loaded,CallbackInfo ci) {
        Boot.mod.overlay(minecraft,guiRenderState);
    }
}
