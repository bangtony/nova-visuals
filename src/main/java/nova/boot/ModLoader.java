package nova.boot;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

/**
 * Loads the mod itself from a newer JAR. The hooks, the mixins and the game come from the loader of the game,
 * everything else of the mod from this file.
 */
final class ModLoader extends URLClassLoader {
    static { registerAsParallelCapable(); }

    ModLoader(Path jar) throws IOException {
        super("Nova Visuals",new URL[]{jar.toUri().toURL()},ModLoader.class.getClassLoader());
    }
    private static boolean own(String name) {
        return name.startsWith("nova.visuals.") && !name.startsWith("nova.visuals.mixin.");
    }
    @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
        if(!own(name)) return super.loadClass(name,resolve);
        synchronized(getClassLoadingLock(name)) {
            var type=findLoadedClass(name);
            if(type==null) type=findClass(name);
            if(resolve) resolveClass(type);
            return type;
        }
    }
    @Override public URL getResource(String name) {
        var found=name.startsWith("nova/visuals/") || name.startsWith("assets/nova_visuals/")?findResource(name):null;
        return found!=null?found:super.getResource(name);
    }
    @Override public InputStream getResourceAsStream(String name) {
        var url=getResource(name);
        if(url==null) return null;
        try {
            var connection=url.openConnection();
            // A shared connection would keep the file open after this loader is closed.
            connection.setUseCaches(false);
            return connection.getInputStream();
        } catch(IOException e) { return null; }
    }
}
