package nova.visuals;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

/**
 * Iris and Sodium, when the game has them. The classes that name theirs lie in assets/nova_visuals/guests and not beside the others:
 * an update looks at every class of the mod, and in a game without the two it would fail on them. Here they join the mod when they can.
 */
final class Guests {
    private static Boolean iris,sodium;
    /** Iris is there, but another one than this mod knows. */
    private static boolean strange;
    private Guests() {}

    static synchronized boolean iris() {
        if (iris==null) iris=has("net/irisshaders/iris/Iris.class") && !(strange=!join("Iris","IrisBridge","IrisPatches"));
        return iris;
    }
    static synchronized boolean sodium() {
        if (sodium==null) sodium=has("net/caffeinemc/mods/sodium/client/render/chunk/ShaderChunkRenderer.class") && join("Sodium","SodiumPatches");
        return sodium;
    }
    static boolean strange() {
        iris();
        return strange;
    }
    /** The mod has come through an update, so the game has not read the files of the two yet. */
    static boolean later() { return Guests.class.getClassLoader().getClass().getName().equals("nova.boot.ModLoader"); }

    private static boolean has(String type) { return Guests.class.getClassLoader().getResource(type)!=null; }
    private static boolean join(String prefix,String... needed) {
        try {
            for (String name:new String(read("index.txt"),StandardCharsets.UTF_8).split("\n")) if (name.startsWith(prefix)) MethodHandles.lookup().defineClass(read(name.strip()));
            // The question about the methods shows whether everything they name is there.
            for (String name:needed) Class.forName("nova.visuals."+name,true,Guests.class.getClassLoader()).getDeclaredMethods();
            return true;
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("[Nova Visuals] This "+prefix+" is another one than the mod knows: "+e);
            return false;
        }
    }
    private static byte[] read(String name) throws IOException {
        try (var in=Guests.class.getResourceAsStream("/assets/nova_visuals/guests/"+name)) {
            if (in==null) throw new IOException("no "+name);
            return in.readAllBytes();
        }
    }
}
