package nova.visuals.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server has just told the game about a new entity. Its owner and its exact speed are already known. */
@Mixin(ClientLevel.class)
abstract class PearlThrownMixin {
    @Inject(method="addEntity",at=@At("TAIL"))
    private void novaVisuals$pearl(Entity entity,CallbackInfo ci) { Boot.mod.added(entity); }
}
