package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Sample the same poses as the first person renderer without starting a world. */
public final class KnifeMotionTest {
    private static final float EPS=1e-5f;
    private static final float TIME=3.5f;

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        for (int style=0;style<3;style++) for (boolean slim:new boolean[]{true,false}) {
            KnifeMotion right=new KnifeMotion(),left=new KnifeMotion();
            Matrix4f blade=new Matrix4f(),other=new Matrix4f();
            Matrix4f grip=new Matrix4f(right.pose(blade,style,1,slim,0,0,0,TIME));
            Matrix4f rest=new Matrix4f(blade),support=new Matrix4f(right.support);
            float duration=KnifeMotion.duration(style);
            for(int i=0;i<=720;i++) {
                float t=i*duration/720;
                Matrix4f arm=right.pose(blade.identity(),style,1,slim,t,0,0,TIME);
                Matrix4f mirror=left.pose(other.identity(),style,-1,slim,t,0,0,TIME);
                check(other.scaleLocal(-1,1,1).equals(blade,EPS),"Blade mirror");
                check(mirror.scaleLocal(-1,1,1).scale(-1,1,1).equals(arm,EPS),"Arm mirror");
                if (style==0) {
                    // Undo the player's native shoulder transform to measure the
                    // ring in hand coordinates, including during the close-up.
                    Matrix4f local=new Matrix4f(arm).translate(-.3125f,.125f,0).rotateZ(.1f).invert();
                    Vector3f p=new Vector3f(.053f,.005f,0).mulPosition(blade).mulPosition(local);
                    check(Math.abs(p.x+(slim?.125f:.1875f))<.016f && p.y>.5f && p.y<.65f
                            && Math.abs(p.z)<.13f,"Ring detached at "+t);
                }
                if (i==720) {
                    check(blade.equals(rest,EPS) && arm.equals(grip,EPS)
                            && support.equals(right.support,EPS),"End pose must match idle");
                }
                // An attack must take over completely regardless of when F was pressed.
                right.pose(blade.identity(),style,1,slim,t,0,.4f,TIME);
                left.pose(other.identity(),style,1,slim,duration,0,.4f,TIME);
                check(blade.equals(other,EPS),"Inspection still influences attack");
            }
        }
        KnifeMotion model=new KnifeMotion();
        float idle=KnifeMotion.duration(0);
        Matrix4f blade=new Matrix4f();
        model.pose(blade,0,1,false,idle,0,0,TIME);
        Matrix4f base=new Matrix4f(blade);
        model.movement(0,0,.1f,0);
        model.pose(blade.identity(),0,1,false,idle,0,0,TIME);
        check(!blade.equals(base,EPS),"Missing draw spin");
        model.movement(1,0,1,0);
        model.ringSprint.update(true,false,1L);
        model.ringSprint.update(true,false,650_000_001L);
        model.pose(blade.identity(),0,1,false,idle,0,0,TIME);
        check(blade.m30()>base.m30()+.15f && blade.m31()>base.m31()+.2f,"Missing sprint carry");
        model.ringSprint.reset();
        Matrix4f[] strikes=new Matrix4f[3];
        for(int j=0;j<3;j++) {
            model.movement(0,0,1,j);
            model.pose(blade.identity(),0,1,false,idle,0,.46f,TIME);
            for(int i=0;i<j;i++)check(!blade.equals(strikes[i],.01f),"Duplicate attack");
            strikes[j]=new Matrix4f(blade);
            model.pose(blade.identity(),0,1,false,idle,0,1,TIME);
            check(blade.equals(base,EPS),"Attack does not finish in grip");
        }
        check(KnifeMotion.angle(0,.35f)>6 && Math.abs(KnifeMotion.angle(0,1.3f))<EPS,"Alternating flicks");
        System.out.println("Hands poses OK: both arms and skins, ring, interruption, sprint, draw and combo");
    }
}
