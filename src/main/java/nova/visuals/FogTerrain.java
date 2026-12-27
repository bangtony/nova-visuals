package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Arrays;
import java.util.concurrent.Future;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import org.joml.Matrix4f;

/** Project the local skyline along the sun's east-west path. Loaded chunks are
 * sampled and projected by the worker threads, the renderer only copies the result. */
public final class FogTerrain implements AutoCloseable {
    static final int CHUNKS=20, SAMPLES=8, SIZE=CHUNKS*SAMPLES, WIDTH=CHUNKS*16;
    private static final short UNKNOWN=Short.MIN_VALUE;
    private record Field(int x,int z,short[] surface) {}
    private static volatile Field current;
    private static long nextCapture;
    private static Future<?> sampling;
    private record ChunkKey(java.lang.ref.WeakReference<net.minecraft.world.level.chunk.LevelChunk> chunk,int revision) {}
    // One sampling job at a time owns both arrays.
    // Indexed by world chunk, so moving one chunk reuses the overlapping rows.
    private static final ChunkKey[] keys=new ChunkKey[CHUNKS*CHUNKS];
    private static final short[] scratch=new short[SIZE*SIZE];

    public static void capture(ClientLevel level,LevelRenderState state) {
        if (!HudSettings.fog() || level==null || state.skyRenderState.skybox!=DimensionType.Skybox.OVERWORLD
                || FogPanel.Param.DENSITY.value==0 || FogPanel.Param.OPACITY.value==0) {
            nextCapture=0;
            return;
        }
        var pos=state.cameraRenderState.pos;
        int x0=(int)Math.floor(pos.x/16)-CHUNKS/2;
        int z0=(int)Math.floor(pos.z/16)-CHUNKS/2;
        long now=System.nanoTime();
        Field old=current;
        boolean moved=old==null || old.x!=x0*16 || old.z!=z0*16;
        if (!moved && now<nextCapture || sampling!=null && !sampling.isDone()) return;
        nextCapture=now+250_000_000L;
        sampling=Workers.POOL.submit(()->{
            try { sample(level,x0,z0,old,moved); }
            catch (RuntimeException e) {
                // A chunk was replaced while it was being read. The next capture reads everything again.
                Arrays.fill(keys,null);
            }
        });
    }

    private static void sample(ClientLevel level,int x0,int z0,Field old,boolean moved) {
        Arrays.fill(scratch,UNKNOWN);
        var chunks=level.getChunkSource();
        for (int cz=0;cz<CHUNKS;cz++) for (int cx=0;cx<CHUNKS;cx++) {
            var chunk=chunks.getChunk(x0+cx,z0+cz,ChunkStatus.FULL,false);
            if (chunk==null || !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) continue;
            int worldX=x0+cx,worldZ=z0+cz;
            int key=Math.floorMod(worldZ,CHUNKS)*CHUNKS+Math.floorMod(worldX,CHUNKS);
            var previous=keys[key];
            int revision=TerrainChanges.revision(worldX,worldZ);
            if(old!=null && previous!=null && previous.chunk.get()==chunk && previous.revision==revision) {
                int ox=worldX-old.x/16,oz=worldZ-old.z/16;
                if(ox>=0 && oz>=0 && ox<CHUNKS && oz<CHUNKS && old.surface[(oz*SIZE+ox)*SAMPLES]!=UNKNOWN) {
                    for(int row=0;row<SAMPLES;row++)
                        System.arraycopy(old.surface,(oz*SAMPLES+row)*SIZE+ox*SAMPLES,
                                scratch,(cz*SAMPLES+row)*SIZE+cx*SAMPLES,SAMPLES);
                    continue;
                }
            }
            var heights=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE);
            for (int z=0;z<SAMPLES;z++) {
                int row=(cz*SAMPLES+z)*SIZE+cx*SAMPLES;
                for (int x=0;x<SAMPLES;x++) {
                    int u=x*2+1,v=z*2+1;
                    int y=heights.getFirstAvailable(u,v);
                    var fluid=chunk.getFluidState(u,y-1,v).getType();
                    int water=fluid==Fluids.WATER || fluid==Fluids.FLOWING_WATER ? 1 : 0;
                    scratch[row+x]=(short)((y<<1)|water);
                }
            }
            // The revision was read first, so a later change samples this chunk again.
            keys[key]=new ChunkKey(new java.lang.ref.WeakReference<>(chunk),revision);
        }
        // The render thread retains an immutable copy until the next change.
        if (moved || !Arrays.equals(scratch,old.surface)) current=new Field(x0*16,z0*16,scratch.clone());
    }

    /** The land of the settings window. Null for the world around the player. */
    private Field own;
    void land(short[] surface) { if (own==null || own.surface!=surface) own=new Field(0,0,surface); }

    private GpuTexture texture;
    private GpuTextureView view;
    private NativeImage pixels;
    private Field uploaded;
    private int lastSlope;
    private record Projection(Field field,int slope) {}
    // Owns the pixels until it is done.
    private Future<Projection> projecting;

    GpuTextureView prepare(Matrix4f transform,double x,double y,double z,float sunX,float sunY) {
        var device=RenderSystem.getDevice();
        if (texture==null) {
            pixels=new NativeImage(SIZE,SIZE,true);
            texture=device.createTexture("Nova fog relief",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM,SIZE,SIZE,1,1);
            view=device.createTextureView(texture);
            device.createCommandEncoder().writeToTexture(texture,pixels);
            lastSlope=Integer.MIN_VALUE;
        }
        // Quantizing the slope keeps the same texture between visible changes.
        int slope=Math.round(128*Math.clamp(sunY/Math.max(.01f,Math.abs(sunX)),.04f,4f));
        if (sunX<0) slope=-slope;
        Field field=own==null?current:own;
        if (projecting!=null && projecting.isDone()) {
            var ready=PixelPatch.result(projecting);
            projecting=null;
            device.createCommandEncoder().writeToTexture(texture,pixels);
            uploaded=ready.field;
            lastSlope=ready.slope;
        }
        if (projecting==null && field!=null && (uploaded!=field || lastSlope!=slope)) {
            int angle=slope;
            projecting=Workers.POOL.submit(()->{
                project(field.surface,angle);
                return new Projection(field,angle);
            });
        }
        // Unused translation column of the view rotation. X/Z are in blocks relative to
        // the grid, independent of the drifting coordinates used by the mist.
        // The texture and its origin always belong to the same capture.
        var shown=uploaded;
        transform.setTranslation(shown==null?-WIDTH:(float)(x-shown.x),(float)y,
                shown==null?-WIDTH:(float)(z-shown.z));
        return view;
    }

    private void project(short[] surface,int slope) {
        int step=slope<0?1:-1;
        float drop=2f*Math.abs(slope)/128f;
        for (int z=0;z<SIZE;z++) {
            float crest=UNKNOWN;
            for (int x=step==1?0:SIZE-1;x>=0 && x<SIZE;x+=step) {
                int sample=surface[z*SIZE+x];
                if (sample==UNKNOWN) {
                    pixels.setPixelABGR(x,z,0);
                    crest=UNKNOWN;
                    continue;
                }
                int floor=sample>>1;
                // Fade in new occluders over two chunks at the sunward edge.
                // This prevents an entire valley changing shade on a chunk crossing.
                int edge=step==1?x:SIZE-1-x;
                float caster=floor-Math.max(0,16-edge)*4f;
                crest=Math.max(caster,crest-drop);
                // R+G encodes the full overworld height, B shadow depth at half-block
                // resolution. A distinguishes water (255), land (128) and missing tiles (0).
                int h=Math.clamp(floor+64,0,510);
                int shadow=Math.clamp(Math.round((crest-floor)*2),0,255);
                int mask=(sample&1)==0?0x80000000:0xff000000;
                pixels.setPixelABGR(x,z,mask | shadow<<16 | (h/2)<<8 | (h-h/2));
            }
        }
    }

    @Override public void close() {
        if (projecting!=null) PixelPatch.result(projecting);
        projecting=null;
        if (view!=null) view.close();
        if (texture!=null) texture.close();
        if (pixels!=null) pixels.close();
        view=null;
        texture=null;
        pixels=null;
        uploaded=null;
    }
}
