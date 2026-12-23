package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static nova.visuals.Wings.Param.*;

/** The wings on the back of this player: one draw. The shader moves them. */
public final class WingRenderer {
    /** Feathered wings are made in their shader. Demonic ones are a model with a skeleton. */
    private static final String[] SHADERS={"wings","demon"};
    private static final VertexFormat MODEL=VertexFormat.builder(0)
            .addAttribute("Position",GpuFormat.RGBA32_FLOAT)
            .addAttribute("UV0",GpuFormat.RGBA32_FLOAT)
            .addAttribute("Bones",GpuFormat.RGBA32_FLOAT)
            .addAttribute("Weights",GpuFormat.RGBA32_FLOAT)
            .addAttribute("Lean",GpuFormat.RGBA32_FLOAT).build();
    private static final int STRIDE=20*Float.BYTES;
    public static final RenderPipeline PIPELINE=world(Wings.FEATHERED),DEMON=world(Wings.DEMONIC);
    /** The settings window: no fog and no light of a world. */
    public static final RenderPipeline PREVIEW=stage(Wings.FEATHERED),DEMON_PREVIEW=stage(Wings.DEMONIC);
    private static RenderPipeline world(int style) {
        return pipeline(style,"",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Fog",UniformType.UNIFORM_BUFFER)
            .withUniform("Feathers",UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER).build()).build();
    }
    private static RenderPipeline stage(int style) {
        return pipeline(style,"_preview",BindGroupLayout.builder()
            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Feathers",UniformType.COMBINED_IMAGE_SAMPLER).build()).withShaderDefine("SHOWCASE").build();
    }
    private static RenderPipeline.Builder pipeline(int style,String suffix,BindGroupLayout layout) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/"+SHADERS[style]);
        var builder=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+SHADERS[style]+suffix))
            .withVertexShader(shader).withFragmentShader(shader)
            .withBindGroupLayout(layout)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false);
        return style==Wings.DEMONIC?builder.withVertexBinding(0,MODEL):builder;
    }

    static final int INDICES=12*6;
    /** One full beat at normal speed, in seconds. The heavy wings are slower. */
    private static final double[] BEAT={1.8,2.};
    private static final long KEEP=12_000_000_000L;

    /** What one style needs. Shared by the world and the settings window, and gone when neither has used it for a while. */
    private record Files(NativeImage image,ByteBuffer mesh) {}
    private static final class Look {
        CompletableFuture<Files> loading;
        GpuTexture texture;
        GpuTextureView view;
        GpuBuffer mesh;
        int vertices;
        long lastUse;
    }
    private static final Look[] looks={new Look(),new Look()};

    private static final Matrix4f body=new Matrix4f(),view=new Matrix4f(),params=new Matrix4f();
    private static final Vector4f motion=new Vector4f();
    private static final Vector3f extra=new Vector3f();
    private static double previous=Double.NaN,phase,hue,shownPhase,shownHue;
    private static boolean wanted,posed,hurt,glowing;
    private static int light,worn;
    private static float shift;
    /** Block and sky light at the body and next to the tips of both wings. It changes softly while the player moves. */
    private static final float[] lamps=new float[6];
    private static final Vector3f tip=new Vector3f(),origin=new Vector3f();
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private static boolean lampsKnown,lit;
    private static long lampTime;
    private static double eyeX,eyeY,eyeZ;
    private static final WingHalo halo=new WingHalo();
    private static final Matrix4f floor=new Matrix4f(),lampParams=new Matrix4f();
    private static final Vector4f lampColor=new Vector4f();
    private static float ambient=-1;

    private WingRenderer() {}

    private static InputStream open(String file) throws IOException {
        var in=WingRenderer.class.getResourceAsStream("/assets/nova_visuals/wings/"+file);
        if(in==null) throw new FileNotFoundException(file);
        return in;
    }
    private static Files read(int style) {
        boolean demonic=style==Wings.DEMONIC;
        try(var in=open(demonic?"demon.png":"feathers.png")) {
            ByteBuffer mesh=null;
            if(demonic) try(var model=open("demon.mesh")) {
                byte[] bytes=model.readAllBytes();
                mesh=ByteBuffer.allocateDirect(bytes.length).put(bytes).flip();
            }
            return new Files(NativeImage.read(in),mesh);
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
    /** Starts to read the files of the chosen wings in the background. */
    static void warmUp() { warmUp(Wings.style); }
    private static void warmUp(int style) {
        var look=looks[style];
        if(look.loading==null && look.view==null) look.loading=CompletableFuture.supplyAsync(()->read(style),Workers.POOL);
    }
    private static boolean ready(int style) {
        var look=looks[style];
        look.lastUse=System.nanoTime();
        if(look.view!=null) return true;
        warmUp(style);
        if(!look.loading.isDone() || look.loading.isCompletedExceptionally()) return false;
        var device=RenderSystem.getDevice();
        var files=look.loading.join();
        look.loading=null;
        try(var image=files.image) {
            look.texture=device.createTexture("Nova wings",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM,image.getWidth(),image.getHeight(),1,1);
            device.createCommandEncoder().writeToTexture(look.texture,image);
        }
        if(files.mesh!=null) {
            look.vertices=files.mesh.remaining()/STRIDE;
            look.mesh=device.createBuffer(()->"Nova wings",GpuBuffer.USAGE_VERTEX,files.mesh);
        }
        look.view=device.createTextureView(look.texture);
        return true;
    }
    static void close() {
        wanted=posed=glowing=false;
        dark();
        previous=Double.NaN;
        for(var look:looks) close(look);
    }
    private static void close(Look look) {
        if(look.loading!=null) look.loading.thenAcceptAsync(files->files.image.close(),Workers.POOL);
        look.loading=null;
        if(look.mesh!=null) look.mesh.close();
        look.mesh=null;
        if(look.view==null) return;
        look.view.close();
        look.texture.close();
        look.view=null;
        look.texture=null;
    }
    /** Gives back what only the glow needs. */
    private static void dark() {
        halo.close();
        ambient=-1;
        if(lit) ConstellationLight.close();
        lit=false;
    }
    /** Nothing stays in memory for wings that are not worn. */
    static void trim() {
        if(!Wings.enabled || GLOW.value==0) dark();
        for(int i=0;i<looks.length;i++) {
            var look=looks[i];
            if((look.view!=null || look.loading!=null) && !(Wings.enabled && Wings.style==i)
                    && System.nanoTime()-look.lastUse>KEEP) close(look);
        }
    }

    /** Before the entities of this frame are drawn. */
    static void prepare(LevelRenderState state) {
        wanted=posed=glowing=false;
        trim();
        if(!Wings.enabled) return;
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if(camera.isFirstPerson || !state.playerRenderState.hasPlayer || player==null || player.isSpectator
                || player.isInvisible || camera.entityRenderState.doesMobEffectBlockSky) {
            previous=Double.NaN;
            lampsKnown=false;
            ambient=-1;
            return;
        }
        eyeX=camera.pos.x;
        eyeY=camera.pos.y;
        eyeZ=camera.pos.z;
        double now=state.gameTime+(double)state.worldPartialTicks;
        if(Double.isFinite(previous)) {
            double seconds=Math.clamp(now-previous,0.,4.)*.05;
            phase=beat(phase,seconds,Wings.style);
            hue=turn(hue,seconds);
        }
        previous=now;
        EffectQuads.prepare(INDICES);
        wanted=ready(worn=Wings.style);
    }
    private static double beat(double phase,double seconds,int style) { return (phase+seconds*SPEED.value*.01/BEAT[style])%1.; }
    private static double turn(double hue,double seconds) { return (hue+seconds*.11)%1.; }

    /** Runs inside the drawing of a living entity. Remembers where the back of this player is. */
    @SuppressWarnings({"unchecked","rawtypes"})
    static void capture(LivingEntityRenderState state,EntityModel model,PoseStack poses) {
        if(!wanted || !(state instanceof AvatarRenderState player) || !(model instanceof HumanoidModel<?> human)) return;
        var self=Minecraft.getInstance().player;
        if(self==null || player.id!=self.getId() || player.isInvisible) return;
        var chest=player.chestEquipment;
        // An elytra takes the place of the wings.
        if(chest.has(DataComponents.GLIDER)) return;
        model.setupAnim(state);
        poses.pushPose();
        model.root().translateAndRotate(poses);
        human.body.translateAndRotate(poses);
        // From the pixels of a skin, with the feet at zero, to the model, which hangs from the neck.
        body.set(poses.last().pose()).scale(1/16f).translate(0,24,0).scale(-1,-1,1);
        poses.popPose();
        shift=chest.isEmpty()?0:.8f;
        light=player.lightCoords;
        hurt=player.hasRedOverlay;
        shade();
        posed=true;
    }
    /** A torch on one side lights that wing more. */
    private static void shade() {
        var level=Minecraft.getInstance().level;
        long now=System.nanoTime();
        float share=lampsKnown?1-(float)Math.exp(-Math.min(.1,(now-lampTime)*1e-9)*11):1;
        lampTime=now;
        lampsKnown=true;
        int block=light&255,sky=light>>>16&255;
        for(int i=0;i<3;i++) {
            int b=block,s=sky;
            if(i>0 && level!=null) {
                body.transformPosition(tip.set((i==1?17:-17)*SIZE.value*.01f,23,7));
                int here=LightCoordsUtil.getLightCoords(level,spot.set(eyeX+tip.x,eyeY+tip.y,eyeZ+tip.z));
                // Light never falls faster than this, only a tip inside of a wall is darker.
                b=Math.max(here&255,block-32);
                s=Math.max(here>>>16&255,sky-32);
            }
            lamps[2*i]+=(b-lamps[2*i])*share;
            lamps[2*i+1]+=(s-lamps[2*i+1])*share;
        }
    }
    private static float lamp(int i) {
        return Math.round(Math.clamp(lamps[2*i],0,255)*16)*4096f+Math.round(Math.clamp(lamps[2*i+1],0,255)*16);
    }

    /** With the opaque things of the world, so that water, clouds and auras blend over the wings. */
    static void draw(RenderPass pass) {
        if(!posed) return;
        posed=false;
        view.set(RenderSystem.getModelViewMatrixCopy()).mul(body);
        settings(worn,phase,hue,hurt,shift);
        pass.setPipeline(RenderSystem.getCompiledPipeline(worn==Wings.DEMONIC?DEMON:PIPELINE));
        pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        submit(pass,worn);
        glowing=GLOW.value>0;
    }
    /** After the surfaces of the world and before the clouds: the light of glowing wings around them and on the blocks. */
    static void glow(LevelRenderState state,RenderTarget target) {
        if(!glowing) return;
        glowing=false;
        if(target.getDepthTextureView()==null) return;
        halo.prepare(view,worn,SIZE.value*.01f,true);
        blocks(state,target);
        halo.draw(target);
    }
    private static void blocks(LevelRenderState state,RenderTarget target) {
        var level=Minecraft.getInstance().level;
        var player=state.playerRenderState.avatarRenderState;
        if(level==null || player==null) return;
        float bright=ConstellationRenderer.brightness(level,spot.set(player.x,player.y+.5,player.z),state);
        ambient=ambient<0?bright:ambient+(bright-ambient)*.04f;
        var device=RenderSystem.getDevice();
        ConstellationLight.capture(target);
        lit=true;
        floor.set(state.cameraRenderState.viewRotationMatrix)
                .m03(.12f+.88f*ambient).m13(device.getDeviceInfo().isZZeroToOne()?1:2);
        origin.set((float)(player.x-eyeX),(float)(player.y-eyeY),(float)(player.z-eyeZ));
        int a=Wings.lamp(worn,0,hue),b=Wings.lamp(worn,1,hue);
        lampColor.set((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,(float)phase);
        // Where the wings are: their middle, and the way to the tip of the right one.
        lampParams.zero().m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(7)
                .m10(1).m11(1.5f*GLOW.value*.01f*(1-.75f*ambient)).m13(0);
        body.transformPosition(tip.set(0,20,4)).sub(origin);
        lampParams.m20(tip.x).m21(tip.y).m22(tip.z);
        body.transformDirection(tip.set(1,0,0)).mul(16*SIZE.value*.01f);
        lampParams.m30(tip.x).m31(tip.y).m32(tip.z);
        try(var pass=device.createCommandEncoder().createRenderPass(()->"Nova wing light",target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PlayerAuras.LIGHTS));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(floor,lampColor,origin,lampParams));
            pass.draw(3,1,0,0);
        }
    }
    private static void settings(int style,double phase,double hue,boolean hurt,float shift) {
        boolean demonic=style==Wings.DEMONIC;
        int a=demonic?Wings.skin(0):Wings.feather(0),b=demonic?Wings.skin(2):Wings.feather(1);
        motion.set((float)phase,SWING.value*.01f,SIZE.value*.01f,shift);
        params.zero().m00((a>>16&255)/255f).m01((a>>8&255)/255f).m02((a&255)/255f)
              .m10((b>>16&255)/255f).m11((b>>8&255)/255f).m12((b&255)/255f)
              .m20(Wings.mode==Wings.RGB?(float)hue:-1).m21(GLOW.value*.01f).m22(hurt?1:0).m23(SHINE.value*.01f)
              .m30(lamp(0)).m31(lamp(1)).m33(lamp(2));
        if(demonic) {
            int middle=Wings.skin(1);
            extra.set((middle>>16&255)/255f,(middle>>8&255)/255f,(middle&255)/255f);
            params.m32(Wings.skin(3));
        }
    }
    private static void submit(RenderPass pass,int style) {
        var look=looks[style];
        pass.setUniform("Feathers",look.view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,motion,extra,params));
        if(look.mesh==null) EffectQuads.draw(pass,INDICES);
        else {
            pass.setVertexBuffer(0,look.mesh.slice());
            pass.draw(look.vertices,1,0,0);
        }
    }

    /** The highest point of the wings in the settings window, in blocks. */
    static float top() { return (20+(Wings.style==Wings.DEMONIC?16.6f:13.2f)*SIZE.value*.01f)/16f; }
    static boolean loaded(int style) { return looks[style].view!=null; }
    /** Before the pass of a preview: files go to the graphics card only outside of it. */
    static boolean preparePreview() { return preparePreview(Wings.style); }
    static boolean preparePreview(int style) {
        EffectQuads.prepare(INDICES);
        return ready(style);
    }
    /** Moves the wings of all previews on. */
    static void tick(double seconds,int style) {
        shownPhase=beat(shownPhase,seconds,style);
        shownHue=turn(shownHue,seconds);
    }
    /** The same wings on the model in the settings window, which looks towards positive z and stands at the offset. */
    static void preview(RenderPass pass,Matrix4f camera,Vector3f offset,int style) {
        if(looks[style].view==null) return;
        place(camera,offset,style);
        shape(pass,style);
    }
    private static void place(Matrix4f camera,Vector3f offset,int style) {
        view.set(camera).translate(offset).scale(-1/16f,1/16f,-1/16f);
        settings(style,shownPhase,shownHue,false,0);
    }
    /** The light around the wings of a preview. Outside of its pass, and then first inside of it. */
    static void previewHalo(WingHalo halo,Matrix4f camera,Vector3f offset,int style,boolean perspective) {
        if(GLOW.value==0) return;
        place(camera,offset,style);
        halo.prepare(view,style,SIZE.value*.01f,perspective);
    }
    /** The wings as they have been set up last, in the light of the menu. */
    static void shape(RenderPass pass,int style) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(style==Wings.DEMONIC?DEMON_PREVIEW:PREVIEW));
        submit(pass,style);
    }
}
