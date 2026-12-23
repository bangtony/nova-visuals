package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** GPU-procedural TargetESP with 6 animated modes: Ghosts, Circle, Square, Orbit, Rings, Ribbons. */
final class TargetEsp {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/target_esp");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/target_esp"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("TargetEspData",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();

    private static final int QUADS=96, DRAW_VERTS=QUADS*6, DATA_BYTES=96;

    static final String[] MODES={"Ghosts","Circle","Square","Orbit","Rings","Ribbons"};
    static final String[] TARGETS={"Pinned","Players","All"};
    static final String[] LABELS={"Speed","Size","Opacity","Glow"};
    static final int[] MIN={20,40,15,0};
    static final int[] MAX={300,220,100,150};
    static final int[] INIT={100,100,90,75};
    static final String[] UNITS={"%","%","%","%"};

    static final int HEIGHT=1118, TARGET_Y=678, COLOR_Y=766;
    static final int MODE=8400, TARGET=8410, TRACK=8420, LESS=8430, MORE=8440;

    static volatile boolean enabled;
    static volatile int mode;       // 0..5
    static volatile int targetMode; // 0=Pinned, 1=Players, 2=All
    static volatile int custom=-1;  // -1=Accent, -2=Rainbow, >=0=RGB
    static final int[] values=INIT.clone();

    private static final Matrix4f proj=new Matrix4f(), clip=new Matrix4f();
    private static final Vector3f rightVec=new Vector3f(), upVec=new Vector3f();
    private static GpuBuffer projBuf, dataBuf;
    private static final ByteBuffer projBytes=ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static final ByteBuffer dataBytes=ByteBuffer.allocateDirect(DATA_BYTES).order(ByteOrder.nativeOrder());
    private static long lastTime;
    private static double animTime;

    // Smooth target lock-in / fade / position / hit reaction state
    private static Entity lastTarget;
    private static float appear, hurtFlash, smoothH=1.8f, smoothRad=0.6f;
    private static double smoothX, smoothY, smoothZ;
    private static boolean hasSmoothPos;

    private static final int PREVIEW_STRIDE=256;
    private static GpuBuffer previewProj, previewData;
    private static final ByteBuffer previewProjBytes=ByteBuffer.allocateDirect(6*PREVIEW_STRIDE).order(ByteOrder.nativeOrder());
    private static final ByteBuffer previewDataBytes=ByteBuffer.allocateDirect(6*PREVIEW_STRIDE).order(ByteOrder.nativeOrder());

    private TargetEsp() {}

    static int modeX(int i) { return TrailPanel.styleX(i); }
    static int modeY(int i) { return AuraPanel.tileY(i); }
    static int targetX(int i) { return Menu.optionX(i,3); }
    static int rowY(int i) { return 868+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    private static float squareAngle(double t,float hurt) {
        // Classic compact diamond rocking smoothly around 45° with a subtle snap on hit.
        return (float)(Math.PI*0.25+Math.sin(t*1.9)*0.32+hurt*0.22);
    }

    /** Write 6 aligned UBO slices before the preview render pass opens. */
    static void preparePreviews(Matrix4f[] projections,Matrix4f[] views,Vector3f[] offsets,double time) {
        var device=RenderSystem.getDevice();
        if (previewProj==null) {
            previewProj=device.createBuffer(()->"Nova TargetESP preview proj",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,6L*PREVIEW_STRIDE);
            previewData=device.createBuffer(()->"Nova TargetESP preview data",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,6L*PREVIEW_STRIDE);
        }
        boolean rainbow=custom==-2;
        int rgb=custom>=0?custom:HudSettings.style().visibleAccent();
        float cr=(rgb>>16&255)/255f, cg=(rgb>>8&255)/255f, cb=(rgb&255)/255f;
        float speedTime=(float)((time*(values[0]*0.01))%628.3185);
        float sizeScale=Math.clamp(values[1]*0.01f,0.65f,1.35f);
        float alphaScale=Math.max(0.45f,values[2]*0.01f);
        float glowScale=values[3]*0.01f;
        float previewHurt=(float)Math.pow(Math.max(0.0,Math.sin(speedTime*1.1)),18.0)*0.65f;
        float sqSpin=squareAngle(speedTime,previewHurt);

        previewProjBytes.clear();
        previewDataBytes.clear();
        for (int i=0;i<MODES.length;i++) {
            var v=views[i];
            clip.set(projections[i]).mul(v);
            previewProjBytes.position(i*PREVIEW_STRIDE);
            clip.get(previewProjBytes);

            rightVec.set(v.m00(),v.m10(),v.m20());
            upVec.set(v.m01(),v.m11(),v.m21());
            var o=offsets[i];
            previewDataBytes.position(i*PREVIEW_STRIDE);
            previewDataBytes.putFloat(o.x).putFloat(o.y).putFloat(o.z).putFloat(1.8f);
            previewDataBytes.putFloat(rightVec.x).putFloat(rightVec.y).putFloat(rightVec.z).putFloat(0.68f);
            previewDataBytes.putFloat(upVec.x).putFloat(upVec.y).putFloat(upVec.z).putFloat(speedTime);
            previewDataBytes.putFloat(cr).putFloat(cg).putFloat(cb).putFloat(alphaScale);
            previewDataBytes.putFloat(i).putFloat(sizeScale).putFloat(glowScale).putFloat(rainbow?1f:0f);
            previewDataBytes.putFloat(1f).putFloat(previewHurt).putFloat(sqSpin).putFloat(0f);
        }
        previewProjBytes.position(0).limit(6*PREVIEW_STRIDE);
        previewDataBytes.position(0).limit(6*PREVIEW_STRIDE);
        var encoder=device.createCommandEncoder();
        encoder.writeToBuffer(previewProj.slice(0,6L*PREVIEW_STRIDE),previewProjBytes);
        encoder.writeToBuffer(previewData.slice(0,6L*PREVIEW_STRIDE),previewDataBytes);
    }

    static void drawPreview(com.mojang.renderpearl.api.commands.RenderPass pass,int i) {
        if (previewProj==null || previewData==null) return;
        var compiled=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (compiled==null) return;
        long off=(long)i*PREVIEW_STRIDE;
        pass.setPipeline(compiled);
        pass.setUniform("Projection",previewProj.slice(off,64));
        pass.setUniform("TargetEspData",previewData.slice(off,DATA_BYTES));
        pass.draw(DRAW_VERTS,1,0,0);
    }

    static void releasePreviews() {
        if (previewProj!=null) previewProj.close();
        if (previewData!=null) previewData.close();
        previewProj=previewData=null;
    }

    static void projection(Matrix4f matrix) {
        if (!enabled) return;
        proj.set(matrix);
    }

    static void draw(LevelRenderState state,RenderTarget target) {
        if (!enabled) {
            if (projBuf!=null) close();
            return;
        }
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) {
            lastTarget=null;
            appear=0f;
            hasSmoothPos=false;
            return;
        }
        long now=System.nanoTime();
        float dt=lastTime==0?0f:Math.clamp((now-lastTime)*1e-9f,0f,.1f);
        lastTime=now;
        animTime+=dt*(values[0]*0.01);

        Entity picked=pickTarget(mc);
        boolean activeTarget=picked!=null && picked.isAlive() && !picked.isRemoved();
        if (activeTarget) {
            if (lastTarget!=picked) {
                if (!hasSmoothPos || lastTarget==null) {
                    appear=Math.max(appear,0.05f);
                }
                lastTarget=picked;
            }
            appear=Math.min(1f,appear+dt*6.5f);
        } else {
            appear=Math.max(0f,appear-dt*5.0f);
            if (appear<=0.005f || lastTarget==null || lastTarget.isRemoved()) {
                lastTarget=null;
                appear=0f;
                hasSmoothPos=false;
                return;
            }
        }
        Entity entity=lastTarget;
        var colorView=target.getColorTextureView();
        var depthView=target.getDepthTextureView();
        if (colorView==null || depthView==null) return;
        var compiled=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (compiled==null) return;

        var device=RenderSystem.getDevice();
        if (projBuf==null) {
            projBuf=device.createBuffer(()->"Nova TargetESP proj",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,64);
            dataBuf=device.createBuffer(()->"Nova TargetESP data",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,DATA_BYTES);
        }

        var view=RenderSystem.getModelViewMatrixCopy();
        clip.set(proj).mul(view);
        // Extract camera right/up from view matrix rows
        rightVec.set(view.m00(),view.m10(),view.m20());
        upVec.set(view.m01(),view.m11(),view.m21());

        var eye=state.cameraRenderState.pos;
        float partial=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var pos=entity.getPosition(partial);
        float targetH=Math.max(0.9f,entity.getBbHeight());
        float targetRad=Math.max(0.55f,entity.getBbWidth()*0.82f);
        if (!hasSmoothPos) {
            smoothX=pos.x; smoothY=pos.y; smoothZ=pos.z;
            smoothH=targetH; smoothRad=targetRad;
            hasSmoothPos=true;
        } else {
            double dx=pos.x-smoothX, dy=pos.y-smoothY, dz=pos.z-smoothZ;
            if (dx*dx+dy*dy+dz*dz>64.0) {
                smoothX=pos.x; smoothY=pos.y; smoothZ=pos.z;
            } else {
                double follow=1.0-Math.exp(-dt*20.0);
                smoothX+=dx*follow; smoothY+=dy*follow; smoothZ+=dz*follow;
            }
            float f=(float)(1.0-Math.exp(-dt*14.0));
            smoothH+=(targetH-smoothH)*f;
            smoothRad+=(targetRad-smoothRad)*f;
        }

        float targetHurt=entity instanceof LivingEntity living?Math.clamp(living.hurtTime/10f,0f,1f):0f;
        if (targetHurt>hurtFlash) hurtFlash=targetHurt;
        else hurtFlash=Math.max(0f,hurtFlash-dt*3.2f);

        float rx=(float)(smoothX-eye.x), ry=(float)(smoothY-eye.y), rz=(float)(smoothZ-eye.z);
        float easedAppear=appear*appear*(3f-2f*appear);
        float sqSpin=squareAngle(animTime,hurtFlash);

        boolean rainbow=custom==-2;
        int rgb=custom>=0?custom:HudSettings.style().visibleAccent();

        projBytes.clear();
        clip.get(projBytes);
        projBytes.position(0).limit(64);

        dataBytes.clear();
        dataBytes.putFloat(rx).putFloat(ry).putFloat(rz).putFloat(smoothH);
        dataBytes.putFloat(rightVec.x).putFloat(rightVec.y).putFloat(rightVec.z).putFloat(smoothRad);
        dataBytes.putFloat(upVec.x).putFloat(upVec.y).putFloat(upVec.z).putFloat((float)(animTime%628.3185));
        dataBytes.putFloat((rgb>>16&255)/255f).putFloat((rgb>>8&255)/255f).putFloat((rgb&255)/255f).putFloat(values[2]*0.01f);
        dataBytes.putFloat(mode).putFloat(values[1]*0.01f).putFloat(values[3]*0.01f).putFloat(rainbow?1f:0f);
        dataBytes.putFloat(easedAppear).putFloat(hurtFlash).putFloat(sqSpin).putFloat(0f);
        dataBytes.flip();

        var encoder=device.createCommandEncoder();
        encoder.writeToBuffer(projBuf.slice(0,64),projBytes);
        encoder.writeToBuffer(dataBuf.slice(0,DATA_BYTES),dataBytes);

        try (var pass=encoder.createRenderPass(()->"Nova TargetESP",colorView,Optional.empty(),depthView,OptionalDouble.empty())) {
            pass.setPipeline(compiled);
            pass.setUniform("Projection",projBuf.slice(0,64));
            pass.setUniform("TargetEspData",dataBuf.slice(0,DATA_BYTES));
            pass.draw(DRAW_VERTS,1,0,0);
        }
    }

    private static Entity pickTarget(Minecraft mc) {
        Player pinned=EnemyTracker.pinned(mc);
        if (pinned!=null) return pinned;
        if (targetMode==0) return null;
        if (mc.hitResult instanceof EntityHitResult hit) {
            Entity e=hit.getEntity();
            if (e!=mc.player && e.isAlive()) {
                if (targetMode==2 && e instanceof LivingEntity) return e;
                if (e instanceof Player) return e;
            }
        }
        return null;
    }

    static void close() {
        if (projBuf!=null) projBuf.close();
        if (dataBuf!=null) dataBuf.close();
        projBuf=dataBuf=null;
        lastTarget=null;
        appear=hurtFlash=0f;
        hasSmoothPos=false;
        lastTime=0;
    }

    static int hit(double x,double y) {
        for (int i=0;i<MODES.length;i++) {
            if (Math.abs(x-modeX(i))<112 && Math.abs(y-modeY(i))<124) return MODE+i;
        }
        if (Math.abs(y-TARGET_Y)<=34) {
            for (int i=0;i<TARGETS.length;i++) if (Math.abs(x-targetX(i))<=112) return TARGET+i;
        }
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=256) return TrackerDialog.ACCENT;
            if (x>=268 && x<=492) return TrackerDialog.COLOR;
            if (x>=504 && x<=728) return TrackerDialog.STOP;
        }
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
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
        return set(i,values[i]+delta*5);
    }

    static void reset() {
        mode=0;
        targetMode=1;
        custom=-1;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("targetEsp","false"));
        mode=read(p,"targetEsp.mode",0,0,MODES.length-1);
        targetMode=read(p,"targetEsp.target",1,0,TARGETS.length-1);
        custom=read(p,"targetEsp.custom",-1,-2,0xffffff);
        for (int i=0;i<LABELS.length;i++) values[i]=read(p,"targetEsp.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("targetEsp",Boolean.toString(enabled));
        p.setProperty("targetEsp.mode",Integer.toString(mode));
        p.setProperty("targetEsp.target",Integer.toString(targetMode));
        p.setProperty("targetEsp.custom",Integer.toString(custom));
        for (int i=0;i<LABELS.length;i++) p.setProperty("targetEsp.p"+i,Integer.toString(values[i]));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
