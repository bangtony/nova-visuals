package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Only the sprint transitions. Run against the client JOML version. */
public final class KnifeSprintTest {
    private static final float EPS=1e-5f;
    private static final long START=1_000_000_000L;

    private static Matrix4f render(KnifeMotion motion,float side,boolean slim) {
        Matrix4f model=new Matrix4f();
        Matrix4f hand=motion.pose(model,0,side,slim,KnifeMotion.duration(0),0,0,0);
        Matrix4f inverse=new Matrix4f(hand).translate(-side*.3125f,.125f,0).rotateZ(side*.1f).invert();
        Vector3f ring=new Vector3f(.053f,.005f,0).mulPosition(model).mulPosition(inverse);
        assert Math.abs(ring.x+side*(slim?.13125f:.1875f))<.001f && Math.abs(ring.y-.59f)<.002f
                && Math.abs(ring.z-.09f)<.002f : "Ring slipped "+ring;
        Vector3f tip=new Vector3f(-.109f,.0826f,0).mulPosition(model);
        assert tip.z<-.18f : "Near-plane clipping";
        return model;
    }

    public static void main(String[] args) {
        for (boolean slim:new boolean[]{false,true}) {
            KnifeMotion m=new KnifeMotion();
            Matrix4f rest=render(m,1,slim);
            double lift=0,stop=0;
            float last=0;
            for (int ms=0; ms<=3550; ms++) {
                boolean run=ms<2950;
                m.ringSprint.update(run,false,START+ms*1_000_000L);
                Matrix4f blade=render(m,1,slim);
                assert render(m,-1,slim).scaleLocal(-1,1,1).equals(blade,EPS) : "Mirror "+ms;
                double delta=Math.IEEEremainder(m.ringSprint.spin()-last,2*Math.PI);
                assert Math.abs(delta)<.065 : "Spin jump at "+ms;
                if (run) lift+=delta; else stop+=delta;
                last=m.ringSprint.spin();
                if (ms>550 && run) {
                    Vector3f ring=new Vector3f(.053f,.005f,0).mulPosition(blade);
                    Vector3f tip=new Vector3f(-.109f,.0826f,0).mulPosition(blade);
                    assert ring.x>.39f && ring.y>-.06f && tip.y<ring.y && tip.x/-tip.z<ring.x/-ring.z-.28f;
                }
                if (ms>3420) assert blade.equals(rest,EPS) : "Did not settle";
            }
            assert lift>11.5 && lift<12 && stop< -5.2 && stop> -5.7 : "Wrong turns "+lift+" "+stop;
            for (int hz:new int[]{24,60,144,240}) {
                KnifeMotion other=new KnifeMotion();
                for(int i=0;i<=3*hz;i++) {
                    long t=START+i*1_000_000_000L/hz;
                    other.ringSprint.update(i<2*hz,false,t);
                    if (i%(hz/4)!=0) continue;
                    KnifeMotion reference=new KnifeMotion();
                    reference.ringSprint.update(true,false,START);
                    if (i>=2*hz) {
                        reference.ringSprint.update(true,false,START*3);
                        reference.ringSprint.update(false,false,START*3);
                    }
                    reference.ringSprint.update(i<2*hz,false,t);
                    assert render(reference,1,slim).equals(render(other,1,slim),EPS) : "FPS dependence at "+hz;
                }
            }
            for (int ms:new int[]{10,125,165,330,430,580}) {
                m.ringSprint.reset();
                m.ringSprint.update(true,false,START);
                long t=START+ms*1_000_000L;
                m.ringSprint.update(true,false,t);
                Matrix4f before=render(m,1,slim);
                m.ringSprint.update(false,false,t);
                assert render(m,1,slim).equals(before,EPS) : "Pop on stop";
                m.ringSprint.update(false,false,t+60_000_000L);
                before=render(m,1,slim);
                m.ringSprint.update(true,false,t+60_000_000L);
                assert render(m,1,slim).equals(before,EPS) : "Pop on re-entry";
            }
        }
        System.out.println("Sprint OK - lift, carry, return, tap/restart, grip, mirror, 24/60/144/240 Hz");
    }
}
