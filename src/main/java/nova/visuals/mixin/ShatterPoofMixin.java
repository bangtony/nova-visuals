package nova.visuals.mixin;

import net.minecraft.world.entity.LivingEntity;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A body that broke into shards does not vanish in a puff of smoke afterwards. */
@Mixin(LivingEntity.class)
abstract class ShatterPoofMixin {
    @Inject(method="makePoofParticles",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$noSmoke(CallbackInfo ci) {
        var self=(LivingEntity)(Object)this;
        if(self.level().isClientSide() && Boot.mod.hides(self)) ci.cancel();
    }
}
