package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The dance on the card of the emotes. Every tenth of a second has its pose, and a smooth curve runs through all of them. The arms and the legs bend. */
final class HubDance {
    static final int HEAD=0,BODY=1,LIMBS=10,PARTS=14;
    private static final double STEP=.05;
    /** So many poses at rest come before it begins again. */
    private static final int REST=10;
    /**
     * One pose in a line, as it is seen from the front: how far the body leans to the right, where the chest looks, how far it bends forwards, where the hips are;
     * where the head looks, how high, and how far it leans. Then the ways of the bones, x to the right, y up and z to the eye: the upper arm and the forearm on the left
     * side of the picture, both on the right side, the thigh and the shin on the left side, both on the right side. A line with = is the pose before.
     * A line with + stands between two of them, half a step later: fast moves need one more.
     */
    private static final String POSES="""
            -2 -30 0 150 -35 0 0 -2 -10 -1 -1 -10 2 4 -9 -2 -2 -9 3 -1 -10 2 0 -10 -1 0 -10 3 2 -10 -2
            0 -20 2 155 -30 0 0 -2 -9 -2 -7 -2 6 8 -5 -3 -3 -7 6 -1 -10 2 0 -10 -1 0 -10 3 2 -10 -2
            +0 -16 2 155 -28 4 0 -2 -9 1 -9 2 4 8 -5 1 3 -5 8 -1 -10 3 1 -10 -2 0 -10 3 2 -10 -2
            0 -12 2 155 -25 8 0 -3 -9 2 -7 5 6 5 -8 2 3 5 8 -1 -10 3 1 -10 -2 0 -10 3 2 -10 -2
            +0 -16 3 156 -25 7 0 -1 -9 4 -2 6 8 2 -9 4 -2 6 8 -1 -9 3 1 -10 -2 0 -10 3 2 -10 -2
            0 -20 4 158 -25 5 0 -1 -9 4 4 6 7 -1 -8 5 -6 6 6 -1 -9 4 2 -9 -3 0 -9 4 1 -10 -2
            -4 -22 4 163 -25 8 0 -2 -8 5 4 7 6 1 -6 8 -8 4 5 -2 -9 4 2 -9 -4 0 -9 4 1 -10 -2
            +-8 -20 4 164 -22 4 -6 -6 -5 6 3 8 5 -1 -2 10 -9 3 4 -1 -9 4 3 -8 -5 0 -10 3 2 -10 -1
            -13 -18 4 165 -20 0 -12 -8 -2 6 1 9 4 -2 0 10 -9 1 4 -1 -9 4 3 -7 -6 -1 -10 2 1 -10 -1
            -26 -18 4 160 -20 0 -20 -9 -2 4 -7 3 6 -7 2 7 -9 1 4 -2 -8 6 2 -6 -8 0 -10 2 1 -10 -1
            +-27 -22 4 163 -20 2 -20 -8 -6 3 -8 -3 6 -7 1 7 -9 -1 4 -3 -8 6 1 -8 -6 0 -10 2 1 -10 -1
            -24 -28 4 165 -25 8 -15 -5 -8 3 -7 -4 6 -6 -3 8 -8 -5 3 -3 -8 6 -1 -9 -4 -1 -10 3 3 -9 -3
            +-23 -36 3 156 -28 10 -10 -3 -9 3 -6 -6 6 2 -8 5 -6 -8 3 -3 -9 4 1 -9 -4 2 -9 3 3 -9 -4
            -22 -45 3 145 -30 12 -5 -2 -9 -5 3 -9 3 7 -5 -4 -3 -9 1 -4 -9 3 0 -10 -1 3 -9 3 6 -7 -5
            -23 -45 4 148 -30 12 -5 -2 -9 -5 3 -9 3 7 -5 -4 -3 -9 1 -4 -8 4 0 -10 -2 3 -9 3 6 -7 -5
            +-19 -34 4 137 -30 11 -5 -2 -9 1 -1 -9 5 7 -5 3 -7 -6 3 -2 -10 3 1 -10 -1 2 -9 4 7 -6 -5
            -15 -22 4 130 -30 10 -5 -2 -8 5 -4 -6 7 6 -5 6 -9 -2 5 -1 -10 2 1 -10 -1 1 -9 4 7 -8 -4
            -12 -12 8 125 -25 8 -3 -6 -1 8 -2 -3 9 6 -3 7 -9 -2 4 1 -10 2 2 -10 -1 -4 -6 7 7 -7 -3
            -10 -5 10 140 -15 5 0 -6 -5 6 3 -6 7 4 -6 6 -8 -3 5 1 -10 -1 4 -9 -3 -4 -4 8 1 -10 -1
            3 -18 4 140 -20 -5 3 -1 -10 1 0 -10 2 7 -7 -1 -8 -5 4 3 -9 -2 5 -7 -5 -5 -9 5 -2 -10 -1
            4 -20 4 145 -20 -5 3 -1 -10 1 0 -10 2 7 -7 -1 -8 -4 4 3 -9 -2 5 -7 -5 -5 -9 5 -2 -10 -1
            -12 -42 8 155 -45 -5 0 0 -7 7 -6 -1 8 5 -4 6 -9 -1 4 -2 -8 6 4 -6 -7 -4 -9 4 4 -9 -4
            -16 -42 8 155 -45 -5 0 0 -7 7 -7 -2 7 5 -5 6 -9 -2 4 -5 -3 8 3 -9 -4 -2 -9 4 4 -9 -4
            -18 -42 7 155 -40 -3 0 -1 -9 3 1 -4 9 6 -7 2 -7 -5 5 -7 -3 6 3 -9 -3 -1 -9 4 4 -8 -4
            -14 -48 4 155 -40 -5 0 -1 -9 -4 3 -9 3 7 -6 -4 -7 -8 2 -6 -7 4 2 -10 -3 2 -9 2 3 -8 -5
            -16 -48 4 165 -40 -5 0 -1 -9 -4 3 -9 3 7 -6 -4 -7 -8 2 -6 -7 4 2 -10 -3 2 -9 2 3 -8 -5
            -17 -45 6 155 -40 -5 0 0 -8 5 -5 -4 7 6 -4 6 -7 -3 7 -1 -9 3 -3 -9 -2 -2 -9 5 9 -6 -3
            +-17 -42 5 150 -40 -5 0 0 -9 4 -8 -1 6 6 -2 8 -2 6 8 -1 -10 3 -3 -9 -2 -1 -10 5 9 -6 -3
            -17 -38 3 145 -40 -5 0 0 -9 3 -9 1 4 9 0 3 4 8 4 -2 -10 2 -2 -9 -3 0 -10 4 9 -6 -2
            -16 -25 3 145 -35 -5 0 -8 -6 3 -9 -2 4 7 0 7 6 3 7 -1 -10 3 -1 -10 -2 -1 -9 4 6 -8 -3
            -11 -40 4 150 -40 -3 0 -6 -3 8 -5 3 8 -6 -2 8 -9 0 5 -5 -7 5 2 -10 -2 2 -9 3 1 -8 -5
            -9 -42 4 150 -40 0 0 -6 -3 8 -6 2 8 -6 -2 8 -10 0 3 -5 -7 5 2 -10 -2 2 -9 3 1 -8 -5
            -12 -38 4 150 -35 0 0 -7 -3 7 -7 0 7 -6 -2 8 -10 0 3 -6 -6 5 3 -9 -3 2 -9 3 2 -8 -5
            -12 -25 4 130 -30 -5 0 -8 3 4 1 10 2 3 4 8 -7 7 3 1 -10 2 2 -9 -2 -1 -7 7 7 -7 -3
            -14 -12 4 130 -20 -8 0 -8 3 4 2 10 1 4 5 7 -7 8 2 1 -10 2 2 -9 -2 -6 -5 6 6 -8 -2
            -6 0 5 130 -20 -6 0 -8 2 5 2 10 2 6 4 6 -7 8 1 3 -9 -2 6 -7 -5 -3 -7 6 -2 -10 -1
            0 5 5 125 -15 -5 0 -8 -1 6 2 0 10 8 -1 5 -9 -1 4 4 -8 -2 7 -6 -4 -4 -8 5 -2 -10 -1
            4 10 4 130 -10 -3 0 -7 -7 1 4 -9 3 6 -8 0 -7 -6 3 4 -9 -2 5 -7 -5 -4 -8 5 0 -10 0
            4 12 9 125 -5 -12 0 -1 -10 1 -1 -10 1 2 -10 1 4 -9 1 0 -10 1 0 -10 -1 -3 -8 5 5 -8 -4
            4 12 10 125 -3 -14 0 -1 -10 1 -1 -10 1 2 -10 1 4 -9 1 0 -9 2 0 -10 -2 -3 -8 5 5 -8 -4
            +5 11 8 128 -8 -9 0 -4 -9 2 1 -10 3 4 -9 1 0 -9 4 0 -10 1 2 -9 -3 -1 -8 5 2 -10 -2
            7 10 6 130 -12 -5 0 -7 -4 6 2 -8 5 6 -8 2 -8 -4 5 1 -10 -1 5 -8 -5 -1 -6 8 -2 -10 -1
            +6 8 5 130 -12 -6 0 -8 -2 5 5 -5 7 7 -7 1 -8 0 6 3 -8 -2 7 -6 -4 -2 -8 6 -2 -10 -1
            6 8 5 130 -12 -6 0 -8 -2 5 5 -5 7 7 -7 1 -8 1 6 4 -8 -2 7 -6 -4 -2 -8 6 -2 -10 -1
            4 5 4 130 -12 -2 0 -6 -7 4 4 -7 5 4 -9 1 -8 -3 5 1 -10 -1 5 -8 -4 -2 -8 5 0 -10 -1
            0 0 2 130 -25 10 0 0 -10 1 1 -10 2 1 -10 0 0 -6 8 -1 -9 4 3 -7 -6 0 -10 3 2 -10 -2
            -2 -5 2 135 -25 8 0 0 -10 1 1 -10 2 1 -10 0 -1 -6 8 -2 -7 7 1 -7 -7 0 -10 3 2 -10 -2
            -15 -28 3 150 -30 8 0 -3 -8 4 0 -8 5 6 -7 3 -7 -5 5 -6 -4 6 2 -10 -2 0 -10 3 3 -9 -3
            -22 -42 5 165 -30 8 -8 -5 -6 6 3 -5 8 8 0 6 -8 -6 4 -5 -8 4 0 -10 -1 2 -9 3 3 -8 -5
            -22 -42 5 155 -30 12 -10 -4 -6 6 3 -4 8 8 0 6 -8 -6 4 -5 -8 4 0 -10 -1 2 -9 3 4 -8 -5
            -18 -40 4 145 -25 15 -12 -3 -9 3 4 -7 5 6 -3 7 -8 -5 4 -1 -9 3 -1 -10 -2 -1 -9 4 3 -9 -3
            -20 -40 5 145 -20 15 -14 -2 -9 3 6 -7 4 6 -3 7 -8 -6 3 -1 -9 4 1 -10 -3 -1 -9 5 3 -9 -4
            -20 -38 4 150 -10 3 -10 -3 -9 3 5 -7 4 6 -1 7 -8 -5 4 0 -9 3 -1 -10 -2 -1 -9 4 4 -9 -3
            -20 -40 4 155 -5 3 -10 -3 -9 3 4 -7 4 8 -1 5 -8 -5 3 -3 -8 5 2 -10 -3 1 -9 3 6 -8 -4
            -14 -35 3 150 -15 5 -5 -4 -9 2 3 -8 4 9 -1 3 -7 -7 2 -3 -8 5 2 -10 -3 3 -9 2 5 -8 -4
            -14 -22 3 155 -20 5 -4 -5 -6 6 6 -2 7 8 -5 0 -6 -8 3 0 -10 3 1 -10 -2 0 -9 4 7 -7 -3
            -8 -15 3 145 -20 4 -3 -6 -5 6 7 4 6 7 -7 -1 -5 -8 2 1 -10 2 1 -10 -1 -2 -7 7 7 -7 -3
            -8 -5 3 165 -15 3 0 -8 -3 5 0 3 9 6 -8 -2 -7 -7 2 3 -10 1 1 -10 -2 -3 -4 8 0 -10 -1
            -2 5 3 150 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 4 -9 -1 4 -8 -5 -3 -8 5 -3 -10 0
            -2 5 3 145 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 4 -9 -1 3 -8 -5 -4 -8 4 -1 -10 -1
            -3 2 3 150 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 1 -10 0 6 -8 -4 -2 -9 4 2 -10 -2
            -6 -2 3 145 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 -1 -8 6 3 -5 -8 -2 -9 4 3 -9 -3
            -6 -5 3 155 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 -4 -5 8 4 -8 -4 -3 -9 4 3 -9 -3
            -7 -8 3 145 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 -4 -6 7 3 -9 -3 0 -10 3 3 -9 -4
            -8 -10 3 150 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 -3 -8 5 2 -10 -2 2 -9 3 4 -8 -5
            -14 -8 3 155 -15 0 -3 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 0 -9 3 0 -10 -2 0 -10 3 5 -8 -4
            -11 -5 3 145 -15 0 -2 -7 0 7 -6 2 8 7 -7 -3 -7 -7 2 1 -10 2 1 -10 -1 -2 -7 6 5 -7 -5
            -5 -12 3 150 -20 0 0 -6 -3 7 8 4 4 3 -9 2 -4 -8 5 1 -10 2 1 -10 -1 -3 -7 6 4 -8 -4
            +-4 -42 2 160 -32 0 0 -5 -5 7 9 3 4 -1 -7 7 -7 -6 4 0 -10 3 1 -10 -2 -2 -9 4 4 -9 -4
            -4 -50 2 165 -42 -3 0 -5 -6 6 7 2 6 -2 -8 6 -8 -2 4 -2 -9 4 2 -9 -4 -3 -9 4 2 -10 -3
            -4 -58 2 168 -45 -4 0 -5 -6 6 6 4 6 -4 -7 5 -6 5 5 -4 -9 4 3 -9 -4 -4 -9 4 4 -9 -4
            -4 -58 2 168 -45 -3 0 -5 -6 6 6 4 6 -4 -7 5 -6 6 5 -3 -9 4 3 -9 -4 -4 -9 4 4 -9 -4
            =
            =
            =
            =
            =
            +-4 -56 1 166 -44 -2 0 -5 -7 5 4 0 8 2 -9 0 -5 -3 7 -3 -9 4 3 -9 -4 -3 -9 4 4 -9 -4
            -4 -45 0 158 -40 0 0 -2 -9 -1 -3 -8 5 6 -7 -4 -5 -8 0 -1 -10 3 1 -10 -2 0 -10 3 2 -10 -2
            -2 -30 0 150 -35 0 0 -2 -10 -1 -1 -10 2 4 -9 -2 -2 -9 3 -1 -10 2 0 -10 -1 0 -10 3 2 -10 -2
            """;
    private static final int COUNT=31;
    private static float[][] poses;
    private static double length;
    private static void read() {
        var lines=POSES.strip().split("\n");
        int n=0;
        for (var line:lines) if (line.strip().charAt(0)!='+') n+=2;
        var all=new float[n+REST][];
        int at=-2;
        for (var line:lines) {
            line=line.strip();
            boolean half=line.charAt(0)=='+';
            if (!half) at+=2;
            if (line.equals("=")) { all[at]=all[at-2]; continue; }
            var words=(half?line.substring(1):line).split(" ");
            var pose=all[half?at+1:at]=new float[COUNT];
            for (int k=0;k<COUNT;k++) pose[k]=Integer.parseInt(words[k]);
            // Every way of a bone counts the same.
            for (int k=7;k<COUNT;k+=3) {
                float length=(float)Math.sqrt(pose[k]*pose[k]+pose[k+1]*pose[k+1]+pose[k+2]*pose[k+2]);
                for (int i=0;i<3;i++) pose[k+i]/=length;
            }
        }
        for (int i=n;i<all.length;i++) all[i]=all[0];
        // What is missing between two poses lies on the curve through the four around it.
        int m=all.length;
        for (int i=1;i<m;i+=2) if (all[i]==null) {
            all[i]=new float[COUNT];
            for (int k=0;k<COUNT;k++) all[i][k]=.5625f*(all[i-1][k]+all[(i+1)%m][k])-.0625f*(all[(i+m-3)%m][k]+all[(i+3)%m][k]);
        }
        length=m*STEP;
        poses=all;
    }

    /** The place of every part around its joint, in blocks: head, body, both arms, both legs, of each arm and leg first the upper half, and then the elbows and the knees. */
    final Matrix4f[] parts=new Matrix4f[PARTS];
    /** How slantwise a part is cut at its joint, along its width and along its depth, so that the pieces meet there, and how long it is. */
    final float[] wide=new float[PARTS],deep=new float[PARTS],high=new float[PARTS];
    private final float[] now=new float[COUNT];
    private final Matrix4f body=new Matrix4f();
    private final Quaternionf frame=new Quaternionf(),turn=new Quaternionf(),step=new Quaternionf();
    private final Vector3f upper=new Vector3f(),lower=new Vector3f(),middle=new Vector3f(),down=new Vector3f(),cut=new Vector3f(),joint=new Vector3f();
    { for (int i=0;i<PARTS;i++) parts[i]=new Matrix4f(); }

    /** The pose at this time, with the feet on the ground at 0. */
    void pose(double seconds,boolean slim) {
        if (poses==null) read();
        double at=seconds%length/STEP;
        int n=poses.length,i=(int)at;
        float t=(float)(at-i);
        float[] a=poses[(i+n-1)%n],b=poses[i%n],c=poses[(i+1)%n],d=poses[(i+2)%n];
        for (int k=0;k<COUNT;k++) now[k]=b[k]+.5f*t*(c[k]-a[k]+t*(2*a[k]-5*b[k]+4*c[k]-d[k]+t*(3*(b[k]-c[k])+d[k]-a[k])));
        body.identity().rotateZ(-rad(now[0])).rotateY(rad(now[1])).rotateX(rad(now[2]));
        frame.setFromNormalized(body);
        body.transformDirection(down.set(0,-1,0));
        float left=0,right=0;
        for (int side=0;side<2;side++) {
            body.transformPosition(joint.set(side==0?-2:2,0,0));
            float foot=limb(6+2*side,19+6*side,6,2);
            if (side==0) left=foot; else right=foot;
        }
        for (int side=0;side<2;side++) {
            body.transformPosition(joint.set((side==0?-1:1)*(4+(slim?1.5f:2)),10,0));
            limb(2+2*side,7+6*side,4,slim?1.5f:2);
        }
        parts[BODY].set(body);
        body.transformPosition(joint.set(0,12,0));
        parts[HEAD].translation(joint).rotateZ(-rad(now[6])).rotateY(rad(now[4])).rotateX(-rad(now[5]));
        // The lower foot stands on the ground. The weight goes from one to the other without a jolt.
        float low=-(float)Math.log(Math.exp(-4*left)+Math.exp(-4*right))/4;
        float side=(now[3]-148)*.05f;
        for (var part:parts) part.m30((part.m30()+side)/16).m31((part.m31()-low)/16).m32(part.m32()/16);
    }
    /**
     * Both halves of an arm or a leg, which begins at the joint, and the elbow or the knee between them. Returns how low it reaches.
     * Every piece comes out of the one before by the shortest turn and never rolls around its own length, whichever way it bends, so nothing can flip.
     */
    private float limb(int part,int from,float half,float wideHalf) {
        upper.set(now[from],now[from+1],now[from+2]).normalize();
        lower.set(now[from+3],now[from+4],now[from+5]).normalize();
        // Nothing bends further than this.
        float bend=upper.dot(lower);
        if (bend<-.6f) lower.fma(-bend,upper).normalize(.8f).fma(-.6f,upper);
        bend=Math.clamp(upper.dot(lower),-1f,1f);
        middle.set(upper).add(lower).normalize();
        turn.rotationTo(down,upper).mul(frame);
        // The piece in the middle is just long enough to end in a line on the inner side. So the outer side is a cut corner and no spike.
        turn.transformInverse(cut.set(lower).fma(-bend,upper));
        float side=cut.length(),knee=side<.001f?0:2*(wideHalf*Math.abs(cut.x)+2*Math.abs(cut.z))/side*(float)Math.tan(Math.acos(bend)*.25);
        place(part,upper,middle,6-knee*.5f);
        joint.fma(half-knee*.5f,upper);
        turn.premul(step.rotationTo(upper,middle));
        place(LIMBS+part/2-1,upper,middle,knee);
        joint.fma(knee,middle);
        turn.premul(step.rotationTo(middle,lower));
        place(part+1,middle,lower,6-knee*.5f);
        joint.fma(6-knee*.5f,lower);
        var end=parts[part+1];
        return joint.y-2*(Math.abs(end.m01())+Math.abs(end.m21()));
    }
    /** Two pieces meet in the plane in the middle between their ways. */
    private void place(int part,Vector3f before,Vector3f after,float length) {
        parts[part].translationRotate(joint.x,joint.y,joint.z,turn);
        turn.transformInverse(cut.set(before).add(after));
        wide[part]=-cut.x/cut.y;
        deep[part]=-cut.z/cut.y;
        high[part]=length;
    }
    private static float rad(float degrees) { return (float)Math.toRadians(degrees); }
}
