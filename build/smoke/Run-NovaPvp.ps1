param(
    [ValidateSet('build','fight')][string]$Mode = 'fight',
    [string]$World = 'Nova PvP Arena',
    [string]$Jar = '',
    [int]$Style = 0,
    [int]$Length = 60,
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ProbeOnly,
    [switch]$WaitExpiry,
    [int]$Width = 1920,
    [int]$Height = 1080,
    [int]$GuiScale = 3,
    [int]$TimeoutSeconds = 300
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
if($Jar){$mod=(Resolve-Path $Jar).Path}
[IO.Directory]::CreateDirectory("$game/mods") | Out-Null
Get-ChildItem "$game/mods" -File | Remove-Item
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
        private static int noise(int x,int z,int n) { int h=x*374761393+z*668265263; h=(h^(h>>>13))*1274126177; return Math.floorMod(h^(h>>>16),n); }
        private static void build(ServerLevel l) {
            var srv=l.getServer(); var rules=l.getGameRules();
            rules.set(GameRules.RESPAWN_RADIUS,0,srv); rules.set(GameRules.ADVANCE_TIME,false,srv); rules.set(GameRules.ADVANCE_WEATHER,false,srv);
            rules.set(GameRules.SPAWN_MOBS,false,srv); rules.set(GameRules.BLOCK_DROPS,false,srv); rules.set(GameRules.RANDOM_TICK_SPEED,0,srv);
            rules.set(GameRules.KEEP_INVENTORY,true,srv); rules.set(GameRules.IMMEDIATE_RESPAWN,true,srv);
            rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES,false,srv); rules.set(GameRules.LOCATOR_BAR,false,srv);
            srv.setRespawnData(LevelData.RespawnData.of(l.dimension(),new BlockPos(0,4,-9),0,0));
            for(int x=-44;x<=44;x++) for(int z=-44;z<=44;z++) {
                double r=Math.hypot(x,z),angle=Math.toDegrees(Math.atan2(z,x))+360;
                if(r>44) continue;
                double spoke=Math.abs(angle%45-22.5),wide=Math.toRadians(22.5-spoke)*r;
                int n=noise(x,z,12);
                if(r<21.5) {
                    Block tile=n<5?SMOOTH_STONE:n<8?POLISHED_ANDESITE:n<9?MOSSY_STONE_BRICKS:n<11?STONE_BRICKS:POLISHED_DIORITE;
                    if(wide<.75 && r>5) tile=CHISELED_STONE_BRICKS;
                    if(Math.abs(r-18.5)<.55 || Math.abs(r-9.5)<.55) tile=POLISHED_DEEPSLATE;
                    if(r<5.4) tile=QUARTZ_BRICKS;
                    if(Math.abs(r-4.5)<.5) tile=POLISHED_DEEPSLATE;
                    if(r<3.6 && (Math.abs(x)==Math.abs(z) || x==0 || z==0)) tile=SMOOTH_QUARTZ;
                    if(r<1) tile=CHISELED_QUARTZ_BLOCK;
                    put(l,x,2,z,DEEPSLATE_BRICKS); put(l,x,3,z,tile);
                } else if(r<23) {
                    for(int y=2;y<=6;y++) put(l,x,y,z,y==5?POLISHED_DEEPSLATE:n<2?CRACKED_STONE_BRICKS:STONE_BRICKS);
                    put(l,x,7,z,DEEPSLATE_BRICK_SLAB);
                    for(int y=8;y<=26;y++) put(l,x,y,z,BARRIER);
                } else if(r<33) {
                    int top=6+(int)((r-23)/2);
                    for(int y=2;y<top;y++) put(l,x,y,z,DEEPSLATE_BRICKS);
                    put(l,x,top,z,wide<1.1?POLISHED_ANDESITE:(int)(r-23)%2==0?DARK_OAK_PLANKS:SPRUCE_PLANKS);
                } else if(r<34.4) {
                    for(int y=2;y<=12;y++) put(l,x,y,z,n<3?CRACKED_DEEPSLATE_BRICKS:DEEPSLATE_BRICKS);
                    if((x+z)%2==0) put(l,x,13,z,DEEPSLATE_BRICK_SLAB);
                } else {
                    put(l,x,2,z,DIRT); put(l,x,3,z,n<9?GRASS_BLOCK:MOSS_BLOCK);
                    if(n==1) put(l,x,4,z,AZALEA); if(n==7 && noise(z,x,3)==0) put(l,x,4,z,FLOWERING_AZALEA);
                }
            }
            for(int k=0;k<8;k++) {
                double a=Math.toRadians(k*45+22.5);
                int x=(int)Math.round(Math.cos(a)*22.6),z=(int)Math.round(Math.sin(a)*22.6);
                for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) for(int y=3;y<=12;y++)
                    if(i==0||j==0||y==3||y==4||y>=11) put(l,x+i,y,z+j,y==11?CHISELED_POLISHED_BLACKSTONE:y==12?POLISHED_BLACKSTONE_BRICKS:POLISHED_BLACKSTONE);
                put(l,x,13,z,POLISHED_BLACKSTONE_BRICKS); put(l,x,14,z,POLISHED_BLACKSTONE_BRICK_SLAB);
                int hx=(int)Math.round(Math.cos(a)*36),hz=(int)Math.round(Math.sin(a)*36);
                for(int y=4;y<=15;y++) put(l,hx,y,hz,DARK_OAK_LOG);
                for(int i=-4;i<=4;i++) for(int j=-4;j<=4;j++) for(int y=13;y<=18;y++)
                    if(i*i+j*j+(y-15)*(y-15)*2<16+noise(hx+i,hz+j+y,5)) if(!(i==0&&j==0&&y<16)) put(l,hx+i,y,hz+j,DARK_OAK_LEAVES);
                double b=Math.toRadians(k*45);
                int lx=(int)Math.round(Math.cos(b)*20.6),lz=(int)Math.round(Math.sin(b)*20.6);
                put(l,lx,4,lz,POLISHED_BLACKSTONE_BRICKS); put(l,lx,5,lz,POLISHED_BLACKSTONE_BRICK_SLAB);
                if(k%2==0) continue;
                int px=(int)Math.round(Math.cos(b)*13.5),pz=(int)Math.round(Math.sin(b)*13.5);
                put(l,px,4,pz,CHISELED_STONE_BRICKS); put(l,px,5,pz,STONE_BRICKS); put(l,px,6,pz,k%4==1?MOSSY_STONE_BRICKS:STONE_BRICK_SLAB);
                put(l,px+1,4,pz,STONE_BRICK_SLAB); put(l,px,4,pz-1,MOSSY_STONE_BRICKS);
            }
            var src=srv.createCommandSourceStack().withSuppressedOutput();
            srv.getCommands().performPrefixedCommand(src,"time set 15500");
            srv.getCommands().performPrefixedCommand(src,"weather clear");
            srv.getPlayerList().getPlayers().getFirst().teleportTo(l,.5,4,-8.5,java.util.Set.of(),0,0,true);
            try { java.nio.file.Files.writeString(srv.getWorldPath(LevelResource.ROOT).resolve("nova-pvp-v1.marker"),"Nova Visuals / PvP Arena 1"); }
            catch(Exception e) { throw new RuntimeException(e); }
        }
        private final String mode=System.getProperty("nova.mode"),world=System.getProperty("nova.world");
        private final double length=Double.parseDouble(System.getProperty("nova.length"));
        private long begin,frame; private int hurts,kills,shotAt,strikes,eating,air,ticks,lastTick=-1; private double near=99,far,sum; private float low=20,mine=20,prior=-1; private boolean flash,wasDead; private int face; private long worst;
        private void check(Minecraft mc) throws Exception {
            if(mc.gui.overlay()!=null || System.nanoTime()<next) return;
            var screen=mc.gui.screen();
            int wait=500;
            switch(step) {
                case 0 -> {
                    if(!(screen instanceof TitleScreen)) return;
                    if(mode.equals("fight")) mc.createWorldOpenFlows().openWorld(world,()->{ throw new AssertionError("load failed"); });
                    else mc.createWorldOpenFlows().createFreshLevel(world,new LevelSettings(world,GameType.ADVENTURE,
                                new LevelSettings.DifficultySettings(Difficulty.NORMAL,false,false),true,WorldDataConfiguration.DEFAULT),
                                new WorldOptions(129851L,false,false),registry->registry.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),screen);
                }
                case 1 -> {
                    if(mc.level==null || mc.player==null || screen!=null) return;
                    if(mode.equals("build")) java.util.concurrent.CompletableFuture.runAsync(()->build(mc.getSingleplayerServer().overworld()),mc.getSingleplayerServer()).join();
                    wait=5000;
                }
                case 2 -> { shot(mc,"pvp-"+mode); wait=700; begin=0;
                    System.out.println("NOVA_SMOKE players "+mc.level.players().size()+" chest "+mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)+" sword "+mc.player.getMainHandItem());
                    if(mode.equals("build")) step=3; }
                case 3 -> { if(!fight(mc)) return; }
                case 4 -> { if(captures.get()<requested) return; System.out.println("NOVA_SMOKE PASS"); done=true; mc.stop(); }
            }
            step++;
            next=System.nanoTime()+wait*1_000_000L;
        }
        private boolean fight(Minecraft mc) throws Exception {
            long now=System.nanoTime();
            if(begin==0) { begin=now; frame=now; }
            double t=(now-begin)*1e-9;
            net.minecraft.world.entity.player.Player foe=null;
            for(var p:mc.level.players()) if(p!=mc.player) foe=p;
            var me=mc.player; var o=mc.options;
            mine=Math.min(mine,me.getHealth());
            boolean red=me.hurtTime>0; if(red && !flash) hurts++; flash=red;
            if(foe!=null) {
                double d=foe.distanceTo(me);
                if(me.tickCount!=lastTick) { lastTick=me.tickCount; ticks++; sum+=d; if(foe.isUsingItem()) eating++; if(!foe.onGround()) air++; near=Math.min(near,d); far=Math.max(far,d); }
                if(foe.getHealth()!=prior) { System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE t %.1f health %.1f+%.0f gap %.1f%s%n",t,foe.getHealth(),foe.getAbsorptionAmount(),d,foe.isUsingItem()?" eating":""); prior=foe.getHealth(); }
                boolean dead=foe.getHealth()<=0; if(dead && !wasDead) { kills++; shot(mc,"pvp-kill"+kills); } wasDead=dead;
                double dx=foe.getX()-me.getX(),dz=foe.getZ()-me.getZ(),dy=foe.getY()+1.1-me.getEyeY();
                float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz)),k=(float)(1-Math.exp(-(now-frame)*1e-9*12));
                me.setYRot(me.getYRot()+net.minecraft.util.Mth.wrapDegrees(yaw-me.getYRot())*k);
                me.setXRot(me.getXRot()+((float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)))-me.getXRot())*k);
                // Rest now and then, so that the opponent gets a chance to heal.
                boolean rest=t%30>28;
                o.keyUp.setDown(!rest && d>2.6 && !dead); o.keySprint.setDown(!rest); o.keyJump.setDown(!rest && ((int)(t*2)%5==0)); o.keyLeft.setDown((int)(t/1.3)%2==0); o.keyRight.setDown((int)(t/1.3)%2==1);
                if(!rest && !dead && me.getAttackStrengthScale(0)>=1 && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult) {
                    var hit=Minecraft.class.getDeclaredMethod("startAttack"); hit.setAccessible(true); hit.invoke(mc); strikes++; }
            }
            frame=now;
            if(t>shotAt*2.7+2) { shot(mc,"pvp-"+shotAt); shotAt++; }
            if(t<length) return false;
            for(var key:new net.minecraft.client.KeyMapping[]{o.keyUp,o.keySprint,o.keyJump,o.keyLeft,o.keyRight}) key.setDown(false);
            System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE fight: my strikes %d, kills %d, blows taken %d, my lowest health %.1f, gap mean %.1f min %.1f max %.1f, eating %d%%, in the air %d%%%n",strikes,kills,hurts,mine,sum/ticks,near,far,100*eating/ticks,100*air/ticks);
            return true;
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
    "-Dnova.smoke.theme=$variant", "-Dnova.window=keep", "-Dnova.mode=$Mode", "-Dnova.world=$World", "-Dnova.length=$Length",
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
    'enemyTracker=true','scale=100','constellations=true',"constellations.style=$Style" | Set-Content "$configDir/nova-visuals-hud.properties" -Encoding ascii
    if ($original.ContainsKey($shortcut)) { Remove-Item -LiteralPath $shortcut }
    $theme = $Light.IsPresent.ToString().ToLowerInvariant()
    'size=94','accent=#C478FF',"light=$theme" | Set-Content -LiteralPath $appearance -Encoding ascii
    @(
        'version:5023', 'onboardAccessibility:false', 'fullscreen:false', 'pauseOnLostFocus:false',
        'renderDistance:10','simulationDistance:5','tutorialStep:none','soundCategory_master:0.0','soundCategory_music:0.0','soundCategory_record:0.0','soundCategory_ambient:0.0', 'maxFps:260','enableVsync:false', "guiScale:$GuiScale"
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
    if (!(Select-String -LiteralPath $out -SimpleMatch 'NOVA_SMOKE PASS' -Quiet)) {
        throw "Enemy HUD smoke test failed. Logs in $game"
    }
} finally {
    foreach ($path in $appearance,$shortcut,$options) {
        if ($original.ContainsKey($path)) { [IO.File]::WriteAllBytes($path,$original[$path]) }
        elseif ([IO.File]::Exists($path)) { Remove-Item -LiteralPath $path }
    }
}
