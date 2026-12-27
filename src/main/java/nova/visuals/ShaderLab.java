package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import nova.visuals.ShaderPack.Refusal;
import org.joml.Vector4f;

/**
 * The shader packs of the Shader Editor, which are the files in the folder that Iris reads as well, with everything that the player has
 * set in them, and the pictures of the page. WorldShader runs them. All methods without another note belong to the render thread.
 */
final class ShaderLab {
    static final int LOOKS=3;
    private static final int MOST=60;

    /** A pack with everything that the player has set. */
    static final class Entry {
        final String id;
        private final Path file;
        /** Whether the file has come through this page. Only such a one may be thrown away here. */
        boolean mine;
        /** Settings that wait for a new start of the pack. */
        boolean[] waits;
        WorldShader.Cover cover;
        ShaderPack pack;
        Refusal refusal;
        private CompletableFuture<ShaderPack> reading;
        /** The three looks, and which of them is on. */
        final double[][][] looks=new double[LOOKS][][];
        int look;
        /** What the game has got of them, while the pack is on in it. The page can already be further. */
        double[][] inGame;
        private boolean ahead;
        /** The programs could not be made with the last values. The ones before go on. */
        Refusal trouble;
        private String saved;
        /** What stands in the file beside the pack, where Iris looks for the values. */
        java.util.Map<String,String> noted;

        Entry(Path file) {
            this.file=file;
            id="world:"+file.getFileName();
        }
        String title() { return pack!=null?pack.name:file.getFileName().toString().replaceFirst("(?i)\\.zip$","").replace('_',' '); }
        double[][] values() { return looks[look]; }
        Path file() { return file; }

        private void take(ShaderPack read) {
            pack=read;
            refusal=null;
            for (int i=0;i<LOOKS;i++) looks[i]=read.start();
            if (saved!=null) restore(saved);
            inGame=null;
            if (ahead && read.world.kept!=null) read.world.take(inGame=read.start());
            // The menu of Iris may have changed them since.
            else if (read.world.kept!=null) read.world.take(looks[look]=read.start());
            ahead=false;
            noted=read.world.kept==null?java.util.Map.of():told(this);
        }
        /** Name=value;name=value for each look, with | between them. An option that is no longer there is left out. */
        private String text() {
            var out=new StringBuilder();
            for (int look=0;look<LOOKS;look++) {
                if (look>0) out.append('|');
                for (int i=0;i<pack.options.size();i++) {
                    var o=pack.options.get(i);
                    if (looks[look][i][0]!=o.start[0]) out.append(o.name).append('=').append(WorldPack.say(o,looks[look][i][0])).append(';');
                }
            }
            return out.toString();
        }
        private void restore(String text) {
            String[] parts=text.split("\\|",-1);
            for (int look=0;look<Math.min(LOOKS,parts.length);look++) for (String each:parts[look].split(";")) {
                int at=each.lastIndexOf('=');
                var o=at<0?null:pack.option(each.substring(0,at));
                if (o==null) continue;
                double v=WorldPack.hear(o,each.substring(at+1));
                if (v>=0) looks[look][pack.options.indexOf(o)][0]=v;
            }
        }
        boolean changedFromFile() {
            for (int i=0;i<pack.options.size();i++) if (values()[i][0]!=pack.options.get(i).start[0]) return true;
            return false;
        }
        private void rest() {
            if (cover!=null) cover.close();
            cover=null;
        }
    }
    static double[][] copy(double[][] v) {
        var all=new double[v.length][];
        for (int i=0;i<all.length;i++) all[i]=v[i].clone();
        return all;
    }

    // ---- What there is ----
    /** The newest file is the last one. */
    static final ArrayList<Entry> entries=new ArrayList<>();
    /** Changes with everything that a page says about the packs. */
    static int revision;
    private static boolean loaded;

    /** The pictures of the packs, as they looked the last time. */
    static Path folder() { return HudSettings.CONFIG.resolve("nova-visuals-shaders"); }
    private static Path settings() { return HudSettings.CONFIG.resolve("nova-visuals-shaders.properties"); }

    private record Found(Properties values,List<Path> packs) {}
    private static CompletableFuture<Found> finding;
    /** Reads the list in the background. */
    private static void load() {
        var settings=settings();
        var packs=WorldShader.folder();
        finding=CompletableFuture.supplyAsync(()->{
            var values=new Properties();
            if (Files.isRegularFile(settings)) try (var in=Files.newInputStream(settings)) { values.load(in); }
            catch (IOException | IllegalArgumentException e) { System.err.println("Nova Visuals could not read the shaders: "+e); }
            var all=new ArrayList<Path>();
            if (Files.isDirectory(packs)) try (var files=Files.list(packs)) { files.filter(f->Files.isRegularFile(f)?f.toString().toLowerCase(Locale.ROOT).endsWith(".zip"):Files.isDirectory(f.resolve("shaders"))).forEach(all::add); }
            catch (IOException e) { System.err.println("Nova Visuals could not read the shaders: "+e); }
            var times=new java.util.HashMap<Path,Long>();
            for (var f:all) times.put(f,f.toFile().lastModified());
            all.sort(java.util.Comparator.<Path>comparingLong(times::get).thenComparing(java.util.Comparator.naturalOrder()));
            return new Found(values,List.copyOf(all.subList(Math.max(0,all.size()-MOST),all.size())));
        },Workers.POOL);
    }
    private static void found() {
        if (loaded) return;
        if (finding==null) load();
        if (!finding.isDone()) return;
        var found=finding.join();
        finding=null;
        loaded=true;
        var p=found.values;
        auto=!"false".equals(p.getProperty("auto"));
        for (var file:found.packs) {
            var e=new Entry(file);
            e.saved=p.getProperty(e.id+".values");
            e.mine=Boolean.parseBoolean(p.getProperty(e.id+".mine"));
            e.ahead=Boolean.parseBoolean(p.getProperty(e.id+".ahead"));
            try { e.look=Math.clamp(Integer.parseInt(p.getProperty(e.id+".look","0")),0,LOOKS-1); }
            catch (NumberFormatException x) { /* The first one. */ }
            entries.add(e);
        }
        WorldShader.sync();
        revision++;
    }
    static boolean loaded() { return loaded; }
    /** The values that are not the ones of the pack itself, in the words of its source. */
    static java.util.Map<String,String> told(Entry e) { return told(e,used(e) && e.inGame!=null?e.inGame:e.values()); }
    static java.util.Map<String,String> told(Entry e,double[][] values) {
        var all=new java.util.HashMap<String,String>();
        for (int i=0;i<e.pack.options.size();i++) {
            var o=e.pack.options.get(i);
            double v=values[i][0];
            if (v!=o.start[0]) all.put(o.name,WorldPack.say(o,v));
        }
        return all;
    }
    static void save() {
        if (!loaded) return;
        edited=System.nanoTime();
        write();
    }
    private static void write() {
        for (var e:entries) if (e.pack!=null) {
            var now=told(e);
            if (now.equals(e.noted)) continue;
            e.noted=now;
            Workers.FILES.execute(()->WorldShader.write(e.file,now));
        }
        var p=new Properties();
        if (!auto) p.setProperty("auto","false");
        for (var e:entries) {
            String values=e.pack!=null?e.text():e.saved;
            if (values!=null && values.length()>LOOKS-1) p.setProperty(e.id+".values",values);
            if (e.mine) p.setProperty(e.id+".mine","true");
            if (e.pack==null?e.ahead:unapplied(e)) p.setProperty(e.id+".ahead","true");
            if (e.look!=0) p.setProperty(e.id+".look",Integer.toString(e.look));
        }
        SettingsFile.save(settings(),p,"Nova Visuals shaders","Nova Visuals could not save the shaders: ");
    }

    // ---- From the page into the game ----
    /** Whether the game gets every change by itself, and how long it waits for the next one. */
    static boolean auto=true;
    private static final long LATER=7_000_000_000L;
    private static long edited;
    /** The page shows a change that the game does not have yet. */
    static boolean unapplied(Entry e) {
        if (e.inGame==null || !used(e)) return false;
        var v=e.values();
        for (int i=0;i<v.length;i++) if (v[i][0]!=e.inGame[i][0]) return true;
        return false;
    }
    static void commit(Entry e) {
        e.inGame=copy(e.values());
        revision++;
        if (loaded) write();
    }
    /** The graphics card did not take them. The game stays with what it had. */
    static void undo(Entry e,double[][] values) {
        e.inGame=copy(values);
        if (loaded) write();
    }
    /** Seconds until the game gets it. */
    static double left() { return Math.max(0,(LATER-(System.nanoTime()-edited))*1e-9); }
    static double part() { return Math.clamp((System.nanoTime()-edited)/(double)LATER,0.,1.); }
    static void auto(boolean on) {
        auto=on;
        edited=System.nanoTime();
        write();
    }
    private static void apply(long now) {
        var e=WorldShader.game;
        if (e==null || e.pack==null) return;
        if (e.inGame==null) e.inGame=copy(e.values());
        if (WorldShader.held) edited=now;
        if (!auto || !unapplied(e)) return;
        // Whoever closes the page does not have to wait.
        if ((page!=e || now-edited>LATER && WorldShader.follows(e)) && !WorldShader.wrong(e)) commit(e);
    }

    /** Reads the file of a pack when somebody wants to see or use it. */
    static boolean open(Entry e) {
        if (e.pack!=null) return true;
        if (e.refusal!=null) return false;
        if (e.reading==null) {
            var file=e.file;
            e.reading=CompletableFuture.supplyAsync(()->{
                try {
                    var pack=ShaderReader.read(file.getFileName().toString(),Files.isDirectory(file)?pack(List.of(file)):Files.readAllBytes(file));
                    pack.world.kept=kept(WorldShader.notes(file));
                    return pack;
                } catch (IOException x) { throw new CompletionException(x); }
            },Workers.POOL);
        }
        if (!e.reading.isDone()) return false;
        try { e.take(e.reading.join()); }
        catch (CompletionException x) { e.refusal=refusal(x); }
        e.reading=null;
        revision++;
        return e.pack!=null;
    }
    private static java.util.Map<String,String> kept(Path notes) throws IOException {
        if (!Files.isRegularFile(notes)) return null;
        var p=new Properties();
        try (var in=Files.newInputStream(notes)) { p.load(in); }
        catch (IllegalArgumentException e) { return null; }
        var all=new java.util.HashMap<String,String>();
        for (String s:p.stringPropertyNames()) all.put(s,p.getProperty(s));
        return all;
    }
    /** Whether the game shows it when the menu is closed. */
    static boolean used(Entry e) { return WorldShader.game==e; }
    static void use(Entry e,boolean on) {
        e.inGame=on && e.pack!=null?copy(e.values()):null;
        WorldShader.use(e,on);
        if (loaded) write();
        revision++;
    }
    static void remove(Entry e) {
        if (!e.mine) return;
        if (opened==e) opened=null;
        e.rest();
        entries.remove(e);
        WorldShader.remove(e,e.file);
        revision++;
        save();
    }

    // ---- A new one ----
    enum Stage { NONE,READ,CHECK,DONE,FAILED }
    private record Arrived(String name,byte[] bytes,ShaderPack pack) {}
    private static CompletableFuture<Arrived> arriving;
    private static Arrived arrived;
    static Stage stage=Stage.NONE;
    static Refusal refused;
    /** The name of the file on its way, and the entry that it has become. */
    static String coming="";
    static Entry newest;
    static long staged;
    private static void stage(Stage to) {
        stage=to;
        staged=System.nanoTime();
        revision++;
    }

    // The file window of the system. What it needs must stay until it has answered.
    private static volatile List<Path> chosen;
    private static volatile boolean asking;
    private static org.lwjgl.sdl.SDL_DialogFileCallback answer;
    private static org.lwjgl.sdl.SDL_DialogFileFilter.Buffer filters;
    private static ByteBuffer words,endings;
    static void ask() {
        if (asking) return;
        if (answer!=null) free();
        asking=true;
        words=org.lwjgl.system.MemoryUtil.memUTF8("Shader packs");
        endings=org.lwjgl.system.MemoryUtil.memUTF8("zip");
        filters=org.lwjgl.sdl.SDL_DialogFileFilter.malloc(1);
        filters.get(0).name(words).pattern(endings);
        answer=org.lwjgl.sdl.SDL_DialogFileCallback.create((user,list,filter)->{
            try {
                var files=new ArrayList<Path>();
                for (long at=list;at!=0;at+=Long.BYTES) {
                    long name=org.lwjgl.system.MemoryUtil.memGetAddress(at);
                    if (name==0) break;
                    files.add(Path.of(org.lwjgl.system.MemoryUtil.memUTF8(name)));
                }
                if (!files.isEmpty()) chosen=files;
            } catch (RuntimeException ignored) { /* A name that Java cannot open. */
            } finally { asking=false; }
        });
        org.lwjgl.sdl.SDLDialog.SDL_ShowOpenFileDialog(answer,0,Minecraft.getInstance().getWindow().handle(),filters,(CharSequence)null,false);
    }
    private static void free() {
        answer.free();
        filters.free();
        org.lwjgl.system.MemoryUtil.memFree(words);
        org.lwjgl.system.MemoryUtil.memFree(endings);
        answer=null;
    }

    /** Somebody has let a pack fall into the window: an archive, or its folder. */
    static void drop(List<Path> files) {
        if (files.isEmpty() || stage==Stage.READ || stage==Stage.CHECK) return;
        var first=files.getFirst();
        coming=first.getFileName().toString();
        refused=null;
        newest=null;
        stage(Stage.READ);
        arriving=CompletableFuture.supplyAsync(()->{
            try {
                String name=first.getFileName().toString();
                byte[] bytes;
                if (Files.isDirectory(first)) {
                    // The folder of a pack, or the one with its programs.
                    bytes=pack(List.of(first));
                    if (name.equals("shaders") && first.getParent()!=null && first.getParent().getFileName()!=null) name=first.getParent().getFileName().toString();
                    name+=".zip";
                } else {
                    if (Files.size(first)>ShaderReader.BIGGEST) throw new Refusal("This file is too large.");
                    bytes=Files.readAllBytes(first);
                }
                return new Arrived(name,bytes,ShaderReader.read(name,bytes));
            } catch (IOException e) { throw new CompletionException(e); }
        },Workers.POOL);
    }
    /** A folder becomes an archive. */
    private static byte[] pack(List<Path> files) throws IOException {
        var root=files.getFirst();
        String before=root.getFileName().toString().equals("shaders")?"shaders/":"";
        var bytes=new ByteArrayOutputStream();
        long size=0;
        var inside=new ArrayList<Path>();
        try (var all=Files.walk(root,12)) { all.filter(Files::isRegularFile).limit(20000).forEach(inside::add); }
        try (var out=new ZipOutputStream(bytes)) {
            for (var file:inside) {
                String name=before+root.relativize(file).toString().replace('\\','/');
                if (!name.startsWith("shaders/") && !name.contains("/shaders/")) continue;
                if ((size+=Files.size(file))>ShaderReader.BIGGEST) throw new Refusal("This file is too large.");
                out.putNextEntry(new ZipEntry(name));
                Files.copy(file,out);
                out.closeEntry();
            }
        }
        if (size==0) throw new Refusal("There is no shader pack in this file.");
        return bytes.toByteArray();
    }
    /** Every step is seen for a moment, even when it is done at once. */
    private static final long LOOK=420_000_000L;
    private static void arrive(long now) {
        if (now-staged<LOOK) return;
        if (stage==Stage.READ && arriving!=null && arriving.isDone()) {
            try {
                arrived=arriving.join();
                stage(Stage.CHECK);
            } catch (CompletionException e) {
                refused=refusal(e);
                stage(Stage.FAILED);
            }
            arriving=null;
        } else if (stage==Stage.CHECK && arrived!=null && WorldShader.free(WorldShader.folder().resolve(tidy(arrived.name)))) keep();
    }
    static float progress() {
        double t=Math.min(1,(System.nanoTime()-staged)/(double)LOOK);
        return (float)switch(stage) {
            case NONE,FAILED -> 0;
            case READ -> .5*t;
            case CHECK -> .5+.5*t;
            case DONE -> 1;
        };
    }
    private static String tidy(String name) {
        name=name.replaceAll("[^\\p{L}\\p{N} ._()+-]","_");
        return name.length()>80?name.substring(0,70)+name.substring(Math.max(70,name.lastIndexOf('.'))):name;
    }
    private static void keep() {
        var file=WorldShader.folder().resolve(tidy(arrived.name));
        var bytes=arrived.bytes;
        Workers.FILES.execute(()->{
            try {
                Files.createDirectories(file.getParent());
                var part=file.resolveSibling(file.getFileName()+".part");
                Files.write(part,bytes);
                Files.move(part,file,StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) { System.err.println("Nova Visuals could not keep a shader: "+e); }
        });
        Entry entry=null;
        for (var e:entries) if (e.file.getFileName().equals(file.getFileName())) entry=e;
        if (entry==null) {
            entry=new Entry(file);
            entry.mine=true;
        } else {
            // A newer file with the same name keeps the settings.
            entries.remove(entry);
            if (entry.pack!=null) entry.saved=entry.text();
            entry.trouble=null;
        }
        entries.add(entry);
        entry.take(arrived.pack);
        arrived=null;
        newest=entry;
        stage(Stage.DONE);
        save();
    }
    static void calm() {
        if (stage==Stage.FAILED || stage==Stage.DONE) stage(Stage.NONE);
    }
    static Refusal refusal(Throwable x) {
        while (x instanceof CompletionException && x.getCause()!=null) x=x.getCause();
        if (x instanceof Refusal r) return r;
        if (!(x instanceof IOException)) x.printStackTrace();
        return new Refusal("This file cannot be opened.");
    }

    // ---- The page ----
    enum View { WORLD,DAY,EVENING,NIGHT,RAIN }
    /** What stands on the stage. */
    static Entry opened;
    static View view=View.WORLD;
    private static boolean watched;
    private static long asked;
    /** The small pictures of the library that are on the screen. Null in the studio. */
    static List<Entry> library;
    private static int tileW,tileH,screenW,screenH;
    // The wide picture has two places. While a new one comes into the one, the other keeps the last, and the page lets a light run from
    // the last one to the new one. So nothing jumps, and there are never two pictures through one another.
    /** What a picture shows besides its views: a pack that runs, its picture from the last time, the world without it, or nothing. */
    private static final int RUNS=10,COVER=11,PLAIN=12,NOTHING=13;
    /** The place with the newest picture, how many there have been, and which places are empty. */
    static int place,pictures;
    static final boolean[] blank={true,true};
    /** The last one was only made again in another size, so it does not have to come slowly. */
    static boolean sudden;
    /** The page has finished the way to the last picture, and whether the next one waits for that. */
    static boolean rests=true,waits;
    private static Entry seen;
    private static int kind=-1;
    private static long since;
    /** Turns to the other place when something else is going to be shown. False as long as the page is not ready for it. */
    private static boolean turn(Entry e,int what) {
        if (seen==e && kind==what) return true;
        if (!sudden && !rests) {
            waits=true;
            return false;
        }
        seen=e;
        kind=what;
        // In another size there is nothing old to keep.
        if (!sudden) place=1-place;
        blank[place]=what==NOTHING;
        pictures++;
        return true;
    }
    static boolean inWorld() { return Minecraft.getInstance().level!=null; }
    static View view() { return inWorld()?view:View.WORLD; }

    /** Every frame of the open page, before anything is drawn. */
    static void show(Entry entry,List<Entry> tiles,double unit,double aspect) {
        watched=true;
        asked=System.nanoTime();
        if (opened!=entry) since=asked;
        opened=entry;
        library=tiles;
        screenW=(int)Math.round(ShaderPage.STAGE_W*unit);
        screenH=(int)Math.round(ShaderPage.STAGE_W/aspect*unit);
        tileW=(int)Math.round(ShaderPage.TILE_W*unit);
        tileH=(int)Math.round(ShaderPage.TILE_H*unit);
    }

    // ---- The game ----
    /** Files that are held over the window, and where, in its own units. Null when there are none. */
    static double[] hovering;
    static void falling(org.lwjgl.sdl.SDL_Event event) {
        int type=event.type();
        if (type==org.lwjgl.sdl.SDLEvents.SDL_EVENT_DROP_POSITION) hovering=new double[]{event.drop().x(),event.drop().y()};
        else if (type==org.lwjgl.sdl.SDLEvents.SDL_EVENT_DROP_COMPLETE) hovering=null;
    }
    private static Object level;
    /** The one that runs for the page. In the library that is the chosen one, as soon as nobody goes on to the next. */
    private static Entry page;
    private static final long CHOSEN=550_000_000L;
    private static boolean lives() { return watched && page!=null && page==opened && inWorld(); }
    /** After the world, the hands and the effects of the game, and before everything flat. */
    static void world(GameRenderer renderer) {
        if (!watched && !WorldShader.covers()) return;
        var target=renderer.mainRenderTarget();
        var color=target.getColorTextureView();
        if (color==null) return;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        if (WorldShader.shoots()) WorldShader.cover(encoder,color);
        boolean lives=lives() && loaded;
        if (lives) {
            var now=Minecraft.getInstance().level;
            if (level!=now) {
                level=now;
                WorldShader.forget();
            }
            WorldShader.picture(encoder,color,view,screenW,screenH);
        }
        if (lives || WorldShader.covers()) WorldShader.behind(encoder,target.getColorTexture(),color,lives);
    }

    // ---- The pictures of the page ----
    private static RenderPipeline copy(String name,Optional<BlendFunction> blend,int mask) {
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/motion_blur")).withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/lab_shrink"))
                .withBindGroupLayout(BindGroupLayout.builder().withUniform("InSampler",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Numbers",UniformType.UNIFORM_BUFFER).build())
                .withColorTargetState(new ColorTargetState(blend,GpuFormat.RGBA8_UNORM,mask)).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false).build();
    }
    /** A small copy for the page, and the same over what is already there. */
    static final RenderPipeline SHRINK=copy("lab_shrink",Optional.empty(),ColorTargetState.WRITE_ALL),LAY=copy("lab_lay",Optional.of(BlendFunction.TRANSLUCENT),ColorTargetState.WRITE_COLOR);

    static GpuTexture texture(String label,GpuFormat format,int w,int h) {
        return RenderSystem.getDevice().createTexture(label,GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_COPY_SRC,format,w,h,1,1);
    }
    private static GpuBuffer numbers;
    private static ByteBuffer bytes;
    private static final int SLOT=256,SLOTS=32;
    private static int slot;
    private static com.mojang.renderpearl.api.buffers.GpuBufferSlice numbers(CommandEncoder encoder,float... v) {
        if (numbers==null) {
            numbers=RenderSystem.getDevice().createBuffer(()->"Nova shader finish",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,SLOT*SLOTS);
            bytes=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
        }
        bytes.clear();
        for (float x:v) bytes.putFloat(x);
        bytes.flip();
        var at=numbers.slice(SLOT*(slot++%SLOTS),4*v.length);
        encoder.writeToBuffer(at,bytes);
        return at;
    }

    /** Twice two wide places, before and after, then two rows of small ones. lab.fsh knows all sizes. */
    static final int ACROSS=7,ROWS=2;
    private static GpuTexture board,empty;
    private static GpuTextureView boardView,emptyView;
    private static int boardW,boardH;
    /** Before the first picture there is a single black point. */
    static GpuTextureView pictures() {
        if (boardView!=null) return boardView;
        if (emptyView==null) {
            empty=texture("Nova shader nothing",GpuFormat.RGBA8_UNORM,1,1);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(empty,new Vector4f(0,0,0,1));
            emptyView=RenderSystem.getDevice().createTextureView(empty);
        }
        return emptyView;
    }

    private static boolean board() {
        int w=2*screenW,h=2*screenH+ROWS*tileH;
        if (w<4 || h<4) return false;
        if (board!=null && boardW==w && boardH==h) return true;
        boolean again=board!=null;
        closeBoard();
        sudden=again;
        board=texture("Nova shader board",GpuFormat.RGBA8_UNORM,boardW=w,boardH=h);
        boardView=RenderSystem.getDevice().createTextureView(board);
        return true;
    }
    private static void closeBoard() {
        if (board!=null) {
            boardView.close();
            board.close();
            board=null;
            boardView=null;
            seen=null;
            blank[0]=blank[1]=true;
        }
        if (empty!=null) {
            emptyView.close();
            empty.close();
            empty=null;
            emptyView=null;
        }
    }
    /** The place counts from the upper left corner. */
    private static void shrink(CommandEncoder encoder,GpuTextureView from,int x,int y,int w,int h) { shrink(encoder,from,boardView,boardW,boardH,x,y,w,h); }
    static void shrink(CommandEncoder encoder,GpuTextureView from,GpuTextureView to,int toW,int toH,int x,int y,int w,int h) {
        var pipeline=RenderSystem.getCompiledPipelineNullable(SHRINK);
        if (pipeline==null) return;
        int samples=Math.clamp((int)Math.ceil(from.texture().getWidth(0)/(double)w-.05),1,4),below=toH-y-h;
        var n=numbers(encoder,x,below,w,h,toW,toH,samples,0);
        try (var pass=encoder.createRenderPass(()->"Nova shader board",to,Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.enableScissor(x,below,w,h);
            pass.setUniform("InSampler",from,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("Numbers",n);
            pass.draw(3,1,0,0);
        }
    }
    /** A picture over another one of the same size. */
    static void lay(CommandEncoder encoder,GpuTextureView from,GpuTextureView to,int w,int h,float alpha) {
        var pipeline=RenderSystem.getCompiledPipelineNullable(LAY);
        if (pipeline==null) return;
        var n=numbers(encoder,0,0,w,h,w,h,1,1-alpha);
        try (var pass=encoder.createRenderPass(()->"Nova game behind the menu",to,Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("InSampler",from,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("Numbers",n);
            pass.draw(3,1,0,0);
        }
    }
    /** Before and after of the pack in the studio. While it starts, the picture from the last time stays. */
    static void sides(CommandEncoder encoder,GpuTextureView before,GpuTextureView after,boolean runs) {
        if (!board() || !runs && (seen==opened && (kind==RUNS || kind==COVER) || opened.cover==null || opened.cover.reads() || opened.cover.ready)) return;
        if (turn(opened,runs?RUNS:PLAIN)) wide(encoder,before,after);
    }
    private static void wide(CommandEncoder encoder,GpuTextureView before,GpuTextureView after) {
        shrink(encoder,before,0,place*screenH,screenW,screenH);
        shrink(encoder,after,screenW,place*screenH,screenW,screenH);
        // From another place the two do not belong together, so the line goes until there is a new picture.
        paired=before!=after && !WorldShader.moved();
    }
    private static boolean paired;
    /** Its picture has the world without it on the other side. */
    static boolean paired(Entry e) { return paired && seen==e && kind==RUNS; }

    /** Once per frame, before the page is drawn. */
    static void frame() {
        found();
        page=watched && opened!=null && (library==null || System.nanoTime()-since>CHOSEN)?opened:null;
        if (!watched) WorldShader.held=false;
        else if (page==null && opened!=null) WorldShader.lingers();
        apply(System.nanoTime());
        WorldShader.frame(page,library==null);
        if (!watched) {
            if (asked!=0 && System.nanoTime()-asked>8_000_000_000L) rest();
            return;
        }
        watched=false;
        long now=System.nanoTime();
        var files=chosen;
        if (files!=null) {
            chosen=null;
            calm();
            drop(files);
        }
        arrive(now);
        if (!board()) return;
        if (library!=null) for (int i=0;i<Math.min(ACROSS*ROWS,library.size());i++) {
            var e=library.get(i);
            if (covered(e)) shrink(RenderSystem.getDevice().createCommandEncoder(),e.cover.view,i%ACROSS*tileW,2*screenH+i/ACROSS*tileH,tileW,tileH);
        }
        if (rests) waits=false;
        if (opened==null) return;
        open(opened);
        boolean covered=covered(opened);
        // It takes a moment, and then an empty picture is better than the one of another pack.
        if (seen!=opened && !covered && !opened.cover.reads() && (library!=null || now-since>450_000_000L)) turn(opened,NOTHING);
        // The picture from the last time, until the pack runs.
        else if (covered && !(seen==opened && (kind==RUNS || kind==COVER)) && turn(opened,COVER)) wide(RenderSystem.getDevice().createCommandEncoder(),opened.cover.view,opened.cover.view);
    }
    private static boolean covered(Entry e) {
        if (e.cover==null) e.cover=new WorldShader.Cover();
        return e.cover.need(e.file);
    }

    // ---- The end ----
    /** What only the page needs. */
    static void rest() {
        page=null;
        asked=0;
        opened=null;
        library=null;
        hovering=null;
        WorldShader.forget();
        for (var e:entries) e.rest();
        closeBoard();
        if (numbers!=null) numbers.close();
        numbers=null;
    }
    static void worldClosed() {
        level=null;
        WorldShader.worldClosed();
    }
    static void close() {
        var e=WorldShader.game;
        if (auto && e!=null && e.pack!=null && unapplied(e) && !WorldShader.wrong(e)) commit(e);
        WorldShader.close();
        rest();
        if (answer!=null && !asking) free();
    }
}
