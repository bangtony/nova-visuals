package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Finds the jumps and landings of the local player. */
final class JumpWatch {
    private LocalPlayer watched;
    private double peak=Double.NEGATIVE_INFINITY;
    private Vec3 origin;

    private void watch(LocalPlayer player) {
        if(watched==player) return;
        watched=player;
        peak=Double.NEGATIVE_INFINITY;
        origin=null;
    }
    /** The takeoff surface before travel moves the player's feet. */
    void jumped(LocalPlayer player) {
        watch(player);
        if(player.onGround() && player.getDeltaMovement().y>0 && origin==null) origin=player.position();
    }
    // Observe completed physics ticks. A touch-down consumes the airborne interval
    // once, including when the next tick starts another jump with Space held.
    void moved(LocalPlayer player) {
        watch(player);
        Vec3 from=origin;
        origin=null;
        if(!JumpPulseRenderer.enabled() || player!=Minecraft.getInstance().player
                || !player.isAlive() || player.isSpectator() || player.getAbilities().flying
                || player.isPassenger() || player.isInWater() || player.isInLava()) {
            peak=Double.NEGATIVE_INFINITY;
        } else if(!player.onGround()) {
            // A jump callback alone isn't a second departure. Accept the first
            // upward tick and wait for real ground contact before rearming.
            if(!JumpPulseRenderer.landingMode() && from!=null && player.getY()>from.y && peak==Double.NEGATIVE_INFINITY)
                JumpPulseRenderer.trigger(player,from);
            peak=Math.max(peak,player.getY());
        } else {
            // Ignore momentary contact changes on almost flat terrain.
            if(JumpPulseRenderer.landingMode() && peak-player.getY()>.08) JumpPulseRenderer.trigger(player,player.position());
            peak=Double.NEGATIVE_INFINITY;
        }
    }
    void clear() {
        watched=null;
        origin=null;
    }
}
