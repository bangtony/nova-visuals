package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.Minecraft;
import nova.visuals.ShaderLab.Entry;
import nova.visuals.ShaderLab.View;
import nova.visuals.ShaderPack.Refusal;

/**
 * Packs that draw the whole world run in Iris, which lies inside this mod. This switches them, hands over their values and takes the
 * pictures of the world for the Shader Editor. The game behind the menu keeps its own look while a pack is only looked at.
 * A game that has got this version without a restart has no Iris yet. Render thread only.
 */
final class WorldShader {
    static boolean present() { return Guests.iris(); }
    /** A finished pack beside Iris, and one in the making. Only IrisBridge knows what is in them. */
    interface Kept { Boolean edges(Object asked); }
    interface Start {
        void read() throws Exception;
        float progress();
        boolean build(long nanos) throws Exception;
        boolean ready(long nanos);
        Kept finished();
        void stop();
        void close();
    }
    /** Whether a pack draws the world right now. */
    static boolean paints() { return present() && IrisBridge.paints(); }
    static boolean shadows() { return present() && IrisBridge.shadows(); }
    static Path folder() { return Minecraft.getInstance().gameDirectory.toPath().resolve("shaderpacks"); }

    // ---- Which pack runs ----
    enum Step { CALM,PICTURES,WAIT,LOAD }
    static Step step=Step.CALM;
    /** The pack that stays on in the game, and the one that runs now. */
    static Entry game;
    static Entry loaded;
    /** The one that is seen on the page right now. */
    private static Entry page;
    /** Why the last one did not start. */
    static Entry failed;
    private static Entry coming;
    private static long since,quiet,opening;
    private static int frames;
    /** How long the last start took. */
    static long lasted=-1;
    /** What is built into the programs that run. */
    private static double[][] applied;
    /** A pack in the making. The game goes on with what it had. */
    private static Start start;
    private static CompletableFuture<Void> reading;
    private static double[][] planned;
    private static long begun;
    /** The one that has run last. It waits beside Iris, so that it is back at once. */
    private record Beside(Entry entry,Kept kept,double[][] applied,long since) {}
    private static Beside beside;
    /** How far the start is, up to one. */
    static float progress() { return step!=Step.LOAD || start==null?0:start.progress(); }
    /** How much of the one that runs is there. It starts with what every picture needs. */
    static float complete() { return clears?IrisBridge.whole():1; }
    private static double[] sent;
    /** So many changes wait for a new start. */
    static int pending;
    private static int seenPending;
    private static long pendingSince;
    /** The mouse still holds a slider. */
    static boolean held;
    private static Path bin;

    /** Somebody can also have chosen a pack in the menu of Iris. */
    static void sync() {
        if (!present() || step!=Step.CALM || loaded!=game) return;
        String name=IrisBridge.on()?IrisBridge.name():null;
        if (name==null?game==null:game!=null && game.file().getFileName().toString().equals(name)) return;
        game=null;
        if (name!=null) for (var e:ShaderLab.entries) if (e.file().getFileName().toString().equals(name)) game=e;
        if (game!=null && game.pack!=null) game.inGame=null;
        loaded=game!=null && IrisBridge.runs()?game:null;
        applied=null;
        ShaderLab.revision++;
    }
    static void use(Entry e,boolean on) {
        game=on?e:null;
        failed=null;
        if (present()) try { tellFile(); }
        catch (IOException x) { System.err.println("Nova Visuals could not switch the shader: "+x); }
    }
    static void remove(Entry e,Path file) {
        if (game==e) use(e,false);
        if (coming==e) {
            stop();
            to(Step.CALM,System.nanoTime());
        }
        if (beside!=null && beside.entry==e) clear();
        if (loaded==e) bin=file;
        else delete(file);
    }
    private static void delete(Path file) {
        Workers.FILES.execute(()->{
            try {
                Files.deleteIfExists(file);
                Files.deleteIfExists(cover(file));
            } catch (IOException x) { System.err.println("Nova Visuals could not remove a shader: "+x); }
        });
    }
    private static String name(Entry e) { return e.file().getFileName().toString(); }
    /** The file is written anew, so nobody may hold it. */
    static boolean free(Path file) {
        if (beside!=null && beside.entry.file().equals(file)) clear();
        if (coming!=null && coming.file().equals(file) && step==Step.LOAD) {
            stop();
            to(Step.CALM,System.nanoTime());
        }
        if (loaded==null || !loaded.file().equals(file)) return true;
        if (step==Step.CALM) switchTo(null,System.nanoTime());
        clear();
        return false;
    }

    /** Every frame. The opened one runs as long as the studio is open, then the one of the game comes back. */
    static void frame(Entry opened,boolean studio) {
        boolean menu=Minecraft.getInstance().gui.screen()!=null;
        page=opened;
        if (!menu) {
            // Whoever comes back later stands somewhere else.
            if (over==0) Arrays.fill(kept,false);
            Arrays.fill(have,false);
        }
        long now=System.nanoTime();
        if (beside!=null && !(menu && beside.entry==WorldShader.game) && now-beside.since>(menu?240_000_000_000L:90_000_000_000L)) clear();
        if (clears) clears=IrisBridge.frame();
        if (!land) look(now);
        if (opened==null && step==Step.CALM && loaded==game && opening==0) return;
        time(opened,now);
        if (!present()) return;
        var game=Minecraft.getInstance();
        if (opened!=null) {
            opening=now;
            if (opened.pack==null && opened.refusal==null) return;
        } else if (menu && now-opening<900_000_000L) return; // The way back to the library stays smooth.
        else if (loaded==WorldShader.game && step==Step.CALM && (loaded==null || !strays(loaded))) {
            opening=0;
            pending=seenPending=0;
            ShaderCode.rest();
            return;
        }
        var want=opened!=null && opened.refusal==null?opened:WorldShader.game;
        // Nobody may have looked at the one of the game yet.
        if (want!=null && want!=loaded && !back(want) && !ShaderLab.open(want)) {
            if (want.refusal!=null) use(want,false);
            return;
        }
        // Without a world there is nothing to see, and nobody knows which one comes.
        if (game.level==null && want!=loaded && !back(want)) {
            stop();
            if (step!=Step.CALM) to(Step.CALM,now);
            return;
        }
        boolean looks=opened!=null && want==opened && game.level!=null;
        switch(step) {
            case CALM -> {
                if (want!=loaded) {
                    if (want!=null && want==failed) return;
                    // First the world without any pack, for the comparison. The one of the game waits beside it and is back at once.
                    if (looks && loaded!=null && (!have[0] || !IrisBridge.smooth())) {
                        leave(now);
                        return;
                    }
                    coming=want;
                    if (!back(want)) ahead(want);
                    to(looks && loaded==null && (!have[0] || moved())?Step.PICTURES:Step.WAIT,now);
                } else if (loaded!=null) {
                    if (looks && studio && !held && IrisBridge.smooth() && (!have[0] && (land || loaded!=WorldShader.game) || strayed(now))) leave(now);
                    else values(now);
                }
            }
            case PICTURES -> {
                if (want!=coming) stop();
                if (want!=coming || game.level==null) to(want==loaded?Step.CALM:Step.WAIT,now);
                // The first picture also measures the frames, so nothing else is done in them.
                else if ((shot>0 || !land) && start!=null && reading.isDone() && !reading.isCompletedExceptionally()) try { start.build(slice()*3/4); }
                catch (Exception | LinkageError x) { /* It comes up again as soon as the pictures are there. */ }
            }
            // The page says what happens before anything does.
            case WAIT -> {
                if (want!=coming) stop();
                coming=want;
                if (want==loaded && pending==0) to(Step.CALM,now);
                else if (back(want) || !menu && loaded!=null) switchTo(back(want)?want:null,now);
                else if (++frames>3 && now-since>240_000_000L) start(want);
            }
            case LOAD -> {
                if (want!=coming || start!=null && want==loaded && !built(want,applied,goal(want))) {
                    stop();
                    to(Step.CALM,now);
                } else if (old(now)) {
                    // Another value has come since. The background begins again with that one.
                    stop();
                    coming=want;
                    ahead(want);
                    since=now;
                } else load(now);
            }
        }
    }
    private static void to(Step next,long now) {
        step=next;
        since=now;
        frames=0;
        shot=0;
        settled=0;
        ShaderLab.revision++;
    }

    /** The game behind the menu has to be kept before its pack goes. */
    private static void leave(long now) {
        if (moved()) Arrays.fill(have,false);
        if (loaded==game && !seen()) {
            if (asks==0) asks=now;
            if (now-asks<3_000_000_000L) return;
        }
        asks=0;
        switchTo(null,now);
    }

    // ---- What has already run comes and goes at once ----
    private static boolean back(Entry e) { return e==null || beside!=null && beside.entry==e && !built(e,beside.applied,goal(e)); }
    /** Null is the game without a pack. What ran until now is kept for a while. */
    private static void switchTo(Entry e,long now) {
        long from=System.nanoTime();
        try {
            if (!IrisBridge.smooth()) {
                if (e!=null) return;
                IrisBridge.run(null);
                empties(now);
                loaded=null;
                applied=null;
            } else {
                var next=e==null?null:beside;
                var out=loaded==null?null:new Beside(loaded,IrisBridge.take(),applied,now);
                if (e==null) IrisBridge.run(null);
                else {
                    IrisBridge.write(name(e));
                    if (IrisBridge.put(next.kept,loaded==e)) empties(now);
                }
                if (e==null && loaded!=null) empties(now);
                if (next==null) clear();
                beside=out==null || out.kept==null?null:out;
                loaded=e;
                applied=e==null?null:next.applied;
            }
            tellFile();
        } catch (Exception x) {
            System.err.println("Nova Visuals could not switch the shader: "+x);
            loaded=null;
            beside=null;
        }
        sent=null;
        pending=0;
        quiet=System.nanoTime();
        lasted=quiet-from;
        coming=null;
        to(Step.CALM,quiet);
        if (loaded==null) empty();
    }
    /** A game that ends now must not start with a pack that was only looked at. */
    private static void tellFile() throws IOException {
        IrisBridge.write(game==null?null:name(game));
        if (loaded!=null) IrisBridge.say(name(loaded));
    }
    private static void clear() {
        if (beside!=null && beside.kept!=null) IrisBridge.drop(beside.kept);
        beside=null;
    }
    private static void empty() {
        if (bin==null) return;
        clear();
        delete(bin);
        bin=null;
    }

    // ---- A new start ----
    private static void start(Entry e) {
        if (e==null) {
            switchTo(null,System.nanoTime());
            return;
        }
        to(Step.LOAD,System.nanoTime());
        ahead(e);
    }
    /** The background begins while the pictures of the world are still being taken. */
    private static void ahead(Entry e) {
        if (reading!=null) return;
        coming=e;
        begun=System.nanoTime();
        planned=ShaderLab.copy(goal(e));
        // Three of them at the same time would be too much for a small graphics card.
        if (loaded!=null) clear();
        var values=ShaderLab.told(e,planned);
        if (!IrisBridge.smooth()) ShaderLab.commit(e);
        var notes=ShaderLab.told(e);
        e.noted=notes;
        var file=e.file();
        var next=IrisBridge.smooth()?IrisBridge.start(file,values):null;
        start=next;
        reading=CompletableFuture.runAsync(()->write(file,notes),Workers.FILES).thenRunAsync(()->{
            if (next!=null) try { next.read(); }
            catch (Exception x) { throw new CompletionException(x); }
        },Workers.POOL);
    }
    /** What a frame may give. A game in the background draws only ten of them in a second, and then each has more time. */
    private static long slice() { return Math.max(8_000_000L,700_000_000L/Math.max(1,Minecraft.getInstance().getFramerateLimitTracker().getFramerateLimit())); }
    /** The files, then all of it on the graphics card, then the driver works on the programs. */
    private static void load(long now) {
        if (loaded!=null && loaded==(page!=null?page:game)) values(now);
        if (!reading.isDone()) return;
        var e=coming;
        boolean goes=true;
        try {
            if (start==null) {
                goes=false;
                IrisBridge.run(name(e));
                empties(now);
                if (!IrisBridge.runs()) throw new IOException(IrisBridge.error());
            } else {
                reading.join();
                if (!start.build(slice()) || !start.ready(slice()/2)) return;
                goes=false;
                IrisBridge.write(name(e));
                // The one before waits beside it, so that the way back takes no time.
                var out=loaded==null?null:new Beside(loaded,IrisBridge.take(),applied,now);
                if (IrisBridge.put(start.finished(),loaded==e)) empties(now);
                if (out!=null) {
                    clear();
                    beside=out.kept==null?null:out;
                }
                clears=true;
            }
            loaded=e;
            applied=planned;
            failed=null;
            wrong=null;
            shown=false;
            e.trouble=null;
        } catch (Exception | LinkageError x) {
            var cause=x instanceof CompletionException && x.getCause()!=null?x.getCause():x;
            System.err.println("Nova Visuals could not start a shader: "+cause);
            e.trouble=new Refusal("The shader does not run on this computer.",String.valueOf(cause.getMessage()));
            if (goes && loaded==e) {
                // Only the new value does not go. What ran until now stays, and nobody tries that value again.
                wrong=planned;
                if (game==e && e.inGame!=null && !built(e,planned,e.inGame)) ShaderLab.undo(e,applied);
                stop();
                to(Step.CALM,System.nanoTime());
                return;
            }
            failed=e;
            if (game==e) game=null;
            stop();
            try { IrisBridge.run(null); }
            catch (IOException | RuntimeException y) { System.err.println("Nova Visuals could not switch the shader: "+y); }
            loaded=null;
            applied=null;
            empties(now);
        }
        try { tellFile(); }
        catch (IOException x) { System.err.println("Nova Visuals could not switch the shader: "+x); }
        start=null;
        reading=null;
        sent=null;
        pending=0;
        quiet=System.nanoTime();
        lasted=quiet-begun;
        coming=null;
        to(Step.CALM,quiet);
        if (loaded==null) empty();
    }
    private static boolean clears;
    /** Nobody wants it any more. */
    private static void stop() {
        var old=start;
        var last=reading;
        start=null;
        reading=null;
        coming=null;
        if (old==null) return;
        clears=true;
        old.stop();
        if (last==null || last.isDone()) old.close();
        else last.whenComplete((done,x)->Minecraft.getInstance().schedule(old::close));
    }
    /** The values of a pack lie beside it, where Iris looks for them. */
    static Path notes(Path file) { return file.resolveSibling(file.getFileName()+".txt"); }
    static void again() { failed=null; }
    /** Somebody goes from card to card. The one that has run last stays until then. */
    static void lingers() { if (opening!=0) opening=System.nanoTime(); }
    /** The world is seen without a pack for a moment, and then this one comes back. */
    static boolean rests(Entry e) { return loaded==null && beside!=null && beside.entry==e && step!=Step.CALM; }
    /** What is set on the page is also what is seen there. */
    static boolean follows(Entry e) { return step==Step.CALM && pending==0 && loaded==e; }
    /** Iris reads them when the game starts, so they are always the ones that the player has set last. */
    static void write(Path file,Map<String,String> values) {
        var p=new Properties();
        p.putAll(values);
        try (var out=Files.newOutputStream(notes(file))) { p.store(out,null); }
        catch (IOException x) { System.err.println("Nova Visuals could not write the values of a shader: "+x); }
    }

    // ---- Its values ----
    private static void values(long now) {
        var e=loaded;
        var options=e.pack.options;
        var v=goal(e);
        if (applied==null) applied=given(e);
        // The other look has just run and is still there.
        if (step==Step.CALM && !held && beside!=null && beside.entry==e && built(e,applied,v) && !built(e,beside.applied,v)) {
            switchTo(e,now);
            return;
        }
        if (wrong!=null && !built(e,applied,v)) {
            // Whoever takes the value back has no mistake any more.
            wrong=null;
            e.trouble=null;
            ShaderLab.revision++;
        }
        if (sent==null) {
            sent=new double[options.size()];
            for (int i=0;i<sent.length;i++) sent[i]=Double.NaN;
        }
        double k=-Math.expm1(-13*Math.clamp((now-quiet)*1e-9,0.,.1));
        quiet=now;
        int waits=0;
        for (int i=0;i<v.length;i++) {
            double goal=v[i][0];
            if (goal==applied[i][0]) {
                pendingAt(e,i,false);
                continue;
            }
            var o=options.get(i);
            String word=WorldPack.say(o,goal);
            if (!e.pack.world.live(o) || !IrisBridge.can(o.name,word)) {
                pendingAt(e,i,true);
                waits++;
                continue;
            }
            pendingAt(e,i,false);
            // The light changes with the slider and not in steps behind it.
            if (o.type!=ShaderPack.Type.CHOICE || !e.pack.world.live.get(o.name).equals("float") || !WorldPack.plain(word)) {
                IrisBridge.set(o.name,word);
                applied[i][0]=goal;
                continue;
            }
            double to=Double.parseDouble(word),at=Double.isNaN(sent[i])?from(o,applied[i][0],to):sent[i];
            at+=(to-at)*k;
            String between=Double.toString(at);
            if (Math.abs(to-at)<=2e-4*Math.max(1,Math.abs(to)) || !IrisBridge.can(o.name,between)) {
                IrisBridge.set(o.name,word);
                applied[i][0]=goal;
                sent[i]=Double.NaN;
            } else {
                IrisBridge.set(o.name,between);
                sent[i]=at;
            }
        }
        if (waits!=seenPending || held) {
            seenPending=waits;
            pendingSince=now;
        }
        if (waits!=pending) {
            pending=waits;
            ShaderLab.revision++;
        }
        if (waits>0 && step==Step.CALM && now-pendingSince>PATIENCE && (wrong==null || built(e,wrong,v))) start(e);
    }
    /** The picture follows every click, but two clicks right after one another need only one new start. */
    private static final long PATIENCE=220_000_000L;
    /** The values with which the programs could not be made. */
    private static double[][] wrong;
    static boolean wrong(Entry e) { return wrong!=null && loaded==e && !built(e,wrong,e.values()); }
    /** What a pack has to run with now: what is set on the page, or what the player has given to the game. */
    private static double[][] goal(Entry e) { return e==page || e.inGame==null || e!=game?e.values():e.inGame; }
    /** Whether two of them need different programs. */
    private static boolean built(Entry e,double[][] a,double[][] b) {
        if (a==null) return true;
        for (int i=0;i<b.length;i++) if (a[i][0]!=b[i][0] && !e.pack.world.live(e.pack.options.get(i))) return true;
        return false;
    }
    /** The page has left something in it that the game did not get. */
    private static boolean strays(Entry e) {
        if (e.pack==null || applied==null) return false;
        var v=goal(e);
        for (int i=0;i<v.length;i++) if (v[i][0]!=applied[i][0]) return !(wrong!=null && !built(e,wrong,v));
        return false;
    }
    private static long oldSince;
    /** The one in the making has values that nobody wants any more. */
    private static boolean old(long now) {
        if (start==null || coming==null || coming.pack==null || !built(coming,planned,goal(coming))) {
            oldSince=0;
            return false;
        }
        if (oldSince==0 || held) oldSince=now;
        if (now-oldSince<PATIENCE) return false;
        oldSince=0;
        return true;
    }
    private static double from(ShaderPack.Option o,double index,double other) {
        String s=WorldPack.say(o,index);
        return WorldPack.plain(s)?Double.parseDouble(s):other;
    }
    private static void pendingAt(Entry e,int i,boolean on) {
        if (e.waits==null || e.waits.length!=e.pack.options.size()) e.waits=new boolean[e.pack.options.size()];
        e.waits[i]=on;
    }
    /** What a pack runs with that was on before the menu knew it: the values beside its file. */
    private static double[][] given(Entry e) {
        var all=e.pack.start();
        e.pack.world.take(all);
        return all;
    }

    // ---- The time of the day in the studio ----
    private static volatile boolean timed;
    private static volatile long ticks;
    private static volatile float rain;
    private static double at,wet,photoAt,photoWet;
    private static float photoThunder;
    /** The studio shows another hour than the game has. */
    private static boolean hourly;
    private static long clock;
    private static final double[] HOURS={0,5000,12350,18000,5000};
    static boolean overrideTime() { return timed; }
    static long targetTicks() { return ticks; }
    static float rainLevel() { return rain; }
    private static volatile float thunder;
    static float thunderLevel() { return thunder; }
    private static void time(Entry opened,long now) {
        var level=Minecraft.getInstance().level;
        if (level==null || opened==null && !timed) {
            timed=hourly=false;
            return;
        }
        double dt=Math.clamp((now-clock)*1e-9,0.,.1);
        clock=now;
        // Without the pack the game keeps its own hour. The pictures show the others.
        var view=opened==null?View.WORLD:step==Step.PICTURES?View.values()[shot]:loaded==opened?ShaderLab.view:View.WORLD;
        // Before and after show the same moment, however long the page is open.
        boolean stays=view==View.WORLD && opened!=null && loaded==opened && have[0] && step!=Step.PICTURES;
        hourly=view!=View.WORLD;
        if (!timed && view==View.WORLD && !stays) return;
        thunder=stays?photoThunder:0;
        boolean was=timed;
        timed=false;
        double real=Math.floorMod(level.getOverworldClockTime(),24000L),weather=level.getRainLevel(1);
        if (!was) {
            at=stays?photoAt:real;
            wet=stays?photoWet:weather;
        }
        double goal=stays?photoAt:view==View.WORLD?real:HOURS[view.ordinal()],water=stays?photoWet:view==View.WORLD?weather:view==View.RAIN?1:0;
        // The short way around the day.
        double way=(goal-at+36000)%24000-12000;
        if (step==Step.PICTURES || opened==null || loaded!=opened) {
            at=goal;
            wet=water;
        } else {
            at=(at+way*-Math.expm1(-4.2*dt)+24000)%24000;
            wet+=(water-wet)*-Math.expm1(-4.2*dt);
        }
        hourly|=Math.abs(way)>=6 || Math.abs(water-wet)>=.01;
        if (view==View.WORLD && !stays && (opened==null || Math.abs(way)<6 && Math.abs(water-wet)<.01)) return;
        // It goes on with the day that it is, or the moon would jump to another shape.
        ticks=Math.floorDiv(level.getOverworldClockTime(),24000L)*24000+Math.round(at);
        rain=(float)Math.clamp(wet,0.,1.);
        timed=true;
    }

    // ---- The pictures ----
    private static final GpuTexture[] before=new GpuTexture[5];
    private static final GpuTextureView[] beforeView=new GpuTextureView[5];
    private static final boolean[] have=new boolean[5];
    private static int shot,settled;
    /** Frames per second without a pack, or below zero. */
    static double plain=-1;
    private static final long[] TIMES=new long[40];
    private static long lastFrame;

    /** The world is drawn and nothing flat yet. Fills the two wide places of the page. */
    static void picture(CommandEncoder encoder,GpuTextureView color,View view,int w,int h) {
        long now=System.nanoTime();
        if (step==Step.PICTURES) {
            // A hole in the ground would stay in the picture for good.
            if (shot==0 && settled==0 && !land) {
                lastFrame=now;
                return;
            }
            // The light of the new hour is there with the next tick.
            if (settled<TIMES.length) TIMES[settled]=now-lastFrame;
            settled++;
            if (settled==1) since=now;
            if (settled>5 && now-since>130_000_000L) {
                if (shot==0) {
                    var some=Arrays.copyOfRange(TIMES,1,Math.min(settled,TIMES.length));
                    Arrays.sort(some);
                    plain=1e9/Math.max(1,some[some.length/2]);
                }
                if (before[shot]==null || before[shot].getWidth(0)!=w || before[shot].getHeight(0)!=h) {
                    free(shot);
                    before[shot]=ShaderLab.texture("Nova world before",GpuFormat.RGBA8_UNORM,w,h);
                    beforeView[shot]=RenderSystem.getDevice().createTextureView(before[shot]);
                }
                ShaderLab.shrink(encoder,color,beforeView[shot],w,h,0,0,w,h);
                have[shot]=true;
                if (shot==0) stand();
                settled=0;
                if (++shot==before.length) {
                    shot=0;
                    to(Step.WAIT,now);
                }
            }
        }
        lastFrame=now;
        var old=step==Step.PICTURES || !have[view.ordinal()]?null:beforeView[view.ordinal()];
        // Another pack still draws the world, or its ground is not whole yet. What stands on the page is better than that.
        if (loaded!=null && (loaded!=ShaderLab.opened || !land)) return;
        if (loaded==null && !land && !have[0]) return;
        if (loaded==null && have[0]) old=color=beforeView[0];
        ShaderLab.sides(encoder,old==null?color:old,color,loaded!=null);
        // So the card in the library shows it from now on.
        if (loaded!=null && !shown && step==Step.CALM && ShaderLab.view==View.WORLD && !hourly && IrisBridge.whole()==1) {
            shown=true;
            shoot(loaded);
        }
    }
    private static void free(int i) {
        if (before[i]==null) return;
        beforeView[i].close();
        before[i].close();
        before[i]=null;
        have[i]=false;
    }
    /** The world is another one, or its pictures are no longer needed. */
    static void forget() {
        for (int i=0;i<before.length;i++) free(i);
        for (int i=0;i<still.length;i++) if (still[i]!=null) {
            stillView[i].close();
            still[i].close();
            still[i]=null;
            kept[i]=false;
        }
        over=0;
        plain=-1;
    }
    /** The picture of what runs has been kept. */
    private static boolean shown;

    // ---- The ground. After a switch all its blocks are made anew, first the close ones and then further and further away ----
    /** Every piece of the ground that can be seen is there. It stays true until the next switch. */
    private static boolean land=true;
    private static long empty,calmSince,lastLook;
    private static int pieces,calmFrames;
    private static double quietly;
    /** Water and machines change blocks all the time, so after this it is as whole as it gets. */
    private static final long LONGEST=25_000_000_000L;
    static boolean land() { return land; }
    /** Then every piece comes at once and does not fade in. */
    static boolean fills() { return !land && Minecraft.getInstance().gui.screen()!=null; }
    private static void empties(long now) {
        land=false;
        empty=calmSince=now;
        quietly=calmFrames=0;
    }
    private static void look(long now) {
        // Between two waves there is a moment in which nothing waits, so one look is not enough.
        int n=IrisBridge.ground();
        calmFrames++;
        if (n!=pieces) {
            calmSince=now;
            calmFrames=0;
        }
        pieces=n;
        quietly+=((IrisBridge.quiet()?1:0)-quietly)*-Math.expm1(-Math.clamp((now-lastLook)*1e-9,0.,.1)/.12);
        lastLook=now;
        if (quietly>.75 && n>0 && now-calmSince>400_000_000L && calmFrames>8 || now-empty>LONGEST || Minecraft.getInstance().level==null) land=true;
    }

    // ---- Where the player stood in the pictures ----
    private static double standX,standY,standZ;
    private static float turnX,turnY;
    private static long walks;
    private static double lastX,lastY,lastZ;
    private static void stand() {
        var level=Minecraft.getInstance().level;
        photoAt=Math.floorMod(level.getOverworldClockTime(),24000L);
        photoWet=level.getRainLevel(1);
        photoThunder=level.getThunderLevel(1);
        var c=Minecraft.getInstance().gameRenderer.mainCamera();
        standX=c.position().x;
        standY=c.position().y;
        standZ=c.position().z;
        turnX=c.xRot();
        turnY=c.yRot();
    }
    /** The pictures show another place than the world now does. */
    static boolean moved() {
        if (!have[0]) return false;
        var c=Minecraft.getInstance().gameRenderer.mainCamera();
        double x=c.position().x-standX,y=c.position().y-standY,z=c.position().z-standZ;
        return x*x+y*y+z*z>.09 || Math.abs(c.xRot()-turnX)>.6 || Math.abs(net.minecraft.util.Mth.wrapDegrees(c.yRot()-turnY))>.6;
    }
    /** The same, but the player has come to rest there. */
    private static boolean strayed(long now) {
        var c=Minecraft.getInstance().gameRenderer.mainCamera().position();
        if (Math.abs(c.x-lastX)+Math.abs(c.y-lastY)+Math.abs(c.z-lastZ)>.01) walks=now;
        lastX=c.x;
        lastY=c.y;
        lastZ=c.z;
        return land && now-walks>900_000_000L && moved();
    }

    // ---- The game behind the menu ----
    /** The game as it was last seen without a pack, and with the one that is on in it. This lies over a world that is drawn for the page only. */
    private static final GpuTexture[] still=new GpuTexture[2];
    private static final GpuTextureView[] stillView=new GpuTextureView[2];
    private static final boolean[] kept=new boolean[2];
    private static Entry stillOf;
    /** How much of the picture is seen, and which one it was. */
    private static float over;
    private static int laid;
    private static long strange,lastOver,asks;
    static boolean covers() { return over>0; }
    /** Null when the pack that draws the world is also the one of the picture behind the menu. */
    static Boolean edges(Object drawing) {
        if (loaded==game || over==0 && !seen() || Minecraft.getInstance().gui.screen()==null) return null;
        if (game==null) return true;
        return beside==null || beside.entry!=game?null:beside.kept.edges(drawing);
    }
    private static boolean seen() { return kept[game==null?0:1] && (game==null || stillOf==game); }
    /** After the page has taken what it needs. The studio is open, or the picture still has to go. */
    static void behind(CommandEncoder encoder,GpuTexture target,GpuTextureView color,boolean studio) {
        long now=System.nanoTime();
        float dt=(float)Math.clamp((now-lastOver)*1e-9,0.,.1);
        lastOver=now;
        int w=target.getWidth(0),h=target.getHeight(0);
        boolean menu=Minecraft.getInstance().gui.screen()!=null;
        boolean mine=loaded==game && (game==null || !ShaderLab.unapplied(game));
        if (studio && !hourly && (loaded==null || mine) && (over==0 || step==Step.PICTURES) && (land || asks!=0 && now-asks>2_000_000_000L)) {
            int i=loaded==null?0:1;
            if (still[i]==null || still[i].getWidth(0)!=w || still[i].getHeight(0)!=h) {
                if (still[i]!=null) {
                    stillView[i].close();
                    still[i].close();
                }
                still[i]=ShaderLab.texture("Nova game behind the menu",GpuFormat.RGBA8_UNORM,w,h);
                stillView[i]=RenderSystem.getDevice().createTextureView(still[i]);
            }
            ShaderLab.shrink(encoder,color,stillView[i],w,h,0,0,w,h);
            kept[i]=true;
            if (i==1) stillOf=game;
        }
        if ((loaded!=game || hourly || !mine && seen()) && menu) {
            strange=now;
            laid=game==null?0:1;
            over=seen()?1:0;
        } else if (over>0) {
            // The own world is there again, but its blocks still come in.
            long gone=now-strange;
            if (over<1 || gone>50_000_000L && land || gone>(menu?LONGEST:160_000_000L)) over=Math.max(0,over-dt/(menu?.22f:.1f));
        }
        if (over>0) ShaderLab.lay(encoder,stillView[laid],color,w,h,over*over*(3-2*over));
    }

    // ---- The picture on the card ----
    static final int COVER_W=640,COVER_H=360;
    private static Entry shoot;
    static Path cover(Path file) { return ShaderLab.folder().resolve(file.getFileName()+".png"); }
    static void shoot(Entry e) { if (loaded==e && step==Step.CALM && IrisBridge.whole()==1) shoot=e; }
    static boolean shoots() { return shoot!=null; }
    static void cover(CommandEncoder encoder,GpuTextureView color) {
        var e=shoot;
        shoot=null;
        if (e.cover==null) e.cover=new Cover();
        e.cover.make();
        ShaderLab.shrink(encoder,color,e.cover.view,COVER_W,COVER_H,0,0,COVER_W,COVER_H);
        var file=cover(e.file());
        var buffer=RenderSystem.getDevice().createBuffer(()->"Nova shader cover",GpuBuffer.USAGE_MAP_READ|GpuBuffer.USAGE_COPY_DST,4L*COVER_W*COVER_H);
        encoder.copyTextureToBuffer(e.cover.texture,buffer,0,()->{
            var pixels=new int[COVER_W*COVER_H];
            try (var map=buffer.map(true,false)) { map.data().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels); }
            finally { buffer.close(); }
            Workers.FILES.execute(()->{
                // The first row of the graphics card is the lowest one.
                var image=new BufferedImage(COVER_W,COVER_H,BufferedImage.TYPE_INT_RGB);
                for (int y=0;y<COVER_H;y++) for (int x=0;x<COVER_W;x++) {
                    int c=pixels[y*COVER_W+x];
                    image.setRGB(x,COVER_H-1-y,(c&255)<<16|c&0xff00|c>>16&255);
                }
                try {
                    Files.createDirectories(file.getParent());
                    javax.imageio.ImageIO.write(image,"png",file.toFile());
                } catch (IOException x) { System.err.println("Nova Visuals could not keep the picture of a shader: "+x); }
            });
        },0,0,0,COVER_W,COVER_H);
    }
    /** How a pack looked when it was seen last. */
    static final class Cover {
        GpuTexture texture;
        GpuTextureView view;
        boolean ready;
        private CompletableFuture<PixelPatch> reading;
        private void make() {
            if (texture==null) {
                texture=ShaderLab.texture("Nova shader cover",GpuFormat.RGBA8_UNORM,COVER_W,COVER_H);
                view=RenderSystem.getDevice().createTextureView(texture);
            }
            ready=true;
        }
        boolean reads() { return !ready && (reading==null || !reading.isDone()); }
        /** True when it is there. One without a picture stays empty. */
        boolean need(Path file) {
            if (ready) return true;
            if (reading==null) reading=CompletableFuture.supplyAsync(()->{
                var from=cover(file);
                if (!Files.isRegularFile(from)) return null;
                try {
                    var read=javax.imageio.ImageIO.read(from.toFile());
                    if (read==null) return null;
                    var image=new BufferedImage(COVER_W,COVER_H,BufferedImage.TYPE_INT_ARGB);
                    var g=image.createGraphics();
                    // Upside down, as the graphics card has it.
                    g.drawImage(read,0,COVER_H,COVER_W,-COVER_H,null);
                    g.dispose();
                    return new PixelPatch(PixelPatch.pack(PixelPatch.argb(image),COVER_W,0,0,COVER_W,COVER_H),0,0,COVER_W,COVER_H);
                } catch (IOException e) { return null; }
            },Workers.POOL);
            if (!reading.isDone()) return false;
            var patch=reading.join();
            if (patch==null || patch.rgba()==null) return false;
            make();
            patch.upload(texture);
            reading=null;
            return true;
        }
        void close() {
            if (reading!=null) reading.thenAccept(p->{ if (p!=null && p.rgba()!=null) org.lwjgl.system.MemoryUtil.memFree(p.rgba()); });
            reading=null;
            if (texture!=null) {
                view.close();
                texture.close();
            }
            texture=null;
            ready=false;
        }
    }

    // ---- The end ----
    /** A new version of the mod takes over, or the game ends. */
    static void close() {
        timed=hourly=false;
        land=true;
        var last=reading;
        stop();
        if (last!=null) last.handle((done,x)->null).join();
        if (clears) IrisBridge.end();
        if (present()) GlHands.close();
        forget();
        shoot=null;
        clear();
        if (present() && loaded!=game) try { IrisBridge.run(game==null?null:name(game)); }
        catch (IOException | RuntimeException x) { System.err.println("Nova Visuals could not switch the shader: "+x); }
        loaded=game;
        step=Step.CALM;
    }
    static void worldClosed() {
        timed=hourly=false;
        land=true;
        forget();
        stop();
        clear();
        step=Step.CALM;
    }
}
