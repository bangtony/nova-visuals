package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The cuts of the Combo swing: a slash from the right, the same from the left, and a chop for tools. A cut takes the weapon
 * across the screen in a tenth of a second, rests there, leaves below and comes back from below.
 */
final class ComboSwing {
    static final int RIGHT=0,LEFT=1,CHOP=2;
    /** How long a cut takes at the usual speed. */
    static final float SECONDS=.62f;
    /** How long a cut that interrupts another one takes to leave its pose. */
    private static final float BLEND=.045f;

    /** The hand in the space of the eyes, how the weapon is turned in it, and where the arm comes from. For the right hand. */
    static final class Pose {
        final Vector3f hand=new Vector3f(),arm=new Vector3f();
        final Quaternionf turn=new Quaternionf();
        Pose set(Pose other) {
            hand.set(other.hand);
            arm.set(other.arm);
            turn.set(other.turn);
            return this;
        }
        private void mix(Pose from,float t) {
            from.hand.lerp(hand,t,hand);
            from.arm.lerp(arm,t,arm);
            from.turn.slerp(turn,t,turn);
        }
    }

    private static final int SIZE=11;
    private static final float[] REST={0, .595f,-.42f,-.665f, .044f,-.094f,.063f,.9926f, .34f,-.78f,.52f};
    /** Seconds, the hand, the turn, the arm. The first and the last pose of a cut are the rest. */
    private static final float[][] CUTS={cut(
            .012f, .580f,-.505f,-.660f, .030f,-.095f,.050f,.9935f, .25f,-.80f,.54f,
            .030f, .335f,-.439f,-.820f, .168f,-.007f,-.364f,.9164f, -.18f,-.84f,.51f,
            .050f, .220f,-.314f,-.800f, .157f,.008f,-.479f,.8636f, -.32f,-.80f,.50f,
            .068f, .072f,-.294f,-.801f, -.117f,.243f,-.477f,.8367f, -.33f,-.80f,.50f,
            .088f, .013f,-.357f,-.816f, -.292f,.353f,-.405f,.7915f, -.18f,-.83f,.52f,
            .112f, -.095f,-.545f,-.700f, -.700f,.510f,-.095f,.4900f, .35f,-.78f,.50f,
            .140f, -.104f,-.575f,-.674f, -.743f,.525f,-.044f,.4120f, .48f,-.74f,.47f,
            .210f, -.096f,-.545f,-.685f, -.725f,.514f,-.073f,.4530f, .52f,-.73f,.44f,
            .360f, -.067f,-.512f,-.735f, -.709f,.510f,-.093f,.4784f, .60f,-.70f,.38f,
            .402f, .000f,-.662f,-.808f, -.764f,.457f,-.072f,.4500f, .58f,-.72f,.38f,
            .432f, .200f,-1.15f,-.880f, -.640f,.250f,.000f,.7300f, .45f,-.76f,.46f,
            .470f, .560f,-1.12f,-.800f, -.500f,-.090f,.040f,.8600f, .30f,-.78f,.55f,
            .498f, .590f,-.660f,-.735f, -.372f,-.096f,.043f,.9230f, .34f,-.78f,.52f,
            .524f, .585f,-.500f,-.675f, -.076f,-.095f,.051f,.9913f, .34f,-.78f,.52f,
            .560f, .600f,-.380f,-.615f, .080f,-.090f,.000f,.9920f, .34f,-.78f,.52f),cut(
            .012f, .585f,-.510f,-.665f, .043f,-.090f,.071f,.9926f, .25f,-.74f,.62f,
            .030f, .480f,-.460f,-.580f, .130f,-.124f,.230f,.9580f, .42f,-.67f,.61f,
            .048f, .308f,-.130f,-.537f, .388f,-.103f,.502f,.7657f, .66f,-.62f,.42f,
            .066f, .261f,-.121f,-.502f, .317f,-.160f,.563f,.7462f, .68f,-.60f,.42f,
            .086f, .520f,-.330f,-.630f, -.080f,-.480f,.450f,.7470f, .56f,-.70f,.44f,
            .100f, .572f,-.411f,-.665f, -.307f,-.539f,.326f,.7130f, .48f,-.76f,.44f,
            .118f, .654f,-.522f,-.676f, -.488f,-.608f,.191f,.5963f, .36f,-.83f,.42f,
            .140f, .681f,-.609f,-.636f, -.622f,-.636f,.063f,.4530f, .25f,-.87f,.42f,
            .210f, .673f,-.585f,-.660f, -.590f,-.633f,.095f,.4920f, .22f,-.88f,.42f,
            .360f, .634f,-.543f,-.696f, -.579f,-.630f,.105f,.5062f, .16f,-.90f,.40f,
            .402f, .705f,-.640f,-.770f, -.667f,-.570f,.093f,.4710f, .20f,-.88f,.42f,
            .432f, .700f,-1.12f,-.800f, -.640f,-.420f,.080f,.6380f, .24f,-.84f,.48f,
            .470f, .610f,-1.12f,-.790f, -.600f,-.160f,.050f,.7800f, .26f,-.80f,.54f,
            .498f, .580f,-.730f,-.770f, -.505f,-.102f,.039f,.8560f, .34f,-.78f,.52f,
            .524f, .588f,-.504f,-.686f, -.045f,-.095f,.060f,.9927f, .34f,-.78f,.52f,
            .560f, .600f,-.380f,-.615f, .080f,-.090f,.010f,.9920f, .34f,-.78f,.52f),cut(
            .012f, .592f,-.515f,-.665f, .038f,-.095f,.063f,.9930f, .25f,-.80f,.54f,
            .030f, .350f,-.440f,-.760f, .150f,-.060f,-.330f,.9300f, -.18f,-.84f,.51f,
            .048f, .209f,-.323f,-.785f, .108f,.050f,-.481f,.8690f, -.32f,-.80f,.50f,
            .066f, .111f,-.250f,-.770f, .055f,.107f,-.540f,.8332f, -.40f,-.77f,.50f,
            .090f, .001f,-.354f,-.807f, -.135f,.249f,-.470f,.8362f, -.42f,-.76f,.50f,
            .120f, -.035f,-.465f,-.850f, -.315f,.360f,-.368f,.7950f, -.50f,-.70f,.51f,
            .160f, -.045f,-.473f,-.840f, -.335f,.368f,-.367f,.7860f, -.52f,-.68f,.51f,
            .240f, -.039f,-.451f,-.836f, -.310f,.356f,-.384f,.7940f, -.52f,-.68f,.51f,
            .365f, -.033f,-.441f,-.828f, -.322f,.358f,-.386f,.7870f, -.52f,-.68f,.51f,
            .392f, .020f,-.582f,-.895f, -.343f,.317f,-.337f,.8180f, -.45f,-.72f,.53f,
            .418f, .194f,-.827f,-.934f, -.394f,.188f,-.225f,.8709f, -.28f,-.78f,.56f,
            .450f, .430f,-1.00f,-.900f, -.380f,.060f,-.090f,.9180f, -.05f,-.80f,.60f,
            .484f, .608f,-.808f,-.780f, -.195f,-.071f,.058f,.9766f, .12f,-.78f,.61f,
            .515f, .570f,-.650f,-.640f, -.044f,-.110f,.057f,.9897f, .20f,-.76f,.61f,
            .550f, .598f,-.395f,-.630f, .075f,-.090f,.020f,.9920f, .34f,-.78f,.52f)};

    /** Adds the rest at both ends. The turns take the short way to each other, all of them are about one long. */
    private static float[] cut(float... poses) {
        var all=new float[poses.length+2*SIZE];
        System.arraycopy(REST,0,all,0,SIZE);
        System.arraycopy(poses,0,all,SIZE,poses.length);
        int last=all.length-SIZE;
        System.arraycopy(REST,0,all,last,SIZE);
        all[last]=SECONDS;
        for (int at=SIZE;at<all.length;at+=SIZE) {
            float same=0;
            for (int k=4;k<8;k++) same+=all[at+k]*all[at+k-SIZE];
            if (same<0) for (int k=4;k<8;k++) all[at+k]=-all[at+k];
        }
        return all;
    }

    static void rest(Pose out) { read(REST,0,0,0,out); }

    /** Where the weapon is so many seconds after the start of a cut. */
    static void at(int cut,float seconds,Pose out) {
        var keys=CUTS[cut];
        int last=keys.length/SIZE-1,i=0;
        if (!(seconds>0) || seconds>=SECONDS) { rest(out); return; }
        while (i<last-1 && seconds>=keys[(i+1)*SIZE]) i++;
        read(keys,i,(seconds-keys[i*SIZE])/(keys[(i+1)*SIZE]-keys[i*SIZE]),last,out);
    }
    private static void read(float[] keys,int i,float t,int last,Pose out) {
        out.hand.set(value(keys,i,t,last,1),value(keys,i,t,last,2),value(keys,i,t,last,3));
        out.turn.set(value(keys,i,t,last,4),value(keys,i,t,last,5),value(keys,i,t,last,6),value(keys,i,t,last,7)).normalize();
        out.arm.set(value(keys,i,t,last,8),value(keys,i,t,last,9),value(keys,i,t,last,10));
    }
    /** A smooth line through all poses that never swings past one of them. */
    private static float value(float[] keys,int i,float t,int last,int k) {
        if (last==0) return keys[k];
        float a=keys[i*SIZE+k],b=keys[(i+1)*SIZE+k],h=keys[(i+1)*SIZE]-keys[i*SIZE];
        float from=slope(keys,i,last,k)*h,to=slope(keys,i+1,last,k)*h,u=t*t,w=u*t;
        return a*(2*w-3*u+1)+from*(w-2*u+t)+b*(3*u-2*w)+to*(w-u);
    }
    private static float slope(float[] keys,int i,int last,int k) {
        if (i==0 || i==last) return 0;
        int at=i*SIZE;
        float before=(keys[at+k]-keys[at+k-SIZE])/(keys[at]-keys[at-SIZE]),after=(keys[at+k+SIZE]-keys[at+k])/(keys[at+SIZE]-keys[at]);
        return before*after<=0?0:2*before*after/(before+after);
    }

    // ---- One hand ----
    private final Pose now=new Pose(),left=new Pose();
    private long start;
    private int cut,number;
    private boolean cutting;
    /** Starts the next cut from wherever the weapon is. */
    void hit(boolean tool,float speed) {
        long time=System.nanoTime();
        pose(speed);
        left.set(now);
        cutting=start!=0 && (time-start)*1e-9f*speed<SECONDS;
        number=start!=0 && time-start<1_400_000_000L?number+1:0;
        cut=tool?CHOP:number&1;
        start=time;
    }
    void stop() {
        start=0;
        number=0;
    }
    Pose pose(float speed) {
        float s=start==0?SECONDS:(System.nanoTime()-start)*1e-9f*speed;
        at(cut,s,now);
        if (cutting && s<BLEND) {
            float t=s/BLEND;
            now.mix(left,t*t*(3-2*t));
        }
        return now;
    }

    // ---- The matrices. The side is 1 for the right hand and -1 for the left one ----
    private static final Quaternionf STILL=new Quaternionf(-REST[4],-REST[5],-REST[6],REST[7]).normalize(),TURN=new Quaternionf();
    private static void turn(Pose pose,float side,boolean tool) {
        TURN.set(pose.turn);
        if (!tool) TURN.mul(STILL);
        TURN.y*=side;
        TURN.z*=side;
    }
    /** The pose of an item whose handle, seen from its own pose, is there. What is no tool keeps its own turn at rest. */
    static Matrix4f item(Pose pose,float side,float hx,float hy,float hz,boolean tool,Matrix4f out) {
        turn(pose,side,tool);
        return out.translationRotate(pose.hand.x*side,pose.hand.y,pose.hand.z,TURN).translate(-hx*side,-hy,-hz);
    }
    /** Only how the hand moves, for an item that Minecraft holds itself. */
    static Matrix4f motion(Pose pose,float side,float hx,float hy,float hz,Matrix4f out) {
        turn(pose,side,false);
        return out.translationRotate((pose.hand.x-REST[1]+hx)*side,pose.hand.y-REST[2]+hy,pose.hand.z-REST[3]+hz,TURN).translate(-hx*side,-hy,-hz);
    }
    /** The pose of an arm whose hand is at the handle. */
    static Matrix4f arm(Pose pose,float side,Matrix4f out) {
        float x=-pose.arm.x*side,y=-pose.arm.y,z=-pose.arm.z,l=1/(float)Math.sqrt(x*x+y*y+z*z);
        x*=l;y*=l;z*=l;
        // The upper side of the arm looks up and a little to the middle.
        float ax=1,ay=.30f*side,az=0,d=ax*x+ay*y+az*z;
        ax-=x*d;ay-=y*d;az-=z*d;
        l=-1/(float)Math.sqrt(ax*ax+ay*ay+az*az);
        ax*=l;ay*=l;az*=l;
        out.set(ax,ay,az,0,x,y,z,0,ay*z-az*y,az*x-ax*z,ax*y-ay*x,0,pose.hand.x*side,pose.hand.y,pose.hand.z,1);
        // The middle of the hand, then what the model of the player adds by itself.
        return out.translate(side/16,-9.7f/16,0).rotateZ(-.1f*side).translate(5*side/16,-2f/16,0);
    }
}
