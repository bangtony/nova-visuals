package nova.visuals.mixin;

import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import nova.boot.Boot;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
abstract class TrackerGearMixin {
    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;

    @Inject(method="render",at=@At("HEAD"))
    private void novaVisuals$start(CallbackInfo ci) { Boot.mod.guiStart(); }

    @Inject(method="endFrame",at=@At("HEAD"))
    private void novaVisuals$end(CallbackInfo ci) { Boot.mod.guiEnd(); }

    @Inject(method="invalidateItemAtlas",at=@At("HEAD"))
    private void novaVisuals$reload(CallbackInfo ci) { Boot.mod.guiReload(); }

    @Inject(method="close",at=@At("HEAD"))
    private void novaVisuals$close(CallbackInfo ci) { Boot.mod.guiClosed(); }

    // Intercept before vanilla rasterizes the item at 16 * GUI scale.
    @Inject(method="lambda$prepareItemElements$0",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$item(MutableBoolean oversized,GuiItemAtlas vanilla,GuiItemRenderState item,CallbackInfo ci) {
        if (Boot.mod.guiItem(renderState,featureRenderDispatcher,item)) ci.cancel();
    }
}
