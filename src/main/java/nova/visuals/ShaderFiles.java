package nova.visuals;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.Identifier;

/** Fabric Loader alone does not add mod assets to the vanilla pack repository. */
final class ShaderFiles {
    private static final Pattern INCLUDE=Pattern.compile("#include <nova_visuals:([a-z_]+\\.glsl)>");

    private ShaderFiles() {}

    /** Null when the mod has no such shader: the game then uses its own. */
    static String source(Identifier id,ShaderType type) {
        if (!id.getNamespace().equals("nova_visuals")) return null;
        String end=type==ShaderType.VERTEX?".vsh":type==ShaderType.FRAGMENT?".fsh":null;
        return end==null?null:whole(read(id.getPath()+end));
    }
    /** With everything it includes. An included file may include another one. */
    private static String whole(String source) {
        return source==null || !source.contains("<nova_visuals:")?source:
                INCLUDE.matcher(source).replaceAll(m->Matcher.quoteReplacement(whole(read("core/"+m.group(1)))));
    }

    private static String read(String name) {
        String path="/assets/nova_visuals/shaders/"+name;
        try (var in=ShaderFiles.class.getResourceAsStream(path)) {
            return in==null?null:new String(in.readAllBytes(),StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load "+path,e);
        }
    }
}
