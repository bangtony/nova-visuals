package nova.visuals.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandsMixin {
    @Shadow private void renderPlayerHand(PoseStack stack,SubmitNodeCollector nodes,int light,
            HumanoidArm arm,PlayerRenderState player) { throw new AssertionError(); }

    @Inject(method="renderPlayerArm",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$grip(PoseStack stack,SubmitNodeCollector nodes,int light,float equip,
            float swing,HumanoidArm arm,PlayerRenderState player,CallbackInfo ci) {
        var pose=Boot.mod.handPose(stack,light,equip,swing,arm,player);
        if (pose==null) return;
        stack.pushPose();
        stack.mulPose(pose);
        renderPlayerHand(stack,nodes,light,arm,player);
        stack.popPose();
        if (player.firstPersonHandsAndItems.offHandItem.isEmpty()) {
            stack.pushPose();
            stack.mulPose(Boot.mod.supportPose());
            renderPlayerHand(stack,nodes,light,arm==HumanoidArm.RIGHT?HumanoidArm.LEFT:HumanoidArm.RIGHT,player);
            stack.popPose();
        }
        ci.cancel();
    }

    @Inject(method="applyItemArmTransform",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$itemTransform(PoseStack stack,HumanoidArm arm,float equip,CallbackInfo ci) {
        if (Boot.mod.itemTransform(stack,arm,equip)) ci.cancel();
    }

    @Inject(method="swingArm",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$swingArm(float swingProgress,PoseStack stack,int direction,HumanoidArm arm,CallbackInfo ci) {
        if (Boot.mod.swingArm(swingProgress,stack,direction,arm)) ci.cancel();
    }
}
