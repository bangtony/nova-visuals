param(
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ShortView,
    [string]$Tag='base',
    [string]$Jar='',
    [string]$Scenes='star0,star1,star2',
    [int]$Seconds=11,
    [int]$Load=7000,
    [int]$View=10,
    [string]$Heap='3G',
    [switch]$Jfr,
    [switch]$Profile,
    [switch]$Freeze,
    [switch]$Mid,
    [switch]$Dense,
    [string]$X='327.5',
    [string]$Z='291.5',
    [int]$Width = 1920,
    [int]$Height = 1009,
    [int]$GuiScale = 2,
    [int]$TimeoutSeconds = 400
)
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
        private int acted;
        private net.minecraft.client.player.RemotePlayer bot;
        private int hits; private boolean killed;
        private static final double[] SHOTS={1.62,3.4,6.6, 7.02,7.08,7.2,7.5,8.2};
        private void hit(Minecraft mc,net.minecraft.world.entity.LivingEntity e,int i) throws Exception {
            // Aim at a different part of the body for every hit.
            double yaw=8*Math.sin(i*2.4),pitch=6+11*Math.sin(i*1.7);
            mc.player.setYRot((float)(180+yaw*.55)); mc.player.setXRot((float)pitch);
            var m=Class.forName("nova.visuals.ConstellationRenderer").getDeclaredMethod("hit",net.minecraft.world.entity.LivingEntity.class);
            m.setAccessible(true); m.invoke(null,e);
            mc.player.setYRot(180); mc.player.setXRot(VIEW);
        }
        private static final float VIEW=-1;
        private long lastTick=-1; private double worst,total,turn; private int seen0,shots0; private static final double CX=327.5,CZ=289;
        // pvp<style>: both players sprint, circle and jump, and the target dies in motion. Moves happen on ticks, as in the game.
        private void pvp(Minecraft mc,String scene,double t) throws Exception {
            long tick=mc.level.getGameTime(); int y=mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,(int)CX,(int)CZ);
            if(acted==0) { acted=1; hits=shots0=seen0=0; worst=total=turn=0; killed=false; lastTick=-1;
                bot=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(new java.util.UUID(7,7),"Target"));
                bot.setId(-777); bot.setPos(CX,y,CZ); bot.setOldPosAndRot();
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                mc.level.addEntity(bot); bot.setHealth(20); }
            mc.player.getAbilities().flying=true; mc.player.setDeltaMovement(0,0,0);
            if(tick!=lastTick) { lastTick=tick; double s=tick*.05;
                // A figure eight at sprint speed for the target, a tighter circle around it for the player.
                double bx=CX+3.4*Math.sin(s*1.7),bz=CZ+2.2*Math.sin(s*3.4),a=s*1.5+Math.sin(s*2.2);
                double hop=(s%.6)/.6,hop2=((s+.2)%.6)/.6;
                if(!killed) bot.setPos(bx,y+5*hop*(1-hop),bz);
                mc.player.setPos(bot.getX()+3.2*Math.sin(a),y+5*hop2*(1-hop2),bot.getZ()+3.2*Math.cos(a)); }
            float part=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            var e=mc.player.getEyePosition(part); var b=bot.getPosition(part);
            // Hands lag a little behind the enemy, so the hits land on different parts.
            mc.player.setYRot((float)(Math.toDegrees(Math.atan2(-(b.x-e.x),b.z-e.z))+4*Math.sin(t*5))); mc.player.setXRot((float)(Math.toDegrees(Math.atan2(e.y-b.y-1.1,Math.hypot(b.x-e.x,b.z-e.z)))+5*Math.sin(t*3.7)));
            mc.player.yRotO=mc.player.getYRot(); mc.player.xRotO=mc.player.getXRot();
            if(hits<12 && t>.8+.5*hits) { hits++; var m=Class.forName("nova.visuals.ConstellationRenderer").getDeclaredMethod("hit",net.minecraft.world.entity.LivingEntity.class); m.setAccessible(true); m.invoke(null,bot); }
            var list=(java.util.List<?>)((java.lang.reflect.Field)field("ConstellationRenderer","figures")).get(null);
            if(!killed && t>1.5 && !list.isEmpty()) { var f=list.get(0); double[] v=new double[4]; int i=0;
                for(var n:new String[]{"x","z","yaw","y"}) { var q=f.getClass().getDeclaredField(n); q.setAccessible(true); v[i++]=q.getDouble(f); }
                double d=Math.hypot(v[0]-b.x,v[1]-b.z); worst=Math.max(worst,d); total+=d; seen0++;
                turn=Math.max(turn,Math.abs(Math.IEEEremainder(Math.atan2(e.x-b.x,e.z-b.z)-v[2],2*Math.PI))); }
            double[] at={2.5,3.6,4.3,5.2,6.0,6.8,7.28,7.5};
            if(!killed && t>7.2) { killed=true; bot.setHealth(0); System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE %s off centre mean %.3f max %.3f blocks, turned away max %.0f deg%n",scene,total/seen0,worst,Math.toDegrees(turn)); }
            while(shots0<at.length && t>at[shots0]) shot(mc,scene+"-"+shots0++);
        }
        // star<style>: a whole fight with a kill. hold<style>: a full figure, for measuring. base: the same view without it.
        private void acts(Minecraft mc,String scene,double t) throws Exception {
            if(scene.startsWith("pvp")) { pvp(mc,scene,t); return; }
            if(scene.startsWith("heal")) {
                int y=mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,327,287);
                mc.player.getAbilities().flying=true; mc.player.setPos(327.5,y,291.5); mc.player.setDeltaMovement(0,0,0); mc.player.setXRot(VIEW); mc.player.setYRot(180);
                if(acted==0) { acted=1; hits=shots0=0;
                    bot=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(new java.util.UUID(7,7),"Target"));
                    bot.setId(-777); bot.setPos(327.5,y,287.2); bot.setOldPosAndRot(); mc.level.addEntity(bot); bot.setHealth(20); }
                bot.setPos(327.5,y,287.2);
                if(hits<8 && t>.6+.4*hits) { hit(mc,bot,hits++); bot.setHealth(20-2*hits); }
                double[] at={4.8,5.35,5.7,6.8,7.6,8.0,8.6,10.4};
                if(t>5 && t<7.2) bot.setHealth(12); if(t>7.2) bot.setHealth(20);
                while(shots0<at.length && t>at[shots0]) { var list=(java.util.List<?>)((java.lang.reflect.Field)field("ConstellationRenderer","figures")).get(null);
                    String n="none"; if(!list.isEmpty()) { var q=list.get(0).getClass().getDeclaredField("shape"); q.setAccessible(true); var sh=q.get(list.get(0)); n=""; for(var k:new String[]{"stars","alive","links"}) { q=sh.getClass().getDeclaredField(k); q.setAccessible(true); n+=" "+k+" "+q.get(sh); } }
                    System.out.println("NOVA_SMOKE t "+at[shots0]+" health "+bot.getHealth()+":"+n); shot(mc,scene+"-"+shots0++); }
                return; }
            boolean star=scene.startsWith("star"),hold=scene.startsWith("hold");
            if(!star && !hold && !scene.equals("base")) return;
            double x=Double.parseDouble(System.getProperty("nova.x","327.5")),z=Double.parseDouble(System.getProperty("nova.z","291.5"));
            int y=mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,(int)x,(int)z-4);
            mc.player.getAbilities().flying=true;
            mc.player.setPos(x,y,z); mc.player.setDeltaMovement(0,0,0);
            mc.player.setXRot(VIEW); mc.player.setYRot(180);
            if(acted==0 && t>.6) {
                acted=1; hits=0; killed=false;
                bot=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(new java.util.UUID(7,7),"Target"));
                bot.setId(-777); bot.setPos(x,y,z-4.3); bot.setOldPosAndRot();
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                mc.level.addEntity(bot); bot.setHealth(20);
            }
            if(bot==null || scene.equals("base")) return;
            if(!killed) { bot.setPos(x,y,z-4.3); bot.setDeltaMovement(0,0,0); }
            if(star) {
                if(hits<11 && t>1.4+.47*hits) hit(mc,bot,hits++);
                if(!killed && t>7) { killed=true; bot.setHealth(0); }
                while(acted-1<SHOTS.length && t>SHOTS[acted-1]) { shot(mc,scene+"-"+(acted-1)); acted++; }
            } else if(hits<14 && t>.7) hit(mc,bot,hits++);
        }
        private long pulse;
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
            if(scene.equals("card")) { put("HudSettings","tracking",true); put("ArrowPanel","enabled",true); }
            if(scene.equals("pulse")) put("JumpPulse","enabled",true);
            acted=0;
            boolean stars=scene.startsWith("star")||scene.startsWith("hold")||scene.startsWith("pvp")||scene.startsWith("heal");
            try { put("Constellations","enabled",stars); if(stars) { put("Constellations","style",scene.replaceAll("[a-z]","").charAt(0)-'0');
                for(var p:(Object[])((java.lang.reflect.Field)field("Constellations","PARAMS")).get(null)) {
                    var f=p.getClass().getDeclaredField("value"); f.setAccessible(true);
                    if(p.toString().equals("LIFETIME")) f.set(p,30);
                    if(p.toString().equals("LIGHT")) f.set(p,scene.endsWith("n")?0:100); } } }
            catch(ClassNotFoundException older) { if(stars) throw older; }
            command(mc,scene.endsWith("d")?"time set 6000":scene.endsWith("m")?"time set 18000":"time set 13500");
            if(scene.equals("swap")) put("HudSettings","inventory",true);
            if(scene.equals("churn")) command(mc,"fill 318 140 270 330 140 276 gold_block","fill 300 120 300 303 135 303 red_wool");
            mc.gui.setScreen(scene.equals("menu")?(Screen)Class.forName("nova.visuals.NovaScreen").getConstructor(Screen.class).newInstance((Object)null):null);
            if(scene.equals("third")) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            mc.player.setYRot(180); mc.player.setXRot(scene.endsWith("down")?60:15);
        }
        // Share of render thread time spent under each method of the mod.
        private static volatile boolean sampling; private static volatile Thread renderer;
        private static final java.util.HashMap<String,Integer> seen=new java.util.HashMap<>(); private static int samples,own;
        private static void sampler() {
            while(true) {
                try { Thread.sleep(1); } catch(InterruptedException e) { return; }
                if(!sampling) continue;
                var st=renderer.getStackTrace();
                synchronized(seen) {
                    samples++; var names=new java.util.LinkedHashSet<String>();
                    for(var f:st) if(f.getClassName().startsWith("nova.") || f.getMethodName().contains("novaVisuals$"))
                        names.add(f.getClassName().substring(f.getClassName().lastIndexOf('.')+1)+"."+f.getMethodName().replaceAll("^.*novaVisuals","mixin"));
                    if(!names.isEmpty()) own++;
                    for(var n:names) seen.merge(n,1,Integer::sum);
                }
            }
        }
        private static void report(String scene) {
            synchronized(seen) {
                if(samples==0) return;
                System.out.printf(java.util.Locale.ROOT,"NOVA_PROF %s mod %.1f%% of %d samples%n",scene,own*100./samples,samples);
                seen.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(32).forEach(e->System.out.printf(java.util.Locale.ROOT,"NOVA_PROF   %5.2f%% %s%n",e.getValue()*100./samples,e.getKey()));
                seen.clear(); samples=own=0;
            }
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
                long now=System.nanoTime();
                if(start==0) {
                    if(++scene==scenes.length) { waitStep(200); return; }
                    configure(mc,scenes[scene]);
                    start=now; mid=false;
                    gpuTotal=0; gpuCount=0;
                }
                double t=(now-start)*1e-9;
                if(moving && t<Integer.getInteger("nova.seconds")-1.2) mc.player.setPos(327.5+6*Math.cos(t*1.1),110,291.5+6*Math.sin(t*1.1));
                String now0=scenes[scene];
                acts(mc,now0,t);
                if(Boolean.getBoolean("nova.mid") && !mid && t>Integer.getInteger("nova.seconds")-1.) { mid=true; shot(mc,now0+"-mid"); }
                if(now0.equals("churn")) {
                    double end=Integer.getInteger("nova.seconds")-4;
                    boolean run=t<end;
                    mc.player.setPos(327.5+(run?90*Math.sin(t*2):0),110,291.5+(run?70*Math.sin(t*3.1):0));
                    var z=Class.forName("nova.visuals.Minimap").getDeclaredMethod("zoom",int.class); z.setAccessible(true);
                    z.invoke(null,run?(int)(125+75*Math.sin(t*4)):50);
                }
                if(now0.equals("swap") && !swapped && t>Integer.getInteger("nova.seconds")/2.) {
                    swapped=true;
                    command(mc,"item replace entity @a hotbar.1 with compass","item replace entity @a hotbar.2 with clock",
                        "item replace entity @a hotbar.3 with golden_apple 33","item replace entity @a hotbar.4 with diamond_block 7",
                        "item replace entity @a hotbar.5 with air","item replace entity @a hotbar.6 with leather_chestplate[dyed_color=255]",
                        "item replace entity @a inventory.4 with potion[potion_contents={potion:swiftness}]","item replace entity @a inventory.5 with bundle");
                }
                long frame=mc.getFrameTimeNs();
                if(Boolean.getBoolean("nova.profile")) {
                    if(renderer==null) { renderer=Thread.currentThread(); var th=new Thread(()->sampler()); th.setDaemon(true); th.start(); }
                    sampling=t>1.5 && t<Integer.getInteger("nova.seconds");
                }
                if(t>1.5 && frame!=prev && frame>0){ times.add(frame);frames+=mc.getFps();count++;
                    long gpu=timer.get(); if(gpu>0) { gpuTotal+=gpu; gpuCount++; } }
                prev=frame;
                if(t<Integer.getInteger("nova.seconds"))return;
                times.sort(Long::compare);
                System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE %-10s FPS %6.1f cpu50 %.3f cpu99 %.3f gpu %.3f ms%n",scenes[scene],frames/count,
                    times.get(times.size()/2)*1e-6,times.get(times.size()*99/100)*1e-6,gpuTotal*1e-6/Math.max(1,gpuCount));
                frames=0;count=0;times.clear();
                report(scenes[scene]);
                shot(mc,scenes[scene]);
                if(bot!=null) { mc.level.removeEntity(-777,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED); bot=null; }
                start=0; mc.player.setPos(327.5,110,291.5); next=now+150_000_000L; return;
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
$arguments=@("-Dnova.x=$X","-Dnova.z=$Z")+$arguments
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
    ) | Set-Content "$game\options.txt" -Encoding ascii
    $started = [DateTime]::UtcNow
    $process = Start-Process -FilePath $java -ArgumentList '@launch.args' -WorkingDirectory $game -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
        $process.Kill()
        $process.WaitForExit()
        throw "Smoke test exceeded $TimeoutSeconds seconds"
    }
    $process.WaitForExit()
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



