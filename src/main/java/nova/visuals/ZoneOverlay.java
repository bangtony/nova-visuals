package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Shared single-draw translucent 3D box/outline overlay renderer.
 * World geometry is built on background threads relative to an integer origin
 * and uploaded to one GPU vertex buffer; per-frame rendering only updates the
 * 80-byte view+offset uniform and submits one draw call.
 */
final class ZoneOverlay {
    static final int FLOATS_PER_VERTEX=7; // x,y,z, r,g,b,a
    static final int BYTES_PER_VERTEX=FLOATS_PER_VERTEX*Float.BYTES;
    private static final int DATA_BYTES=80; // mat4 ViewMat + vec4 Offset

    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/zone_overlay");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/zone_overlay"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA32_FLOAT).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("ZoneData",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private static final Matrix4f proj=new Matrix4f();
    private static GpuBuffer projBuf, dataBuf;
    private static final ByteBuffer projBytes=ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static final ByteBuffer dataBytes=ByteBuffer.allocateDirect(DATA_BYTES).order(ByteOrder.nativeOrder());

    private ZoneOverlay() {}

    /** Immutable mesh snapshot produced off-thread. */
    static final class Mesh {
        final double originX,originY,originZ;
        final float[] vertices;
        final int vertexCount;
        Mesh(double ox,double oy,double oz,float[] vertices,int vertexCount) {
            this.originX=ox;
            this.originY=oy;
            this.originZ=oz;
            this.vertices=vertices;
            this.vertexCount=vertexCount;
        }
    }

    /** Growable float buffer for off-thread triangle emission. */
    static final class Builder {
        private float[] data;
        private int floats;

        Builder(int initialQuads) {
            data=new float[Math.max(64,initialQuads*6*FLOATS_PER_VERTEX)];
        }

        private void ensure(int extraFloats) {
            if (floats+extraFloats<=data.length) return;
            int next=Math.max(data.length<<1,floats+extraFloats);
            float[] copy=new float[next];
            System.arraycopy(data,0,copy,0,floats);
            data=copy;
        }

        private void vert(float x,float y,float z,float r,float g,float b,float a) {
            int i=floats;
            data[i]=x; data[i+1]=y; data[i+2]=z;
            data[i+3]=r; data[i+4]=g; data[i+5]=b; data[i+6]=a;
            floats=i+FLOATS_PER_VERTEX;
        }

        void quad(float x0,float y0,float z0,float x1,float y1,float z1,
                  float x2,float y2,float z2,float x3,float y3,float z3,
                  int rgb,float alpha) {
            if (alpha<=0.004f) return;
            float r=(rgb>>16&255)/255f, g=(rgb>>8&255)/255f, b=(rgb&255)/255f;
            ensure(6*FLOATS_PER_VERTEX);
            vert(x0,y0,z0,r,g,b,alpha);
            vert(x1,y1,z1,r,g,b,alpha);
            vert(x2,y2,z2,r,g,b,alpha);
            vert(x0,y0,z0,r,g,b,alpha);
            vert(x2,y2,z2,r,g,b,alpha);
            vert(x3,y3,z3,r,g,b,alpha);
        }

        void filledBox(float x0,float y0,float z0,float x1,float y1,float z1,int rgb,float alpha) {
            if (alpha<=0.004f) return;
            // Slight inset prevents z-fighting with coplanar faces.
            quad(x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1, rgb,alpha); // bottom
            quad(x0,y1,z0, x0,y1,z1, x1,y1,z1, x1,y1,z0, rgb,alpha); // top
            quad(x0,y0,z0, x0,y1,z0, x1,y1,z0, x1,y0,z0, rgb,alpha); // north
            quad(x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1, rgb,alpha); // south
            quad(x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0, rgb,alpha); // west
            quad(x1,y0,z0, x1,y1,z0, x1,y1,z1, x1,y0,z1, rgb,alpha); // east
        }

        void edgeBeam(float x0,float y0,float z0,float x1,float y1,float z1,float halfW,int rgb,float alpha) {
            // Axis-aligned thin prism so outlines stay sharp on all GPUs/Vulkan/OpenGL.
            float ax=Math.min(x0,x1)-halfW, bx=Math.max(x0,x1)+halfW;
            float ay=Math.min(y0,y1)-halfW, by=Math.max(y0,y1)+halfW;
            float az=Math.min(z0,z1)-halfW, bz=Math.max(z0,z1)+halfW;
            filledBox(ax,ay,az,bx,by,bz,rgb,alpha);
        }

        void outlineBox(float x0,float y0,float z0,float x1,float y1,float z1,float halfW,int rgb,float alpha) {
            if (alpha<=0.004f) return;
            // Bottom 4
            edgeBeam(x0,y0,z0, x1,y0,z0, halfW, rgb, alpha);
            edgeBeam(x0,y0,z1, x1,y0,z1, halfW, rgb, alpha);
            edgeBeam(x0,y0,z0, x0,y0,z1, halfW, rgb, alpha);
            edgeBeam(x1,y0,z0, x1,y0,z1, halfW, rgb, alpha);
            // Top 4
            edgeBeam(x0,y1,z0, x1,y1,z0, halfW, rgb, alpha);
            edgeBeam(x0,y1,z1, x1,y1,z1, halfW, rgb, alpha);
            edgeBeam(x0,y1,z0, x0,y1,z1, halfW, rgb, alpha);
            edgeBeam(x1,y1,z0, x1,y1,z1, halfW, rgb, alpha);
            // Vertical 4
            edgeBeam(x0,y0,z0, x0,y1,z0, halfW, rgb, alpha);
            edgeBeam(x1,y0,z0, x1,y1,z0, halfW, rgb, alpha);
            edgeBeam(x0,y0,z1, x0,y1,z1, halfW, rgb, alpha);
            edgeBeam(x1,y0,z1, x1,y1,z1, halfW, rgb, alpha);
        }

        Mesh build(double ox,double oy,double oz) {
            int count=floats/FLOATS_PER_VERTEX;
            if (count==0) return new Mesh(ox,oy,oz,new float[0],0);
            float[] trimmed=floats==data.length?data:java.util.Arrays.copyOf(data,floats);
            return new Mesh(ox,oy,oz,trimmed,count);
        }
    }

    /** Owns one GPU vertex buffer representing a single overlay feature. */
    static final class Layer implements AutoCloseable {
        private final String label;
        private GpuBuffer buffer;
        private int capacityVerts;
        private int vertexCount;
        private double originX,originY,originZ;

        Layer(String label) { this.label=label; }

        void upload(Mesh mesh) {
            if (mesh==null || mesh.vertexCount==0) {
                vertexCount=0;
                return;
            }
            originX=mesh.originX;
            originY=mesh.originY;
            originZ=mesh.originZ;
            int verts=mesh.vertexCount;
            long byteSize=(long)verts*BYTES_PER_VERTEX;
            var device=RenderSystem.getDevice();
            if (buffer==null || verts>capacityVerts) {
                if (buffer!=null) buffer.close();
                capacityVerts=Math.max(verts,capacityVerts*2);
                buffer=device.createBuffer(()->label,GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,
                        (long)capacityVerts*BYTES_PER_VERTEX);
            }
            ByteBuffer tmp=MemoryUtil.memAlloc((int)byteSize);
            try {
                tmp.asFloatBuffer().put(mesh.vertices,0,verts*FLOATS_PER_VERTEX);
                tmp.position(0).limit((int)byteSize);
                device.createCommandEncoder().writeToBuffer(buffer.slice(0,byteSize),tmp);
            } finally {
                MemoryUtil.memFree(tmp);
            }
            vertexCount=verts;
        }

        boolean hasGeometry() { return buffer!=null && vertexCount>0; }

        void draw(LevelRenderState state,RenderTarget target) {
            if (!hasGeometry()) return;
            ZoneOverlay.draw(state,target,buffer,vertexCount,originX,originY,originZ,label);
        }

        @Override public void close() {
            if (buffer!=null) { buffer.close(); buffer=null; }
            capacityVerts=vertexCount=0;
        }
    }

    static void projection(Matrix4f matrix) {
        if (!SpawnerZone.enabled && !BeaconRange.enabled) return;
        proj.set(matrix);
    }

    private static void draw(LevelRenderState state,RenderTarget target,GpuBuffer vbuf,int count,
                             double ox,double oy,double oz,String label) {
        var colorView=target.getColorTextureView();
        var depthView=target.getDepthTextureView();
        if (colorView==null || depthView==null) return;
        var compiled=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (compiled==null) return;
        var device=RenderSystem.getDevice();
        if (projBuf==null) {
            projBuf=device.createBuffer(()->"Nova ZoneOverlay proj",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,64);
            dataBuf=device.createBuffer(()->"Nova ZoneOverlay data",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,DATA_BYTES);
        }
        var view=RenderSystem.getModelViewMatrixCopy();
        var eye=state.cameraRenderState.pos;
        projBytes.clear();
        proj.get(projBytes);
        projBytes.position(0).limit(64);
        dataBytes.clear();
        view.get(dataBytes);
        dataBytes.position(64);
        dataBytes.putFloat((float)(ox-eye.x)).putFloat((float)(oy-eye.y)).putFloat((float)(oz-eye.z)).putFloat(0f);
        dataBytes.position(0).limit(DATA_BYTES);
        var encoder=device.createCommandEncoder();
        encoder.writeToBuffer(projBuf.slice(0,64),projBytes);
        encoder.writeToBuffer(dataBuf.slice(0,DATA_BYTES),dataBytes);
        try (var pass=encoder.createRenderPass(()->label,colorView,Optional.empty(),depthView,OptionalDouble.empty())) {
            pass.setPipeline(compiled);
            pass.setUniform("Projection",projBuf.slice(0,64));
            pass.setUniform("ZoneData",dataBuf.slice(0,DATA_BYTES));
            pass.setVertexBuffer(0,vbuf.slice());
            pass.draw(count,1,0,0);
        }
    }

    static void close() {
        if (projBuf!=null) projBuf.close();
        if (dataBuf!=null) dataBuf.close();
        projBuf=dataBuf=null;
    }
}
