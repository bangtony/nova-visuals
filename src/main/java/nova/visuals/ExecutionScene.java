package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The plan of one scene and the pose of everybody in it at any moment. It never changes after it is made, so a background thread may ask it too.
 * Places are blocks from the feet of the victim. The model of a player looks along +z, and its right side is -x.
 */
final class ExecutionScene {
    /** Seconds of the scene: the killer has arrived, the shot, the gun goes down, it is away, the camera returns. */
    static final double DASH=.34,DRAW=.18,AIMED=.56,SHOT=.98,LOWER=SHOT+.82,SHEATH=SHOT+1.22,BACK=SHOT+1.32,END=SHOT+1.72;
    /** The parts, as in the shaders: six of the killer, six of the victim, and single ones. */
    static final int HEAD=0,BODY=1,ARM_R=2,ARM_L=3,LEG_R=4,LEG_L=5,VICTIM=6,HELMET=12,GUN=13,SLIDE=14,HAMMER=15,BRASS=16,PARTS=17;
    static final int CINEMATIC=0,FIRST_PERSON=1,FREE=2;
    private static final float PIXEL=ExecutionFlight.PIXEL;
    /** The joints in sixteenths: neck, shoulders, hips. */
    static final float[][] JOINTS={{0,24,0},{0,24,0},{-5,22,0},{5,22,0},{-1.9f,12,0},{1.9f,12,0}};
    /** The gun in the hand, along the arm and above it, and the end of its barrel from there. */
    private static final float HELD=8.8f,RAISED=2.55f,LARGE=.96f,BARREL=7.2f*LARGE,BORE=1.04f*LARGE;

    /** Face to face: how far away the killer stands in sixteenths, and how far the left hand pushes the head and the body aside. */
    private static final float NEAR=16,TILT=.21f,LEAN=.06f;
    /** Whether the killer stands right before the face. Otherwise beside the victim. Only for the own eyes. */
    final boolean close;
    /** When the barrel touches the temple. */
    final double ready;
    /** The way the victim looked before it turned to the killer. */
    private final float was;
    /** How far the head is tilted at the shot. */
    float roll;
    /** Both arms at the end of their ways, counted from the killer in sixteenths, and the gun from the right arm. */
    private final Quaternionf rightTurn=new Quaternionf(),leftTurn=new Quaternionf();
    private final Vector3f rightJoint=new Vector3f(),leftJoint=new Vector3f(),leftEarly=new Vector3f(),kick=new Vector3f();
    private final Matrix4f held=new Matrix4f();

    /** The way the victim looks, the one the killer looks, and how much further the killer turns the shoulder in. */
    final float facing,ahead;
    private static final float STANCE=.62f;
    final Vector3f aim=new Vector3f(),stand=new Vector3f(),from=new Vector3f(),fall=new Vector3f(),muzzle=new Vector3f(),temple=new Vector3f();
    private final Quaternionf aimed=new Quaternionf();
    private final float lying,room,side;
    /** Whether there is a helmet, and whether it flies away with the shot or is gone at once. */
    final boolean helmet,flies;

    ExecutionScene(ExecutionFlight.Room blocks,float facing,Vector3f from,boolean helmet,boolean flies,boolean armored,boolean close) {
        this.close=close;
        ready=close?.78:AIMED;
        was=facing;
        // Face to face the victim turns to the one who comes.
        if (close && Math.hypot(from.x,from.z)>.3) facing=(float)Math.atan2(from.x,from.z);
        this.helmet=helmet;
        this.flies=helmet && flies;
        this.from.set(from);
        // The killer needs a free place to stand. Where there is none, the victim turns.
        float turned=facing;
        for (float more:new float[]{0,.5f,-.5f,1.05f,-1.05f,1.6f,-1.6f,2.3f,-2.3f,3.14f}) {
            place(facing+more);
            if (!Float.isNaN(stand.y=floor(blocks,stand.x,stand.z))) {
                turned=facing+more;
                break;
            }
        }
        if (Float.isNaN(stand.y)) {
            place(facing);
            stand.y=0;
        }
        this.facing=turned;
        // The gun is in the right hand, so face to face it comes from the other side.
        ahead=turned+(float)Math.PI/2*(close?-1:1);
        if (!close) aim();
        // The body falls where there is room for it.
        fall.set((float)Math.sin(ahead),0,(float)Math.cos(ahead));
        for (float more:new float[]{0,.6f,-.6f,1.2f,-1.2f,2.2f,-2.2f}) {
            float x=(float)Math.sin(ahead+more),z=(float)Math.cos(ahead+more);
            if (blocks.solid(x*.6,.25,z*.6) || blocks.solid(x*1.2,.25,z*1.2) || blocks.solid(x*1.7,.25,z*1.7)) continue;
            fall.set(x,0,z);
            break;
        }
        lying=(armored?1.02f:.27f)*PIXEL;
        // The camera sees both from the side the victim looks to.
        float best=0,far=0;
        for (float more:new float[]{0,.45f,-.45f,.9f,-.9f,(float)Math.PI,2.6f,-2.6f}) {
            float angle=this.facing+more,free=free(blocks,angle);
            if (free>far+.35f) {
                far=free;
                best=angle;
            }
            if (far>=WIDE) break;
        }
        side=best;
        room=Math.max(1.1f,far-.25f);
        topple();
        if (close) hands();
    }
    private static final float WIDE=3.0f;
    private float free(ExecutionFlight.Room blocks,float angle) {
        float x=(stand.x)*.5f,z=(stand.z)*.5f;
        for (float d=.3f;d<=WIDE;d+=.15f) for (float w=-.34f;w<.4f;w+=.34f) {
            double px=x+Math.sin(angle+w)*d,pz=z+Math.cos(angle+w)*d;
            if (blocks.solid(px,1.5,pz) || blocks.solid(px,1.05,pz)) return d;
        }
        return WIDE;
    }
    /** The floor under this place, not higher or lower than one step. NaN when nobody can stand here. */
    private static float floor(ExecutionFlight.Room blocks,float x,float z) {
        float y=1.01f;
        while (y>-1.1f && !blocks.solid(x,y-.05f,z)) y-=.05f;
        if (y<=-1.1f || y>.9f) return Float.NaN;
        for (float up:new float[]{.15f,.9f,1.7f}) if (blocks.solid(x,y+up,z)) return Float.NaN;
        return y;
    }
    /** Where the killer has to stand for this turn of the victim, without the height. */
    private void place(float facing) {
        if (close) {
            stand.set((float)Math.sin(facing)*NEAR*PIXEL,0,(float)Math.cos(facing)*NEAR*PIXEL);
            return;
        }
        float g=facing+(float)Math.PI/2,b=g+STANCE,reach=(HELD+BARREL+4+gap())*PIXEL;
        float sx=-(float)Math.sin(g)*reach,sz=-(float)Math.cos(g)*reach;
        // From the shoulder back to the feet. The arm hangs a little beside its joint.
        sx-=-5*PIXEL*(float)Math.cos(b)-PIXEL*(float)Math.cos(g);
        sz-=5*PIXEL*(float)Math.sin(b)+PIXEL*(float)Math.sin(g);
        stand.set(sx,0,sz);
    }
    /** From the temple to the barrel. A helmet is thicker than the head. */
    private float gap() { return helmet?1.5f:.8f; }
    /** Points the arm so that the barrel ends just before the temple. */
    private void aim() {
        float gx=(float)Math.sin(ahead),gz=(float)Math.cos(ahead);
        temple.set(-gx*4*PIXEL,28*PIXEL,-gz*4*PIXEL);
        float shoulder=stand.y+22*PIXEL,tilt=0;
        for (int i=0;i<8;i++) {
            float up=(float)(Math.sin(tilt)*(HELD+BARREL)+Math.cos(tilt)*(RAISED+BORE))*PIXEL;
            tilt+=(temple.y-shoulder-up)/((HELD+BARREL)*PIXEL);
            tilt=Math.clamp(tilt,-.9f,.9f);
        }
        float c=(float)Math.cos(tilt),s=(float)Math.sin(tilt);
        aim.set(gx*c,s,gz*c);
        aimed.set(arm(aim,new Vector3f(-gx*s,c,-gz*s)));
        // On a step the arm is not quite long enough or too long, so the killer stands a little closer or further.
        float flat=(float)((HELD+BARREL)*c-(RAISED+BORE)*s)*PIXEL,wanted=(HELD+BARREL)*PIXEL;
        stand.x+=gx*(wanted-flat);
        stand.z+=gz*(wanted-flat);
        muzzle.set(temple).fma(-gap()*PIXEL,aim);
    }
    /** Face to face: the left hand lies on the cheek and pushes the head aside, the right one holds the gun to the other temple. */
    private void hands() {
        var all=new Matrix4f[PARTS];
        var killer=new Matrix4f().translate(stand).rotateY(facing+(float)Math.PI).scale(PIXEL).invert();
        victim(ready-.24,all);
        var early=new Matrix4f(killer).mul(all[VICTIM+HEAD]);
        victim(SHOT-1e-4,all);
        var head=new Matrix4f(killer).mul(all[VICTIM+HEAD]);
        roll=TILT+LEAN;
        var up=new Vector3f();
        // From the side and a little from the front, so that the wrist does not have to break.
        var way=new Matrix4f(killer).rotateY(facing).transformDirection(new Vector3f(-.87f,-.05f,-.49f)).normalize();
        var tip=head.transformPosition(new Vector3f(4.5f+gap(),4.1f,.9f));
        upright(way,up);
        var side=way.cross(up,new Vector3f());
        var at=new Vector3f(tip).fma(-BARREL,way).fma(-BORE,up);
        var gun=new Matrix4f(way.x,way.y,way.z,0,up.x,up.y,up.z,0,side.x,side.y,side.z,0,at.x,at.y,at.z,1);
        reach(new Vector3f(at).fma(-RAISED,up),new Vector3f(-9.5f,15.5f,-1.5f),-1,rightJoint,rightTurn);
        held.translation(rightJoint).rotate(rightTurn).invert().mul(gun);
        kick.set(way).negate();
        var cheek=new Vector3f(-6.3f-(helmet?1:.25f),2.5f,1.7f);
        var last=head.transformPosition(new Vector3f(cheek));
        reach(last,new Vector3f(8.5f,14.5f,-1.5f),1,leftJoint,leftTurn);
        leftEarly.set(leftJoint).add(early.transformPosition(cheek)).sub(last);
        aim.set(new Matrix4f().rotateY(facing).transformDirection(new Vector3f(-.87f,-.05f,-.49f))).normalize();
        var world=new Matrix4f(killer).invert();
        world.transformPosition(muzzle.set(tip));
        world.transformPosition(temple.set(head.transformPosition(new Vector3f(4,4.1f,.9f))));
    }
    private static void upright(Vector3f way,Vector3f up) { up.set(0,1,0).fma(-way.y,way).normalize(); }
    /** An arm that comes from here and has its hand there. Its middle lies beside the joint. */
    private static void reach(Vector3f hand,Vector3f from,float beside,Vector3f joint,Quaternionf turn) {
        var way=new Vector3f(hand).sub(from).normalize();
        var up=new Vector3f();
        upright(way,up);
        turn.set(arm(way,up));
        joint.set(hand).fma(-HELD,way).sub(turn.transform(new Vector3f(beside,0,0)));
    }
    /** How far the head is pushed aside. */
    private float pushed(double t) { return close?smooth(ready-.24,ready-.03,t):0; }
    /** The turn of an arm that points along a way, with the back of the hand up. */
    private static Quaternionf arm(Vector3f way,Vector3f up) {
        var y=new Vector3f(way).negate();
        var x=y.cross(up,new Vector3f());
        return new Matrix4f(x.x,x.y,x.z,0,y.x,y.y,y.z,0,up.x,up.y,up.z,0,0,0,0,1).getNormalizedRotation(new Quaternionf());
    }

    // ---- Curves ----
    static float smooth(double a,double b,double t) { return (float)MiniWorld.smooth((t-a)/(b-a)); }
    private static float out(double t) {
        t=Math.clamp(t,0.,1.);
        return (float)(1-Math.pow(1-t,3));
    }
    /** Goes a little too far and comes back. */
    private static float over(double t) {
        t=Math.clamp(t,0.,1.)-1;
        return (float)(1+2.2*t*t*t+1.2*t*t);
    }
    /** The killer starts at once and stops sharply. */
    private static float dash(double t) {
        t=Math.clamp(t/DASH,0.,1.);
        return (float)(t<.35?1.9*t*t:1-(1-t)*(1-t)*(1-t)*2.794);
    }

    // ---- The victim ----
    /** The shot itself throws the body over: a rod that starts with a blow, falls by its weight and jumps up once. */
    private static final int STEPS=240;
    private static final float BLOW=2.3f,WEIGHT=14.5f,THROWN=.30f;
    private float[] way;
    /** When the body hits the ground. */
    double lands;
    /** How far from the feet the neck and the middle of the body come to lie. */
    float neckAt=1.45f,middleAt=.95f;
    private void topple() {
        way=new float[STEPS+1];
        double turn=0,speed=BLOW,step=1./STEPS;
        boolean down=false;
        for (int i=0;i<=STEPS;i++) {
            way[i]=(float)turn;
            speed+=WEIGHT*Math.max(.05,Math.sin(turn))*step*(down && turn>Math.PI/2-.002?0:1);
            turn+=speed*step;
            if (turn>=Math.PI/2) {
                turn=Math.PI/2;
                if (!down) lands=i*step;
                down=true;
                speed=speed>1.2?-.24*speed:0;
            }
        }
        neckAt+=THROWN;
        middleAt+=THROWN;
    }
    /** How far the upper body is thrown ahead of the legs, never into the ground. */
    private float bend(double s) {
        if (s<=0) return 0;
        return (float)Math.min(.66*Math.exp(-4.6*s)*Math.sin(Math.min(Math.PI,s*8.5)),Math.PI/2-tilt(s));
    }
    /** How far the legs give way. */
    private float knees(double s) { return s>0?.62f*smooth(0,.20,s)*(1-.45f*smooth(lands-.05,lands+.25,s)):0; }
    private float tilt(double s) {
        if (s<=0) return 0;
        float f=(float)Math.min(s*STEPS,STEPS-.001);
        int i=(int)f;
        return way[i]+(way[i+1]-way[i])*(f-i);
    }
    private void root(double s,Matrix4f out,boolean upper) {
        out.identity();
        float tilt=tilt(s);
        if (s>0) {
            float slid=THROWN*(float)(1-Math.exp(-3.6*s)),sunk=12*PIXEL*(1-(float)Math.cos(knees(s)*.85))*(float)Math.cos(tilt);
            out.translate(fall.x*slid,-sunk,fall.z*slid);
        }
        if (tilt>0) {
            float x=fall.x*2*PIXEL,z=fall.z*2*PIXEL;
            out.translate(x,lying*(float)Math.sin(tilt),z).rotate(tilt,fall.z,0,-fall.x).translate(-x,0,-z);
        }
        float bend=upper?bend(s):0;
        if (bend!=0) out.translate(0,12*PIXEL,0).rotate(bend,fall.z,0,-fall.x).translate(0,-12*PIXEL,0);
        // It turns its back to the ground.
        float last=(float)Math.atan2(-fall.x,-fall.z),turn=(float)Math.IEEEremainder(last-facing,Math.TAU);
        out.rotateY(facing+turn*smooth(.02,.46,s)+(float)Math.IEEEremainder(was-facing,Math.TAU)*(1-smooth(0,DASH*.9,s+SHOT)));
        if (close) out.rotateZ(LEAN*pushed(s+SHOT)*(1-smooth(0,.3,s)));
        out.scale(PIXEL);
    }
    /** The neck at this time after the shot. Returns the way that it points. */
    Vector3f neck(float s,Vector3f place) {
        var root=new Matrix4f();
        root(s,root,true);
        root.transformPosition(place.set(0,24.3f,0));
        return root.transformDirection(new Vector3f(0,1,0)).normalize();
    }
    private static Matrix4f joint(Matrix4f root,int part) { return new Matrix4f(root).translate(JOINTS[part][0],JOINTS[part][1],JOINTS[part][2]); }

    private void victim(double t,Matrix4f[] out) {
        double s=t-SHOT;
        Matrix4f root=new Matrix4f(),legs=new Matrix4f();
        root(s,root,true);
        root(s,legs,false);
        // Dazed, and pushed away a little by the barrel.
        float dazed=1-smooth(0,.05,s),sway=(float)Math.sin(t*3.1)*.03f*dazed,touch=smooth(ready-(close?.24:.10),ready,t)*dazed;
        out[VICTIM+HEAD]=s>=0?null:joint(root,HEAD).rotateY(.10f*(1-touch)).rotateX(.20f*(1-touch)+.5f*sway).rotateZ(close?TILT*pushed(t):-.02f*touch);
        out[VICTIM+BODY]=joint(root,BODY);
        float loose=(float)(s<=0?0:Math.exp(-s*2.6)*Math.sin(s*9)),spread=tilt(s)/(float)(Math.PI/2);
        // The arms cannot follow at once.
        float flung=s>0?(float)(Math.exp(-4.2*s)*Math.sin(Math.min(Math.PI*2,s*9.5))):0,knees=knees(s);
        out[VICTIM+ARM_R]=joint(root,ARM_R).rotateZ(-.06f-1.05f*spread+.25f*loose+(close?.55f:-1.35f)*flung).rotateX(sway-1.1f*loose);
        out[VICTIM+ARM_L]=joint(root,ARM_L).rotateZ(.06f+.72f*spread-.2f*loose+(close?1.35f:-.55f)*flung).rotateX(-sway-.7f*loose);
        out[VICTIM+LEG_R]=joint(legs,LEG_R).rotateZ(-.14f*spread).rotateX(-.14f*loose-knees);
        out[VICTIM+LEG_L]=joint(legs,LEG_L).rotateZ(.20f*spread).rotateX(.09f*loose+knees*.7f);
        if (helmet && s<0) out[HELMET]=new Matrix4f(out[VICTIM+HEAD]);
    }

    // ---- The killer ----
    private void feet(double t,Vector3f out) { from.lerp(stand,dash(t),out); }
    private void killer(double t,Matrix4f[] out) {
        double s=t-SHOT;
        var at=new Vector3f();
        feet(t,at);
        float way=(float)Math.atan2(stand.x-from.x,stand.z-from.z),b=close?facing+(float)Math.PI:ahead+STANCE;
        float run=1-smooth(DASH*.62,DASH*1.05,t),turn=b+(float)Math.IEEEremainder(way-b,Math.TAU)*run;
        double gone=from.distance(at);
        float hit=(float)(s<=0?0:Math.exp(-s*7.5)*(1-Math.exp(-s*70))),stride=(float)Math.sin(gone*2.7)*1.05f*run;
        var root=new Matrix4f().translate(at).rotateY(turn).rotateX(.42f*run-.10f*hit).scale(PIXEL);
        float down=smooth(LOWER,SHEATH-.06,t);
        float looks=(float)Math.IEEEremainder(ahead-turn,Math.TAU)*(1-.55f*down);
        out[HEAD]=joint(root,HEAD).rotateY(looks).rotateX(-.42f*run+.05f-.10f*hit+.16f*down);
        out[BODY]=joint(root,BODY);
        out[LEG_R]=joint(root,LEG_R).rotateX(stride-.10f*(1-run)).rotateZ(-.05f*(1-run));
        out[LEG_L]=joint(root,LEG_L).rotateX(-stride+.16f*(1-run)).rotateZ(.05f*(1-run));
        out[ARM_L]=joint(root,ARM_L).rotateX(stride*.9f+.10f*(1-run)).rotateZ(.07f+.05f*hit);
        if (close) {
            closely(t,s,down,hit,stride,new Matrix4f().translate(at).rotateY(turn+follows(at,s)).scale(PIXEL),out);
            return;
        }

        // The arm with the gun: hanging, up to the temple, thrown up by the shot, down again.
        var hangs=new Quaternionf().rotationY(turn).rotateX(-stride*.9f-.06f).rotateZ(-.08f);
        float up=over((t-DRAW-.04)/(AIMED-DRAW-.04))*(1-down);
        var pose=hangs.slerp(aimed,Math.clamp(up,0,1.08f),new Quaternionf());
        pose.rotateX(-.55f*hit+(float)(t>AIMED && s<0?.006*Math.sin(t*21):0));
        var shoulder=root.transformPosition(new Vector3f(-5,22,0));
        // Pushed back into the shoulder.
        shoulder.fma(-.055f*hit,aim);
        var arm=new Matrix4f().translate(shoulder).rotate(pose).scale(PIXEL);
        out[ARM_R]=arm;

        // Once around the finger on the way up and on the way down.
        float spin=(float)Math.TAU*(1-out((t-DRAW)/(AIMED-DRAW-.05)))-(float)Math.TAU*smooth(LOWER-.02,SHEATH-.12,t);
        float holster=1-smooth(DRAW-.06,DRAW+.10,t)+smooth(SHEATH-.14,SHEATH,t);
        var gun=new Matrix4f(arm).translate(-1-1.9f*holster,-HELD+1.2f*holster,RAISED*(1-holster)-.4f*holster).rotateZ(-(float)Math.PI/2).rotateX((float)Math.PI/2);
        gun.scale(LARGE).translate(1.5f,-.9f,0).rotateZ(spin).translate(-1.5f,.9f,0);
        out[GUN]=gun;
        moving(t,s,gun,out);
    }
    /** How far the look has gone down after the body. */
    private float low(double s) { return smooth(.03,lands+.25,s); }
    /** The arms turn with that look. */
    private float follows(Vector3f at,double s) {
        float low=.95f*low(s);
        return low<=0?0:(float)Math.IEEEremainder(Math.atan2(fall.x*low-at.x,fall.z*low-at.z)-facing-Math.PI,Math.TAU);
    }
    /** Both arms, face to face. */
    private void closely(double t,double s,float down,float hit,float stride,Matrix4f root,Matrix4f[] out) {
        float up=over((t-ready+.40)/.38)*(1-down);
        var joint=new Vector3f(-5,22,0).lerp(rightJoint,up).fma(1.1f*hit,kick);
        var pose=new Quaternionf().rotationX(-stride*.9f-.06f).slerp(rightTurn,Math.clamp(up,0,1.06f));
        pose.rotateX(-.36f*hit+(float)(t>ready && s<0?.005*Math.sin(t*21):0));
        out[ARM_R]=new Matrix4f(root).translate(joint).rotate(pose);
        // Once around the finger on the way up and on the way down.
        float spin=(float)Math.TAU*(1-out((t-ready+.42)/.34))-(float)Math.TAU*smooth(LOWER-.02,SHEATH-.12,t);
        var gun=new Matrix4f(out[ARM_R]).mul(held).scale(LARGE).translate(1.5f,-.9f,0).rotateZ(spin).translate(-1.5f,.9f,0);
        out[GUN]=gun;
        moving(t,s,gun,out);
        // The left hand comes first. The shot throws it back.
        float held=over((t-DASH+.06)/.26)*(1-smooth(.015,.40,s));
        // Afterwards it hangs behind, out of the view of the body.
        float away=smooth(.05,.40,s);
        var from=new Vector3f(5+4*away,22-7*away,-9*away).lerp(new Vector3f(leftEarly).lerp(leftJoint,pushed(t)),held);
        out[ARM_L]=new Matrix4f(root).translate(from).rotate(new Quaternionf().rotationX(stride*.9f-.06f).slerp(leftTurn,Math.clamp(held,0,1.06f)).rotateX(-.30f*hit));
    }
    /** The slide and the hammer. */
    private void moving(double t,double s,Matrix4f gun,Matrix4f[] out) {
        // Thrown back by the shot, a moment at the end, and forward again by its spring, where it stops hard.
        float back=s<=0 || s>=.20?0:s<.026?(float)Math.sin(Math.PI/2*s/.026):s<.058?1-.05f*(float)Math.sin(Math.PI*(s-.026)/.032):s<.128?1-(float)Math.pow((s-.058)/.070,1.6):.05f*(float)(Math.sin(Math.PI*(s-.128)/.072)*(1-(s-.128)/.072));
        out[SLIDE]=new Matrix4f(gun).translate(-2.45f*back,0,0);
        // It is cocked while it already touches the temple.
        float cocked=s<0?smooth(ready+.10,ready+.17,t):s<.012?0:Math.max(back,.9f);
        out[HAMMER]=new Matrix4f(gun).translate(-1.29f,.133f,0).rotateZ(.62f*cocked);
    }

    /** All parts at this time. What is not there is null. */
    void pose(double t,ExecutionFlight flight,Matrix4f[] out) {
        java.util.Arrays.fill(out,null);
        victim(t,out);
        if (t<END) killer(t,out);
        float s=(float)(t-SHOT);
        if (s<0 || flight==null) return;
        var place=new Vector3f();
        var turn=new Quaternionf();
        if (flies) {
            flight.helmet.at(s,place,turn);
            // The helmet is drawn from the neck.
            out[HELMET]=new Matrix4f().translate(place).rotate(turn).scale(PIXEL).translate(0,-4,0);
        }
        flight.brass.at(Math.max(0,s-.03f),place,turn);
        out[BRASS]=new Matrix4f().translate(place).rotate(turn).scale(PIXEL);
    }
    /** What the flight has to know. */
    ExecutionFlight.Start start(long seed) {
        var all=new Matrix4f[PARTS];
        pose(SHOT-1e-4,null,all);
        var port=all[GUN].transformPosition(new Vector3f(1.7f,1.35f,.45f));
        var eject=all[GUN].transformDirection(new Vector3f(-.35f,1.0f,.75f)).normalize().mul(3.4f);
        var head=all[VICTIM+HEAD].transformPosition(new Vector3f(0,4,0));
        return new ExecutionFlight.Start(head,facing,roll,new Vector3f(aim),all[VICTIM+HEAD].getUnnormalizedRotation(new Quaternionf()).normalize(),port,eject,
                all[GUN].getUnnormalizedRotation(new Quaternionf()).normalize(),this,seed);
    }

    // ---- The camera ----
    /** Where the camera would stand in the middle of the scene, and what it looks at. */
    void camera(int mode,double t,Vector3f eye,Vector3f goal) {
        double s=t-SHOT;
        if (mode==FIRST_PERSON) {
            feet(t,eye);
            float hit=(float)(s<=0?0:Math.exp(-s*6)*(1-Math.exp(-s*60))),low=smooth(.08,lands+.30,s);
            if (close) {
                // At last a look at what is left, but no closer to it.
                eye.y+=1.62f;
                goal.set(0,26.6f*PIXEL+.20f*hit,0);
                low=low(s);
                goal.add(fall.x*.95f*low,-1.12f*low,fall.z*.95f*low);
                return;
            }
            eye.add(-.05f*(float)Math.sin(ahead),1.62f,-.05f*(float)Math.cos(ahead));
            goal.set(0,26.5f*PIXEL+.35f*hit,0).add(fall.x*.75f*low,-1.15f*low,fall.z*.75f*low);
            return;
        }
        float in=smooth(DASH*.5,SHOT,t),after=smooth(0,1.1,s),angle=side-.34f+.40f*in+.22f*after;
        float far=Math.min(room,2.75f-.45f*in+.35f*after);
        float mx=stand.x*.46f*(1-after)+fall.x*.30f*after,mz=stand.z*.46f*(1-after)+fall.z*.30f*after;
        eye.set(mx+(float)Math.sin(angle)*far,1.52f-.18f*in+.22f*after,mz+(float)Math.cos(angle)*far);
        goal.set(mx,1.42f-.62f*after,mz);
    }
}
