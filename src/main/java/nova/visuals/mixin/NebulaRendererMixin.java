package nova.visuals.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import nova.visuals.NebulaSky;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class NebulaRendererMixin {
    @Shadow @Final private RenderTarget renderTarget;

    @Inject(method="close",at=@At("HEAD"))
    private void novaVisuals$release(CallbackInfo ci) { NebulaSky.release(); }

    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$draw(GpuBufferSlice fog,SkyRenderState state,CallbackInfo ci) {
        if (NebulaSky.render(renderTarget,fog,state)) ci.cancel();
    }
}
