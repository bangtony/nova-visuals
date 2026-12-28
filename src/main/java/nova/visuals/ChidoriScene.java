package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The plan of one Chidori: when everything happens, how both fighters move, where the lightning is, how the victim falls, and where the camera
 * stands. It never changes after it is made. Places are blocks from the feet of the player at the kill, seconds are counted from there.
 */
final class ChidoriScene {
    static final int CINEMATIC=0,FIRST_PERSON=1,FREE=2,BEHIND=3;
    static final int SELF=0,FOE=1,ACTORS=2,PARTS=ACTORS*RasenganPose.BONES;
    private static final float PIXEL=RasenganPose.PIXEL;
    /** The recording of the eye begins so long before it is heard. */
    static final double SOON=.07;
    /** The eyes open. */
    static final double AWAKE=.36;
    /** The face is gone from the picture, the hand catches fire, the run, the blow, the discharge, the arm is pulled out, the camera returns, all is over. */
    final double cut,lit,go,hit,burst,leaves,end,over;
    /** The heart of the lightning in the hand, in blocks. */
    final float size;
    private final boolean keeps,slim;
    private final ExecutionFlight.Room blocks;

    /** Where the run begins, the way to the victim and the one to the left of it. */
    final Vector3f from=new Vector3f(),way=new Vector3f(),side=new Vector3f();
    final float ahead;
    /** Where the victim died, where the blow meets it and where the player stands then. */
    private final Vector3f died=new Vector3f(),stands=new Vector3f(),strikes=new Vector3f();
    private final float turned,run,high;
    private final boolean flat;
    /** The middle between the raised eyes, and the one that the camera goes to. */
    private final Vector3f face=new Vector3f(),pupil=new Vector3f();
    /** Everything is seen out of the eyes of the one who does it. */
    boolean eyes;

    /** The victim died there and looked that way. It falls at most so far, and the run begins at most so far behind the player. */
    ChidoriScene(ExecutionFlight.Room blocks,Vector3f victim,float facing,boolean slim,boolean brief,boolean keeps,float size,float reach,float back) {
        this.blocks=blocks;
        this.slim=slim;
        this.keeps=keeps;
        this.size=.160f*size;
        turned=facing;
        died.set(victim);
        float first=Math.hypot(victim.x,victim.z)<.2?(float)Math.PI+facing:(float)Math.atan2(victim.x,victim.z);
        if (keeps) {
            // The player goes on playing. A copy does it, beside them.
            float s=(float)Math.sin(first),c=(float)Math.cos(first);
            for (float beside:new float[]{-1.25f,1.25f}) {
                from.set(c*beside,0,-s*beside);
                if (free(from)) break;
            }
            float y=ground(from);
            if (!Float.isNaN(y)) from.y=y;
        }
        float dx=victim.x-from.x,dz=victim.z-from.z,far=(float)Math.hypot(dx,dz);
        ahead=far<.3f?first:(float)Math.atan2(dx,dz);
        way.set((float)Math.sin(ahead),0,(float)Math.cos(ahead));
        side.set(way.z,0,-way.x);
        // The last blow has thrown it back a little.
        stands.set(victim);
        far+=walk(stands,1,Math.max(0,3.2f-far));
        // A run needs room. Nobody sees the step back: the camera is at the eyes then.
        far+=walk(from,-1,Math.clamp(6.6f-far,0,back));
        flat=stands.distance(victim)<.05f;
        var pose=new RasenganPose();
        var parts=new Matrix4f[PARTS];
        var at=new Vector3f();
        thrust(pose,0);
        pose.solve(root(new Vector3f(),ahead),slim,parts,0);
        tip(parts,at);
        high=at.y;
        // The hand comes out of the back.
        strikes.set(stands).fma(.30f,way).sub(at.x,0,at.z);
        float y=ground(strikes);
        if (!Float.isNaN(y)) strikes.y=y;
        run=(float)Math.hypot(strikes.x-from.x,strikes.z-from.z);
        cut=brief?.98:1.52;
        lit=cut+.10;
        go=lit+(brief?.20:.46);
        hit=go+Math.clamp(.26+.135*run,.42,1.10);
        burst=hit+(brief?.85:1.35);
        leaves=burst+.36;
        end=leaves+2.35;
        over=end+.45;
        fall(reach);
        raised(pose,0);
        pose.solve(root(from,ahead),slim,parts,0);
        parts[RasenganPose.HEAD].transformPosition(face.set(0,3.6f,4));
        parts[RasenganPose.HEAD].transformPosition(pupil.set(2,3.55f,4));
    }
    /** Moves this place along the way as far as somebody can walk there. How far it went. */
    private float walk(Vector3f p,int sign,float wanted) {
        float went=0;
        for (;went<wanted;went+=.1f) {
            var next=new Vector3f(p).fma(.1f*sign,way);
            float y=free(next)?ground(next):Float.NaN;
            if (Float.isNaN(y)) break;
            p.set(next.x,y,next.z);
        }
        return went;
    }
    private boolean free(Vector3f p) { return !blocks.solid(p.x,p.y+.7,p.z) && !blocks.solid(p.x,p.y+1.6,p.z); }
    /** The height of the ground at this place, not more than a step away. NaN where nobody can stand. */
    private float ground(Vector3f p) {
        for (float y=1.05f;y>-2.05f;y-=.0625f) {
            float h=p.y+y-.0625f;
            if (!blocks.solid(p.x,h,p.z)) continue;
            if (y>1) return Float.NaN;
            while (blocks.solid(p.x,h,p.z)) h+=.005f;
            return h;
        }
        return Float.NaN;
    }

    static float smooth(double a,double b,double t) { return (float)MiniWorld.smooth((t-a)/(b-a)); }
    private static double part(double a,double b,double t) { return Math.clamp((t-a)/(b-a),0.,1.); }
    /** A player who stands there and looks that way, as a matrix from sixteenths to blocks. */
    private static Matrix4f root(Vector3f at,float turn) { return new Matrix4f().translation(at).rotateY(turn).scale(PIXEL); }

    // ---- The one who does it ----
    private static final RasenganPose BOWED=new RasenganPose(),STANCE=new RasenganPose(),AFTER=new RasenganPose();
    static {
        BOWED.torso(.20,.06,0).head(-.05,.86).legs(.06,.10,-.10,.08);
        BOWED.right.at(-6.6,11.8,1.6).bent(-.2,0,-1).hand(0,-1,.1,1,0,0);
        BOWED.left.at(6.6,11.8,1.6).bent(.2,0,-1).hand(0,-1,.1,-1,0,0);
        // Wide and low, the arm with the lightning away from the body.
        STANCE.torso(.34,-.30,.05).head(.28,-.26).legs(.62,.82,-.42,.40);
        STANCE.spread=.10f;
        STANCE.right.at(-13.0,14.0,1.4).bent(-.2,.2,-1).hand(-.6,-.8,.1,.5,-.3,.8);
        STANCE.left.at(7.6,13.4,4.6).bent(.6,-.2,-1).hand(-.2,-.6,.8,-1,0,0);
        AFTER.torso(.06,-.10,0).head(.10,.10).legs(-.10,.06,.16,.10);
        AFTER.right.at(-9.6,12.2,2.2).bent(-.3,0,-1).hand(-.2,-1,.15,1,0,0);
    }
    /** The face looks straight into the camera. */
    private static void raised(RasenganPose p,double late) {
        p.torso(-.02,0,0).head(0,-.05-.02*late).legs(.05,.06,-.08,.06);
    }
    /** Both sides of a run take turns. The hand with the lightning stays behind, low and wide. */
    private static void running(RasenganPose p,double phase) {
        double a=Math.sin(phase),b=Math.cos(phase);
        p.torso(.56,-.34+.12*a,.03*a).head(.30,-.50).legs(1.08*a+.14,.38+.98*Math.max(0,b),-1.08*a+.14,.38+.98*Math.max(0,-b));
        p.right.at(-13.4,15.2+.5*b,-1.6).bent(-.2,.4,-1).hand(-.7,-.6,-.2,.4,-.2,.9);
        p.left.at(7.8,14.6+.9*a,2.6-4.8*a).bent(.5,-.3,-1).hand(-.1,-.4,1,-1,0,0);
        p.lift=(float)(1.5*Math.abs(b));
    }
    /** The arm is stretched, the hand goes straight through the body. */
    private static void thrust(RasenganPose p,double shake) {
        p.torso(.36,.56,0).head(-.50,-.26).legs(-.64,.20,.92,.88);
        p.right.at(-3.2+.10*shake,20.4+.14*Math.sin(shake*2.3),10.5).bent(-1,-.7,0).hand(.1,.1,1,.8,.2,0);
        p.left.at(9.6,14.4,-5.4).bent(.5,.2,-1).hand(.35,-.6,-.6,-1,0,.2);
        p.lift=0;
    }
    /** Whoever looks out of these eyes wants to see the hand: it is held before the body. */
    private static void before(RasenganPose p,double lean) {
        p.torso(lean,-.10,0);
        p.right.at(-6.4,22.0,9.9).bent(-.8,-.8,0).hand(.1,.3,1,.8,.2,0);
        p.left.at(8.2,14.0,4.0);
    }
    private double run(double t) { return Math.pow(part(go,hit,t),1.32); }
    /** Where the player of the scene stands. */
    void place(double t,Vector3f out) {
        out.set(from).lerp(strikes,(float)run(t));
        // Seen by the own eyes the arm would be in the body as a whole. So it does not go in that deep.
        if (eyes) out.fma(-.12f*smooth(go,hit,t),way);
    }
    private void self(double t,RasenganPose p) {
        p.rest().set(BOWED);
        var next=new RasenganPose();
        // The head goes up in one jerk, a little too far.
        double up=part(.10,.30,t),jerk=up<=0?0:1-Math.exp(-(t-.10)*17)*Math.cos((t-.10)*21);
        raised(next,part(AWAKE,cut,t));
        next.headPitch+=(float)(.09*Math.exp(-Math.max(0,t-.10)*9)*-Math.sin(Math.max(0,t-.10)*20));
        p.to(next,(float)Math.min(1,jerk));
        next.set(STANCE);
        if (eyes) before(next,.10);
        double jolt=t<lit?0:Math.exp(-(t-lit)*7),shake=Math.sin(t*83)*(.10+.7*jolt);
        next.right.wrist.add((float)(.35*shake),(float)(1.1*jolt+.25*shake*Math.sin(t*61)),(float)(.3*shake));
        next.lean+=(float)(.05*jolt);
        // The cut hides how the player gets there.
        p.to(next,smooth(cut-.16*(keeps?1:0),cut+.02,t));
        running(next,2.15*run*run(t)+.5);
        if (eyes) {
            before(next,.16);
            next.right.wrist.y+=(float)(.5*Math.sin(2.15*run*run(t)*2+1));
        }
        next.right.wrist.add((float)(.3*shake),(float)(.3*shake),0);
        p.to(next,smooth(go-.05,go+.10,t));
        double lately=hit-Math.min(.17,(hit-go)*.4);
        thrust(next,t>hit?Math.sin(t*113)*(1-smooth(burst+.1,leaves,t)):0);
        if (t>hit) {
            double deep=part(hit,burst,t),back=t<burst?0:Math.exp(-(t-burst)*6)*(1-Math.exp(-(t-burst)*50));
            next.lean+=(float)(.06*deep+.10*back);
            next.right.wrist.y+=(float)(.7*deep);
        }
        // The shoulder stays below the own eyes, so that the arm comes from there.
        if (eyes) {
            next.lean=.12f;
            next.twist=.30f;
        }
        p.to(next,(float)Math.pow(part(lately,hit,t),1.5));
        next.set(AFTER);
        next.lean+=(float)(.02*Math.sin(t*2.6));
        next.right.wrist.x+=(float)(.12*Math.sin(t*71)*ball(t)/size);
        p.to(next,smooth(leaves-.02,leaves+.44,t));
        // Down to what lies there, and then the eyes go up once more.
        if (t>leaves) p.headPitch+=.16f*smooth(leaves+.3,leaves+.8,t)-.30f*smooth(leaves+1.0,leaves+1.35,t);
    }

    // ---- The victim ----
    private static final float STEP=1/120f;
    private static final int STEPS=300;
    /** The way of its hips after the arm has let it go, step by step, and when it lies. */
    private final float[] path=new float[3*STEPS];
    double lands;
    private static final float LIES=.17f;
    private void fall(float reach) {
        float speed=Math.min(4.6f,reach*1.3f),x=stands.x+way.x*.16f,y=stands.y+1.0f,z=stands.z+way.z*.16f,up=1.9f;
        lands=1e9;
        for (int i=0;i<STEPS;i++) {
            path[3*i]=x;
            path[3*i+1]=y;
            path[3*i+2]=z;
            float nx=x+way.x*speed*STEP,nz=z+way.z*speed*STEP;
            if (speed>.05f && (blocks.solid(nx+way.x*.30,y+.12,nz+way.z*.30) || blocks.solid(nx+way.x*.30,y+.5,nz+way.z*.30))) {
                speed=0;
                up=Math.min(up,0);
            } else {
                x=nx;
                z=nz;
            }
            up-=15*STEP;
            float ny=y+up*STEP;
            if (blocks.solid(x,ny-LIES,z)) {
                if (lands>1e8) lands=i*STEP;
                while (blocks.solid(x,ny-LIES,z) && ny<y+.6f) ny+=.02f;
                up=up<-3?-up*.18f:0;
            }
            if (lands<1e8) speed*=1-5.5f*STEP;
            y=ny;
        }
        if (lands>1e8) lands=1.2;
    }
    /** Where its hips are so long after the arm has let it go. */
    void fallen(double s,Vector3f out) {
        double at=Math.clamp(s/STEP,0.,STEPS-1.001);
        int i=(int)at;
        float f=(float)(at-i);
        for (int a=0;a<3;a++) out.setComponent(a,path[3*i+a]+(path[3*i+3+a]-path[3*i+a])*f);
    }
    private static final RasenganPose DAZED=new RasenganPose(),PIERCED=new RasenganPose(),ARCHED=new RasenganPose(),LYING=new RasenganPose();
    static {
        DAZED.torso(.20,.06,.05).head(-.08,.34).legs(.10,.26,-.16,.22);
        DAZED.right.at(-6.8,11.9,2.6).bent(0,0,-1).hand(.05,-1,.1,1,0,0);
        DAZED.left.at(6.6,11.8,2.9).bent(0,0,-1).hand(-.05,-1,.1,-1,0,0);
        // Bent around the arm, the hands reach for it.
        PIERCED.torso(.34,.04,.04).head(.05,.34).legs(.16,.46,-.10,.34);
        PIERCED.right.at(-9.8,15.2,6.4).bent(-1,-.2,-.6).hand(.3,-.2,1,.8,.2,0);
        PIERCED.left.at(9.6,14.2,6.0).bent(1,-.2,-.6).hand(-.3,-.2,1,-.8,.2,0);
        // Every muscle is stretched by the current.
        ARCHED.torso(-.40,0,0).head(.06,-.62).legs(-.30,.20,-.12,.42);
        ARCHED.spread=.14f;
        ARCHED.right.at(-14.4,17.6,-3.8).bent(-.2,.2,-1).hand(-.8,-.2,-.4,.2,0,1);
        ARCHED.left.at(14.4,16.4,-3.6).bent(.2,.2,-1).hand(.8,-.2,-.4,-.2,0,1);
        LYING.torso(.02,-.05,.03).head(-.30,.02).legs(.34,.62,.04,.10);
        LYING.spread=.10f;
        LYING.right.at(-12.4,14.6,.4).bent(0,-1,-.2).hand(-.7,-.7,.1,.1,0,1);
        LYING.left.at(12.8,17.8,.4).bent(.2,0,-1).hand(.8,-.4,.1,-.2,0,1);
    }
    /** How much of the current is in the victim. */
    float charge(double t) {
        if (t<hit) return 0;
        if (t<burst) return .42f+.58f*(float)Math.pow(part(hit,burst,t),.7);
        return (float)(t<leaves?1:Math.max(0,.80*Math.exp(-(t-leaves)*1.5)));
    }
    private void victim(double t,RasenganPose p,Matrix4f out) {
        p.rest();
        var next=new RasenganPose().set(DAZED);
        next.roll+=(float)(.07*Math.sin(t*2.7));
        next.lean+=(float)(.05*Math.sin(t*3.9+1));
        p.to(next,smooth(0,.35,t));
        double step=smooth(.04,.52,t);
        if (!flat && step>0 && step<1) {
            double a=Math.sin(step*9);
            p.legs(.10+.5*a,.26+.3*Math.max(0,a),-.16-.5*a,.22+.3*Math.max(0,-a));
        }
        var at=new Vector3f();
        float turn=turned+(float)Math.IEEEremainder(ahead+Math.PI-turned,Math.TAU)*smooth(.02,.40,t);
        // It hears the birds and looks up.
        p.headPitch-=.40f*smooth(lit,lit+.3,t);
        if (t<hit) {
            at.set(died).lerp(stands,(float)step);
            out.set(root(at,turn));
            return;
        }
        double deep=part(hit,burst,t),current=charge(t),fast=Math.floor(t*34),shake=current*(Math.sin(fast*7.3)+.6*Math.sin(t*151));
        next.set(PIERCED);
        if (eyes) next.lean=.10f;
        next.lift=(float)(1.0+2.2*Math.pow(deep,1.5));
        p.to(next,smooth(hit,hit+.09,t));
        // The current pulls it straight again and again, and in the end it does not let go.
        next.set(ARCHED);
        if (eyes) next.lean=-.12f;
        next.lift=(float)(1.6+2.2*deep);
        double pull=.30*deep+.22*Math.max(0,Math.sin(fast*2.9))*deep+(t<burst?0:1);
        p.to(next,(float)Math.min(1,pull));
        p.lean+=(float)(.030*shake);
        p.roll+=(float)(.025*Math.sin(fast*4.1)*current);
        p.headPitch+=(float)(.07*shake);
        p.headYaw+=(float)(.09*Math.sin(fast*5.7)*current);
        p.right.wrist.add((float)(.55*shake),(float)(.8*Math.sin(fast*3.3)*current),0);
        p.left.wrist.add((float)(-.5*shake),(float)(.8*Math.sin(fast*2.3+2)*current),0);
        p.thighR+=(float)(.08*Math.sin(fast*6.1)*current);
        p.thighL+=(float)(.08*Math.sin(fast*4.7+1)*current);
        if (t<leaves) {
            at.set(stands).fma(.10f*smooth(hit,hit+.08,t)+.06f*smooth(burst,burst+.06,t),way);
            out.set(root(at,turn));
            return;
        }
        double s=t-leaves,air=Math.clamp(s/lands,0.,1.);
        p.to(LYING,smooth(lands*.45,lands+.22,s));
        if (s>lands) {
            // The last of it twitches in the hands.
            double left=Math.exp(-(s-lands)*2.2)*Math.max(0,Math.sin(fast*1.7));
            p.right.wrist.y+=(float)(1.2*left);
            p.kneeR+=(float)(.16*left);
        }
        fallen(s,at);
        double tilt=Math.PI/2*smooth(0,.94,air),bounce=s<lands?0:.09*Math.exp(-(s-lands)*7)*Math.sin((s-lands)*22);
        p.whole.identity().rotateX((float)-(tilt-bounce));
        p.lift=0;
        double r=Math.cos(p.thighR)+Math.cos(p.thighR-p.kneeR),l=Math.cos(p.thighL)+Math.cos(p.thighL-p.kneeL);
        float early=1-smooth(0,.12,s);
        // The hips were lifted by the arm, and the way begins where they are.
        var hips=new Vector3f(stands).fma(.16f,way).add(0,PIXEL*(float)(6*Math.max(r,l)+3.8),0);
        at.lerp(hips,early);
        out.set(new Matrix4f().translation(at).rotateY(turn).scale(PIXEL).translate(0,(float)(-6*Math.max(r,l)),0));
    }

    // ---- Both of them ----
    /** The end of the arm, where the lightning sits. */
    private static void tip(Matrix4f[] parts,Vector3f out) { parts[RasenganPose.FORE_R].transformPosition(out.set(0,-6.6f,0)); }
    /** How large the heart of the lightning is, 0 for none. */
    float ball(double t) {
        if (t<lit || t>end-.40) return 0;
        double u=t-lit,k=(1-Math.exp(-u*24))*(1+1.3*Math.exp(-u*8));
        if (t>hit) k*=1-.18*part(hit,hit+.1,t)+.25*part(hit,burst,t);
        if (t>burst) k*=1+1.4*Math.exp(-(t-burst)*9);
        // Right before the own eyes it would hide everything.
        if (eyes) k*=.60;
        // Afterwards only a few sparks stay in the hand.
        k*=1-.68*smooth(leaves,leaves+.40,t);
        if (t>leaves) k*=(.80+.20*Math.sin(Math.floor(t*19)*2.7))*(1-smooth(end-.9,end-.40,t));
        return (float)(size*k);
    }
    /** The place of the lightning at any time, for the light it leaves behind. */
    void heart(double t,Vector3f out) {
        var p=new RasenganPose();
        var parts=new Matrix4f[RasenganPose.BONES];
        var at=new Vector3f();
        self(t,p);
        place(t,at);
        p.solve(root(at,ahead),slim,parts,0);
        tip(parts,out);
        if (eyes) carry(t,at,out);
    }
    /** Until the blow the hand with the lightning is held before the own eyes, to the right. It comes up from below. Then it is where it goes in. */
    private void carry(double t,Vector3f base,Vector3f hand) {
        double lately=hit-Math.min(.17,(hit-go)*.4),k=1-Math.pow(part(lately,hit,t),1.5);
        contact(look);
        double tremor=t<hit?0:Math.sin(t*113)*.006;
        hand.lerp(look.add((float)(side.x*tremor),(float)(tremor*Math.sin(t*61)),(float)(side.z*tremor)),smooth(lately,hit,t)*(1-smooth(leaves,leaves+.25,t)));
        if (k<=0) return;
        double step=2.15*run*run(t),jolt=t<lit?0:Math.exp(-(t-lit)*7),shake=Math.sin(t*83)*(.004+.03*jolt);
        at(look,base,.92,-.36+.02*Math.sin(step)+shake,1.62-.29-1.0*(1-smooth(lit-.32,lit-.03,t))+.024*Math.sin(2*step)+shake*Math.sin(t*61));
        hand.lerp(look,(float)k);
    }
    /** Where the own hand is, seen by the own eyes. In the body it is on the near side of the light, so that both are at the same place of the picture. */
    void hand(double t,Vector3f eye,Vector3f ball,Vector3f out) { out.set(ball).lerp(eye,.13f*smooth(hit-.04,hit+.03,t)*(1-smooth(leaves,leaves+.2,t))); }
    /** All bones of this moment. */
    void bones(double t,boolean slimFoe,Vector3f ball,Matrix4f[] out) {
        var p=new RasenganPose();
        var at=new Vector3f();
        self(t,p);
        place(t,at);
        p.solve(root(at,ahead),slim,out,0);
        tip(out,ball);
        if (eyes) carry(t,at,ball);
        var root=new Matrix4f();
        victim(t,p,root);
        p.solve(root,slimFoe,out,FOE*RasenganPose.BONES);
    }
    /** The point where the hand goes in. */
    void contact(Vector3f out) { out.set(stands).fma(-.06f,way).y=strikes.y+high; }

    // ---- The camera ----
    private final Vector3f base=new Vector3f(),heart=new Vector3f(),look=new Vector3f();
    private void at(Vector3f out,Vector3f base,double along,double beside,double up) {
        out.set((float)(base.x+way.x*along+side.x*beside),(float)(base.y+up),(float)(base.z+way.z*along+side.z*beside));
    }
    /** The picture belongs to the face alone. */
    boolean close(int mode,double t) { return (mode==CINEMATIC || mode==BEHIND) && t<cut; }
    /** The victim is not in the picture: it would stand between the camera and the one who comes. */
    boolean unseen(int mode,double t) { return close(mode,t) || mode==CINEMATIC && t<hit; }
    /** How dark the world around them is. */
    float dark(int mode,double t) {
        if (mode==FREE) return 0;
        double k=.86*smooth(0,.10,t)-.20*smooth(cut-.02,cut+.05,t)-.10*smooth(burst,burst+.5,t);
        if (mode==FIRST_PERSON) k*=.80;
        return (float)(k*(1-smooth(end-.55,end-.04,t)));
    }
    /** How much of the picture is white, as in the film: the lightning comes into the lens, and then the hand is already through. */
    float white(int mode,double t) {
        double k=t<lit?0:.55*Math.exp(-(t-lit)*13);
        if (mode==CINEMATIC) k=Math.max(k,t<hit?Math.pow(part(hit-.20,hit-.05,t),1.6):1.15*Math.exp(-(t-hit)*9));
        else if (t>hit) k=Math.max(k,.62*Math.exp(-(t-hit)*12));
        if (t>burst) k=Math.max(k,.95*Math.exp(-(t-burst)*8));
        return (float)Math.min(1,k);
    }
    /** Where it stands, what it looks at, and how wide it sees, in degrees. Below 0 the angle stays as it is. */
    float camera(int mode,double t,Vector3f eye,Vector3f goal) {
        place(t,base);
        heart(t,heart);
        float wide;
        if (close(mode,t)) {
            // Right before the face. When the eyes open it rushes to one of them.
            float rush=(float)(1-Math.pow(1-part(AWAKE-.02,AWAKE+.30,t),3)),slow=(float)part(AWAKE,cut,t);
            look.set(face).lerp(pupil,.72f*rush);
            at(eye,look,1.02-.10*smooth(0,.3,t)-.50*rush-.05*slow,.10-.05*rush,-.07+.05*rush);
            at(goal,look,0,-.012*rush,.006*rush);
            return 46-3*slow;
        }
        if (mode==FIRST_PERSON) {
            float runs=smooth(go-.1,go+.1,t)*(1-smooth(hit-.1,hit+.1,t));
            float deep=smooth(hit-.05,hit+.10,t)*(1-smooth(leaves+.1,leaves+.6,t));
            at(eye,base,.02+.08*runs-.16*deep,.10*deep,1.62+.14*deep);
            chest(t,goal);
            goal.y-=.10f*runs;
            // The hand is looked at when it catches fire.
            float hand=smooth(lit-.05,lit+.12,t)*(1-smooth(go-.12,go+.06,t));
            goal.lerp(look.set(heart).fma(.35f,way),.55f*hand+.22f*runs);
            goal.lerp(heart,.62f*smooth(hit-.08,hit+.05,t)*(1-smooth(leaves,leaves+.2,t)));
            return -1;
        }
        if (mode==BEHIND) {
            float runs=smooth(go-.1,go+.25,t),after=smooth(burst,burst+.4,t);
            chest(t,look);
            if (t<hit) {
                at(eye,base,-2.7-.3*runs,1.05-.1*runs,1.92);
                at(goal,base,2.2,-.20,1.10);
                goal.lerp(look,.35f*runs);
                wide=62+7*runs;
            } else {
                // The white picture of the blow hides the way to the other shoulder, the one of the arm.
                float in=smooth(hit,burst,t);
                at(eye,base,-1.75+.25*in-.75*after,-2.0-.20*after,1.95);
                at(goal,base,.75+.5*after,.05,1.02);
                goal.lerp(look,.30f*after);
                wide=64-5*in*(1-after);
            }
        } else if (t<hit) {
            // Low before the player, who comes nearer and nearer until the lightning fills the lens.
            float k=(float)run(t),near=k*k*k;
            at(eye,strikes,.95,-.10-.34*(1-k),.86+.10*k);
            at(goal,base,0,-.22,1.02);
            goal.lerp(heart,.85f*near);
            wide=44+22*k;
        } else if (t<hit+.60*(burst-hit)) {
            // From above, over the shoulder: the hand in the body, and the current that runs over the ground.
            float k=smooth(hit,hit+.60*(burst-hit),t);
            contact(look);
            at(eye,look,-.25+.35*k,-2.15-.25*k,1.30+.15*k);
            at(goal,look,.06,0,-.30);
            wide=60-4*k;
        } else if (t<burst+.05) {
            // Behind the victim, where the hand comes out.
            float k=(float)part(hit+.60*(burst-hit),burst,t);
            contact(look);
            at(eye,look,2.25-.25*k,-1.05+.15*k,-.30+.10*k);
            at(goal,look,.12,-.02,.08);
            wide=52-5*k;
        } else if (t<leaves+.20) {
            // Far enough beside them for the whole discharge.
            float k=smooth(burst,leaves+.2,t);
            contact(look);
            at(eye,look,.55+.25*k,3.05+.35*k,.18);
            at(goal,look,1.15,0,-.02);
            wide=66;
        } else {
            // Low behind the fallen one, and the red eyes above it.
            float k=smooth(leaves+.2,end,t);
            fallen(lands+.8,look);
            look.y-=LIES;
            at(eye,look,1.75-.15*k,-1.55+.20*k,.62+.06*k);
            at(goal,base,.55-.25*k,-.10,.72+.22*k);
            wide=58-8*k;
        }
        // Never behind a wall.
        look.set(eye).sub(goal);
        float far=look.length();
        look.div(Math.max(far,1e-3f));
        for (float d=.35f;d<far;d+=.12f) if (blocks.solid(goal.x+look.x*d,goal.y+look.y*d,goal.z+look.z*d)) {
            eye.set(goal).fma(Math.max(.3f,d-.28f),look);
            break;
        }
        return wide;
    }
    /** The middle of the victim. */
    void chest(double t,Vector3f out) {
        if (t>=leaves) {
            fallen(t-leaves,out);
            out.y+=.12f*(1-smooth(leaves,leaves+.2,t));
        } else out.set(died).lerp(stands,smooth(.04,.52,t)).add(0,1.15f,0);
    }
    boolean keeps() { return keeps; }
    /** The height of the ground below the victim, and below the one who does it. */
    float floor(double t) {
        if (t<leaves) return died.y+(stands.y-died.y)*smooth(.04,.52,t);
        fallen(t-leaves,falls);
        return t-leaves<lands?stands.y:falls.y-LIES;
    }
    private final Vector3f falls=new Vector3f();
    float under(double t) { return from.y+(strikes.y-from.y)*(float)run(t); }
}
