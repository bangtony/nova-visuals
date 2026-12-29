package nova.visuals;

import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerConnectionListener;
import java.net.SocketAddress;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.util.DirectoryLock;
import net.minecraft.CrashReport;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.Optional;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.server.level.ServerLevel;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.util.CryptException;
import java.security.KeyPair;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import org.joml.Matrix4f;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.util.FormattedCharSequence;
import java.util.List;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.progress.ChunkLoadStatusView;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.world.entity.Display;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/**
 * New places where the mod connects to the game. The mixins stay in the game until it closes, and a change to them needs
 * a restart. These methods come and go with an update of the running game, so everything new belongs here.
 * The places and the arguments are described in Patch, and sound() is a short example.
 */
final class Patches {
    private static final MethodHandle SET_ROTATION,SET_POSITION;
    static {
        try {
            SET_ROTATION=MethodHandles.privateLookupIn(Camera.class,MethodHandles.lookup())
                    .findVirtual(Camera.class,"setRotation",MethodType.methodType(void.class,float.class,float.class));
            SET_POSITION=MethodHandles.privateLookupIn(Camera.class,MethodHandles.lookup())
                    .findVirtual(Camera.class,"setPosition",MethodType.methodType(void.class,double.class,double.class,double.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind the camera",e);
        }
    }

    private Patches() {}

    /**
     * The game never draws more than 60 frames a second outside of a world, whatever the player has chosen. Now their own
     * limit from the video settings counts there as well. A small or forgotten window still rests.
     */
    @Patch(in="com.mojang.blaze3d.platform.FramerateLimitTracker",method="getThrottleReason",at=Patch.At.RETURN)
    static FramerateLimitTracker.FramerateThrottleReason menuFrames(FramerateLimitTracker tracker,FramerateLimitTracker.FramerateThrottleReason why) {
        return why==FramerateLimitTracker.FramerateThrottleReason.OUT_OF_LEVEL_MENU?FramerateLimitTracker.FramerateThrottleReason.NONE:why;
    }

    /** The pictures of the Shader Editor are taken after the world and the hands. */
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="render",at=Patch.At.AFTER,call="net.minecraft.client.renderer.GameRenderer.applyPostEffects")
    static void shader(net.minecraft.client.renderer.GameRenderer renderer) {
        ShaderLab.world(renderer);
    }
    /** The game learns of a file only when it falls. The Shader Editor shows before that where it can fall. */
    @Patch(in="com.mojang.blaze3d.platform.SDLEventHandler",method="pollEvents",at=Patch.At.REPLACE,call="org.lwjgl.sdl.SDLEvents.SDL_PollEvent")
    static boolean event(com.mojang.blaze3d.platform.SDLEventHandler handler,org.lwjgl.sdl.SDL_Event event) {
        if (!org.lwjgl.sdl.SDLEvents.SDL_PollEvent(event)) return false;
        int type=event.type();
        if (type>=org.lwjgl.sdl.SDLEvents.SDL_EVENT_DROP_FILE && type<=org.lwjgl.sdl.SDLEvents.SDL_EVENT_DROP_POSITION) ShaderLab.falling(event);
        return true;
    }

    /**
     * The galaxy instead of the panorama, behind every menu outside of a world. While one joins, the world is already there
     * behind the loading screen, but only half of it, so the galaxy stays until that screen is gone.
     */
    @Patch(in="net.minecraft.client.gui.screens.Screen",method="extractPanorama")
    static boolean panorama(Screen screen,GuiGraphicsExtractor graphics,float delta) {
        if (!Panels.TITLE_SCREEN.enabled || Minecraft.getInstance().level!=null && !(screen instanceof LevelLoadingScreen)) return false;
        TitleStage.show(false);
        return true;
    }
    /** The way into a world, see Joining. The map of chunks drew thousands of squares in every frame and held up everything else. */
    @Patch(in="net.minecraft.client.gui.screens.LevelLoadingScreen",method="extractRenderState",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.screens.LevelLoadingScreen.extractChunksForRendering")
    static void joinChunks(LevelLoadingScreen screen,GuiGraphicsExtractor g,int x,int y,int size,int gap,ChunkLoadStatusView view) {
        if (!Panels.TITLE_SCREEN.enabled) LevelLoadingScreen.extractChunksForRendering(g,x,y,size,gap,view);
    }
    @Patch(in="net.minecraft.client.gui.screens.LevelLoadingScreen",method="extractRenderState",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.centeredText")
    static void joinWords(LevelLoadingScreen screen,GuiGraphicsExtractor g,Font font,Component text,int x,int y,int color) {
        if (Panels.TITLE_SCREEN.enabled) Joining.words(g,font,text); else g.centeredText(font,text,x,y,color);
    }
    @Patch(in="net.minecraft.client.gui.screens.LevelLoadingScreen",method="drawProgressBar")
    static boolean joinBar(LevelLoadingScreen screen,GuiGraphicsExtractor g,int x,int y,int w,int h,float progress) {
        if (!Panels.TITLE_SCREEN.enabled) return false;
        Joining.bar(g,progress);
        return true;
    }
    @Patch(in="net.minecraft.client.Minecraft",method="renderFrame")
    static boolean joinFrame(Minecraft game,boolean advance) { return Joining.frame(game); }
    @Patch(in="net.minecraft.server.network.config.PrepareSpawnTask$Preparing",method="lambda$tick$0",at=Patch.At.REPLACE,
            call="net.minecraft.server.level.ServerChunkCache.addTicketAndLoadWithRadius")
    static CompletableFuture<?> joinNear(Object task,ServerChunkCache chunks,TicketType type,ChunkPos middle,int radius) { return Joining.near(chunks,type,middle,radius); }
    /** A world that starts before the player asks for it, see Ahead. */
    @Patch(in="net.minecraft.client.gui.screens.worldselection.WorldOpenFlows",method="openWorld")
    static boolean aheadOpens(WorldOpenFlows flows,String id,Runnable cancel) { return Ahead.opens(Minecraft.getInstance(),id); }
    @Patch(in="net.minecraft.client.gui.screens.worldselection.CreateWorldScreen",method="createNewWorld")
    static Object aheadCreates(CreateWorldScreen screen,LayeredRegistryAccess<?> registries,LevelDataAndDimensions.WorldDataAndGenSettings data,Optional<GameRules> rules) {
        return Ahead.creates(screen,data,rules)?Boolean.TRUE:null;
    }
    @Patch(in="net.minecraft.client.Minecraft",method="doWorldLoad",at=Patch.At.REPLACE,call="net.minecraft.server.MinecraftServer.spin")
    static MinecraftServer aheadServer(Minecraft game,Function<Thread,IntegratedServer> start) {
        var ready=Ahead.server();
        return ready!=null?ready:MinecraftServer.spin(start);
    }
    @Patch(in="net.minecraft.client.Minecraft",method="doWorldLoad",at=Patch.At.REPLACE,call="net.minecraft.server.network.ServerConnectionListener.startMemoryChannel")
    static SocketAddress aheadChannel(Minecraft game,ServerConnectionListener server) { return Ahead.linked()!=null?Ahead.linked().getRemoteAddress():server.startMemoryChannel(); }
    @Patch(in="net.minecraft.client.Minecraft",method="doWorldLoad",at=Patch.At.REPLACE,call="net.minecraft.network.Connection.connectToLocalServer")
    static Connection aheadLink(Minecraft game,SocketAddress address) { return Ahead.linked()!=null?Ahead.linked():Connection.connectToLocalServer(address); }
    @Patch(in="net.minecraft.client.Minecraft",method="doWorldLoad",at=Patch.At.REPLACE,call="net.minecraft.network.Connection.initiateServerboundPlayConnection")
    static void aheadGreets(Minecraft game,Connection link,String host,int port,ClientLoginPacketListener listener) {
        if (Ahead.linked()!=null) Ahead.follow((ClientHandshakePacketListenerImpl)listener); else link.initiateServerboundPlayConnection(host,port,listener);
    }
    @Patch(in="net.minecraft.client.Minecraft",method="doWorldLoad",at=Patch.At.REPLACE,call="net.minecraft.network.Connection.send")
    static void aheadEnters(Minecraft game,Connection link,Packet<?> packet) { if (Ahead.linked()!=null) Ahead.enters(); else link.send(packet); }
    @Patch(in="net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl",method="handleConfigurationFinished")
    static boolean aheadHolds(ClientConfigurationPacketListenerImpl listener,ClientboundFinishConfigurationPacket packet) { return Ahead.holds(listener,packet); }
    @Patch(in="net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl",method="handleConfigurationFinished",at=Patch.At.REPLACE,
            call="net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl.runWithResources")
    static Object aheadRegistries(ClientConfigurationPacketListenerImpl own,ClientConfigurationPacketListenerImpl listener,Function<ResourceProvider,?> work) { return Ahead.registries(listener,work); }
    @Patch(in="net.minecraft.server.MinecraftServer",method="saveAllChunks")
    static Object aheadSaves(MinecraftServer server,boolean silent,boolean flush,boolean force) { return Ahead.unwanted(server)?Boolean.TRUE:null; }
    @Patch(in="net.minecraft.server.level.ChunkMap",method="save")
    static Object aheadChunks(ChunkMap map,ChunkAccess chunk) { return Ahead.unwanted()?Boolean.FALSE:null; }
    @Patch(in="net.minecraft.world.level.chunk.storage.EntityStorage",method="storeEntities")
    static boolean aheadEntities(EntityStorage storage,ChunkEntities<?> entities) { return Ahead.unwanted(); }
    @Patch(in="net.minecraft.world.level.chunk.storage.SectionStorage",method="writeChunk(Lnet/minecraft/world/level/ChunkPos;)V")
    static boolean aheadSections(SectionStorage<?,?> storage,ChunkPos at) { return Ahead.unwanted(); }
    @Patch(in="net.minecraft.world.level.storage.SavedDataStorage",method="scheduleSave")
    static Object aheadData(SavedDataStorage storage) { return Ahead.unwanted()?CompletableFuture.completedFuture(null):null; }
    @Patch(in="net.minecraft.client.server.IntegratedServer",method="onServerCrash")
    static boolean aheadCrash(IntegratedServer server,CrashReport report) {
        if (!Ahead.unwanted(server)) return false;
        System.err.println("[Nova Visuals] A world could not start ahead: "+report.getExceptionMessage());
        return true;
    }
    @Patch(in="net.minecraft.world.level.storage.LevelStorageSource",method="validateAndCreateAccess")
    static void aheadFiles(LevelStorageSource source,String id) { Ahead.wants(id); }
    @Patch(in="net.minecraft.world.level.storage.LevelStorageSource",method="createAccess")
    static void aheadFolder(LevelStorageSource source,String id) { Ahead.wants(id); }
    @Patch(in="net.minecraft.world.level.storage.LevelStorageSource",method="lambda$loadLevelSummaries$0",at=Patch.At.REPLACE,call="net.minecraft.util.DirectoryLock.isLocked")
    static boolean aheadLock(LevelStorageSource source,Path folder) throws IOException { return !Ahead.ours(folder) && DirectoryLock.isLocked(folder); }
    @Patch(in="net.minecraft.client.Minecraft",method="exitWorldAndClose")
    static void aheadEnds(Minecraft game) { Ahead.close(); }
    @Patch(in="net.minecraft.server.MinecraftServer",method="setInitialSpawn")
    static void joinSpawn(ServerLevel level,ServerLevelData data,boolean chest,boolean debug,LevelLoadListener listener) { Joining.spawn(level); }
    @Patch(in="net.minecraft.client.server.IntegratedServer",method="initServer",at=Patch.At.REPLACE,call="net.minecraft.client.server.IntegratedServer.saveEverything")
    static boolean joinSaves(IntegratedServer own,IntegratedServer server,boolean silent,boolean flush,boolean force) { return Joining.saves(server); }
    @Patch(in="net.minecraft.client.gui.screens.worldselection.WorldOpenFlows",method="loadWorldDataBlocking",at=Patch.At.REPLACE,call="net.minecraft.client.Minecraft.managedBlock")
    static void joinData(WorldOpenFlows flows,Minecraft game,BooleanSupplier done) { Joining.waits(game,done); }
    @Patch(in="net.minecraft.client.gui.screens.worldselection.CreateWorldScreen",method="openCreateWorldScreen",at=Patch.At.REPLACE,call="net.minecraft.client.Minecraft.managedBlock")
    static void joinNew(Minecraft game,BooleanSupplier done) { Joining.waits(game,done); }
    @Patch(in="net.minecraft.client.server.IntegratedServer",method="initServer",at=Patch.At.RETURN)
    static void joinLand(IntegratedServer server,boolean started) { if (started) Joining.ahead(server); }
    @Patch(in="net.minecraft.client.multiplayer.LevelLoadTracker",method="isLevelReady")
    static Object joinReady(LevelLoadTracker tracker) { return Joining.ready(tracker); }
    @Patch(in="net.minecraft.server.MinecraftServer",method="waitForTasks")
    static boolean joinServer(MinecraftServer server) { return Joining.greets(server); }
    @Patch(in="net.minecraft.server.MinecraftServer",method="initializeKeyPair",at=Patch.At.REPLACE,call="net.minecraft.util.Crypt.generateKeyPair")
    static KeyPair joinKeys(MinecraftServer server) throws CryptException { return Joining.keys(); }

    @Patch(in="net.minecraft.client.gui.screens.TitleScreen",method="extractRenderState")
    static boolean title(TitleScreen screen,GuiGraphicsExtractor graphics,int x,int y,float delta) { return TitleMenu.draw(screen,graphics,x,y,delta); }

    @Patch(in="net.minecraft.client.gui.Hud",method="displayScoreboardSidebar",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.fill(IIIII)V")
    static void scoreboard(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,int left,int top,int right,int bottom,int color) {
        if (!Panels.SCOREBOARD.enabled) {
            graphics.fill(left,top,right,bottom,color);
            return;
        }
        // The header is one line high. The body is n lines plus one pixel, even for an empty objective.
        int line=Minecraft.getInstance().font.lineHeight;
        if (bottom-top!=line) Panels.SCOREBOARD.background(graphics,left,top-line,right,bottom,1);
    }

    // Queue the world card before vanilla draws the crosshair, hotbar and status overlays.
    @Patch(in="net.minecraft.client.gui.Hud",method="extractCameraOverlays")
    static void worldCard(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,net.minecraft.client.DeltaTracker delta) {
        if (TargetCover.active()) EnemyHud.render(graphics);
    }

    // ---- Skins that the server does not tell, Name Protect: skins and passwords ----
    @Patch(in="net.minecraft.client.multiplayer.PlayerInfo",method="getSkin",at=Patch.At.RETURN)
    static net.minecraft.world.entity.player.PlayerSkin skin(net.minecraft.client.multiplayer.PlayerInfo player,net.minecraft.world.entity.player.PlayerSkin skin) {
        if (!Skins.own(skin)) skin=Skins.of(player,skin);
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.skin(player,skin):skin;
    }
    @Patch(in="net.minecraft.client.gui.components.EditBox",method="applyFormat")
    static Object secret(net.minecraft.client.gui.components.EditBox field,String shown,int from) {
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.secret(field,shown,from):null;
    }

    // ---- The slots of open windows ----
    private static final String CREATIVE="net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen";
    private static boolean playerInventory(Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
    }

    // Keep vanilla's item icons, tab hit boxes, search input, scroll offset and player model.
    @Patch(in=CREATIVE,method="extractBackground",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.blit")
    static void creativeGlass(CreativeModeInventoryScreen screen,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier image,
                              int x,int y,float u,float v,int w,int h,int tw,int th) {
        if (Panels.GLASS_INVENTORY.enabled) Panels.GLASS_INVENTORY.creative(g,x,y,screen.isInventoryOpen());
        else g.blit(pipeline,image,x,y,u,v,w,h,tw,th);
    }
    @Patch(in=CREATIVE,method="extractTabButton",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.blitSprite")
    static void creativeTab(CreativeModeInventoryScreen screen,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier sprite,int x,int y,int w,int h) {
        if (Panels.GLASS_INVENTORY.enabled) Panels.GLASS_INVENTORY.tab(g,x,y,y<Slots.top(screen),sprite.getPath().contains("_selected_"));
        else g.blitSprite(pipeline,sprite,x,y,w,h);
    }
    @Patch(in=CREATIVE,method="extractBackground",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.blitSprite")
    static void creativeScroll(CreativeModeInventoryScreen screen,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier sprite,int x,int y,int w,int h) {
        if (Panels.GLASS_INVENTORY.enabled) Panels.GLASS_INVENTORY.scroll(g,x+w/2,y,h,Slots.top(screen),sprite.getPath().endsWith("_disabled"));
        else g.blitSprite(pipeline,sprite,x,y,w,h);
    }
    @Patch(in=CREATIVE,method="extractBackground",at=Patch.At.REPLACE,call="net.minecraft.client.gui.components.EditBox.extractRenderState")
    static void creativeSearch(CreativeModeInventoryScreen screen,net.minecraft.client.gui.components.EditBox box,GuiGraphicsExtractor g,int mx,int my,float delta) {
        if (Panels.GLASS_INVENTORY.enabled && box.isVisible())
            TrackerGlass.tile(g.pose(),box.getX()-4,box.getY()-1,box.getWidth()+11,box.getHeight()+2,false,0xaa101016);
        box.extractRenderState(g,mx,my,delta);
    }
    @Patch(in=CREATIVE,method="extractLabels",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.text")
    static void creativeTitle(CreativeModeInventoryScreen screen,GuiGraphicsExtractor g,Font font,Component name,int x,int y,int color,boolean shadow) {
        if (Panels.GLASS_INVENTORY.enabled) color=0xff000000|HudPaint.ink(HudSettings.style().light());
        g.text(font,name,x,y,color,shadow);
    }

    // Replace just the texture. Minecraft still draws the player and handles recipes and all input.
    @Patch(in="net.minecraft.client.gui.screens.inventory.InventoryScreen",method="extractBackground",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.blit")
    static void inventoryGlass(InventoryScreen screen,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier image,
                               int x,int y,float u,float v,int w,int h,int tw,int th) {
        if (!Panels.GLASS_INVENTORY.enabled) g.blit(pipeline,image,x,y,u,v,w,h,tw,th);
        else Panels.GLASS_INVENTORY.background(g,x,y);
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.InventoryScreen",method="extractLabels")
    static boolean inventoryTitle(InventoryScreen screen,GuiGraphicsExtractor g) {
        if (!Panels.GLASS_INVENTORY.enabled) return false;
        g.text(Minecraft.getInstance().font,screen.getTitle(),97,6,0xff000000|HudPaint.ink(HudSettings.style().light()),false);
        return true;
    }
    @Patch(in="net.minecraft.client.gui.components.ImageButton",method="extractContents",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.blitSprite")
    static void inventoryBook(ImageButton button,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier sprite,int x,int y,int w,int h) {
        if (Panels.GLASS_INVENTORY.enabled && Minecraft.getInstance().gui.screen() instanceof InventoryScreen
                && sprite.equals(RecipeBookComponent.RECIPE_BUTTON_SPRITES.get(button.isActive(),button.isHoveredOrFocused()))) {
            Panels.GLASS_INVENTORY.book(g,x,y,w,h,button.isHoveredOrFocused());
        } else g.blitSprite(pipeline,sprite,x,y,w,h);
    }
    private static final String EFFECTS="net.minecraft.client.gui.screens.inventory.EffectsInInventory";
    @Patch(in="net.minecraft.client.gui.screens.inventory.InventoryScreen",method="extractRenderState",at=Patch.At.REPLACE,
            call=EFFECTS+".extractRenderState")
    static void inventoryEffects(InventoryScreen screen,EffectsInInventory effects,GuiGraphicsExtractor g,int mx,int my) {
        if (Panels.GLASS_INVENTORY.enabled) Panels.GLASS_INVENTORY.effects(effects,g,mx,my);
        else effects.extractRenderState(g,mx,my);
    }
    @Patch(in=CREATIVE,method="extractRenderState",at=Patch.At.REPLACE,call=EFFECTS+".extractRenderState")
    static void creativeEffects(CreativeModeInventoryScreen screen,EffectsInInventory effects,GuiGraphicsExtractor g,int mx,int my) {
        if (Panels.GLASS_INVENTORY.enabled) Panels.GLASS_INVENTORY.effects(effects,g,mx,my);
        else effects.extractRenderState(g,mx,my);
    }
    @Patch(in=EFFECTS,method="extractBackground",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.blitSprite")
    static void inventoryEffect(Object effects,GuiGraphicsExtractor g,RenderPipeline pipeline,Identifier sprite,int x,int y,int w,int h) {
        if (Panels.GLASS_INVENTORY.enabled && playerInventory(Minecraft.getInstance().gui.screen())) {
            Panels.GLASS_INVENTORY.effect(g,x,y,w,h,sprite.getPath().endsWith("_ambient"));
        } else g.blitSprite(pipeline,sprite,x,y,w,h);
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil",method="extractTooltipBackground")
    static boolean glassTooltip(GuiGraphicsExtractor g,int x,int y,int w,int h,Identifier style) {
        if (style==null ? !Panels.GLASS_INVENTORY.tooltips() : style!=ShulkerPreview.GLASS) return false;
        Panels.GLASS_INVENTORY.tooltip(g,x,y,w,h,1);
        return true;
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="extractTooltip",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.setTooltipForNextFrame")
    static void slotTooltip(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,GuiGraphicsExtractor g,
                            Font font,List<Component> lines,Optional<net.minecraft.world.inventory.tooltip.TooltipComponent> image,
                            int x,int y,Identifier style,boolean spacing) {
        if (Panels.SHULKER_PREVIEW.enabled && image.isEmpty()
                && Panels.SHULKER_PREVIEW.show(Slots.hovered(screen),g,font,lines,x,y,spacing)) return;
        g.setTooltipForNextFrame(font,lines,image,x,y,style,spacing);
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="extractSlot",at=Patch.At.REPLACE,
            call="net.minecraft.client.gui.GuiGraphicsExtractor.itemDecorations")
    static void inventoryCount(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,GuiGraphicsExtractor g,
                               Font font,ItemStack stack,int x,int y,String label) {
        if (!Panels.GLASS_INVENTORY.enabled || !playerInventory(screen) || label!=null
                || stack.getCount()<2 || stack.getCount()>99 || !InventoryHud.numbers()) {
            g.itemDecorations(font,stack,x,y,label);
            return;
        }
        g.itemDecorations(font,stack,x,y,"");
        Slots.count(g,x,y,stack.getCount(),1);
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="mouseScrolled")
    static Object scrollBesideSlots(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,double x,double y,double horizontal,double vertical) {
        if (Panels.KIT_COLLECTOR.effective() && Panels.KIT_COLLECTOR.scroll(screen,x,y,vertical)) return Boolean.TRUE;
        return Panels.AUCTION_HELPER.effective() && Panels.AUCTION_HELPER.scroll(screen,x,y,vertical)?Boolean.TRUE:null;
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="extractSlotHighlightBack")
    static boolean behindSlots(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,GuiGraphicsExtractor graphics) {
        Slots.behind(screen,graphics);
        if (!Panels.GLASS_INVENTORY.enabled || !playerInventory(screen)) return false;
        Panels.GLASS_INVENTORY.highlight(graphics,Slots.hovered(screen),screen instanceof CreativeModeInventoryScreen);
        return true;
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="extractSlotHighlightFront")
    static boolean beforeSlots(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,GuiGraphicsExtractor graphics) {
        Slots.front(screen,graphics);
        return Panels.GLASS_INVENTORY.enabled && playerInventory(screen);
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="mouseClicked")
    static Object clickBesideSlots(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,MouseButtonEvent event) {
        return Slots.clicked(screen,event)?Boolean.TRUE:null;
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="mouseReleased")
    static Object releaseBesideSlots(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,MouseButtonEvent event) {
        return Slots.released()?Boolean.TRUE:null;
    }
    @Patch(in="net.minecraft.client.multiplayer.MultiPlayerGameMode",method="startDestroyBlock")
    static void mining(MultiPlayerGameMode mode,net.minecraft.core.BlockPos pos,net.minecraft.core.Direction face) {
        if (Panels.AUTO_TOOL.effective()) Panels.AUTO_TOOL.start(mode,pos);
    }
    @Patch(in="net.minecraft.client.multiplayer.MultiPlayerGameMode",method="dropItem")
    static boolean protectHand(MultiPlayerGameMode mode,LocalPlayer player,boolean all) {
        return Panels.LOCK_SLOTS.enabled && Panels.LOCK_SLOTS.locked(player.getInventory().getSelectedSlot());
    }
    @Patch(in="net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",method="keyPressed")
    static Object protectSlot(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,net.minecraft.client.input.KeyEvent key) {
        return Panels.LOCK_SLOTS.enabled && Minecraft.getInstance().options.keyDrop.matches(key)
                && Panels.LOCK_SLOTS.protects(screen)?Boolean.TRUE:null;
    }
    @Patch(in="net.minecraft.client.multiplayer.MultiPlayerGameMode",method="useItemOn")
    static void placing(MultiPlayerGameMode mode,LocalPlayer player,InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit) {
        if (Panels.AUTO_REFILL.effective()) Panels.AUTO_REFILL.before(player,hand);
    }
    @Patch(in="net.minecraft.client.multiplayer.MultiPlayerGameMode",method="useItemOn",at=Patch.At.RETURN)
    static void placed(MultiPlayerGameMode mode,net.minecraft.world.InteractionResult result) {
        if (Panels.AUTO_REFILL.effective()) Panels.AUTO_REFILL.after(mode,result.consumesAction());
    }
    @Patch(in="net.minecraft.client.renderer.feature.ModelFeatureRenderer",method="prepareModel")
    static void scanModel(Object renderer,net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit<?> submit) {
        if (TargetScan.active()) TargetScan.begin(submit);
    }
    @Patch(in="net.minecraft.client.renderer.feature.ModelFeatureRenderer",method="prepareModel",at=Patch.At.RETURN)
    static void scanPose(Object renderer) {
        if (TargetScan.active()) TargetScan.capture();
    }
    /** Slot Timer remembers what a message about waiting can mean. */
    @Patch(in="net.minecraft.client.multiplayer.MultiPlayerGameMode",method="useItem")
    static void use(net.minecraft.client.multiplayer.MultiPlayerGameMode mode,net.minecraft.world.entity.player.Player player,InteractionHand hand) {
        if (Panels.SLOT_TIMER.effective()) Panels.SLOT_TIMER.used(player.getItemInHand(hand));
    }

    /** The sounds of the menu live in the sound system of the game, so they have to leave together with it. */
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="destroy")
    static void soundsEnd() {
        EmoteAudio.release();
        UiSounds.release();
        ExecutionSounds.release();
        RtxAudio.destroy();
    }

    /** RTX Sounds: OpenAL EFX auxiliary sends, HRTF init, source tracking, and async acoustic ray tracing. */
    @Patch(in="com.mojang.blaze3d.audio.Library",method="createAttributes",at=Patch.At.RETURN)
    static java.nio.IntBuffer rtxAttributes(com.mojang.blaze3d.audio.Library library,java.nio.IntBuffer attrs) {
        return RtxAudio.ensureAuxSends(attrs);
    }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="loadLibrary",at=Patch.At.REPLACE,
           call="com.mojang.blaze3d.audio.Library.init")
    static void rtxInit(SoundEngine engine,com.mojang.blaze3d.audio.Library library,String device,
                        com.mojang.blaze3d.audio.DeviceList devices,boolean hrtf) {
        RtxAudio.initLibrary(library,device,devices,hrtf);
    }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="updateSource")
    static void rtxListener(SoundEngine engine,Camera camera) {
        RtxAudio.listenerUpdated(engine,camera);
    }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="tick")
    static void rtxTick(SoundEngine engine,boolean paused) {
        RtxAudio.tick(engine,paused);
    }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="lambda$updateSource$0",at=Patch.At.RETURN)
    static void rtxFrame(SoundEngine engine) {
        RtxAudio.audioFrame();
    }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="lambda$play$0")
    static void rtxPlay(float pitch,float volume,SoundInstance sound,float range,boolean looping,boolean streaming,
                        net.minecraft.world.phys.Vec3 pos,com.mojang.blaze3d.audio.Channel channel) {
        RtxAudio.sourceStarted(sound,pos,channel);
    }
    @Patch(in="com.mojang.blaze3d.audio.Channel",method="setSelfPosition")
    static boolean rtxMove(com.mojang.blaze3d.audio.Channel channel,net.minecraft.world.phys.Vec3 pos) {
        return RtxAudio.sourceMoved(channel,pos);
    }
    @Patch(in="com.mojang.blaze3d.audio.Channel",method="stop")
    static void rtxStop(com.mojang.blaze3d.audio.Channel channel) {
        RtxAudio.sourceStopped(channel,false);
    }
    @Patch(in="com.mojang.blaze3d.audio.Channel",method="destroy")
    static void rtxDestroy(com.mojang.blaze3d.audio.Channel channel) {
        RtxAudio.sourceStopped(channel,true);
    }

    // ---- No Render ----
    @Patch(in="net.minecraft.client.gui.Hud",method="extractAirBubbles")
    static boolean noAirMeter() { return hides(NoRender.AIR); }
    private static boolean hides(int what) { return Panels.NO_RENDER.effective() && Panels.NO_RENDER.hides(what); }
    @Patch(in="net.minecraft.client.renderer.ScreenEffectRenderer",method="submitFire")
    static boolean noFire() { return hides(NoRender.FIRE); }
    @Patch(in="net.minecraft.client.renderer.ScreenEffectRenderer",method="submitBlockSprite")
    static boolean noWall() { return hides(NoRender.WALL); }
    @Patch(in="net.minecraft.client.renderer.ScreenEffectRenderer",method="renderItemActivationAnimation")
    static boolean noTotem() { return hides(NoRender.TOTEM); }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractTextureOverlay")
    static boolean noFrost(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,Identifier picture) {
        return Panels.NO_RENDER.effective() && hides(NoRender.FROST) && picture.getPath().equals("textures/misc/powder_snow_outline.png");
    }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractVignette")
    static boolean noVignette() { return hides(NoRender.VIGNETTE); }
    /** The light of the picture stays the one of the game, only the pose of the camera and the clouds before the eyes go. */
    @Patch(in="net.minecraft.client.gui.Hud",method="extractConfusionOverlay")
    static boolean noNausea() { return hides(NoRender.NAUSEA); }
    @Patch(in="net.minecraft.client.renderer.extract.LevelExtractor",method="extractPlayerState",at=Patch.At.REPLACE,
            call="net.minecraft.client.player.LocalPlayer.getEffectBlendFactor")
    static float noSpinning(Object extractor,LocalPlayer player,net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,float partial) {
        return hides(NoRender.NAUSEA)?0:player.getEffectBlendFactor(effect,partial);
    }
    /** Blindness and darkness take the light of the sky and bring their own fog. */
    @Patch(in="net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment",method="isApplicable",at=Patch.At.RETURN)
    static boolean noEffectFog(net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment fog,boolean applies) {
        return applies && !(Panels.NO_RENDER.effective() && Panels.NO_RENDER.hides(fog.getMobEffect()));
    }
    @Patch(in="net.minecraft.client.Camera",method="extractRenderState",at=Patch.At.REPLACE,call="net.minecraft.world.entity.LivingEntity.hasEffect")
    static boolean noBlackSky(Camera camera,net.minecraft.world.entity.LivingEntity entity,net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
        return !(Panels.NO_RENDER.effective() && Panels.NO_RENDER.hides(effect)) && entity.hasEffect(effect);
    }
    @Patch(in="net.minecraft.client.renderer.fog.FogRenderer",method="setupFog",at=Patch.At.RETURN)
    static net.minecraft.client.renderer.fog.FogData noFog(net.minecraft.client.renderer.fog.FogRenderer renderer,net.minecraft.client.renderer.fog.FogData fog) {
        if (hides(NoRender.FOG)) Panels.NO_RENDER.fog(fog);
        return fog;
    }
    @Patch(in="net.minecraft.client.gui.components.BossHealthOverlay",method="extractRenderState")
    static boolean bossBars(BossHealthOverlay bars,GuiGraphicsExtractor graphics) {
        return hides(NoRender.BOSS) || Panels.BOSS_BARS.enabled && Panels.BOSS_BARS.show(bars,graphics);
    }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractScoreboardSidebar")
    static boolean noScoreboard() { return hides(NoRender.SCOREBOARD); }
    /** Our widget shows the same effects, so the icons in the corner go with it. */
    @Patch(in="net.minecraft.client.gui.Hud",method="extractEffects")
    static boolean noEffects() { return PotionHud.enabled || hides(NoRender.EFFECTS); }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractCrosshair",at=Patch.At.REPLACE,call="net.minecraft.client.OptionInstance.get")
    static Object noCrosshairCharge(net.minecraft.client.gui.Hud hud,net.minecraft.client.OptionInstance<?> option) { return charge(option); }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractItemHotbar",at=Patch.At.REPLACE,call="net.minecraft.client.OptionInstance.get")
    static Object noHotbarCharge(net.minecraft.client.gui.Hud hud,net.minecraft.client.OptionInstance<?> option) { return charge(option); }
    static Object charge(net.minecraft.client.OptionInstance<?> option) {
        var value=option.get();
        return value instanceof net.minecraft.client.AttackIndicatorStatus && (hides(NoRender.ATTACK) || KillDuel.films())?net.minecraft.client.AttackIndicatorStatus.OFF:value;
    }
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="render3dHud")
    static void lines(net.minecraft.client.renderer.GameRenderer renderer,net.minecraft.client.renderer.state.level.CameraRenderState camera) {
        if (nova.boot.Boot.mod instanceof Core core) core.lines(camera);
    }
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="renderItemInHand")
    static boolean hands(net.minecraft.client.renderer.GameRenderer renderer) {
        // The camera is somewhere else, see KillFilm.
        if (KillDuel.films()) return true;
        HandLayer.hands(true);
        return false;
    }
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="bobView")
    static boolean noBobbing() { return hides(NoRender.BOBBING); }
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="bobHurt")
    static boolean noHurt() { return hides(NoRender.HURT); }
    @Patch(in="net.minecraft.client.renderer.entity.EntityRenderer",method="extractShadow")
    static boolean noShadow(EntityRenderer<?,?> renderer,EntityRenderState state) {
        if (!hides(NoRender.SHADOWS)) return false;
        state.shadowPieces.clear();
        return true;
    }
    @Patch(in="net.minecraft.client.Minecraft",method="shouldEntityAppearGlowing",at=Patch.At.RETURN)
    static boolean noGlow(Minecraft game,boolean glows) { return glows && !hides(NoRender.GLOW); }
    @Patch(in="net.minecraft.client.renderer.WeatherEffectRenderer",method="extractRenderState")
    static boolean noWeather(net.minecraft.client.renderer.WeatherEffectRenderer renderer,net.minecraft.client.multiplayer.ClientLevel level,float partial,
            net.minecraft.world.phys.Vec3 eye,net.minecraft.client.renderer.state.level.WeatherRenderState state) {
        if (!hides(NoRender.WEATHER) && !(Panels.ATMOSPHERE.enabled && Panels.ATMOSPHERE.hidesWeather(level))) return false;
        state.reset();
        return true;
    }
    @Patch(in="net.minecraft.client.renderer.WorldBorderRenderer",method="extract")
    static boolean noBorder(net.minecraft.client.renderer.WorldBorderRenderer renderer,net.minecraft.world.level.border.WorldBorder border,float partial,
            net.minecraft.world.phys.Vec3 eye,double distance,net.minecraft.client.renderer.state.level.WorldBorderRenderState state) {
        if (!hides(NoRender.BORDER)) return false;
        state.reset();
        return true;
    }
    @Patch(in="net.minecraft.client.renderer.item.ItemModelResolver",method="appendItemLayers")
    static boolean totem(net.minecraft.client.renderer.item.ItemModelResolver models,net.minecraft.client.renderer.item.ItemStackRenderState out,net.minecraft.world.item.ItemStack stack,
            net.minecraft.world.item.ItemDisplayContext how) {
        return Totems.enabled && TotemItem.replace(out,stack,how);
    }
    @Patch(in="net.minecraft.client.particle.TotemParticle$Provider",method="createParticle(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/client/particle/Particle;",at=Patch.At.RETURN)
    static void totemLight(net.minecraft.client.particle.TotemParticle.Provider from,net.minecraft.client.particle.Particle light) {
        if (Totems.enabled) TotemItem.color(light);
    }
    @Patch(in="net.minecraft.client.multiplayer.ClientLevel",method="addParticle")
    static boolean noParticle(net.minecraft.client.multiplayer.ClientLevel level,net.minecraft.core.particles.ParticleOptions particle) {
        return Panels.NO_RENDER.effective() && Panels.NO_RENDER.hides(particle)
                || Panels.ATMOSPHERE.enabled && Panels.ATMOSPHERE.hides(particle) && Panels.ATMOSPHERE.hidesWeather(level);
    }
    @Patch(in="net.minecraft.client.multiplayer.ClientExplosionTracker",method="track")
    static boolean noExplosion() { return hides(NoRender.EXPLOSIONS); }
    @Patch(in="net.minecraft.client.multiplayer.ClientLevel",method="addDestroyBlockEffect")
    static boolean noBlockPieces() { return hides(NoRender.BLOCKS); }
    @Patch(in="net.minecraft.client.multiplayer.ClientLevel",method="addBreakingBlockEffects")
    static boolean noBlockDust() { return hides(NoRender.BLOCKS); }
    @Patch(in="net.minecraft.client.renderer.entity.EntityRenderDispatcher",method="shouldRender")
    static Object noBottle(net.minecraft.client.renderer.entity.EntityRenderDispatcher renderers,net.minecraft.world.entity.Entity entity) {
        return Panels.NO_RENDER.effective() && Panels.NO_RENDER.hides(entity)?Boolean.FALSE:null;
    }
    /** The bottle has always the same color. */
    @Patch(in="net.minecraft.client.renderer.LevelEventHandler",method="potionSplashParticles")
    static boolean noBottleSplash(net.minecraft.client.renderer.LevelEventHandler events,net.minecraft.core.particles.ParticleType<?> type,net.minecraft.core.BlockPos at,int color) {
        return hides(NoRender.BOTTLES) && (color&0xffffff)==(net.minecraft.world.item.alchemy.PotionContents.BASE_POTION_COLOR&0xffffff);
    }
    @Patch(in="net.minecraft.client.gui.Hud$HeartType",method="forPlayer")
    static Object hearts(net.minecraft.world.entity.player.Player player) { return Panels.NO_RENDER.effective()?Panels.NO_RENDER.hearts(player):null; }

    /** The hotbar on glass. The hearts, the food and the experience go up together with it. */
    @Patch(in="net.minecraft.client.gui.Hud",method="extractHotbarAndDecorations")
    static boolean liftHotbar(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics) {
        if (Emotes.hidesHud()) return true;
        if (Panels.HOTBAR.enabled) Panels.HOTBAR.lift(graphics);
        return false;
    }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractHotbarAndDecorations",at=Patch.At.RETURN)
    static void lowerHotbar(net.minecraft.client.gui.Hud hud) { Panels.HOTBAR.lower(); }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractItemHotbar")
    static boolean hotbar(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,net.minecraft.client.DeltaTracker delta) {
        if (Emotes.hidesHud()) return true;
        return Panels.HOTBAR.enabled && Panels.HOTBAR.show(graphics,delta);
    }
    /** The players on glass, while the key is held. */
    @Patch(in="net.minecraft.client.gui.components.PlayerTabOverlay",method="extractRenderState")
    static boolean players(net.minecraft.client.gui.components.PlayerTabOverlay list,GuiGraphicsExtractor graphics,int width,
            net.minecraft.world.scores.Scoreboard scoreboard,net.minecraft.world.scores.Objective objective) {
        return Panels.PLAYER_LIST.enabled && Panels.PLAYER_LIST.show(list,graphics,scoreboard,objective);
    }

    /** The snow of Atmosphere lies on the ground, so it needs the depth of the ground before anybody stands on it. */
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="lambda$addMainPass$0",at=Patch.At.REPLACE,index=0,
            call="com.mojang.renderpearl.api.commands.CommandEncoder.createRenderPass")
    static com.mojang.renderpearl.api.commands.RenderPass worldPass(net.minecraft.client.renderer.LevelRenderer renderer,com.mojang.renderpearl.api.commands.CommandEncoder encoder,
            java.util.function.Supplier<String> name,com.mojang.renderpearl.api.textures.GpuTextureView color,java.util.Optional<org.joml.Vector4fc> clear,
            com.mojang.renderpearl.api.textures.GpuTextureView depth,java.util.OptionalDouble far) {
        return Panels.ATMOSPHERE.alive()?Panels.ATMOSPHERE.pass(encoder,name,color,clear,depth,far):encoder.createRenderPass(name,color,clear,depth,far);
    }

    /** Rain and thunder that one does not see. */
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="play")
    static Object sound(SoundEngine engine,SoundInstance sound) {
        return TimeWeather.overrideWeather() && TimeWeather.hides(sound) || Panels.ATMOSPHERE.enabled && Panels.ATMOSPHERE.hides(sound)?SoundEngine.PlayResult.NOT_STARTED:null;
    }

    /** Fullbright, before the light map is drawn. */
    @Patch(in="net.minecraft.client.renderer.Lightmap",method="render")
    static void lightmap(Lightmap lightmap,LightmapRenderState state) {
        Fullbright.apply(state);
        if (Panels.NO_RENDER.hides(NoRender.DARKNESS)) state.darknessEffectScale=0;
    }

    /** Zoom makes the angle of the camera smaller. */
    @Patch(in="net.minecraft.client.Camera",method="calculateFov",at=Patch.At.RETURN)
    static float fov(Camera camera,float value) {
        var own=Panels.CUSTOM_FOV;
        value=own.enabled?own.camera(camera,value):value;
        if (Emotes.front()) value=Emotes.fov(value);
        value=Zoom.fov(value);
        if (Panels.EXECUTION.enabled) value=Panels.EXECUTION.fov(value);
        if (Panels.RASENGAN.enabled) value=Panels.RASENGAN.fov(value);
        if (Panels.CHIDORI.enabled) value=Panels.CHIDORI.fov(value);
        if (Panels.HOLLOW.enabled) value=Panels.HOLLOW.fov(value);
        return Panels.SUKUNA.enabled?Panels.SUKUNA.fov(value):value;
    }
    /** The scene after a kill has a camera of its own. */
    @Patch(in="net.minecraft.client.Camera",method="alignWithEntity",at=Patch.At.RETURN)
    static void aligned(Camera camera) {
        if (Panels.EXECUTION.enabled) Panels.EXECUTION.view(camera);
        if (Panels.SUKUNA.enabled) Panels.SUKUNA.view(camera);
        if (Panels.RASENGAN.enabled) Panels.RASENGAN.view(camera);
        if (Panels.CHIDORI.enabled) Panels.CHIDORI.view(camera);
        if (Panels.HOLLOW.enabled) Panels.HOLLOW.view(camera);
    }
    static void place(Camera camera,double x,double y,double z,float yaw,float pitch) {
        try {
            SET_ROTATION.invokeExact(camera,yaw,pitch);
            SET_POSITION.invokeExact(camera,x,y,z);
        } catch (Throwable e) { throw new IllegalStateException(e); }
    }
    @Patch(in="net.minecraft.client.Camera",method="calculateHudFov",at=Patch.At.RETURN)
    static float handFov(Camera camera,float value) {
        var own=Panels.CUSTOM_FOV;
        return own.enabled?own.hand(value):value;
    }
    @Patch(in="net.minecraft.client.Camera",method="tickFov",at=Patch.At.REPLACE,call="net.minecraft.client.player.AbstractClientPlayer.getFieldOfViewModifier")
    static float fovModifier(Camera camera,AbstractClientPlayer player,boolean first,float scale) {
        var own=Panels.CUSTOM_FOV;
        return own.enabled?own.modifier(player,first,scale):player.getFieldOfViewModifier(first,scale);
    }
    @Patch(in="net.minecraft.client.Camera",method="setupPerspective(FFFFF)V",at=Patch.At.REPLACE,
           call="net.minecraft.client.renderer.Projection.setupPerspective(FFFFF)V")
    static void aspectPerspective(Camera self,Projection projection,float zNear,float zFar,float fov,float width,float height) {
        if (Panels.ASPECT_RATIO.enabled && !self.isPanoramicMode() && height>0f) {
            width=height*Panels.ASPECT_RATIO.ratio();
        }
        projection.setupPerspective(zNear,zFar,fov,width,height);
    }
    @Patch(in="net.minecraft.client.Camera",method="createProjectionMatrixForCulling",at=Patch.At.REPLACE,
           call="org.joml.Matrix4f.perspective(FFFFZ)Lorg/joml/Matrix4f;")
    static Matrix4f aspectCulling(Camera self,Matrix4f matrix,float fovy,float aspect,float zNear,float zFar,boolean zZeroToOne) {
        if (Panels.ASPECT_RATIO.enabled && !self.isPanoramicMode()) aspect=Panels.ASPECT_RATIO.ratio();
        return matrix.perspective(fovy,aspect,zNear,zFar,zZeroToOne);
    }

    @Patch(in="net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",method="submitArmWithItem")
    static boolean holding(FirstPersonHandsAndItemsRenderer renderer,PlayerRenderState player,FirstPersonHandsAndItemsRenderState state,float delta,float pitch,
            InteractionHand hand,float swing,ItemStack item,float lowered,PoseStack stack,SubmitNodeCollector nodes,int light) {
        if (Emotes.playing() && !Emotes.lower(stack)) return true;
        var own=Panels.HANDS_3D;
        if (own.hasSwing() && player.avatarRenderState!=null) {
            own.begin(player,hand,item,lowered,state.useItemRemainingTicks>0);
        }
        if (Panels.VIEW_MODEL.enabled && player.avatarRenderState!=null) Panels.VIEW_MODEL.begin(player,hand,item,stack);
        return false;
    }
    @Patch(in="net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",method="submitArmWithItem",at=Patch.At.RETURN)
    static void heldBack(FirstPersonHandsAndItemsRenderer renderer) {
        Panels.VIEW_MODEL.end();
        Emotes.raise();
    }
    /** View Model wants to know where the arm and a map are while the chat is open. */
    @Patch(in="net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",method="renderPlayerHand")
    static void bareHand(FirstPersonHandsAndItemsRenderer renderer,PoseStack stack,SubmitNodeCollector nodes,int light,net.minecraft.world.entity.HumanoidArm arm) {
        if (Panels.VIEW_MODEL.enabled) Panels.VIEW_MODEL.arm(stack,arm);
    }
    @Patch(in="net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",method="renderMap")
    static void map(FirstPersonHandsAndItemsRenderer renderer,PoseStack stack) { if (Panels.VIEW_MODEL.enabled) Panels.VIEW_MODEL.map(stack); }
    @Patch(in="net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",method="submitArmWithItem",at=Patch.At.REPLACE,
            call="net.minecraft.client.renderer.item.ItemStackRenderState.submit")
    static void held(FirstPersonHandsAndItemsRenderer renderer,ItemStackRenderState item,PoseStack stack,SubmitNodeCollector nodes,int light,int overlay,int outline) {
        var own=Panels.HANDS_3D;
        if (own.hasSwing()) own.apply(renderer,item,stack,nodes,light);
        if (Panels.VIEW_MODEL.enabled) Panels.VIEW_MODEL.item(item,stack);
        item.submit(stack,nodes,light,overlay,outline);
    }

    /** The wheel belongs to the zoom while it is held. */
    @Patch(in="net.minecraft.client.MouseHandler",method="onScroll")
    static boolean scroll(MouseHandler handler,long window,double horizontal,double vertical) {
        return Zoom.scroll(vertical);
    }

    /** Freelook takes the movement of the mouse for the camera, Zoom makes it finer. */
    @Patch(in="net.minecraft.client.MouseHandler",method="turnPlayer",at=Patch.At.REPLACE,call="net.minecraft.client.player.LocalPlayer.turn")
    static void turn(MouseHandler handler,LocalPlayer player,double yaw,double pitch) {
        if (Freelook.turn(yaw,pitch)) return;
        float finer=Zoom.sensitivityScale();
        player.turn(yaw*finer,pitch*finer);
    }

    /** The name of the game, where the tag of glass takes its place. */
    @Patch(in="net.minecraft.client.renderer.entity.player.AvatarRenderer",
           method="submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    static boolean hidePlayerNameTag(AvatarRenderer<?> renderer,AvatarRenderState state,PoseStack poses,
                                     SubmitNodeCollector collector,CameraRenderState camera) {
        // No name floats in a film.
        if (KillDuel.alone()) return true;
        var self=Minecraft.getInstance().player;
        if (Emotes.front() && self!=null && state.id==self.getId()) return true;
        if (NameTagHud.effective() && NameTagHud.hidesVanilla(state)) return true;
        if (Panels.NAME_PROTECT.enabled) Panels.NAME_PROTECT.entity(state);
        return false;
    }
    @Patch(in="net.minecraft.client.model.HumanoidModel",
           method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V")
    static void emotePoseHead(HumanoidModel<?> model,HumanoidRenderState state) {
        Emotes.poseState(state);
    }
    @Patch(in="net.minecraft.client.model.HumanoidModel",
           method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
           at=Patch.At.RETURN)
    static void emotePose(HumanoidModel<?> model) {
        Emotes.poseModel(model);
    }

    @Patch(in="net.minecraft.client.renderer.entity.EntityRenderer",
           method="submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V")
    static boolean hideStandLabel(EntityRenderer<?,?> renderer,EntityRenderState state,PoseStack poses,
                                  SubmitNodeCollector collector,CameraRenderState camera,int offset) {
        if (KillDuel.alone()) return true;
        if (NameTagHud.effective() && state instanceof ArmorStandRenderState && state.isInvisible && NameTagHud.duplicate(state,state.nameTag)) return true;
        if (Panels.NAME_PROTECT.enabled) Panels.NAME_PROTECT.entity(state);
        return false;
    }

    @Patch(in="net.minecraft.client.gui.components.PlayerTabOverlay",method="getNameForDisplay",at=Patch.At.RETURN)
    static Component tabName(PlayerTabOverlay tab,Component result) {
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.TAB,result):result;
    }

    @Patch(in="net.minecraft.client.gui.components.PlayerTabOverlay",method="extractRenderState",at=Patch.At.REPLACE,call="net.minecraft.client.gui.Font.split")
    static List<FormattedCharSequence> tabLines(PlayerTabOverlay tab,Font font,FormattedText text,int width) {
        return font.split(Panels.NAME_PROTECT.enabled && text instanceof Component own?Panels.NAME_PROTECT.mask(NameProtect.TAB,own):text,width);
    }
    /** The lines of the scoreboard and its title. */
    @Patch(in="net.minecraft.client.gui.Hud",method="lambda$displayScoreboardSidebar$1",at=Patch.At.REPLACE,call="net.minecraft.world.scores.PlayerTeam.formatNameForTeam")
    static MutableComponent scoreboardLine(net.minecraft.client.gui.Hud hud,Team team,Component name) {
        var line=PlayerTeam.formatNameForTeam(team,name);
        return Panels.NAME_PROTECT.enabled && Panels.NAME_PROTECT.mask(NameProtect.HUD,line) instanceof MutableComponent other?other:line;
    }
    @Patch(in="net.minecraft.client.gui.Hud",method="displayScoreboardSidebar",at=Patch.At.REPLACE,call="net.minecraft.world.scores.Objective.getDisplayName")
    static Component scoreboardTitle(net.minecraft.client.gui.Hud hud,Objective objective) {
        var title=objective.getDisplayName();
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.HUD,title):title;
    }
    /** The large words in the middle and the line above the hotbar. */
    @Patch(in="net.minecraft.client.gui.Hud",method="extractTitle",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.textWithBackdrop")
    static void title(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,Font font,Component text,int x,int y,int width,int color) {
        words(graphics,font,text,x,y,width,color);
    }
    @Patch(in="net.minecraft.client.gui.Hud",method="extractOverlayMessage",at=Patch.At.REPLACE,call="net.minecraft.client.gui.GuiGraphicsExtractor.textWithBackdrop")
    static void actionBar(net.minecraft.client.gui.Hud hud,GuiGraphicsExtractor graphics,Font font,Component text,int x,int y,int width,int color) {
        words(graphics,font,text,x,y,width,color);
    }
    private static void words(GuiGraphicsExtractor graphics,Font font,Component text,int x,int y,int width,int color) {
        var shown=Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.HUD,text):text;
        if (shown!=text) {
            // Another name has another width, and the line stays in the middle.
            int wide=font.width(shown);
            x+=(width-wide)/2;
            width=wide;
        }
        graphics.textWithBackdrop(font,shown,x,y,width,color);
    }
    @Patch(in="net.minecraft.client.gui.components.BossHealthOverlay",method="extractRenderState",at=Patch.At.REPLACE,call="net.minecraft.client.gui.components.LerpingBossEvent.getName")
    static Component bossName(BossHealthOverlay bars,LerpingBossEvent boss) {
        var name=boss.getName();
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.HUD,name):name;
    }
    @Patch(in="net.minecraft.client.gui.screens.DeathScreen",method="visitText",at=Patch.At.REPLACE,call="net.minecraft.client.gui.ActiveTextCollector.accept")
    static void deathText(DeathScreen screen,ActiveTextCollector out,TextAlignment side,int x,int y,Component text) {
        out.accept(side,x,y,Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.HUD,text):text);
    }
    /** Texts that float in the world, many servers use them for names. */
    @Patch(in="net.minecraft.client.renderer.entity.DisplayRenderer$TextDisplayRenderer",
           method="extractRenderState(Lnet/minecraft/world/entity/Display$TextDisplay;Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;F)V",
           at=Patch.At.REPLACE,call="net.minecraft.world.entity.Display$TextDisplay.cacheDisplay")
    static Display.TextDisplay.CachedInfo displayText(Object renderer,Display.TextDisplay display,Display.TextDisplay.LineSplitter splitter) {
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.label(display,splitter):display.cacheDisplay(splitter);
    }
    private static final String CHAT_DRAW="extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V";
    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method=CHAT_DRAW)
    static void beginChat(ChatComponent chat,GuiGraphicsExtractor g) {
        if (Panels.CHAT_ENHANCER.glassEnabled()) Panels.CHAT_ENHANCER.glass.begin(g);
    }

    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method="lambda$extractRenderState$1")
    static boolean messageBackground(int base,int height,Object access,int width,float opacity,GuiMessage.Line line,int row,float fade) {
        return Panels.CHAT_ENHANCER.glassEnabled() && Panels.CHAT_ENHANCER.glass.line(base,height,width,opacity,line,row,fade);
    }

    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method="extractRenderState",at=Patch.At.AFTER,
           call="net.minecraft.client.gui.components.ChatComponent.forEachLine",index=0)
    static void messageSheet() {
        if (Panels.CHAT_ENHANCER.glassEnabled()) Panels.CHAT_ENHANCER.glass.finish();
    }

    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method=CHAT_DRAW,at=Patch.At.RETURN)
    static void endChat() { Panels.CHAT_ENHANCER.glass.clear(); }

    @Patch(in="net.minecraft.client.gui.screens.ChatScreen",method="extractRenderState",at=Patch.At.REPLACE,
           call="net.minecraft.client.gui.GuiGraphicsExtractor.fill(IIIII)V")
    static void chatInput(net.minecraft.client.gui.screens.ChatScreen screen,GuiGraphicsExtractor g,int left,int top,int right,int bottom,int color) {
        var panel=Panels.CHAT_ENHANCER;
        if (!panel.glassEnabled()) { g.fill(left,top,right,bottom,color); return; }
        ChatGlass.sheet(g,left,top-3,right-left,bottom-top+4,panel.radius(),Math.min(1,(color>>>24)/127.));
    }

    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method="logChatMessage")
    static void chatArrival(ChatComponent chat,GuiMessage message) {
        if (Panels.CHAT_ENHANCER.effective()) Panels.CHAT_ENHANCER.arrived(message);
    }

    @Patch(in="net.minecraft.client.multiplayer.chat.GuiMessage$Line",method="content",at=Patch.At.RETURN)
    static FormattedCharSequence chatLetters(GuiMessage.Line line,FormattedCharSequence content) {
        return Panels.CHAT_ENHANCER.effective()?Panels.CHAT_ENHANCER.reveal(content):content;
    }

    @Patch(in="net.minecraft.client.gui.screens.ChatScreen",method="keyPressed")
    static Object searchChat(net.minecraft.client.gui.screens.ChatScreen screen,net.minecraft.client.input.KeyEvent key) {
        if (!Panels.CHAT_ENHANCER.effective() || key.key()!=com.mojang.blaze3d.platform.InputConstants.KEY_F
                || !key.hasControlDownWithQuirk()) return null;
        Minecraft.getInstance().gui.setScreen(new ChatHistory(screen));
        return Boolean.TRUE;
    }

    @Patch(in="net.minecraft.client.gui.components.ChatComponent",method="addMessageToDisplayQueue",at=Patch.At.REPLACE,
           call="net.minecraft.client.multiplayer.chat.GuiMessage.splitLines")
    static List<FormattedCharSequence> chatLines(ChatComponent chat,GuiMessage message,Font font,int width) {
        if (Panels.CHAT_ENHANCER.effective()) return Panels.CHAT_ENHANCER.split(message,font,width);
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.chatLines(message,font,width):message.splitLines(font,width);
    }

    @Patch(in="net.minecraft.client.renderer.entity.DisplayRenderer$TextDisplayRenderer",
           method="submitInner(Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V")
    static boolean hideDisplayLabel(Object renderer,TextDisplayEntityRenderState state,PoseStack poses,
                                    SubmitNodeCollector collector,int light,float partial) {
        if (!NameTagHud.effective()) return false;
        return state.textRenderState!=null && NameTagHud.duplicate(state,state.textRenderState.text());
    }

    /** Freelook has its own angles for the camera. */
    @Patch(in="net.minecraft.client.Camera",method="alignWithEntity",at=Patch.At.REPLACE,call="net.minecraft.client.Camera.setRotation")
    static void cameraRotation(Camera self,Camera target,float yaw,float pitch) {
        if (Freelook.active()) {
            yaw=Freelook.yaw(yaw);
            pitch=Freelook.pitch(pitch);
        }
        try {
            if (Emotes.playing() && !Emotes.front()) {
                Emotes.frame();
                yaw+=Emotes.yaw();
                pitch=Math.clamp(pitch+Emotes.pitch(),-90f,90f);
            }
            SET_ROTATION.invokeExact(target,yaw,pitch);
        } catch (Throwable e) {
            throw new IllegalStateException("Camera.setRotation failed",e);
        }
    }
    @Patch(in="net.minecraft.client.Camera",method="alignWithEntity",at=Patch.At.RETURN)
    static void emoteCamera(Camera camera) {
        Emotes.applyCamera(camera);
    }

    /** Auto Sprint holds the key after the game has read all of them. */
    @Patch(in="net.minecraft.client.player.KeyboardInput",method="tick",at=Patch.At.RETURN)
    static void input(KeyboardInput input) {
        if (Panels.AUTO_SPRINT.effective()) Panels.AUTO_SPRINT.press(input);
    }

    @Patch(in="net.minecraft.client.multiplayer.ClientPacketListener",method="handlePongResponse")
    static void pingResponse(ClientPacketListener connection,ClientboundPongResponsePacket packet) {
        if (!WatermarkPing.active()) return;
        WatermarkPing.pong(connection,packet.time(),net.minecraft.util.Util.getMillis());
    }

    @Patch(in="net.minecraft.client.multiplayer.ClientPacketListener",method="handleEntityEvent")
    static void combatEvent(ClientPacketListener connection,ClientboundEntityEventPacket packet) {
        if (!CombatTarget.enabled() && !HudSettings.enabled()) return;
        // HEAD can run on the network thread before vanilla queues the packet for the client.
        var mc=Minecraft.getInstance();
        if (mc.isSameThread() && connection==mc.getConnection()) {
            CombatTarget.event(packet);
            EnemyEvents.event(packet);
        }
    }

    @Patch(in="net.minecraft.client.multiplayer.ClientPacketListener",method="handleSetEntityData",at=Patch.At.RETURN)
    static void combatHealth(ClientPacketListener connection) {
        if (!CombatTarget.enabled()) return;
        CombatTarget.captureDeaths();
    }

    /** PvP Save asks once more before a command or a button takes the player out of a fight. */
    @Patch(in="net.minecraft.client.multiplayer.ClientPacketListener",method="sendCommand")
    static boolean command(ClientPacketListener connection,String line) {
        return Panels.PVP_SAVE.effective() && Panels.PVP_SAVE.command(line);
    }
    @Patch(in="net.minecraft.client.Minecraft",method="disconnectFromWorld")
    static boolean leave(Minecraft game,Component reason) {
        return Panels.PVP_SAVE.effective() && Panels.PVP_SAVE.leaving();
    }

    /** Under a shader pack the players of an Execution are drawn by the pack, see IrisPatches.shadows for the other half. */
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="submitEntities")
    static void scenes(LevelRenderer renderer,com.mojang.blaze3d.vertex.PoseStack at,net.minecraft.client.renderer.state.level.LevelRenderState state,net.minecraft.client.renderer.SubmitNodeCollector nodes) {
        if (Panels.EXECUTION.alive() && WorldShader.paints()) Panels.EXECUTION.give(at,state.cameraRenderState.pos,nodes,false);
    }

    /** New sections of the world come in with a motion, see ChunkAnimator. */
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="extractSectionDrawGroups",at=Patch.At.REPLACE,
            call="net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection.getVisibility")
    static float sectionVisibility(LevelRenderer renderer,SectionRenderDispatcher.RenderSection section,long now,long fade) {
        return ChunkAnimator.visibility(section,now,fade);
    }
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="isSectionCompiledAndVisible",at=Patch.At.REPLACE,maybe=true,
            call="net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection.getVisibility")
    static float sectionReady(LevelRenderer renderer,SectionRenderDispatcher.RenderSection section,long now,long fade) {
        return ChunkAnimator.ready(section,now,fade);
    }
    @Patch(in="net.minecraft.client.renderer.chunk.ChunkSectionLayer",method="pipeline",at=Patch.At.RETURN)
    static RenderPipeline sectionPipeline(ChunkSectionLayer layer,RenderPipeline own) {
        return Panels.CHUNK_ANIMATOR.enabled?ChunkAnimator.pipeline(own):own;
    }
    @Patch(in="net.minecraft.client.renderer.chunk.ChunkSectionsToRender",method="renderOit",at=Patch.At.REPLACE,
            call="net.minecraft.client.renderer.oit.OitPipelineSet.getPipeline")
    static RenderPipeline sectionPipeline(ChunkSectionsToRender sections,OitPipelineSet set,OitStage stage) {
        var own=set.getPipeline(stage);
        return Panels.CHUNK_ANIMATOR.enabled?ChunkAnimator.pipeline(own):own;
    }

    /** What the server writes into the chat. */
    @Patch(in="net.minecraft.client.multiplayer.chat.ChatListener",method="handleSystemMessage")
    static void message(ChatListener chat,Component text,boolean remote) {
        Panels.message(text);
    }

    /** The button of Quick Report. */
    @Patch(in="net.minecraft.client.gui.screens.DeathScreen",method="extractRenderState")
    static void deathScreen(DeathScreen screen,GuiGraphicsExtractor graphics,int x,int y,float delta) {
        if (Panels.QUICK_REPORT.effective()) Panels.QUICK_REPORT.draw(screen,graphics,x,y);
    }
    @Patch(in="net.minecraft.client.gui.screens.DeathScreen",method="mouseClicked")
    static Object deathClick(DeathScreen screen,MouseButtonEvent event,boolean twice) {
        return Panels.QUICK_REPORT.effective() && Panels.QUICK_REPORT.click(screen,event.x(),event.y())?Boolean.TRUE:null;
    }

    /** Hide the vanilla cape on the local player while a custom Studio cape is enabled. */
    @Patch(in="net.minecraft.client.renderer.entity.layers.CapeLayer",
           method="submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V")
    static boolean cape(Object layer,PoseStack poses,SubmitNodeCollector collector,int light,AvatarRenderState state,float yRot,float xRot) {
        return Capes.hidesVanilla(state);
    }

    /** Levels as digits and the color of chosen enchantments. */
    @Patch(in="net.minecraft.world.item.enchantment.Enchantment",method="getFullname",at=Patch.At.RETURN)
    static Component enchantmentName(Component result) {
        return EnchantHelper.format(result);
    }

    /** A friend comes into the own world: only the player whom the owner has approved, and only through that one connection. */
    @Patch(in="net.minecraft.server.network.ServerLoginPacketListenerImpl",method="handleHello")
    static boolean guest(ServerLoginPacketListenerImpl login,ServerboundHelloPacket hello) {
        return Worlds.refuses(login,hello);
    }
    @Patch(in="net.minecraft.server.network.ServerLoginPacketListenerImpl",method="handleHello",at=Patch.At.REPLACE,
            call="net.minecraft.server.MinecraftServer.usesAuthentication")
    static boolean guestLicence(ServerLoginPacketListenerImpl login,MinecraftServer server) {
        return Worlds.authenticates(login,server);
    }

    /** In-game local/offline account switcher without mutating Minecraft.user. */
    @Patch(in="net.minecraft.client.Minecraft",method="getUser",at=Patch.At.RETURN)
    static net.minecraft.client.User currentUser(Minecraft game,net.minecraft.client.User own) {
        return AccountSwitcher.resolve(own);
    }

    /** The game with less work for the same picture, see Lean. */
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="render")
    static void leanFrame() { Lean.frame(); }
    @Patch(in="net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group",method="getOrAddDraw")
    static Object leanDraw(Object group,net.minecraft.client.renderer.rendertype.RenderType type) { return Lean.draw(group,type); }
    @Patch(in="net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group",method="getOrAddDraw",at=Patch.At.RETURN)
    static void leanDrawn(Object group,Object draw) { Lean.drawn(draw); }
    @Patch(in="com.mojang.renderpearl.backend.opengl.GlCommandEncoder",method="submitRenderPass",at=Patch.At.REPLACE,
            call="com.mojang.renderpearl.backend.opengl.GlStateManager._glBindFramebuffer")
    static void leanUnbind(Object encoder,int target,int id) { Lean.unbind(target,id); }
    @Patch(in="com.mojang.renderpearl.backend.opengl.GlCommandEncoder",method="createRenderPass")
    static void leanPass(Object encoder,com.mojang.renderpearl.api.commands.RenderPassDescriptor next) { Lean.pass(next); }
    @Patch(in="com.mojang.renderpearl.backend.opengl.GlCommandEncoder",method="createRenderPass",at=Patch.At.RETURN)
    static void leanPasses() { Lean.passes(); }
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="render")
    static void leanWorld() { Lean.world(true); }
    @Patch(in="net.minecraft.client.renderer.LevelRenderer",method="render",at=Patch.At.RETURN)
    static void leanWorldEnd() { Lean.world(false); }
    @Patch(in="net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer",method="prepareGroup")
    static void leanGroup(Object renderer,net.minecraft.client.renderer.feature.FeatureFrameContext context,java.util.List<?> all,boolean strict) { Lean.strict(strict); }
    @Patch(in="net.minecraft.client.renderer.feature.ItemFeatureRenderer",method="buildGroup(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V")
    static boolean leanItems(net.minecraft.client.renderer.feature.ItemFeatureRenderer renderer,net.minecraft.client.renderer.feature.FeatureFrameContext context,java.util.List<net.minecraft.client.renderer.feature.ItemFeatureRenderer.Submit> all) { return Lean.items(renderer,all); }
    @Patch(in="net.minecraft.client.renderer.feature.ItemFeatureRenderer",method="prepareMainSubmit")
    static boolean leanItem(net.minecraft.client.renderer.feature.ItemFeatureRenderer renderer,net.minecraft.client.renderer.feature.ItemFeatureRenderer.Submit one) { return Lean.item(renderer,one); }
    @Patch(in="com.mojang.renderpearl.frontend.shaders.PipelineBuilder",method="generateBackendCreateInfo",at=Patch.At.REPLACE,call="com.mojang.renderpearl.frontend.shaders.GlslCompiler.compileToSpv")
    static com.mojang.renderpearl.backend.api.SpvModule shaderStore(Object builder,com.mojang.renderpearl.frontend.shaders.GlslCompiler compiler,String name,String code,com.mojang.renderpearl.api.pipeline.ShaderType type,net.minecraft.client.renderer.ShaderDefines defines,com.mojang.renderpearl.api.pipeline.ShaderSource source) throws com.mojang.renderpearl.util.ShaderCompileException { return ShaderStore.compile(compiler,name,code,type,defines,source); }
    private static final String VULKAN="com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder";
    @Patch(in=VULKAN,method="createRenderPass")
    static Object leanBegin(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder,com.mojang.renderpearl.api.commands.RenderPassDescriptor next) { return LeanVulkan.begin(encoder,next); }
    @Patch(in=VULKAN,method="submitRenderPass")
    static boolean leanEnd(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder) { return LeanVulkan.end(encoder); }
    @Patch(in=VULKAN,method="commandBuffer")
    static void leanOther(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder) { LeanVulkan.flush(); }
    @Patch(in=VULKAN,method="endCommandBuffer")
    static void leanLast(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder) { LeanVulkan.flush(); }
    @Patch(in=VULKAN,method="clearDepthTexture")
    static boolean leanDepth(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder,com.mojang.renderpearl.api.textures.GpuTexture depth,double to) { return LeanVulkan.clearDepth(encoder,depth,to); }
    @Patch(in=VULKAN,method="awaitSubmitCompletion")
    static Object leanFinished(com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder encoder,long index,long wait) { return LeanVulkan.finished(encoder,index,wait); }
    @Patch(in="com.mojang.renderpearl.backend.opengl.GlCommandEncoder",method="clearDepthTexture")
    static boolean leanClearDepth(Object encoder,com.mojang.renderpearl.api.textures.GpuTexture depth,double to) { return Lean.clearDepth(encoder,depth,to); }
    @Patch(in="com.mojang.renderpearl.backend.opengl.GlCommandEncoder",
            method="clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V")
    static boolean leanClear(Object encoder,com.mojang.renderpearl.api.textures.GpuTexture color,org.joml.Vector4fc to,com.mojang.renderpearl.api.textures.GpuTexture depth,double far) { return Lean.clear(encoder,color,to,depth,far); }
    @Patch(in="net.minecraft.client.renderer.GameRenderer",method="render",at=Patch.At.REPLACE,
            call="com.mojang.renderpearl.api.commands.CommandEncoder.clearColorAndDepthTextures")
    static void leanFirst(net.minecraft.client.renderer.GameRenderer game,com.mojang.renderpearl.api.commands.CommandEncoder encoder,com.mojang.renderpearl.api.textures.GpuTexture color,org.joml.Vector4fc to,com.mojang.renderpearl.api.textures.GpuTexture depth,double far) { Lean.first(game,encoder,color,to,depth,far); }
}
