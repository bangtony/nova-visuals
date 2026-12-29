package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Draws the theatre of EmoteStudio: the blocks of EmoteTheater with the light and the shadows of all block scenes, the player, and the
 * props of the emote with the code of the world.
 */
final class EmoteStage {
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static final String PLACE="STAGE";
    private static final DepthStencilState WRITES=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState PLAIN=new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL);
    private static final RenderPipeline CAST=KillStage.stones("theatre_cast",false,false).withShaderDefine(PLACE).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build(),
            SOLID=KillStage.stones("theatre",false,true).withShaderDefine(PLACE).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build(),
            GLOW=KillStage.stones("theatre_glow",false,true).withShaderDefine(PLACE).withDepthStencilState(SEEN)
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE))).build(),
            AIR=RenderPipeline.builder().withLocation(id("pipeline/theatre_air")).withShaderDefine(PLACE).withVertexShader(id("core/arena_air")).withFragmentShader(id("core/title_flakes"))
                    .withBindGroupLayout(BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(SEEN)
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build(),
            /** The body of the Studio whose arms can turn as those of the emotes do. */
            ACTOR=RenderPipeline.builder().withLocation(id("pipeline/theatre_actor")).withShaderDefine(PLACE).withShaderDefine("TURNED")
                    .withVertexShader(id("core/studio_avatar")).withFragmentShader(id("core/arena_avatar"))
                    .withBindGroupLayout(BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                            .withUniform("Arena",UniformType.UNIFORM_BUFFER).withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(WRITES).withColorTargetState(PLAIN).withCull(false).build(),
            /** The same body, seen from the lamp. */
            ACTOR_CAST=RenderPipeline.builder().withLocation(id("pipeline/theatre_actor_cast")).withShaderDefine("TURNED")
                    .withVertexShader(id("core/studio_avatar")).withFragmentShader(id("core/scene_cast"))
                    .withBindGroupLayout(BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(WRITES).withColorTargetState(PLAIN).withCull(false).build();
    static final List<RenderPipeline> ALL=List.of(CAST,SOLID,GLOW,AIR,ACTOR,ACTOR_CAST);

    private static final int W=Studio.W,H=Studio.H,BODY=6*6*6*2,DUST=230;
    private static final double LIMIT=17_000_000;
    private static final long KEEP=8_000_000_000L;
    private static final Optional<Vector4fc> DARK=Optional.of(new Vector4f(.016f,.011f,.014f,1));
    /** The way to the lamp above the hall. Repeated in arena_air.vsh, and the opening in EmoteTheater.ceiling lies on it. */
    private static final Vector3f LIGHT=new Vector3f(-.30f,.80f,.52f).normalize();

    private static EmoteStage scene;
    /** What was drawn last, or null. */
    static TextureSetup picture() { return scene==null?null:scene.texture; }
    static boolean lit() { return scene!=null && scene.shown>.04; }
    private final int width,height;
    private final TextureTarget target,dark;
    private final TextureSetup texture,night;
    private final int[] marks=new int[3];
    private final SceneMesh mesh=KillArena.mesh(EmoteTheater.PLACE,marks);
    private final SceneLight sun=new SceneLight();
    private final Matrix4f lens=new Matrix4f(),full=new Matrix4f(),turned=new Matrix4f(),numbers=new Matrix4f(),more=new Matrix4f(),view=new Matrix4f(),clip=new Matrix4f(),limbs=new Matrix4f();
    private final Vector4f accent=new Vector4f(),ink=new Vector4f();
    private final Vector3f eye=new Vector3f(),offset=new Vector3f(),feet=new Vector3f(),way=new Vector3f(),spot=new Vector3f();
    private EmoteStudio studio;
    private double shown;
    private long lastUse;
    private boolean lit;

    private EmoteStage(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova theatre",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        texture=TextureSetup.singleTexture(target.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        dark=new TextureTarget("Nova theatre night",8,8,GpuFormat.RGBA8_UNORM,null);
        night=TextureSetup.singleTexture(dark.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    /** The scene itself is drawn before the GUI of this frame. */
    static void submit(GuiGraphicsExtractor g,EmoteStudio studio,int alpha,PageMotion.Shell shell,double x,double y,double width,double height,double radius,double over) {
        if (alpha<=0) return;
        var pose=g.pose();
        double unit=Minecraft.getInstance().getWindow().getGuiScale(),w=W*pose.m00()*unit,h=H*pose.m11()*unit,detail=Math.min(2,Math.sqrt(LIMIT/(w*h)));
        int tw=Math.max(16,(int)Math.round(w*detail)),th=Math.max(16,(int)Math.round(h*detail));
        if (scene!=null && (scene.width!=tw || scene.height!=th)) release();
        if (scene==null) scene=new EmoteStage(tw,th);
        scene.studio=studio;
        // It is dark until the blocks are there. The curtain waits for them.
        double there=Math.min(scene.shown,1-studio.dark);
        if (there<1) StudioRenderer.show(g,scene.night,alpha,shell,x,y,width,height,radius,over);
        if (there>0) StudioRenderer.show(g,scene.texture,(int)Math.round(alpha*MiniWorld.smooth(there)),shell,x,y,width,height,radius,over);
    }
    static void renderPending() {
        if (scene==null) return;
        if (scene.studio==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var studio=scene.studio;
        scene.studio=null;
        scene.render(studio);
    }
    static void release() {
        if (scene==null) return;
        scene.target.destroyBuffers();
        scene.dark.destroyBuffers();
        scene.mesh.close();
        scene.sun.free();
        SceneLight.drop();
        scene=null;
    }

    private void render(EmoteStudio s) {
        long now=System.nanoTime();
        double dt=Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        s.ready=mesh.next();
        if (!lit) {
            lit=true;
            RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova theatre night",dark.getColorTextureView(),DARK).close();
        }
        if (!s.ready) return;
        shown=Math.min(1,shown+dt*3);
        if (s.dark>=1) return;
        var mc=Minecraft.getInstance();
        var skin=Lobby.mine(mc);
        boolean slim=skin.model()==PlayerModelType.SLIM,own=EmoteStudio.firstPerson(s.shown);
        var stage=s.stage;
        boolean acts=stage.on() && !own;
        var pose=acts?stage.pose(s.limbs,slim):s.limbs;
        int rgb=HudSettings.style().accent();
        accent.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1);
        limbs.set(pose.rightArm,pose.rightOut,pose.leftArm,pose.leftOut,0,0,pose.headYaw,pose.headPitch,
                pose.lean,slim?1:0,0,acts?turned(pose.rightTurn)+4096f*turned(pose.leftTurn):0,0,0,0,0);

        // The shaders turn everything around the height, the lens has the tilt.
        turned.rotationY((float)-s.turn);
        lens.zero().m00((float)(s.lens*H/W)).m11((float)s.lens).m20(-(float)s.shiftX).m21(-(float)s.shiftY).m23(-1).m32(.05f);
        full.set(lens).rotateX((float)s.tilt);
        turned.transformDirection(eye.set((float)s.eyeX,(float)s.eyeY,(float)s.eyeZ));
        offset.set(eye).negate();
        feet.set(-(float)s.eyeX,-(float)s.eyeY,-(float)s.eyeZ);
        light(s,own);

        EffectQuads.prepare(6*Math.max(mesh.quads,BODY));
        var uniforms=RenderSystem.getDynamicUniforms();
        var house=uniforms.writeTransform(numbers,accent,offset,more);
        var actor=uniforms.writeTransform(turned,ink.set(accent.x,accent.y,accent.z,0),feet,limbs);
        var projection=uniforms.writeTransform(full).slice(0,64);
        var skinView=mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView();
        sun.cast(pass->{
            pass.setPipeline(RenderSystem.getCompiledPipeline(CAST));
            pass.setUniform("DynamicTransforms",house);
            pass.setVertexBuffer(0,mesh.buffer().slice());
            EffectQuads.draw(pass,0,mesh.near);
            if (own) return;
            pass.setPipeline(RenderSystem.getCompiledPipeline(ACTOR_CAST));
            pass.setUniform("DynamicTransforms",actor);
            EffectQuads.draw(pass,BODY);
        });
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        var picture=target.getColorTextureView();
        var depth=target.getDepthTextureView();
        try (var pass=encoder.createRenderPass(()->"Nova theatre",picture,DARK,depth,OptionalDouble.of(0.))) {
            pass.setUniform("Projection",projection);
            if (!own) actor(pass,actor,house,skinView);
            ready(pass,SOLID,house);
            mesh.parts.draw(pass,0,own?mesh.solid:marks[1],clip.set(full).mul(view.set(turned).translate(feet)),spot.set(feet).negate(),-1e9f);
            if (acts) stage.solid(pass,view.set(turned).translate(feet),skinView,slim);
        }
        sun.breathe(target);
        try (var pass=encoder.createRenderPass(()->"Nova theatre lights",picture,Optional.empty(),depth,OptionalDouble.empty())) {
            pass.setUniform("Projection",projection);
            blocks(pass,GLOW,house,mesh.solid,(own?marks[0]:marks[2])-mesh.solid);
            pass.setPipeline(RenderSystem.getCompiledPipeline(AIR));
            pass.setUniform("DynamicTransforms",house);
            pass.draw(6*DUST,1,0,0);
            if (acts) stage.glow(pass,view.set(turned).translate(feet));
        }
        sun.shine(target);
        if (own) try (var pass=encoder.createRenderPass(()->"Nova theatre hands",picture,Optional.empty(),depth,OptionalDouble.of(0.))) { stage.hands(pass,skinView,slim,(float)H/W); }
    }
    /** The numbers of STAGE in arena.glsl, and the light of the lamp. */
    private void light(EmoteStudio s,boolean own) {
        var wheel=Panels.EMOTES;
        int count=wheel.slotCount(),place=-1;
        for (int i=0;i<count && place<0;i++) if (wheel.slot(i)==s.shown) place=i;
        // The lamps of this emote light the stage around them.
        double angle=EmoteWheel.angleOffset(count)+Math.max(place,0)*2*Math.PI/count;
        way.set((float)(Math.cos(angle)*1.8),2.5f-(float)(Math.sin(angle)*1.8),-11.2f);
        turned.transformPosition(way);
        float seconds=(float)(s.time%4096);
        numbers.zero().m00(seconds).m01((float)Math.cos(-s.turn)).m02((float)-Math.sin(-s.turn)).m03(1);
        more.zero().m01(own?3.6f:0).m03((float)s.curtain).m10(way.x).m11(way.y).m12(way.z).m13(place<0?0:2.4f+.5f*(s.stage.on()?1:0))
                .m20(count).m21(place).m22(EmoteWheel.angleOffset(count)).m23(s.stage.on()?1:0);
        sun.seconds=seconds;
        sun.pullX=(float)s.pullX();
        sun.pullY=(float)s.pullY();
        sun.haze.set(.30f,.24f,.22f);
        sun.shade.set(.020f,.014f,.020f);
        sun.rgb=0xffe2b4;
        sun.mist=.085f;
        sun.rays=.34f;
        sun.bounce=.60f;
        sun.glow=.44f;
        sun.from=.74f;
        sun.sky=1500;
        sun.flare=0;
        sun.sunX=sun.sunY=40;
        turned.transformDirection(way.set(LIGHT));
        sun.turnX=numbers.m01();
        sun.turnY=numbers.m02();
        sun.turn(way,-14.5f,-1.2f,-14.5f,14.5f,9.4f,14.5f,eye,lens,Math.max(16,width/2),Math.max(16,height/2));
        sun.rows(numbers);
    }
    private void actor(RenderPass pass,GpuBufferSlice body,GpuBufferSlice house,GpuTextureView skin) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(ACTOR));
        pass.setUniform("DynamicTransforms",body);
        pass.setUniform("Arena",house);
        SceneLight.bind(pass);
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,BODY);
    }
    private void blocks(RenderPass pass,RenderPipeline how,GpuBufferSlice house,int first,int count) {
        ready(pass,how,house);
        EffectQuads.draw(pass,first,count);
    }
    private void ready(RenderPass pass,RenderPipeline how,GpuBufferSlice house) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("DynamicTransforms",house);
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        SceneLight.bind(pass);
        pass.setVertexBuffer(0,mesh.buffer().slice());
    }
    /** An angle as a whole number, two of them fit into one number of the shader. */
    private static float turned(float angle) { return Math.round(Math.IEEEremainder(angle,2*Math.PI)/Math.PI*2047); }
}
