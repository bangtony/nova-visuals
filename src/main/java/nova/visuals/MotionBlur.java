package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Multi-mode GPU motion blur: Frame Blend, Velocity, Hybrid, and Radial Speed blur. */
final class MotionBlur {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/motion_blur");
    static final RenderPipeline CAPTURE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/motion_blur_capture"))
            .withVertexShader("core/screenquad")
            .withFragmentShader("core/blit_screen")
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,
                    ColorTargetState.WRITE_COLOR))
            .build();
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/motion_blur"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("History",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Current",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("BlurParams",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,
                    ColorTargetState.WRITE_COLOR))
            .withCull(false).build();

    static final String[] MODES={"Blend","Velocity","Hybrid","Radial"};
    static final String[] OPTIONS={"Dynamic","FPS scale","Smart cut"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.MOTION_BLUR,MenuIcon.CLOCK,MenuIcon.EYE};
    static final String[] LABELS={"Strength","Samples","Shutter","Threshold"};
    static final int[] MIN={10,4,15,0};
    static final int[] MAX={100,20,180,100};
    static final int[] INIT={45,10,100,15};
    static final String[] UNITS={"%","","%","%"};

    static final MenuIcon[] MODE_ICONS={MenuIcon.TRAILS,MenuIcon.MOTION_BLUR,MenuIcon.SPARKLES,MenuIcon.TARGET};
    static final int STAGE_H=MiniWorld.H, MODE_Y=Menu.STAGE_Y+STAGE_H+52, OPT_Y=MODE_Y+92, HEIGHT=OPT_Y+354;
    static final int MODE=8290, OPT=8300, TRACK=8310, LESS=8320, MORE=8330;

    static volatile boolean enabled;
    static volatile int mode; // 0=Blend, 1=Velocity, 2=Hybrid, 3=Radial
    static final boolean[] options={true,true,true}; // 0=dynamic, 1=fpsScale, 2=smartCut
    static final int[] values=INIT.clone();

    private MotionBlur() {}

    static int rowY(int i) { return OPT_Y+110+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    /** What the way of the camera means for the blur. The world and the stage of the window have one each. */
    static final class Motion {
        private float yaw,pitch,turn,speed,x,y,blend,radial;
        private boolean started;
        /** The camera has jumped: what was shown before does not belong to this picture. */
        private boolean cut;

        void stop() {
            started=false;
            turn=speed=x=y=0;
        }
        /** The angles are in degrees, the way since the last frame in blocks. */
        void step(float dt,float yaw,float pitch,double way) {
            float dx=started?Mth.wrapDegrees(yaw-this.yaw):0,dy=started?pitch-this.pitch:0;
            if (!started) way=0;
            this.yaw=yaw;
            this.pitch=pitch;
            started=true;
            if (options[2] && (Math.abs(dx)+Math.abs(dy)>60 || way>6)) {
                cut=true;
                turn=speed=x=y=0;
                dx=dy=0;
                way=0;
            }
            float strength=values[0]*.01f,shutter=values[2]*.01f,quiet=values[3]*.55f;
            float turning=dt>0?(Math.abs(dx)+Math.abs(dy))/dt:0;
            if (options[0]) {
                float to=Math.clamp((turning-quiet)/Math.max(25,120-quiet*.5f),0f,1f);
                turn+=(to-turn)*part(dt,to>turn?30:12);
            } else turn=1;
            float fast=dt>0?Math.clamp((float)(way/dt-3.2)/14,0f,1f):0;
            speed+=(fast-speed)*part(dt,fast>speed?10:7);
            // The way of the picture in the time of one exposure, not of one frame.
            float exposure=options[1] && dt>0?Math.clamp((1f/60)/dt,.25f,8f):1;
            float reach=exposure*.0042f*strength*shutter;
            x+=(Math.clamp(dx*reach,-.09f,.09f)-x)*part(dt,24);
            y+=(Math.clamp(dy*reach,-.09f,.09f)-y)*part(dt,24);
            if (options[1] && dt>0) {
                float after=(.005f+strength*.055f)*shutter*turn;
                blend=after>.0005f?(float)Math.clamp(Math.exp(-dt/after),0.,.92):0;
            } else blend=Math.clamp(strength*.85f*shutter*turn,0f,.92f);
            radial=(options[0]?speed:1)*strength*shutter;
        }
        private static float part(float dt,float rate) { return (float)-Math.expm1(-dt*rate); }
        private boolean blurs(boolean history) {
            boolean moves=Math.hypot(x,y)>.0003;
            return switch(mode) {
                case 0 -> history && blend>.02f;
                case 1 -> moves;
                case 2 -> moves || history && blend>.02f;
                default -> radial>.01f;
            };
        }
    }

    /** Two copies of a picture and the pass that mixes them. */
    static final class Passes {
        private GpuTexture history,current;
        private GpuTextureView historyView,currentView;
        private GpuBuffer params;
        private final ByteBuffer bytes=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
        private int width,height;
        private boolean remembers;

        void forget() { remembers=false; }
        void draw(GpuTextureView view,int w,int h,Motion motion) {
            var copy=RenderSystem.getCompiledPipelineNullable(CAPTURE);
            var blur=RenderSystem.getCompiledPipelineNullable(PIPELINE);
            if (copy==null || blur==null) return;
            var device=RenderSystem.getDevice();
            if (current==null || width!=w || height!=h) {
                close();
                int usage=GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING;
                history=device.createTexture("Nova motion blur history",usage,GpuFormat.RGBA8_UNORM,w,h,1,1);
                historyView=device.createTextureView(history);
                current=device.createTexture("Nova motion blur current",usage,GpuFormat.RGBA8_UNORM,w,h,1,1);
                currentView=device.createTextureView(current);
                params=device.createBuffer(()->"Nova motion blur params",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,32);
                width=w;
                height=h;
            }
            if (motion.cut) remembers=motion.cut=false;
            var encoder=device.createCommandEncoder();
            var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            if (motion.blurs(remembers)) {
                copy(encoder,copy,view,currentView);
                bytes.clear();
                bytes.putFloat(motion.blend).putFloat(mode).putFloat(values[1]).putFloat(motion.radial)
                     .putFloat(motion.x).putFloat(motion.y).putFloat(values[2]*.01f).putFloat(remembers?1:0).flip();
                encoder.writeToBuffer(params.slice(0,32),bytes);
                try (var pass=encoder.createRenderPass(()->"Nova motion blur",view,Optional.empty())) {
                    pass.setPipeline(blur);
                    pass.setUniform("History",historyView,linear);
                    pass.setUniform("Current",currentView,linear);
                    pass.setUniform("BlurParams",params.slice(0,32));
                    pass.draw(3,1,0,0);
                }
            }
            remembers=mode==0 || mode==2;
            if (remembers) copy(encoder,copy,view,historyView);
        }
        private static void copy(CommandEncoder encoder,CompiledRenderPipeline pipeline,GpuTextureView from,GpuTextureView to) {
            try (var pass=encoder.createRenderPass(()->"Nova motion blur copy",to,Optional.empty())) {
                pass.setPipeline(pipeline);
                pass.setUniform("InSampler",from,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3,1,0,0);
            }
        }
        void close() {
            if (current==null) return;
            historyView.close();
            history.close();
            currentView.close();
            current.close();
            params.close();
            current=null;
            remembers=false;
        }
    }

    private static final Motion motion=new Motion();
    private static final Passes passes=new Passes();
    private static final Vector3f forward=new Vector3f();
    private static double lastX,lastY,lastZ;
    private static Object lastLevel;
    private static long lastFrame;

    static void draw(RenderTarget target) {
        if (!enabled) {
            close();
            return;
        }
        var color=target.getColorTexture();
        var view=target.getColorTextureView();
        if (color==null || view==null || color.isClosed() || (color.usage()&GpuTexture.USAGE_TEXTURE_BINDING)==0) return;
        var game=Minecraft.getInstance();
        if (game.gui.screen()!=null || game.player==null || game.level==null) {
            motion.stop();
            passes.forget();
            return;
        }
        if (options[2] && lastLevel!=game.level) {
            motion.stop();
            passes.forget();
        }
        lastLevel=game.level;
        long now=System.nanoTime();
        float dt=lastFrame==0?0:Math.clamp((now-lastFrame)*1e-9f,0f,.1f);
        lastFrame=now;
        game.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.orientation.transform(forward.set(0,0,-1));
        double x=game.player.getX(),y=game.player.getY(),z=game.player.getZ();
        motion.step(dt,(float)Math.toDegrees(Math.atan2(-forward.x,-forward.z)),(float)Math.toDegrees(Math.asin(Math.clamp(forward.y,-1f,1f))),
                Math.sqrt((x-lastX)*(x-lastX)+(y-lastY)*(y-lastY)+(z-lastZ)*(z-lastZ)));
        lastX=x;
        lastY=y;
        lastZ=z;
        passes.draw(view,color.getWidth(0),color.getHeight(0),motion);
    }
    static void close() {
        passes.close();
        lastLevel=null;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static int hit(double x,double y) {
        if (Math.abs(y-MODE_Y)<=34 && x>=32 && x<728) {
            return MODE+Menu.segmentAt(x,32,696,MODES.length);
        }
        int opt=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (opt>=0) return OPT+opt;
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        int step=i==1?1:5;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        mode=0;
        options[0]=true; options[1]=true; options[2]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("motionBlur","false"));
        mode=read(p,"motionBlur.mode",0,0,MODES.length-1);
        options[0]=Boolean.parseBoolean(p.getProperty("motionBlur.dynamic","true"));
        options[1]=Boolean.parseBoolean(p.getProperty("motionBlur.fpsScale","true"));
        options[2]=Boolean.parseBoolean(p.getProperty("motionBlur.smartCut","true"));
        values[0]=read(p,"motionBlur.strength",INIT[0],MIN[0],MAX[0]);
        for (int i=1;i<LABELS.length;i++) values[i]=read(p,"motionBlur.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("motionBlur",Boolean.toString(enabled));
        p.setProperty("motionBlur.mode",Integer.toString(mode));
        p.setProperty("motionBlur.dynamic",Boolean.toString(options[0]));
        p.setProperty("motionBlur.fpsScale",Boolean.toString(options[1]));
        p.setProperty("motionBlur.smartCut",Boolean.toString(options[2]));
        p.setProperty("motionBlur.strength",Integer.toString(values[0]));
        for (int i=1;i<LABELS.length;i++) p.setProperty("motionBlur.p"+i,Integer.toString(values[i]));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
