package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** How held items move with a hit. With Combo the arm of the player holds them, otherwise it stays out of sight as in Minecraft. */
final class Hands3d extends Panel {
    static final int SWING_VANILLA=0,SWING_COMBO=1;
    final Choice swingStyle=add(new Choice("swing",
            names("Vanilla","Combo","Block Hit","Bonk","360°","Slash","Swipe","Sweep","Wide","Stab"),
            icons(MenuIcon.SMOOTH,MenuIcon.COMBO,MenuIcon.BLOCK,MenuIcon.HAMMER,MenuIcon.TURN,MenuIcon.SWORDS,MenuIcon.ARC,MenuIcon.RISE,MenuIcon.EXPAND,MenuIcon.ARROWS),
            SWING_VANILLA));

    final SwingEditor editor=new SwingEditor(this);

    record Keyframe(float ax,float ay,float az,float mx,float my,float mz,float rx,float ry,float rz) {}
    record SwingPreset(float x1,float y1,float x2,float y2,boolean back,Keyframe from,Keyframe to,float speed) {}
    /** All 8 built-in presets verbatim from systemdlc.offline.dll table 0x69e640 (shifted by Combo at index 1). */
    static final SwingPreset[] PRESETS={
            null,
            null, // SWING_COMBO, see ComboSwing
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

    Hands3d() {
        super("hands_3d","Swing Animation",MenuIcon.SWORDS,
                "Customize the movement of held items and save your own swings.",
                "hands arms 3d swing slash block bonk combo взмах удар рука анимация");
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ARMS; }

    @Override void loaded(java.util.Properties p) { editor.load(p); }
    @Override void saved(java.util.Properties p) { editor.save(p); }
    @Override void previewClosed() { SwingArt.release(); }
    @Override void restored() { editor.open(); editor.active=PRESETS[6]; }
    boolean hasSwing() { return enabled && swingStyle.value!=SWING_VANILLA; }

    /** Solves cubic-bezier(x1,y1,x2,y2) for progress x in [0,1]. Allows Y overshoot in [-0.5, 1.5]. */
    static float bezier(float x,float x1,float y1,float x2,float y2) {
        if (x<=0f) return 0f;
        if (x>=1f) return 1f;
        x1=Math.clamp(x1,0f,1f);
        x2=Math.clamp(x2,0f,1f);
        y1=Math.clamp(y1,-.5f,1.5f);
        y2=Math.clamp(y2,-.5f,1.5f);
        // Newton, kept inside of the part that holds the answer: the slope of a steep curve can be zero.
        float u=x,low=0f,high=1f;
        for (int i=0;i<24;i++) {
            float o=1f-u;
            float miss=3f*o*o*u*x1+3f*o*u*u*x2+u*u*u-x;
            if (Math.abs(miss)<1e-5f) break;
            if (miss>0) high=u; else low=u;
            float slope=3f*o*o*x1+6f*o*u*(x2-x1)+3f*u*u*(1f-x2);
            float next=slope>1e-4f?u-miss/slope:-1f;
            u=next>low && next<high?next:(low+high)*.5f;
        }
        float o=1f-u;
        return 3f*o*o*u*y1+3f*o*u*u*y2+u*u*u;
    }

    /** Where the handle of a held thing is, from its own pose. Tools are drawn by the picture of the video, others keep their own pose. */
    private enum Hold {
        TOOL(.07f,-.075f,-.02f),ITEM(.07f,-.075f,-.02f),BLOCK(-.12f,-.15f,.25f),TRIDENT(.30f,-.03f,.03f),CROSSBOW(.16f,-.06f,0);
        final float x,y,z;
        Hold(float x,float y,float z) { this.x=x; this.y=y; this.z=z; }
    }
    /** Where Minecraft puts an item before it turns it. */
    private static final float X=.56f,Y=-.52f,Z=-.72f;

    /** What one hand does. */
    private static final class Hand {
        final ComboSwing combo=new ComboSwing();
        final Matrix4f previous=new Matrix4f(),motion=new Matrix4f();
        LivingEntity.SwingDescription swing;
        Item item;
        long start,seen,hit;
        float last;
        int style;
        /** How far the arm has taken the item: not at all while it is eaten, drawn or thrown. */
        float grip;
        boolean chop;
        /** Minecraft lowers an item after a hit that missed, as if it was a new one. Until it is back up the swing holds it where it belongs. */
        boolean missed;
        float raised;
    }
    private final Hand[] hands={new Hand(),new Hand()};
    private PlayerRenderState holder;
    private HumanoidArm submitted;
    private Hold hold=Hold.ITEM;
    private boolean main,free;
    private float lowered;

    /** A hit begins with a new description of the swing, or with the progress starting over. */
    void swing(float raw,HumanoidArm arm) {
        var hand=hands[arm==HumanoidArm.RIGHT?0:1];
        var player=Minecraft.getInstance().player;
        var current=player==null?null:player.getCurrentSwing();
        if (current!=null ? current!=hand.swing : raw>0 && (hand.last==0 || raw<hand.last-.1f)) {
            int side=arm==HumanoidArm.RIGHT?1:-1;
            if (swingStyle.value==SWING_COMBO) hand.combo.hit(hand.chop,editor.comboSpeed());
            else {
                long now=System.nanoTime();
                sample(hand,now,side);
                hand.previous.set(hand.motion);
                hand.start=now;
            }
            hand.style=swingStyle.value;
            hand.hit=System.nanoTime();
            hand.missed=true;
        }
        hand.last=raw;
        hand.swing=current;
    }

    /** Before Minecraft poses the item of a hand. */
    void begin(PlayerRenderState player,InteractionHand which,ItemStack stack,float lowered,boolean using) {
        var state=player.avatarRenderState;
        main=which==InteractionHand.MAIN_HAND;
        submitted=main?state.mainArm:state.mainArm.getOpposite();
        holder=player;
        free=!using && !state.isAutoSpinAttack;
        this.lowered=lowered;
        var hand=hands[submitted==HumanoidArm.RIGHT?0:1];
        if (stack.getItem()!=hand.item) {
            // The old item is gone, and its hit with it.
            hand.item=stack.getItem();
            hand.start=0;
            hand.combo.stop();
            hand.missed=false;
            hand.raised=0;
        }
        var own=Minecraft.getInstance().player;
        if (hand.missed && (lowered<.01f && System.nanoTime()-hand.hit>300_000_000L || own==null || own.isHandsBusy()
                || own.getItemInHand(which).getItem()!=hand.item)) hand.missed=false;
        boolean blade=stack.is(ItemTags.SWORDS),tool=stack.is(ItemTags.AXES) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES);
        // Only a sword cuts to the sides. At the end of such a cut a block would be out of sight.
        hand.chop=!blade;
        hold=blade || tool?Hold.TOOL:stack.is(Items.TRIDENT)?Hold.TRIDENT:stack.is(Items.CROSSBOW)?Hold.CROSSBOW:Hold.ITEM;
        // A spear has a thrust of its own.
        if (stack.is(ItemTags.SPEARS)) submitted=null;
    }

    private static final Matrix4f POSE=new Matrix4f();
    private static final Vector3f PLACE=new Vector3f();
    private static final Quaternionf TURN=new Quaternionf();
    private final ComboSwing.Pose held=new ComboSwing.Pose();

    /** In the pose of the item, right before it is drawn. */
    void apply(FirstPersonHandsAndItemsRenderer renderer,ItemStackRenderState item,PoseStack stack,SubmitNodeCollector nodes,int light) {
        var arm=submitted;
        var player=holder;
        submitted=null;
        holder=null;
        if (arm==null || player==null || item.isEmpty() || !hasSwing()) return;
        int side=arm==HumanoidArm.RIGHT?1:-1;
        var hand=hands[side==1?0:1];
        long now=System.nanoTime();
        float passed=Math.min(.05f,(now-hand.seen)*1e-9f);
        hand.seen=now;
        hand.raised=Math.clamp(hand.raised+(hand.missed && free?passed:-passed)/.06f,0f,1f);
        if (hand.raised>0) stack.translate(0,.6f*lowered*hand.raised,0);
        if (swingStyle.value!=SWING_COMBO) {
            hand.grip=0;
            if (!free || hand.start==0 || hand.style!=swingStyle.value) return;
            sample(hand,now,side);
            stack.mulPose(hand.motion);
            return;
        }
        var kind=hold==Hold.ITEM && item.usesBlockLight()?Hold.BLOCK:hold;
        float step=passed/.13f;
        boolean grips=main && free && kind!=Hold.CROSSBOW && !player.avatarRenderState.isInvisible;
        hand.grip=Math.clamp(hand.grip+(grips?step:-step),0f,1f);
        var pose=hand.combo.pose(editor.comboSpeed());
        if (hand.grip==0) {
            if (free) stack.mulPose(ComboSwing.motion(pose,side,kind.x,kind.y,kind.z,POSE));
            else hand.combo.stop();
            return;
        }
        // A block or an apple is bigger than a hilt, it is held a little lower.
        if (kind!=Hold.TOOL) pose.hand.add(.01f,-.09f,-.05f);
        float taken=hand.grip*hand.grip*(3-2*hand.grip);
        // The arm comes from below and leaves there.
        held.set(pose);
        held.hand.fma((1-taken)*.7f,pose.arm);
        stack.pushPose();
        stack.translate(-X*side,-Y,-Z);
        stack.mulPose(ComboSwing.arm(held,side,POSE));
        Game.hand(renderer,stack,nodes,light,arm,player);
        stack.popPose();
        ComboSwing.item(pose,side,kind.x,kind.y,kind.z,kind==Hold.TOOL,POSE);
        POSE.m30(POSE.m30()-X*side).m31(POSE.m31()-Y).m32(POSE.m32()-Z);
        if (taken<1) {
            POSE.getTranslation(PLACE).mul(taken);
            POSE.getUnnormalizedRotation(TURN);
            if (TURN.w<0) TURN.mul(-1);
            float w=TURN.w*taken+1-taken,l=1/(float)Math.sqrt((TURN.x*TURN.x+TURN.y*TURN.y+TURN.z*TURN.z)*taken*taken+w*w);
            POSE.translationRotate(PLACE.x,PLACE.y,PLACE.z,TURN.x*taken*l,TURN.y*taken*l,TURN.z*taken*l,w*l);
        }
        stack.mulPose(POSE);
    }

    /** The motion of a preset at a time. A hit that interrupts another one, or a swing that does not begin at rest, is led in and out. */
    private void sample(Hand hand,long now,int side) {
        var out=hand.motion.identity();
        float s=hand.start==0?1:(now-hand.start)*1e-9f/editor.seconds();
        if (s>=1 || hand.style<=SWING_COMBO) {
            hand.previous.identity();
            return;
        }
        eased(out,editor.active,s,side,hand.previous);
    }
    private static final Matrix4f STILL=new Matrix4f(),EDGE=new Matrix4f();
    private static final Vector3f FROM=new Vector3f(),TO=new Vector3f();
    private static final Quaternionf BEFORE=new Quaternionf(),AFTER=new Quaternionf();
    private static final float LEAD=.15f;
    private static void eased(Matrix4f out,SwingPreset p,float s,int side,Matrix4f before) {
        transform(out,p,s,side);
        if (s<LEAD) {
            transform(EDGE.identity(),p,0,side);
            if (!EDGE.equals(before,.002f)) blend(before,out,s/LEAD);
        } else if (s>1-LEAD) {
            transform(EDGE.identity(),p,1,side);
            if (!EDGE.equals(STILL,.002f)) blend(STILL,out,(1-s)/LEAD);
        }
    }
    /** Goes from one pose to the other, which gets the result. */
    private static void blend(Matrix4f from,Matrix4f to,float t) {
        t=t*t*(3-2*t);
        from.getTranslation(FROM).lerp(to.getTranslation(TO),t);
        from.getNormalizedRotation(BEFORE).slerp(to.getNormalizedRotation(AFTER),t);
        to.translationRotate(FROM.x,FROM.y,FROM.z,BEFORE);
    }

    /** For the previews: the pose of a sword in the right hand, and of the arm with Combo. A paused swing shows its frames as they are. */
    boolean swingPreview(Matrix4f pose,Matrix4f arm,float phase,boolean editing) {
        if (swingStyle.value==SWING_COMBO) {
            ComboSwing.at(editing?editor.step:ComboSwing.RIGHT,phase*ComboSwing.SECONDS,held);
            ComboSwing.item(held,1,Hold.TOOL.x,Hold.TOOL.y,Hold.TOOL.z,true,pose);
            ComboSwing.arm(held,1,arm);
            return true;
        }
        pose.identity();
        if (swingStyle.value>1 && (editing || phase>0)) {
            if (editing && editor.still()) transform(pose,editor.active,phase,1);
            else eased(pose,editor.active,phase,1,STILL);
        }
        pose.translateLocal(X,Y,Z);
        return false;
    }

    // ---- A private method of the game ----
    private static final class Game {
        private static final MethodHandle HAND;
        static {
            try {
                HAND=MethodHandles.privateLookupIn(FirstPersonHandsAndItemsRenderer.class,MethodHandles.lookup()).findVirtual(FirstPersonHandsAndItemsRenderer.class,"renderPlayerHand",
                        MethodType.methodType(void.class,PoseStack.class,SubmitNodeCollector.class,int.class,HumanoidArm.class,PlayerRenderState.class));
            } catch (ReflectiveOperationException missing) { throw new ExceptionInInitializerError(missing); }
        }
        static void hand(FirstPersonHandsAndItemsRenderer renderer,PoseStack stack,SubmitNodeCollector nodes,int light,HumanoidArm arm,PlayerRenderState player) {
            try { HAND.invokeExact(renderer,stack,nodes,light,arm,player); }
            catch (Throwable failed) { throw new IllegalStateException(failed); }
        }
    }

    private static void transform(Matrix4f pose,SwingPreset p,float s,int side) {
        float raw=p.back?1-Math.abs(2*s-1):s;
        float e=bezier(raw,p.x1,p.y1,p.x2,p.y2);
        var a=p.from;
        var b=p.to;
        float ax=a.ax+(b.ax-a.ax)*e, ay=a.ay+(b.ay-a.ay)*e, az=a.az+(b.az-a.az)*e;
        float mx=a.mx+(b.mx-a.mx)*e, my=a.my+(b.my-a.my)*e, mz=a.mz+(b.mz-a.mz)*e;
        float rx=a.rx+(b.rx-a.rx)*e, ry=a.ry+(b.ry-a.ry)*e, rz=a.rz+(b.rz-a.rz)*e;
        float r=(float)Math.PI/180;
        pose.translate((ax+mx-.56f)*side,ay+my+.52f,az+mz+.72f)
            .rotateXYZ(rx*r,ry*r*side,rz*r*side).translate((.56f-ax)*side,-.52f-ay,-.72f-az);
    }
}
