package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.model.geom.ModelPart;
import nova.visuals.mixin.ModelPartAccessor;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One model cut into pieces of glass. The cuts are the same for the cracks and for the shards,
 * so an enemy falls apart along the lines that were already there.
 * The pose is read on the game thread, the cutting runs in the background. */
final class ShatterMesh implements AutoCloseable {
    /** Parts and floats per vertex, repeated in shatter.vsh. */
    static final int MAX_PARTS=48, FLOATS=20;
    static final int HEAD=1, BODY=2, ARMS=3, LEGS=4;
    private static final int SPLINTERS=3;
    /** The second layer of a player skin follows the part below it. */
    private static final Set<String> OVERLAY=Set.of("hat","jacket","left_sleeve","right_sleeve","left_pants","right_pants");

    /** A box of the model in its own space, in blocks. */
    record Box(int part,float[] min,float[] max,List<ModelPart.Polygon> faces) {}
    /** Finished on a background thread and never changed again. Centres and normals are in the space of their part. */
    record Geometry(ByteBuffer vertices,int cracks,int total,int[] part,float[] centre,float[] normal) {}

    final ModelPart root;
    final int shards;
    private final ModelPart[] parts;
    private final int[] parent,slot,at;
    final int[] area;
    final Box[] boxes;
    final Matrix4f[] rest;
    private final CompletableFuture<Geometry> cutting;
    private Geometry geometry;
    private GpuBuffer buffer;
    private boolean broken;
    long used;

    ShatterMesh(ModelPart root,int shards) {
        this.root=root;
        this.shards=shards;
        var flat=new ArrayList<ModelPart>();
        var above=new ArrayList<Integer>();
        var place=new ArrayList<Integer>();
        collect(root,-1,0,flat,above,place);
        int n=flat.size();
        parts=flat.toArray(ModelPart[]::new);
        parent=above.stream().mapToInt(i->i).toArray();
        slot=new int[n];
        area=place.stream().mapToInt(i->i).toArray();
        rest=new Matrix4f[n];
        var found=new ArrayList<Box>();
        int next=0;
        for(int i=0;i<n;i++) {
            var pose=parts[i].getInitialPose();
            rest[i]=(parent[i]<0?new Matrix4f():new Matrix4f(rest[parent[i]]))
                    .translate(pose.x()/16,pose.y()/16,pose.z()/16)
                    .rotateZYX(pose.zRot(),pose.yRot(),pose.xRot()).scale(pose.xScale(),pose.yScale(),pose.zScale());
            var cubes=((ModelPartAccessor)(Object)parts[i]).novaVisuals$cubes();
            slot[i]=cubes.isEmpty() || next==MAX_PARTS?-1:next++;
            if(slot[i]>=0) for(var cube:cubes) {
                var box=box(slot[i],cube);
                if(box!=null) found.add(box);
            }
        }
        at=new int[next];
        for(int i=0;i<n;i++) if(slot[i]>=0) at[slot[i]]=i;
        boxes=found.toArray(Box[]::new);
        var frames=new Matrix4f[next];
        for(int i=0;i<n;i++) if(slot[i]>=0) frames[slot[i]]=rest[i];
        cutting=CompletableFuture.supplyAsync(()->new Cutter(boxes,frames,shards).cut(),Workers.POOL);
    }
    private static void collect(ModelPart part,int above,int area,List<ModelPart> parts,List<Integer> parents,List<Integer> areas) {
        int index=parts.size();
        parts.add(part);
        parents.add(above);
        areas.add(area);
        for(var child:((ModelPartAccessor)(Object)part).novaVisuals$children().entrySet()) {
            String name=child.getKey();
            if(OVERLAY.contains(name)) continue;
            int next=name.equals("head")?HEAD:name.equals("body")?BODY:name.endsWith("_arm")?ARMS:name.endsWith("_leg")?LEGS:area;
            collect(child.getValue(),index,next,parts,parents,areas);
        }
    }
    private static Box box(int part,ModelPart.Cube cube) {
        float[] min={9e9f,9e9f,9e9f},max={-9e9f,-9e9f,-9e9f};
        for(var face:cube.polygons) for(var v:face.vertices()) {
            float[] p={v.worldX(),v.worldY(),v.worldZ()};
            for(int a=0;a<3;a++) {
                min[a]=Math.min(min[a],p[a]);
                max[a]=Math.max(max[a],p[a]);
            }
        }
        return min[0]>max[0]?null:new Box(part,min,max,List.of(cube.polygons));
    }

    /** The current pose. Hidden parts collapse to a point. */
    void pose(Matrix4f base,Matrix4f[] all,float[] rows) {
        for(int i=0;i<parts.length;i++) {
            var p=parts[i];
            var m=all[i].set(parent[i]<0?base:all[parent[i]]);
            if(p.visible) m.translate(p.x/16,p.y/16,p.z/16).rotateZYX(p.zRot,p.yRot,p.xRot).scale(p.xScale,p.yScale,p.zScale);
            else m.m00(0).m01(0).m02(0).m10(0).m11(0).m12(0).m20(0).m21(0).m22(0);
            store(i,m,rows,p.skipDraw);
        }
    }
    /** A standing pose for previews and players removed before their first rendered hit. */
    void stand(Matrix4f base,Matrix4f[] all,float[] rows,float armAngle) {
        for(int i=0;i<parts.length;i++) {
            var p=parts[i].getInitialPose();
            var m=all[i].set(parent[i]<0?base:all[parent[i]]).translate(p.x()/16,p.y()/16,p.z()/16)
                    .rotateZYX(p.zRot(),p.yRot(),p.xRot()).scale(p.xScale(),p.yScale(),p.zScale());
            if(area[i]==ARMS) m.rotateZ(p.x()<0?armAngle:-armAngle);
            store(i,m,rows,false);
        }
    }
    private void store(int i,Matrix4f m,float[] rows,boolean hidden) {
        if(slot[i]<0) return;
        int at=12*slot[i];
        if(hidden) { Arrays.fill(rows,at,at+12,0); return; }
        rows[at]=m.m00(); rows[at+1]=m.m10(); rows[at+2]=m.m20(); rows[at+3]=m.m30();
        rows[at+4]=m.m01(); rows[at+5]=m.m11(); rows[at+6]=m.m21(); rows[at+7]=m.m31();
        rows[at+8]=m.m02(); rows[at+9]=m.m12(); rows[at+10]=m.m22(); rows[at+11]=m.m32();
    }
    Matrix4f[] matrices() {
        var all=new Matrix4f[parts.length];
        for(int i=0;i<all.length;i++) all[i]=new Matrix4f();
        return all;
    }
    int region(int part) { return area[at[part]]; }
    boolean torso(int part) { return area[at[part]]==BODY; }
    Matrix4f matrix(Matrix4f[] all,int wanted) { return all[at[wanted]]; }
    /** The rest pose of the part in a uniform slot. */
    Matrix4f restOf(int wanted) {
        return rest[at[wanted]];
    }
    void grow(float[] out,float head,float body,float arms,float legs,float other) {
        for(int i=0;i<parts.length;i++) if(slot[i]>=0)
            out[slot[i]]=switch(area[i]) { case HEAD->head; case BODY->body; case ARMS->arms; case LEGS->legs; default->other; };
    }

    /** True once the pieces are on the graphics card. Never waits. */
    boolean ready() {
        if(buffer!=null) return true;
        if(broken || !cutting.isDone()) return false;
        try { geometry=cutting.join(); }
        catch(RuntimeException error) {
            broken=true;
            System.err.println("[Nova Visuals] Cannot cut a model into glass: "+error);
            return false;
        }
        if(geometry.total==0) return false;
        buffer=RenderSystem.getDevice().createBuffer(()->"Nova glass",GpuBuffer.USAGE_VERTEX,geometry.vertices);
        geometry=new Geometry(null,geometry.cracks,geometry.total,geometry.part,geometry.centre,geometry.normal);
        return true;
    }
    Geometry geometry() { return geometry; }
    void draw(RenderPass pass,boolean shards) {
        pass.setVertexBuffer(0,buffer.slice());
        pass.draw(shards?geometry.total:geometry.cracks,1,0,0);
    }
    @Override public void close() {
        if(buffer!=null) buffer.close();
        buffer=null;
    }

    /** Pure geometry. Everything is measured in blocks and only finished numbers leave this class. */
    static final class Cutter {
        private static final int BORDER=-1;
        private static final float PIXEL=1/16f;
        /** Glass is about as thick as one pixel of the skin. */
        private static final float THICKNESS=.9f*PIXEL;
        private record Polygon(float[] points,int[] cuts,float[] normal,Box box) {
            int size() { return cuts.length; }
        }
        private final Box[] boxes;
        private final Matrix4f[] rest;
        private final int budget;
        private final Random random=new Random(0x5EED);
        private final Vector3f temp=new Vector3f();
        private float[] out=new float[1<<16];
        private int length;
        Cutter(Box[] boxes,Matrix4f[] rest,int budget) {
            this.boxes=boxes;
            this.rest=rest;
            this.budget=budget;
        }

        Geometry cut() {
            // Twice as many cells as seeds: a second cut through each cell gives the long sharp corners of real shards.
            int seeds=Math.clamp(budget/2,1,Shatter.MAX_SHARDS/2);
            float[] size=new float[boxes.length];
            float all=0;
            for(int i=0;i<boxes.length;i++) for(var face:boxes[i].faces) size[i]+=area(corners(face));
            for(float s:size) all+=s;
            var pieces=new ArrayList<List<Polygon>>();
            var owner=new ArrayList<Integer>();
            for(int i=0;i<boxes.length && all>0;i++) {
                int n=Math.max(1,Math.round(seeds*size[i]/all));
                var cells=cells(boxes[i],size[i],n,1000*i);
                for(var cell:cells) {
                    // A model with very many boxes shares the flight of its pieces.
                    pieces.add(cell);
                    owner.add(boxes[i].part);
                }
            }
            int count=Math.min(pieces.size(),Shatter.MAX_SHARDS);
            int[] part=new int[count];
            float[] centre=new float[3*count],normal=new float[3*count];
            for(int i=0;i<pieces.size();i++) {
                float[] c=new float[3],n=new float[3];
                middle(pieces.get(i),c,n);
                if(i<count) {
                    part[i]=owner.get(i);
                    System.arraycopy(c,0,centre,3*i,3);
                    System.arraycopy(n,0,normal,3*i,3);
                }
                for(var p:pieces.get(i)) front(p,c,owner.get(i),i%count);
            }
            int cracks=length/FLOATS;
            for(int i=0;i<pieces.size();i++) {
                float[] c=new float[3],n=new float[3];
                middle(pieces.get(i),c,n);
                for(var p:pieces.get(i)) sides(p,c,owner.get(i),i%count);
                splinters(c,owner.get(i),i%count);
            }
            var bytes=ByteBuffer.allocateDirect(length*Float.BYTES).order(ByteOrder.nativeOrder());
            bytes.asFloatBuffer().put(out,0,length);
            return new Geometry(bytes,cracks,length/FLOATS,part,centre,normal);
        }

        private static float[] corners(ModelPart.Polygon face) {
            float[] p=new float[3*face.vertices().length];
            for(int i=0;i<face.vertices().length;i++) {
                var v=face.vertices()[i];
                p[3*i]=v.worldX(); p[3*i+1]=v.worldY(); p[3*i+2]=v.worldZ();
            }
            return p;
        }
        private static float area(float[] p) {
            float x=0,y=0,z=0;
            for(int i=3;i+3<p.length;i+=3) {
                float ax=p[i]-p[0],ay=p[i+1]-p[1],az=p[i+2]-p[2],bx=p[i+3]-p[0],by=p[i+4]-p[1],bz=p[i+5]-p[2];
                x+=ay*bz-az*by; y+=az*bx-ax*bz; z+=ax*by-ay*bx;
            }
            return .5f*(float)Math.sqrt(x*x+y*y+z*z);
        }

        /** Voronoi cells around points that keep their distance, each split once more. */
        private List<List<Polygon>> cells(Box box,float size,int n,int salt) {
            var faces=new ArrayList<Polygon>();
            for(var face:box.faces) {
                float[] p=corners(face);
                if(area(p)<1e-6f) continue;
                int[] cuts=new int[p.length/3];
                Arrays.fill(cuts,BORDER);
                faces.add(new Polygon(p,cuts,new float[]{face.normal().x(),face.normal().y(),face.normal().z()},box));
            }
            if(faces.isEmpty()) return List.of();
            float[] seeds=new float[3*n];
            for(int k=0;k<n;k++) {
                float best=-1;
                for(int attempt=0;attempt<12;attempt++) {
                    float pick=random.nextFloat()*size;
                    var face=faces.getLast();
                    for(var f:faces) {
                        pick-=area(f.points);
                        if(pick<=0) { face=f; break; }
                    }
                    float u=random.nextFloat(),v=random.nextFloat();
                    float[] p=face.points,at=new float[3];
                    for(int a=0;a<3;a++) at[a]=p[a]+u*(p[3+a]-p[a])+v*(p[9+a]-p[a])-face.normal[a]*PIXEL*random.nextFloat();
                    float near=9;
                    for(int j=0;j<k;j++) near=Math.min(near,squared(at,seeds,3*j));
                    if(near>best) {
                        best=near;
                        System.arraycopy(at,0,seeds,3*k,3);
                    }
                }
            }
            var result=new ArrayList<List<Polygon>>();
            for(int k=0;k<n;k++) {
                double turn=random.nextDouble()*Math.PI*2,rise=random.nextDouble()*2-1,flat=Math.sqrt(1-rise*rise);
                float[] split={(float)(Math.cos(turn)*flat),(float)rise,(float)(Math.sin(turn)*flat)};
                for(int side=-1;side<=1;side+=2) {
                    var piece=new ArrayList<Polygon>();
                    for(var face:faces) {
                        var p=face;
                        for(int j=0;j<n && p!=null;j++) if(j!=k) {
                            float[] normal=new float[3];
                            float at=0;
                            for(int a=0;a<3;a++) {
                                normal[a]=seeds[3*j+a]-seeds[3*k+a];
                                at+=normal[a]*.5f*(seeds[3*j+a]+seeds[3*k+a]);
                            }
                            p=clip(p,normal,at,salt+Math.min(j,k)*331+Math.max(j,k));
                        }
                        if(p!=null) {
                            float at=0;
                            float[] normal=new float[3];
                            for(int a=0;a<3;a++) {
                                normal[a]=side*split[a];
                                at+=normal[a]*seeds[3*k+a];
                            }
                            p=clip(p,normal,at,(salt+k)|1<<30);
                        }
                        if(p!=null && area(p.points)>.02f*PIXEL*PIXEL) piece.add(p);
                    }
                    if(!piece.isEmpty()) result.add(piece);
                }
            }
            return result;
        }
        private static float squared(float[] a,float[] b,int at) {
            float x=a[0]-b[at],y=a[1]-b[at+1],z=a[2]-b[at+2];
            return x*x+y*y+z*z;
        }
        /** Keeps what lies behind the plane. Every edge remembers the cut that made it. */
        private static Polygon clip(Polygon p,float[] normal,float at,int cut) {
            int n=p.size(),kept=0;
            float[] points=new float[3*(n+2)];
            int[] cuts=new int[n+2];
            float[] d=new float[n];
            boolean outside=false;
            for(int i=0;i<n;i++) {
                d[i]=p.points[3*i]*normal[0]+p.points[3*i+1]*normal[1]+p.points[3*i+2]*normal[2]-at;
                outside|=d[i]>0;
            }
            if(!outside) return p;
            for(int i=0;i<n;i++) {
                int j=(i+1)%n;
                if(d[i]<=0) {
                    System.arraycopy(p.points,3*i,points,3*kept,3);
                    cuts[kept++]=p.cuts[i];
                }
                if(d[i]<=0!=d[j]<=0) {
                    if(kept==n+2) return null;
                    float t=d[i]/(d[i]-d[j]);
                    for(int a=0;a<3;a++) points[3*kept+a]=p.points[3*i+a]+t*(p.points[3*j+a]-p.points[3*i+a]);
                    // Leaving the kept side starts the new edge, coming back continues the old one.
                    cuts[kept++]=d[i]<=0?cut:p.cuts[i];
                }
            }
            return kept<3?null:new Polygon(Arrays.copyOf(points,3*kept),Arrays.copyOf(cuts,kept),p.normal,p.box);
        }

        private static float[] centroid(float[] p) {
            float[] c=new float[3];
            for(int i=0;i<p.length;i++) c[i%3]+=3*p[i]/p.length;
            return c;
        }
        private static void middle(List<Polygon> piece,float[] centre,float[] normal) {
            float all=0;
            for(var p:piece) {
                float s=area(p.points);
                float[] c=centroid(p.points);
                for(int a=0;a<3;a++) {
                    centre[a]+=s*(c[a]-p.normal[a]*THICKNESS*.5f);
                    normal[a]+=s*p.normal[a];
                }
                all+=s;
            }
            float l=(float)Math.sqrt(normal[0]*normal[0]+normal[1]*normal[1]+normal[2]*normal[2]);
            for(int a=0;a<3;a++) {
                centre[a]/=all;
                normal[a]=l<1e-6f?a==1?1:0:normal[a]/l;
            }
        }
        /** The same number for both pieces along a cut. A second cut opens later than the first ones. */
        private static float order(int cut) {
            if(cut==BORDER) return 2;
            int h=cut*0x9E3779B9;
            h=(h^h>>>15)*0x85EBCA6B;
            float r=((h^h>>>13)&0xffff)/65535f;
            return (cut&1<<30)!=0?.42f+.58f*r:.72f*r;
        }

        private void front(Polygon p,float[] centre,int part,int id) {
            float[] c=centroid(p.points);
            int n=p.size();
            for(int i=0;i<n;i++) {
                float[] a=at(p,i),b=at(p,(i+1)%n);
                float far=distance(c,a,b)/PIXEL,order=order(p.cuts[i]);
                vertex(c,p.normal,0,p.box,c,centre,part,id,far,order);
                vertex(a,p.normal,0,p.box,a,centre,part,id,0,order);
                vertex(b,p.normal,0,p.box,b,centre,part,id,0,order);
            }
        }
        /** The inner surface and the broken edges. They are only drawn once the pieces fly. */
        private void sides(Polygon p,float[] centre,int part,int id) {
            float[] c=centroid(p.points),in={-p.normal[0],-p.normal[1],-p.normal[2]};
            int n=p.size();
            for(int i=0;i<n;i++) {
                float[] a=at(p,i),b=at(p,(i+1)%n);
                float far=distance(c,a,b)/PIXEL,order=order(p.cuts[i]);
                float[] ci=inner(c,in),ai=inner(a,in),bi=inner(b,in);
                vertex(ci,in,1,p.box,c,centre,part,id,far,order);
                vertex(bi,in,1,p.box,b,centre,part,id,0,order);
                vertex(ai,in,1,p.box,a,centre,part,id,0,order);
                if(p.cuts[i]==BORDER) continue;
                float ex=b[0]-a[0],ey=b[1]-a[1],ez=b[2]-a[2];
                float[] out={ey*p.normal[2]-ez*p.normal[1],ez*p.normal[0]-ex*p.normal[2],ex*p.normal[1]-ey*p.normal[0]};
                float l=(float)Math.sqrt(out[0]*out[0]+out[1]*out[1]+out[2]*out[2]);
                if(l<1e-7f) continue;
                float dot=0;
                for(int k=0;k<3;k++) dot+=out[k]*(a[k]-c[k]);
                for(int k=0;k<3;k++) out[k]*=(dot<0?-1:1)/l;
                vertex(a,out,2,p.box,a,centre,part,id,0,order);
                vertex(b,out,2,p.box,b,centre,part,id,0,order);
                vertex(bi,out,2,p.box,b,centre,part,id,.9f,order);
                vertex(a,out,2,p.box,a,centre,part,id,0,order);
                vertex(bi,out,2,p.box,b,centre,part,id,.9f,order);
                vertex(ai,out,2,p.box,a,centre,part,id,.9f,order);
            }
        }
        /** Small crumbs that fly out of every cut. */
        private void splinters(float[] centre,int part,int id) {
            for(int k=0;k<SPLINTERS;k++) {
                float seed=random.nextFloat(),scale=PIXEL*(.35f+.9f*random.nextFloat()*random.nextFloat());
                double turn=random.nextDouble()*Math.PI*2,rise=random.nextDouble()*2-1,flat=Math.sqrt(1-rise*rise);
                float[] normal={(float)(Math.cos(turn)*flat),(float)rise,(float)(Math.sin(turn)*flat)};
                float[] u={-normal[1],normal[0],0};
                float l=(float)Math.hypot(u[0],u[1]);
                if(l<.01f) { u[0]=1; u[1]=0; l=1; }
                for(int a=0;a<3;a++) u[a]/=l;
                float[] v={normal[1]*u[2]-normal[2]*u[1],normal[2]*u[0]-normal[0]*u[2],normal[0]*u[1]-normal[1]*u[0]};
                for(int i=0;i<3;i++) {
                    double angle=i*2.1+random.nextDouble()*1.1;
                    float r=scale*(.6f+.8f*random.nextFloat());
                    float[] p=new float[3];
                    for(int a=0;a<3;a++) p[a]=centre[a]+r*(float)(u[a]*Math.cos(angle)+v[a]*Math.sin(angle));
                    vertex(p,normal,3,null,centre,centre,part,id,1,seed);
                }
            }
        }

        private static float[] at(Polygon p,int i) { return new float[]{p.points[3*i],p.points[3*i+1],p.points[3*i+2]}; }
        private static float[] inner(float[] p,float[] in) {
            return new float[]{p[0]+in[0]*THICKNESS,p[1]+in[1]*THICKNESS,p[2]+in[2]*THICKNESS};
        }
        private static float distance(float[] p,float[] a,float[] b) {
            float x=b[0]-a[0],y=b[1]-a[1],z=b[2]-a[2],l=x*x+y*y+z*z;
            float t=l<1e-12f?0:Math.clamp(((p[0]-a[0])*x+(p[1]-a[1])*y+(p[2]-a[2])*z)/l,0f,1f);
            float dx=p[0]-a[0]-t*x,dy=p[1]-a[1]-t*y,dz=p[2]-a[2]-t*z;
            return (float)Math.sqrt(dx*dx+dy*dy+dz*dz);
        }
        /** The surface grows like the layers of a skin and of armor: away from the middle of its box. */
        private void vertex(float[] p,float[] normal,int kind,Box box,float[] surface,float[] centre,int part,int id,float edge,float order) {
            if(length+FLOATS>out.length) out=Arrays.copyOf(out,out.length*2);
            put(p);
            put(normal);
            out[length++]=kind;
            for(int a=0;a<3;a++) {
                float half=box==null?0:.5f*(box.max[a]-box.min[a]);
                out[length++]=half<1e-5f?0:Math.clamp((surface[a]-box.min[a])/half-1,-1f,1f);
            }
            rest[part].transformPosition(p[0],p[1],p[2],temp);
            out[length++]=temp.x;
            out[length++]=temp.y;
            out[length++]=temp.z;
            put(centre);
            out[length++]=part;
            out[length++]=id;
            out[length++]=edge;
            out[length++]=order;
        }
        private void put(float[] p) {
            out[length++]=p[0];
            out[length++]=p[1];
            out[length++]=p[2];
        }
    }
}
