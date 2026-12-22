package nova.visuals.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class TimeWeatherMixin {
    @Inject(method="getRainLevel",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$rain(float partialTick,CallbackInfoReturnable<Float> ci) {
        if ((Object)this instanceof ClientLevel && Boot.mod.overrideWeather())
            ci.setReturnValue(Boot.mod.rainLevel());
    }

    @Inject(method="getThunderLevel",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$thunder(float partialTick,CallbackInfoReturnable<Float> ci) {
        if ((Object)this instanceof ClientLevel && Boot.mod.overrideWeather())
            ci.setReturnValue(Boot.mod.thunderLevel());
    }
}
