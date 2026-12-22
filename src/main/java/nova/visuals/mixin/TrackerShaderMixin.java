package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.client.renderer.ShaderManager$Configs")
abstract class TrackerShaderMixin {
    @Inject(method="getShader",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$source(Identifier id,ShaderType type,CallbackInfoReturnable<String> ci) {
        var source=Boot.mod.shader(id,type);
        if (source!=null) ci.setReturnValue(source);
    }
}
