package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Local performance in first person or on the real player entity with a cinematic front camera. */
final class Emotes {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/cigar");
    private static final Identifier WORLD_SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/cigar_world");
    private static final Identifier CAGE_SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/cage_world");
    private static final int CIGAR=0,CAGE=1;
    static final RenderPipeline PIPELINE=firstPerson();
    static final RenderPipeline WORLD_SOLID=world(false);
    static final RenderPipeline WORLD_FX=world(true);
    static final RenderPipeline CAGE_WORLD=cage();

    private static final MethodHandle SET_ROTATION,SET_POSITION,MOVE,GET_MAX_ZOOM;
    static {
        try {
            var lookup=MethodHandles.privateLookupIn(Camera.class,MethodHandles.lookup());
            SET_ROTATION=lookup.findVirtual(Camera.class,"setRotation",MethodType.methodType(void.class,float.class,float.class));
            SET_POSITION=lookup.findVirtual(Camera.class,"setPosition",MethodType.methodType(void.class,Vec3.class));
            MOVE=lookup.findVirtual(Camera.class,"move",MethodType.methodType(void.class,float.class,float.class,float.class));
            GET_MAX_ZOOM=lookup.findVirtual(Camera.class,"getMaxZoom",MethodType.methodType(float.class,float.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind Camera methods for Emotes",e);
        }
    }

    private static RenderPipeline firstPerson() {
        return RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/core/cigar"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    }

    private static RenderPipeline world(boolean fx) {
        var builder=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals",fx?"pipeline/core/cigar_world_fx":"pipeline/core/cigar_world"))
            .withVertexShader(WORLD_SHADER).withFragmentShader(WORLD_SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,!fx))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false);
        return fx?builder.withShaderDefine("FX").build():builder.build();
    }

    private static RenderPipeline cage() {
        return RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/core/cage_world"))
            .withVertexShader(CAGE_SHADER).withFragmentShader(CAGE_SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    }

    private static final int SOLID_VERTS=6*(12*8+8*6); // cigar (96 quads) + zippo (48 quads)
    private static final int FX_VERTS=6*(4+40+14+28);   // flame + 3 glows + 40 smoke puffs + sparks + the breath at the end
    private static final int CAGE_VERTS=6*(8+11)*6;     // sunglasses (8 boxes) + articulated hand (11 boxes)

    private static final Matrix4f identity=new Matrix4f();
    private static final Matrix4f cigarFrame=new Matrix4f();
    private static final Matrix4f lighterFrame=new Matrix4f();
    private static final Matrix4f cigarView=new Matrix4f();
    private static final Matrix4f lighterView=new Matrix4f();
    private static final Matrix4f partMat=new Matrix4f();
    private static final Quaternionf partRot=new Quaternionf();
    private static final Vector4f params=new Vector4f();
    private static final Vector3f zero=new Vector3f();
    private static final Vector3f viewUp=new Vector3f();
    private static final Vector3f tmpA=new Vector3f();
    private static final Vector3f tmpB=new Vector3f();
    private static final Vector3f tmpC=new Vector3f();
    private static final Vector3f mouthPos=new Vector3f();
    private static final Vector3f cigarDir=new Vector3f();
    private static final Vector3f tipPos=new Vector3f();
    private static final Vector3f leftHandPos=new Vector3f();
    private static final Vector3f rightHandPos=new Vector3f();
    private static final Vector3f wickPos=new Vector3f();
    private static final Vector3f bodyFwd=new Vector3f();
    private static final Vector3f basisX=new Vector3f();
    private static final Vector3f basisY=new Vector3f();
    private static final Vector3f basisZ=new Vector3f();
    private static final Vector3f worldUp=new Vector3f(0f,1f,0f);

    private static long start;
    private static float time;
    private static float anchorYaw;
    private static int mode;
    private static CameraType saved,before;
    private static PoseStack lowered;
    private static boolean captured;
    private static int pendingPoseId=Integer.MIN_VALUE;
    private static float capturedLight=1f;
    private static float capturedPx=0.0625f*0.9375f;

    static boolean playing() { return start!=0; }
    static boolean front() { return saved!=null; }
    static boolean hidesHud() { return front() && Panels.EMOTES.hideHud(); }
    static float anchorYaw() { return anchorYaw; }

    static void stop() {
        start=0;
        time=0;
        mode=CIGAR;
        captured=false;
        pendingPoseId=Integer.MIN_VALUE;
        var options=Minecraft.getInstance().options;
        // The view that the first person has replaced, unless the player has chosen another one meanwhile.
        if (before!=null && options.getCameraType().isFirstPerson()) options.setCameraType(before);
        before=null;
        if (saved==null) return;
        if (options.getCameraType()==CameraType.THIRD_PERSON_FRONT) options.setCameraType(saved);
        saved=null;
        EmoteAudio.stop();
    }

    static void play(int emoteId) {
        var mc=Minecraft.getInstance();
        if (!Panels.EMOTES.enabled || !allowed(mc)) return;
        if (playing()) stop();
        captured=false;
        pendingPoseId=Integer.MIN_VALUE;
        switch (emoteId) {
            case EmoteWheel.CIGAR_3D -> {
                mode=CIGAR;
                anchorYaw=mc.player.getViewYRot(1f);
                saved=mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                EmoteAudio.play(mc);
            }
            case EmoteWheel.CIGAR_1P -> {
                mode=CIGAR;
                if (!mc.options.getCameraType().isFirstPerson()) {
                    before=mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
            }
            case EmoteWheel.CAGE -> {
                mode=CAGE;
                anchorYaw=mc.player.getViewYRot(1f);
                saved=mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            default -> { return; }
        }
        start=System.nanoTime();
    }

    private static boolean finished(Minecraft mc,long elapsed) {
        if (!Panels.EMOTES.enabled) return true;
        CameraType view=mc.options.getCameraType();
        long limit=mode==CAGE?4_000_000_000L:(front()?5_270_000_000L:5_000_000_000L);
        if (Panels.EMOTES.cancelOnMove() && elapsed>350_000_000L && mc.player!=null && mc.player.input!=null
                && mc.player.input.getMoveVector().lengthSquared()>.04f) return true;
        return elapsed>=limit || !allowed(mc)
                || (front()?view!=CameraType.THIRD_PERSON_FRONT:!view.isFirstPerson());
    }

    private static boolean allowed(Minecraft mc) {
        return mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator()
                && !Freelook.active() && !Panels.EXECUTION.films()
                && (mc.gui.screen()==null || mc.gui.screen() instanceof EmoteWheel)
                && mc.gui.overlay()==null && !mc.player.isUsingItem()
                && !mc.player.isSwinging() && !mc.player.isSleeping();
    }

    private static int queued;
    private static long queuedAt;
    /** Plays it as soon as the menu has closed. */
    static void playAfterMenu(int emote) {
        queued=emote;
        queuedAt=System.nanoTime();
    }

    static void tick(Minecraft mc) {
        if (queued!=0) {
            int next=queued;
            if (System.nanoTime()-queuedAt>2_000_000_000L) queued=0;
            else if (mc.gui.screen()==null) {
                queued=0;
                play(next);
            }
        }
        if (playing() && finished(mc,System.nanoTime()-start)) stop();
    }

    static void frame() {
        long elapsed=System.nanoTime()-start;
        if (finished(Minecraft.getInstance(),elapsed)) stop();
        else time=elapsed*1e-9f;
    }

    private static float ease(float a,float b) {
        float u=Math.clamp((time-a)/(b-a),0f,1f);
        return u*u*(3-2*u);
    }

    /** In the first person the own hands go down before the emote and come back after it. False when there is nothing of them to see. */
    static boolean lower(PoseStack stack) {
        lowered=null;
        if (front()) return false;
        float down=ease(0f,.34f)*(1f-ease(4.70f,5f));
        if (down>.995f) return false;
        stack.translate(0f,-.95f*down,0f);
        lowered=stack;
        shift=.95f*down;
        return true;
    }
    static void raise() {
        if (lowered!=null) lowered.translate(0f,shift,0f);
        lowered=null;
    }
    private static float shift;
    static boolean hidesHands() { return front() || time>=.34f && time<=4.70f; }

    static float pitch() {
        return -1.2f*ease(0,.5f)+4*ease(.5f,1.3f)+3*ease(1.7f,2.4f)
                -1.4f*ease(2.6f,3.4f)-6*ease(3.75f,4.62f)+1.6f*ease(4.62f,5);
    }

    static float yaw() {
        return -1.8f*ease(.5f,1.15f)+2.2f*ease(1.45f,2.35f)-.4f*ease(3.3f,4.6f);
    }

    /** Cinematic portrait lens FOV for the real front camera. */
    static float fov(float base) {
        float target;
        if (mode==CAGE) {
            float push=ease(.55f,1.85f);
            float out=ease(3.25f,3.95f);
            target=44f-6f*push+3f*out;
        } else {
            float pan=ease(0f,.58f);
            float push=ease(.56f,2.80f);
            float proud=ease(3.85f,4.50f);
            target=45f-3f*pan-3f*push+2f*proud;
        }
        float blend=ease(0f,.18f);
        return base+(target-base)*blend;
    }

    /** Positions the real Minecraft camera in front of the player, matching the torso-to-face dolly. */
    static void applyCamera(Camera camera) {
        if (!front()) return;
        frame();
        if (!front()) return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if (player==null) return;
        float partialTicks=camera.getCameraEntityPartialTicks(mc.getDeltaTracker());

        float scale=player.getScale();
        float focusY,arc,camPitch,dist;
        if (mode==CAGE) {
            float push=ease(.55f,1.80f);
            float out=ease(3.25f,3.95f);
            focusY=scale*(1.32f+.15f*push-.06f*out);
            arc=13f-22f*ease(0f,3.85f);
            camPitch=-3.5f-2.0f*ease(1.20f,1.80f)+2.0f*out;
            dist=scale*(2.65f-.42f*push+.32f*out);
        } else {
            float pan=ease(0f,.58f);
            float push=ease(.56f,2.80f);
            float proud=ease(3.85f,4.50f);
            arc=11f-19f*ease(0f,4.70f);
            focusY=scale*(.96f+.46f*pan+.03f*push-.02f*proud);
            camPitch=-4.5f*(1f-pan)+1.5f*push-5.5f*proud;
            dist=scale*(2.75f-.38f*pan-.20f*push+.22f*proud);
        }
        float camYaw=anchorYaw+180f+arc;

        Vec3 base=player.getPosition(partialTicks);
        Vec3 focus=new Vec3(base.x,base.y+focusY,base.z);
        try {
            SET_ROTATION.invokeExact(camera,camYaw,camPitch);
            SET_POSITION.invokeExact(camera,focus);
            float safe=(float)GET_MAX_ZOOM.invokeExact(camera,dist);
            MOVE.invokeExact(camera,-safe,0f,0f);
        } catch (Throwable e) {
            throw new IllegalStateException("Camera dolly failed in Emotes",e);
        }
    }

    /** Locks torso facing toward the camera and clears held items so props never clip. */
    static void extracted(Entity entity,EntityRenderState raw) {
        if (!front() || !(raw instanceof AvatarRenderState state) || entity!=Minecraft.getInstance().player) return;
        state.bodyRot=anchorYaw;
        state.yRot=0f;
        state.xRot=0f;
        state.rightHandItemState.clear();
        state.leftHandItemState.clear();
        state.rightHandItemStack=ItemStack.EMPTY;
        state.leftHandItemStack=ItemStack.EMPTY;
        state.rightArmPose=HumanoidModel.ArmPose.EMPTY;
        state.leftArmPose=HumanoidModel.ArmPose.EMPTY;
    }

    /** Records which entity HumanoidModel.setupAnim is currently posing (player + armor models share this). */
    static void poseState(HumanoidRenderState state) {
        if (!front() || !(state instanceof AvatarRenderState avatar)) {
            pendingPoseId=Integer.MIN_VALUE;
            return;
        }
        pendingPoseId=avatar.id;
    }

    /** Poses the real player model and its armor layers (head, torso, arms, sleeves, helmet, chestplate). */
    static void poseModel(HumanoidModel<?> model) {
        if (!front()) return;
        var player=Minecraft.getInstance().player;
        if (player==null || pendingPoseId!=player.getId()) return;
        applyPose(model.head,model.body,model.rightArm,model.leftArm);
    }

    private static void applyPose(ModelPart head,ModelPart body,ModelPart right,ModelPart left) {
        if (mode==CAGE) {
            float adj=ease(.14f,.46f)-ease(.62f,.94f);
            float raise=ease(.52f,1.12f);
            float dip=ease(1.12f,1.24f)-ease(1.24f,1.38f);
            float unfurl=ease(1.26f,1.66f);
            float lower=ease(3.25f,3.92f);
            float hold=raise*(1f-lower);
            float breath=(float)Math.sin(time*2.6f);
            float cocky=ease(1.15f,1.75f)*(1f-lower);

            head.xRot=.04f*adj-.13f*cocky+.015f*breath;
            head.yRot=-.14f*adj+.08f*cocky;
            head.zRot=.065f*cocky;
            body.xRot=-.03f*hold+.01f*breath;

            // Left arm (viewer's right): briefly adjusts the sunglasses rim, then relaxes at the side.
            tmpA.set(5.6f,11.2f,-.4f);
            tmpB.set(4.5f,-2.4f,-5.8f);
            tmpA.lerp(tmpB,adj);
            aimArm(left,tmpA.x,tmpA.y,tmpA.z);

            // Right arm (viewer's left): goes up beside the head, so the glasses and the face stay clear.
            float sinRaise=(float)Math.sin(Math.PI*raise);
            tmpA.set(-5.6f,11.2f,-.4f);
            tmpB.set(-7.4f,-1.9f+1.5f*dip-.7f*unfurl,-9.6f);
            tmpA.lerp(tmpB,hold);
            tmpA.add(-1.4f*sinRaise,0f,-1.0f*sinRaise);
            aimArm(right,tmpA.x,tmpA.y,tmpA.z);
            return;
        }

        float lift=ease(.18f,1.08f);
        float adjust=ease(1.08f,1.25f)-ease(1.25f,1.48f);
        float raise=ease(1.52f,1.94f);
        float flickKick=ease(1.74f,1.89f)-1.35f*ease(1.89f,2.03f)+.35f*ease(2.03f,2.16f);
        float strike=ease(2.06f,2.22f)-ease(2.22f,2.40f);
        float release=ease(3.47f,3.98f);
        float drop=ease(3.75f,4.10f);
        float proud=ease(3.85f,4.50f);
        float breath=(float)Math.sin(time*2.8f);

        head.xRot=.11f*lift+.09f*raise-.34f*proud+.018f*breath;
        head.yRot=-.19f*lift+.25f*raise-.08f*proud;
        head.zRot=.03f*lift-.04f*raise+.01f*proud;
        body.xRot=-.04f*proud+.01f*breath;

        // Compute mouth & cigar outer tip in model pixel space (+X=left/viewer-right, +Y=down, -Z=forward).
        partRot.rotationZYX(head.zRot,head.yRot,head.xRot);
        mouthPos.set(0f,-2.0f,-4.0f).rotate(partRot).add(head.x,head.y,head.z);
        cigarDir.set(.28f,.08f-.06f*proud,-1.0f).normalize().rotate(partRot);
        tipPos.set(mouthPos).fma(4.65f,cigarDir);
        wickPos.set(tipPos.x,tipPos.y+2.05f,tipPos.z);

        // Left arm (viewer's right): lifts cigar to mouth, adjusts, moves to Zippo flint wheel & flicks, drops out.
        float toLighter=ease(1.56f,2.04f);
        float sinLift=(float)Math.sin(Math.PI*lift);
        float sinRelease=(float)Math.sin(Math.PI*release);
        tmpA.set(tipPos.x+1.95f+.2f*adjust,tipPos.y+.45f-.3f*adjust,tipPos.z+1.35f-.15f*adjust);
        tmpB.set(wickPos.x+3.15f-.65f*strike,wickPos.y-.35f+1.05f*strike,wickPos.z+1.65f-.25f*strike);
        tmpA.lerp(tmpB,toLighter);
        tmpC.set(5.6f,11.2f,-.4f).lerp(tmpA,lift);
        tmpC.add(2.2f*sinLift,0f,-1.4f*sinLift);
        tmpB.set(5.6f,11.2f,-.4f);
        tmpC.lerp(tmpB,release);
        tmpC.add(2.6f*sinRelease,0f,-.8f*sinRelease);
        aimArm(left,tmpC.x,tmpC.y,tmpC.z);

        // Right arm (viewer's left): sweeps up fast with a crisp wrist-flick shake that flings the Zippo lid back, then drops.
        float hold=raise*(1f-drop);
        float sinRaise=(float)Math.sin(Math.PI*raise);
        tmpA.set(-5.6f,11.2f,-.4f);
        tmpB.set(wickPos.x-.3f-1.15f*flickKick,wickPos.y+2.0f-1.35f*flickKick,wickPos.z+.55f-.95f*flickKick);
        tmpA.lerp(tmpB,hold);
        tmpA.add(-2.1f*sinRaise,0f,-1.35f*sinRaise);
        aimArm(right,tmpA.x,tmpA.y,tmpA.z);
    }

    /** Exact analytic arm solver matching ModelPart.translateAndRotate's rotationZYX(0, yRot, xRot). */
    private static void aimArm(ModelPart arm,float tx,float ty,float tz) {
        // From where the shoulder really is: it goes down with a sneaking player.
        float dx=tx-arm.x,dy=ty-arm.y,dz=tz-arm.z;
        float len=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
        if (len<1e-4f) return;
        float ndy=Math.clamp(dy/len,-1f,1f);
        arm.xRot=-(float)Math.acos(ndy);
        arm.yRot=(float)Math.atan2(-dx,-dz);
        arm.zRot=0f;
        // An arm that only hangs down is not twisted around itself.
        float out=(float)Math.sqrt(dx*dx+dz*dz)/len,u=Math.clamp((out-.12f)/.38f,0f,1f);
        if (ndy<=0f || u>=1f) return;
        arm.yRot*=u*u*(3f-2f*u);
        arm.xRot=(float)Math.asin(Math.clamp(dz/len/Math.max(.05f,(float)Math.cos(arm.yRot)),-1f,1f));
        arm.zRot=(float)(Math.atan2(dy,dx)-Math.atan2(Math.cos(arm.xRot),Math.sin(arm.xRot)*Math.sin(arm.yRot)));
    }

    /** Captures real player head & hand transforms in camera-relative world space for cigar, Zippo, flame & smoke. */
    static void capture(LivingEntityRenderState state,EntityModel<?> model,PoseStack poses) {
        if (!front() || !(state instanceof AvatarRenderState player) || !(model instanceof PlayerModel pm)) return;
        var own=Minecraft.getInstance().player;
        if (own==null || player.id!=own.getId()) return;

        // Ensure pose is current even if called before a layer setupAnim.
        applyPose(pm.head,pm.body,pm.rightArm,pm.leftArm);

        // Model root -> camera-relative world space.
        poses.pushPose();
        pm.root().translateAndRotate(poses);
        hold(poses,pm.head,pm.rightArm,pm.leftArm,own.getSkin().model()==PlayerModelType.SLIM?-.5f:-1f);
        poses.popPose();
        int block=player.lightCoords&255;
        int sky=(player.lightCoords>>>16)&255;
        capturedLight=.26f+.74f*(Math.max(block,sky)/240f);
        captured=true;
    }

    /** Puts the props into the hands and onto the face of a posed model. The middle of the right arm stands so far beside its shoulder. */
    private static void hold(PoseStack poses,ModelPart headPart,ModelPart right,ModelPart left,float middle) {
        float lift=ease(.18f,1.08f);
        float proud=ease(3.85f,4.50f);
        Matrix4f root=poses.last().pose();
        bodyFwd.set(0f,0f,-1f);
        root.transformDirection(bodyFwd);
        bodyFwd.y=0f;
        if (bodyFwd.lengthSquared()<1e-6f) bodyFwd.set(0f,0f,1f);
        bodyFwd.normalize();

        // Scale: 1 unit in ModelPart space is 1 block = 16 skin pixels.
        float px=root.getScale(tmpA).x/16f;
        if (px<1e-4f) px=0.0625f*0.9375f;
        capturedPx=px;

        if (mode==CAGE) {
            // Head frame centered at eyes for 3D sunglasses (+X viewer-right, +Y up, +Z toward camera).
            poses.pushPose();
            headPart.translateAndRotate(poses);
            Matrix4f head=poses.last().pose();
            mouthPos.set(0f,-4.0f/16f,0f);
            head.transformPosition(mouthPos);
            basisX.set(1f,0f,0f); head.transformDirection(basisX).normalize();
            basisY.set(0f,-1f,0f); head.transformDirection(basisY).normalize();
            basisZ.set(0f,0f,-1f); head.transformDirection(basisZ).normalize();
            buildFrame(cigarFrame,mouthPos,basisX,basisY,basisZ,px);
            poses.popPose();

            // Right hand wrist frame for 3D articulated fist / middle finger (+Y up, +Z back-of-hand toward camera).
            poses.pushPose();
            right.translateAndRotate(poses);
            Matrix4f arm=poses.last().pose();
            // The fingers grow out of the end of the arm while it goes up, and the wrist is bent until they stand upright.
            float grown=ease(.55f,.95f)*(1f-ease(3.42f,3.80f)),bend=.62f*grown;
            rightHandPos.set(middle/16f,(9.9f-3.4f*(1f-grown))/16f,0f);
            arm.transformPosition(rightHandPos);
            basisX.set(1f,0f,0f); arm.transformDirection(basisX).normalize();
            tmpA.set(0f,1f,0f); arm.transformDirection(tmpA).normalize();
            tmpB.set(0f,0f,1f); arm.transformDirection(tmpB).normalize();
            float turn=(float)Math.sin(bend),along=(float)Math.cos(bend);
            basisY.set(tmpA).mul(along).fma(-turn,tmpB);
            basisZ.set(tmpB).mul(along).fma(turn,tmpA);
            poses.popPose();
            buildFrame(lighterFrame,rightHandPos,basisX,basisY,basisZ,px);
            return;
        }

        // Head world position for mouth & cigar orientation.
        poses.pushPose();
        headPart.translateAndRotate(poses);
        Matrix4f head=poses.last().pose();
        mouthPos.set(0f,-2.0f/16f,-4.0f/16f);
        head.transformPosition(mouthPos);
        cigarDir.set(.28f,.08f-.06f*proud,-1.0f).normalize();
        head.transformDirection(cigarDir).normalize();
        poses.popPose();

        // Left & right hand palm positions.
        poses.pushPose();
        left.translateAndRotate(poses);
        leftHandPos.set(0f,9.2f/16f,-.5f/16f);
        poses.last().pose().transformPosition(leftHandPos);
        poses.popPose();

        poses.pushPose();
        right.translateAndRotate(poses);
        rightHandPos.set(0f,9.2f/16f,-.5f/16f);
        poses.last().pose().transformPosition(rightHandPos);
        poses.popPose();

        // Cigar: rides from left hand up into the mouth by t = 1.08s.
        tmpA.set(mouthPos).fma(4.65f*px,cigarDir); // burning tip when in mouth
        tipPos.set(leftHandPos).lerp(tmpA,lift);
        basisZ.set(cigarDir).negate(); // +Z points from tip back to mouth
        tmpB.set(bodyFwd).rotateY(-.55f).normalize();
        basisZ.lerp(tmpB,1f-lift).normalize();
        // Right-handed basis with +Y pointing upward.
        basisX.set(worldUp).cross(basisZ);
        if (basisX.lengthSquared()<1e-6f) basisX.set(1f,0f,0f);
        basisX.normalize();
        basisY.set(basisZ).cross(basisX).normalize();
        buildFrame(cigarFrame,tipPos,basisX,basisY,basisZ,px);

        // Zippo lighter: welded to right hand during toss-up/flick/drop, locked under cigar tip while lighting.
        float holdLock=ease(1.94f,2.14f)*(1f-ease(3.76f,3.92f));
        // In front of the fingers, never inside of the hand.
        tmpB.set(rightHandPos).fma(2.05f*px,worldUp).fma(1.9f*px,bodyFwd);
        tmpC.set(tmpA).fma(-2.05f*px,worldUp);
        wickPos.set(tmpB).lerp(tmpC,holdLock);
        // Wrist-flick whip: tilts toward hinge on rise, snaps sharply left so inertia throws the lid backward, then settles.
        float preTilt=ease(1.62f,1.83f)-ease(1.83f,1.95f);
        float snapBack=ease(1.83f,1.96f)-1.35f*ease(1.96f,2.10f)+.35f*ease(2.10f,2.24f);
        float dropWhip=ease(3.75f,3.98f);
        float whipRoll=-.42f*preTilt+.58f*snapBack-.28f*dropWhip;
        float whipPitch=.26f*preTilt-.34f*snapBack+.42f*dropWhip;
        float whipYaw=.30f-.22f*preTilt+.18f*snapBack;
        partRot.rotationZYX(whipRoll,whipYaw,whipPitch);
        basisZ.set(bodyFwd).normalize();
        basisX.set(worldUp).cross(basisZ).normalize();
        basisY.set(worldUp);
        // Apply wrist-flick rotation in the player's local upright basis.
        partMat.set(basisX.x,basisX.y,basisX.z,0f,
                    basisY.x,basisY.y,basisY.z,0f,
                    basisZ.x,basisZ.y,basisZ.z,0f,
                    0f,0f,0f,1f).rotate(partRot);
        partMat.getColumn(0,basisX).normalize();
        partMat.getColumn(1,basisY).normalize();
        partMat.getColumn(2,basisZ).normalize();
        buildFrame(lighterFrame,wickPos,basisX,basisY,basisZ,px);
    }

    private static void buildFrame(Matrix4f out,Vector3f origin,Vector3f x,Vector3f y,Vector3f z,float scale) {
        out.identity();
        out.m00(x.x*scale).m01(x.y*scale).m02(x.z*scale);
        out.m10(y.x*scale).m11(y.y*scale).m12(y.z*scale);
        out.m20(z.x*scale).m21(z.y*scale).m22(z.z*scale);
        out.m30(origin.x).m31(origin.y).m32(origin.z);
    }

    /** Solid world-space props pass inside Core.solid (cigar + Zippo, or sunglasses + 3D middle-finger hand). */
    static void drawWorldSolid(LevelRenderState state,RenderPass pass) {
        if (!front() || !captured) return;
        var mc=Minecraft.getInstance();
        var skin=mc.player.getSkin();
        solid(pass,state.cameraRenderState.viewRotationMatrix,mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView(),
                skin.model()==PlayerModelType.SLIM);
        if (mode==CAGE) captured=false;
    }
    private static void solid(RenderPass pass,Matrix4f view,GpuTextureView skin,boolean slim) {
        if (mode==CAGE) {
            cigarView.set(view).mul(lighterFrame);  // ModelViewMat = handFrame
            lighterView.set(view).mul(cigarFrame);  // TextureMat   = headFrame
            float unfurl=ease(1.26f,1.66f)*(1f-ease(3.18f,3.46f))+.10f*(ease(1.56f,1.68f)-ease(1.68f,1.82f));
            float handVis=time>=.55f && time<=3.80f?1f:0f;
            params.set(time,capturedLight,capturedPx,slim?1f:0f);
            viewUp.set(unfurl,ease(.02f,.34f)*(1f-ease(3.70f,3.96f)),handVis);
            pass.setPipeline(RenderSystem.getCompiledPipeline(CAGE_WORLD));
            pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(cigarView,params,viewUp,lighterView));
            pass.draw(CAGE_VERTS,1,0,0);
            return;
        }
        if (time<.35f) return;
        cigarView.set(view).mul(cigarFrame);
        lighterView.set(view).mul(lighterFrame);
        view.transformDirection(viewUp.set(worldUp)).normalize();
        float smokeFade=1f-ease(4.75f,5.25f);
        params.set(time,capturedLight,capturedPx,smokeFade);
        pass.setPipeline(RenderSystem.getCompiledPipeline(WORLD_SOLID));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(cigarView,params,viewUp,lighterView));
        pass.draw(SOLID_VERTS,1,0,0);
    }

    /** Translucent world-space flame, warm glow & rising smoke pass inside Core.effects. */
    static void drawWorldFx(LevelRenderState state,RenderTarget target) {
        if (!front() || mode!=CIGAR || !captured) return;
        captured=false;
        if (time<2.06f || target.getDepthTextureView()==null) return;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        try (var pass=encoder.createRenderPass(()->"Nova emote fx",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),java.util.OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            glow(pass,state.cameraRenderState.viewRotationMatrix);
        }
    }
    private static void glow(RenderPass pass,Matrix4f view) {
        cigarView.set(view).mul(cigarFrame);
        lighterView.set(view).mul(lighterFrame);
        view.transformDirection(viewUp.set(worldUp)).normalize();
        params.set(time,capturedLight,capturedPx,1f-ease(4.75f,5.25f));
        pass.setPipeline(RenderSystem.getCompiledPipeline(WORLD_FX));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(cigarView,params,viewUp,lighterView));
        pass.draw(FX_VERTS,1,0,0);
    }

    static void draw(RenderPass pass) {
        if (front() || time<=.5f) return;
        var mc=Minecraft.getInstance();
        var skin=mc.player.getSkin();
        var window=mc.getWindow();
        hands(pass,mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView(),skin.model()==PlayerModelType.SLIM,
                (float)window.getHeight()/Math.max(1,window.getWidth()));
    }
    private static void hands(RenderPass pass,GpuTextureView skin,boolean slim,float tall) {
        params.set(time,tall,slim?1:0,0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(identity,params,zero,identity));
        pass.draw(6*(6*10+12*7+3+32+12),1,0,0);
    }

    /** One moment of an emote for the model of the Studio, with the poses and the props of the world. */
    static final class Stage {
        private static final float BLEND=.3f;
        private final ModelPart head=part(),body=part(),right=part(),left=part();
        private final PoseStack poses=new PoseStack();
        private final Matrix4f face=new Matrix4f(),hand=new Matrix4f();
        private final StudioRenderer.Pose out=new StudioRenderer.Pose();
        /** Which emote of the wheel, and the second of it. Below 0 nothing is played. */
        int emote=EmoteWheel.CAGE;
        float at=-1f;

        static float length(int emote) { return emote==EmoteWheel.CAGE?4f:emote==EmoteWheel.CIGAR_1P?5f:5.27f; }
        private static ModelPart part() { return new ModelPart(java.util.List.of(),java.util.Map.of()); }

        boolean on() { return at>=0f; }
        /** How much of the own pose of the model has gone. */
        float share() {
            if (at<0f) return 0f;
            float u=Math.clamp(Math.min(at,length(emote)-at)/BLEND,0f,1f);
            return u*u*(3f-2f*u);
        }

        private float beforeTime;
        private int beforeMode;
        private void enter() {
            beforeTime=time;
            beforeMode=mode;
            time=at;
            mode=emote==EmoteWheel.CAGE?CAGE:CIGAR;
        }
        private void leave() {
            time=beforeTime;
            mode=beforeMode;
        }

        StudioRenderer.Pose pose(StudioRenderer.Pose own,boolean slim) {
            enter();
            float w=share();
            // The arms of this model turn around their middle.
            right.x=slim?-5.5f:-6f;
            left.x=-right.x;
            right.y=left.y=2f;
            applyPose(head,body,right,left);
            head.xRot=mix(own.headPitch,head.xRot,w);
            head.yRot=mix(-own.headYaw,head.yRot,w);
            head.zRot=0f;
            poses.setIdentity();
            poses.translate(0f,1.5f,0f);
            poses.scale(1f,-1f,-1f);
            hold(poses,head,right,left,0f);
            face.set(cigarFrame);
            hand.set(lighterFrame);
            if (mode==CIGAR) face.scale(1f-ease(5f,5.24f));
            leave();
            out.rightLeg=own.rightLeg;
            out.leftLeg=own.leftLeg;
            out.height=own.height;
            out.lean=own.lean*(1f-w);
            out.headPitch=head.xRot;
            out.headYaw=-head.yRot;
            out.rightArm=mix(own.rightArm,-right.xRot,w);
            out.leftArm=mix(own.leftArm,-left.xRot,w);
            out.rightOut=mix(own.rightOut,right.zRot,w);
            out.leftOut=mix(own.leftOut,-left.zRot,w);
            out.rightTurn=-right.yRot*w;
            out.leftTurn=-left.yRot*w;
            return out;
        }
        private static float mix(float a,float b,float w) { return a+(b-a)*w; }

        private void props() {
            cigarFrame.set(face);
            lighterFrame.set(hand);
            capturedPx=1f/16f;
            capturedLight=.96f;
        }
        void solid(RenderPass pass,Matrix4f view,GpuTextureView skin,boolean slim) {
            enter();
            props();
            Emotes.solid(pass,view,skin,slim);
            leave();
        }
        /** The flame and the smoke, after everything that is solid. */
        void glow(RenderPass pass,Matrix4f view) {
            if (emote==EmoteWheel.CAGE || at<2.06f) return;
            enter();
            props();
            Emotes.glow(pass,view);
            leave();
        }
        /** The hands in front of the eyes, in a picture with this height for a width of 1. */
        void hands(RenderPass pass,GpuTextureView skin,boolean slim,float tall) {
            if (at<=.5f) return;
            enter();
            Emotes.hands(pass,skin,slim,tall);
            leave();
        }
        /** In degrees, how the view moves with the hands. */
        float lookDown() { return moved(true); }
        float lookAside() { return moved(false); }
        private float moved(boolean down) {
            if (at<0f) return 0f;
            enter();
            float angle=down?Emotes.pitch():Emotes.yaw();
            leave();
            return angle;
        }
    }
}
