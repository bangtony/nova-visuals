package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** The path behind one player: the own one in third person, or a friend. */
public final class PlayerTrails implements AutoCloseable {
    public static final RenderPipeline PIPELINE=pipeline("player_trails");
    public static final RenderPipeline MODELS=pipeline("trail_models");
    private static RenderPipeline pipeline(String name) {
        Identifier shader=Identifier.fromNamespaceAndPath("nova_visuals","core/"+name);
        return RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
            .withVertexShader(shader).withFragmentShader(shader)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("TrailPath",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    }

    // At most 72 committed samples per second plus a live tip. Both vec4 arrays
    // and the header together fit below the 16 KiB minimum uniform block size.
    private static final int CAPACITY=256, HEADER=7*16, SIZE=HEADER+CAPACITY*32;
    private static final class Sample {
        double x,y,z,time,distance;
        float rightX,rightZ;
        boolean wet;
    }
    private final Sample[] samples=new Sample[CAPACITY];
    private int first,count,avatarId,vertices;
    private double previousTime,clock,phase,px,py,pz;
    private long previousFrame;
    private MappableRingBuffer path;
    private GpuBuffer frame;
    private RenderPipeline activePipeline;
    // Water covers everything that is drawn before it. The knots on the other side of its surface than the camera are drawn
    // before it and the rest after it, so the trail shines through water and never disappears in front of it.
    private boolean cameraWet;
    private int wetKnots;
    private final BlockPos.MutableBlockPos place=new BlockPos.MutableBlockPos();
    private final Matrix4f selection=new Matrix4f();
    private Outfit.Trail look;
    private static final Vector4f WHITE=new Vector4f(1);
    private static final Vector3f ZERO=new Vector3f();
    private boolean wet(double x,double y,double z) {
        var level=Minecraft.getInstance().level;
        if (level==null) return false;
        var fluid=level.getFluidState(place.set(x,y,z));
        return fluid.is(FluidTags.WATER) && y<place.getY()+fluid.getHeight(level,place);
    }

    private Sample point(int index) { return samples[(first+index)&(CAPACITY-1)]; }

    private void append(double x,double y,double z,float yaw,double time) {
        // Keep replacing the newest point at high refresh rates, without
        // quantizing the attachment at the player's back to the sample rate.
        if (count>1 && point(count-1).time-point(count-2).time<1./72.) count--;
        if (count==CAPACITY) { first++; count--; }
        int index=(first+count)&(CAPACITY-1);
        Sample p=samples[index];
        if (p==null) samples[index]=p=new Sample();
        double angle=Math.toRadians(yaw);
        p.rightX=(float)Math.cos(angle);
        p.rightZ=(float)Math.sin(angle);
        p.x=x+.19*p.rightZ;
        p.y=y;
        p.z=z-.19*p.rightX;
        p.time=time;
        p.wet=wet(p.x,y+look.height()*.01,p.z);
        p.distance=0;
        if (count>0) {
            Sample last=point(count-1);
            double dx=p.x-last.x,dy=p.y-last.y,dz=p.z-last.z;
            p.distance=last.distance+Math.sqrt(dx*dx+dy*dy+dz*dz);
            // Strafe and walking backward must not coil the helix along its
            // own axis. Transport the last lateral direction around turns.
            double run=Math.hypot(x-px,z-pz);
            p.rightX=last.rightX;
            p.rightZ=last.rightZ;
            if (run>.0001) {
                double rx=(z-pz)/run,rz=(px-x)/run;
                if (rx*last.rightX+rz*last.rightZ<0) { rx=-rx; rz=-rz; }
                double blend=count==1?1:1-Math.exp(-24*Math.max(0,time-last.time));
                rx=last.rightX+blend*(rx-last.rightX);
                rz=last.rightZ+blend*(rz-last.rightZ);
                double norm=Math.hypot(rx,rz);
                p.rightX=(float)(rx/norm);
                p.rightZ=(float)(rz/norm);
                if (count==1) { last.rightX=p.rightX; last.rightZ=p.rightZ; }
            }
        }
        count++;
        px=x; py=y; pz=z;
    }

    // Server time corrections can move gameTime backwards or skip entire
    // ticks. Keep one monotonic timeline for every knot, including the tip.
    // A paused world still has zero delta.
    private double advanceClock(LevelRenderState state) {
        long frameTime=System.nanoTime();
        double world=(state.gameTime+(double)state.worldPartialTicks)*.05;
        double elapsed=previousFrame==0?0:(frameTime-previousFrame)*1.e-9;
        double delta=world-previousTime;
        previousTime=world;
        previousFrame=frameTime;
        if (delta<0 || delta>elapsed+.09) delta=elapsed;
        delta=Math.clamp(delta,0.,.10);
        clock+=delta;
        return delta;
    }

    /** The trail of the own player. */
    public void prepare(LevelRenderState state) {
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if (!Trails.enabled || camera.isFirstPerson || camera.entityRenderState.doesMobEffectBlockSky
                || (player!=null && (player.isSpectator || player.isInvisible || player.deathTime>0))) {
            hide();
            return;
        }
        look=Outfit.Trail.own();
        boolean here=state.playerRenderState.hasPlayer && player!=null;
        follow(state,here,here?player.id:0,here?player.x:0,here?player.y:0,here?player.z:0,here?player.bodyRot:0,true);
    }
    /** Somebody else. The way goes on too while nobody can see it. */
    void prepare(LevelRenderState state,Outfit.Trail trail,int id,double x,double y,double z,float yaw,boolean visible) {
        look=trail;
        follow(state,true,id,x,y,z,yaw,visible);
    }
    void hide() {
        frame=null;
        count=0;
        previousFrame=0;
    }
    private void follow(LevelRenderState state,boolean here,int id,double x,double y,double z,float yaw,boolean visible) {
        frame=null;
        var camera=state.cameraRenderState;
        double dt=advanceClock(state),now=clock;
        phase+=dt*look.speed()*.01;
        double lifetime=look.length()*.001;
        while (count>0 && now-point(0).time>lifetime) { first++; count--; }
        // An absent render sample need not discard the still-visible path.
        if (here) {
            double dx=x-px,dy=y-py,dz=z-pz;
            double move=dx*dx+dy*dy+dz*dz;
            double limit=1.75+dt*56.;
            if (avatarId!=id || move>limit*limit) count=0;
            avatarId=id;
            if (count==0 || move>1e-8) append(x,y,z,yaw,now);
            else if (count==1) point(0).time=now;
        }
        if (!visible || count<2 || look.opacity()==0) return;

        if (path==null) path=new MappableRingBuffer(()->"Nova player trail",
                GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,SIZE);
        frame=path.currentBuffer();
        cameraWet=camera.fogType==FogType.WATER;
        wetKnots=0;
        for (int i=0;i<count;i++) if (point(i).wet) wetKnots++;
        try (var mapped=frame.map(false,true)) {
            upload(mapped.data(),camera.pos,now,lifetime,look);
        }
        EffectQuads.prepare(vertices);
    }

    private static void color(ByteBuffer data,int rgb,float alpha) {
        data.putFloat((rgb>>16&255)/255f).putFloat((rgb>>8&255)/255f).putFloat((rgb&255)/255f).putFloat(alpha);
    }

    private void upload(ByteBuffer data,Vec3 eye,double now,double lifetime,Outfit.Trail look) {
        int style=look.style();
        boolean liquid=style==Trails.BUBBLES || style==Trails.FERROFLUID;
        int strands=switch(style) { case 0,Trails.VOLT,Trails.RIFT -> 1; case 1 -> 2; case 3 -> 3; default -> 0; };
        // Each model is assembled by trail_models.vsh in the local frame of
        // the path. One draw call covers all its instances.
        int modelQuads=switch(style) {
            case Trails.CUBES -> 6*5*5;
            case Trails.CHAIN -> 36*12;
            case Trails.ATOM -> 3*40*8+4*12*8;
            case Trails.BLADES -> 4*8*4;
            case Trails.PLANES -> 6;
            default -> 0;
        };
        // Local light falloff around the corners, edges and orbiting balls.
        // Omit those patches entirely with Glow turned off.
        int lights=look.glow()==0?0:switch(style) {
            case Trails.CUBES -> 8;
            case Trails.CHAIN -> 12;
            case Trails.ATOM,Trails.PLANES -> 4;
            case Trails.BLADES -> 5;
            default -> 0;
        };
        modelQuads+=lights;
        activePipeline=modelQuads>0?MODELS:PIPELINE;
        boolean tangent=modelQuads>0 || style==0 || style==Trails.VOLT || style==Trails.ECHO || style==Trails.RIFT;
        double start=point(0).distance, end=point(count-1).distance;
        // A long frame covers more of the arc. Keep the same spatial
        // resolution on low-FPS jumps without over-tessellating short steps.
        int divisions=Math.clamp((int)Math.ceil(52.*(end-start)/(count-1)),6,36);
        int segments=(count-1)*divisions;
        // Give the two wide luminous rails their own vertices. Triangles
        // from the soft halo never interpolate across the centre of a bend.
        int ribbonQuads=strands*segments*(style==0?6:2);
        // Fixed distances along the path keep individual glints anchored when
        // the oldest knots expire, independent of frame rate or walking speed.
        double spacing=switch(style) {
            case 2 -> .056;
            case Trails.SAKURA -> .095;
            case Trails.ECHO -> .52;
            case Trails.PRISM -> .21;
            case Trails.LUNA -> .37;
            case Trails.CUBES -> .245;
            case Trails.CHAIN -> .225*Math.max(.4,look.width()*.01);
            case Trails.ATOM -> .76;
            case Trails.BLADES -> .44;
            case Trails.PLANES -> .68*Math.max(1.,look.width()*.009);
            case Trails.RIFT -> .30;
            case Trails.FERROFLUID -> .79*Math.max(.45,look.width()*.01);
            case Trails.BUBBLES -> .86*Math.max(.45,look.width()*.01);
            default -> .24;
        };
        // Leave room for enlarged models along the path. Chain and Planes
        // already compute their pitch from width above.
        if(style==Trails.CUBES || style==Trails.ATOM || style==Trails.BLADES)
            spacing*=Math.max(1.,look.width()*.01);
        // A chain changes pitch with density. Limit the pitch range so
        // the links still interlock at both ends of the slider.
        spacing*=style==Trails.CHAIN?Math.pow(100./look.density(),.20):100./look.density();
        int lastSpark=(int)Math.floor(point(count-1).distance/spacing);
        // Bound work on long, high-speed paths at maximum density.
        int limit=liquid?64:modelQuads>0?Math.min(256,32768/modelQuads):512;
        int firstSpark=Math.max(lastSpark-limit+1,(int)Math.ceil(point(0).distance/spacing));
        int sprites=style==Trails.VOLT?0:Math.max(0,lastSpark-firstSpark+1);
        vertices=6*(ribbonQuads+sprites*Math.max(1,modelQuads));
        color(data,look.start(),look.opacity()*.01f);
        color(data,look.end(),look.glow()*.01f);
        data.putFloat(style).putFloat(look.width()*.01f).putFloat(look.twist()*.01f).putFloat((float)phase);
        if (liquid) {
            liquidPath(data,eye,now,lifetime,look,firstSpark,sprites,spacing,end);
            return;
        }
        data.putFloat(count).putFloat(segments).putFloat(modelQuads>0?lights:ribbonQuads).putFloat(look.rainbow()?1:0);
        double cameraRange=Math.sqrt(eye.distanceToSqr(px,py+1.6,pz));
        data.putFloat(firstSpark).putFloat((float)spacing).putFloat((float)Math.clamp(cameraRange*.42,.36,1.9))
                .putFloat(modelQuads>0?modelQuads:divisions);
        for (int word=0;word<CAPACITY/32;word++) {
            int bits=0;
            for (int i=0;i<32 && word*32+i<count;i++) if (point(word*32+i).wet) bits|=1<<i;
            data.putInt(bits);
        }
        float height=look.height()*.01f;
        // Smooth the path over a fixed number of blocks, independent of
        // render FPS. The wider the strip, the more room a landing needs.
        double radius=.4+look.width()*.005;
        int left=0,right=0;
        for (int i=0;i<count;i++) {
            Sample p=point(i);
            while (left<i && p.distance-point(left).distance>=radius) left++;
            while (right<count-1 && point(right+1).distance-p.distance<radius) right++;
            double dx=0,dy=0,dz=0,total=0,tx=0,ty=0,tz=0;
            double edge=Math.min(end-p.distance,p.distance-start);
            if (end-start>.08) {
                for (int j=left;j<=right;j++) {
                    Sample q=point(j);
                    double t=(q.distance-p.distance)/radius;
                    double w=1-t*t;
                    // Weight by arc length, so a cluster of samples from
                    // a slow tick cannot pull the curve towards itself.
                    Sample a=point(Math.max(0,j-1)),b=point(Math.min(count-1,j+1));
                    w=w*w*w;
                    if (tangent) {
                        // Differentiate along the same kernel as the position.
                        // No frame-dependent look-ahead at a landing.
                        tx+=w*(b.x-a.x);
                        ty+=w*(b.y-a.y);
                        tz+=w*(b.z-a.z);
                    }
                    w*=b.distance-a.distance;
                    dx+=w*(q.x-p.x);
                    dy+=w*(q.y-p.y);
                    dz+=w*(q.z-p.z);
                    total+=w;
                }
            }
            double blend=Math.min(1.,edge/radius);
            double scale=total>1.e-9?blend*blend*(3.-2.*blend)/total:0.;
            data.putFloat((float)(p.x-eye.x+dx*scale)).putFloat((float)(p.y-eye.y+dy*scale)+height).putFloat((float)(p.z-eye.z+dz*scale))
                    .putFloat((float)Math.clamp((now-p.time)/lifetime,0.,1.));
            int off=HEADER+16*(CAPACITY+i);
            if (tangent) {
                if (total<1.e-9) {
                    Sample a=point(Math.max(0,i-1)),b=point(Math.min(count-1,i+1));
                    tx=b.x-a.x; ty=b.y-a.y; tz=b.z-a.z;
                    total=Math.max(1.e-9,b.distance-a.distance);
                }
                data.putFloat(off,(float)(tx/total)).putFloat(off+4,(float)(tz/total)).putFloat(off+12,(float)(ty/total));
            } else data.putFloat(off,p.rightX).putFloat(off+4,p.rightZ).putFloat(off+12,0);
            data.putFloat(off+8,(float)p.distance);
        }
    }

    // Reuse the two path arrays for sphere centres/radii and their material.
    // The shader draws one continuous surface, even where the path doubles back.
    private void liquidPath(ByteBuffer data,Vec3 eye,double now,double lifetime,Outfit.Trail look,
                         int firstId,int groups,double spacing,double end) {
        float width=look.width()*.01f;
        boolean iron=look.style()==Trails.FERROFLUID;
        data.putFloat(groups*3).putFloat(0).putFloat(0).putFloat(look.rainbow()?1:0);
        data.putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
        vertices=groups*3*6;
        int i=0;
        for (int g=0;g<groups;g++) {
            int id=firstId+g;
            double arc=id*spacing;
            while (i<count-2 && point(i+1).distance<arc) i++;
            Sample a=point(i),b=point(i+1);
            double u=Math.clamp((arc-a.distance)/Math.max(1e-8,b.distance-a.distance),0.,1.);
            double age=Math.clamp((now-a.time-u*(b.time-a.time))/lifetime,0.,1.);
            double wet=(a.wet?1-u:0)+(b.wet?u:0);
            double grow=Math.clamp((end-arc)/(.32*width),0.,1.);
            double fade=Math.clamp((1.-age)*3.,0.,1.);
            double size=width*Math.sqrt(grow)*Math.sqrt(fade);
            double seed=id*2.39996323,t=phase*2.8+seed;
            double turn=seed+look.twist()*.01*(age*2.5+.55*Math.sin(t));
            double sy=Math.sin(turn),sx=Math.cos(turn);
            double x=a.x-eye.x+u*(b.x-a.x),y=a.y-eye.y+u*(b.y-a.y)+look.height()*.01,z=a.z-eye.z+u*(b.z-a.z);
            Sample left=point(Math.max(0,i-1)),right=point(Math.min(count-1,i+2));
            double dx=right.x-left.x,dy=right.y-left.y,dz=right.z-left.z;
            double len=Math.max(.00001,Math.sqrt(dx*dx+dy*dy+dz*dz)),flat=Math.max(.00001,Math.hypot(dx,dz));
            double sideX=dz/flat,sideZ=-dx/flat;
            double sway=size*(.045+.14*age);
            x+=sideX*sx*sway;
            y+=sy*sway+width*.14*age*age;
            z+=sideZ*sx*sway;
            for (int j=0;j<3;j++) {
                // Two lobes breathe along the tangent. The drop crosses the
                // joining distance twice before it drifts away.
                double along=j==2?.09:(j==0?-1:1)*(.175+.04*Math.cos(t));
                double drift=j==2?.25+.17*(1.+Math.sin(t+age*7.))+.16*age:(j==0?-.048:.048);
                double r=j==2?.097+.024*Math.sin(seed):.289+.047*Math.sin(t+j*1.7)+.028*Math.cos(seed+j);
                if (iron) {
                    // A dense core follows the path. Smaller beads orbit the
                    // core and are pulled back into it on alternating pulses.
                    along=j==2?0:(j==0?-.165:.165);
                    drift=j==2?.31+.15*Math.sin(t+age*5.):drift;
                    r=j==2?.086:.256+.024*Math.cos(t+j);
                }
                int offset=HEADER+(3*g+j)*16;
                data.putFloat(offset,(float)(x+size*(along*dx/len-sideX*sy*drift)));
                data.putFloat(offset+4,(float)(y+size*(along*dy/len+sx*drift)));
                data.putFloat(offset+8,(float)(z+size*(along*dz/len-sideZ*sy*drift)));
                data.putFloat(offset+12,(float)(r*size));
                offset+=CAPACITY*16;
                data.putFloat(offset,(float)age);
                data.putFloat(offset+4,(float)wet);
                data.putFloat(offset+8,(float)(grow*fade));
                // Stable phase across history eviction and camera movement.
                data.putFloat(offset+12,(float)Math.IEEEremainder(seed+j*1.83,Math.PI*2));
            }
        }
    }

    /** A separate history for the gallery. The live path and saved style stay untouched. */
    static final class Gallery implements AutoCloseable {
        private static final int STRIDE=(SIZE+255)&~255;
        private final MappableRingBuffer buffer=new MappableRingBuffer(()->"Nova trail previews",
                GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_UNIFORM,STRIDE*Trails.STYLES.length);
        private final PlayerTrails path=new PlayerTrails();
        private final int[] counts=new int[Trails.STYLES.length];
        private float width,length;

        float viewWidth(int style) {
            // The gallery is a side view. Leave extra room for particles
            // drifting above and below the visible centreline.
            float spread=switch(style) {
                case Trails.CHAIN, Trails.VOLT, 0 -> 1.9f;
                case Trails.ATOM, Trails.RIFT, Trails.BUBBLES, Trails.FERROFLUID, 1, 3 -> 2.8f;
                case Trails.LUNA, Trails.BLADES, Trails.CUBES, 2 -> 3.85f;
                default -> 3.35f;
            };
            return Math.max(Math.max(3.74f,length+.42f*width),spread*width+.24f);
        }

        float centerY(int style) {
            return switch(style) {
                case Trails.LUNA,Trails.PLANES,2 -> .16f*width;
                case Trails.SAKURA -> -.12f;
                default -> 0f;
            };
        }

        void prepare(double time) {
            var own=Outfit.Trail.own();
            double lifetime=own.length()*.001;
            path.phase=time;
            // Keep knots and glints anchored in distance as they travel left.
            path.count=25;
            width=own.width()*.01f;
            length=(float)(3.57*Math.pow(lifetime/1.1,.42)*Math.pow(Math.max(1f,width),.32));
            double end=20.+time*1.72;
            for(int j=0;j<path.count;j++) {
                Sample p=path.samples[j];
                if(p==null) path.samples[j]=p=new Sample();
                double age=1.-j/24.,x=age*length;
                p.x=.45*length-x;
                p.y=.145*Math.sin(2.05*x-1.6*time)+.11-.23*age;
                p.z=.21*Math.cos(1.42*x-time);
                p.rightX=0; p.rightZ=-1;
                p.time=-age*lifetime;
                p.distance=end-x;
            }
            path.px=.45*length;
            // Follow large height changes so even the extreme settings stay in frame.
            Vec3 eye=new Vec3(0.,.90+.87*(own.height()*.01-.9),5.);
            try(var mapped=buffer.currentBuffer().map(false,true)) {
                var data=mapped.data();
                for(int i=0;i<counts.length;i++) {
                    path.upload(data.slice(i*STRIDE,SIZE).order(data.order()),eye,0.,lifetime,Outfit.Trail.own(i));
                    counts[i]=path.vertices;
                }
            }
            int largest=0;
            for(int count:counts) largest=Math.max(largest,count);
            EffectQuads.prepare(largest);
        }
        void draw(RenderPass pass,int style) {
            if(counts[style]==0) return;
            pass.setPipeline(RenderSystem.getCompiledPipeline(style>=Trails.CUBES && style<=Trails.PLANES?MODELS:PIPELINE));
            pass.setUniform("TrailPath",buffer.currentBuffer().slice(style*STRIDE,SIZE));
            EffectQuads.draw(pass,counts[style]);
        }
        void finish() { buffer.rotate(); }
        public void close() { buffer.close(); }
    }

    /** The chosen trail around the player in the studio. It starts at the back and follows every jump. */
    static final class Studio implements AutoCloseable {
        private static final int KNOTS=56;
        // One for the player and one for each reflection, which has an eye of its own.
        private final MappableRingBuffer[] buffers={buffer(),buffer(),buffer(),buffer()};
        private static MappableRingBuffer buffer() {
            return new MappableRingBuffer(()->"Nova studio trail",GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_UNIFORM,SIZE);
        }
        private final PlayerTrails path=new PlayerTrails();
        private final double[] times=new double[KNOTS],side=new double[KNOTS],ahead=new double[KNOTS];

        /** The places of the feet as each eye sees them. */
        void prepare(nova.visuals.Studio scene,org.joml.Vector3f[] feet) {
            var own=Outfit.Trail.own();
            double lifetime=own.length()*.001,width=own.width()*.01,walking=scene.walking();
            double length=3.1*Math.pow(lifetime/1.1,.42)*Math.pow(Math.max(1,width),.25);
            double radius=1.02+.14*Math.max(0,width-1),from=scene.walked();
            path.phase=scene.trailPhase();
            path.count=KNOTS;
            double time=scene.time(),free=scene.free();
            if(free>0) {
                for(int j=0;j<KNOTS;j++) times[j]=time-(1.-j/(KNOTS-1.))*lifetime;
                scene.past(times,side,ahead);
            }
            for(int j=0;j<KNOTS;j++) {
                Sample p=path.samples[j];
                if(p==null) path.samples[j]=p=new Sample();
                double age=1.-j/(KNOTS-1.),way=age*length;
                // Around a standing player it flies in a circle. Behind a walking one it lies in a wide curve.
                double a=(from-way)/radius,x=radius*Math.sin(a),z=radius*Math.cos(a);
                double bend=.30*way,bx=way<1e-6?0:(1-Math.cos(bend))/.30,bz=-.19-(way<1e-6?0:Math.sin(bend)/.30);
                p.x=x+(bx-x)*walking;
                p.z=z+(bz-z)*walking;
                p.y=scene.height(time-age*lifetime)+(1-free)*((1-walking)*.13*Math.sin(2*a+.7)+.055*age*Math.sin(2.05*way-1.6*time));
                // A player who is led by the keys leaves it where they really were.
                p.x+=(side[j]-p.x)*free;
                p.z+=(ahead[j]-p.z)*free;
                p.time=-age*lifetime;
            }
            // Glints are fixed to the length of the way, so they stay where the player has left them.
            double end=20+scene.walked();
            path.samples[KNOTS-1].distance=end;
            for(int j=KNOTS-2;j>=0;j--) {
                Sample p=path.samples[j],q=path.samples[j+1];
                double dx=q.x-p.x,dy=q.y-p.y,dz=q.z-p.z,run=Math.max(1e-6,Math.hypot(dx,dz));
                p.distance=q.distance-Math.sqrt(dx*dx+dy*dy+dz*dz);
                p.rightX=(float)(dz/run);
                p.rightZ=(float)(-dx/run);
            }
            path.samples[KNOTS-1].rightX=path.samples[KNOTS-2].rightX;
            path.samples[KNOTS-1].rightZ=path.samples[KNOTS-2].rightZ;
            for(int i=0;i<buffers.length;i++) try(var mapped=buffers[i].currentBuffer().map(false,true)) {
                path.upload(mapped.data(),new Vec3(-feet[i].x,-feet[i].y,-feet[i].z),0.,lifetime,own);
            }
            EffectQuads.prepare(path.vertices);
        }
        void draw(RenderPass pass,int look) {
            if(path.vertices==0) return;
            pass.setPipeline(RenderSystem.getCompiledPipeline(path.activePipeline));
            pass.setUniform("TrailPath",buffers[look].currentBuffer());
            EffectQuads.draw(pass,path.vertices);
        }
        void finish() { for(var buffer:buffers) buffer.rotate(); }
        public void close() { for(var buffer:buffers) buffer.close(); }
    }

    /** A trail that flies around somebody who stands in the lobby. */
    static final class Ring implements AutoCloseable {
        private static final int KNOTS=56;
        private final MappableRingBuffer buffer=new MappableRingBuffer(()->"Nova lobby trail",GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_UNIFORM,SIZE);
        private final PlayerTrails path=new PlayerTrails();
        private final Matrix4f standing=new Matrix4f().m30(1);
        private double time;
        private boolean ready;

        /** The place of the feet as the eye sees it, before the turn of the body. */
        void prepare(Outfit.Trail look,double dt,Vector3f feet) {
            time+=dt;
            double lifetime=look.length()*.001,width=look.width()*.01;
            double length=3.1*Math.pow(lifetime/1.1,.42)*Math.pow(Math.max(1,width),.25),radius=1.02+.14*Math.max(0,width-1),from=time*1.35;
            path.phase=(path.phase+dt*look.speed()*.01)%3600;
            path.count=KNOTS;
            for(int j=0;j<KNOTS;j++) {
                Sample p=path.samples[j];
                if(p==null) path.samples[j]=p=new Sample();
                double age=1.-j/(KNOTS-1.),way=age*length,a=(from-way)/radius;
                p.x=radius*Math.sin(a);
                p.z=radius*Math.cos(a);
                p.y=.13*Math.sin(2*a+.7)+.055*age*Math.sin(2.05*way-1.6*time);
                p.time=-age*lifetime;
                p.rightX=-(float)Math.sin(a);
                p.rightZ=-(float)Math.cos(a);
            }
            path.samples[KNOTS-1].distance=20+from;
            for(int j=KNOTS-2;j>=0;j--) {
                Sample p=path.samples[j],q=path.samples[j+1];
                double dx=q.x-p.x,dy=q.y-p.y,dz=q.z-p.z;
                p.distance=q.distance-Math.sqrt(dx*dx+dy*dy+dz*dz);
            }
            try(var mapped=buffer.currentBuffer().map(false,true)) { path.upload(mapped.data(),new Vec3(-feet.x,-feet.y,-feet.z),0.,lifetime,look); }
            EffectQuads.prepare(path.vertices);
            ready=true;
        }
        void draw(RenderPass pass,Matrix4f view) {
            if(!ready || path.vertices==0) return;
            pass.setPipeline(RenderSystem.getCompiledPipeline(path.activePipeline));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,WHITE,ZERO,standing));
            pass.setUniform("TrailPath",buffer.currentBuffer());
            EffectQuads.draw(pass,path.vertices);
        }
        void finish() {
            if(ready) buffer.rotate();
            ready=false;
        }
        public void close() { buffer.close(); }
    }

    /** The part behind the surface of the water, before the water is drawn, or the part in front of it, afterwards. */
    public void draw(RenderPass pass,boolean behind) {
        if (frame==null || vertices==0) return;
        boolean wet=behind!=cameraWet;
        int knots=wet?wetKnots:count-wetKnots;
        if (knots==0) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(activePipeline));
        selection.m31(knots==count?0:wet?1:-1);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(
                RenderSystem.getModelViewMatrixCopy(),WHITE,ZERO,selection));
        pass.setUniform("TrailPath",frame);
        EffectQuads.draw(pass,vertices);
    }

    public void drawAfterOit(RenderTarget target) {
        if (frame==null || vertices==0 || (cameraWet?wetKnots:count-wetKnots)==0) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova trail",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            draw(pass,false);
        }
    }

    public void finish() {
        if (frame!=null) { path.rotate(); frame=null; }
    }

    @Override public void close() {
        if (path!=null) path.close();
        path=null; frame=null; count=0; previousFrame=0;
    }
}
