package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The places where a chorus fruit can end, as glass tiles that change their color with the distance or with the chance.
 * The tiles stay where they are in the world. The shader knows the player, so everything else follows without a step.
 */
final class ChorusZone {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/chorus_zone");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/chorus_zone"))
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

    /** How far the game throws the player along each axis. */
    private static final int REACH=8;
    /** The tiles stay good while the player is this far from their middle, so there are some more of them. */
    static final double SLACK=1.5;
    private static final int RANGE=REACH+2,DEEP=48;
    /** Not under the ceiling: a jump only fits when it ends in the lowest fifth of the block. */
    private static final int ROOM=255,TIGHT=51;

    private ChorusZone() {}

    // ---- The tiles. Worker thread ----
    /** The rules of the game for the block under the feet. An older server does not send them. */
    private static boolean carries(ClientLevel level,BlockPos pos,boolean tagged) {
        var state=level.getBlockState(pos);
        return tagged?state.is(BlockTags.ENTITIES_CAN_TELEPORT_TO):!state.isAir() && !state.getCollisionShape(level,pos).isEmpty();
    }
    private static float top(ClientLevel level,BlockPos pos,BlockState state) {
        var shape=state.getCollisionShape(level,pos);
        return shape.isEmpty()?0:(float)shape.max(Direction.Axis.Y);
    }
    static ZoneOverlay.Mesh build(ClientLevel level,int bx,int by,int bz) {
        var out=new ZoneOverlay.Builder();
        boolean tagged=Blocks.STONE.defaultBlockState().is(BlockTags.ENTITIES_CAN_TELEPORT_TO);
        var pos=new BlockPos.MutableBlockPos();
        var border=level.getWorldBorder();
        int high=Math.min(level.getMaxY(),by+RANGE),low=Math.max(level.getMinY(),by-RANGE-1);
        for (int dx=-RANGE;dx<=RANGE;dx++) for (int dz=-RANGE;dz<=RANGE;dz++) {
            int x=bx+dx,z=bz+dz;
            pos.set(x,by,z);
            if (!border.isWithinBounds(pos)) continue;
            // Whoever starts in the air falls down to the next block, even below the zone.
            int floor=low;
            while (floor>=level.getMinY() && floor>low-DEEP && !carries(level,pos.set(x,floor,z),tagged)) floor--;
            if (floor<level.getMinY() || floor<=low-DEEP) continue;
            while (floor<=high) {
                int next=floor+1;
                while (next<=high && !carries(level,pos.set(x,next,z),tagged)) next++;
                if (next>floor+1) land(out,level,pos,x-bx,x,floor,z,z-bz,by,next>high?by+18:next+1);
                floor=next;
            }
        }
        walls(out);
        return out.build(bx,by,bz);
    }
    private static void land(ZoneOverlay.Builder out,ClientLevel level,BlockPos.MutableBlockPos pos,int dx,int x,int floor,int z,int dz,int by,int end) {
        var under=level.getBlockState(pos.set(x,floor,z));
        if (under.is(BlockTags.CONSUMABLE_DOES_NOT_TELEPORT_TO)) return;
        float ground=top(level,pos,under);
        float rise=0;
        boolean tight=false;
        for (int up=1;up<=3;up++) {
            var state=level.getBlockState(pos.set(x,floor+up,z));
            if (state.isAir()) continue;
            float body=top(level,pos,state);
            if (up<3 && !state.getFluidState().isEmpty()) return;
            if (up==1 && body<=.25f) rise=body;
            else if (up==3) tight=body>0;
            else if (body>0) return;
        }
        // A tile lies on what one sees: on a slab, on a carpet, on a path.
        tile(out,dx,floor-by+(rise>0?1+rise:ground==0?1:ground),dz,floor+1-by,end-by,tight);
    }
    static void tile(ZoneOverlay.Builder out,int x,float y,int z,int from,int to,boolean tight) {
        out.tile(x+.05f,y+.02f,z+.05f,x+.95f,z+.95f,height(from)|height(to)<<8|(tight?TIGHT:ROOM)<<16|255<<24);
    }
    private static int height(int y) { return Math.clamp((y+18)*7,0,255); }
    /** Around the player, who is at 0. */
    static void walls(ZoneOverlay.Builder out) {
        final float r=REACH+.5f,tall=2.6f;
        var look=new ZoneOverlay.Look(1,0,0,0);
        out.wall(-r,-r,r,-r,-tall,tall,0,0,look,1,1,true);
        out.wall(-r,r,r,r,-tall,tall,0,0,look,1,1,true);
        out.wall(-r,-r,-r,r,-tall,tall,0,0,look,1,1,true);
        out.wall(r,-r,r,r,-tall,tall,0,0,look,1,1,true);
    }

    // ---- Every frame ----
    /** How the zone looks now. The window and the world have one of their own, and every change goes softly. */
    static final class Look {
        private float chance,own,tiles,border,shown;
        private double grown;
        private boolean fresh=true;
        void forget() {
            shown=0;
            fresh=true;
        }
        boolean hidden() { return shown==0; }
        /** The tiles come out anew, from the player outwards. */
        void again() { grown=0; }
        boolean step(ChorusPreview panel,boolean on,double dt,boolean waiting) {
            if (shown==0 && on) grown=0;
            shown=HudText.toward(shown,on,dt,.16,.22);
            if (!waiting) grown+=dt;
            float ease=fresh?1:(float)(1-Math.exp(-dt*9));
            fresh=false;
            chance+=((panel.colors.value==ChorusPreview.CHANCE?1:0)-chance)*ease;
            own+=((panel.colors.value==ChorusPreview.OWN?1:0)-own)*ease;
            tiles+=((panel.shape.on(ChorusPreview.SPOTS)?1:0)-tiles)*ease;
            border+=((panel.shape.on(ChorusPreview.BORDER)?1:0)-border)*ease;
            return shown>0;
        }
        /** The player relative to the block of the tiles. New matrices every time: the game compares them later. */
        private Matrix4f numbers(ChorusPreview panel,double x,double y,double z,double time) {
            int rgb=panel.rgb();
            double t=Math.min(1,grown/.85);
            return new Matrix4f((float)x,(float)y,(float)z,(float)(time%4200),
                    (rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,panel.strength()*.01f,
                    (float)(17*(1-(1-t)*(1-t)*(1-t))),chance,own,border,
                    tiles,0,0,0);
        }
    }

    static void draw(RenderPass pass,GpuBufferSlice projection,Matrix4f view,Vector3f offset,ZoneOverlay.Layer layer,ChorusPreview panel,Look look,
                     double x,double y,double z,double time) {
        if (layer.empty()) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Projection",projection);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,new Vector4f(1,1,1,HudText.smooth(look.shown)),offset,look.numbers(panel,x,y,z,time)));
        layer.emit(pass);
    }
    static void draw(LevelRenderState state,RenderTarget target,ZoneOverlay.Layer layer,ZoneOverlay.Mesh mesh,ChorusPreview panel,Look look,
                     double x,double y,double z,double time) {
        if (layer.empty() || target.getColorTextureView()==null || target.getDepthTextureView()==null) return;
        var eye=state.cameraRenderState.pos;
        layer.prepare();
        var written=RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0,64);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova chorus zone",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            draw(pass,written,RenderSystem.getModelViewMatrixCopy(),new Vector3f((float)(mesh.x()-eye.x),(float)(mesh.y()-eye.y),(float)(mesh.z()-eye.z)),
                    layer,panel,look,x-mesh.x(),y-mesh.y(),z-mesh.z(),time);
        }
    }
}