package nova.visuals.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class NebulaExtractMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow private ClientLevel level;

    @Inject(method="extract",at=@At("TAIL"))
    private void novaVisuals$atmosphere(CallbackInfo ci) {
        Boot.mod.extract(level,levelRenderState);
    }
}
