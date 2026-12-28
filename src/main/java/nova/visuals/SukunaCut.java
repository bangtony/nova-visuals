package nova.visuals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The victim of a Domain Expansion, cut into pieces. Long cuts from the head to the feet make strips, and three slanting ones go across all of
 * them. Every box of the model is really cut, so each piece has the picture of its part outside and flesh inside. Worked out by a worker, and
 * then the pieces move by simple numbers. Places are sixteenths of a block from the feet of the victim, which looks along +z.
 */
final class SukunaCut {
    static final int LONG=6,ACROSS=3,STRIPS=LONG+1,BANDS=ACROSS+1,PIECES=STRIPS*BANDS;
    /** The kinds of a side, see sukuna_body.fsh. */
    private static final int BODY=1,ARMOR=3,FLESH=4;
    private static final float PIXEL=ExecutionFlight.PIXEL;

    /** Four corners for every side: place, place in the picture, normal, and the piece and 64 times the kind. */
    float[] data=new float[9*4*1600];
    private int at;
    int quads;
    /** Where the body and each piece of armor begin. */
    final int[] first=new int[6];
    /** A normal and how far the cut lies from the feet. First the long ones from the right to the left, then the others from the top. */
    final float[] planes=new float[4*(LONG+ACROSS)];
    /** The box around each piece. Its size is below 0 where there is none. */
    private final Vector3f[] low=new Vector3f[PIECES],high=new Vector3f[PIECES];

    SukunaCut(boolean slim,boolean[] armor,int firstPart,long seed) {
        var dice=new Random(seed);
        float[] along={-5.7f,-3.5f,-1.25f,1.15f,3.4f,5.8f};
        for (int i=0;i<LONG;i++) {
            // It leans a little, so it is given by its place at the hips.
            float lean=(.035f+.05f*dice.nextFloat())*((i&1)==0?1:-1),deep=.10f*(dice.nextFloat()-.5f);
            plane(i,new Vector3f(1,lean,deep).normalize(),new Vector3f(along[i]+.5f*(dice.nextFloat()-.5f),14,0));
        }
        float[] height={24.9f,17.2f,8.6f};
        for (int i=0;i<ACROSS;i++) {
            float lean=(.30f+.12f*dice.nextFloat())*((i&1)==0?1:-1);
            plane(LONG+i,new Vector3f(lean,-1,.18f*(dice.nextFloat()-.5f)).normalize(),new Vector3f(0,height[i]+.6f*(dice.nextFloat()-.5f),0));
        }
        for (int i=0;i<PIECES;i++) {
            low[i]=new Vector3f(1e6f);
            high[i]=new Vector3f(-1e6f);
        }
        var pose=new Matrix4f[6];
        for (int i=0;i<6;i++) pose[i]=stands(i);
        for (int outer=0;outer<2;outer++) for (int part=0;part<6;part++) cut(BodyBox.limb(part,outer==1,slim,-1),part,pose[part],outer==0,BODY,firstPart);
        for (int slot=0;slot<4;slot++) {
            first[slot+1]=quads;
            if (armor[slot]) for (int part=0;part<6;part++) if (BodyBox.covers(slot,part)) cut(BodyBox.limb(part,false,false,slot),part,pose[part],false,ARMOR,firstPart);
        }
        first[5]=quads;
        data=Arrays.copyOf(data,at);
    }
    private void plane(int i,Vector3f normal,Vector3f through) {
        planes[4*i]=normal.x;
        planes[4*i+1]=normal.y;
        planes[4*i+2]=normal.z;
        planes[4*i+3]=normal.dot(through);
    }
    /** How it stands there and cannot move: the arms a little away from the body, the head up. */
    private static Matrix4f stands(int part) {
        var j=ExecutionScene.JOINTS[part];
        var m=new Matrix4f().translate(j[0],j[1],j[2]);
        switch (part) {
            case 0 -> m.rotateX(-.10f);
            case 2 -> m.rotateZ(-.16f).rotateX(.10f);
            case 3 -> m.rotateZ(.16f).rotateX(-.06f);
            case 4 -> m.rotateZ(-.045f);
            case 5 -> m.rotateZ(.045f);
            default -> {}
        }
        return m.translate(-j[0],-j[1],-j[2]);
    }

    // ---- Cutting ----
    /** A flat side: five numbers for each corner. */
    private record Side(float[] corners,Vector3f normal,boolean inside) { int size() { return corners.length/5; } }
    private void cut(BodyBox box,int part,Matrix4f pose,boolean full,int kind,int firstPart) {
        var whole=new ArrayList<Side>();
        var corner=new float[BodyBox.NUMBERS];
        var p=new Vector3f();
        for (int face=0;face<BodyBox.FACES;face++) {
            var out=new float[20];
            var normal=new Vector3f();
            for (int c=0;c<4;c++) {
                box.corner(face,c,0,1,corner);
                pose.transformPosition(p.set(corner[0],corner[1],corner[2]));
                out[5*c]=p.x;
                out[5*c+1]=p.y;
                out[5*c+2]=p.z;
                out[5*c+3]=corner[3];
                out[5*c+4]=corner[4];
                normal.set(corner[5],corner[6],corner[7]);
            }
            whole.add(new Side(out,pose.transformDirection(normal).normalize(),false));
        }
        var back=new Matrix4f(pose).invert();
        for (int strip=0;strip<STRIPS;strip++) {
            var one=between(whole,strip-1,strip,0,LONG,full);
            if (one.isEmpty()) continue;
            for (int band=0;band<BANDS;band++) {
                int piece=strip*BANDS+band;
                for (var side:between(one,LONG+band-1,LONG+band,LONG,LONG+ACROSS,full)) write(side,piece,firstPart,kind,box,back);
            }
        }
    }
    /** What lies between these two cuts. */
    private List<Side> between(List<Side> sides,int from,int to,int first,int end,boolean full) {
        if (from>=first) sides=half(sides,from,1,full);
        if (to<end) sides=half(sides,to,-1,full);
        return sides;
    }
    /** Keeps one side of a cut and closes the hole, when the inside belongs to it. */
    private List<Side> half(List<Side> sides,int plane,int way,boolean full) {
        float a=way*planes[4*plane],b=way*planes[4*plane+1],c=way*planes[4*plane+2],d=way*planes[4*plane+3];
        var out=new ArrayList<Side>();
        var edge=new ArrayList<Vector3f>();
        for (var side:sides) {
            int n=side.size(),count=0;
            var kept=new float[5*(n+2)];
            for (int i=0;i<n;i++) {
                int p=5*i,q=5*((i+1)%n);
                var v=side.corners;
                float here=a*v[p]+b*v[p+1]+c*v[p+2]-d,next=a*v[q]+b*v[q+1]+c*v[q+2]-d;
                if (here>=0) {
                    System.arraycopy(v,p,kept,5*count++,5);
                }
                if (here>=0!=next>=0) {
                    float k=here/(here-next);
                    for (int j=0;j<5;j++) kept[5*count+j]=v[p+j]+(v[q+j]-v[p+j])*k;
                    edge.add(new Vector3f(kept[5*count],kept[5*count+1],kept[5*count+2]));
                    count++;
                }
            }
            if (count>2) out.add(new Side(Arrays.copyOf(kept,5*count),side.normal,side.inside));
        }
        if (full && edge.size()>2) {
            var middle=new Vector3f();
            for (var p:edge) middle.add(p);
            middle.div(edge.size());
            var normal=new Vector3f(-a,-b,-c);
            var right=normal.cross(Math.abs(normal.y)>.7f?new Vector3f(0,0,1):new Vector3f(0,1,0),new Vector3f()).normalize();
            var up=right.cross(normal,new Vector3f());
            edge.sort(java.util.Comparator.comparingDouble(p->Math.atan2((p.x-middle.x)*up.x+(p.y-middle.y)*up.y+(p.z-middle.z)*up.z,(p.x-middle.x)*right.x+(p.y-middle.y)*right.y+(p.z-middle.z)*right.z)));
            var corners=new float[5*edge.size()];
            for (int i=0;i<edge.size();i++) {
                corners[5*i]=edge.get(i).x;
                corners[5*i+1]=edge.get(i).y;
                corners[5*i+2]=edge.get(i).z;
            }
            out.add(new Side(corners,normal,true));
        }
        return out;
    }
    private void write(Side side,int piece,int firstPart,int kind,BodyBox box,Matrix4f back) {
        int n=side.size();
        var p=new Vector3f();
        // Around the first corner. The last square may have two corners in one place.
        for (int i=1;i<n-1;i+=2) for (int c:new int[]{0,i,i+1,Math.min(i+2,n-1)}) {
            if (at+9>data.length) data=Arrays.copyOf(data,data.length*2);
            float x=side.corners[5*c],y=side.corners[5*c+1],z=side.corners[5*c+2];
            data[at++]=x;
            data[at++]=y;
            data[at++]=z;
            if (side.inside) {
                // How far from the middle of the limb, for the bone and the skin.
                back.transformPosition(p.set(x,y,z));
                data[at++]=(p.x-box.x())/box.hx();
                data[at++]=(p.z-box.z())/box.hz();
            } else {
                data[at++]=side.corners[5*c+3];
                data[at++]=side.corners[5*c+4];
            }
            data[at++]=side.normal.x;
            data[at++]=side.normal.y;
            data[at++]=side.normal.z;
            data[at++]=firstPart+piece+64*(side.inside?FLESH:kind);
            low[piece].min(p.set(x,y,z));
            high[piece].max(p);
        }
        quads+=(n-1)/2;
    }

    // ---- How they move ----
    /** One victim that falls apart. Its clock only runs forwards. */
    final class Fall {
        private final Matrix4f feet;
        private final float floor;
        private final double apart;
        private final Vector3f[] place=new Vector3f[PIECES],speed=new Vector3f[PIECES],spin=new Vector3f[PIECES];
        private final Quaternionf[] turn=new Quaternionf[PIECES];
        private final float[] loose=new float[STRIPS];
        private final boolean[] down=new boolean[PIECES];
        private final Random dice;
        private double time;
        private boolean flies;
        /** What has touched the ground since the last look: the place and how hard. */
        final List<float[]> hits=new ArrayList<>();
        /** The feet lead from the model to the scene. The pieces are free after this many seconds, and the floor is as high as this. */
        Fall(Matrix4f feet,double apart,float floor,long seed) {
            this.feet=new Matrix4f(feet);
            this.apart=apart;
            this.floor=floor;
            dice=new Random(seed);
            for (int i=0;i<STRIPS;i++) loose[i]=dice.nextFloat()-.5f;
        }
        /** The strips open like a flower: the outer ones lean out the most, the one in the middle stays. */
        private void opened(int strip,double t,Matrix4f out) {
            float e=(float)(1-Math.exp(-Math.max(t,0)*7.5)),out1=(strip-LONG*.5f)/(LONG*.5f);
            out.set(feet).translate(out1*4.4f*e,0,loose[strip]*3.2f*e).translate(out1*3.4f,0,0)
                    .rotateZ(-out1*.42f*e).rotateX(loose[strip]*.26f*e).translate(-out1*3.4f,0,0);
        }
        /** The seconds are counted from the burst. The matrices lead from the model to the scene, null where there is no piece. */
        void at(double t,Matrix4f[] out,int from) {
            if (t>=apart) {
                if (!flies) release();
                while (time<t-apart) step(1/120f);
            }
            for (int i=0;i<PIECES;i++) {
                if (high[i].x<low[i].x) {
                    out[from+i]=null;
                    continue;
                }
                var m=out[from+i]==null?out[from+i]=new Matrix4f():out[from+i];
                if (!flies) opened(i/BANDS,t,m);
                else m.translation(place[i]).rotate(turn[i]).scale(PIXEL).translate(-(low[i].x+high[i].x)*.5f,-(low[i].y+high[i].y)*.5f,-(low[i].z+high[i].z)*.5f);
            }
        }
        /** The middle of a piece and half of its size, once it is free. */
        boolean lies(int i,org.joml.Vector4f out) {
            if (!flies || place[i]==null) return false;
            out.set(place[i],PIXEL*.5f*Math.max(high[i].x-low[i].x,Math.max(high[i].y-low[i].y,high[i].z-low[i].z)));
            return true;
        }
        private void release() {
            flies=true;
            Matrix4f now=new Matrix4f(),before=new Matrix4f();
            for (int i=0;i<PIECES;i++) {
                if (high[i].x<low[i].x) continue;
                int strip=i/BANDS,band=i%BANDS;
                var middle=new Vector3f(low[i]).add(high[i]).mul(.5f);
                opened(strip,apart,now);
                opened(strip,apart-.01,before);
                place[i]=now.transformPosition(new Vector3f(middle));
                // The matrix has the size of the model in it. Without taking it out the piece would shrink here.
                turn[i]=now.getUnnormalizedRotation(new Quaternionf()).normalize();
                float side=(strip-LONG*.5f)/(LONG*.5f),up=1-band/(float)ACROSS;
                // The upper ones slide off along the slanting cuts.
                var push=feet.transformDirection(new Vector3f(side*1.5f+((band&1)==0?1:-1)*(.35f+.5f*dice.nextFloat()),0,1.3f*(dice.nextFloat()-.45f)).mul(1/PIXEL));
                speed[i]=new Vector3f(place[i]).sub(before.transformPosition(middle)).mul(100).add(push).add(0,.5f+1.9f*up+.7f*dice.nextFloat(),0);
                spin[i]=new Vector3f(dice.nextFloat()-.5f,dice.nextFloat()-.5f,dice.nextFloat()-.5f).mul(5.5f).add(feet.transformDirection(new Vector3f(0,0,-side*1.8f).mul(1/PIXEL)));
            }
        }
        private final Vector3f axis=new Vector3f();
        private final Quaternionf more=new Quaternionf();
        private void step(float dt) {
            time+=dt;
            for (int i=0;i<PIECES;i++) {
                if (place[i]==null) continue;
                speed[i].y-=8.5f*dt;
                place[i].fma(dt,speed[i]);
                float fast=spin[i].length();
                if (fast>1e-3f) turn[i].premul(more.rotationAxis(fast*dt,axis.set(spin[i]).div(fast)));
                // The lowest corner of its box.
                float hx=(high[i].x-low[i].x)*.5f*PIXEL,hy=(high[i].y-low[i].y)*.5f*PIXEL,hz=(high[i].z-low[i].z)*.5f*PIXEL,below=0;
                below+=Math.abs(turn[i].transform(axis.set(hx,0,0)).y);
                below+=Math.abs(turn[i].transform(axis.set(0,hy,0)).y);
                below+=Math.abs(turn[i].transform(axis.set(0,0,hz)).y);
                float under=floor+below*.86f-place[i].y;
                if (under<=0) continue;
                place[i].y+=under;
                if (speed[i].y<0) {
                    float hard=-speed[i].y;
                    if (!down[i] || hard>1.6f) hits.add(new float[]{place[i].x,place[i].z,hard});
                    down[i]=true;
                    speed[i].y=hard>1?.18f*hard:0;
                }
                float rub=(float)Math.exp(-dt*9);
                speed[i].x*=rub;
                speed[i].z*=rub;
                spin[i].mul((float)Math.exp(-dt*7));
                // It comes to lie on its broad side.
                var flat=hx<hz?axis.set(1,0,0):axis.set(0,0,1);
                turn[i].transform(flat);
                if (flat.y<0) flat.negate();
                float x=-flat.z,z=flat.x,sine=(float)Math.hypot(x,z);
                if (sine>1e-3f) turn[i].premul(more.rotationAxis(Math.min(sine,1)*dt*5.5f,x/sine,0,z/sine));
                turn[i].normalize();
            }
        }
    }
}
