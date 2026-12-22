package nova.visuals;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import nova.boot.Boot;
import nova.boot.Build;

/**
 * Looks for a new release on GitHub every five seconds, downloads it and hands it to Boot.
 * All of the network and file work happens on the network thread.
 */
final class Updater {
    record Release(String version,String url,long size,String sha256,List<String> notes) {}
    enum Step { IDLE, DOWNLOAD, INSTALL, FAILED }

    private static final long SECOND=1_000_000_000L,INTERVAL=5*SECOND,OFFLINE=20*SECOND,LONGEST=300*SECOND;
    // The properties let the test use a server of its own.
    private static final String REPOSITORY=System.getProperty("nova.updates.site","https://github.com/bangtony/nova-visuals"),
            API=System.getProperty("nova.updates.api","https://api.github.com/repos/bangtony/nova-visuals");

    static volatile Release release;
    static volatile Step step=Step.IDLE;
    static volatile long received;
    static volatile String problem="";
    private static volatile Boot.Update update;
    private static volatile boolean checking;
    private static volatile long next=System.nanoTime()+INTERVAL;
    // Network thread only.
    private static long delay=INTERVAL;
    private static int missing;

    private Updater() {}

    /** Main thread, 20 times a second. */
    static void tick(Minecraft game) {
        if(update!=null) {
            finish(game);
            return;
        }
        if(checking || step!=Step.IDLE && step!=Step.FAILED || System.nanoTime()-next<0) return;
        checking=true;
        Workers.NET.execute(Updater::check);
    }

    private static HttpURLConnection open(String address) throws IOException {
        var connection=(HttpURLConnection)URI.create(address).toURL().openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        return connection;
    }

    // GitHub repeats its last answer to the same address for about two minutes, so a new release would show up that late.
    // The address therefore changes every five seconds. All players still share one answer per address.
    private static String fresh(String address) { return address+"?t="+System.currentTimeMillis()/5000; }

    // The address of the latest release redirects to its tag. This answer has no body
    // and does not count towards the 60 requests per hour that the API allows.
    private static void check() {
        try {
            var connection=open(fresh(REPOSITORY+"/releases/latest"));
            connection.setRequestMethod("HEAD");
            connection.setInstanceFollowRedirects(false);
            int code=connection.getResponseCode();
            String place=connection.getHeaderField("Location");
            if(code==429 || code>=500 || code==403) {
                delay=Math.max(Math.min(delay*2,LONGEST),connection.getHeaderFieldLong("Retry-After",0)*SECOND);
                return;
            }
            delay=INTERVAL;
            int tag=place==null?-1:place.indexOf("/releases/tag/v");
            if(tag<0) return;
            String version=place.substring(tag+15);
            var known=release;
            if(!version.matches("[0-9]+(\\.[0-9]+){1,2}") || !Build.newer(version,Boot.version())
                    || known!=null && known.version().equals(version)) return;
            var found=describe(version);
            // The file of a new release may still be on its way to GitHub. The first two minutes are the likely ones,
            // and the pauses keep within the 60 requests per hour.
            if(found==null) delay=(++missing<=12?10:120)*SECOND;
            else {
                missing=0;
                release=found;
                step=Step.IDLE;
                UpdateCard.offer();
            }
        } catch(IOException | RuntimeException e) {
            // No connection. Look less often until it is back.
            delay=Math.min(delay*2,OFFLINE);
        } finally {
            next=System.nanoTime()+delay;
            checking=false;
        }
    }

    private static Release describe(String version) throws IOException {
        var connection=open(fresh(API+"/releases/tags/v"+version));
        connection.setRequestProperty("Accept","application/vnd.github+json");
        if(connection.getResponseCode()!=200) return null;
        try(var in=new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8)) {
            var json=JsonParser.parseReader(in).getAsJsonObject();
            for(var element:json.getAsJsonArray("assets")) {
                var asset=element.getAsJsonObject();
                if(!asset.get("name").getAsString().equals("nova-visuals-"+version+".jar")) continue;
                var digest=asset.get("digest");
                if(digest==null || digest.isJsonNull() || !digest.getAsString().startsWith("sha256:")) return null;
                var body=json.get("body");
                return new Release(version,asset.get("browser_download_url").getAsString(),asset.get("size").getAsLong(),
                        digest.getAsString().substring(7),notes(body==null || body.isJsonNull()?"":body.getAsString()));
            }
        }
        return null;
    }
    /** The points of the release text without their formatting. */
    private static List<String> notes(String text) {
        var notes=new ArrayList<String>();
        for(var line:text.split("\\R")) {
            line=line.strip();
            if(!line.startsWith("- ") && !line.startsWith("* ")) continue;
            line=line.substring(2).replaceAll("[*_`]","").replaceAll("\\[([^]]*)]\\([^)]*\\)","$1").strip();
            if(!line.isEmpty()) notes.add(line);
        }
        return List.copyOf(notes);
    }

    /** Main thread, after the player has agreed. */
    static void begin() {
        if(release==null || step==Step.DOWNLOAD || step==Step.INSTALL) return;
        received=0;
        update=null;
        step=Step.DOWNLOAD;
        var wanted=release;
        Workers.NET.execute(()->download(wanted));
    }
    private static void download(Release wanted) {
        Path part=null;
        try {
            Files.createDirectories(Boot.folder());
            var jar=Boot.folder().resolve("nova-visuals-"+wanted.version()+".jar");
            if(!Files.isRegularFile(jar) || !wanted.sha256().equalsIgnoreCase(hash(jar))) {
                part=jar.resolveSibling(jar.getFileName()+".part");
                var digest=sha256();
                var buffer=new byte[1<<16];
                try(var in=open(wanted.url()).getInputStream();var out=Files.newOutputStream(part)) {
                    for(int n;(n=in.read(buffer))>=0;) {
                        out.write(buffer,0,n);
                        digest.update(buffer,0,n);
                        received+=n;
                    }
                }
                if(!wanted.sha256().equalsIgnoreCase(HexFormat.of().formatHex(digest.digest()))) {
                    fail("The file arrived damaged");
                    return;
                }
                Files.move(part,jar,StandardCopyOption.REPLACE_EXISTING);
            }
            received=wanted.size();
            step=Step.INSTALL;
            update=Boot.update(jar,Workers.POOL);
        } catch(IOException | RuntimeException e) {
            System.err.println("[Nova Visuals] Cannot download the update: "+e);
            fail("The connection was lost");
        } finally {
            try { if(part!=null) Files.deleteIfExists(part); }
            catch(IOException ignored) {}
        }
    }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static String hash(Path file) throws IOException {
        var digest=sha256();
        var buffer=new byte[1<<16];
        try(var in=Files.newInputStream(file)) {
            for(int n;(n=in.read(buffer))>=0;) digest.update(buffer,0,n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    private static void fail(String reason) {
        problem=reason;
        next=System.nanoTime()+INTERVAL;
        step=Step.FAILED;
    }

    /** Main thread, once per frame while the card is on the screen. */
    static void frame(Minecraft game) {
        var current=update;
        if(current!=null && game.gui.overlay()==null) current.step(game,Workers.POOL);
    }
    /** From 0 to 1. The download takes most of the time. */
    static float progress() {
        var current=update;
        if(current!=null) return .7f+.3f*current.progress;
        var wanted=release;
        return wanted==null || wanted.size()<=0?0:.7f*Math.min(1,(float)received/wanted.size());
    }
    static boolean restart() { return update!=null && update.state==Boot.Update.State.RESTART; }

    private static void finish(Minecraft game) {
        switch(update.state) {
            case FAILED -> {
                update=null;
                fail("The new version could not start");
            }
            // The bar reaches its end before the exchange.
            case READY -> { if(game.gui.overlay()==null && UpdateCard.full()) update.exchange(game); }
            default -> {}
        }
    }
}
