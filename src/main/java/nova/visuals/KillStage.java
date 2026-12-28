package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Draws the second page of the Studio: one of its three places (KillArena, KillRoom, KillDojo), both players on it, and the kill effect with the code that
 * draws it in the world. Only while the page is shown. The picture is larger than the stage and is averaged down.
 */
final class KillStage {
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    /** The three places, as arena.glsl knows them. The first one has no name. */
    private static final String[] PLACES={null,"TEST","DOJO"};
    static final int COUNT=PLACES.length;
    private static RenderPipeline.Builder in(int place,RenderPipeline.Builder pipeline) { return BeachScene.as(PLACES[place],pipeline); }
    private static String called(int place,String name) { return place==0?name:name+"_"+PLACES[place].toLowerCase(java.util.Locale.ROOT); }
    static RenderPipeline.Builder stones(String name,boolean held,boolean light) {
        var layout=BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER);
        if (held) layout.withUniform("Held",UniformType.UNIFORM_BUFFER);
        if (light) layout.withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER);
        var pipeline=RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/arena")).withFragmentShader(id(light?"core/arena":"core/scene_cast"))
                .withVertexBinding(0,SpaceScene.corner()).withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.QUADS).withCull(false);
        return held?pipeline.withShaderDefine("HELD"):pipeline;
    }
    private static final DepthStencilState WRITES=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState PLAIN=new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL);
    static final RenderPipeline CAST=stones("arena_cast",false,false).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build(),
            HELD_CAST=stones("arena_held_cast",true,false).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build();
    static final RenderPipeline[] SOLID=new RenderPipeline[COUNT],HELD=new RenderPipeline[COUNT],GLOW=new RenderPipeline[COUNT],AIR=new RenderPipeline[COUNT],AVATAR=new RenderPipeline[COUNT];
    static final List<RenderPipeline> ALL=new ArrayList<>(List.of(CAST,HELD_CAST));
    static {
        for (int i=0;i<COUNT;i++) {
            SOLID[i]=in(i,stones(called(i,"arena"),false,true)).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build();
            HELD[i]=in(i,stones(called(i,"arena_held"),true,true)).withDepthStencilState(WRITES).withColorTargetState(PLAIN).build();
            GLOW[i]=in(i,stones(called(i,"arena_glow"),false,true)).withDepthStencilState(SEEN)
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE))).build();
            AIR[i]=in(i,RenderPipeline.builder()).withLocation(id("pipeline/"+called(i,"arena_air"))).withVertexShader(id("core/arena_air")).withFragmentShader(id("core/title_flakes"))
                    .withBindGroupLayout(BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(SEEN)
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build();
            AVATAR[i]=in(i,RenderPipeline.builder()).withLocation(id("pipeline/"+called(i,"arena_avatar"))).withVertexShader(id("core/studio_avatar")).withFragmentShader(id("core/arena_avatar"))
                    .withBindGroupLayout(BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                            .withUniform("Arena",UniformType.UNIFORM_BUFFER).withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(WRITES).withColorTargetState(PLAIN).withCull(false).build();
            ALL.addAll(List.of(SOLID[i],HELD[i],GLOW[i],AIR[i],AVATAR[i]));
        }
    }

    private static final int W=Studio.W,H=Studio.H,BODY=6*6*6*2;
    /** The last number of arena_air.vsh. */
    private static final int GRAINS=602;
    private static final double LIMIT=17_000_000;
    private static final long KEEP=8_000_000_000L;
    private static final Optional<Vector4fc> DARK=Optional.of(new Vector4f(.03f,.012f,.016f,1));
    /** Where the light comes from. It stands a little higher than the eclipse and the moon, so that the shadows do not cover the whole floor. */
    private static final Vector3f[] LIGHT={new Vector3f(-.10f,.40f,-.91f).normalize(),new Vector3f(-.4851f,.7276f,.4851f).normalize(),new Vector3f(-.34f,.52f,-.78f).normalize()};
    /** What shines in the sky: the last bead of the sun, see arena_sky.glsl, the sun and the moon. */
    private static final Vector3f[] BEAD={bead(),LIGHT[1],new Vector3f(.0500f,.0800f,-.9955f).normalize()};
    private static Vector3f bead() {
        var star=new Vector3f(.0550f,.1350f,-.9893f);
        var away=new Vector3f(star).negate();
        var right=new Vector3f(0,1,0).cross(away).normalize();
        var up=new Vector3f(away).cross(right);
        return star.add(right.mul(-.672f*.083f)).add(up.mul(.742f*.083f)).normalize();
    }

    private static KillStage scene;
    /** What was drawn last, or null. */
    static TextureSetup picture() { return scene==null?null:scene.texture; }
    static boolean lit() { return scene!=null && scene.shown>.04; }
    private static KillStudio asked;
    private final int width,height;
    private final TextureTarget target,dark;
    private final TextureSetup texture,night;
    private GpuTexture copy;
    private GpuTextureView copied;
    /** One of the places with its blocks. The next one is built while this one is still shown. */
    private static final class Ground {
        final int place;
        final int[] held=new int[1];
        final SceneMesh mesh;
        Ground(int place) {
            this.place=place;
            mesh=KillArena.mesh(place,held);
        }
    }
    private Ground ground=new Ground(KillStudio.scene),next;
    private int[] held=ground.held;
    private SceneMesh mesh=ground.mesh;
    private int place=ground.place;
    private final SceneLight sun=new SceneLight();
    private KillDuel duel;
    private double shown;
    private long lastUse;
    // DynamicUniforms compares with the last objects it has got, so every picture and every body needs its own.
    private final Matrix4f numbers=new Matrix4f(),more=new Matrix4f(),turned=new Matrix4f(),camera=new Matrix4f(),lens=new Matrix4f(),full=new Matrix4f(),
            clip=new Matrix4f(),shade=new Matrix4f(),grip=new Matrix4f(),base=new Matrix4f();
    private final Vector4f color=new Vector4f();
    private final Vector3f eye=new Vector3f(),offset=new Vector3f(),way=new Vector3f(),seen=new Vector3f();
    private static final class Body {
        final Matrix4f view=new Matrix4f(),pose=new Matrix4f();
        final Vector3f offset=new Vector3f();
        final Vector4f ink=new Vector4f();
        GpuTextureView skin;
        GpuBufferSlice block;
    }
    private final Body own=new Body(),foe=new Body();

    private KillStage(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova arena",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        texture=TextureSetup.singleTexture(target.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        dark=new TextureTarget("Nova arena night",8,8,GpuFormat.RGBA8_UNORM,null);
        night=TextureSetup.singleTexture(dark.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    /** The scene itself is drawn before the GUI of this frame. */
    static void submit(GuiGraphicsExtractor g,KillStudio studio,int alpha,PageMotion.Shell shell,double x,double y,double width,double height,double radius,double over) {
        if (alpha<=0) return;
        var pose=g.pose();
        double unit=Minecraft.getInstance().getWindow().getGuiScale(),w=W*pose.m00()*unit,h=H*pose.m11()*unit,detail=Math.min(2,Math.sqrt(LIMIT/(w*h)));
        int tw=Math.max(16,(int)Math.round(w*detail)),th=Math.max(16,(int)Math.round(h*detail));
        if (scene!=null && (scene.width!=tw || scene.height!=th)) scene.resize=true;
        if (scene==null || scene.resize) {
            var duel=scene==null?null:scene.duel;
            if (scene!=null) {
                // The duel goes on in a picture of another size.
                scene.duel=null;
                release();
            }
            scene=new KillStage(tw,th);
            scene.duel=duel;
        }
        asked=studio;
        // Until its stones are there the frame is dark, and then the scene comes out of the dark.
        if (scene.shown<1) StudioRenderer.show(g,scene.night,alpha,shell,x,y,width,height,radius,over);
        if (scene.shown>0) StudioRenderer.show(g,scene.texture,(int)Math.round(alpha*MiniWorld.smooth(scene.shown)),shell,x,y,width,height,radius,over);
    }
    private boolean resize,lit;
    static void renderPending() {
        if (scene==null) return;
        if (asked==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var studio=asked;
        asked=null;
        scene.render(studio);
    }
    /** The page is gone. A duel that has never been drawn is closed here, the others stay for a moment with the scene. */
    static void leave(KillStudio studio) {
        if (asked==studio) asked=null;
        if (scene==null || scene.duel!=studio.duel) studio.duel.close();
    }
    static void release() {
        asked=null;
        if (scene==null) return;
        scene.target.destroyBuffers();
        scene.dark.destroyBuffers();
        if (scene.copy!=null) {
            scene.copied.close();
            scene.copy.close();
        }
        scene.mesh.close();
        if (scene.next!=null) scene.next.mesh.close();
        scene.sun.free();
        SceneLight.drop();
        if (scene.duel!=null) scene.duel.close();
        scene=null;
    }

    private void render(KillStudio studio) {
        long now=System.nanoTime();
        double dt=Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        boolean leaves=change();
        boolean ready=mesh.next();
        shown=!ready?0:leaves?Math.max(0,shown-dt*4.5):Math.min(1,shown+dt*2.2);
        if (duel!=studio.duel) {
            if (duel!=null) duel.close();
            duel=studio.duel;
        }
        if (!lit) {
            lit=true;
            RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova arena night",dark.getColorTextureView(),DARK).close();
        }
        if (!ready) return;
        EffectQuads.prepare(6*Math.max(mesh.quads,GRAINS));
        var mc=Minecraft.getInstance();
        var uniforms=RenderSystem.getDynamicUniforms();
        var shot=studio.shot;
        // The camera: turned around the height, then tilted.
        turned.rotationY((float)shot.yaw);
        camera.rotationX((float)-shot.pitch).mul(turned);
        lens.zero().m00((float)(shot.lens*H/W)).m11((float)shot.lens).m20((float)shot.sideways).m21((float)shot.upwards).m23(-1).m32(.05f);
        full.set(lens).rotateX((float)-shot.pitch);
        turned.transformDirection(eye.set(shot.eye));
        clip.set(full).mul(turned).translate(-shot.eye.x,-shot.eye.y,-shot.eye.z);
        light(studio,shot);

        int effect=duel.effect;
        float step=(float)studio.passed;
        if (effect==KillDuel.STARS) stars(step,shot);
        else if (effect==KillDuel.GLASS) {
            var state=new AvatarRenderState();
            state.skin=duel.foe.skin;
            if (mc.getEntityRenderDispatcher().getRenderer(state).getModel() instanceof net.minecraft.client.model.HumanoidModel<?> model)
                duel.glass.prepare(model,duel.foe.stand(base.identity()).translate(0,1.5f,0).scale(1,-1,-1),duel.foe.limbs,step);
        } else sun.lens(shade).translate(-eye.x,-eye.y,-eye.z).mul(turned);
        var film=duel.film();
        if (film!=null) film.arenaPrepare(clip,camera,shot.eye,shade,LIGHT[place],place,(float)shot.taken,1-duel.foe.gone,W/(float)H);

        var arena=uniforms.writeTransform(numbers,color,offset,more);
        boolean mine=duel.own.gone<1,theirs=film==null && duel.foe.gone<1 && !(effect==KillDuel.GLASS && duel.glass.broken());
        duel.own.skin=Lobby.mine(mc);
        if (mine) body(own,duel.own,studio,0);
        if (theirs) body(foe,duel.foe,studio,(float)studio.closeness);
        boolean sword=mine && duel.own.gone<.6f;
        GpuBufferSlice hold=null;
        if (sword) {
            StudioRenderer.upper(grip,own.view,own.offset,duel.own.limbs);
            var limbs=duel.own.limbs;
            boolean slim=duel.own.skin.model()==PlayerModelType.SLIM;
            grip.translate(-(slim?5.5f:6f)/16,22/16f,0).rotateZ(-limbs.rightOut).rotateX(-limbs.rightArm).translate(0,-9.4f/16,.02f).rotateX(1.32f).rotateY((float)Math.PI/2);
            hold=uniforms.writeTransform(grip).slice(0,64);
        }
        var sword_=hold;
        var projection=uniforms.writeTransform(full).slice(0,64);
        sun.cast(pass->{
            pass.setPipeline(RenderSystem.getCompiledPipeline(CAST));
            pass.setUniform("DynamicTransforms",arena);
            pass.setVertexBuffer(0,mesh.buffer().slice());
            EffectQuads.draw(pass,0,mesh.near);
            if (sword_!=null) sword(pass,HELD_CAST,arena,sword_);
            if (mine && duel.own.gone<.6f) shadow(pass,own);
            if (theirs && duel.foe.gone<.6f) shadow(pass,foe);
            if (film!=null) film.arenaCast(pass);
        });
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        var picture=target.getColorTextureView();
        var depth=target.getDepthTextureView();
        try (var pass=encoder.createRenderPass(()->"Nova arena",picture,DARK,depth,OptionalDouble.of(0.))) {
            pass.setUniform("Projection",projection);
            if (mine) body(pass,own,arena);
            if (theirs) body(pass,foe,arena);
            if (sword_!=null) sword(pass,HELD[place],arena,sword_);
            ready(pass,SOLID[place],arena);
            mesh.parts.draw(pass,0,mesh.solid,clip,shot.eye,-1e9f);
        }
        if (film!=null) film.arenaDraw(picture,depth);
        boolean broken=false;
        if (effect==KillDuel.GLASS) {
            duel.glass.write(target,clip,turned,shot.eye,LIGHT[place]);
            broken=duel.glass.shown();
        }
        if (broken || effect==KillDuel.STARS && duel.stars.lights()) copy();
        if (effect==KillDuel.STARS && duel.stars.lights())
            try (var pass=encoder.createRenderPass(()->"Nova arena starlight",picture,Optional.empty())) { duel.stars.light(pass,projection,copied,depth,turned,shot.eye,place==1?.30f:1); }
        if (broken) {
            try (var pass=encoder.createRenderPass(()->"Nova arena glass",picture,Optional.empty(),depth,OptionalDouble.empty())) { duel.glass.draw(pass,projection,turned,copied,duel.foe.skin.body().texturePath()); }
            try (var pass=encoder.createRenderPass(()->"Nova arena glass light",picture,Optional.empty())) { duel.glass.light(pass,projection,turned,copied,depth); }
        }
        sun.breathe(target);
        try (var pass=encoder.createRenderPass(()->"Nova arena lights",picture,Optional.empty(),depth,OptionalDouble.empty())) {
            pass.setUniform("Projection",projection);
            stones(pass,GLOW[place],arena,mesh.solid,held[0]-mesh.solid);
            if (effect==KillDuel.STARS) duel.stars.draw(pass,turned,shot.eye);
            pass.setPipeline(RenderSystem.getCompiledPipeline(AIR[place]));
            pass.setUniform("DynamicTransforms",arena);
            pass.draw(6*GRAINS,1,0,0);
        }
        sun.shine(target);
        if (film!=null) film.arenaCover(picture,depth,width,height);
    }
    /** Another place was chosen: its blocks are built first, then the picture becomes dark, and the new one comes out of it. */
    private boolean change() {
        int wanted=KillStudio.scene;
        if (next!=null && next.place!=wanted) {
            next.mesh.close();
            next=null;
        }
        if (wanted==place) return false;
        if (next==null) next=new Ground(wanted);
        if (!next.mesh.next()) return false;
        if (shown>0) return true;
        mesh.close();
        ground=next;
        next=null;
        mesh=ground.mesh;
        held=ground.held;
        place=ground.place;
        return false;
    }
    private void stars(float step,KillStudio.Shot shot) { duel.stars.prepare(step,shot.eye); }

    private static int rgb(int effect,int stop) {
        return switch (effect) {
            case KillDuel.STARS -> Constellations.color(stop);
            case KillDuel.GLASS -> Shatter.color(stop);
            default -> KillDuel.film(effect).arenaColor(stop);
        };
    }
    /** The numbers of arena.glsl, and the light of the eclipse. */
    private void light(KillStudio studio,KillStudio.Shot shot) {
        double yaw=shot.yaw,age=duel.age();
        int one=rgb(duel.effect,0),two=rgb(duel.effect,1);
        // The colors change softly with the effect.
        float k=color.w==0?1:(float)(1-Math.exp(-studio.passed*6));
        color.lerp(new Vector4f((one>>16&255)/255f,(one>>8&255)/255f,(one&255)/255f,1),k);
        seen.lerp(way.set((two>>16&255)/255f,(two>>8&255)/255f,(two&255)/255f),k);
        offset.set(-eye.x,-eye.y,-eye.z);
        float death=age<0 || age>4?0:(float)Math.exp(-age*.55)*(duel.effect==KillDuel.STARS?1:-1);
        numbers.zero().m00((float)(duel.time()%4096)).m01((float)Math.cos(yaw)).m02((float)-Math.sin(yaw)).m03(1);
        turned.transformPosition(way.set(0,1.1f,0));
        float shine=duel.film()!=null?0:.30f*duel.charge+.75f*duel.flash+(age<0?0:1.6f*(float)Math.exp(-age*4.5));
        // On the bright floor of the test room less of it is enough.
        if (place==1) shine*=.38f;
        more.zero().m00(width).m01(height).m02(death).m03((float)Math.max(0,age)).m10(way.x).m11(way.y).m12(way.z).m13(shine)
                .m20(seen.x).m21(seen.y).m22(seen.z).m23(duel.charge).m33((float)studio.closeness);

        sun.seconds=(float)(duel.time()%4096);
        sun.pullX=(float)studio.pullX;
        sun.pullY=(float)studio.pullY;
        sun.haze.set(.34f,.115f,.060f);
        sun.shade.set(.030f,.011f,.014f);
        sun.rgb=0xffc48a;
        float still=(float)(1-shot.taken);
        sun.mist=.13f*(.4f+.6f*still);
        sun.rays=.24f*still;
        sun.bounce=.62f;
        sun.glow=.52f;
        sun.from=.66f;
        sun.sky=1500;
        if (place==1) {
            sun.haze.set(.74f,.79f,.83f);
            sun.shade.set(.10f,.11f,.13f);
            sun.rgb=0xfff2dc;
            sun.mist=.018f;
            sun.rays=0;
            sun.bounce=.55f;
            sun.glow=.16f;
            sun.from=1.0f;
        } else if (place==2) {
            sun.haze.set(.095f,.145f,.270f);
            sun.shade.set(.012f,.016f,.034f);
            sun.rgb=0xb8d0ff;
            sun.mist=.10f*(.4f+.6f*still);
            sun.rays=.20f*still;
            sun.glow=.46f;
        }
        // The bead in front of the camera, or nowhere.
        camera.transformDirection(way.set(BEAD[place]));
        boolean ahead=way.z<-.15f;
        sun.sunX=ahead?way.x/-way.z:40;
        sun.sunY=ahead?way.y/-way.z:40;
        sun.flare=!ahead || place==1?0:place==2?.42f:1.55f;
        turned.transformDirection(way.set(LIGHT[place]));
        sun.turnX=numbers.m01();
        sun.turnY=numbers.m02();
        sun.turn(way,-12.5f,-.6f,-12.5f,12.5f,9.4f,12.5f,eye,lens,Math.max(16,width/2),Math.max(16,height/2));
        sun.rows(numbers);
    }
    private void body(Body to,KillDuel.Fighter who,KillStudio studio,float marked) {
        var p=who.limbs;
        to.view.set(turned).rotateY(who.turn).rotateX(-who.tilt);
        turned.transformPosition(to.offset.set(who.place)).sub(eye).mulTransposeDirection(to.view);
        to.pose.set(p.rightArm,p.rightOut,p.leftArm,p.leftOut,p.rightLeg,p.leftLeg,p.headYaw,p.headPitch,
                p.lean,who.skin.model()==PlayerModelType.SLIM?1:0,0,(float)(duel.time()%4096),who.hurt,marked,0,0);
        to.ink.set(color.x,color.y,color.z,who.gone);
        // A new skin goes to the graphics card here, which is not possible inside of the pass.
        to.skin=Minecraft.getInstance().getTextureManager().getTexture(who.skin.body().texturePath()).getTextureView();
        to.block=RenderSystem.getDynamicUniforms().writeTransform(to.view,to.ink,to.offset,to.pose);
    }
    private void body(RenderPass pass,Body who,GpuBufferSlice arena) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(AVATAR[place]));
        pass.setUniform("DynamicTransforms",who.block);
        pass.setUniform("Arena",arena);
        SceneLight.bind(pass);
        pass.setUniform("Skin",who.skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,BODY);
    }
    private static void shadow(RenderPass pass,Body who) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(LobbyStage.BODY));
        pass.setUniform("DynamicTransforms",who.block);
        pass.setUniform("Skin",who.skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,BODY);
    }
    private void sword(RenderPass pass,RenderPipeline how,GpuBufferSlice arena,GpuBufferSlice hold) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("Held",hold);
        pass.setUniform("DynamicTransforms",arena);
        if (how!=HELD_CAST) blocks(pass);
        pass.setVertexBuffer(0,mesh.buffer().slice());
        EffectQuads.draw(pass,held[0],mesh.quads-held[0]);
    }
    private void stones(RenderPass pass,RenderPipeline how,GpuBufferSlice arena,int first,int count) {
        ready(pass,how,arena);
        EffectQuads.draw(pass,first,count);
    }
    private void ready(RenderPass pass,RenderPipeline how,GpuBufferSlice arena) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("DynamicTransforms",arena);
        blocks(pass);
        pass.setVertexBuffer(0,mesh.buffer().slice());
    }
    private static void blocks(RenderPass pass) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        SceneLight.bind(pass);
    }
    /** The effects bend the picture behind them and light its colors. A shader cannot read what it draws into. */
    private void copy() {
        var device=RenderSystem.getDevice();
        var source=target.getColorTexture();
        if (copy==null) {
            copy=device.createTexture("Nova arena copy",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,source.getFormat(),width,height,1,1);
            copied=device.createTextureView(copy);
        }
        device.createCommandEncoder().copyTextureToTexture(source,copy,0,0,0,0,0,width,height);
    }
}
