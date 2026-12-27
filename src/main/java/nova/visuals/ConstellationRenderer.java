package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static nova.visuals.Constellations.Param.*;

/** Every confirmed hit of the player lights a star around the enemy. A kill sets the figure off. */
public final class ConstellationRenderer {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/constellation");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/constellation"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Figure",UniformType.UNIFORM_BUFFER)
                    .withUniform("Swarm",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();

    public static final RenderPipeline LIGHT_PIPELINE=ConstellationLight.PIPELINE;

    // Quads of one figure. The order and the numbers are repeated in constellation.vsh.
    private static final int LINK_MOTES=14, STAR_MOTES=6, FLASHES=2;
    private static int quads(int style,int stars,int links) {
        int backdrop=style==Constellations.NEBULA?stars:style==Constellations.ZODIAC?1:0;
        return backdrop+links*(1+LINK_MOTES)+stars*(2+STAR_MOTES)+FLASHES;
    }
    static final int INDICES=6*(quads(Constellations.NEBULA,ConstellationFigure.MAX_STARS,ConstellationFigure.MAX_LINKS));
    private static final int SLOTS=4;
    private static final float FADE=1.5f, FINALE=3f;
    // Stiffness of the springs that carry the figure.
    private static final double FOLLOW=14, RISE=9, TURN=14;

    private static final class Figure {
        final ConstellationFigure shape;
        final ConstellationSwarm swarm;
        final LivingEntity target;
        final float scale;
        int slot,wave;
        double x,y,z,yaw,lastX=Double.NaN,lastZ,speedX,speedZ,moveX,moveY,moveZ,spin;
        // Health at the lowest point and the stars lit by then. Healing takes them back.
        float health,low,nextReturn;
        int lit;
        float now,idle,fade=1,waveStart,finale=Float.NaN;
        boolean dirty,leaving;
        final CombatTarget combat;
        // Where the body really is, and how bright it is there. Both only matter to the light.
        double bodyX,bodyY,bodyZ;
        float ambient=-1;
        Figure(LivingEntity target,float scale) {
            this.target=target;
            combat=CombatTarget.watch(target);
            this.scale=scale;
            long seed=System.nanoTime()^target.getId()*0x9E3779B97F4A7C15L;
            shape=new ConstellationFigure(seed);
            swarm=new ConstellationSwarm(~seed);
        }
        boolean ended() { return !Float.isNaN(finale); }
    }

    // The game thread also draws the frame, so hits and drawing never meet.
    private static final List<Figure> figures=new ArrayList<>();
    private static final GpuBuffer[] buffers=new GpuBuffer[SLOTS];
    private static ByteBuffer upload;
    // One part per figure, rewritten every frame. Uniform blocks start at multiples of 256 bytes.
    private static final int PART=(ConstellationSwarm.BYTES+255)/256*256;
    private static MappableRingBuffer flight;
    private static boolean flying;
    private static ClientLevel level;
    private static long previous;
    private static boolean classic;
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();

    private ConstellationRenderer() {}

    static void hit(LivingEntity target) {
        var mc=Minecraft.getInstance();
        if(!Constellations.enabled || OPACITY.value==0 || mc.player==null || target==mc.player || target instanceof ArmorStand
                || Constellations.playersOnly && !(target instanceof Player) || target.isInvisible()) return;
        if(level!=mc.level) {
            clear();
            level=mc.level;
        }
        Figure figure=null;
        for(var f:figures) if(f.target==target && !f.leaving && !f.ended()) figure=f;
        Vec3 eye=mc.player.getEyePosition();
        if(figure==null) figure=begin(target,eye);
        var box=target.getBoundingBox();
        var middle=box.getCenter();
        // A shot can land after the crosshair has moved on. It still comes from this side.
        Vec3 point=box.inflate(.1).clip(eye,eye.add(mc.player.getViewVector(1f).scale(96))).orElse(null);
        if(point==null) point=middle.add(0,(shotHeight(figure)-.5)*target.getBbHeight()*.8,0);
        double dx=point.x-middle.x,dy=point.y-middle.y,dz=point.z-middle.z,sin=Math.sin(figure.yaw),cos=Math.cos(figure.yaw);
        light(figure,(float)((dx*cos-dz*sin)/figure.scale),(float)(dy/figure.scale),
                (float)((dx*sin+dz*cos)/figure.scale),figure.now);
        figure.idle=0;
        figure.combat.hit();
        wound(figure,target.getHealth(),target.getMaxHealth());
    }
    private static double shotHeight(Figure figure) { return (figure.shape.stars*.618034)%1; }

    private static Figure begin(LivingEntity target,Vec3 eye) {
        int active=0;
        Figure oldest=null;
        for(var f:figures) if(!f.leaving && !f.ended()) {
            if(oldest==null || f.idle>oldest.idle) oldest=f;
            active++;
        }
        if(active==SLOTS-1) oldest.leaving=true;
        if(figures.size()==SLOTS) {
            var evicted=oldest!=null?oldest:figures.getFirst();
            evicted.combat.release();
            figures.remove(evicted);
        }
        float scale=Math.clamp(Math.max(target.getBbHeight()/1.8f,target.getBbWidth()/1.2f),.55f,2.6f);
        var figure=new Figure(target,scale);
        int used=0;
        for(var f:figures) used|=1<<f.slot;
        while((used>>figure.slot&1)!=0) figure.slot++;
        figure.x=target.getX();
        figure.y=target.getY()+target.getBbHeight()*.5;
        figure.z=target.getZ();
        figure.bodyX=figure.x;
        figure.bodyY=figure.y;
        figure.bodyZ=figure.z;
        figure.yaw=Math.atan2(eye.x-figure.x,eye.z-figure.z);
        figures.add(figure);
        return figure;
    }

    private static void light(Figure figure,float x,float y,float z,float when) {
        var shape=figure.shape;
        // A complete figure answers with a wave from the star closest to the hit.
        boolean full=shape.alive>=Math.min(STARS.value,ConstellationFigure.MAX_STARS);
        figure.wave=full?shape.nearest(x,y):shape.stars>shape.alive?shape.revive(when):shape.add(x,y,z,when);
        figure.waveStart=full?when:when+ConstellationFigure.FLIGHT*.8f;
        figure.dirty|=!full;
    }

    /** Freeze at the fight, even when the server has already moved the player back to spawn. */
    private static void finish(Figure figure) {
        figure.shape.complete(STARS.value,figure.now);
        figure.fade=1;
        figure.dirty=true;
        figure.finale=figure.now;
        figure.waveStart=-10;
    }

    public static void prepare(LevelRenderState state) {
        if(figures.isEmpty()) {
            if(!Constellations.enabled && upload!=null) close();
            return;
        }
        var mc=Minecraft.getInstance();
        if(!Constellations.enabled || OPACITY.value==0 || mc.level!=level) {
            close();
            return;
        }
        long time=System.nanoTime();
        float dt=mc.isPaused()?0:Math.clamp((time-previous)*1e-9f,0f,.1f),step=dt*SPEED.value*.01f;
        previous=time;
        var eye=state.cameraRenderState.pos;
        for(int i=figures.size()-1;i>=0;i--) {
            var f=figures.get(i);
            f.now+=step;
            f.idle+=dt;
            follow(f,state.worldPartialTicks,eye,dt);
            if(LIGHT.value>0) surroundings(f,state,dt);
            if(f.ended()?f.now-f.finale>FINALE:f.fade<=0 || f.shape.stars==0) {
                figures.remove(i).combat.release();
                continue;
            }
            if(f.dirty) {
                f.dirty=false;
                buffers[f.slot]=write(buffers[f.slot],f.shape);
            }
        }
        if(!figures.isEmpty()) {
            if(flight==null) flight=new MappableRingBuffer(()->"Nova constellation flight",
                    GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*SLOTS);
            try(var mapped=flight.currentBuffer().map(false,true)) {
                var data=mapped.data();
                for(var f:figures) {
                    data.position(PART*f.slot);
                    f.swarm.write(data,f.shape,f.scale*SIZE.value*.01f,f.yaw,f.bodyX-f.x,f.bodyY-f.y,f.bodyZ-f.z);
                }
            }
            flying=true;
        }
        EffectQuads.prepare(INDICES);
    }
    /** The graphics card may still read this frame's part, so the next frame writes to another one. */
    public static void finishFrame() {
        if(!flying) return;
        flying=false;
        flight.rotate();
    }

    // Damage and health arrive independently. Keep at least one star per hit on servers
    // that mask HP, and catch up to the visible wound whenever health is available.
    private static void wound(Figure f,float health,float max) {
        f.health=f.low=health;
        if(max>0 && health>0 && health<max) {
            int count=(int)Math.ceil(STARS.value*(1.0-health/(double)max)-.00001);
            if(count>f.shape.alive) {
                f.shape.fill(count,f.now);
                f.dirty=true;
            }
        }
        f.lit=f.shape.alive;
    }

    /** Regained health calls the stars back one at a time, the newest first. At full health none is left. */
    private static void heal(Figure f) {
        var shape=f.shape;
        float health=f.target.getHealth(),max=f.target.getMaxHealth();
        if(health<f.health-.01f) wound(f,health,max);
        f.health=health;
        // Some servers hide health. Without a visible wound there is nothing to heal.
        if(f.low<max-.01f && health>f.low) {
            int keep=health>=max-.01f?0:(int)Math.ceil(f.lit*(max-health)/(max-f.low)-.001f);
            if(shape.alive>keep && f.now>=f.nextReturn) {
                shape.retire(f.now);
                f.nextReturn=f.now+.16f;
                f.idle=0;
                f.dirty=true;
            }
        }
        f.dirty|=shape.settle(f.now);
    }

    private static void follow(Figure f,float partial,Vec3 eye,float dt) {
        var target=f.target;
        if(f.ended()) return;
        if(f.combat.dead()) {
            finish(f);
            return;
        }
        heal(f);
        // An invisible or lost enemy must not be given away by its stars.
        boolean lost=target.isRemoved() || target.isInvisible();
        if(lost || f.idle>LIFETIME.value) f.leaving=true;
        if(f.leaving) f.fade-=dt/FADE;
        double stepX=0,stepY=0,stepZ=0;
        if(!lost) {
            var p=target.getPosition(partial);
            double py=p.y+target.getBbHeight()*.5;
            stepX=p.x-f.bodyX;
            stepY=py-f.bodyY;
            stepZ=p.z-f.bodyZ;
            f.bodyX=p.x;
            f.bodyY=py;
            f.bodyZ=p.z;
            if(p.distanceToSqr(f.x,p.y,f.z)>64 || Math.abs(py-f.y)>8) {
                // A teleport, not a step.
                f.x=p.x;
                f.y=py;
                f.z=p.z;
                f.lastX=Double.NaN;
                f.swarm.reset();
                f.moveX=f.moveY=f.moveZ=f.speedX=f.speedZ=0;
            } else if(dt>0) {
                boolean known=!Double.isNaN(f.lastX);
                double s=1-Math.exp(-dt*14);
                f.speedX+=((known?(p.x-f.lastX)/dt:0)-f.speedX)*s;
                f.speedZ+=((known?(p.z-f.lastZ)/dt:0)-f.speedZ)*s;
                f.lastX=p.x;
                f.lastZ=p.z;
                // A critically damped spring moves without jerks. It also knows the enemy's
                // speed, so a running enemy stays in the middle. Jumps are followed softly.
                int steps=(int)Math.ceil(dt*200);
                double h=dt/steps;
                for(int i=0;i<steps;i++) {
                    f.moveX+=h*(FOLLOW*FOLLOW*(p.x-f.x)+2*FOLLOW*(f.speedX-f.moveX));
                    f.moveZ+=h*(FOLLOW*FOLLOW*(p.z-f.z)+2*FOLLOW*(f.speedZ-f.moveZ));
                    f.moveY+=h*(RISE*RISE*(py-f.y)-2*RISE*f.moveY);
                    f.x+=h*f.moveX;
                    f.y+=h*f.moveY;
                    f.z+=h*f.moveZ;
                }
            }
        }
        // Time stands still in a paused game, but the body can still move by a rounding step.
        f.swarm.step(f.shape,f.scale*SIZE.value*.01f,Math.atan2(eye.x-f.bodyX,eye.z-f.bodyZ),
                stepX,stepY,stepZ,f.speedX,f.speedZ,dt);
        if(dt<=0) return;
        double turn=Math.IEEEremainder(Math.atan2(eye.x-f.x,eye.z-f.z)-f.yaw,2*Math.PI);
        int steps=(int)Math.ceil(dt*200);
        double h=dt/steps;
        for(int i=0;i<steps;i++) {
            f.spin+=h*(TURN*TURN*turn-2*TURN*f.spin);
            f.yaw+=h*f.spin;
            turn-=h*f.spin;
        }
    }

    /** Stars shine brightly at night and in caves, and only tint the ground in daylight. */
    private static void surroundings(Figure f,LevelRenderState state,float dt) {
        float bright=brightness(level,spot.set(f.x,f.y,f.z),state);
        f.ambient=f.ambient<0?bright:f.ambient+(bright-f.ambient)*(1-(float)Math.exp(-dt*3));
    }
    /** How bright the world is at this place, from 0 to 1. */
    static float brightness(net.minecraft.client.multiplayer.ClientLevel level,net.minecraft.core.BlockPos spot,LevelRenderState state) {
        var sky=state.skyRenderState;
        float day=0;
        if(sky.skybox==DimensionType.Skybox.OVERWORLD) {
            day=Math.clamp(((float)Math.cos(sky.sunAngle)+.2f)/.4f,0f,1f);
            day*=day*(3-2*day)*(.6f+.4f*sky.rainBrightness);
        }
        float open=level.getBrightness(LightLayer.SKY,spot)/15f*(.27f+.73f*day);
        return Math.max(open,level.getBrightness(LightLayer.BLOCK,spot)/15f);
    }

    private static GpuBuffer write(GpuBuffer buffer,ConstellationFigure shape) {
        var device=RenderSystem.getDevice();
        if(buffer==null) buffer=device.createBuffer(()->"Nova constellation",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,ConstellationFigure.BYTES);
        if(upload==null) upload=ByteBuffer.allocateDirect(ConstellationFigure.BYTES).order(ByteOrder.nativeOrder());
        shape.write(upload);
        device.createCommandEncoder().writeToBuffer(buffer.slice(),upload);
        return buffer;
    }

    /** Ordinary transparency shares one pass with the terrain. The stars wait until it is over. */
    public static void defer() { classic=!figures.isEmpty(); }
    public static void drawDeferred(LevelRenderState state,RenderTarget target) {
        if(!classic) return;
        classic=false;
        drawAfterOit(state,target);
    }

    /** Runs after the surfaces are drawn and before the stars. */
    public static void lightBlocks(LevelRenderState state,RenderTarget target) {
        if(figures.isEmpty() || LIGHT.value==0 || target.getDepthTextureView()==null
                || state.cameraRenderState.entityRenderState.doesMobEffectBlockSky) return;
        var eye=state.cameraRenderState.pos;
        boolean any=false;
        for(var f:figures) any|=lit(f,eye);
        if(!any) return;
        var device=RenderSystem.getDevice();
        int style=Constellations.style;
        float range=device.getDeviceInfo().isZZeroToOne()?1:2;
        ConstellationLight.capture(target);
        try(var pass=device.createCommandEncoder().createRenderPass(()->"Nova starlight",
                target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            ConstellationLight.bind(pass,target);
            for(var f:figures) if(lit(f,eye)) {
                float scale=f.scale*SIZE.value*.01f;
                var view=new Matrix4f(state.cameraRenderState.viewRotationMatrix)
                        .m03(.12f+.88f*f.ambient).m13(range).m23(f.scale)
                        .m30((float)(f.bodyX-eye.x)).m31((float)(f.bodyY-eye.y)).m32((float)(f.bodyZ-eye.z));
                float strength=.95f*LIGHT.value*.01f*OPACITY.value*.01f*(1-.84f*f.ambient);
                var transform=transform(style,f.shape,view,
                        new Vector3f((float)(f.x-eye.x),(float)(f.y-eye.y),(float)(f.z-eye.z)),f.now,
                        f.ended()?f.now-f.finale:-1,Math.max(0,f.fade),(float)f.yaw,scale,f.wave,f.now-f.waveStart,
                        strength,reach(f));
                pass.setUniform("DynamicTransforms",transform);
                pass.setUniform("Figure",buffers[f.slot]);
                pass.setUniform("Swarm",part(f));
                pass.draw(3,1,0,0);
            }
        }
    }
    private static GpuBufferSlice part(Figure f) {
        return flight.currentBuffer().slice(PART*f.slot,ConstellationSwarm.BYTES);
    }
    private static float reach(Figure f) {
        return 6.4f*(float)Math.sqrt(f.scale*SIZE.value*.01f)+(f.ended()?4*Math.min(1,(f.now-f.finale)*8):0);
    }
    private static boolean lit(Figure f,Vec3 eye) {
        double dx=f.x-eye.x,dy=f.y-eye.y,dz=f.z-eye.z;
        return buffers[f.slot]!=null && f.ambient>=0 && dx*dx+dy*dy+dz*dz<96*96;
    }

    public static void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if(figures.isEmpty()) return;
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova constellations",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            draw(state,pass);
        }
    }

    public static void draw(LevelRenderState state,RenderPass pass) {
        if(figures.isEmpty() || state.cameraRenderState.entityRenderState.doesMobEffectBlockSky) return;
        var eye=state.cameraRenderState.pos;
        var view=RenderSystem.getModelViewMatrixCopy();
        for(var f:figures) {
            var buffer=buffers[f.slot];
            if(buffer==null) continue;
            draw(pass,Constellations.style,buffer,part(f),f.shape,view,
                    new Vector3f((float)(f.x-eye.x),(float)(f.y-eye.y),(float)(f.z-eye.z)),
                    f.now,f.ended()?f.now-f.finale:-1,Math.max(0,f.fade),(float)f.yaw,
                    f.scale*SIZE.value*.01f,f.wave,f.now-f.waveStart);
        }
    }

    private static void draw(RenderPass pass,int style,GpuBuffer buffer,GpuBufferSlice swarm,ConstellationFigure shape,
                             Matrix4f view,Vector3f offset,float now,float finale,float fade,float yaw,float scale,int wave,float waveAge) {
        var transform=transform(style,shape,view,offset,now,finale,fade,yaw,scale,wave,waveAge,OPACITY.value*.01f,0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("DynamicTransforms",transform);
        pass.setUniform("Figure",buffer);
        pass.setUniform("Swarm",swarm);
        EffectQuads.draw(pass,6*quads(style,shape.stars,shape.links));
    }
    private static GpuBufferSlice transform(int style,ConstellationFigure shape,Matrix4f view,Vector3f offset,float now,
            float finale,float fade,float yaw,float scale,int wave,float waveAge,float strength,float reach) {
        int a=Constellations.swatch(style,0),b=Constellations.swatch(style,1);
        // The previous transform is compared by reference. Use fresh objects for each figure.
        var color=new Vector4f((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,now);
        var params=new Matrix4f().m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(style)
              .m10(scale).m11(strength).m12(GLOW.value*.01f).m13(finale)
              .m20((float)Math.cos(yaw)).m21((float)Math.sin(yaw)).m22(fade).m23(wave)
              .m30(shape.stars).m31(shape.links).m32(waveAge).m33(reach);
        return RenderSystem.getDynamicUniforms().writeTransform(view,color,offset,params);
    }

    public static void clear() {
        for(var f:figures) f.combat.release();
        figures.clear();
        level=null;
    }
    public static void close() {
        clear();
        for(int i=0;i<SLOTS;i++) if(buffers[i]!=null) {
            buffers[i].close();
            buffers[i]=null;
        }
        upload=null;
        flying=false;
        if(flight!=null) flight.close();
        flight=null;
        classic=false;
        ConstellationLight.close();
    }

    /** One endless fight on the arena of the Studio, with the current settings, see KillDuel. The feet of the victim are the zero of its world. */
    static final class Arena implements AutoCloseable {
        private static final float MIDDLE=.9f;
        private ConstellationFigure shape;
        private ConstellationSwarm swarm;
        private GpuBuffer buffer;
        private MappableRingBuffer flight;
        private float now,waveStart,finale;
        private int wave;
        private boolean dirty,written;
        private double yaw;
        private long seed=System.nanoTime();

        /** Somebody new stands there, and no star yet. */
        void begin(double yaw) {
            shape=new ConstellationFigure(++seed*0x9E3779B97F4A7C15L);
            swarm=new ConstellationSwarm(~seed);
            now=waveStart=wave=0;
            finale=Float.NaN;
            this.yaw=yaw;
            dirty=true;
        }
        /** A blow at this place, and how much of the life is gone with it. */
        void hit(Vector3f at,float wound) {
            float c=(float)Math.cos(yaw),s=(float)Math.sin(yaw),x=at.x*c-at.z*s,y=at.y-MIDDLE,z=at.x*s+at.z*c;
            boolean full=shape.alive>=Math.min(STARS.value,ConstellationFigure.MAX_STARS);
            wave=full?shape.nearest(x,y):shape.stars>shape.alive?shape.revive(now):shape.add(x,y,z,now);
            waveStart=full?now:now+ConstellationFigure.FLIGHT*.8f;
            int count=(int)Math.ceil(STARS.value*wound-.00001);
            if(count>shape.alive) shape.fill(count,now);
            dirty=true;
        }
        void kill() {
            shape.complete(STARS.value,now);
            finale=now;
            waveStart=-10;
            dirty=true;
        }
        private boolean ended() { return !Float.isNaN(finale); }
        boolean over() { return ended() && now-finale>FINALE; }

        /** Outside of a pass. The eye is a place in the world. */
        void prepare(float dt,Vector3f eye) {
            now+=dt*SPEED.value*.01f;
            dirty|=shape.settle(now);
            double to=Math.atan2(eye.x,eye.z);
            if(!ended()) yaw+=Math.IEEEremainder(to-yaw,2*Math.PI)*(1-Math.exp(-dt*7));
            float scale=SIZE.value*.01f;
            swarm.step(shape,scale,to,0,0,0,0,0,dt);
            if(flight==null) flight=new MappableRingBuffer(()->"Nova arena stars",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART);
            else if(written) flight.rotate();
            written=true;
            try(var mapped=flight.currentBuffer().map(false,true)) {
                mapped.data().position(0);
                swarm.write(mapped.data(),shape,scale,yaw,0,0,0);
            }
            if(dirty || buffer==null) buffer=write(buffer,shape);
            dirty=false;
            EffectQuads.prepare(INDICES);
        }
        private boolean shown() { return OPACITY.value>0 && shape.stars>0 && !over(); }
        boolean lights() { return shown() && LIGHT.value>0; }
        /** On the stones around it, all of the light or only a share. The scene is a copy of the picture. */
        void light(RenderPass pass,GpuBufferSlice projection,com.mojang.renderpearl.api.textures.GpuTextureView scene,
                   com.mojang.renderpearl.api.textures.GpuTextureView depth,Matrix4f turned,Vector3f eye,float share) {
            float scale=SIZE.value*.01f,ambient=.22f,range=RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2;
            var view=new Matrix4f(turned).m03(.12f+.88f*ambient).m13(range).m23(1).m30(-eye.x).m31(MIDDLE-eye.y).m32(-eye.z);
            float reach=6.4f*(float)Math.sqrt(scale)+(ended()?4*Math.min(1,(now-finale)*8):0);
            pass.setUniform("Projection",projection);
            ConstellationLight.bind(pass,scene,depth);
            pass.setUniform("DynamicTransforms",transform(Constellations.style,shape,view,new Vector3f(-eye.x,MIDDLE-eye.y,-eye.z),now,ended()?now-finale:-1,1,
                    (float)yaw,scale,wave,now-waveStart,share*.95f*LIGHT.value*.01f*OPACITY.value*.01f*(1-.84f*ambient),reach));
            pass.setUniform("Figure",buffer);
            pass.setUniform("Swarm",flight.currentBuffer().slice(0,ConstellationSwarm.BYTES));
            pass.draw(3,1,0,0);
        }
        void draw(RenderPass pass,Matrix4f turned,Vector3f eye) {
            if(!shown()) return;
            ConstellationRenderer.draw(pass,Constellations.style,buffer,flight.currentBuffer().slice(0,ConstellationSwarm.BYTES),shape,turned,
                    new Vector3f(-eye.x,MIDDLE-eye.y,-eye.z),now,ended()?now-finale:-1,1,(float)yaw,SIZE.value*.01f,wave,now-waveStart);
        }
        @Override public void close() {
            if(buffer!=null) buffer.close();
            if(flight!=null) flight.close();
            buffer=null;
            flight=null;
        }
    }

    /** A looping fight for the settings panel: hits, a finished figure and the finale. */
    static final class Preview implements AutoCloseable {
        private static final int STARS=9;
        private static final float GAP=.34f, HOLD=2.2f, LOOP=GAP*STARS+HOLD+1.7f;
        private final ConstellationFigure[] shapes=new ConstellationFigure[Constellations.STYLES.length];
        private final GpuBuffer[] data=new GpuBuffer[shapes.length];
        // In the preview the enemy stands still, and so do the stars.
        private GpuBuffer still;
        private static final long[] SEEDS={7,21,4};

        void prepare() {
            if(still==null) still=RenderSystem.getDevice().createBuffer(()->"Nova resting stars",
                    GpuBuffer.USAGE_UNIFORM,ByteBuffer.allocateDirect(ConstellationSwarm.BYTES));
            for(int i=0;i<shapes.length;i++) if(shapes[i]==null) {
                var shape=shapes[i]=new ConstellationFigure(SEEDS[i]);
                for(int star=0;star<STARS;star++) {
                    double angle=star*2.399963+i;
                    shape.add((float)Math.cos(angle)*.25f,(float)Math.sin(angle)*.7f,.2f,GAP*star+.1f);
                }
                data[i]=write(null,shape);
            }
        }
        void draw(RenderPass pass,int style,Matrix4f view,double phase) {
            float now=(float)((phase+style*2.1)%LOOP),end=GAP*STARS+HOLD;
            int last=Math.clamp((int)((now-.1f)/GAP),0,STARS-1);
            ConstellationRenderer.draw(pass,style,data[style],still.slice(),shapes[style],view,new Vector3f(0,-.42f,0),now,
                    now>end?now-end:-1,1,0,1,last,now-(GAP*last+.1f+ConstellationFigure.FLIGHT*.8f));
        }
        @Override public void close() { for(var buffer:data) if(buffer!=null) buffer.close(); if(still!=null) still.close(); }
    }
}
