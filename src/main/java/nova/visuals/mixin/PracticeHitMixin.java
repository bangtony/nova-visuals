package nova.visuals.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import nova.visuals.PracticeArena;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
abstract class PracticeHitMixin {
    @Inject(method="attack",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$practice(Player attacker,Entity target,CallbackInfo ci) {
        if (PracticeArena.hit(attacker,target)) ci.cancel();
    }
}
