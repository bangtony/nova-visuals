package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.*;
import java.util.Properties;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class BlockOutline {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/block_outline");
    public static final RenderPipeline FILL=pipeline(false), PREVIEW=pipeline(true);
    private static RenderPipeline pipeline(boolean preview) {
        var builder=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals",preview?"pipeline/outline_preview":"pipeline/block_outline"))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                .withVertexBinding(0,DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false);
        if (!preview) builder.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false));
        return builder.build();
    }

    static boolean enabled;
    static int custom=-1;

    public static boolean active() { return HudSettings.blockOutline(); }
    static int color() { return custom<0?HudSettings.style().accent():custom; }

    static void load(Properties values) {
        OutlinePanel.load(values);
        enabled=Boolean.parseBoolean(values.getProperty("blockOutline"));
        try {
            int rgb=Integer.parseInt(values.getProperty("blockOutline.color","-1"));
            custom=rgb>=0 && rgb<=0xffffff?rgb:-1;
        } catch (NumberFormatException ignored) { custom=-1; }
    }

    static void save(Properties values) {
        OutlinePanel.save(values);
        values.setProperty("blockOutline",Boolean.toString(enabled));
        if (custom>=0) values.setProperty("blockOutline.color",Integer.toString(custom));
        else values.remove("blockOutline.color");
    }

    public static void submit(PoseStack poses,SubmitNodeCollector collector,
            BlockOutlineRenderState target,Vec3 camera,float width,boolean translucent,RenderType surface,OutlineMotion motion,float alpha) {
        width*=OutlinePanel.Param.WIDTH.value*.01f;
        int phase=OutlinePanel.phase(), u=OutlinePanel.u(phase), v=OutlinePanel.v(phase,OutlinePanel.mode.ordinal());
        var shape=target.shape();
        var pos=target.pos();
        double dx=0,dy=0,dz=0,sx=1,sy=1,sz=1;
        if (OutlinePanel.smooth) {
            var box=shape.bounds();
            var goal=box.move(pos);
            var shown=motion.advance(goal,System.nanoTime(),OutlinePanel.Param.FOLLOW.value);
            // Match the moving bounds, including changes from a slab to a full block.
            sx=shown.getXsize()/Math.max(1e-7,box.getXsize());
            sy=shown.getYsize()/Math.max(1e-7,box.getYsize());
            sz=shown.getZsize()/Math.max(1e-7,box.getZsize());
            dx=shown.minX-pos.getX()-box.minX*sx;
            dy=shown.minY-pos.getY()-box.minY*sy;
            dz=shown.minZ-pos.getZ()-box.minZ*sz;
        } else motion.clearPath();
        if (alpha==0) return;
        int rgb=color(), fill=Math.round(OutlinePanel.Param.FILL.value*255/150f*alpha)<<24|rgb;
        double cx=(camera.x-pos.getX()-dx)/sx, cy=(camera.y-pos.getY()-dy)/sy, cz=(camera.z-pos.getZ()-dz)/sz;

        // Move the whole shape a fraction towards the eye along the view rays.
        // Its projection stays fixed while the depth test clears coplanar terrain.
        poses.pushPose();
        poses.translate(dx,dy,dz);
        poses.scale((float)sx,(float)sy,(float)sz);
        float bias=.002f;
        poses.translate(cx*bias,cy*bias,cz*bias);
        poses.scale(1-bias,1-bias,1-bias);
        if (OutlinePanel.Param.FILL.value>0) collector.submitCustomGeometry(poses,surface,(pose,out)->
            shape.forAllBoxes((x0,y0,z0,x1,y1,z1)->{
                float l=(float)x0,r=(float)x1,b=(float)y0,t=(float)y1,n=(float)z0,f=(float)z1;
                if (cx<x0 || cx>x1) {
                    float x=cx<x0?l:r;
                    out.addVertex(pose,x,b,n).setUv(u+n,v+b).setColor(fill);
                    out.addVertex(pose,x,b,f).setUv(u+f,v+b).setColor(fill);
                    out.addVertex(pose,x,t,f).setUv(u+f,v+t).setColor(fill);
                    out.addVertex(pose,x,t,n).setUv(u+n,v+t).setColor(fill);
                }
                if (cy<y0 || cy>y1) {
                    float y=cy<y0?b:t;
                    out.addVertex(pose,l,y,n).setUv(u+l,v+n).setColor(fill);
                    out.addVertex(pose,r,y,n).setUv(u+r,v+n).setColor(fill);
                    out.addVertex(pose,r,y,f).setUv(u+r,v+f).setColor(fill);
                    out.addVertex(pose,l,y,f).setUv(u+l,v+f).setColor(fill);
                }
                if (cz<z0 || cz>z1) {
                    float z=cz<z0?n:f;
                    out.addVertex(pose,l,b,z).setUv(u+l,v+b).setColor(fill);
                    out.addVertex(pose,r,b,z).setUv(u+r,v+b).setColor(fill);
                    out.addVertex(pose,r,t,z).setUv(u+r,v+t).setColor(fill);
                    out.addVertex(pose,l,t,z).setUv(u+l,v+t).setColor(fill);
                }
            }));

        // Depth-test against terrain, but don't let the outer glow occlude the fine lines.
        var type=RenderTypes.linesTranslucentNoDepthWrite();
        collector.submitShapeOutline(poses,shape,type,Math.round(16*alpha)<<24|rgb,width*4.5f,translucent);
        collector.submitShapeOutline(poses,shape,type,Math.round(39*alpha)<<24|rgb,width*2.4f,translucent);
        collector.submitShapeOutline(poses,shape,type,Math.round(224*alpha)<<24|rgb,width,translucent);
        int highlight=((rgb&0xfefefe)>>>1)+0x808080;
        collector.submitShapeOutline(poses,shape,type,Math.round(176*alpha)<<24|highlight,width*.45f,translucent);
        poses.popPose();
    }

    private BlockOutline() {}
}
