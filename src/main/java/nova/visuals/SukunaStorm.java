package nova.visuals;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * All cuts of one Domain Expansion, thought out before it begins. As in a drawn film one pattern stands for a fifteenth of a second and then gives
 * way to another one. The heavy ones fall together with the blows in the recording. Places are blocks as in SukunaScene.
 */
final class SukunaStorm {
    /** See sukuna_cut.fsh. */
    private static final int LINE=0,BEAM=1,BENT=2,BRUSH=3,BLOOD=4,SCAR=5;
    /** So many fit into one picture. */
    static final int MOST=56;
    private static final double BEAT=1/15.;
    /** The loud moments of the recording. */
    private static final double[] BLOWS={.12,.41,.86,1.22,1.62,2.14,2.52,3.05,3.42,3.88,4.18,4.42};

    private record Cut(double born,double life,int kind,float luck,Vector3f at,Vector3f half,float width,float light) {}
    private final List<Cut> all=new ArrayList<>();
    private final double[] blows;
    private final SukunaScene scene;
    private final Random dice;
    private int first;

    SukunaStorm(SukunaScene scene,SukunaCut cut,Matrix4f victim,long seed) {
        this.scene=scene;
        dice=new Random(seed);
        double length=scene.calm-scene.storm;
        blows=java.util.Arrays.stream(BLOWS).filter(b->b<length-.05).map(b->b+scene.storm).toArray();
        var middle=victim.transformPosition(new Vector3f(0,17,0));
        for (int beat=0;scene.storm+beat*BEAT<scene.calm-.05;beat++) {
            double t=scene.storm+beat*BEAT,far=(t-scene.storm)/length;
            // It begins with single ones and gets thicker and thicker.
            int many=t<scene.storm+.35?(beat&1):1+(int)((1.9+4.0*far)*(.6+.8*dice.nextDouble()));
            int kind=pick();
            float turn=angle();
            for (int i=0;i<many;i++) {
                // The ones of one pattern belong together: nearly the same way, side by side.
                if (dice.nextFloat()<.35f) turn=angle();
                add(t+.012*i,.17+.12*dice.nextDouble(),kind,middle,3.6f,turn+.22f*(dice.nextFloat()-.5f),3+7*dice.nextFloat(),1);
            }
        }
        for (int i=0;i<blows.length;i++) {
            // Heavy ones go right through the victim.
            float turn=angle();
            add(blows[i],.34,i%3==2?BENT:BEAM,middle,.5f,turn,9,1.9f);
            add(blows[i]+.02,.24,LINE,middle,.8f,turn+.5f+.8f*dice.nextFloat(),8,1.4f);
            add(blows[i]+.03,.30,BRUSH,middle,1.0f,turn-.6f,4,1.5f);
            float way=dice.nextFloat()*(float)Math.PI;
            var at=new Vector3f(middle.x+4*(dice.nextFloat()-.5f),.008f,middle.z+4*(dice.nextFloat()-.5f));
            all.add(new Cut(blows[i],1.5,SCAR,dice.nextFloat(),at,new Vector3f((float)Math.sin(way),0,(float)Math.cos(way)).mul(2+3*dice.nextFloat()),.028f,.95f));
        }
        // The one that ends it: a single long line through everything.
        all.add(new Cut(scene.calm-.16,.42,LINE,.3f,new Vector3f(middle),new Vector3f(scene.side).mul(16).add(0,2.6f,0),.030f,1.1f));
        // Blood out of the long cuts, when the body opens.
        for (int i=0;i<SukunaCut.LONG;i++) {
            float nx=cut.planes[4*i],ny=cut.planes[4*i+1],d=cut.planes[4*i+3];
            var top=victim.transformPosition(new Vector3f((d-ny*(i==2 || i==3?33:25))/nx,i==2 || i==3?33:25,1.5f));
            var low=victim.transformPosition(new Vector3f((d-ny*2)/nx,2,1.5f));
            var half=new Vector3f(top).sub(low).mul(.60f);
            var at=new Vector3f(top).add(low).mul(.5f);
            all.add(new Cut(scene.burst+.012*i,.55+.10*dice.nextDouble(),BLOOD,dice.nextFloat(),at,half,.040f+.018f*dice.nextFloat(),1));
            // And torn away to the sides.
            float lean=(i-2.5f)*.16f;
            all.add(new Cut(scene.burst+.03+.02*dice.nextDouble(),.42,BLOOD,dice.nextFloat(),new Vector3f(at).fma(-.10f*(i-2.5f),scene.side).add(0,.15f,0),
                    new Vector3f(half).mul(.75f).fma(-lean,scene.side),.030f,.9f));
        }
        all.sort(Comparator.comparingDouble(Cut::born));
    }
    private int pick() {
        float k=dice.nextFloat();
        return k<.50f?LINE:k<.66f?BEAM:k<.80f?BENT:BRUSH;
    }
    private float angle() { return (dice.nextFloat()-.5f)*2.9f; }
    /** The angle is the one that the camera sees, from the ground up. */
    private void add(double born,double life,int kind,Vector3f middle,float room,float angle,float half,float heavy) {
        var at=new Vector3f(middle).fma(room*2*(dice.nextFloat()-.5f),scene.side).fma(room*1.5f*(dice.nextFloat()-.42f),scene.way).add(0,room*1.1f*(dice.nextFloat()-.42f),0);
        float turned=.9f*(dice.nextFloat()-.5f);
        var across=new Vector3f(scene.side).mul((float)Math.cos(turned)).fma((float)Math.sin(turned),scene.way);
        var way=across.mul((float)Math.cos(angle)).add(0,(float)Math.sin(angle),0);
        float width=switch (kind) {
            case LINE -> .010f+.016f*dice.nextFloat();
            case BEAM -> .038f+.045f*dice.nextFloat()*dice.nextFloat();
            case BENT -> .026f+.020f*dice.nextFloat();
            default -> .060f+.055f*dice.nextFloat();
        };
        if (kind==BRUSH) half*=.55f;
        all.add(new Cut(born,life,kind,dice.nextFloat()*.98f,at,way.mul(half),width*heavy,.80f+.20f*dice.nextFloat()));
    }

    /** How much the last heavy cut still shakes everything. */
    float shaken(double t) {
        double s=0;
        for (double blow:blows) if (t>=blow && t<blow+.6) s=Math.max(s,Math.exp(-(t-blow)*8));
        return (float)s;
    }
    /** Three times the whole picture turns over for a moment, never more often than about once in a second. */
    float flash(double t) {
        double s=0;
        for (int i=2;i<blows.length;i+=4) if (t>=blows[i] && t<blows[i]+.12) s=Math.max(s,1-(t-blows[i])/.12);
        return (float)Math.sqrt(s);
    }
    double[] blows() { return blows; }
    /** Writes what is there now, three rows for each, and returns how many. The clock only runs forwards. */
    int write(double t,ByteBuffer out) {
        while (first<all.size() && all.get(first).born+2<t) first++;
        int count=0;
        for (int i=first;i<all.size() && count<MOST;i++) {
            var cut=all.get(i);
            if (cut.born>t) break;
            double age=(t-cut.born)/cut.life;
            if (age>=1) continue;
            out.putFloat(cut.at.x).putFloat(cut.at.y).putFloat(cut.at.z).putFloat(cut.kind+cut.luck);
            out.putFloat(cut.half.x).putFloat(cut.half.y).putFloat(cut.half.z).putFloat(cut.width);
            out.putFloat((float)age).putFloat(cut.light).putFloat(0).putFloat(cut.kind==SCAR?1:0);
            count++;
        }
        return count;
    }
}
