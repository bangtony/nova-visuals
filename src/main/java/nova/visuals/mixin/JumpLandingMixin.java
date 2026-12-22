package nova.visuals.mixin;

import net.minecraft.client.player.LocalPlayer;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
abstract class JumpLandingMixin {
    @Inject(method="tick",at=@At("TAIL"))
    private void novaVisuals$moved(CallbackInfo ci) { Boot.mod.moved((LocalPlayer)(Object)this); }
}
