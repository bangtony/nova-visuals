package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Where the hands are, how they are turned and how big they are. With the chat open the mouse takes them like any other thing
 * on the screen, and the window has the same values as numbers. Everything a hand does stays as it is, only somewhere else.
 */
final class ViewModel extends Panel {
    private static final int X=0,Y=1,DEPTH=2,PITCH=3,YAW=4,ROLL=5,SIZE=6,VALUES=7;
    private static final int[] LEAST={-150,-120,-40,-180,-90,-180,20},MOST={150,120,200,180,90,180,250};
    private static final int POSITION=0,ROTATION=1,SCALE=2,EACH=0,HINTS=1;
    private static final String[] NAMES={"main","off"};

    /** The values of the window: hundredths of a block, degrees and percent. */
    private static final class Place {
        final float[] v=new float[VALUES];
        Place() { v[SIZE]=100; }
        Place(Place from) { System.arraycopy(from.v,0,v,0,VALUES); }
        void set(int at,float value) { v[at]=Math.clamp(value,LEAST[at],MOST[at]); }
        boolean home() {
            for (int i=0;i<VALUES;i++) if (v[i]!=(i==SIZE?100:0)) return false;
            return true;
        }
        Quaternionf turn(Quaternionf to) { return to.rotationXYZ(rad(v[PITCH]),rad(v[YAW]),rad(v[ROLL])); }
        void turned(Quaternionf by) {
            by.normalize().getEulerAnglesXYZ(ANGLES);
            set(PITCH,deg(ANGLES.x));
            set(YAW,deg(ANGLES.y));
            set(ROLL,deg(ANGLES.z));
        }
        String write() {
            var out=new StringBuilder();
            for (int i=0;i<VALUES;i++) out.append(i==0?"":",").append(Math.round(v[i]*100)/100f);
            return out.toString();
        }
        static Place read(String from) {
            if (from==null) return null;
            var parts=from.split(",");
            var place=new Place();
            try { for (int i=0;i<Math.min(VALUES,parts.length);i++) {
                float value=Float.parseFloat(parts[i]);
                if (Float.isFinite(value)) place.set(i,value);
            } } catch (NumberFormatException e) { return null; }
            return place;
        }
    }
    private static final Vector3f ANGLES=new Vector3f();
    private static float rad(float degrees) { return (float)Math.toRadians(degrees); }
    private static float deg(float angle) { return (float)Math.toDegrees(angle); }

    /** What is drawn now, on its way to a place. */
    private static final class Pose {
        float x,y,z,size=1;
        final Quaternionf turn=new Quaternionf();
        private final Quaternionf goal=new Quaternionf();
        void toward(Place to,float k) {
            float tx=to.v[X]*.01f,ty=to.v[Y]*.01f,tz=-to.v[DEPTH]*.01f,ts=to.v[SIZE]*.01f;
            to.turn(goal);
            if (k>=1 || Math.abs(tx-x)+Math.abs(ty-y)+Math.abs(tz-z)+Math.abs(ts-size)<.0004f && Math.abs(turn.dot(goal))>.9999999f) {
                x=tx;
                y=ty;
                z=tz;
                size=ts;
                turn.set(goal);
                return;
            }
            x+=(tx-x)*k;
            y+=(ty-y)*k;
            z+=(tz-z)*k;
            size+=(ts-size)*k;
            turn.slerp(goal,k);
        }
        boolean still() { return x==0 && y==0 && z==0 && size==1 && turn.x==0 && turn.y==0 && turn.z==0; }
    }

    /** The outline of a hand on the screen: a hull around every thing in it. From -1 to 1, up is positive. */
    private static final class Shape {
        private static final int MOST=2048,SIDES=32;
        private static final float[] COS=new float[SIDES],SIN=new float[SIDES];
        static {
            for (int i=0;i<SIDES;i++) {
                COS[i]=(float)Math.cos(2*Math.PI*i/SIDES);
                SIN[i]=(float)Math.sin(2*Math.PI*i/SIDES);
            }
        }
        private float[] points=new float[256];
        private final int[] ends=new int[8];
        private int groups,count;
        /** The hulls, ready to be asked. */
        private final float[][] hulls=new float[8][2*SIDES];
        private final float[] whole=new float[2*SIDES];
        private int ready;
        float left,right,low,high;
        /** The smallest turned box around everything: the middle, the direction of its first side, and half of both sides. In halves of the height. */
        final float[] around=new float[6];
        /** Drawn since the last look at it. */
        boolean fresh;

        void clear() {
            groups=count=0;
            fresh=false;
        }
        void add(float x,float y) {
            if (count>=MOST) return;
            if (2*count+2>points.length) points=Arrays.copyOf(points,points.length*2);
            points[2*count]=x;
            points[2*count+1]=y;
            count++;
        }
        void close() {
            if (groups<ends.length && count-(groups==0?0:ends[groups-1])>=3) {
                ends[groups++]=count;
                fresh=true;
            } else count=groups==0?0:ends[groups-1];
        }
        /** Once for every frame. */
        void look() {
            ready=0;
            left=low=9;
            right=high=-9;
            if (!fresh) return;
            fresh=false;
            for (int i=0,from=0;i<groups;from=ends[i++]) hull(from,ends[i],hulls[ready++]);
            for (int i=0;i<2*count;i+=2) {
                left=Math.min(left,points[i]);
                right=Math.max(right,points[i]);
                low=Math.min(low,points[i+1]);
                high=Math.max(high,points[i+1]);
            }
        }
        /** The middle of what can be seen, in the picture. */
        float centerX(int width) { return (Math.clamp(left,-1,1)+Math.clamp(right,-1,1)+2)*.25f*width; }
        float centerY(int height) { return (2-Math.clamp(low,-1,1)-Math.clamp(high,-1,1))*.25f*height; }
        void fit(float aspect) {
            var h=hull(0,count,whole);
            float best=Float.MAX_VALUE;
            for (int k=0;k<h.length;k+=2) {
                int next=(k+2)%h.length;
                float dx=(h[next]-h[k])*aspect,dy=h[next+1]-h[k+1],length=(float)Math.sqrt(dx*dx+dy*dy);
                if (length<1e-4f) continue;
                dx/=length;
                dy/=length;
                float a0=9e9f,a1=-9e9f,b0=9e9f,b1=-9e9f;
                for (int i=0;i<h.length;i+=2) {
                    float x=h[i]*aspect,y=h[i+1],a=x*dx+y*dy,b=y*dx-x*dy;
                    a0=Math.min(a0,a);
                    a1=Math.max(a1,a);
                    b0=Math.min(b0,b);
                    b1=Math.max(b1,b);
                }
                float area=(a1-a0)*(b1-b0);
                if (area>=best) continue;
                best=area;
                float a=(a0+a1)*.5f,b=(b0+b1)*.5f;
                around[0]=a*dx-b*dy;
                around[1]=a*dy+b*dx;
                around[2]=dx;
                around[3]=dy;
                around[4]=(a1-a0)*.5f;
                around[5]=(b1-b0)*.5f;
            }
        }
        /** The farthest points in all directions, one after another against the clock. */
        private float[] hull(int from,int to,float[] out) {
            int n=0;
            for (int d=0;d<SIDES;d++) {
                float dx=COS[d],dy=SIN[d],best=-Float.MAX_VALUE;
                int far=from;
                for (int i=from;i<to;i++) {
                    float along=points[2*i]*dx+points[2*i+1]*dy;
                    if (along<=best) continue;
                    best=along;
                    far=i;
                }
                out[n++]=points[2*far];
                out[n++]=points[2*far+1];
            }
            return out;
        }
        /** The hulls run against the clock. A thin thing is caught from this far beside it, too. The unit of both axes is half of the height. */
        boolean inside(float x,float y,float aspect,float margin) {
            for (int i=0;i<ready;i++) {
                var h=hulls[i];
                boolean in=true;
                for (int k=0;k<h.length && in;k+=2) {
                    int next=(k+2)%h.length;
                    float dx=(h[next]-h[k])*aspect,dy=h[next+1]-h[k+1],length=(float)Math.sqrt(dx*dx+dy*dy);
                    if (length>1e-5f && dx*(y-h[k+1])-dy*(x-h[k])*aspect<-margin*length) in=false;
                }
                if (in) return true;
            }
            return false;
        }
        boolean seen() { return ready>0; }
    }

    private static final class Hand {
        final Pose pose=new Pose();
        final Shape shape=new Shape();
        /** The middle of the thing in this hand while it rests, before it is put somewhere else. It is turned around this point. */
        final Vector3f middle=new Vector3f();
        Item item;
        String key;
        /** Where it has to go. Asked again after a change of the settings. */
        Place goal;
        int asked=-1;
        long last;
        float glow;
        boolean hot,unknown;
    }
    private final Hand[] hands={new Hand(),new Hand()};
    private final Place[] common={new Place(),new Place()};
    @SuppressWarnings("unchecked") private final Map<String,Place>[] own=new Map[]{new HashMap<String,Place>(),new HashMap<String,Place>()};
    /** Middles that are known, so that the first frame of an item is right. */
    private final HashMap<Item,Vector3f> middles=new HashMap<>();
    private int revision;

    // ---- The window ----
    private final Choice hand=add(new Choice("hand",names("Main hand","Off hand"),icons(MenuIcon.HANDS,MenuIcon.SHIELD),0));
    private final Choice group=add(new Choice("group",names("Position","Rotation","Scale"),icons(MenuIcon.MOVE,MenuIcon.TURN,MenuIcon.EXPAND),POSITION));
    private final Dial[] dials={dial(X,POSITION,"Offset X","%"),dial(Y,POSITION,"Offset Y","%"),dial(DEPTH,POSITION,"Depth","%"),
            dial(PITCH,ROTATION,"Pitch","°"),dial(YAW,ROTATION,"Yaw","°"),dial(ROLL,ROTATION,"Roll","°"),dial(SIZE,SCALE,"Scale","%")};
    private final Options what=add(new Options("what",names("Each item on its own","Hints in the chat"),icons(MenuIcon.INVENTORY,MenuIcon.CHAT),false,true));

    /** A slider for one value of the chosen hand. */
    private final class Dial extends Slider {
        final int at;
        Dial(int at,String label,String unit) {
            super("",label,unit,LEAST[at],MOST[at],at==SIZE?100:0,1);
            this.at=at;
        }
        @Override boolean set(int next) {
            if (!super.set(next)) return false;
            write(hand.value).set(at,value);
            return true;
        }
        // The places have a line of their own in the settings.
        @Override void reset() {}
        @Override void load(Properties p,String name) {}
        @Override void save(Properties p,String name) {}
    }
    private Dial dial(int at,int part,String label,String unit) { return add(only(()->group.value==part,new Dial(at,label,unit))); }

    ViewModel() {
        super("view_model","View Model",MenuIcon.VIEW_MODEL,
                "Open the chat and take the item in your hand with the mouse: move it, turn it and change its size.",
                "viewmodel view model hand item position rotation scale offset size рука предмет положення поворот розмір позиція обертання положение размер вращение");
        sync();
    }
    @Override boolean folds() { return true; }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.VIEW; }
    /** The sliders show the place of the chosen hand. */
    private void sync() {
        if (dials==null) return;
        var from=goal(hand.value);
        for (var dial:dials) dial.value=Math.round(from.v[dial.at]);
    }
    @Override void changed() {
        revision++;
        sync();
    }
    @Override void restored() {
        for (int i=0;i<2;i++) {
            common[i]=new Place();
            own[i].clear();
        }
        revision++;
        sync();
    }
    @Override void loaded(Properties p) {
        for (int i=0;i<2;i++) {
            var place=Place.read(p.getProperty(id+"."+NAMES[i]));
            common[i]=place==null?new Place():place;
            own[i].clear();
            String start=id+".item."+NAMES[i]+".";
            for (var name:p.stringPropertyNames()) {
                if (!name.startsWith(start)) continue;
                place=Place.read(p.getProperty(name));
                if (place!=null) own[i].put(name.substring(start.length()),place);
            }
        }
        revision++;
        sync();
    }
    @Override void saved(Properties p) {
        for (int i=0;i<2;i++) {
            p.setProperty(id+"."+NAMES[i],common[i].write());
            for (var one:own[i].entrySet()) p.setProperty(id+".item."+NAMES[i]+"."+one.getKey(),one.getValue().write());
        }
    }

    /** The place of a hand with the thing that it holds now. */
    private Place goal(int which) {
        var h=hands[which];
        if (h.goal==null || h.asked!=revision) {
            var place=what!=null && what.on(EACH) && h.key!=null?own[which].get(h.key):null;
            h.goal=place==null?common[which]:place;
            h.asked=revision;
        }
        return h.goal;
    }
    /** The same to be changed. An item that has none of its own gets one. */
    private Place write(int which) {
        var h=hands[which];
        var from=goal(which);
        if (!what.on(EACH) || h.key==null || from!=common[which]) return from;
        own[which].put(h.key,new Place(from));
        h.goal=null;
        return goal(which);
    }

    // ---- The preview. Both hands hold the sword of the other windows ----
    private final Pose[] shown={new Pose(),new Pose()};
    private long previewed;
    int chosen() { return hand.value; }
    /** Before the hands of a picture. */
    void stage() {
        long now=System.nanoTime();
        float k=now-previewed>300_000_000L?1:(float)-Math.expm1(-16e-9*(now-previewed));
        previewed=now;
        for (int i=0;i<2;i++) shown[i].toward(goal(i),k);
    }
    Matrix4f stage(int which,Matrix4f to) {
        float mx=which==0?.63f:-.63f,my=-.32f,mz=-.65f;
        var p=shown[which];
        return to.translate(mx+p.x,my+p.y,mz+p.z).rotate(p.turn).scale(p.size).translate(-mx,-my,-mz);
    }
    HandHighlight.Look edge() { return new HandHighlight.Look(2,0,false,light(),.95f,null); }
    static final HandHighlight.Look PLAIN=new HandHighlight.Look(0,0,false,0,0,null);
    /** The accent, close to white. */
    private static int light() { return Wings.mix(HudSettings.style().visibleAccent()&0xffffff,0xffffff,.55); }

    // ---- The game ----
    private PoseStack pushed;
    private Hand current;
    private float side=1,lens=1,aspect=1;
    /** The chat is open and wants to know where the hands are. */
    private boolean open;
    private final Matrix4f place=new Matrix4f();
    private final Vector3f point=new Vector3f();

    /** Before Minecraft poses a hand, with everything that comes after it. */
    void begin(PlayerRenderState player,InteractionHand which,ItemStack stack,PoseStack poses) {
        int index=which==InteractionHand.MAIN_HAND?0:1;
        var h=current=hands[index];
        var arm=index==0?player.avatarRenderState.mainArm:player.avatarRenderState.mainArm.getOpposite();
        side=arm==HumanoidArm.RIGHT?1:-1;
        long now=System.nanoTime();
        double dt=(now-h.last)*1e-9;
        h.last=now;
        boolean jump=dt>.5;
        if (h.item!=stack.getItem()) {
            h.item=stack.getItem();
            h.key=BuiltInRegistries.ITEM.getKey(h.item).toString();
            h.goal=null;
            jump=true;
            var middle=middles.get(h.item);
            h.unknown=middle==null;
            // An arm or a map, or the usual place of an item until it has been seen.
            if (middle!=null) h.middle.set(middle);
            else h.middle.set(stack.isEmpty()?.66f:.6f,stack.isEmpty()?-.55f:-.4f,-.7f);
            if (index==hand.value) sync();
        }
        dt=Math.min(dt,.1);
        h.pose.toward(goal(index),jump?1:(float)-Math.expm1(-(held==index?70:16)*dt));
        h.glow=HudText.toward(h.glow,open && h.hot,dt,.10,.18);
        if (open) {
            h.shape.clear();
            var game=Minecraft.getInstance().gameRenderer.gameRenderState();
            lens=1/(float)Math.tan(rad(game.levelRenderState.cameraRenderState.hudFov)*.5f);
            aspect=game.windowRenderState.width/(float)Math.max(1,game.windowRenderState.height);
        }
        pushed=null;
        var p=h.pose;
        if (p.still()) return;
        float mx=h.middle.x*side,my=h.middle.y,mz=h.middle.z;
        poses.pushPose();
        poses.translate(mx+p.x,my+p.y,mz+p.z);
        poses.rotate(p.turn);
        poses.scale(p.size,p.size,p.size);
        poses.translate(-mx,-my,-mz);
        pushed=poses;
    }
    void end() {
        if (pushed!=null) pushed.popPose();
        pushed=null;
        current=null;
    }

    private final float[] box=new float[6];
    private final Consumer<Vector3fc> bounds=p->{
        for (int i=0;i<3;i++) {
            box[i]=Math.min(box[i],p.get(i));
            box[i+3]=Math.max(box[i+3],p.get(i));
        }
    }, outline=p->put(p.x(),p.y(),p.z());
    private void put(float x,float y,float z) {
        place.transformPosition(x,y,z,point);
        float far=Math.max(.05f,-point.z);
        current.shape.add(lens/aspect*point.x/far,lens*point.y/far);
    }
    /** In the pose of the item, right before it is drawn. */
    void item(ItemStackRenderState item,PoseStack poses) {
        var h=current;
        if (h==null || item.isEmpty()) return;
        if (h.unknown) {
            h.unknown=false;
            Arrays.fill(box,0,3,Float.MAX_VALUE);
            Arrays.fill(box,3,6,-Float.MAX_VALUE);
            item.visitExtents(bounds);
            if (box[0]<=box[3]) {
                h.middle.set((box[0]+box[3])*.5f*side+.56f,(box[1]+box[4])*.5f-.52f,(box[2]+box[5])*.5f-.72f);
                middles.put(h.item,new Vector3f(h.middle));
            }
        }
        if (!open) return;
        place.set(RenderSystem.getModelViewStack()).mul(poses.last().pose());
        item.visitExtents(outline);
        h.shape.close();
    }
    /** An arm, alone, with a map or with the knife. */
    void arm(PoseStack poses,HumanoidArm arm) {
        if (current==null || !open) return;
        float s=arm==HumanoidArm.RIGHT?1:-1;
        place.set(RenderSystem.getModelViewStack()).mul(poses.last().pose()).translate(-5f/16*s,2f/16,0).rotateZ(.1f*s);
        for (int i=0;i<8;i++) put(((i&1)==0?-3:1)*s/16f,((i&2)==0?-2:10)/16f,((i&4)==0?-2:2)/16f);
        current.shape.close();
    }
    void map(PoseStack poses) {
        if (current==null || !open) return;
        place.set(RenderSystem.getModelViewStack()).mul(poses.last().pose()).rotateY((float)Math.PI).rotateZ((float)Math.PI).scale(.38f).translate(-.5f,-.5f,0).scale(1/128f);
        for (int i=0;i<4;i++) put((i&1)==0?-7:135,(i&2)==0?-7:135,0);
        current.shape.close();
    }

    // ---- The light around the hand under the mouse ----
    private final HandHighlight.Passes passes=new HandHighlight.Passes();
    private boolean lit;
    boolean glows() { return enabled && (hands[0].glow>0 || hands[1].glow>0); }
    /** The hands are in the picture. */
    void finish(GpuTextureView layer,GpuTextureView out) {
        int h=out.getHeight(0);
        for (var one:hands) {
            if (one.glow<=0 || one.shape.left>one.shape.right) continue;
            var s=one.shape;
            float t=HudText.smooth(one.glow);
            // Only around this hand, the other one is in the same layer.
            passes.draw(new HandHighlight.Look(held>=0?2.6f:2,34,false,light(),t,s.around.clone()),
                    layer,out,out.getWidth(0),h,Math.max(.5f,h/1080f),true);
        }
        lit=true;
    }
    private void dark() {
        if (lit) passes.close();
        lit=false;
    }
    @Override void switched() { if (!enabled) closed(); }
    @Override void closed() {
        dark();
        finish();
        middles.clear();
        for (var h:hands) {
            h.item=null;
            h.glow=0;
            h.shape.clear();
            h.shape.look();
        }
    }
    @Override void tick(Minecraft game) { if (lit && !glows()) dark(); }

    // ---- The chat ----
    private static final int NONE=-1,MOVE=0,TURN=1;
    /** The hand that the mouse holds, and how. */
    private int held=NONE,way;
    private double mouseX,mouseY,startX,startY;
    private float fromX,fromY;
    private boolean moved;
    /** After the wheel the hand may be too small for the mouse. It still belongs to it until the mouse moves on. */
    private int wheel=NONE;
    private double wheelX,wheelY;
    private long wheeled;
    private boolean deep;
    private int screenW,screenH;

    private int at(double x,double y) {
        if (held!=NONE) return held;
        if (wheel!=NONE && Math.hypot(x-wheelX,y-wheelY)<4) return wheel;
        if (screenW==0 || y>=screenH-14) return NONE;
        float nx=(float)(2*x/screenW-1),ny=(float)(1-2*y/screenH);
        for (int i=0;i<2;i++) if (hands[i].shape.inside(nx,ny,screenW/(float)screenH,8f/screenH)) return covered(x,y)?NONE:i;
        return NONE;
    }
    /** A widget stands in front of the hand. */
    private boolean covered(double x,double y) {
        for (int i=0,fixed=HudPiece.FIXED.size(),count=fixed+PotionHud.panels().size();i<count;i++) {
            var piece=i<fixed?HudPiece.FIXED.get(i):PotionHud.panels().get(i-fixed).piece;
            if (piece==HudPiece.TOASTS && !NotificationsHud.visible() || !piece.shown()) continue;
            if (Math.abs(x-piece.x(screenW,screenH))<=piece.wide(screenW,screenH)*.5f && Math.abs(y-piece.y(screenW,screenH))<=piece.high(screenW,screenH)*.5f) return true;
        }
        return false;
    }
    /** Links in the chat and the list of commands come first. */
    private boolean busy(Screen chat,double x,double y) {
        if (chat.getFocused() instanceof EditBox line && line.getValue().startsWith("/") && y>screenH-140 && x<screenW*.45) return true;
        var game=Minecraft.getInstance();
        var finder=new ActiveTextCollector.ClickableStyleFinder(game.font,(int)x,(int)y);
        game.gui.hud.getChat().captureClickableText(finder,screenH,game.gui.hud.getGuiTicks(),ChatComponent.DisplayMode.FOREGROUND);
        return finder.result()!=null;
    }

    boolean click(Screen chat,MouseButtonEvent e) {
        if (!enabled) return false;
        if (held!=NONE) return true;
        int hit=at(e.x(),e.y()),button=e.button();
        if (hit==NONE || button!=InputConstants.MOUSE_BUTTON_LEFT && button!=InputConstants.MOUSE_BUTTON_RIGHT && button!=InputConstants.MOUSE_BUTTON_MIDDLE
                || busy(chat,e.x(),e.y())) return false;
        wheel=NONE;
        if (button==InputConstants.MOUSE_BUTTON_MIDDLE) {
            var place=write(hit);
            for (int i=0;i<VALUES;i++) place.set(i,i==SIZE?100:0);
            UiSounds.play(UiSounds.Kind.CLICK);
            save();
            return true;
        }
        held=hit;
        way=button==InputConstants.MOUSE_BUTTON_LEFT?MOVE:TURN;
        startX=mouseX=e.x();
        startY=mouseY=e.y();
        var from=goal(hit);
        fromX=from.v[X];
        fromY=from.v[Y];
        moved=false;
        return true;
    }
    boolean drag(MouseButtonEvent e) {
        if (held==NONE) return false;
        if (e.x()==mouseX && e.y()==mouseY) return true;
        var h=hands[held];
        var to=write(held);
        moved=true;
        if (way==MOVE) {
            // The hand stays under the mouse, however far away it is.
            float far=far(held,to),unit=2*far/(lens*screenH),up=far/lens*.96f;
            float mx=h.middle.x*side(held),my=h.middle.y,x=fromX*.01f+(float)(e.x()-startX)*unit,y=fromY*.01f-(float)(e.y()-startY)*unit;
            to.set(X,100*(Math.clamp(mx+x,-up*aspect,up*aspect)-mx));
            to.set(Y,100*(Math.clamp(my+y,-up,up)-my));
        } else {
            var turn=to.turn(new Quaternionf());
            if (e.hasShiftDown()) {
                // Around the line of sight, like a wheel under the hand.
                var s=h.shape;
                double cx=s.centerX(screenW),cy=s.centerY(screenH);
                double angle=Math.atan2(mouseY-cy,mouseX-cx)-Math.atan2(e.y()-cy,e.x()-cx);
                turn.premul(new Quaternionf().rotationZ((float)Math.IEEEremainder(angle,2*Math.PI)));
            } else {
                float by=rad(300f/screenH);
                turn.premul(new Quaternionf().rotationY((float)(e.x()-mouseX)*by).rotateX((float)(e.y()-mouseY)*by));
            }
            to.turned(turn);
        }
        mouseX=e.x();
        mouseY=e.y();
        return true;
    }
    private float side(int which) { return Minecraft.getInstance().player!=null && Minecraft.getInstance().player.getMainArm()==HumanoidArm.LEFT^which==1?-1:1; }
    /** How far the middle of a hand is away from the eye. */
    private float far(int which,Place place) { return Math.max(.1f,place.v[DEPTH]*.01f-hands[which].middle.z); }
    boolean release(MouseButtonEvent e) {
        if (held==NONE || e.button()!=(way==MOVE?InputConstants.MOUSE_BUTTON_LEFT:InputConstants.MOUSE_BUTTON_RIGHT)) return false;
        held=NONE;
        if (moved) save();
        moved=false;
        return true;
    }
    boolean scroll(double x,double y,double amount) {
        if (!enabled || amount==0) return false;
        int hit=at(x,y);
        if (hit==NONE) return false;
        var to=write(hit);
        deep=Minecraft.getInstance().hasShiftDown();
        if (deep) to.set(DEPTH,to.v[DEPTH]-(float)amount*5);
        else {
            // What is under the mouse stays there.
            float before=to.v[SIZE],far=far(hit,to),mx=hands[hit].middle.x*side(hit),my=hands[hit].middle.y;
            to.set(SIZE,Math.round(before*(float)Math.pow(1.08,amount)+Math.signum((float)amount)*.4f));
            float rest=1-to.v[SIZE]/before,px=(float)(2*x/screenW-1)*aspect/lens*far,py=(float)(1-2*y/screenH)/lens*far;
            to.set(X,to.v[X]+100*rest*(px-mx-to.v[X]*.01f));
            to.set(Y,to.v[Y]+100*rest*(py-my-to.v[Y]*.01f));
        }
        if (held==NONE) {
            wheel=hit;
            wheelX=x;
            wheelY=y;
        }
        wheeled=System.nanoTime();
        save();
        return true;
    }
    private void save() {
        sync();
        HudSettings.save();
    }
    /** The chat is closed. */
    void finish() {
        if (held!=NONE && moved) save();
        held=wheel=NONE;
        moved=open=false;
        for (var h:hands) h.hot=false;
        card=0;
        tag.rest();
    }

    // ---- What the mouse can do, beside the hand ----
    private static final int ROW=33,EDGE=16;
    private static final String[] HINT={"Drag to move","Right button to turn","Shift + right button to tilt","Scroll to resize","Shift + scroll for depth","Middle button to reset"};
    private static final MenuIcon[] SIGN={MenuIcon.MOVE,MenuIcon.TURN,MenuIcon.ANGLE,MenuIcon.EXPAND,MenuIcon.CUBE,MenuIcon.RESET};
    private final Quads pen=new Quads();
    private final HudTag tag=new HudTag();
    private float card,cardX=Float.NaN,cardY;
    private int last;
    private long drawn;
    private String first="",second="";
    private MenuIcon sign=MenuIcon.MOVE;

    void draw(GuiGraphicsExtractor g,int x,int y) {
        if (!enabled) return;
        open=true;
        screenW=g.guiWidth();
        screenH=g.guiHeight();
        for (var h:hands) h.shape.look();
        if (wheel!=NONE && Math.hypot(x-wheelX,y-wheelY)>=4) wheel=NONE;
        int hot=at(x,y);
        for (int i=0;i<2;i++) hands[i].hot=i==hot;
        if (hot!=NONE) {
            last=hot;
            if (hands[hot].shape.seen()) hands[hot].shape.fit(screenW/(float)screenH);
            g.requestCursor(held==NONE?CursorTypes.POINTING_HAND:CursorTypes.RESIZE_ALL);
        }
        long now=System.nanoTime();
        double dt=drawn==0?0:Math.min((now-drawn)*1e-9,.1);
        drawn=now;
        boolean busy=held!=NONE && moved || now-wheeled<900_000_000L && hot!=NONE;
        var shape=hands[last].shape;
        float unit=EnemyHud.unit(screenW,screenH);
        if (busy) words(goal(hot),hot);
        if (tag.follow(busy) && shape.seen()) {
            var style=HudSettings.style();
            float cx=shape.centerX(screenW),top=(1-shape.high)*.5f*screenH-(HudTag.H+14)*unit,half=tag.half(first,second)*unit;
            tag.draw(g,sign,first,second,HudTag.accent(style),HudPaint.ink(style.light()),
                    Math.clamp(cx,half+4,Math.max(half+4,screenW-half-4)),Math.clamp(top,4,screenH-60),unit,1,0);
        }
        card=HudText.toward(card,hot!=NONE && !busy && held==NONE && what.on(HINTS),dt,.22,.14);
        if (card>0 && shape.seen()) hints(g,shape,unit,dt);
        else cardX=Float.NaN;
    }
    private void words(Place at,int which) {
        if (held!=NONE && way==TURN) {
            sign=MenuIcon.TURN;
            first=Math.round(at.v[PITCH])+"  "+Math.round(at.v[YAW])+"  "+Math.round(at.v[ROLL]);
            second=Lang.of("Rotation");
        } else if (held!=NONE || deep) {
            sign=held!=NONE?MenuIcon.MOVE:MenuIcon.CUBE;
            first=held!=NONE?Math.round(at.v[X])+"  "+Math.round(at.v[Y]):Math.round(at.v[DEPTH])+"%";
            second=Lang.of(held!=NONE?"Position":"Depth");
        } else {
            sign=MenuIcon.EXPAND;
            first=Math.round(at.v[SIZE])+"%";
            second=Lang.of("Scale");
        }
    }
    private void hints(GuiGraphicsExtractor g,Shape shape,float unit,double dt) {
        if (!HudText.ready()) return;
        var style=HudSettings.style();
        boolean light=style.light();
        float words=0;
        for (var one:HINT) words=Math.max(words,HudText.width(Lang.of(one),15.5f));
        int w=2*(int)Math.ceil((words+2*EDGE+34)*.5f),h=2*EDGE+ROW*HINT.length-8;
        float wide=w*unit,high=h*unit,left=(shape.left+1)*.5f*screenW,right=(shape.right+1)*.5f*screenW,gap=16*unit;
        // On the side with more room, which is the middle of the screen.
        boolean before=shape.centerX(screenW)*2>screenW;
        float tx=Math.clamp(before?left-gap-wide:right+gap,4,Math.max(4,screenW-wide-4)),ty=Math.clamp(shape.centerY(screenH)-high*.5f,4,Math.max(4,screenH-high-20));
        float k=Float.isNaN(cardX)?1:(float)-Math.expm1(-14*dt);
        if (k==1) cardY=ty;
        cardX=k==1?tx:cardX+(tx-cardX)*k;
        cardY+=(ty-cardY)*k;
        float t=HudText.smooth(card);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cardX+(before?1:-1)*(1-t)*10*unit,cardY).scale(unit,unit);
        g.nextStratum();
        TrackerGlass.sheet(pose,w,h,16,t,light);
        g.nextStratum();
        pen.clear();
        var icons=new IconLayer.Icon[HINT.length];
        int ink=Quads.fade(HudPaint.ink(light),1),accent=HudTag.accent(style);
        for (int i=0;i<HINT.length;i++) {
            float cy=EDGE+ROW*i+(ROW-8)*.5f;
            HudText.put(pen,Lang.of(HINT[i]),EDGE+34,cy,15.5f,ink);
            icons[i]=HudText.icon(SIGN[i],EDGE+11,cy,20,accent);
        }
        HudText.draw(g,pen.shape(),0,0,w,h,t);
        HudText.icons(g,icons,0,0,w,h,t);
        pose.popMatrix();
    }
}
