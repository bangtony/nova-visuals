package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import org.joml.FrustumIntersection;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * The blocks of a scene in parts, so that nothing is drawn that the camera does not see: what lies beside the picture is left out, and the rest
 * goes from the closest to the furthest, so that the graphics card drops what is behind something before it asks for its light. The picture
 * stays the same.
 */
final class SceneParts {
    private static final int VERTEX=SceneMesh.VERTEX;
    /** As large is the room of one part, and so many quads it has at least. */
    private static final float ROOM=3.2f;
    /** The first quad of each part and how many there are, its box, and the way it looks: 0 to 5, or 6 when it has several. Below 0 it moves and is always there. */
    private final int[] first,count,side;
    private final float[] box;
    private final long[] order;
    private final int swaying;
    private final float reach;
    private final FrustumIntersection view=new FrustumIntersection();
    private PointerBuffer starts;
    private IntBuffer counts,bases;

    /**
     * Sorts the quads. Every range begins where the one before ends, and stays together. The bits of moving are kinds that the shader puts
     * somewhere else, the ones of swaying are motions that never bring a thing further away from its place than reach. Worker thread.
     */
    SceneParts(int[] data,int[] ranges,int moving,int swaying,float reach) {
        this.swaying=swaying;
        this.reach=reach;
        var parts=new ArrayList<float[]>();
        for (int i=0;i+1<ranges.length;i++) sort(data,ranges[i],ranges[i+1],moving,parts);
        int n=parts.size();
        first=new int[n];
        count=new int[n];
        side=new int[n];
        box=new float[6*n];
        order=new long[n];
        for (int i=0;i<n;i++) {
            var p=parts.get(i);
            first[i]=(int)p[0];
            count[i]=(int)p[1];
            side[i]=(int)p[2];
            System.arraycopy(p,3,box,6*i,6);
        }
    }
    private static float at(int[] data,int quad,int corner,int axis) { return Float.intBitsToFloat(data[(4*quad+corner)*VERTEX+axis]); }
    /** What the shader moves, and the kinds that it puts somewhere else, are never left out. */
    private boolean moves(int[] data,int quad,int moving) {
        int from=4*quad*VERTEX,how=data[from+7]>>>24;
        return how!=0 && !sways(how) || (moving>>(data[from+6]>>>24)&1)!=0;
    }
    private boolean sways(int how) { return how>0 && how<32 && (swaying>>how&1)!=0; }
    private void sort(int[] data,int from,int to,int moving,ArrayList<float[]> parts) {
        int n=to-from;
        if (n<=0) return;
        var keys=new long[n];
        for (int i=0;i<n;i++) {
            int q=from+i;
            long key=Long.MAX_VALUE>>>32;
            if (!moves(data,q,moving)) {
                float x=0,y=0,z=0;
                for (int k=0;k<4;k++) {
                    x+=at(data,q,k,0)*.25f;
                    y+=at(data,q,k,1)*.25f;
                    z+=at(data,q,k,2)*.25f;
                }
                // Far away the rooms are larger.
                float room=ROOM*Math.max(1,(float)Math.sqrt(x*x+z*z)/14);
                int level=(int)Math.min(15,Math.round(Math.log(room/ROOM)*2)),cx=cell(x,level),cy=cell(y,level),cz=cell(z,level);
                key=(long)level<<27|(long)cx<<19|(long)cz<<11|(long)cy<<3|side(data,q);
            }
            keys[i]=key<<32|i;
        }
        Arrays.sort(keys);
        var old=Arrays.copyOfRange(data,4*from*VERTEX,4*to*VERTEX);
        for (int i=0;i<n;i++) System.arraycopy(old,(int)keys[i]*4*VERTEX,data,4*(from+i)*VERTEX,4*VERTEX);
        for (int i=0;i<n;) {
            int k=i;
            long key=keys[i]>>>32;
            while (k<n && keys[k]>>>32==key) k++;
            boolean moves=key==Long.MAX_VALUE>>>32;
            var p=new float[]{from+i,k-i,moves?-1:key&7,1e9f,1e9f,1e9f,-1e9f,-1e9f,-1e9f};
            for (int q=from+i;q<from+k;q++) for (int c=0;c<4;c++) {
                float room=sways(data[(4*q+c)*VERTEX+7]>>>24)?reach:0;
                for (int a=0;a<3;a++) {
                    float v=at(data,q,c,a);
                    p[3+a]=Math.min(p[3+a],v-room);
                    p[6+a]=Math.max(p[6+a],v+room);
                }
            }
            parts.add(p);
            i=k;
        }
    }
    private static int cell(float at,int level) { return Math.clamp((int)Math.floor(at/(ROOM*Math.exp(level*.5)))+128,0,255); }
    private static int side(int[] data,int q) {
        float ax=at(data,q,1,0)-at(data,q,0,0),ay=at(data,q,1,1)-at(data,q,0,1),az=at(data,q,1,2)-at(data,q,0,2),bx=at(data,q,2,0)-at(data,q,0,0),by=at(data,q,2,1)-at(data,q,0,1),bz=at(data,q,2,2)-at(data,q,0,2);
        float x=ay*bz-az*by,y=az*bx-ax*bz,z=ax*by-ay*bx,big=.98f*(float)Math.sqrt(x*x+y*y+z*z);
        return x>big?0:x<-big?1:y>big?2:y<-big?3:z>big?4:z<-big?5:6;
    }

    /** Draws some of the ranges, as the camera with this lens sees them from its place in the scene. Nothing below the ground is asked for. The index buffer is ready. */
    void draw(RenderPass pass,int from,int many,Matrix4fc clip,Vector3fc eye,float ground) {
        view.set(clip,false);
        int n=0;
        for (int i=0;i<first.length;i++) {
            if (first[i]<from || first[i]>=from+many) continue;
            int b=6*i;
            float away=1e8f;
            if (side[i]>=0) {
                if (box[b+4]<ground || !view.testAab(box[b],box[b+1],box[b+2],box[b+3],box[b+4],box[b+5])) continue;
                float x=Math.max(0,Math.max(box[b]-eye.x(),eye.x()-box[b+3])),y=Math.max(0,Math.max(box[b+1]-eye.y(),eye.y()-box[b+4])),z=Math.max(0,Math.max(box[b+2]-eye.z(),eye.z()-box[b+5]));
                away=x*x+y*y+z*z;
                // The backs of things come last: something is in front of nearly all of them.
                int s=side[i];
                if (s<6) {
                    float e=s<2?eye.x():s<4?eye.y():eye.z(),low=box[b+s/2],high=box[b+3+s/2];
                    if ((s&1)==0?e<low:e>high) away+=1e6f;
                }
            }
            order[n++]=(long)Float.floatToIntBits(away)<<32|i;
        }
        if (n==0) return;
        Arrays.sort(order,0,n);
        if (starts==null) {
            starts=MemoryUtil.memCallocPointer(first.length);
            counts=MemoryUtil.memAllocInt(first.length);
            bases=MemoryUtil.memAllocInt(first.length);
        }
        for (int i=0;i<n;i++) {
            int p=(int)order[i];
            counts.put(i,6*count[p]);
            bases.put(i,4*first[p]);
        }
        var quads=RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setIndexBuffer(quads.getBuffer(),quads.type());
        if (RenderSystem.getDevice().getDeviceInfo().features().multiDrawDirectSeparate()) pass.multiDrawIndexed(starts,counts,bases,n);
        else for (int i=0;i<n;i++) pass.drawIndexed(counts.get(i),1,0,bases.get(i),0);
    }
    void close() {
        if (starts==null) return;
        MemoryUtil.memFree(starts);
        MemoryUtil.memFree(counts);
        MemoryUtil.memFree(bases);
        starts=null;
    }
}
