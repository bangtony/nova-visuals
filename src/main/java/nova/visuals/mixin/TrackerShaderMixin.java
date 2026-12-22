package nova.visuals.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.Identifier;
import nova.visuals.TrackerPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Fabric Loader alone does not add mod assets to the vanilla pack repository.
@Mixin(targets="net.minecraft.client.renderer.ShaderManager$Configs")
abstract class TrackerShaderMixin {
    @Inject(method="getShader",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$source(Identifier id,ShaderType type,CallbackInfoReturnable<String> ci) {
        if (!id.getNamespace().equals("nova_visuals")) return;
        boolean vertex=type==ShaderType.VERTEX && (id.getPath().equals("core/nebula") || id.getPath().equals("core/atmosphere")
                || id.getPath().equals("core/map_terrain") || id.getPath().equals("core/map_marker")
                || id.getPath().equals("core/block_outline") || id.getPath().equals("core/player_arrows")
                || id.getPath().equals("core/ambient_particles") || id.getPath().equals("core/player_trails")
                || id.getPath().equals("core/trail_models") || id.getPath().equals("core/player_auras") || id.getPath().equals("core/jump_pulse")
                || id.getPath().equals("core/constellation") || id.getPath().equals("core/constellation_light")
                || id.getPath().equals("core/hand_resolve") || id.getPath().equals("core/knife") || id.getPath().equals("core/preview_avatar"));
        if (!vertex && type!=ShaderType.FRAGMENT) return;
        switch (id.getPath()) {
            case "core/minimap","core/map_terrain","core/map_marker","core/jump_pulse","core/constellation","core/constellation_light","core/block_outline","core/hand_resolve","core/knife","core/atmosphere","core/preview_light","core/trail_preview","core/preview_avatar","core/player_auras","core/trail_models","core/player_trails","core/aurora_field","core/ambient_particles","core/nebula","core/potion_icon","core/inventory_grid","core/widget_text","core/widget_blur","core/tracker_glass","core/player_arrows","core/menu_glass","core/tracker_face","core/tracker_health","core/tracker_gear" -> {
                String source=novaVisuals$read(id.getPath()+(vertex?".vsh":".fsh"));
                if (source!=null && vertex && id.getPath().startsWith("core/constellation"))
                    source=source.replace("#include <nova_visuals:constellation_motion.glsl>",
                            novaVisuals$read("core/constellation_motion.glsl"));
                if (source!=null) ci.setReturnValue(source);
            }
        }
    }

    @Unique
    private static String novaVisuals$read(String name) {
        String path="/assets/nova_visuals/shaders/"+name;
        try (var in=TrackerPipelines.class.getResourceAsStream(path)) {
            return in==null?null:new String(in.readAllBytes(),StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load "+path,e);
        }
    }
}
