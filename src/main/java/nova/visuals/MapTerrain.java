package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** A sliding window of small meshes, built by the worker threads from existing
 * client chunks. Camera motion changes the projection without rebuilding the map. */
final class MapTerrain implements AutoCloseable {
    private static final int MAX_RADIUS=10;
    private static final float EDGE=1e-4f;
    private int radius;
    private float zoom,closer=1;
    private float tilt,tiltSin,heightLimit,halfSpan,pixels;
    float tiltCos;
    private final Matrix4f view=new Matrix4f();
    private int indexCapacity;
    private RenderSystem.AutoStorageIndexBuffer indices;
    private static final Heightmap.Types SURFACE=Heightmap.Types.WORLD_SURFACE;
    private final ArrayList<Tile> tiles=new ArrayList<>();
    private final MapMeshes meshes=new MapMeshes(MapMesher.STRIDE,3*(2*MAX_RADIUS+1)*(2*MAX_RADIUS+1));
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    // Meshes are built by the worker threads and copied to the GPU here.
    private static final int IN_FLIGHT=Workers.COUNT*3,UPLOADS=10;
    private final ConcurrentLinkedQueue<MapMesher> meshers=new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Job> finished=new ConcurrentLinkedQueue<>();
    private int running;
    private ClientLevel level;
    private BlockStateModelSet models;
    private Vec3 eye;
    private long previous;
    private float heading;
    float sin,cos;
    private int cursor;
    private int lastX,lastZ;
    private int ceiling;

    private final class Tile {
        final int cx,cz;
        long checked,signature;
        Job job;
        int offset,bytes;
        int revision,ceiling;
        final int[] quads=new int[MapMesher.GROUPS];
        int failures;
        LevelChunk source;
        Tile(int cx,int cz) { this.cx=cx; this.cz=cz; }
        void free() {
            if(bytes>0) meshes.remove(offset,bytes);
            bytes=0;
        }
        void clear() {
            free();
            source=null;
            // A mesh still being built is dropped when it arrives.
            job=null;
            checked=signature=0;
        }
    }

    private static final class Job {
        final Tile tile;
        final MapMesher mesher;
        long signature;
        boolean failed;
        Job(Tile tile,MapMesher mesher) { this.tile=tile; this.mesher=mesher; }
    }

    private void window(int cx,int cz,int r) {
        radius=r;
        int width=2*r+1;
        boolean[] present=new boolean[width*width];
        tiles.removeIf(t->{
            int dx=t.cx-cx,dz=t.cz-cz;
            if(inside(dx,dz,r)) {
                present[(dz+r)*width+dx+r]=true;
                return false;
            }
            t.clear();
            return true;
        });
        for(int z=-r;z<=r;z++) for(int x=-r;x<=r;x++) {
            if(inside(x,z,r) && !present[(z+r)*width+x+r]) tiles.add(new Tile(cx+x,cz+z));
        }
        tiles.sort(Comparator.comparingInt(t->(t.cx-cx)*(t.cx-cx)+(t.cz-cz)*(t.cz-cz)));
        lastX=cx;
        lastZ=cz;
    }

    private static boolean inside(int dx,int dz,int r) {
        int x=Math.max(0,Math.abs(dx)-1),z=Math.max(0,Math.abs(dz)-1);
        return x*x+z*z<r*r;
    }

    /** @param player the middle of the map, usually the player
     * @param height where the player really is, for caves under a ceiling
     * @param closer extra zoom that does not change which chunks are kept */
    float update(ClientLevel world,Vec3 player,double height,float closer,float yaw) {
        this.closer=closer;
        int cx=(int)Math.floor(player.x/16),cz=(int)Math.floor(player.z/16);
        var set=Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        if(level!=world || models!=set) {
            clear();
            level=world;
            models=set;
        }
        long now=System.nanoTime();
        // Shortest-arc damping lets the needle lead a quick turn without
        // flipping the map as the view crosses -180 or 180 degrees.
        double dt=(now-previous)*1.e-9;
        boolean snap=eye==null || dt>.5 || Math.abs(eye.x-player.x)>32 || Math.abs(eye.z-player.z)>32;
        previous=now;
        float target=yaw-(float)Math.PI;
        double turn=target-heading;
        heading=snap || !Minimap.smoothRotation?target:heading+(float)(Math.atan2(Math.sin(turn),Math.cos(turn))*(1-Math.exp(-dt*14)));
        sin=(float)Math.sin(heading);
        cos=(float)Math.cos(heading);
        projection(dt,snap,player,cx,cz);

        // Use the surface as the pivot in flight. Smooth over treetops so
        // crossing a block boundary cannot jump the entire projection.
        ceiling=world.dimensionType().hasCeiling()?((int)Math.floor(height/4))*4+7:Integer.MAX_VALUE;
        int ground=top(world,chunk(world,cx,cz),(int)Math.floor(player.x),(int)Math.floor(player.z),ceiling,pos);
        double pivot=ground<world.getMinY() || Math.abs(ground+1-player.y)<4 ? player.y : ground+1;
        eye=new Vec3(player.x,snap?pivot:eye.y+(pivot-eye.y)*(1-Math.exp(-dt*6)),player.z);

        // Give missing geometry priority, nearest first.
        for(int i=0;i<tiles.size() && running<IN_FLIGHT;i++) {
            var t=tiles.get(i);
            if(t.checked!=0 || t.job!=null) continue;
            var chunk=chunk(level,t.cx,t.cz);
            if(chunk==null) continue;
            TerrainChanges.changed(t.cx,t.cz);
            build(t,chunk);
        }
        // Old tiles are checked cyclically so that no corner starves.
        for(int i=0;i<tiles.size() && running<IN_FLIGHT;i++) {
            if(cursor>=tiles.size()) cursor=0;
            var t=tiles.get(cursor++);
            if(t.checked==0 || t.job!=null || now-t.checked<50_000_000L) continue;
            var chunk=chunk(level,t.cx,t.cz);
            if(chunk!=t.source) TerrainChanges.changed(t.cx,t.cz);
            if(chunk==null) { t.clear(); continue; }
            if(chunk==t.source && t.ceiling==ceiling && TerrainChanges.neighborhood(t.cx,t.cz)==t.revision) t.checked=now;
            else build(t,chunk);
        }
        return heading-yaw;
    }

    private void build(Tile t,LevelChunk chunk) {
        t.source=chunk;
        t.ceiling=ceiling;
        // Read before the blocks. Any later change brings the tile back here.
        t.revision=TerrainChanges.neighborhood(t.cx,t.cz);
        var spare=meshers.poll();
        var mesher=spare==null?new MapMesher():spare;
        mesher.level=level;
        mesher.models=models;
        mesher.ceiling=ceiling;
        var job=new Job(t,mesher);
        long known=t.checked==0?0:t.signature;
        t.job=job;
        running++;
        Workers.POOL.execute(()->{
            try { job.signature=mesher.build(chunk,t.cx,t.cz,known); }
            catch(RuntimeException e) { job.failed=true; }
            finally { finished.add(job); }
        });
    }

    // At most a few meshes per frame, so that a burst of finished tiles stays smooth.
    private void collect() {
        long now=System.nanoTime();
        for(int i=0;i<UPLOADS;) {
            var job=finished.poll();
            if(job==null) return;
            running--;
            var t=job.tile;
            var mesh=job.mesher.vertices;
            if(t.job==job) {
                t.job=null;
                if(job.failed && ++t.failures<8) {
                    // The chunk was replaced while it was being read. Read it again.
                    t.revision--;
                    if(t.checked!=0) t.checked=now;
                } else if(job.failed) t.checked=now;
                else {
                    t.failures=0;
                    if(t.checked==0 || job.signature!=t.signature) {
                        t.free();
                        if(mesh.hasRemaining()) {
                            t.bytes=mesh.remaining();
                            t.offset=meshes.add(mesh);
                            System.arraycopy(job.mesher.quads,0,t.quads,0,MapMesher.GROUPS);
                            indexCapacity=Math.max(indexCapacity,t.bytes/(4*MapMesher.STRIDE)*6);
                        }
                        i++;
                    }
                    t.signature=job.signature;
                    t.checked=now;
                }
            }
            job.mesher.level=null;
            meshers.add(job.mesher);
        }
    }

    private void projection(double dt,boolean snap,Vec3 player,int cx,int cz) {
        float requested=Minimap.volume?Minimap.tilt:0;
        tilt=snap?requested:tilt+(requested-tilt)*(float)(1-Math.exp(-dt*20));
        if(Math.abs(requested-tilt)<.02f) tilt=requested;
        tiltCos=(float)Math.cos(Math.toRadians(tilt));
        tiltSin=(float)Math.sin(Math.toRadians(tilt));
        // Reserve enough client terrain for the full 50% view at any heading.
        // Prefetch the requested window before it becomes visible during zoom-out.
        int distance=Math.clamp(Minecraft.getInstance().options.getEffectiveRenderDistance(),2,MAX_RADIUS);
        float reach=16*distance;
        heightLimit=Math.min(16,reach*.2f);
        float h=heightLimit*tiltSin;
        float base=Math.min(48f,fit(reach*reach,h)*Minimap.MIN_ZOOM*.01f);
        float target=Minimap.zoom;
        float span=base*100f/(snap?target:Math.min(zoom,target));
        int needed=Math.clamp((int)Math.ceil(Math.hypot(span,(span+h)/tiltCos)/16)+1,2,distance);
        if(tiles.isEmpty() || cx!=lastX || cz!=lastZ || needed!=radius) window(cx,cz,needed);

        // During a fast zoom-out, ease toward the largest complete view.
        // Mesh extraction can take longer than a frame on dense terrain.
        if(!snap && target<zoom) {
            double ready=reach*reach;
            for(Tile t:tiles) {
                if(t.checked!=0) continue;
                double dx=Math.max(0,Math.abs(t.cx*16+8-player.x)-8);
                double dz=Math.max(0,Math.abs(t.cz*16+8-player.z)-8);
                double d2=dx*dx+dz*dz;
                if(d2<ready && chunk(level,t.cx,t.cz)!=null) ready=d2;
            }
            float available=fit((float)ready,h);
            if(available<span) target=Math.min(zoom,base*100f/Math.max(.01f,available));
        }
        zoom=snap?target:zoom+(target-zoom)*(float)(1-Math.exp(-dt*17));
        if(Math.abs(target-zoom)<.02f) zoom=target;
        halfSpan=base*100f/(zoom*closer);
        pixels=(Minimap.W*.5f-Minimap.INSET)/halfSpan;
    }

    // Solve span² + ((span + vertical displacement) / cos(tilt))² = radius².
    private float fit(float radiusSquared,float h) {
        float k=1+tiltCos*tiltCos;
        return (tiltCos*(float)Math.sqrt(Math.max(0,k*radiusSquared-h*h))-h)/k;
    }

    float screenX(Vec3 p) {
        return (float)((p.x-eye.x)*cos+(p.z-eye.z)*sin)*pixels;
    }
    float screenY(Vec3 p) {
        double y=p.y-eye.y,h=heightLimit*y/Math.sqrt(heightLimit*heightLimit+y*y);
        return (float)((-(p.x-eye.x)*sin+(p.z-eye.z)*cos)*tiltCos-h*tiltSin)*pixels;
    }
    /** The same place from -1 to 1 across the map, upwards. */
    float mapX(Vec3 p) { return screenX(p)/(Minimap.W*.5f-Minimap.INSET); }
    float mapY(Vec3 p) { return -screenY(p)/(Minimap.W*.5f-Minimap.INSET); }
    boolean nearSurface(Vec3 p) {
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        int y=top(level,chunk(level,x>>4,z>>4),x,z,ceiling,pos);
        return y>=level.getMinY() && p.y>=y-6 && p.y<=y+24;
    }

    static LevelChunk chunk(ClientLevel level,int cx,int cz) {
        var chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
        return chunk!=null && chunk.hasPrimedHeightmap(SURFACE)?chunk:null;
    }

    static int top(ClientLevel level,LevelChunk chunk,int x,int z,int ceiling,BlockPos.MutableBlockPos pos) {
        if(chunk==null) return level.getMinY()-1;
        int y=chunk.getHeight(SURFACE,x,z);
        if(y<=ceiling) return y;
        int floor=Math.max(level.getMinY(),ceiling-48);
        for(y=ceiling;y>=floor;y--) if(!chunk.getBlockState(pos.set(x,y,z)).isAir()) return y;
        return level.getMinY()-1;
    }

    void upload() {
        collect();
        indices=RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        if(indexCapacity>0) indices.getBuffer(indexCapacity);
    }

    void draw(RenderPass pass) {
        if(indexCapacity==0) return;
        // One camera transform per map. A 32-chunk ring is unambiguous inside
        // the 10-chunk radius. Subtract the double-precision origin on the CPU.
        view.rotationY(heading).m10(lastX&31).m12(lastZ&31);
        view.setTranslation((float)(lastX*16-eye.x),(float)-eye.y,(float)(lastZ*16-eye.z));
        view.m03(1/halfSpan).m13(tiltCos).m23(tiltSin).m33(heightLimit);
        pass.setUniform("MapView",RenderSystem.getDynamicUniforms().writeTransform(view).slice(0,64));
        pass.setIndexBuffer(indices.getBuffer(),indices.type());
        // At most two of the four sides face the eye. The others would only be thrown away by the GPU.
        int seen=1|(cos>-EDGE?2:0)|(sin>-EDGE?4:0)|(cos<EDGE?8:0)|(sin<EDGE?16:0);
        for(int i=0;i<tiles.size();i++) {
            var t=tiles.get(i);
            if(t.bytes==0) continue;
            double dx=t.cx*16+8-eye.x,dz=t.cz*16+8-eye.z;
            if(Math.abs(dx*cos+dz*sin)>halfSpan+12
                    || Math.abs((-dx*sin+dz*cos)*tiltCos)>halfSpan+12*tiltCos+heightLimit*tiltSin) continue;
            int from=0,run=0;
            for(int g=0,at=0;g<MapMesher.GROUPS;at+=t.quads[g++]) {
                if((seen>>g&1)!=0) {
                    if(run==0) from=at;
                    run+=t.quads[g];
                } else if(run>0) {
                    meshes.queue(t.offset+from*4*MapMesher.STRIDE,run*6);
                    run=0;
                }
            }
            if(run>0) meshes.queue(t.offset+from*4*MapMesher.STRIDE,run*6);
        }
        meshes.draw(pass);
    }

    private void clear() {
        for(Tile t:tiles) t.clear();
        tiles.clear();
        eye=null;
    }
    @Override public void close() {
        clear();
        meshes.close();
    }
}
