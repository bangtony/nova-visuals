param(
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ShortView,
    [string]$Jdk='',
    [string]$Tag='base',
    [string]$Jar='',
    [string]$Scenes='map,churn,fog,pulse,card,outline',
    [int]$Seconds=5,
    [int]$Load=7000,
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
$classes = Join-Path $PSScriptRoot 'check-classes'
$deps = Join-Path $PSScriptRoot 'enemy-compile'
$mod = if($Jar){(Resolve-Path $Jar).Path}else{Join-Path (Split-Path $PSScriptRoot) "nova-visuals-$((Get-Content (Join-Path $PSScriptRoot '../../src/main/resources/fabric.mod.json') -Raw | ConvertFrom-Json).version).jar"}
$jdk = if($Jdk){Join-Path $Jdk 'bin'}else{(Get-Item "$env:USERPROFILE\.cache\codex-runtimes\language-servers\java-*\extension\jre\25*\bin" | Select-Object -First 1).FullName}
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
        // What happens in a scene and when, in seconds after its start.
        private interface Act { void run() throws Exception; }
        private final java.util.TreeMap<Double,Act> plan=new java.util.TreeMap<>();
        private double at;
        private void later(double wait,Act act) { at+=wait; while(plan.containsKey(at)) at+=1e-6; plan.put(at,act); }
        private static Object member(Object o,String name) throws Exception { var f=find(o.getClass(),name); return f.get(o); }
        private static java.lang.reflect.Field find(Class<?> c,String name) throws Exception {
            while(true) try { var f=c.getDeclaredField(name); f.setAccessible(true); return f; } catch(NoSuchFieldException e) { c=c.getSuperclass(); if(c==null) throw e; } }
        private void attack(Minecraft mc) throws Exception { var m=Minecraft.class.getDeclaredMethod("startAttack"); m.setAccessible(true); m.invoke(mc); }
        /** The swings in the hands: "swing" goes through the Combo with a sword, an axe, a block and food, both main hands, quick clicks and a preset. */
        private void swings(Minecraft mc) throws Exception {
            plan.clear(); at=0; var hands=((java.lang.reflect.Field)field("Panels","HANDS_3D")).get(null);
            java.util.function.IntConsumer style=v->{ try { var e=member(hands,"editor"); var m=e.getClass().getDeclaredMethod("base",int.class); m.setAccessible(true); find(e.getClass(),"active").set(e,m.invoke(null,v)); find(hands.getClass(),"enabled").set(hands,true); var c=member(hands,"swingStyle"); find(c.getClass(),"value").setInt(c,v); } catch(Exception e) { throw new RuntimeException(e); } };
            double[] times={.016,.034,.052,.072,.095,.13,.25,.42,.49,.53,.58};
            command(mc,"time set noon","item replace entity @a hotbar.0 with diamond_axe","item replace entity @a hotbar.4 with crossbow","item replace entity @a weapon.offhand with torch");
            later(0,()->{ style.accept(1); mc.player.getInventory().setSelectedSlot(2); mc.player.setXRot(10); });
            later(1.6,()->shot(mc,"sword-rest"));
            for(var what:new String[]{"sword-a","sword-b","axe","block","left"}) {
                if(what.equals("axe")) later(.5,()->mc.player.getInventory().setSelectedSlot(0));
                if(what.equals("block")) later(.5,()->mc.player.getInventory().setSelectedSlot(1));
                if(what.equals("left")) later(.5,()->{ mc.options.mainHand().set(net.minecraft.world.entity.HumanoidArm.LEFT); mc.options.broadcastOptions(); mc.player.getInventory().setSelectedSlot(2); });
                if(!what.startsWith("sword")) later(1.5,()->{});
                later(.35,()->attack(mc)); double from=at;
                for(int i=0;i<times.length;i++) { int k=10+i; at=from+times[i]; later(0,()->shot(mc,what+"-"+k)); }
                at=from+.65;
            }
            later(.5,()->{ mc.options.mainHand().set(net.minecraft.world.entity.HumanoidArm.RIGHT); mc.options.broadcastOptions(); mc.player.getInventory().setSelectedSlot(2); });
            later(1.8,()->{}); for(int n=0;n<3;n++) { later(.02,()->attack(mc)); double from=at; for(int i=0;i<4;i++) { int k=n*4+i; at=from+.02+.04*i; later(0,()->shot(mc,"quick-"+(10+k))); } at=from+.25; }
            later(.8,()->mc.player.getInventory().setSelectedSlot(6)); later(1.2,()->shot(mc,"food-0")); later(.02,()->mc.options.keyUse.setDown(true));
            for(int i=1;i<6;i++) { int k=i; later(.06,()->shot(mc,"food-"+k)); } later(.4,()->mc.options.keyUse.setDown(false)); for(int i=6;i<9;i++) { int k=i; later(.05,()->shot(mc,"food-"+k)); }
            later(.3,()->mc.player.getInventory().setSelectedSlot(3)); later(1.2,()->shot(mc,"items-bow")); later(.05,()->mc.player.getInventory().setSelectedSlot(4)); later(1.2,()->shot(mc,"items-crossbow"));
            later(.05,()->mc.player.getInventory().setSelectedSlot(5)); later(1.2,()->shot(mc,"items-torch")); later(.05,()->mc.player.getInventory().setSelectedSlot(8)); later(1.2,()->shot(mc,"items-shield"));
            later(.05,()->{ mc.player.getInventory().setSelectedSlot(2); style.accept(2); }); later(1.2,()->shot(mc,"hit-rest")); later(.02,()->attack(mc)); double from=at;
            for(int i=0;i<10;i++) { int k=10+i; at=from+.02+.06*i; later(0,()->shot(mc,"hit-"+k)); }
            later(.3,()->System.out.println("NOVA_SMOKE swings done"));
        }
        private void set(String cls,String name,Object value) throws Exception { ((java.lang.reflect.Field)field(cls,name)).set(null,value); }
        /** "quantum": the first moments of two deaths one after another, nearly every frame. */
        private void quantum(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"fill 312 120 280 344 128 308 air","kill @e[type=!player]","tp @a 327.5 120 300.5 180 12","item replace entity @a weapon.mainhand with diamond_sword");
            later(0,()->{ mc.player.getAbilities().flying=false; mc.player.setXRot(12); set("Shatter","enabled",true); set("Shatter","playersOnly",false); set("Shatter","style",4); });
            for(int n=0;n<2;n++) { int k=n; later(.2,()->command(mc,"summon villager 327.5 120 296.8 {NoAI:1b,Silent:1b}"));
                later(1.3,()->{ if(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) mc.gameMode.attack(mc.player,hit.getEntity()); });
                later(.8,()->command(mc,"damage @e[type=villager,limit=1] 100 player_attack by @p")); burst(mc,"quant"+k,.04,18); later(3,()->{}); }
            later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        /** "beasts": Rift and Verdict on mobs of other shapes and on the fake player. */
        private void beasts(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"fill 312 120 280 344 128 308 air","kill @e[type=!player]","tp @a 327.5 120 300.5 180 12","item replace entity @a weapon.mainhand with diamond_sword");
            later(0,()->{ mc.player.getAbilities().flying=false; mc.player.setXRot(12); set("Shatter","enabled",true); set("Shatter","playersOnly",false); });
            for(int s=5;s<8;s++) for(var kind:new String[]{"villager","zombie","sheep","cow"}) { int w=s;
                later(.2,()->{ set("Shatter","style",w); command(mc,"summon "+kind+" 327.5 120 296.8 {NoAI:1b,Silent:1b,Rotation:[25f,0f]}"); });
                later(1.3,()->{ if(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) mc.gameMode.attack(mc.player,hit.getEntity()); else System.out.println("NOVA_SMOKE nobody to hit"); });
                later(.8,()->command(mc,"damage @e[type="+kind+",limit=1] 100 player_attack by @p")); burst(mc,kind+w,.12,12); later(1.9,()->{}); }
            later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        /** "tags": own waypoints near and far and the three markers, one of them on a player. */
        private void tags(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"fill 312 120 280 344 128 308 air","kill @e[type=villager]","tp @a 327.5 120 300.5 180 8");
            var points=((java.lang.reflect.Field)field("Panels","LOCAL")).get(null); var marks=((java.lang.reflect.Field)field("Panels","SHARED")).get(null); var type=points.getClass();
            later(0,()->{ mc.player.getAbilities().flying=false; mc.player.setXRot(4); set("FakePlayer","enabled",true); find(type,"enabled").set(points,true); find(type,"enabled").set(marks,true); });
            later(2,()->{ var save=java.util.Arrays.stream(type.getDeclaredMethods()).filter(m->m.getName().equals("savePin")).findFirst().get(); save.setAccessible(true); String room=(String)member(points,"room"),world=(String)member(points,"world");
                save.invoke(points,room,world,"Base",322,121,285,null); save.invoke(points,room,world,"Spawner room",334,122,270,null); save.invoke(points,room,world,"Portal",500,130,-400,null);
                var dummy=(net.minecraft.world.entity.player.Player)((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                var pin=find(type,"own").getType().getDeclaredConstructors()[0]; pin.setAccessible(true); var mark=Class.forName("nova.visuals.BattleMarker").getDeclaredConstructors()[0]; mark.setAccessible(true);
                @SuppressWarnings("unchecked") var visible=(java.util.List<Object>)member(marks,"visible"); @SuppressWarnings("unchecked") var by=(java.util.Map<Object,Object>)member(marks,"markers"); @SuppressWarnings("unchecked") var ends=(java.util.Map<Object,Object>)member(marks,"expires");
                Object[][] all={{0,dummy==null?"":dummy.getUUID().toString(),"Fake Player",new net.minecraft.core.BlockPos(327,120,297)},{1,"","",new net.minecraft.core.BlockPos(332,120,291)},{2,"","",new net.minecraft.core.BlockPos(323,120,293)}}; int n=0;
                for(var a:all) { var b=(net.minecraft.core.BlockPos)a[3]; Object p=pin.newInstance(room,"Friend"+n++,b.getX(),b.getY(),b.getZ(),world,false); visible.add(p); by.put(p,mark.newInstance(a)); ends.put(p,System.nanoTime()+25_000_000_000L); } });
            later(1.5,()->shot(mc,"tags-0")); later(.2,()->mc.player.setYRot(150)); later(.5,()->shot(mc,"tags-1")); later(.1,()->{ mc.player.setYRot(180); mc.player.setXRot(-20); }); later(.5,()->shot(mc,"tags-2")); later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        /** What the sound system really plays now. Prints every sound that begins or ends, with the second of the scene. */
        private int[] heardAt; private long flown; private boolean listens; private static String film="SUKUNA"; private static boolean eyesOnly;
        private void ears(Minecraft mc,String which) throws Exception {
            var e=((java.lang.reflect.Field)field("Panels",film)).get(null); var show=member(e,which); String at=show==null?"--":String.format(java.util.Locale.ROOT,"%.2f",((Number)member(show,"t")).doubleValue());
            if(!listens) { listens=true; mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(.3);
                mc.getSoundManager().addListener((sound,events,range)->{ if(sound.getSource()==net.minecraft.sounds.SoundSource.PLAYERS) try { var now=member(((java.lang.reflect.Field)field("Panels",film)).get(null),which); System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s game %s at %.2f%n",which,sound.getIdentifier(),now==null?-1:((Number)member(now,"t")).doubleValue()); } catch(Exception bad) { System.out.println("NOVA_SMOKE sound "+bad); } }); }
            var sources=(int[])((java.lang.reflect.Field)field("ExecutionSounds","sources")).get(null); if(sources==null) return;
            var plays=(Object[])((java.lang.reflect.Field)field("ExecutionSounds","plays")).get(null); if(heardAt==null) heardAt=new int[sources.length];
            for(int i=0;i<sources.length;i++) { int state=org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_SOURCE_STATE),buffer=org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_BUFFER); int now=state==org.lwjgl.openal.AL10.AL_PLAYING?buffer:0;
                if(now!=0 && now==heardAt[i] && (plays[i]+"").equals("FLY") && System.nanoTime()-flown>80_000_000L) { flown=System.nanoTime(); var p=new float[3]; org.lwjgl.openal.AL10.alGetSourcefv(sources[i],org.lwjgl.openal.AL10.AL_POSITION,p); var c=mc.gameRenderer.mainCamera(); double dx=p[0]-c.position().x,dy=p[1]-c.position().y,dz=p[2]-c.position().z,a=Math.toDegrees(Math.atan2(-dx,dz))-c.yRot();
                    System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s FLY moves at %s far %.2f side %.0f up %.2f gain %.3f pitch %.2f%n",which,at,Math.sqrt(dx*dx+dy*dy+dz*dz),Math.IEEEremainder(a,360),dy,org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_GAIN),org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_PITCH)); }
                if(now==heardAt[i]) continue; heardAt[i]=now;
                System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE sound %s %s %s at %s gain %.2f pitch %.2f relative %d%n",which,now!=0?"begins":"ends",plays[i],at,org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_GAIN),org.lwjgl.openal.AL10.alGetSourcef(sources[i],org.lwjgl.openal.AL10.AL_PITCH),org.lwjgl.openal.AL10.alGetSourcei(sources[i],org.lwjgl.openal.AL10.AL_SOURCE_RELATIVE)); }
        }

        /** Two bars of a server, the first with the longest words one sees. */
        private static final String[] BOSSES={"bossbar add nova:a [{\"text\":\"LIFESTEAL SEASON 1!\",\"color\":\"gold\"},{\"text\":\" - SEASON 1 IS NOW LIVE! GET READY TO STAKE YOUR CLAIM AND SURVIVE\",\"color\":\"yellow\"}]","bossbar add nova:b [{\"text\":\"METEOR\",\"color\":\"aqua\"},{\"text\":\" play.example.net EU!\",\"color\":\"white\"}]",
            "bossbar set nova:a color red","bossbar set nova:b color yellow","bossbar set nova:a max 100","bossbar set nova:a value 70","bossbar set nova:b max 100","bossbar set nova:b value 45","bossbar set nova:b style notched_10","bossbar set nova:a players @a","bossbar set nova:b players @a"};
        /** "bossbars": the bars of a server alone, below the widgets, with a minimap beside them, in the old look, with letters that are pictures, and switched off. */
        private void bossBars(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"bossbar remove nova:a","bossbar remove nova:b"); command(mc,BOSSES);
            var e=((java.lang.reflect.Field)field("Panels","BOSS_BARS")).get(null); var look=member(e,"look"); var type=e.getClass();
            put("WatermarkHud","enabled",false); put("MediaHud","enabled",false);
            later(2,()->shot(mc,"boss-alone"));
            later(.1,()->{ var example=((java.lang.reflect.Field)field("MediaHud","live")).getDeclaringClass().getDeclaredMethod("example"); example.setAccessible(true); set("MediaFeed","track",example.invoke(null)); set("MediaFeed","next",System.nanoTime()+300_000_000_000L); set("MediaHud","enabled",true); set("WatermarkHud","enabled",true); });
            for(int i=0;i<3;i++) { int k=i; later(.12,()->shot(mc,"boss-glide"+k)); }
            later(1.5,()->shot(mc,"boss-widgets"));
            later(.1,()->mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("",false))); later(1.2,()->shot(mc,"boss-chat")); later(.1,()->mc.gui.setScreen(null));
            later(.1,()->{ set("Minimap","enabled",true); find(look.getClass(),"value").setInt(look,1); }); later(1.5,()->shot(mc,"boss-original"));
            later(.1,()->{ find(look.getClass(),"value").setInt(look,0); command(mc,"bossbar set nova:b name \"\ue001\ue002 picture\""); }); later(1,()->shot(mc,"boss-picture"));
            later(.1,()->command(mc,"bossbar set nova:a name {\"text\":\""+"The words of this server are longer than the screen is wide, so they need a second line. ".repeat(3)+"\",\"color\":\"aqua\"}")); later(.5,()->shot(mc,"boss-long"));
            later(.1,()->command(mc,"bossbar set nova:a name \"METEOR\"")); later(.3,()->{}); later(.1,()->command(mc,"bossbar remove nova:a")); later(.12,()->shot(mc,"boss-leave")); later(.6,()->shot(mc,"boss-left"));
            later(.1,()->command(mc,BOSSES)); var parts=(boolean[])find(member(e,"what").getClass(),"on").get(member(e,"what"));
            for(int i=1;i<8;i++) { int k=i; later(.1,()->{ parts[0]=(k&1)!=0; parts[1]=(k&2)!=0; find(look.getClass(),"value").setInt(look,k>>2); }); later(.8,()->shot(mc,"boss-parts"+k)); }
            later(.1,()->{ parts[0]=parts[1]=false; find(look.getClass(),"value").setInt(look,0); }); later(.8,()->shot(mc,"boss-nothing"));
            later(.1,()->{ parts[0]=parts[1]=true; find(type,"enabled").set(e,false); }); later(1,()->shot(mc,"boss-off"));
            later(.1,()->{ find(type,"enabled").set(e,true); command(mc,"bossbar remove nova:a","bossbar remove nova:b"); }); later(.6,()->System.out.println("NOVA_SMOKE effects done"));
        }
        // The mouse of View Model: where it is, and what it does to the hand.
        private double handX,handY;
        private void mouse(Minecraft mc,double x,double y) throws Exception {
            handX=x; handY=y; var w=mc.getWindow(); for(var name:new String[]{"xpos","ypos"}) { var f=net.minecraft.client.MouseHandler.class.getDeclaredField(name); f.setAccessible(true);
                f.setDouble(mc.mouseHandler,name.equals("xpos")?x*w.getScreenWidth()/w.getGuiScaledWidth():y*w.getScreenHeight()/w.getGuiScaledHeight()); } }
        private void overHand(Minecraft mc,int which) throws Exception {
            var e=((java.lang.reflect.Field)field("Panels","VIEW_MODEL")).get(null); var s=member(((Object[])member(e,"hands"))[which],"shape"); var w=mc.getWindow();
            double l=((Number)member(s,"left")).doubleValue(),r=((Number)member(s,"right")).doubleValue(),b=((Number)member(s,"low")).doubleValue(),t=((Number)member(s,"high")).doubleValue();
            System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE hand %d %.2f..%.2f %.2f..%.2f%n",which,l,r,b,t);
            mouse(mc,(Math.max(l,-1)+Math.min(r,1)+2)/4*w.getGuiScaledWidth(),(2-Math.max(b,-1)-t)/4*w.getGuiScaledHeight()); }
        private net.minecraft.client.input.MouseButtonEvent press(int button,int keys) { return new net.minecraft.client.input.MouseButtonEvent(handX,handY,new net.minecraft.client.input.MouseButtonInfo(button,keys)); }
        private void pull(Minecraft mc,int button,int keys,double dx,double dy,String picture) {
            later(.1,()->System.out.println("NOVA_SMOKE took "+mc.gui.screen().mouseClicked(press(button,keys),false)));
            for(int i=1;i<=20;i++) later(.015,()->{ mouse(mc,handX+dx/20,handY+dy/20); mc.gui.screen().mouseDragged(press(button,keys),dx/20,dy/20); });
            later(.15,()->shot(mc,picture)); later(.1,()->mc.gui.screen().mouseReleased(press(button,keys))); }
        private void values(String what) { later(.02,()->{ var e=((java.lang.reflect.Field)field("Panels","VIEW_MODEL")).get(null); var goal=e.getClass().getDeclaredMethod("goal",int.class); goal.setAccessible(true);
            System.out.println("NOVA_SMOKE place "+what+" "+java.util.Arrays.toString((float[])member(goal.invoke(e,0),"v"))+" "+java.util.Arrays.toString((float[])member(goal.invoke(e,1),"v"))); }); }
        /** "potions": two effects with the widget and without it. Only without it the icons of the game are in the corner. */
        private void potions(Minecraft mc) throws Exception {
            plan.clear(); at=0; put("PotionHud","enabled",true);
            command(mc,"effect give @a speed 300 1","effect give @a strength 300 0");
            later(2,()->shot(mc,"potions-widget")); later(.1,()->put("PotionHud","enabled",false)); later(.6,()->shot(mc,"potions-game")); later(.1,()->{ command(mc,"effect clear @a"); System.out.println("NOVA_SMOKE potions done"); });
        }
        /** "totem": the own totem in both hands, from outside, in the inventory, on the ground, in a frame, with a name and as a talisman, and when it saves somebody. */
        private void totem(Minecraft mc) throws Exception {
            plan.clear(); at=0; put("WatermarkHud","enabled",false); put("MediaHud","enabled",false); put("Totems","enabled",true); put("Totems","particles",true); put("Totems","glint",false); put("Totems","special",false);
            command(mc,"time set noon","gamemode survival @a","item replace entity @a weapon.mainhand with totem_of_undying","item replace entity @a weapon.offhand with totem_of_undying","fill 320 159 284 335 159 300 smooth_stone","fill 324 160 287 331 163 287 stone_bricks","tp @a 327.5 160 292.5 180 12","effect clear @a","summon item_frame 328 161 288 {Facing:3b,Item:{id:\"minecraft:totem_of_undying\"}}","summon item 326.2 161 289.5 {Item:{id:\"minecraft:totem_of_undying\"},PickupDelay:32767s,Age:-32768s}");
            later(3,()->shot(mc,"totem-first")); later(.1,()->put("Totems","glint",true)); later(.6,()->shot(mc,"totem-glint")); later(.1,()->put("Totems","glint",false));
            later(.1,()->mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT)); later(.7,()->shot(mc,"totem-front")); later(.1,()->mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK)); later(.7,()->shot(mc,"totem-back")); later(.1,()->mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            later(.1,()->command(mc,"item replace entity @a container.10 with totem_of_undying","item replace entity @a container.11 with totem_of_undying[custom_model_data={floats:[1f]}]","item replace entity @a container.12 with totem_of_undying[custom_name=\"Name\"]"));
            later(.6,()->mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player))); later(.8,()->shot(mc,"totem-inventory")); later(.1,()->mc.gui.setScreen(null));
            later(.5,()->mc.getConnection().handleEntityEvent(new net.minecraft.network.protocol.game.ClientboundEntityEventPacket(mc.player,(byte)35))); for(int i=0;i<8;i++) { int k=i; later(i==0?.12:.22,()->shot(mc,"totem-pop-"+k)); }
            later(2,()->put("Totems","enabled",false)); later(.6,()->shot(mc,"totem-off")); later(.1,()->{ command(mc,"gamemode creative @a","kill @e[type=item_frame]","kill @e[type=item]"); System.out.println("NOVA_SMOKE totem done"); });
        }
        /** "viewmodel": the item in the hand is taken with the mouse in the chat: moved, turned, resized, put back, then a block, the other hand, the empty hand and a map. */
        private void viewModel(Minecraft mc) throws Exception {
            plan.clear(); at=0; int LEFT=com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,RIGHT=com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT,MIDDLE=com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE;
            var e=((java.lang.reflect.Field)field("Panels","VIEW_MODEL")).get(null); var type=e.getClass(); put("WatermarkHud","enabled",false); put("MediaHud","enabled",false);
            command(mc,"item replace entity @a weapon.mainhand with diamond_sword","item replace entity @a weapon.offhand with shield"); find(type,"enabled").set(e,true);
            var each=(boolean[])find(member(e,"what").getClass(),"on").get(member(e,"what"));
            later(1.5,()->shot(mc,"vm-rest")); later(.1,()->mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("",false))); later(.3,()->mouse(mc,20,20)); later(.4,()->shot(mc,"vm-chat"));
            later(.1,()->overHand(mc,0)); later(.7,()->shot(mc,"vm-hover"));
            pull(mc,LEFT,0,-150,-60,"vm-move"); values("moved"); pull(mc,RIGHT,0,120,40,"vm-turn"); values("turned"); pull(mc,RIGHT,com.mojang.blaze3d.platform.InputConstants.MOD_SHIFT,0,90,"vm-roll"); values("rolled");
            for(int i=0;i<8;i++) later(.04,()->mc.gui.screen().mouseScrolled(handX,handY,0,1)); later(.4,()->shot(mc,"vm-big")); values("big");
            for(int i=0;i<20;i++) later(.04,()->mc.gui.screen().mouseScrolled(handX,handY,0,-1)); later(.4,()->shot(mc,"vm-small")); values("small");
            later(.1,()->mc.gui.setScreen(null)); later(.5,()->shot(mc,"vm-closed")); later(.1,()->mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.component.SwingAnimation.DEFAULT,true)); later(.12,()->shot(mc,"vm-swing"));
            later(.5,()->mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("",false))); later(.4,()->overHand(mc,0)); later(.2,()->mc.gui.screen().mouseClicked(press(MIDDLE,0),false)); values("reset"); later(.6,()->shot(mc,"vm-reset"));
            later(.1,()->overHand(mc,1)); later(.7,()->shot(mc,"vm-off")); pull(mc,LEFT,0,60,-70,"vm-off-move"); values("off");
            later(.1,()->{ each[0]=true; var m=type.getDeclaredMethod("changed"); m.setAccessible(true); m.invoke(e); command(mc,"item replace entity @a weapon.mainhand with grass_block"); }); later(1,()->overHand(mc,0)); later(.5,()->shot(mc,"vm-block")); pull(mc,LEFT,0,-200,-30,"vm-block-move"); values("block");
            later(.1,()->command(mc,"item replace entity @a weapon.mainhand with diamond_sword")); later(1,()->shot(mc,"vm-each-sword")); values("sword"); later(.1,()->command(mc,"item replace entity @a weapon.mainhand with grass_block")); later(1,()->shot(mc,"vm-each-block")); values("block again");
            later(.1,()->command(mc,"item replace entity @a weapon.mainhand with air","item replace entity @a weapon.offhand with air")); later(1,()->overHand(mc,0)); later(.5,()->shot(mc,"vm-arm"));
            later(.1,()->command(mc,"item replace entity @a weapon.mainhand with filled_map[map_id=0]")); later(1,()->overHand(mc,0)); later(.5,()->shot(mc,"vm-map"));
            later(.1,()->{ mc.gui.setScreen(null); find(type,"enabled").set(e,false); }); later(.5,()->shot(mc,"vm-switched-off")); later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        /** "domainsound", "rasensound", "chisound", "holsound": one whole scene in its own time, not muted, and the sounds in it. */
        private void domainSound(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"fill 312 120 280 344 128 308 air","kill @e[type=villager]","tp @a 327.5 120 300.5 180 8");
            var e=((java.lang.reflect.Field)field("Panels",film)).get(null); var type=e.getClass();
            later(0,()->{ mc.player.getAbilities().flying=false; set("FakePlayer","enabled",true); find(type,"enabled").set(e,true); var sw=type.getDeclaredMethod("switched"); sw.setAccessible(true); sw.invoke(e); ears(mc,"show"); });
            for(int brief=0;brief<2;brief++) { int length=brief; later(5,()->{ var way=member(e,"length"); find(way.getClass(),"value").setInt(way,length); System.out.println("NOVA_SMOKE sound "+(length==0?"full":"short")); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null); var m=type.getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=type.getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); });
            for(int i=0;i<760;i++) later(.02,()->ears(mc,"show")); }
            later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        /** "domain", "rasen", "chi", "hol": the Domain Expansion, the Rasengan, the Chidori or Hollow Purple in the world, seen in its four ways, and then stopped by a hit. */
        private void domain(Minecraft mc) throws Exception {
            plan.clear(); at=0; command(mc,"fill 312 120 280 344 128 308 air","kill @e[type=villager]","tp @a 327.5 120 300.5 180 8");
            var e=((java.lang.reflect.Field)field("Panels",film)).get(null); var type=e.getClass();
            later(4,()->{ mc.player.getAbilities().flying=false; set("FakePlayer","enabled",true); find(type,"enabled").set(e,true); var sw=type.getDeclaredMethod("switched"); sw.setAccessible(true); sw.invoke(e); });
            double[][] when={{.1,1.2,2.1,3.0,7.1,9.1,9.7,10.7,11.8,12.7,13.25,13.6,13.85,14.3},{.3,1.2,2.1,3.0,7.1,9.7,11.8},{.6,2.1,3.0,7.1,9.7,11.8,12.9,13.9},{.6,1.7,3.0,7.1,9.7,11.8,12.9}}; if(film.equals("RASENGAN")) when=new double[][]{{.3,.55,1.0,1.6,2.1,2.4,2.6,2.85,3.2,3.35,3.5,3.65,4.0,4.4,4.56,4.65,4.8,5.0,5.3,5.8,6.2,6.6},{.3,1.0,1.6,2.4,3.4,3.6,4.2,4.6,4.8,5.3,6.2},{.6,1.6,2.4,2.9,3.4,4.0,4.6,5.0,5.8},{.6,1.6,2.4,2.9,3.4,4.0,4.6,5.0,5.8,6.7}};
            if(film.equals("CHIDORI")) when=new double[][]{{.05,.2,.35,.6,1.0,1.55,1.8,2.2,2.5,2.8,3.0,3.1,3.2,3.4,3.7,4.0,4.3,4.45,4.55,4.7,4.9,5.3,5.8,6.5,6.9},{.2,.4,1.0,1.6,1.9,2.3,2.7,3.0,3.3,3.8,4.3,4.5,4.7,5.0,5.6,6.5},{.3,.8,1.7,2.3,2.8,3.4,4.0,4.5,4.8,5.3,6.3},{.4,1.6,2.0,2.4,2.8,3.4,4.1,4.5,4.7,5.0,5.8,6.8}};
            if(film.equals("HOLLOW")) when=new double[][]{{.3,.7,1.2,1.7,2.1,2.4,2.8,3.3,3.9,4.5,5.0,5.2,5.6,6.4,7.0,7.12,7.3,7.5,7.7,7.9,8.2,8.7,9.1,9.8,10.6,11.4,12.2,13.0,13.6},{.3,.7,1.3,2.5,4.5,5.2,5.6,6.4,7.0,7.12,7.3,7.5,7.8,8.2,8.8,9.6,10.8,13.0},{.4,.8,1.4,2.2,2.6,3.4,4.6,5.3,6.4,7.2,7.6,8.2,8.8,10.0,12.0,13.6},{.4,.8,1.4,2.6,5.2,5.6,6.4,7.12,7.4,7.8,8.3,8.9,10.0,12.0}};
            // "raseneyes", "chieyes", "holeyes": only out of the own eyes, from the beginning to the end.
            if(eyesOnly) { when[1]=new double[36]; for(int i=0;i<36;i++) when[1][i]=film.equals("HOLLOW")?.3+.38*i:.2+.18*i; }
            for(int v:eyesOnly?new int[]{1}:new int[]{0,1,3,2}) { int w=v; later(v==0 || eyesOnly?5:2.4,()->{ var view=member(e,"view"); find(view.getClass(),"value").setInt(view,w); mc.options.setCameraType(w==2?net.minecraft.client.CameraType.THIRD_PERSON_BACK:net.minecraft.client.CameraType.FIRST_PERSON);
                    var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null); var m=type.getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                    var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=type.getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); if(!film.equals("SUKUNA")) ((net.minecraft.world.entity.LivingEntity)dummy).deathTime=1; }); later(.6,()->{});
                double[] row=when[v==3?2:v==2?3:v]; for(double t:row) { later(.05,()->{ var show=member(e,"show"); find(show.getClass(),"t").setDouble(show,t); }); later(.12,()->shot(mc,(film.equals("RASENGAN")?"ras":film.equals("CHIDORI")?"chi":film.equals("HOLLOW")?"hol":"dom")+w+"-"+(int)Math.round(1000+100*t))); }
                later(.1,()->{ if(film.equals("HOLLOW")) { var m=type.getDeclaredMethod("finish",boolean.class); m.setAccessible(true); m.invoke(e,true); } else { var m=type.getDeclaredMethod("finish"); m.setAccessible(true); m.invoke(e); } }); }
            later(1,()->{ mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); shot(mc,"dom-after"); });
            // A hit gives the camera back at once.
            later(2,()->{ var view=member(e,"view"); find(view.getClass(),"value").setInt(view,0);
                var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null); var m=type.getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=type.getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); });
            later(1.5,()->{ var m=type.getDeclaredMethod("films"); m.setAccessible(true); System.out.println("NOVA_SMOKE domain films before the hit "+m.invoke(e)); mc.player.hurtDuration=10; mc.player.hurtTime=10; });
            later(.04,()->{ var m=type.getDeclaredMethod("films"); m.setAccessible(true); System.out.println("NOVA_SMOKE domain films after the hit "+m.invoke(e)); });
            later(.5,()->System.out.println("NOVA_SMOKE domain gone after the hit "+(member(e,"show")==null))); later(.3,()->System.out.println("NOVA_SMOKE effects done"));
        }
        private void burst(Minecraft mc,String name,double gap,int count) { for(int i=0;i<count;i++) { int k=10+i; later(gap,()->shot(mc,name+"-"+k)); } }
        /** "effects": the scan of the Target ESP, the three emotes, the zones, the chorus and a real mob that dies in five ways. "emotes" and "kills": only these. */
        private void effects(Minecraft mc,String what) throws Exception {
            if(what.equals("tags")) { tags(mc); return; }
            if(what.equals("beasts")) { beasts(mc); return; }
            if(what.equals("quantum")) { quantum(mc); return; }
            boolean all=what.equals("effects"),emotes=all || what.equals("emotes"),kills=all || what.equals("kills");
            plan.clear(); at=0;
            command(mc,"time set 13000","fill 312 120 280 344 128 308 air","fill 312 119 280 344 119 308 stone","kill @e[type=villager]","tp @a 327.5 120 300.5 180 8");
            if(all) { later(0,()->{ mc.player.getAbilities().flying=false; mc.player.setXRot(8); set("FakePlayer","enabled",true); set("TargetEsp","enabled",true); set("TargetEsp","mode",6); });
            later(2.5,()->{}); burst(mc,"scan",.22,6);
            later(.1,()->{ var h=((java.lang.reflect.Field)field("TargetEsp","hit")).get(null); var m=h.getClass().getDeclaredMethod("hit",boolean.class); m.setAccessible(true); m.invoke(h,true); }); burst(mc,"scanhit",.07,6);
            }
            later(.2,()->{ set("TargetEsp","enabled",false); set("FakePlayer","enabled",false); var e=((java.lang.reflect.Field)field("Panels","EMOTES")).get(null); find(e.getClass(),"enabled").set(e,true); });
            later(1,()->{ mc.player.getAbilities().flying=false; mc.player.setXRot(8); }); if(!all) later(2,()->{});
            if(emotes) for(int id=1;id<4;id++) { int n=id; later(.8,()->{ var m=Class.forName("nova.visuals.Emotes").getDeclaredMethod("play",int.class); m.setAccessible(true); m.invoke(null,n); }); burst(mc,"emote"+id,.32,16); later(.6,()->{}); }
            if(all) { later(.3,()->{ set("SpawnerZone","enabled",true); command(mc,"setblock 327 120 293 spawner","setblock 335 120 290 torch"); mc.player.setXRot(25); }); later(2.5,()->shot(mc,"zone-0")); later(.7,()->shot(mc,"zone-1"));
            later(.1,()->{ set("SpawnerZone","enabled",false); set("BeaconRange","enabled",true); command(mc,"setblock 327 120 293 air","fill 325 119 291 329 119 295 iron_block","setblock 327 120 293 beacon"); }); later(6,()->shot(mc,"beacon-0"));
            later(.1,()->{ set("BeaconRange","enabled",false); command(mc,"setblock 327 120 293 air","fill 325 119 291 329 119 295 stone","item replace entity @a weapon.mainhand with chorus_fruit 16"); var e=((java.lang.reflect.Field)field("Panels","CHORUS_PREVIEW")).get(null); find(e.getClass(),"enabled").set(e,true); }); later(2,()->shot(mc,"chorus-0")); later(.8,()->shot(mc,"chorus-1")); }
            later(.1,()->{ var e=((java.lang.reflect.Field)field("Panels","CHORUS_PREVIEW")).get(null); find(e.getClass(),"enabled").set(e,false); set("Shatter","enabled",true); set("Shatter","playersOnly",false); mc.player.setXRot(12); command(mc,"item replace entity @a weapon.mainhand with diamond_sword"); });
            if(kills) for(int v=3;v<8;v++) { int w=v; later(.2,()->{ set("Shatter","style",w); command(mc,"summon villager 327.5 120 296.8 {NoAI:1b,Silent:1b}"); }); later(1.4,()->{ if(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) mc.gameMode.attack(mc.player,hit.getEntity()); else System.out.println("NOVA_SMOKE nobody to hit"); });
                later(.8,()->command(mc,"damage @e[type=villager,limit=1] 100 player_attack by @p")); burst(mc,"mob"+w,.2,16); later(1.2,()->{}); }
            later(.1,()->System.out.println("NOVA_SMOKE effects done"));
        }
        private net.minecraft.client.player.RemotePlayer bot;
        private void acts(Minecraft mc,String scene,double t) throws Exception {
            while(!plan.isEmpty() && t>=plan.firstKey()) plan.pollFirstEntry().getValue().run();
            if(scene.equals("pulse")||scene.equals("outline")||scene.equals("card")) {
                int y=mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,327,291);
                mc.player.getAbilities().flying=true;
                mc.player.setPos(327.5,y+(scene.equals("pulse")?3:0),291.5); mc.player.setDeltaMovement(0,0,0);
                mc.player.setXRot(scene.equals("card")?5:70); mc.player.setYRot(180);
                if(scene.equals("pulse") && acted==0 && t>2) {
                    acted=1; var m=Class.forName("nova.visuals.JumpPulseRenderer").getDeclaredMethod("trigger",net.minecraft.client.player.LocalPlayer.class,net.minecraft.world.phys.Vec3.class);
                    m.setAccessible(true); pulse=System.nanoTime(); m.invoke(null,mc.player,new net.minecraft.world.phys.Vec3(327.5,y,291.5)); }
                for(int i=0;i<3;i++) if(scene.equals("pulse") && acted==i+1 && (System.nanoTime()-pulse)*1e-9>.2+.25*i) { acted++; shot(mc,"pulse-"+i); }
                if(scene.equals("card")) {
                    if(acted==0 && t>1) { acted=1;
                        bot=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(new java.util.UUID(7,7),"Target"));
                        bot.setId(-777); bot.setPos(328.7,y,287.5); bot.setOldPosAndRot();
                        bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                        bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));
                        mc.level.addEntity(bot); bot.setHealth(20); }
                    if(acted==1 && t>1.3) { acted=2; var m=Class.forName("nova.visuals.EnemyTracker").getDeclaredMethod("practiceHit",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(null,bot); }
                    if(acted==2 && t>3.5) { acted=3; shot(mc,"card-full"); }
                    if(acted==3 && t>3.6) { acted=4; bot.setHealth(7); }
                }
            }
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
            acted=0; plan.clear();
            if(scene.equals("swing")) swings(mc);
            eyesOnly=scene.endsWith("eyes"); if(eyesOnly) { film=scene.equals("raseneyes")?"RASENGAN":scene.equals("holeyes")?"HOLLOW":"CHIDORI"; domain(mc); }
            if(scene.equals("domain") || scene.equals("rasen") || scene.equals("chi") || scene.equals("hol")) { film=scene.equals("hol")?"HOLLOW":scene.equals("rasen")?"RASENGAN":scene.equals("chi")?"CHIDORI":"SUKUNA"; domain(mc); }
            if(scene.equals("domainsound") || scene.equals("rasensound") || scene.equals("chisound") || scene.equals("holsound")) { film=scene.equals("holsound")?"HOLLOW":scene.equals("rasensound")?"RASENGAN":scene.equals("chisound")?"CHIDORI":"SUKUNA"; domainSound(mc); }
            if(scene.equals("bossbars")) bossBars(mc);
            if(scene.equals("viewmodel")) viewModel(mc);
            if(scene.equals("totem")) totem(mc); if(scene.equals("potions")) potions(mc);
            if(java.util.Set.of("effects","emotes","kills","tags","beasts","quantum").contains(scene)) effects(mc,scene);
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
    $null = $process.Handle # Without this the exit code stays empty.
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



