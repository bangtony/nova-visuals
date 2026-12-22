package nova.visuals.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Shatter cuts the boxes of the model the game really draws. */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
    @Accessor("cubes") List<ModelPart.Cube> novaVisuals$cubes();
    @Accessor("children") Map<String,ModelPart> novaVisuals$children();
}
