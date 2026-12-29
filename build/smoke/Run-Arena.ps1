param(
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ProbeOnly,
    [switch]$WaitExpiry,
    [int]$Width = 1440,
    [int]$Height = 900,
    [int]$GuiScale = 3,
    [int]$TimeoutSeconds = 120
)
$ErrorActionPreference = 'Stop'
$base = Join-Path $env:APPDATA 'NOVA Utilities\minecraft'
$lib = Join-Path $base 'libraries'
$game = Join-Path $PSScriptRoot 'arena-fabric'
$classes = Join-Path $PSScriptRoot 'enemy-classes'
$deps = Join-Path $PSScriptRoot 'enemy-compile'
$mod = Join-Path (Split-Path $PSScriptRoot) "nova-visuals-$((Get-Content (Join-Path $PSScriptRoot '../../src/main/resources/fabric.mod.json') -Raw | ConvertFrom-Json).version).jar"
$jdk = (Get-Item "$env:USERPROFILE\.cache\codex-runtimes\language-servers\java-*\extension\jre\25*\bin" | Select-Object -First 1).FullName
$java = (Get-Item "$base\runtimes\java-25\*\bin\java.exe" | Select-Object -First 1).FullName
$version = Get-Content "$base\versions\26.3\26.3.json" -Raw | ConvertFrom-Json
$client = "$base\versions\26.3\26.3.jar"
$loader = "$lib\net\fabricmc\fabric-loader\0.20.1\fabric-loader-0.20.1.jar"
$mixin = "$lib\net\fabricmc\sponge-mixin\0.17.5+mixin.0.8.7\sponge-mixin-0.17.5+mixin.0.8.7.jar"
$paths = @($loader,$mixin,$client)
$paths += Get-ChildItem "$lib\org\ow2\asm" -Recurse -Filter '*-9.10.1.jar' | ForEach-Object FullName
[IO.Directory]::CreateDirectory("$game/mods") | Out-Null
Copy-Item -LiteralPath $mod -Destination "$game/mods" -Force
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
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
                        done = true;
                        mc.stop();
                    } finally {
                        complete.countDown();
                    }
                });
                complete.await();
            }
        }

        private static Object field(Object o,String name) throws Exception {
            var f=o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        }

        private static void key(Minecraft mc,int code,int symbol,int mods) {
            var k=new KeyEvent(code,symbol,mods);
            mc.keyboardHandler.keyPress(mc.getWindow().handle(),InputConstants.PRESS,k);
            mc.keyboardHandler.keyPress(mc.getWindow().handle(),InputConstants.RELEASE,k);
        }

        private static void click(Screen screen,double x,double y) {
            double scale=.94*Math.min(screen.width/2150.,screen.height/1400.);
            var event=new MouseButtonEvent(screen.width/2.+(x-1075)*scale,screen.height/2.+(y-700)*scale,
                new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0));
            if (!screen.mouseClicked(event,false)) throw new AssertionError("missed "+x+","+y);
            screen.mouseReleased(event);
        }

        private final boolean probeOnly=Boolean.getBoolean("nova.probeOnly");
        private final boolean waitExpiry=Boolean.getBoolean("nova.waitExpiry") && !probeOnly;
        private RemotePlayer target;
        private long hitAt;
        private long report=0;
        private void shot(Minecraft mc,String name) {
            String image="enemy-"+System.getProperty("nova.smoke.theme")+"-"+name+".png";
            requested++;
            System.out.println("NOVA_SMOKE Grab "+image);
            Screenshot.grab(mc.gameDirectory,image,mc.gameRenderer.mainRenderTarget(),1,
                message->captures.incrementAndGet());
        }

        private static double number(String type,String method) throws Exception {
            var getter=Class.forName("nova.visuals."+type).getDeclaredMethod(method);
            getter.setAccessible(true);
            return ((Number)getter.invoke(null)).doubleValue();
        }

        private void verifyTracker(boolean locked) throws Exception {
            if (probeOnly) return;
            double op=number("EnemyTracker","opacity");
            double pin=number("EnemyTracker","targetAmount");
            var hud=Class.forName("nova.visuals.EnemyHud");
            var hp=hud.getDeclaredField("reading");
            var ratio=hud.getDeclaredField("fraction");
            hp.setAccessible(true);
            ratio.setAccessible(true);
            double displayed=Double.parseDouble((String)hp.get(null));
            double portion=ratio.getDouble(null);
            System.out.println("NOVA_SMOKE opacity="+op+" target="+pin+" HP="+target.getHealth()+
                " displayed="+displayed+" fill="+portion);
            if(op<.96 || (locked?pin<.96:pin>.04)) throw new AssertionError("unexpected HUD animation");
            if(displayed!=target.getHealth() || Math.abs(portion-target.getHealth()/target.getMaxHealth())>.02)
                throw new AssertionError("health or bar does not match target");
        }

        private static void turn(Minecraft mc,float yaw) {
            mc.player.setYRot(yaw);
            mc.player.setXRot(7);
            mc.player.setYHeadRot(yaw);
        }
        private static void drag(Screen screen,double x,double y,double dx,double dy) {
            double scale=.94*Math.min(screen.width/2150.,screen.height/1400.);
            var button=new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0);
            var start=new MouseButtonEvent(screen.width/2.+(x-1075)*scale,screen.height/2.+(y-700)*scale,button);
            var end=new MouseButtonEvent(start.x()+dx*scale,start.y()+dy*scale,button);
            if(!screen.mouseClicked(start,false)||!screen.mouseDragged(end,dx*scale,dy*scale))
                throw new AssertionError("drag not handled");
            screen.mouseReleased(end);
        }
        private static void put(ServerLevel world,int x,int y,int z,Block block) {
            var state=block.defaultBlockState();
            if (block instanceof LeavesBlock) state=state.setValue(LeavesBlock.PERSISTENT,true);
            world.setBlock(new BlockPos(x,y,z),state,2);
        }
        private static void pillar(ServerLevel l,int x,int z,int top) {
            for(int h=4;h<=top;h++) {
                put(l,x,h,z,h==4||h==top?POLISHED_BLACKSTONE_BRICKS:h==5||h==top-1?CHISELED_POLISHED_BLACKSTONE:QUARTZ_PILLAR);
                if(h>5&&h<top-1) put(l,x,h,z-1,h%4==2?SEA_LANTERN:AMETHYST_BLOCK);
            }
            put(l,x,top+1,z,PEARLESCENT_FROGLIGHT);
            put(l,x,top+2,z,AMETHYST_CLUSTER);
        }
        private static void tree(ServerLevel l,int x,int z,int seed) {
            var random=new java.util.Random(seed);
            for(int y=4;y<=10;y++) put(l,x,y,z,CHERRY_LOG);
            for(int k=-1;k<=1;k++) {
                if(k!=0) {
                    put(l,x+k,8,z,CHERRY_LOG);put(l,x+k*2,9,z,CHERRY_LOG);
                    put(l,x+k*2,10,z,CHERRY_LOG);
                }
                for(int a=-3;a<=3;a++) for(int b=-3;b<=3;b++) for(int c=-2;c<=2;c++) {
                    if(a*a+b*b+2*c*c>8+random.nextInt(5))continue;
                    int yy=(k==0?13:11)+c;
                    if(yy==9&&random.nextBoolean())continue;
                    put(l,x+k*3+a,yy,z+b,CHERRY_LEAVES);
                }
                put(l,x+3*k,9,z-1,PEARLESCENT_FROGLIGHT);
            }
        }
        private static void build(ServerLevel l) {
            var srv=l.getServer();
            var rules=l.getGameRules();
            rules.set(GameRules.RESPAWN_RADIUS,0,srv);
            rules.set(GameRules.ADVANCE_TIME,false,srv);
            rules.set(GameRules.ADVANCE_WEATHER,false,srv);
            rules.set(GameRules.SPAWN_MOBS,false,srv);
            rules.set(GameRules.BLOCK_DROPS,false,srv);
            rules.set(GameRules.RANDOM_TICK_SPEED,0,srv);
            srv.setRespawnData(LevelData.RespawnData.of(l.dimension(),new BlockPos(0,4,-5),0,5));
            for(int x=-22;x<=22;x++) for(int z=-20;z<=20;z++) {
                int ax=Math.abs(x),az=Math.abs(z);
                double r=Math.hypot(x,z);
                Block tile=(ax>12||az>11)?MOSS_BLOCK:((ax+az)%2==0?SMOOTH_QUARTZ:QUARTZ_BLOCK);
                if(r<9.6) tile=POLISHED_ANDESITE;
                if(r<8.75) tile=SMOOTH_STONE;
                if(Math.abs(r-9.0)<.48||ax==11||az==10)tile=POLISHED_BLACKSTONE;
                if(Math.abs(r-7.6)<.32 || ax==10 || az==9)tile=PURPUR_BLOCK;
                if(ax<10&&az<9&&(ax+az)%7==0)tile=POLISHED_DIORITE;
                if(ax<10&&az<9&&ax==0)tile=SMOOTH_QUARTZ;
                if(ax<=7&&z>=2&&z<=4)tile=ax%3==0&&z==3?SEA_LANTERN:POLISHED_BLACKSTONE_BRICKS;
                if(ax<=7&&(z==1||z==5))tile=ax%3==0?AMETHYST_BLOCK:QUARTZ_BRICKS;
                put(l,x,3,z,tile);
                if(ax==12&&az<=11 || az==11&&ax<=12) {
                    for(int y=6;y<=10;y++) put(l,x,y,z,BARRIER);
                }
                if(ax>13||az>12) {
                    if((x*13+z*7)%17==0) put(l,x,4,z,ALLIUM);
                    if((x*19+z*3)%23==0) put(l,x,4,z,AZURE_BLUET);
                }
                if(ax==12&&az<=11 || az==11&&ax<=12) {
                    put(l,x,4,z,POLISHED_BLACKSTONE_BRICKS);
                    put(l,x,5,z,ax%4==0&&az%3==0?SEA_LANTERN:FLOWERING_AZALEA_LEAVES);
                    // A capped railing keeps the local test area easy to find.
                    if(z!=11||ax>10) put(l,x,6,z,SMOOTH_QUARTZ_SLAB);
                }
            }
            for(int s:new int[]{-1,1}) {
                for(int z:new int[]{-9,-3,3,9}) pillar(l,s*11,z,10);
                for(int z=-9;z<=9;z++) {
                    put(l,s*11,10,z,POLISHED_BLACKSTONE_BRICKS);
                    put(l,s*11,11,z,QUARTZ_BRICKS);
                }
                for(int x=3;x<=9;x+=3) {
                    put(l,x*s,3,3,x==3?AMETHYST_BLOCK:SEA_LANTERN);
                    put(l,x*s,4,7,MOSS_BLOCK);
                    put(l,x*s,5,7,FLOWERING_AZALEA);
                }
                tree(l,s*13,12,42+s);
                tree(l,s*15,0,19+s);
                tree(l,s*14,-12,52+s);
                tree(l,s*5,-15,82+s);
                pillar(l,s*11,11,14);
                for(int z=-8;z<=8;z+=4) {
                    put(l,s*9,4,z,CHISELED_POLISHED_BLACKSTONE);
                    put(l,s*9,5,z,LANTERN);
                }
            }
            for(int x=-10;x<=10;x++) {
                int a=Math.abs(x);
                for(int y=4;y<=13;y++) {
                    Block tile=y==4||y==13?POLISHED_BLACKSTONE_BRICKS:y==7?PURPUR_BLOCK:POLISHED_BLACKSTONE;
                    if(y<7) tile=a%3==0?POLISHED_BLACKSTONE:DEEPSLATE_TILES;
                    put(l,x,y,11,tile);
                }
                put(l,x,14,11,QUARTZ_BRICKS);
                put(l,x,7,10,SMOOTH_QUARTZ_SLAB);
                if(a%3==0){
                    put(l,x,6,10,PEARLESCENT_FROGLIGHT);
                    put(l,x,5,10,TINTED_GLASS);
                }
                if(a<=8){
                    put(l,x,4,9,MOSS_BLOCK);
                    put(l,x,5,9,a%2==0?FLOWERING_AZALEA:AZALEA);
                }
            }
            String[] word={"1001 0110 1001 0110","1101 1001 1001 1001","1111 1001 1001 1111","1011 1001 1001 1001","1001 0110 0110 1001"};
            for(int i=0;i<5;i++)for(int j=0;j<19;j++) if(word[i].charAt(j)=='1')
                put(l,9-j,12-i,10,i<3?PEARLESCENT_FROGLIGHT:AMETHYST_BLOCK);
            var p=srv.getPlayerList().getPlayers().getFirst();
            p.teleportTo(l,.5,4,-5.5,java.util.Set.of(),0,5,true);
            try {java.nio.file.Files.writeString(srv.getWorldPath(LevelResource.ROOT).resolve("nova-training-v1.marker"),"Nova Visuals / Practice Arena 1");}
            catch(Exception e){throw new RuntimeException(e);}
        }
        private void check(Minecraft mc) throws Exception {
            if(mc.gui.overlay()!=null || System.nanoTime()<next) return;
            var screen=mc.gui.screen();
            if(step==0 && !(screen instanceof TitleScreen)) return;
            if(System.nanoTime()>report) {
                report=System.nanoTime()+2_000_000_000L;
                System.out.println("NOVA_SMOKE step="+step+" screen="+screen);
            }
            int r=InputConstants.KEY_RSHIFT;
            int wait=450;
            switch (step) {
                case 0 -> {
                    String world="Nova Training Grounds";
                    if(probeOnly) {
                        mc.createWorldOpenFlows().openWorld("NovaVerify-"+System.getProperty("nova.smoke.theme"),()->{throw new AssertionError("load failed");});
                    } else {
                        var settings=new LevelSettings(world,GameType.ADVENTURE,
                                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,
                                WorldDataConfiguration.DEFAULT);
                        mc.createWorldOpenFlows().createFreshLevel("Arena"+System.currentTimeMillis(),settings,new WorldOptions(129851L,false,false),
                                registry->registry.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),screen);
                    }
                }
                case 1 -> {
                    if(mc.level==null || mc.player==null || screen!=null) return;
                    var server=mc.getSingleplayerServer();
                    if(!probeOnly) {
                        java.util.concurrent.CompletableFuture.runAsync(()->build(server.overworld()),server).join();
                        var field=Class.forName("nova.visuals.PracticeArena").getDeclaredField("checked");
                        field.setAccessible(true);field.set(null,null);
                    }
                    wait=2400;
                }
                case 2 -> {
                    System.out.println("NOVA_SMOKE PLAYERS "+mc.level.players().size()+" at "+mc.player.position()+" looking "+mc.player.getYRot());
                    if (mc.level.players().size()!=6) throw new AssertionError("need 5 dummies");
                    if (Math.abs(mc.player.getY()-4)>.05) throw new AssertionError("below arena");
                    shot(mc,"arena");
                    wait=400;
                }
                case 3 -> {
                    var server=mc.getSingleplayerServer();
                    server.execute(()->server.getPlayerList().getPlayers().getFirst().teleportTo(server.overworld(),.5,4,1.,java.util.Set.of(),0,7,true));
                    wait=1300;
                }
                case 4 -> {
                    if (!(mc.crosshairPickEntity instanceof RemotePlayer bot)) throw new AssertionError("bad pick "+mc.crosshairPickEntity+" "+mc.player.position());
                    target=bot;
                    shot(mc,"hover"); wait=250;
                }
                case 5,7,8,9,10 -> {
                    var hit=Minecraft.class.getDeclaredMethod("startAttack");
                    hit.setAccessible(true);
                    hit.invoke(mc);
                    System.out.println("NOVA_SMOKE struck "+target.getGameProfile().name()+" hp="+target.getHealth());
                    wait=720;
                }
                case 6 -> {
                    if(target.getHealth()!=16) throw new AssertionError("no damage");
                    shot(mc,"glass"); wait=320;
                }
                case 11 -> {
                    if(target.getHealth()>0)throw new AssertionError("target alive");
                    wait=3000;
                }
                case 12 -> {
                    if(!(mc.crosshairPickEntity instanceof RemotePlayer bot) || bot==target || bot.getHealth()!=20) throw new AssertionError("no respawn");
                    var server=mc.getSingleplayerServer();
                    server.execute(()->server.getPlayerList().getPlayers().getFirst().teleportTo(server.overworld(),.5,4,-5.5,java.util.Set.of(),0,5,true));
                    step=12; wait=600;
                }
                case 13 -> {
                    mc.gui.setScreen((Screen)Class.forName("nova.visuals.NovaScreen").getConstructor(Screen.class).newInstance((Object)null));
                    wait=900;
                }
                case 14 -> { click(screen,199,661); wait=1100; }
                case 15 -> {
                    shot(mc,"widgets");
                    if(number("HudSettings","blur")!=60) throw new AssertionError("initial");
                    double ratio=.94*Math.min(screen.width/2150.,screen.height/1400.);
                    var drag=new MouseButtonEvent(screen.width/2.+(1647-1075)*ratio,screen.height/2.+475*ratio,
                        new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0));
                    if (!screen.mouseClicked(drag,false) || number("HudSettings","blur")!=50) throw new AssertionError("midpoint");
                    var moved=new MouseButtonEvent(drag.x()+75*ratio,drag.y(),new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0));
                    screen.mouseDragged(moved,75*ratio,0);
                    if(number("HudSettings","blur")!=75) throw new AssertionError("drag");
                    screen.mouseReleased(moved);
                    click(screen,1497,1175);
                    if(number("HudSettings","blur")!=0) throw new AssertionError("zero");
                    click(screen,1797,1175);
                    if(number("HudSettings","blur")!=100) throw new AssertionError("max");
                    click(screen,1442,1175);
                    if(number("HudSettings","blur")!=99) throw new AssertionError("minus");
                    click(screen,1852,1175);
                    if(number("HudSettings","blur")!=100) throw new AssertionError("plus");
                    click(screen,1647,340);
                    var menuPrefs=new java.util.Properties();
                    try (var in=java.nio.file.Files.newInputStream(mc.gameDirectory.toPath().resolve("config/nova-visuals.properties"))) {menuPrefs.load(in);}
                    if(!"85".equals(menuPrefs.getProperty("size"))) throw new AssertionError("menu scale");
                    wait=350;
                }
                case 16 -> {
                    screen.onClose();
                    var server=mc.getSingleplayerServer();
                    server.execute(()->server.getPlayerList().getPlayers().getFirst().teleportTo(server.overworld(),.5,4,1.,java.util.Set.of(),0,7,true));
                    wait=1300;
                }
                case 17 -> {
                    shot(mc,"max");
                    var props=new java.util.Properties();
                    try (var in=java.nio.file.Files.newInputStream(mc.gameDirectory.toPath().resolve("config/nova-visuals-hud.properties"))) {props.load(in);}
                    if(!"100".equals(props.getProperty("widgetBlur"))) throw new AssertionError("not saved");
                    var setter=Class.forName("nova.visuals.HudSettings").getDeclaredMethod("blur",int.class);
                    setter.setAccessible(true);
                    setter.invoke(null,0);
                    step=18; wait=650;
                }
                case 19 -> { shot(mc,"zero"); step=17; wait=450; }
                case 18 -> {
                    if(captures.get()<requested) {
                        if(++retries>20) throw new AssertionError("missing screenshots");
                        next=System.nanoTime()+200_000_000L;
                        return;
                    }
                    System.out.println("NOVA_SMOKE PASS");
                    done=true;
                    mc.stop();
                }
                default -> throw new AssertionError("bad state");
            }
            step++;
            next=System.nanoTime()+wait*1_000_000L;
        }
    }
}
'@ | Set-Content "$game\StandaloneSmoke.java" -Encoding ascii
& "$jdk\javac.exe" --release 25 -proc:none -cp "$deps\*;$loader" -d $classes "$game\StandaloneSmoke.java"
if ($LASTEXITCODE) { throw 'Smoke test compilation failed' }
if ($CompileOnly) { Write-Host 'Compiled isolated smoke test.'; return }
if (!(Test-Path -LiteralPath $mod -PathType Leaf)) { throw "Missing local UI jar $mod" }
'127.0.0.1 localhost' | Set-Content "$game\hosts.local" -Encoding ascii
$variant = if ($Light) { 'light' } else { 'dark' }
$arguments = @(
    "-Dnova.smoke.theme=$variant", "-Dnova.window=keep",
    "-Dnova.probeOnly=$($ProbeOnly.IsPresent.ToString().ToLowerInvariant())",
    "-Dnova.waitExpiry=$($WaitExpiry.IsPresent.ToString().ToLowerInvariant())",
    '-Xmx3G', '-Xss1M', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED',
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
$shortcut = Join-Path $configDir 'nova-visuals-shortcut.properties'
$options = Join-Path $game 'options.txt'
$original = @{}
foreach ($path in $appearance,$shortcut,$options) {
    if ([IO.File]::Exists($path)) { $original[$path] = [IO.File]::ReadAllBytes($path) }
}
try {
    'enemyTracker=true','scale=130' | Set-Content "$configDir/nova-visuals-hud.properties" -Encoding ascii
    if ($original.ContainsKey($shortcut)) { Remove-Item -LiteralPath $shortcut }
    $theme = $Light.IsPresent.ToString().ToLowerInvariant()
    'size=94','accent=#C478FF',"light=$theme" | Set-Content -LiteralPath $appearance -Encoding ascii
    @(
        'version:5023', 'onboardAccessibility:false', 'fullscreen:false', 'pauseOnLostFocus:false',
        'renderDistance:4','simulationDistance:5','tutorialStep:none','soundCategory_master:0.0','soundCategory_music:0.0','soundCategory_record:0.0','soundCategory_ambient:0.0', 'maxFps:60', "guiScale:$GuiScale"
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
        throw "Enemy HUD smoke test failed. Logs in $game"
    }
    $shots = @("arena","hover","glass")
    foreach ($shot in $shots) {
        $name="enemy-$variant-$shot.png"
        $screenshot = Join-Path $game "screenshots\$name"
        if (!(Test-Path -LiteralPath $screenshot) -or (Get-Item -LiteralPath $screenshot).LastWriteTimeUtc -lt $started) {
            throw "No fresh screenshot at $screenshot"
        }
        Write-Host "Screenshot saved to $screenshot"
    }
} finally {
    foreach ($path in $appearance,$shortcut,$options) {
        if ($original.ContainsKey($path)) { [IO.File]::WriteAllBytes($path,$original[$path]) }
        elseif ([IO.File]::Exists($path)) { Remove-Item -LiteralPath $path }
    }
}
