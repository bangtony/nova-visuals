package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** Held items for previews, independent of the player skin. */
final class HandStage {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/mini_hand");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/mini_hand"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Normal",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA8_UNORM).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    private static final Identifier SWORD=Identifier.withDefaultNamespace("textures/item/diamond_sword.png");
    private static final int ITEM=0,BOW=1,PARTS=2;
    private final HandMesh.Picture sword=new HandMesh.Picture(SWORD),bow=new HandMesh.Picture(Identifier.withDefaultNamespace("textures/item/bow_pulling_2.png"));
    private GpuBuffer buffer;
    private final int[] first=new int[PARTS+1];

    /** Main thread, outside of a render pass. False while the pictures are being read. */
    boolean prepare() {
        if (buffer!=null) return true;
        var blade=sword.pixels();
        var drawn=bow.pixels();
        if (blade==null || drawn==null) return false;
        HandMesh[] parts={HandMesh.item(blade,sword.size()),HandMesh.item(drawn,bow.size())};
        int quads=0;
        for (int i=0;i<PARTS;i++) {
            first[i]=quads;
            quads+=parts[i].quads;
        }
        first[PARTS]=quads;
        ByteBuffer bytes=MemoryUtil.memAlloc(Math.max(1,quads)*4*28);
        try {
            for (int i=0;i<PARTS;i++) write(parts[i],i==BOW?drawn:blade,i==BOW?bow.size():sword.size(),bytes);
            bytes.flip();
            if (buffer!=null) buffer.close();
            buffer=RenderSystem.getDevice().createBuffer(()->"Nova preview hands",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,Math.max(1,quads)*4*28);
            if (quads>0) RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(0,bytes.remaining()),bytes);
        } finally { MemoryUtil.memFree(bytes); }
        EffectQuads.prepare(6*quads);
        return true;
    }
    private static void write(HandMesh mesh,int[] picture,int size,ByteBuffer out) {
        for (int q=0;q<mesh.quads;q++) {
            int at=q*HandMesh.QUAD;
            var d=mesh.data;
            int color=picture[(int)(d[at+16]*size)*size+(int)(d[at+15]*size)];
            for (int i=0;i<4;i++) {
                for (int k=0;k<3;k++) out.putFloat(d[at+3*i+k]/16);
                for (int k=0;k<3;k++) out.putFloat(d[at+12+k]);
                out.put((byte)(color>>16)).put((byte)(color>>8)).put((byte)color).put((byte)(color>>>24));
            }
        }
    }
    void close() {
        if (buffer!=null) buffer.close();
        buffer=null;
    }

    private static Matrix4f item(float swing,float lowered) {
        double root=Math.sqrt(swing)*Math.PI;
        float a=(float)Math.sin(swing*swing*Math.PI),b=(float)Math.sin(root);
        return new Matrix4f().translate(.56f,-.52f-.6f*lowered,-.72f)
                .translate(-.4f*b,(float)(.2*Math.sin(2*root)),(float)(-.2*Math.sin(swing*Math.PI)))
                .rotateY(rad(45-20*a)).rotateZ(rad(-20*b)).rotateX(rad(-80*b)).rotateY(rad(-45));
    }
    private static float rad(double degrees) { return (float)Math.toRadians(degrees); }

    void draw(RenderPass pass,GpuBufferSlice projection,Matrix4f camera,boolean editing,float swing,float lit) {
        if (buffer==null) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Projection",projection);
        pass.setVertexBuffer(0,buffer.slice());
        var panel=Panels.HANDS_3D;
        boolean custom=editing?panel.swingStyle.value!=0:panel.hasSwing();
        var pose=custom?new Matrix4f().translate(.56f,-.52f,-.72f):item(swing,0);
        if(custom) panel.swingPreview(pose,swing);
        part(pass,new Matrix4f(camera).mul(pose).translate(1.13f/16,3.2f/16,1.13f/16).rotateY(rad(-90)).rotateZ(rad(25)).scale(.68f).translate(-.5f,-.5f,-.5f),ITEM,lit);
    }
    /** A drawn bow somewhere in the scene, with the arrow in the direction. */
    void bow(RenderPass pass,GpuBufferSlice projection,Matrix4f camera,Vector3f place,Vector3f ahead,float lit) {
        if (buffer==null) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Projection",projection);
        pass.setVertexBuffer(0,buffer.slice());
        // In the picture the arrow points to the upper left.
        var side=new Vector3f(ahead).cross(0,1,0).normalize();
        var up=new Vector3f(side).cross(ahead);
        var x=new Vector3f(up).sub(ahead).mul((float)Math.sqrt(.5));
        var y=new Vector3f(up).add(ahead).mul((float)Math.sqrt(.5));
        var z=new Vector3f(x).cross(y);
        var pose=new Matrix4f(x.x,x.y,x.z,0,y.x,y.y,y.z,0,z.x,z.y,z.z,0,place.x,place.y,place.z,1);
        part(pass,new Matrix4f(camera).mul(pose).scale(.88f).translate(-.5f,-.5f,-.5f),BOW,lit);
    }
    private void part(RenderPass pass,Matrix4f pose,int part,float lit) {
        int count=first[part+1]-first[part];
        if (count==0) return;
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(pose,new Vector4f(lit,lit,lit,1),new Vector3f(),new Matrix4f()));
        EffectQuads.draw(pass,first[part],count);
    }
}
