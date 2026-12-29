package nova.visuals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Settings reach the disk on their own thread. A newer version replaces one still waiting. */
public final class SettingsFile {
    private record Version(Supplier<Properties> values,String title,String error) {}
    private static final ConcurrentHashMap<Path,Version> waiting=new ConcurrentHashMap<>();

    private static final Thread exit=new Thread(SettingsFile::writeAll,"Nova settings exit");

    static { Runtime.getRuntime().addShutdownHook(exit); }

    private SettingsFile() {}

    /** The properties must not change afterwards. */
    static void save(Path file,Properties values,String title,String error) {
        save(file,()->values,title,error);
    }

    /** Serialize larger immutable collections only once the writer reaches them. */
    static void save(Path file,Supplier<Properties> values,String title,String error) {
        if (waiting.put(file,new Version(values,title,error))==null) Workers.FILES.execute(SettingsFile::writeAll);
    }

    private static synchronized void writeAll() {
        for (var file:waiting.keySet()) {
            var version=waiting.remove(file);
            if (version==null) continue;
            try { write(file,version); }
            catch (IOException first) {
                // A virus scanner or a backup holds a file for a moment. Without a second try the change would be lost.
                try {
                    Thread.sleep(60);
                    write(file,version);
                }
                catch (IOException | RuntimeException e) { System.err.println(version.error+e); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    System.err.println(version.error+first);
                }
            }
            catch (RuntimeException e) { System.err.println(version.error+e); }
        }
    }
    private static void write(Path file,Version version) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=file.resolveSibling(file.getFileName()+".tmp");
        try (var out=Files.newOutputStream(tmp)) { version.values.get().store(out,version.title); }
        Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
    }

    /** Returns once everything saved so far is on disk. */
    public static void flush() { writeAll(); }

    /** Before a newer version of the mod takes over. */
    static void close() {
        writeAll();
        Runtime.getRuntime().removeShutdownHook(exit);
    }
}
