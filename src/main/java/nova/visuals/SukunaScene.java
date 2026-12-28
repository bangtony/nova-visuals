package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The plan of one Domain Expansion: when everything happens, the pose of the one who opens it, and where the camera stands. It never changes
 * after it is made. Places are blocks from the feet of that player, seconds are counted from the kill. The model looks along +z, its right side is -x.
 */
final class SukunaScene {
    static final int CINEMATIC=0,FIRST_PERSON=1,FREE=2;
    /** The words begin, and with the bell the domain opens. */
    static final double VOICE=.12,OPEN=1.92,HANDS=.36,CUT_OPEN=.70;
    /** Its name is said when it is open. A blast falls into the last sound of it, and when he has finished the storm begins. */
    final double words,blast;
    /** The storm of cuts begins and ends, the cuts are drawn on the body, it bursts, its pieces slide apart, the camera returns, all is over. */
    final double storm,calm,lines,burst,apart,fire,ash,end,over;
    /** From behind the one who opens the domain, the whole time. */
    static final int BEHIND=3;
    /** The camera is there so long before the fire. */
    private static final double WIDE=.14;
    private final float back;
    /** So long the fire takes to go out. */
    static final double GOES_OUT=.42;
    static final double OPENED=.62;
    /** How long the recording of the cuts goes on. After that it is suddenly silent. */
    static final double STORM=4.52;
    /** The parts of the one who opens it, and after them the pieces of the victim and its whole body. */
    static final int HEAD=0,BODY=1,UPPER_R=2,UPPER_L=3,FORE_R=4,FORE_L=5,LEG_R=6,LEG_L=7,OWN=8,WHOLE=OWN+SukunaCut.PIECES,PARTS=WHOLE+1;
    private static final float PIXEL=ExecutionFlight.PIXEL;
    /** The bones of the arms in sixteenths, as SukunaStage has built them. */
    static final float UPPER=6,FORE=6;

    /** The way to the victim, as an angle and as a direction, and the one to its right. */
    final float ahead;
    final Vector3f way=new Vector3f(),side=new Vector3f();
    /** Where the victim died and where it stands in the domain, and the turn of both. */
    private final Vector3f died=new Vector3f(),stands=new Vector3f();
    private final float facing;
    private final float half,front;
    private final boolean slim;

    /** The victim died there and looked that way. When the blocks of the world stay, so does the victim. */
    SukunaScene(ExecutionFlight.Room blocks,Vector3f victim,float facing,boolean slim,boolean brief,boolean keeps) {
        words=OPEN+(brief?.15:.55);
        blast=words+1.41;
        storm=words+1.95;
        calm=storm+(brief?2.30:STORM);
        lines=calm-(brief?.80:1.15);
        burst=calm+.46;
        apart=burst+.60;
        // All pieces have fallen by now.
        fire=apart+1.20;
        ash=fire+(brief?1.35:1.95);
        end=ash+GOES_OUT+.12;
        over=end+CUT_OPEN;
        this.slim=slim;
        ahead=Math.hypot(victim.x,victim.z)<.2?(float)Math.PI+facing:(float)Math.atan2(victim.x,victim.z);
        way.set((float)Math.sin(ahead),0,(float)Math.cos(ahead));
        side.set(way.z,0,-way.x);
        died.set(victim);
        if (keeps) stands.set(victim);
        else stands.set(way).mul(3.3f);
        // In the domain both stand face to face.
        this.facing=keeps?facing:facing+(float)Math.IEEEremainder(ahead+Math.PI-facing,Math.TAU);
        turned=facing;
        // The first picture is taken from the front, wherever there is room for it.
        float best=0,far=0;
        for (float more:new float[]{.30f,-.30f,0,.65f,-.65f,1.1f,-1.1f}) {
            float free=free(blocks,ahead+more);
            // Not from behind the victim either.
            double dx=victim.x,dz=victim.z,s=Math.sin(ahead+more),c=Math.cos(ahead+more),along=dx*s+dz*c;
            if (along>0 && Math.abs(dx*c-dz*s)<.75) free=(float)Math.min(free,along-.4);
            if (free>far+.25f) {
                far=free;
                best=more;
            }
            if (far>=3.3f) break;
        }
        half=best;
        back=Math.clamp(free(blocks,ahead+(float)Math.PI)-.25f,.7f,2.75f);
        front=Math.max(.95f,Math.min(3.15f,far-.2f));
    }
    private final float turned;
    private static float free(ExecutionFlight.Room blocks,float angle) {
        double x=Math.sin(angle),z=Math.cos(angle);
        for (float d=.45f;d<3.6f;d+=.1f) for (float w=-.18f;w<.2f;w+=.18f)
            if (blocks.solid(x*d+z*w,1.35,z*d-x*w) || blocks.solid(x*d+z*w,1.05,z*d-x*w)) return d;
        return 3.6f;
    }

    static float smooth(double a,double b,double t) { return (float)MiniWorld.smooth((t-a)/(b-a)); }
    /** Goes a little too far and comes back. */
    private static float over(double t) {
        t=Math.clamp(t,0.,1.)-1;
        return (float)(1+2.4*t*t*t+1.4*t*t);
    }

    // ---- The domain ----
    /** How far the shell has grown. It comes out of the hands, jerks towards the eyes and then is everywhere. */
    static float radius(double t) {
        double s=t-OPEN;
        if (s<=0) return 0;
        return (float)(s<.42?.10+5*Math.pow(s/.42,2.6):Math.min(2000,5.1+Math.pow((s-.42)*14,2.4)));
    }
    /** How dark the world is before that. */
    static float dim(double t) { return smooth(.02,.75,t); }
    /** How much of its light lies on the bodies. */
    static float deep(double t) { return smooth(OPEN+.03,OPEN+.34,t); }
    void heart(Vector3f out) { out.set(way).mul(.52f).add(0,1.40f,0); }
    /** Whether the cuts rain down now, and how wild they are. */
    float wild(double t) { return smooth(storm,storm+.5,t)*(t<calm?1:0); }
    /** The way to the bright place of the sky. It always burns behind whoever the camera looks at. */
    float core(int mode,double t) { return mode==CINEMATIC && t<storm?ahead+(float)Math.PI+.20f:mode==CINEMATIC?t<fire-WIDE?ahead-.24f:ahead-(float)Math.PI/2+.22f:ahead; }

    // ---- The victim ----
    private void place(double t,Vector3f out) { died.lerp(stands,smooth(OPEN+.04,OPEN+.36,t),out); }
    void victim(double t,double shaken,Matrix4f out) {
        var at=new Vector3f();
        place(t,at);
        float turn=turned+(facing-turned)*smooth(OPEN+.04,OPEN+.36,t),wild=wild(t),held=smooth(lines-.2,lines+.3,t);
        // Every cut that goes through it shakes it a little. Before the end it cannot move at all.
        float shake=(float)shaken*(1-.7f*held);
        out.translation(at.x+side.x*.035f*shake*(float)Math.sin(t*71),at.y,at.z+side.z*.035f*shake*(float)Math.sin(t*71))
                .rotateY(turn+.05f*shake*(float)Math.sin(t*53)).rotateX(-.06f*wild+.045f*shake*(float)Math.sin(t*47)).scale(PIXEL);
    }

    // ---- The one who opens it ----
    private static Matrix4f joint(Matrix4f root,int part) {
        var j=ExecutionScene.JOINTS[part];
        return new Matrix4f(root).translate(j[0],j[1],j[2]);
    }
    /** The own eyes see the hands farther away than they are. */
    void killer(double t,boolean inside,Matrix4f[] out) {
        float up=over(t/HANDS),breath=(float)Math.sin(t*2.1),struck=t>burst?(float)(Math.exp(-(t-burst)*7)*(1-Math.exp(-(t-burst)*60))):0;
        var root=new Matrix4f().rotateY(ahead).scale(PIXEL);
        // The look is lowered while the hands meet, and goes to the victim when the domain is there.
        float low=.20f*smooth(0,HANDS,t)-.17f*smooth(OPEN-.1,OPEN+.5,t)+.10f*struck;
        out[HEAD]=joint(root,ExecutionScene.HEAD).rotateX(low+.012f*breath);
        out[BODY]=joint(root,ExecutionScene.BODY);
        out[LEG_R]=joint(root,ExecutionScene.LEG_R).rotateZ(-.015f);
        out[LEG_L]=joint(root,ExecutionScene.LEG_L).rotateZ(.015f);
        var arms=new Matrix4f(root);
        if (inside) {
            // Close to the eyes at first, then low enough to see what comes.
            float sinks=smooth(OPEN-.05,OPEN+.55,t);
            arms.translate(0,-1f-2.3f*sinks,5.2f+1.2f*sinks).rotateX(-.10f+.10f*sinks);
        }
        // The elbows hang wide, and the hands are folded right before the mouth, below the eyes.
        for (int i=0;i<2;i++) {
            int s=i==0?-1:1;
            float beside=slim?5.5f:6,arc=(float)Math.sin(Math.PI*Math.clamp(up,0,1)),push=.12f*breath-.9f*struck;
            var shoulder=new Vector3f(s*beside,22,0);
            var elbow=new Vector3f(s*(beside+.35f),16.7f,-.4f).lerp(new Vector3f(s*8.3f,17.3f+.4f*push,2.7f),up).add(s*1.1f*arc,.4f*arc,.3f*arc);
            var wrist=new Vector3f(s*(beside+.5f),12.1f,.5f).lerp(new Vector3f(s*1.6f,23.9f+push,6.7f),up).add(s*2.6f*arc,1.2f*arc,2.4f*arc);
            out[UPPER_R+i]=bone(arms,shoulder,elbow,UPPER,new Vector3f(0,0,1));
            out[FORE_R+i]=bone(arms,elbow,wrist,FORE,new Vector3f(0,up,1-.55f*up));
        }
        if (!inside) return;
        out[HEAD]=out[BODY]=out[LEG_R]=out[LEG_L]=null;
    }
    /** A bone from here to there. Its model hangs down from its joint, and this is how long it is. */
    private static Matrix4f bone(Matrix4f root,Vector3f from,Vector3f to,float length,Vector3f front) {
        var y=new Vector3f(from).sub(to);
        float real=y.length();
        y.div(real);
        var x=y.cross(front,new Vector3f()).normalize();
        var z=x.cross(y,new Vector3f());
        float s=real/length;
        return new Matrix4f(root).mul(new Matrix4f(x.x,x.y,x.z,0,y.x*s,y.y*s,y.z*s,0,z.x,z.y,z.z,0,from.x,from.y,from.z,1));
    }

    // ---- The camera ----
    private void at(Vector3f out,double along,double beside,double up) {
        out.set((float)(way.x*along+side.x*beside),(float)up,(float)(way.z*along+side.z*beside));
    }
    /** Where it stands, what it looks at, and how wide it sees, in degrees. Below 0 the angle stays as it is. */
    float camera(int mode,double t,Vector3f eye,Vector3f goal) {
        if (mode==FIRST_PERSON) {
            at(eye,.06,0,1.62);
            place(t,goal);
            goal.y+=1.12f;
            // At first the look is on the own hands.
            goal.lerp(new Vector3f(way).mul(.62f).add(0,1.30f,0),(1-smooth(OPEN-.2,OPEN+.5,t))*.80f);
            return -1;
        }
        if (mode==BEHIND) {
            // Over the shoulder. It comes a little closer while the hands meet, and is thrown back when the domain opens.
            float in=smooth(0,OPEN,t)*(1-smooth(OPEN,OPEN+.35,t)),wide=smooth(OPEN,OPEN+.5,t),far=back*(1-.16f*in)+(3.05f-back)*wide;
            at(eye,-far,1.22+.10*Math.sin(t*.45),1.86+.22*wide);
            at(goal,3.3,.10,1.22-.12*wide);
            return 60+6*wide;
        }
        if (t<OPEN+OPENED) {
            // The whole figure at first, then closer and closer to the hands and the face.
            float k=smooth(.25,OPEN,t),near=Math.min(front,1.5f),far=front+(near-front)*k,turn=ahead+half*(1-.35f*k),kick=smooth(OPEN,OPEN+.25,t);
            eye.set((float)Math.sin(turn)*far,1.20f+.05f*k,(float)Math.cos(turn)*far);
            goal.set(0,1.02f+.25f*k+.12f*Math.max(0,1.9f-front),0);
            return 44+18*kick;
        }
        if (t<storm) {
            // Far back, low above the water: the victim before the one who has opened it, and the burning sky behind both.
            float k=smooth(OPEN+OPENED,storm+.4,t);
            at(eye,6.5+.9*k,-2.05+.75*k,.34+.30*k);
            at(goal,1.0,-.15,1.22);
            return 54;
        }
        double hold=storm+(lines-storm)*.54;
        if (t<hold) {
            // Over the shoulder.
            float k=(float)((t-storm)/(hold-storm));
            at(eye,-2.35+.35*k,1.55-.55*k,1.72-.22*k);
            at(goal,3.3,-.15,1.08);
            return 60;
        }
        if (t<lines) {
            // From the ground, around the victim.
            float k=(float)((t-hold)/(lines-hold)),turn=.86f-.62f*k,far=3.0f;
            at(eye,3.3-Math.cos(turn)*far,-Math.sin(turn)*far,.42+.20*k);
            at(goal,3.3,0,1.16);
            return 58;
        }
        // The victim alone, and back again when it falls apart.
        float in=smooth(lines,calm,t),back=smooth(burst,apart+.8,t);
        if (t>=fire-WIDE) {
            // From the side, wide enough for both: the one who has opened the domain, and the fire.
            float k=(float)((t-fire+WIDE)/(end-fire+WIDE)),hit=smooth(fire+.10,fire+.55,t);
            at(eye,1.55-.55*k,4.45+.95*hit+.35*k,.62+.22*hit+.12*k);
            at(goal,2.2,0,.92+.42*hit);
            return 56;
        }
        at(eye,3.3-(2.45-.40*in+.72*back),.62-.25*in-.35*back,1.22-.10*in-.42*back);
        at(goal,3.3,0,1.04-.40*back);
        return 47-3*in+9*back;
    }
}
