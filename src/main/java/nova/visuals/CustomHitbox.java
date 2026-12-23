package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

/** The boxes of players, mobs and items in the look of the mod. They are exactly as large as in the game, nothing about hits changes. */
final class CustomHitbox extends Panel {
    static final int PLAYERS=0,MOBS=1,ITEMS=2,OTHER=3,FILL=0,LOOK=1,AIM=2,BOX=0,CORNERS=1,SOFT=2;
    final Options who=add(new Options("who",names("Players","Mobs","Items","Other"),icons(MenuIcon.PLAYERS,MenuIcon.MOB,MenuIcon.INVENTORY,MenuIcon.CART),true,true,false,false));
    final Choice style=add(new Choice("style",names("Box","Corners","Soft"),icons(MenuIcon.CUBE,MenuIcon.HITBOX,MenuIcon.SUN),BOX));
    final Options show=add(new Options("parts",names("Fill","Look line","Light up on aim"),icons(MenuIcon.BUCKET,MenuIcon.EYE,MenuIcon.TARGET),true,true,true));
    final Slider width=add(new Slider("width","Width","%",40,250,100,10));
    final Slider fill=add(only(()->show.on(FILL),new Slider("fill","Fill","%",5,60,15,5)));
    final Tint tint=add(new Tint("color"));

    CustomHitbox() {
        super("custom_hitbox","Custom Hitbox",MenuIcon.HITBOX,
                "Show the boxes of players and mobs in your color. Their size stays the same.",
                "hitbox box entity outline хитбокс хітбокс коробка f3+b");
    }

    // ---- The picture ----
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/hitbox");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/hitbox"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Boxes",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();
    // Repeated in hitbox.glsl and hitbox.vsh: six sides, twelve edges, the look line.
    private static final int MOST=160,QUADS=19,HEAD=32,EACH=48,BYTES=(HEAD+EACH*MOST+255)/256*256;
    private static final double RANGE=48;

    private void head(ByteBuffer out,float opacity,float thick,float far) {
        int rgb=tint.rgb();
        four(out,(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,opacity);
        four(out,thick*width.value*.01f,far*width.value*.01f,style.value,show.on(FILL)?fill.value*.01f:0);
    }
    private void body(ByteBuffer out,float x0,float y0,float z0,float x1,float y1,float z1,float shown,float aimed,float eyes,float dx,float dy,float dz) {
        four(out,x0,y0,z0,shown);
        four(out,x1,y1,z1,aimed);
        four(out,dx,dy,dz,show.on(LOOK)?eyes:-1);
    }
    private static void four(ByteBuffer out,float a,float b,float c,float d) { out.putFloat(a).putFloat(b).putFloat(c).putFloat(d); }

    // ---- The game. Main thread ----
    private static final class Body {
        final Entity entity;
        float shown,aimed;
        boolean live;
        double far;
        Body(Entity entity) { this.entity=entity; }
    }
    private final ArrayList<Body> bodies=new ArrayList<>();
    private MappableRingBuffer buffer;
    private ClientLevel level;
    private long last;

    @Override void switched() { closed(); }
    @Override void closed() {
        bodies.clear();
        if (buffer!=null) buffer.close();
        buffer=null;
        level=null;
        last=0;
    }
    private boolean wanted(Entity entity) {
        // Whoever is invisible stays so.
        if (entity.isInvisible() || entity.isRemoved()) return false;
        return who.on(entity instanceof Player?PLAYERS:entity instanceof LivingEntity?MOBS:entity instanceof ItemEntity?ITEMS:OTHER);
    }
    @Override void tick(Minecraft game) {
        if (game.level==null || game.player==null) return;
        if (level!=game.level) {
            bodies.clear();
            level=game.level;
        }
        for (var one:bodies) one.live=false;
        var me=game.player;
        for (var entity:game.level.entitiesForRendering()) {
            double far=entity.distanceToSqr(me);
            if (far>RANGE*RANGE || !wanted(entity)) continue;
            Body body=null;
            for (var old:bodies) if (old.entity==entity) {
                body=old;
                break;
            }
            if (body==null) {
                if (bodies.size()>=MOST) continue;
                bodies.add(body=new Body(entity));
            }
            body.live=true;
            body.far=far;
        }
    }

    @Override void draw(LevelRenderState state,RenderTarget target) {
        if (bodies.isEmpty() || target.getColorTextureView()==null || target.getDepthTextureView()==null) return;
        var game=Minecraft.getInstance();
        if (game.level!=level) return;
        long now=System.nanoTime();
        float dt=last==0?0:(float)Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        float partial=game.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var camera=state.cameraRenderState;
        var eye=camera.pos;
        var own=camera.isFirstPerson?game.getCameraEntity():null;
        var aim=show.on(AIM)?game.crosshairPickEntity:null;
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova hitboxes",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,BYTES);
        else buffer.rotate();
        int count=0;
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            head(out,1,.0085f,.0011f);
            for (int i=bodies.size()-1;i>=0;i--) {
                var one=bodies.get(i);
                var entity=one.entity;
                boolean live=one.live && !entity.isRemoved();
                one.shown=live?Math.min(1,one.shown+dt/.20f):Math.max(0,one.shown-dt/.16f);
                one.aimed=entity==aim?Math.min(1,one.aimed+dt/.12f):Math.max(0,one.aimed-dt/.20f);
                if (one.shown==0) {
                    if (!live) bodies.remove(i);
                    continue;
                }
                if (entity==own) continue;
                double px=entity.xOld+(entity.getX()-entity.xOld)*partial,py=entity.yOld+(entity.getY()-entity.yOld)*partial,pz=entity.zOld+(entity.getZ()-entity.zOld)*partial;
                var box=entity.getBoundingBox();
                float more=entity.getPickRadius();
                float dx=(float)(px-entity.getX()-eye.x),dy=(float)(py-entity.getY()-eye.y),dz=(float)(pz-entity.getZ()-eye.z);
                float eyes=-1,ax=0,ay=0,az=0;
                if (entity instanceof LivingEntity) {
                    double pitch=Math.toRadians(entity.getViewXRot(partial)),yaw=Math.toRadians(entity.getViewYRot(partial)),flat=Math.cos(pitch);
                    ax=(float)(-Math.sin(yaw)*flat);
                    ay=(float)-Math.sin(pitch);
                    az=(float)(Math.cos(yaw)*flat);
                    eyes=entity.getEyeHeight();
                }
                body(out,(float)box.minX+dx-more,(float)box.minY+dy-more,(float)box.minZ+dz-more,(float)box.maxX+dx+more,(float)box.maxY+dy+more,(float)box.maxZ+dz+more,
                        smooth(one.shown),smooth(one.aimed),eyes,ax,ay,az);
                count++;
            }
        }
        if (count==0) return;
        EffectQuads.prepare(6*QUADS*count);
        var projection=RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0,64);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova hitboxes",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            draw(pass,projection,RenderSystem.getModelViewMatrixCopy(),buffer,count);
        }
    }
    private static float smooth(float t) { return t*t*(3-2*t); }
    private static void draw(RenderPass pass,GpuBufferSlice projection,Matrix4f view,MappableRingBuffer buffer,int count) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("Projection",projection);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view));
        pass.setUniform("Boxes",buffer.currentBuffer().slice(0,BYTES));
        EffectQuads.draw(pass,6*QUADS*count);
    }

    // ---- The preview: two players, one after the other is looked at ----
    private MappableRingBuffer sample;
    static final float[][] STAND={{19.4f,18.4f},{21.8f,17.4f}};
    /** The turn of the body and of the head, and the pitch. */
    static float turn(int i,double time) { return (i==0?.55f:-.35f)+.10f*(float)Math.sin(time*.5+i); }
    static float head(int i,double time) { return .45f*(float)Math.sin(time*.7+i*2.1); }
    static float nod(int i,double time) { return .16f*(float)Math.sin(time*.9+i*1.7); }
    /** Before the pass of the scene. */
    void stage(double time,double ex,double ey,double ez) {
        if (sample==null) sample=new MappableRingBuffer(()->"Nova hitbox preview",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,BYTES);
        else sample.rotate();
        try (var mapped=sample.currentBuffer().map(false,true)) {
            var out=mapped.data();
            head(out,1,.018f,.0009f);
            for (int i=0;i<STAND.length;i++) {
                double round=(time+(i==0?0:2.2))%4.4;
                float aimed=show.on(AIM)?(float)(MiniWorld.smooth(round/.2)*(1-MiniWorld.smooth((round-1.7)/.3))):0;
                float x=(float)(STAND[i][0]-ex),y=(float)(MiniWorld.GROUND-ey),z=(float)(STAND[i][1]-ez);
                double yaw=turn(i,time)+head(i,time),pitch=nod(i,time);
                body(out,x-.3f,y,z-.3f,x+.3f,y+1.8f,z+.3f,1,aimed,1.62f,(float)(Math.sin(yaw)*Math.cos(pitch)),(float)-Math.sin(pitch),(float)(Math.cos(yaw)*Math.cos(pitch)));
            }
        }
        EffectQuads.prepare(6*QUADS*STAND.length);
    }
    void stage(RenderPass pass,GpuBufferSlice projection,Matrix4f view) { draw(pass,projection,view,sample,STAND.length); }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.BOXES; }
    @Override void previewClosed() {
        if (sample!=null) sample.close();
        sample=null;
    }
}
