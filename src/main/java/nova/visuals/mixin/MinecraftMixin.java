package nova.visuals.mixin;

import com.mojang.blaze3d.systems.TimerQuery;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.resources.Identifier;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Shadow @Final private TimerQuery timerQuery;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void novaVisuals$start(CallbackInfo ci) { Boot.mod.start((Minecraft)(Object)this); }

    @Inject(method="tick",at=@At("TAIL"))
    private void novaVisuals$tick(CallbackInfo ci) { Boot.mod.tick((Minecraft)(Object)this); }

    @Inject(method="close",at=@At("HEAD"))
    private void novaVisuals$stop(CallbackInfo ci) { Boot.mod.stop((Minecraft)(Object)this); }

    // Request vanilla GPU timestamps only here, without changing the player's debug settings.
    @Redirect(method="renderFrame", at=@At(value="INVOKE",
            target="Lnet/minecraft/client/gui/components/debug/DebugScreenEntryList;isCurrentlyEnabled(Lnet/minecraft/resources/Identifier;)Z"))
    private boolean novaVisuals$measureGpu(DebugScreenEntryList entries,Identifier entry) {
        return entry.equals(DebugScreenEntries.GPU_UTILIZATION) && Boot.mod.wantsGpuTime((Minecraft)(Object)this)
                || entries.isCurrentlyEnabled(entry);
    }
    @Inject(method="renderFrame", at=@At(value="INVOKE",
            target="Lcom/mojang/blaze3d/systems/TimerQuery;beginProfile()V"))
    private void novaVisuals$gpuSample(CallbackInfo ci) {
        // getStatus() has already collected the previous result. get() only reads cached data.
        var game=(Minecraft)(Object)this;
        if (Boot.mod.wantsGpuTime(game)) Boot.mod.gpuTime(game,timerQuery.get());
    }
}
