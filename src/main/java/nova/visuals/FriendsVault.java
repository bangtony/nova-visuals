package nova.visuals;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The sign-in to Friends between two starts of the game. It has a file of its own, so that nobody gives it away together with
 * the settings. Windows encrypts it for the account of the player, elsewhere only the owner can read it. Signing out erases it.
 */
final class FriendsVault {
    /** What is kept: the session and the service it belongs to, the friends at the top of the list and four switches. */
    record Saved(String service,String session,String name,List<String> pins,boolean[] alerts) {}

    private static final byte[] SEALED={'N','F','1'},PLAIN={'N','F','0'};
    private static final Gson JSON=new Gson();
    /** Holds the newest version that is not on the disk yet. Null inside means that the file goes away. */
    private record Version(Saved value) {}
    private static final AtomicReference<Version> waiting=new AtomicReference<>();

    private FriendsVault() {}

    private static Path file() { return HudSettings.CONFIG.resolve("nova-friends.dat"); }
    private static boolean windows() { return System.getProperty("os.name").startsWith("Windows"); }

    /** Background thread. Null without a sign-in for this service. */
    static Saved load() {
        try {
            var file=file();
            if (!Files.isRegularFile(file) || Files.size(file)>1<<20) return null;
            byte[] all=Files.readAllBytes(file);
            if (all.length<=SEALED.length || all[0]!='N' || all[1]!='F') return null;
            var body=java.util.Arrays.copyOfRange(all,SEALED.length,all.length);
            if (all[2]==SEALED[2]) body=Seal.open(body);
            else if (all[2]!=PLAIN[2]) return null;
            var saved=JSON.fromJson(new String(body,UTF_8),Saved.class);
            return saved==null || saved.session==null || !FriendsApi.service().equals(saved.service)?null:saved;
        } catch (IOException | RuntimeException | LinkageError e) {
            // Another Windows account or a damaged file. The player signs in again.
            System.err.println("Nova Visuals: could not read the Friends sign-in: "+e);
            return null;
        }
    }

    static void save(Saved value) {
        if (waiting.getAndSet(new Version(value))==null) Workers.FILES.execute(FriendsVault::flush);
    }
    static void erase() { save(null); }

    /** Returns once everything saved so far is on the disk. */
    static synchronized void flush() {
        var version=waiting.getAndSet(null);
        if (version==null) return;
        try {
            if (version.value==null) {
                Files.deleteIfExists(file());
                return;
            }
            byte[] body=JSON.toJson(version.value).getBytes(UTF_8),mark=PLAIN;
            if (windows()) {
                // Without the encryption nothing is written: the player only has to sign in again after the next start.
                body=Seal.close(body);
                mark=SEALED;
            }
            var file=file();
            Files.createDirectories(file.getParent());
            var next=file.resolveSibling(file.getFileName()+".tmp");
            Files.deleteIfExists(next);
            if (windows()) Files.createFile(next);
            else Files.createFile(next,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try (var out=Files.newOutputStream(next)) {
                out.write(mark);
                out.write(body);
            }
            Files.move(next,file,StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException | LinkageError e) {
            System.err.println("Nova Visuals: could not keep the Friends sign-in: "+e);
        }
    }

    /** Only loaded on Windows. The game brings this library along. */
    private static final class Seal {
        private static final byte[] PURPOSE="Nova Visuals Friends".getBytes(UTF_8);
        /** No window may ask the player anything. */
        private static final int SILENT=1;
        static byte[] close(byte[] plain) { return com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(plain,PURPOSE,SILENT,"",null); }
        static byte[] open(byte[] sealed) { return com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(sealed,PURPOSE,SILENT,null); }
    }
}
