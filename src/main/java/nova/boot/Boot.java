package nova.boot;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.jar.JarFile;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import nova.visuals.mixin.PipelineCacheAccessor;
import nova.visuals.mixin.PipelinesAccessor;
import nova.visuals.mixin.RenderSystemAccessor;

/**
 * Holds the running version of the mod and replaces it with a newer one.
 * An update consists of steps, so that no frame has to wait for it:
 * the classes are loaded in the background, the shaders are compiled one by one, and the exchange itself takes one tick.
 */
public final class Boot {
    private static final String ENTRY="nova.visuals.Core";
    /** The version in the mods folder. The mixins belong to it. */
    private static final Build installed=Build.own();
    private static String version=installed.version();
    /** The running mod. Every mixin goes through this field. */
    public static volatile Hooks mod=first();
    private static RenderPipeline.Snippet gui;
    private static Path waiting;

    private Boot() {}

    public static String version() { return version; }
    public static Path folder() { return Path.of("config","nova-visuals-update").toAbsolutePath(); }

    private static Hooks create(ClassLoader loader) throws ReflectiveOperationException {
        return (Hooks)Class.forName(ENTRY,true,loader).getConstructor().newInstance();
    }
    private static Hooks first() {
        // The last update could not be put into the mods folder, for example after a crash. Use it anyway.
        try {
            var jar=ready();
            if(jar!=null) {
                var next=create(new ModLoader(jar));
                version=Build.of(jar).version();
                replaceOnExit(jar);
                return next;
            }
        } catch(Throwable e) { System.err.println("[Nova Visuals] Cannot start the downloaded version: "+e); }
        try { return create(Boot.class.getClassLoader()); }
        catch(ReflectiveOperationException e) { throw new IllegalStateException("Nova Visuals is damaged",e); }
    }
    private static Path ready() throws IOException {
        if(!Files.isDirectory(folder())) return null;
        Path best=null;
        String top=installed.version();
        try(var files=Files.list(folder())) {
            for(var file:(Iterable<Path>)files::iterator) {
                if(!file.getFileName().toString().matches("nova-visuals-[0-9.]+\\.jar")) continue;
                var build=Build.of(file);
                if(!Build.newer(build.version(),installed.version())) Files.deleteIfExists(file);
                else if(!build.hooks().equals(installed.hooks())) replaceOnExit(file);
                else if(Build.newer(build.version(),top)) {
                    best=file;
                    top=build.version();
                }
            }
        }
        return best;
    }

    /** Called once, when the game creates its own pipelines. */
    public static List<RenderPipeline> pipelines(RenderPipeline.Snippet snippet) {
        gui=snippet;
        return mod.pipelines(snippet);
    }

    /** A newer version on its way into the game. */
    public static final class Update {
        public enum State { LOADING, COMPILING, READY, DONE, RESTART, FAILED }
        public volatile State state=State.LOADING;
        /** From 0 to 1. */
        public volatile float progress;
        private final Path jar;
        private Build build;
        private Hooks next;
        private ModLoader loader;
        private List<RenderPipeline> pipelines;
        /** The same pipeline of the running version, when neither it nor its shaders have changed. */
        private RenderPipeline[] kept;
        private CompiledRenderPipeline[] compiled;
        private int[] changed;
        private int done;
        private final ArrayDeque<CompletableFuture<CompiledRenderPipeline.Pending>> pending=new ArrayDeque<>();
        private boolean arrived;

        private Update(Path jar) { this.jar=jar; }

        private void load() {
            try {
                build=Build.of(jar);
                if(!Build.newer(build.version(),version)) throw new IOException("version "+build.version()+" is not newer");
                if(!build.hooks().equals(installed.hooks())) {
                    // The part that lives inside the game has changed. It can only be read at the start.
                    replaceOnExit(jar);
                    state=State.RESTART;
                    return;
                }
                loader=new ModLoader(jar);
                var names=new ArrayList<String>();
                try(var file=new JarFile(jar.toFile())) {
                    file.stream().map(e->e.getName()).filter(n->n.startsWith("nova/visuals/") && n.endsWith(".class")
                            && !n.startsWith("nova/visuals/mixin/")).forEach(n->names.add(n.substring(0,n.length()-6).replace('/','.')));
                }
                // Reading them now means that the first use does not wait for the disk.
                for(int i=0;i<names.size();i++) {
                    // The question about its methods also makes Java check the class here and not in the game.
                    Class.forName(names.get(i),false,loader).getDeclaredMethods();
                    progress=.4f*(i+1)/names.size();
                }
                next=create(loader);
                next.prepare();
                pipelines=next.pipelines(gui);
                compiled=new CompiledRenderPipeline[pipelines.size()];
                kept=new RenderPipeline[pipelines.size()];
                var running=PipelinesAccessor.novaVisuals$all();
                for(int i=0;i<kept.length;i++) {
                    var pipeline=pipelines.get(i);
                    var old=running.get(pipeline.getLocation());
                    if(old!=null && same(pipeline,old)) kept[i]=old;
                }
                changed=IntStream.range(0,kept.length).filter(i->kept[i]==null).toArray();
                System.out.println("[Nova Visuals] Update to "+build.version()+": "+changed.length+" of "+kept.length+" shaders have changed");
                state=State.COMPILING;
            } catch(Throwable e) { fail(e); }
        }
        /** The lists of the game compare only the addresses of their elements. */
        private static boolean equal(List<?> a,List<?> b) { return new ArrayList<>(a).equals(new ArrayList<>(b)); }
        private boolean same(RenderPipeline a,RenderPipeline b) {
            if(a.isCull()!=b.isCull() || a.pushConstantSize()!=b.pushConstantSize() || a.getPolygonMode()!=b.getPolygonMode()
                    || a.getPrimitiveTopology()!=b.getPrimitiveTopology()
                    || !Objects.equals(a.getDepthStencilState(),b.getDepthStencilState())
                    || !equal(a.getColorTargetStates(),b.getColorTargetStates())
                    || !equal(a.getVertexFormatBindings(),b.getVertexFormatBindings())
                    || !equal(a.getBindGroupLayouts(),b.getBindGroupLayouts())
                    || !a.getShaderDefines().equals(b.getShaderDefines()) || !a.getShaders().equals(b.getShaders())) return false;
            for(var shader:a.getShaders().entrySet())
                if(!Objects.equals(next.shader(shader.getValue(),shader.getKey()),mod.shader(shader.getValue(),shader.getKey()))) return false;
            return true;
        }
        private void fail(Throwable e) {
            System.err.println("[Nova Visuals] The update failed, the running version stays: "+e);
            if(compiled!=null) for(var pipeline:compiled) if(pipeline!=null) pipeline.close();
            compiled=null;
            next=null;
            state=State.FAILED;
        }

        /** Main thread, once per frame. Does a small part of the work. */
        public void step(Minecraft game,Executor worker) {
            if(state!=State.COMPILING) return;
            try {
                if(!arrived) {
                    arrived=true;
                    next.arrive(version,build.version());
                    return;
                }
                // The background threads stay a few shaders ahead. At most one is finished in a frame.
                int started=done+pending.size();
                if(started<changed.length && pending.size()<4)
                    pending.add(RenderSystem.getDevice().compilePipeline(pipelines.get(changed[started]),source(next),worker));
                if(!pending.isEmpty() && pending.peek().isDone()) {
                    var pipeline=pending.poll().join().finishCompile();
                    if(pipeline==null) throw new IllegalStateException("shader "+pipelines.get(changed[done]).getLocation());
                    compiled[changed[done++]]=pipeline;
                }
                progress=.4f+.6f*done/Math.max(1,changed.length);
                if(done==changed.length) {
                    progress=1;
                    state=State.READY;
                }
            } catch(Throwable e) { fail(e); }
        }

        /** Main thread, between two frames. */
        public void exchange(Minecraft game) {
            if(state!=State.READY) return;
            var old=mod;
            boolean menu=false;
            try { menu=old.leave(game); }
            catch(RuntimeException e) { System.err.println("[Nova Visuals] The old version did not close cleanly: "+e); }
            var all=PipelinesAccessor.novaVisuals$all();
            var cache=RenderSystemAccessor.novaVisuals$cache();
            var ready=cache==null?null:((PipelineCacheAccessor)cache).novaVisuals$compiled();
            all.keySet().removeIf(id->id.getNamespace().equals("nova_visuals"));
            for(int i=0;i<pipelines.size();i++) {
                var pipeline=pipelines.get(i);
                all.put(pipeline.getLocation(),pipeline);
                if(ready==null) continue;
                // A missing one is compiled by the game at its first use.
                var shader=compiled[i]!=null?compiled[i]:ready.remove(kept[i]);
                if(shader!=null) ready.put(pipeline,shader);
            }
            if(ready!=null) ready.entrySet().removeIf(entry->{
                var pipeline=entry.getKey();
                if(!pipeline.getLocation().getNamespace().equals("nova_visuals") || all.get(pipeline.getLocation())==pipeline) return false;
                entry.getValue().close();
                return true;
            });
            mod=next;
            version=build.version();
            replaceOnExit(jar);
            state=State.DONE;
            next.settle(game,menu);
        }
    }
    /** The new shaders are asked for while the old version still answers for the game. */
    private static ShaderSource source(Hooks next) {
        PipelineCache cache=RenderSystemAccessor.novaVisuals$cache();
        var game=((PipelineCacheAccessor)cache).novaVisuals$source();
        return new ShaderSource() {
            @Override public String getShader(Identifier id,ShaderType type) {
                var own=next.shader(id,type);
                return own!=null?own:game.getShader(id,type);
            }
            @Override public CachedIncludeSource getInclude(Identifier id) { return game.getInclude(id); }
            // It belongs to the game.
            @Override public void close() {}
        };
    }

    public static Update update(Path jar,Executor worker) {
        var update=new Update(jar);
        worker.execute(update::load);
        return update;
    }

    /** The JAR of the mod that the game has started with, or null when it runs from loose classes. */
    private static Path installedJar() {
        try {
            var path=Path.of(Boot.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return Files.isRegularFile(path) && path.toString().endsWith(".jar")?path:null;
        } catch(Exception e) { return null; }
    }
    /** The game keeps its JAR open. A small helper puts the new one in its place as soon as the game is closed. */
    private static synchronized void replaceOnExit(Path jar) {
        if(waiting==null) Runtime.getRuntime().addShutdownHook(new Thread(Boot::handOver,"Nova update exit"));
        waiting=jar;
    }
    private static void handOver() {
        try {
            var target=installedJar();
            var java=Path.of(System.getProperty("java.home"),"bin","java"+(System.getProperty("os.name").startsWith("Windows")?"w.exe":""));
            if(target==null || !Files.isRegularFile(java)) return;
            // One small class, so that the helper does not hold the files that it moves.
            var helper=folder().resolve("nova/boot/Install.class");
            Files.createDirectories(helper.getParent());
            try(var in=Boot.class.getResourceAsStream("Install.class")) { Files.copy(in,helper,StandardCopyOption.REPLACE_EXISTING); }
            new ProcessBuilder(java.toString(),"-Xmx64m","-cp",folder().toString(),"nova.boot.Install",
                    Long.toString(ProcessHandle.current().pid()),waiting.toString(),target.toString())
                    .directory(folder().toFile()).redirectErrorStream(true)
                    .redirectOutput(folder().resolve("install.log").toFile()).start();
        } catch(Exception e) { System.err.println("[Nova Visuals] Cannot install the update: "+e); }
    }
}
