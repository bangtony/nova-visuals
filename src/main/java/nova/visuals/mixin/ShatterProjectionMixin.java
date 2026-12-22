package nova.visuals.mixin;

import net.minecraft.client.renderer.GameRenderer;
import nova.boot.Boot;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GameRenderer.class)
abstract class ShatterProjectionMixin {
    // The projection of the world with the bobbing of the camera already in it.
    @ModifyArg(method="renderLevel",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private Matrix4f novaVisuals$projection(Matrix4f projection) {
        Boot.mod.projection(projection);
        return projection;
    }
}
