package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static nova.visuals.PearlHelper.Param.*;

/** The path of an ender pearl while it is in the hand, its flight, and the beam where it falls. */
public final class PearlRenderer {
    private static RenderPipeline pipeline(String name,CompareOp depth,boolean hidden) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/pearl");
        var builder=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Pearl",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withDepthStencilState(new DepthStencilState(depth,false))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
                .withCull(false);
        if(hidden) builder.withShaderDefine("HIDDEN");
        return builder.build();
    }
    public static final RenderPipeline SHOWN=pipeline("pearl",CompareOp.GREATER_THAN_OR_EQUAL,false);
    /** The part of the path behind a hill or a wall, much dimmer. */
    public static final RenderPipeline HIDDEN=pipeline("pearl_hidden",CompareOp.LESS_THAN,true);

    /** The light on the blocks and the glow in the air, added to the finished surfaces. */
    public static final RenderPipeline LIGHTS=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/pearl_light"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/pearl_light"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/pearl_light"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();

    // Repeated in pearl.vsh: the line, two strands, the marker and its light; then the rest of a flight.
    private static final int AIM_QUADS=96+2*96+2, QUADS=AIM_QUADS+48+2+64+1+24+1+48;
    static final int INDICES=6*QUADS;
    private static final int FLIGHTS=4, SLOTS=1+FLIGHTS, PART=512;
    private static final float FADE=.7f;
    /** Ten whole turns. The parts of a marker turn 1.6, .7 or 2.2 times as fast, and all of them end up where they began. */
    private static final float TURNS=(float)(Math.PI*20);
    private static final double[] NOBODY=new double[0];

    /** Everything the shader needs about one pearl. */
    static final class Look {
        final PearlPath path=new PearlPath();
        final float[] hand=new float[3],normal={0,1,0},side={1,0,0},turn={1,0,0};
        float blend=1,width,far,opacity=1,mode,now,reveal=1,end=1,age,lit=-1,height,strength=1,mark,shown=1;
        double x,y,z;
        boolean surface;
        /** How bright the world is where the light falls. Below 0 until it is known. */
        float ambient=-1;

        void write(ByteBuffer out,int at,double ex,double ey,double ez,int style,float clock) {
            out.position(at);
            for(int i=0;i<PearlPath.LEGS;i++) four(out,(float)(path.place[3*i]-ex),(float)(path.place[3*i+1]-ey),
                    (float)(path.place[3*i+2]-ez),(float)path.drag[i]);
            for(int i=0;i<PearlPath.LEGS;i++) four(out,(float)path.speed[3*i],(float)path.speed[3*i+1],
                    (float)path.speed[3*i+2],(float)path.from[i]);
            int rgb=PearlHelper.color();
            four(out,hand[0],hand[1],hand[2],blend);
            four(out,normal[0],normal[1],normal[2],style);
            // A negative red asks the shader for the rainbow.
            four(out,PearlHelper.rainbow()?-1:(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,clock);
            four(out,width,far,GLOW.value*.01f,opacity);
            four(out,mode,now,reveal,end);
            four(out,(float)(x-ex),(float)(y-ey),(float)(z-ez),age);
            four(out,height,strength,surface?1:0,PearlHelper.sky && lit>=0?1+lit:0);
            four(out,side[0],side[1],side[2],mark);
            four(out,TARGET.value*.01f,spin,PearlHelper.target,shown*shown*(3-2*shown));
            four(out,turn[0],turn[1],turn[2],0);
        }
        private static void four(ByteBuffer out,float a,float b,float c,float d) {
            out.putFloat(a).putFloat(b).putFloat(c).putFloat(d);
        }
        /** The level direction across the flight. The strands of light wind around it. */
        void across(double vx,double vz) {
            double l=Math.hypot(vx,vz);
            side[0]=l<1e-5?1:(float)(-vz/l);
            side[2]=l<1e-5?0:(float)(vx/l);
        }
        /** Turns the marker to a new surface together with its pattern, which never jumps to another direction. */
        void lean(PearlPath.Hit hit,float k) {
            PearlRenderer.turn(normal,hit,k);
            float along=turn[0]*normal[0]+turn[1]*normal[1]+turn[2]*normal[2];
            for(int i=0;i<3;i++) turn[i]-=along*normal[i];
            float l=(float)Mth.length(turn[0],turn[1],turn[2]);
            if(l<.05f) {
                boolean flat=Math.abs(normal[1])>.9f;
                turn[0]=flat?0:-normal[2];
                turn[1]=flat?-normal[2]:0;
                turn[2]=flat?normal[1]:normal[0];
                l=(float)Mth.length(turn[0],turn[1],turn[2]);
            }
            for(int i=0;i<3;i++) turn[i]/=l;
        }
        void place(double[] point) {
            x=point[0];
            y=point[1];
            z=point[2];
        }
        void world() {
            width=.0112f*WIDTH.value*.01f;
            far=.0015f*WIDTH.value*.01f;
            mark=.5f;
        }
    }

    /** One thrown pearl, from the hand to the last light of its beam. */
    static final class Flight {
        final ThrownEnderpearl pearl;
        final Look look=new Look();
        // The server may be a little ahead or behind. The pearl then slides along its path.
        private double base,slide,startX,startY,startZ,speedX,speedY,speedZ;
        private int tick=-1,corrections;
        private PearlPath.Hit hit;
        private CompletableFuture<PearlPath.Hit> job;
        private long asked;
        float age;
        boolean fell;
        /** Where the player stood. It stays behind when the pearl takes the player away. */
        double fromX,fromY,fromZ;
        private boolean left,known;
        /** The pearl thrown just before this one, while it moves. The line on the map starts where that one falls. */
        private Flight before;
        /** Whether the line starts at another pearl and not at the player. */
        boolean chained;
        // A newer pearl draws the attention: this one steps back, and leaves soon after it has landed.
        private float calm,leave;
        /** What is left of a jump of the landing point. */
        private double jumpX,jumpY,jumpZ,landX,landY,landZ;
        private boolean landing;
        float calm() { return calm*calm*(3-2*calm); }
        private Flight(ThrownEnderpearl pearl) { this.pearl=pearl; }

        private void start() {
            var p=pearl.position();
            var v=pearl.getDeltaMovement();
            startX=p.x; startY=p.y; startZ=p.z;
            speedX=v.x; speedY=v.y; speedZ=v.z;
            // The marker keeps its place until the new one is known.
            job=null;
            asked=0;
            look.path.launch(startX,startY,startZ,speedX,speedY,speedZ,hit);
            look.across(speedX,speedZ);
        }
        /** 0 when the pearl leaves the hand, 1 when it is about to land. */
        double progress() { return fell?1:hit==null?0:Math.clamp(look.now/hit.ticks(),0.,1.); }
        /** The place where it will fall, or the pearl itself until that is known. */
        double goal(int axis) {
            if(fell || hit!=null) return axis==0?look.x:axis==1?look.y:look.z;
            return look.path.at(look.now)[axis];
        }
        float strength() { return look.strength; }
        /** A corrected landing place is reached in one soft motion. */
        private void land(double[] at) {
            if(landing) {
                double dx=landX-at[0],dy=landY-at[1],dz=landZ-at[2];
                double far=dx*dx+dy*dy+dz*dz;
                if(far>LEAP*LEAP) {
                    jumpX=jumpY=jumpZ=0;
                    look.shown=Math.min(look.shown,.3f);
                } else if(far>1e-6) {
                    jumpX+=dx;
                    jumpY+=dy;
                    jumpZ+=dz;
                }
            }
            landing=true;
            landX=at[0];
            landY=at[1];
            landZ=at[2];
        }
        private void settle(float dt) {
            if(!landing) return;
            double k=Math.exp(-dt*12);
            jumpX*=k;
            jumpY*=k;
            jumpZ*=k;
            look.x=landX+jumpX;
            look.y=landY+jumpY;
            look.z=landZ+jumpZ;
        }
    }

    // The game thread also draws the frame, so packets and drawing never meet.
    private static final List<Flight> flights=new ArrayList<>();
    private static final Look aim=new Look();
    private static ClientLevel level;
    private static MappableRingBuffer buffer;
    private static boolean written,classic,aiming;
    private static int drawn;
    private static long previous;
    private static double clock;
    private static float spin;

    private static int tick;
    private static double beforeX,beforeY,beforeZ,afterX,afterY,afterZ,eyes=Double.NaN;
    /** Blocks that the marker slides over. */
    private static final double LEAP=4;
    private static boolean leapt;
    private static double lift=Double.NaN,ended,off,offPace;
    private static float grow,fade,dim=1,rest;
    private static PearlPath.Hit hit;
    private static CompletableFuture<PearlPath.Hit> job;
    private static long asked;
    private static double[] bodies=NOBODY;
    private static boolean crowd;
    /** Which hand held the pearl last. The line fades out there, also when the pearl is already gone. */
    private static boolean inMain=true;
    private static final Vector3f hand=new Vector3f();

    private PearlRenderer() {}

    /** Loads the classes in the background, so that the first pearl does not wait for the disk. */
    static void warmUp() {
        var loader=PearlRenderer.class.getClassLoader();
        for(var name:new String[]{"PearlPath","PearlPath$Hit","PearlRenderer$Look","PearlRenderer$Flight","PearlRenderer$Preview","PearlMap"}) {
            try { Class.forName("nova.visuals."+name,true,loader); }
            catch(ClassNotFoundException missing) { throw new AssertionError(missing); }
        }
    }

    /** Called for every entity that appears around the player. */
    public static void added(Entity entity) {
        if(!PearlHelper.effective() || !(entity instanceof ThrownEnderpearl pearl)) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || pearl.getOwner()!=mc.player) return;
        if(level!=mc.level) {
            clear();
            level=mc.level;
        }
        var flight=new Flight(pearl);
        if(!flights.isEmpty()) {
            flight.before=flights.getLast();
            flight.chained=true;
        }
        if(flights.size()==FLIGHTS) flights.removeFirst();
        flight.start();
        var look=flight.look;
        look.world();
        look.mode=1;
        look.shown=0;
        look.blend=8;
        if(fade>0) {
            // The trail starts in the hand that threw the pearl.
            look.hand[0]=(float)(aim.path.place[0]+aim.hand[0]-flight.startX);
            look.hand[1]=(float)(aim.path.place[1]+aim.hand[1]-flight.startY);
            look.hand[2]=(float)(aim.path.place[2]+aim.hand[2]-flight.startZ);
            if(Mth.length(look.hand[0],look.hand[1],look.hand[2])>3) java.util.Arrays.fill(look.hand,0);
        }
        flights.add(flight);
        rest=.8f;
    }
    static List<Flight> flights() { return flights; }
    static float clock() { return (float)clock; }

    public static void prepare(LevelRenderState state) {
        drawn=0;
        if(!PearlHelper.effective()) {
            if(level!=null || buffer!=null) close();
            return;
        }
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null) return;
        if(level!=mc.level) {
            clear();
            level=mc.level;
        }
        long time=System.nanoTime();
        float dt=mc.isPaused()?0:(float)Math.clamp((time-previous)*1e-9,0.,.1);
        previous=time;
        clock=(clock+dt*SPEED.value*.01)%4096;
        spin=(spin+dt*SPIN.value*.01f*.9f)%TURNS;
        float partial=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        aim(mc,state,partial,dt,time);
        for(int i=flights.size()-1;i>=0;i--) if(!fly(mc,flights.get(i),partial,dt,time)) flights.remove(i);
        aiming=fade>0 && grow>0;
        drawn=(aiming?1:0)+flights.size();
        if(drawn==0) return;
        if(LIGHT.value>0) {
            float k=1-(float)Math.exp(-dt*4);
            if(aiming) surroundings(aim,state,k);
            for(int i=0;i<flights.size();i++) surroundings(flights.get(i).look,state,k);
        }
        if(buffer==null) buffer=new MappableRingBuffer(()->"Nova pearls",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*SLOTS);
        var eye=state.cameraRenderState.pos;
        try(var mapped=buffer.currentBuffer().map(false,true)) {
            var data=mapped.data();
            if(aiming) aim.write(data,0,eye.x,eye.y,eye.z,PearlHelper.style,(float)clock);
            for(int i=0;i<flights.size();i++) flights.get(i).look.write(data,PART*(i+1),eye.x,eye.y,eye.z,PearlHelper.style,(float)clock);
        }
        written=true;
    }

    private static float toward(float value,float goal,float step) {
        return value<goal?Math.min(goal,value+step):Math.max(goal,value-step);
    }

    private static void aim(Minecraft mc,LevelRenderState state,float partial,float dt,long time) {
        var player=mc.player;
        boolean step=player.tickCount!=tick;
        if(step) {
            tick=player.tickCount;
            beforeX=afterX;
            beforeY=afterY;
            beforeZ=afterZ;
            afterX=player.getX()-player.xo;
            afterY=player.getY()-player.yo;
            afterZ=player.getZ()-player.zo;
            // A teleport is not a run-up.
            if(afterX*afterX+afterY*afterY+afterZ*afterZ>25) afterX=afterY=afterZ=0;
        }
        rest=Math.max(0,rest-dt);
        boolean main=player.getMainHandItem().is(Items.ENDER_PEARL),other=!main && player.getOffhandItem().is(Items.ENDER_PEARL);
        boolean holding=(main || other) && rest==0 && player.isAlive() && !player.isSpectator() && mc.getCameraEntity()==player;
        if(!holding) {
            fade=toward(fade,0,dt/.16f);
            if(fade==0) {
                grow=0;
                hit=null;
                job=null;
                crowd=false;
                eyes=lift=Double.NaN;
                off=offPace=0;
                leapt=false;
                return;
            }
        } else if(hit!=null) {
            fade=toward(fade,1,dt/.1f);
            grow=toward(grow,1,dt/.5f);
        }
        if(main || other) {
            inMain=main;
            var stack=main?player.getMainHandItem():player.getOffhandItem();
            dim=toward(dim,player.getCooldowns().isOnCooldown(stack)?.4f:1,dt/.25f);
        }

        // The server starts the pearl a little below the eyes and adds the movement of the player.
        double height=player.getEyeHeight();
        eyes=Double.isNaN(eyes)?height:eyes+(height-eyes)*(1-Math.exp(-dt*18));
        double mx=Mth.lerp(partial,beforeX,afterX),up=player.onGround()?0:Mth.lerp(partial,beforeY,afterY),mz=Mth.lerp(partial,beforeZ,afterZ);
        // A jump and a landing change this at once. The path follows quickly, but does not twitch.
        lift=Double.isNaN(lift)?up:lift+(up-lift)*(1-Math.exp(-dt*20));
        double my=lift;
        double x=Mth.lerp(partial,player.xo,player.getX())+.5*mx,y=Mth.lerp(partial,player.yo,player.getY())+.5*my+eyes-.1,
                z=Mth.lerp(partial,player.zo,player.getZ())+.5*mz;
        double pitch=Math.toRadians(player.getViewXRot(partial)),yaw=Math.toRadians(player.getViewYRot(partial));
        double vx=-Math.sin(yaw)*Math.cos(pitch)*PearlPath.THROW+mx,vy=-Math.sin(pitch)*PearlPath.THROW+my,
                vz=Math.cos(yaw)*Math.cos(pitch)*PearlPath.THROW+mz;

        var shown=hit;
        if(job!=null && job.isDone()) {
            if(!job.isCompletedExceptionally()) hit=job.join();
            job=null;
        }
        if(holding && job==null && time-asked>8_000_000L) {
            if(step || !crowd) bodies=bodies(player,x,y,z);
            crowd=true;
            asked=time;
            var box=player.getBoundingBox();
            job=search(level,x,y,z,vx,vy,vz,bodies,new double[]{box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ});
        }

        aim.path.launch(x,y,z,vx,vy,vz,hit);
        aim.across(vx,vz);
        if(hit==null) return;
        double end=aim.path.meet(hit);
        aim.shown=toward(aim.shown,1,dt/.16f);
        if(grow==0 || shown==null) {
            off=offPace=0;
            aim.shown=1;
        } else {
            // The end glides to another ledge instead of jumping there. On the same surface it is exact.
            double jump=(shown==hit?ended:aim.path.meet(shown))-end;
            if(shown!=hit && Math.abs(jump)>.01 || Math.abs(jump)>.6) {
                var at=aim.path.at(end);
                double dx=at[0]-aim.x,dy=at[1]-aim.y,dz=at[2]-aim.z;
                if(dx*dx+dy*dy+dz*dz<LEAP*LEAP) off+=jump;
                else {
                    // Too far to slide: the marker opens again at the new place, and only the line runs on to it.
                    off=Math.min(0,off+jump);
                    offPace=0;
                    aim.shown=Math.min(aim.shown,.3f);
                    leapt=off<0;
                }
            }
            double pull=(offPace+26*off)*dt,k=Math.exp(-26*dt);
            offPace=(offPace-26*pull)*k;
            off=(off+pull)*k;
            if(off>-.02) leapt=false;
        }
        ended=end;
        aim.end=(float)Math.max(.02,end+off);
        aim.surface=hit.surface();
        aim.place(aim.path.at(leapt?end:aim.end));
        aim.lean(hit,grow==0?1:1-(float)Math.exp(-dt*18));
        aim.world();
        aim.mode=0;
        aim.now=0;
        aim.reveal=1-(float)Math.pow(1-grow,3);
        aim.strength=fade;
        aim.opacity=OPACITY.value*.01f*dim;
        aim.blend=7;
        hand(mc,state,player.getMainArm()==HumanoidArm.RIGHT==inMain,partial,x,y,z);
    }
    /** One place for both kinds of path: the hand has already prepared it by the time of the first throw. */
    private static CompletableFuture<PearlPath.Hit> search(ClientLevel world,double x,double y,double z,double vx,double vy,double vz,double[] around,double[] own) {
        return CompletableFuture.supplyAsync(()->PearlPath.trace(world,x,y,z,vx,vy,vz,around,own),Workers.POOL);
    }
    private static void turn(float[] normal,PearlPath.Hit hit,float k) {
        normal[0]+=(hit.nx()-normal[0])*k;
        normal[1]+=(hit.ny()-normal[1])*k;
        normal[2]+=(hit.nz()-normal[2])*k;
        float l=(float)Mth.length(normal[0],normal[1],normal[2]);
        if(l<.05f) {
            normal[0]=hit.nx();
            normal[1]=hit.ny();
            normal[2]=hit.nz();
        } else for(int i=0;i<3;i++) normal[i]/=l;
    }

    /** Everything alive around the path that can stop a pearl. */
    private static double[] bodies(Entity player,double x,double y,double z) {
        var area=new AABB(x,y,z,x,y,z).inflate(hit==null?36:4);
        if(hit!=null) {
            double top=aim.path.at(aim.end*.5)[1];
            area=area.minmax(new AABB(aim.x,Math.max(aim.y,top),aim.z,aim.x,aim.y,aim.z).inflate(4));
        }
        var found=level.getEntities(player,area,e->e.canBeHitByProjectile() && !e.isPassengerOfSameVehicle(player));
        if(found.isEmpty()) return NOBODY;
        var out=new double[6*found.size()];
        for(int i=0;i<found.size();i++) {
            var box=found.get(i).getBoundingBox();
            out[6*i]=box.minX;
            out[6*i+1]=box.minY;
            out[6*i+2]=box.minZ;
            out[6*i+3]=box.maxX;
            out[6*i+4]=box.maxY;
            out[6*i+5]=box.maxZ;
        }
        return out;
    }

    /** Finds the pearl in the hand. The hand has its own field of view and swings a little behind the camera. */
    private static void hand(Minecraft mc,LevelRenderState state,boolean right,float partial,double x,double y,double z) {
        hand(mc,state,right,partial,x,y,z,eyes,hand);
        aim.hand[0]=hand.x;
        aim.hand[1]=hand.y;
        aim.hand[2]=hand.z;
    }
    /** Where the hand of the player is, relative to a place. */
    static void hand(Minecraft mc,LevelRenderState state,boolean right,float partial,double x,double y,double z,double eyes,Vector3f hand) {
        var player=mc.player;
        var camera=state.cameraRenderState;
        if(camera.isFirstPerson) {
            float ratio=1/(camera.projectionMatrix.m11()*(float)Math.tan(Math.toRadians(camera.hudFov)*.5));
            hand.set(right?.60f:-.60f,-.335f,-.76f)
                    .rotateY((float)Math.toRadians((player.getViewYRot(partial)-Mth.lerp(partial,player.yBobO,player.yBob))*.1f))
                    .rotateX((float)Math.toRadians((player.getViewXRot(partial)-Mth.lerp(partial,player.xBobO,player.xBob))*.1f));
            hand.x*=ratio;
            hand.y*=ratio;
            hand.mulTransposeDirection(camera.viewRotationMatrix);
            hand.add((float)(camera.pos.x-x),(float)(camera.pos.y-y),(float)(camera.pos.z-z));
        } else {
            double turn=Math.toRadians(Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot)),sin=Math.sin(turn),cos=Math.cos(turn),side=right?-.36:.36;
            hand.set((float)(cos*side-sin*.38),(float)(.88-eyes),(float)(sin*side+cos*.38));
        }
    }

    /** Moves one pearl on. False when nothing of it is left. */
    private static boolean fly(Minecraft mc,Flight f,float partial,float dt,long time) {
        var look=f.look;
        look.world();
        look.opacity=1;
        boolean newest=flights.getLast()==f;
        if(!newest) f.calm=toward(f.calm,1,dt/.45f);
        if(f.before!=null) {
            f.fromX=f.before.goal(0);
            f.fromY=f.before.goal(1);
            f.fromZ=f.before.goal(2);
            if(f.before.fell || !flights.contains(f.before)) f.before=null;
        }
        if(f.fell) {
            f.age+=dt;
            look.now+=dt*20;
            look.age=f.age;
            look.lit+=dt;
            look.shown=toward(look.shown,1,dt/.18f);
            f.settle(dt);
            float t=Math.clamp((f.age-LASTS.value*.1f)/FADE,0f,1f);
            if(!newest) f.leave=toward(f.leave,1,dt/.8f);
            float left=f.leave*f.leave*(3-2*f.leave);
            look.strength=(1-t*t*(3-2*t))*(1-left);
            return t<1 && f.leave<1;
        }
        boolean gone=f.pearl.isRemoved();
        int now=f.pearl.tickCount;
        if(!gone) {
            if(f.tick!=now) {
                f.tick=now;
                // Find the pearl on the path. If it was pushed off, follow it from where it is.
                var p=f.pearl.position();
                double n=f.base+now,away=0;
                if(f.hit==null || n<f.hit.ticks()) {
                    for(int i=0;i<4;i++) {
                        double[] at=look.path.at(n),pace=look.path.pace(n);
                        double dx=p.x-at[0],dy=p.y-at[1],dz=p.z-at[2];
                        away=dx*dx+dy*dy+dz*dz;
                        if(away<1e-3) break;
                        double step=(dx*pace[0]+dy*pace[1]+dz*pace[2])/Math.max(1e-4,pace[0]*pace[0]+pace[1]*pace[1]+pace[2]*pace[2]);
                        n=Math.max(0,n+Math.clamp(step,-6.,6.));
                    }
                    if(away>.16) {
                        if(++f.corrections>8) return false;
                        f.base=-now;
                        f.slide=0;
                        f.start();
                    } else {
                        f.slide+=f.base+now-n;
                        f.base=n-now;
                    }
                }
            }
            f.slide*=Math.exp(-dt*9);
            look.now=(float)Math.max(0,f.base+Math.max(0,now-1+partial)+f.slide);
        }
        if(f.job!=null && f.job.isDone()) {
            if(!f.job.isCompletedExceptionally()) {
                f.hit=f.job.join();
                look.path.launch(f.startX,f.startY,f.startZ,f.speedX,f.speedY,f.speedZ,f.hit);
            }
            f.job=null;
        }
        if(f.job==null && (f.hit==null || time-f.asked>250_000_000L)) {
            f.asked=time;
            f.job=search(level,f.startX,f.startY,f.startZ,f.speedX,f.speedY,f.speedZ,NOBODY,null);
        }
        look.end=f.hit==null?Math.max(look.now,.01f):(float)look.path.meet(f.hit);
        look.surface=f.hit!=null && f.hit.surface();
        if(f.hit!=null) {
            f.land(look.path.at(look.end));
            f.settle(dt);
            look.lean(f.hit,look.shown==0?1:1-(float)Math.exp(-dt*18));
            if(look.surface) look.shown=toward(look.shown,1,dt/.18f);
        }
        // The beam may rise while the pearl is still in the air. It then simply stays after the landing.
        if(PearlHelper.earlyBeam() && look.surface) {
            look.lit=look.lit<0?0:look.lit+dt;
            look.height=220;
        } else look.lit=-1;
        // Remember where the player was. A jump means that the pearl has already done its work.
        var place=mc.player.getPosition(partial);
        if(f.known && !f.left && !f.chained) {
            double dx=place.x-f.fromX,dy=place.y-f.fromY,dz=place.z-f.fromZ;
            f.left=dx*dx+dy*dy+dz*dz>49;
        }
        if(!f.left && !f.chained) {
            f.fromX=place.x;
            f.fromY=place.y;
            f.fromZ=place.z;
            f.known=true;
        }
        boolean arrived=look.surface && (look.now>=look.end || gone && look.now>look.end-6);
        if(!arrived && !gone) return true;
        if(!arrived) {
            if(f.pearl.getY()<level.getMinY()-16) return false;
            // Someone stopped it in the air.
            var p=f.pearl.position();
            f.landing=false;
            look.x=p.x;
            look.y=p.y;
            look.z=p.z;
            look.normal[0]=look.normal[2]=0;
            look.normal[1]=1;
            look.turn[0]=1;
            look.turn[1]=look.turn[2]=0;
            look.end=Math.max(look.now,.01f);
            look.surface=true;
        }
        f.fell=true;
        look.now=look.end;
        look.mode=2;
        look.lit=Math.max(0,look.lit);
        look.height=220;
        return true;
    }

    private static final net.minecraft.core.BlockPos.MutableBlockPos spot=new net.minecraft.core.BlockPos.MutableBlockPos();
    private static void surroundings(Look look,LevelRenderState state,float k) {
        if(!look.surface) return;
        float bright=ConstellationRenderer.brightness(level,spot.set(look.x+look.normal[0]*.5,look.y+look.normal[1]*.5,look.z+look.normal[2]*.5),state);
        look.ambient=look.ambient<0?bright:look.ambient+(bright-look.ambient)*k;
    }

    private static final Matrix4f lightView=new Matrix4f(),lamps=new Matrix4f();
    private static final org.joml.Vector4f lightColor=new org.joml.Vector4f();
    private static final Vector3f nothing=new Vector3f();
    private static boolean lit(Look look,net.minecraft.world.phys.Vec3 eye) {
        double dx=look.x-eye.x,dy=look.y-eye.y,dz=look.z-eye.z;
        // A flying pearl may be close even when its landing is far away.
        return look.surface && (look.mode==1 || dx*dx+dy*dy+dz*dz<96*96);
    }
    private static Matrix4f projection;
    /** The projection of the world with the bobbing of the camera in it. Kept only while there is something to light. */
    public static void projection(Matrix4f matrix) { projection=drawn>0?matrix:null; }
    /** Blocks that the light of a pearl reaches. Repeated in pearl_light.fsh, here with a little to spare. */
    private static final float REACH=7.7f;
    // Left, bottom, right and top edge in pixels, for every pearl that shines.
    private static final int[][] areas=new int[SLOTS][4];
    private static final float[] edge=new float[4];
    private static final Matrix4f sway=new Matrix4f();
    private static final Vector3f centre=new Vector3f();
    private static boolean steady;
    /** The part of the screen that the light can reach. Everything else is not even looked at. */
    private static void area(Look look,LevelRenderState state,int[] out,int w,int h) {
        var eye=state.cameraRenderState.pos;
        edge[0]=edge[1]=1;
        edge[2]=edge[3]=-1;
        if(steady) {
            float up=look.lit>=0 && PearlHelper.sky?14*Math.min(1,look.lit/.4f):0;
            float x=(float)(look.x-eye.x)+look.normal[0]*.45f,y=(float)(look.y-eye.y)+look.normal[1]*.45f,z=(float)(look.z-eye.z)+look.normal[2]*.45f;
            ball(state,x,y,z);
            if(up>0) ball(state,x,y+up,z);
            if(look.mode==1) {
                var at=look.path.at(Math.min(look.now,look.end));
                ball(state,(float)(at[0]-eye.x),(float)(at[1]-eye.y),(float)(at[2]-eye.z));
            }
        } else {
            edge[0]=edge[1]=-1;
            edge[2]=edge[3]=1;
        }
        out[0]=Math.clamp((int)((edge[0]*.5f+.5f)*w)-3,0,w);
        out[1]=Math.clamp((int)((edge[1]*.5f+.5f)*h)-3,0,h);
        out[2]=Math.clamp((int)((edge[2]*.5f+.5f)*w)+4,0,w);
        out[3]=Math.clamp((int)((edge[3]*.5f+.5f)*h)+4,0,h);
    }
    private static void ball(LevelRenderState state,float x,float y,float z) {
        var camera=state.cameraRenderState;
        sway.transformPosition(camera.viewRotationMatrix.transformDirection(centre.set(x,y,z)));
        side(0,centre.x,-centre.z,camera.projectionMatrix.m00());
        side(1,centre.y,-centre.z,camera.projectionMatrix.m11());
    }
    private static void side(int axis,float across,float ahead,float zoom) {
        double far=Math.hypot(across,ahead),low=-1,high=1;
        if(far>REACH) {
            double middle=Math.atan2(across,ahead),half=Math.asin(REACH/far);
            // All of it is behind the eye.
            if(Math.abs(middle)-half>=Math.PI/2) return;
            low=middle-half<=-Math.PI/2?-1:Math.clamp(Math.tan(middle-half)*zoom,-1.,1.);
            high=middle+half>=Math.PI/2?1:Math.clamp(Math.tan(middle+half)*zoom,-1.,1.);
        }
        edge[axis]=Math.min(edge[axis],(float)low);
        edge[axis+2]=Math.max(edge[axis+2],(float)high);
    }
    /** Runs after the surfaces are drawn and before the clouds. */
    public static void lightBlocks(LevelRenderState state,RenderTarget target) {
        if(drawn==0 || LIGHT.value==0 && GLOW.value==0 || target.getDepthTextureView()==null
                || state.cameraRenderState.entityRenderState.doesMobEffectBlockSky) return;
        var eye=state.cameraRenderState.pos;
        int w=target.getColorTexture().getWidth(0),h=target.getColorTexture().getHeight(0),right=0,top=0;
        steady=projection!=null;
        if(steady) {
            // What bobbing and a blow add to the view. A stretched view (nausea) cannot be measured with balls.
            state.cameraRenderState.projectionMatrix.invert(sway).mul(projection);
            for(int i=0;i<3;i++) steady&=Math.abs(sway.getColumn(i,centre).lengthSquared()-1)<.01f;
        }
        for(int i=0;i<=flights.size();i++) {
            var area=areas[i];
            var look=i==0?aim:flights.get(i-1).look;
            area[2]=area[0]=0;
            if(i==0 && !aiming || !lit(look,eye)) continue;
            area(look,state,area,w,h);
            if(area[2]<=area[0] || area[3]<=area[1]) {
                area[2]=area[0];
                continue;
            }
            right=Math.max(right,area[2]);
            top=Math.max(top,area[3]);
        }
        if(right==0) return;
        // A pearl that has fallen no longer flies, so its place in the shader can carry the light of the aim.
        // One pass over the screen is enough for both.
        int host=0;
        if(areas[0][2]>areas[0][0]) for(int i=1;i<=flights.size() && host==0;i++) {
            var look=flights.get(i-1).look;
            if(look.mode==2 && areas[i][2]>areas[i][0] && Math.abs(look.ambient-aim.ambient)<.15f) host=i;
        }
        if(host>0) {
            for(int i=0;i<2;i++) {
                areas[host][i]=Math.min(areas[host][i],areas[0][i]);
                areas[host][i+2]=Math.max(areas[host][i+2],areas[0][i+2]);
            }
            areas[0][2]=areas[0][0];
        }
        var device=RenderSystem.getDevice();
        float range=device.getDeviceInfo().isZZeroToOne()?1:2;
        ConstellationLight.capture(target,right,top);
        try(var pass=device.createCommandEncoder().createRenderPass(()->"Nova pearl light",target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LIGHTS));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            for(int i=0;i<=flights.size();i++) {
                var area=areas[i];
                if(area[2]<=area[0]) continue;
                pass.enableScissor(area[0],area[1],area[2]-area[0],area[3]-area[1]);
                light(pass,i==0?aim:flights.get(i-1).look,i>0 && i==host,state,range);
            }
        }
    }
    private static float aimed() { return .9f*aim.strength*aim.opacity*aim.shown*Math.clamp((aim.reveal-.82f)/.18f,0f,1f); }
    private static void light(RenderPass pass,Look look,boolean both,LevelRenderState state,float range) {
        var eye=state.cameraRenderState.pos;
        float ambient=Math.max(0,look.ambient),pearl=0,land,rise=look.lit>=0 && PearlHelper.sky?Math.min(1,look.lit/.4f):0;
        double px=0,py=0,pz=0;
        if(look.mode==0) land=aimed();
        else if(look.mode==1) {
            var at=look.path.at(Math.min(look.now,look.end));
            px=at[0];
            py=at[1];
            pz=at[2];
            pearl=1.1f*look.strength*Math.min(1,look.now/3);
            land=(.4f+.8f*rise)*look.strength*look.shown;
        } else land=(1.2f+3*(float)Math.exp(-look.age*4))*look.strength;
        if(both) {
            px=aim.x+aim.normal[0]*.45;
            py=aim.y+aim.normal[1]*.45;
            pz=aim.z+aim.normal[2]*.45;
            pearl=aimed()*(1-.8f*Math.max(0,aim.ambient))/(1-.8f*ambient);
        }
        int rgb=PearlHelper.color();
        lightView.set(state.cameraRenderState.viewRotationMatrix)
                .m03(.12f+.88f*ambient).m13(range).m23((float)(clock*2.1%(Math.PI*2)));
        lamps.set((float)(px-eye.x),(float)(py-eye.y),(float)(pz-eye.z),pearl,
                (float)(look.x-eye.x)+look.normal[0]*.45f,(float)(look.y-eye.y)+look.normal[1]*.45f,(float)(look.z-eye.z)+look.normal[2]*.45f,land,
                14*rise,2.4f*LIGHT.value*.01f*(1-.8f*ambient),GLOW.value*.01f,both?.7f:1,
                0,0,0,1);
        lightColor.set(PearlHelper.rainbow()?-1:(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(lightView,lightColor,nothing,lamps));
        pass.draw(3,1,0,0);
    }

    /** Ordinary transparency shares one pass with the terrain. The light waits until it is over. */
    public static void defer() { classic=drawn>0; }
    public static void drawDeferred(LevelRenderState state,RenderTarget target) {
        if(!classic) return;
        classic=false;
        drawAfterOit(state,target);
    }
    public static void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if(drawn==0 || state.cameraRenderState.entityRenderState.doesMobEffectBlockSky) return;
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova pearls",
                target.getColorTextureView(),Optional.empty(),target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var view=RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
            if (!ServerPolicy.limited(TrackerDialog.Widget.PEARL)) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(HIDDEN));
                pass.setUniform("DynamicTransforms",view);
                draw(pass,AIM_QUADS+48,true);
            }
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHOWN));
            pass.setUniform("DynamicTransforms",view);
            draw(pass,QUADS,false);
        }
    }
    private static void draw(RenderPass pass,int quads,boolean hidden) {
        for(int i=0;i<SLOTS;i++) {
            if(i==0?!aiming:i>flights.size() || hidden && flights.get(i-1).fell) continue;
            pass.setUniform("Pearl",buffer.currentBuffer().slice(PART*i,PART));
            EffectQuads.draw(pass,6*(i==0?AIM_QUADS:quads));
        }
    }
    /** The graphics card may still read this frame's part, so the next frame writes to another one. */
    public static void finishFrame() {
        if(!written) return;
        written=false;
        buffer.rotate();
    }

    public static void clear() {
        flights.clear();
        level=null;
        hit=null;
        job=null;
        bodies=NOBODY;
        grow=fade=rest=0;
        eyes=lift=Double.NaN;
        off=offPace=0;
        leapt=false;
        aiming=classic=crowd=false;
        drawn=0;
    }
    public static void close() {
        clear();
        projection=null;
        written=false;
        if(buffer!=null) buffer.close();
        buffer=null;
        ConstellationLight.close();
    }

    /** A looping throw for the settings panel. */
    static final class Preview implements AutoCloseable {
        /** Blocks across one tile. */
        static final float SIZE=16.5f;
        private static final float LOOP=4.6f,THROW=1.45f,FLY=1.15f;
        private final Look look=new Look();
        private double before;
        private final MappableRingBuffer data=new MappableRingBuffer(()->"Nova pearl preview",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*PearlHelper.STYLES.length);

        Preview() {
            look.path.launch(-6.4,-2.6,0,.36,.56,0,null);
            double n=40;
            for(int i=0;i<12;i++) n-=(look.path.at(n)[1]+3.6)/look.path.pace(n)[1];
            look.end=(float)n;
            look.place(look.path.at(n));
            look.across(1,0);
            look.surface=true;
            look.mark=1.25f;
            look.height=13;
        }
        void prepare(double phase) {
            look.width=.088f*WIDTH.value*.01f;
            long now=System.nanoTime();
            if(before>0) spin=(spin+(float)Math.clamp(now*1e-9-before,0.,.1)*SPIN.value*.01f*.9f)%TURNS;
            before=now*1e-9;
            try(var mapped=data.currentBuffer().map(false,true)) {
                for(int style=0;style<PearlHelper.STYLES.length;style++) {
                    float t=(float)((phase+style*1.3)%LOOP),open=Math.clamp((t-.1f)/.6f,0f,1f);
                    look.age=Math.max(0,t-THROW-FLY);
                    look.mode=t<THROW?0:t<THROW+FLY?1:2;
                    look.lit=t-THROW-(PearlHelper.earlyBeam()?0:FLY);
                    look.reveal=1-(float)Math.pow(1-open,3);
                    look.opacity=OPACITY.value*.01f;
                    look.now=look.mode==0?0:look.end*(t-THROW)/FLY;
                    look.strength=look.mode==0?1:1-Math.clamp((t-LOOP+.5f)/.45f,0f,1f);
                    look.write(mapped.data(),PART*style,0,0,0,style,(float)(phase%4096));
                }
            }
        }
        void draw(RenderPass pass,int style,Matrix4f view) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHOWN));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view));
            pass.setUniform("Pearl",data.currentBuffer().slice(PART*style,PART));
            EffectQuads.draw(pass,INDICES);
        }
        void finish() { data.rotate(); }
        @Override public void close() { data.close(); }
    }
}
