package nova.visuals.mixin;

import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.client.ClientClockManager$ClientClockInstance")
abstract class ClockMixin {
    @Inject(method="totalTicks",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$timeTicks(CallbackInfoReturnable<Long> ci) {
        if (Boot.mod.overrideTime()) ci.setReturnValue(Boot.mod.targetTicks());
    }

    @Inject(method="partialTick",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$partialTick(CallbackInfoReturnable<Float> ci) {
        if (Boot.mod.overrideTime()) ci.setReturnValue(0f);
    }
}
