package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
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
import org.joml.Vector4f;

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

    static final int HEIGHT=602, MODE_Y=148, OPT_Y=248;
    static final int MODE=8290, OPT=8300, TRACK=8310, LESS=8320, MORE=8330;

    static volatile boolean enabled;
    static volatile int mode; // 0=Blend, 1=Velocity, 2=Hybrid, 3=Radial
    static final boolean[] options={true,true,true}; // 0=dynamic, 1=fpsScale, 2=smartCut
    static final int[] values=INIT.clone();

    private static GpuTexture history, current;
    private static GpuTextureView historyView, currentView;
    private static GpuBuffer paramsBuf;
    private static final ByteBuffer paramsBytes=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
    private static int texW, texH;
    private static float lastYaw, lastPitch, turnSmooth, speedSmooth, velXSmooth, velYSmooth;
    private static double lastX, lastY, lastZ;
    private static Object lastLevel;
    private static boolean hasPrev, hasHistory;
    private static long lastFrame;
    private static final Vector3f forward=new Vector3f();

    private MotionBlur() {}

    static int rowY(int i) { return 362+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static void draw(RenderTarget target) {
        if (!enabled) {
            if (history!=null || current!=null) close();
            return;
        }
        var color=target.getColorTexture();
        var colorView=target.getColorTextureView();
        if (color==null || colorView==null || color.isClosed()
                || (color.usage()&GpuTexture.USAGE_TEXTURE_BINDING)==0) return;
        int w=color.getWidth(0), h=color.getHeight(0);
        if (w<=0 || h<=0) return;

        var mc=Minecraft.getInstance();
        if (mc.gui.screen()!=null || mc.player==null || mc.level==null) {
            hasHistory=false;
            hasPrev=false;
            turnSmooth=speedSmooth=velXSmooth=velYSmooth=0f;
            return;
        }
        var state=mc.gameRenderer.gameRenderState().levelRenderState;
        if (state==null || state.cameraRenderState==null) return;

        if (options[2] && lastLevel!=mc.level) {
            lastLevel=mc.level;
            hasHistory=false;
            hasPrev=false;
            turnSmooth=speedSmooth=velXSmooth=velYSmooth=0f;
        }

        long now=System.nanoTime();
        float dt=lastFrame==0?0f:Math.clamp((now-lastFrame)*1e-9f,0f,.1f);
        lastFrame=now;

        var device=RenderSystem.getDevice();
        if (history==null || current==null || texW!=w || texH!=h) {
            close();
            int usage=GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING;
            history=device.createTexture("Nova motion blur history",usage,GpuFormat.RGBA8_UNORM,w,h,1,1);
            historyView=device.createTextureView(history);
            current=device.createTexture("Nova motion blur current",usage,GpuFormat.RGBA8_UNORM,w,h,1,1);
            currentView=device.createTextureView(current);
            paramsBuf=device.createBuffer(()->"Nova motion blur params",
                    GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,32);
            texW=w;
            texH=h;
            hasHistory=false;
        }

        forward.set(0f,0f,-1f);
        state.cameraRenderState.orientation.transform(forward);
        float yaw=(float)Math.toDegrees(Math.atan2(-forward.x,-forward.z));
        float pitch=(float)Math.toDegrees(Math.asin(Math.clamp(forward.y,-1f,1f)));
        double px=mc.player.getX(), py=mc.player.getY(), pz=mc.player.getZ();

        float dYaw=hasPrev?Mth.wrapDegrees(yaw-lastYaw):0f;
        float dPitch=hasPrev?(pitch-lastPitch):0f;
        double moveDist=hasPrev?Math.sqrt((px-lastX)*(px-lastX)+(py-lastY)*(py-lastY)+(pz-lastZ)*(pz-lastZ)):0.0;

        // Smart cut: clear temporal history on sudden camera snaps/teleports so no ghost frame lingers.
        if (options[2] && hasPrev && (Math.abs(dYaw)+Math.abs(dPitch)>60f || moveDist>6.0)) {
            hasHistory=false;
            turnSmooth=speedSmooth=velXSmooth=velYSmooth=0f;
        }

        float strength=values[0]*0.01f;
        float samples=values[1];
        float shutter=values[2]*0.01f;
        float threshDeg=values[3]*0.55f; // 0..55 deg/s deadzone

        float angSpeed=dt>0f?(Math.abs(dYaw)+Math.abs(dPitch))/dt:0f;
        float moveSpeed=dt>0f?(float)(moveDist/dt):0f;

        if (options[0]) {
            float targetAmt=Math.clamp((angSpeed-threshDeg)/Math.max(25f,120f-threshDeg*0.5f),0f,1f);
            float rate=targetAmt>turnSmooth?30f:12f;
            if (dt>0f) turnSmooth+=(targetAmt-turnSmooth)*(float)-Math.expm1(-dt*rate);
        } else {
            turnSmooth=1f;
        }

        float speedTarget=Math.clamp((moveSpeed-3.2f)/14f,0f,1f);
        if (dt>0f) speedSmooth+=(speedTarget-speedSmooth)*(float)-Math.expm1(-dt*(speedTarget>speedSmooth?10f:7f));

        // Velocity UV vector scaled by shutter and FPS-independent normalization.
        float fpsNorm=options[1] && dt>0f?Math.clamp((1f/60f)/dt,0.25f,8f):1f;
        float rawVx=Math.clamp(dYaw*fpsNorm*0.0011f*strength*shutter,-0.09f,0.09f);
        float rawVy=Math.clamp(dPitch*fpsNorm*0.0011f*strength*shutter,-0.09f,0.09f);
        if (dt>0f) {
            float vRate=(float)-Math.expm1(-dt*24f);
            velXSmooth+=(rawVx-velXSmooth)*vRate;
            velYSmooth+=(rawVy-velYSmooth)*vRate;
        }

        lastYaw=yaw; lastPitch=pitch;
        lastX=px; lastY=py; lastZ=pz;
        hasPrev=true;

        float blend;
        if (options[1] && dt>0f) {
            float tau=(0.005f+strength*0.055f)*shutter*turnSmooth;
            blend=tau>0.0005f?(float)Math.clamp(Math.exp(-dt/tau),0.0,0.92):0f;
        } else {
            blend=Math.clamp(strength*0.85f*shutter*turnSmooth,0f,0.92f);
        }

        float radialAmt=(options[0]?speedSmooth:1f)*strength*shutter;
        boolean needsHistory=(mode==0 || mode==2);
        boolean active=switch(mode) {
            case 0 -> hasHistory && blend>0.02f;
            case 1 -> Math.hypot(velXSmooth,velYSmooth)>0.0003;
            case 2 -> (hasHistory && blend>0.02f) || Math.hypot(velXSmooth,velYSmooth)>0.0003;
            default -> radialAmt>0.01f;
        };

        var capturePipe=RenderSystem.getCompiledPipelineNullable(CAPTURE);
        if (capturePipe==null) return;
        var encoder=device.createCommandEncoder();
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);

        if (active) {
            var compiled=RenderSystem.getCompiledPipelineNullable(PIPELINE);
            if (compiled!=null) {
                try (var pass=encoder.createRenderPass(()->"Nova motion blur capture current",currentView,
                        Optional.of(new Vector4f(0,0,0,1)))) {
                    pass.setPipeline(capturePipe);
                    pass.setUniform("InSampler",colorView,nearest);
                    pass.draw(3,1,0,0);
                }
                paramsBytes.clear();
                paramsBytes.putFloat(blend).putFloat(mode).putFloat(samples).putFloat(radialAmt);
                paramsBytes.putFloat(velXSmooth).putFloat(velYSmooth).putFloat(shutter).putFloat(hasHistory?1f:0f);
                paramsBytes.flip();
                encoder.writeToBuffer(paramsBuf.slice(0,32),paramsBytes);
                try (var pass=encoder.createRenderPass(()->"Nova motion blur",colorView,Optional.empty())) {
                    pass.setPipeline(compiled);
                    pass.setUniform("History",historyView,linear);
                    pass.setUniform("Current",currentView,linear);
                    pass.setUniform("BlurParams",paramsBuf.slice(0,32));
                    pass.draw(3,1,0,0);
                }
            }
        }
        if (needsHistory) {
            try (var pass=encoder.createRenderPass(()->"Nova motion blur capture history",historyView,
                    Optional.of(new Vector4f(0,0,0,1)))) {
                pass.setPipeline(capturePipe);
                pass.setUniform("InSampler",colorView,nearest);
                pass.draw(3,1,0,0);
            }
            hasHistory=true;
        }
    }

    static void close() {
        if (historyView!=null) historyView.close();
        if (history!=null) history.close();
        if (currentView!=null) currentView.close();
        if (current!=null) current.close();
        if (paramsBuf!=null) paramsBuf.close();
        historyView=currentView=null;
        history=current=null;
        paramsBuf=null;
        texW=texH=0;
        lastLevel=null;
        hasHistory=hasPrev=false;
        turnSmooth=speedSmooth=velXSmooth=velYSmooth=0f;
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
