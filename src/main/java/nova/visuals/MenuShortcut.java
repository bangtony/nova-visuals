package nova.visuals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.StringJoiner;
import java.util.function.IntPredicate;
import static org.lwjgl.sdl.SDLScancode.*;

/** Physical keys, in display order. Matching is independent of keyboard layout. */
record MenuShortcut(List<Integer> keys) {
    static final MenuShortcut DEFAULT=new MenuShortcut(List.of(SDL_SCANCODE_RSHIFT));

    MenuShortcut {
        if (keys==null || keys.isEmpty()) throw new IllegalArgumentException("Missing shortcut");
        var seen=new HashSet<Integer>();
        for (Integer key:keys) {
            if (key==null || !supported(key) || !seen.add(key))
                throw new IllegalArgumentException("Invalid shortcut key "+key);
        }
        keys=List.copyOf(keys);
    }

    static boolean supported(int key) {
        return (key>=SDL_SCANCODE_A && key<=SDL_SCANCODE_F24 && key!=SDL_SCANCODE_POWER)
                || (key>=SDL_SCANCODE_LCTRL && key<=SDL_SCANCODE_RGUI);
    }

    boolean matches(int pressed,IntPredicate held) {
        if (!keys.contains(pressed)) return false;
        for (int i=0;i<keys.size();i++) {
            int key=keys.get(i);
            if (key!=pressed && !held.test(key)) return false;
        }
        return true;
    }

    static MenuShortcut load(Path file) {
        if (!Files.isRegularFile(file)) return DEFAULT;
        var props=new Properties();
        try (var in=Files.newInputStream(file)) {
            props.load(in);
            var keys=new ArrayList<Integer>();
            for (String value:props.getProperty("keys","").split(",",-1))
                keys.add(Integer.parseInt(value.strip()));
            return new MenuShortcut(keys);
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("[Nova Visuals] Using Right Shift for menu: "+ex);
            return DEFAULT;
        }
    }

    void save(Path file) throws IOException {
        var codes=new StringJoiner(",");
        for (int key:keys) codes.add(Integer.toString(key));
        var props=new Properties();
        props.setProperty("keys",codes.toString());
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"nova-visuals-shortcut-",".tmp");
        try {
            try (var out=Files.newOutputStream(tmp)) {
                props.store(out,"Nova Visuals menu shortcut (SDL scancodes)");
            }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
