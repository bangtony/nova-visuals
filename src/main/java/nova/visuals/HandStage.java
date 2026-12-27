package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** The hands of the first person for the small world of the previews: the arm of your skin and a sword, moved as in the game. */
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
    /** The parts of the buffer. */
    static final int ARM=0,FLAT=1,SOLID=2,ITEM=3,BOW=4,PARTS=5;

    private record Look(Identifier skin,boolean slim,int depth) {}
    private final HandMesh.Picture sword=new HandMesh.Picture(SWORD),bow=new HandMesh.Picture(Identifier.withDefaultNamespace("textures/item/bow_pulling_2.png"));
    private HandMesh.Picture skin;
    private Look look;
    private GpuBuffer buffer;
    private final int[] first=new int[PARTS+1];

    /** Main thread, outside of a render pass. False while the pictures are being read. */
    boolean prepare() {
        var game=Minecraft.getInstance();
        var own=Lobby.mine(game);
        var name=own.body().texturePath();
        if (skin==null || !skin.of(name)) skin=new HandMesh.Picture(name);
        var pixels=skin.pixels();
        var blade=sword.pixels();
        var drawn=bow.pixels();
        if (pixels==null || blade==null || drawn==null) return buffer!=null;
        var next=new Look(name,own.model()==PlayerModelType.SLIM,Panels.HANDS_3D.depth.value);
        if (next.equals(look)) return true;
        look=next;
        HandMesh[] parts={HandMesh.arm(pixels,false,next.slim,false,0),HandMesh.arm(pixels,false,next.slim,true,0),
                HandMesh.arm(pixels,false,next.slim,true,Panels.HANDS_3D.pixels()),HandMesh.item(blade,sword.size()),HandMesh.item(drawn,bow.size())};
        int quads=0;
        for (int i=0;i<PARTS;i++) {
            first[i]=quads;
            quads+=parts[i].quads;
        }
        first[PARTS]=quads;
        ByteBuffer bytes=MemoryUtil.memAlloc(Math.max(1,quads)*4*28);
        try {
            for (int i=0;i<PARTS;i++) write(parts[i],i==BOW?drawn:i==ITEM?blade:pixels,i==BOW?bow.size():i==ITEM?sword.size():64,bytes);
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
        look=null;
    }

    /** The empty arm of the right hand, with the numbers of the game. */
    private static Matrix4f arm(float swing,float lowered) {
        double root=Math.sqrt(swing)*Math.PI;
        float a=(float)Math.sin(swing*swing*Math.PI),b=(float)Math.sin(root);
        return new Matrix4f().translate((float)(-.3*b)+.64f,(float)(.4*Math.sin(2*root))-.6f-.6f*lowered,(float)(-.4*Math.sin(swing*Math.PI))-.72f)
                .rotateY(rad(45)).rotateY(rad(70*b)).rotateZ(rad(-20*a)).translate(-1,3.6f,3.5f).rotateZ(rad(120)).rotateX(rad(200)).rotateY(rad(-135)).translate(5.6f,0,0);
    }
    /** An item in the right hand. */
    private static Matrix4f item(float swing,float lowered) {
        double root=Math.sqrt(swing)*Math.PI;
        float a=(float)Math.sin(swing*swing*Math.PI),b=(float)Math.sin(root);
        return new Matrix4f().translate(.56f,-.52f-.6f*lowered,-.72f)
                .translate(-.4f*b,(float)(.2*Math.sin(2*root)),(float)(-.2*Math.sin(swing*Math.PI)))
                .rotateY(rad(45-20*a)).rotateZ(rad(-20*b)).rotateX(rad(-80*b)).rotateY(rad(-45));
    }
    private static float rad(double degrees) { return (float)Math.toRadians(degrees); }

    /** One hand. The arm is drawn when it is empty or when it holds its items. */
    void draw(RenderPass pass,GpuBufferSlice projection,Matrix4f camera,boolean sword,boolean holds,boolean solid,float swing,float lowered,float lit) {
        if (buffer==null) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Projection",projection);
        pass.setVertexBuffer(0,buffer.slice());
        if (sword) {
            var solidPanel=Panels.HANDS_3D;
            var pose=solidPanel.swingStyle.value!=Hands3d.SWING_VANILLA
                    ?new Matrix4f().translate(.56f,-.52f-.6f*lowered,-.72f)
                    :item(swing,lowered);
            if (solidPanel.swingStyle.value!=Hands3d.SWING_VANILLA) solidPanel.swingPreview(pose,swing);
            if (holds) {
                Hands3d.lift(pose,1,solidPanel.lift.value);
                if (solidPanel.sideOffset.value!=0) pose.m30(pose.m30()+solidPanel.sideOffset.value*.003f);
                arm(pass,new Matrix4f(camera).mul(Hands3d.armFor(pose,1,0,solidPanel.lift.value,solidPanel.sideOffset.value)),solid,lit);
                if (solidPanel.scale.value!=100) pose.scale(solidPanel.scale.value*.01f);
            }
            part(pass,new Matrix4f(camera).mul(pose).translate(1.13f/16,3.2f/16,1.13f/16).rotateY(rad(-90)).rotateZ(rad(25)).scale(.68f).translate(-.5f,-.5f,-.5f),ITEM,lit);
        } else arm(pass,new Matrix4f(camera).mul(arm(swing,lowered)),solid,lit);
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
    private void arm(RenderPass pass,Matrix4f pose,boolean solid,float lit) {
        pose.translate(-5f/16,2f/16,0).rotateZ(.1f);
        part(pass,pose,ARM,lit);
        part(pass,pose,solid?SOLID:FLAT,lit);
    }
    private void part(RenderPass pass,Matrix4f pose,int part,float lit) {
        int count=first[part+1]-first[part];
        if (count==0) return;
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(pose,new Vector4f(lit,lit,lit,1),new Vector3f(),new Matrix4f()));
        EffectQuads.draw(pass,first[part],count);
    }
}
