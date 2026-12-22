package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;

/** Extended Hands settings: 3D knives, viewmodel transform, swing style and motion physics. */
public final class HandsPanel {
    static final String[] TABS={"Knives","Position","Swing","Motion"};
    static final String[] HANDS={"Main hand","Off hand"};
    static final String[] AFFECTS={"All","Knives","Items"};
    static final String[] SWING_STYLES={"Vanilla","Smooth","Spin","Side","Stab"};

    enum Param {
        MAIN_X("Offset X",-100,100,0,"%"), MAIN_Y("Offset Y",-100,100,0,"%"), MAIN_Z("Offset Z",-100,100,0,"%"),
        MAIN_SCALE("Scale",30,180,100,"%"), MAIN_PITCH("Pitch",-90,90,0,"°"),
        MAIN_YAW("Yaw",-90,90,0,"°"), MAIN_ROLL("Roll",-90,90,0,"°"),

        OFF_X("Offset X",-100,100,0,"%"), OFF_Y("Offset Y",-100,100,0,"%"), OFF_Z("Offset Z",-100,100,0,"%"),
        OFF_SCALE("Scale",30,180,100,"%"), OFF_PITCH("Pitch",-90,90,0,"°"),
        OFF_YAW("Yaw",-90,90,0,"°"), OFF_ROLL("Roll",-90,90,0,"°"),

        SWING_POWER("Swing power",0,200,100,"%"), SWING_SPEED("Swing speed",25,250,100,"%"),
        SWING_X("Swing X",-100,100,0,"%"), SWING_Y("Swing Y",-100,100,0,"%"),
        SWING_Z("Swing Z",-100,100,0,"%"), EQUIP_ANIM("Equip anim",0,100,100,"%"),

        CAMERA_SWAY("Camera sway",0,200,0,"%"), WALK_BOB("Walk bob",0,200,100,"%"),
        SPRINT_TILT("Sprint tilt",0,200,100,"%"), KNIFE_SCALE("Knife scale",50,150,100,"%"),
        INSPECT_SPEED("Inspect speed",25,250,100,"%");

        final String label,key,unit;
        final int min,max,initial;
        volatile int value;

        Param(String label,int min,int max,int initial,String unit) {
            this.label=label;
            this.key="hands."+name().toLowerCase(Locale.ROOT);
            this.unit=unit;
            this.min=min;
            this.max=max;
            this.value=this.initial=initial;
        }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if (value==next) return false;
            value=next;
            return true;
        }
    }

    static final Param[] PARAMS=Param.values();
    static final int POS_COUNT=7, SWING_COUNT=6, MOTION_COUNT=5;
    static final MenuIcon[] TAB_ICONS={MenuIcon.KNIFE,MenuIcon.MOVE,MenuIcon.SWORDS,MenuIcon.WALK};
    // The knives fill the whole window. The other tabs are as tall as their list of sliders.
    static final int HEIGHT=924, TAB_Y=144, STAGE_Y=194, STAGE_H=176, SUB_Y=416;
    static final int HAND_W=280, AFFECT_LEFT=324;
    static int height(int tab) { return tab==0?HEIGHT:rowY(rowCount(tab)-1)+52; }
    static final int TAB=6000, HAND=6010, AFFECT=6020, SWING_STYLE=6030;
    static final int TRACK=6040, LESS=6050, MORE=6060;

    static volatile int affect;       // 0=All, 1=Knives, 2=Items
    static volatile int swingStyle;   // 0=Vanilla, 1=Smooth, 2=Spin, 3=Side, 4=Stab
    static int handTab;               // 0=Main hand, 1=Off hand

    private static long lastSway;
    private static float lastYaw,lastPitch,swayX,swayY,sprintSmooth;
    private static boolean hasPrevAngles;

    private HandsPanel() {}

    static int tabX(int i) { return 119+174*i; }
    static int affectLeft(int tab) { return tab==1?AFFECT_LEFT:32; }
    static int rowY(int i) { return 494+62*i; }

    static int rowCount(int tab) {
        return switch(tab) {
            case 1 -> POS_COUNT;
            case 2 -> SWING_COUNT;
            case 3 -> MOTION_COUNT;
            default -> 0;
        };
    }

    static Param param(int tab,int row) {
        return switch(tab) {
            case 1 -> PARAMS[(handTab==0?0:POS_COUNT)+row];
            case 2 -> PARAMS[POS_COUNT*2+row];
            case 3 -> PARAMS[POS_COUNT*2+SWING_COUNT+row];
            default -> null;
        };
    }

    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+POS_COUNT; }

    static int hit(int tab,double x,double y) {
        if (Math.abs(y-TAB_Y)<=32) {
            for (int i=0;i<TABS.length;i++) if (Math.abs(x-tabX(i))<84) return TAB+i;
            return -1;
        }
        if (tab==0) return KnifeGallery.hit(x,y);
        if (Math.abs(y-SUB_Y)<=34) {
            int i=tab==2?Menu.segmentAt(x,32,696,SWING_STYLES.length):Menu.segmentAt(x,affectLeft(tab),728-affectLeft(tab),AFFECTS.length);
            if (i>=0) return (tab==2?SWING_STYLE:AFFECT)+i;
            i=tab==1?Menu.segmentAt(x,32,HAND_W,HANDS.length):-1;
            return i>=0?HAND+i:-1;
        }
        int rows=rowCount(tab);
        for (int i=0;i<rows;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean drag(int tab,int id,double x) {
        int row=id-TRACK;
        if (row<0 || row>=rowCount(tab)) return false;
        var p=param(tab,row);
        if (p==null) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+(int)Math.round(t*(p.max-p.min)));
    }

    static boolean adjust(int tab,int id,int delta) {
        if (id<TRACK) return false;
        int row=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (row<0 || row>=rowCount(tab)) return false;
        var p=param(tab,row);
        if (p==null) return false;
        int step=(p.max-p.min)>=150?5:1;
        return p.set(p.value+delta*step);
    }

    static void reset() {
        affect=0;
        swingStyle=0;
        for (var p:PARAMS) p.value=p.initial;
    }

    private static int read(Properties props,String key,int fallback,int min,int max) {
        String raw=props.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties props) {
        affect=read(props,"hands.affect",0,0,AFFECTS.length-1);
        swingStyle=read(props,"hands.swingStyle",0,0,SWING_STYLES.length-1);
        for (var p:PARAMS) p.value=read(props,p.key,p.initial,p.min,p.max);
    }

    static void save(Properties props) {
        props.setProperty("hands.affect",Integer.toString(affect));
        props.setProperty("hands.swingStyle",Integer.toString(swingStyle));
        for (var p:PARAMS) props.setProperty(p.key,Integer.toString(p.value));
    }

    // --- Runtime helpers (zero allocations on render path) ---

    public static boolean affectsKnives() { return Hands.enabled && affect!=2; }
    public static boolean affectsItems() { return Hands.enabled && affect!=1; }
    public static float knifeScale() { return Param.KNIFE_SCALE.value*.01f; }
    public static float inspectSpeed() { return Param.INSPECT_SPEED.value*.01f; }
    public static float walkBobFactor() { return Param.WALK_BOB.value*.01f; }
    public static float sprintFactor() { return Param.SPRINT_TILT.value*.01f; }
    public static float equipScale() { return Param.EQUIP_ANIM.value*.01f; }

    public static boolean hasItemTransform() {
        if (Param.EQUIP_ANIM.value!=100 || Param.CAMERA_SWAY.value!=0
                || Param.WALK_BOB.value!=100 || Param.SPRINT_TILT.value!=100) return true;
        for (int i=0;i<POS_COUNT*2;i++) if (PARAMS[i].value!=PARAMS[i].initial) return true;
        return false;
    }

    public static boolean hasCustomSwing() {
        return swingStyle!=0 || Param.SWING_POWER.value!=100 || Param.SWING_SPEED.value!=100
                || Param.SWING_X.value!=0 || Param.SWING_Y.value!=0 || Param.SWING_Z.value!=0;
    }

    static void updateMotionState() {
        long now=System.nanoTime();
        float dt=lastSway==0?0f:Math.clamp((now-lastSway)*1e-9f,0f,.1f);
        lastSway=now;
        var player=Minecraft.getInstance().player;
        if (player==null) {
            hasPrevAngles=false;
            swayX=swayY=sprintSmooth=0;
            return;
        }
        float yaw=player.getYRot(), pitch=player.getXRot();
        if (hasPrevAngles && dt>0f) {
            float dyaw=Mth.wrapDegrees(yaw-lastYaw);
            float dpitch=pitch-lastPitch;
            float decay=(float)Math.exp(-dt*12f);
            swayX=Math.clamp(swayX*decay-dyaw*.0018f,-.12f,.12f);
            swayY=Math.clamp(swayY*decay+dpitch*.0018f,-.12f,.12f);
        }
        lastYaw=yaw;
        lastPitch=pitch;
        hasPrevAngles=true;
        boolean running=player.isSprinting() && player.getDeltaMovement().horizontalDistanceSqr()>.0008;
        sprintSmooth+=((running?1f:0f)-sprintSmooth)*(float)-Math.expm1(-dt*12f);
    }

    static void applyKnifeAdjustments(Matrix4f blade,Matrix4f hand,float side) {
        updateMotionState();
        float kScale=knifeScale();
        float ox=Param.MAIN_X.value*.005f*side;
        float oy=Param.MAIN_Y.value*.005f;
        float oz=Param.MAIN_Z.value*.005f;
        float sway=Param.CAMERA_SWAY.value*.01f;
        if (sway>0f) {
            ox+=swayX*sway;
            oy+=swayY*sway;
        }
        float rx=(float)Math.toRadians(Param.MAIN_PITCH.value);
        float ry=(float)Math.toRadians(Param.MAIN_YAW.value*side);
        float rz=(float)Math.toRadians(Param.MAIN_ROLL.value*side);
        if (ox!=0f || oy!=0f || oz!=0f) {
            blade.translate(ox,oy,oz);
            hand.translate(ox,oy,oz);
        }
        if (ry!=0f) { blade.rotateY(ry); hand.rotateY(ry); }
        if (rx!=0f) { blade.rotateX(rx); hand.rotateX(rx); }
        if (rz!=0f) { blade.rotateZ(rz); hand.rotateZ(rz); }
        if (kScale!=1f) {
            blade.scale(kScale);
        }
        float mScale=Param.MAIN_SCALE.value*.01f;
        if (mScale!=1f) {
            blade.scale(mScale);
            hand.scale(mScale);
        }
    }

    public static void applyItemTransform(PoseStack stack,HumanoidArm arm,float equip) {
        updateMotionState();
        var mc=Minecraft.getInstance();
        boolean main=mc.player==null || mc.player.getMainArm()==arm;
        int base=main?0:POS_COUNT;
        int side=arm==HumanoidArm.RIGHT?1:-1;

        float ox=PARAMS[base].value*.005f*side;
        float oy=PARAMS[base+1].value*.005f;
        float oz=PARAMS[base+2].value*.005f;
        float scale=PARAMS[base+3].value*.01f;
        float pitch=PARAMS[base+4].value;
        float yaw=PARAMS[base+5].value*side;
        float roll=PARAMS[base+6].value*side;

        float sway=Param.CAMERA_SWAY.value*.01f;
        if (sway>0f) {
            ox+=swayX*sway;
            oy+=swayY*sway;
        }
        float sprintAmt=sprintSmooth*(Param.SPRINT_TILT.value-100)*.01f;
        if (sprintAmt!=0f) {
            oy-=sprintAmt*.04f;
            oz+=sprintAmt*.03f;
            pitch-=sprintAmt*8f;
            roll+=sprintAmt*10f*side;
        }
        stack.translate(side*.56f+ox,-0.52f+equip*-0.6f*equipScale()+oy,-0.72f+oz);
        if (yaw!=0f) stack.rotateDegrees(Axis.YP,yaw);
        if (pitch!=0f) stack.rotateDegrees(Axis.XP,pitch);
        if (roll!=0f) stack.rotateDegrees(Axis.ZP,roll);
        if (scale!=1f) stack.scale(scale,scale,scale);
    }

    /** The way of one hand through its swing. A slow swing goes on after the one of the game has ended. */
    static final class Swing {
        private float phase,last,pace;
        private boolean active,next;
        private long before,start;
        float at(float raw,float speed,long now) {
            if (now-before>500_000_000L) { active=next=false; last=0; }
            float dt=(now-before)*1e-9f;
            before=now;
            if (raw>0 && (last==0 || raw<last-.1f)) {
                start=now;
                last=0;
                pace=1/.3f;
                // Finish the swing that is under way, then make the new one.
                if (active) next=true;
                else { active=true; phase=0; dt=0; }
            }
            // Haste and fatigue change how long a swing of the game takes.
            if (raw>.15f && now>start) pace=Math.clamp(raw/((now-start)*1e-9f),.5f,20f);
            float moved=raw>last?raw-last:0;
            last=raw;
            if (!active) return 0;
            phase+=(raw>0 && moved>0 && !next?moved:dt*pace)*speed;
            if (phase>=1) {
                active=next && raw>0;
                next=false;
                phase=0;
            }
            return phase;
        }
    }
    private static final Swing[] swings={new Swing(),new Swing()};

    public static void applyCustomSwing(float rawSwing,PoseStack stack,int direction,HumanoidArm arm) {
        float speed=Param.SWING_SPEED.value*.01f;
        // At the usual speed the swing of the game already is the right one.
        swing(speed==1?rawSwing:swings[arm==HumanoidArm.RIGHT?0:1].at(rawSwing,speed,System.nanoTime()),stack,direction);
    }

    /** From 0 to 1. Both ends are the resting hand. */
    static void swing(float s,PoseStack stack,int direction) {
        float power=Param.SWING_POWER.value*.01f;
        float sqrtS=Mth.sqrt(s);
        float sinSqrt=Mth.sin(sqrtS*(float)Math.PI);
        float sinSq=Mth.sin(s*s*(float)Math.PI);
        float sinLin=Mth.sin(s*(float)Math.PI);

        float extraX=Param.SWING_X.value*.004f*direction*sinSqrt;
        float extraY=Param.SWING_Y.value*.004f*sinSqrt;
        float extraZ=Param.SWING_Z.value*.004f*sinSqrt;
        if (extraX!=0f || extraY!=0f || extraZ!=0f) stack.translate(extraX,extraY,extraZ);

        switch (swingStyle) {
            case 1 -> { // Smooth
                float ease=sinLin*sinLin;
                stack.translate(direction*-0.28f*ease*power,0.14f*Mth.sin(sqrtS*(float)Math.PI*2f)*power,-0.22f*ease*power);
                stack.rotateDegrees(Axis.YP,direction*(45f-16f*sinSq*power));
                stack.rotateDegrees(Axis.ZP,direction*-14f*ease*power);
                stack.rotateDegrees(Axis.XP,-62f*ease*power);
                stack.rotateDegrees(Axis.YP,direction*-45f);
            }
            case 2 -> { // Spin
                stack.translate(direction*-0.22f*sinSqrt*power,0.12f*sinLin*power,-0.18f*sinLin*power);
                stack.rotateDegrees(Axis.YP,direction*45f);
                // Only whole turns end where they began.
                stack.rotateDegrees(Axis.XP,-360f*s*(power==0?0:Math.max(1,Math.round(power))));
                stack.rotateDegrees(Axis.ZP,direction*-18f*sinSqrt*power);
                stack.rotateDegrees(Axis.YP,direction*-45f);
            }
            case 3 -> { // Side
                stack.translate(direction*-0.52f*sinSqrt*power,-0.06f*sinLin*power,-0.12f*sinLin*power);
                stack.rotateDegrees(Axis.YP,direction*(45f-38f*sinSqrt*power));
                stack.rotateDegrees(Axis.ZP,direction*-46f*sinSqrt*power);
                stack.rotateDegrees(Axis.XP,-34f*sinSqrt*power);
                stack.rotateDegrees(Axis.YP,direction*-45f);
            }
            case 4 -> { // Stab
                stack.translate(direction*-0.10f*sinSqrt*power,0.08f*sinLin*power,-0.45f*sinSqrt*power);
                stack.rotateDegrees(Axis.YP,direction*(45f-8f*sinSq*power));
                stack.rotateDegrees(Axis.XP,-28f*sinSqrt*power);
                stack.rotateDegrees(Axis.ZP,direction*-8f*sinSqrt*power);
                stack.rotateDegrees(Axis.YP,direction*-45f);
            }
            default -> { // Vanilla scaled by power
                stack.translate(direction*-0.4f*sinSqrt*power,
                        0.2f*Mth.sin(sqrtS*(float)Math.PI*2f)*power,
                        -0.2f*sinLin*power);
                stack.rotateDegrees(Axis.YP,direction*(45f-20f*sinSq*power));
                stack.rotateDegrees(Axis.ZP,direction*-20f*sinSqrt*power);
                stack.rotateDegrees(Axis.XP,-80f*sinSqrt*power);
                stack.rotateDegrees(Axis.YP,direction*-45f);
            }
        }
    }
}
