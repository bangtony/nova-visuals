package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;

/** Builds the mesh of one map tile on a worker thread. It only reads the world.
 * A block that changes meanwhile raises the tile's revision, which rebuilds it. */
final class MapMesher {
    static final int STRIDE=32;
    // The camera can turn to see any side, but never sees undersides.
    private static final Direction[] FACES={Direction.UP,Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST};
    private static final int BORDER=4,PITCH=16+BORDER+1;
    private final ArrayList<BlockStateModelPart> parts=new ArrayList<>();
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos neighbor=new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos lightPos=new BlockPos.MutableBlockPos();
    private final RandomSource random=RandomSource.create(0);
    private final int[] heights=new int[PITCH*PITCH],blockers=new int[PITCH*PITCH];
    private final float[] corners=new float[4];
    private final int[] surfaceLightLevels=new int[PITCH*PITCH],cornerLights=new int[4];
    private int tileX,tileZ;
    /** The finished mesh, ready to copy to the GPU: first what any heading can see, then the sides, one group after another. */
    ByteBuffer vertices=allocate(256*1024);
    /** The groups of the mesh: everything else, then the quads that face exactly south, west, north and east. */
    static final int GROUPS=5;
    final int[] quads=new int[GROUPS];
    private ByteBuffer unsorted=allocate(256*1024);
    private byte[] groups=new byte[2048];
    private int count;
    ClientLevel level;
    BlockStateModelSet models;
    int ceiling;

    private static ByteBuffer allocate(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }

    // Cache sky exposure separately from local light. Time of day and weather
    // are applied by the live game lightmap without rebuilding these meshes.
    private int lightAt(int x,int y,int z) {
        lightPos.set(x,y,z);
        return level.getBrightness(LightLayer.BLOCK,lightPos)
                | level.getBrightness(LightLayer.SKY,lightPos)<<8;
    }

    /** Returns the signature of everything the mesh depends on. Builds nothing when it is still the known one. */
    long build(LevelChunk chunk,int cx,int cz,long known) {
        vertices.clear();
        unsorted.clear();
        count=0;
        java.util.Arrays.fill(quads,0);
        int x0=cx*16,z0=cz*16;
        // The same four-block light footprint on both sides of a chunk boundary.
        long signature=1;
        for(int z=-BORDER;z<=16;z++) for(int x=-BORDER;x<=16;x++) {
            int wx=x0+x,wz=z0+z;
            boolean inner=(x|z)>=0 && x<16 && z<16;
            var source=inner?chunk:MapTerrain.chunk(level,wx>>4,wz>>4);
            int y=MapTerrain.top(level,source,wx,wz,ceiling,pos);
            int i=(z+BORDER)*PITCH+x+BORDER;
            heights[i]=y;
            // Flowers and tall grass should not cast full-block shadows.
            int solid=y;
            while(solid>=level.getMinY() && solid>y-3) {
                var state=source.getBlockState(pos.set(wx,solid,wz));
                if(state.isSolidRender() || state.is(BlockTags.LEAVES)) break;
                solid--;
            }
            blockers[i]=solid;
            signature=(signature*31+y)*31+solid;
            if(x>=-1 && z>=-1) {
                int light=y<level.getMinY()?0:lightAt(wx,y+1,wz);
                surfaceLightLevels[i]=light;
                signature=signature*31+light;
            }
            if(inner && y>=level.getMinY()) {
                signature=signature*31+Block.getId(chunk.getBlockState(pos.set(wx,y,wz)));
                signature=signature*31+Block.getId(chunk.getBlockState(pos.set(wx,y-1,wz)));
            }
        }
        if(signature==known) return signature;
        tileX=cx&31;
        tileZ=cz&31;
        for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
            int i=(z+BORDER)*PITCH+x+BORDER;
            int top=heights[i];
            if(top<level.getMinY()) continue;
            int low=Math.min(Math.min(heights[i-1],heights[i+1]),Math.min(heights[i-PITCH],heights[i+PITCH]));
            int limit=Math.max(level.getMinY(),top-48);
            float shade=surfaceLight(i,Math.max(top-2,blockers[i]));
            int source=chunk.getBlockState(pos.set(x0+x,top,z0+z)).getLightEmission();
            for(int y=top;y>=limit;y--) {
                pos.set(x0+x,y,z0+z);
                var block=chunk.getBlockState(pos);
                if(block.isAir()) continue;
                if(block.getRenderShape()==RenderShape.MODEL) {
                    model(block,x,y,z,shade*(y<top-2?.84f:1f),y==top,y==top-1?source:0);
                } else if(!block.getFluidState().isEmpty()) {
                    liquid(chunk,block,x,y,z,shade);
                    break;
                }
                if(block.isSolidRender() && y<=low) {
                    // A bridge or canopy can sit above a second visible surface.
                    // Skip solid interiors, then keep the ground beneath the gap.
                    int floor=Math.max(limit,y-8);
                    int next=y-1;
                    while(next>=floor && chunk.getBlockState(pos.setY(next)).isSolidRender()) next--;
                    if(next<floor) break;
                    y=next+1;
                }
            }
        }
        sort();
        return signature;
    }

    /** Puts the quads of a group together and keeps their order, so that overlays stay on top. */
    private void sort() {
        int size=4*STRIDE;
        if(vertices.capacity()<count*size) vertices=allocate(unsorted.capacity());
        int[] next=new int[GROUPS];
        for(int g=1;g<GROUPS;g++) next[g]=next[g-1]+quads[g-1];
        for(int i=0;i<count;i++) vertices.put(next[groups[i]]++*size,unsorted,i*size,size);
        vertices.limit(count*size);
    }

    /** The group of a quad, or -1 for one that looks straight down, which the map never shows. */
    private static int group(BakedQuad quad) {
        var a=quad.position(0);
        boolean x=true,y=true,z=true;
        for(int i=1;i<4;i++) {
            var b=quad.position(i);
            x&=a.x()==b.x();
            y&=a.y()==b.y();
            z&=a.z()==b.z();
        }
        return switch(quad.direction()) {
            case DOWN -> y?-1:0;
            case SOUTH -> z?1:0;
            case WEST -> x?2:0;
            case NORTH -> z?3:0;
            case EAST -> x?4:0;
            default -> 0;
        };
    }

    // A short penumbra anchored to the terrain, plus contact darkening at
    // shared corners. Bake both into the vertex colours when the tile changes.
    private float surfaceLight(int i,int y) {
        float shade=0;
        for(int step=1;step<=BORDER;step++) {
            int p=i-step-(step*3/4)*PITCH;
            float ray=y+.65f*step;
            float a=Math.clamp(blockers[p]-ray+.5f,0,1);
            float b=Math.clamp(blockers[p-PITCH]-ray+.5f,0,1);
            shade=Math.max(shade,(.55f*a+.45f*b)*(.28f-.044f*step));
        }
        for(int c=0;c<4;c++) {
            int dx=(c&1)==0?-1:1,dz=(c&2)==0?-PITCH:PITCH;
            int sides=(blockers[i+dx]>y?1:0)+(blockers[i+dz]>y?1:0);
            corners[c]=1-.067f*sides-(blockers[i+dx+dz]>y?.038f:0);
            // Blend only across continuous surfaces. Two 4-bit levels packed
            // a byte apart can be summed eight times without carrying.
            int sum=surfaceLightLevels[i]*5+adjacentLight(i,i+dx)
                    +adjacentLight(i,i+dz)+adjacentLight(i,i+dx+dz);
            cornerLights[c]=(sum&255)*17/8 | ((sum>>8)*17/8)<<8;
        }
        return 1-shade;
    }

    private int adjacentLight(int i,int j) {
        return surfaceLightLevels[heights[i]==heights[j]?j:i];
    }

    private void model(BlockState block,int x,int y,int z,float shade,boolean surface,int above) {
        parts.clear();
        random.setSeed(block.getSeed(pos));
        models.get(block).collectParts(random,parts);
        var offset=block.getOffset(pos);
        float u=x+(float)offset.x,v=y+(float)offset.y,w=z+(float)offset.z;
        for(var part:parts) {
            for(var quad:part.getQuads(null)) face(quad,block,u,v,w,shade,surface,above);
            for(var side:FACES) {
                var quads=part.getQuads(side);
                if(quads.isEmpty()) continue;
                neighbor.setWithOffset(pos,side);
                if(neighbor.getY()<=ceiling && !Block.shouldRenderFace(block,level.getBlockState(neighbor),side))
                    continue;
                for(var quad:quads) face(quad,block,u,v,w,shade,surface,above);
            }
        }
    }

    private void reserve(int group) {
        if(unsorted.remaining()<4*STRIDE)
            unsorted=allocate(unsorted.capacity()*2).put(unsorted.flip());
        if(count==groups.length) groups=java.util.Arrays.copyOf(groups,count*2);
        groups[count++]=(byte)group;
        quads[group]++;
    }

    private void face(BakedQuad quad,BlockState block,float x,float y,float z,float brightness,
                      boolean surface,int above) {
        int group=group(quad);
        if(group<0) return;
        var material=quad.materialInfo();
        int tint=-1;
        if(material.isTinted()) {
            var source=Minecraft.getInstance().getBlockColors().getTintSource(block,material.tintIndex());
            if(source!=null) tint=source.colorInWorld(block,level,pos);
        }
        boolean top=quad.direction()==Direction.UP;
        int light=0;
        if(!top || !surface) {
            var face=block.isSolidRender()?neighbor.setWithOffset(pos,quad.direction()):pos;
            light=lightAt(face.getX(),face.getY(),face.getZ())*17;
        }
        int emission=block.getLightEmission();
        float shade=brightness*switch(quad.direction()) {
            case UP -> 1f;
            case NORTH,WEST -> .81f;
            default -> .61f;
        };
        reserve(group);
        for(int index=0;index<4;index++) {
            var p=quad.position(index);
            long uv=quad.packedUV(index);
            int corner=(p.x()>.5f?1:0)+(p.z()>.5f?2:0);
            float ambient=top?corners[corner]:(.82f+.18f*p.y());
            vertex(x+p.x(),y+p.y(),z+p.z(),shade*ambient,
                    UVPair.unpackU(uv),UVPair.unpackV(uv),tint,top && surface?cornerLights[corner]:light,
                    emission,top?above:0);
        }
    }

    private void liquid(LevelChunk chunk,BlockState block,int x,int y,int z,float light) {
        var fluid=block.getFluidState();
        boolean water=fluid.getType()==Fluids.WATER || fluid.getType()==Fluids.FLOWING_WATER;
        int color=water?BiomeColors.getAverageWaterColor(level,pos):0xff711b;
        if(water) color=net.minecraft.util.ARGB.scaleRGB(color,light);
        int depth=1;
        while(depth<16 && !chunk.getFluidState(pos.getX(),y-depth,pos.getZ()).isEmpty()) depth++;
        reserve(0);
        for(int i=0;i<4;i++) {
            float dx=i<2?0:1,dz=i==0||i==3?0:1;
            // Periodic coordinates stay fixed to the world even at large positions.
            vertex(x+dx,y+fluid.getOwnHeight(),z+dz,water?-depth:-32,
                    (pos.getX()&255)+dx,(pos.getZ()&255)+dz,color,
                    cornerLights[(int)dx+2*(int)dz],block.getLightEmission(),0);
        }
    }

    private void vertex(float x,float y,float z,float shade,float u,float v,int tint,
                        int levels,int emission,int above) {
        unsorted.putFloat(x).putFloat(y).putFloat(z).putFloat(shade).putFloat(u).putFloat(v)
                .put((byte)(tint>>16)).put((byte)(tint>>8)).put((byte)tint).put((byte)tileX)
                .put((byte)levels).put((byte)(levels>>8)).put((byte)(emission | above<<4)).put((byte)tileZ);
    }
}
