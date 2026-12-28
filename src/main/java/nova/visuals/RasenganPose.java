package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How one of the fighters of the Rasengan stands, runs or flies. A player with elbows, knees and hands. Everything is in sixteenths of the body
 * that looks along +z, its right side is -x, and turns are radians. "to" goes from one pose to another, "solve" makes the bones out of it.
 */
final class RasenganPose {
    static final int HEAD=0,BODY=1,UPPER_R=2,UPPER_L=3,FORE_R=4,FORE_L=5,THIGH_R=6,THIGH_L=7,SHIN_R=8,SHIN_L=9,HAND_R=10,HAND_L=11,BONES=12;
    static final float PIXEL=ExecutionFlight.PIXEL;
    /** The bones as RasenganStage has built them, and how far an arm really reaches. */
    static final float UPPER=6,FORE=6,LEG=6;
    private static final float REACH=5.3f;

    /** An arm is told where its hand goes, and the elbow follows. The places belong to the upright chest and move with it. */
    static final class Arm {
        final Vector3f wrist=new Vector3f(),elbow=new Vector3f(),fingers=new Vector3f(),palm=new Vector3f();
        Arm at(double x,double y,double z) { wrist.set((float)x,(float)y,(float)z); return this; }
        /** Where the elbow looks. */
        Arm bent(double x,double y,double z) { elbow.set((float)x,(float)y,(float)z); return this; }
        Arm hand(double fx,double fy,double fz,double px,double py,double pz) {
            fingers.set((float)fx,(float)fy,(float)fz).normalize();
            palm.set((float)px,(float)py,(float)pz);
            palm.fma(-palm.dot(fingers),fingers).normalize();
            return this;
        }
        void set(Arm o) {
            wrist.set(o.wrist);
            elbow.set(o.elbow);
            fingers.set(o.fingers);
            palm.set(o.palm);
        }
        private void to(Arm o,float k) {
            wrist.lerp(o.wrist,k);
            elbow.lerp(o.elbow,k);
            // Two opposite ways would meet in nothing.
            fingers.lerp(o.fingers,k).add(1e-3f,2e-3f,3e-3f).normalize();
            palm.lerp(o.palm,k).add(2e-3f,1e-3f,-3e-3f);
            palm.fma(-palm.dot(fingers),fingers).normalize();
        }
    }
    final Arm right=new Arm(),left=new Arm();
    float lean,twist,roll,headYaw,headPitch,thighR,thighL,kneeR,kneeL,spread=.03f;
    /** How far the lower foot is above the ground. */
    float lift;
    /** For somebody who flies: the turn of the whole body around its hips. */
    final Quaternionf whole=new Quaternionf();

    RasenganPose() { rest(); }
    /** The usual way to stand. */
    RasenganPose rest() {
        lean=twist=roll=headYaw=headPitch=thighR=thighL=kneeR=kneeL=lift=0;
        spread=.03f;
        whole.identity();
        right.at(-6.4,11.8,.6).bent(0,0,-1).hand(0,-1,.05,1,0,0);
        left.at(6.4,11.8,.6).bent(0,0,-1).hand(0,-1,.05,-1,0,0);
        return this;
    }
    RasenganPose legs(double thighR,double kneeR,double thighL,double kneeL) {
        this.thighR=(float)thighR;
        this.kneeR=(float)kneeR;
        this.thighL=(float)thighL;
        this.kneeL=(float)kneeL;
        return this;
    }
    RasenganPose torso(double lean,double twist,double roll) {
        this.lean=(float)lean;
        this.twist=(float)twist;
        this.roll=(float)roll;
        return this;
    }
    RasenganPose head(double yaw,double pitch) {
        headYaw=(float)yaw;
        headPitch=(float)pitch;
        return this;
    }
    RasenganPose set(RasenganPose o) {
        lean=o.lean; twist=o.twist; roll=o.roll; headYaw=o.headYaw; headPitch=o.headPitch; thighR=o.thighR; thighL=o.thighL; kneeR=o.kneeR; kneeL=o.kneeL; spread=o.spread; lift=o.lift;
        whole.set(o.whole);
        right.set(o.right);
        left.set(o.left);
        return this;
    }
    private static float mix(float a,float b,float k) { return a+(b-a)*k; }
    RasenganPose to(RasenganPose o,float k) {
        if (k<=0) return this;
        if (k>=1) return set(o);
        lean=mix(lean,o.lean,k); twist=mix(twist,o.twist,k); roll=mix(roll,o.roll,k); headYaw=mix(headYaw,o.headYaw,k); headPitch=mix(headPitch,o.headPitch,k);
        thighR=mix(thighR,o.thighR,k); thighL=mix(thighL,o.thighL,k); kneeR=mix(kneeR,o.kneeR,k); kneeL=mix(kneeL,o.kneeL,k); spread=mix(spread,o.spread,k); lift=mix(lift,o.lift,k);
        whole.slerp(o.whole,k);
        right.to(o.right,k);
        left.to(o.left,k);
        return this;
    }

    /** The chest of a body that stands there. What belongs to an arm is counted from here. */
    Matrix4f chest(Matrix4f root,Matrix4f out) { return out.set(hips(root)).rotateY(twist).rotateX(lean).rotateZ(roll).translate(0,-12,0); }
    private Matrix4f hips(Matrix4f root) {
        // The lower foot stands on the ground.
        double r=Math.cos(thighR)+Math.cos(thighR-kneeR),l=Math.cos(thighL)+Math.cos(thighL-kneeL);
        return new Matrix4f(root).translate(0,LEG*(float)Math.max(r,l)+lift,0).rotate(whole);
    }
    /** The place, the turn and the size of the player are the root: from sixteenths to blocks, the zero between the feet. */
    void solve(Matrix4f root,boolean slim,Matrix4f[] out,int first) {
        var hips=hips(root);
        var chest=chest(root,new Matrix4f());
        put(out,first+BODY,new Matrix4f(chest).translate(0,24,0));
        put(out,first+HEAD,new Matrix4f(chest).translate(0,24,0).rotateY(headYaw).rotateX(headPitch));
        for (int i=0;i<2;i++) {
            int s=i==0?-1:1;
            float thigh=i==0?thighR:thighL,knee=i==0?kneeR:kneeL;
            var leg=new Matrix4f(hips).translate(1.9f*s,0,0).rotateZ(spread*s).rotateX(-thigh);
            put(out,first+THIGH_R+i,leg);
            put(out,first+SHIN_R+i,new Matrix4f(leg).translate(0,-LEG,0).rotateX(knee));
            var arm=i==0?right:left;
            var shoulder=new Vector3f(s*(slim?5.5f:6),22,0);
            var way=new Vector3f(arm.wrist).sub(shoulder);
            float far=Math.max(way.length(),.5f),bone=Math.max(REACH,far*.5025f);
            way.div(far);
            var hint=new Vector3f(arm.elbow).fma(-arm.elbow.dot(way),way);
            if (hint.lengthSquared()<1e-4f) hint.set(0,0,-1).fma(way.z,way);
            hint.normalize();
            var elbow=new Vector3f(shoulder).fma(far*.5f,way).fma((float)Math.sqrt(Math.max(0,bone*bone-far*far*.25f)),hint);
            var front=new Vector3f(hint).negate();
            put(out,first+UPPER_R+i,bone(chest,shoulder,elbow,UPPER,front));
            put(out,first+FORE_R+i,bone(chest,elbow,arm.wrist,FORE,front));
            // The right palm looks along its own +x, the left one along -x.
            var x=new Vector3f(arm.palm).mul(-s);
            var z=x.cross(arm.fingers,new Vector3f());
            put(out,first+HAND_R+i,new Matrix4f(chest).mul(new Matrix4f(x.x,x.y,x.z,0,arm.fingers.x,arm.fingers.y,arm.fingers.z,0,z.x,z.y,z.z,0,arm.wrist.x,arm.wrist.y,arm.wrist.z,1)));
        }
    }
    /**
     * An arm of the first player out of their own eyes, 0 for the right one: straight as the arm of the game, from a shoulder below the corner of the
     * picture to that place, or so far before it. An arm that hangs on the body would show the inside of its sleeve there.
     */
    static void own(Matrix4f[] out,int i,Vector3f eye,Vector3f right,Vector3f up,Vector3f place,float before) {
        int s=i==0?1:-1;
        float thick=.85f*PIXEL;
        var from=new Vector3f(eye).fma(.44f*s,right).fma(-.64f,up).fma(.10f,up.cross(right,new Vector3f()));
        var y=new Vector3f(from).sub(place);
        float far=Math.max(y.length()-before,FORE*thick+.05f);
        y.normalize();
        // One sees its upper side, and a little of the inner one.
        var x=y.cross(new Vector3f(up).fma(-.45f*s,right),new Vector3f()).normalize();
        var z=x.cross(y,new Vector3f());
        var elbow=new Vector3f(from).fma(FORE*thick-far,y);
        put(out,UPPER_R+i,straight(x,y,z,thick,(far-FORE*thick)/UPPER,from));
        put(out,FORE_R+i,straight(x,y,z,thick,thick,elbow));
    }
    private static Matrix4f straight(Vector3f x,Vector3f y,Vector3f z,float thick,float s,Vector3f at) {
        return new Matrix4f(x.x*thick,x.y*thick,x.z*thick,0,y.x*s,y.y*s,y.z*s,0,z.x*thick,z.y*thick,z.z*thick,0,at.x,at.y,at.z,1);
    }
    private static void put(Matrix4f[] out,int i,Matrix4f m) {
        if (out[i]==null) out[i]=m;
        else out[i].set(m);
    }
    /** A bone from here to there. Its model hangs down from its joint, and this is how long it is. */
    private static Matrix4f bone(Matrix4f root,Vector3f from,Vector3f to,float length,Vector3f front) {
        var y=new Vector3f(from).sub(to);
        float real=Math.max(y.length(),.01f);
        y.div(real);
        var x=y.cross(front,new Vector3f()).normalize();
        var z=x.cross(y,new Vector3f());
        float s=real/length;
        return new Matrix4f(root).mul(new Matrix4f(x.x,x.y,x.z,0,y.x*s,y.y*s,y.z*s,0,z.x,z.y,z.z,0,from.x,from.y,from.z,1));
    }
}
