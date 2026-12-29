package nova.visuals;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL41C;
import org.lwjgl.system.MemoryUtil;

/**
 * Programs for the graphics card that are made beside the game. The driver makes a big one for seconds, and meanwhile it shows no picture
 * of the same process, whatever thread asks for it. So a few helpers, which are processes of their own, make them (GlMaker). What is made
 * stays on the disk, and the next time it is only read. Where there are no helpers, the game makes them as always.
 */
final class GlHands {
    /** The name is that of its file, if it comes from the disk. */
    private record Made(int format,byte[] bytes,String name) {}
    private static final class Job {
        final int program;
        final int[] shaders,types;
        final String[] code;
        final CompletableFuture<Made> done=new CompletableFuture<>();
        long weight;
        Job(int program,int[] shaders,int[] types,String[] code,long weight) {
            this.program=program;
            this.shaders=shaders;
            this.types=types;
            this.code=code;
            this.weight=weight;
        }
    }
    /** Leaves some of the processor to the game and to the code of the next programs. */
    static final int COUNT=Math.clamp(Runtime.getRuntime().availableProcessors()/2-2,1,6);
    private static final long ROOM=256L<<20;
    private static final HashMap<Integer,Job> open=new HashMap<>();
    /** What the picture needs, and of it the biggest first, otherwise everybody waits for it at the end. */
    private static final PriorityBlockingQueue<Job> queue=new PriorityBlockingQueue<>(64,Comparator.comparingLong(j->-j.weight));
    private static final AtomicInteger alive=new AtomicInteger(),idle=new AtomicInteger();
    private static final Map<Process,Boolean> running=new ConcurrentHashMap<>();
    /** After a helper that could not work nobody tries it again. */
    private static volatile boolean useless=!System.getProperty("os.name").startsWith("Windows");
    private static volatile boolean closed;
    /** The graphics card and its driver. What was made for another one is of no use. */
    private static String card;
    private static int major,minor,flags;

    private GlHands() {}

    private static Path folder() { return HudSettings.CONFIG.resolve("nova-visuals-programs"); }
    /** Render thread at first, then everybody. */
    static String card() {
        if (card!=null) return card;
        var info=com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo();
        if (!info.backendName().equals("OpenGL")) {
            // There are no programs of this kind on Vulkan, and nobody may ask OpenGL.
            useless=true;
            return card=info.backendName()+"\n"+info.vendorName()+"\n"+info.name()+"\n";
        }
        major=GL11C.glGetInteger(GL30C.GL_MAJOR_VERSION);
        minor=GL11C.glGetInteger(GL30C.GL_MINOR_VERSION);
        flags=GL11C.glGetInteger(GL30C.GL_CONTEXT_FLAGS);
        if (GL11C.glGetInteger(GL41C.GL_NUM_PROGRAM_BINARY_FORMATS)==0) useless=true;
        return card=GL11C.glGetString(GL11C.GL_VENDOR)+"\n"+GL11C.glGetString(GL11C.GL_RENDERER)+"\n"+GL11C.glGetString(GL11C.GL_VERSION)+"\n";
    }

    // ---- A program, step by step as Iris makes it. Render thread ----
    private static final ArrayList<Integer> parts=new ArrayList<>();
    private static final ArrayList<String> texts=new ArrayList<>();
    static void part(int shader,String text) {
        parts.add(shader);
        texts.add(text);
    }
    private static final long NEEDED=1L<<40,SEEN=1L<<41;
    /** Somebody else makes it, and the game looks again later. */
    static void link(int program,boolean needed) {
        card();
        var job=take(program);
        if (needed) job.weight+=NEEDED;
        open.put(program,job);
        if (useless) {
            job.done.complete(null);
            return;
        }
        Workers.POOL.execute(()->{
            try {
                var made=read(key(job.types,job.code));
                if (made!=null) {
                    job.done.complete(made);
                    return;
                }
                offer(job);
            } catch (Throwable e) { job.done.complete(null); }
        });
    }
    /** Right now, as Iris does it when the game starts. Only what is on the disk goes faster. */
    static void now(int program) {
        card();
        var job=take(program);
        if (useless || !load(job,read(key(job.types,job.code)))) make(job);
    }
    /** Any thread. There will be work, and a helper needs a moment until it stands there. */
    static void prepare() { while (!useless && !closed && alive.get()<COUNT) hire(); }
    /** Something on the screen waits for it. */
    static void hurry(int program) {
        var job=open.get(program);
        if (job==null || job.weight>=SEEN || !queue.remove(job)) return;
        job.weight+=SEEN;
        queue.add(job);
    }
    /** Nobody waits for it any more, but it can still be of use another time. */
    static void later(int program) {
        var job=open.get(program);
        if (job==null || !queue.remove(job)) return;
        job.weight=0;
        queue.add(job);
    }
    /** Whether anybody can make a program beside the game. */
    static boolean helps() { return !useless; }
    /** Nobody could make it, and only the game itself still can. */
    static boolean lost(int program) {
        var job=open.get(program);
        if (job==null || !job.done.isDone() || job.done.join()!=null) return false;
        open.remove(program);
        return true;
    }
    static boolean waits(int program) { return open.containsKey(program); }
    private static Job take(int program) {
        var code=texts.toArray(String[]::new);
        var shaders=new int[code.length];
        var types=new int[code.length];
        for (int i=0;i<shaders.length;i++) {
            shaders[i]=parts.get(i);
            types[i]=GL20C.glGetShaderi(shaders[i],GL20C.GL_SHADER_TYPE);
        }
        parts.clear();
        texts.clear();
        long weight=0;
        // Reading textures costs the driver the most.
        for (var text:code) for (int at=text.indexOf("texture");at>=0;at=text.indexOf("texture",at+7)) weight+=100_000;
        for (var text:code) weight+=text.length();
        return new Job(program,shaders,types,code,weight);
    }
    /** Whether the game can use it. */
    static boolean has(int program) {
        var job=open.get(program);
        if (job==null) return true;
        if (!job.done.isDone()) return false;
        open.remove(program);
        // Its pack is gone.
        if (!GL20C.glIsProgram(program)) return true;
        var made=job.done.join();
        if (!load(job,made)) {
            if (made!=null && made.name!=null) {
                // The driver has changed its mind about what it once made itself.
                var again=new Job(program,job.shaders,job.types,job.code,job.weight);
                open.put(program,again);
                Workers.POOL.execute(()->{
                    folder().resolve(made.name).toFile().delete();
                    offer(again);
                });
                return false;
            }
            // It takes nothing from the helpers.
            if (made!=null && ++refused>2) useless=true;
            make(job);
        }
        return true;
    }
    private static int refused;
    private static void offer(Job job) {
        queue.add(job);
        if (useless || closed) {
            if (queue.remove(job)) job.done.complete(null);
        } else if (idle.get()<queue.size()) hire();
    }
    /** Somebody needs it now. */
    static void wait(int program) {
        var job=open.get(program);
        while (job!=null) {
            try { job.done.get(30,TimeUnit.SECONDS); }
            catch (Exception e) { job.done.complete(null); }
            job=has(program)?null:open.get(program);
        }
    }
    // ---- The first picture with a program ----
    private static int paper,corners;
    /**
     * The driver finishes a program only when something is drawn with it, and nothing goes on in the whole game meanwhile. Here that happens
     * while everybody waits anyway, on a small paper of its own. What has once been drawn the driver itself remembers, also for the next time.
     */
    static void draw(int program) {
        int before=GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM),target=GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING),array=GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        if (paper==0) {
            paper=GL30C.glGenFramebuffers();
            corners=GL30C.glGenVertexArrays();
            int bound=GL11C.glGetInteger(GL30C.GL_RENDERBUFFER_BINDING);
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER,paper);
            var all=new int[8];
            for (int i=0;i<sheets.length;i++) {
                sheets[i]=GL30C.glGenRenderbuffers();
                GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER,sheets[i]);
                GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER,i<8?GL30C.GL_RGBA16F:GL30C.GL_DEPTH_COMPONENT32F,4,4);
                GL30C.glFramebufferRenderbuffer(GL30C.GL_DRAW_FRAMEBUFFER,i<8?GL30C.GL_COLOR_ATTACHMENT0+i:GL30C.GL_DEPTH_ATTACHMENT,GL30C.GL_RENDERBUFFER,sheets[i]);
                if (i<8) all[i]=GL30C.GL_COLOR_ATTACHMENT0+i;
            }
            GL20C.glDrawBuffers(all);
            GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER,bound);
        }
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER,paper);
        GL30C.glBindVertexArray(corners);
        GL20C.glUseProgram(program);
        GL11C.glDrawArrays(GL11C.GL_TRIANGLES,0,3);
        GL20C.glUseProgram(before);
        GL30C.glBindVertexArray(array);
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER,target);
    }
    private static final int[] sheets=new int[9];
    private static boolean load(Job job,Made made) {
        if (made==null) return false;
        var room=MemoryUtil.memAlloc(made.bytes.length);
        try {
            GL41C.glProgramBinary(job.program,made.format,room.put(made.bytes).flip());
            return GL20C.glGetProgrami(job.program,GL20C.GL_LINK_STATUS)!=0;
        } finally { MemoryUtil.memFree(room); }
    }
    private static void make(Job job) {
        for (int i=0;i<job.shaders.length;i++) {
            GL20C.glShaderSource(job.shaders[i],job.code[i]);
            GL20C.glCompileShader(job.shaders[i]);
        }
        GL20C.glLinkProgram(job.program);
    }

    // ---- The disk ----
    private static String key(int[] types,String[] code) {
        try {
            var hash=MessageDigest.getInstance("SHA-256");
            hash.update((card+flags).getBytes(StandardCharsets.UTF_8));
            // Iris puts them down in any order.
            for (int type:Arrays.stream(types).sorted().toArray()) for (int i=0;i<code.length;i++) if (types[i]==type) {
                hash.update(ByteBuffer.allocate(4).putInt(type).flip());
                for (var s:pieces(code[i])) hash.update(s.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(hash.digest(),0,20);
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    /** The same declarations in another order are the same program, and Iris writes some of them in a new order after every start of the game. */
    private static List<String> pieces(String code) {
        var all=new ArrayList<String>();
        int from=0,depth=0;
        for (int i=0,n=code.length();i<n;i++) {
            char c=code.charAt(i);
            if (c=='{' || c=='(') depth++;
            else if (c=='}' || c==')') depth--;
            else if (c=='\n' && depth==0) {
                int end=i;
                while (end>from && code.charAt(end-1)<=' ') end--;
                if (end==from) continue;
                char last=code.charAt(end-1);
                if (last!=';' && last!='}' && code.charAt(from)!='#') continue;
                all.add(code.substring(from,end));
                from=i+1;
            }
        }
        all.add(code.substring(from));
        all.sort(null);
        return all;
    }
    private static Made read(String key) {
        var file=folder().resolve(key);
        try {
            if (!Files.exists(file)) return null;
            var all=ByteBuffer.wrap(Files.readAllBytes(file));
            var made=new Made(all.getInt(),new byte[all.remaining()],key);
            all.get(made.bytes);
            Files.setLastModifiedTime(file,FileTime.fromMillis(System.currentTimeMillis()));
            return made;
        } catch (IOException | RuntimeException e) { return null; }
    }
    private static void write(String key,Made made) {
        try {
            Files.createDirectories(folder());
            var part=folder().resolve(key+".part");
            Files.write(part,ByteBuffer.allocate(4+made.bytes.length).putInt(made.format).put(made.bytes).array());
            Files.move(part,folder().resolve(key),StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { System.err.println("Nova Visuals could not keep a program: "+e); }
    }
    /** What nobody has used for the longest time goes first. */
    static void tidy(Path folder,long room) {
        try (var all=Files.list(folder)) {
            for (var f:all.map(Path::toFile).filter(File::isFile).sorted(Comparator.comparingLong(f->-f.lastModified())).toList()) {
                room-=f.length();
                if (room<0) f.delete();
            }
        } catch (IOException e) { /* The next one tidies up. */ }
    }

    // ---- The helpers ----
    private static void hire() {
        if (alive.incrementAndGet()>COUNT || closed) {
            alive.decrementAndGet();
            return;
        }
        Workers.MAKERS.execute(()->{
            try { work(); }
            catch (Throwable e) {
                if (!closed) System.err.println("Nova Visuals makes programs in the game itself: "+e);
                useless=true;
            } finally {
                boolean last=alive.decrementAndGet()==0;
                // Whoever still waits is served by the game.
                if (useless) for (Job job;(job=queue.poll())!=null;) job.done.complete(null);
                else if (last) {
                    tidy(folder(),ROOM);
                    ShaderCode.tidy();
                    if (!queue.isEmpty()) hire();
                }
            }
        });
    }
    private static void work() throws Exception {
        var place=folder().resolve("helper");
        var type=place.resolve("nova/visuals/GlMaker.class");
        synchronized (queue) {
            byte[] bytes;
            try (var in=GlHands.class.getResourceAsStream("GlMaker.class")) { bytes=in.readAllBytes(); }
            if (!Files.exists(type) || !Arrays.equals(Files.readAllBytes(type),bytes)) {
                Files.createDirectories(type.getParent());
                Files.write(type,bytes);
            }
        }
        // The driver looks at the name and the words of a process, and it takes a program only from one that it treats like the game.
        var java=ProcessHandle.current().info().command().orElseGet(()->Path.of(System.getProperty("java.home"),"bin","javaw.exe").toString());
        var process=new ProcessBuilder(List.of(java,"-Xmx96m","-XX:+UseSerialGC","-XX:TieredStopAtLevel=1","--enable-native-access=ALL-UNNAMED",
                "-cp",place.toString(),"nova.visuals.GlMaker",String.valueOf(major),String.valueOf(minor),String.valueOf(flags),"net.caffeinemc.sodium","/","net.minecraft.client.main.Main","/")).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        running.put(process,true);
        if (closed) process.destroy();
        Job job=null;
        try (var out=new DataOutputStream(new BufferedOutputStream(process.getOutputStream(),1<<16));
             var in=new DataInputStream(new BufferedInputStream(process.getInputStream(),1<<16))) {
            if (!in.readUTF().equals(card)) throw new IOException("the helper has another graphics card");
            for (;;) {
                idle.incrementAndGet();
                try { job=queue.poll(20,TimeUnit.SECONDS); }
                finally { idle.decrementAndGet(); }
                if (job==null) break;
                out.writeInt(job.types.length);
                for (int i=0;i<job.types.length;i++) {
                    var text=job.code[i].getBytes(StandardCharsets.UTF_8);
                    out.writeInt(job.types[i]);
                    out.writeInt(text.length);
                    out.write(text);
                }
                out.flush();
                int length=in.readInt();
                if (length==0) job.done.complete(null); // The game finds out what is wrong with it.
                else {
                    var made=new Made(in.readInt(),in.readNBytes(length),null);
                    job.done.complete(made);
                    write(key(job.types,job.code),made);
                }
                job=null;
            }
            out.writeInt(0);
        } finally {
            if (job!=null) job.done.complete(null);
            running.remove(process);
            process.destroy();
        }
    }
    /** The mod leaves, or the game does. */
    static void close() {
        closed=true;
        if (paper!=0) {
            GL30C.glDeleteFramebuffers(paper);
            GL30C.glDeleteVertexArrays(corners);
            GL30C.glDeleteRenderbuffers(sheets);
            paper=0;
        }
        for (var p:running.keySet()) p.destroy();
    }
}
