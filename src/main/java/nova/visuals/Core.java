package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import nova.boot.Hooks;
import org.joml.Matrix4f;
import org.joml.Vector4fc;

/** The mod behind the hooks. An update brings a new Core with its own classes, and this one gives everything back. */
public final class Core implements Hooks {
    /** Lives as long as this version. Created with the first frame of a world. */
    private static final class World {
        final PlayerTrails trails=new PlayerTrails();
        final PlayerAuras auras=new PlayerAuras();
        final JumpPulseRenderer pulses=new JumpPulseRenderer();
        final AtmosphericFog fog=new AtmosphericFog();
    }
    private World world;
    private final OutlineFade outline=new OutlineFade();
    private final JumpWatch jumps=new JumpWatch();
    private final GearItems gear=new GearItems();
    private ChatLayouts layouts;

    private World world() {
        if (world==null) world=new World();
        return world;
    }

    @Override public void start(Minecraft game) {
        MenuTextures.warmUp(game);
        UiSounds.warmUp();
        EmoteAudio.warmUp();
        Workers.FILES.execute(()->{
            Weaver.weave(Patches.class,true);
            Weaver.connect();
        });
    }
    @Override public void tick(Minecraft game) {
        if (Loading.holds()) return;
        PracticeArena.tick(game);
        PvpArena.tick(game);
        FakePlayer.tick(game);
        Zoom.tick(game);
        Freelook.tick(game);
        EmoteWheel.tick(game);
        Emotes.tick(game);
        Updater.tick(game);
        Friends.tick();
        FriendLooks.tick(game);
        Worlds.tick(game);
        TimeWeather.tick(game);
        WatermarkPing.tick(game);
        HomePage.Speed.sample(game.getFps());
        Panels.tick(game);
        Joining.tick(game);
    }
    @Override public void stop(Minecraft game) {
        Friends.close();
        if (game.gui!=null && game.gui.screen() instanceof NovaScreen menu) menu.saveSession();
        SettingsFile.flush();
    }
    @Override public boolean key(long window,int action,KeyEvent event) {
        if (Minecraft.getInstance().gui!=null && Minecraft.getInstance().gui.screen() instanceof NovaScreen menu) menu.walk.event(action,event);
        return KnockHud.key(action,event) || UpdateCard.key(window,action,event) || MenuKey.handle(window,action,event)
                || Hands.key(window,action,event) || Minimap.key(window,action,event)
                || Zoom.key(window,action,event) || Freelook.key(window,action,event) || Panels.key(window,action,event)
                || EmoteWheel.key(action,event);
    }
    @Override public boolean wantsGpuTime(Minecraft game) { return game.gui.screen() instanceof NovaScreen; }
    @Override public void gpuTime(Minecraft game,long nanos) {
        if (game.gui.screen() instanceof NovaScreen menu) menu.gpuSample(nanos);
    }

    @Override public List<RenderPipeline> pipelines(RenderPipeline.Snippet gui) {
        Loading.begin();
        TrackerPipelines.init(gui);
        var all=new ArrayList<>(List.of(NebulaSky.PIPELINE,NebulaSky.POLAR,NebulaSky.FIELD,NebulaSky.PIPELINE_BEHIND,NebulaSky.POLAR_BEHIND,
                AmbientParticles.PIPELINE,AtmosphericFog.PIPELINE,PlayerTrails.PIPELINE,PlayerTrails.MODELS,
                PlayerAuras.PIPELINE,PlayerAuras.SHARDS,PlayerAuras.LIGHTS,PlayerAuras.BATS,PlayerAuras.BATS_DEPTH,PlayerAuras.BATS_GLOW,
                ConstellationRenderer.PIPELINE,ConstellationRenderer.LIGHT_PIPELINE,
                TargetCover.MASK,TargetCover.COLOR,TargetRenderer.PIPELINE,TargetRenderer.LIGHTS,TargetScan.PIPELINE,TargetScan.PREVIEW,MotionBlur.CAPTURE,MotionBlur.PIPELINE,ZoneOverlay.PIPELINE,ChorusZone.PIPELINE,MiniWorld.PIPELINE,MiniWorld.PLAYER,LanguageCard.PIPELINE,LetterStorm.PIPELINE,ShaderPage.Pipeline.PAGE,ShaderLab.SHRINK,ShaderLab.LAY,HandStage.PIPELINE,Emotes.PIPELINE,Emotes.WORLD_SOLID,Emotes.WORLD_FX,Emotes.CAGE_WORLD,EmoteWheel.PIPELINE,Graffiti.PIPELINE,HandHighlight.BLUR,HandHighlight.PIPELINE,Prediction.SHOWN,Prediction.HIDDEN,CustomHitbox.PIPELINE,
                ShatterRenderer.CRACKS,ShatterRenderer.PIECES,ShatterRenderer.LENS,ShatterRenderer.INFALL,ShatterRenderer.AIR,ShatterRenderer.LIGHTS,
                WingRenderer.PIPELINE,WingRenderer.PREVIEW,WingRenderer.DEMON,WingRenderer.DEMON_PREVIEW,WingHalo.BLUR,WingHalo.STAGE,WingHalo.WORLD,
                CapeRenderer.PIPELINE,CapeRenderer.PREVIEW,
                StudioRenderer.ROOM,StudioRenderer.AVATAR,StudioRenderer.STARS,StudioRenderer.FADE,TrackerPipelines.studio,
                PearlRenderer.SHOWN,PearlRenderer.HIDDEN,PearlRenderer.LIGHTS,PearlMap.PIPELINE,
                JumpPulseRenderer.PIPELINE,BlockOutline.FILL,BlockOutline.PREVIEW,
                EffectPreviews.AVATAR,Hands.PIPELINE,HandLayer.RESOLVE,
                TrackerPipelines.capture,TrackerPipelines.blur,TrackerPipelines.glass,TrackerPipelines.merged,TrackerPipelines.arrows,
                TrackerPipelines.menuGlass,TrackerPipelines.window,Minimap.TERRAIN,Minimap.MARKER,TrackerPipelines.minimap,
                TrackerPipelines.grid,TrackerPipelines.tile,TrackerPipelines.potion,TrackerPipelines.text,TrackerPipelines.trailPreview,WorldLyrics.PIPELINE,SkyTile.PIPELINE,IconLayer.PIPELINE,TitleMark.PIPELINE,Loading.PIPELINE,HomePage.Pipeline.CARDS,FriendsPage.Pipeline.CARDS,LobbyStage.BODY,LobbyScene.SOLID,LobbyScene.GLOW,LobbyScene.SNOW,GlassAbove.PIPELINE,TitleStage.CLOUDS,TitleStage.SKY,WinterScene.SOLID,WinterScene.GLOW,WinterScene.AIR,WinterScene.CRACKS,WinterScene.FRAME,BeachScene.CLOUDS,WinterScene.CAST,LobbyScene.CAST,SceneLight.FAR,SceneLight.BOUNCE,SceneLight.BOUNCE_LIGHT,SceneLight.BOUNCE_AIR,SceneLight.TILES,SceneLight.BESIDE,SceneLight.ABOVE,SceneLight.CORNERS,SceneLight.JOIN,SceneLight.CALM,SceneLight.WIDE,SceneLight.WIDER,SceneLight.WIDEST,SceneLight.MIST,SceneLight.FLARE,SceneLight.FROST,SceneLight.FROST_SIDE,SceneLight.LESS,SceneLight.MORE,SceneLight.POUR,LobbyStage.SUNNY,LobbyStage.SUNSET,
                TrackerPipelines.face,TrackerPipelines.health,TrackerPipelines.gear));
        for (var p:List.of(BeachScene.TITLE,BeachScene.BAY)) all.addAll(List.of(p.solid,p.glow,p.air,p.cast));
        for (var p:List.of(SpaceScene.TITLE,SpaceScene.CAMP,SpaceScene.MIRAGE)) all.addAll(List.of(p.solid,p.glow,p.air,p.galaxy,p.deep,p.cast));
        all.addAll(WeatherStage.ALL);
        all.addAll(ExecutionStage.ALL);
        all.addAll(SukunaStage.ALL);
        all.addAll(RasenganStage.ALL);
        all.addAll(ChidoriStage.ALL);
        all.addAll(HollowStage.ALL);
        all.addAll(KillStage.ALL);
        all.addAll(EmoteStage.ALL);
        TotemStage.register();
        HubStage.register();
        all.addAll(HallStage.ALL);
        all.addAll(ChunkAnimator.Pipelines.OURS.values());
        return all;
    }
    @Override public String shader(Identifier id,ShaderType type) { return ShaderFiles.source(id,type); }

    @Override public void extract(ClientLevel level,LevelRenderState state) {
        NebulaSky.prepare(state);
        FogTerrain.capture(level,state);
    }
    @Override public void projection(Matrix4f projection) {
        ShatterRenderer.projection(projection);
        PearlRenderer.projection(projection);
        HudSpace.projection(projection);
        TargetEsp.projection(projection);
        ZoneOverlay.projection(projection);
    }
    // ---- A world that a pack of shaders draws ----
    /** At the end such a pack puts its own picture over everything. Ours comes after that then, on the depth of the same world. */
    private boolean after,ended;
    private LevelRenderState seen;
    private SubmitNodeStorage lines;
    private boolean lined;
    /** The picture of the pack is there, see IrisPatches. */
    void painted() {
        if (!after) return;
        after=false;
        var target=Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (Panels.EXECUTION.alive()) Panels.EXECUTION.measure(target);
        if (Panels.ATMOSPHERE.alive()) {
            Panels.ATMOSPHERE.measure(target);
            Panels.ATMOSPHERE.cover(target);
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova world over a pack",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            behindTerrain(pass);
            solid(seen,pass);
            translucent(seen,pass);
        }
        surfaces(seen,target);
        effects(seen,target);
        if (Minecraft.getInstance().gameRenderer.useImprovedTransparency()) {
            TargetRenderer.draw(target);
            films(target);
        }
        if (ended) frameEnd();
    }
    /** The game is through with the world, but its depth is still there. Before that it does not lend its buffers for the lines. */
    void lines(CameraRenderState camera) {
        if (!lined) return;
        lined=false;
        var game=Minecraft.getInstance().gameRenderer;
        var target=game.mainRenderTarget();
        var view=RenderSystem.getModelViewStack().pushMatrix();
        view.mul(camera.viewRotationMatrix);
        try (var frame=game.featureRenderDispatcher().prepareFrame(lines);
             var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova outline over a pack",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass,frame);
        } finally { view.popMatrix(); }
    }
    @Override public void frame(LevelRenderState state) {
        after=WorldShader.paints();
        ended=false;
        seen=state;
        var world=world();
        EffectQuads.prepareWorld();
        world.trails.prepare(state);
        world.pulses.prepare(state);
        world.auras.prepare(state);
        CombatTarget.frame();
        if (Panels.EXECUTION.alive()) Panels.EXECUTION.frame(state);
        if (Panels.SUKUNA.alive()) Panels.SUKUNA.frame(state);
        if (Panels.RASENGAN.alive()) Panels.RASENGAN.frame(state);
        if (Panels.CHIDORI.alive()) Panels.CHIDORI.frame(state);
        if (Panels.HOLLOW.alive()) Panels.HOLLOW.frame(state);
        ConstellationRenderer.prepare(state);
        ShatterRenderer.prepare(state);
        PearlRenderer.prepare(state);
        WingRenderer.prepare(state);
        CapeRenderer.prepare(state);
        FriendLooks.frame(state);
        TargetEsp.prepare(state);
        if (Panels.ATMOSPHERE.alive()) Panels.ATMOSPHERE.frame(state);
        Seasons.frame(after?Panels.ATMOSPHERE.running():null,Panels.ATMOSPHERE.dresses());
    }
    @Override public boolean sky(RenderTarget target,GpuBufferSlice fog,SkyRenderState state) {
        // The pack needs its own sky, for the light as well.
        return NebulaSky.render(target,fog,state) && !after;
    }
    @Override public void skyClosed() { NebulaSky.release(); }
    @Override public void behindTerrain(RenderPass pass) {
        if (after) return;
        if (Panels.ATMOSPHERE.alive()) Panels.ATMOSPHERE.ground(pass);
        NebulaSky.drawBehind(pass);
    }
    @Override public void solid(LevelRenderState state,RenderPass pass) {
        if (after) return;
        var world=world();
        WingRenderer.draw(pass);
        CapeRenderer.draw(pass);
        Emotes.drawWorldSolid(state,pass);
        FriendLooks.solid(pass);
        world.pulses.draw(state,pass);
        AmbientParticles.draw(state,pass);
        world.trails.draw(pass,true);
    }
    @Override public void translucent(LevelRenderState state,RenderPass pass) {
        if (after) return;
        world().trails.draw(pass,false);
        world().auras.draw(state,pass);
        FriendLooks.translucent(state,pass);
        ConstellationRenderer.defer();
        ShatterRenderer.defer();
        PearlRenderer.defer();
    }
    @Override public boolean delaysClouds(LevelRenderState state,RenderTarget target) { return !after && world().fog.active(state,target); }
    @Override public void surfaces(LevelRenderState state,RenderTarget target) {
        if (after) return;
        HudSpace.capture(state);
        TargetCover.depth(target,state.cameraRenderState.projectionMatrix);
        ConstellationRenderer.lightBlocks(state,target);
        world().auras.lightBlocks(state,target);
        WingRenderer.glow(state,target);
        FriendLooks.lightBlocks(state,target);
        PearlRenderer.lightBlocks(state,target);
        TargetEsp.lightBlocks(state,target);
        var fog=world().fog;
        if (fog.active(state,target)) fog.draw(state,target);
        if (Panels.ATMOSPHERE.alive()) Panels.ATMOSPHERE.air(state,target);
    }
    @Override public void effects(LevelRenderState state,RenderTarget target) {
        if (after) return;
        ShatterRenderer.drawDeferred(state,target);
        ConstellationRenderer.drawDeferred(state,target);
        PearlRenderer.drawDeferred(state,target);
        SpawnerZone.draw(state,target);
        BeaconRange.draw(state,target);
        if (Panels.ATMOSPHERE.alive()) Panels.ATMOSPHERE.falling(state,target);
        Panels.draw(state,target);
        Emotes.drawWorldFx(state,target);
        WorldLyrics.draw(state,target);
        if (Minecraft.getInstance().gameRenderer.useImprovedTransparency()) return;
        TargetRenderer.draw(target);
        films(target);
    }
    private static void films(RenderTarget target) {
        if (Panels.SUKUNA.enabled) Panels.SUKUNA.paint(target);
        if (Panels.RASENGAN.enabled) Panels.RASENGAN.paint(target);
        if (Panels.CHIDORI.enabled) Panels.CHIDORI.paint(target);
        if (Panels.HOLLOW.enabled) Panels.HOLLOW.paint(target);
    }
    @Override public void afterOit(LevelRenderState state,RenderTarget target) {
        if (after) return;
        world().trails.drawAfterOit(target);
        world().auras.drawAfterOit(state,target);
        FriendLooks.afterOit(state,target);
        ShatterRenderer.drawAfterOit(state,target);
        ConstellationRenderer.drawAfterOit(state,target);
        PearlRenderer.drawAfterOit(state,target);
        TargetRenderer.draw(target);
        films(target);
    }
    @Override public void frameEnd() {
        ended=true;
        if (after) return;
        world().trails.finish();
        FriendLooks.frameEnd();
        ConstellationRenderer.finishFrame();
        ShatterRenderer.finishFrame();
        PearlRenderer.finishFrame();
    }
    @Override public void worldClosed() {
        after=lined=false;
        WingRenderer.close();
        FriendLooks.close();
        if (world==null) return;
        world.trails.close();
        world.pulses.close();
        world.auras.close();
        world.fog.reset();
        ConstellationRenderer.close();
        ShatterRenderer.close();
        PearlRenderer.close();
        TargetEsp.close();
        CapeRenderer.close();
        MotionBlur.close();
        ShaderLab.worldClosed();
        SpawnerZone.close();
        BeaconRange.close();
        WorldLyrics.close();
        Panels.closed();
        Zoom.release();
        Freelook.release();
        FakePlayer.remove();
    }

    @Override public void terrain(int sectionX,int sectionZ) { TerrainChanges.changed(sectionX,sectionZ); }
    @Override public void outlineFade(PoseStack poses,SubmitNodeCollector collector,LevelRenderState state) {
        outline.fadeOut(poses,lines(collector),state);
    }
    @Override public boolean outline(LevelRenderState level,PoseStack poses,SubmitNodeCollector collector,RenderType type,
                                     BlockOutlineRenderState target,float width,boolean translucent) {
        return outline.draw(level,poses,lines(collector),type,target,width,translucent);
    }
    /** Under a pack the outline comes later as well. */
    private SubmitNodeCollector lines(SubmitNodeCollector own) {
        if (!after) return own;
        if (lines==null) lines=new SubmitNodeStorage();
        lined=true;
        return lines;
    }
    @Override public void added(Entity entity) { PearlRenderer.added(entity); EnemyEvents.added(entity); }
    @Override public void extracted(Entity entity,EntityRenderState state) {
        if (after && WorldShader.shadows()) return;
        ShatterRenderer.extracted(entity,state);
        TargetScan.extracted(entity,state);
        Emotes.extracted(entity,state);
        FriendLooks.extracted(entity,state);
    }
    @Override public boolean hides(Entity entity) { return ShatterRenderer.hides(entity) || Panels.EXECUTION.enabled && Panels.EXECUTION.hides(entity) || Panels.SUKUNA.enabled && Panels.SUKUNA.hides(entity) || Panels.RASENGAN.enabled && Panels.RASENGAN.hides(entity) || Panels.CHIDORI.enabled && Panels.CHIDORI.hides(entity) || Panels.HOLLOW.enabled && Panels.HOLLOW.hides(entity); }
    @Override public void model(LivingEntityRenderState state,EntityModel<?> model,PoseStack poses) {
        // A pack draws everything a second time for the shadows, seen from the sun.
        if (after && WorldShader.shadows()) return;
        ShatterRenderer.capture(state,model,poses.last().pose());

        WingRenderer.capture(state,model,poses);
        CapeRenderer.capture(state,model,poses);
        Emotes.capture(state,model,poses);
        FriendLooks.capture(state,model,poses);
    }
    @Override public void damage(ClientboundDamageEventPacket packet) {
        EnemyTracker.damage(packet);
        CombatTarget.damage(packet);
        Panels.damaged(packet);
    }
    @Override public boolean attack(Player attacker,Entity target) {
        MaceHelper.onAttack(attacker,target);
        Panels.attacked(attacker,target);
        return PracticeArena.hit(attacker,target) || FakePlayer.hit(attacker,target);
    }
    @Override public void jumped(LocalPlayer player) { jumps.jumped(player); }
    @Override public void moved(LocalPlayer player) { jumps.moved(player); }

    @Override public Matrix4f handPose(PoseStack stack,int light,float equip,float swing,HumanoidArm arm,PlayerRenderState player) {
        return Hands.pose(stack,light,equip,swing,arm,player);
    }
    @Override public Matrix4f supportPose() { return Hands.supportPose(); }
    @Override public boolean itemTransform(PoseStack stack,HumanoidArm arm,float equip) {
        if (!HandsPanel.affectsItems() || !HandsPanel.hasItemTransform()) return false;
        HandsPanel.applyItemTransform(stack,arm,equip);
        return true;
    }
    @Override public boolean swingArm(float swingProgress,PoseStack stack,int direction,HumanoidArm arm) {
        if (Panels.HANDS_3D.hasSwing()) {
            Panels.HANDS_3D.swing(swingProgress,arm);
            return true;
        }
        if (HandsPanel.affectsItems() && HandsPanel.hasCustomSwing()) {
            HandsPanel.applyCustomSwing(swingProgress,stack,direction,arm);
            return true;
        }
        return false;
    }
    @Override public RenderPass handLayer(CommandEncoder encoder,Supplier<String> name,GpuTextureView color,
                                          Optional<Vector4fc> clear,GpuTextureView depth,OptionalDouble depthClear) {
        return HandLayer.begin(encoder,name,color,clear,depth,depthClear);
    }
    @Override public void hand(RenderPass pass) {
        if (!Emotes.playing() || !Emotes.hidesHands()) Hands.renderHand(pass);
        if (Emotes.playing()) Emotes.draw(pass);
    }
    @Override public void handsDone() { HandLayer.resolve(); }

    @Override public void hud(GuiGraphicsExtractor graphics,DeltaTracker delta) {
        if (Emotes.hidesHud()) return;
        PlayerArrows.render(graphics,delta);
        NameTagHud.render(graphics,delta);
        MediaHud.advance(graphics.guiWidth(),graphics.guiHeight());
        HudLinks.follow(graphics.guiWidth(),graphics.guiHeight());
        HudMerge.begin(graphics.guiWidth(),graphics.guiHeight());
        Minimap.render(graphics);
        InventoryHud.render(graphics);
        ArmorHud.render(graphics);
        if (!TargetCover.active()) EnemyHud.render(graphics);
        PotionHud.render(graphics);
        WatermarkHud.render(graphics);
        MediaHud.render(graphics);
        HudTag.begin();
        MaceHelper.render(graphics);
        Panels.render(graphics,delta);
        HudText.rest();
        // The menu blurs the HUD, so there the notifications go above it. See overlay.
        if (!(Minecraft.getInstance().gui.screen() instanceof NovaScreen)) NotificationsHud.render(graphics);
    }
    @Override public boolean crosshair(GuiGraphicsExtractor graphics) {
        if (KillDuel.films()) return true;
        if (Emotes.front()) return true;
        if (!CrosshairHud.enabled) return false;
        CrosshairHud.render(graphics);
        return true;
    }
    @Override public int hotbarSelectionX(int x,int slot) {
        return SmoothUi.hotbarActive()?SmoothUi.smoothHotbarX(x-slot*20,slot):x;
    }
    @Override public void chatMessage() { SmoothUi.onChatMessage(); }
    @Override public float chatOffsetY() { return SmoothUi.chatOffsetY(); }
    @Override public boolean overrideTime() { return TimeWeather.overrideTime(); }
    @Override public long targetTicks() { return TimeWeather.targetTicks(); }
    @Override public boolean overrideWeather() { return TimeWeather.overrideWeather(); }
    @Override public float rainLevel() { return TimeWeather.rainLevel(); }
    @Override public float thunderLevel() { return TimeWeather.thunderLevel(); }
    @Override public void disconnected() {
        EmoteWheel.close();
        Emotes.stop();
        Minimap.release();
        PlayerArrows.reset();
        EnemyHud.reset();
        TargetCover.release();
        ArmorHud.reset();
        InventoryHud.reset();
        PotionHud.reset();
        WatermarkHud.resetRender();
        MediaHud.resetRender();
        MediaHud.releasePreview();
        HudGuides.release();
        HudMerge.release();
        NotificationsHud.resetRender();
        NameTagHud.resetRender();
        MaceHelper.resetRender();
        FakePlayer.remove();
        Panels.closed();
        HudText.release();
    }
    @Override public void guiStart() {
        FirstPicture.frame();
        WorldShot.frame();
        CapeArt.frame();
        MotionBlur.draw(Minecraft.getInstance().gameRenderer.mainRenderTarget());
        TitleStage.renderPending();
        HudMerge.finish();
        TargetCover.finish();
        TrackerGlass.capture();
        Minimap.renderPending();
        EffectPreviews.renderPending();
        StudioRenderer.renderPending();
        KillStage.renderPending();
        EmoteStage.renderPending();
        TotemStage.renderPending();
        HubStage.renderPending();
        HomeStage.renderPending();
        LobbyStage.renderPending();
        MiniWorld.renderPending();
        FileDoor.frame();
        ShaderLab.frame();
        Hands.renderPending();
    }
    @Override public void guiEnd() {
        gear.endFrame();
        LetterStorm.draw();
        GlassAbove.draw();
        EmoteWheel.draw();
    }
    @Override public void guiReload() {
        gear.clear();
        // The blocks have other places in the new atlas.
        MiniWorld.release();
        TitleStage.release();
        KillStage.release();
        EmoteStage.release();
        TotemStage.release();
        HubStage.release();
    }
    @Override public void guiClosed() {
        gear.clear();
        Minimap.release();
        TrackerGlass.release();
        TargetCover.release();
        HudMerge.release();
        EffectPreviews.release();
        StudioRenderer.release();
        KillStage.release();
        EmoteStage.release();
        TotemStage.release();
        HubStage.release();
        HomeStage.close();
        LobbyStage.release();
        TitleStage.release();
        WorldShot.release();
        MiniWorld.release();
        WingRenderer.close();
        Hands.release();
        UpdateCard.release();
        KnockHud.release();
        UiSounds.release();
        ExecutionSounds.close(ExecutionSounds.ALL);
        Deagle.close();
        Seasons.close();
        EmoteAudio.release();
        EmoteWheel.release();
        IconLayer.release();
        CapeArt.close();
        FileDoor.close();
        ShaderLab.close();
    }
    @Override public boolean guiItem(GuiRenderState gui,FeatureRenderDispatcher features,GuiItemRenderState item) {
        return gear.draw(gui,features,item);
    }
    private ChatLayouts layouts(Screen chat) {
        if (layouts==null || layouts.chat!=chat) layouts=new ChatLayouts(chat);
        return layouts;
    }
    @Override public void chat(Screen chat,GuiGraphicsExtractor graphics,int x,int y) { layouts(chat).draw(graphics,x,y); }
    @Override public boolean chatClick(Screen chat,MouseButtonEvent event) { return layouts(chat).click(event); }
    @Override public boolean chatDrag(Screen chat,MouseButtonEvent event) { return layouts(chat).drag(event); }
    @Override public boolean chatRelease(Screen chat,MouseButtonEvent event) { return layouts(chat).release(event); }
    @Override public boolean chatScroll(Screen chat,double x,double y,double amount) { return layouts(chat).scroll(x,y,amount); }
    @Override public void chatClosed(Screen chat) {
        if (layouts!=null) layouts.finish();
        layouts=null;
    }
    @Override public void overlay(Minecraft game,GuiRenderState gui) {
        Loading.replace(game,gui);
        if (Loading.pulsing()) return;
        if (NotificationsHud.busy() && game.gui.screen() instanceof NovaScreen) {
            var graphics=new GuiGraphicsExtractor(game,gui,0,0);
            graphics.nextStratum();
            NotificationsHud.render(graphics);
        }
        UpdateCard.render(game,gui);
        KnockHud.render(game,gui);
    }
    @Override public boolean mouse(long window,MouseButtonInfo button,int action) { return KnockHud.mouse(button,action) || UpdateCard.mouse(window,button,action) || NotificationsHud.mouse(button,action); }

    @Override public void prepare() {
        // Reads the settings. They are read again after the old version has saved them.
        HudSettings.style();
        UiSounds.warmUp();
        EmoteAudio.warmUp();
        Menu.SEMIBOLD.getSize();
        if (HudSettings.armor()) ArmorHud.warmUp();
        if (HudSettings.inventory() || Panels.HOTBAR.enabled || Panels.GLASS_INVENTORY.enabled) InventoryHud.warmUp();
        if (PotionHud.enabled) PotionArt.warmUp();
        if (Wings.enabled) WingRenderer.warmUp();
        Weaver.weave(Patches.class,false);
        try { new World(); }
        catch(RuntimeException ignored) {}
    }
    @Override public void arrive(String from,String to) {
        UpdateCard.arrive(from,to);
        Friends.inherit(nova.boot.Boot.mod);
        MenuTextures.warmUp(Minecraft.getInstance());
    }
    @Override public boolean leave(Minecraft game) {
        EmoteWheel.close();
        Emotes.stop();
        Friends.close();
        boolean menu=game.gui.screen() instanceof NovaScreen;
        if (game.gui.screen() instanceof EnemyEditor editor) {
            editor.onClose();
            menu=game.gui.screen() instanceof NovaScreen;
        }
        if (menu) ((NovaScreen)game.gui.screen()).leave();
        TitleMenu.leave(game);
        chatClosed(null);
        PvpArena.close();
        disconnected();
        worldClosed();
        skyClosed();
        guiClosed();
        RtxAudio.shutdown();
        jumps.clear();
        TimeWeather.release();
        Zoom.release();
        Freelook.release();
        TargetEsp.close();
        CapeRenderer.close();
        MotionBlur.close();
        SpawnerZone.close();
        BeaconRange.close();
        FakePlayer.remove();
        Ahead.close();
        CapeArt.leave();
        Totems.leave();
        Lean.leave();
        ShaderStore.leave();
        SettingsFile.close();
        return menu;
    }
    @Override public void settle(Minecraft game,boolean menu) {
        Weaver.connect();
        HudSettings.load();
        UpdateCard.updated();
        if (menu) game.gui.setScreen(new NovaScreen(game.gui.screen()));
    }
}
