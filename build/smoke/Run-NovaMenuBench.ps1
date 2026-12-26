param(
    [string]$Jdk='',
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ShortView,
    [string]$Tag='base',
    [string]$Jar='',
    [string]$Scenes='idle,cursor,tabs,dialogs,sliders,toggles,theme',
    [int]$Seconds=5,
    [int]$Load=9000,
    [int]$View=10,
    [string]$Heap='3G',
    [switch]$Jfr,
    [switch]$Profile,
    [switch]$Freeze,
    [switch]$Mid,
    [switch]$Dense,
    [int]$Width = 1920,
    [int]$Height = 1009,
    [int]$GuiScale = 2,
    [int]$TimeoutSeconds = 400
)
$ErrorActionPreference = 'Stop'
$base = Join-Path $env:APPDATA 'NOVA Utilities\minecraft'
$lib = Join-Path $base 'libraries'
$game = Join-Path $PSScriptRoot 'arena-fabric'
$classes = Join-Path $PSScriptRoot 'menu-classes'
$deps = Join-Path $PSScriptRoot 'enemy-compile'
$mod = if($Jar){(Resolve-Path $Jar).Path}else{Join-Path (Split-Path $PSScriptRoot) "nova-visuals-$((Get-Content (Join-Path $PSScriptRoot '../../src/main/resources/fabric.mod.json') -Raw | ConvertFrom-Json).version).jar"}
$jdk = if($Jdk){Join-Path $Jdk "bin"}else{(Get-Item "$env:USERPROFILE\.cache\codex-runtimes\language-servers\java-*\extension\jre\25*\bin" | Select-Object -First 1).FullName}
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

        private void poll() throws InterruptedException {
            while (!done) {
                Thread.sleep(2);
                Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.gui == null || mc.keyboardHandler == null) continue;
                CountDownLatch complete = new CountDownLatch(1);
                mc.execute(() -> {
                    try {
                        check(mc);
                    } catch (Throwable failure) {
                        System.out.println("NOVA_SMOKE failed at step " + step + " " + failure);
                        failure.printStackTrace();
                        images.forEach((name,pixels)->{
                            try{pixels.writeToFile(new java.io.File(mc.gameDirectory,"screenshots/"+name));}
                            catch(Exception ex){ex.printStackTrace();}
                        });
                        done = true;
                        mc.stop();
                    } finally {
                        complete.countDown();
                    }
                });
                complete.await();
            }
        }

        private final java.util.Map<String,com.mojang.blaze3d.platform.NativeImage> images=new java.util.concurrent.ConcurrentHashMap<>();
        private void shot(Minecraft mc,String name) {
            String image="minimap-"+System.getProperty("nova.smoke.theme")+"-"+name+".png";
            requested++;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(),result->{
                images.put(image,result);
                captures.incrementAndGet();
            });
        }

        private static double cx,cy;
        private static Runnable frameHook;
        public static final class Cursor extends net.minecraft.client.MouseHandler {
            public Cursor(Minecraft mc) { super(mc); }
            @Override public void handleAccumulatedMovement() { if(frameHook!=null) frameHook.run(); }
            @Override public double getScaledXPos(com.mojang.blaze3d.platform.Window w) { return cx; }
            @Override public double getScaledYPos(com.mojang.blaze3d.platform.Window w) { return cy; }
            @Override public double xpos() { return cx*2; }
            @Override public double ypos() { return cy*2; }
        }
        private static Object call(String cls,Object target,String name,Object... args) throws Exception {
            for(var m:Class.forName("nova.visuals."+cls).getDeclaredMethods())
                if(m.getName().equals(name) && m.getParameterCount()==args.length) { m.setAccessible(true); return m.invoke(target,args); }
            throw new NoSuchMethodException(name);
        }
        private static Object get(Object o,String name) throws Exception {
            var f=o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
        private static double num(Object v) { return ((Number)v).doubleValue(); }
        private Screen menu;
        private void at(double px,double py) throws Exception {
            cx=num(get(menu,"x"))+px*num(get(menu,"w"))/W; cy=num(get(menu,"y"))+py*num(get(menu,"h"))/H; }
        private static double W=2150,H=1400;
        private static MouseButtonEvent ev() { return new MouseButtonEvent(cx,cy,new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,0)); }
        private void down() { menu.mouseClicked(ev(),false); }
        private void up() { menu.mouseReleased(ev()); }
        private void drag() { menu.mouseDragged(ev(),0,0); }
        private void press(int key) { menu.keyPressed(new KeyEvent(key,0,0)); }
        private interface Act { void run() throws Exception; }
        private record Event(double t,Act act) {}
        private final java.util.ArrayDeque<Event> script=new java.util.ArrayDeque<>();
        private double clock;
        private void then(double wait,Act act) { clock+=wait; script.add(new Event(clock,act)); }
        private void sweep(double seconds,double[][] points) {
            int n=(int)(seconds/.004);
            for(int i=0;i<=n;i++) {
                double u=(points.length-1.)*i/n; int k=Math.min(points.length-2,(int)u); double f=u-k;
                double x=points[k][0]+(points[k+1][0]-points[k][0])*f,y=points[k][1]+(points[k+1][1]-points[k][1])*f;
                then(i==0?0:seconds/n,()->at(x,y));
            }
        }
        private static final int VISUAL=((Number)value("Menu","VISUALS")).intValue(),HUD=((Number)value("Menu","HUD")).intValue(),
            COMBAT=((Number)value("Menu","COMBAT")).intValue(),PLAYERS=((Number)value("Menu","PLAYERS")).intValue(),
            FIRST=((Number)value("Menu","FIRST_PERSON")).intValue(),STUDIO=((Number)value("Menu","STUDIO")).intValue(),SETTINGS=((Number)value("Menu","SETTINGS")).intValue();
        private static Object value(String cls,String name) {
            try { return ((java.lang.reflect.Field)field(cls,name)).get(null); } catch(Exception e) { throw new RuntimeException(e); } }
        private static int menuInt(String name,Object... a) { try { return ((Number)call("Menu",null,name,a)).intValue(); } catch(Exception e) { throw new RuntimeException(e); } }
        private static int link(int page) { return menuInt("pageLink",page); }
        private double[] linkPoint(int l) { try { var r=(java.awt.Rectangle)call("Menu",null,"linkBounds",l); return new double[]{r.x+r.width*.5,r.y+r.height*.5}; } catch(Exception e) { throw new RuntimeException(e); } }
        private void page(double wait,int page) { then(wait,()->{ var q=linkPoint(link(page)); at(q[0],q[1]); }); then(.012,this::down); then(.05,this::up); }
        private double[] gear(int i) { return new double[]{menuInt("actionX",i)+num(value("Menu","GEARS_W"))/2,menuInt("cellY",i)+num(value("Menu","ACTION_Y"))}; }
        private double[] toggle(int i) { return new double[]{menuInt("switchX",i),menuInt("cellY",i)+num(value("Menu","SWITCH_Y"))}; }
        private void tile(double wait,int i) { then(wait,()->{ var s=get(menu,"studio"); double tile=num(value("Studio","TILE_W"));
            at(num(call("Studio",s,"dockX"))+i*(tile+num(value("Studio","TILE_GAP")))+tile/2,num(value("Studio","DOCK_Y"))+num(value("Studio","TILES_Y"))+30); }); then(.012,this::down); then(.05,this::up); }
        private void click(double wait,double[] q) { then(wait,()->at(q[0],q[1])); then(.012,this::down); then(.05,this::up); }
        private void gridSweep(int page) {
            int n=menuInt("rowCount",page); var pts=new java.util.ArrayList<double[]>();
            for(int i=0;i<n;i++) { pts.add(toggle(i)); pts.add(gear(i)); }
            sweep(.09*pts.size(),pts.toArray(double[][]::new));
        }
        private void sideSweep() {
            var pts=new java.util.ArrayList<double[]>();
            for(int k=0;k<2;k++) for(int i=0;i<(int)num(value("Menu","LINK_COUNT"));i++) pts.add(linkPoint(k==0?i:(int)num(value("Menu","LINK_COUNT"))-1-i));
            sweep(.05*pts.size(),pts.toArray(double[][]::new));
        }
        private void inDialog(double u,double v) throws Exception {
            var d=get(menu,"tracker"); double z=num(call("TrackerDialog",d,"zoom"));
            at(num(call("TrackerDialog",d,"left"))+u*num(call("TrackerDialog",d,"width"))*z,num(call("TrackerDialog",d,"top"))+v*num(call("TrackerDialog",d,"height"))*z);
        }
        private void dialog(int page,int row) {
            click(.1,gear(row));
            then(.35,()->{});
            for(int i=0;i<=260;i++) { double u=.05+.9*Math.abs((i/20.)%2-1),v=.05+.9*i/260.; then(.004,()->inDialog(u,v)); }
            then(.05,this::esc); then(.2,()->{});
        }
        private void snap(double wait,String label) { then(wait,()->shot(Minecraft.getInstance(),label)); }
        private void esc() throws Exception { boolean open=false;
            for(var d:new String[]{"tracker","keyboard","picker"}) open|=(Boolean)get(get(menu,d),"open");
            open|=(Boolean)get(get(menu,"search"),"focused");
            if(open) press(SDL_SCANCODE_ESCAPE); else System.out.println("NOVA_SMOKE nothing to close at "+(System.nanoTime()-sceneStart)*1e-9); }
        private void shots(String mode,int[] pages) {
            for(int p:pages) {
                page(.1,p); then(.1,()->at(1200,1390)); snap(1.1,mode+"-page"+p);
                int n=p==VISUAL||p==PLAYERS||p==FIRST||p==HUD||p==COMBAT?menuInt("rowCount",p):0;
                for(int i=0;i<n;i++) {
                    if(i==0) { double[] q=gear(0); then(.05,()->at(q[0],q[1])); snap(.4,mode+"-hover"+p); }
                    click(.1,gear(i)); snap(.9,mode+"-dialog"+p+"-"+i); then(.05,this::esc); then(.45,()->{});
                }
            }
            page(.1,SETTINGS); then(1,()->{}); click(.1,gear(1)); snap(.8,mode+"-picker"); then(.05,this::esc); then(.5,()->{});
            then(.1,()->{ var pal=call("MenuTextures",get(menu,"textures"),"palette",mode.equals("light")); var b=(java.awt.geom.RectangularShape)get(pal,"shortcutBounds");
                at(b.getCenterX(),num(value("Menu","SHORTCUT_TOP"))+b.getCenterY()); });
            snap(.4,mode+"-shortcut"); then(.05,this::down); then(.05,this::up); then(.05,()->at(1200,1390)); snap(1,mode+"-keyboard"); then(.05,this::esc); then(.6,()->{});
            snap(.2,mode+"-shortcutback");
            page(.1,VISUAL); then(.1,()->at(1200,1390)); then(1,()->{}); then(.1,()->{ double[] q=gear(0); at(q[0],q[1]-70); }); snap(2.4,mode+"-hint");
            then(.1,()->at(200,168)); then(.05,this::down); then(.05,this::up); then(.3,()->call("MenuSearch",get(menu,"search"),"insert","pa",System.nanoTime())); snap(.8,mode+"-search");
            then(.05,this::esc); then(.5,()->{});
        }
        private String phaseShot; private java.util.Properties before;
        private static java.util.Properties saved() throws Exception { var p=new java.util.Properties();
            for(var f:new String[]{"nova-visuals-hud.properties","nova-visuals.properties"}) try(var in=java.nio.file.Files.newInputStream(Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(f))) { p.load(in); } return p; }
        private void compare(String label) throws Exception { var now=saved(); var out=new StringBuilder();
            for(var k:new java.util.TreeSet<>(now.stringPropertyNames())) if(!now.getProperty(k).equals(before.getProperty(k))) out.append(' ').append(k).append('=').append(before.getProperty(k)).append("->").append(now.getProperty(k));
            System.out.println("NOVA_SMOKE saved "+label+":"+out); before=now; }
        private void play(String name) {
            script.clear(); clock=.1;
            // The menu restores the player's last dialog. Start every scene from a bare page.
            then(0,()->{ for(var d:new String[]{"tracker","keyboard","picker"}) { var o=get(menu,d);
                if((Boolean)get(o,"open")) call(o.getClass().getSimpleName(),o,"hide"); } });
            clock=.7;
            switch(name) {
                case "notch" -> {
                    page(0,HUD);
                    double[] theme={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for (var mode:new String[]{"dark","light"}) {
                        click(.95,gear(7));
                        snap(1.3,mode+"-notch");
                        for (int i=0;i<2;i++) {
                            then(.25,()->inDialog(.25,446./844));
                            then(.03,this::down);
                            then(.05,this::up);
                            snap(.8,mode+(i==0?"-regular":"-restored"));
                        }
                        for (int i=0;i<2;i++) {
                            then(.25,()->inDialog(.81,446./844));
                            then(.03,this::down);
                            then(.05,this::up);
                            snap(.85,mode+(i==0?"-compact":"-expanded"));
                        }
                        then(.1,this::esc);
                        click(.6,theme);
                    }
                    then(1,()->{});
                }
                case "idle" -> { page(0,VISUAL); then(3,()->{}); }
                // The empty studio, with demonic wings, and with every cosmetic at once.
                case "studio","studiowings","studiofull" -> {
                    then(0,()->{ for(var c:new String[]{"Trails","Auras","JumpPulse","Wings","Hands"}) put(c,"enabled",name.equals("studiofull") || c.equals("Wings") && name.equals("studiowings"));
                        put("Wings","style",1); put("Studio","pose",0); put("Studio","spin",false); });
                    page(0,((Number)value("Menu","STUDIO")).intValue()); then(5,()->{});
                }
                case "cursor" -> { for(int p:new int[]{VISUAL,HUD,PLAYERS,FIRST,COMBAT}) { page(0,p); then(.7,()->{}); gridSweep(p); sideSweep(); } }
                case "tabs" -> { for(int k=0;k<4;k++) for(int p:new int[]{VISUAL,PLAYERS,FIRST,COMBAT,HUD,SETTINGS}) page(.28,p); }
                case "dialogs" -> {
                    page(0,VISUAL); then(.7,()->{}); for(int i=0;i<3;i++) dialog(VISUAL,i);
                    for(int p:new int[]{HUD,PLAYERS,FIRST,COMBAT}) { page(.1,p); then(.7,()->{}); for(int i=0;i<menuInt("rowCount",p);i++) dialog(p,i); }
                    click(.1,gear(0)); then(.5,()->{});
                }
                case "sliders" -> {
                    page(0,HUD); then(.7,()->{}); click(.1,gear(3)); then(.4,()->{});
                    for(double v:new double[]{.225,.4}) {
                        then(.05,()->inDialog(.8,v)); then(.01,this::down);
                        for(int i=0;i<=200;i++) { double u=.72+.12*Math.sin(i*.06); then(.004,()->{ inDialog(u,v); drag(); }); }
                        then(.01,this::up);
                    }
                    then(.05,this::esc); then(.3,()->{});
                    page(.1,SETTINGS); then(.8,()->{});
                    for(int c=2;c<4;c++) { int cell=c; double[] q=gear(c); then(.05,()->at(q[0],q[1])); then(.01,this::down);
                        for(int i=0;i<=200;i++) { double u=70*Math.sin(i*.06); then(.004,()->{ at(q[0]+u,q[1]); drag(); }); }
                        then(.01,()->{ at(q[0]+(cell==2?86:86),q[1]); drag(); }); then(.01,this::up); }
                }
                case "toggles" -> {
                    for(int p:new int[]{HUD,PLAYERS,FIRST}) { page(.1,p); then(.7,()->{});
                        for(int k=0;k<2;k++) for(int i=0;i<menuInt("rowCount",p);i++) click(.12,toggle(i)); then(.6,()->{}); }
                }
                case "stars" -> { page(0,COMBAT); then(.9,()->System.out.println("NOVA_SMOKE stars before "+((java.lang.reflect.Field)field("Constellations","enabled")).get(null)));
                    snap(.1,"card"); click(.1,toggle(1)); then(.6,()->System.out.println("NOVA_SMOKE stars after "+((java.lang.reflect.Field)field("Constellations","enabled")).get(null)));
                    click(.1,gear(1)); for(int i=0;i<4;i++) { int k=i; then(.05,()->inDialog(.19+.31*Math.min(k,2),.25)); snap(1.6,"panel-"+i); }
                    then(.05,this::esc); then(.4,()->{}); }
                case "shatter" -> { page(0,COMBAT); then(.9,()->System.out.println("NOVA_SMOKE shatter before "+((java.lang.reflect.Field)field("Shatter","enabled")).get(null)));
                    snap(.1,"card"); click(.1,toggle(2)); then(.6,()->System.out.println("NOVA_SMOKE shatter after "+((java.lang.reflect.Field)field("Shatter","enabled")).get(null)));
                    click(.1,gear(2)); for(int i=0;i<3;i++) { int k=i; then(.05,()->inDialog(.19+.31*k,.25)); snap(1.6,"panel-"+i); snap(1.2,"panel-"+i+"b"); snap(.5,"panel-"+i+"c"); }
                    then(.05,this::esc); then(.4,()->{}); }
                case "aura" -> { page(0,STUDIO); then(.9,()->{}); tile(.1,1); snap(1.8,"aura"); }
                case "pearl" -> { page(0,COMBAT); then(.9,()->System.out.println("NOVA_SMOKE pearl before "+((java.lang.reflect.Field)field("PearlHelper","enabled")).get(null)));
                    snap(.1,"card"); click(.1,toggle(3)); then(.6,()->System.out.println("NOVA_SMOKE pearl after "+((java.lang.reflect.Field)field("PearlHelper","enabled")).get(null)));
                    click(.1,gear(3)); for(int i=0;i<3;i++) { int k=i; then(.05,()->inDialog(.19+.31*k,.25)); snap(1.6,"panel-"+i); snap(1.1,"panel-"+i+"b"); }
                    then(.05,()->{ var d=get(menu,"tracker"); var c=Class.forName("nova.visuals.PearlHelper"); var y=c.getDeclaredField("COLORS"); y.setAccessible(true);
                        inDialog(617./760,y.getInt(null)/num(call("TrackerDialog",d,"height"))); }); then(.012,this::down); then(.05,this::up);
                    then(.3,()->System.out.println("NOVA_SMOKE pearl color "+((java.lang.reflect.Field)field("PearlHelper","custom")).get(null))); snap(1.6,"rgb"); snap(1.1,"rgbb");
                    then(.05,this::esc); then(.4,()->{}); }
                case "theme" -> { page(0,VISUAL); then(.8,()->{}); double[] q={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for(int k=0;k<4;k++) { then(.2,()->at(1200,800)); click(.2,q); then(.75,()->{}); } }
                case "shots" -> { then(0,()->call("HudSettings",null,"menuOpacity",100));
                    int[] all={((Number)value("Menu","HOME")).intValue(),((Number)value("Menu","PLAYER")).intValue(),VISUAL,PLAYERS,FIRST,HUD,COMBAT,SETTINGS};
                    shots("dark",all); double[] q={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))}; click(.2,q); then(1.2,()->{});
                    shots("light",new int[]{all[0],VISUAL,HUD,SETTINGS}); click(.2,q); then(1.2,()->{}); }
                case "knife" -> { page(0,STUDIO); then(.9,()->{}); tile(.1,4); then(4,()->{ phaseShot="knife-front"; });
                    then(8,()->{ ((java.lang.reflect.Field)field("KnifeGallery","yaw")).setFloat(null,2.6f); phaseShot="knife-back"; }); then(8,()->((java.lang.reflect.Field)field("KnifeGallery","yaw")).setFloat(null,0)); then(.1,this::esc); }
                case "saved" -> { page(0,HUD); then(.8,()->{ before=saved(); });
                    for(int i=0;i<menuInt("rowCount",HUD);i++) { click(.1,toggle(i)); then(.8,()->compare("toggle")); }
                    for(int i=0;i<menuInt("rowCount",HUD);i++) click(.12,toggle(i)); then(.8,()->compare("restored"));
                    page(.1,SETTINGS); then(.8,()->{}); double[] q=gear(3); then(.05,()->at(q[0],q[1])); then(.01,this::down);
                    for(int i=0;i<=100;i++) { double u=60*Math.sin(i*.05); then(.004,()->{ at(q[0]+u,q[1]); drag(); }); } then(.01,this::up); then(.8,()->compare("slider")); }
                case "open" -> { for(int k=0;k<4;k++) { then(.4,()->menu.onClose()); then(.6,()->Minecraft.getInstance().gui.setScreen(menu=create())); } then(.6,()->{}); }
            }
            then(.4,()->{});
        }
        private static Screen create() throws Exception { return (Screen)Class.forName("nova.visuals.NovaScreen").getConstructor(Screen.class).newInstance((Object)null); }
        private long sceneStart,lastHook; private boolean playing; private String playName;
        private final java.util.ArrayList<double[]> gaps=new java.util.ArrayList<>();
        // Long frames only: what the render thread was doing after its first 2.5 ms.
        private static final boolean PROFILE=Boolean.getBoolean("nova.profile");
        private static volatile long hookTime; private static volatile Thread renderThread;
        private record Sample(long frame,StackTraceElement[] stack) {}
        private static final java.util.concurrent.ConcurrentLinkedQueue<Sample> samples=new java.util.concurrent.ConcurrentLinkedQueue<>();
        private static void sampler() {
            long last=0;
            while(true) {
                long f=hookTime,now=System.nanoTime();
                if(f==0) { try { Thread.sleep(5); } catch(InterruptedException e) { return; } continue; }
                if(now-f>2_500_000L && now-last>200_000L) { last=now; var st=renderThread.getStackTrace(); if(hookTime==f) samples.add(new Sample(f,st)); }
                else Thread.onSpinWait();
            }
        }
        private static long gcTime() { long n=0; for(var b:java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) if(b.getCollectionTime()>0) n+=b.getCollectionTime(); return n; }
        private long lastGc;
        private static String brief(StackTraceElement[] st) {
            var b=new StringBuilder(); int n=0;
            for(int i=0;i<st.length && n<9;i++) { String c=st[i].getClassName(); boolean own=c.startsWith("nova.");
                if(i<3 || own || n<6) { b.append(c.substring(c.lastIndexOf('.')+1)).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber()).append(" < "); n++; } }
            return b.toString();
        }
        private void frame() {
            if(!playing) return;
            long now=System.nanoTime(); double t=(now-sceneStart)*1e-9;
            if(PROFILE && renderThread==null) { renderThread=Thread.currentThread(); var th=new Thread(()->sampler(),"sampler"); th.setDaemon(true); th.start(); }
            long gc=PROFILE?gcTime():0;
            if(lastHook!=0 && t>.65) gaps.add(new double[]{(now-lastHook)*1e-6,t,gc-lastGc,lastHook});
            lastHook=now; lastGc=gc; if(PROFILE) hookTime=now;
            double phase=(System.nanoTime()%6_283_185_307L)*1e-9;
            if(phaseShot!=null && phase>1 && phase<1.02) { try { var a=((java.lang.reflect.Field)field("Hands","assets")).get(null); System.out.println("NOVA_SMOKE "+phaseShot+" maps "+get(a,"uploaded")+" phase "+phase); } catch(Exception e) { e.printStackTrace(); }
                shot(Minecraft.getInstance(),phaseShot); phaseShot=null; }
            try { while(!script.isEmpty() && script.peek().t<=t) script.poll().act.run(); }
            catch(Exception e) { e.printStackTrace(); playing=false; done=true; Minecraft.getInstance().stop(); }
            if(script.isEmpty()) playing=false;
        }
        private void waitStep(int ms) {step++;next=System.nanoTime()+1_000_000L*ms;}
        private long start,prev;
        private jdk.jfr.Recording recording;
        private final java.util.ArrayList<Long> times=new java.util.ArrayList<>();
        private double frames;
        private int count;
        private void measure(Minecraft mc,String name){
            times.sort(Long::compare);
            System.out.printf("NOVA_SMOKE %s FPS %.1f p50 %.3f p95 %.3f p99 %.3f ms samples %d%n",name,frames/count,times.get(times.size()/2)*1e-6,times.get(times.size()*95/100)*1e-6,times.get(times.size()*99/100)*1e-6,times.size());
            frames=0;count=0;times.clear();
        }
        private static Object field(String cls,String name) throws Exception {
            var f=Class.forName("nova.visuals."+cls).getDeclaredField(name); f.setAccessible(true); return f; }
        private static void put(String cls,String name,Object value) throws Exception {
            ((java.lang.reflect.Field)field(cls,name)).set(null,value); }
        private static void effect(String name,Object enabled,int mode) throws Exception {
            var type=Class.forName("nova.visuals.WorldEffect");
            for(var e:type.getEnumConstants()) if(((Enum<?>)e).name().equals(name)) {
                var f=type.getDeclaredField("enabled"); f.setAccessible(true); f.set(e,enabled);
                if(mode>=0) { f=type.getDeclaredField("mode"); f.setAccessible(true); f.set(e,mode); }
            }
        }
        private boolean moving,swapped,mid;
        private void command(Minecraft mc,String... lines) {
            var server=mc.getSingleplayerServer();
            server.execute(()->{ var src=server.createCommandSourceStack().withSuppressedOutput();
                for(var c:lines) server.getCommands().performPrefixedCommand(src,c); });
        }
        private void configure(Minecraft mc,String scene) throws Exception {
            boolean all=scene.equals("all");
            if(Boolean.getBoolean("nova.freeze")) {
                put("Aurora","speed",0); put("Aurora","elapsed",37.25);
                for(var e:Class.forName("nova.visuals.WorldEffect").getEnumConstants()) {
                    var f=e.getClass().getDeclaredField("speed"); f.setAccessible(true); f.set(e,0);
                    f=e.getClass().getDeclaredField("elapsed"); f.setAccessible(true); f.set(e,37.25);
                }
                for(var p:(Object[])Class.forName("nova.visuals.Auras$Param").getEnumConstants())
                    if(p.toString().equals("SPEED")) { var f=p.getClass().getDeclaredField("value"); f.setAccessible(true); f.set(p,0); }
                for(var p:(Object[])((java.lang.reflect.Field)field("FogPanel","PARAMS")).get(null))
                    if(p.toString().equals("SPEED")) { var f=p.getClass().getDeclaredField("value"); f.setAccessible(true); f.set(p,0); }
            }
            effect("SKY",all,all?1:-1); effect("PARTICLES",all,-1);
            for(var c:new String[]{"FogPanel","Trails","Auras","JumpPulse","Hands","BlockOutline","ArrowPanel","PotionHud","Minimap"}) put(c,"enabled",all);
            for(var c:new String[]{"tracking","armor","inventory"}) put("HudSettings",c,all);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            moving=false;
            if(scene.equals("user")) {
                effect("PARTICLES",true,2);
                for(var c:new String[]{"Trails","JumpPulse","BlockOutline","ArrowPanel","PotionHud","Minimap"}) put(c,"enabled",true);
                for(var c:new String[]{"tracking","armor","inventory"}) put("HudSettings",c,true);
            }
            if(scene.equals("map")) put("Minimap","enabled",true);
            if(scene.equals("hud")) { put("PotionHud","enabled",true); put("HudSettings","armor",true); put("HudSettings","inventory",true); }
            if(scene.equals("inventory")) put("HudSettings","inventory",true);
            if(scene.equals("particles")) effect("PARTICLES",true,2);
            if(scene.startsWith("mist")) effect("SKY",true,0);
            if(scene.startsWith("aurora")) effect("SKY",true,1);
            if(scene.startsWith("vortex")) effect("SKY",true,2);
            if(scene.startsWith("fog")) put("FogPanel","enabled",true);
            if(scene.equals("outline")) put("BlockOutline","enabled",true);
            if(scene.equals("hands")) put("Hands","enabled",true);
            if(scene.startsWith("aura") && scene.length()==5) {
                put("Auras","enabled",true); put("Auras","style",scene.charAt(4)-'0');
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            }
            if(scene.startsWith("trail")) {
                put("Trails","enabled",true); put("Trails","style",Integer.parseInt(scene.substring(5)));
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                moving=true;
                if(Boolean.getBoolean("nova.dense")) for(var q:(Object[])((java.lang.reflect.Field)field("Trails","PARAMS")).get(null))
                    if(q.toString().equals("DENSITY")||q.toString().equals("LENGTH")) { var f=q.getClass().getDeclaredField("value"); f.setAccessible(true); f.set(q,q.toString().equals("DENSITY")?200:3000); }
            }
            if(scene.equals("churn")) put("Minimap","enabled",true);
            if(scene.equals("swap")) put("HudSettings","inventory",true);
            if(scene.equals("churn")) command(mc,"fill 318 140 270 330 140 276 gold_block","fill 300 120 300 303 135 303 red_wool");
            mc.gui.setScreen(scene.equals("menu")?(Screen)Class.forName("nova.visuals.NovaScreen").getConstructor(Screen.class).newInstance((Object)null):null);
            if(scene.equals("third")) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            mc.player.setYRot(180); mc.player.setXRot(scene.endsWith("down")?60:15);
        }
        private final String[] scenes=System.getProperty("nova.scenes").split(",");
        private int scene=-1;
        private long gpuTotal; private int gpuCount;
        private com.mojang.blaze3d.systems.TimerQuery timer;
        private void check(Minecraft mc) throws Exception {
            if(mc.gui.overlay()!=null || System.nanoTime()<next)return;
            Screen screen=mc.gui.screen();
            if(step==0 && !(screen instanceof TitleScreen))return;
            if(step==0){
                mc.getWindow().setWindowed(Integer.getInteger("nova.w"),Integer.getInteger("nova.h"));
                mc.createWorldOpenFlows().openWorld("NovaMapLightLab",()->{throw new AssertionError("load failed");});
                waitStep(1500);return;
            }
            if(step==1){
                if(mc.level==null||mc.player==null||screen!=null)return;
                var server=mc.getSingleplayerServer();
                server.execute(()->{
                    var src=server.createCommandSourceStack().withSuppressedOutput();
                    for(var c:new String[]{"time set 13500","time pause","weather clear",
                        "item replace entity @a armor.head with diamond_helmet","item replace entity @a armor.chest with diamond_chestplate",
                        "item replace entity @a armor.legs with diamond_leggings","item replace entity @a armor.feet with diamond_boots",
                        "effect give @a strength infinite 1 true","effect give @a speed infinite 0 true"})
                        server.getCommands().performPrefixedCommand(src,c);
                    String[] items={"stone 64","diamond_sword","bow","oak_planks 32","torch 16","golden_apple 5","ender_pearl 16","shield"};
                    for(int i=0;i<35;i++) server.getCommands().performPrefixedCommand(src,
                        "item replace entity @a "+(i<8?"hotbar."+(i+1):"inventory."+(i-8))+" with "+items[i%8]);
                    var p=server.getPlayerList().getPlayers().getFirst();
                    p.setGameMode(GameType.CREATIVE);
                    p.getAbilities().flying=true; p.onUpdateAbilities();
                    p.teleportTo(327.5,110,291.5);
                });
                mc.player.getInventory().setSelectedSlot(0);
                mc.debugEntries.setStatus(net.minecraft.client.gui.components.debug.DebugScreenEntries.GPU_UTILIZATION,
                    net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
                var f=Minecraft.class.getDeclaredField("timerQuery"); f.setAccessible(true);
                timer=(com.mojang.blaze3d.systems.TimerQuery)f.get(mc);
                waitStep(Integer.getInteger("nova.load"));return;
            }
            if(step==2){
                mc.options.framerateLimit().set(260);
                if(System.getProperty("nova.jfr")!=null) {
                recording=new jdk.jfr.Recording();
                recording.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(4));
                recording.enable("jdk.NativeMethodSample").withPeriod(java.time.Duration.ofMillis(6));
                recording.enable("jdk.ObjectAllocationSample");
                recording.start();
                }
                waitStep(100);return;
            }
            if(step==3) {
                if(start==0) {
                    if(++scene==scenes.length) { mc.gui.setScreen(null); waitStep(200); return; }
                    if(!(mc.mouseHandler instanceof Cursor)) {
                        var f=Minecraft.class.getDeclaredField("mouseHandler"); f.setAccessible(true); f.set(mc,new Cursor(mc));
                        W=num(value("Menu","WIDTH")); H=num(value("Menu","HEIGHT")); frameHook=this::frame;
                    }
                    configure(mc,"user"); put("FogPanel","enabled",false);
                    mc.gui.setScreen(menu=create());
                    at(1200,60); play(scenes[scene]); gaps.clear(); lastHook=0; sceneStart=System.nanoTime(); start=1; playing=true; gpuTotal=0; gpuCount=0;
                    return;
                }
                long gpu=timer.get(); if(gpu>0) { gpuTotal+=gpu; gpuCount++; }
                if(playing) return;
                double total=0; int over3=0,over6=0; double[] all=new double[gaps.size()];
                for(int i=0;i<all.length;i++) { all[i]=gaps.get(i)[0]; total+=all[i]; if(all[i]>3)over3++; if(all[i]>6.06)over6++; }
                java.util.Arrays.sort(all);
                System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE %-8s FPS %6.1f p50 %.2f p99 %.2f p99.9 %.2f max %.2f ms  frames>3ms %d >6ms %d of %d gpu %.3f%n",scenes[scene],
                    all.length*1000/total,all[all.length/2],all[all.length*99/100],all[(int)(all.length*.999)],all[all.length-1],over3,over6,all.length,gpuTotal*1e-6/Math.max(1,gpuCount));
                gaps.sort((p,q)->Double.compare(q[0],p[0]));
                var top=new StringBuilder(); for(int i=0;i<Math.min(12,gaps.size());i++) top.append(String.format(java.util.Locale.ROOT," %.1f@%.2f",gaps.get(i)[0],gaps.get(i)[1])).append(gaps.get(i)[2]>0?"(gc"+(int)gaps.get(i)[2]+")":"");
                hookTime=0;
                System.out.println("NOVA_TOP"+top);
                if(PROFILE) {
                    for(int i=0;i<Math.min(14,gaps.size());i++) { long f=(long)gaps.get(i)[3]; var seen=new java.util.TreeMap<String,Integer>();
                        for(var q:samples) if(Math.abs(q.frame-f)<600) seen.merge(brief(q.stack),1,Integer::sum);
                        System.out.printf("NOVA_SLOW %s %.1f ms @%.2f gc %d%n",scenes[scene],gaps.get(i)[0],gaps.get(i)[1],(int)gaps.get(i)[2]);
                        seen.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(3).forEach(e->System.out.println("NOVA_SLOW    "+e.getValue()+"x "+e.getKey())); }
                    samples.clear();
                }
                shot(mc,scenes[scene]);
                start=0; next=System.nanoTime()+300_000_000L; return;
            }
            if(step==4){
                if(recording!=null) { recording.stop();
                recording.dump(java.nio.file.Path.of("perf-"+System.getProperty("nova.smoke.theme")+".jfr"));
                recording.close(); }
                waitStep(250);return;
            }
            if(captures.get()<requested) {
                if(++retries>35)throw new AssertionError("missing screenshots");
                next=System.nanoTime()+200_000_000L;
                return;
            }
            images.entrySet().parallelStream().forEach(entry->{
                try(var pixels=entry.getValue()) { pixels.writeToFile(new java.io.File(mc.gameDirectory,"screenshots/"+entry.getKey())); }
                catch(Exception ex){throw new RuntimeException(ex);}
            });
            System.out.println("NOVA_SMOKE PASS");
            done=true;
            if(java.util.Arrays.asList(scenes).contains("saved")) { call("HudSettings",null,"inventoryScale",77); call("HudSettings",null,"save"); }
            mc.stop();
        }
    }
}
'@ | Set-Content "$game\StandaloneSmoke.java" -Encoding ascii
& "$jdk\javac.exe" --release 25 -proc:none -cp ($paths -join ';') -d $classes "$game\StandaloneSmoke.java"
if ($LASTEXITCODE) { throw 'Smoke test compilation failed' }
if ($CompileOnly) { Write-Host 'Compiled isolated smoke test.'; return }
if (!(Test-Path -LiteralPath $mod -PathType Leaf)) { throw "Missing local UI jar $mod" }
'127.0.0.1 localhost' | Set-Content "$game\hosts.local" -Encoding ascii
$variant = $Tag
$arguments = @(
    "-Dnova.smoke.theme=$variant",
    "-Dnova.smoke.short=$($ShortView.IsPresent.ToString().ToLowerInvariant())",
    "-Xmx$Heap", "-Dnova.scenes=$Scenes", "-Dnova.seconds=$Seconds", "-Dnova.load=$Load", "-Dnova.w=$Width", "-Dnova.h=$Height", '-Xss1M', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED',
    '--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED', '-Djava.awt.headless=true',
    '-Duser.home=home', "-Djava.io.tmpdir=$game\tmp", "-Djdk.net.hosts.file=$game\hosts.local",
    "-Djava.library.path=$game\natives", "-Djna.tmpdir=$game\tmp",
    "-Dorg.lwjgl.system.SharedLibraryExtractPath=$game\natives", "-Dio.netty.native.workdir=$game\tmp",
    '-cp', ((@($classes) + $paths) -join ';'), 'test.novasmoke.StandaloneSmoke',
    '--gameDir', $game, '--assetsDir', "$base\assets", '--assetIndex', $version.assetIndex.id,
    '--username', 'NovaSmoke', '--accessToken', '0', '--offlineDeveloperMode',
    '--disableMultiplayer', '--disableChat', '--version', '26.3', '--width', $Width, '--height', $Height
)
if($Dense){$arguments=@('-Dnova.dense=true')+$arguments}
if($Mid){$arguments=@('-Dnova.mid=true')+$arguments}
if($Freeze){$arguments=@('-Dnova.freeze=true')+$arguments}
if($Profile){$arguments=@('-Dnova.profile=true')+$arguments}
if($Jfr){$arguments=@('-Dnova.jfr=1')+$arguments}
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
    if($ShortView){$props+=@('auras=true','fog=true','nebulaSky=true','hands=true')}
    if (($Scenes -split ',') -contains 'notch') {
        $props+=@('mediaPlayer=false','mediaPlayer.size=100','mediaPlayer.chip4=true','mediaPlayer.chip5=false','mediaPlayer.chip6=false')
    }
    $props | Set-Content -LiteralPath $hud -Encoding ascii

    $theme = $Light.IsPresent.ToString().ToLowerInvariant()
    'size=94',$(if ($Light){'accent=#46C1FA'}else{'accent=#FF299D'}),"light=$theme" | Set-Content -LiteralPath $appearance -Encoding ascii
    @(
        'version:5023', 'graphicsPreset:"custom"', 'onboardAccessibility:false', 'fullscreen:false', 'pauseOnLostFocus:false'
        'inactivityFpsLimit:"minimized"', "renderDistance:$View"
        'tutorialStep:none', 'soundCategory_master:0.0', 'maxFps:260', 'enableVsync:false', "guiScale:$GuiScale"
        if($View -gt 20) {
            # The user's own graphics settings, read-only.
            Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\options.txt" | Where-Object {
                $_ -match '^(simulationDistance|entityDistanceScaling|biomeBlendRadius|mipmapLevels|ao|renderClouds|cloudRange|cutoutLeaves|improvedTransparency|maxAnisotropyBit|textureFiltering|weatherRadius|entityShadows|vignette|menuBackgroundBlurriness|prioritizeChunkUpdates|particles|fov|chunkSectionFadeInTime):' }
        } else { 'simulationDistance:5'; 'menuBackgroundBlurriness:0' }
    ) | Set-Content "$game\options.txt" -Encoding ascii
    $started = [DateTime]::UtcNow
    $process = Start-Process -FilePath $java -ArgumentList '@launch.args' -WorkingDirectory $game -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null = $process.Handle # Without this the exit code stays empty.
    if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
        $process.Kill()
        $process.WaitForExit()
        throw "Smoke test exceeded $TimeoutSeconds seconds"
    }
    $process.WaitForExit()
    if($Scenes -match 'saved'){Get-Content -LiteralPath $hud | Select-String -SimpleMatch '=77' | ForEach-Object { Write-Host "NOVA_SMOKE after exit $($_.Line)" }}
    Get-Content -LiteralPath $out | Select-String 'NOVA_SMOKE' | ForEach-Object { Write-Host $_.Line }
    if ($process.ExitCode -ne 0 -or !(Select-String -LiteralPath $out -SimpleMatch 'NOVA_SMOKE PASS' -Quiet)) {
        throw "Minimap check failed. Logs in $game"
    }
    $shots = $Scenes -split ","
    foreach ($shot in $shots) {
        $name="minimap-$variant-$shot.png"
        $screenshot = Join-Path $game "screenshots\$name"
        if (!(Test-Path -LiteralPath $screenshot) -or (Get-Item -LiteralPath $screenshot).LastWriteTimeUtc -lt $started) {
            throw "No fresh screenshot at $screenshot"
        }
        Write-Host "Screenshot saved to $screenshot"
    }
} finally {
    foreach ($path in $appearance,$hud,$options) {
        if ($original.ContainsKey($path)) { [IO.File]::WriteAllBytes($path,$original[$path]) }
        elseif ([IO.File]::Exists($path)) { Remove-Item -LiteralPath $path }
    }
}



