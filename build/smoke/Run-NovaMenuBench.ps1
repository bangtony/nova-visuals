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
    [string]$Moments='',
    [switch]$Jfr,
    [switch]$Profile,
    [switch]$Freeze,
    [switch]$Mid,
    [switch]$Dense,
    [switch]$Vulkan, # The other way of the game to the card.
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
            for(Class<?> c=o.getClass();;c=c.getSuperclass()) try { var f=c.getDeclaredField(name); f.setAccessible(true); return f.get(o); } catch(NoSuchFieldException e) { if(c.getSuperclass()==null) throw e; } }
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
        /** What the sound system really plays now. Prints every sound that begins or ends, with the second of the scene. */
        private int[] heardAt; private long flown; private boolean listens; private static String film="SUKUNA";
        private void ears(Minecraft mc,String which) throws Exception {
            var e=value("Panels",film); var show=get(e,which); String at=show==null?"--":String.format(java.util.Locale.ROOT,"%.2f",((Number)get(show,"t")).doubleValue());
            if(!listens) { listens=true; mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(.3);
                mc.getSoundManager().addListener((sound,events,range)->{ if(sound.getSource()==net.minecraft.sounds.SoundSource.PLAYERS) try { var now=get(value("Panels",film),which); System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s game %s at %.2f%n",which,sound.getIdentifier(),now==null?-1:((Number)get(now,"t")).doubleValue()); } catch(Exception bad) { System.out.println("NOVA_SMOKE sound "+bad); } }); }
            var sources=(int[])value("ExecutionSounds","sources"); if(sources==null) return;
            var plays=(Object[])value("ExecutionSounds","plays"); if(heardAt==null) heardAt=new int[sources.length];
            for(int i=0;i<sources.length;i++) { int state=org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_SOURCE_STATE),buffer=org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_BUFFER); int now=state==org.lwjgl.openal.AL10.AL_PLAYING?buffer:0;
                if(now!=0 && now==heardAt[i] && (plays[i]+"").equals("FLY") && System.nanoTime()-flown>80_000_000L) { flown=System.nanoTime(); var p=new float[3]; org.lwjgl.openal.AL10.alGetSourcefv(sources[i],org.lwjgl.openal.AL10.AL_POSITION,p); var c=mc.gameRenderer.mainCamera(); double dx=p[0]-c.position().x,dy=p[1]-c.position().y,dz=p[2]-c.position().z,a=Math.toDegrees(Math.atan2(-dx,dz))-c.yRot();
                    System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s FLY moves at %s far %.2f side %.0f up %.2f gain %.3f pitch %.2f%n",which,at,Math.sqrt(dx*dx+dy*dy+dz*dz),Math.IEEEremainder(a,360),dy,org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_GAIN),org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_PITCH)); }
                if(now==heardAt[i]) continue; heardAt[i]=now;
                System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s %s %s at %s gain %.2f pitch %.2f relative %d%n",which,now!=0?"begins":"ends",plays[i],at,org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_GAIN),org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_PITCH),org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_SOURCE_RELATIVE)); }
        }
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
        private static String moments(String usual) { var given=System.getProperty("nova.moments",""); return given.isEmpty()?usual:given; }
        private static final double[] RASEN=java.util.Arrays.stream(moments("0.1,0.28,0.44,0.5,0.6,0.8,1.0,1.2,1.35,1.6,1.9,2.2,2.36,2.4,2.5,2.65,2.78,2.85,2.95,3.1,3.2,3.28,3.36,3.44,3.5,3.55,3.62,3.7,3.9,4.1,4.3,4.5,4.56,4.6,4.66,4.75,4.9,5.05,5.2,5.4,5.7,6.0,6.3,6.6,6.9").split(",")).mapToDouble(Double::parseDouble).toArray();
        private static final double[] CHIDORI=java.util.Arrays.stream(moments("0.05,0.14,0.2,0.28,0.36,0.4,0.45,0.52,0.62,0.75,0.95,1.2,1.45,1.55,1.64,1.7,1.85,2.0,2.1,2.25,2.4,2.55,2.7,2.85,2.95,3.0,3.04,3.09,3.15,3.3,3.5,3.7,3.9,4.1,4.3,4.36,4.4,4.45,4.52,4.6,4.7,4.8,4.95,5.1,5.3,5.6,6.0,6.4,6.8,7.1").split(",")).mapToDouble(Double::parseDouble).toArray();
        private static final double[] HOLLOW=java.util.Arrays.stream(moments("0.4,0.8,1.3,1.8,2.1,2.2,2.35,2.5,2.7,2.9,3.1,3.3,3.5,3.7,3.9,4.1,4.3,4.5,4.7,4.9,5.05,5.2,5.6,6.2,6.8,7.12,7.2,7.35,7.5,7.6,7.7,7.8,7.95,8.1,8.3,8.6,8.8,9.0,9.4,9.8,10.2,10.6,11.0,11.4,11.8,12.2,12.6,13.0,13.4,13.8").split(",")).mapToDouble(Double::parseDouble).toArray();
        private static final double[] DOMAIN=java.util.Arrays.stream(moments("0.1,0.3,0.6,1.0,1.5,1.9,2.0,2.1,2.3,2.6,3.0,3.5,4.45,4.6,4.8,5.1,5.5,6,6.5,7,7.5,7.85,8.1,8.5,8.8,9.1,9.38,9.45,9.55,9.7,9.9,10.1,10.3,10.6,11,11.22,11.3,11.37,11.44,11.5,11.58,11.7,11.9,12.2,12.5,12.8,13.1,13.25,13.4,13.55,13.75,14.1").split(",")).mapToDouble(Double::parseDouble).toArray();
        private void page(double wait,int page) { then(wait,()->{ var q=linkPoint(link(page)); at(q[0],q[1]); }); then(.012,this::down); then(.05,this::up); }
        private double[] gear(int i) { return new double[]{menuInt("actionX",i)+num(value("Menu","GEARS_W"))/2,menuInt("cellY",i)+num(value("Menu","ACTION_Y"))}; }
        private double[] toggle(int i) { return new double[]{menuInt("switchX",i),menuInt("cellY",i)+num(value("Menu","SWITCH_Y"))}; }
        private void tile(double wait,int i) { then(wait,()->{ var s=get(menu,"studio"); double tile=num(value("Studio","TILE_W"));
            at(num(call("Studio",s,"dockX"))+i*(tile+num(value("Studio","TILE_GAP")))+tile/2,num(value("Studio","DOCK_Y"))+num(value("Studio","TILES_Y"))+30); }); then(.012,this::down); then(.05,this::up); }
        private static double value0(String name) { try { return num(value("Menu",name)); } catch(Exception e) { throw new RuntimeException(e); } }
        /** What of the dock: a card (0), its gear (20) or its switch (10), or one of the buttons (40). */
        private void kill(double wait,int i,int what) { then(wait,()->{ var s=get(menu,"kills"); double k=num(call("KillStudio",s,"dockSize"));
            double u=what==44?num(value("KillStudio","CHOICE_W"))+100:what==40?num(call("KillStudio",null,"buttonX",i))+34:num(call("KillStudio",null,"cardX",i))+(what==20?num(value("KillStudio","GEAR_X")):what==10?num(value("KillStudio","SWITCH_X")):150);
            double v=what>=40?34:82+(what==20?num(value("KillStudio","GEAR_Y")):what==10?num(value("KillStudio","SWITCH_Y")):30);
            at(num(call("KillStudio",s,"dockX"))+u*k,num(call("KillStudio",s,"dockY"))+v*k); }); then(.012,this::down); then(.05,this::up); }
        /** A place on a part of the page of the emotes: the list (0), the wheel (1) or the time (2), in the coordinates of that part. */
        /** The middle of something that can be pressed on the page of the totems, by its number in TotemStudio. */
        private void totem(int what) throws Exception { var s=get(menu,"totems"); int parts=((Number)value("TotemStudio","PARTS")).intValue();
            for(int y=num0("Y");y<num0("Y")+num0("H");y+=6) for(int x=num0("X");x<num0("X")+num0("W");x+=6) if(num(call("TotemStudio",s,"hit",(double)x,(double)y))==what) {
                int r=x,b=y; while(num(call("TotemStudio",s,"hit",(double)r,(double)y))==what) r+=3; while(num(call("TotemStudio",s,"hit",(double)((x+r)/2),(double)b))==what) b+=3; at((x+r)/2.,(y+b)/2.); return; }
            throw new IllegalStateException("nothing on the page of the totems is "+what); }
        private static int num0(String name) { return ((Number)value("Studio",name)).intValue(); }
        private void totemClick(double wait,int what) { then(wait,()->totem(what)); then(.06,this::down); then(.05,this::up); }
        /** A pixel of the canvas. */
        private void pixel(double x,double y) throws Exception { double p=num(value("TotemStudio","PIXEL")); at(num0("X")+num0("W")/2.+(x+.5-16)*p,num0("Y")+num(value("TotemStudio","BOARD_Y"))+(y+.5-16)*p); }
        private void line(double wait,int[]... points) { then(wait,()->pixel(points[0][0],points[0][1])); then(.03,this::down);
            for(int i=1;i<points.length;i++) for(int k=1;k<=6;k++) { int[] a=points[i-1],b=points[i]; double f=k/6.; then(.01,()->{ pixel(a[0]+(b[0]-a[0])*f,a[1]+(b[1]-a[1])*f); drag(); }); } then(.03,this::up); }
        private void emote(int part,double u,double v) throws Exception { var s=get(menu,"emotes"); at(num(call("EmoteStudio",s,"left",part))+u,num(call("EmoteStudio",s,"top",part))+v); }
        private void emoteClick(double wait,int part,double u,double v) { then(wait,()->emote(part,u,v)); then(.03,this::down); then(.05,this::up); }
        /** The middle of a place of the wheel when it has four of them. */
        private double[] slot4(int i) throws Exception { double c=num(value("EmoteStudio","DISC"))*.5,a=num(call("EmoteWheel",null,"angleOffset",4))+i*Math.PI/2; return new double[]{c+Math.cos(a)*165,c+Math.sin(a)*165}; }
        private void carry(double wait,int part,double u,double v,int slot,String shot) {
            then(wait,()->emote(part,u,v)); then(.05,this::down);
            for(int i=1;i<=20;i++) { double f=i/20.; then(.012,()->{ emote(part,u,v); double fx=cx,fy=cy; var q=slot4(slot); emote(1,q[0],q[1]); cx=fx+(cx-fx)*f; cy=fy+(cy-fy)*f; drag(); }); }
            snap(.35,shot); then(.05,this::up); }
        /** A window of a card, by the name of its widget, over the page that is shown. */
        private void window(double wait,String widget) { then(wait,()->call("TrackerDialog",get(menu,"tracker"),"show",call("TrackerDialog$Widget",null,"valueOf",widget))); }
        private void lists(String widget,String mode) { window(.1,widget); then(.1,()->inDialog(.4,.3)); snap(1.3,mode+"-"+widget.toLowerCase()); then(.05,this::esc); then(.5,()->{}); }

        /** As if this world was on a server with this address. Null is the own world again. */
        private static void server(String address) throws Exception { var mc=Minecraft.getInstance();
            var local=Minecraft.class.getDeclaredField("isLocalServer"); local.setAccessible(true); local.setBoolean(mc,address==null);
            var data=net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.class.getDeclaredField("serverData"); data.setAccessible(true);
            data.set(mc.getConnection(),address==null?null:new net.minecraft.client.multiplayer.ServerData("Test",address,net.minecraft.client.multiplayer.ServerData.Type.OTHER)); }
        /** A place in the window of the swings, in its own coordinates. */
        private void swing(double x,double y) throws Exception { inDialog(x/num(value("SwingEditor","W")),y/num(value("SwingEditor","H"))); }
        private void swingClick(double wait,double x,double y) { then(wait,()->swing(x,y)); then(.03,this::down); then(.05,this::up); }
        private void editor(String name,Object value) throws Exception { ((java.lang.reflect.Field)field("SwingEditor",name)).set(get(value("Panels","HANDS_3D"),"editor"),value); }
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
        private void put2(String part,String text) throws Exception { var p=value("Panels","CONFIGS"); var f=p.getClass().getDeclaredField(part); f.setAccessible(true); var t=f.get(p); var v=t.getClass().getDeclaredField("value"); v.setAccessible(true); v.set(t,text); }
        private void back() throws Exception { var p=value("Panels","CONFIGS"); inDialog(610./1700,(112.+24)/num(get(p,"height"))); down(); up(); }
        /** A click on a part of the window Configs. */
        private void config(String part,double x) { then(.25,()->{ var p=value("Panels","CONFIGS"); inDialog(x/1700,num(get(get(p,part),"cy"))/num(get(p,"height"))); }); then(.03,this::down); then(.05,this::up); }
        /** A click on a row, with a tool on its pencil (1) or its bin (2). */
        private void row(int i,int tool) { then(.35,()->{ var p=value("Panels","CONFIGS"); inDialog((tool==0?300:tool==1?649:695)/1700.,(112.+62+i*66+30)/num(get(p,"height"))); }); then(.03,this::down); then(.05,this::up); }
        private void config(String when) { then(.15,()->{ var p=value("Panels","CONFIGS"); var b=new StringBuilder("NOVA_SMOKE configs "+when+": page "+get(p,"page"));
            for(var e:(java.util.List<?>)get(p,"entries")) b.append(" [").append(call("ConfigBook$Entry",e,"name")).append(e==get(p,"used")?" used":"").append(e==get(p,"chosen")?" chosen":"").append("]");
            b.append(" undo ").append(get(p,"before")!=null).append(" notice '").append(get(p,"notice")).append("' media ").append(((java.lang.reflect.Field)field("MediaHud","enabled")).get(null)).append(" faces");
            for(var f:(java.util.List<?>)get(get(p,"commands"),"faces")) { var l=f.getClass().getDeclaredMethod("label"); l.setAccessible(true); b.append(" ").append(l.invoke(f)).append(";"); }
            System.out.println(b); }); }
        private void dialog(int page,int row) {
            click(.1,gear(row));
            then(.35,()->{});
            for(int i=0;i<=260;i++) { double u=.05+.9*Math.abs((i/20.)%2-1),v=.05+.9*i/260.; then(.004,()->inDialog(u,v)); }
            then(.05,this::esc); then(.2,()->{});
        }
        private void killOn(String film,boolean on) throws Exception { var p=value("Panels",film); for(Class<?> c=p.getClass();c!=null;c=c.getSuperclass()) try { var f=c.getDeclaredField("enabled"); f.setAccessible(true); f.setBoolean(p,on); return; } catch(NoSuchFieldException e) {} }
        private void killsOn(String when) throws Exception { var b=new StringBuilder("NOVA_SMOKE kills "+when+":"); int on=0; for(int i=0;i<7;i++) if((Boolean)call("KillStudio",null,"enabled",i)) { b.append(' ').append(new String[]{"Constellations","Shatter","Execution","Ryoiki","Rasengan","Chidori","Hollow"}[i]); on++; }
            System.out.println(b+(on>1?" TWO ON":"")); if(on>1) throw new IllegalStateException("two kill effects"); }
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
                // The window of the swings: every style, the moments of the Combo, the curve, the own swings. Then the light theme.
                case "swing" -> {
                    page(0,FIRST); double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))};
                    window(.8,"HANDS_3D"); swingClick(1,180,166); snap(.8,"dark-vanilla");
                    swingClick(.1,180,214); snap(.8,"dark-combo");
                    for(int cut=0;cut<2;cut++) for(int i=0;i<12;i++) { float t=new float[]{0,.030f,.050f,.068f,.090f,.115f,.21f,.40f,.43f,.49f,.53f,.58f}[i]/.62f; int c=cut;
                        then(.02,()->{ editor("paused",true); editor("step",c); editor("phase",t); }); snap(.12,"cut"+cut+"-"+(10+i)); }
                    for(int k=2;k<10;k++) { int s=k; swingClick(.1,180,166+48*k); for(int i=0;i<4;i++) { float t=new float[]{.0f,.2f,.5f,.8f}[i]; then(.05,()->{ editor("paused",true); editor("phase",t); }); snap(.12,"style"+s+"-"+i); } }
                    swingClick(.1,180,406); swingClick(.2,630,624); snap(.6,"dark-slash");
                    then(.1,()->{ var e=get(value("Panels","HANDS_3D"),"editor"); var p=get(e,"active"); swing(1140+num(call("SwingEditor",null,"cx",get(p,"x1"))),122+num(call("SwingEditor",null,"cy",get(p,"y1")))); });
                    snap(.3,"curve-hover"); then(.05,this::down); for(int i=1;i<=30;i++) { int k=i; then(.012,()->{ swing(1283-k*2,266-k*3); drag(); }); } snap(.2,"curve-drag"); then(.05,this::up);
                    then(.05,()->editor("paused",false)); snap(.45,"curve-play");
                    then(.1,()->swing(960,761)); then(.05,this::down); for(int i=1;i<=20;i++) { int k=i; then(.012,()->{ swing(960+k*3,761); drag(); }); } snap(.2,"slider-drag"); then(.05,this::up);
                    for(String own:new String[]{"First","Fast","Heavy","Test","Wide one"}) { then(.1,()->editor("name",own)); swingClick(.1,304,864); }
                    snap(.6,"dark-saved"); swingClick(.1,180,738); snap(.6,"dark-loaded");
                    swingClick(.1,num(value("SwingEditor","RESET_X")),46); snap(.4,"dark-reset");
                    then(.05,this::esc); click(.7,theme); window(1.2,"HANDS_3D"); snap(1.2,"light-slash"); swingClick(.1,180,214); snap(.5,"light-combo");
                    then(.05,this::esc); then(.6,()->{}); window(.1,"ACCOUNT_SWITCHER"); snap(1.2,"light-accounts"); then(.05,this::esc); then(.6,()->{});
                    window(.1,"FT_EVENTS"); snap(1.2,"light-events"); then(.05,this::esc); click(.7,theme);
                    then(1,()->{ put("KillStudio","page",1); put("KillStudio","chosen",1); call("NovaScreen",menu,"select",value("Menu","STUDIO")); }); snap(3.4,"kill-page"); kill(.1,1,20); snap(1.4,"kill-window");
                    for(int i=0;i<6;i++) snap(.4,"kill-"+i); then(.05,this::esc); then(.5,()->{}); snap(.2,"swing");
                }
                // The pages and windows of the lists, then the same on a server where parts of the mod are off.
                case "lists" -> {
                    int POINTS=((Number)value("Menu","POINTS")).intValue(); double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))};
                    then(0,()->call("NovaScreen",menu,"select",POINTS)); snap(1.2,"page-points");
                    then(.1,()->{ var pins=value("Panels","LOCAL"); String[] own={"Home","Nether portal","Village by the river","Stronghold","Mine","Farm","Ship"};
                        for(int i=0;i<own.length;i++) { ((java.lang.reflect.Field)field("Panel$Text","value")).set(get(pins,"name"),own[i]); ((java.lang.reflect.Field)field("Panel$Text","value")).set(get(pins,"coords"),(300+i*37)+" "+(70+i)+" "+(250-i*61)); call("Waypoints",pins,"apply"); } var marks=value("Panels","SHARED"); ((java.lang.reflect.Field)field("Panel","enabled")).set(marks,true); Minecraft.getInstance().player.setXRot(75); }); then(.4,()->call("Waypoints",value("Panels","SHARED"),"send"));
                    then(.1,()->call("NovaScreen",menu,"select",value("Menu","SETTINGS"))); then(.1,()->at(900,900)); snap(1.2,"settings"); double[] who={num(value0("ACCOUNT_X"))+200,num(value0("ACCOUNT_Y"))};
                    then(.1,()->at(who[0],who[1])); snap(.6,"settings-hover"); click(.1,who); snap(1.3,"settings-account"); then(.05,this::esc); then(.6,()->{}); click(.1,theme); snap(1.4,"settings-light"); click(.1,theme); then(1,()->{});
                    for(int p:new int[]{FIRST,PLAYERS,VISUAL,4}) { page(.1,p); snap(1.1,"page-"+p); }
                    for(String w:new String[]{"WAYPOINTS","SHARED_MARKS","FT_EVENTS","ACCOUNT_SWITCHER","AUTO_TOOL","AUTO_REFILL","LOCK_SLOTS","TARGET_ESP","EMOTES","ASPECT_RATIO"}) lists(w,"dark");
                    then(.1,()->server("play.funtime.su")); for(int p:new int[]{FIRST,PLAYERS,VISUAL,HUD}) { page(.1,p); snap(1.1,"locked-page"+p); }
                    page(.1,0); snap(1.1,"locked-home"); lists("NO_RENDER","locked"); lists("FULLBRIGHT","locked"); then(.1,()->server(null));
                    click(.7,theme); then(1,()->{}); for(String w:new String[]{"WAYPOINTS","SHARED_MARKS","FT_EVENTS","ACCOUNT_SWITCHER"}) lists(w,"light"); click(.7,theme); then(1,()->{});
                }
                // Only how fast the window of the swings is: open, playing, then a point of the curve and a slider are dragged.
                case "swingfps" -> {
                    page(0,FIRST); window(1,"HANDS_3D"); swingClick(.6,180,214); then(3,()->{}); swingClick(.1,180,406); then(1.5,()->{});
                    then(.1,()->swing(1283,266)); then(.05,this::down); for(int i=1;i<=250;i++) { int k=i; then(.008,()->{ swing(1283+60*Math.sin(k*.05),240+50*Math.cos(k*.07)); drag(); }); } then(.05,this::up);
                    then(.1,()->swing(960,761)); then(.05,this::down); for(int i=1;i<=250;i++) { int k=i; then(.008,()->{ swing(960+120*Math.sin(k*.05),761); drag(); }); } then(.05,this::up); then(.5,this::esc); then(.6,()->{});
                }
                case "title" -> then(.2,()->{});
                // The effects of the glass one after another in the Studio, then two auras, a trail and the scan of the Target ESP.
                case "glassall" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",1); put("KillStudio","scene",0); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); then(1.5,()->{});
                    for(int v=3;v<8;v++) { int w=v; then(.1,()->{ call("KillStudio",null,"choose",w); call("KillStudio",get(menu,"kills"),"again"); }); then(4.0,()->{}); for(int i=0;i<30;i++) snap(.12,"glass"+v+"-"+(10+i)); } }
                case "auraall" -> { then(0,()->{ put("KillStudio","page",0); for(var c:new String[]{"Trails","Auras","JumpPulse","Wings","Hands"}) put(c,"enabled",false); put("Auras","enabled",true); put("Auras","style",7); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); then(1.5,()->{}); for(int i=0;i<4;i++) snap(.5,"aura7-"+i);
                    then(.1,()->put("Auras","style",8)); then(.8,()->{}); for(int i=0;i<4;i++) snap(.5,"aura8-"+i);
                    then(.1,()->{ put("Auras","enabled",false); put("Trails","enabled",true); put("Trails","style",14); }); then(2.5,()->{}); for(int i=0;i<4;i++) snap(.4,"trail-"+i);
                    then(.1,()->call("NovaScreen",menu,"select",COMBAT)); then(.6,()->put("TargetEsp","mode",((String[])value("TargetEsp","MODES")).length-1)); window(.1,"TARGET_ESP"); then(1,()->{}); for(int i=0;i<4;i++) snap(.35,"scan-"+i); then(.05,this::esc); then(.5,()->{}); }
                // Every page with its icons in both themes, and the windows of the effects.
                case "looks" -> { double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))}; then(0,()->call("HudSettings",null,"menuOpacity",100));
                    for(int p:new int[]{0,2,8,7,6,5,10,12,14,4}) { then(.1,()->call("NovaScreen",menu,"select",p)); then(.1,()->at(1200,1390)); snap(1.2,"look-"+p); }
                    for(String w:new String[]{"AURAS","TRAILS","SHATTER","CHORUS_PREVIEW","SPAWNER_ZONE","HANDS_3D"}) lists(w,"look");
                    click(.2,theme); then(1.2,()->{}); for(int p:new int[]{2,8,6,5,10,12}) { then(.1,()->call("NovaScreen",menu,"select",p)); then(.1,()->at(1200,1390)); snap(1.2,"lookl-"+p); }
                    click(.2,theme); then(1.2,()->{}); }
                case "idle" -> { page(0,VISUAL); then(3,()->{}); }
                // The empty studio, with demonic wings, and with every cosmetic at once.
                // The second page of the Studio: "killshots" takes pictures, "kills0".."kills2" measure one effect.
                case "kshots" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",2); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); then(2,()->{});
                    for(int v=2;v<5;v++) { int w=2; then(.1,()->{ call("KillStudio",null,"choose",w); call("KillStudio",get(menu,"kills"),"again"); }); then(.85,()->{}); for(int i=0;i<40;i++) snap(.08,"v"+v+"-"+(100+i)); } }
                // The places of the kill effects: the button goes through all of them, "place1" and "place2" look around in one.
                case "places" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); put("KillStudio","scene",0); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.6,"p0");
                    for(int i=1;i<4;i++) { kill(.1,0,44); snap(.25,"p"+i+"-a"); snap(.25,"p"+i+"-b"); snap(2.6,"p"+i); } }
                case "place0","place1","place2" -> { int p=name.charAt(5)-'0'; then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); put("KillStudio","scene",p); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.2,"stand"); for(int i=0;i<7;i++) snap(.6,"stars-"+i);
                    kill(.1,1,0); then(.1,()->at(1330,1390)); snap(2.6,"glass-hits"); for(int i=0;i<4;i++) snap(.5,"glass-"+i);
                    kill(.1,2,0); then(.1,()->at(1330,1390)); for(int i=0;i<10;i++) snap(.38,"shot-"+i);
                    kill(.1,0,0); then(.4,this::esc); for(int r=0;r<5;r++) { then(.6,()->at(1330,400)); then(.05,this::down); for(int i=0;i<=40;i++) { int k=i; then(.008,()->{ at(1330+k*3.9,400-k*.2); drag(); }); } then(.12,this::up); snap(.5,"turned-"+r); }
                    kill(.1,3,40); then(.1,()->at(1330,560)); for(int i=0;i<6;i++) then(.03,()->menu.mouseScrolled(cx,cy,0,1)); snap(1.2,"near"); for(int i=0;i<12;i++) then(.03,()->menu.mouseScrolled(cx,cy,0,-1)); snap(1.2,"far"); }
                // The totems: "totempage" takes pictures of everything, "totemstage0".."totemstage2" measure the ring, the wall and the canvas.
                // The first page of the Studio: "hub" goes into every card and back, "hubstage" measures it.
                case "hub" -> { double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))}; then(0,()->call("NovaScreen",menu,"select",value("Menu","HUB"))); then(.05,()->at(1290,1420)); for(int i=0;i<8;i++) snap(.16,"in-"+i); snap(1,"cards");
                    for(int c=0;c<4;c++) { int k=c; then(.1,()->at(682+k*404,700)); snap(.12,"hot-"+c+"-a"); snap(.5,"hot-"+c); }
                    then(.1,()->at(2100,150)); snap(1.2,"right"); then(.1,()->at(470,1380)); snap(1.2,"left");
                    click(.1,theme); snap(.12,"theme-a"); snap(.13,"theme-b"); snap(1.2,"light"); click(.1,theme); then(1.2,()->{});
                    for(int c=0;c<4;c++) { int k=c; then(.1,()->at(682+k*404,700)); then(.3,this::down); then(.05,this::up); for(int i=0;i<9;i++) snap(.09,"go-"+c+"-"+i); snap(1.4,"page-"+c);
                        click(.1,new double[]{570,64}); for(int i=0;i<7;i++) snap(.12,"back-"+c+"-"+i); snap(1.2,"home-"+c); } snap(.1,"hub"); }
                // The light of a card in motion: the pointer comes in from the left and then goes down.
                case "hubglow" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","HUB"))); then(.05,()->at(1290,1420)); then(2,()->at(960,500)); for(int i=0;i<4;i++) snap(.1,"glow-"+i); for(int i=4;i<8;i++) snap(.4,"glow-"+i); then(.1,()->at(1080,1000)); for(int i=8;i<12;i++) snap(.3,"glow-"+i); snap(.1,"hubglow"); }
                // The card of the kill effects for all of its four blows.
                case "hubkills" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","HUB"))); then(.05,()->at(1290,1420)); then(1.2,()->{}); for(int i=0;i<48;i++) snap(.28,"kill-"+i); snap(.1,"hubkills"); }
                // The dance on the card of the emotes, every twentieth of a second of the video.
                case "hubdance" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","HUB"))); then(1.4,()->{}); for(int i=0;i<137;i++) { double t=i*.05+.001; then(.05,()->((java.lang.reflect.Field)field("HubStage","danced")).setDouble(value("HubStage","scene"),t)); snap(.012,"dance-"+i); } snap(.1,"hubdance"); }
                // Turning the ring of the totems: a step, two steps, a throw and a short pull, where it is and where the camera looks.
                case "totemturn" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","TOTEMS"))); then(2,()->at(1290,300));
                    String[] ways={"step","two","throw","pull","back"}; for(var way:ways) { then(.9,()->System.out.println("NOVA_TURN "+way));
                        then(.01,()->{ var t=get(menu,"totems"); if(way.equals("step")||way.equals("two")) call("TotemStudio",t,"step",1); });
                        if(way.equals("two")) then(.15,()->call("TotemStudio",get(menu,"totems"),"step",1));
                        if(!way.equals("step")&&!way.equals("two")) { double by=way.equals("throw")?-26:way.equals("pull")?-9:9; then(.01,()->call("TotemStudio",get(menu,"totems"),"press",1290.,330.));
                            for(int i=1;i<9;i++) { int k=i; then(.016,()->call("TotemStudio",get(menu,"totems"),"drag",1290+by*k,330.)); }
                            then(way.equals("throw")?.01:.2,()->call("TotemStudio",get(menu,"totems"),"release",1290+by*8,330.)); }
                        for(int i=0;i<40;i++) then(.025,()->{ var t=get(menu,"totems"); System.out.printf(java.util.Locale.ROOT,"NOVA_TURN %.3f %.4f%n",num(get(t,"pos")),num(get(t,"pan"))); }); }
                    snap(.3,"totemturn"); }
                // "All" lines all totems up: from the ring, back to it, and from another group.
                case "totemall" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","TOTEMS"))); then(2,()->{}); totemClick(.1,10); for(int i=0;i<6;i++) snap(.13,"open-"+i); snap(.6,"open"); totemClick(.1,10); for(int i=0;i<4;i++) snap(.16,"close-"+i); snap(.6,"close");
                    totemClick(.1,12); snap(1.3,"mobs"); totemClick(.1,10); for(int i=0;i<8;i++) snap(.12,"from-"+i); snap(.7,"from"); totemClick(.1,11); snap(1.2,"rows-memes"); totemClick(.1,10); snap(1.2,"rows-all"); then(.1,()->totem(104)); then(.02,this::down); then(.05,this::up); snap(1.4,"totemall"); }
                // The cards and the page of the totems in all languages.
                case "hubwords" -> { for(int i=0;i<6;i++) { int l=i; then(.1,()->{ call("Lang",null,"use",l,call("Lang",null,"read",l)); call("NovaScreen",menu,"select",value("Menu","HUB")); }); snap(1.6,"words-"+i); then(.1,()->call("NovaScreen",menu,"select",value("Menu","TOTEMS"))); snap(1.8,"totemwords-"+i); } then(.1,()->call("Lang",null,"use",0,java.util.Map.of())); snap(.3,"hubwords"); }
                case "hubstage" -> { then(0,()->call("NovaScreen",menu,"select",value("Menu","HUB"))); then(.1,()->at(682,700)); then(9,()->{}); snap(.1,"hubstage"); }
                case "totempage" -> { double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))}; then(0,()->put("Totems","enabled",false)); then(.05,()->call("NovaScreen",menu,"select",value("Menu","TOTEMS")));
                    snap(.25,"in-a"); snap(.2,"in-b"); snap(1.6,"ring"); totemClick(.1,22); for(int i=0;i<4;i++) snap(.1,"next-"+i); snap(.8,"next"); totemClick(.1,21); for(int i=0;i<8;i++) snap(.09,"use-"+i); snap(1.2,"used");
                    totemClick(.1,24); snap(.7,"tint"); then(.1,()->totem(30)); then(.05,this::down); then(.1,this::up); snap(.7,"tinted"); totemClick(.1,31); then(.4,()->{});
                    totemClick(.1,25); for(int i=0;i<6;i++) snap(.13,"wall-"+i); snap(.8,"wall"); then(.1,()->totem(109)); snap(.5,"wall-hot"); then(.02,this::down); then(.05,this::up); for(int i=0;i<5;i++) snap(.14,"back-"+i); snap(1,"picked");
                    totemClick(.1,11); for(int i=0;i<5;i++) snap(.12,"group-"+i); snap(1,"memes"); totemClick(.1,12); snap(1.4,"mobs"); totemClick(.1,13); snap(1.4,"mine"); totemClick(.1,10); snap(1.4,"all");
                    click(.1,theme); snap(.12,"theme-a"); snap(.13,"theme-b"); snap(1.2,"light"); totemClick(.1,25); snap(1.5,"light-wall"); totemClick(.1,25); then(1,()->{});
                    totemClick(.1,23); for(int i=0;i<8;i++) snap(.12,"open-"+i); snap(.8,"light-draw"); click(.1,theme); snap(1.3,"draw");
                    totemClick(.1,68); line(.2,new int[]{5,4},new int[]{9,9},new int[]{12,5}); then(.02,()->pixel(12,12)); snap(.04,"line-a"); snap(.4,"line"); totemClick(.1,44+2); then(.1,()->pixel(9,20)); snap(.4,"brush"); totemClick(.1,42); totemClick(.1,70); then(.1,()->pixel(1,1)); then(.05,this::down); then(.05,this::up); snap(.07,"fill-a"); snap(.4,"fill");
                    then(.1,()->press(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE)); for(int i=0;i<8;i++) snap(.12,"close-"+i); snap(1,"kept"); totemClick(.1,27); snap(1,"removed"); snap(.1,"totempage"); }
                case "totemstage0","totemstage1","totemstage2" -> { int k=name.charAt(10)-48; then(0,()->call("NovaScreen",menu,"select",value("Menu","TOTEMS"))); then(1.5,()->{}); if(k>0) totemClick(.1,k==1?25:23); then(1.4,()->at(1290,560));
                    for(int i=0;i<60;i++) { int s=i; then(.05,()->{ at(1290+200*Math.sin(s*.2),560+100*Math.cos(s*.2)); if(k==0 && s%10==0) menu.mouseScrolled(cx,cy,0,-1); }); } snap(.1,name); }
                // The third page of the Studio: "emotepage" takes pictures, "stage0".."stage2" measure one emote.
                case "emotelook" -> { then(0,()->{ put("KillStudio","page",2); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.05,()->at(1330,300)); snap(.5,"a"); snap(.4,"b"); snap(.4,"c"); snap(1.5,"d"); snap(1.5,"e"); then(.1,()->put("EmoteStudio","chosen",java.lang.reflect.Array.getInt(value("EmoteStudio","EMOTES"),2))); snap(1,"f"); snap(1.8,"g"); then(.1,()->put("EmoteStudio","chosen",java.lang.reflect.Array.getInt(value("EmoteStudio","EMOTES"),1))); then(.3,()->{}); for(int i=0;i<9;i++) then(.03,()->{ at(1330,300); menu.mouseScrolled(cx,cy,0,-1); }); snap(2.5,"h"); then(.05,this::down); for(int i=0;i<=40;i++) { int k=i; then(.008,()->{ at(1330+k*6,300+k*3); drag(); }); } then(.1,this::up); snap(1,"i"); }
                case "emotepage" -> { int cage=((Number)value("EmoteWheel","CAGE")).intValue(); double[] theme={num(value0("THEME_X")),num(value0("THEME_Y"))};
                    then(0,()->{ put("KillStudio","page",2); put("EmoteStudio","chosen",cage); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.05,()->at(1330,300));
                    snap(.25,"open-a"); snap(.35,"open-b"); snap(.5,"open-c"); for(int i=0;i<9;i++) snap(.5,"cage-"+i);
                    emoteClick(.1,0,150,250); then(.1,()->at(1330,300)); snap(.2,"change"); for(int i=0;i<10;i++) snap(.55,"cigar-"+i);
                    emoteClick(.1,0,150,370); then(.1,()->at(1330,300)); for(int i=0;i<10;i++) snap(.55,"eyes-"+i);
                    emoteClick(.1,0,150,130); emoteClick(.3,2,450,38); then(.05,()->emote(2,220,38)); snap(.3,"bar"); then(.05,this::down); then(.1,()->{ emote(2,260,38); drag(); }); snap(.3,"scrub"); then(.05,this::up); emoteClick(.2,2,38,38); snap(.4,"pause");
                    emoteClick(.1,1,140,540); snap(.5,"four"); carry(.1,0,150,250,3,"carry"); snap(.4,"dropped"); carry(.1,0,150,130,1,"carry2"); snap(.4,"dropped2");
                    emoteClick(.1,1,438,540); then(.1,()->at(1100,300)); snap(1.4,"window"); then(.05,this::esc); snap(.7,"closed");
                    for(int i=0;i<5;i++) then(.03,()->{ emote(2,320,-300); menu.mouseScrolled(cx,cy,0,1); }); snap(1,"near"); for(int i=0;i<9;i++) then(.03,()->menu.mouseScrolled(cx,cy,0,-1)); snap(1,"far");
                    emoteClick(.1,2,535,38); then(.7,()->at(1330,300)); then(.05,this::down); for(int i=0;i<=40;i++) { int k=i; then(.008,()->{ at(1330+k*6,300+k*3); drag(); }); } then(.1,this::up); snap(.9,"turned"); emoteClick(.1,2,535,38);
                    click(.1,theme); then(.1,()->at(1330,300)); snap(1.4,"light"); then(.1,()->{ var q=slot4(2); emote(1,q[0],q[1]); }); snap(.4,"light-hot"); click(.1,theme); then(1,()->{}); }
                // What the search and the other pages show of the effects that live in the Studio.
                case "moved" -> { for(int p:new int[]{0,COMBAT,PLAYERS}) { then(.1,()->call("NovaScreen",menu,"select",p)); then(.1,()->at(1200,1390)); snap(1.2,"moved-"+p); }
                    for(String word:new String[]{"constellation","shatter","execution","emote","kill"}) { then(.1,()->call("NovaScreen",menu,"select",COMBAT)); then(.5,()->call("NovaScreen",menu,"focusSearch",System.nanoTime())); then(.4,()->{ for(char c:word.toCharArray()) menu.charTyped(new net.minecraft.client.input.CharacterEvent(c)); });
                        snap(1.2,"find-"+word); then(.05,()->call("NovaScreen",menu,"openResult",0)); snap(1.8,"found-"+word); then(.05,this::esc); then(.5,()->{}); } }
                case "emoteplay" -> { then(0,()->put("KillStudio","page",2)); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(2,()->{});
                    emoteClick(.1,2,650,38); for(int i=0;i<7;i++) snap(.7,"play-"+i); then(.1,()->Minecraft.getInstance().gui.setScreen(menu=create())); then(.8,()->{}); }
                case "stage0","stage1","stage2" -> { int k=name.charAt(5)-'0'; then(0,()->{ put("KillStudio","page",2); put("EmoteStudio","chosen",java.lang.reflect.Array.getInt(value("EmoteStudio","EMOTES"),k)); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(12,()->{}); }
                case "lobbypage" -> { then(.05,()->call("NovaScreen",menu,"select",value("Menu","FRIENDS"))); then(10,()->{}); }
                case "killshots","killwide" -> {
                    then(0,()->{ put("Studio","pose",0); put("KillStudio","page",0); put("KillStudio","chosen",0); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(1.2,()->at(1330,700)); snap(1.2,"page0");
                    then(.1,()->at(1460,64)); then(.012,this::down); then(.05,this::up); snap(.10,"turn-a"); snap(.12,"turn-b"); snap(.25,"turn-c");
                    then(.1,()->at(1330,500)); snap(2.4,"stars-stand");
                    if(name.equals("killwide")) { snap(1.7,"stars-dead"); break; }
                    snap(.9,"stars-late"); for(int i=0;i<8;i++) snap(.4,"stars-"+i);
                    then(.1,()->at(560,400)); snap(1.5,"cursor-left"); then(.1,()->at(2100,900)); snap(1.5,"cursor-right");
                    kill(.1,1,0); then(.1,()->at(1330,1390)); snap(2.8,"glass-hits"); for(int i=0;i<8;i++) snap(.4,"glass-"+i);
                    kill(.1,2,0); then(.1,()->at(1330,1390)); snap(.9,"shot-stand"); for(int i=0;i<12;i++) snap(.32,"shot-"+i);
                    kill(.1,2,20); snap(1.2,"window-shot"); kill(.1,0,0); then(.1,()->at(700,500)); snap(3.2,"window-stars");
                    then(.05,this::esc); then(.6,()->at(1330,400)); then(.05,this::down);
                    for(int i=0;i<=60;i++) { int k=i; then(.008,()->{ at(1330+k*5.5,400-k*.5); drag(); }); } then(.1,this::up); snap(.8,"turned-1");
                    then(.1,()->at(1330,400)); then(.05,this::down); for(int i=0;i<=60;i++) { int k=i; then(.008,()->{ at(1330+k*5.5,400+k*2); drag(); }); } then(.1,this::up); snap(.8,"turned-2");
                    kill(.1,3,40); snap(1.2,"front");
                    then(.1,()->at(1330,560)); for(int i=0;i<6;i++) then(.03,()->menu.mouseScrolled(cx,cy,0,1)); snap(1.2,"near"); for(int i=0;i<12;i++) then(.03,()->menu.mouseScrolled(cx,cy,0,-1)); snap(1.2,"far");
                    kill(.1,3,40); then(1.2,()->{});
                    click(.1,new double[]{value0("THEME_X"),value0("THEME_Y")}); snap(.2,"theme-a"); snap(1.4,"theme-b");
                    kill(.1,1,20); snap(1.3,"theme-window"); then(.05,this::esc); then(.4,()->{});
                    click(.1,new double[]{1200,64}); snap(.8,"back"); 
                }
                // The card and the window of Boss Bars in both themes, and its two looks.
                case "viewmodel" -> {
                    page(0,FIRST); snap(1.2,"vm-page"); double[] theme={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for(var mode:new String[]{"dark","light"}) {
                        then(0,()->{ var p=value("Panels","VIEW_MODEL"); int i=java.util.Arrays.asList((Object[])value("Panels","FIRST")).indexOf(p)+5; var q=gear(i); at(q[0],q[1]); }); then(.02,this::down); then(.05,this::up); snap(1.5,"vm-"+mode+"-0");
                        for(int part=1;part<3;part++) { double u=part==1?.5:.83; then(.1,()->{ var p=value("Panels","VIEW_MODEL"); inDialog(u,num(get(get(p,"group"),"cy"))/num(get(p,"height"))); }); then(.05,this::down); then(.05,this::up); then(.5,()->{}); int k=part;
                            then(.1,()->{ var p=value("Panels","VIEW_MODEL"); inDialog(.62,num(get(java.lang.reflect.Array.get(get(p,"dials"),k==1?4:6),"cy"))/num(get(p,"height"))); }); then(.05,this::down); then(.05,this::up); snap(1,"vm-"+mode+"-"+part); }
                        then(.1,()->{ var p=value("Panels","VIEW_MODEL"); inDialog(.73,num(get(get(p,"hand"),"cy"))/num(get(p,"height"))); }); then(.05,this::down); then(.05,this::up); snap(1,"vm-"+mode+"-off");
                        then(.1,this::esc); click(.5,theme); then(1,()->{});
                    }
                    snap(.4,"viewmodel");
                }
                case "bossbars" -> {
                    page(0,VISUAL); snap(1.2,"page"); double[] theme={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for(var mode:new String[]{"dark","light"}) {
                        click(.4,gear(13)); snap(1.5,mode+"-0"); snap(3,mode+"-1"); if(mode.equals("light")) for(int part=0;part<2;part++) { double u=part==0?.27:.73; then(.1,()->{ var panel=value("Panels","BOSS_BARS"); inDialog(u,num(get(get(panel,"what"),"cy"))/num(get(panel,"height"))); }); then(.05,this::down); then(.05,this::up); snap(1,"light-off"+part); }
                        for(double u:new double[]{.75,.25}) { then(.1,()->{ var panel=value("Panels","BOSS_BARS"); inDialog(u,num(get(get(panel,"look"),"cy"))/num(get(panel,"height"))); }); then(.05,this::down); then(.05,this::up); snap(1.2,mode+(u>.5?"-original":"-glass")); }
                        then(.1,this::esc); click(.5,theme); then(1,()->{});
                    }
                    snap(.4,"bossbars");
                }
                // One whole scene in the Studio after a click on "again", not muted, and the sounds in it.
                case "domainsound","rasensound","chisound","holsound" -> { int card=name.equals("holsound")?6:name.equals("chisound")?5:name.equals("rasensound")?4:3; if(card>3) film=card==4?"RASENGAN":card==6?"HOLLOW":"CHIDORI"; then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",card); call("KillStudio",null,"choose",0); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(3,()->{ ears(Minecraft.getInstance(),"arena"); });
                    then(1,()->{ call("KillStudio",get(menu,"kills"),"again"); System.out.println("NOVA_SMOKE sound again"); }); for(int i=0;i<1700;i++) then(.02,()->ears(Minecraft.getInstance(),"arena")); }
                // Every moment of the Domain Expansion: in the film, through the own eyes and with a free camera. "domainlook" shows its card and its window.
                case "domain","domainback","domainfirst","domainfree","domainshort" -> {
                    then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",3); call("KillStudio",null,"choose",name.equals("domainback")?3:name.equals("domainfirst")?1:name.equals("domainfree")?2:0); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.4,"stand"); then(.05,()->call("KillStudio",get(menu,"kills"),"again")); then(1,()->{});
                    double[] when=DOMAIN; for(double t:when) { then(.02,()->{ var show=get(value("Panels","SUKUNA"),"arena"); var f=show.getClass().getDeclaredField("t"); f.setAccessible(true); f.setDouble(show,t); }); snap(.05,"d"+(int)Math.round(1000+t*100)); }
                }
                // The same of the Rasengan, "rasenback", "rasenfirst", "rasenfree", "rasenshort"; "rasenroom" and "rasendojo" in the other two places.
                case "rasen","rasenback","rasenfirst","rasenfree","rasenshort","rasenroom","rasendojo" -> {
                    then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",4); put("KillStudio","scene",name.equals("rasenroom")?1:name.equals("rasendojo")?2:0); call("KillStudio",null,"choose",name.equals("rasenback")?3:name.equals("rasenfirst")?1:name.equals("rasenfree")?2:0); var way=get(value("Panels","RASENGAN"),"length"); var f0=way.getClass().getDeclaredField("value"); f0.setAccessible(true); f0.setInt(way,name.equals("rasenshort")?1:0); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.4,"rstand"); then(.05,()->call("KillStudio",get(menu,"kills"),"again")); then(1,()->{});
                    double[] when=RASEN; for(double t:when) { then(.02,()->{ var show=get(value("Panels","RASENGAN"),"arena"); var f=show.getClass().getDeclaredField("t"); f.setAccessible(true); f.setDouble(show,t); }); snap(.05,"r"+(int)Math.round(1000+t*100)); }
                }
                // The same of the Chidori. The first picture says when everything happens.
                case "chi","chiback","chifirst","chifree","chishort","chiroom","chidojo" -> {
                    then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",5); put("KillStudio","scene",name.equals("chiroom")?1:name.equals("chidojo")?2:0); call("KillStudio",null,"choose",name.equals("chiback")?3:name.equals("chifirst")?1:name.equals("chifree")?2:0); var way=get(value("Panels","CHIDORI"),"length"); var f0=way.getClass().getDeclaredField("value"); f0.setAccessible(true); f0.setInt(way,name.equals("chishort")?1:0); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.4,"rstand"); then(.05,()->call("KillStudio",get(menu,"kills"),"again")); then(1,()->{});
                    then(.02,()->{ var s=get(get(value("Panels","CHIDORI"),"arena"),"scene"); var b=new StringBuilder("NOVA_SMOKE chidori"); for(String n:new String[]{"cut","lit","go","hit","burst","leaves","lands","end"}) b.append(' ').append(n).append(' ').append(String.format("%.2f",num(get(s,n)))); System.out.println(b); });
                    double[] when=CHIDORI; for(double t:when) { then(.02,()->{ var show=get(value("Panels","CHIDORI"),"arena"); var f=show.getClass().getDeclaredField("t"); f.setAccessible(true); f.setDouble(show,t); }); snap(.05,"r"+(int)Math.round(1000+t*100)); }
                }
                // The same of Hollow Purple. The first picture says when everything happens.
                case "hol","holback","holfirst","holfree","holshort","holroom","holdojo" -> {
                    then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",6); put("KillStudio","scene",name.equals("holroom")?1:name.equals("holdojo")?2:0); call("KillStudio",null,"choose",name.equals("holback")?3:name.equals("holfirst")?1:name.equals("holfree")?2:0); var way=get(value("Panels","HOLLOW"),"length"); var f0=way.getClass().getDeclaredField("value"); f0.setAccessible(true); f0.setInt(way,name.equals("holshort")?1:0); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(2.4,"rstand"); then(.05,()->call("KillStudio",get(menu,"kills"),"again")); then(1,()->{});
                    then(.02,()->{ var s=get(get(value("Panels","HOLLOW"),"arena"),"scene"); var b=new StringBuilder("NOVA_SMOKE hollow"); for(String n:new String[]{"touch","born","says","shot","reach","past","blast","end"}) b.append(' ').append(n).append(' ').append(String.format("%.2f",num(get(s,n)))); System.out.println(b); });
                    double[] when=HOLLOW; for(double t:when) { then(.02,()->{ var show=get(value("Panels","HOLLOW"),"arena"); var f=show.getClass().getDeclaredField("t"); f.setAccessible(true); f.setDouble(show,t); }); snap(.05,"r"+(int)Math.round(1000+t*100)); }
                }
                // Clicks on the real switch of every kill effect, there and back, then settings with all of them on.
                case "killonly" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); for(var f:new String[]{"EXECUTION","SUKUNA","RASENGAN","CHIDORI","HOLLOW"}) killOn(f,false); put("Shatter","enabled",false); put("Constellations","enabled",false); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(2,()->killsOn("start"));
                    for(int i:new int[]{0,1,2,3,4,5,6,2,6,5,3,2,2}) { kill(.4,i,10); then(.4,()->killsOn("clicked "+i)); } snap(1,"cards");
                    then(.1,()->{ var p=new java.util.Properties(); for(var k:new String[]{"execution","sukuna","rasengan","chidori","hollow"}) p.setProperty(k,"true"); put("Shatter","enabled",true); put("Constellations","enabled",true); call("Panels",null,"load",p); killsOn("loaded with all seven"); });
                    then(.1,()->{ put("Shatter","enabled",true); put("Constellations","enabled",true); call("Panels",null,"load",new java.util.Properties()); killsOn("loaded with the first two"); }); then(.5,()->{}); }
                case "rasenlook","chilook","hollook" -> { int card=name.equals("hollook")?6:name.equals("chilook")?5:4; then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(1.5,"cards");
                    kill(.1,card,0); then(.1,()->at(1330,1390)); snap(1.0,"chosen"); kill(.1,card,20); for(int i=0;i<9;i++) snap(1,"window-"+(10+i)); click(.1,new double[]{value0("THEME_X"),value0("THEME_Y")}); snap(1.6,"light"); }
                case "domainlook" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); }); then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.1,()->at(1330,1390)); snap(1.5,"cards");
                    kill(.1,3,0); then(.1,()->at(1330,1390)); snap(1.0,"chosen"); kill(.1,3,20); for(int i=0;i<12;i++) snap(1,"window-"+(10+i)); click(.1,new double[]{value0("THEME_X"),value0("THEME_Y")}); snap(1.6,"light"); }
                case "kills0","kills1","kills2","kills3" -> {
                    int k=name.charAt(5)-'0'; then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",k); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(12,()->{});
                }
                case "studio","studiowings","studiofull" -> {
                    then(0,()->{ for(var c:new String[]{"Trails","Auras","JumpPulse","Wings","Hands"}) put(c,"enabled",name.equals("studiofull") || c.equals("Wings") && name.equals("studiowings"));
                        put("Wings","style",1); put("Studio","pose",0); put("Studio","spin",false); });
                    then(.05,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(5,()->{});
                }
                case "cursor" -> { for(int p:new int[]{VISUAL,HUD,PLAYERS,FIRST,COMBAT}) { page(0,p); then(.7,()->{}); gridSweep(p); sideSweep(); } }
                case "wide" -> { double[] q={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for(int s=0;s<2;s++) { String m=s==0?"d":"l";
                        for(int p=0;p<15;p++) { int k=p; then(.05,()->call("NovaScreen",menu,"select",k)); then(.05,()->at(1300,1392)); if (k==9) { for(int j=0;j<3;j++) { int o=j; then(.05,()->{ call("NovaScreen",menu,"select",0); put("KillStudio","page",o); }); then(.3,()->call("NovaScreen",menu,"select",9)); then(.05,()->at(1300,1392)); snap(2.6,m+"-9"+o); } } else snap(k==0||k==11||k==13?2.2:1.0,m+"-"+k); }
                        then(.1,()->call("NovaScreen",menu,"focusSearch",System.nanoTime())); then(.4,()->{ for(char c:"sh".toCharArray()) menu.charTyped(new net.minecraft.client.input.CharacterEvent(c)); }); snap(1.2,m+"-find"); then(.05,this::esc); then(.4,()->{});
                        then(.1,()->call("NovaScreen",menu,"select",VISUAL)); then(.6,()->{}); click(.1,q); then(1.2,()->{}); } }
                case "find" -> { for(String word:new String[]{"sh","kill","constellation","налаштування меню"}) { then(.1,()->call("NovaScreen",menu,"focusSearch",System.nanoTime())); then(.4,()->{ for(char c:word.toCharArray()) menu.charTyped(new net.minecraft.client.input.CharacterEvent(c)); }); snap(1.2,"word"+word.length()); then(.05,this::esc); then(.4,()->{}); } }
                case "backs" -> { for(int i=0;i<4;i++) { int k=i; then(.1,()->{ call("NovaScreen",menu,"select",0); call("HudSettings",null,"lobby",k); }); then(.4,()->call("NovaScreen",menu,"select",value("Menu","FRIENDS"))); then(.05,()->at(1300,20)); snap(4.5,"lobby-"+k); } }
                // Lit things from close by, in every scene: nothing on them may look like grain, spots or stripes.
                case "grain" -> { for(int i=0;i<4;i++) { int p=i; then(.1,()->{ call("NovaScreen",menu,"select",0); put("KillStudio","page",p==3?2:1); put("KillStudio","chosen",0); if(p<3) put("KillStudio","scene",p); });
                        then(.4,()->call("NovaScreen",menu,"select",value("Menu","STUDIO"))); then(.05,()->at(1330,p==3?300:560)); if(p==3) snap(3.2,"wide-3"); else snap(1.6,"wide-"+p); for(int k=0;k<6;k++) then(.03,()->menu.mouseScrolled(cx,cy,0,1)); snap(.6,"near-"+p); } }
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
                case "stars" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",0); }); page(0,STUDIO); then(1.5,()->System.out.println("NOVA_SMOKE stars before "+((java.lang.reflect.Field)field("Constellations","enabled")).get(null)));
                    snap(.1,"card"); kill(.1,0,10); then(.6,()->System.out.println("NOVA_SMOKE stars after "+((java.lang.reflect.Field)field("Constellations","enabled")).get(null)));
                    kill(.1,0,20); for(int i=0;i<4;i++) { int k=i; then(.05,()->inDialog(.19+.31*Math.min(k,2),.25)); snap(1.6,"panel-"+i); }
                    then(.05,this::esc); then(.4,()->{}); }
                case "shatter" -> { then(0,()->{ put("KillStudio","page",1); put("KillStudio","chosen",1); }); page(0,STUDIO); then(1.5,()->System.out.println("NOVA_SMOKE shatter before "+((java.lang.reflect.Field)field("Shatter","enabled")).get(null)));
                    snap(.1,"card"); kill(.1,1,10); then(.6,()->System.out.println("NOVA_SMOKE shatter after "+((java.lang.reflect.Field)field("Shatter","enabled")).get(null)));
                    kill(.1,1,20); for(int i=0;i<3;i++) { int k=i; then(.05,()->inDialog(.19+.31*k,.25)); snap(1.6,"panel-"+i); snap(1.2,"panel-"+i+"b"); snap(.5,"panel-"+i+"c"); }
                    then(.05,this::esc); then(.4,()->{}); }
                case "aura" -> { page(0,STUDIO); then(.9,()->{}); tile(.1,1); snap(1.8,"aura"); }
                case "pearl" -> { page(0,COMBAT); then(.9,()->System.out.println("NOVA_SMOKE pearl before "+((java.lang.reflect.Field)field("PearlHelper","enabled")).get(null)));
                    snap(.1,"card"); click(.1,toggle(1)); then(.6,()->System.out.println("NOVA_SMOKE pearl after "+((java.lang.reflect.Field)field("PearlHelper","enabled")).get(null)));
                    click(.1,gear(1)); for(int i=0;i<3;i++) { int k=i; then(.05,()->inDialog(.19+.31*k,.25)); snap(1.6,"panel-"+i); snap(1.1,"panel-"+i+"b"); }
                    then(.05,()->{ var d=get(menu,"tracker"); var c=Class.forName("nova.visuals.PearlHelper"); var y=c.getDeclaredField("COLORS"); y.setAccessible(true);
                        inDialog(617./760,y.getInt(null)/num(call("TrackerDialog",d,"height"))); }); then(.012,this::down); then(.05,this::up);
                    then(.3,()->System.out.println("NOVA_SMOKE pearl color "+((java.lang.reflect.Field)field("PearlHelper","custom")).get(null))); snap(1.6,"rgb"); snap(1.1,"rgbb");
                    then(.05,this::esc); then(.4,()->{}); }
                case "theme" -> { page(0,VISUAL); then(.8,()->{}); double[] q={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    for(int k=0;k<4;k++) { then(.2,()->at(1200,800)); click(.2,q); then(.75,()->{}); } }
                // The change of the theme in the middle of its circle: "reveal" on the Studio with and without windows, in the search, back again and with another page.
                case "reveal" -> { double[] q={num(value0("THEME_X")),num(value0("THEME_Y"))}; int studio=((Number)value("Menu","STUDIO")).intValue();
                    for(int j=0;j<3;j++) { int o=j; then(.05,()->{ call("NovaScreen",menu,"select",0); put("KillStudio","page",o); }); then(.3,()->call("NovaScreen",menu,"select",studio)); then(2.2,()->at(1300,1392));
                        for(int s=0;s<2;s++) { click(.3,q); snap(.13,"page"+j+s+"-a"); snap(.13,"page"+j+s+"-b"); then(.9,()->{}); }
                        if(j==0) tile(.1,1); else if(j==1) kill(.1,1,20); else emoteClick(.1,1,438,540);
                        then(1.4,()->{}); for(int s=0;s<2;s++) { click(.3,q); snap(.13,"window"+j+s+"-a"); snap(.13,"window"+j+s+"-b"); snap(.7,"window"+j+s+"-c"); }
                        if(j==2) { click(.3,q); then(.1,()->{}); click(.1,q); snap(.02,"back-a"); snap(.1,"back-b"); snap(.05,"back-c"); snap(.05,"back-d"); snap(.6,"back-e"); }
                        then(.05,this::esc); then(.5,()->{}); }
                    page(0,VISUAL); then(.6,()->call("NovaScreen",menu,"focusSearch",System.nanoTime())); then(.4,()->{ for(char c:"sh".toCharArray()) menu.charTyped(new net.minecraft.client.input.CharacterEvent(c)); }); then(1.2,()->{});
                    for(int s=0;s<2;s++) { click(.3,q); snap(.2,"find"+s+"-a"); snap(.15,"find"+s+"-b"); then(.9,()->{}); }
                    then(.05,()->call("NovaScreen",menu,"focusSearch",System.nanoTime())); then(.05,this::esc); then(.6,()->{});
                    for(int s=0;s<2;s++) { int t=s; click(.3,q); then(.08,()->call("NovaScreen",menu,"select",t==0?HUD:studio)); snap(.06,"turn"+s+"-a"); snap(.1,"turn"+s+"-b"); snap(.15,"turn"+s+"-c"); snap(1,"turn"+s+"-d"); } }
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
                case "cfgopen" -> { page(0,VISUAL); then(1.5,()->{}); double[] open={num(value("Menu","CONFIG_X")),num(value("Menu","THEME_Y"))}; for(int i=0;i<4;i++) { click(.6,open); then(.8,this::esc); } snap(.8,"cfgopen"); }
                // The window Configs: save, apply, undo, update, rename and remove, all with the mouse. The service is not asked.
                case "configs" -> {
                    page(0,VISUAL); then(.8,()->{}); double[] open={num(value("Menu","CONFIG_X")),num(value("Menu","THEME_Y"))},theme={num(value("Menu","THEME_X")),num(value("Menu","THEME_Y"))};
                    click(.2,open); snap(1.4,"cfg-empty");
                    then(.1,()->put2("name","Evening")); config("name",675); config("saved"); snap(.3,"cfg-saved"); snap(1.6,"cfg-one");
                    then(.1,()->{ put("MediaHud","enabled",!(Boolean)((java.lang.reflect.Field)field("MediaHud","enabled")).get(null)); put("Minimap","enabled",!(Boolean)((java.lang.reflect.Field)field("Minimap","enabled")).get(null)); put("TimeWeather","enabled",true); put("TimeWeather","timeMode",3); effect("SKY",true,0); });
                    then(.1,this::esc); click(.6,open); then(.6,()->put2("name","")); config("name",675); config("second"); snap(2,"cfg-two");
                    row(1,0); config("chosen first"); snap(.6,"cfg-chosen");
                    config("commands",883); config("applied"); snap(.3,"cfg-applied"); snap(1.8,"cfg-undo");
                    config("commands",883); config("undone"); snap(.6,"cfg-undone");
                    row(1,0); config("commands",1561); config("asked"); snap(.3,"cfg-ask"); config("commands",1561); config("updated"); snap(.4,"cfg-updated");
                    row(0,1); then(.2,()->put2("rename","Night")); config("rename",675); config("renamed"); snap(.8,"cfg-renamed");
                    config("commands",1335); config("friends"); snap(.12,"cfg-moves"); snap(.9,"cfg-friends"); then(.1,this::back); config("back"); 
                    then(.1,()->put2("code","hello")); snap(.5,"cfg-code");
                    row(0,2); snap(.3,"cfg-remove"); row(0,2); config("removed"); then(.1,()->{ put("TimeWeather","timeMode",1); put("TimeWeather","weatherMode",2); }); config("name",675); snap(2.4,"cfg-rain"); then(.1,()->{ put("TimeWeather","weatherMode",1); put("TimeWeather","timeMode",2); put("FogPanel","enabled",true); }); config("name",675); snap(2.4,"cfg-fog");
                    then(.1,this::esc); click(.6,theme); then(1.2,()->{}); click(.1,open); snap(1.6,"cfg-light"); then(.1,this::esc); snap(.8,"configs");
                }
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
        private int scene=-1,titles;
        private long gpuTotal; private int gpuCount;
        private com.mojang.blaze3d.systems.TimerQuery timer;
        private void check(Minecraft mc) throws Exception {
            if(mc.gui.overlay()!=null || System.nanoTime()<next)return;
            Screen screen=mc.gui.screen();
            // "title": the title screen with the account, its window, and the screen of the game when the one of Nova is off.
            if(step==0 && java.util.Arrays.asList(scenes).contains("title") && titles<8) {
                if(titles==0 && !(screen instanceof TitleScreen)) return;
                var on=(java.lang.reflect.Field)field("Panel","enabled"); Object nova=value("Panels","TITLE_SCREEN");
                switch(titles++) {
                    case 0 -> { mc.getWindow().setWindowed(Integer.getInteger("nova.w"),Integer.getInteger("nova.h")); next=System.nanoTime()+3_000_000_000L; }
                    case 1 -> { shot(mc,"title"); call("TitleMenu",null,"accounts"); next=System.nanoTime()+2_000_000_000L; }
                    case 2 -> { shot(mc,"title-window"); mc.gui.setScreen(new TitleScreen()); next=System.nanoTime()+500_000_000L; }
                    case 3 -> { call("AccountSwitcher",value("Panels","ACCOUNT_SWITCHER"),"use","Dragon_Rider_77"); next=System.nanoTime()+1_500_000_000L; }
                    case 4 -> { shot(mc,"title-other"); on.set(nova,false); mc.gui.setScreen(new TitleScreen()); next=System.nanoTime()+2_500_000_000L; }
                    case 5 -> { shot(mc,"title-vanilla"); call("AccountSwitcher",value("Panels","ACCOUNT_SWITCHER"),"restore"); on.set(nova,true); mc.gui.setScreen(new TitleScreen()); next=System.nanoTime()+1_000_000_000L; }
                    default -> titles=8;
                }
                return;
            }
            // "backs": all backgrounds of the title screen and of the lobby.
            if(step==0 && scenes[0].equals("backs") && titles<9) {
                if(titles==0 && !(screen instanceof TitleScreen)) return;
                if(titles==0) mc.getWindow().setWindowed(Integer.getInteger("nova.w"),Integer.getInteger("nova.h"));
                else if(titles%2==0) shot(mc,"back-"+(titles/2-1));
                if(titles%2==0 && titles<8) { Object choice=get(value("Panels","TITLE_SCREEN"),"scene"); var f=choice.getClass().getDeclaredField("value"); f.setAccessible(true); f.setInt(choice,titles/2); }
                next=System.nanoTime()+(titles%2==0?4_500_000_000L:100_000_000L); titles++;
                return;
            }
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
    "-Dnova.smoke.theme=$variant", "-Dnova.window=keep",
    "-Dnova.smoke.short=$($ShortView.IsPresent.ToString().ToLowerInvariant())",
    "-Xmx$Heap", "-Dnova.moments=$Moments", "-Dnova.scenes=$Scenes", "-Dnova.seconds=$Seconds", "-Dnova.load=$Load", "-Dnova.w=$Width", "-Dnova.h=$Height", '-Xss1M', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED',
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
        'tutorialStep:none', 'soundCategory_master:0.0','soundCategory_music:0.0','soundCategory_record:0.0','soundCategory_ambient:0.0', 'maxFps:260', 'enableVsync:false', "guiScale:$GuiScale"
        if($View -gt 20) {
            # The user's own graphics settings, read-only.
            Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\options.txt" | Where-Object {
                $_ -match '^(simulationDistance|entityDistanceScaling|biomeBlendRadius|mipmapLevels|ao|renderClouds|cloudRange|cutoutLeaves|improvedTransparency|maxAnisotropyBit|textureFiltering|weatherRadius|entityShadows|vignette|menuBackgroundBlurriness|prioritizeChunkUpdates|particles|fov|chunkSectionFadeInTime):' }
        } else { 'simulationDistance:5'; 'menuBackgroundBlurriness:0' }
        if($Vulkan) { 'preferredGraphicsBackend:"vulkan"' }
    ) | Set-Content "$game\options.txt" -Encoding ascii
    $started = [DateTime]::UtcNow
    if (Test-Path "$game\config\nova-visuals-update") { Remove-Item "$game\config\nova-visuals-update" -Recurse }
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



