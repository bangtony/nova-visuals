param(
    [string]$Jdk='',
    [switch]$CompileOnly,
    [switch]$Light,
    [switch]$ShortView,
    [string]$Tag='base',
    [string]$Jar='',
    [string]$Scenes='none,user,map,hud',
    [int]$Seconds=5,
    [int]$Load=7000,
    [int]$View=10,
    [string]$Heap='3G',
    [switch]$Jfr,
    [switch]$Profile,
    [switch]$Freeze,
    [switch]$Mid,
    [switch]$Mine,   # The graphics settings of the user at any distance.
    [string]$Place="NovaMapLightLab", # The world. Another one is a copy in arena-fabric/saves, and the view is over its land.
    [switch]$Land,   # "mine": the view over the land.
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
$classes = Join-Path $PSScriptRoot 'enemy-classes'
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
            String image="minimap-"+System.getProperty("nova.smoke.theme")+"-"+name.replace('*','0')+".png";
            requested++;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(),result->{
                images.put(image,result);
                captures.incrementAndGet();
            });
        }

        private void waitStep(int ms) {step++;next=System.nanoTime()+1_000_000L*ms;}
        private int pair;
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
        // The classes that really run: the mod has a loader of its own, so that it can be updated in the game.
        private static Class<?> ours(String name) throws ClassNotFoundException { try { return Class.forName(name,true,Class.forName("nova.boot.Boot").getField("mod").get(null).getClass().getClassLoader()); } catch(ClassNotFoundException e) { throw e; } catch(ReflectiveOperationException e) { return Class.forName(name); } }
        private static Object field(String cls,String name) throws Exception {
            var f=ours("nova.visuals."+cls).getDeclaredField(name); f.setAccessible(true); return f; }
        private static void put(String cls,String name,Object value) throws Exception {
            ((java.lang.reflect.Field)field(cls,name)).set(null,value); }
        private static void effect(String name,Object enabled,int mode) throws Exception {
            var type=ours("nova.visuals.WorldEffect");
            for(var e:type.getEnumConstants()) if(((Enum<?>)e).name().equals(name)) {
                var f=type.getDeclaredField("enabled"); f.setAccessible(true); f.set(e,enabled);
                if(mode>=0) { f=type.getDeclaredField("mode"); f.setAccessible(true); f.set(e,mode); }
            }
        }
        private boolean moving,swapped,mid;
        private double blow;
        private void command(Minecraft mc,String... lines) {
            var server=mc.getSingleplayerServer();
            server.execute(()->{ var src=server.createCommandSourceStack().withSuppressedOutput();
                for(var c:lines) server.getCommands().performPrefixedCommand(src,c); });
        }
        /** One panel by its name, the whole Helper page with "*". */
        private static void panels(String name) throws Exception {
            Object pages;
            try { pages=((java.lang.reflect.Field)field("Panels","PAGES")).get(null); } catch(ClassNotFoundException old) { return; }
            var base=ours("nova.visuals.Panel"); var on=base.getDeclaredField("enabled"); var id=base.getDeclaredField("id"); var switched=base.getDeclaredMethod("switched");
            on.setAccessible(true); id.setAccessible(true); switched.setAccessible(true);
            var list=(Object[])pages;
            for(int i=0;i<list.length;i++) for(var panel:(Object[])list[i]) {
                boolean next=name.equals("*")?i==list.length-1:id.get(panel).equals(name);
                if(next==on.getBoolean(panel)) continue;
                on.setBoolean(panel,next); switched.invoke(panel);
            }
        }
        private static Object member(Object o,String name) throws Exception { for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()) try { var f=c.getDeclaredField(name); f.setAccessible(true); return f.get(o); } catch(NoSuchFieldException up) {} throw new NoSuchFieldException(name); }
        private static void member(Object o,String name,Object value) throws Exception { for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()) try { var f=c.getDeclaredField(name); f.setAccessible(true); f.set(o,value); return; } catch(NoSuchFieldException up) {} throw new NoSuchFieldException(name); }
        private static final String[] MODULES={"SLOT_TIMER","NO_RENDER","NAME_PROTECT","AUCTION_HELPER","AUCTION_FILTER","KIT_COLLECTOR"};
        /** The features of 0.5.1. slots0 and chest0 are the same views without them. */
        private void modules(Minecraft mc,String scene) throws Exception {
            if(!java.util.Arrays.stream(scenes).anyMatch(s->s.equals("slots0") || s.equals("chest0") || s.equals("names") || s.equals("norender") || s.equals("folk0") || s.equals("kit0"))) return;
            crowd(mc,scene.startsWith("folk") || scene.startsWith("tab")); mc.options.keyPlayerList.setDown(scene.startsWith("tab"));
            var type=ours("nova.visuals.Panels"); var panels=new java.util.HashMap<String,Object>();
            for(var n:MODULES) try { var f=type.getDeclaredField(n); f.setAccessible(true); panels.put(n,f.get(null)); member(f.get(null),"enabled",false); } catch(NoSuchFieldException old) {}
            mc.gui.setScreen(null);
            var bag=mc.player.getInventory(); if(full==null) { full=new net.minecraft.world.item.ItemStack[41]; for(int i=0;i<41;i++) full[i]=bag.getItem(i); }
            for(int i=0;i<41;i++) bag.setItem(i,scene.startsWith("kit")?net.minecraft.world.item.ItemStack.EMPTY:full[i]);
            var cool=mc.player.getCooldowns();
            for(int i=0;i<9;i++) if(!bag.getItem(i).isEmpty()) if(scene.startsWith("slots")) cool.addCooldown(bag.getItem(i),20*(100+i)); else cool.removeCooldown(cool.getCooldownGroup(bag.getItem(i)));
            if(scene.equals("slots")) member(panels.get("SLOT_TIMER"),"enabled",true);
            if(scene.equals("norender")) { for(var o:(Object[])member(panels.get("NO_RENDER"),"rows")) java.util.Arrays.fill((boolean[])member(o,"on"),true); member(panels.get("NO_RENDER"),"enabled",true); }
            if(scene.equals("names") || (scene.startsWith("folk") || scene.startsWith("tab")) && !scene.endsWith("0")) { var p=panels.get("NAME_PROTECT"); java.util.Arrays.fill((boolean[])member(member(p,"who"),"on"),true); member(member(p,"skins"),"value",scene.endsWith("n")?0:3); member(p,"enabled",true); }
            if(!scene.startsWith("chest") && !scene.startsWith("kit")) return;
            var c=new net.minecraft.world.SimpleContainer(54); var items=new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.ENDER_PEARL,net.minecraft.world.item.Items.GOLDEN_APPLE,net.minecraft.world.item.Items.DIAMOND,net.minecraft.world.item.Items.TORCH};
            for(int i=0;i<45;i++) { var s=new net.minecraft.world.item.ItemStack(items[i%4],1+i%16); s.set(net.minecraft.core.component.DataComponents.LORE,new net.minecraft.world.item.component.ItemLore(java.util.List.of(net.minecraft.network.chat.Component.literal("Price: $"+(1200+i*317%2900))))); c.setItem(i,s); }
            if(scene.equals("chestah")) member(panels.get("AUCTION_HELPER"),"enabled",true);
            if(scene.equals("chestkit")) { var p=panels.get("KIT_COLLECTOR"); var piece=ours("nova.visuals.KitCollector$Piece").getDeclaredConstructors()[0]; piece.setAccessible(true); var kit=((Object[][])member(p,"kits"))[0];
                for(int i=0;i<36;i++) kit[i]=piece.newInstance(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(items[i%4]),16,""); member(p,"made",-1); member(p,"enabled",true); }
            if(scene.equals("kit")) { var p=panels.get("KIT_COLLECTOR"); var piece=ours("nova.visuals.KitCollector$Piece").getDeclaredConstructors()[0]; piece.setAccessible(true); var kit=((Object[][])member(p,"kits"))[0];
                var all=net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(i->i!=net.minecraft.world.item.Items.AIR).toList();
                for(int i=0;i<41;i++) { var item=all.get(i*29%all.size()); kit[i]=piece.newInstance(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item),2+i,""); } member(p,"made",-1); member(p,"enabled",true); }
            mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(net.minecraft.world.inventory.ChestMenu.sixRows(99,bag,c),bag,net.minecraft.network.chat.Component.literal("Auction")));
        }
        private net.minecraft.world.item.ItemStack[] full;
        private final java.util.ArrayList<net.minecraft.client.player.RemotePlayer> people=new java.util.ArrayList<>();
        /** A busy server: 60 players before the eyes and 100 names in the list. Only this game knows them. */
        @SuppressWarnings("unchecked")
        private void crowd(Minecraft mc,boolean on) throws Exception {
            if(on!=people.isEmpty()) return;
            var net0=mc.getConnection(); var map=(java.util.Map<java.util.UUID,net.minecraft.client.multiplayer.PlayerInfo>)member(net0,"playerInfoMap"); var listed=(java.util.Set<net.minecraft.client.multiplayer.PlayerInfo>)member(net0,"listedPlayers");
            if(!on) { for(var p:people) mc.level.removeEntity(p.getId(),net.minecraft.world.entity.Entity.RemovalReason.DISCARDED); people.clear(); map.keySet().removeIf(id->id.getMostSignificantBits()==77); listed.removeIf(i->i.getProfile().id().getMostSignificantBits()==77); return; }
            var look=mc.player.getViewVector(1); double yaw=Math.atan2(look.z,look.x);
            for(int i=0;i<100;i++) {
                var profile=new com.mojang.authlib.GameProfile(new java.util.UUID(77,i),"Player_"+(char)('a'+i%26)+i); var info=new net.minecraft.client.multiplayer.PlayerInfo(profile,false); map.put(profile.id(),info); listed.add(info);
                if(i%3==0) info.setTabListDisplayName(net.minecraft.network.chat.Component.literal("[VIP] ").withStyle(net.minecraft.ChatFormatting.GOLD).append(net.minecraft.network.chat.Component.literal(profile.name()).withStyle(net.minecraft.ChatFormatting.WHITE)));
                if(i>=60) continue;
                var p=new net.minecraft.client.player.RemotePlayer(mc.level,profile); p.setId(170010000+i); p.setNoGravity(true);
                double far=6+i/10*2.2,side=(i%10-4.5)*1.5; p.snapTo((Boolean.getBoolean("nova.land")?mc.player.getX():327.5)+Math.cos(yaw)*far-Math.sin(yaw)*side,(Boolean.getBoolean("nova.land")?mc.player.getY()-1:109)+i/10*.5,(Boolean.getBoolean("nova.land")?mc.player.getZ():291.5)+Math.sin(yaw)*far+Math.cos(yaw)*side,0,0); p.setOldPosAndRot();
                if(Boolean.getBoolean("nova.land")) { int k=0; for(var one:new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.DIAMOND_HELMET,net.minecraft.world.item.Items.NETHERITE_CHESTPLATE,net.minecraft.world.item.Items.DIAMOND_LEGGINGS,net.minecraft.world.item.Items.NETHERITE_BOOTS,net.minecraft.world.item.Items.DIAMOND_SWORD,net.minecraft.world.item.Items.TOTEM_OF_UNDYING}) { var held=new net.minecraft.world.item.ItemStack(one); if(k<5) held.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true); p.setItemSlot(new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,net.minecraft.world.entity.EquipmentSlot.CHEST,net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET,net.minecraft.world.entity.EquipmentSlot.MAINHAND,net.minecraft.world.entity.EquipmentSlot.OFFHAND}[k++],held); } }
                mc.level.addEntity(p); people.add(p);
            }
        }
        /** Two bars of a server, the first with the longest words one sees. */
        private static final String[] BOSSES={"bossbar add nova:a [{\"text\":\"LIFESTEAL SEASON 1!\",\"color\":\"gold\"},{\"text\":\" - SEASON 1 IS NOW LIVE! GET READY TO STAKE YOUR CLAIM AND SURVIVE\",\"color\":\"yellow\"}]","bossbar add nova:b [{\"text\":\"METEOR\",\"color\":\"aqua\"},{\"text\":\" play.example.net EU!\",\"color\":\"white\"}]",
            "bossbar set nova:a color red","bossbar set nova:b color yellow","bossbar set nova:a max 100","bossbar set nova:a value 70","bossbar set nova:b max 100","bossbar set nova:b value 45","bossbar set nova:b style notched_10","bossbar set nova:a players @a","bossbar set nova:b players @a"};
        /**
         * "mine": everything as the user has it. "mine-Minimap", "mine-HudSettings.armor", "mine-motion_blur" (a panel): the same without one of them.
         * "mine-*" is without the mod, only the game and Sodium. With -Look the view is over the land.
         */
        private net.minecraft.world.phys.Vec3 home; private boolean turns;
        private final java.util.LinkedHashMap<String,Runnable> back=new java.util.LinkedHashMap<>();
        private static final String[] SWITCHES={"Minimap","PotionHud","WatermarkHud","SmoothUi","NotificationsHud","CrosshairHud","MediaHud","TargetEsp","MaceHelper","SpawnerZone","MotionBlur","Capes","Totems","NameTagHud","Shatter","Constellations","Trails","JumpPulse","BlockOutline","ArrowPanel","FogPanel","Auras","Hands","Wings","HudSettings.armor","HudSettings.tracking","HudSettings.inventory"};
        private void without(String what) throws Exception {
            if(Character.isUpperCase(what.charAt(0))) { int dot=what.indexOf('.'); java.lang.reflect.Field f; try { f=(java.lang.reflect.Field)field(dot<0?what:what.substring(0,dot),dot<0?"enabled":what.substring(dot+1)); } catch(ReflectiveOperationException e) { System.out.println("NOVA_SMOKE no switch "+what); return; }
                Object old=f.get(null); f.set(null,false); back.put(what,()->{ try { f.set(null,old); } catch(ReflectiveOperationException e) { throw new RuntimeException(e); } }); return; }
            var base=ours("nova.visuals.Panel"); var on=base.getDeclaredField("enabled"); var id=base.getDeclaredField("id"); var switched=base.getDeclaredMethod("switched"); on.setAccessible(true); id.setAccessible(true); switched.setAccessible(true);
            for(var page:(Object[])((java.lang.reflect.Field)field("Panels","PAGES")).get(null)) for(var panel:(Object[])page) if(on.getBoolean(panel) && (what.equals("*") || id.get(panel).equals(what))) {
                on.setBoolean(panel,false); switched.invoke(panel); back.put("panel "+id.get(panel),()->{ try { on.setBoolean(panel,true); switched.invoke(panel); } catch(ReflectiveOperationException e) { throw new RuntimeException(e); } }); }
        }
        private boolean mobs,chests;
        /** Commands from the eyes of the player. */
        private void command2(Minecraft mc,java.util.List<String> lines) { var server=mc.getSingleplayerServer(); server.execute(()->{ var p=server.getPlayerList().getPlayers().getFirst(); var src=p.createCommandSourceStack().withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS).withSuppressedOutput(); for(var c:lines) server.getCommands().performPrefixedCommand(src,c); }); }
        private void mine(Minecraft mc,String scene) throws Exception {
            for(var one:back.values()) one.run(); back.clear();
            mc.options.glintSpeed().set(scene.contains("@still")?0.0:0.5);
            try { put("Lean","allowed",!scene.contains("@old")); int part=scene.indexOf("@p="); put("Lean","parts",part<0?-1:Integer.parseInt(scene.substring(part+3).split("[^0-9]")[0])); } catch(ReflectiveOperationException e) {}
            int cut=scene.indexOf('-');
            if(cut>0) for(var what:scene.substring(cut+1).split("[+]")) if(what.equals("*")) { for(var one:SWITCHES) without(one); without("*"); } else without(what);
            mc.gui.setScreen(null);
            if(Boolean.getBoolean("nova.land") && System.getProperty("nova.place").equals("NovaMapLightLab")) { mc.player.setPos(400.5,88,300.5); mc.player.setYRot(215); mc.player.setXRot(12); command(mc,"tp @a 400.5 88 300.5 215 12"); }
            if(!System.getProperty("nova.place").equals("NovaMapLightLab")) { if(home==null) home=mc.player.position(); int top=mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,(int)home.x,(int)home.z)+8; mc.player.setPos(home.x,top,home.z); mc.player.setYRot(135); mc.player.setXRot(12); command(mc,"gamemode creative @a","tp @a "+home.x+" "+top+" "+home.z+" 135 12"); mc.player.getAbilities().flying=true; }
            if(scene.contains("@mobs") && !mobs) { mobs=true; var kinds=new String[]{"cow","zombie","sheep","pig","villager","skeleton","chicken","creeper"}; var lines=new java.util.ArrayList<String>(); lines.add("gamerule max_entity_cramming 0"); for(int i=0;i<160;i++) lines.add(String.format(java.util.Locale.ROOT,"summon %s ^%d ^%d ^%d {NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b}",kinds[i%8],(i%16-8)*2,-1-i/16%3,6+i/16*2)); command2(mc,lines); }
            if(scene.contains("@chests") && !chests) { chests=true; var lines=new java.util.ArrayList<String>(); for(int i=0;i<240;i++) lines.add(String.format(java.util.Locale.ROOT,"setblock ^%d ^%d ^%d %s",(i%20-10)*2,-3+i/20%4,8+i/20*2,i%3==0?"oak_sign":"chest")); command2(mc,lines); }
            crowd(mc,scene.contains("@crowd")); turns=scene.contains("@turn");
        }
        private void configure(Minecraft mc,String scene) throws Exception {
            if(scene.startsWith("mine")) { mine(mc,scene); return; }
            boolean all=scene.equals("all");
            if(Boolean.getBoolean("nova.freeze")) {
                put("Aurora","speed",0); put("Aurora","elapsed",37.25);
                for(var e:ours("nova.visuals.WorldEffect").getEnumConstants()) {
                    var f=e.getClass().getDeclaredField("speed"); f.setAccessible(true); f.set(e,0);
                    f=e.getClass().getDeclaredField("elapsed"); f.setAccessible(true); f.set(e,37.25);
                }
                for(var p:(Object[])ours("nova.visuals.Auras$Param").getEnumConstants())
                    if(p.toString().equals("SPEED")) { var f=p.getClass().getDeclaredField("value"); f.setAccessible(true); f.set(p,0); }
                for(var p:(Object[])((java.lang.reflect.Field)field("FogPanel","PARAMS")).get(null))
                    if(p.toString().equals("SPEED")) { var f=p.getClass().getDeclaredField("value"); f.setAccessible(true); f.set(p,0); }
            }
            effect("SKY",all,all?1:-1); effect("PARTICLES",all,-1);
            try { put("Wings","enabled",all); } catch(ClassNotFoundException old) {}
            for(var c:new String[]{"FogPanel","Trails","Auras","JumpPulse","Hands","BlockOutline","ArrowPanel","PotionHud","Minimap"}) put(c,"enabled",all);
            for(var c:new String[]{"tracking","armor","inventory"}) put("HudSettings",c,all);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            moving=false;
            if(scene.equals("notch")) {
                // Exercise the real HUD and animation with a fixed track, without querying the desktop.
                var example=ours("nova.visuals.MediaHud").getDeclaredMethod("example");
                example.setAccessible(true);
                put("MediaFeed","track",example.invoke(null));
                put("MediaFeed","next",System.nanoTime()+300_000_000_000L);
                put("MediaHud","enabled",true);
                put("WatermarkHud","enabled",false);
                var type=ours("nova.visuals.HudPiece");
                var move=type.getDeclaredMethod("move",double.class,double.class,int.class,int.class);
                move.setAccessible(true);
                move.invoke(((java.lang.reflect.Field)field("HudPiece","MEDIA")).get(null),960.,0.,1920,1080);
            } else if (java.util.Arrays.asList(scenes).contains("notch")) put("MediaHud","enabled",false);
            if(scene.equals("user")) {
                effect("PARTICLES",true,2);
                for(var c:new String[]{"Trails","JumpPulse","BlockOutline","ArrowPanel","PotionHud","Minimap"}) put(c,"enabled",true);
                for(var c:new String[]{"tracking","armor","inventory"}) put("HudSettings",c,true);
            }
            // Builds before 0.1.2 do not have these.
            for(var c:new String[]{"WatermarkHud","CrosshairHud","SmoothUi","NotificationsHud","TimeWeather"}) try { put(c,"enabled",scene.equals("pack") || scene.equals(c)); } catch(ClassNotFoundException old) {}
            if(scene.equals("pack") || scene.equals("WatermarkHud")) { var f=field("WatermarkHud","chips"); java.util.Arrays.fill((boolean[])((java.lang.reflect.Field)f).get(null),true); }
            if(scene.equals("pack") || scene.equals("NotificationsHud")) { ((int[])((java.lang.reflect.Field)field("NotificationsHud","values")).get(null))[0]=60; var m=ours("nova.visuals.NotificationsHud").getDeclaredMethod("module",String.class,boolean.class); m.setAccessible(true); for(int i=0;i<4;i++) m.invoke(null,"Trails",i%2==0); }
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
            // The same view with and without the wings.
            if(scene.equals("wings") || scene.equals("demon") || scene.equals("back")) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            if(scene.equals("wings") || scene.equals("demon")) put("Wings","enabled",true);
            if(scene.equals("demon")) put("Wings","style",1);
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
            mc.gui.setScreen(scene.equals("menu")?(Screen)ours("nova.visuals.NovaScreen").getConstructor(Screen.class).newInstance((Object)null):null);
            if(scene.equals("third")) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            mc.player.setYRot(180); mc.player.setXRot(scene.endsWith("down")?60:15);
            // Builds before 0.3.0 do not have these. "target" is the same view without the light.
            for(var c:new String[]{"TargetEsp","FakePlayer","MotionBlur","SpawnerZone","BeaconRange"}) try { put(c,"enabled",false); } catch(ClassNotFoundException old) {}
            if(scene.startsWith("target") || scene.startsWith("esp") || scene.startsWith("zone") || scene.startsWith("enemy") || scene.startsWith("exec") || scene.startsWith("dom") || scene.startsWith("chi") || scene.startsWith("hol") || scene.startsWith("ras")) {
                mc.player.setPos(327.5,120,300.5); mc.player.setXRot(8);
                command(mc,"tp @a 327.5 120 300.5 180 8",scene.startsWith("zone")?"setblock 327 120 292 spawner":"setblock 327 120 292 air");
                if(!scene.startsWith("zone")) put("FakePlayer","enabled",true);
                if(scene.startsWith("esp")) { put("TargetEsp","enabled",true); put("TargetEsp","mode",scene.charAt(3)-'0'); ((int[])((java.lang.reflect.Field)field("TargetEsp","values")).get(null))[4]=scene.endsWith("dark")?0:100; }
                if(scene.equals("zones")) put("SpawnerZone","enabled",true);
            }
            // The card of the enemy tracker: "enemy" beside the target, "enemyscreen" on the screen. "target" is the same view without it.
            if(scene.startsWith("enemy")) { put("HudSettings","tracking",true); put("TargetCard","anchored",scene.equals("enemy")); put("TargetCard","dock",-1); }
            if(scene.equals("turnblur")) put("MotionBlur","enabled",true);
            // The features made of panels. "held", "thrown" and "crowd" are the views of the others without them.
            panels(scene.equals("boxes")?"custom_hitbox":scene.equals("aim")?"prediction":scene.equals("arms")?"hands_3d":scene.equals("glow")?"hand_highlight"
                    :scene.equals("chunks")?"chunk_animator":scene.equals("helper")?"*":"");
            // "arms" is the Combo, which draws the arm of the player.
            if(scene.equals("arms")) member(member(((java.lang.reflect.Field)field("Panels","HANDS_3D")).get(null),"swingStyle"),"value",1);
            if(java.util.List.of("held","arms","glow","chunks","helper","thrown","aim","crowd","boxes").contains(scene)) {
                mc.player.setPos(327.5,120,300.5); mc.player.setXRot(8);
                command(mc,"tp @a 327.5 120 300.5 180 8","kill @e[type=villager]","item replace entity @a weapon.mainhand with "+(scene.equals("thrown") || scene.equals("aim")?"snowball":"diamond_sword"));
                if(scene.equals("crowd") || scene.equals("boxes")) for(int i=0;i<24;i++) command(mc,"summon villager "+(322+2*(i%6))+" 120 "+(294-2*(i/6))+" {NoAI:1b}");
            } else command(mc,"kill @e[type=villager]","item replace entity @a weapon.mainhand with air");
            // snow, storm, drizzle, autumn: Atmosphere alone, with everything already settled. "land..." is over a forest, "land" is the same view without it.
            try {
                var atmosphere=((java.lang.reflect.Field)field("Panels","ATMOSPHERE")).get(null); int kind=java.util.List.of("snow","storm","drizzle","autumn").indexOf(scene.replace("land","").replaceAll("[0-9]",""));
                Class<?> c=atmosphere.getClass(); while(true) try { var f=c.getDeclaredField("enabled"); f.setAccessible(true); f.set(atmosphere,kind>=0); break; } catch(NoSuchFieldException e) { c=c.getSuperclass(); }
                if(kind>=0) {
                    var f=atmosphere.getClass().getDeclaredField("mode"); f.setAccessible(true); var mode=f.get(atmosphere); f=mode.getClass().getDeclaredField("value"); f.setAccessible(true); f.setInt(mode,kind);
                    f=atmosphere.getClass().getDeclaredField("air"); f.setAccessible(true); var air=f.get(atmosphere);
                    var some=new java.util.HashMap<String,Double>(); some.put("shown",1.); if(kind<2) { some.put("snow",1.); some.put("leaves",1.); } if(kind==1) some.put("storm",1.); if(kind==2) { some.put("rain",1.); some.put("wet",1.); } if(kind==3) for(var n:new String[]{"leaf","trees","grass","litter"}) some.put(n,1.); some.put("season",9999.);
                    for(var n:new String[]{"shown","snow","leaves","wet","rain","storm","leaf","trees","grass","litter","season"}) { f=air.getClass().getDeclaredField(n); f.setAccessible(true); f.setDouble(air,some.getOrDefault(n,0.)); }
                    // Without a part of it: 1 no fog, 2 nothing falls, 3 nothing on the blocks.
                    member(member(atmosphere,"fog"),"value",scene.contains("1")?0:50); member(member(atmosphere,"density"),"value",scene.contains("2")?0:60);
                    if(scene.contains("3")) for(var n:new String[]{"lies","wet","autumn"}) java.util.Arrays.fill((boolean[])member(member(atmosphere,n),"on"),false);
                    else for(var n:new String[]{"lies","wet","autumn"}) java.util.Arrays.fill((boolean[])member(member(atmosphere,n),"on"),true);
                    if(scene.contains("3")) for(var n:new String[]{"snow","leaves","wet","trees","grass"}) member(air,n,0.);
                }
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no weather: "+old); }
            // The kill effect: "execidle" only waits, "execplay" stands at the shot, "execrest" is what lies there afterwards, all seen like "target".
            // "execclose" is the shot from the own eyes, "execlive" plays the scene again and again.
            try {
                var e=((java.lang.reflect.Field)field("Panels","EXECUTION")).get(null); boolean on=scene.startsWith("exec"); var shows=(java.util.List<?>)member(e,"shows");
                var off=ours("nova.visuals.Execution").getDeclaredMethod("closed"); off.setAccessible(true); off.invoke(e); member(e,"enabled",on);
                member(member(e,"view"),"value",scene.equals("execclose") || scene.equals("execlive")?1:2); member(member(e,"pose"),"value",0); member(member(e,"sound"),"value",0); member(member(e,"speed"),"value",scene.equals("execlive")?100:1);
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no kill effect: "+old); }
            // Two boss bars of a server: "bossnone" is the same place without them, "bossgame" as the game draws them, "bossglass" on glass, "bossown" on glass below the player of music and the watermark.
            command(mc,"bossbar remove nova:a","bossbar remove nova:b"); if(scene.startsWith("boss") && !scene.equals("bossnone")) command(mc,BOSSES);
            try { member(((java.lang.reflect.Field)field("Panels","BOSS_BARS")).get(null),"enabled",!scene.equals("bossgame")); } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no boss bars: "+old); }
            if(scene.equals("bossown")) put("WatermarkHud","enabled",true);
            // View Model with a sword in the hand: "vmoff" without it, "vmon" with another place, "vmchatoff" and "vmchat" the same with an open chat, the last one with the mouse over the sword.
            if(scene.startsWith("vm")) command(mc,"item replace entity @a weapon.mainhand with diamond_sword");
            try {
                var e=((java.lang.reflect.Field)field("Panels","VIEW_MODEL")).get(null); member(e,"enabled",scene.equals("vmon") || scene.equals("vmchat"));
                var place=(float[])member(((Object[])member(e,"common"))[0],"v"); place[0]=scene.startsWith("vm")?-20:0; place[4]=scene.startsWith("vm")?25:0;
                mc.gui.setScreen(scene.startsWith("vmchat")?new net.minecraft.client.gui.screens.ChatScreen("",false):null);
                if(scene.equals("vmchat")) { var w=mc.getWindow(); member(e,"wheelX",mc.mouseHandler.xpos()*w.getGuiScaledWidth()/w.getScreenWidth()); member(e,"wheelY",mc.mouseHandler.ypos()*w.getGuiScaledHeight()/w.getScreenHeight()); member(e,"wheel",0); }
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no view model: "+old); }
            // A totem in both hands and in the hotbar: "totemoff" is the one of the game, "totemon" the own one.
            if(scene.startsWith("totem")) { command(mc,"item replace entity @a weapon.mainhand with totem_of_undying","item replace entity @a weapon.offhand with totem_of_undying","item replace entity @a hotbar.7 with totem_of_undying"); put("Totems","enabled",scene.equals("totemon")); }
            // The Domain Expansion: "domoff" is the same place without it, "domidle" only waits, "domstorm" and "domfire" stand at the storm and in the fire.
            // "domback" is the fire from behind the player, "domlive" plays the scene again and again.
            try {
                var e=((java.lang.reflect.Field)field("Panels","SUKUNA")).get(null); var off=ours("nova.visuals.Sukuna").getDeclaredMethod("closed"); off.setAccessible(true); off.invoke(e);
                member(e,"enabled",scene.startsWith("dom") && !scene.equals("domoff")); member(member(e,"view"),"value",scene.equals("domback")?3:0); member(member(e,"sound"),"value",0);
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no domain: "+old); }
            // The Rasengan: "rasoff" is the same place without it, "rasidle" only waits, "rassmoke", "rasball", "rasdrill" and "rasblast" stand at that moment, "raslive" plays again and again.
            try {
                var e=((java.lang.reflect.Field)field("Panels","RASENGAN")).get(null); var off=ours("nova.visuals.Rasengan").getDeclaredMethod("closed"); off.setAccessible(true); off.invoke(e);
                member(e,"enabled",scene.startsWith("ras") && !scene.equals("rasoff")); member(member(e,"sound"),"value",0);
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no rasengan: "+old); }
            // The Chidori: "chioff", "chiidle", "chieye", "chirun", "chibody", "chiburst" and "chilive" in the same way.
            try {
                var e=((java.lang.reflect.Field)field("Panels","CHIDORI")).get(null); var off=ours("nova.visuals.Chidori").getDeclaredMethod("closed"); off.setAccessible(true); off.invoke(e);
                member(e,"enabled",scene.startsWith("chi") && !scene.equals("chioff")); member(member(e,"sound"),"value",0);
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no chidori: "+old); }
            // Hollow Purple: "holoff", "holidle", "holorbs", "holdrop", "holwait", "holfly", "holwound" and "hollive" in the same way.
            try {
                var e=((java.lang.reflect.Field)field("Panels","HOLLOW")).get(null); var off=ours("nova.visuals.Hollow").getDeclaredMethod("closed"); off.setAccessible(true); off.invoke(e);
                member(e,"enabled",scene.startsWith("hol") && !scene.equals("holoff")); member(member(e,"sound"),"value",0);
            } catch(ReflectiveOperationException old) { System.out.println("NOVA_SMOKE no hollow: "+old); }
            if(scene.startsWith("land")) { mc.player.setPos(400.5,88,300.5); mc.player.setYRot(215); mc.player.setXRot(20); command(mc,"tp @a 400.5 88 300.5 215 20"); }
        }
        // Share of render thread time spent under each method of the mod.
        private static volatile boolean sampling; private static volatile Thread renderer;
        /** -Profile with "mine": the methods of the game as well. */
        private static final boolean WHOLE=System.getProperty("nova.scenes").startsWith("mine");
        private static final java.util.HashMap<String,Integer> seen=new java.util.HashMap<>(); private static int samples,own;
        private static void sampler() {
            while(true) {
                try { Thread.sleep(1); } catch(InterruptedException e) { return; }
                if(!sampling) continue;
                var st=renderer.getStackTrace();
                synchronized(seen) {
                    samples++; var names=new java.util.LinkedHashSet<String>();
                    for(var f:st) if(WHOLE || f.getClassName().startsWith("nova.") || f.getMethodName().contains("novaVisuals$"))
                        names.add(f.getClassName().substring(f.getClassName().lastIndexOf('.')+1)+"."+f.getMethodName().replaceAll("^.*novaVisuals","mixin"));
                    if(WHOLE) { var at=tree; for(int i=st.length-1;i>=0;i--) { var c=st[i].getClassName(); var m=st[i].getMethodName(); if(c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("sun.") || c.startsWith("org.lwjgl") && !m.startsWith("gl") || m.contains("mixinextras$") || m.contains("wrapMethod$") || m.contains("wrapOperation$")) continue; at=at.next.computeIfAbsent(c.substring(c.lastIndexOf('.')+1)+"."+m,k->new Node()); at.count++; } }
                    if(WHOLE) { boolean ours=false; for(var f:st) ours|=f.getClassName().startsWith("nova.visuals.") && !f.getClassName().startsWith("nova.visuals.mixin"); if(ours) own++; } else if(!names.isEmpty()) own++;
                    for(var n:names) seen.merge(n,1,Integer::sum);
                }
            }
        }
        private static final class Node { int count; final java.util.LinkedHashMap<String,Node> next=new java.util.LinkedHashMap<>(); }
        private static final Node tree=new Node();
        private static void print(Node node,int depth,int all) { node.next.entrySet().stream().sorted((a,b)->b.getValue().count-a.getValue().count).forEach(e->{ if(e.getValue().count*100.<all*.7) return; int inside=0; for(var n:e.getValue().next.values()) inside+=n.count;
            System.out.printf(java.util.Locale.ROOT,"NOVA_TREE %s%.1f %s%s%n"," ".repeat(depth),e.getValue().count*100./all,e.getKey(),(e.getValue().count-inside)*100.>all*.7?String.format(java.util.Locale.ROOT," [self %.1f]",(e.getValue().count-inside)*100./all):""); print(e.getValue(),depth+1,all); }); }
        private static void report(String scene) {
            synchronized(seen) {
                if(samples==0) return;
                System.out.printf(java.util.Locale.ROOT,"NOVA_PROF %s mod %.1f%% of %d samples%n",scene,own*100./samples,samples);
                seen.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(WHOLE?130:32).forEach(e->System.out.printf(java.util.Locale.ROOT,"NOVA_PROF   %5.2f%% %s%n",e.getValue()*100./samples,e.getKey()));
                if(WHOLE) { print(tree,0,samples); tree.next.clear(); }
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
                mc.createWorldOpenFlows().openWorld(System.getProperty("nova.place"),()->{throw new AssertionError("load failed");});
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
                    configure(mc,scenes[scene]); modules(mc,scenes[scene]);
                    start=now; mid=false;
                    gpuTotal=0; gpuCount=0;
                }
                double t=(now-start)*1e-9;
                if(moving && t<Integer.getInteger("nova.seconds")-1.2) mc.player.setPos(327.5+6*Math.cos(t*1.1),110,291.5+6*Math.sin(t*1.1));
                String now0=scenes[scene];
                if(now0.startsWith("mine") && turns) mc.player.setYRot((float)(135+60*t));
                if(now0.startsWith("turn")) mc.player.setYRot((float)(180+90*t));
                if(now0.startsWith("enemy") && t>.5 && t-blow>.5) { blow=t; var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null); var m=ours("nova.visuals.EnemyTracker").getDeclaredMethod("practiceHit",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); if(dummy!=null) m.invoke(null,dummy); }
                if(now0.startsWith("exec") && !now0.equals("execidle") && t>.4) {
                    var e=((java.lang.reflect.Field)field("Panels","EXECUTION")).get(null); var shows=(java.util.List<?>)member(e,"shows"); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                    double at=shows.isEmpty()?-1:((Number)member(shows.getLast(),"t")).doubleValue();
                    if(dummy!=null && (at<0 || now0.equals("execlive") && at>4)) { var m=ours("nova.visuals.Execution").getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                        Object held; try { held=member(e,"watch"); } catch(ReflectiveOperationException old) { held=e; } var foe=((java.util.List<?>)member(held,"foes")).getLast(); m=ours("nova.visuals.Execution").getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); }
                    else if(at>=0 && !now0.equals("execlive") && member(shows.getLast(),"flight")!=null) member(shows.getLast(),"t",now0.equals("execrest")?6.:1.15);
                }
                if(now0.startsWith("dom") && !now0.equals("domoff") && !now0.equals("domidle") && t>.4) {
                    var e=((java.lang.reflect.Field)field("Panels","SUKUNA")).get(null); var show=member(e,"show"); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                    if(show==null) { if(dummy!=null) { var m=ours("nova.visuals.Sukuna").getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                        var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=ours("nova.visuals.Sukuna").getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); } }
                    else if(!now0.equals("domlive")) { var plan0=member(show,"scene"); double held=((Number)member(plan0,now0.equals("domstorm")?"lines":"fire")).doubleValue()+(now0.equals("domstorm")?-.2:1.0);
                        if(((Number)member(show,"t")).doubleValue()>.3) member(show,"t",held); }
                }
                if(now0.startsWith("ras") && !now0.equals("rasoff") && !now0.equals("rasidle") && t>.4) {
                    var e=((java.lang.reflect.Field)field("Panels","RASENGAN")).get(null); var show=member(e,"show"); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                    if(show==null) { if(dummy!=null) { var m=ours("nova.visuals.Rasengan").getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                        var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=ours("nova.visuals.Rasengan").getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); } }
                    else if(!now0.equals("raslive")) { var plan0=member(show,"scene"); double held=now0.equals("rassmoke")?.75:now0.equals("rasball")?((Number)member(plan0,"form")).doubleValue()+.3:((Number)member(plan0,"blast")).doubleValue()+(now0.equals("rasdrill")?-.3:.2);
                        if(((Number)member(show,"t")).doubleValue()>.3) member(show,"t",held); }
                }
                if(now0.startsWith("chi") && !now0.equals("chioff") && !now0.equals("chiidle") && t>.4) {
                    var e=((java.lang.reflect.Field)field("Panels","CHIDORI")).get(null); var show=member(e,"show"); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                    if(show==null) { if(dummy!=null) { var m=ours("nova.visuals.Chidori").getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                        var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=ours("nova.visuals.Chidori").getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); } }
                    else if(!now0.equals("chilive")) { var plan0=member(show,"scene"); double held=now0.equals("chieye")?.7:now0.equals("chirun")?((Number)member(plan0,"hit")).doubleValue()-.3:((Number)member(plan0,"burst")).doubleValue()+(now0.equals("chibody")?-.3:.2);
                        if(((Number)member(show,"t")).doubleValue()>.3) member(show,"t",held); }
                }
                if(now0.startsWith("hol") && !now0.equals("holoff") && !now0.equals("holidle") && t>.4) {
                    var e=((java.lang.reflect.Field)field("Panels","HOLLOW")).get(null); var show=member(e,"show"); var dummy=((java.lang.reflect.Field)field("FakePlayer","dummy")).get(null);
                    if(show==null) { if(dummy!=null) { var m=ours("nova.visuals.Hollow").getDeclaredMethod("struck",net.minecraft.world.entity.player.Player.class); m.setAccessible(true); m.invoke(e,dummy);
                        var foe=((java.util.List<?>)member(member(e,"watch"),"foes")).getLast(); m=ours("nova.visuals.Hollow").getDeclaredMethod("begin",foe.getClass()); m.setAccessible(true); m.invoke(e,foe); } }
                    else if(!now0.equals("hollive")) { if(dummy!=null) ((net.minecraft.world.entity.LivingEntity)dummy).deathTime=1; var plan0=member(show,"scene"); double shot0=((Number)member(plan0,"shot")).doubleValue(),blast0=((Number)member(plan0,"blast")).doubleValue();
                        double held=now0.equals("holorbs")?.8:now0.equals("holdrop")?3.3:now0.equals("holwait")?shot0-.5:now0.equals("holfly")?shot0+.45:blast0+1.6;
                        if(((Number)member(show,"t")).doubleValue()>.3) member(show,"t",held); }
                }
                if(now0.endsWith("hit") && t-blow>.6) { blow=t; var h=(java.lang.reflect.Field)field("TargetEsp","hit"); var m=h.getType().getDeclaredMethod("hit",boolean.class); m.setAccessible(true); m.invoke(h.get(null),true); }
                if(Boolean.getBoolean("nova.mid") && !mid && t>Integer.getInteger("nova.seconds")-1.) { mid=true; shot(mc,now0+"-mid"); }
                if(now0.equals("churn")) {
                    double end=Integer.getInteger("nova.seconds")-4;
                    boolean run=t<end;
                    mc.player.setPos(327.5+(run?90*Math.sin(t*2):0),110,291.5+(run?70*Math.sin(t*3.1):0));
                    var z=ours("nova.visuals.Minimap").getDeclaredMethod("zoom",int.class); z.setAccessible(true);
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
                // The old and the new way of drawing in frames next to each other: PAIRa is old, PAIRb and PAIRc are new.
                if(now0.contains("@pair") && pair<4) { int p=pair++; if(p>0) shot(mc,now0+"-PAIR"+"abc".charAt(p-1)); put("Lean","allowed",p>0); return; }
                pair=0;
                times.sort(Long::compare);
                System.out.printf(java.util.Locale.ROOT,"NOVA_SMOKE %-10s FPS %6.1f cpu50 %.3f cpu99 %.3f gpu %.3f ms%n",scenes[scene],frames/count,
                    times.get(times.size()/2)*1e-6,times.get(times.size()*99/100)*1e-6,gpuTotal*1e-6/Math.max(1,gpuCount));
                frames=0;count=0;times.clear();
                if(now0.equals("notch")) {
                    var width=ours("nova.visuals.MediaHud").getDeclaredMethod("panelWidth");
                    width.setAccessible(true);
                    var height=ours("nova.visuals.MediaHud").getDeclaredMethod("panelHeight");
                    height.setAccessible(true);
                    if((int)height.invoke(null)!=132 || (int)width.invoke(null)>500)
                        throw new AssertionError("The timed lyrics did not appear or overflowed");
                }
                try { var w=((java.lang.reflect.Field)field("Panels","ATMOSPHERE")).get(null); var b=new StringBuilder("NOVA_SMOKE weather"); for(var n:new String[]{"stage","ready","splits","covered","last"}) { var f=w.getClass().getDeclaredField(n); f.setAccessible(true); b.append(" "+n+" "+f.get(w)); } System.out.println(b); } catch(Exception old) { System.out.println("NOVA_SMOKE weather "+old); }
                report(scenes[scene]);
                shot(mc,scenes[scene]);
                start=0; blow=0; if(!scenes[scene].startsWith("mine")) mc.player.setPos(327.5,110,291.5); next=now+150_000_000L; return;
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
$arguments=@("-Dnova.place=$Place")+$arguments
if($Land){$arguments=@('-Dnova.land=true')+$arguments}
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
        if($Mine -or $View -gt 20) {
            # The user's own graphics settings, read-only.
            Get-Content -LiteralPath "$base\profiles\Nova Visuals\game\options.txt" | Where-Object {
                $_ -match '^(simulationDistance|entityDistanceScaling|biomeBlendRadius|mipmapLevels|ao|renderClouds|cloudRange|cutoutLeaves|improvedTransparency|maxAnisotropyBit|textureFiltering|weatherRadius|entityShadows|vignette|menuBackgroundBlurriness|prioritizeChunkUpdates|particles|fov|chunkSectionFadeInTime):' }
        } else { 'simulationDistance:5'; 'menuBackgroundBlurriness:0' }
        if($Vulkan) { 'preferredGraphicsBackend:"vulkan"' }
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



