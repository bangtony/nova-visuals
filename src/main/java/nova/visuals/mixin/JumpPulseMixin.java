package nova.visuals.mixin;

import net.minecraft.world.entity.LivingEntity;
import nova.visuals.JumpPulseRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class JumpPulseMixin {
    // Capture the takeoff surface before travel moves the player's feet.
    @Inject(method="jumpFromGround",at=@At("TAIL"))
    private void novaVisuals$takeoff(CallbackInfo ci) {
        if ((Object)this instanceof JumpPulseRenderer.JumpSource source) source.novaVisuals$recordJump();
    }
}
