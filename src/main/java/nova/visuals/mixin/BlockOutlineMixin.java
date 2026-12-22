package nova.visuals.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class BlockOutlineMixin {
    @Shadow @Final private LevelRenderState levelRenderState;

    // Vanilla skips submitHitOutline as soon as the crosshair leaves the block.
    @Inject(method="submitBlockOutline",at=@At("HEAD"))
    private void novaVisuals$fadeOut(PoseStack poses,SubmitNodeCollector collector,LevelRenderState state,CallbackInfo ci) {
        Boot.mod.outlineFade(poses,collector,state);
    }
    @Inject(method="submitHitOutline",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$outline(PoseStack poses,SubmitNodeCollector collector,RenderType type,
            BlockOutlineRenderState target,int originalColor,float width,boolean translucent,CallbackInfo ci) {
        if (Boot.mod.outline(levelRenderState,poses,collector,type,target,width,translucent)) ci.cancel();
    }
}
