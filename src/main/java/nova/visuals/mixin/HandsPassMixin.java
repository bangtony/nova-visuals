package nova.visuals.mixin;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import nova.visuals.HandLayer;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import nova.visuals.Hands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
abstract class HandsPassMixin {
    @Redirect(method="renderItemInHand",at=@At(value="INVOKE",
        target="Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
    private RenderPass novaVisuals$handLayer(CommandEncoder encoder,Supplier<String> name,GpuTextureView color,
            Optional<Vector4fc> clear,GpuTextureView depth,OptionalDouble depthClear) {
        return HandLayer.begin(encoder,name,color,clear,depth,depthClear);
    }

    @Inject(method="renderItemInHand",at=@At("RETURN"))
    private void novaVisuals$resolveHands(CallbackInfo ci) { HandLayer.resolve(); }

    // Draw with the same projection and depth attachment as the vanilla arm.
    @Redirect(method="renderItemInHand",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V"))
    private void novaVisuals$blade(RenderPass pass,FeatureRenderDispatcher.PreparedFrame frame) {
        FeatureRenderDispatcher.renderAllFeatures(pass,frame);
        Hands.renderHand(pass);
    }
}
