package nova.visuals;

import com.google.common.collect.ImmutableList;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Modifier;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.backend.RenderBackend;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.opengl.GlGraphicsShader;
import net.irisshaders.iris.opengl.GlRenderBackend;
import net.irisshaders.iris.opengl.GlShaderBindings;
import net.irisshaders.iris.pipeline.GraphicsBackend;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.TransformPatcher;
import net.irisshaders.iris.pipeline.transform.WorldShaderTransformer;
import net.irisshaders.iris.pipeline.transform.vulkan.VulkanShaderPatcher;
import net.irisshaders.iris.samplers.ProgramSamplers;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.loading.ProgramArrayId;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.irisshaders.iris.targets.ColorAttachmentPlan;
import net.irisshaders.iris.targets.WorldRenderTargets;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.irisshaders.iris.uniforms.buffer.DrawUniforms;
import net.minecraft.client.Minecraft;
import nova.visuals.ShaderCode.Question;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/**
 * The only class that touches Iris, and only in a game that has it. Iris itself makes a pack in one piece while the game stands still.
 * This makes the same in parts: the files and the code in the background, the programs in helpers beside the game, and the game goes on
 * with what it had. What has run once can also be taken out of Iris and put back in at once.
 */
@SuppressWarnings("unchecked")
final class IrisBridge {
    private IrisBridge() {}

    // ---- What Iris offers itself ----
    static String name() { return Iris.getIrisConfig().getShaderPackName().orElse(null); }
    static boolean on() { return Iris.getIrisConfig().areShadersEnabled(); }
    /** What the next start of the game finds. */
    static void write(String name) throws IOException {
        var c=Iris.getIrisConfig();
        if (name!=null) c.setShaderPackName(name);
        c.setShadersEnabled(name!=null);
        c.save();
    }
    /** Tells Iris again what runs, after its file has got something else. */
    static void say(String name) {
        var c=Iris.getIrisConfig();
        c.setShaderPackName(name);
        c.setShadersEnabled(true);
    }
    /** All in one piece. Without a pack this is quick. */
    static void run(String name) throws IOException {
        write(name);
        Iris.reload();
    }
    /** Iris quietly draws the plain world when it cannot make the programs of a pack. */
    static boolean runs() { return Iris.getCurrentPack().isPresent() && !Iris.isFallback() && !(Iris.getPipelineManager().getPipelineNullable() instanceof VanillaRenderingPipeline); }
    static boolean paints() { return Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline; }
    private static VarHandle NODES;
    /** What the picture of the shadows collects. */
    static net.minecraft.client.renderer.SubmitNodeStorage nodes(net.irisshaders.iris.shadows.ShadowRenderer from) {
        try {
            if (NODES==null) NODES=MethodHandles.privateLookupIn(net.irisshaders.iris.shadows.ShadowRenderer.class,MethodHandles.lookup())
                    .findVarHandle(net.irisshaders.iris.shadows.ShadowRenderer.class,"submitNodeStorage",net.minecraft.client.renderer.SubmitNodeStorage.class);
            return (net.minecraft.client.renderer.SubmitNodeStorage)NODES.get(from);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static boolean shadows() { return ShadowRenderingState.areShadowsCurrentlyBeingRendered(); }
    static String error() {
        var e=Iris.getStoredError();
        return e.isPresent() && e.get().getMessage()!=null?e.get().getMessage():"";
    }
    static boolean can(String option,String value) {
        var pack=Iris.getCurrentPack();
        return pack.isPresent() && pack.get().getShaderPackOptions().getRealtimeSettings().canApplyLive(option,value);
    }
    static void set(String option,String value) {
        var pack=Iris.getCurrentPack();
        if (pack.isPresent()) pack.get().getShaderPackOptions().getRealtimeSettings().set(option,value);
    }

    // Iris does not run without Sodium, which draws the ground.
    /** Nothing waits to be built in this moment. The next frame can already ask for more. */
    static boolean quiet() {
        var ground=SodiumWorldRenderer.instanceNullable();
        return ground==null || Minecraft.getInstance().level==null || ground.isTerrainRenderComplete();
    }
    /** So many pieces of the ground are in the picture. */
    static int ground() {
        var ground=SodiumWorldRenderer.instanceNullable();
        return ground==null || Minecraft.getInstance().level==null?0:ground.getVisibleChunkCount();
    }

    // ---- Its inner places ----
    private static VarHandle PACK,NAME,ZIP,FALLBACK,BACKEND,LINES,PROGRAMS,READY,TITLE,HOLDERS,SHADER,OUTER,SHADERS,NAMED,FORMAT,SOURCES,VARIANTS,SAMPLERS,UNIFORMS;
    /** Whether a pack has told the game its numbers of the blocks. */
    private static VarHandle TOLD;
    private static MethodHandle DESTROY;
    private static VarHandle[] RULES;
    private static int STATES,TYPES;
    /** Which of them the ground does not know. */
    private static final Set<Integer> LOOSE=new HashSet<>();
    /** False with an Iris that is built in another way. Then everything goes through its own reload. */
    private static final boolean inside=inside();
    private static boolean inside() {
        try {
            var iris=MethodHandles.privateLookupIn(Iris.class,MethodHandles.lookup());
            PACK=iris.findStaticVarHandle(Iris.class,"currentPack",ShaderPack.class);
            NAME=iris.findStaticVarHandle(Iris.class,"currentPackName",String.class);
            ZIP=iris.findStaticVarHandle(Iris.class,"zipFileSystem",FileSystem.class);
            FALLBACK=iris.findStaticVarHandle(Iris.class,"fallback",boolean.class);
            BACKEND=iris.findStaticVarHandle(Iris.class,"renderBackend",RenderBackend.class);
            DESTROY=iris.findStatic(Iris.class,"destroyEverything",MethodType.methodType(void.class));
            LINES=MethodHandles.privateLookupIn(PipelineManager.class,MethodHandles.lookup()).findVarHandle(PipelineManager.class,"pipelinesPerDimension",Map.class);
            PROGRAMS=MethodHandles.privateLookupIn(GlRenderBackend.class,MethodHandles.lookup()).findVarHandle(GlRenderBackend.class,"shaders",Map.class);
            var program=MethodHandles.privateLookupIn(GlShaderBindings.class,MethodHandles.lookup());
            READY=program.findVarHandle(GlShaderBindings.class,"ready",boolean.class);
            TITLE=program.findVarHandle(GlShaderBindings.class,"name",String.class);
            HOLDERS=program.findVarHandle(GlShaderBindings.class,"references",int.class);
            SHADER=MethodHandles.privateLookupIn(GlGraphicsShader.class,MethodHandles.lookup()).findVarHandle(GlGraphicsShader.class,"shader",GlShaderBindings.class);
            var line=Class.forName("net.irisshaders.iris.opengl.GlGraphicsShader$Pipeline");
            OUTER=MethodHandles.privateLookupIn(line,MethodHandles.lookup()).findVarHandle(line,"this$0",GlGraphicsShader.class);
            SHADERS=MethodHandles.privateLookupIn(IrisRenderingPipeline.class,MethodHandles.lookup()).findVarHandle(IrisRenderingPipeline.class,"loadedShaders",Set.class);
            TOLD=MethodHandles.privateLookupIn(IrisRenderingPipeline.class,MethodHandles.lookup()).findVarHandle(IrisRenderingPipeline.class,"initializedBlockIds",boolean.class);
            var shader=MethodHandles.privateLookupIn(ExtendedShader.class,MethodHandles.lookup());
            NAMED=shader.findVarHandle(ExtendedShader.class,"name",String.class);
            FORMAT=shader.findVarHandle(ExtendedShader.class,"vertexFormat",VertexFormat.class);
            SOURCES=shader.findVarHandle(ExtendedShader.class,"sources",Map.class);
            VARIANTS=shader.findVarHandle(ExtendedShader.class,"variants",Map.class);
            var variant=MethodHandles.privateLookupIn(ExtendedShader.Variant.class,MethodHandles.lookup());
            SAMPLERS=variant.findVarHandle(ExtendedShader.Variant.class,"samplers",ProgramSamplers.class);
            UNIFORMS=variant.findVarHandle(ExtendedShader.Variant.class,"uniforms",DrawUniforms.class);
            var rules=MethodHandles.privateLookupIn(WorldRenderingSettings.class,MethodHandles.lookup());
            var all=new ArrayList<VarHandle>();
            for (var f:WorldRenderingSettings.class.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) {
                if (List.of("reloadRequired","entityIds","itemIds","hasVillagerConversionId","separateEntityDraws").contains(f.getName())) LOOSE.add(all.size());
                if (f.getName().equals("blockStateIds")) STATES=all.size();
                if (f.getName().equals("blockTypeIds")) TYPES=all.size();
                all.add(rules.unreflectVarHandle(f));
            }
            RULES=all.toArray(VarHandle[]::new);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("Nova Visuals starts shaders in one piece with this Iris: "+e);
            return false;
        }
    }
    /** Whether a pack can be made while the game goes on. */
    static boolean smooth() { return inside && Iris.getRenderBackend() instanceof GlRenderBackend; }

    /** What the pack that runs tells the rest of the game: the blocks it knows and how their corners are kept. */
    private static Object[] rules() {
        var all=new Object[RULES.length];
        for (int i=0;i<all.length;i++) all[i]=RULES[i].get(WorldRenderingSettings.INSTANCE);
        return all;
    }
    private static void rules(Object[] all) { for (int i=0;i<all.length;i++) RULES[i].set(WorldRenderingSettings.INSTANCE,all[i]); }
    /** Both want the same corners, as two versions of one pack mostly do. Then the ground can stay as it is. */
    private static boolean alike(Object[] a,Object[] b) {
        for (int i=0;i<a.length;i++) if (!LOOSE.contains(i) && !Objects.equals(a[i],b[i])) return false;
        return true;
    }
    private static Map<NamespacedId,WorldRenderingPipeline> lines() { return (Map<NamespacedId,WorldRenderingPipeline>)LINES.get(Iris.getPipelineManager()); }

    // ---- A finished pack beside Iris ----
    static final class Kept implements WorldShader.Kept {
        private final ShaderPack pack;
        private final String name;
        private final Map<NamespacedId,WorldRenderingPipeline> lines;
        private final Object[] rules;
        private final FileSystem zip;
        private Kept(ShaderPack pack,String name,Map<NamespacedId,WorldRenderingPipeline> lines,Object[] rules,FileSystem zip) {
            this.pack=pack;
            this.name=name;
            this.lines=lines;
            this.rules=rules;
            this.zip=zip;
        }
        /** Whether the edges of the screen are dark with it. Null when it is asked about itself. */
        @Override public Boolean edges(Object asked) {
            for (var line:lines.values()) return line==asked?null:(Boolean)line.shouldRenderVignette();
            return null;
        }
    }
    /** Takes out what runs, so that Iris does not destroy it. Something else has to come in right after this. */
    static Kept take() {
        var pack=(ShaderPack)PACK.get();
        if (pack==null) return null;
        var lines=lines();
        var kept=new Kept(pack,(String)NAME.get(),new HashMap<>(lines),rules(),(FileSystem)ZIP.get());
        lines.clear();
        ZIP.set((FileSystem)null);
        return kept;
    }
    /** From now on the world is drawn by this one. What still ran is destroyed. True when the ground is made anew. */
    static boolean put(WorldShader.Kept some,boolean same) throws Exception {
        var k=(Kept)some;
        boolean anew=!same || !alike(rules(),k.rules);
        try { DESTROY.invokeExact(); }
        catch (Exception | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException(e); }
        ZIP.set(k.zip);
        PACK.set(k.pack);
        NAME.set(k.name);
        FALLBACK.set(false);
        rules(k.rules);
        lines().putAll(k.lines);
        SystemTimeUniforms.COUNTER.reset();
        SystemTimeUniforms.TIMER.reset();
        var game=Minecraft.getInstance();
        // The corners of the blocks look different now.
        if (anew && game.level!=null) game.levelExtractor.allChanged();
        WorldRenderingSettings.INSTANCE.clearReloadRequired();
        if (game.level!=null) Iris.getPipelineManager().preparePipeline(Iris.getCurrentDimension());
        return anew;
    }
    static void drop(WorldShader.Kept some) {
        var k=(Kept)some;
        for (var line:k.lines.values()) {
            Iris.getRenderBackend().resetBindings();
            line.destroy();
        }
        k.lines.clear();
        close(k.zip);
    }
    private static void close(FileSystem zip) {
        if (zip!=null) try { zip.close(); } catch (IOException | UnsupportedOperationException e) { /* A folder has none. */ }
    }

    // ---- A new one ----
    /** What a pack is told about this computer. */
    static volatile ImmutableList<StringPair> words;
    /** Iris wants to write code. Null when it has to do that itself. Of a pack in the making the background does it, and the render thread goes on. */
    static Object code(Question what,Object... given) { return code(what,given,given); }
    private static Object code(Question what,Object[] about,Object[] given) {
        if (ShaderCode.writing()) return null;
        asked++;
        if (!Pieces.here()) return ShaderCode.of(what,about,given);
        made++;
        if (what!=Question.ATTRIBUTES) return Pieces.aside(()->ShaderCode.of(what,about,given));
        // The same few are asked for again and again.
        var key=Arrays.asList(about[0],new ArrayList<>((List<?>)about[1]));
        var old=quick.get(key);
        if (old==null) {
            old=Pieces.aside(()->ShaderCode.of(what,about,given));
            if (old!=null) quick.put(key,old);
        }
        return old;
    }
    private static final HashMap<Object,Object> quick=new HashMap<>();
    static Object program(String name,Map<PatchShaderType,String> code,ProgramSamplers samplers,DrawUniforms uniforms,ColorAttachmentPlan.Program targets) {
        // Vulkan has places of its own for every pack.
        if (GraphicsBackend.isVulkan()) return null;
        // One that only counts has no pictures to draw on.
        return code(Question.PROGRAM,new Object[]{code,targets==null?null:targets.outputLocations(),targets==null?0:targets.attachmentCount(),uniforms.registeredUniforms(),uniforms.plan()},
                new Object[]{name,code,samplers,uniforms,targets});
    }
    /** Iris now goes through its programs one after another. The background runs ahead, so that every answer is there when Iris asks. */
    static void prepare(IrisRenderingPipeline line) {
        if (GraphicsBackend.isVulkan()) return;
        var jobs=new ArrayList<Runnable>();
        for (var shader:(Set<ExtendedShader>)SHADERS.get(line)) {
            String name=(String)NAMED.get(shader);
            var format=List.of((VertexFormat)FORMAT.get(shader));
            var formats=WorldShaderTransformer.availableFormats(format);
            var code=(Map<PatchShaderType,String>)SOURCES.get(shader);
            ((Map<WorldRenderTargets.Phase,ExtendedShader.Variant>)VARIANTS.get(shader)).forEach((phase,variant)->{
                var targets=line.getWorldTargets().getAttachmentPlan(phase,name).program(name).withoutRemapping();
                var samplers=(ProgramSamplers)SAMPLERS.get(variant);
                var uniforms=(DrawUniforms)UNIFORMS.get(variant);
                jobs.add(()->{
                    var patched=TransformPatcher.patchProgram(name,WorldShaderTransformer.vertexInputs(code,formats),samplers,uniforms,targets);
                    WorldShaderTransformer.attributes(patched.sources().get(PatchShaderType.VERTEX),format);
                });
            });
        }
        together(jobs,0,()->false);
    }
    private static void together(List<Runnable> jobs,int from,BooleanSupplier stop) {
        var next=new AtomicInteger(from);
        for (int k=0;k<4;k++) Workers.CODE.execute(()->{
            for (int i;(i=next.getAndIncrement())<jobs.size() && !stop.getAsBoolean();) {
                // What is really wrong with it, Iris says itself.
                try { jobs.get(i).run(); } catch (RuntimeException e) { /* Then it is only not ready in advance. */ }
                if (ShaderCode.fresh) GlHands.prepare();
            }
        });
    }
    private static volatile int asked;
    private static int made;

    // ---- Programs that still come while their pack already runs ----
    private static final ArrayList<GlShaderBindings> rest=new ArrayList<>();
    private static int many;
    /** Nothing goes without these. The others belong to things that only now and then are there. */
    private static boolean needed(GlShaderBindings b) {
        String name=(String)TITLE.get(b);
        for (var key:ShaderKey.values()) if (key.getName().equals(name)) return switch(key) {
            case SKY_BASIC,SKY_BASIC_COLOR,SKY_TEXTURED,SKY_TEXTURED_COLOR,CLOUDS,CLOUDS_SODIUM,SODIUM_TERRAIN_SOLID,SODIUM_TERRAIN_CUTOUT,SODIUM_TERRAIN_TRANSLUCENT,
                    SHADOW_SODIUM_TERRAIN_SOLID,SHADOW_SODIUM_TERRAIN_CUTOUT,SHADOW_SODIUM_TERRAIN_TRANSLUCENT -> true;
            default -> false;
        };
        return true;
    }
    static void link(GlShaderBindings b,int program) { GlHands.link(program,needed(b)); }
    // ---- A second program of the blocks, with snow and autumn in it. See Seasons ----
    private static final class Twin {
        /** The code with the season. */
        Future<String[]> text;
        GlShaderBindings own;
        boolean ready;
    }
    /** Null for a program that has nothing to do with it. */
    private static final IdentityHashMap<GlShaderBindings,Twin> twins=new IdentityHashMap<>();
    /** What the next program of Iris gets instead of its own code. */
    private static String[] dressed;
    static String text(GlShaderBindings b,String text) { return dressed==null?text:text.equals(b.source.sources().get(PatchShaderType.VERTEX))?dressed[0]:dressed[1]; }
    static boolean dresses() { return dressed!=null; }
    /** The one to draw with instead, or null. The first question for one that could have it starts the work. */
    static GlShaderBindings twin(GlShaderBindings b) {
        var t=twins.get(b);
        if (t!=null) {
            if (!Seasons.ready || !t.ready) return null;
            Seasons.seen=true;
            return t.own;
        }
        if (twins.containsKey(b)) return null;
        var all=b.source.sources();
        String name=inside?(String)TITLE.get(b):"";
        if (GraphicsBackend.isVulkan() || !GlHands.helps() || all.size()!=2
                || !name.equals(ShaderKey.SODIUM_TERRAIN_SOLID.getName()) && !name.equals(ShaderKey.SODIUM_TERRAIN_CUTOUT.getName())) {
            twins.put(b,null);
            return null;
        }
        t=new Twin();
        String v=all.get(PatchShaderType.VERTEX),f=all.get(PatchShaderType.FRAGMENT);
        t.text=Workers.POOL.submit(()->{
            var out=new String[]{Seasons.into(v,f,v),Seasons.into(v,f,f)};
            return out[0]==v || out[1]==f?null:out;
        });
        twins.put(b,t);
        return null;
    }
    /** Every frame while there are any. True when all of them can draw. Until then the season lies over the picture as without a pack. */
    static boolean twins() {
        boolean all=true,some=false,busy=false;
        for (var i=twins.entrySet().iterator();i.hasNext();) {
            var e=i.next();
            var t=e.getValue();
            if ((int)HOLDERS.get(e.getKey())<=0) {
                // Its pack is gone.
                if (t!=null && t.own!=null) t.own.close();
                i.remove();
                continue;
            }
            if (t==null) continue;
            some=true;
            if (t.ready) continue;
            all=false;
            // One step in a frame.
            if (busy) continue;
            if (t.own==null) {
                if (!t.text.isDone()) continue;
                busy=true;
                dressed=PixelPatch.result(t.text);
                try { if (dressed!=null) t.own=new GlShaderBindings("nova_season",e.getKey().source); }
                finally { dressed=null; }
                if (t.own==null) e.setValue(null);
            } else if (GlHands.lost(t.own.program)) {
                t.own.close();
                e.setValue(null);
            } else if (GlHands.has(t.own.program)) {
                busy=true;
                t.own.finishCompilation();
                GlHands.draw(t.own.program);
                t.ready=true;
            }
        }
        return all && some;
    }
    /** All of them go. */
    static void part() {
        for (var t:twins.values()) if (t!=null && t.own!=null) t.own.close();
        twins.clear();
    }

    /** What is drawn with a program that is not there yet stays away until it comes. Its turn comes sooner then. */
    private static Object idle;
    static boolean idle(Object commands) { return idle!=null && idle==commands; }
    /** The game draws something of its own. */
    static void awake() { idle=null; }
    static boolean bind(Object commands,Object pipeline) {
        idle=null;
        if (rest.isEmpty()) return false;
        var b=(GlShaderBindings)SHADER.get((GlGraphicsShader)OUTER.get(pipeline));
        if ((boolean)READY.get(b) || !GlHands.waits(b.program)) return false;
        GlHands.hurry(b.program);
        idle=commands;
        return true;
    }
    /** How much of what runs has come, up to one. */
    static float whole() { return rest.isEmpty()?1:1-rest.size()/(float)Math.max(1,many); }
    private static void follow(long nanos) {
        ready(rest,nanos,false);
        if (rest.isEmpty()) {
            idle=null;
            ShaderCode.forget();
            ShaderLab.revision++;
        }
    }
    private static boolean draws(GlShaderBindings b) { return b.source.sources().keySet().stream().allMatch(t->t==PatchShaderType.VERTEX || t==PatchShaderType.FRAGMENT); }
    /** Render thread, every frame. True when the graphics card has all of them, or at least those that are needed. */
    private static boolean ready(List<GlShaderBindings> open,long nanos,boolean some) {
        long until=System.nanoTime()+nanos;
        boolean over=true,full=false;
        for (var i=open.iterator();i.hasNext();) {
            var b=i.next();
            if (!(boolean)READY.get(b) && (int)HOLDERS.get(b)>0) {
                if (full || !GlHands.has(b.program)) {
                    over&=some && !needed(b);
                    continue;
                }
                b.finishCompilation();
                if (some && needed(b) && draws(b)) GlHands.draw(b.program);
                full=System.nanoTime()>until;
            }
            i.remove();
        }
        return over;
    }
    /** Those that nobody wants any more. Iris cannot take away half a pack, so they are finished first. */
    private static final ArrayList<Start> late=new ArrayList<>();
    private static int leaving;
    /** Every frame. True while there is one. */
    static boolean frame() {
        if (!rest.isEmpty()) follow(3_000_000L);
        if (!late.isEmpty() && late.getFirst().leave(3_000_000L)) late.removeFirst();
        return !late.isEmpty() || leaving>0 || !rest.isEmpty();
    }
    /** All of them right now. */
    static void end() {
        // A game that ends takes everything with it.
        if (Minecraft.getInstance().isRunning()) {
            for (var s:late) s.leave(Long.MAX_VALUE/2);
            for (var b:rest) if ((int)HOLDERS.get(b)>0) b.finishCompilation();
        }
        late.clear();
        rest.clear();
        idle=null;
    }
    static WorldShader.Start start(Path file,Map<String,String> values) { return new Start(file,values); }
    static final class Start implements WorldShader.Start {
        private final Path file;
        private final Map<String,String> values;
        private final NamespacedId place;
        private final GLCapabilities can=GL.getCapabilities();
        private volatile boolean stop;
        private volatile int all;
        private FileSystem zip;
        private ShaderPack pack;
        private ProgramSet set;
        private IrisRenderingPipeline line;
        private Object[] rules;
        private Object states,types;
        private ArrayList<GlShaderBindings> open;
        private int programs;
        private Pieces pieces;
        private Exception wrong;

        /** Render thread. */
        Start(Path file,Map<String,String> values) {
            this.file=file;
            this.values=values;
            if (words==null) words=StandardMacros.createStandardEnvironmentDefines();
            GlHands.card();
            place=Iris.getCurrentDimension();
        }
        /** How far it is, up to one. */
        @Override public float progress() {
            if (open!=null) return .8f+.2f*(1-open.size()/(float)Math.max(1,programs));
            // Iris asks for the code of each program twice.
            if (pieces!=null) return .1f+.7f*Math.min(1,made/(4.4f*Math.max(1,all)));
            return pack==null?0:.06f;
        }

        /** Background thread. Afterwards Iris finds the finished code of every program in its own memory. */
        @Override public void read() throws IOException {
            Pieces.warm();
            // A pack asks what the graphics card can do. Nothing is drawn here.
            GL.setCapabilities(can);
            try { make(); }
            finally { GL.setCapabilities(null); }
        }
        private void make() throws IOException {
            Path root;
            if (Files.isDirectory(file)) root=file.resolve("shaders");
            else {
                zip=FileSystems.newFileSystem(file,Iris.class.getClassLoader());
                root=shaders(zip.getRootDirectories().iterator().next());
            }
            if (root==null || !Files.exists(root)) throw new IOException("There is no folder with shaders");
            pack=new ShaderPack(root,values,words,zip!=null);
            set=pack.getProgramSet(place);
            // Iris does this in the first frame, and then all the ground goes once more.
            try {
                var ids=pack.getIdMap();
                states=BlockMaterialMapping.createBlockStateIdMap(ids.getBlockProperties(),ids.getTagEntries());
                types=BlockMaterialMapping.createBlockTypeMap(ids.getBlockRenderTypeMap());
            } catch (RuntimeException e) { states=null; }
            ShaderCode.fresh=false;
            var jobs=code();
            all=jobs.size();
            // The first one shows whether Iris asks us at all. Without that nobody else may write at the same time.
            int before=asked;
            if (all>0) try { jobs.getFirst().run(); } catch (RuntimeException e) { return; }
            if (asked==before) return;
            together(jobs,1,()->stop);
        }
        private static Path shaders(Path root) throws IOException {
            var first=root.resolve("shaders");
            if (Files.exists(first)) return first;
            try (var all=Files.walk(root)) { return all.filter(Files::isDirectory).filter(p->p.endsWith("shaders")).findFirst().orElse(null); }
        }
        /** Asks for the code in the same words as Iris does. A question that differs only costs time later. */
        private List<Runnable> code() {
            var resolver=new ProgramFallbackResolver(set);
            var map=set.getPackDirectives().getTextureMap();
            var jobs=new ArrayList<Runnable>();
            for (var key:ShaderKey.values()) {
                var source=resolver.resolve(key.getProgram()).orElse(null);
                if (source==null) continue;
                jobs.add(()->{
                    var own=textures(TextureStage.GBUFFERS_AND_SHADOW);
                    var alpha=source.getDirectives().getAlphaTestOverride().orElse(key.getAlphaTest());
                    String v=source.getVertexSource().orElseThrow(),g=source.getGeometrySource().orElse(null),c=source.getTessControlSource().orElse(null),
                            e=source.getTessEvalSource().orElse(null),f=source.getFragmentSource().orElseThrow();
                    if (key.patch==Patch.SODIUM) {
                        look(TransformPatcher.patchSodium(key.getName(),v,g,c,e,f,alpha,map,own,key.isShadow()));
                        return;
                    }
                    boolean lines=key.getProgram()==ProgramId.Line && resolver.has(ProgramId.Line);
                    var inputs=new ShaderAttributeInputs(key.getVertexFormat(),key.shouldIgnoreLightmap(),lines,!key.isShadow() && key.isGlint(),key.isText(),false);
                    look(WorldShaderTransformer.patchMatrices(real(TransformPatcher.patchVanilla(key.getName(),v,g,c,e,f,alpha,lines,key==ShaderKey.CLOUDS,true,inputs,map,own)),
                            key.isIntensity()));
                });
            }
            for (var id:ProgramArrayId.values()) {
                var stage=switch(id) {
                    case Setup -> TextureStage.SETUP;
                    case Begin -> TextureStage.BEGIN;
                    case ShadowComposite -> TextureStage.SHADOWCOMP;
                    case Prepare -> TextureStage.PREPARE;
                    case Deferred -> TextureStage.DEFERRED;
                    case Composite -> TextureStage.COMPOSITE_AND_FINAL;
                };
                if (id!=ProgramArrayId.Setup) for (var source:set.getComposite(id)) flat(jobs,source,stage);
                if (id!=ProgramArrayId.Setup) for (var some:set.getCompute(id)) compute(jobs,some,stage);
            }
            flat(jobs,set.get(ProgramId.Final).orElse(null),TextureStage.COMPOSITE_AND_FINAL);
            compute(jobs,set.getFinalCompute(),TextureStage.COMPOSITE_AND_FINAL);
            compute(jobs,set.getShadowCompute(),TextureStage.GBUFFERS_AND_SHADOW);
            compute(jobs,set.getSetup(),TextureStage.SETUP);
            return jobs;
        }
        private Set<String> textures(TextureStage stage) {
            var some=pack.getCustomTextureDataMap().get(stage);
            return some==null?Set.of():some.keySet();
        }
        private void flat(List<Runnable> jobs,ProgramSource source,TextureStage stage) {
            if (source==null || !source.isValid()) return;
            jobs.add(()->look(TransformPatcher.patchComposite(source.getName(),source.getVertexSource().orElseThrow(),source.getGeometrySource().orElse(null),
                    source.getFragmentSource().orElseThrow(),stage,set.getPackDirectives().getTextureMap(),textures(stage))));
        }
        private void compute(List<Runnable> jobs,ComputeSource[] some,TextureStage stage) {
            if (some!=null) for (var source:some) if (source!=null && source.getSource().isPresent()) jobs.add(()->look(Map.of(PatchShaderType.COMPUTE,
                    TransformPatcher.patchCompute(source.getName(),source.getSource().get(),stage,set.getPackDirectives().getTextureMap(),textures(stage)))));
        }
        private static Map<PatchShaderType,String> real(Map<PatchShaderType,String> code) {
            var real=new EnumMap<PatchShaderType,String>(PatchShaderType.class);
            code.forEach((type,text)->{ if (text!=null) real.put(type,text); });
            return real;
        }
        private static void look(Map<PatchShaderType,String> code) { VulkanShaderPatcher.discover(real(code)); }

        /** Render thread, every frame. True when everything of it is made. The game does not see it yet. */
        @Override public boolean build(long nanos) throws Exception {
            if (open!=null) return true;
            if (wrong!=null) throw wrong;
            if (pieces==null) {
                made=0;
                quick.clear();
                pieces=new Pieces(()->line=new IrisRenderingPipeline(set));
            }
            var backend=(GlRenderBackend)BACKEND.get();
            var before=rules();
            var other=(ShaderPack)PACK.get();
            PACK.set(pack);
            if (rules!=null) rules(rules);
            boolean over;
            try { over=pieces.go(nanos); }
            catch (Exception e) {
                wrong=e;
                throw e;
            } finally {
                rules=rules();
                PACK.set(other);
                rules(before);
                backend.resetBindings();
            }
            if (!over) return false;
            open=new ArrayList<>();
            for (Object o:((Map<?,?>)PROGRAMS.get(backend)).values()) if (o instanceof GlShaderBindings b && !(boolean)READY.get(b)) open.add(b);
            programs=open.size();
            return true;
        }
        /** Render thread, every frame. True when the graphics card has all programs. */
        @Override public boolean ready(long nanos) {
            return IrisBridge.ready(open,nanos,line!=null && !stop);
        }
        /** It runs from now on, and what is not there yet follows. */
        @Override public Kept finished() {
            rest.addAll(open);
            many=rest.size();
            if (rest.isEmpty()) ShaderCode.forget();
            if (states!=null && types!=null) {
                rules[STATES]=states;
                rules[TYPES]=types;
                TOLD.set(line,true);
            }
            var lines=new HashMap<NamespacedId,WorldRenderingPipeline>();
            lines.put(place,line);
            var kept=new Kept(pack,file.getFileName().toString(),lines,rules,zip);
            line=null;
            zip=null;
            return kept;
        }
        @Override public void stop() {
            stop=true;
            leaving++;
        }
        /** Render thread, after the background is through with it. */
        @Override public void close() {
            leaving--;
            if (pieces==null || leave(0)) remove();
            else late.add(this);
        }
        private boolean leave(long nanos) {
            try { if (!build(nanos)) return false; }
            catch (Exception | LinkageError e) {
                System.err.println("Nova Visuals could not clear away a shader: "+e);
            }
            remove();
            return true;
        }
        private void remove() {
            if (line!=null) {
                Iris.getRenderBackend().resetBindings();
                line.destroy();
            }
            line=null;
            // The helpers have something better to do now.
            if (open!=null) for (var b:open) GlHands.later(b.program);
            IrisBridge.close(zip);
            zip=null;
        }
    }
}
