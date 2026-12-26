package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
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
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

/** Draws the capes. Cloth moves them, or a stiff board as in the game, and the shader paints the artwork. */
public final class CapeRenderer {
    // Matches cape.vsh: 1728 outer + 1728 inner + 36 left + 36 right + 48 top + 48 bottom = 3624 quads.
    private static final int NX=49,NY=37,INDICES=3624*6;
    private static final int LOGO_SIZE=256;

    public static final RenderPipeline PIPELINE=pipeline("",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Fog",UniformType.UNIFORM_BUFFER)
            .withUniform("Cloth",UniformType.UNIFORM_BUFFER)
            .withUniform("Logo",UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER).build()).build();
    public static final RenderPipeline PREVIEW=pipeline("_preview",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Cloth",UniformType.UNIFORM_BUFFER)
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

    /** The own cape in the world, the one on the model of the Studio, and those in the settings. */
    private static final Wearer self=new Wearer(), shown=new Wearer();
    private static Gallery gallery;

    /** Which corners belong to which triangle. Neighbours share theirs, so every point of the cloth is computed only once. */
    private static GpuBuffer mesh;
    /** Outside of a render pass. */
    private static void mesh() {
        if (mesh!=null) return;
        var out=MemoryUtil.memAlloc(INDICES*2);
        try {
            for (int side=0;side<2;side++) {
                int from=side*NX*NY;
                // In narrow bands from top to bottom, so that the graphics card still remembers the corners of the last row.
                for (int band=0;band<NX-1;band+=8) for (int r=0;r<NY-1;r++) for (int c=band;c<band+8;c++) {
                    int at=from+r*NX+c;
                    quad(out,at,at+1,at+NX+1,at+NX);
                }
            }
            int at=2*NX*NY;
            for (int r=0;r<NY-1;r++) quad(out,at+2*r,at+2*r+1,at+2*r+3,at+2*r+2);
            at+=2*NY;
            for (int r=0;r<NY-1;r++) quad(out,at+2*r+1,at+2*r,at+2*r+2,at+2*r+3);
            at+=2*NY;
            for (int c=0;c<NX-1;c++) quad(out,at+2*c,at+2*c+2,at+2*c+3,at+2*c+1);
            at+=2*NX;
            for (int c=0;c<NX-1;c++) quad(out,at+2*c+1,at+2*c+3,at+2*c+2,at+2*c);
            mesh=RenderSystem.getDevice().createBuffer(()->"Nova cape mesh",GpuBuffer.USAGE_INDEX,out.flip());
        } finally { MemoryUtil.memFree(out); }
    }
    private static void quad(ByteBuffer out,int a,int b,int c,int d) {
        out.putShort((short)a).putShort((short)b).putShort((short)c).putShort((short)c).putShort((short)d).putShort((short)a);
    }
    private static void triangles(RenderPass pass) {
        pass.setIndexBuffer(mesh,IndexType.SHORT);
        pass.drawIndexed(INDICES,1,0,0,0);
    }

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
        self.close();
        rest();
        if (logoLoading!=null) logoLoading.thenAcceptAsync(NativeImage::close,Workers.POOL);
        logoLoading=null;
        if (logoView!=null) logoView.close();
        if (logoTexture!=null) logoTexture.close();
        logoView=null;
        logoTexture=null;
        if (mesh!=null) mesh.close();
        mesh=null;
    }

    /** Called once per world frame before entities are rendered. */
    static void prepare(LevelRenderState state) {
        if (!Capes.enabled) {
            self.hide();
            return;
        }
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if (camera.isFirstPerson || !state.playerRenderState.hasPlayer || player==null || player.isSpectator
                || player.isInvisible || camera.entityRenderState.doesMobEffectBlockSky) self.hide();
        else self.prepare(state,Outfit.Cape.own());
    }

    /** Captures local player torso transform, vanilla cape angles, and steps cloth physics. */
    static void capture(LivingEntityRenderState state,EntityModel<?> model,PoseStack poses) {
        if (self.look==null || !(state instanceof AvatarRenderState player) || !(model instanceof HumanoidModel<?> human)) return;
        var own=Minecraft.getInstance().player;
        if (own==null || player.id!=own.getId() || player.isInvisible) return;
        if (!player.chestEquipment.has(DataComponents.GLIDER)) self.pose(player,human,WingRenderer.back(player,human,poses,self.body));
    }

    /** Drawn with opaque world elements so translucent auras/water blend cleanly over it. */
    static void draw(RenderPass pass) { self.world(pass); }

    /** Once per frame of the Studio, before anything is drawn: how the model moves, see Wearer.walk. */
    static void tick(double seconds,double turn,double hop,double ahead,double aside,StudioRenderer.Pose limbs) {
        shown.walk(seconds,Outfit.Cape.own(),turn,hop,ahead,aside,limbs.lean,limbs.rightLeg,limbs.leftLeg);
    }
    /** Draws the cape on the 3D player model in Studio. */
    static void preview(RenderPass pass,Matrix4f camera,Vector3f offset) { shown.show(pass,Outfit.Cape.own(),camera,offset); }

    static Gallery gallery() {
        if (gallery==null) gallery=new Gallery();
        return gallery;
    }
    /** Nobody looks at a preview any more. */
    static void rest() {
        shown.close();
        if (gallery!=null) gallery.close();
        gallery=null;
    }

    /**
     * The capes in the tiles of the settings. Every tile shows another style with the colors of now. Their cloth moves in the background and
     * is seen in the next frame, so the main thread only copies it.
     */
    static final class Gallery {
        private static final int COUNT=Capes.STYLES.length;
        private final Wearer[] wearers=new Wearer[COUNT];
        private final int stride;
        private final GpuBuffer points;
        /** The background owns the cloths and this copy of them while it works. */
        private final Cloth[] cloths=new Cloth[COUNT];
        private final ByteBuffer bytes;
        private CompletableFuture<Void> work;
        private double passed;
        private boolean hangs;

        private Gallery() {
            for (int i=0;i<COUNT;i++) {
                wearers[i]=new Wearer();
                cloths[i]=new Cloth();
            }
            stride=aligned(Cloth.BYTES);
            points=RenderSystem.getDevice().createBuffer(()->"Nova cape gallery",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,stride*COUNT);
            bytes=BufferUtils.createByteBuffer(stride*COUNT);
        }
        /** Outside of a pass. Every cape flies as fast as its tile says. False while there is nothing to draw yet. */
        boolean prepare(double seconds,float[] run) {
            mesh();
            for (int i=0;i<COUNT;i++) wearers[i].wear(seconds,Outfit.Cape.own(i));
            passed=Math.min(passed+seconds,.1);
            if (work==null || work.isDone()) {
                if (work!=null) {
                    // An error in it would otherwise stay unseen.
                    work.join();
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(points.slice(),bytes.clear());
                    hangs=true;
                }
                double time=passed;
                passed=0;
                var speed=run.clone();
                var capes=new Outfit.Cape[COUNT];
                var beats=new double[COUNT];
                for (int i=0;i<COUNT;i++) {
                    capes[i]=wearers[i].look;
                    beats[i]=wearers[i].animTime;
                }
                work=CompletableFuture.runAsync(()->{
                    var body=new Matrix4f();
                    for (int i=0;i<COUNT;i++) {
                        blow(cloths[i],body,time,capes[i],beats[i],0,0,.25+4.6*speed[i],0,0,0,0);
                        cloths[i].put(bytes.position(i*stride));
                    }
                },Workers.ART);
            }
            return logoReady() && hangs;
        }
        /** What the shader has to know about a tile. It stays the same object, and its values are read when it is written. */
        DynamicGpuData.Transform place(Matrix4f camera,Vector3f offset,int style) {
            wearers[style].stand(camera,offset);
            return wearers[style].transform;
        }
        void begin(RenderPass pass) { pass.setPipeline(RenderSystem.getCompiledPipeline(PREVIEW)); }
        void draw(RenderPass pass,GpuBufferSlice transform,int style) {
            wearers[style].picture(pass);
            pass.setUniform("Cloth",points.slice(style*stride,Cloth.BYTES));
            pass.setUniform("DynamicTransforms",transform);
            triangles(pass);
        }
        private void close() { points.close(); }
    }
    /** So many bytes that the next block in the same buffer may begin after them. */
    static int aligned(int size) {
        int step=Math.max(16,RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment());
        return (size+step-1)/step*step;
    }
    /** Moves the cape of a model in a menu, see Wearer.walk. */
    private static void blow(Cloth cloth,Matrix4f body,double seconds,Outfit.Cape cape,double time,double turn,double hop,double ahead,double aside,float lean,float right,float left) {
        if (!cape.physics()) {
            // The game leans its cape back while somebody walks, and lets it swing a little.
            double pace=Math.min(1,Math.abs(ahead)/4.3),beat=Math.sin(time*3.2);
            cloth.board((float)Math.toRadians(6+pace*28+Math.abs(beat)*pace*4),(float)Math.toRadians(pace*4*beat),cape,0);
            return;
        }
        var air=cloth.air;
        air.calm();
        double s=Math.sin(turn),c=Math.cos(turn);
        air.x=(float)-(ahead*s+aside*c);
        air.z=(float)-(ahead*c-aside*s);
        air.leg(0,12,0,-right-lean);
        air.leg(1,12,0,-left-lean);
        air.floor=.02;
        body.identity().translate(0,(float)hop,0).rotateY((float)turn).translate(0,.75f,0).rotateX(lean).translate(0,-.75f,0).scale(-1/16f,1/16f,-1/16f);
        cloth.move(body,0,0,0,seconds,cape,0);
    }

    /** The cape of one player with its own cloth. */
    static final class Wearer {
        private final Matrix4f body=new Matrix4f(), view=new Matrix4f(), params=new Matrix4f();
        private final Vector4f motion=new Vector4f();
        private final Vector3f extra=new Vector3f();
        private final DynamicGpuData.Transform transform=new DynamicGpuData.Transform(view,motion,extra,params);
        private final Cloth cloth=new Cloth();
        /** Null while there is nothing to draw. */
        private Outfit.Cape look;
        /** The picture on it, while there is one and it is here. */
        private CapeArt.Art art;

        private boolean waits, posed, hurt;
        private int light;
        private double eyeX, eyeY, eyeZ;
        private float storm;
        private long lastNano;
        private double animTime, hue;

        void hide() {
            look=null;
            art=null;
            waits=posed=false;
            cloth.drop();
        }
        void close() {
            hide();
            cloth.close();
        }
        void prepare(LevelRenderState state,Outfit.Cape cape) {
            posed=false;
            mesh();
            look=logoReady()?cape:null;
            art=CapeArt.of(cape.art());
            waits=look!=null;
            var eye=state.cameraRenderState.pos;
            eyeX=eye.x;
            eyeY=eye.y;
            eyeZ=eye.z;
            var level=Minecraft.getInstance().level;
            storm=level==null?0:.7f*level.getRainLevel(1)+.6f*level.getThunderLevel(1);
        }
        private double pass() {
            long now=System.nanoTime();
            double dt=Math.clamp((now-lastNano)*1e-9,0.,1.);
            lastNano=now;
            // Whoever comes back after a while has a cape that hangs quietly.
            if (dt>.5) cloth.drop();
            flow(dt);
            return dt;
        }
        private void flow(double dt) {
            animTime+=Math.min(dt,.1);
            hue=(hue+dt*0.11)%1.0;
        }
        /** The model of this player is drawn right now, and this is its back. Only once in a frame: the inventory shows it again. */
        void pose(AvatarRenderState player,HumanoidModel<?> human,Matrix4f back) {
            if (!waits) return;
            waits=false;
            body.set(back);
            float shift=player.chestEquipment.isEmpty()?0f:0.8f;
            light=player.lightCoords;
            hurt=player.hasRedOverlay;
            double dt=pass();
            if (!look.physics()) {
                // Exact official Minecraft PlayerCapeModel.setupAnim angles.
                cloth.board((float)Math.toRadians(6.0f+player.capeLean*0.5f+player.capeFlap),(float)Math.toRadians(player.capeLean2*0.5f),look,shift);
            } else {
                var air=cloth.air;
                air.calm();
                air.gusts=1+storm;
                air.water=player.isInWater;
                leg(0,human,human.rightLeg);
                leg(1,human,human.leftLeg);
                air.floor=player.isPassenger?eyeY+body.m11()*11.5+body.m31():player.y+.03;
                cloth.move(body,eyeX,eyeY,eyeZ,dt,look,shift);
            }
            cloth.upload();
            posed=true;
        }
        /** The joint of a leg as the back sees it, which may lean. */
        private void leg(int side,HumanoidModel<?> human,net.minecraft.client.model.geom.ModelPart leg) {
            float c=(float)Math.cos(human.body.xRot),s=(float)Math.sin(human.body.xRot),y=leg.y-human.body.y,z=leg.z-human.body.z;
            cloth.air.leg(side,Cloth.TOP-(c*y+s*z),c*z-s*y,leg.xRot-human.body.xRot);
        }

        void world(RenderPass pass) {
            waits=false;
            if (!posed || logoView==null || mesh==null) return;
            posed=false;
            view.set(RenderSystem.getModelViewMatrixCopy()).mul(body);
            packSettings(light);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            picture(pass);
            pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),linear);
            pass.setUniform("Cloth",cloth.slice());
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,motion,extra,params));
            triangles(pass);
        }

        /**
         * One frame of a model in a menu, outside of the pass. It stays in its place, so its way ahead and to its left, in blocks per second,
         * is a wind from the other side. The turn and the height are real. A positive angle leads a leg ahead.
         */
        void walk(double seconds,Outfit.Cape cape,double turn,double hop,double ahead,double aside,float lean,float right,float left) {
            mesh();
            double dt=Math.clamp(seconds,0.,.1);
            wear(dt,cape);
            blow(cloth,body,dt,cape,animTime,turn,hop,ahead,aside,lean,right,left);
            cloth.upload();
        }
        private void wear(double dt,Outfit.Cape cape) {
            look=cape;
            art=CapeArt.of(cape.art());
            flow(dt);
        }
        private void stand(Matrix4f camera,Vector3f offset) {
            view.set(camera).translate(offset).scale(-1/16f,1/16f,-1/16f);
            packSettings(0);
        }
        /** On a model in a menu, as often as there are mirrors. */
        void show(RenderPass pass,Outfit.Cape cape,Matrix4f camera,Vector3f offset) {
            var points=cloth.slice();
            if (logoView==null || points==null || mesh==null) return;
            look=cape;
            stand(camera,offset);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PREVIEW));
            picture(pass);
            pass.setUniform("Cloth",points);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,motion,extra,params));
            triangles(pass);
        }
        private void picture(RenderPass pass) {
            boolean own=art!=null && art.view!=null;
            pass.setUniform("Logo",own?art.view:logoView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR,own));
        }
        private void packSettings(int lightCoords) {
            int b=look.base(), p=look.main(), h=look.bright();
            // The stiff cape of the game has no folds.
            boolean own=art!=null && art.view!=null;
            motion.set(look.physics()?look.size()*.01f:0f,own?art.frame():-1f,own?art.cols:1f,own?art.rows:1f);
            int block=lightCoords&255, sky=lightCoords>>>16&255;
            float packed=Math.round(Math.clamp(block,0,255)*16)*4096f+Math.round(Math.clamp(sky,0,255)*16);
            params.set(
                    (b>>16&255)/255f,(b>>8&255)/255f,(b&255)/255f,(float)look.style(),
                    (p>>16&255)/255f,(p>>8&255)/255f,(p&255)/255f,look.glow()*0.01f,
                    (h>>16&255)/255f,(h>>8&255)/255f,(h&255)/255f,look.rainbow()?(float)hue:-1f,
                    look.shine()*0.01f,hurt?1f:0f,packed,(float)animTime
            );
        }
    }
}