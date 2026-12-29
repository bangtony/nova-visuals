# Starts the game from nothing: the window, the loading screen of the mod in small steps, the title screen, and one more loading of the resources.
# The game begins with a small window, like from a launcher. -Accent is the color that is saved: the old first color has to become the new one.
param(
    [string]$Tag='start',
    [string]$Accent='#C989FA',
    [switch]$Light,
    [switch]$Keep,
    [switch]$Measure, # No pictures: how long the loading screen stands still, and in which code.
    [switch]$Quick,   # With -World: only the times, nothing looks at the threads meanwhile.
    [switch]$World,   # Afterwards into a world, with pictures of its loading screen.
    [switch]$New,     # With -World: into new worlds and not into the old one. They are gone after the test.
    [double]$Look=0,  # With -World: seconds in the list of worlds or in the menu of the new world before the click.
    [switch]$Changes, # With -World: the player changes their mind. Worlds that started ahead have to go without a trace.
    [int]$Chunks=0,   # With -World -Quick: this render distance, and how long all of its chunks take.
    [string]$Jar,     # Another build, to compare.
    [int]$GuiScale = 2,
    [int]$TimeoutSeconds = 120
)
$Width=854; $Height=480; $Heap='3G'
$ErrorActionPreference = 'Stop'
$base = Join-Path $env:APPDATA 'NOVA Utilities\minecraft'
$lib = Join-Path $base 'libraries'
$game = Join-Path $PSScriptRoot 'arena-fabric'
$classes = Join-Path $PSScriptRoot 'check-classes'
$deps = Join-Path $PSScriptRoot 'enemy-compile'
$mod = Join-Path (Split-Path $PSScriptRoot) "nova-visuals-$((Get-Content (Join-Path $PSScriptRoot '../../src/main/resources/fabric.mod.json') -Raw | ConvertFrom-Json).version).jar"
$jdk = (Get-Item "$env:USERPROFILE\.cache\codex-runtimes\language-servers\java-*\extension\jre\25*\bin" | Select-Object -First 1).FullName
if ($Jar) { $mod = (Resolve-Path $Jar).Path }
$java = (Get-Item "$base\runtimes\java-25\*\bin\java.exe" | Select-Object -First 1).FullName
$version = Get-Content "$base\versions\26.3\26.3.json" -Raw | ConvertFrom-Json
$client = "$base\versions\26.3\26.3.jar"
$loader = "$lib\net\fabricmc\fabric-loader\0.20.1\fabric-loader-0.20.1.jar"
$mixin = "$lib\net\fabricmc\sponge-mixin\0.17.5+mixin.0.8.7\sponge-mixin-0.17.5+mixin.0.8.7.jar"
$paths = @($loader,$mixin,$client)
$paths += Get-ChildItem "$lib\org\ow2\asm" -Recurse -Filter '*-9.10.1.jar' | ForEach-Object FullName
[IO.Directory]::CreateDirectory("$game/mods") | Out-Null
# What Run-NovaUpdate has downloaded would take the place of this build.
if (Test-Path "$game/config/nova-visuals-update") { Remove-Item "$game/config/nova-visuals-update" -Recurse }
Copy-Item -LiteralPath $mod -Destination "$game/mods/nova-visuals-0.1.0.jar" -Force
if (@(Get-ChildItem "$game/mods" -File).Count -ne 1) {throw "Expected exactly one mod"}
foreach ($item in $version.libraries) {
    $path = $item.downloads.artifact.path
    if ($path -match 'natives-(linux|macos|windows-arm64)|-osx-|-linux-|java-objc-bridge') { continue }
    $paths += Join-Path $lib $path
}
foreach ($path in $paths) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing dependency $path" }
}
foreach ($dir in $classes,$deps,"$game\tmp","$game\home","$game\natives") {
    [IO.Directory]::CreateDirectory($dir) | Out-Null
}
# Keep javac's ZipFS close operations confined to the isolated build directory.
foreach ($path in $paths) {
    if ($path -eq $client -or $path -match '\\(brigadier|authlib|guava|slf4j-api|jspecify|joml|datafixerupper|fastutil)-[\d.]+.*\.jar$') {
        Copy-Item -LiteralPath $path -Destination $deps -Force
    }
}
@'
package test.novasmoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import java.util.concurrent.CountDownLatch;

public final class StandaloneSmoke {
    public static void main(String[] args) {
        Thread clientThread = Thread.currentThread();
        Thread tester = new Thread(() -> {
            try {
                // The game gives this thread its name right before it builds itself.
                while(!clientThread.getName().equals("Render thread")) Thread.sleep(2);
                var testDir = StandaloneSmoke.class.getProtectionDomain().getCodeSource().getLocation();
                try (var tests = new java.net.URLClassLoader(new java.net.URL[]{testDir},clientThread.getContextClassLoader())) {
                    Class.forName("test.novasmoke.StandaloneSmoke$Probe",true,tests).getMethod("start").invoke(null);
                }
            } catch (Throwable ex) { ex.printStackTrace(); }
        }, "Nova UI smoke");
        tester.setDaemon(true);
        tester.start();
        net.fabricmc.loader.impl.launch.knot.KnotClient.main(args);
    }

    public static final class Probe {
        private static volatile boolean done;
        private static int step,retries,requested,number;
        private static long early,next,began=System.nanoTime(),lastFrame;
        private static boolean sized;
        private static double longest;
        private static final java.util.concurrent.atomic.AtomicInteger captures=new java.util.concurrent.atomic.AtomicInteger();
        private static final java.util.Map<String,com.mojang.blaze3d.platform.NativeImage> images=new java.util.concurrent.ConcurrentHashMap<>();

        // Looks at the clock of the loading screen from outside. Between two of its frames it collects what the game does.
        private static final boolean MEASURE=Boolean.parseBoolean(System.getProperty("nova.smoke.measure").toLowerCase());
        private static void watch(Thread renderer) {
            var stacks=new java.util.ArrayList<StackTraceElement[]>(); long before=0; int frames=0; double still=0; Object seen=null;
            while(!done) try {
                Thread.sleep(1);
                var mc=Minecraft.getInstance(); var o=mc==null || mc.gui==null?null:mc.gui.overlay();
                if(o==null || !o.getClass().getName().equals("nova.visuals.Loading")) { if(seen!=null) { System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE frames %d, stood still %.0f ms in all%n",frames,still); seen=null; frames=0; still=0; before=0; } continue; }
                seen=o; var f=o.getClass().getDeclaredField("last"); f.setAccessible(true); long now=f.getLong(o);
                if(now==before) { if(System.nanoTime()-now>8_000_000L) stacks.add(renderer.getStackTrace()); continue; }
                double gap=before==0?0:(now-before)*1e-6; frames++;
                if(gap>25) { still+=gap; var own=new java.util.HashMap<String,Integer>();
                    for(var st:stacks) { var line=new StringBuilder(); int n=0; for(var e:st) { String c=e.getClassName(); if((c.startsWith("net.minecraft.") || c.startsWith("com.mojang.") || c.startsWith("nova.") || c.startsWith("net.fabricmc.")) && n++<7) line.append(" < ").append(c.replaceAll(".*[.]","")).append(".").append(e.getMethodName()); } own.merge(line.toString(),1,Integer::sum); }
                    System.out.printf(java.util.Locale.ROOT,"NOVA_GAP %.0f ms at %.2f%n",gap,time());
                    own.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(gap>60?7:2).forEach(e->System.out.println("NOVA_GAP    "+e.getValue()+e.getKey())); }
                before=now; stacks.clear();
            } catch(Exception e) { e.printStackTrace(); return; }
        }

        /** What the game and its server do from the click on a world to the first picture of it, in parts of 50 ms. */
        private static volatile long joined;
        private static int joins;
        private static String place(Thread t) {
            var line=new StringBuilder(); int n=0;
            for(var e:t.getStackTrace()) { String c=e.getClassName(),m=e.getMethodName(); if((c.startsWith("net.minecraft.") || c.startsWith("com.mojang.") || c.startsWith("nova.")) && !m.startsWith("lambda") && n++<6) line.append(" < ").append(c.replaceAll(".*[.]","")).append(".").append(m); }
            return line.toString(); }
        /** What the helpers of the game do all the while. */
        private static final java.util.Map<String,Integer> helpers=new java.util.concurrent.ConcurrentHashMap<>();
        private static void helpers() {
            while(!done) try { Thread.sleep(4); if(joined==0) continue; long at=(System.nanoTime()-joined)/500_000_000L;
                Thread.getAllStackTraces().forEach((t,st)->{ if(!t.getName().startsWith("Worker-Main") || st.length==0 || st[0].getMethodName().startsWith("park") || st[0].getMethodName().equals("awaitWork")) return;
                    var line=new StringBuilder(); int n=0; for(var e:st) { String c=e.getClassName(),m=e.getMethodName(); if(m.contains("lambda")) continue; if(n==0 && line.length()==0 && !c.startsWith("net.minecraft.")) { line.append(c.replaceAll(".*[.]","")).append(".").append(m); } if(c.startsWith("net.minecraft.") && n++<14) line.append(" < ").append(c.replaceAll(".*[.]","")).append(".").append(m); }
                    helpers.merge(joins+" "+at*500+" "+line,1,Integer::sum); });
            } catch(InterruptedException e) { return; } }
        private static void join(Thread renderer) {
            long from=0; int part=0; Thread server=null; String state=""; var own=new java.util.HashMap<String,Integer>(); var other=new java.util.HashMap<String,Integer>();
            while(!done) try {
                Thread.sleep(1); long begin=joined; if(begin==0) { from=0; continue; }
                if(begin!=from) { from=begin; part=0; server=null; state=""; own.clear(); other.clear(); }
                var mc=Minecraft.getInstance(); double at=(System.nanoTime()-begin)*1e-6;
                var s=mc.getSingleplayerServer(); if(s!=null) server=s.getRunningThread();
                var screen=mc.gui.screen(); var c=mc.getConnection(); Object load=null;
                if(c!=null) { var f=c.getClass().getDeclaredField("levelLoadTracker"); f.setAccessible(true); load=f.get(c); if(load!=null) { f=load.getClass().getDeclaredField("clientState"); f.setAccessible(true); load=f.get(load); } }
                String is=(screen==null?"no screen":screen.getClass().getSimpleName())+(s==null?"":s.isReady()?", server ready":", server starts")+(mc.level==null?"":", level")+(load==null?"":", "+load.getClass().getSimpleName());
                if(!is.equals(state)) { state=is; System.out.printf(java.util.Locale.ROOT,"NOVA_JOIN %d %5.0f ms %s%n",joins,at,is); }
                own.merge(place(renderer),1,Integer::sum); if(server!=null) other.merge(place(server),1,Integer::sum);
                if(at>=(part+1)*50) { for(var m:java.util.List.of(own,other)) { boolean first=m==own; int k=part; m.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(2).forEach(e->System.out.println("NOVA_JOIN "+joins+"     "+k*50+(first?" game   ":" server ")+e.getValue()+e.getKey())); m.clear(); } part=(int)(at/50); }
            } catch(Exception e) { e.printStackTrace(); return; }
        }

        public static void start() throws Exception {
            var renderer=Thread.getAllStackTraces().keySet().stream().filter(t->t.getName().equals("Render thread")).findFirst().orElseThrow();
            if(MEASURE && !Boolean.parseBoolean(System.getProperty("nova.smoke.quick").toLowerCase())) { var w=new Thread(()->watch(renderer),"Nova watch"); w.setDaemon(true); w.start(); var j=new Thread(()->join(renderer),"Nova join"); j.setDaemon(true); j.start(); var h=new Thread(()->helpers(),"Nova helpers"); h.setDaemon(true); h.start(); }
            if(MEASURE && LOOK>0 && !Boolean.parseBoolean(System.getProperty("nova.smoke.quick").toLowerCase())) { var p=new Thread(()->pauses(renderer),"Nova pauses"); p.setDaemon(true); p.start(); }
            while (!done) {
                Thread.sleep(1);
                Minecraft mc = Minecraft.getInstance();
                if(mc==null) continue;
                if(!sized && mc.getWindow()!=null && (org.lwjgl.sdl.SDLVideo.SDL_GetWindowFlags(mc.getWindow().handle())&org.lwjgl.sdl.SDLVideo.SDL_WINDOW_MAXIMIZED)!=0) { sized=true; System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE maximized after %.2f s%n",time()); }
                if (mc.gui == null || mc.gui.overlay()==null && step==0) continue;
                CountDownLatch complete = new CountDownLatch(1);
                mc.execute(() -> {
                    try { check(mc); }
                    catch (Throwable failure) { System.out.println("NOVA_SMOKE failed at step " + step + " " + failure); failure.printStackTrace(); done = true; mc.stop(); }
                    finally { complete.countDown(); }
                });
                complete.await();
            }
        }
        private static double time() { return (System.nanoTime()-began)*1e-9; }
        private static final double LOOK=Double.parseDouble(System.getProperty("nova.smoke.look"));
        private static boolean looking; private static long stall,seen,clicks;
        // While the player looks at a menu: what the game does in frames that take long.
        private static void pauses(Thread game) {
            var stacks=new java.util.LinkedHashMap<String,Integer>(); long start=0;
            while(!done) { try { Thread.sleep(1); } catch(InterruptedException e) { return; }
                if(!looking) { stacks.clear(); start=0; continue; }
                long s=seen; if(s!=start) { if(start!=0 && s-start>14_000_000L) { System.out.printf(java.util.Locale.ROOT,"NOVA_PAUSE %d %.0f ms, %.2f s after the menu%n",joins,(s-start)*1e-6,(s-clicks)*1e-9+LOOK); stacks.forEach((k,v)->System.out.println("NOVA_PAUSE   "+v+" "+k)); } stacks.clear(); start=s; }
                var text=new StringBuilder(); int n=0; for(var one:game.getStackTrace()) { if(one.getClassName().startsWith("java") || one.getClassName().startsWith("jdk") || one.getClassName().startsWith("sun")) continue; if(n++>7) break; text.append(" < ").append(one.getClassName().replaceAll(".*\\.","")).append(".").append(one.getMethodName()); }
                stacks.merge(text.toString(),1,Integer::sum); }
        }
        private static final int CHUNKS=Integer.getInteger("nova.smoke.chunks");
        private static final java.util.ArrayList<long[]> land=new java.util.ArrayList<>(); private static long clicked,frame,drawn;
        private static String before; private static net.minecraft.core.BlockPos put;
        private static java.nio.file.Path save(String id) { return Minecraft.getInstance().gameDirectory.toPath().resolve("saves").resolve(id); }
        private static long servers() { return Thread.getAllStackTraces().keySet().stream().filter(t->t.getName().equals("Server thread")).count(); }
        private static void expect(String what,boolean right) { System.out.println("NOVA_SMOKE "+(right?"yes: ":"NO: ")+what+", servers "+servers()); if(!right) throw new AssertionError(what); }
        private static String trace(String id) throws Exception { try(var all=java.nio.file.Files.walk(save(id))) { var text=new StringBuilder(); for(var one:all.sorted().toList()) if(java.nio.file.Files.isRegularFile(one) && !one.endsWith("session.lock")) text.append(one).append(" ").append(java.nio.file.Files.size(one)).append(" ").append(java.nio.file.Files.getLastModifiedTime(one)).append("\n"); return text.toString(); } }
        private static void list(Minecraft mc) { mc.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(new TitleScreen())); }
        private static void select(Minecraft mc,String id) throws Exception { var f=mc.gui.screen().getClass().getDeclaredField("list"); f.setAccessible(true); var list=(net.minecraft.client.gui.screens.worldselection.WorldSelectionList)f.get(mc.gui.screen());
            if(list!=null && list.getSelectedOpt().isEmpty()) for(var one:list.children()) if(one instanceof net.minecraft.client.gui.screens.worldselection.WorldSelectionList.WorldListEntry w) { f=w.getClass().getDeclaredField("summary"); f.setAccessible(true); if(((net.minecraft.world.level.storage.LevelSummary)f.get(w)).getLevelId().equals(id)) list.setSelected(w); } }
        private static void fresh(Minecraft mc,String name) { net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc,()->{throw new AssertionError("no new world");});
            var create=(net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)mc.gui.screen(); create.getUiState().setName(name); create.getUiState().setSeed(name); }
        private static java.util.Set<Object> known;
        private static java.util.Set<Object> pipelines() throws Exception {
            var f=com.mojang.blaze3d.systems.RenderSystem.class.getDeclaredField("currentPipelineCache"); f.setAccessible(true); var cache=f.get(null);
            f=cache.getClass().getDeclaredField("cache"); f.setAccessible(true); return new java.util.LinkedHashSet<>(((java.util.Map<?,?>)f.get(cache)).keySet()); }
        private static double num(Object o,String name) throws Exception { var f=o.getClass().getDeclaredField(name); f.setAccessible(true); return ((Number)f.get(o)).doubleValue(); }
        private static void shot(Minecraft mc,String name) { requested++; Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(),r->{ images.put("start-"+System.getProperty("nova.smoke.theme")+"-"+name+".png",r); captures.incrementAndGet(); }); }
        private static void check(Minecraft mc) throws Exception {
            long now=System.nanoTime();
            var o=mc.gui.overlay();
            switch(step) {
                case 0 -> { var w=mc.getWindow(); System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE first frame after %.2f s, %s, window %dx%d%n",time(),o.getClass().getName(),w.getWidth(),w.getHeight()); step++; }
                case 1,4 -> {
                    if(o==null) { System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE loaded after %.2f s, %d pictures, window %dx%d%n",time(),number,mc.getWindow().getWidth(),mc.getWindow().getHeight()); shot(mc,(step==1?"title":"again-title")); step++; next=now+1_500_000_000L; return; }
                    if(now<next || o.getClass().getSimpleName().equals("LoadingOverlay")) return;
                    if(MEASURE) return;
                    next=now+70_000_000L;
                    double open=num(o,"opened"),left=num(o,"left"); boolean big=step==1 && open>2.2 && retries++==0;
                    if(open>3.4 && left<=0) return;
                    System.out.printf(java.util.Locale.ROOT,"NOVA_SHOT %d open %.2f left %.2f progress %.2f at %.2f%n",number,open,left,num(o,"progress"),time());
                    shot(mc,(big?"big":(step==1?"in-":"again-")+number++)); }
                case 2 -> { if(now<next) return; if(!(mc.gui.screen() instanceof TitleScreen)) throw new AssertionError("screen "+mc.gui.screen()); shot(mc,"title-later"); step++; next=now+500_000_000L; }
                case 3 -> { if(now<next) return; number=0; mc.reloadResourcePacks(); step++; }
                case 5 -> { if(now<next) return; if(mc.font.width("iiii")!=8) throw new AssertionError("the letters of the game are gone, iiii is "+mc.font.width("iiii")+" wide"); if(!Boolean.parseBoolean(System.getProperty("nova.smoke.world").toLowerCase())) { step=7; return; }
                    if(Boolean.parseBoolean(System.getProperty("nova.smoke.changes").toLowerCase())) { step=20; return; }
                    boolean fresh=Boolean.parseBoolean(System.getProperty("nova.smoke.new").toLowerCase());
                    if(looking) { stall=Math.max(stall,now-seen); seen=now; if(now<clicks) {
                            if(!fresh) { var f=mc.gui.screen().getClass().getDeclaredField("list"); f.setAccessible(true); var list=(net.minecraft.client.gui.screens.worldselection.WorldSelectionList)f.get(mc.gui.screen());
                                if(list!=null && list.getSelectedOpt().isEmpty()) for(var one:list.children()) if(one instanceof net.minecraft.client.gui.screens.worldselection.WorldSelectionList.WorldListEntry w) { f=w.getClass().getDeclaredField("summary"); f.setAccessible(true); if(((net.minecraft.world.level.storage.LevelSummary)f.get(w)).getLevelId().equals("NovaMapLightLab")) list.setSelected(w); } }
                            return; }
                        looking=false; System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE longest pause of the menu %.0f ms%n",stall*1e-6); step++; joined=System.nanoTime(); known=known==null && MEASURE?pipelines():known; joined=System.nanoTime();
                        if(fresh) { var m=mc.gui.screen().getClass().getDeclaredMethod("onCreate"); m.setAccessible(true); m.invoke(mc.gui.screen()); }
                        else mc.createWorldOpenFlows().openWorld("NovaMapLightLab",()->{throw new AssertionError("load failed");});
                        return; }
                    number=0; joins++;
                    if(LOOK>0) { looking=true; stall=0; if(fresh) { net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc,()->{throw new AssertionError("no new world");});
                            var create=(net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)mc.gui.screen(); create.getUiState().setName("NovaNew"+joins); create.getUiState().setSeed("nova"+joins); }
                        else mc.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(new TitleScreen())); seen=System.nanoTime(); clicks=seen+(long)(LOOK*1e9); return; }
                    if(MEASURE && known==null) known=pipelines(); joined=System.nanoTime(); step++;
                    if(Boolean.parseBoolean(System.getProperty("nova.smoke.new").toLowerCase())) {
                        net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc,()->{throw new AssertionError("no new world");});
                        System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE menu of a new world %d took %.0f ms%n",joins,(System.nanoTime()-joined)*1e-6);
                        var create=(net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)mc.gui.screen(); create.getUiState().setName("NovaNew"+joins); create.getUiState().setSeed("nova"+joins);
                        joined=System.nanoTime(); var m=create.getClass().getDeclaredMethod("onCreate"); m.setAccessible(true); m.invoke(create);
                    } else mc.createWorldOpenFlows().openWorld("NovaMapLightLab",()->{throw new AssertionError("load failed");}); }
                case 6 -> { if(joined!=0 && mc.gui.screen()==null && mc.level!=null) { System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE join %d took %.0f ms until %.3f s%n",joins,(now-joined)*1e-6,java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime()*1e-3); if(CHUNKS>0) { clicked=joined; land.clear(); frame=now; stall=0; drawn=0; } joined=0; early=now+30_000_000L; }
                    if(clicked!=0) { int count=mc.level.getChunkSource().getLoadedChunksCount(); stall=Math.max(stall,now-frame); frame=now;
                        if(land.isEmpty() || land.getLast()[1]!=count) { land.add(new long[]{now,count}); drawn=0; } else if(drawn==0 && mc.levelRenderer.hasRenderedAllSections()) drawn=now;
                        if(now-land.getLast()[0]<4_000_000_000L || drawn==0) return;
                        var text=new StringBuilder(); for(int part:new int[]{25,50,90,100}) for(var one:land) if(one[1]*100>=(long)count*part) { text.append(String.format(java.util.Locale.ROOT,"%d%% %.0f ms, ",part,(one[0]-clicked)*1e-6)); break; }
                        System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE join chunks %d: %d of them, %sdrawn %.0f ms, longest frame %.0f ms%n",joins,count,text,(drawn-clicked)*1e-6,stall*1e-6); clicked=0; shot(mc,"land-"+joins); }
                    if(early!=0 && now>early) { early=0; if(MEASURE) shot(mc,"first-"+joins); }
                    if(now<next) return; next=now+45_000_000L; var screen=mc.gui.screen();
                    if(MEASURE && screen!=null) return;
                    if(MEASURE && joins<3) { if(++retries<60) return; retries=0; if(joins==1) { helpers.forEach((k,v)->System.out.println("NOVA_HELPER "+v+" "+k)); var all=pipelines(); all.removeAll(known); for(var p:all) System.out.println("NOVA_PIPELINE "+p); } mc.disconnectWithProgressScreen(); mc.gui.setScreen(new TitleScreen()); step=5; next=System.nanoTime()+1_500_000_000L; return; }
                    if(screen==null && mc.level!=null) { System.out.println("NOVA_SMOKE in the world, "+number+" pictures of the loading screen in front of it"); shot(mc,"world"); step++; next=now+500_000_000L; }
                    else if(mc.level!=null && number<8) { System.out.println("NOVA_SHOT world-"+number+" "+screen.getClass().getSimpleName()); shot(mc,"world-"+number++); } }
                case 20 -> { if(now<next) return; before=trace("NovaMapLightLab"); list(mc); step++; next=now+4_000_000_000L; }
                case 21 -> { select(mc,"NovaMapLightLab"); if(now<next) return; expect("the world under the mouse is there",servers()==1); mc.gui.setScreen(new TitleScreen()); step++; next=now+8_000_000_000L; }
                case 22 -> { if(now<next) return; expect("nobody wanted it, no server",servers()==0); expect("its files are as before",before.equals(trace("NovaMapLightLab"))); fresh(mc,"NovaNew1"); step++; next=now+4_000_000_000L; }
                case 23 -> { if(now<next) return; expect("the new world is there",servers()==1 && java.nio.file.Files.exists(save("NovaNew1"))); mc.gui.setScreen(new TitleScreen()); step++; next=now+8_000_000_000L; }
                case 24 -> { if(now<next) return; expect("nobody wanted it, no folder",servers()==0 && !java.nio.file.Files.exists(save("NovaNew1"))); fresh(mc,"NovaNew1"); step++; next=now+3_000_000_000L; }
                case 25 -> { if(now<next) return; ((net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)mc.gui.screen()).getUiState().setSeed("other"); step++; next=now+4_000_000_000L; }
                case 26 -> { if(now<next) return; expect("another seed, another server",servers()==1 && java.nio.file.Files.exists(save("NovaNew1"))); var create=(net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)mc.gui.screen();
                    create.getUiState().setName("NovaNew2"); create.getUiState().setDifficulty(net.minecraft.world.Difficulty.HARD); create.getUiState().setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
                    var m=create.getClass().getDeclaredMethod("onCreate"); m.setAccessible(true); m.invoke(create); step++; next=now+6_000_000_000L; }
                case 27 -> { if(now<next || mc.gui.screen()!=null || mc.level==null) return; var server=mc.getSingleplayerServer(); var data=server.getWorldData();
                    expect("last words count: "+data.getLevelName()+" "+data.getDifficulty()+" "+data.getGameType()+" seed "+server.overworld().getSeed(),data.getLevelName().equals("NovaNew2") && data.getDifficulty()==net.minecraft.world.Difficulty.HARD && mc.gameMode.getPlayerMode()==net.minecraft.world.level.GameType.CREATIVE && server.overworld().getSeed()=="other".hashCode());
                    expect("only one folder",java.nio.file.Files.exists(save("NovaNew2")) && !java.nio.file.Files.exists(save("NovaNew1")) && !java.nio.file.Files.exists(save("NovaNew2").resolve("nova-ahead.txt")));
                    put=mc.player.blockPosition().above(3); var at=put; server.submit(()->server.overworld().setBlockAndUpdate(at,net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK.defaultBlockState())).join();
                    mc.disconnectWithProgressScreen(); list(mc); step=40; next=System.nanoTime()+4_000_000_000L; }
                case 40 -> { select(mc,"NovaNew2"); if(now<next) return; expect("the world just made is there again",servers()==1); mc.createWorldOpenFlows().openWorld("NovaNew2",()->{throw new AssertionError("load failed");}); step++; next=System.nanoTime()+3_000_000_000L; }
                case 41 -> { if(now<next || mc.gui.screen()!=null || mc.level==null) return; expect("what the player built is still there",mc.level.getBlockState(put).is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK)); mc.disconnectWithProgressScreen(); list(mc); step=28; next=System.nanoTime()+4_000_000_000L; }
                case 28 -> { select(mc,"NovaNew2"); if(now<next) return; expect("the world just made is there again",servers()==1); try(var access=mc.getLevelSource().validateAndCreateAccess("NovaNew2")) { access.deleteLevel(); }
                    expect("it can be deleted",servers()==0 && !java.nio.file.Files.exists(save("NovaNew2").resolve("level.dat"))); mc.gui.setScreen(new TitleScreen()); step++; next=now+1_000_000_000L; }
                case 29 -> { if(now<next) return; fresh(mc,"NovaNew3"); step++; next=now+4_000_000_000L; }
                case 30 -> { if(now<next) return; expect("the game ends with a world ahead",servers()==1); step=7; }
                default -> { if(now<next) return; if(captures.get()<requested) { next=now+200_000_000L; if(++retries>50) throw new AssertionError("missing screenshots"); return; }
                    images.entrySet().parallelStream().forEach(e->{ try(var p=e.getValue()) { p.writeToFile(new java.io.File(mc.gameDirectory,"screenshots/"+e.getKey())); } catch(Exception ex) { throw new RuntimeException(ex); } });
                    System.out.println("NOVA_SMOKE PASS"); done=true; mc.stop(); }
            }
        }
    }
}

'@ | Set-Content "$game\StandaloneSmoke.java" -Encoding ascii
& "$jdk\javac.exe" --release 25 -proc:none -cp (($paths + $mod) -join ';') -d $classes "$game\StandaloneSmoke.java"
if ($LASTEXITCODE) { throw 'Smoke test compilation failed' }
if ($CompileOnly) { Write-Host 'Compiled isolated smoke test.'; return }
if (!(Test-Path -LiteralPath $mod -PathType Leaf)) { throw "Missing local UI jar $mod" }
'127.0.0.1 localhost' | Set-Content "$game\hosts.local" -Encoding ascii
$variant = $Tag
$arguments = @(
    "-Dnova.smoke.theme=$variant", $(if($Keep){'-Dnova.window=keep'}else{'-Dnova.window=large'}), "-Dnova.smoke.measure=$($Measure -or $Quick)", "-Dnova.smoke.world=$World", "-Dnova.smoke.new=$New", "-Dnova.smoke.quick=$Quick", "-Dnova.smoke.changes=$Changes", "-Dnova.smoke.chunks=$Chunks", "-Dnova.smoke.look=$($Look.ToString([Globalization.CultureInfo]::InvariantCulture))",
    '-Dnova.updates.site=http://127.0.0.1:1/site', '-Dnova.updates.api=http://127.0.0.1:1/api',
    "-Xmx$Heap", $(if($Measure){"-Xlog:gc,safepoint,class+load:file=pauses.log:uptime"}else{"-Dnova.smoke.quiet=true"}), '-Xss1M', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED',
    '--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED', '-Djava.awt.headless=true',
    '-Duser.home=home', "-Djava.io.tmpdir=$game\tmp", "-Djdk.net.hosts.file=$game\hosts.local",
    "-Djava.library.path=$game\natives", "-Djna.tmpdir=$game\tmp",
    "-Dorg.lwjgl.system.SharedLibraryExtractPath=$game\natives", "-Dio.netty.native.workdir=$game\tmp",
    '-cp', ((@($classes) + $paths) -join ';'), 'test.novasmoke.StandaloneSmoke',
    '--gameDir', $game, '--assetsDir', "$base\assets", '--assetIndex', $version.assetIndex.id,
    '--username', 'NovaSmoke', '--accessToken', '0', '--offlineDeveloperMode',
    '--disableMultiplayer', '--disableChat', '--version', '26.3', '--width', $Width, '--height', $Height
)
$lines = $arguments | ForEach-Object { '"' + $_.ToString().Replace('\','/') + '"' }
[IO.File]::WriteAllLines("$game\launch.args", [string[]]$lines, [Text.UTF8Encoding]::new($false))
$out = "$game\stdout.log"
$err = "$game\stderr.log"
$configDir = Join-Path $game 'config'
[IO.Directory]::CreateDirectory($configDir) | Out-Null
$appearance = Join-Path $configDir 'nova-visuals.properties'
$hud = Join-Path $configDir 'nova-visuals-hud.properties'
$options = Join-Path $game 'options.txt'
$original = @{}
$clean = { Get-ChildItem "$game\saves" -Directory -Filter "NovaNew?" -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force }
& $clean
foreach ($path in $appearance,$hud,$options) {
    if ([IO.File]::Exists($path)) { $original[$path] = [IO.File]::ReadAllBytes($path) }
}
try {
    $props=Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\config\nova-visuals-hud.properties"
    $props | Set-Content -LiteralPath $hud -Encoding ascii

    $theme = $Light.IsPresent.ToString().ToLowerInvariant()
    'size=94',"accent=$Accent","light=$theme" | Set-Content -LiteralPath $appearance -Encoding ascii
    @(
        'version:5023', 'graphicsPreset:"custom"', 'onboardAccessibility:false', 'fullscreen:false', 'pauseOnLostFocus:false'
        'inactivityFpsLimit:"minimized"', "renderDistance:$(if($Chunks){$Chunks}else{8})"
        'tutorialStep:none', 'soundCategory_master:0.0','soundCategory_music:0.0','soundCategory_record:0.0','soundCategory_ambient:0.0', 'maxFps:260', 'enableVsync:false', "guiScale:$GuiScale"
        "simulationDistance:$(if($Chunks){$Chunks}else{5})"; 'menuBackgroundBlurriness:0'
    ) | Set-Content "$game\options.txt" -Encoding ascii
    if (Test-Path "$game\config\nova-visuals-update") { Remove-Item "$game\config\nova-visuals-update" -Recurse }
    $process = Start-Process -FilePath $java -ArgumentList '@launch.args' -WorkingDirectory $game -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null = $process.Handle # Without this the exit code stays empty.
    if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
        $process.Kill()
        $process.WaitForExit()
        throw "Smoke test exceeded $TimeoutSeconds seconds"
    }
    $process.WaitForExit()
    Get-Content -LiteralPath $out | Select-String 'NOVA_|Nova Visuals\]' | ForEach-Object { Write-Host $_.Line }
    if ($process.ExitCode -ne 0 -or !(Select-String -LiteralPath $out -SimpleMatch 'NOVA_SMOKE PASS' -Quiet)) {
        throw "Start check failed. Logs in $game"
    }
} finally {
    & $clean
    foreach ($path in $appearance,$hud,$options) {
        if ($original.ContainsKey($path)) { [IO.File]::WriteAllBytes($path,$original[$path]) }
        elseif ([IO.File]::Exists($path)) { Remove-Item -LiteralPath $path }
    }
}



