# Watermark, Notifications, Crosshair, Smooth UI, Time & Weather and the Hands tabs: screenshots and long frames.
param(
    [string]$Tag='pack',
    [string]$Jar='',
    [int]$Port=8791,
    [int]$View=10,
    [switch]$Light,
    [int]$GuiScale = 2,
    [int]$TimeoutSeconds = 200
)
$Width=1920; $Height=1009; $Heap='3G'
$ErrorActionPreference = 'Stop'
$base = Join-Path $env:APPDATA 'NOVA Utilities\minecraft'
$lib = Join-Path $base 'libraries'
$game = Join-Path $PSScriptRoot 'arena-fabric'
$classes = Join-Path $PSScriptRoot 'check-classes'
$deps = Join-Path $PSScriptRoot 'enemy-compile'
$mod = if($Jar){(Resolve-Path $Jar).Path}else{Join-Path (Split-Path $PSScriptRoot) "nova-visuals-$((Get-Content (Join-Path $PSScriptRoot '../../src/main/resources/fabric.mod.json') -Raw | ConvertFrom-Json).version).jar"}
$jdk = (Get-Item "$env:USERPROFILE\.cache\codex-runtimes\language-servers\java-*\extension\jre\25*\bin" | Select-Object -First 1).FullName
$java = (Get-Item "$base\runtimes\java-25\*\bin\java.exe" | Select-Object -First 1).FullName
$version = Get-Content "$base\versions\26.3\26.3.json" -Raw | ConvertFrom-Json
$client = "$base\versions\26.3\26.3.jar"
$loader = "$lib\net\fabricmc\fabric-loader\0.20.1\fabric-loader-0.20.1.jar"
$mixin = "$lib\net\fabricmc\sponge-mixin\0.17.5+mixin.0.8.7\sponge-mixin-0.17.5+mixin.0.8.7.jar"
$paths = @($loader,$mixin,$client)
$paths += Get-ChildItem "$lib\org\ow2\asm" -Recurse -Filter '*-9.10.1.jar' | ForEach-Object FullName
[IO.Directory]::CreateDirectory("$game/mods") | Out-Null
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

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import static org.lwjgl.sdl.SDLScancode.*;
import net.minecraft.client.input.MouseButtonInfo;
import java.util.Properties;
import net.minecraft.world.level.GameType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import java.util.concurrent.CountDownLatch;

public final class StandaloneSmoke {
    public static void main(String[] args) {
        Thread clientThread = Thread.currentThread();
        Thread tester = new Thread(() -> {
            try {
                Thread.sleep(6000);
                var context = clientThread.getContextClassLoader();
                var testDir = StandaloneSmoke.class.getProtectionDomain().getCodeSource().getLocation();
                try (var tests = new java.net.URLClassLoader(new java.net.URL[]{testDir},context)) {
                    Class.forName("test.novasmoke.StandaloneSmoke$Probe",true,tests).getMethod("start").invoke(null);
                }
            } catch (Throwable ex) {
                ex.printStackTrace();
            }
        }, "Nova UI smoke");
        tester.setDaemon(true);
        tester.start();
        net.fabricmc.loader.impl.launch.knot.KnotClient.main(args);
    }

    public static final class Probe {
        public static void start() throws Exception { new Probe().poll(); }
        private volatile boolean done;
        private int step,retries,requested;
        private long next;
        private final java.util.concurrent.atomic.AtomicInteger captures=new java.util.concurrent.atomic.AtomicInteger();
        private final java.util.Map<String,com.mojang.blaze3d.platform.NativeImage> images=new java.util.concurrent.ConcurrentHashMap<>();

        private void poll() throws InterruptedException {
            while (!done) {
                Thread.sleep(2);
                Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.gui == null || mc.keyboardHandler == null) continue;
                CountDownLatch complete = new CountDownLatch(1);
                mc.execute(() -> {
                    try { check(mc); }
                    catch (Throwable failure) {
                        System.out.println("NOVA_SMOKE failed at step " + step + " " + failure);
                        failure.printStackTrace();
                        write(mc);
                        done = true;
                        mc.stop();
                    } finally { complete.countDown(); }
                });
                complete.await();
            }
        }
        private void write(Minecraft mc) {
            images.forEach((name,pixels)->{
                try(pixels) { pixels.writeToFile(new java.io.File(mc.gameDirectory,"screenshots/"+name)); }
                catch(Exception ex) { ex.printStackTrace(); }
            });
        }
        // Real length of every frame: the game asks the mouse once per frame.
        private static long last,since; private static int frames,over; private static double sum; private static final java.util.ArrayList<double[]> LONG=new java.util.ArrayList<>();
        private static volatile Thread renderer; private static final java.util.concurrent.ConcurrentLinkedQueue<StackTraceElement[]> STACKS=new java.util.concurrent.ConcurrentLinkedQueue<>();
        public static final class Hook extends net.minecraft.client.MouseHandler {
            public Hook(Minecraft mc) { super(mc); }
            @Override public void handleAccumulatedMovement() { long n=System.nanoTime(); double gap=(n-last)*1e-6;
                if(last>0) { frames++; sum+=gap; if(gap>3) { over++; LONG.add(new double[]{gap,(n-since)*1e-9}); if(gap>5) slow(gap,(n-since)*1e-9); } } STACKS.clear(); last=n; }
        }
        private static void slow(double gap,double t) {
            var own=new java.util.TreeMap<String,Integer>(); int all=0,mine=0;
            for(var st:STACKS) { all++; String nova="",top=st.length==0?"":st[0].getClassName().replaceAll(".*[.]","")+"."+st[0].getMethodName(); int depth=0;
                for(var f:st) { String c=f.getClassName(); if(c.startsWith("nova.") && !c.contains("mixin") && depth++<3) nova+=" < "+c.replaceAll(".*[.]","")+"."+f.getMethodName(); }
                if(!nova.isEmpty()) { mine++; own.merge(nova+" ["+top+"]",1,Integer::sum); } }
            var line=new StringBuilder(String.format(java.util.Locale.ROOT,"NOVA_SLOW %.1f ms @%.2f samples %d, mod %d:",gap,t,all,mine));
            own.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(gap>15?40:5).forEach(e->line.append(" MOD ").append(e.getValue()).append(e.getKey()));
            System.out.println(line);
        }
        private int retried; private long failedAt; private boolean failShot;
        private void shot(Minecraft mc,String name) {
            String image="menu-"+System.getProperty("nova.smoke.theme")+"-"+name+".png";
            requested++;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(),result->{ images.put(image,result); captures.incrementAndGet(); });
        }
        private static ClassLoader core() throws Exception { return nova.boot.Boot.mod.getClass().getClassLoader(); }
        private static Object get(String cls,String name) throws Exception { var f=Class.forName("nova.visuals."+cls,true,core()).getDeclaredField(name); f.setAccessible(true); return f.get(null); }
        private static String page() throws Exception { return String.valueOf(get("UpdateCard","page")); }
        private static double shown() throws Exception { return (double)get("UpdateCard","visible"); }
        private void wait(int ms) { next=System.nanoTime()+1_000_000L*ms; }
        private void go(int ms) { step++; wait(ms); began=System.nanoTime(); }
        private long began;
        private void within(double seconds,String what) { if((System.nanoTime()-began)*1e-9>seconds) { var t=new StringBuilder(); for(var n:new String[]{"page","before","visible","fill","age","dismissed","offered","scale","shell","parts"}) try { t.append(n+"="+get("UpdateCard",n)+" "); } catch(Exception e) { t.append(e); } for(var n:new String[]{"release","step","update","checking","problem"}) try { t.append(n+"="+get("Updater",n)+" "); } catch(Exception e) { t.append(e); } throw new AssertionError("no "+what+": "+t); } }
        private static void latest(String version) throws Exception {
            ((java.net.HttpURLConnection)java.net.URI.create(System.getProperty("nova.updates.site").replace("/site","/set/")+version).toURL().openConnection()).getResponseCode(); }
        private static void click(Minecraft mc,double x,double y,int action) throws Exception {
            for(var n:new String[]{"xpos","ypos"}) { var f=net.minecraft.client.MouseHandler.class.getDeclaredField(n); f.setAccessible(true); f.set(mc.mouseHandler,n.startsWith("x")?x:y); }
            if(action>=0) mc.mouseHandler.onButton(mc.getWindow().handle(),new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0),action);
        }
        private static void put(String cls,String name,Object value) throws Exception { var f=Class.forName("nova.visuals."+cls,true,core()).getDeclaredField(name); f.setAccessible(true); f.set(null,value); }
        private static void all(String cls,boolean on) throws Exception { var c=(boolean[])get(cls,"chips"); java.util.Arrays.fill(c,on); }
        private static Object call(Object on,String cls,String name,Class<?>[] types,Object... args) throws Exception { var m=Class.forName("nova.visuals."+cls,true,core()).getDeclaredMethod(name,types); m.setAccessible(true); return m.invoke(on,args); }
        private static Screen menu(int page) throws Exception { var s=(Screen)Class.forName("nova.visuals.NovaScreen",true,core()).getConstructor(Screen.class).newInstance((Object)null); var f=s.getClass().getDeclaredField("page"); f.setAccessible(true); f.set(s,page); return s; }
        private static int id(String name) throws Exception { return (int)get("Menu",name); }
        private static Object tracker(Minecraft mc) throws Exception { var f=mc.gui.screen().getClass().getDeclaredField("tracker"); f.setAccessible(true); return f.get(mc.gui.screen()); }
        @SuppressWarnings({"unchecked","rawtypes"})
        private static void show(Minecraft mc,String widget) throws Exception { Class w=Class.forName("nova.visuals.TrackerDialog$Widget",true,core()); call(tracker(mc),"TrackerDialog","show",new Class<?>[]{w},Enum.valueOf(w,widget)); }
        private static void tab(Minecraft mc,int tab) throws Exception { var t=tracker(mc); for(var n:new String[]{"handsTab","worldRevision"}) { var f=t.getClass().getDeclaredField(n); f.setAccessible(true); f.setInt(t,n.equals("handsTab")?tab:f.getInt(t)+1); } }
        private static void toast(String name,boolean on) throws Exception { call(null,"NotificationsHud","module",new Class<?>[]{String.class,boolean.class},name,on); }
        private static void ok(String what,boolean good) { System.out.println("NOVA_SMOKE "+(good?"ok   ":"BAD  ")+what); }
        private static void command(Minecraft mc,String... list) { var server=mc.getSingleplayerServer(); server.execute(()->{ var src=server.createCommandSourceStack().withSuppressedOutput(); for(var c:list) server.getCommands().performPrefixedCommand(src,c); }); }
        private static void attack(Minecraft mc) throws Exception { var m=Minecraft.class.getDeclaredMethod("startAttack"); m.setAccessible(true); m.invoke(mc); }
        private String phase="";
        private void mark(String name) { if(!phase.isEmpty()) { var t=new StringBuilder(String.format(java.util.Locale.ROOT,"NOVA_FRAMES %-14s mean %.2f ms, frames %d, over 3 ms %d:",phase,sum/Math.max(1,frames),frames,over)); LONG.stream().sorted((a,b)->Double.compare(b[0],a[0])).limit(4).forEach(d->t.append(String.format(java.util.Locale.ROOT," %.1f@%.2f",d[0],d[1]))); System.out.println(t); }
            phase=name; frames=over=0; sum=0; LONG.clear(); since=System.nanoTime(); }
        private void check(Minecraft mc) throws Exception {
            var focus=mc.getWindow().getClass().getDeclaredField("focused"); focus.setAccessible(true); focus.set(mc.getWindow(),true);
            if(mc.gui.overlay()!=null || System.nanoTime()<next) return;
            Screen screen=mc.gui.screen();
            switch(step) {
                case 0 -> { if(!(screen instanceof TitleScreen)) return;
                    mc.getWindow().setWindowed(1920,1009);
                    mc.createWorldOpenFlows().openWorld("NovaMapLightLab",()->{throw new AssertionError("load failed");}); go(1500); }
                case 1 -> { if(mc.level==null || mc.player==null || screen!=null) return;
                    command(mc,"time set 6000","time pause","weather clear","item replace entity @a armor.head with diamond_helmet","item replace entity @a armor.chest with diamond_chestplate","item replace entity @a hotbar.0 with diamond_sword","item replace entity @a hotbar.8 with golden_apple 5","effect clear @a");
                    mc.getSingleplayerServer().execute(()->{ var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); p.setGameMode(GameType.CREATIVE); p.getAbilities().flying=false; p.onUpdateAbilities(); mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack().withSuppressedOutput(),"fill 320 119 200 335 119 320 stone"); p.teleportTo(327.5,120,300.5); });
                    for(var c:new String[]{"WatermarkHud","NotificationsHud","CrosshairHud","SmoothUi","TimeWeather","Hands","Minimap"}) put(c,"enabled",false);
                    put("HudSettings","inventory",false); mc.options.framerateLimit().set(260); go(9000); }
                case 2 -> { var f=Minecraft.class.getDeclaredField("mouseHandler"); f.setAccessible(true); f.set(mc,new Hook(mc));
                    renderer=Thread.currentThread(); var th=new Thread(()->{ while(true) { try { Thread.sleep(1); } catch(InterruptedException e) { return; } STACKS.add(renderer.getStackTrace()); } }); th.setDaemon(true); th.start();
                    mc.player.setYRot(180); mc.player.setXRot(5); mc.player.getInventory().setSelectedSlot(0); go(1500); }
                case 3 -> { mark("off"); go(2500); }
                case 4 -> { shot(mc,"off"); all("WatermarkHud",true); mark("watermark"); put("WatermarkHud","enabled",true); go(2500); }
                case 5 -> { shot(mc,"watermark"); mark("crosshair"); put("CrosshairHud","enabled",true); go(1500); }
                // The attack indicator of the game stays under the new sight.
                case 6 -> { mc.player.resetAttackStrengthTicker(); attack(mc); go(200); }
                case 7 -> { shot(mc,"crosshair"); mark("toasts"); put("NotificationsHud","enabled",true); toast("Shatter",true); toast("Trails",false); go(700); }
                case 8 -> { shot(mc,"toasts"); command(mc,"item replace entity @a armor.chest with diamond_chestplate[damage=500]"); go(900); }
                case 9 -> { shot(mc,"armor"); go(3500); }
                case 10 -> { ok("toasts are gone",((java.util.List<?>)get("NotificationsHud","active")).isEmpty()); mark("smooth"); put("SmoothUi","enabled",true); go(400); }
                case 11 -> { mc.player.getInventory().setSelectedSlot(8); mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal("A new message slides in")); go(60); }
                case 12 -> { shot(mc,"smooth"); go(900); }
                case 13 -> { ok("the selection arrived",(float)get("SmoothUi","hotbarSlot")==8f); shot(mc,"smooth-end"); mark("sunset"); put("TimeWeather","timeMode",2); put("TimeWeather","enabled",true); go(2000); }
                case 14 -> { shot(mc,"sunset"); mark("night+rain"); put("TimeWeather","timeMode",3); put("TimeWeather","weatherMode",3); go(2500); }
                case 15 -> { shot(mc,"rain"); mark("weather off"); put("TimeWeather","enabled",false); mc.player.getInventory().setSelectedSlot(0); go(1500); }
                // Hands: every swing with an item, then a knife.
                case 16 -> { shot(mc,"day"); put("Hands","enabled",true); put("HandsPanel","swingStyle",2); mark("swing"); attack(mc); go(110); }
                case 17 -> { shot(mc,"swing"); go(900); }
                case 18 -> { shot(mc,"item"); put("HandsPanel","swingStyle",0); put("Hands","enabled",false); mark("menu hud"); mc.gui.setScreen(menu(id("HUD"))); go(1500); }
                case 19 -> { toast("Minimap",true); toast("Watermark",false); go(700); }
                case 20 -> { shot(mc,"menu-hud"); mc.gui.setScreen(menu(id("FIRST_PERSON"))); go(1500); }
                case 21 -> { shot(mc,"menu-first"); mc.gui.setScreen(menu(id("VISUALS"))); go(1500); }
                case 22 -> { shot(mc,"menu-world"); mark("dialogs"); show(mc,"WATERMARK"); go(1100); }
                case 23 -> { shot(mc,"d-watermark"); show(mc,"NOTIFICATIONS"); go(1100); }
                case 24 -> { shot(mc,"d-notifications"); show(mc,"CROSSHAIR"); go(1100); }
                case 25 -> { shot(mc,"d-crosshair"); show(mc,"SMOOTH_UI"); go(1100); }
                case 26 -> { shot(mc,"d-smooth"); show(mc,"TIME_WEATHER"); go(1100); }
                case 27 -> { shot(mc,"d-time"); mark("hands panel"); show(mc,"HANDS"); go(2000); }
                case 28 -> { shot(mc,"d-knives"); tab(mc,1); go(800); }
                case 29 -> { shot(mc,"d-position"); tab(mc,2); go(800); }
                case 30 -> { shot(mc,"d-swing"); tab(mc,3); go(800); }
                case 31 -> { shot(mc,"d-motion"); mc.gui.setScreen(null); mark("turned off"); for(var c:new String[]{"WatermarkHud","NotificationsHud","CrosshairHud","SmoothUi"}) put(c,"enabled",false); go(1500); }
                case 32 -> { shot(mc,"off-again"); ok("watermark released",get("WatermarkHud","texture")==null); ok("cards released",((java.util.List<?>)get("NotificationsHud","spare")).isEmpty()); mark(""); go(100); }
                default -> { if(captures.get()<requested) { if(++retries>35) throw new AssertionError("missing screenshots"); wait(200); return; }
                    write(mc); System.out.println("NOVA_SMOKE PASS"); done=true; mc.stop(); }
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
    "-Dnova.smoke.theme=$variant", "-Dnova.window=keep",
    "-Dnova.updates.site=http://127.0.0.1:$Port/site", "-Dnova.updates.api=http://127.0.0.1:$Port/api",
    "-Xmx$Heap", '-Xss1M', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED',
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
foreach ($path in $appearance,$hud,$options) {
    if ([IO.File]::Exists($path)) { $original[$path] = [IO.File]::ReadAllBytes($path) }
}
try {
    $props=Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\config\nova-visuals-hud.properties"
    $props | Set-Content -LiteralPath $hud -Encoding ascii

    $theme = $Light.IsPresent.ToString().ToLowerInvariant()
    'size=94',$(if ($Light){'accent=#46C1FA'}else{'accent=#FF299D'}),"light=$theme" | Set-Content -LiteralPath $appearance -Encoding ascii
    @(
        'version:5023', 'graphicsPreset:"custom"', 'onboardAccessibility:false', 'fullscreen:false', 'pauseOnLostFocus:false'
        'inactivityFpsLimit:"minimized"', "renderDistance:$View"
        'tutorialStep:none', 'soundCategory_master:0.0','soundCategory_music:0.0','soundCategory_record:0.0','soundCategory_ambient:0.0', 'maxFps:260', 'enableVsync:false', "guiScale:$GuiScale"
        if($View -gt 20) {
            # The user's own graphics settings, read-only.
            Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\options.txt" | Where-Object {
                $_ -match '^(simulationDistance|entityDistanceScaling|biomeBlendRadius|mipmapLevels|ao|renderClouds|cloudRange|cutoutLeaves|improvedTransparency|maxAnisotropyBit|textureFiltering|weatherRadius|entityShadows|vignette|menuBackgroundBlurriness|prioritizeChunkUpdates|particles|fov|chunkSectionFadeInTime):' }
        } else { 'simulationDistance:5'; 'menuBackgroundBlurriness:5' }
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
        throw "Update check failed. Logs in $game"
    }
} finally {
    foreach ($path in $appearance,$hud,$options) {
        if ($original.ContainsKey($path)) { [IO.File]::WriteAllBytes($path,$original[$path]) }
        elseif ([IO.File]::Exists($path)) { Remove-Item -LiteralPath $path }
    }
}



