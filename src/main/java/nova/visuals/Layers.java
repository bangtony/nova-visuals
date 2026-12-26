package nova.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;

/**
 * Finds faces of a finished scene that lie on each other, look the same way and have different colors, and moves the later one out a
 * little. Without that the graphics card shows now the one and now the other as soon as the camera moves, which flickers.
 */
final class Layers {
    private static final float APART=.0025f;
    private record Face(int quad,float a0,float b0,float a1,float b1) {}
    private Layers() {}

    /** The place is in the first three numbers of a vertex, the picture in the next two, then the tint and the light. */
    static void part(int[] data,int quads,int vertex) {
        var planes=new HashMap<Long,ArrayList<Face>>();
        float[] low=new float[3],high=new float[3];
        for (int q=0;q<quads;q++) {
            int from=q*4*vertex;
            for (int i=0;i<3;i++) {
                low[i]=Float.MAX_VALUE;
                high[i]=-Float.MAX_VALUE;
                for (int k=0;k<4;k++) {
                    float v=Float.intBitsToFloat(data[from+k*vertex+i]);
                    low[i]=Math.min(low[i],v);
                    high[i]=Math.max(high[i],v);
                }
            }
            int axis=high[0]-low[0]<1e-5f?0:high[1]-low[1]<1e-5f?1:high[2]-low[2]<1e-5f?2:-1;
            if (axis<0) continue;
            int a=(axis+1)%3,b=(axis+2)%3;
            if ((high[a]-low[a])*(high[b]-low[b])<1e-5f) continue;
            // Things that travel are all built around 0, so only the same thing counts.
            long key=((long)Math.round(low[axis]*2000)<<8|axis<<1|(out(data,from,vertex,a,b)?1:0))*31+(vertex>7?data[from+7]&0xff0000ffL:0)*1_000_003L;
            planes.computeIfAbsent(key,k->new ArrayList<>()).add(new Face(q,low[a],low[b],high[a],high[b]));
        }
        var rank=new int[quads];
        for (var plane:planes.values()) {
            if (plane.size()<2) continue;
            plane.sort(Comparator.comparingDouble(Face::a0));
            for (int i=0;i<plane.size();i++) for (int k=i+1;k<plane.size();k++) {
                var f=plane.get(i);
                var g=plane.get(k);
                if (g.a0>f.a1-.004f) break;
                if (Math.min(f.b1,g.b1)-Math.max(f.b0,g.b0)<.004f || same(data,f.quad*4*vertex,g.quad*4*vertex)) continue;
                int later=Math.max(f.quad,g.quad),first=Math.min(f.quad,g.quad);
                rank[later]=Math.min(6,Math.max(rank[later],rank[first]+1));
            }
        }
        for (int q=0;q<quads;q++) {
            if (rank[q]==0) continue;
            int from=q*4*vertex;
            for (int axis=0;axis<3;axis++) {
                float v=Float.intBitsToFloat(data[from+axis]);
                boolean flat=true;
                for (int k=1;k<4;k++) flat&=Math.abs(Float.intBitsToFloat(data[from+k*vertex+axis])-v)<1e-5f;
                if (!flat) continue;
                v+=(out(data,from,vertex,(axis+1)%3,(axis+2)%3)?1:-1)*APART*rank[q];
                for (int k=0;k<4;k++) data[from+k*vertex+axis]=Float.floatToRawIntBits(v);
                break;
            }
        }
    }
    /** Whether the face looks along its axis or against it. */
    private static boolean out(int[] d,int from,int n,int a,int b) {
        float a0=Float.intBitsToFloat(d[from+a]),b0=Float.intBitsToFloat(d[from+b]),a1=Float.intBitsToFloat(d[from+n+a]),b1=Float.intBitsToFloat(d[from+n+b]),
                a2=Float.intBitsToFloat(d[from+2*n+a]),b2=Float.intBitsToFloat(d[from+2*n+b]);
        return (a1-a0)*(b2-b0)-(b1-b0)*(a2-a0)>0;
    }
    /** Nobody sees which of them is in front. */
    private static boolean same(int[] d,int f,int g) {
        if (Math.abs(Float.intBitsToFloat(d[f+3])-Float.intBitsToFloat(d[g+3]))>.012f || Math.abs(Float.intBitsToFloat(d[f+4])-Float.intBitsToFloat(d[g+4]))>.012f) return false;
        for (int s=0;s<24;s+=8) if (Math.abs((d[f+5]>>s&255)*(d[f+6]>>s&255)-(d[g+5]>>s&255)*(d[g+6]>>s&255))>1300) return false;
        return true;
    }
}