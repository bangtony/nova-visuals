package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Map;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderPipelines.class)
public interface PipelinesAccessor {
    @Accessor("PIPELINES_BY_LOCATION")
    static Map<Identifier,RenderPipeline> novaVisuals$all() { throw new AssertionError(); }
}
