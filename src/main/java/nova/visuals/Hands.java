package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import static org.lwjgl.sdl.SDLScancode.*;

/** Cosmetic for the empty main hand. No inventory item or network action. */
public final class Hands {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/knife");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/knife"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Normal",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Tangent",GpuFormat.RGBA32_FLOAT)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                    .addAttribute("Material",GpuFormat.R32_FLOAT).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("BladeColor",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("BladeSurface",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("GripColor",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("GripSurface",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    static final String[] NAMES={"Karambit","Tanto","Stiletto"};
    static boolean enabled;
    static int style;
    private static KnifeAssets assets;
    private static long lastUse,spinStart,lastPose,drawStart,lastStrike;
    private static int drawnStyle=-1,combo;
    private static float lastSwing,sprint;
    private static int spinning=-1;
    private static float interruptedAt=-1;
    private static final KnifeMotion motion=new KnifeMotion();
    private static int pending=-1;
    private static int light;
    static boolean pending() { return pending>=0; }
    private static final Matrix4f blade=new Matrix4f(), identity=new Matrix4f();
    private static final Vector3f zero=new Vector3f();
    private static final Vector4f params=new Vector4f();
    private Hands() {}

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("hands","false"));
        for (int i=0;i<NAMES.length;i++) if(NAMES[i].equals(p.getProperty("hands.model"))) style=i;
        HandsPanel.load(p);
    }
    static void save(Properties p) {
        p.setProperty("hands",Boolean.toString(enabled));
        p.setProperty("hands.model",NAMES[style]);
        HandsPanel.save(p);
    }

    public static boolean key(long window,int action,KeyEvent key) {
        if (key.key()!=SDL_SCANCODE_F || action==InputConstants.RELEASE || !HandsPanel.affectsKnives()) return false;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.gui.screen()!=null || mc.gui.overlay()!=null
                || window!=0 && window!=mc.getWindow().handle()
                || !mc.options.getCameraType().isFirstPerson() || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.player.isSpectator() || mc.player.isInvisible() || mc.player.isScoping()
                || !mc.player.getMainHandItem().isEmpty() || key.hasShiftDown() || key.hasControlDown()
                || key.hasAltDown() || InputConstants.isKeyDown(SDL_SCANCODE_F3)) return false;
        if (action==InputConstants.PRESS && (spinning!=style || KnifeMotion.seconds(spinStart,style,HandsPanel.inspectSpeed())>=KnifeMotion.duration(style))) {
            interruptedAt=-1;
            spinStart=System.nanoTime();
            spinning=style;
        }
        return true;
    }

    static boolean prepare(boolean needMaps) {
        lastUse=System.nanoTime();
        if (assets==null) assets=new KnifeAssets();
        assets.prepare(needMaps);
        return assets.ready();
    }


    public static Matrix4f pose(PoseStack poses,int packed,float equip,float swing,HumanoidArm arm,PlayerRenderState p) {
        if (!HandsPanel.affectsKnives() || p.avatarRenderState==null || p.avatarRenderState.isInvisible
                || p.avatarRenderState.mainArm!=arm || p.firstPersonHandsAndItems.isScoping
                || !p.firstPersonHandsAndItems.mainHandItem.isEmpty() || !prepare(style==0)) return null;
        long now=System.nanoTime();
        if (drawnStyle!=style || now-lastPose>450_000_000L) {
            if (spinStart<=lastPose) spinning=-1;
            drawnStyle=style;
            drawStart=now;
            lastSwing=sprint=0;
            motion.ringSprint.reset();
            lastStrike=0;
            interruptedAt=-1;
        }
        if (swing>0 && (lastSwing==0 || swing<lastSwing-.1f)) {
            combo=lastStrike!=0 && now-lastStrike<1_360_000_000L?(combo+1)%3:0;
            lastStrike=now;
        }
        var local=Minecraft.getInstance().player;
        boolean running=local!=null && local.isSprinting() && local.getDeltaMovement().horizontalDistanceSqr()>.0008;
        float dt=Math.clamp((now-lastPose)*1e-9f,0,.1f);
        sprint+=((running?1f:0f)-sprint)*(float)-Math.expm1(-dt*15);
        if (spinning==style || swing>0) drawStart=0;
        float draw=drawStart==0?1f:(now-drawStart)*1e-9f;
        motion.movement(sprint*HandsPanel.sprintFactor(),p.avatarRenderState.walkAnimationPos*.6662f*HandsPanel.walkBobFactor(),draw,combo);
        lastSwing=swing;
        lastPose=now;
        float side=arm==HumanoidArm.RIGHT?1f:-1f;
        boolean slim=p.avatarRenderState.skin.model()==net.minecraft.world.entity.player.PlayerModelType.SLIM;
        float t=KnifeMotion.seconds(spinning==style?spinStart:0,style,HandsPanel.inspectSpeed());
        // An actual swing takes over the inspection at the current angle.
        if (swing<=0) interruptedAt=-1;
        else if (spinning==style && t<KnifeMotion.duration(style)) {
            interruptedAt=t;
            spinning=-1;
        }
        if (interruptedAt>=0) t=interruptedAt;
        else if (t>=KnifeMotion.duration(style)) spinning=-1;
        if (style==0) motion.ringSprint.update(running,draw<.49f || swing>0 || spinning==style,now);
        blade.set(RenderSystem.getModelViewStack()).mul(poses.last().pose());
        float time=(now%62_831_853_072L)*1e-9f;
        var hand=motion.pose(blade,style,side,slim,t,equip*HandsPanel.equipScale(),swing,time);
        HandsPanel.applyKnifeAdjustments(blade,hand,side);
        pending=style;
        light=packed;
        return hand;
    }

    public static Matrix4f supportPose() { return motion.support; }

    static void draw(RenderPass pass,Matrix4f model,int index,boolean gallery) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        params.set(assets.materials(),gallery?1:0,light&65535,light>>>16);
        pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(model,params,zero,identity));
        assets.draw(pass,index);
    }
    public static void renderHand(RenderPass pass) {
        int index=pending;
        pending=-1;
        if(index>=0) draw(pass,blade,index,false);
    }
    public static void renderPending() {
        KnifeGallery.renderPending();
        HandLayer.trim();
        KnifeAssets.trim(false);
        if (assets!=null && System.nanoTime()-lastUse>12_000_000_000L) unload();
    }
    public static void release() {
        unload();
        KnifeAssets.trim(true);
    }
    private static void unload() {
        KnifeGallery.release();
        HandLayer.release();
        if (assets!=null) assets.close();
        assets=null;
        drawnStyle=-1;
        interruptedAt=-1;
        spinning=-1;
        pending=-1;
    }
}
