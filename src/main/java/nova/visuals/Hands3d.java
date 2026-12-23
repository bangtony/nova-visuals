package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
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
    final Options what=add(new Options("what",names("Arms hold items","3D sleeves"),icons(MenuIcon.HANDS,MenuIcon.CUBE),true,true));
    /** The game keeps the handles at the lower edge of the screen, where no arm can be seen. */
    final Slider lift=add(only(()->what.on(HOLD),new Slider("lift","Height","%",0,100,50,5)));
    final Slider depth=add(only(()->what.on(SLEEVES),new Slider("depth","Sleeve depth","%",10,100,50,5)));

    Hands3d() {
        super("hands_3d","Hands 3D",MenuIcon.CUBE,
                "Your arms hold the items, and the sleeves of your skin stand out in 3D.",
                "hands arms sleeves skin layers viewmodel 3d руки рукава шари скіна слои скина");
    }
    /** In pixels of the skin. */
    float pixels() { return depth.value*.012f; }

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
    private static final int TOOL=0,BLOCK=1,TRIDENT=2,CROSSBOW=3;
    void holding(PlayerRenderState player,InteractionHand hand,ItemStack stack) {
        holder=player;
        this.hand=hand;
        kind=stack.is(Items.TRIDENT)?TRIDENT:stack.is(Items.CROSSBOW)?CROSSBOW:TOOL;
    }
    /** Before the item is drawn, in its pose. */
    void hold(FirstPersonHandsAndItemsRenderer renderer,ItemStackRenderState item,PoseStack stack,SubmitNodeCollector nodes,int light) {
        var player=holder;
        holder=null;
        if (player==null || item.isEmpty() || player.avatarRenderState==null || player.avatarRenderState.isInvisible) return;
        var arm=player.avatarRenderState.mainArm;
        if (hand==InteractionHand.OFF_HAND) arm=arm.getOpposite();
        // The item goes along.
        lift(stack.last().pose(),arm==HumanoidArm.RIGHT?1:-1,lift.value);
        stack.pushPose();
        stack.last().pose().set(grip(stack.last().pose(),arm==HumanoidArm.RIGHT?1:-1,kind==TOOL && item.usesBlockLight()?BLOCK:kind));
        stack.last().normal().set(stack.last().pose());
        Game.hand(renderer,stack,nodes,light,arm,player);
        stack.popPose();
    }

    /** Moves a pose up and to the middle, in the space of the eyes. */
    static Matrix4f lift(Matrix4f item,float side,int percent) {
        float part=percent*.01f;
        return item.m30(item.m30()-.10f*side*part).m31(item.m31()+.36f*part).m32(item.m32()-.10f*part);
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
