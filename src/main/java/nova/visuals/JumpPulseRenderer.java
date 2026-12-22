package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import static nova.visuals.JumpPulse.Param.*;

/** A short-lived decal built from the exposed terrain at takeoff or touch-down. */
public final class JumpPulseRenderer implements AutoCloseable {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/jump_pulse");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/jump_pulse"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGBA32_FLOAT)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(true).build();

    private static final Direction[] SIDES=Direction.values();
    private static final int QUAD_BYTES=4*6*Float.BYTES;

    // Keep the model's winding, atlas UVs and random offset. Back-face culling
    // lets a double-sided flower receive the pulse only once per visible petal.
    private record Face(float x,float y,float z,BakedQuad quad) {
        void write(ByteBuffer out) {
            boolean cutout=quad.materialInfo().layer()!=ChunkSectionLayer.SOLID;
            int face=cutout?3:switch(quad.direction().getAxis()) {
                case X -> 1;
                case Z -> 2;
                case Y -> 0;
            };
            for(int index=0;index<4;index++) {
                var p=quad.position(index);
                long uv=quad.packedUV(index);
                out.putFloat(x+p.x()).putFloat(y+p.y()).putFloat(z+p.z()).putFloat(face);
                out.putFloat(UVPair.unpackU(uv)).putFloat(UVPair.unpackV(uv));
            }
        }
    }
    private record Look(int style,int core,int edge,int radius,int waves,float speed,float width,float glow,float opacity,boolean landing) {
        static Look current(int style) {
            return new Look(style,JumpPulse.swatch(style,0),JumpPulse.swatch(style,1),RADIUS.value,WAVES.value,
                    SPEED.value*.01f,WIDTH.value*.01f,GLOW.value*.01f,OPACITY.value*.01f,JumpPulse.landing);
        }
        // One traversal per crest, with the same stagger as the shader.
        float duration() { return 1f+(waves-1)*.24f; }
    }
    private record Surface(Vec3 center,Look look,long tick,ByteBuffer mesh,int quads) {}
    private record Pulse(Vec3 center,Look look,double start,GpuBuffer mesh,int vertices) {
        float age(double now) { return (float)((now-start)*.05*look.speed); }
    }
    private static final ConcurrentLinkedQueue<Surface> pending=new ConcurrentLinkedQueue<>();
    // Raised when the renderer closes, so that a late surface never reaches another world.
    private static volatile int generation;
    private final ArrayDeque<Pulse> pulses=new ArrayDeque<>();
    private GpuBuffer plane;
    private double clock,previous=Double.NaN;

    public static boolean enabled() { return JumpPulse.enabled && OPACITY.value>0; }
    public static boolean landingMode() { return JumpPulse.landing; }

    public static void trigger(LocalPlayer player,Vec3 center) {
        var level=player.level();
        Look look=Look.current(JumpPulse.style);
        var models=Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        long tick=level.getGameTime();
        int owner=generation;
        Workers.POOL.execute(()->{
            for(int i=0;i<3;i++) try {
                collect(level,center,look,models,tick,owner);
                return;
            } catch(RuntimeException ignored) {
                // A block changed while it was being read. Read the surface again.
            }
        });
    }

    /** Builds the surface around one jump on a worker thread. */
    private static void collect(Level level,Vec3 center,Look look,BlockStateModelSet models,long tick,int owner) {
        int base=(int)Math.floor(center.y+.001);
        var pos=new BlockPos.MutableBlockPos();
        var neighbor=new BlockPos.MutableBlockPos();
        var random=RandomSource.create(0L);
        var parts=new ArrayList<BlockStateModelPart>();
        var faces=new ArrayList<Face>();
        // All world reads happen once per event. Never fill gaps between islands.
        for(int x=(int)Math.floor(center.x-look.radius);x<=center.x+look.radius;x++) {
            for(int z=(int)Math.floor(center.z-look.radius);z<=center.z+look.radius;z++) {
                float u=(float)(x-center.x),v=(float)(z-center.z);
                double dx=Math.max(0,Math.abs(u+.5)-.5),dz=Math.max(0,Math.abs(v+.5)-.5);
                if(dx*dx+dz*dz>look.radius*look.radius) continue;
                // Include every exposed layer, even non-colliding decorations.
                for(int y=base-3;y<=base+2;y++) {
                    pos.set(x,y,z);
                    var block=level.getBlockState(pos);
                    if(block.isAir() || block.getRenderShape()!=RenderShape.MODEL) continue;
                    parts.clear();
                    random.setSeed(block.getSeed(pos));
                    models.get(block).collectParts(random,parts);
                    var shift=block.getOffset(pos);
                    float ax=u+(float)shift.x,ay=(float)(y-center.y+shift.y),az=v+(float)shift.z;
                    for(var part:parts) {
                        for(var quad:part.getQuads(null)) faces.add(new Face(ax,ay,az,quad));
                        for(var side:SIDES) {
                            var quads=part.getQuads(side);
                            if(quads.isEmpty()) continue;
                            neighbor.setWithOffset(pos,side);
                            if(Block.shouldRenderFace(block,level.getBlockState(neighbor),side))
                                for(var quad:quads) faces.add(new Face(ax,ay,az,quad));
                        }
                    }
                }
            }
        }
        if(faces.isEmpty()) return;
        var mesh=ByteBuffer.allocateDirect(faces.size()*QUAD_BYTES).order(ByteOrder.nativeOrder());
        for(Face face:faces) face.write(mesh);
        if(owner==generation) pending.add(new Surface(center,look,tick,mesh.flip(),faces.size()));
    }

    public void prepare(LevelRenderState state) {
        if(!enabled()) {
            if(!pulses.isEmpty() || !pending.isEmpty()) close();
            return;
        }
        double now=state.gameTime+(double)state.worldPartialTicks;
        if(Double.isFinite(previous)) clock+=Math.clamp(now-previous,0.,4.);
        previous=now;
        for(var it=pulses.iterator();it.hasNext();) {
            var pulse=it.next();
            if(pulse.look.landing!=landingMode() || pulse.age(clock)>=pulse.look.duration()) {
                it.remove();
                pulse.mesh.close();
            }
        }
        // Multiple ticks can finish between frames. Preserve each contact,
        // including its relative age, and retire buffers only on expiry.
        for(Surface jump;(jump=pending.poll())!=null;) {
            if(jump.look.landing!=landingMode()) continue;
            double lag=Math.max(0,state.gameTime-jump.tick);
            if(lag*.05*jump.look.speed>=jump.look.duration()) continue;
            EffectQuads.prepare(jump.quads*6);
            var mesh=RenderSystem.getDevice().createBuffer(()->"Nova jump surface",GpuBuffer.USAGE_VERTEX,jump.mesh);
            pulses.addLast(new Pulse(jump.center,jump.look,clock-lag,mesh,jump.quads*6));
        }
    }

    public void draw(LevelRenderState state,RenderPass pass) {
        if(pulses.isEmpty()) return;
        var eye=state.cameraRenderState.pos;
        var view=RenderSystem.getModelViewMatrixCopy();
        for(var pulse:pulses) {
            Vec3 c=pulse.center;
            var offset=new Vector3f((float)(c.x-eye.x),(float)(c.y-eye.y),(float)(c.z-eye.z));
            drawMesh(pass,view,offset,pulse.mesh,pulse.vertices,pulse.look,pulse.age(clock),
                    (float)(c.x-Math.floor(c.x)),(float)(c.z-Math.floor(c.z)),(float)(c.y-Math.floor(c.y)),0);
        }
    }

    void preview(RenderPass pass,int style,Matrix4f view,double phase) {
        Look look=Look.current(style);
        drawMesh(pass,view,new Vector3f(),plane(),6,look,(float)(phase%look.duration()),.5f,.5f,0,look.radius*1.15f);
    }
    /** One wave on the floor of the studio, this many seconds after the contact. It is as large as in the world. */
    void studio(RenderPass pass,Matrix4f view,Vector3f offset,double seconds) {
        Look look=Look.current(JumpPulse.style);
        double age=seconds*look.speed;
        if(age<0 || age>=look.duration()) return;
        float size=look.radius*1.15f;
        // The plane is two blocks wide. A negative size leaves out the faint floor of the gallery.
        drawMesh(pass,new Matrix4f(view).scale(size,1,size),new Vector3f(offset.x/size,offset.y,offset.z/size),
                plane(),6,look,(float)age,.5f,.5f,0,-size);
    }
    private GpuBuffer plane() {
        if(plane==null) {
            var bytes=MemoryUtil.memAlloc(QUAD_BYTES);
            try {
                for(int i=0;i<4;i++)
                    bytes.putFloat(i<2?-1:1).putFloat(0).putFloat(i==0||i==3?-1:1)
                         .putFloat(0).putFloat(0).putFloat(0);
                plane=RenderSystem.getDevice().createBuffer(()->"Nova pulse preview",GpuBuffer.USAGE_VERTEX,bytes.flip());
            } finally {
                MemoryUtil.memFree(bytes);
            }
        }
        return plane;
    }

    private void drawMesh(RenderPass pass,Matrix4f view,Vector3f offset,GpuBuffer mesh,int vertices,Look look,float age,
                          float centerX,float centerZ,float centerY,float previewSize) {
        int a=look.core,b=look.edge;
        // DynamicGpuData caches the previous transform by reference and compares
        // it to the next one. Never mutate an already submitted draw's inputs.
        var color=new Vector4f((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,age);
        var params=new Matrix4f().m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(look.style)
              .m10(look.radius).m11(look.width).m12(look.waves).m13(look.glow)
              .m20(centerX).m21(centerZ).m22(look.opacity).m23(previewSize).m30(centerY);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,color,offset,params));
        pass.setVertexBuffer(0,mesh.slice());
        EffectQuads.draw(pass,vertices);
    }

    void releasePreview() {
        if(plane!=null) { plane.close(); plane=null; }
    }

    @Override public void close() {
        generation++;
        pending.clear();
        while(!pulses.isEmpty()) pulses.removeFirst().mesh.close();
        releasePreview();
        previous=Double.NaN;
    }
}
