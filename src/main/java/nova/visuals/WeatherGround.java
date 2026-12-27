package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Future;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import org.lwjgl.system.MemoryUtil;

/**
 * What lies open to the sky, for the shaders of the weather: one point for every column of blocks. The place of a column
 * repeats every 1024 blocks, so walking moves nothing, only new chunks are written. See weather.glsl for the four numbers.
 */
final class WeatherGround {
    static final int SIZE=1024,CHUNKS=SIZE/16;
    static final int NONE=0,SOLID=1,LEAVES=2,WATER=3,WARM=4;
    private static final int RUN=3,PLANT=1<<8,TALL=1<<9,THIN=1<<10,SNOWY=1<<11,GRASS=1<<12;
    /** Chunks in one job, and those that go to the graphics card in one frame. */
    private static final int JOB=48,FRAME=12;
    private static final int BYTES=16*16*8;

    /** One chunk for the texture, and the columns whose top is another one than before. */
    private record Tile(int x,int z,ByteBuffer data) {}
    private record Batch(Tile[] tiles,int count,long[] fresh,int freshCount,boolean more) {}

    private GpuTexture texture;
    private GpuTextureView view;
    private Future<Batch> reading;
    private Batch batch;
    private int sent;
    private long next;
    private ClientLevel level;

    // Only the job reads and writes these. There is one at a time.
    private final LevelChunkMark[] marks=new LevelChunkMark[CHUNKS*CHUNKS];
    private final short[] tops=new short[SIZE*SIZE];
    private final Reference2IntOpenHashMap<BlockState> shapes=new Reference2IntOpenHashMap<>();
    private record LevelChunkMark(WeakReference<LevelChunk> chunk,int revision) {}
    /** Needed at the first frame of the weather. */
    static final List<Class<?>> CLASSES=List.of(Tile.class,Batch.class,LevelChunkMark.class,SplitPass.class,EffectQuads.class);

    GpuTextureView view() { return view; }

    private void create() {
        if (texture!=null) return;
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova weather ground",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA16_UNORM,SIZE,SIZE,1,1);
        view=device.createTextureView(texture);
        device.createCommandEncoder().clearColorTexture(texture,new org.joml.Vector4f(0,0,0,0));
    }

    /** Main thread, outside of a render pass. The columns that have just come under the sky go to the second one. */
    void update(ClientLevel now,double x,double z,int distance,java.util.function.LongConsumer fresh) {
        if (now!=level) {
            finish();
            Arrays.fill(marks,null);
            level=now;
            if (texture!=null) RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture,new org.joml.Vector4f(0,0,0,0));
        }
        create();
        long time=System.nanoTime();
        if (batch==null && reading!=null && reading.isDone()) {
            batch=PixelPatch.result(reading);
            reading=null;
            sent=0;
            for (int i=0;i<batch.freshCount;i++) fresh.accept(batch.fresh[i]);
            next=batch.more?time:time+60_000_000L;
        }
        if (batch!=null) {
            var encoder=RenderSystem.getDevice().createCommandEncoder();
            for (int i=0;i<FRAME && sent<batch.count;i++) {
                var tile=batch.tiles[sent];
                encoder.writeToTexture(texture,tile.data,0,0,(tile.x&CHUNKS-1)*16,(tile.z&CHUNKS-1)*16,16,16);
                MemoryUtil.memFree(tile.data);
                batch.tiles[sent++]=null;
            }
            if (sent==batch.count) batch=null;
        }
        if (reading==null && batch==null && time-next>=0) {
            int cx=(int)Math.floor(x/16),cz=(int)Math.floor(z/16),far=Math.min(CHUNKS/2-1,distance+1);
            reading=Workers.POOL.submit(()->read(now,cx,cz,far));
        }
    }

    // ---- Worker thread ----
    private Batch read(ClientLevel level,int cx,int cz,int far) {
        var tiles=new Tile[JOB];
        var fresh=new long[256];
        int count=0,changed=0;
        boolean more=false;
        var chunks=level.getChunkSource();
        var pos=new BlockPos.MutableBlockPos();
        // From the player outward, ring by ring.
        search:for (int ring=0;ring<=far;ring++) for (int dz=-ring;dz<=ring;dz++) for (int dx=-ring;dx<=ring;dx+=Math.abs(dz)==ring || ring==0?1:2*ring) {
            int x=cx+dx,z=cz+dz,slot=(z&CHUNKS-1)*CHUNKS+(x&CHUNKS-1),revision=TerrainChanges.revision(x,z);
            var chunk=chunks.getChunk(x,z,ChunkStatus.FULL,false);
            if (chunk==null) continue;
            var mark=marks[slot];
            boolean same=mark!=null && mark.chunk.get()==chunk;
            if (same && mark.revision==revision) continue;
            if (count==JOB) {
                more=true;
                break search;
            }
            var data=MemoryUtil.memAlloc(BYTES).order(ByteOrder.nativeOrder());
            try {
                if (!chunk.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING)) {
                    MemoryUtil.memFree(data);
                    continue;
                }
                for (int v=0;v<16;v++) for (int u=0;u<16;u++) {
                    int top=column(level,chunk,pos,u,v,data),at=((z&CHUNKS-1)*16+v)*SIZE+(x&CHUNKS-1)*16+u;
                    if (same && Math.abs((tops[at]&0xffff)-top)>2 && changed<fresh.length) fresh[changed++]=(long)(x*16+u)<<32|(z*16+v)&0xffffffffL;
                    tops[at]=(short)top;
                }
                tiles[count++]=new Tile(x,z,data.flip());
                marks[slot]=new LevelChunkMark(new WeakReference<>(chunk),revision);
            } catch (RuntimeException e) {
                // The chunk was replaced while it was being read. The next job reads it again.
                MemoryUtil.memFree(data);
                marks[slot]=null;
            }
        }
        // More at once is an explosion or a command. Its place then simply has the snow of the others.
        return new Batch(tiles,count,fresh,changed==fresh.length?0:changed,more);
    }

    private int column(ClientLevel level,LevelChunk chunk,BlockPos.MutableBlockPos pos,int u,int v,ByteBuffer out) {
        int low=level.getMinY(),x=chunk.getPos().getMinBlockX()+u,z=chunk.getPos().getMinBlockZ()+v;
        int y=chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING).getFirstAvailable(u,v)-1;
        if (y<low) {
            out.putLong(0);
            return 0;
        }
        var state=chunk.getBlockState(pos.set(x,y,z));
        int kind,bits=0,ground=y,run=0;
        if (state.getBlock() instanceof LeavesBlock) {
            kind=LEAVES;
            while (run<31 && y-run>=low && chunk.getBlockState(pos.set(x,y-run,z)).getBlock() instanceof LeavesBlock) run++;
            ground=chunk.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES)
                    ?chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES).getFirstAvailable(u,v)-1:y-run;
            ground=Math.max(low,Math.min(ground,y-run));
        } else kind=kind(state);
        // What stands on the ground: a layer of snow is a part of it, a plant is not.
        var floor=ground==y?state:chunk.getBlockState(pos.set(x,ground,z));
        int shape=shape(level,floor,pos.set(x,ground,z)),high=(ground-low)*16+(shape&31);
        if ((shape&32)!=0) bits|=THIN;
        if (floor.is(Blocks.GRASS_BLOCK)) bits|=GRASS;
        var above=chunk.getBlockState(pos.set(x,ground+1,z));
        if (above.getBlock() instanceof SnowLayerBlock) {
            high=(ground+1-low)*16+2*above.getValue(SnowLayerBlock.LAYERS);
            bits|=SNOWY;
        } else if (!above.isAir() && above.getFluidState().isEmpty() && !(above.getBlock() instanceof LeavesBlock)) {
            bits|=PLANT;
            if (above.getBlock() instanceof DoublePlantBlock) bits|=TALL;
        }
        int top=ground==y?high:(y+1-low)*16;
        int lamp=level.getBrightness(LightLayer.BLOCK,pos.set(x,y+1,z)),below=ground==y?lamp:level.getBrightness(LightLayer.BLOCK,pos.set(x,ground+1,z));
        out.putShort((short)top).putShort((short)high).putShort((short)(kind|run<<RUN|bits)).putShort((short)(lamp|below<<4));
        return top;
    }
    private static int kind(BlockState state) {
        var fluid=state.getFluidState().getType();
        if (fluid==Fluids.WATER || fluid==Fluids.FLOWING_WATER) return WATER;
        // Nothing stays on lava, fire and lamps.
        return !state.getFluidState().isEmpty() || state.getLightEmission()>=12?WARM:SOLID;
    }
    /** How high the block is, in sixteenths, and 32 when one can see the ground beside it. */
    private int shape(BlockGetter level,BlockState state,BlockPos pos) {
        int known=shapes.getOrDefault(state,-1);
        if (known>=0) return known;
        var shape=state.getShape(level,pos);
        int found=16;
        if (!shape.isEmpty()) {
            var box=shape.bounds();
            found=Math.clamp((int)Math.round(16*shape.max(Direction.Axis.Y)),1,16);
            if (state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock
                    || box.minX>.01 || box.maxX<.99 || box.minZ>.01 || box.maxZ<.99) found|=32;
        }
        shapes.put(state,found);
        return found;
    }

    /** A piece of land of the settings window, already finished. */
    void land(ByteBuffer data,int side) {
        create();
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture,data,0,0,0,0,side,side);
    }
    static void put(ByteBuffer out,int top,int ground,int kind,int run,boolean plant,boolean grass,int lamp) {
        out.putShort((short)top).putShort((short)ground).putShort((short)(kind|run<<RUN|(plant?PLANT:0)|(grass?GRASS:0))).putShort((short)(lamp|lamp<<4));
    }

    private void finish() {
        if (reading!=null) {
            batch=PixelPatch.result(reading);
            reading=null;
            sent=0;
        }
        if (batch!=null) while (sent<batch.count) MemoryUtil.memFree(batch.tiles[sent++].data);
        batch=null;
        next=0;
    }
    void close() {
        finish();
        Arrays.fill(marks,null);
        level=null;
        if (view!=null) view.close();
        if (texture!=null) texture.close();
        view=null;
        texture=null;
    }
}
