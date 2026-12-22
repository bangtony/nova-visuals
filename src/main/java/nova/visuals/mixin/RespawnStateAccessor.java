package nova.visuals.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A dead player takes no damage until its client asks to respawn. The PvP opponent has no client. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface RespawnStateAccessor {
    @Accessor("waitingForRespawn") void novaVisuals$waitingForRespawn(boolean waiting);
}
