package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static nova.visuals.Shatter.Param.*;

/** Every confirmed hit of the player cracks the enemy like glass. A kill breaks it into shards. */
public final class ShatterRenderer {
    private static final Identifier CRACK=Identifier.fromNamespaceAndPath("nova_visuals","core/shatter"),
            SHARD=Identifier.fromNamespaceAndPath("nova_visuals","core/shatter_shards");
    private static RenderPipeline.Builder glass(String name,Identifier fragment) {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(CRACK).withFragmentShader(fragment)
                .withVertexBinding(0,VertexFormat.builder(0)
                        .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Normal",GpuFormat.RGBA32_FLOAT)
                        .addAttribute("Spread",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Rest",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Centre",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Piece",GpuFormat.RGBA32_FLOAT).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static BindGroupLayout.Builder uniforms() {
        return BindGroupLayout.builder()
                .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                .withUniform("Shatter",UniformType.UNIFORM_BUFFER)
                .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER);
    }
    public static final RenderPipeline CRACKS=glass("shatter",CRACK)
            .withBindGroupLayout(uniforms().build())
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)).build();
    /** Solid pieces that carry their own background, so they hide each other correctly in one draw. */
    public static final RenderPipeline PIECES=glass("shatter_shards",SHARD).withShaderDefine("SHARDS")
            .withBindGroupLayout(uniforms().withUniform("Flight",UniformType.UNIFORM_BUFFER)
                    .withUniform("Frozen",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(ColorTargetState.DEFAULT).build();

    private static final Identifier HOLE=Identifier.fromNamespaceAndPath("nova_visuals","core/shatter_lens");
    static final RenderPipeline LENS=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/shatter_lens"))
            .withVertexShader(HOLE).withFragmentShader(HOLE)
            .withBindGroupLayout(uniforms().withUniform("Smoke",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(ColorTargetState.DEFAULT).build();

    private static final Identifier BODY=Identifier.fromNamespaceAndPath("nova_visuals","core/shatter_infall");
    static final RenderPipeline INFALL=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/shatter_infall"))
            .withVertexShader(BODY).withFragmentShader(BODY)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Shatter",UniformType.UNIFORM_BUFFER)
                    .withUniform("Boxes",UniformType.UNIFORM_BUFFER)
                    .withUniform("BodySkin",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Helmet",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Chest",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Legs",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Boots",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Frozen",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();

    /** The glow in the air and the light on the blocks. It is added to the finished picture. */
    public static final RenderPipeline LIGHTS=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/shatter_light"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/shatter_light"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/shatter_light"))
            .withBindGroupLayout(uniforms().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();

    /** Repeated in shatter.glsl and shatter.vsh. */
    private static final int IMPACTS=8, LAMPS=5, BYTES=16*(3*ShatterMesh.MAX_PARTS+ShatterMesh.MAX_PARTS/4+IMPACTS+4+9+LAMPS), PART=(BYTES+255)/256*256;
    private static final float FREEZE=.13f, LOCK=.38f;
    private static float hold(int style) { return style==Shatter.QUANTUM?LOCK:0; }
    private static final int SLOTS=4, MODELS=8;
    private static final float PIXEL=1/16f, FADE=1.2f;
    private static boolean infall(int style) { return style==Shatter.SINGULARITY || style==Shatter.RIFT || style==Shatter.VERDICT; }
    private static float collapse(int style) {
        if(style==Shatter.VERDICT) return 1.60f+.14f*FALL.value;
        return style==Shatter.RIFT?1.56f+.30f*FALL.value:.86f+.23f*FALL.value;
    }
    private static float ending(Glass g) {
        return infall(g.deathStyle)?collapse(g.deathStyle):FREEZE+FALL.value*1.25f+.6f;
    }

    /** The look of one broken body, shared by the world and by the settings panel. */
    private static final EquipmentSlot[] SLOTS_WORN={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] ARMOR={"Helmet","Chest","Legs","Boots"};
    private static final class Glass {
        final Identifier[] equipment=new Identifier[4];
        int worn;
        void captureArmor(LivingEntity target) {
            var game=Minecraft.getInstance();
            for(int i=0;i<4;i++) {
                var slot=SLOTS_WORN[i];
                var item=target.getItemBySlot(slot).get(DataComponents.EQUIPPABLE);
                if(item==null || item.slot()!=slot || item.assetId().isEmpty()) continue;
                var asset=item.assetId().get().identifier();
                var texture=Identifier.fromNamespaceAndPath(asset.getNamespace(),
                        "textures/entity/equipment/"+(i==2?"humanoid_leggings/":"humanoid/")+asset.getPath()+".png");
                if(game.getResourceManager().getResource(texture).isEmpty()) continue;
                game.getTextureManager().getTexture(texture);
                equipment[i]=texture;
                worn|=1<<i;
            }
        }
        final float[] rows=new float[12*ShatterMesh.MAX_PARTS],grow=new float[ShatterMesh.MAX_PARTS],impacts=new float[4*IMPACTS],lamps=new float[4*LAMPS],middle=new float[4];
        float range,light;
        int deathStyle;
        final Matrix4f memory=new Matrix4f();
        int count;
        float damage,opacity=1,bright=1,clock,dead=-1,flash,sunX,sunY=1,sunZ,sun,viewX,viewY,viewZ,distant;

        void write(ByteBuffer out,int at,int style,float x,float y,float z,int width,int height) {
            out.position(at);
            for(float v:rows) out.putFloat(v);
            for(float v:grow) out.putFloat(v);
            for(float v:impacts) out.putFloat(v);
            memory.get(out);
            out.position(out.position()+64);
            color(out,Shatter.swatch(style,0),style);
            color(out,Shatter.swatch(style,1),GLOW.value*.01f);
            four(out,x,y,z,dead);
            // In the frame of the death every crack opens at once.
            four(out,flash>0?1.7f:damage,opacity,bright,clock);
            four(out,sunX,sunY,sunZ,sun);
            float power=style==Shatter.SINGULARITY?(HomeSmoke.view()==null?0:1):light;
            four(out,range,power,infall(style)?FORCE.value*.01f:hold(style),
                    infall(style)?collapse(style):FALL.value);
            four(out,1f/width,1f/height,count,infall(style)?worn:flash);
            four(out,viewX,viewY,viewZ,distant);
            for(float v:middle) out.putFloat(v);
            for(float v:lamps) out.putFloat(v);
        }
        private static void color(ByteBuffer out,int rgb,float last) {
            four(out,(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,last);
        }
        private static void four(ByteBuffer out,float a,float b,float c,float d) {
            out.putFloat(a).putFloat(b).putFloat(c).putFloat(d);
        }
        private float distance(int i,float x,float y,float z) {
            float dx=impacts[4*i]-x,dy=impacts[4*i+1]-y,dz=impacts[4*i+2]-z;
            return dx*dx+dy*dy+dz*dz;
        }
        /** A new blow. When there is no room left, it takes over the closest old one. */
        int impact(float x,float y,float z,float age) {
            int at=count;
            if(count<IMPACTS) count++;
            else {
                at=0;
                for(int i=1;i<IMPACTS;i++) if(distance(i,x,y,z)<distance(at,x,y,z)) at=i;
            }
            impacts[4*at]=x;
            impacts[4*at+1]=y;
            impacts[4*at+2]=z;
            impacts[4*at+3]=age;
            return at;
        }
        float youngest() {
            float age=99;
            for(int i=0;i<count;i++) age=Math.min(age,impacts[4*i+3]);
            return age;
        }
        boolean broken() { return dead>=0; }
    }

    private static final class Body {
        final LivingEntity target;
        final CombatTarget combat;
        Vec3 position;
        final Glass glass=new Glass();
        int slot;
        ShatterMesh mesh;
        Matrix4f[] pose;
        EntityRenderState state;
        Vec3 anchor=Vec3.ZERO,eye,look=new Vec3(0,0,1);
        // The last blow: a slot of the model and a place on it.
        int struck=-1;
        final Vector3f mark=new Vector3f();
        // Every blow in the space of its part, so that its light moves with the body.
        final int[] parts=new int[IMPACTS];
        final Vector3f[] marks=new Vector3f[IMPACTS];
        ByteBuffer path;
        float[] places;
        boolean posed,leaving,visible;
        float idle,waited;
        GpuTexture picture;
        GpuTextureView pictureView;
        CompletableFuture<ByteBuffer> plan;
        Body(LivingEntity target) {
            this.target=target;
            combat=CombatTarget.watch(target);
            position=target.position();
            glass.bright=-1;
        }
        void close() {
            combat.release();
            if(picture==null) return;
            pictureView.close();
            picture.close();
            picture=null;
        }
    }

    // The game thread also draws the frame, so hits and drawing never meet.
    private static final List<Body> bodies=new ArrayList<>();
    private static final List<ShatterMesh> meshes=new ArrayList<>();
    private static final GpuBuffer[] flights=new GpuBuffer[SLOTS];
    private static MappableRingBuffer frame;
    private static boolean written,classic;
    private static ClientLevel level;
    private static Entity aimed;
    private static Matrix4f projection;
    private static long previous,used;
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private static final Vector4f corner=new Vector4f();

    private ShatterRenderer() {}

    /** Loads the classes in the background, so that neither the first blow nor the first kill waits for the disk. */
    static void warmUp() {
        var loader=ShatterRenderer.class.getClassLoader();
        for(var name:new String[]{"ShatterRenderer$Glass","ShatterRenderer$Body","ShatterRenderer$Preview","ShatterMesh","ShatterMesh$Box",
                "ShatterMesh$Geometry","ShatterMesh$Cutter","ShatterFlight","ShatterFlight$Break"}) {
            try { Class.forName("nova.visuals."+name,true,loader); }
            catch(ClassNotFoundException missing) { throw new AssertionError(missing); }
        }
    }
    static void hit(LivingEntity target) {
        var mc=Minecraft.getInstance();
        if(!Shatter.enabled || mc.player==null || target==mc.player || target instanceof ArmorStand
                || Shatter.playersOnly && !(target instanceof Player) || target.isInvisible()) return;
        if(level!=mc.level) {
            clear();
            level=mc.level;
        }
        Body body=null;
        for(var b:bodies) if(b.target==target && !b.leaving && !b.combat.dead()) body=b;
        if(body==null) body=begin(target);
        body.combat.hit();
        body.idle=0;
        // The pose is only known once this frame is drawn. Until then remember where the blow came from.
        body.eye=mc.player.getEyePosition();
        body.look=mc.player.getViewVector(1f);
    }
    private static Body begin(LivingEntity target) {
        if(bodies.size()==SLOTS) {
            Body oldest=null;
            for(var b:bodies) if(!b.glass.broken() && (oldest==null || b.idle>oldest.idle)) oldest=b;
            remove(oldest!=null?oldest:bodies.getFirst());
        }
        var body=new Body(target);
        int taken=0;
        for(var b:bodies) taken|=1<<b.slot;
        while((taken>>body.slot&1)!=0) body.slot++;
        bodies.add(body);
        return body;
    }
    /** Another effect takes over the end of this life. */
    static void leave(LivingEntity target) {
        for(int i=bodies.size()-1;i>=0;i--) if(bodies.get(i).target==target) remove(bodies.get(i));
    }
    private static void remove(Body body) {
        body.close();
        bodies.remove(body);
    }

    /** Cutting a model takes a few milliseconds of a background thread. */
    private static ShatterMesh mesh(EntityModel<?> model) {
        var root=model.root();
        used++;
        for(var m:meshes) if(m.root==root && m.shards==SHARDS.value) {
            m.used=used;
            return m;
        }
        if(meshes.size()>=MODELS) {
            ShatterMesh oldest=null;
            for(var m:meshes) {
                boolean busy=false;
                for(var b:bodies) busy|=b.mesh==m;
                if(!busy && (oldest==null || m.used<oldest.used)) oldest=m;
            }
            if(oldest!=null) {
                oldest.close();
                meshes.remove(oldest);
            }
        }
        var mesh=new ShatterMesh(root,SHARDS.value);
        mesh.used=used;
        meshes.add(mesh);
        return mesh;
    }

    /** Called for every entity the game is about to draw. */
    public static void extracted(Entity entity,EntityRenderState state) {
        if(bodies.isEmpty()) return;
        for(var b:bodies) if(b.target==entity && !b.glass.broken()) {
            b.state=state;
            if(b.combat.dying() && state instanceof LivingEntityRenderState living) {
                // The last picture of the enemy: standing, without the red flash.
                living.deathTime=0;
                living.hasRedOverlay=false;
            }
        }
    }
    /** The shards took the place of this body. It comes back as soon as it lives again. */
    public static boolean hides(Entity entity) {
        if(bodies.isEmpty()) return false;
        for(var b:bodies) if(b.target==entity && b.glass.broken() && b.combat.dying()) return true;
        return false;
    }
    public static void projection(Matrix4f matrix) { if(!bodies.isEmpty()) projection=matrix; }

    /** Runs inside the drawing of a living entity, with its model in place. */
    public static void capture(LivingEntityRenderState state,EntityModel<?> model,Matrix4f base) {
        if(bodies.isEmpty()) return;
        for(var b:bodies) if(b.state==state && !b.glass.broken()) {
            // Do not capture a teleport to spawn as the final pose of the victim.
            if(b.combat.dead() && (b.target.isRemoved() || b.target.isInvisible()
                    || b.position.distanceToSqr(b.target.position())>64)) continue;
            pose(b,state,model,base);
        }
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void pose(Body b,LivingEntityRenderState state,EntityModel model,Matrix4f base) {
        var mesh=mesh(model);
        if(b.mesh!=mesh) {
            b.mesh=mesh;
            b.pose=mesh.matrices();
        }
        model.setupAnim(state);
        mesh.pose(base,b.pose,b.glass.rows);
        // Just above the clothes: the second layer of a skin, or armor.
        if(state instanceof HumanoidRenderState human) mesh.grow(b.glass.grow,
                human.headEquipment.isEmpty()?.64f:1.14f,human.chestEquipment.isEmpty()?.40f:1.14f,human.chestEquipment.isEmpty()?.40f:-1.14f,
                !human.feetEquipment.isEmpty()?3.14f:human.legsEquipment.isEmpty()?.40f:.64f,.40f);
        else mesh.grow(b.glass.grow,.30f,.30f,.30f,.30f,.30f);
        b.anchor=Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos;
        b.position=b.target.position();
        b.posed=true;
        if(b.eye!=null) strike(b);
    }

    /** Finds the spot of the model under the crosshair, or the closest one if the blow only met the hitbox. */
    private static void strike(Body b) {
        var eye=new Vector3f((float)(b.eye.x-b.anchor.x),(float)(b.eye.y-b.anchor.y),(float)(b.eye.z-b.anchor.z));
        var look=new Vector3f((float)b.look.x,(float)b.look.y,(float)b.look.z);
        b.eye=null;
        b.struck=-1;
        var inverse=new Matrix4f();
        Vector3f o=new Vector3f(),d=new Vector3f(),p=new Vector3f(),world=new Vector3f();
        float first=Float.MAX_VALUE,near=Float.MAX_VALUE;
        for(var box:b.mesh.boxes) {
            var m=b.mesh.matrix(b.pose,box.part());
            if(Math.abs(m.determinant3x3())<1e-9f) continue;
            m.invertAffine(inverse);
            inverse.transformPosition(eye,o);
            inverse.transformDirection(look,d);
            float in=0,out=96,g=.6f*PIXEL;
            for(int a=0;a<3;a++) {
                float v=d.get(a),lo=box.min()[a]-g-o.get(a),hi=box.max()[a]+g-o.get(a);
                if(Math.abs(v)<1e-7f) {
                    if(lo>0 || hi<0) in=1e9f;
                    continue;
                }
                in=Math.max(in,Math.min(lo/v,hi/v));
                out=Math.min(out,Math.max(lo/v,hi/v));
            }
            boolean met=in<=out;
            if(met?in>=first:first<Float.MAX_VALUE) continue;
            float t=in;
            if(!met) {
                p.set(box.min()[0]+box.max()[0],box.min()[1]+box.max()[1],box.min()[2]+box.max()[2]).mul(.5f);
                m.transformPosition(p,world);
                t=Math.max(0,world.sub(eye).dot(look)/look.lengthSquared());
            }
            p.set(d).mul(t).add(o);
            float miss=0;
            for(int a=0;a<3;a++) {
                float inside=Math.clamp(p.get(a),box.min()[a],box.max()[a]);
                miss+=(inside-p.get(a))*(inside-p.get(a));
                p.setComponent(a,inside);
            }
            if(met) first=in;
            else if(miss>=near) continue;
            else near=miss;
            b.struck=box.part();
            b.mark.set(p);
        }
        if(b.struck<0) return;
        b.mesh.restOf(b.struck).transformPosition(b.mark,p);
        int index=b.glass.impact(p.x,p.y,p.z,0);
        b.parts[index]=b.struck;
        b.marks[index]=new Vector3f(b.mark);
    }

    public static void prepare(LevelRenderState state) {
        if(!Shatter.enabled) {
            if(frame!=null || !meshes.isEmpty() || !bodies.isEmpty()) close();
            return;
        }
        var mc=Minecraft.getInstance();
        if(level!=mc.level) {
            clear();
            level=mc.level;
        }
        if(Shatter.style==Shatter.SINGULARITY) HomeSmoke.warmUp();
        // Get the model ready while the enemy is only in sight, before the first hit.
        if(mc.crosshairPickEntity!=aimed) {
            aimed=mc.crosshairPickEntity;
            if(aimed instanceof LivingEntity living && !(living instanceof ArmorStand)
                    && mc.getEntityRenderDispatcher().getRenderer(living) instanceof LivingEntityRenderer<?,?,?> renderer)
                mesh(renderer.getModel());
        }
        if(bodies.isEmpty()) return;
        long time=System.nanoTime();
        float dt=mc.isPaused()?0:Math.clamp((time-previous)*1e-9f,0f,.1f);
        previous=time;
        for(int i=bodies.size()-1;i>=0;i--) {
            var b=bodies.get(i);
            b.posed=false;
            if(!advance(b,state,dt)) remove(b);
        }
    }
    /** False once there is nothing left to show. */
    private static boolean advance(Body b,LevelRenderState state,float dt) {
        var g=b.glass;
        float step=dt*SPEED.value*.01f;
        g.clock+=step;
        g.flash=0;
        surroundings(b,state,dt);
        if(g.broken()) {
            // The enemy stays frozen until its flight has been worked out.
            if(b.plan!=null && b.plan.isDone()) {
                b.path=b.plan.join();
                flights[b.slot]=upload(flights[b.slot],b.path);
                b.plan=null;
            }
            g.dead=b.plan==null?g.dead+step:Math.min(g.dead+step,FREEZE);
            b.waited+=dt;
            // The dead body can stay in the world a little longer than its shards. It must not come back.
            return g.dead<ending(g) || b.combat.dying() && !b.target.isRemoved() && b.waited<90;
        }
        for(int i=0;i<g.count;i++) g.impacts[4*i+3]+=step;
        if(b.combat.dead()) {
            // The player can be gone already. Wait for the mesh, never for another entity frame.
            b.waited+=dt;
            return b.waited<1.5f;
        }
        b.waited=0;
        b.idle+=dt;
        float health=b.target.getHealth(),max=Math.max(1,b.target.getMaxHealth()),wound=Math.clamp(1-health/max,0f,1f);
        // Wounds open at once and close slowly.
        g.damage+=(wound-g.damage)*(1-(float)Math.exp(-dt*(wound>g.damage?12:2.4f)));
        // An invisible or lost enemy must not be given away by its cracks.
        if(b.target.isRemoved() || b.target.isInvisible() || b.idle>LIFETIME.value) b.leaving=true;
        if(b.leaving) g.opacity-=dt/FADE;
        return g.opacity>0 && (b.eye!=null || g.damage>.004f || g.youngest()<4);
    }
    /** The glass is lit like the place around it, and glints in the sun or the moon. */
    private static void surroundings(Body b,LevelRenderState state,float dt) {
        var g=b.glass;
        var pos=b.combat.dead()?b.position:b.target.position();
        spot.set(pos.x,pos.y+b.target.getBbHeight()*.6,pos.z);
        var sky=state.skyRenderState;
        float open=level.getBrightness(LightLayer.SKY,spot)/15f,day=0;
        g.sun=0;
        if(sky.skybox==DimensionType.Skybox.OVERWORLD) {
            float cos=(float)Math.cos(sky.sunAngle),sin=(float)Math.sin(sky.sunAngle);
            day=Math.clamp((cos+.2f)/.4f,0f,1f);
            day*=day*(3-2*day)*(.6f+.4f*sky.rainBrightness);
            float up=cos<-.05f?-1:1;
            g.sunX=-sin*up*.97f;
            g.sunY=cos*up*.97f;
            g.sunZ=.24f;
            g.sun=open*(up>0?.25f+.75f*day:.35f)*sky.rainBrightness;
        }
        float bright=Math.max(open*(.27f+.73f*day),level.getBrightness(LightLayer.BLOCK,spot)/15f);
        g.bright=g.bright<0?bright:g.bright+(bright-g.bright)*(1-(float)Math.exp(-dt*3));
    }
    private static GpuBuffer upload(GpuBuffer buffer,ByteBuffer data) {
        var device=RenderSystem.getDevice();
        if(buffer==null) buffer=device.createBuffer(()->"Nova shard flight",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,ShatterFlight.BYTES);
        device.createCommandEncoder().writeToBuffer(buffer.slice(),data);
        return buffer;
    }

    /** A lethal first hit can arrive in the same packet batch as removal. */
    private static void standingPlayer(Body b) {
        if(!(b.target instanceof Player player) || !(Minecraft.getInstance().getEntityRenderDispatcher()
                .getRenderer(player) instanceof LivingEntityRenderer<?,?,?> renderer)) return;
        b.mesh=mesh(renderer.getModel());
        b.pose=b.mesh.matrices();
        b.anchor=b.position;
        var base=new Matrix4f().rotationY((float)Math.toRadians(-player.getYRot()))
                .translate(0,1.5f,0).scale(1,-1,-1);
        b.mesh.stand(base,b.pose,b.glass.rows,.085f);
        b.mesh.grow(b.glass.grow,.64f,.40f,.40f,.40f,.40f);
    }

    /** Only photograph a body actually drawn in this frame. */
    private static void photograph(Body b,RenderTarget target,Matrix4f view) {
        var g=b.glass;
        var source=target.getColorTexture();
        int w=source.getWidth(0),h=source.getHeight(0);
        var clip=new Matrix4f(projection).mul(view);
        float x1=-1,y1=-1;
        boolean around=false;
        for(var box:b.mesh.boxes) {
            var m=b.mesh.matrix(b.pose,box.part());
            for(int i=0;i<8;i++) {
                clip.transform(m.transform(corner.set((i&1)==0?box.min()[0]-.08f:box.max()[0]+.08f,
                        (i&2)==0?box.min()[1]-.08f:box.max()[1]+.08f,(i&4)==0?box.min()[2]-.08f:box.max()[2]+.08f,1)));
                around|=corner.w<.05f;
                x1=Math.max(x1,corner.x/corner.w);
                y1=Math.max(y1,corner.y/corner.w);
            }
        }
        // Closer than the lens: take the whole screen. The copy always starts in the corner of the
        // screen, because the OpenGL side of the game stretches a copy that starts anywhere else.
        int width=around?w:Math.clamp((int)((x1*.5f+.5f)*w)+3,1,w),height=around?h:Math.clamp((int)((y1*.5f+.5f)*h)+3,1,h);
        var device=RenderSystem.getDevice();
        b.picture=device.createTexture("Nova last picture",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                source.getFormat(),width,height,1,1);
        b.pictureView=device.createTextureView(b.picture);
        device.createCommandEncoder().copyTextureToTexture(source,b.picture,0,0,0,0,0,width,height);
        remember(g.memory,clip,w,h,width,height);
    }

    private static void shatter(Body b,RenderTarget target,Matrix4f view) {
        var g=b.glass;
        if(b.posed && projection!=null) photograph(b,target,view);
        else g.memory.zero(); // No frozen UVs. Use the shader's tinted glass instead of the empty background.
        var geometry=b.mesh.geometry();
        float[] places=new float[geometry.centre().length],normals=new float[places.length];
        var p=new Vector3f();
        for(int i=0;i<geometry.part().length;i++) {
            var m=b.mesh.matrix(b.pose,geometry.part()[i]);
            store(m.transformPosition(load(p,geometry.centre(),3*i)),places,3*i);
            m.transformDirection(load(p,geometry.normal(),3*i));
            store(p.lengthSquared()>1e-9f?p.normalize():p.set(0,1,0),normals,3*i);
        }
        if(b.struck>=0) b.mesh.matrix(b.pose,b.struck).transformPosition(p.set(b.mark));
        else load(p,places,0);
        var body=b.position;
        var push=new Vec3(b.look.x,0,b.look.z);
        push=push.lengthSqr()<1e-4?Vec3.ZERO:push.normalize().add(0,.12,0);
        var speed=new Vec3(body.x-b.target.xo,body.y-b.target.yo,body.z-b.target.zo).scale(20);
        if(!b.posed || speed.lengthSqr()>100) speed=Vec3.ZERO;
        g.deathStyle=Shatter.style;
        if(infall(g.deathStyle)) {
            chest(g,b.mesh,places);
            g.middle[3]=(float)(body.y-b.anchor.y);
            if(g.deathStyle==Shatter.RIFT || g.deathStyle==Shatter.VERDICT) {
                if(b.target instanceof Player) g.captureArmor(b.target);
                g.light=b.target instanceof AbstractClientPlayer?1:0;
                // Keep the tear in place even if the camera turns after the hit.
                var toward=view.transpose(new Matrix4f()).transformDirection(new Vector3f(0,0,1));
                if(g.deathStyle==Shatter.VERDICT && Minecraft.getInstance().player!=null) {
                    // The killer's eyes, independent of third-person or free camera direction.
                    var eyes=Minecraft.getInstance().player.getEyePosition();
                    double dx=eyes.x-b.anchor.x-g.middle[0],dz=eyes.z-b.anchor.z-g.middle[2];
                    if(dx*dx+dz*dz>.0001)
                        toward.set((float)dx,(float)(eyes.y-body.y-1.34),(float)dz).normalize();
                }
                g.viewX=toward.x;
                g.viewY=toward.y;
                g.viewZ=toward.z;
            }
            flights[b.slot]=upload(flights[b.slot],boxes(b.mesh));
        } else {
            var plan=new ShatterFlight.Break(level,b.anchor,(float)(body.y-b.anchor.y),places,normals,p.x,p.y,p.z,push,speed,
                    FORCE.value*.01f,System.nanoTime(),g.deathStyle);
            b.plan=CompletableFuture.supplyAsync(()->ShatterFlight.plan(plan),Workers.POOL);
        }
        // Nothing moves before the end of the freeze, so the first frames can do with any flight.
        if(flights[b.slot]==null) flights[b.slot]=upload(null,ByteBuffer.allocateDirect(ShatterFlight.BYTES));
        b.places=places;
        g.dead=0;
        b.waited=0;
        if(SOUND.value>0 && !infall(g.deathStyle)) level.playLocalSound(body.x,body.y+b.target.getBbHeight()*.5,body.z,SoundEvents.GLASS_BREAK,
                SoundSource.PLAYERS,SOUND.value*.01f,.82f+.2f*level.getRandom().nextFloat(),false);
    }
    // Aim at the torso in the captured pose. Non-humanoid models can lack a named body.
    private static void chest(Glass g,ShatterMesh mesh,float[] places) {
        for(var box:mesh.boxes) if(mesh.torso(box.part())) {
            float[] a=box.min(),b=box.max();
            var center=new Vector3f((a[0]+b[0])*.5f,a[1]+(b[1]-a[1])*.34f,(a[2]+b[2])*.5f);
            store(Preview.turn(g.rows,box.part(),center,1),g.middle,0);
            store(Preview.turn(g.rows,box.part(),new Vector3f(0,0,-1),0),g.lamps,0);
            return;
        }
        for(int i=0;i<3;i++) {
            float lo=places[i],hi=lo;
            for(int k=i+3;k<places.length;k+=3) {
                lo=Math.min(lo,places[k]);
                hi=Math.max(hi,places[k]);
            }
            g.middle[i]=lo+(hi-lo)*(i==1?.65f:.5f);
        }
    }
    private static Vector3f load(Vector3f p,float[] in,int at) { return p.set(in[at],in[at+1],in[at+2]); }
    private static void store(Vector3f p,float[] out,int at) {
        out[at]=p.x;
        out[at+1]=p.y;
        out[at+2]=p.z;
    }
    /** From a place in the world to its pixel in a copy of the lower left part of the screen. */
    private static void remember(Matrix4f out,Matrix4f clip,int w,int h,int width,int height) {
        out.identity().m00(.5f*w/width).m11(.5f*h/height)
                .m30(.5f*w/width).m31(.5f*h/height).mul(clip);
    }

    /** The cracks shine where the blows landed. Later a few of the flying shards carry the light. */
    private static void shine(Body b) {
        var g=b.glass;
        if(g.broken() && infall(g.deathStyle)) return;
        var p=new Vector3f();
        java.util.Arrays.fill(g.lamps,0);
        float x=0,y=0,z=0,all=0;
        boolean whole=!g.broken() || g.flash>0;
        for(int i=0;i<(whole?IMPACTS:LAMPS);i++) {
            float strength;
            if(whole) {
                if(i>=g.count || b.marks[i]==null || !b.posed) continue;
                b.mesh.matrix(b.pose,b.parts[i]).transformPosition(p.set(b.marks[i]));
                float age=g.impacts[4*i+3],fresh=Math.clamp((3.8f-age)/1.4f,0f,1f);
                strength=(1-(float)Math.exp(-age*14))*(Math.max(.30f*fresh,Math.min(1,g.damage*14)*(.26f+.34f*g.damage))+.75f*(float)Math.exp(-age*5.5f));
                strength/=.62f+.12f*g.count;
            } else {
                int n=b.places.length/3,id=(2*i+1)*n/(2*LAMPS);
                float t=ShatterFlight.at(b.path,b.places,id,g.dead-FREEZE-hold(g.deathStyle),p),age=Math.max(0,t)/(FALL.value*1.1f);
                float left=Math.clamp((1-age)/.55f,0f,1f);
                strength=.67f*left*left*(3-2*left)+.88f*(float)Math.exp(-Math.max(0,t)*5);
            }
            // Blows share the lamps. A lamp stands in the middle of its blows.
            int k=4*(i%LAMPS);
            g.lamps[k]+=p.x*strength;
            g.lamps[k+1]+=p.y*strength;
            g.lamps[k+2]+=p.z*strength;
            g.lamps[k+3]+=strength;
            x+=p.x*strength;
            y+=p.y*strength;
            z+=p.z*strength;
            all+=strength;
        }
        for(int k=0;k<g.lamps.length;k+=4) if(g.lamps[k+3]>0) for(int i=0;i<3;i++) g.lamps[k+i]/=g.lamps[k+3];
        if(all<=0) return;
        g.middle[0]=x/all;
        g.middle[1]=y/all;
        g.middle[2]=z/all;
        g.middle[3]=g.broken()?5.2f:4.2f;
        g.range=RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2;
        // The stars light the same ground. Together at full strength they would burn it white.
        g.light=LIGHT.value*.01f*(Constellations.enabled?.8f:1.5f);
    }

    /** Ordinary transparency shares one pass with the terrain. The glass waits until it is over. */
    public static void defer() { classic=!bodies.isEmpty(); }
    public static void drawDeferred(LevelRenderState state,RenderTarget target) {
        if(!classic) return;
        classic=false;
        drawAfterOit(state,target);
    }
    public static void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if(bodies.isEmpty() || target.getDepthTextureView()==null) return;
        var view=RenderSystem.getModelViewMatrixCopy();
        var eye=state.cameraRenderState.pos;
        boolean blind=state.cameraRenderState.entityRenderState.doesMobEffectBlockSky,any=false;
        for(var b:bodies) {
            var g=b.glass;
            if(g.broken()) b.visible=g.dead<ending(g);
            else if(b.combat.dead()) {
                if(b.pose==null) standingPlayer(b);
                b.visible=b.mesh!=null && b.mesh.ready();
                if(b.visible) {
                    if(b.eye!=null) strike(b);
                    shatter(b,target,view);
                    if(b.posed) g.flash=.6f;
                }
            } else b.visible=!infall(Shatter.style) && b.posed && b.mesh.ready() && g.count>0;
            b.visible&=!blind;
            any|=b.visible;
        }
        if(!any) return;
        int w=target.getColorTexture().getWidth(0),h=target.getColorTexture().getHeight(0);
        ConstellationLight.capture(target);
        if(frame==null) frame=new MappableRingBuffer(()->"Nova glass bodies",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*SLOTS);
        try(var mapped=frame.currentBuffer().map(false,true)) {
            var data=mapped.data();
            for(var b:bodies) if(b.visible) shine(b);
            for(var b:bodies) if(b.visible) b.glass.write(data,PART*b.slot,b.glass.broken()?b.glass.deathStyle:Shatter.style,(float)(b.anchor.x-eye.x),
                    (float)(b.anchor.y-eye.y),(float)(b.anchor.z-eye.z),w,h);
        }
        written=true;
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova glass",
                target.getColorTextureView(),Optional.empty(),target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var transform=RenderSystem.getDynamicUniforms().writeTransform(view);
            for(var b:bodies) if(b.visible) {
                // The game still drew the body itself in the frame of the death.
                boolean pieces=b.glass.broken() && b.glass.flash==0;
                var slice=frame.currentBuffer().slice(PART*b.slot,BYTES);
                if(b.glass.broken() && infall(b.glass.deathStyle)) {
                    if(pieces) lens(pass,transform,slice,b.glass.deathStyle,b.glass,ConstellationLight.scene(),b.mesh,flights[b.slot],b.pictureView,
                            b.target instanceof AbstractClientPlayer player?player.getSkin().body().texturePath():null);
                    continue;
                }
                draw(pass,b.mesh,pieces,transform,slice,
                        ConstellationLight.scene(),flights[b.slot],b.pictureView);
            }
        }
        if(LIGHT.value==0 && GLOW.value==0) return;
        // After the glass, so that it shines over the shards as well. The depth is read here, not tested.
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova glass light",
                target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LIGHTS));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            for(var b:bodies) if(b.visible) {
                if(b.glass.broken() && infall(b.glass.deathStyle)) continue;
                pass.setUniform("Shatter",frame.currentBuffer().slice(PART*b.slot,BYTES));
                pass.draw(3,1,0,0);
            }
        }
    }
    // Infall uses the flight slot for the uncut model. Two vectors describe a whole cuboid.
    private static int boxCount(ShatterMesh mesh) { return Math.min(mesh.boxes.length,ShatterFlight.BYTES/32); }
    private static ByteBuffer boxes(ShatterMesh mesh) {
        var out=ByteBuffer.allocateDirect(ShatterFlight.BYTES).order(java.nio.ByteOrder.nativeOrder());
        for(int i=0;i<boxCount(mesh);i++) {
            var box=mesh.boxes[i];
            for(float v:box.min()) out.putFloat(v);
            out.putFloat(box.part());
            for(float v:box.max()) out.putFloat(v);
            out.putFloat(mesh.region(box.part()));
            // The final 16 cuboid slots carry UVs for all six faces of a player, including mirrored arms.
            if(i>=16 || boxCount(mesh)>400) continue;
            for(var face:box.faces()) {
                var vertices=face.vertices();
                if(vertices.length!=4) continue;
                int[] masks=new int[4];
                int common=7,any=0;
                for(int k=0;k<4;k++) {
                    var v=vertices[k];
                    int mask=(v.worldX()>(box.min()[0]+box.max()[0])*.5f?1:0)
                            |(v.worldY()>(box.min()[1]+box.max()[1])*.5f?2:0)
                            |(v.worldZ()>(box.min()[2]+box.max()[2])*.5f?4:0);
                    masks[k]=mask;
                    common&=mask;
                    any|=mask;
                }
                int axis=Integer.numberOfTrailingZeros(7^(common^any));
                if(axis>=3) continue;
                int side=2*axis+((common>>axis)&1);
                for(int k=0;k<4;k++) {
                    int u=masks[k]>>((axis+1)%3)&1,v=masks[k]>>((axis+2)%3)&1;
                    int at=16*800+32*(6*i+side)+8*(u+2*v);
                    out.putFloat(at,vertices[k].u()).putFloat(at+4,vertices[k].v());
                }
            }
        }
        return out.rewind();
    }
    private static void lens(RenderPass pass,GpuBufferSlice transform,GpuBufferSlice glass,int style,Glass state,GpuTextureView scene,
                             ShatterMesh mesh,GpuBuffer boxes,GpuTextureView picture,Identifier skin) {
        var smoke=style==Shatter.SINGULARITY?HomeSmoke.view():null;
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        if(style!=Shatter.VERDICT) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(LENS));
            pass.setUniform("DynamicTransforms",transform);
            pass.setUniform("Shatter",glass);
            pass.setUniform("Scene",scene,sampler);
            pass.setUniform("Smoke",smoke==null?scene:smoke,smoke==null?sampler:HomeSmoke.sampler());
            pass.draw(6,1,0,0);
        }
        pass.setPipeline(RenderSystem.getCompiledPipeline(INFALL));
        pass.setUniform("DynamicTransforms",transform);
        pass.setUniform("Shatter",glass);
        pass.setUniform("Boxes",boxes);
        var body=skin==null?scene:Minecraft.getInstance().getTextureManager().getTexture(skin).getTextureView();
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setUniform("BodySkin",body,nearest);
        for(int i=0;i<4;i++) {
            var id=state.equipment[i];
            pass.setUniform(ARMOR[i],id==null?body:Minecraft.getInstance().getTextureManager().getTexture(id).getTextureView(),nearest);
        }
        pass.setUniform("Frozen",picture==null?scene:picture,sampler);
        pass.draw(6*6*16*16*boxCount(mesh)*(state.worn==0?1:3),1,0,0);
    }
    private static void draw(RenderPass pass,ShatterMesh mesh,boolean pieces,GpuBufferSlice transform,GpuBufferSlice glass,
                             GpuTextureView scene,GpuBuffer flight,GpuTextureView picture) {
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pieces?PIECES:CRACKS));
        pass.setUniform("DynamicTransforms",transform);
        pass.setUniform("Shatter",glass);
        pass.setUniform("Scene",scene,sampler);
        if(pieces) {
            pass.setUniform("Flight",flight);
            pass.setUniform("Frozen",picture!=null?picture:scene,sampler);
        }
        mesh.draw(pass,pieces);
    }
    /** The graphics card may still read this frame's part, so the next frame writes to another one. */
    public static void finishFrame() {
        projection=null;
        if(!written) return;
        written=false;
        frame.rotate();
    }

    public static void clear() {
        for(var b:bodies) b.close();
        bodies.clear();
        level=null;
        aimed=null;
        projection=null;
        classic=false;
    }
    public static void close() {
        clear();
        for(var mesh:meshes) mesh.close();
        meshes.clear();
        for(int i=0;i<SLOTS;i++) if(flights[i]!=null) {
            flights[i].close();
            flights[i]=null;
        }
        written=false;
        if(frame!=null) frame.close();
        frame=null;
        ConstellationLight.close();
    }

    /** A looping fight for the settings panel: five blows and a kill. */
    static final class Preview implements AutoCloseable {
        private static final int TILES=Shatter.STYLES.length;
        // Seconds, then places on the resting model: the chest, the face, the belly, an arm and a leg.
        private static final float[] BLOWS={.35f,.95f,1.5f,2.0f,2.5f},
                PLACES={.10f,.20f,-.125f, -.09f,-.27f,-.25f, -.08f,.56f,-.125f, .32f,.30f,-.125f, .10f,1.02f,-.125f};
        private static final float KILL=3.15f,REST=.55f;
        private final Glass[] glass=new Glass[TILES];
        private final GpuBuffer[] flight=new GpuBuffer[TILES];
        private final GpuTexture[] textures=new GpuTexture[2];
        private final GpuTextureView[] views=new GpuTextureView[2];
        private CompletableFuture<ByteBuffer[]> plans;
        private MappableRingBuffer data;
        private ShatterMesh mesh;
        private int force=-1;

        private float time(int i,double phase) {
            if(infall(i)) return (float)((phase+(i==Shatter.RIFT?3.05:2.65))%(KILL+collapse(i)+.18));
            if(i==Shatter.QUANTUM) return (float)((phase+2.45)%(KILL+FREEZE+LOCK+FALL.value*1.25f+REST));
            if(i==Shatter.DISPERSION) return (float)((phase+1.85)%(KILL+FREEZE+FALL.value*.70f+REST*.5f));
            return (float)((phase+i*1.55)%(KILL+FREEZE+FALL.value*1.25f+REST));
        }
        /** The avatar is replaced by its shards after the kill. */
        boolean alive(int i,double phase) { return !ready() || textures[1]==null || time(i,phase)<KILL; }
        private boolean ready() { return flight[0]!=null && mesh.ready(); }

        void prepare(EntityModel<?> model) {
            if(mesh==null || mesh.root!=model.root() || mesh.shards!=SHARDS.value) {
                if(mesh!=null) mesh.close();
                mesh=new ShatterMesh(model.root(),SHARDS.value);
                force=-1;
            }
            if(plans!=null && plans.isDone()) {
                var done=plans.join();
                for(int i=0;i<TILES;i++) flight[i]=upload(flight[i],done[i]);
                plans=null;
            }
            if(!mesh.ready() || force==FORCE.value || plans!=null) return;
            force=FORCE.value;
            var base=new Matrix4f().translation(0,1.5f,0).scale(1,-1,-1);
            var geometry=mesh.geometry();
            var falls=new ShatterFlight.Break[TILES];
            for(int i=0;i<TILES;i++) {
                var g=glass[i]=new Glass();
                mesh.stand(base,mesh.matrices(),g.rows,.085f);
                mesh.grow(g.grow,.64f,.40f,.40f,.40f,.40f);
                float[] places=new float[geometry.centre().length],normals=new float[places.length];
                var p=new Vector3f();
                for(int k=0;k<geometry.part().length;k++) {
                    store(turn(g.rows,geometry.part()[k],load(p,geometry.centre(),3*k),1),places,3*k);
                    store(turn(g.rows,geometry.part()[k],load(p,geometry.normal(),3*k),0),normals,3*k);
                }
                if(infall(i)) {
                    chest(g,mesh,places);
                    continue;
                }
                // The panel has no blocks, only a floor.
                falls[i]=new ShatterFlight.Break(null,Vec3.ZERO,0,places,normals,0,1.1f,.2f,
                        new Vec3(.35,.05,-.25),Vec3.ZERO,.62f*force*.01f,31+i,i);
            }
            var sourceMesh=mesh;
            plans=CompletableFuture.supplyAsync(()->{
                var done=new ByteBuffer[TILES];
                for(int i=0;i<TILES;i++) done[i]=falls[i]==null
                        ?boxes(sourceMesh):ShatterFlight.plan(falls[i]);
                return done;
            },Workers.POOL);
        }
        private static Vector3f turn(float[] rows,int part,Vector3f p,float w) {
            int r=12*part;
            return p.set(rows[r]*p.x+rows[r+1]*p.y+rows[r+2]*p.z+rows[r+3]*w,rows[r+4]*p.x+rows[r+5]*p.y+rows[r+6]*p.z+rows[r+7]*w,
                    rows[r+8]*p.x+rows[r+9]*p.y+rows[r+10]*p.z+rows[r+11]*w);
        }

        /** Runs after the avatars are drawn. Clip matrices and projections belong to one tile each. */
        void draw(RenderTarget target,Matrix4f view,Vector3f offset,Matrix4f[] clip,GpuBufferSlice[] projections,
                  double phase,int cell,int height,Identifier skin) {
            if(!ready()) return;
            var device=RenderSystem.getDevice();
            var encoder=device.createCommandEncoder();
            var source=target.getColorTexture();
            int w=source.getWidth(0),h=source.getHeight(0);
            boolean first=textures[1]==null;
            for(int i=0;i<textures.length;i++) if(textures[i]==null) {
                textures[i]=device.createTexture("Nova glass preview",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                        source.getFormat(),w,h,1,1);
                views[i]=device.createTextureView(textures[i]);
            }
            encoder.copyTextureToTexture(source,textures[0],0,0,0,0,0,w,h);
            var toward=view.transpose(new Matrix4f()).transformDirection(new Vector3f(0,0,1));
            for(int i=0;i<TILES;i++) {
                var g=glass[i];
                float t=time(i,phase);
                if(first || t<KILL) {
                    // The shards carry the picture from the last frame before the kill.
                    encoder.copyTextureToTexture(source,textures[1],0,i*cell,0,i*cell,0,cell,height);
                    remember(g.memory,new Matrix4f(clip[i]).translate(offset),w,h,w,h);
                }
                g.count=0;
                g.damage=0;
                for(int k=0;k<BLOWS.length;k++) if(t>BLOWS[k]) {
                    g.impact(PLACES[3*k],PLACES[3*k+1],PLACES[3*k+2],t-BLOWS[k]);
                    g.damage+=.19f*(1-(float)Math.exp(-(t-BLOWS[k])*12));
                }
                g.dead=t<KILL?-1:t-KILL;
                g.clock=(float)phase;
                g.sunX=.38f;
                g.sunY=.72f;
                g.sunZ=.58f;
                g.sun=.8f;
                g.viewX=toward.x;
                g.viewY=toward.y;
                g.viewZ=toward.z;
                g.distant=1;
                g.range=cell/(float)w;
                if(i==Shatter.RIFT || i==Shatter.VERDICT) g.light=1;
            }
            if(data==null) data=new MappableRingBuffer(()->"Nova glass preview",
                    GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*TILES);
            try(var mapped=data.currentBuffer().map(false,true)) {
                for(int i=0;i<TILES;i++) glass[i].write(mapped.data(),PART*i,i,offset.x,offset.y,offset.z,w,h);
            }
            try(var pass=encoder.createRenderPass(()->"Nova glass preview",target.getColorTextureView(),
                    Optional.empty(),target.getDepthTextureView(),OptionalDouble.empty())) {
                var transform=RenderSystem.getDynamicUniforms().writeTransform(view);
                for(int i=0;i<TILES;i++) if(glass[i].broken() || glass[i].count>0) {
                    pass.enableScissor(i*cell,0,cell,height);
                    pass.setUniform("Projection",projections[i]);
                    var slice=data.currentBuffer().slice(PART*i,BYTES);
                    if(infall(i)) {
                        if(glass[i].broken()) lens(pass,transform,slice,i,glass[i],views[0],mesh,flight[i],views[1],skin);
                        continue;
                    }
                    ShatterRenderer.draw(pass,mesh,glass[i].broken(),transform,slice,
                            views[0],flight[i],views[1]);
                }
            }
            data.rotate();
        }
        @Override public void close() {
            if(mesh!=null) mesh.close();
            if(data!=null) data.close();
            for(var f:flight) if(f!=null) f.close();
            for(int i=0;i<textures.length;i++) if(textures[i]!=null) {
                views[i].close();
                textures[i].close();
            }
        }
    }
}
