package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws the light around a target and what it does to the blocks. All motion is worked out here once for a frame,
 * target_esp.fsh only looks how close each pixel is to it. */
final class TargetRenderer {
    private static RenderPipeline.Builder pipeline(String name,BindGroupLayout layout,BlendFunction blend) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/"+name);
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(shader).withFragmentShader(shader).withBindGroupLayout(layout)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(blend)).withCull(false);
    }
    static final RenderPipeline PIPELINE=pipeline("target_esp",BindGroupLayout.builder()
            .withUniform("TargetData",UniformType.UNIFORM_BUFFER)
            .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build(),BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA).build();
    /** The light on the blocks, added to the finished surfaces. */
    static final RenderPipeline LIGHTS=pipeline("target_light",BindGroupLayout.builder()
            .withUniform("TargetData",UniformType.UNIFORM_BUFFER)
            .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build(),BlendFunction.ADDITIVE).build();

    // The numbers and the order of target_data.glsl.
    private static final int RINGS=3, WAVES=2, POINTS=66, LAMPS=6, BYTES=64*2+16*(10+3*(RINGS+WAVES)+POINTS+LAMPS+2), STRIDE=(BYTES+255)/256*256;
    private static final int GHOSTS=3, TAIL=15, DRIFTING=9, BURST=6;
    /** The cloth of the ribbons, see target_esp.vsh. */
    private static final int CLOTH=2*96;
    static final int SQUARE=2;
    static final int OUTLINE=6;
    private static final int GHOST=0, CIRCLE=1, ORBIT=3, FLOATING=4, RIBBONS=5;
    private static final int PREVIEW_MAX=6;
    private static final float LIGHT_REACH=5.2f;
    private static final double TAU=Math.PI*2;

    private static final float[] rings=new float[12*(RINGS+WAVES)], points=new float[4*POINTS], lamps=new float[4*LAMPS], hues=new float[8], area=new float[4];
    private static final double[] place=new double[3];
    private static final Matrix4f clip=new Matrix4f(), inverse=new Matrix4f();
    private static final Vector3f feet=new Vector3f();
    private static net.minecraft.world.phys.Vec3 lastEye=net.minecraft.world.phys.Vec3.ZERO;
    private static final ByteBuffer bytes=ByteBuffer.allocateDirect(BYTES).order(ByteOrder.nativeOrder());
    private static GpuBuffer data;
    private static boolean ready, copied;
    private static int sparks;

    static final HitMotion previewHit=new HitMotion();
    private static long previewLast, previewBlow;
    private static final int[] previewSparks=new int[6];
    private static ByteBuffer previewBytes;
    private static GpuBuffer previewData;

    private TargetRenderer() {}

    // ---- Motion. All places are in blocks from the feet, y is up. ----

    private static void at(double a,double radius,double y) {
        place[0]=Math.cos(a)*radius;
        place[1]=y;
        place[2]=Math.sin(a)*radius;
    }
    private static void ghost(int g,double t,double r,double h) {
        at(t*3.10+g*TAU/3+.35*Math.sin(t*1.3+g*2),r*(1.32+.14*Math.sin(t*2.1+g*1.7)),h*(.52+.40*Math.sin(t*1.70+g*2.4)));
    }
    private static double rise(double t,double h) { return h*(.51+.48*Math.sin(t*1.85)); }
    private static double outlineY(double t,double h) { return h*(.50+.46*Math.sin(t*2.35)); }
    private static double comet(int i,double t) { return t*(3.0-.45*i)+i*2.1; }

    /** A tilted circle: its middle, its radius and two axes. */
    private static void ring(int i,double y,double radius,double tilt,double yaw,double extra) {
        double cy=Math.cos(yaw),sy=Math.sin(yaw),ct=Math.cos(tilt),st=Math.sin(tilt);
        int o=12*i;
        rings[o]=0; rings[o+1]=(float)y; rings[o+2]=0; rings[o+3]=(float)radius;
        rings[o+4]=(float)cy; rings[o+5]=0; rings[o+6]=(float)sy; rings[o+7]=(float)extra;
        rings[o+8]=(float)(-sy*ct); rings[o+9]=(float)st; rings[o+10]=(float)(cy*ct); rings[o+11]=0;
    }
    private static void orbit(int i,double t,double r,double h) {
        ring(i,h*.53,r*(1.34-.11*i),i==0?.42:i==1?-.62:1.05,t*(i==1?-.30:.36)+i*2.1,comet(i,t)%TAU);
    }
    private static void floating(int i,double t,double r,double h) {
        double phase=t*1.90+i*TAU/3;
        ring(i,h*(.53+.33*Math.sin(phase)),r*(1.16+.13*Math.cos(phase)),(i==0?.16:i==1?-.30:.38)*Math.sin(t*.85+i*1.9),t*(i==1?.50:-.40)+i*1.1,0);
    }
    /** A place on one of the circles above. */
    private static void on(int i,double a) {
        int o=12*i;
        double c=Math.cos(a)*rings[o+3],s=Math.sin(a)*rings[o+3];
        for (int k=0;k<3;k++) place[k]=rings[o+k]+rings[o+4+k]*c+rings[o+8+k]*s;
    }
    /** The middle of a ribbon, the same as in target_esp.vsh. */
    private static void silk(int ribbon,double f,double t,double r,double h) {
        at(f*TAU*1.45+t*1.70+ribbon*Math.PI,r*(1.04+.10*Math.sin(f*7+t*2.40)),h*(.02+f));
    }

    private static float noise(int i,long cycle,int which) {
        long n=i*0x9E3779B97F4A7C15L^cycle*0xC2B2AE3D27D4EB4FL^which*0x165667B19E3779F9L;
        n=(n^n>>>32)*0xD6E8FEB86659FD93L;
        n=(n^n>>>32)*0xD6E8FEB86659FD93L;
        return (n>>>40)*0x1p-24f;
    }
    private static void point(int i,double x,double y,double z,double power) {
        points[4*i]=(float)x; points[4*i+1]=(float)y; points[4*i+2]=(float)z; points[4*i+3]=(float)power;
    }
    /** The light of these points stays in a ball. It takes the place of a ring. */
    private static void ball(int i,int first,int count,float glow) {
        float x=0,y=0,z=0,far=0;
        for (int k=first;k<first+count;k++) {
            x+=points[4*k]/count;
            y+=points[4*k+1]/count;
            z+=points[4*k+2]/count;
        }
        for (int k=first;k<first+count;k++) far=Math.max(far,Vector3f.distance(x,y,z,points[4*k],points[4*k+1],points[4*k+2]));
        rings[4*i]=x;
        rings[4*i+1]=y;
        rings[4*i+2]=z;
        rings[4*i+3]=far+glow;
    }
    private static void lamp(int i,double power,double hue) {
        for (int k=0;k<3;k++) lamps[4*i+k]=(float)place[k];
        lamps[4*i+3]=(float)power;
        hues[i]=(float)hue;
    }

    /** Where this style was when a spark left it. */
    private static void source(int mode,int i,float a,float b,double t,double r,double h) {
        switch (mode) {
            case GHOST -> ghost(i%GHOSTS,t,r,h);
            case CIRCLE -> at(a*TAU,r*1.12,rise(t,h));
            case ORBIT -> { orbit(i%RINGS,t,r,h); on(i%RINGS,comet(i%RINGS,t)); }
            case FLOATING -> { floating(i%RINGS,t,r,h); on(i%RINGS,a*TAU); }
            default -> silk(i&1,.04+.92*b,t,r,h);
        }
    }
    /** From 0 to 1, fast at first. */
    private static double burst(double age) { return 1-(1-age)*(1-age)*(1-age); }
    /** The ring that a blow sends away. Every style has another one. */
    private static void wave(int i,int mode,double t,double r,double h,double age,int seed) {
        double far=burst(age);
        switch (mode) {
            case CIRCLE -> ring(i,rise(t,h),r*(1.12+1.55*far),0,0,0);
            case OUTLINE -> ring(i,outlineY(t,h),0,0,0,0);
            case ORBIT -> ring(i,h*.53,r*(1.15+1.45*far),(seed&1)==0?.62:-.62,seed*1.9,0);
            case RIBBONS -> ring(i,h*(.03+.98*far),r*(1.22+.25*Math.sin(Math.PI*far)),0,0,0);
            case FLOATING -> ring(i,h*.53,r*(1.00+1.75*far),.14*((seed&1)*2-1),seed*1.3,0);
            default -> ring(i,h*.52,r*(.55+1.95*far),0,0,0);
        }
    }
    private static int first(int mode) { return mode==GHOST?GHOSTS*TAIL:mode==ORBIT?RINGS:0; }
    private static void shape(int mode,double t,float r,float h,float size,HitMotion hit) {
        // Sparks leave the light, rise and go out. They come first: the circles below are needed as they are now.
        int first=first(mode);
        // The square and the outline stay plain. Sparks fly only when they are hit.
        sparks=mode==SQUARE || mode==OUTLINE?0:DRIFTING;
        for (int i=0;i<sparks;i++) {
            double span=1.15+.13*(i%5),u=t/span+i*.618034;
            long cycle=(long)Math.floor(u);
            double life=u-cycle,age=life*span;
            float a=noise(i,cycle,0),b=noise(i,cycle,1),c=noise(i,cycle,2);
            source(mode,i,a,b,t-age,r,h);
            double out=1+(.10+.32*c)*age/Math.max(.4,r),up=(.10+.34*b)*age,sway=.05*Math.sin(age*5+a*TAU);
            double bright=Math.min(1,life*7)*Math.pow(1-life,1.4)*(.80+.20*Math.sin(t*23+i*2.4));
            point(first+i,place[0]*out+sway,place[1]+up,place[2]*out-sway,(.65+.75*c)*bright);
        }
        // A blow throws sparks to all sides (Outline stays cleanly on the player model).
        if (mode!=OUTLINE) for (int w=0;w<WAVES;w++) {
            double age=hit.waves[w],left=1-age;
            if (left<=0) continue;
            int seed=hit.seeds[w];
            wave(RINGS+w,mode,t,r,h,age,seed);
            for (int i=0;i<BURST;i++) {
                float a=noise(i,seed,3),b=noise(i,seed,4),c=noise(i,seed,5);
                at((i+.7*a)*TAU/BURST+seed,r*(.75+.35*c)+(.65+.85*b)*burst(age),h*(.28+.42*c)+.55*age*(b-.25)-.30*age*age);
                point(first+sparks++,place[0],place[1],place[2],(1.0+.9*c)*Math.pow(left,1.5)*Math.min(1,age*14));
            }
        }
        // How far the light springs away. Without the animation it only grows a little.
        boolean plain=!TargetEsp.hitAnimation;
        double push=1+(plain?1:.55)*hit.swell;
        switch (mode) {
            case GHOST -> {
                for (int g=0;g<GHOSTS;g++) for (int i=0;i<TAIL;i++) {
                    double life=1-i/(TAIL-1.);
                    // They dive into the target and fly out again. The tail follows.
                    ghost(g,t-.60*(1-life),r*(plain?push:1-1.15*hit.swell*life),h);
                    point(g*TAIL+i,place[0],place[1],place[2],life);
                    if (i==1) lamp(g,.80,g*.14);
                    if (i==8) lamp(GHOSTS+g,.34,g*.14);
                }
                for (int g=0;g<GHOSTS;g++) ball(g,g*TAIL,TAIL,.48f+.30f*size);
            }
            case CIRCLE -> {
                double y=rise(t,h),speed=Math.cos(t*1.85);
                ring(0,y,r*(1.12+.03*Math.sin(t*3))*push,0,0,h*.36*speed);
                ring(1,y,r*(1.28+.03*Math.sin(t*3))*push,0,0,0);
                for (int i=0;i<LAMPS;i++) {
                    double a=t*.9+i*TAU/LAMPS;
                    on(0,a);
                    lamp(i,.40,a/TAU);
                }
            }
            case OUTLINE -> {
                double y=outlineY(t,h),speed=Math.cos(t*2.35);
                ring(0,y,r*.92*push,0,0,h*.42*speed);
                for (int i=0;i<LAMPS;i++) {
                    double a=i*TAU/LAMPS;
                    on(0,a);
                    lamp(i,.42,a/TAU);
                }
            }
            case SQUARE -> {
                // It always faces the camera. So does its light, a part of it falls on the ground behind.
                for (int i=0;i<LAMPS;i++) {
                    double a=t*1.9+i*TAU/LAMPS;
                    at(a,r*(1.1+.25*size),h*(.36+.22*Math.sin(a*2+t)));
                    lamp(i,.40,a/TAU);
                }
            }
            case ORBIT -> {
                for (int i=0;i<RINGS;i++) {
                    orbit(i,t,r*(float)push,h);
                    double a=comet(i,t);
                    on(i,a);
                    point(i,place[0],place[1],place[2],1);
                    lamp(i,.85,i*.30);
                    on(i,a-.9);
                    lamp(RINGS+i,.30,i*.30-.03);
                }
            }
            case FLOATING -> {
                for (int i=0;i<RINGS;i++) {
                    floating(i,t,r*(float)push,h);
                    // They come together in the middle and spring apart.
                    if (!plain) rings[12*i+1]+=(float)((h*.53-rings[12*i+1])*1.7*hit.swell);
                    for (int k=0;k<2;k++) {
                        double a=t*1.35*(i==2?-1:1)+k*Math.PI+i;
                        on(i,a);
                        lamp(2*i+k,.42,a/TAU+i*.2);
                    }
                }
            }
            default -> {
                for (int i=0;i<LAMPS;i++) {
                    double f=.10+.38*(i%3);
                    silk(i/3,f,t,r*push,h);
                    lamp(i,.42,f*.45+i/3*.30);
                }
            }
        }
    }

    // ---- The screen ----

    /** The part of the screen with a ball in it, from -1 to 1. False when it is behind the camera or beside the screen. */
    private static boolean area(Matrix4f clip,float x,float y,float z,float reach) {
        double w=Math.sqrt(clip.m03()*clip.m03()+clip.m13()*clip.m13()+clip.m23()*clip.m23());
        boolean deep=w>1e-6;
        double ahead=deep?(clip.m03()*x+clip.m13()*y+clip.m23()*z+clip.m33())/w:1;
        side(0,clip.m00(),clip.m10(),clip.m20(),clip.m00()*x+clip.m10()*y+clip.m20()*z+clip.m30(),ahead,w,reach);
        side(1,clip.m01(),clip.m11(),clip.m21(),clip.m01()*x+clip.m11()*y+clip.m21()*z+clip.m31(),ahead,w,reach);
        return area[0]<area[2] && area[1]<area[3];
    }
    private static void side(int axis,float x,float y,float z,double across,double ahead,double deep,float reach) {
        double zoom=Math.sqrt(x*x+y*y+z*z),low,high;
        if (deep<=1e-6) {
            low=across-zoom*reach;
            high=across+zoom*reach;
        } else {
            across/=zoom;
            zoom/=deep;
            double far=Math.hypot(across,ahead);
            low=-1;
            high=1;
            if (far>reach) {
                double middle=Math.atan2(across,ahead),half=Math.asin(reach/far);
                if (Math.abs(middle)-half>=Math.PI/2) low=high=1;
                else {
                    if (middle-half>-Math.PI/2) low=Math.tan(middle-half)*zoom;
                    if (middle+half<Math.PI/2) high=Math.tan(middle+half)*zoom;
                }
            }
        }
        area[axis]=(float)Math.clamp(low,-1.,1.);
        area[axis+2]=(float)Math.clamp(high,-1.,1.);
    }
    private static float reach(int mode,float r,float h,float size,boolean waves) {
        return mode==SQUARE?(float)Math.hypot((waves?1.65:.95)*r*size,.8*r)+.1f*h+.24f+.34f*size:(float)Math.hypot(h*.5,r*(waves?2.7:1.65))+.36f+.34f*size;
    }

    /** Everything the shaders need. False when nothing of it is on the screen. */
    private static boolean pack(ByteBuffer out,Vector3f feet,float height,float width,double time,int mode,float size,float appear,HitMotion hit,float light,float ambient) {
        float r=width*(.8f+.2f*size);
        // After a blow everything but the square runs faster for a moment.
        double t=mode==SQUARE?time:time+hit.rush;
        shape(mode,t,r,height,size,hit);
        boolean seen=area(clip,feet.x,feet.y+height*.5f,feet.z,reach(mode,r,height,size,hit.waving()));
        clip.invert(inverse);
        int start=out.position();
        clip.get(start,out);
        inverse.get(start+64,out);
        out.position(start+128);
        int rgb=TargetEsp.color();
        put(out,feet.x,feet.y,feet.z,height);
        put(out,TargetEsp.right.x,TargetEsp.right.y,TargetEsp.right.z,mode==RIBBONS?r*(1+(TargetEsp.hitAnimation?.55f:1)*hit.swell):r);
        // All speeds in the shaders are multiples of .01, so the time can start again without a jump.
        put(out,TargetEsp.up.x,TargetEsp.up.y,TargetEsp.up.z,(float)(t%(100*TAU)));
        put(out,(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,TargetEsp.values[2]*.01f);
        put(out,mode,size,TargetEsp.values[3]*.01f,TargetEsp.custom==-2?1:0);
        put(out,appear,hit.angle(time),(float)(time*.036%1),0);
        put(out,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2,light,ambient,first(mode));
        put(out,area[0],area[1],area[2],area[3]);
        put(out,hit.swell,hit.swelling,hit.turning,hit.flash);
        float all=0;
        for (int i=0;i<LAMPS;i++) all+=lamps[4*i+3];
        put(out,hit.waves[0],hit.waves[1],all,0);
        for (float f:rings) out.putFloat(f);
        for (float f:points) out.putFloat(f);
        for (float f:lamps) out.putFloat(f);
        for (float f:hues) out.putFloat(f);
        return seen;
    }
    private static void put(ByteBuffer out,float a,float b,float c,float d) { out.putFloat(a).putFloat(b).putFloat(c).putFloat(d); }
    private static GpuBuffer buffer(String name,int size) {
        return RenderSystem.getDevice().createBuffer(()->name,GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,size);
    }

    // ---- In the world ----

    /** Runs after the surfaces are drawn and before the clouds. */
    static void lightBlocks(LevelRenderState state,RenderTarget target,Matrix4f projection) {
        ready=false;
        if (!TargetEsp.shown() || target.getDepthTextureView()==null) return;
        clip.set(projection).mul(state.cameraRenderState.viewRotationMatrix);
        TargetEsp.axes(state.cameraRenderState.viewRotationMatrix);
        lastEye=state.cameraRenderState.pos;
        TargetEsp.place(lastEye,feet);
        float ambient=TargetEsp.ambient,power=TargetEsp.values[4]*.01f*TargetEsp.values[2]*.01f*TargetEsp.fade();
        float light=power<=0?0:3.4f*power*(1-.72f*ambient)*(1+.8f*TargetEsp.hit.flash);
        bytes.clear();
        ready=pack(bytes,feet,TargetEsp.height,TargetEsp.radius,TargetEsp.time,TargetEsp.mode,TargetEsp.values[1]*.01f,
                TargetEsp.fade(),TargetEsp.hit,light,.12f+.88f*ambient);
        boolean lit=light>.002f && area(clip,feet.x,feet.y+TargetEsp.height*.45f,feet.z,LIGHT_REACH);
        if (!ready && !lit) return;
        if (data==null) data=buffer("Nova Target ESP",BYTES);
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(data.slice(),bytes.flip());
        if (!lit) return;
        int w=target.getColorTexture().getWidth(0),h=target.getColorTexture().getHeight(0);
        int x0=Math.clamp((int)((area[0]*.5f+.5f)*w)-2,0,w),y0=Math.clamp((int)((area[1]*.5f+.5f)*h)-2,0,h);
        int x1=Math.clamp((int)((area[2]*.5f+.5f)*w)+3,0,w),y1=Math.clamp((int)((area[3]*.5f+.5f)*h)+3,0,h);
        ConstellationLight.capture(target,x1,y1);
        copied=true;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova Target ESP light",target.getColorTextureView(),Optional.empty())) {
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.enableScissor(x0,y0,x1-x0,y1-y0);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LIGHTS));
            pass.setUniform("TargetData",data.slice(0,BYTES));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            pass.draw(3,1,0,0);
        }
    }

    static void draw(RenderTarget target) {
        boolean scan=TargetScan.active() && TargetEsp.shown();
        if (ready) {
            ready=false;
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova Target ESP",target.getColorTextureView(),Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
                pass.setUniform("TargetData",data.slice(0,BYTES));
                pass.setUniform("WorldDepth",target.getDepthTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(vertices(TargetEsp.mode,sparks),1,0,0);
            }
        }
        if (scan) TargetScan.draw(target,clip,lastEye,feet,TargetEsp.height,TargetEsp.time,TargetEsp.values[1]*.01f,TargetEsp.fade(),TargetEsp.hit);
    }
    private static int vertices(int mode,int sparks) { return 6*((mode==RIBBONS?1+CLOTH:1)+sparks); }

    static void close() {
        if (data!=null) data.close();
        if (copied) ConstellationLight.close();
        data=null;
        ready=copied=false;
    }

    // ---- The tiles of the window ----

    static void preparePreviews(int first,int count,Matrix4f[] projections,Matrix4f[] views,Vector3f[] offsets,double time) {
        if (previewData==null) {
            previewData=buffer("Nova Target ESP previews",PREVIEW_MAX*STRIDE);
            previewBytes=ByteBuffer.allocateDirect(PREVIEW_MAX*STRIDE).order(ByteOrder.nativeOrder());
        }
        // From time to time the target is hit. The largest size would not fit into a tile.
        long now=System.nanoTime();
        float dt=previewLast==0?0:Math.clamp((now-previewLast)*1e-9f,0f,.1f);
        previewLast=now;
        if (now-previewBlow>2_200_000_000L) {
            if (previewBlow!=0) previewHit.hit(TargetEsp.hitAnimation);
            previewBlow=now;
        }
        previewHit.step(dt,TargetEsp.hitAnimation);
        float size=Math.clamp(TargetEsp.values[1]*.01f,.5f,1.35f);
        for (int i=0;i<count;i++) {
            clip.set(projections[i]).mul(views[i]);
            TargetEsp.axes(views[i]);
            pack(previewBytes.position(i*STRIDE),offsets[i],first+i==OUTLINE?2.0f:1.8f,.57f,time,first+i,size,1,previewHit,0,1);
            previewSparks[i]=sparks;
        }
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(previewData.slice(),previewBytes.clear());
    }
    /** The light needs the depth of the bodies, so it has a pass of its own after them. */
    static void drawPreviews(RenderTarget target,int first,int count,int cell,int height) {
        if (previewData==null) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova Target ESP previews",target.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("WorldDepth",target.getDepthTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            for (int i=0;i<count;i++) {
                pass.enableScissor(i%3*cell,i/3*height,cell,height);
                pass.setUniform("TargetData",previewData.slice((long)i*STRIDE,BYTES));
                pass.draw(vertices(first+i,previewSparks[i]),1,0,0);
            }
        }
    }
    static void releasePreviews() {
        TargetScan.releasePreview();
        if (previewData!=null) previewData.close();
        previewData=null;
        previewBytes=null;
        previewLast=previewBlow=0;
        previewHit.clear();
    }
}
