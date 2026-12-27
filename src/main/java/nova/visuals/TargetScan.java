package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import nova.visuals.mixin.ModelPartAccessor;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Replay the posed skin and equipment surfaces only where they wrote the visible depth. */
final class TargetScan {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/target_scan");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/target_scan"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGBA32_FLOAT).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("TargetScanData",UniformType.UNIFORM_BUFFER)
                    .withUniform("Surface",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();
    static final RenderPipeline PREVIEW=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/target_scan_preview"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/preview_avatar")).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("TargetScanData",UniformType.UNIFORM_BUFFER)
                    .withUniform("Surface",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();

    private static final int BYTES=128*36*16, UBO_SIZE=64+16*6;
    private static final float LAYER_BACK=1f-1f/4096f, LAYER_FORWARD=1f+1f/4096f;
    private static final VarHandle STATE, LAYERING;
    private static final int[] TRI={0,1,2,0,2,3};
    private static final Matrix4f[] stack=new Matrix4f[16];
    private static final Vector3f[] corners=new Vector3f[4];
    private static final ModelPart[] roots=new ModelPart[24];
    private static final ByteBuffer mesh=ByteBuffer.allocateDirect(BYTES).order(ByteOrder.nativeOrder());
    private static final ByteBuffer data=ByteBuffer.allocateDirect(UBO_SIZE).order(ByteOrder.nativeOrder());
    private static GpuBuffer vertexBuf,ubo,previewUbo;
    private static EntityRenderState targetState;
    private static ModelFeatureRenderer.Submit<?> pending;
    private static Vec3 anchor=Vec3.ZERO;
    private static int count;

    static {
        try {
            STATE=MethodHandles.privateLookupIn(RenderType.class,MethodHandles.lookup()).findVarHandle(RenderType.class,"state",RenderSetup.class);
            LAYERING=MethodHandles.privateLookupIn(RenderSetup.class,MethodHandles.lookup()).findVarHandle(RenderSetup.class,"layeringTransform",LayeringTransform.class);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
        for (int i=0;i<stack.length;i++) stack[i]=new Matrix4f();
        for (int i=0;i<corners.length;i++) corners[i]=new Vector3f();
    }
    private TargetScan() {}
    static boolean active() { return TargetEsp.effective() && TargetEsp.mode==TargetRenderer.OUTLINE; }

    static void extracted(Entity entity,EntityRenderState state) {
        if (!active() || entity!=TargetEsp.targetEntity()) return;
        reset();
        targetState=state;
        anchor=Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos;
    }
    private static void reset() {
        targetState=null;
        pending=null;
        java.util.Arrays.fill(roots,0,count,null);
        count=0;
        mesh.clear();
    }
    static void begin(ModelFeatureRenderer.Submit<?> submit) {
        pending=targetState!=null && submit.state()==targetState?submit:null;
    }
    private static float layerScale(RenderType type) {
        if (type==null) return 1f;
        var layer=(LayeringTransform)LAYERING.get((RenderSetup)STATE.get(type));
        if (layer==LayeringTransform.VIEW_OFFSET_Z_LAYERING) return LAYER_BACK;
        if (layer==LayeringTransform.VIEW_OFFSET_Z_LAYERING_FORWARD) return LAYER_FORWARD;
        return 1f;
    }
    static void capture() {
        var submit=pending;
        if (submit==null) return;
        pending=null;
        var root=submit.model().root();
        // Dyes, trim and glint can submit the very same armor geometry several times.
        for (int i=0;i<count;i++) if (roots[i]==root) return;
        if (count==roots.length) return;
        roots[count++]=root;
        walk(root,submit.pose().pose(),0,layerScale(submit.renderType()));
    }
    private static void walk(ModelPart part,Matrix4f parent,int depth,float layer) {
        if (depth>=stack.length || !part.visible) return;
        var m=stack[depth].set(parent).translate(part.x/16f,part.y/16f,part.z/16f)
                .rotateZYX(part.zRot,part.yRot,part.xRot).scale(part.xScale,part.yScale,part.zScale);
        var access=(ModelPartAccessor)(Object)part;
        if (!part.skipDraw) for (var cube:access.novaVisuals$cubes()) {
            for (var face:cube.polygons) {
                var vertices=face.vertices();
                if (vertices.length!=4 || mesh.remaining()<96) continue;
                for (int i=0;i<4;i++) {
                    var v=vertices[i];
                    m.transformPosition(corners[i].set(v.worldX(),v.worldY(),v.worldZ()));
                }
                for (int i:TRI) {
                    var v=corners[i];
                    mesh.putFloat(v.x).putFloat(v.y).putFloat(v.z).putFloat(layer);
                }
            }
        }
        for (var child:access.novaVisuals$children().values()) walk(child,m,depth+1,layer);
    }

    private static GpuBuffer uniform(String label) {
        return RenderSystem.getDevice().createBuffer(()->label,GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,UBO_SIZE);
    }
    private static void params(double time,float size,float appear,HitMotion hit) {
        double phase=(time+hit.rush)*2.35;
        int rgb=TargetEsp.color();
        put((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,TargetEsp.values[2]*.01f*appear);
        put(size,TargetEsp.values[3]*.01f,hit.flash,TargetEsp.custom==-2?1:0);
        put((float)(.5+.47*Math.sin(phase)),(float)(.42*Math.cos(phase)),(float)(time*.036%1),(float)(time%4096));
        put(hit.waves[0],hit.waves[1],0,0);
    }
    private static void put(float a,float b,float c,float d) { data.putFloat(a).putFloat(b).putFloat(c).putFloat(d); }

    static void draw(RenderTarget target,Matrix4f clip,Vec3 eye,Vector3f feet,float height,double time,float size,float appear,HitMotion hit) {
        int bytes=mesh.position();
        if (bytes==0 || target.getDepthTextureView()==null) return;
        var device=RenderSystem.getDevice();
        if (vertexBuf==null) vertexBuf=device.createBuffer(()->"Nova Target Scan verts",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,BYTES);
        if (ubo==null) ubo=uniform("Nova Target Scan");
        data.clear();
        clip.get(0,data);
        data.position(64);
        put((float)(anchor.x-eye.x),(float)(anchor.y-eye.y),(float)(anchor.z-eye.z),0);
        put(feet.x,feet.y,feet.z,height);
        params(time,size,appear,hit);
        var encoder=device.createCommandEncoder();
        encoder.writeToBuffer(vertexBuf.slice(0,bytes),mesh.flip());
        encoder.writeToBuffer(ubo.slice(),data.flip());
        try (var pass=encoder.createRenderPass(()->"Nova Target Scan",target.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setVertexBuffer(0,vertexBuf.slice(0,bytes));
            pass.setUniform("TargetScanData",ubo.slice());
            pass.setUniform("Surface",target.getDepthTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(bytes/16,1,0,0);
        }
        reset();
    }

    static void preparePreview(double time,float size,HitMotion hit) {
        if (previewUbo==null) previewUbo=uniform("Nova Target Scan preview");
        data.clear().position(80);
        put(0,0,0,-1);
        params(time,size,1,hit);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(previewUbo.slice(),data.flip());
    }
    static void drawPreview(RenderPass pass,Identifier skin) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(PREVIEW));
        pass.setUniform("TargetScanData",previewUbo.slice());
        pass.setUniform("Surface",Minecraft.getInstance().getTextureManager().getTexture(skin).getTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,6*6*6*2);
    }
    static void close() {
        reset();
        if (vertexBuf!=null) vertexBuf.close();
        if (ubo!=null) ubo.close();
        vertexBuf=ubo=null;
    }
    static void releasePreview() {
        if (previewUbo!=null) previewUbo.close();
        previewUbo=null;
    }
}
