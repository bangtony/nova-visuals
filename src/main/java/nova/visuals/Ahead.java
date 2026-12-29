package nova.visuals;

import com.mojang.serialization.Lifecycle;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.LoggingLevelLoadListener;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.PrimaryLevelData;

/**
 * A world that starts before the player asks for it. In the list of worlds it is the one under the mouse, or the last one played,
 * and in the menu of a new world the new one. Without a player a world of the game stands still, so nobody can tell that it was
 * there earlier. When the player wants another one, it goes away again and leaves nothing behind.
 */
final class Ahead {
    private static final VarHandle LIST,SUMMARY,HOVERED,SETTINGS,TEMPORARY,RECREATED,TRACKER;
    private static final MethodHandle LEVEL,COLLECT,WITH,FOLLOW;
    static {
        try {
            var lookup=MethodHandles.lookup();
            LIST=MethodHandles.privateLookupIn(SelectWorldScreen.class,lookup).findVarHandle(SelectWorldScreen.class,"list",WorldSelectionList.class);
            SUMMARY=MethodHandles.privateLookupIn(WorldSelectionList.WorldListEntry.class,lookup).findVarHandle(WorldSelectionList.WorldListEntry.class,"summary",LevelSummary.class);
            var any=MethodHandles.privateLookupIn(AbstractSelectionList.class,lookup);
            HOVERED=any.findVarHandle(AbstractSelectionList.class,"hovered",any.findClass("net.minecraft.client.gui.components.AbstractSelectionList$Entry"));
            SETTINGS=MethodHandles.privateLookupIn(PrimaryLevelData.class,lookup).findVarHandle(PrimaryLevelData.class,"settings",LevelSettings.class);
            var create=MethodHandles.privateLookupIn(CreateWorldScreen.class,lookup);
            TEMPORARY=create.findVarHandle(CreateWorldScreen.class,"tempDataPackDir",Path.class);
            RECREATED=create.findVarHandle(CreateWorldScreen.class,"recreated",boolean.class);
            LEVEL=create.findVirtual(CreateWorldScreen.class,"createLevelSettings",MethodType.methodType(LevelSettings.class,boolean.class));
            var configuration=MethodHandles.privateLookupIn(ClientConfigurationPacketListenerImpl.class,lookup);
            WITH=configuration.findVirtual(ClientConfigurationPacketListenerImpl.class,"runWithResources",MethodType.methodType(Object.class,Function.class));
            COLLECT=configuration.findVirtual(ClientConfigurationPacketListenerImpl.class,"lambda$handleConfigurationFinished$0",MethodType.methodType(RegistryAccess.Frozen.class,ResourceProvider.class));
            var follow=ClientConfigurationPacketListenerImpl.class.getDeclaredField("levelLoadTracker");
            follow.setAccessible(true);
            FOLLOW=lookup.unreflectSetter(follow);
            TRACKER=MethodHandles.privateLookupIn(ClientHandshakePacketListenerImpl.class,lookup).findVarHandle(ClientHandshakePacketListenerImpl.class,"levelLoadTracker",LevelLoadTracker.class);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot reach the worlds",e); }
    }
    private Ahead() {}

    /** What the ground of a new world depends on. Name, mode, difficulty and rules may still change without a new start. */
    private record Fresh(String folder,WorldCreationContext context) {
        boolean same(Fresh other) {
            return folder.equals(other.folder) && context.options()==other.context.options() && context.selectedDimensions()==other.context.selectedDimensions()
                    && context.dataConfiguration().equals(other.context.dataConfiguration()) && context.dataPackResources()==other.context.dataPackResources();
        }
    }
    private record World(LevelStorageSource.LevelStorageAccess access,PackRepository packs,WorldStem stem,IntegratedServer server) {}
    private static final class Plan {
        final String id;
        /** Null for a world that exists already. */
        final Fresh fresh;
        CompletableFuture<World> world;
        volatile boolean dropped;
        volatile IntegratedServer server;
        /** The way of the player to the server, up to the last step before the player is there. */
        CompletableFuture<Connection> link;
        volatile Last last;
        /** The server knows its player from the start. */
        final User user=Minecraft.getInstance().getUser();
        Plan(String id,Fresh fresh) {
            this.id=id;
            this.fresh=fresh;
        }
        boolean same(Plan other) { return other!=null && user==other.user && id.equals(other.id) && (fresh==null?other.fresh==null:other.fresh!=null && fresh.same(other.fresh)); }
    }
    /** What the server has said last: come in. The game answers when the player has pressed the button. */
    private record Last(ClientConfigurationPacketListenerImpl listener,ClientboundFinishConfigurationPacket packet,CompletableFuture<RegistryAccess.Frozen> registries) {}
    private static volatile Plan plan;
    /** Ends when the worlds before are gone. Two of them never have the same folder at the same time. */
    private static volatile CompletableFuture<Void> gone=CompletableFuture.completedFuture(null);
    private static final ThreadLocal<Boolean> opening=ThreadLocal.withInitial(()->false);
    /** So long the choice has to stay the same before the world follows, and so long a world waits in other menus. */
    private static final long LIST_SETTLES=150_000_000,NEW_SETTLES=400_000_000,STAYS=5_000_000_000L;
    private static Plan wish;
    private static long wished,left;
    private static boolean cleaned;

    static boolean busy() { return plan!=null; }
    /** True for a world that still has nobody who wants to see it. */
    static boolean waits(MinecraftServer server) {
        var now=plan;
        return now!=null && now.server==server && (now.link==null || now.last!=null);
    }

    /** The same when everything between it and its player is said. */
    static boolean linked(MinecraftServer server) {
        var now=plan;
        return now!=null && now.server==server && now.last!=null;
    }

    /** Main thread, 20 times a second. */
    static void tick(Minecraft game) {
        if (game.level!=null || game.getSingleplayerServer()!=null || game.gui.overlay()!=null) {
            wish=null;
            drop();
            return;
        }
        if (!cleaned) {
            cleaned=true;
            var worlds=game.getLevelSource().getBaseDir();
            gone=gone.thenRunAsync(()->clean(worlds),Workers.POOL);
        }
        if (plan!=null) link(game,plan);
        long now=System.nanoTime();
        var screen=game.gui.screen();
        Plan next;
        if (screen instanceof SelectWorldScreen list) next=chosen(list);
        else if (screen instanceof CreateWorldScreen create) next=fresh(create);
        else {
            wish=null;
            if (plan!=null && now-left>STAYS) drop();
            return;
        }
        left=now;
        if (next==null) return;
        if (next.same(plan)) {
            wish=null;
            return;
        }
        if (!next.same(wish)) {
            wish=next;
            wished=now;
        }
        if (plan!=null && now-wished<(next.fresh==null?LIST_SETTLES:NEW_SETTLES)) return;
        wish=null;
        drop();
        begin(game,next);
    }
    private static Plan chosen(SelectWorldScreen screen) {
        if (!(LIST.get(screen) instanceof WorldSelectionList list)) return null;
        Object entry=HOVERED.get(list);
        if (!(entry instanceof WorldSelectionList.WorldListEntry)) {
            entry=list.getSelectedOpt().orElse(null);
            // The mouse is on a button or on its way there.
            if (entry==null && plan!=null && plan.fresh==null) return plan;
        }
        if (entry==null) for (var one:list.children()) if (one instanceof WorldSelectionList.WorldListEntry) {
            entry=one;
            break;
        }
        if (entry==null || !(SUMMARY.get((WorldSelectionList.WorldListEntry)entry) instanceof LevelSummary summary) || !simple(summary)) return null;
        return new Plan(summary.getLevelId(),null);
    }
    /** Every world with a question before it goes the way of the game. */
    private static boolean simple(LevelSummary summary) {
        return !(summary instanceof LevelSummary.SymlinkLevelSummary) && summary.primaryActionActive() && summary.isCompatible() && !summary.shouldBackup()
                && !summary.requiresManualConversion() && !summary.requiresFileFixing() && !summary.isExperimental();
    }
    private static Plan fresh(CreateWorldScreen screen) {
        var state=screen.getUiState();
        if (state.isDebug() || TEMPORARY.get(screen)!=null || (boolean)RECREATED.get(screen)) return null;
        var context=state.getSettings();
        return FeatureFlags.isExperimental(context.dataConfiguration().enabledFeatures())?null:new Plan(state.getTargetFolder(),new Fresh(state.getTargetFolder(),context));
    }
    private static void begin(Minecraft game,Plan next) {
        LevelSettings settings=next.fresh==null?null:settings((CreateWorldScreen)game.gui.screen());
        plan=next;
        // The first picture of the world has our widgets as well.
        if (HudSettings.armor()) Workers.POOL.execute(ArmorHud::warmUp);
        next.world=gone.thenApplyAsync(v->{
            opening.set(true);
            try { return next.dropped?null:next.fresh==null?old(game,next):created(game,next,settings); }
            catch (Exception e) {
                System.err.println("[Nova Visuals] The world "+next.id+" starts later: "+e);
                return null;
            } finally { opening.set(false); }
        },Workers.POOL);
    }
    private static LevelSettings settings(CreateWorldScreen screen) {
        try { return (LevelSettings)LEVEL.invokeExact(screen,false); }
        catch (Throwable e) { throw new IllegalStateException(e); }
    }

    // ---- In the background ----
    /** The way of the game through WorldOpenFlows, without its screens. */
    private static World old(Minecraft game,Plan plan) throws Exception {
        var access=game.getLevelSource().validateAndCreateAccess(plan.id);
        WorldStem stem=null;
        try {
            var tag=access.getUnfixedDataTag(false);
            if (NbtUtils.getDataVersion(tag)!=SharedConstants.getCurrentVersion().dataVersion().version() || !simple(access.fixAndGetSummaryFromTag(tag))
                    || Files.exists(access.getLevelPath(LevelResource.MAP_RESOURCE_FILE)) || access.checkForLowDiskSpace()) return null;
            var packs=ServerPacksSource.createPackRepository(access);
            stem=game.createWorldOpenFlows().loadWorldStem(access,tag,false,packs);
            for (var one:stem.registries().compositeAccess().lookupOrThrow(Registries.LEVEL_STEM)) one.generator().validate();
            var data=stem.worldDataAndGenSettings();
            if (plan.dropped || data.genSettings().options().isOldCustomizedWorld() || data.data().worldGenSettingsLifecycle()!=Lifecycle.stable()) return null;
            var world=start(game,plan,access,packs,stem);
            access=null;
            return world;
        } finally {
            if (access!=null) close(access,stem);
        }
    }
    /** The way of the game through CreateWorldScreen. */
    private static World created(Minecraft game,Plan plan,LevelSettings settings) throws Exception {
        var context=plan.fresh.context;
        var complete=context.selectedDimensions().bake(context.datapackDimensions());
        var registries=context.worldgenRegistries().replaceFrom(RegistryLayer.DIMENSIONS,complete.dimensionsRegistryAccess());
        var lifecycle=Lifecycle.stable().add(registries.compositeAccess().allRegistriesLifecycle());
        if (lifecycle!=Lifecycle.stable() || Files.exists(game.getLevelSource().getLevelPath(plan.id))) return null;
        var access=game.getLevelSource().createAccess(plan.id);
        WorldStem stem=null;
        try {
            Files.writeString(access.getLevelPath(LevelResource.ROOT).resolve(MARK),"This world is not in use yet.");
            Files.createDirectories(access.getLevelPath(LevelResource.DATAPACK_DIR));
            var data=new LevelDataAndDimensions.WorldDataAndGenSettings(new PrimaryLevelData(settings,complete.specialWorldProperty(),lifecycle),new WorldGenSettings(context.options(),context.selectedDimensions()));
            var packs=ServerPacksSource.createPackRepository(access);
            var resources=new WorldLoader.PackConfig(packs,data.data().getDataConfiguration(),false,false).createResourceManager().getSecond();
            stem=new WorldStem(resources,context.dataPackResources(),registries,data);
            if (plan.dropped) return null;
            var world=start(game,plan,access,packs,stem);
            access=null;
            return world;
        } finally {
            if (access!=null) {
                close(access,stem);
                remove(game.getLevelSource().getLevelPath(plan.id));
            }
        }
    }
    /** Main thread. Greets the server as soon as it is there. */
    private static void link(Minecraft game,Plan now) {
        if (now.link==null) {
            var world=now.world.isDone()?now.world.getNow(null):null;
            if (world==null || !world.server.isReady() || !world.server.isRunning()) return;
            now.link=CompletableFuture.supplyAsync(()->{
                var address=world.server.getConnection().startMemoryChannel();
                var link=Connection.connectToLocalServer(address);
                link.initiateServerboundPlayConnection(address.toString(),0,new ClientHandshakePacketListenerImpl(link,game,null,null,now.fresh!=null,Duration.ZERO,text->{},new LevelLoadTracker(),null));
                link.send(new ServerboundHelloPacket(game.getUser().getName(),game.getUser().getProfileId()));
                return link;
            },Workers.POOL);
        } else if (now.link.isDone() && !now.link.isCompletedExceptionally()) {
            var link=now.link.join();
            // Without a server it would tell the game that the player has lost the world.
            if (link.isConnected()) link.tick();
        }
    }
    /** Main thread, the last word of a server. True when the answer has to wait. */
    static boolean holds(ClientConfigurationPacketListenerImpl listener,ClientboundFinishConfigurationPacket packet) {
        var now=plan;
        if (now==null || now.last!=null || !Minecraft.getInstance().isSameThread() || now.link==null || !now.link.isDone() || now.link.isCompletedExceptionally()
                || now.link.join().getPacketListener()!=listener) return false;
        now.last=new Last(listener,packet,CompletableFuture.supplyAsync(()->collect(listener),Workers.POOL));
        return true;
    }
    /** All that the game has to know about the things of a world. Any thread. */
    private static RegistryAccess.Frozen collect(ClientConfigurationPacketListenerImpl listener) {
        return with(listener,resources->{
            try { return (RegistryAccess.Frozen)COLLECT.invokeExact(listener,resources); }
            catch (RuntimeException | Error e) { throw e; }
            catch (Throwable e) { throw new IllegalStateException(e); }
        });
    }
    @SuppressWarnings("unchecked")
    private static <T> T with(ClientConfigurationPacketListenerImpl listener,Function<ResourceProvider,T> work) {
        try { return (T)(Object)WITH.invokeExact(listener,(Function<?,?>)work); }
        catch (RuntimeException | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException(e); }
    }
    /** Main thread, where the game would collect them. */
    static Object registries(ClientConfigurationPacketListenerImpl listener,Function<ResourceProvider,?> work) {
        var last=entered;
        if (last==null || last.listener!=listener) return with(listener,work);
        entered=null;
        return last.registries.getNow(null);
    }
    private static World start(Minecraft game,Plan plan,LevelStorageSource.LevelStorageAccess access,PackRepository packs,WorldStem stem) {
        var server=MinecraftServer.spin(thread->{
            var made=new IntegratedServer(thread,game,access,packs,stem,Optional.empty(),game.services(),LoggingLevelLoadListener.forSingleplayer());
            plan.server=made;
            nobodys.add(made);
            return made;
        });
        return new World(access,packs,stem,server);
    }
    private static void close(LevelStorageSource.LevelStorageAccess access,WorldStem stem) {
        if (stem!=null) stem.close();
        access.safeClose();
    }

    // ---- The player wants it ----
    private static IntegratedServer given;
    private static Connection linked;
    private static Last entered;
    /** So long the last step may take. */
    private static final long PATIENCE=5_000_000_000L;
    /** Main thread, the button of a world. True when the world was ready or on its way. */
    static boolean opens(Minecraft game,String id) {
        var now=plan;
        return now!=null && now.fresh==null && now.id.equals(id) && now.user==game.getUser() && enter(game,now,null,null);
    }
    /** Main thread, the button that creates a world. */
    static boolean creates(CreateWorldScreen screen,LevelDataAndDimensions.WorldDataAndGenSettings data,Optional<GameRules> rules) {
        var now=plan;
        return now!=null && now.fresh!=null && now.same(fresh(screen)) && data.data() instanceof PrimaryLevelData level && enter(Minecraft.getInstance(),now,level,rules.orElse(null));
    }
    private static boolean enter(Minecraft game,Plan now,PrimaryLevelData level,GameRules rules) {
        Joining.waits(game,now.world::isDone);
        var world=now.world.getNow(null);
        long since=System.nanoTime();
        if (world!=null) Joining.waits(game,()->{
            if (!world.server.isRunning() || System.nanoTime()-since>PATIENCE) return true;
            link(game,now);
            game.packetProcessor().processQueuedPackets();
            return now.last!=null && now.last.registries.isDone();
        });
        if (world==null || !world.server.isRunning() || now.last==null || !now.last.registries.isDone() || now.last.registries.isCompletedExceptionally()) {
            release(now);
            return false;
        }
        plan=null;
        wish=null;
        nobodys.remove(world.server);
        if (level!=null) {
            // What the player has changed since then. The ground does not depend on it.
            SETTINGS.set((PrimaryLevelData)world.stem.worldDataAndGenSettings().data(),level.getLevelSettings());
            try { Files.deleteIfExists(world.access.getLevelPath(LevelResource.ROOT).resolve(MARK)); }
            catch (IOException e) { System.err.println("[Nova Visuals] A mark stays in the new world: "+e); }
        }
        // It also wakes the server.
        world.server.execute(()->{ if (rules!=null) world.server.getGameRules().setAll(rules,null); });
        given=world.server;
        linked=now.link.join();
        entered=now.last;
        // The settings may be others by now.
        linked.send(new ServerboundClientInformationPacket(game.options.buildPlayerInformation()));
        try { game.doWorldLoad(world.access,world.packs,world.stem,Optional.empty(),level!=null); }
        finally {
            given=null;
            linked=null;
            entered=null;
        }
        return true;
    }
    /** Main thread, where the game would greet the server. All of that has been said already. Null for another world. */
    static Connection linked() { return linked; }
    static void follow(ClientHandshakePacketListenerImpl other) {
        try { FOLLOW.invokeExact(entered.listener,(LevelLoadTracker)TRACKER.get(other)); }
        catch (Throwable e) { throw new IllegalStateException("The loading screen cannot follow the world",e); }
    }
    /** The answer to the last word of the server. After that the world comes. */
    static void enters() { entered.listener.handleConfigurationFinished(entered.packet); }
    /** Main thread, where the game would start a server. */
    static IntegratedServer server() {
        var now=given;
        given=null;
        return now;
    }

    // ---- Nobody wants it ----
    private static void drop() {
        var now=plan;
        if (now==null) return;
        plan=null;
        now.dropped=true;
        var worlds=Minecraft.getInstance().getLevelSource();
        gone=now.world.handleAsync((world,e)->{
            if (world!=null) {
                world.server.halt(true);
                nobodys.remove(world.server);
            }
            if (now.fresh!=null) remove(worlds.getLevelPath(now.id));
            return null;
        },Workers.POOL);
    }
    /** The game wants the files of a world, to delete, change or copy it. Then nobody else may have them. */
    static void wants(String id) {
        var now=plan;
        if (now!=null && now.id.equals(id) && !opening.get()) release(now);
        else if (!opening.get() && !gone.isDone()) await();
    }
    private static void release(Plan now) {
        if (plan==now) drop();
        await();
    }
    private static void await() {
        var game=Minecraft.getInstance();
        var end=gone;
        // The world may still need the main thread to start and to end.
        if (game.isSameThread()) game.managedBlock(end::isDone); else end.join();
    }
    /** The list of worlds shows a world of another game as locked. This one is ours. */
    static boolean ours(Path folder) {
        var now=plan;
        return now!=null && folder.getFileName()!=null && folder.getFileName().toString().equals(now.id);
    }
    private static final Set<MinecraftServer> nobodys=ConcurrentHashMap.newKeySet();
    /** Any thread. A world that nobody plays has no need to be written. */
    static boolean unwanted(MinecraftServer server) { return nobodys.contains(server); }
    /** The same for what runs right now. A server writes only from its own thread. */
    static boolean unwanted() {
        if (nobodys.isEmpty()) return false;
        var now=Thread.currentThread();
        for (var one:nobodys) if (one.getRunningThread()==now) return true;
        return false;
    }
    /** The end of the game or of this version of the mod. */
    static void close() {
        wish=null;
        if (plan!=null) release(plan);
        else if (!gone.isDone()) await();
    }

    // ---- The folders of new worlds ----
    private static final String MARK="nova-ahead.txt";
    /** Only a folder that has our mark and that the game does not know as a world. */
    private static void remove(Path folder) {
        if (!Files.isRegularFile(folder.resolve(MARK)) || Files.exists(folder.resolve("level.dat"))) return;
        try {
            Files.walkFileTree(folder,new SimpleFileVisitor<>() {
                @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attributes) throws IOException {
                    // The mark goes last. Without it nobody would look for the rest.
                    if (!file.equals(folder.resolve(MARK))) Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path one,IOException e) throws IOException {
                    if (e!=null) throw e;
                    if (one.equals(folder)) Files.delete(folder.resolve(MARK));
                    Files.delete(one);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) { System.err.println("[Nova Visuals] A world that nobody wanted goes later: "+e); }
    }
    /** After a game that ended too fast. */
    private static void clean(Path worlds) {
        if (!Files.isDirectory(worlds)) return;
        try (var all=Files.newDirectoryStream(worlds,Files::isDirectory)) { for (var one:all) remove(one); }
        catch (IOException e) { System.err.println("[Nova Visuals] Cannot look through the worlds: "+e); }
    }
}
