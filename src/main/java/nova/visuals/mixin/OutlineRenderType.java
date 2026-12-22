package nova.visuals.mixin;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RenderType.class)
public interface OutlineRenderType {
    @Invoker("create")
    static RenderType novaVisuals$create(String name,RenderSetup setup) { throw new AssertionError(); }
}
