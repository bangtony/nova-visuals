package nova.boot;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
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
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector4fc;

/**
 * Everything the game asks of the mod. The mixins stay in the game until it is closed and only call this,
 * so the mod behind it can be replaced while the game is running.
 * A change to this package or to the mixins needs a restart: keep both small and stable.
 */
public interface Hooks {
    // The game itself.
    void start(Minecraft game);
    void tick(Minecraft game);
    void stop(Minecraft game);
    boolean key(long window,int action,KeyEvent event);
    boolean wantsGpuTime(Minecraft game);
    void gpuTime(Minecraft game,long nanos);

    // Shaders and pipelines. The list is complete once the first call returns.
    List<RenderPipeline> pipelines(RenderPipeline.Snippet gui);
    /** The source of a shader of the mod, or null. */
    String shader(Identifier id,ShaderType type);

    // The world, in the order of a frame.
    void extract(ClientLevel level,LevelRenderState state);
    void projection(Matrix4f projection);
    void frame(LevelRenderState state);
    boolean sky(RenderTarget target,GpuBufferSlice fog,SkyRenderState state);
    void skyClosed();
    void behindTerrain(RenderPass pass);
    void solid(LevelRenderState state,RenderPass pass);
    void translucent(LevelRenderState state,RenderPass pass);
    /** Whether the clouds have to wait until the fog is drawn. */
    boolean delaysClouds(LevelRenderState state,RenderTarget target);
    void surfaces(LevelRenderState state,RenderTarget target);
    void effects(LevelRenderState state,RenderTarget target);
    void afterOit(LevelRenderState state,RenderTarget target);
    void frameEnd();
    void worldClosed();

    // Blocks, entities and the player.
    void terrain(int sectionX,int sectionZ);
    void outlineFade(PoseStack poses,SubmitNodeCollector collector,LevelRenderState state);
    boolean outline(LevelRenderState level,PoseStack poses,SubmitNodeCollector collector,RenderType type,
                    BlockOutlineRenderState target,float width,boolean translucent);
    void added(Entity entity);
    void extracted(Entity entity,EntityRenderState state);
    boolean hides(Entity entity);
    void model(LivingEntityRenderState state,EntityModel<?> model,PoseStack poses);
    void damage(ClientboundDamageEventPacket packet);
    boolean attack(Player attacker,Entity target);
    void jumped(LocalPlayer player);
    void moved(LocalPlayer player);

    // The hand in first person.
    Matrix4f handPose(PoseStack stack,int light,float equip,float swing,HumanoidArm arm,PlayerRenderState player);
    Matrix4f supportPose();
    boolean itemTransform(PoseStack stack,HumanoidArm arm,float equip);
    boolean swingArm(float swingProgress,PoseStack stack,int direction,HumanoidArm arm);
    RenderPass handLayer(CommandEncoder encoder,Supplier<String> name,GpuTextureView color,
                         Optional<Vector4fc> clear,GpuTextureView depth,OptionalDouble depthClear);
    void hand(RenderPass pass);
    void handsDone();

    // The interface.
    void hud(GuiGraphicsExtractor graphics,DeltaTracker delta);
    boolean crosshair(GuiGraphicsExtractor graphics);
    int hotbarSelectionX(int x,int slot);
    void chatMessage();
    float chatOffsetY();
    boolean overrideTime();
    long targetTicks();
    boolean overrideWeather();
    float rainLevel();
    float thunderLevel();
    void disconnected();
    void guiStart();
    void guiEnd();
    void guiReload();
    void guiClosed();
    boolean guiItem(GuiRenderState gui,FeatureRenderDispatcher features,GuiItemRenderState item);
    void chat(Screen chat,GuiGraphicsExtractor graphics,int x,int y);
    boolean chatClick(Screen chat,MouseButtonEvent event);
    boolean chatDrag(Screen chat,MouseButtonEvent event);
    boolean chatRelease(Screen chat,MouseButtonEvent event);
    boolean chatScroll(Screen chat,double x,double y,double amount);
    void chatClosed(Screen chat);

    /** Above the HUD and every screen. */
    void overlay(Minecraft game,GuiRenderState gui);
    boolean mouse(long window,MouseButtonInfo button,int action);

    // Replacing the mod. See Boot.
    /** Background thread, first of all. Loads what is slow to load, so that the main thread does not have to. */
    void prepare();
    /** Main thread, before the exchange. The previous version is still running and draws the game. */
    void arrive(String from,String to);
    /** Main thread. Gives back everything that belongs to the old version. True if its menu was open. */
    boolean leave(Minecraft game);
    /** Main thread, after the exchange. */
    void settle(Minecraft game,boolean menu);
}
