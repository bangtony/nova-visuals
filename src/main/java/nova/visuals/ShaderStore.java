package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.frontend.shaders.GlslCompiler;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import com.mojang.renderpearl.util.ShaderCompileException;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import org.lwjgl.Version;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResult;

/**
 * The game makes the same code for the graphics card out of the same text at each start, about a thousand times. Here it is kept.
 * One file, only ever longer: key, length, check sum, code. A text that differs in anything, also in what it includes, has another key.
 */
final class ShaderStore {
    private static final int HEAD=40,MAGIC=0x07230203;
    /** Old resource packs and versions stay in the file. Then it starts again. */
    private static final long MOST=64L<<20;
    private static final Pattern INCLUDE=Pattern.compile("^\\s*#\\s*include\\s*[<\"]([^>\"]+)[>\"].*$");

    private record Key(long a,long b,long c,long d) {}
    private record Place(long at,int size,int sum) {}
    private static final ConcurrentHashMap<Key,Place> places=new ConcurrentHashMap<>();
    private static final Set<Key> written=ConcurrentHashMap.newKeySet();
    private static volatile FileChannel file;
    private static volatile boolean off;
    private static long end,again;
    private static VarHandle ZERO,BASE;
    private ShaderStore() {}

    static SpvModule compile(GlslCompiler compiler,String name,String code,ShaderType type,ShaderDefines defines,ShaderSource source) throws ShaderCompileException {
        Key key=null;
        if(!off) try {
            if(open()) {
                key=key(compiler,name,code,type,defines,source);
                var known=key==null?null:read(key);
                if(known!=null) return new SPIRVModule(known,type);
            }
        } catch(IOException | RuntimeException | ReflectiveOperationException | NoSuchAlgorithmException e) {
            stop(e);
            key=null;
        }
        var made=compiler.compileToSpv(name,code,type,defines,source);
        if(key!=null && written.add(key)) keep(key,made);
        return made;
    }

    private static Key key(GlslCompiler compiler,String name,String code,ShaderType type,ShaderDefines defines,ShaderSource source) throws NoSuchAlgorithmException {
        var sum=MessageDigest.getInstance("SHA-256");
        // The compiler comes with the library, its settings with the game.
        add(sum,SharedConstants.getCurrentVersion().id()+' '+Version.getVersion());
        add(sum,name);
        add(sum,type.name());
        add(sum,""+(boolean)ZERO.get(compiler)+(boolean)BASE.get(compiler)+RenderSystem.getDevice().getDeviceInfo().hintsAndWorkarounds().isExplicitDepthRequired());
        add(sum,new TreeMap<>(defines.values()).toString());
        add(sum,new TreeSet<>(defines.flags()).toString());
        if(!text(sum,code,source,new HashSet<>())) return null;
        var all=ByteBuffer.wrap(sum.digest());
        return new Key(all.getLong(),all.getLong(),all.getLong(),all.getLong());
    }
    private static void add(MessageDigest sum,String text) {
        var bytes=text.getBytes(StandardCharsets.UTF_8);
        sum.update(ByteBuffer.allocate(4).putInt(bytes.length).flip());
        sum.update(bytes);
    }
    /** The text and everything it includes. False for an include that cannot be followed. */
    private static boolean text(MessageDigest sum,String code,ShaderSource source,Set<String> seen) {
        add(sum,code);
        if(!code.contains("include")) return true;
        for(var line:(Iterable<String>)code.lines()::iterator) {
            if(!line.contains("include") || line.indexOf('#')<0) continue;
            var found=INCLUDE.matcher(line);
            if(!found.matches()) {
                if(line.stripLeading().startsWith("#")) return false;
                continue;
            }
            var name=found.group(1);
            if(!seen.add(name)) continue;
            add(sum,name);
            var id=Identifier.tryParse(name);
            var part=id==null?null:source.getInclude(id);
            if(part==null) return false;
            // content() looks for a zero at the end, and there is none.
            long at=part.includeResultPtr();
            var content=MemoryUtil.memUTF8(MemoryUtil.memGetAddress(at+ShadercIncludeResult.CONTENT),(int)ShadercIncludeResult.ncontent_length(at));
            if(!text(sum,content,source,seen)) return false;
        }
        return true;
    }

    private static boolean open() throws IOException, ReflectiveOperationException {
        return file!=null || first();
    }
    private static synchronized boolean first() throws IOException, ReflectiveOperationException {
        if(file!=null) return true;
        if(off || again!=0 && System.nanoTime()-again<0) return false;
        if(ZERO==null) {
            var inside=MethodHandles.privateLookupIn(GlslCompiler.class,MethodHandles.lookup());
            BASE=inside.findVarHandle(GlslCompiler.class,"shaderDrawParameters",boolean.class);
            ZERO=inside.findVarHandle(GlslCompiler.class,"isZeroToOne",boolean.class);
        }
        var path=Minecraft.getInstance().gameDirectory.toPath().resolve("config/nova-visuals-shaders.bin");
        Files.createDirectories(path.getParent());
        var channel=FileChannel.open(path,StandardOpenOption.CREATE,StandardOpenOption.READ,StandardOpenOption.WRITE);
        boolean ours=false;
        try {
            // A second game in the same folder, or the version before this one.
            try { ours=channel.tryLock()!=null; } catch(OverlappingFileLockException e) {}
            if(!ours) {
                again=System.nanoTime()+5_000_000_000L;
                return false;
            }
            if(channel.size()>MOST) channel.truncate(0);
            long all=channel.size(),at=0;
            var head=ByteBuffer.allocate(HEAD);
            while(at+HEAD<=all && fill(channel,head.clear(),at)) {
                head.flip();
                var key=new Key(head.getLong(),head.getLong(),head.getLong(),head.getLong());
                int size=head.getInt(),sum=head.getInt();
                if(size<20 || (size&3)!=0 || at+HEAD+size>all) break;
                places.put(key,new Place(at+HEAD,size,sum));
                written.add(key);
                at+=HEAD+size;
            }
            // The game ended while it wrote.
            if(at<all) channel.truncate(at);
            end=at;
            file=channel;
            return true;
        } finally { if(file!=channel) channel.close(); }
    }
    private static boolean fill(FileChannel from,ByteBuffer to,long at) throws IOException {
        while(to.hasRemaining()) {
            int got=from.read(to,at);
            if(got<0) return false;
            at+=got;
        }
        return true;
    }
    private static ByteBuffer read(Key key) throws IOException {
        var place=places.get(key);
        var from=file;
        if(place==null || from==null) return null;
        // The module frees it.
        var code=MemoryUtil.memAlloc(place.size);
        boolean good=false;
        try {
            good=fill(from,code,place.at) && sum(code.flip())==place.sum && code.getInt(0)==MAGIC;
        } finally { if(!good) MemoryUtil.memFree(code); }
        if(good) return code;
        places.remove(key);
        written.remove(key);
        return null;
    }
    private static int sum(ByteBuffer code) {
        var sum=new CRC32C();
        sum.update(code.duplicate());
        return (int)sum.getValue();
    }

    private static void keep(Key key,SpvModule made) {
        var code=made.spv().duplicate();
        var all=ByteBuffer.allocate(HEAD+code.remaining());
        all.putLong(key.a).putLong(key.b).putLong(key.c).putLong(key.d).putInt(code.remaining()).putInt(sum(code)).put(code).flip();
        Workers.FILES.execute(()->{
            synchronized(ShaderStore.class) {
                if(file==null) return;
                try {
                    long at=end;
                    while(all.hasRemaining()) at+=file.write(all,at);
                    places.put(key,new Place(end+HEAD,all.limit()-HEAD,all.getInt(36)));
                    end=at;
                } catch(IOException e) { stop(e); }
            }
        });
    }
    private static synchronized void stop(Throwable e) {
        if(off) return;
        System.err.println("[Nova Visuals] The shaders are not kept: "+e);
        leave();
    }
    /** The next version opens the file. */
    static synchronized void leave() {
        off=true;
        var last=file;
        file=null;
        places.clear();
        written.clear();
        if(last!=null) try { last.close(); } catch(IOException e) {}
    }
}
