package nova.visuals.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class ShatterEntityMixin {
    @Inject(method="extractEntity",at=@At("RETURN"))
    private void novaVisuals$remember(Entity entity,float partial,CallbackInfoReturnable<EntityRenderState> ci) {
        Boot.mod.extracted(entity,ci.getReturnValue());
    }
    @Inject(method="shouldRender",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$broken(Entity entity,Frustum frustum,double x,double y,double z,float partial,
                                    CallbackInfoReturnable<Boolean> ci) {
        if(Boot.mod.hides(entity)) ci.setReturnValue(false);
    }
}
