package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The plan of one Hollow Purple: when everything happens, how both stand, where the blue, the red and the purple ball are, how the purple one flies
 * through the victim, and where the camera stands. It never changes after it is made. Places are blocks from the feet of the player at the kill,
 * seconds are counted from there.
 */
final class HollowScene {
    static final int CINEMATIC=0,FIRST_PERSON=1,FREE=2,BEHIND=3;
    static final int SELF=0,FOE=1,ACTORS=2,PARTS=ACTORS*RasenganPose.BONES;
    private static final float PIXEL=RasenganPose.PIXEL;
    /** In the recording the second word begins so long after the first one, and the blow after it so long. The ball has to leave the hand at this moment. */
    static final double WORD=1.18,BLOW=1.80;
    /** The light in the hand, in blocks, and how long it takes from the hand to its full size. */
    private static final double SPARK=.045,GROWS=.54;
    /** Both balls touch, the purple light is born, the phrase begins, the ball leaves the hand, meets the victim, lets it behind, bursts, the camera returns, all is over. */
    final double touch,born,says,shot,reach,past,blast,end,over;
    /** From here to the birth of the light a film has only the sky and both balls. */
    final double sky;
    /** The film looks at the victim from here, and from here at the one who has done it. */
    private final double hurt,last;
    /** The ball in flight, in blocks. */
    final float size;
    private final float scale;
    private final boolean keeps,slim,brief;
    private final ExecutionFlight.Room blocks;

    final Vector3f from=new Vector3f(),way=new Vector3f(),side=new Vector3f();
    final float ahead;
    private final Vector3f died=new Vector3f(),stands=new Vector3f();
    private final float turned;
    /** How far away the victim stands, and how far beside it the middle of the ball flies: only its edge goes through the body. */
    final float far,aside;
    private final boolean flat;
    /** How far from the player the ball bursts, and how high above the ground it flies. */
    final float range,level;
    /** Everything is seen out of the eyes of the one who does it. */
    boolean eyes;

    /** The victim died there and looked that way. The player steps back at most so far, and the ball bursts at most so far away. */
    HollowScene(ExecutionFlight.Room blocks,Vector3f victim,float facing,boolean slim,boolean brief,boolean keeps,float large,float back,float most) {
        this.blocks=blocks;
        this.slim=slim;
        this.keeps=keeps;
        this.brief=brief;
        tip();
        scale=large;
        size=1.45f*large;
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
        float dx=victim.x-from.x,dz=victim.z-from.z,gap=(float)Math.hypot(dx,dz);
        ahead=gap<.3f?first:(float)Math.atan2(dx,dz);
        way.set((float)Math.sin(ahead),0,(float)Math.cos(ahead));
        side.set(way.z,0,-way.x);
        // The last blow has thrown it back a little. The rest of the way the player steps back, and nobody sees that.
        stands.set(victim);
        gap+=walk(stands,1,Math.clamp(7-gap,0,1.6f));
        gap+=walk(from,-1,Math.clamp(7-gap,0,back));
        far=(float)Math.hypot(stands.x-from.x,stands.z-from.z);
        aside=size*.985f+.03f;
        flat=stands.distance(victim)<.05f;
        level=stands.y+Math.max(1.02f,size*.80f);
        touch=brief?.95:2.05;
        born=touch+(brief?1.45:3.10);
        says=born+.12;
        sky=touch-(brief?.45:1.15);
        shot=says+BLOW;
        reach=shot+.58;
        past=reach+.78;
        // It bursts at the first wall that it cannot go through.
        float wall=far+size+4;
        while (wall<most && !(blocks.solid(from.x+way.x*wall,level+.2,from.z+way.z*wall) && blocks.solid(from.x+way.x*wall,level+1.4,from.z+way.z*wall))) wall+=.5f;
        range=Math.max(far+size+2.5f,Math.min(wall,most));
        blast=past+Math.sqrt(2*Math.max(1,range-far-size-.5f)/FASTER);
        hurt=blast+(brief?.35:.62);
        last=blast+(brief?2.0:3.40);
        end=last+(brief?1.2:1.9);
        over=end+.45;
    }
    /** How much faster the ball gets in a second after the victim, in blocks. */
    private static final double FASTER=84;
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
    /**
     * The way of the camera from one key to the next one, as an animator draws it: it starts softly, is fast in the middle and comes to rest for a
     * long time. A curve of Bezier from 0,0 to 1,1 with the handles .46,.02 and .16,1.
     */
    static float ease(double a,double b,double t) {
        double x=part(a,b,t),u=x;
        if (x<=0 || x>=1) return (float)x;
        for (int i=0;i<7;i++) {
            double v=1-u,at=3*v*v*u*.46+3*v*u*u*.16+u*u*u-x,slope=3*v*v*.46+6*v*u*(.16-.46)+3*u*u*(1-.16);
            u=Math.clamp(u-at/Math.max(slope,.05),0.,1.);
        }
        double v=1-u;
        return (float)(3*v*v*u*.02+3*v*u*u+u*u*u);
    }
    private static double part(double a,double b,double t) { return Math.clamp((t-a)/(b-a),0.,1.); }
    /** A player who stands there and looks that way, as a matrix from sixteenths to blocks. */
    private static Matrix4f root(Vector3f at,float turn) { return new Matrix4f().translation(at).rotateY(turn).scale(PIXEL); }
    private void at(Vector3f out,Vector3f base,double along,double beside,double up) {
        out.set((float)(base.x+way.x*along+side.x*beside),(float)(base.y+up),(float)(base.z+way.z*along+side.z*beside));
    }

    // ---- The drop ----
    /** The clock of the film from which this part is taken: both balls appear, they touch, the light. Here it runs faster. Below 0 before and after it. */
    private static final double FALL=.45,MEET=2.03,LAST=6.30;
    double clock(double t) {
        if (t<sky || t>=born) return -1;
        return t<touch?FALL+(MEET-FALL)*part(sky,touch,t):MEET+(LAST-MEET)*part(touch,born,t);
    }
    /** How far the camera has gone around the drop at this time of the film, in degrees from its axis, and where the red sky ends then, in halves of the picture. */
    private static final double[] TURNS={0,62, 2.03,62, 2.45,50, 3.0,23, 3.4,15, 3.7,33, 4.0,61, 4.4,77, 5.13,90, 5.45,104, 5.75,137, 6.05,150, 6.4,158},
            BORDER={0,-1.6, 4.10,-1.6, 4.22,-1.02, 4.36,-.66, 4.67,-.40, 4.87,-.21, 5.13,0, 5.34,.12, 5.55,.31, 5.67,.58, 5.80,1.05, 5.92,1.6, 6.4,1.6};
    static double orbit(double film) { return Math.toRadians(along(TURNS,film)); }
    static double border(double film) { return along(BORDER,film); }
    /** A smooth way through these keys that never goes beyond them: time, value. */
    private static double along(double[] keys,double t) {
        int n=keys.length/2,i=0;
        while (i<n-2 && t>keys[2*i+2]) i++;
        double a=keys[2*i],b=keys[2*i+2],u=Math.clamp((t-a)/(b-a),0.,1.),v=keys[2*i+1],w=keys[2*i+3],s=slope(keys,i)*(b-a),e=slope(keys,i+1)*(b-a);
        return (2*u*u*u-3*u*u+1)*v+(u*u*u-2*u*u+u)*s+(3*u*u-2*u*u*u)*w+(u*u*u-u*u)*e;
    }
    private static double slope(double[] keys,int i) {
        if (i<=0 || i>=keys.length/2-1) return 0;
        double a=(keys[2*i+1]-keys[2*i-1])/(keys[2*i]-keys[2*i-2]),b=(keys[2*i+3]-keys[2*i+1])/(keys[2*i+2]-keys[2*i]);
        return a*b<=0?0:2*a*b/(a+b);
    }

    // ---- The balls ----
    /** Where the two balls meet, right before the face. */
    void merge(Vector3f out) {
        if (eyes) at(out,from,1.30,0,1.60);
        else at(out,from,.86,0,1.62);
    }
    /** How much of the way to each other they have made. They hesitate, and then nothing holds them. */
    private double close(double t) { return Math.pow(part(brief?.12:.45,touch,t),2.3); }
    /** The blue ball comes from the left hand, the red one from the right. The radius, 0 for none. */
    float blue(double t,Vector3f out) { return one(t,1,out); }
    float red(double t,Vector3f out) { return one(t,-1,out); }
    private float one(double t,int s,Vector3f out) {
        merge(out);
        double lit=s>0?.10:brief?.16:.26,near=close(t),r=.125*scale*(1-.22*near);
        if (t<lit || t>touch+.10) return 0;
        // They circle each other once more before they touch.
        double far=(eyes?.62:.98)*(1-near)+r*.80*near,turn=1.25*near*near*Math.PI,float1=.035*Math.sin(t*3.1+s)*(1-near);
        out.fma((float)(s*far*Math.cos(turn)),side).add(0,(float)(-s*far*Math.sin(turn)*.9-(eyes?.10:.06)*(1-near)+float1),0).fma((float)(-(eyes?.10:.42)*(1-near)),way);
        double born=(t-lit)/.30,k=born>=1?1:1-Math.pow(1-born,3)*Math.cos(born*7);
        if (t>touch) k*=1-part(touch,touch+.10,t);
        return (float)(r*Math.max(0,k));
    }
    /** The end of the right arm while it is held up for the shot, from the player: forwards, to the side and up. */
    private final Vector3f tip=new Vector3f();
    private Vector3f tip() {
        var bones=new Matrix4f[RasenganPose.BONES];
        AIMS.solve(new Matrix4f().scale(RasenganPose.PIXEL),slim,bones,0);
        var p=bones[RasenganPose.FORE_R].transformPosition(new Vector3f(0,-6.9f,0));
        return tip.set(p.z,p.x,p.y);
    }
    /** Where the light waits for the shot: right at the end of the raised hand. */
    void ready(Vector3f out) {
        if (eyes) at(out,from,1.36,-.12,1.56);
        else at(out,from,tip.x,tip.y,tip.z);
    }
    /** How far its middle has gone since the shot. */
    private double flown(double t) {
        double s=t-shot,near=far-tip.x-size-.85,behind=far-tip.x+size*.95+.35;
        if (s<=0) return 0;
        // Out of the hand like a shot, then as slow as the picture is while it goes through the victim.
        if (t<reach) {
            double u=part(shot,reach,t);
            return near*u*(.12+u*(1.68-.80*u));
        }
        if (t<past) {
            double u=part(reach,past,t);
            return near+(behind-near)*(.35*u+.65*u*u);
        }
        double u=t-past;
        return Math.min(range-tip.x,behind+(behind-near)*1.65/.78*u+.5*FASTER*u*u);
    }
    /** The purple ball: its place and its radius, 0 for none. */
    float core(double t,Vector3f out) {
        ready(out);
        if (t<born || t>blast+.02) return 0;
        if (t<shot) {
            // It is born where the others have met. After the sky of a film it is in the hand at once.
            if (keeps && t<says+.35) out.lerp(merge(new Vector3f(),t),1-smooth(born,says+.35,t));
            // Until it leaves the hand it is only a star, see star in hollow.glsl.
            return (float)(SPARK*scale*(1-Math.exp(-(t-born)*12)));
        }
        // It grows while it flies, and away from the hand, not into it.
        double s=t-shot,x=part(0,GROWS,s),grown=x*(.18+x*(1.92-1.10*x)),r=SPARK*scale+(size-SPARK*scale)*grown,gone=flown(t);
        at(out,out,Math.max(gone,r*1.02-SPARK*scale),0,0);
        out.y+=(level-out.y)*smooth(0,.34,s);
        beside(out);
        return (float)r;
    }
    private Vector3f merge(Vector3f out,double t) { merge(out); return out; }
    void burst(Vector3f out) { at(out,from,range,0,0); out.y=level; beside(out); }
    /** The same as aside in hollow.glsl. */
    private void beside(Vector3f p) {
        double along=(p.x-from.x)*way.x+(p.z-from.z)*way.z;
        p.fma(-aside*smooth(.4,Math.max(far-.5,.6),along),side);
    }
    /** How much the purple ball has gathered. */
    float charge(double t) { return t<born?0:t>shot?1:(float)(.35*smooth(born,born+.5,t)+.65*smooth(says+WORD-.05,shot,t)); }

    // ---- The one who does it ----
    private static final RasenganPose CALM=new RasenganPose(),HOLDS=new RasenganPose(),JOINS=new RasenganPose(),AIMS=new RasenganPose(),FIRES=new RasenganPose(),AFTER=new RasenganPose();
    static {
        CALM.torso(.02,0,0).head(0,.22).legs(.05,.04,-.07,.05);
        // A ball above each hand.
        HOLDS.torso(-.05,0,0).head(0,.02).legs(.08,.05,-.12,.08);
        HOLDS.spread=.07f;
        HOLDS.right.at(-14.6,20.4,3.0).bent(-.2,-1,-.3).hand(-.8,.35,.3,.3,1,0);
        HOLDS.left.at(14.6,20.4,3.0).bent(.2,-1,-.3).hand(.8,.35,.3,-.3,1,0);
        JOINS.torso(.03,0,0).head(0,-.02).legs(.10,.08,-.14,.10);
        JOINS.spread=.07f;
        JOINS.right.at(-5.0,24.2,9.8).bent(-1,-.6,-.1).hand(.35,.5,.8,1,0,0);
        JOINS.left.at(5.0,24.2,9.8).bent(1,-.6,-.1).hand(-.35,.5,.8,-1,0,0);
        // As in the film: the right forearm stands upright before the camera with the light at its end, the other hand is low.
        AIMS.torso(.02,.42,0).head(-.18,.03).legs(-.22,.10,.30,.16);
        AIMS.spread=.06f;
        AIMS.right.at(-5.5,22.9,6.7).bent(0,-1,0).hand(0,1,.3,1,0,0);
        AIMS.left.at(7.4,16.4,5.2).bent(.3,-.5,-1).hand(0,.2,1,-1,0,0);
        // Wide, and leaning back against the force of it.
        FIRES.torso(-.24,.30,.03).head(-.24,.12).legs(.52,.30,-.50,.16);
        FIRES.spread=.13f;
        FIRES.right.at(-6.6,24.8,10.4).bent(-.6,-.8,0).hand(-.1,.7,.7,.2,0,1);
        FIRES.left.at(6.6,23.6,9.6).bent(.8,-.7,0).hand(.1,.7,.7,-.2,0,1);
        AFTER.torso(.03,.08,0).head(-.06,.02).legs(.10,.06,-.14,.10);
        AFTER.spread=.06f;
        AFTER.right.at(-8.2,15.2,7.2).bent(-.4,-.4,-1).hand(-.2,-.2,1,.4,1,0);
        AFTER.left.at(6.6,11.9,1.4).bent(.1,0,-1).hand(0,-1,.1,-1,0,0);
    }
    private void self(double t,RasenganPose p) {
        p.rest().set(CALM);
        var next=new RasenganPose().set(HOLDS);
        double breath=Math.sin(t*2.4);
        next.right.wrist.y+=(float)(.5*breath);
        next.left.wrist.y+=(float)(.5*Math.sin(t*2.4+.7));
        p.to(next,smooth(0,brief?.22:.42,t));
        // The hands go with the balls.
        p.to(JOINS,(float)Math.pow(close(t),.8));
        next.set(AIMS);
        double shake=charge(t)*(t<shot?1:0);
        next.right.wrist.add((float)(.05*shake*Math.sin(t*71)),(float)(.06*shake*Math.sin(t*83)),0);
        // While the sky is there nobody sees how it comes up.
        p.to(next,keeps?smooth(born-.30,says+.30,t):smooth(born-.50,born-.05,t));
        next.set(FIRES);
        if (t>shot) {
            double s=t-shot,kick=Math.exp(-s*5.5)*(1-Math.exp(-s*45));
            next.lean-=(float)(.24*kick);
            next.right.wrist.add(0,(float)(2.2*kick+.18*Math.sin(t*77)*Math.exp(-s*1.6)),(float)(-2.4*kick));
            next.left.wrist.add(0,(float)(1.8*kick+.18*Math.sin(t*69)*Math.exp(-s*1.6)),(float)(-2.0*kick));
        }
        p.to(next,smooth(shot-.05,shot+.07,t));
        next.set(AFTER);
        next.lean+=(float)(.012*breath);
        p.to(next,smooth(last-.9,last+.1,t));
    }

    // ---- The victim ----
    private static final RasenganPose DAZED=new RasenganPose(),STAYS=new RasenganPose(),KNEELS=new RasenganPose(),LOOKS=new RasenganPose(),GUARDS=new RasenganPose(),TORN=new RasenganPose();
    static {
        DAZED.torso(.22,.06,.05).head(-.08,.36).legs(.10,.26,-.16,.22);
        DAZED.right.at(-6.8,11.9,2.6).bent(0,0,-1).hand(.05,-1,.1,1,0,0);
        DAZED.left.at(6.6,11.8,2.9).bent(0,0,-1).hand(-.05,-1,.1,-1,0,0);
        LOOKS.torso(.04,.05,.02).head(-.05,-.06).legs(.06,.14,-.18,.18);
        LOOKS.right.at(-7.8,12.4,2.4).bent(-.2,0,-1).hand(-.1,-1,.2,1,0,0);
        LOOKS.left.at(7.6,12.4,2.6).bent(.2,0,-1).hand(.1,-1,.2,-1,0,0);
        // Arms before the face. It does not help.
        GUARDS.torso(.10,0,0).head(0,.10).legs(.34,.46,-.44,.28);
        GUARDS.spread=.09f;
        GUARDS.right.at(1.6,24.4,7.6).bent(-1,-.7,0).hand(.8,.6,0,0,0,1);
        GUARDS.left.at(-1.6,22.0,7.8).bent(1,-.7,0).hand(-.8,.6,0,0,0,1);
        // One arm and half of the chest are gone, and it has not understood that yet.
        STAYS.torso(.05,.10,-.07).head(-.12,.18).legs(.10,.10,-.14,.16);
        STAYS.spread=.05f;
        STAYS.right.at(-7.0,11.9,1.6).bent(-.1,0,-1).hand(-.05,-1,.1,1,0,0);
        KNEELS.torso(.24,.12,-.14).head(-.10,.40).legs(.06,1.58,-.05,1.52);
        KNEELS.spread=.09f;
        KNEELS.right.at(-6.8,12.2,3.2).bent(-.2,0,-1).hand(0,-1,.2,1,0,0);
        TORN.torso(-.30,0,.04).head(.05,-.40).legs(.10,.30,-.36,.50);
        TORN.spread=.14f;
        TORN.right.at(-13.2,22.8,-3.8).bent(-.2,-.4,-1).hand(-.8,.2,-.4,.2,0,1);
        TORN.left.at(13.2,21.6,-3.6).bent(.2,-.4,-1).hand(.8,.2,-.4,-.2,0,1);
    }
    private void victim(double t,RasenganPose p,Matrix4f out) {
        p.rest();
        var next=new RasenganPose().set(DAZED);
        next.roll+=(float)(.06*Math.sin(t*2.7));
        next.lean+=(float)(.04*Math.sin(t*3.9+1));
        p.to(next,smooth(0,.35,t));
        double step=smooth(.04,.52,t);
        if (!flat && step>0 && step<1) {
            double a=Math.sin(step*9);
            p.legs(.10+.5*a,.26+.3*Math.max(0,a),-.16-.5*a,.22+.3*Math.max(0,-a));
        }
        // It sees the light.
        next.set(LOOKS);
        next.lean+=(float)(.03*Math.sin(t*2.9));
        p.to(next,smooth(born,born+.35,t));
        next.set(GUARDS);
        next.lean+=(float)(.02*Math.sin(t*47));
        p.to(next,smooth(shot+.02,shot+.24,t));
        next.set(TORN);
        double fast=Math.floor(t*34);
        next.right.wrist.y+=(float)(.7*Math.sin(fast*3.3));
        next.left.wrist.y+=(float)(.7*Math.sin(fast*2.3+2));
        next.lift=(float)(3.2*smooth(reach,past,t));
        p.to(next,smooth(reach+.10,reach+.42,t));
        // It comes down on its feet again, stands there, and then the knees give way.
        next.set(STAYS);
        next.roll+=(float)(.030*Math.sin(t*2.1));
        next.lean+=(float)(.020*Math.sin(t*2.9+1));
        p.to(next,smooth(past-.10,past+.40,t));
        next.set(KNEELS);
        next.lean+=(float)(.020*Math.sin(t*2.4));
        double knees=part(last-1.0,last-.50,t);
        p.to(next,(float)(knees*knees));
        var place=new Vector3f(died).lerp(stands,(float)step).fma(.30f*smooth(reach+.02,past,t),way);
        float turn=turned+(float)Math.IEEEremainder(ahead+Math.PI-turned,Math.TAU)*smooth(.02,.40,t);
        out.set(root(place,turn));
    }
    /** How much of it has gone at the end. */
    float gone(double t) { return smooth(end-.95,end-.10,t); }

    /** All bones of this moment. */
    void bones(double t,boolean slimFoe,Matrix4f[] out) {
        var p=new RasenganPose();
        self(t,p);
        p.solve(root(from,ahead),slim,out,0);
        var root=new Matrix4f();
        victim(t,p,root);
        p.solve(root,slimFoe,out,FOE*RasenganPose.BONES);
    }
    /** Where the own hand is, seen by the own eyes: 0 for the right one. False while it is not there. */
    boolean hand(int i,double t,Vector3f out) {
        double up=smooth(0,.28,t);
        if (t<born-.25 || i==1 && t<says+.15) {
            cups(i,t,out);
            out.y-=(float)(.7*(1-up)+(i==1?1.1*smooth(born-.4,says+.1,t):0));
            double down=i==1?smooth(born-.4,says+.1,t):0;
            return up>0 && down<1;
        }
        if (i==1) {
            // The other hand helps with the shot.
            double k=smooth(shot-.10,shot+.05,t)*(1-smooth(blast+.3,blast+.9,t));
            if (k<=0) return false;
            at(out,from,1.02,.30,1.34-.9*(1-k));
        } else {
            double k=1-smooth(blast+.25,blast+.95,t);
            if (k<=0) return false;
            ready(out);
            float r=t<shot?core(t,work):.10f;
            if (t<shot) out.set(work);
            // The light is at the end of the hand. Then the hand pushes it away.
            double push=smooth(shot-.05,shot+.07,t);
            out.fma((float)(-.05-.12*push),way).add(0,(float)(-(r+.02)*(1-push)-.16*push-.9*(1-k)),0);
            // It comes over from the red ball.
            float come=smooth(born-.25,born-.02,t);
            if (come<1) {
                cups(0,touch,work);
                out.set(work.lerp(out,come));
            }
        }
        double s=t-shot,kick=s<=0?0:Math.exp(-s*6)*(1-Math.exp(-s*50)),shake=t<shot?.006*charge(t):.010*Math.exp(-s*1.4);
        out.fma((float)(-.22*kick),way).add((float)(side.x*shake*Math.sin(t*71)),(float)(.10*kick+shake*Math.sin(t*83)),(float)(side.z*shake*Math.sin(t*71)));
        return true;
    }
    private final Vector3f work=new Vector3f(),whole=new Vector3f();
    /** Below its ball, and in the end both hands are below the place where the balls meet, one on each side. */
    private void cups(int i,double t,Vector3f out) {
        double seen=Math.min(t,touch-.001),near=close(seen);
        one(Math.max(seen,.30),i==0?-1:1,out);
        merge(whole);
        out.lerp(whole,(float)Math.sqrt(near)).fma((float)((i==0?-1:1)*.20*Math.sqrt(near)),side).fma(-.10f,way).add(0,(float)(-.21-.04*near),0);
    }

    // ---- The camera ----
    private final Vector3f heart=new Vector3f(),look=new Vector3f();
    /** The victim is not in the picture: it would stand between the camera and the one who looks. */
    boolean unseen(int mode,double t) { return mode==CINEMATIC && (t<shot || t>=last && far<NARROW); }
    /** The same the other way round: in a fight at arm's length the one who has shot would hide the wound. */
    boolean away(int mode,double t) { return mode==CINEMATIC && t>=hurt && t<last && far<NARROW; }
    private static final float NARROW=3.8f;
    /** How dark and violet the world around them is. */
    float dark(int mode,double t) {
        if (mode==FREE) return 0;
        double k=.34*smooth(0,.25,t)+.50*smooth(born-.05,born+.12,t)-.34*smooth(shot,shot+.10,t)-.10*smooth(blast,blast+.3,t);
        return (float)(k*(1-smooth(end-.75,end-.04,t)));
    }
    /** How much of the picture is light. */
    float white(int mode,double t) {
        double k=0;
        if (t>touch) k=.55*Math.exp(-(t-touch)*11);
        k=Math.max(k,t<born?Math.pow(part(born-.22,born,t),1.5):Math.exp(-(t-born)*7));
        if (t>shot) k=Math.max(k,.85*Math.exp(-(t-shot-.10)*9));
        if (mode!=BEHIND && t>reach) k=Math.max(k,.55*Math.pow(part(reach+.1,past-.15,t),1.4)*(1-part(past-.15,past+.2,t)));
        if (t>blast) k=Math.max(k,.60*Math.exp(-(t-blast)*3.2));
        return (float)Math.min(1,k);
    }
    /** Where it stands, what it looks at, and how wide it sees, in degrees. Below 0 the angle stays as it is. */
    float camera(int mode,double t,Vector3f eye,Vector3f goal) {
        float wide;
        if (mode==FIRST_PERSON) {
            at(eye,from,.02,0,1.62);
            chest(goal);
            goal.y+=.10f;
            float seen=ease(0,.6,t)*(1-ease(shot-.10,shot+.30,t));
            merge(look);
            ready(heart);
            look.lerp(heart,ease(born-.1,says+.6,t));
            goal.lerp(look,.45f*seen);
            // Out of the light back into the own eyes, see also zoom.
            at(look,from,.62,-.05,1.60);
            eye.lerp(look,1-ease(born-.02,born+1.15,t));
            // After the ball, until it bursts.
            burst(look);
            goal.lerp(look.add(0,.5f,0),ease(past-.1,blast+.4,t)*.8f);
            // And then back to the one that still stands there.
            chest(look);
            goal.lerp(look,ease(blast+.25,blast+1.35,t));
            return -1;
        }
        if (mode==BEHIND) {
            float in=ease(0,touch,t),close=ease(born-.1,says+.75,t),after=ease(shot-.02,shot+.80,t),near=ease(blast+.30,blast+1.70,t);
            // While the star waits, the head must not hide it.
            at(eye,from,-2.65+.60*in+.95*close-1.75*after+1.25*near,-.90-.10*in-.38*close-.02*after,2.10-.14*in-.12*close+.28*after-.10*near);
            at(goal,from,1.6+1.6*after,.06-.05*close,1.44-.10*after);
            chest(look);
            goal.lerp(look,near);
            wide=60-3*in-4*close+15*after-28*near;
            // The drop ends in the light, and from there the camera goes back to its place behind the shoulder.
            float back=1-ease(born-.02,born+.95,t);
            if (t>=born && back>0) {
                at(look,from,.10,-.62,1.66);
                eye.lerp(look,back);
                ready(look);
                goal.lerp(look,back);
                wide-=20*back;
            }
        } else if (t<sky) {
            // Low before the player, a ball above each hand.
            float k=ease(-.10,sky+.10,t);
            at(eye,from,3.15-.85*k,.95-.90*k,.74+.24*k);
            at(goal,from,0,0,1.44);
            wide=55-7*k;
        } else if (t<born) {
            // Only the sky and the drop, see hollow_drop.
            merge(look);
            at(eye,look,1.3,-.3,-.7);
            goal.set(look);
            wide=60;
        } else if (t<shot+.05) {
            // As in the film, one picture until the shot: the star at the end of the hand in the middle, and on the right the face with the burning eyes.
            float k=ease(born-.12,shot+.05,t);
            ready(goal);
            at(eye,from,1.66-.08*k,.56-.03*k,1.50);
            wide=48-3*k;
        } else if (t<reach-.02) {
            // Behind the shoulder, low, and the ball is as high as a house.
            float k=ease(shot+.02,reach+.12,t);
            at(eye,from,-1.95-.75*k,1.75+.25*k,.70);
            at(goal,from,2.0+.4*k,-.35,1.42);
            wide=60+14*k;
        } else if (t<past-.02) {
            // Beside the victim while it is torn out of the world.
            float k=ease(reach-.10,past+.12,t);
            at(eye,stands,1.75+.95*k,2.95+.95*k,.62+.26*k);
            at(goal,stands,-.62+.80*k,0,1.14);
            wide=62;
        } else if (t<hurt) {
            // High behind the player: the furrow, and the light at its end.
            float k=ease(past-.15,hurt+.12,t);
            at(eye,from,-2.2-1.7*k,1.05+.15*k,1.75+1.05*k);
            at(goal,from,Math.min(range,15),-.30-.45*aside,1.25);
            wide=66-9*k;
        } else if (t<last) {
            // The victim from the front. It still stands, but not all of it.
            float k=ease(hurt-.10,last-.35,t),down=ease(last-1.0,last-.2,t);
            at(eye,stands,-2.95+.48*k,-.95+.40*k,.92+.10*k-.14*down);
            at(goal,stands,.15,-.20+.03*k,1.02+.06*k-.36*down);
            wide=47-4*k;
        } else {
            // The eyes, and what is left of the light in the hand.
            float k=ease(last-.1,end+.1,t);
            at(eye,from,2.45-.55*k,1.25-.42*k,1.28+.08*k);
            at(goal,from,0,-.04,1.38);
            wide=52-8*k;
        }
        // Never behind a wall.
        look.set(eye).sub(goal);
        float gap=look.length();
        look.div(Math.max(gap,1e-3f));
        for (float d=.35f;d<Math.min(gap,9);d+=.12f) if (blocks.solid(eye.x-look.x*(gap-d),eye.y-look.y*(gap-d),eye.z-look.z*(gap-d)) && gap<9) {
            eye.set(goal).fma(Math.max(.3f,d-.28f),look);
            break;
        }
        return wide;
    }
    /** Out of the own eyes the picture opens after the drop, up to the usual angle: so much of it. */
    float zoom(double t) { return t<born?1:1-.45f*(1-ease(born-.02,born+1.15,t)); }
    /** The middle of the victim. */
    void chest(Vector3f out) { out.set(stands).add(0,1.15f,0); }
    boolean keeps() { return keeps; }
    /** The height of the ground below the victim. */
    float floor(double t) { return died.y+(stands.y-died.y)*smooth(.04,.52,t); }
}
