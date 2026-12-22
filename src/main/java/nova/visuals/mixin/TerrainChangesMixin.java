package nova.visuals.mixin;

import net.minecraft.client.renderer.extract.LevelExtractor;
import nova.visuals.TerrainChanges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class TerrainChangesMixin {
    // Includes block edits, lighting engine notifications and section range updates.
    @Inject(method="setSectionDirty(IIIZ)V",at=@At("HEAD"))
    private void novaVisuals$terrain(int x,int y,int z,boolean immediate,CallbackInfo ci) {
        TerrainChanges.changed(x,z);
    }
}
