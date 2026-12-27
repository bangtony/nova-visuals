package nova.visuals;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.SharedConstants;

/**
 * The code of a pack as Iris writes it anew for this game. That takes seconds, and the same question always has the same answer, so the
 * answers stay on the disk. Only plain values, records and enums are kept.
 */
final class ShaderCode {
    private static final long ROOM=128L<<20;
    private static final String OURS="net.irisshaders.iris.",GAME="com.mojang.renderpearl.api.",PLACE=OURS+"pipeline.transform.",PARSER="io.github.douira.glsl_transformer.";
    /** What Iris can be asked for. */
    enum Question {
        VANILLA("TransformPatcher","patchVanilla"),SODIUM("TransformPatcher","patchSodium"),COMPOSITE("TransformPatcher","patchComposite"),COMPUTE("TransformPatcher","patchCompute"),
        PROGRAM("TransformPatcher","patchProgram"),MATRICES("WorldShaderTransformer","patchMatrices"),INPUTS("WorldShaderTransformer","vertexInputs"),
        ATTRIBUTES("WorldShaderTransformer","attributes"),DISCOVER("vulkan.VulkanShaderPatcher","discover");
        private final String type,method;
        Question(String type,String method) {
            this.type=type;
            this.method=method;
        }
    }
    private static final ConcurrentHashMap<String,CompletableFuture<Object>> known=new ConcurrentHashMap<>();
    private static byte[] world;
    /** Something had to be written that was not on the disk. */
    static volatile boolean fresh;

    private ShaderCode() {}

    private static Path folder() { return HudSettings.CONFIG.resolve("nova-visuals-programs").resolve("code"); }

    /** The answer of Iris. What does not matter for it is missing in the question. A null is an answer as well, but nobody keeps it. */
    static Object of(Question question,Object[] about,Object[] given) {
        String key=key(question.name(),about);
        if (key==null) return write(question,given);
        var mine=new CompletableFuture<Object>();
        var other=known.putIfAbsent(key,mine);
        if (other!=null) try { return other.join(); }
        catch (CompletionException e) { return write(question,given); }
        try {
            var old=read(folder().resolve(key));
            var made=old!=null?old:write(question,given);
            mine.complete(made);
            if (old==null && made!=null) {
                fresh=true;
                Workers.FILES.execute(()->write(folder().resolve(key),made));
            }
            return made;
        } catch (RuntimeException | Error e) {
            known.remove(key);
            mine.completeExceptionally(e);
            throw e;
        }
    }
    /** The pack is ready. Iris keeps what it still needs. */
    static void forget() {
        known.clear();
        sums.clear();
    }

    // ---- Who writes ----
    /** Iris writes with one hand: its writer keeps much of what it does in shared places. Copies of it know nothing of each other. */
    /** More of them only get in each other's way, because each has to warm up. */
    private static final int WRITERS=Math.clamp(Workers.COUNT/2,1,2);
    private static final LinkedBlockingDeque<Writer> free=new LinkedBlockingDeque<>();
    private static final AtomicInteger writers=new AtomicInteger();
    private static volatile boolean single;
    private static final ThreadLocal<Boolean> busy=new ThreadLocal<>();
    /** Iris itself is at work here, so nobody may ask us again. */
    static boolean writing() { return busy.get()!=null; }
    private static Object write(Question question,Object[] given) {
        var writer=free.pollFirst();
        if (writer==null) {
            int n=writers.getAndIncrement();
            if (n==0) writer=new Writer(ShaderCode.class.getClassLoader(),true);
            else if (n<WRITERS && !single) try { writer=new Writer(new Copy(),false); }
            catch (LinkageError | RuntimeException e) { alone(e); }
            if (writer==null) {
                writers.getAndDecrement();
                try { writer=free.takeFirst(); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        }
        boolean stays=true;
        try { return writer.write(question,given); }
        catch (LinkageError e) {
            if (writer.first) throw e;
            // An Iris that is built in another way.
            alone(e);
            stays=false;
            writers.getAndDecrement();
        } finally { if (stays) free.addFirst(writer); }
        return write(question,given);
    }
    private static void alone(Throwable e) {
        if (!single) System.err.println("Nova Visuals prepares shaders with one thread: "+e);
        single=true;
    }
    /** The copies go when nobody has asked for a while. */
    static void rest() {
        for (Writer w;(w=free.pollLast())!=null;) {
            if (w.first) {
                free.addFirst(w);
                return;
            }
            writers.getAndDecrement();
        }
    }
    private static final class Writer {
        private final Method[] ways=new Method[Question.values().length];
        final boolean first;
        Writer(ClassLoader from,boolean first) {
            this.first=first;
            for (var q:Question.values()) try {
                for (var m:Class.forName(PLACE+q.type,true,from).getMethods()) if (m.getName().equals(q.method)) ways[q.ordinal()]=m;
            } catch (ClassNotFoundException e) { throw new NoClassDefFoundError(q.type); }
        }
        Object write(Question question,Object[] given) {
            busy.set(true);
            try { return ways[question.ordinal()].invoke(null,given); }
            catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException x) throw x;
                if (e.getCause() instanceof Error x) throw x;
                throw new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
            finally { busy.remove(); }
        }
    }
    /** Has its own writer and its own tree of the code. Everything that goes in and out is the same as everywhere, and so is the grammar, which learns with every file. */
    private static final class Copy extends ClassLoader {
        private static final List<String> SAME=List.of(PLACE+"PatchShaderType",PLACE+"PatchedShader",PLACE+"ShaderResourceLayout",PLACE+"Std140Type",PLACE+"UniformPlan",
                PARSER+"GLSL",PARSER+"ast.data.TokenTyped",PARSER+"ast.data.TypeUtil",PARSER+"ast.node.Version",PARSER+"parser.ExtendedParser",PARSER+"parser.VersionedGLSLLexer");
        static { registerAsParallelCapable(); }
        Copy() { super("nova writer",ShaderCode.class.getClassLoader()); }
        private static boolean own(String name) {
            if (!name.startsWith(PLACE) && !name.startsWith(PARSER)) return false;
            for (var s:SAME) if (name.startsWith(s) && (s.endsWith("GLSL") || name.length()==s.length() || name.charAt(s.length())=='$')) return false;
            return true;
        }
        @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
            if (!own(name)) return super.loadClass(name,resolve);
            synchronized (getClassLoadingLock(name)) {
                var type=findLoadedClass(name);
                if (type==null) try (var in=getParent().getResourceAsStream(name.replace('.','/')+".class")) {
                    if (in==null) throw new ClassNotFoundException(name);
                    var bytes=in.readAllBytes();
                    type=defineClass(name,bytes,0,bytes.length);
                } catch (IOException e) { throw new ClassNotFoundException(name,e); }
                return type;
            }
        }
    }

    // ---- The question ----
    /** Another version of the game, of Iris or of Sodium can write other code. Their files have the version in the name. */
    private static synchronized byte[] world() {
        if (world==null) {
            var all=new StringBuilder(SharedConstants.getCurrentVersion().name()).append('\n').append(GlHands.card());
            for (String type:List.of("net.irisshaders.iris.Iris","net.caffeinemc.mods.sodium.client.SodiumClientMod")) {
                try {
                    String at=Class.forName(type,false,ShaderCode.class.getClassLoader()).getProtectionDomain().getCodeSource().getLocation().getPath();
                    all.append(at.substring(at.lastIndexOf('/',at.length()-2)+1)).append('\n');
                }
                catch (ClassNotFoundException | RuntimeException e) { all.append("none\n"); }
            }
            world=all.toString().getBytes(StandardCharsets.UTF_8);
        }
        return world;
    }
    private static String key(String what,Object[] about) {
        try {
            return HexFormat.of().formatHex(sum(out->{
                out.write(world());
                out.writeUTF(what);
                for (var o:about) say(out,o,true);
            }),0,20);
        } catch (IOException | ReflectiveOperationException | RuntimeException e) { return null; }
    }
    private interface Words { void to(DataOutputStream out) throws IOException, ReflectiveOperationException; }
    private static byte[] sum(Words words) throws IOException, ReflectiveOperationException {
        try {
            var hash=MessageDigest.getInstance("SHA-256");
            try (var out=new DataOutputStream(new BufferedOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),hash),1<<13))) { words.to(out); }
            return hash.digest();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    /** The same long texts and lists come in one question after another. */
    private record Same(Object it) {
        @Override public int hashCode() { return System.identityHashCode(it); }
        @Override public boolean equals(Object o) { return o instanceof Same s && s.it==it; }
    }
    private static final ConcurrentHashMap<Same,byte[]> sums=new ConcurrentHashMap<>();
    private static boolean brief(DataOutputStream out,Object o) throws IOException, ReflectiveOperationException {
        if (!(o instanceof Record) && !(o instanceof String s && s.length()>500)) return false;
        var me=new Same(o);
        var sum=sums.get(me);
        if (sum==null) sums.put(me,sum=sum(in->plain(in,o,true)));
        out.writeByte(11);
        out.write(sum);
        return true;
    }

    // ---- The disk ----
    private static Object read(Path file) {
        if (!Files.exists(file)) return null;
        try (var in=new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file)),1<<16))) {
            var all=hear(in);
            Files.setLastModifiedTime(file,FileTime.fromMillis(System.currentTimeMillis()));
            return all;
        } catch (IOException | ReflectiveOperationException | RuntimeException e) { return null; }
    }
    private static void write(Path file,Object answer) {
        var part=file.resolveSibling(file.getFileName()+".part");
        try {
            Files.createDirectories(file.getParent());
            var fast=new Deflater(Deflater.BEST_SPEED);
            try (var out=new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(part),fast),1<<16))) { say(out,answer,false); }
            finally { fast.end(); }
            Files.move(part,file,StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | ReflectiveOperationException | RuntimeException e) { part.toFile().delete(); }
    }
    static void tidy() { GlHands.tidy(folder(),ROOM); }

    // ---- Values as bytes ----
    /** In a question the order of a set or of names does not matter. In an answer it stays as it was. */
    private static void say(DataOutputStream out,Object o,boolean question) throws IOException, ReflectiveOperationException {
        if (!question || !brief(out,o)) plain(out,o,question);
    }
    private static void plain(DataOutputStream out,Object o,boolean question) throws IOException, ReflectiveOperationException {
        switch(o) {
            case null -> out.writeByte(0);
            case String s -> {
                out.writeByte(1);
                var b=s.getBytes(StandardCharsets.UTF_8);
                out.writeInt(b.length);
                out.write(b);
            }
            case Integer i -> {
                out.writeByte(2);
                out.writeInt(i);
            }
            case Boolean b -> {
                out.writeByte(3);
                out.writeBoolean(b);
            }
            case Float f -> {
                out.writeByte(4);
                out.writeFloat(f);
            }
            case Enum<?> e -> {
                out.writeByte(5);
                out.writeUTF(mine(e.getDeclaringClass()).getName());
                out.writeUTF(e.name());
            }
            case List<?> l -> {
                out.writeByte(6);
                all(out,l,question);
            }
            case Set<?> l -> {
                out.writeByte(7);
                all(out,question?sorted(l):l,question);
            }
            case Map<?,?> m -> {
                out.writeByte(8);
                out.writeInt(m.size());
                for (var k:question?sorted(m.keySet()):m.keySet()) {
                    say(out,k,question);
                    say(out,m.get(k),question);
                }
            }
            case BitSet b -> {
                out.writeByte(9);
                var bytes=b.toByteArray();
                out.writeInt(bytes.length);
                out.write(bytes);
            }
            case Record r -> {
                out.writeByte(10);
                out.writeUTF(mine(r.getClass()).getName());
                for (var part:r.getClass().getRecordComponents()) {
                    var read=part.getAccessor();
                    read.setAccessible(true);
                    say(out,read.invoke(r),question);
                }
            }
            default -> {
                // Something else can only be a part of a question.
                if (!question) throw new IOException("cannot keep "+o.getClass());
                out.writeUTF(mine(o.getClass()).getName());
                for (var f:o.getClass().getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    say(out,f.get(o),true);
                }
            }
        }
    }
    private static void all(DataOutputStream out,Collection<?> l,boolean question) throws IOException, ReflectiveOperationException {
        out.writeInt(l.size());
        for (var o:l) say(out,o,question);
    }
    private static List<Object> sorted(Collection<?> some) {
        var all=new ArrayList<Object>(some);
        all.sort((a,b)->String.valueOf(a).compareTo(String.valueOf(b)));
        return all;
    }
    private static Class<?> mine(Class<?> type) throws IOException {
        if (!type.getName().startsWith(OURS) && !type.getName().startsWith(GAME)) throw new IOException("unknown "+type);
        return type;
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static Object hear(DataInputStream in) throws IOException, ReflectiveOperationException {
        return switch(in.readByte()) {
            case 0 -> null;
            case 1 -> new String(in.readNBytes(in.readInt()),StandardCharsets.UTF_8);
            case 2 -> in.readInt();
            case 3 -> in.readBoolean();
            case 4 -> in.readFloat();
            case 5 -> Enum.valueOf((Class)type(in),in.readUTF());
            case 6 -> new ArrayList<>(Arrays.asList(some(in)));
            case 7 -> new LinkedHashSet<>(Arrays.asList(some(in)));
            case 8 -> {
                int n=in.readInt();
                Map all=new LinkedHashMap<>();
                boolean names=n>0;
                for (int i=0;i<n;i++) {
                    var k=hear(in);
                    names&=k instanceof Enum;
                    all.put(k,hear(in));
                }
                yield names?new EnumMap(all):all;
            }
            case 9 -> BitSet.valueOf(in.readNBytes(in.readInt()));
            case 10 -> {
                var type=type(in);
                var parts=type.getRecordComponents();
                var values=new Object[parts.length];
                for (int i=0;i<parts.length;i++) values[i]=hear(in);
                var make=type.getDeclaredConstructor(Arrays.stream(parts).map(RecordComponent::getType).toArray(Class[]::new));
                make.setAccessible(true);
                yield make.newInstance(values);
            }
            default -> throw new IOException("a broken file");
        };
    }
    private static Object[] some(DataInputStream in) throws IOException, ReflectiveOperationException {
        var all=new Object[in.readInt()];
        for (int i=0;i<all.length;i++) all[i]=hear(in);
        return all;
    }
    private static Class<?> type(DataInputStream in) throws IOException, ReflectiveOperationException {
        String name=in.readUTF();
        if (!name.startsWith(OURS) && !name.startsWith(GAME)) throw new IOException("unknown "+name);
        return Class.forName(name,false,ShaderCode.class.getClassLoader());
    }
}
