package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import nova.visuals.mixin.OutlineRenderType;

/** Remembers the last outlined block, so that its outline can fade out. */
final class OutlineFade {
    private OutlineMotion motion;
    private BlockOutlineRenderState lastBlock;
    private float width;
    private RenderType surface;

    private RenderType surface() {
        if (surface==null) surface=OutlineRenderType.novaVisuals$create("nova_block_outline",
                RenderSetup.builder(BlockOutline.FILL).sortOnUpload().createRenderSetup());
        return surface;
    }
    // Vanilla skips submitHitOutline as soon as the crosshair leaves the block.
    void fadeOut(PoseStack poses,SubmitNodeCollector collector,LevelRenderState state) {
        var target=lastBlock;
        if (target==null || state.blockOutlineRenderState!=null) return;
        var camera=state.cameraRenderState;
        float alpha=motion.fade(false,System.nanoTime());
        if (alpha<=0 || !camera.isFirstPerson || !BlockOutline.active() || SharedConstants.DEBUG_SHAPES) {
            lastBlock=null;
            motion.reset();
            return;
        }
        var pos=target.pos();
        poses.pushPose();
        poses.translate(pos.getX()-camera.pos.x,pos.getY()-camera.pos.y,pos.getZ()-camera.pos.z);
        BlockOutline.submit(poses,collector,target,camera.pos,width,target.isTranslucent(),surface(),motion,alpha);
        poses.popPose();
    }
    // Vanilla has already checked reach, HUD visibility and permissions and translated to the hit block.
    boolean draw(LevelRenderState level,PoseStack poses,SubmitNodeCollector collector,RenderType type,
                 BlockOutlineRenderState target,float width,boolean translucent) {
        var camera=level.cameraRenderState;
        if (SharedConstants.DEBUG_SHAPES || !camera.isFirstPerson || !BlockOutline.active() || target.shape().isEmpty()) {
            if (motion!=null) motion.reset();
            lastBlock=null;
            return false;
        }
        // High contrast submits a second, wider black outline first.
        if (motion==null) motion=new OutlineMotion();
        if (type!=RenderTypes.secondaryBlockOutline()) {
            lastBlock=target;
            this.width=width;
            float alpha=motion.fade(true,System.nanoTime());
            BlockOutline.submit(poses,collector,target,camera.pos,width,translucent,surface(),motion,alpha);
        }
        return true;
    }
}
