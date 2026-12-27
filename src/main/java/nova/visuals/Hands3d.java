package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The arms of the first person: they hold the items, and the sleeves of the skin have a body. */
final class Hands3d extends Panel {
    static final int HOLD=0,SLEEVES=1;
    static final int SWING_VANILLA=0;
    final Options what=add(new Options("what",names("Arms hold items","3D sleeves"),icons(MenuIcon.HANDS,MenuIcon.CUBE),true,true));
    final Choice swingStyle=add(new Choice("swing",
            names("Vanilla","Block Hit","Bonk","360°","Slash","Swipe","Sweep","Wide","Stab"),
            icons(MenuIcon.SMOOTH,MenuIcon.BLOCK,MenuIcon.HAMMER,MenuIcon.TURN,MenuIcon.SWORDS,MenuIcon.ARC,MenuIcon.RISE,MenuIcon.EXPAND,MenuIcon.ARROWS),
            SWING_VANILLA));
    /** The game keeps the handles at the lower edge of the screen, where no arm can be seen. */
    final Slider lift=add(only(()->what.on(HOLD),new Slider("lift","Height","%",0,100,50,5)));
    final Slider sideOffset=add(only(()->what.on(HOLD),new Slider("side","Offset X","%",-100,100,0,5)));
    final Slider scale=add(only(()->what.on(HOLD),new Slider("scale","Scale","%",50,150,100,5)));
    final Slider speed=add(only(()->swingStyle.value!=SWING_VANILLA,new Slider("speed","Swing speed","%",50,200,100,5)));
    final Slider depth=add(only(()->what.on(SLEEVES),new Slider("depth","Sleeve depth","%",10,100,50,5)));

    /** Exact SystemDLC SwingPreset (0x60 bytes): cubic-bezier curve (Y overshoot allowed), back flag, from/to keyframes, speed. */
    private record Keyframe(float ax,float ay,float az,float mx,float my,float mz,float rx,float ry,float rz) {}
    private record SwingPreset(float x1,float y1,float x2,float y2,boolean back,Keyframe from,Keyframe to,float speed) {}
    /** All 8 built-in presets verbatim from systemdlc.offline.dll table 0x69e640. */
    private static final SwingPreset[] PRESETS={
            null,
            // 0 (0x6c4f40) block_hit / default
            new SwingPreset(.5f,0f,.5f,1f,true,
                    new Keyframe(0f,-.05f,-.7f,1.05f,-.7f,-1.1f,-120f,-135f,-60f),
                    new Keyframe(0f,-.05f,-.7f,1.05f,-.7f,-1.1f,-120f,-180f,-60f),2f),
            // 1 (0x6d4870) bonk
            new SwingPreset(.4013f,.4646f,0f,1.244f,true,
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,-45f,0f,0f),2f),
            // 2 (0x6d4810) rotate_360
            new SwingPreset(.4342f,.3858f,.04605f,1.268f,false,
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,-360f,0f,0f),2f),
            // 3 (0x6d46c0)
            new SwingPreset(.4211f,.126f,.3882f,1.457f,true,
                    new Keyframe(0f,0f,-1.1f,.2f,0f,-.1f,-135f,45f,60f),
                    new Keyframe(0f,0f,-1.1f,.2f,0f,-.3f,-180f,45f,60f),2f),
            // 4 (0x6d4660)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.4f,-.05f,-.15f,-75f,-5f,35f),2f),
            // 5 (0x6d4780)
            new SwingPreset(.2f,0f,.4f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.35f,.3f,-.15f,-90f,0f,15f),1.5f),
            // 6 (0x6d4720)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.8f,.25f,-.2f,-75f,-15f,90f),2f),
            // 7 (0x6d45d0)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.1f,-.1f,-.1f,-45f,30f,15f),1f)
    };
    private final HandsPanel.Swing[] swings={new HandsPanel.Swing(),new HandsPanel.Swing()};

    Hands3d() {
        super("hands_3d","Hands 3D",MenuIcon.CUBE,
                "Your arms hold the items, and the sleeves of your skin stand out in 3D.",
                "hands arms sleeves skin layers viewmodel 3d swing slash block bonk руки рукава шари скіна слои скина");
    }
    /** In pixels of the skin. */
    float pixels() { return depth.value*.012f; }
    boolean hasSwing() { return enabled && swingStyle.value!=SWING_VANILLA; }

    /** Solves cubic-bezier(x1,y1,x2,y2) for progress x in [0,1]. Allows Y overshoot in [-0.5, 1.5]. */
    static float bezier(float x,float x1,float y1,float x2,float y2) {
        if (x<=0f) return 0f;
        if (x>=1f) return 1f;
        x1=Math.clamp(x1,0f,1f);
        x2=Math.clamp(x2,0f,1f);
        y1=Math.clamp(y1,-.5f,1.5f);
        y2=Math.clamp(y2,-.5f,1.5f);
        float u=x;
        for (int i=0;i<6;i++) {
            float o=1f-u;
            float bx=3f*o*o*u*x1+3f*o*u*u*x2+u*u*u;
            float dbx=3f*o*o*x1+6f*o*u*(x2-x1)+3f*u*u*(1f-x2);
            if (Math.abs(dbx)<1e-5f) break;
            u=Math.clamp(u-(bx-x)/dbx,0f,1f);
        }
        float o=1f-u;
        return 3f*o*o*u*y1+3f*o*u*u*y2+u*u*u;
    }

    /** Evaluates the current SystemDLC preset at raw progress [0,1] into a PoseStack. */
    void swing(float rawSwing,PoseStack stack,int direction,HumanoidArm arm) {
        int style=swingStyle.value;
        if (style<=0 || style>=PRESETS.length) return;
        var p=PRESETS[style];
        float mult=p.speed*.5f*(speed.value*.01f);
        float s=rawSwing<=0f?0f:mult==1f?rawSwing:swings[arm==HumanoidArm.RIGHT?0:1].at(rawSwing,mult,System.nanoTime());
        applyPreset(p,s,stack,direction);
    }

    /**
     * Exact SystemDLC applySwing (0x304210..0x304447):
     * T(anchor + move) * Rx(rx) * Ry(ry) * Rz(rz) * T(-anchor) * T(0.56, -0.52, -0.72).
     * Cancels Minecraft's pre-applied vanilla offset first so the result matches 1:1.
     */
    private static void applyPreset(SwingPreset p,float s,PoseStack stack,int direction) {
        if (p==null) return;
        float raw=s<=0f?0f:s>=1f?(p.back?0f:1f):p.back?(s<.5f?s*2f:(1f-s)*2f):s;
        float e=bezier(raw,p.x1,p.y1,p.x2,p.y2);
        var a=p.from;
        var b=p.to;
        float ax=a.ax+(b.ax-a.ax)*e, ay=a.ay+(b.ay-a.ay)*e, az=a.az+(b.az-a.az)*e;
        float mx=a.mx+(b.mx-a.mx)*e, my=a.my+(b.my-a.my)*e, mz=a.mz+(b.mz-a.mz)*e;
        float rx=a.rx+(b.rx-a.rx)*e, ry=a.ry+(b.ry-a.ry)*e, rz=a.rz+(b.rz-a.rz)*e;
        stack.translate(-direction*.56f,.52f,.72f);
        stack.translate((ax+mx)*direction,ay+my,az+mz);
        if (rx!=0f) stack.rotateDegrees(Axis.XP,rx);
        if (ry!=0f) stack.rotateDegrees(Axis.YP,ry*direction);
        if (rz!=0f) stack.rotateDegrees(Axis.ZP,rz*direction);
        stack.translate(-ax*direction,-ay,-az);
        stack.translate(direction*.56f,-.52f,-.72f);
    }

    /** Evaluates the current SystemDLC preset directly into a Matrix4f (used by the live preview). */
    void swingPreview(Matrix4f pose,float s) {
        int style=swingStyle.value;
        if (style<=0 || style>=PRESETS.length) return;
        var p=PRESETS[style];
        float raw=s<=0f?0f:s>=1f?(p.back?0f:1f):p.back?(s<.5f?s*2f:(1f-s)*2f):s;
        float e=bezier(raw,p.x1,p.y1,p.x2,p.y2);
        var a=p.from;
        var b=p.to;
        float ax=a.ax+(b.ax-a.ax)*e, ay=a.ay+(b.ay-a.ay)*e, az=a.az+(b.az-a.az)*e;
        float mx=a.mx+(b.mx-a.mx)*e, my=a.my+(b.my-a.my)*e, mz=a.mz+(b.mz-a.mz)*e;
        float rx=a.rx+(b.rx-a.rx)*e, ry=a.ry+(b.ry-a.ry)*e, rz=a.rz+(b.rz-a.rz)*e;
        pose.translate(-.56f,.52f,.72f);
        pose.translate(ax+mx,ay+my,az+mz);
        if (rx!=0f) pose.rotateX((float)Math.toRadians(rx));
        if (ry!=0f) pose.rotateY((float)Math.toRadians(ry));
        if (rz!=0f) pose.rotateZ((float)Math.toRadians(rz));
        pose.translate(-ax,-ay,-az);
        pose.translate(.56f,-.52f,-.72f);
    }

    // ---- The sleeves ----
    private static final class Sleeve {
        private Identifier skin;
        private boolean slim;
        private int depth;
        private HandMesh mesh;
    }
    private final Sleeve[] sleeves={new Sleeve(),new Sleeve()};
    private HandMesh.Picture picture;

    /** Draws the arm without its flat sleeve and the solid one over it. False while it is not ready. */
    boolean arm(AvatarRenderer<?> renderer,PoseStack stack,SubmitNodeCollector nodes,int light,Identifier skin,ModelPart part) {
        var player=Minecraft.getInstance().player;
        if (player==null) return false;
        if (picture==null || !picture.of(skin)) picture=new HandMesh.Picture(skin);
        var pixels=picture.pixels();
        if (pixels==null || picture.size()!=64) return false;
        boolean left=part==renderer.getModel().leftArm,slim=player.getSkin().model()==PlayerModelType.SLIM;
        var sleeve=sleeves[left?1:0];
        if (sleeve.mesh==null || !skin.equals(sleeve.skin) || sleeve.slim!=slim || sleeve.depth!=depth.value) {
            sleeve.skin=skin;
            sleeve.slim=slim;
            sleeve.depth=depth.value;
            sleeve.mesh=HandMesh.arm(pixels,left,slim,true,pixels());
        }
        var mesh=sleeve.mesh;
        Game.arm(renderer,stack,nodes,light,skin,part);
        if (mesh.quads==0) return true;
        stack.pushPose();
        part.translateAndRotate(stack);
        nodes.submitCustomGeometry(stack,RenderTypes.entityTranslucent(skin),(pose,out)->mesh.emit(pose,out,light));
        stack.popPose();
        return true;
    }

    // ---- The arm that holds an item ----
    private PlayerRenderState holder;
    private InteractionHand hand;
    private int kind;
    private static final int TOOL=0,BLOCK=1,TRIDENT=2,CROSSBOW=3,BOW=4,SHIELD=5;
    void holding(PlayerRenderState player,InteractionHand hand,ItemStack stack) {
        holder=player;
        this.hand=hand;
        kind=stack.is(Items.TRIDENT)?TRIDENT:stack.is(Items.CROSSBOW)?CROSSBOW:stack.is(Items.BOW)?BOW:stack.is(Items.SHIELD)?SHIELD:TOOL;
    }
    /** Before the item is drawn, in its pose. */
    void hold(FirstPersonHandsAndItemsRenderer renderer,ItemStackRenderState item,PoseStack stack,SubmitNodeCollector nodes,int light) {
        var player=holder;
        holder=null;
        if (player==null || item.isEmpty() || player.avatarRenderState==null || player.avatarRenderState.isInvisible) return;
        var arm=player.avatarRenderState.mainArm;
        if (hand==InteractionHand.OFF_HAND) arm=arm.getOpposite();
        float side=arm==HumanoidArm.RIGHT?1:-1;
        int resolved=kind==TOOL && item.usesBlockLight()?BLOCK:kind;
        // Apply ViewModel lift & horizontal offset in camera space.
        lift(stack.last().pose(),side,lift.value);
        if (sideOffset.value!=0) stack.last().pose().m30(stack.last().pose().m30()+sideOffset.value*.003f*side);
        // Attach the arm rigidly in the resting item frame so it swings WITH the sword instead of orbiting around it.
        var armPose=armFor(stack.last().pose(),side,resolved,lift.value,sideOffset.value);
        stack.pushPose();
        stack.last().pose().set(armPose);
        stack.last().normal().set(armPose);
        Game.hand(renderer,stack,nodes,light,arm,player);
        stack.popPose();
        // Scale only the item, keeping normal arm proportions.
        if (scale.value!=100) stack.last().pose().scale(scale.value*.01f);
    }

    /** Moves a pose up and to the middle, in the space of the eyes. */
    static Matrix4f lift(Matrix4f item,float side,int percent) {
        float part=percent*.01f;
        return item.m30(item.m30()-.10f*side*part).m31(item.m31()+.36f*part).m32(item.m32()-.10f*part);
    }

    /** Applies ViewModel lift, mirrored horizontal offset, and scale to an item pose. */
    static Matrix4f place(Matrix4f item,float side,int liftPercent,int sidePercent,int scalePercent) {
        lift(item,side,liftPercent);
        if (sidePercent!=0) item.m30(item.m30()+sidePercent*.003f*side);
        if (scalePercent!=100) item.scale(scalePercent*.01f);
        return item;
    }

    /**
     * Rigidly attaches the arm to the current item pose using the resting grip transform,
     * so the hand and forearm swing together with the sword instead of twisting around the handle.
     */
    static Matrix4f armFor(Matrix4f currentItem,float side,int kind,int liftPercent,int sidePercent) {
        var rest=new Matrix4f().translate(side*.56f,-.52f,-.72f);
        lift(rest,side,liftPercent);
        if (sidePercent!=0) rest.m30(rest.m30()+sidePercent*.003f*side);
        var restArm=grip(rest,side,kind);
        var localArm=rest.invert().mul(restArm);
        return new Matrix4f(currentItem).mul(localArm);
    }

    /**
     * The pose of an arm whose hand is at the handle of an item. The arm comes from the lower corner of the screen, whatever the
     * item does, as a real one would.
     */
    static Matrix4f grip(Matrix4f item,float side,int kind) {
        var handle=item.transformPosition(switch(kind) {
            case BLOCK -> new Vector3f(-.12f*side,-.15f,.25f);
            case TRIDENT -> new Vector3f(.30f*side,-.03f,.03f);
            case CROSSBOW -> new Vector3f(.16f*side,-.06f,0);
            case BOW -> new Vector3f(.12f*side,-.08f,.02f);
            case SHIELD -> new Vector3f(.18f*side,-.05f,.04f);
            default -> new Vector3f(.07f*side,-.075f,-.02f);
        });
        var along=new Vector3f(handle).sub(.80f*side,-1.16f,.02f).normalize();
        // The upper side of the arm looks up and a little to the middle.
        var across=new Vector3f(1,.30f*side,0);
        across.sub(new Vector3f(along).mul(across.dot(along))).normalize().negate();
        var back=new Vector3f(across).cross(along);
        var pose=new Matrix4f(across.x,across.y,across.z,0,along.x,along.y,along.z,0,back.x,back.y,back.z,0,handle.x,handle.y,handle.z,1);
        // The middle of the hand, then what the model of the player adds by itself.
        return pose.translate(side/16,-8.4f/16,0).rotateZ(-.1f*side).translate(5*side/16,-2f/16,0);
    }

    // ---- Private methods of the game ----
    private static final class Game {
        private static final MethodHandle ARM,HAND;
        static {
            try {
                var lookup=MethodHandles.lookup();
                ARM=MethodHandles.privateLookupIn(AvatarRenderer.class,lookup).findVirtual(AvatarRenderer.class,"renderHand",
                        MethodType.methodType(void.class,PoseStack.class,SubmitNodeCollector.class,int.class,Identifier.class,ModelPart.class,boolean.class));
                HAND=MethodHandles.privateLookupIn(FirstPersonHandsAndItemsRenderer.class,lookup).findVirtual(FirstPersonHandsAndItemsRenderer.class,"renderPlayerHand",
                        MethodType.methodType(void.class,PoseStack.class,SubmitNodeCollector.class,int.class,HumanoidArm.class,PlayerRenderState.class));
            } catch (ReflectiveOperationException missing) { throw new ExceptionInInitializerError(missing); }
        }
        static void arm(AvatarRenderer<?> renderer,PoseStack stack,SubmitNodeCollector nodes,int light,Identifier skin,ModelPart part) {
            try { ARM.invoke(renderer,stack,nodes,light,skin,part,false); }
            catch (Throwable failed) { throw new IllegalStateException(failed); }
        }
        static void hand(FirstPersonHandsAndItemsRenderer renderer,PoseStack stack,SubmitNodeCollector nodes,int light,HumanoidArm arm,PlayerRenderState player) {
            try { HAND.invoke(renderer,stack,nodes,light,arm,player); }
            catch (Throwable failed) { throw new IllegalStateException(failed); }
        }
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ARMS; }
}
