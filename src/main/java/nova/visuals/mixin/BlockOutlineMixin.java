package nova.visuals.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.visuals.BlockOutline;
import nova.visuals.OutlineMotion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class BlockOutlineMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Unique private OutlineMotion novaVisuals$motion;
    @Unique private BlockOutlineRenderState novaVisuals$lastBlock;
    @Unique private float novaVisuals$width;
    @Unique private static final RenderType novaVisuals$surface=OutlineRenderType.novaVisuals$create(
            "nova_block_outline",RenderSetup.builder(BlockOutline.FILL).sortOnUpload().createRenderSetup());

    // Vanilla skips submitHitOutline as soon as the crosshair leaves the block.
    @Inject(method="submitBlockOutline",at=@At("HEAD"))
    private void novaVisuals$fadeOut(PoseStack poses,SubmitNodeCollector collector,LevelRenderState state,CallbackInfo ci) {
        var target=novaVisuals$lastBlock;
        if (target==null || state.blockOutlineRenderState!=null) return;
        var camera=state.cameraRenderState;
        float alpha=novaVisuals$motion.fade(false,System.nanoTime());
        if (alpha<=0 || !camera.isFirstPerson || !BlockOutline.active() || SharedConstants.DEBUG_SHAPES) {
            novaVisuals$lastBlock=null;
            novaVisuals$motion.reset();
            return;
        }
        var pos=target.pos();
        poses.pushPose();
        poses.translate(pos.getX()-camera.pos.x,pos.getY()-camera.pos.y,pos.getZ()-camera.pos.z);
        BlockOutline.submit(poses,collector,target,camera.pos,novaVisuals$width,target.isTranslucent(),
                novaVisuals$surface,novaVisuals$motion,alpha);
        poses.popPose();
    }

    // Vanilla has already checked reach, HUD visibility and permissions and translated to the hit block.
    @Inject(method="submitHitOutline",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$outline(PoseStack poses,SubmitNodeCollector collector,RenderType type,
            BlockOutlineRenderState target,int originalColor,float width,boolean translucent,CallbackInfo ci) {
        var camera=levelRenderState.cameraRenderState;
        if (SharedConstants.DEBUG_SHAPES || !camera.isFirstPerson || !BlockOutline.active() || target.shape().isEmpty()) {
            if (novaVisuals$motion!=null) novaVisuals$motion.reset();
            novaVisuals$lastBlock=null;
            return;
        }
        // High contrast submits a second, wider black outline first.
        if (novaVisuals$motion==null) novaVisuals$motion=new OutlineMotion();
        if (type!=RenderTypes.secondaryBlockOutline()) {
            novaVisuals$lastBlock=target;
            novaVisuals$width=width;
            float alpha=novaVisuals$motion.fade(true,System.nanoTime());
            BlockOutline.submit(poses,collector,target,camera.pos,width,translucent,novaVisuals$surface,novaVisuals$motion,alpha);
        }
        ci.cancel();
    }
}
