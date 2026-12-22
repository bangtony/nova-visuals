package nova.visuals.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class EnemyDamageMixin {
    // At RETURN vanilla has dispatched the packet on the game thread.
    @Inject(method="handleDamageEvent",at=@At("RETURN"))
    private void novaVisuals$confirmedHit(ClientboundDamageEventPacket packet,CallbackInfo ci) {
        Boot.mod.damage(packet);
    }
}
