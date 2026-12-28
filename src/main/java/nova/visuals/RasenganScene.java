package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The plan of one Rasengan: when everything happens, how all three fighters move, where the ball is, how the victim flies, and where the camera
 * stands. It never changes after it is made. Places are blocks from the feet of the player at the kill, seconds are counted from there.
 */
final class RasenganScene {
    static final int CINEMATIC=0,FIRST_PERSON=1,FREE=2,BEHIND=3;
    static final int SELF=0,CLONE=1,FOE=2,ACTORS=3,PARTS=ACTORS*RasenganPose.BONES;
    private static final float PIXEL=RasenganPose.PIXEL;
    /** The recording gets loud at this second of it, and in this moment the ball is ready. */
    static final double JUMP=.855;
    /** The hands are together, and the clone comes. */
    static final double POOF=.42;
    /** The arm goes out, the clone begins, the ball is ready, the clone goes, the arm is drawn back, the run, the blow, the victim is thrown away, the camera returns, all is over. */
    final double offer=POOF+.40,swirl=POOF+.72,form,away,draws,go,hit,blast,end,over;
    /** The ball in the hand, in blocks. */
    final float size;
    private final boolean keeps,slim;
    private final ExecutionFlight.Room blocks;

    /** Where the one who does it stands, the way to the victim and the one to the left of it. */
    final Vector3f from=new Vector3f(),way=new Vector3f(),side=new Vector3f();
    final float ahead;
    /** Where the victim died and where the blow meets it. */
    private final Vector3f died=new Vector3f(),stands=new Vector3f(),strikes=new Vector3f(),helps=new Vector3f();
    private final float turned,helping;
    private final boolean flat;

    /** The victim died there and looked that way. It flies at most so far. */
    RasenganScene(ExecutionFlight.Room blocks,Vector3f victim,float facing,boolean slim,boolean brief,boolean keeps,float size,float reach) {
        this.blocks=blocks;
        this.slim=slim;
        this.keeps=keeps;
        this.size=.2f*size;
        form=swirl+(brief?.62:1.24);
        away=form+.38;
        draws=away+.06;
        go=draws+.42;
        turned=facing;
        died.set(victim);
        float first=Math.hypot(victim.x,victim.z)<.2?(float)Math.PI+facing:(float)Math.atan2(victim.x,victim.z);
        if (keeps) {
            // The player goes on playing. Two clones do it, beside them.
            float s=(float)Math.sin(first),c=(float)Math.cos(first);
            for (float beside:new float[]{-1.25f,1.25f}) {
                from.set(s*.7f+c*beside,0,c*.7f-s*beside);
                if (free(from)) break;
            }
            float y=ground(from);
            if (!Float.isNaN(y)) from.y=y;
        }
        float dx=victim.x-from.x,dz=victim.z-from.z,far=(float)Math.hypot(dx,dz);
        ahead=far<.3f?first:(float)Math.atan2(dx,dz);
        way.set((float)Math.sin(ahead),0,(float)Math.cos(ahead));
        side.set(way.z,0,-way.x);
        // The last blow has thrown it back a little, so there is room for a run.
        stands.set(victim);
        float wanted=Math.max(far,3.5f);
        for (float d=far;d<wanted;d+=.1f) {
            var next=new Vector3f(from.x+way.x*(d+.1f),victim.y,from.z+way.z*(d+.1f));
            float y=free(next)?ground(next):Float.NaN;
            if (Float.isNaN(y)) break;
            stands.set(next.x,y,next.z);
        }
        flat=stands.distance(victim)<.05f;
        var pose=new RasenganPose();
        var parts=new Matrix4f[PARTS];
        var at=new Vector3f();
        thrust(pose,0);
        pose.solve(root(new Vector3f(),ahead),slim,parts,0);
        palm(parts,this.size,at);
        strikes.set(stands).fma(-.27f,way).sub(at.x,0,at.z);
        float run=(float)Math.hypot(strikes.x-from.x,strikes.z-from.z);
        hit=go+Math.clamp(.15+.062*run,.24,.75);
        blast=hit+1.0;
        // The clone stands on the other side of the open hand.
        self(swirl+.4,pose);
        pose.solve(root(from,ahead),slim,parts,0);
        palm(parts,this.size,at);
        helping=ahead+(float)Math.PI*.5f-.10f;
        helps.set(at.x-.80f*(float)Math.sin(helping),from.y,at.z-.80f*(float)Math.cos(helping));
        float y=ground(helps);
        if (!Float.isNaN(y) && Math.abs(y-from.y)<.6f) helps.y=y;
        fly(reach);
        end=blast+2.45;
        over=end+.45;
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
    private static final RasenganPose SEAL=new RasenganPose(),OFFER=new RasenganPose(),DRAWN=new RasenganPose(),AFTER=new RasenganPose();
    static {
        // One hand upright, the other one across before it.
        SEAL.torso(.05,0,0).head(0,.10).legs(.10,.06,-.16,.10);
        SEAL.right.at(1.9,18.6,6.4).bent(-1,-.45,-.2).hand(.10,1,.05,.55,0,.8);
        SEAL.left.at(-1.7,17.0,9.0).bent(1,-.45,-.2).hand(-1,.12,.05,0,.1,-1);
        OFFER.torso(.10,-.36,0).head(-.38,.34).legs(-.10,.16,.30,.30);
        OFFER.right.at(-7.2,14.8,9.4).bent(-.3,-1,-.5).hand(-.30,.02,1,0,1,.05);
        OFFER.left.at(6.6,12.8,2.0).bent(.3,0,-1).hand(.05,-1,.35,-1,0,0);
        // Low, with the ball behind the hip.
        DRAWN.torso(.46,-.78,0).head(.70,-.30).legs(-.62,.62,.98,1.02);
        DRAWN.right.at(-9.6,12.0,-4.6).bent(-.2,.4,-1).hand(-.55,-.30,-.35,-.25,.85,.45);
        DRAWN.left.at(6.2,16.2,8.4).bent(.6,-1,0).hand(-.3,.35,1,-.7,-.6,0);
        AFTER.torso(.02,-.05,0).head(.02,.02).legs(-.06,.04,.08,.06);
        AFTER.right.at(-7.4,11.9,1.5).bent(-.2,0,-1).hand(0,-1,.25,1,0,0);
    }
    /** Both sides of a run take turns. */
    private static void running(RasenganPose p,double phase) {
        double a=Math.sin(phase),b=Math.cos(phase);
        p.torso(.62,-.74+.10*a,0).head(.66,-.48).legs(1.05*a+.12,.35+.95*Math.max(0,b),-1.05*a+.12,.35+.95*Math.max(0,-b));
        p.right.at(-9.4,12.4+.4*b,-6.0).bent(-.2,.5,-1).hand(-.45,-.25,-.55,-.20,.80,.55);
        p.left.at(7.4,14.8+.8*a,3.5-4.5*a).bent(.5,-.4,-1).hand(-.1,-.35,1,-1,0,0);
        p.lift=(float)(1.4*Math.abs(b));
    }
    /** The arm is stretched, the palm goes into the body. */
    private static void thrust(RasenganPose p,double shake) {
        p.torso(.44,.52,0).head(-.42,-.30).legs(-.66,.16,.98,.94);
        p.right.at(-2.6+.12*shake,20.2+.16*Math.sin(shake*2.3),11.6).bent(-1,-.75,0).hand(.12,1,-.12,.02,.12,1);
        p.left.at(9.4,14.6,-6.0).bent(.5,.2,-1).hand(.35,-.6,-.6,-1,0,.2);
        p.lift=0;
    }
    private double run(double t) { return Math.pow(part(go,hit,t),1.45); }
    /** How far the ball has pushed both. */
    private float pushed(double t) { return .50f*(float)Math.pow(part(hit,blast,t),1.6); }
    /** Where the player of the scene stands. */
    void place(double t,Vector3f out) {
        out.set(from).lerp(strikes,(float)run(t)).fma(pushed(t),way);
        out.y=from.y+(strikes.y-from.y)*(float)run(t);
    }
    private void self(double t,RasenganPose p) {
        p.rest();
        double breath=Math.sin(t*2.3);
        p.right.wrist.y+=(float)(.12*breath);
        p.left.wrist.y+=(float)(.12*breath);
        var next=new RasenganPose();
        next.set(SEAL);
        if (eyes) {
            // High enough to be seen.
            next.right.wrist.add(0,3.4f,4);
            next.left.wrist.add(0,3.4f,4);
        }
        p.to(next,smooth(0,.24,t)*(1-smooth(POOF+.14,offer+.05,t)));
        // The power of the ball shakes the arm, most in the moment it is ready.
        double power=smooth(swirl,form,t),jolt=t<form?0:Math.exp(-(t-form)*6),shake=Math.sin(t*83)*(.05+.16*power+.8*jolt);
        next.set(OFFER);
        next.right.wrist.add((float)(.35*shake),(float)(-.7*jolt+.10*breath+.25*shake*Math.sin(t*61)),(float)(.2*shake));
        next.headPitch+=(float)(-.10*jolt);
        p.to(next,smooth(offer-.06,offer+.28,t));
        next.set(DRAWN);
        next.right.wrist.add(0,(float)(.14*shake),0);
        p.to(next,smooth(draws,go-.04,t));
        double meters=Math.hypot(strikes.x-from.x,strikes.z-from.z)*run(t);
        running(next,2.35*meters+.4);
        p.to(next,smooth(go-.03,go+.07,t));
        double lately=hit-Math.min(.16,(hit-go)*.5);
        thrust(next,t>hit?Math.sin(t*91)*(1-smooth(blast,blast+.1,t)):0);
        if (t>hit) {
            // It goes in deeper and deeper, and is thrown back a little at the end.
            double deep=part(hit,blast,t),back=t<blast?0:Math.exp(-(t-blast)*5)*(1-Math.exp(-(t-blast)*40));
            next.lean+=(float)(.10*deep-.22*back);
            next.thighR-=(float)(.10*deep);
            next.right.wrist.z+=(float)(.5*deep-1.2*back);
            next.right.wrist.y+=(float)(.8*deep+1.8*back);
        }
        p.to(next,(float)Math.pow(part(lately,hit,t),1.6));
        p.to(AFTER,smooth(blast+.80,blast+1.55,t));
    }

    // ---- The clone ----
    /** Everything is seen out of the eyes of the one who does it. */
    boolean eyes;
    boolean clone(double t) { return t>POOF+.05 && t<away+.07; }
    private void helper(double t,Vector3f ball,Matrix4f root,RasenganPose p) {
        p.rest();
        double busy=smooth(swirl-.22,swirl+.12,t)*(1-smooth(form-.10,form+.16,t)),fast=t<swirl?0:t-swirl,turn=9*fast+2.6*fast*fast;
        p.torso(.20*busy+.03,.10*Math.sin(turn)*busy,0).head(0,.10+.30*busy).legs(.24,.22,-.18,.16);
        if (busy<=0) return;
        var to=p.chest(root,new Matrix4f()).invert().transformPosition(new Vector3f(ball));
        for (int i=0;i<2;i++) {
            int s=i==0?-1:1;
            double a=turn+i*Math.PI,c=Math.cos(a),d=Math.sin(a);
            // Both hands stroke over the ball, one after the other, around and around.
            var hand=new Vector3f(to).add((float)(s*4.6+2.3*c),(float)(5.2+1.4*Math.sin(2*a+s)),(float)(-1.0+2.9*d));
            var palm=new Vector3f(to).sub(hand).normalize();
            var next=new RasenganPose.Arm().bent(s,-.55,-.2).hand(-.28*s,.18+.25*c,1,palm.x,palm.y,palm.z);
            next.wrist.set(hand);
            var arm=i==0?p.right:p.left;
            float k=(float)busy;
            arm.wrist.lerp(next.wrist,k);
            arm.elbow.lerp(next.elbow,k);
            arm.fingers.lerp(next.fingers,k).normalize();
            arm.palm.lerp(next.palm,k);
            arm.palm.fma(-arm.palm.dot(arm.fingers),arm.fingers).normalize();
        }
    }

    // ---- The victim ----
    private static final float STEP=1/120f;
    private static final int STEPS=260;
    /** The way of its hips after the blow, step by step, when it falls down and what stops it. */
    private final float[] path=new float[3*STEPS];
    double lands,crashes=1e9;
    private static final float LIES=.17f;
    private void fly(float reach) {
        float speed=Math.min(13.5f,reach*1.45f),x=stands.x+way.x*.50f,y=stands.y+1.02f,z=stands.z+way.z*.50f,up=2.9f;
        lands=1e9;
        for (int i=0;i<STEPS;i++) {
            path[3*i]=x;
            path[3*i+1]=y;
            path[3*i+2]=z;
            float nx=x+way.x*speed*STEP,nz=z+way.z*speed*STEP;
            if (speed>.05f && (blocks.solid(nx+way.x*.30,y+.12,nz+way.z*.30) || blocks.solid(nx+way.x*.30,y+.5,nz+way.z*.30))) {
                if (crashes>1e8) crashes=i*STEP;
                speed=0;
                up=Math.min(up,0);
            } else {
                x=nx;
                z=nz;
            }
            up-=17*STEP;
            float ny=y+up*STEP;
            if (blocks.solid(x,ny-LIES,z)) {
                if (lands>1e8) lands=i*STEP;
                while (blocks.solid(x,ny-LIES,z) && ny<y+.6f) ny+=.02f;
                up=up<-3?-up*.22f:0;
            }
            if (lands<1e8) speed*=1-4.6f*STEP;
            y=ny;
        }
        if (lands>1e8) lands=1.2;
    }
    /** Where its hips are so long after the blow. */
    void flown(double s,Vector3f out) {
        double at=Math.clamp(s/STEP,0.,STEPS-1.001);
        int i=(int)at;
        float f=(float)(at-i);
        for (int a=0;a<3;a++) out.setComponent(a,path[3*i+a]+(path[3*i+3+a]-path[3*i+a])*f);
    }
    private static final RasenganPose DAZED=new RasenganPose(),FOLDED=new RasenganPose(),FLUNG=new RasenganPose(),LYING=new RasenganPose();
    static {
        DAZED.torso(.20,.06,.05).head(-.08,.30).legs(.10,.26,-.16,.22);
        DAZED.right.at(-6.8,11.9,2.6).bent(0,0,-1).hand(.05,-1,.1,1,0,0);
        DAZED.left.at(6.6,11.8,2.9).bent(0,0,-1).hand(-.05,-1,.1,-1,0,0);
        // Bent over the hand, the arms and the legs hang behind.
        FOLDED.torso(1.00,.05,0).head(.06,.42).legs(.42,.42,.16,.50);
        FOLDED.right.at(-13.4,26.4,3.4).bent(-.8,.2,-.6).hand(-.25,.75,.6,.3,-.6,.8);
        FOLDED.left.at(13.6,25.6,2.8).bent(.8,.2,-.6).hand(.3,.7,.6,-.3,-.6,.8);
        FLUNG.torso(.82,0,0).head(.05,.50).legs(1.22,.42,.98,.62);
        FLUNG.right.at(-8.4,25.2,9.0).bent(-.6,.4,-.6).hand(-.25,.35,1,.3,-1,0);
        FLUNG.left.at(9.0,23.2,9.4).bent(.6,.4,-.6).hand(.3,.1,1,-.3,-1,0);
        LYING.torso(.02,.06,.04).head(.34,.02).legs(.05,.12,.34,.66);
        LYING.spread=.10f;
        LYING.right.at(-13.2,16.8,.3).bent(0,-1,-.2).hand(-.75,-.6,.1,.1,0,1);
        LYING.left.at(11.0,13.2,.6).bent(.2,0,-1).hand(.4,-1,.1,-.2,0,1);
    }
    private void victim(double t,RasenganPose p,Matrix4f out) {
        double deep=part(hit,blast,t),shake=t>hit && t<blast?Math.sin(t*97)*(.35+.65*deep):0;
        p.rest();
        var next=new RasenganPose().set(DAZED);
        next.roll+=(float)(.07*Math.sin(t*2.7));
        next.lean+=(float)(.05*Math.sin(t*3.9+1));
        p.to(next,smooth(0,.35,t));
        // It staggers backwards.
        double step=smooth(.04,.52,t);
        if (!flat && step>0 && step<1) {
            double a=Math.sin(step*9);
            p.legs(.10+.5*a,.26+.3*Math.max(0,a),-.16-.5*a,.22+.3*Math.max(0,-a));
        }
        var at=new Vector3f();
        float turn=turned+(float)Math.IEEEremainder(ahead+Math.PI-turned,Math.TAU)*smooth(.02,.40,t);
        if (t<hit) {
            // At the last moment it sees what comes.
            p.headPitch-=.34f*smooth(hit-.22,hit-.02,t);
            at.set(died).lerp(stands,(float)step);
            out.set(root(at,turn));
            return;
        }
        next.set(FOLDED);
        // Out of the own eyes there would be nothing but its back.
        if (eyes) next.lean=.34f;
        next.lean+=(float)(.16*deep+.035*shake);
        next.headPitch+=(float)(.10*shake);
        next.right.wrist.add((float)(.5*shake),(float)(.9*Math.sin(t*71)*deep),0);
        next.left.wrist.add((float)(-.5*shake),(float)(.9*Math.sin(t*67+2)*deep),0);
        next.thighR+=(float)(.10*Math.sin(t*59)*deep);
        next.thighL+=(float)(.12*Math.sin(t*63+1)*deep);
        next.lift=(float)(4.6*Math.pow(deep,1.4)+.12*shake);
        p.to(next,smooth(hit,hit+.11,t));
        if (t<blast) {
            at.set(stands).fma(pushed(t)+.05f*smooth(hit,hit+.1,t),way);
            out.set(root(at,turn+.035f*(float)shake));
            return;
        }
        double s=t-blast,air=Math.clamp(s/lands,0.,1.);
        next.set(FLUNG);
        if (eyes) next.lean=.5f;
        p.to(next,smooth(0,.09,s));
        p.to(LYING,smooth(lands*.72,lands+.30,s));
        flown(s,at);
        // The ball has set it turning. It gets slower until the ground takes it.
        double spin=Math.TAU*2*(1-Math.pow(1-air,1.7)),tilt=Math.PI/2*smooth(0,.62,air),bounce=s<lands?0:.10*Math.exp(-(s-lands)*7)*Math.sin((s-lands)*22);
        p.whole.identity().rotateZ((float)spin).rotateX((float)-(tilt-bounce));
        p.lift=0;
        double r=Math.cos(p.thighR)+Math.cos(p.thighR-p.kneeR),l=Math.cos(p.thighL)+Math.cos(p.thighL-p.kneeL);
        // It is still bent around the ball at first, so the way of the hips begins where they are.
        float early=1-smooth(0,.10,s);
        out.set(new Matrix4f().translation(at).rotateY(turn).scale(PIXEL).translate(0,(float)(-6*Math.max(r,l))+early*.4f,0));
    }

    // ---- All of them ----
    /** The ball lies on the end of the arm, or before it when the arm is stretched that way. */
    private static void palm(Matrix4f[] parts,float size,Vector3f out) {
        var hand=parts[RasenganPose.HAND_R];
        var arm=parts[RasenganPose.FORE_R].transformDirection(new Vector3f(0,-1,0)).normalize();
        var to=hand.transformDirection(new Vector3f(1,0,0)).normalize();
        float same=Math.max(0,arm.dot(to)),flat=(float)Math.sqrt(1-Math.min(1,same*same));
        hand.transformPosition(out.zero()).fma(size+PIXEL*(2.1f*flat-.3f),to).fma(-PIXEL*2*flat,arm);
    }
    /** How large the ball is, 0 for none. */
    float ball(double t) {
        if (t<swirl+.12 || t>blast+.16) return 0;
        double k;
        if (t<form) {
            double u=part(swirl+.12,form,t);
            // It flickers and does not want to stay.
            k=(.10+.42*u)*(.82+.18*Math.sin(t*47)*Math.sin(t*31));
        } else k=.52+.48*(1+1.9*Math.pow(part(form,form+.20,t)-1,3)+.9*Math.pow(part(form,form+.20,t)-1,2));
        if (t>hit) k*=1+.16*part(hit,hit+.12,t)+.12*part(hit,blast,t)+.03*Math.sin(t*70);
        if (t>blast) k*=1+2.6*part(blast,blast+.16,t);
        return (float)(size*k);
    }
    /** The place of the ball at any time, for the light it leaves behind. */
    void heart(double t,Vector3f out) {
        var p=new RasenganPose();
        var parts=new Matrix4f[RasenganPose.BONES];
        var at=new Vector3f();
        self(t,p);
        place(t,at);
        p.solve(root(at,ahead),slim,parts,0);
        palm(parts,Math.max(size*.5f,Math.min(ball(t),size*1.3f)),out);
        if (eyes) carry(t,at,out);
    }
    /** How high the own eyes are. */
    private double sight(double t) { return 1.62-.26*smooth(draws,go,t)*(1-smooth(blast+.8,blast+1.5,t)); }
    /** Behind the hip nobody would see the ball with the own eyes. In the run it is held before them, to the right. */
    private void carry(double t,Vector3f base,Vector3f ball) {
        double lately=hit-Math.min(.16,(hit-go)*.5),k=smooth(draws-.02,go-.04,t)*(1-Math.pow(part(lately,hit,t),1.6));
        if (k<=0) return;
        double step=2.35*Math.hypot(strikes.x-from.x,strikes.z-from.z)*run(t);
        at(look,base,1.0,-.31+.02*Math.sin(step),sight(t)-.21+.022*Math.sin(2*step)+.004*Math.sin(t*83));
        ball.lerp(look,(float)k);
    }
    /** Where the own hands are, seen by the own eyes: first both of them crossed, then the right one at the ball. How far the right one stays before that place. */
    float hands(double t,Vector3f ball,Vector3f right,Vector3f left) {
        place(t,base);
        double up=sight(t)-.62*(1-smooth(0,.26,t));
        float k=smooth(POOF+.12,offer+.16,t);
        at(right,base,.66,.07,up-.27);
        right.lerp(ball,k);
        at(left,base,.86-.7*k,-.07,up-.25-1.4*k);
        // The arm stays out for a moment after the blow, and then sinks.
        float free=smooth(blast,blast+.14,t);
        if (free>0) {
            at(look,base,.88,-.16,sight(t)-.30-.75*smooth(blast+.60,blast+1.15,t));
            right.lerp(look,free);
        }
        return 1.02f*size*k*(1-free);
    }
    /** All bones of this moment. */
    void bones(double t,boolean slimFoe,Vector3f ball,Matrix4f[] out) {
        var p=new RasenganPose();
        var at=new Vector3f();
        self(t,p);
        place(t,at);
        p.solve(root(at,ahead),slim,out,0);
        palm(out,Math.max(size*.5f,Math.min(ball(t),size*1.3f)),ball);
        if (eyes) carry(t,at,ball);
        var root=root(helps,helping);
        helper(t,ball,root,p);
        p.solve(root,slim,out,CLONE*RasenganPose.BONES);
        victim(t,p,root);
        p.solve(root,slimFoe,out,FOE*RasenganPose.BONES);
    }
    /** The middle of the smoke of the clone and of the one who does it. */
    void helper(Vector3f out) { out.set(helps); }
    /** The point where the ball goes in. */
    void contact(double t,Vector3f out) { out.set(stands).fma(pushed(t)-.12f,way).add(0,.98f,0); }

    // ---- The camera ----
    private final Vector3f base=new Vector3f(),heart=new Vector3f(),look=new Vector3f();
    private void at(Vector3f out,Vector3f base,double along,double beside,double up) {
        out.set((float)(base.x+way.x*along+side.x*beside),(float)(base.y+up),(float)(base.z+way.z*along+side.z*beside));
    }
    /** Where it stands, what it looks at, and how wide it sees, in degrees. Below 0 the angle stays as it is. */
    float camera(int mode,double t,Vector3f eye,Vector3f goal) {
        place(t,base);
        heart(t,heart);
        float wide;
        if (mode==FIRST_PERSON) {
            at(eye,base,.10-.26*smooth(offer-.1,offer+.3,t)*(1-smooth(draws,go,t))+.16*smooth(go-.1,go+.1,t)*(1-smooth(hit-.1,hit+.1,t)),0,sight(t));
            chest(t,look);
            goal.set(look);
            // First the own hands, then the ball in the right one, and from the run on only the victim.
            at(look,base,.9,0,1.30);
            goal.lerp(look,.55f*smooth(.05,.25,t)*(1-smooth(POOF,offer,t)));
            float ball=smooth(offer-.1,offer+.25,t)*(1-smooth(draws,go-.08,t));
            goal.lerp(look.set(heart).add(0,.06f,0),.86f*ball);
            goal.lerp(heart,.40f*smooth(hit-.08,hit+.05,t)*(1-smooth(blast,blast+.15,t)));
            return -1;
        }
        if (mode==BEHIND) {
            float in=smooth(swirl,form,t)*(1-smooth(draws,go,t)),run=smooth(go-.1,go+.25,t),after=smooth(blast,blast+.4,t);
            at(eye,base,-2.55+.55*in-.35*run-.4*after,.95-.25*in,1.88+.12*after);
            chest(t,look);
            at(goal,base,2.4,-.25,1.12);
            goal.lerp(look,.35f*run+.35f*after);
            wide=62+6*run;
        } else if (t<swirl+.10) {
            // The player from the front, and the clone comes out of the smoke beside them.
            float k=smooth(0,swirl+.1,t);
            at(eye,from,2.25-.15*k,1.62-.30*k,1.24+.08*k);
            at(goal,from,.10,-.34-.14*k,1.03);
            wide=54;
        } else if (t<form+.20) {
            // Closer and closer to the hands.
            float k=smooth(swirl+.1,form,t),kick=smooth(form,form+.12,t);
            float turn=.16f-.44f*k+.20f*kick,far=1.95f-.50f*k+.35f*kick;
            at(eye,heart,Math.cos(turn)*far,Math.sin(turn)*far,.04-.10*k+.22*kick);
            goal.set(heart).add(0,.06f,0);
            wide=44+8*kick;
        } else if (t<go+.03) {
            // The clone goes, and the arm is drawn back.
            float k=smooth(form+.2,go,t);
            at(eye,from,2.35-.35*k,-1.05-.55*k,.86-.18*k);
            at(goal,from,.05,-.42+.22*k,.98-.08*k);
            wide=54;
        } else if (t<hit-.02) {
            // Beside the run.
            float k=(float)part(go,hit,t);
            at(eye,base,.95+.25*k,-2.55+.25*k,.80);
            at(goal,base,.62+.30*k,0,.94);
            wide=62;
        } else if (t<blast+.04) {
            // As in the film: close to the hand in the body, and then further and further away.
            float k=smooth(hit,hit+.55,t),out=smooth(hit+.45,blast,t);
            contact(t,look);
            at(eye,look,-.55-.35*k-.50*out,-1.45-.70*k-.35*out,-.22+.20*k+.36*out);
            at(goal,look,.02-.05*k,0,.02+.08*k);
            wide=48+6*out;
        } else if (t<blast+lands+.10) {
            // Beside the outstretched arm, while the victim flies away.
            float k=smooth(blast,blast+.45,t);
            at(eye,base,-.95-.35*k,-1.75-.10*k,1.05+.12*k);
            flown(t-blast,look);
            at(goal,base,1.5,.05,.95);
            goal.lerp(look,.50f*k);
            wide=64;
        } else {
            // From the ground beside the victim. Whoever has struck stands far behind it.
            float k=smooth(blast+lands,end,t);
            flown(t-blast,look);
            look.y=floor(t);
            at(eye,look,1.15-.20*k,-1.75-.30*k,.70+.25*k);
            at(goal,look,-.55,.10,.36);
            wide=52;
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
        if (t>=blast) flown(t-blast,out);
        else out.set(died).lerp(stands,smooth(.04,.52,t)).fma(pushed(t),way).add(0,1.15f,0);
    }
    boolean keeps() { return keeps; }
    /** The height of the ground below the victim, and below the one who does it. */
    float floor(double t) {
        if (t<blast) return died.y+(stands.y-died.y)*smooth(.04,.52,t);
        flown(t-blast,flies);
        return t-blast<lands?stands.y:flies.y-LIES;
    }
    private final Vector3f flies=new Vector3f();
    float under(double t) { return from.y+(strikes.y-from.y)*(float)run(t); }
}
