package nova.visuals.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import nova.visuals.JumpPulseRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
abstract class JumpLandingMixin implements JumpPulseRenderer.JumpSource {
    @Unique private double novaVisuals$peak=Double.NEGATIVE_INFINITY;
    @Unique private Vec3 novaVisuals$origin;

    @Override public void novaVisuals$recordJump() {
        LocalPlayer player=(LocalPlayer)(Object)this;
        if(player.onGround() && player.getDeltaMovement().y>0 && novaVisuals$origin==null)
            novaVisuals$origin=player.position();
    }

    // Observe completed physics ticks. A touch-down consumes the airborne interval
    // once, including when the next tick starts another jump with Space held.
    @Inject(method="tick",at=@At("TAIL"))
    private void novaVisuals$land(CallbackInfo ci) {
        LocalPlayer player=(LocalPlayer)(Object)this;
        Vec3 origin=novaVisuals$origin;
        novaVisuals$origin=null;
        if(!JumpPulseRenderer.enabled() || player!=Minecraft.getInstance().player
                || !player.isAlive() || player.isSpectator() || player.getAbilities().flying
                || player.isPassenger() || player.isInWater() || player.isInLava()) {
            novaVisuals$peak=Double.NEGATIVE_INFINITY;
        } else if(!player.onGround()) {
            // A jump callback alone isn't a second departure. Accept the first
            // upward tick and wait for real ground contact before rearming.
            if(!JumpPulseRenderer.landingMode() && origin!=null && player.getY()>origin.y
                    && novaVisuals$peak==Double.NEGATIVE_INFINITY)
                JumpPulseRenderer.trigger(player,origin);
            novaVisuals$peak=Math.max(novaVisuals$peak,player.getY());
        } else {
            // Ignore momentary contact changes on almost flat terrain.
            if(JumpPulseRenderer.landingMode() && novaVisuals$peak-player.getY()>.08)
                JumpPulseRenderer.trigger(player,player.position());
            novaVisuals$peak=Double.NEGATIVE_INFINITY;
        }
    }
}
