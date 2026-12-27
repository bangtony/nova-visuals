package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Glassy volumes and floor tiles in the world. Every face is one quad that knows its own size, so the shader draws its
 * even outline and the light that comes in from it. The world is read in the background, a frame only draws.
 */
final class ZoneOverlay {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/zone_overlay");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/zone_overlay"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                    .addAttribute("Face",GpuFormat.RGBA32_FLOAT)
                    .addAttribute("Look",GpuFormat.RGBA8_UNORM).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private static final Matrix4f projection=new Matrix4f();
    private static final Vector4f WHITE=new Vector4f(1,1,1,1);
    private static final Matrix4f NONE=new Matrix4f();

    private ZoneOverlay() {}

    static void projection(Matrix4f matrix) { projection.set(matrix); }
    /** Of the world that is being drawn. */
    static Matrix4f projection() { return projection; }

    /** What a face looks like, all from 0 to 1. The outline is as wide as this part of a block, but never thinner than a pixel. */
    record Look(float fill,float edge,float width,float glow) {
        private int packed() { return part(fill)|part(edge)<<8|part(width)<<16|part(glow)<<24; }
        private static int part(float value) { return Math.round(255*Math.clamp(value,0f,1f)); }
    }

    /** Finished faces relative to a whole block. Nobody changes them again. */
    record Mesh(int x,int y,int z,int[] data,int quads) {
        private boolean same(Mesh other) {
            return other!=null && x==other.x && y==other.y && z==other.z && Arrays.equals(data,other.data);
        }
    }

    /** Collects the faces. Any thread. */
    static final class Builder {
        private static final int VERTEX=9;
        private int[] data=new int[64*4*VERTEX];
        private int at;

        private void vertex(float x,float y,float z,int color,float u,float v,float w,float h,int look) {
            data[at++]=Float.floatToRawIntBits(x);
            data[at++]=Float.floatToRawIntBits(y);
            data[at++]=Float.floatToRawIntBits(z);
            data[at++]=color;
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=Float.floatToRawIntBits(w);
            data[at++]=Float.floatToRawIntBits(h);
            data[at++]=look;
        }
        private static int color(int rgb,float shown) {
            return rgb>>16&255|rgb&0xff00|(rgb&255)<<16|Math.round(255*shown)<<24;
        }

        void floor(float x0,float y,float z0,float x1,float z1,int rgb,Look look) {
            room();
            int color=color(rgb,1),packed=look.packed();
            float w=x1-x0,h=z1-z0;
            vertex(x0,y,z0,color,0,0,w,h,packed);
            vertex(x0,y,z1,color,0,h,w,h,packed);
            vertex(x1,y,z1,color,w,h,w,h,packed);
            vertex(x1,y,z0,color,w,0,w,h,packed);
        }
        /** A tile whose four bytes mean something else to the shader of its feature. */
        void tile(float x0,float y,float z0,float x1,float z1,int meaning) {
            room();
            float w=x1-x0,h=z1-z0;
            vertex(x0,y,z0,meaning,0,0,w,h,0);
            vertex(x0,y,z1,meaning,0,h,w,h,0);
            vertex(x1,y,z1,meaning,w,h,w,h,0);
            vertex(x1,y,z0,meaning,w,0,w,h,0);
        }
        /** Along x or along z, a piece of a face that begins at the ground. An open one has no upper edge, and it is only shown this much there. */
        void wall(float x0,float z0,float x1,float z1,float y0,float y1,float ground,int rgb,Look look,float below,float above,boolean open) {
            room();
            int low=color(rgb,below),high=color(rgb,above),packed=look.packed();
            float w=Math.max(x1-x0,z1-z0),from=y0-ground,to=y1-ground,whole=open?1e4f:to;
            vertex(x0,y0,z0,low,0,from,w,whole,packed);
            vertex(x0,y1,z0,high,0,to,w,whole,packed);
            vertex(x1,y1,z1,high,w,to,w,whole,packed);
            vertex(x1,y0,z1,low,w,from,w,whole,packed);
        }
        void box(float x0,float y0,float z0,float x1,float y1,float z1,int rgb,Look look) {
            floor(x0,y0,z0,x1,z1,rgb,look);
            floor(x0,y1,z0,x1,z1,rgb,look);
            wall(x0,z0,x1,z0,y0,y1,y0,rgb,look,1,1,false);
            wall(x0,z1,x1,z1,y0,y1,y0,rgb,look,1,1,false);
            wall(x0,z0,x0,z1,y0,y1,y0,rgb,look,1,1,false);
            wall(x1,z0,x1,z1,y0,y1,y0,rgb,look,1,1,false);
        }
        /** A round field on the ground around 0 with its outline, and a soft wall of light on the outline. */
        void ring(float y,float r,float up,float down,int rgb,Look field,Look wall) {
            final int parts=96;
            float x0=r,z0=0;
            int color=color(rgb,1),none=color(rgb,0),packed=field.packed(),high=wall.packed();
            for (int i=1;i<=parts;i++) {
                double a=Math.TAU*i/parts;
                float x1=(float)(r*Math.cos(a)),z1=(float)(r*Math.sin(a));
                // The place on the face is how far the outline is, so the shader draws a round one.
                room();
                vertex(0,y,0,color,r,FAR,2*FAR,2*FAR,packed);
                vertex(x0,y,z0,color,0,FAR,2*FAR,2*FAR,packed);
                vertex(x1,y,z1,color,0,FAR,2*FAR,2*FAR,packed);
                vertex(0,y,0,color,r,FAR,2*FAR,2*FAR,packed);
                shade(x0,z0,x1,z1,y,y+up,color,none,high);
                if (down>0) shade(x0,z0,x1,z1,y,y-down,color,none,high);
                x0=x1;
                z0=z1;
            }
        }
        private static final float FAR=1e3f;
        /** A piece of a wall that begins at an outline and fades away from it. */
        private void shade(float x0,float z0,float x1,float z1,float from,float to,int strong,int none,int look) {
            room();
            float tall=Math.abs(to-from);
            vertex(x0,from,z0,strong,FAR,0,2*FAR,2*FAR,look);
            vertex(x0,to,z0,none,FAR,tall,2*FAR,2*FAR,look);
            vertex(x1,to,z1,none,FAR,tall,2*FAR,2*FAR,look);
            vertex(x1,from,z1,strong,FAR,0,2*FAR,2*FAR,look);
        }
        private void room() { if (at+4*VERTEX>data.length) data=Arrays.copyOf(data,2*data.length); }
        Mesh build(int x,int y,int z) { return new Mesh(x,y,z,Arrays.copyOf(data,at),at/(4*VERTEX)); }
    }

    /** On restricted servers acquire one pointed block and keep it only while visible. */
    static final class Focus {
        private BlockPos position;
        private boolean limited;
        private java.lang.ref.WeakReference<ClientLevel> world=new java.lang.ref.WeakReference<>(null);

        BlockPos update(Minecraft mc,Layer layer,Block block,int range,boolean restrict) {
            BlockPos next=null;
            if (restrict) {
                if (mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                        && mc.level.getBlockState(hit.getBlockPos()).is(block)) next=hit.getBlockPos();
                else if (position!=null && world.get()==mc.level && mc.level.getBlockState(position).is(block)
                        && position.distToCenterSqr(mc.player.getX(),mc.player.getEyeY(),mc.player.getZ())<=range*range) {
                    var eye=mc.player.getEyePosition();
                    var ray=mc.level.clip(new ClipContext(eye,Vec3.atCenterOf(position),
                            ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,mc.player));
                    if (ray.getType()==HitResult.Type.BLOCK && ray.getBlockPos().equals(position)) next=position;
                }
            }
            if (restrict!=limited || world.get()!=mc.level || !java.util.Objects.equals(next,position)) layer.close();
            limited=restrict;
            if (world.get()!=mc.level) world=new java.lang.ref.WeakReference<>(mc.level);
            return position=next;
        }

        void clear() { world.clear(); position=null; }
    }

    /** The faces of one feature on the graphics card. Main thread. */
    static final class Layer {
        // The light of a torch and the beam of a beacon change without a change of their chunk.
        private static final long CHECK=120_000_000L,AGAIN=1_500_000_000L;
        private final String label;
        private GpuBuffer buffer;
        private Mesh mesh;
        private Future<Mesh> job;
        private Object wanted;
        private long checked,read;
        private float opacity=1;

        Layer(String label) { this.label=label; }

        /** Several times in a second it is worth asking whether something has changed. */
        boolean due(long now) {
            if (checked!=0 && now-checked<CHECK) return false;
            checked=now;
            return true;
        }
        /** Reads the world anew when the key differs, or when the last look was some time ago. */
        void request(Object key,long now,Supplier<Mesh> reader) {
            if (job!=null || key.equals(wanted) && now-read<AGAIN) return;
            wanted=key;
            read=now;
            job=Workers.POOL.submit(()->{
                // A chunk can be replaced while it is being read.
                for (int attempt=0;attempt<3;attempt++) try { return reader.get(); }
                catch (RuntimeException again) {}
                return null;
            });
        }
        private void collect() {
            if (job==null || !job.isDone()) return;
            Mesh next=null;
            try { next=job.get(); }
            catch (Exception ignored) {}
            job=null;
            if (next!=null && !next.same(mesh)) upload(next);
        }
        void upload(Mesh next) {
            mesh=next;
            if (next.data.length==0) return;
            long size=4L*next.data.length;
            var device=RenderSystem.getDevice();
            if (buffer==null || buffer.size()<size) {
                if (buffer!=null) buffer.close();
                buffer=device.createBuffer(()->label,GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,Math.max(size*3/2/36*36,4*36*32));
            }
            ByteBuffer bytes=MemoryUtil.memAlloc((int)size);
            try {
                bytes.asIntBuffer().put(next.data);
                device.createCommandEncoder().writeToBuffer(buffer.slice(0,size),bytes);
            } finally { MemoryUtil.memFree(bytes); }
        }

        /** Takes over what is ready. Null as long as there is nothing. */
        Mesh current() {
            collect();
            return mesh;
        }
        /** Only the faces, for a pipeline of its own with the same vertices. */
        void emit(RenderPass pass) {
            pass.setVertexBuffer(0,buffer.slice());
            EffectQuads.draw(pass,6*mesh.quads);
        }
        boolean empty() { return mesh==null || mesh.quads==0 || buffer==null; }
        /** Before the pass begins. */
        void prepare() { if (!empty()) EffectQuads.prepare(6*mesh.quads); }
        /** The offset is the one of the block to which the faces belong. */
        void draw(RenderPass pass,GpuBufferSlice projection,Matrix4f view,Vector3f offset) {
            if (empty()) return;
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("Projection",projection);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,opacity==1?WHITE:new Vector4f(1,1,1,opacity),offset,NONE));
            pass.setVertexBuffer(0,buffer.slice());
            EffectQuads.draw(pass,6*mesh.quads);
        }
        private final Vector3f place=new Vector3f();
        void draw(LevelRenderState state,RenderTarget target) {
            collect();
            if (!empty()) draw(state,target,mesh.x,mesh.y,mesh.z,1);
        }
        /** The faces around a place that moves, and how much of them is shown. */
        void draw(LevelRenderState state,RenderTarget target,double x,double y,double z,float shown) {
            collect();
            if (empty() || shown<=0 || target.getColorTextureView()==null || target.getDepthTextureView()==null) return;
            var eye=state.cameraRenderState.pos;
            place.set((float)(x-eye.x),(float)(y-eye.y),(float)(z-eye.z));
            opacity=shown;
            prepare();
            var written=RenderSystem.getDynamicUniforms().writeTransform(projection).slice(0,64);
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->label,target.getColorTextureView(),Optional.empty(),
                    target.getDepthTextureView(),OptionalDouble.empty())) {
                draw(pass,written,RenderSystem.getModelViewMatrixCopy(),place);
            }
        }

        void close() {
            if (job!=null) job.cancel(false);
            if (buffer!=null) buffer.close();
            buffer=null;
            mesh=null;
            job=null;
            wanted=null;
            checked=0;
        }
    }

    /** The changes of all chunks around a place. */
    static long revision(int x,int z,int range) {
        long sum=0;
        for (int cx=x-range>>4;cx<=x+range>>4;cx++) for (int cz=z-range>>4;cz<=z+range>>4;cz++) sum+=TerrainChanges.revision(cx,cz);
        return sum;
    }
    /** What a mesh depends on. The settings are the numbers that change its look. */
    record Key(ClientLevel level,int x,int y,int z,long revision,int rgb,int settings) {}
}
