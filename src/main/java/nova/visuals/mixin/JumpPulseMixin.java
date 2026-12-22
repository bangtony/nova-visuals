package nova.visuals.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class JumpPulseMixin {
    // Capture the takeoff surface before travel moves the player's feet.
    @Inject(method="jumpFromGround",at=@At("TAIL"))
    private void novaVisuals$takeoff(CallbackInfo ci) {
        if ((Object)this instanceof LocalPlayer player) Boot.mod.jumped(player);
    }
}
