package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static nova.visuals.Capes.Param.*;

/** Custom animated cape renderer using GPU ribbon deformation, exact vanilla mode, and the Nova logo mask. */
public final class CapeRenderer {
    // Matches cape.vsh: 56 outer + 56 inner + 14 left + 14 right + 4 top + 4 bottom = 148 quads.
    static final int INDICES=148*6;
    private static final int LOGO_SIZE=256;

    public static final RenderPipeline PIPELINE=pipeline("",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Fog",UniformType.UNIFORM_BUFFER)
            .withUniform("Logo",UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER).build()).build();
    public static final RenderPipeline PREVIEW=pipeline("_preview",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Logo",UniformType.COMBINED_IMAGE_SAMPLER).build()).withShaderDefine("SHOWCASE").build();

    private static RenderPipeline.Builder pipeline(String suffix,BindGroupLayout layout) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/cape");
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/cape"+suffix))
                .withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(layout)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false);
    }

    // Crisp logo mask (R) + soft radial halo glow (G), built once off the main thread.
    private static CompletableFuture<NativeImage> logoLoading;
    private static GpuTexture logoTexture;
    private static GpuTextureView logoView;

    private static final Matrix4f body=new Matrix4f(), view=new Matrix4f(), params=new Matrix4f();
    private static final Vector4f motion=new Vector4f();
    private static final Vector3f extra=new Vector3f();

    // Damped spring state for Physics mode + captured vanilla angles for Vanilla mode.
    private static boolean wanted, posed, hurt, init;
    private static int light;
    private static float shift;
    private static double lastX, lastY, lastZ, lastYaw;
    private static long lastNano;
    private static double animTime, hue;
    private static float lean=0.14f, leanVel, lag, sway, swayVel, twist, twistVel;
    private static float vanillaLean, vanillaSway;
    private static float previewTime, previewHue;

    private CapeRenderer() {}

    private static NativeImage buildLogo() {
        BufferedImage sharp=new BufferedImage(LOGO_SIZE,LOGO_SIZE,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=sharp.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        NovaMark.fill(g,LOGO_SIZE*0.5,LOGO_SIZE*0.5,LOGO_SIZE*0.80,Color.WHITE);
        g.dispose();

        // Simple multi-ring blurred glow generated from the sharp mask (cheap one-time background pass).
        int[] sharpPx=new int[LOGO_SIZE*LOGO_SIZE];
        sharp.getRGB(0,0,LOGO_SIZE,LOGO_SIZE,sharpPx,0,LOGO_SIZE);
        float[] a=new float[LOGO_SIZE*LOGO_SIZE];
        float[] tmp=new float[LOGO_SIZE*LOGO_SIZE];
        float[] glow=new float[LOGO_SIZE*LOGO_SIZE];
        for (int i=0;i<sharpPx.length;i++) a[i]=((sharpPx[i]>>>24)&255)/255f;

        // 3 separable box blur passes for a smooth Gaussian-like halo.
        boxBlur(a,tmp,glow,LOGO_SIZE,6);
        boxBlur(glow,tmp,glow,LOGO_SIZE,8);
        boxBlur(glow,tmp,glow,LOGO_SIZE,10);

        NativeImage out=new NativeImage(NativeImage.Format.RGBA,LOGO_SIZE,LOGO_SIZE,false);
        for (int y=0;y<LOGO_SIZE;y++) {
            for (int x=0;x<LOGO_SIZE;x++) {
                int idx=y*LOGO_SIZE+x;
                int r=Math.clamp(Math.round(a[idx]*255f),0,255);
                int gg=Math.clamp(Math.round(glow[idx]*340f),0,255);
                // ABGR in NativeImage setPixelABGR
                int abgr=(255<<24)|(0<<16)|(gg<<8)|r;
                out.setPixelABGR(x,y,abgr);
            }
        }
        return out;
    }

    private static void boxBlur(float[] src,float[] tmp,float[] dst,int size,int radius) {
        float inv=1f/(radius*2+1);
        for (int y=0;y<size;y++) {
            int row=y*size;
            for (int x=0;x<size;x++) {
                float sum=0f;
                for (int k=-radius;k<=radius;k++) sum+=src[row+Math.clamp(x+k,0,size-1)];
                tmp[row+x]=sum*inv;
            }
        }
        for (int x=0;x<size;x++) {
            for (int y=0;y<size;y++) {
                float sum=0f;
                for (int k=-radius;k<=radius;k++) sum+=tmp[Math.clamp(y+k,0,size-1)*size+x];
                dst[y*size+x]=sum*inv;
            }
        }
    }

    static boolean logoReady() {
        if (logoView!=null) return true;
        if (logoLoading==null) logoLoading=CompletableFuture.supplyAsync(CapeRenderer::buildLogo,Workers.POOL);
        if (!logoLoading.isDone() || logoLoading.isCompletedExceptionally()) return false;
        var device=RenderSystem.getDevice();
        try (var image=logoLoading.join()) {
            logoLoading=null;
            logoTexture=device.createTexture("Nova cape logo",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM,image.getWidth(),image.getHeight(),1,1);
            device.createCommandEncoder().writeToTexture(logoTexture,image);
            logoView=device.createTextureView(logoTexture);
        }
        return true;
    }

    static void close() {
        wanted=posed=init=false;
        lastNano=0;
        if (logoLoading!=null) logoLoading.thenAcceptAsync(NativeImage::close,Workers.POOL);
        logoLoading=null;
        if (logoView!=null) logoView.close();
        if (logoTexture!=null) logoTexture.close();
        logoView=null;
        logoTexture=null;
    }

    /** Called once per world frame before entities are rendered. */
    static void prepare(LevelRenderState state) {
        wanted=posed=false;
        if (!Capes.enabled) {
            init=false;
            return;
        }
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if (camera.isFirstPerson || !state.playerRenderState.hasPlayer || player==null || player.isSpectator
                || player.isInvisible || camera.entityRenderState.doesMobEffectBlockSky) {
            init=false;
            return;
        }
        EffectQuads.prepare(INDICES);
        wanted=logoReady();
    }

    /** Captures local player torso transform, vanilla cape angles, and steps cloth physics. */
    @SuppressWarnings({"unchecked","rawtypes"})
    static void capture(LivingEntityRenderState state,EntityModel model,PoseStack poses) {
        if (!wanted || !(state instanceof AvatarRenderState player) || !(model instanceof HumanoidModel<?> human)) return;
        var self=Minecraft.getInstance().player;
        if (self==null || player.id!=self.getId() || player.isInvisible) return;
        var chest=player.chestEquipment;
        if (chest.has(DataComponents.GLIDER)) return;

        model.setupAnim(state);
        poses.pushPose();
        model.root().translateAndRotate(poses);
        human.body.translateAndRotate(poses);
        body.set(poses.last().pose()).scale(1/16f).translate(0,24,0).scale(-1,-1,1);
        poses.popPose();
        shift=chest.isEmpty()?0f:0.8f;
        light=player.lightCoords;
        hurt=player.hasRedOverlay;

        // Exact official Minecraft PlayerCapeModel.setupAnim angles.
        vanillaLean=(float)Math.toRadians(6.0f+player.capeLean*0.5f+player.capeFlap);
        vanillaSway=(float)Math.toRadians(player.capeLean2*0.5f);

        stepPhysics(player);
        posed=true;
    }

    private static void stepPhysics(AvatarRenderState player) {
        long now=System.nanoTime();
        if (!Capes.physics) {
            lastX=player.x;
            lastY=player.y;
            lastZ=player.z;
            lastYaw=player.bodyRot;
            lastNano=now;
            lean=vanillaLean;
            sway=vanillaSway;
            leanVel=lag=swayVel=twist=twistVel=0f;
            init=true;
            return;
        }
        if (!init || now-lastNano>500_000_000L) {
            init=true;
            lastX=player.x;
            lastY=player.y;
            lastZ=player.z;
            lastYaw=player.bodyRot;
            lastNano=now;
            lean=0.14f;
            leanVel=lag=sway=swayVel=twist=twistVel=0f;
            return;
        }
        float dt=Math.clamp((now-lastNano)*1e-9f,0.0005f,0.05f);
        lastNano=now;
        animTime+=dt;
        hue=(hue+dt*0.11)%1.0;

        double dx=player.x-lastX, dy=player.y-lastY, dz=player.z-lastZ;
        double dYaw=player.bodyRot-lastYaw;
        while (dYaw>=180.0) dYaw-=360.0;
        while (dYaw<-180.0) dYaw+=360.0;
        lastX=player.x;
        lastY=player.y;
        lastZ=player.z;
        lastYaw=player.bodyRot;

        if (dx*dx+dy*dy+dz*dz>16.0) {
            lean=0.14f;
            leanVel=lag=sway=swayVel=twist=twistVel=0f;
            return;
        }

        float rad=(float)Math.toRadians(player.bodyRot);
        float fwdX=-(float)Math.sin(rad), fwdZ=(float)Math.cos(rad);
        float rightX=(float)Math.cos(rad), rightZ=(float)Math.sin(rad);

        float pull=INERTIA.value*0.01f;
        float speedFwd=(float)(dx*fwdX+dz*fwdZ)/dt;
        float speedSide=(float)(dx*rightX+dz*rightZ)/dt;
        float speedY=(float)dy/dt;

        float windBase=0.06f+WIND.value*0.0012f;
        float targetLean=windBase
                +Math.clamp(speedFwd*0.11f*pull,-0.12f,0.92f)
                +Math.clamp(-speedY*0.045f*pull,-0.08f,0.48f)
                +(player.isCrouching?0.24f:0f)
                +(shift>0f?0.06f:0f);
        targetLean=Math.clamp(targetLean,0.05f,1.28f);

        float targetSway=Math.clamp((-speedSide*0.12f-(float)dYaw*0.012f)*pull,-1.4f,1.4f);
        float targetTwist=Math.clamp(-(float)dYaw*0.025f*pull,-0.55f,0.55f);

        float kLean=32f, cLean=7.2f;
        float kSway=26f, cSway=6.5f;
        float kTwist=28f, cTwist=7.0f;

        leanVel+=((targetLean-lean)*kLean-leanVel*cLean)*dt;
        lean+=leanVel*dt;
        lag+=(-leanVel*0.16f-lag)*Math.min(1f,dt*9f);

        swayVel+=((targetSway-sway)*kSway-swayVel*cSway)*dt;
        sway+=swayVel*dt;

        twistVel+=((targetTwist-twist)*kTwist-twistVel*cTwist)*dt;
        twist+=twistVel*dt;
    }

    /** Drawn with opaque world elements so translucent auras/water blend cleanly over it. */
    static void draw(RenderPass pass) {
        if (!posed || logoView==null) return;
        posed=false;
        view.set(RenderSystem.getModelViewMatrixCopy()).mul(body);
        if (shift>0f) view.translate(0f,0f,shift);
        float l=Capes.physics?lean:vanillaLean;
        float s=Capes.physics?sway:vanillaSway;
        packSettings(Capes.style,l,Capes.physics?lag:0f,s,Capes.physics?twist:0f,animTime,hue,hurt,light);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        pass.setUniform("Logo",logoView,linear);
        pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),linear);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,motion,extra,params));
        EffectQuads.draw(pass,INDICES);
    }

    /** Called once per Studio frame to animate the preview cape. */
    static void tick(double seconds) {
        float dt=(float)Math.clamp(seconds,0.,0.05);
        previewTime+=dt;
        previewHue=(float)((previewHue+dt*0.11)%1.0);
    }

    /** Draws the cape on the 3D player model in Studio. */
    static void preview(RenderPass pass,Matrix4f camera,Vector3f offset,double walkAmount) {
        if (logoView==null) return;
        view.set(camera).translate(offset).scale(-1/16f,1/16f,-1/16f);
        float pLean, pLag, pSway, pTwist;
        if (Capes.physics) {
            pLean=0.14f+WIND.value*0.0012f+(float)walkAmount*0.36f+0.05f*(float)Math.sin(previewTime*1.7f);
            pLag=0.06f*(float)Math.sin(previewTime*2.4f);
            pSway=0.10f*(float)Math.sin(previewTime*1.3f);
            pTwist=0.05f*(float)Math.cos(previewTime*1.9f);
        } else {
            // Vanilla preview: classic Minecraft lean during standing/walking.
            pLean=(float)Math.toRadians(6.0+walkAmount*28.0+Math.abs(Math.sin(previewTime*3.2))*walkAmount*4.0);
            pSway=(float)Math.toRadians(walkAmount*4.0*Math.sin(previewTime*3.2));
            pLag=pTwist=0f;
        }
        packSettings(Capes.style,pLean,pLag,pSway,pTwist,previewTime,previewHue,false,0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PREVIEW));
        pass.setUniform("Logo",logoView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,motion,extra,params));
        EffectQuads.draw(pass,INDICES);
    }

    private static void packSettings(int style,float lean,float lag,float sway,float twist,
                                     double time,double hue,boolean hurt,int lightCoords) {
        int b=Capes.shade(0), p=Capes.shade(1), h=Capes.shade(2);
        int block=lightCoords&255, sky=lightCoords>>>16&255;
        float packed=Math.round(Math.clamp(block,0,255)*16)*4096f+Math.round(Math.clamp(sky,0,255)*16);
        motion.set(lean,lag,sway,twist);
        // wind < 0 signals exact vanilla rigid PlayerCapeModel rotation in cape.vsh.
        float windOut=Capes.physics?WIND.value*0.01f:-1f;
        float flutterOut=Capes.physics?FLUTTER.value*0.01f:0f;
        extra.set(SIZE.value*0.01f,windOut,flutterOut);
        params.set(
                (b>>16&255)/255f,(b>>8&255)/255f,(b&255)/255f,(float)style,
                (p>>16&255)/255f,(p>>8&255)/255f,(p&255)/255f,GLOW.value*0.01f,
                (h>>16&255)/255f,(h>>8&255)/255f,(h&255)/255f,Capes.mode==Capes.RGB?(float)hue:-1f,
                SHINE.value*0.01f,hurt?1f:0f,packed,(float)time
        );
    }
}
