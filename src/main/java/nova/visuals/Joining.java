package nova.visuals;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import nova.visuals.mixin.RenderSystemAccessor;
import nova.visuals.mixin.PipelineCacheAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThrottlingChunkTaskDispatcher;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.server.network.config.PrepareSpawnTask;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Crypt;
import net.minecraft.util.CryptException;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * The way into a world without waiting. In the menu it reads in the background what the game needs for the first world,
 * on the way the server answers at once and not only with its next tick, and the loading screen goes with the first
 * frame that has the world. What a world contains and how fast its time runs stays the same.
 */
final class Joining {
    private static final VarHandle TRACKER,STATE,PAUSING,STARTED,MANAGER,DISPATCHER;
    private static final Class<?> READY;
    private static final MethodHandle LIMIT;
    static {
        try {
            TRACKER=MethodHandles.privateLookupIn(ClientPacketListener.class,MethodHandles.lookup()).findVarHandle(ClientPacketListener.class,"levelLoadTracker",LevelLoadTracker.class);
            var tracker=MethodHandles.privateLookupIn(LevelLoadTracker.class,MethodHandles.lookup());
            STATE=tracker.findVarHandle(LevelLoadTracker.class,"clientState",tracker.findClass("net.minecraft.client.multiplayer.LevelLoadTracker$ClientState"));
            READY=tracker.findClass("net.minecraft.client.multiplayer.LevelLoadTracker$ClientLevelReady");
            var server=MethodHandles.privateLookupIn(MinecraftServer.class,MethodHandles.lookup());
            PAUSING=server.findVarHandle(MinecraftServer.class,"waitingForNextTick",boolean.class);
            MANAGER=MethodHandles.privateLookupIn(ServerChunkCache.class,MethodHandles.lookup()).findVarHandle(ServerChunkCache.class,"distanceManager",DistanceManager.class);
            DISPATCHER=MethodHandles.privateLookupIn(DistanceManager.class,MethodHandles.lookup()).findVarHandle(DistanceManager.class,"ticketDispatcher",ThrottlingChunkTaskDispatcher.class);
            var limit=ThrottlingChunkTaskDispatcher.class.getDeclaredField("maxChunksInExecution");
            limit.setAccessible(true);
            LIMIT=MethodHandles.lookup().unreflectSetter(limit);
            STARTED=server.findVarHandle(MinecraftServer.class,"isReady",boolean.class);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot reach the way into a world",e); }
    }
    private Joining() {}

    // ---- In the menu ----
    private static final int BATCH=48;
    private static boolean prepared;
    private static final AtomicReference<CompletableFuture<KeyPair>> keys=new AtomicReference<>();

    /** Main thread, once the menu is there. */
    static void tick(Minecraft game) {
        Ahead.tick(game);
        if (prepared || game.level!=null || game.gui.overlay()!=null || game.gui.screen()==null) return;
        prepared=true;
        nextKeys();
        Workers.POOL.execute(()->{
            read(names(),0);
            rehearse();
        });
    }
    /** join.txt has all classes that the game loads on the way into its first world, in their order. Run-NovaStart.ps1 -World -Measure lists them. */
    private static List<String> names() {
        try (var in=new BufferedReader(new InputStreamReader(Joining.class.getResourceAsStream("/assets/nova_visuals/join.txt"),StandardCharsets.UTF_8))) {
            return in.lines().toList();
        } catch (IOException | NullPointerException e) {
            System.err.println("[Nova Visuals] Cannot read the classes of a world: "+e);
            return List.of();
        }
    }
    /** A part at a time, so that others get their turn between. */
    private static void read(List<String> names,int from) {
        var loader=nova.boot.Boot.class.getClassLoader();
        int end=Math.min(names.size(),from+BATCH);
        for (int i=from;i<end;i++) {
            // The question about its methods makes Java read and check the class, but nothing of it runs yet.
            try { Class.forName(names.get(i),false,loader).getDeclaredMethods(); }
            catch (ClassNotFoundException | LinkageError e) { /* Another version of a mod. The game knows what it needs. */ }
        }
        if (end<names.size()) Workers.POOL.execute(()->read(names,end));
        else {
            try {
                for (var name:new String[]{"net.minecraft.network.protocol.configuration.ConfigurationProtocols","net.minecraft.network.protocol.game.GameProtocols"})
                    Class.forName(name,true,loader);
                EventLoopGroupHolder.local().eventLoopGroup();
            } catch (ClassNotFoundException | LinkageError e) { System.err.println("[Nova Visuals] Cannot prepare the network of a world: "+e); }
        }
    }
    private static final class Enough extends CancellationException {}
    /** Goes the way of a world once with the files of the game and drops everything. After that Java has translated the slow code, and the first world gets it fast. */
    private static void rehearse() {
        var packs=new WorldLoader.PackConfig(ServerPacksSource.createVanillaTrustedRepository(),WorldDataConfiguration.DEFAULT,false,false);
        WorldLoader.load(new WorldLoader.InitConfig(packs,Commands.CommandSelection.INTEGRATED,PermissionSet.NO_PERMISSIONS),context->{
            // The game would go on and show the whole game what it has read. This only reads.
            try {
                recipes(context);
                terrain(context.datapackWorldRegistries());
            } finally {
                if (context.resources() instanceof AutoCloseable open) try { open.close(); } catch (Exception e) { /* It was only read. */ }
            }
            throw new Enough();
        },(resources,managers,registries,data)->null,Workers.POOL,Runnable::run).exceptionally(e->{
            var cause=e;
            while (cause.getCause()!=null) cause=cause.getCause();
            if (!(cause instanceof Enough)) System.err.println("[Nova Visuals] Cannot read the registries ahead: "+cause);
            return null;
        });
    }
    /** The player wants a world now and needs the processor for that. */
    private static boolean late() { return Ahead.busy() || Minecraft.getInstance().getSingleplayerServer()!=null; }
    private static void recipes(WorldLoader.DataLoadContext context) {
        if (late()) return;
        var registries=RegistryLayer.createRegistryAccess();
        var tags=TagLoader.loadTagsForExistingRegistries(context.resources(),registries.getLayer(RegistryLayer.STATIC));
        ReloadableServerResources.loadResources(context.resources(),registries.replaceFrom(RegistryLayer.WORLD,access(context.datapackWorldRegistries()),context.datapackDimensions()),tags,
                context.dataConfiguration().enabledFeatures(),Commands.CommandSelection.INTEGRATED,PermissionSet.NO_PERMISSIONS,Runnable::run,Runnable::run).join();
    }
    private static RegistryAccess.Frozen access(HolderLookup.Provider from) {
        var all=new ArrayList<Registry<?>>();
        // The rest of them are tags for what the game already has.
        from.listRegistries().forEach(one->{ if (one instanceof Registry<?> own && BuiltInRegistries.REGISTRY.getValue(own.key().identifier())==null) all.add(own); });
        return new RegistryAccess.ImmutableRegistryAccess(all).freeze();
    }
    private static final int CHUNKS=80,ROWS=2;
    /** The ground of a world that nobody sees: the biomes, the noise and the surface, a few chunks at some distance from each other. */
    private static void terrain(HolderLookup.Provider registries) {
        if (!(WorldPresets.getNormalOverworld(registries).generator() instanceof NoiseBasedChunkGenerator generator)) return;
        long seed=System.nanoTime();
        var random=RandomState.create(registries.lookupOrThrow(Registries.NOISE),seed,generator.generatorSettings().value());
        var sections=PalettedContainerFactory.create(access(registries));
        var height=LevelHeightAccessor.create(generator.getMinY(),generator.getGenDepth());
        var nothing=new StructureManager(null,null,null) {
            @Override public List<StructureStart> startsForStructure(int x,int z,Predicate<Structure> wanted) { return List.of(); }
        };
        // Where the strongholds are. Every new world waits for that.
        generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET),random,seed).ensureStructuresGenerated();
        var rows=new CompletableFuture<?>[ROWS];
        for (int row=0;row<ROWS;row++) {
            int from=row;
            rows[row]=CompletableFuture.runAsync(()->{
                for (int i=from;i<CHUNKS && !late();i+=ROWS) ground(generator,random,sections,height,nothing,seed,new ChunkPos(i%8*24,i/8*24));
            },Workers.POOL);
        }
        CompletableFuture.allOf(rows).join();
    }
    private static void ground(NoiseBasedChunkGenerator generator,RandomState random,PalettedContainerFactory sections,LevelHeightAccessor height,StructureManager nothing,long seed,ChunkPos at) {
        var chunk=new ProtoChunk(at,UpgradeData.EMPTY,height,sections,null);
        generator.createBiomes(random,Blender.empty(),nothing,chunk).join();
        chunk.setPersistedStatus(ChunkStatus.BIOMES);
        // The caves need the chunks around, and there are none. That is the last step, so everything before it is done.
        try { generator.buildTerrain(chunk,Blender.empty(),random,nothing,new BiomeManager(chunk::getNoiseBiome,seed),null,generator.getBiomeSource().possibleBiomes()).join(); }
        catch (CompletionException e) { if (!(e.getCause() instanceof NullPointerException)) throw e; }
    }
    private static void nextKeys() {
        keys.set(CompletableFuture.supplyAsync(()->{
            try { return Crypt.generateKeyPair(); }
            catch (CryptException e) { throw new IllegalStateException(e); }
        },Workers.POOL));
    }
    /** Server thread. Every server gets keys of its own, made by the game, only earlier. */
    static KeyPair keys() throws CryptException {
        var made=keys.getAndSet(null);
        nextKeys();
        return made!=null && made.isDone() && !made.isCompletedExceptionally()?made.join():Crypt.generateKeyPair();
    }

    // ---- The server ----
    private static final long STEP=2_000_000;
    /** The game drops a login after 600 looks at it. */
    private static final int LOOKS=200;
    private static MinecraftServer greeting;
    private static boolean busy;
    private static int looks;
    private static long looked;
    /**
     * Server thread, between two ticks. Until its player is there, the server looks after the new connection all the time, and
     * each question and answer takes a moment in place of a tick. True when it has waited here. The world does not tick for that.
     */
    static boolean greets(MinecraftServer server) {
        if (unsaved==server && !server.getPlayerList().getPlayers().isEmpty()) save(server);
        if (!(server instanceof IntegratedServer) || !server.isRunning() || !server.getPlayerList().getPlayers().isEmpty()
                || busy || !(boolean)PAUSING.get(server)) return false;
        if (greeting!=server) {
            greeting=server;
            looks=0;
            // The first tick is over, and the game would only wait for the second one before it says so.
            STARTED.setVolatile(server,true);
        }
        var connection=server.getConnection();
        // Nobody comes yet, so it sleeps as always.
        if (connection==null) return false;
        if (Ahead.waits(server)) {
            // First the place of the player. Everything else would only be in its way.
            if (Ahead.linked(server)) grow(server);
            return false;
        }
        long now=System.nanoTime();
        if (now-looked>=STEP) {
            looked=now;
            busy=true;
            try {
                server.packetProcessor().processQueuedPackets();
                boolean login=false;
                for (var one:connection.getConnections()) if (one.getPacketListener() instanceof ServerLoginPacketListenerImpl) login=true;
                if (!login || ++looks<LOOKS) connection.tick();
            } finally { busy=false; }
        } else LockSupport.parkNanos("waiting for the player",200_000);
        return true;
    }

    /** Server thread, right before the first tick: the land around the player comes while the player still connects. */
    static void ahead(IntegratedServer server) {
        var profile=server.getSingleplayerProfile();
        if (profile==null) return;
        try {
            var saved=server.getPlayerList().loadPlayerData(new NameAndId(profile)).flatMap(tag->
                    ServerPlayer.SavedPosition.MAP_CODEC.codec().parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE),tag).result()).orElse(ServerPlayer.SavedPosition.EMPTY);
            var spawn=server.getWorldData().overworldData().getRespawnData();
            var level=server.getLevel(saved.dimension().orElse(spawn.dimension()));
            if (level==null) level=server.overworld();
            var block=saved.position().map(BlockPos::containing).orElse(spawn.pos());
            around=level.getChunkSource();
            middle=ChunkPos.containing(block);
            grown=false;
            around.addTicketWithRadius(TicketType.PLAYER_SPAWN,middle,PrepareSpawnTask.PREPARE_CHUNK_RADIUS);
            for (var one:server.getAllLevels()) together(one);
        } catch (RuntimeException e) { System.err.println("[Nova Visuals] The land comes with the player: "+e); }
    }

    /** The game asks for the chunks around a player four at a time and waits for each of them. The threads that make them have room for more. */
    private static final int TOGETHER=256;
    private static void together(ServerLevel level) {
        try { LIMIT.invokeExact((ThrottlingChunkTaskDispatcher)DISPATCHER.get((DistanceManager)MANAGER.get(level.getChunkSource())),TOGETHER); }
        catch (Throwable e) { throw new IllegalStateException(e); }
    }
    /** With a longer view the last chunks come only when the player is there. Most of the worlds in the list nobody opens. */
    private static final int FAR=16;
    private static ServerChunkCache around;
    private static ChunkPos middle;
    private static boolean grown;
    /** Server thread, while nobody is there yet. As soon as the player could stand, the rest of what they can see from there follows, the nearest first. */
    private static void grow(MinecraftServer server) {
        if (grown || around==null || !(around.getLevel() instanceof ServerLevel level) || level.getServer()!=server || !server.isReady()) return;
        for (int x=-NEAR;x<=NEAR;x++) for (int z=-NEAR;z<=NEAR;z++) if (around.getChunkNow(middle.x()+x,middle.z()+z)==null) return;
        // The game waits for the animals there when the player comes. Behind the whole land they would come last.
        busy=true;
        try { level.waitForEntities(middle,PrepareSpawnTask.PREPARE_CHUNK_RADIUS); }
        finally { busy=false; }
        grown=true;
        around.addTicketWithRadius(TicketType.PLAYER_SPAWN,middle,Math.min(FAR,Minecraft.getInstance().options.renderDistance().get())+2);
    }

    /** Server thread, before the game looks for the place where a new world begins. It asks for one chunk after the other, and the player needs them all. */
    static void spawn(ServerLevel level) {
        if (!(level.getServer() instanceof IntegratedServer)) return;
        var chunks=level.getChunkSource();
        chunks.addTicketWithRadius(TicketType.PLAYER_SPAWN,chunks.getGenerator().getOrigin(chunks.randomState()),NEAR);
    }
    private static MinecraftServer unsaved;
    private static int saving;
    /**
     * Server thread. The game writes the whole world before the player may come. That is as good a few seconds later, in the way
     * of its autosave. The game has written level.dat already, and a server that stops earlier writes everything anyway.
     */
    static boolean saves(IntegratedServer server) {
        unsaved=server;
        saving=0;
        return true;
    }
    private static void save(MinecraftServer server) {
        int now=server.getTickCount();
        if (saving==0) saving=now+60;
        if (now<saving) return;
        unsaved=null;
        server.saveEverything(true,false,false);
    }
    /** Chunks around the player that have to be there before the player is. With them everything there moves. */
    private static final int NEAR=2;
    /** Server thread. The game waits for more of them. They come as well, but nobody waits. */
    static CompletableFuture<?> near(ServerChunkCache chunks,TicketType type,ChunkPos middle,int radius) {
        if (!(chunks.getLevel() instanceof ServerLevel level) || !(level.getServer() instanceof IntegratedServer)) return chunks.addTicketAndLoadWithRadius(type,middle,radius);
        chunks.addTicketWithRadius(type,middle,radius);
        // Only here the game says where in a new world the player stands. That can be one chunk further.
        if (chunks!=around || !middle.equals(Joining.middle)) {
            around=chunks;
            Joining.middle=middle;
            grown=false;
        }
        return chunks.addTicketAndLoadWithRadius(type,middle,Math.min(NEAR,radius));
    }

    // ---- The screen ----
    /** Seconds before it says something. */
    private static final double QUIET=1.2,COME=.5;
    private static LevelLoadingScreen screen;
    private static long since;

    /** The menus of the game run with 60 frames. On the way it answers as often as it can between them. */
    private static final long FRAME=16_000_000;
    private static final long ASKS=6_000_000;
    private static long drawn;
    /** So long the last picture of the menu stays. Most worlds are there earlier, and then no other screen comes between. */
    private static final long HOLD=500_000_000;
    private static long clicked;
    private static boolean leads(Screen screen) { return screen instanceof LevelLoadingScreen || screen instanceof GenericMessageScreen || screen instanceof ProgressScreen; }
    /** Main thread, before every frame. True when it is too early for the next one. */
    static boolean frame(Minecraft game) {
        watch(game);
        var screen=game.gui.screen();
        boolean leads=leads(screen);
        if (game.level!=null || game.gui.overlay()!=null || !leads && !(screen instanceof ConnectScreen)) {
            clicked=0;
            return false;
        }
        long now=System.nanoTime();
        if (clicked==0) clicked=now;
        if (now-drawn>=FRAME && (!leads || now-clicked>=HOLD)) {
            paint();
            drawn=System.nanoTime();
            return false;
        }
        // Windows takes a while to say that nothing has happened, so the game asks it less often than the server.
        long until=now+ASKS;
        do {
            game.packetProcessor().processQueuedPackets();
            if (game.level!=null || game.gui.screen()!=screen) break;
            LockSupport.parkNanos("waiting for the world",100_000);
        } while (System.nanoTime()<until);
        return true;
    }
    /** Main thread, in place of the game when it waits for the files of a world. It has nothing else to do, so it gets ready for the first picture of the world. */
    static void waits(Minecraft game,BooleanSupplier done) {
        if (!game.isSameThread()) {
            while (!done.getAsBoolean()) LockSupport.parkNanos("waiting for the files of a world",500_000);
            return;
        }
        game.managedBlock(()->{
            if (done.getAsBoolean()) return true;
            paint();
            // Something big. Then the game says what it does, as always.
            if (clicked!=0 && System.nanoTime()-clicked>HOLD && System.nanoTime()-drawn>FRAME) game.renderFrame(false);
            return done.getAsBoolean();
        });
    }
    private static List<RenderPipeline> programs;
    /** The programs that draw the ground, one for a frame, while the game only waits for the server. */
    static void paint() {
        if (programs==null) {
            programs=List.of();
            if (Guests.sodium()) try {
                programs=new ArrayList<>(SodiumPatches.ahead());
                // What the hand holds.
                programs.add(RenderPipelines.ITEM_CUTOUT);
            }
            catch (RuntimeException | LinkageError e) { System.err.println("[Nova Visuals] The ground gets its programs later: "+e); }
        }
        var cache=RenderSystemAccessor.novaVisuals$cache();
        if (cache==null) return;
        var ready=((PipelineCacheAccessor)cache).novaVisuals$compiled();
        for (var one:programs) if (!ready.containsKey(one)) {
            if (RenderSystem.getCompiledPipelineNullable(one) instanceof CompiledRenderPipeline made) FirstPicture.show(made); else programs=List.of();
            return;
        }
    }
    /** The game looks only 20 times a second whether the world is there. */
    private static void watch(Minecraft game) {
        if (!(game.gui.screen() instanceof LevelLoadingScreen now)) {
            screen=null;
            if (game.level!=null) programs=null;
            return;
        }
        if (screen!=now) {
            screen=now;
            since=System.nanoTime();
        }
        var connection=game.getConnection();
        if (connection==null || game.level==null || !(TRACKER.get(connection) instanceof LevelLoadTracker tracker)) return;
        tracker.tickClientLoad();
        if (tracker.isLevelReady()) now.tick();
    }
    /** The game keeps the screen in front of a new world for half a second more, also when everything is there. */
    static Object ready(LevelLoadTracker tracker) { return READY.isInstance(STATE.get(tracker))?Boolean.TRUE:null; }
    private static int alpha() {
        return (int)(255*Math.clamp(((System.nanoTime()-since)*1e-9-QUIET)/COME,0,1));
    }
    /** Only a world that takes longer gets words. */
    static void words(GuiGraphicsExtractor g,Font font,Component text) {
        int alpha=alpha();
        if (alpha>8) g.centeredText(font,text,g.guiWidth()/2,g.guiHeight()/2-font.lineHeight-2,alpha<<24|0xffffff);
    }
    static void bar(GuiGraphicsExtractor g,float progress) {
        int alpha=alpha(),w=160,h=2,x=(g.guiWidth()-w)/2,y=g.guiHeight()/2+5;
        if (alpha<=8) return;
        g.fill(x,y,x+w,y+h,alpha/7<<24|0xffffff);
        g.fill(x,y,x+Math.round(w*Math.clamp(progress,0f,1f)),y+h,alpha<<24|HudSettings.style().visibleAccent()&0xffffff);
    }
}
