package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * You on the winter clearing of LobbyScene with the wings and the aura that are on, alone or side by side with a friend. The clearing
 * is the background of the whole Friends page. When something opens beside the players they walk aside. friends.fsh draws the picture.
 */
final class LobbyStage {
    /** One of the two. It breathes, looks around, waves, and falls onto its place when it comes. */
    static final class Actor {
        private static final double WAVE=1.9,FALL=.62,LEAVE=.17;
        private final StudioRenderer.Pose limbs=new StudioRenderer.Pose();
        // DynamicUniforms compares with the last objects it has got, so each of the two needs its own.
        private final Matrix4f view=new Matrix4f(),pose=new Matrix4f();
        private final Vector3f offset=new Vector3f();
        /** The left one is you. */
        private final int side;
        private double time,yaw,pitch,wave=WAVE,calm,come=-1,gone=-1,step,stride,face;
        /** The place, from the middle of the picture in units of the menu, and how fast it changes. */
        double x,speed;
        private boolean over;
        PlayerSkin skin;
        Actor(int side) {
            this.side=side;
            time=side*3.7+8;
        }
        void arrive() {
            if (come<0) come=0;
        }
        /** Leaves in the same light. */
        void leave() {
            if (come>=0 && gone<0) gone=0;
        }
        boolean here() { return come>=0 && gone<LEAVE; }
        /** Walks to another place. */
        void go(double to,double dt) {
            for (int i=0;i<2;i++) {
                speed+=(46*(to-x)-13.6*speed)*dt*.5;
                x+=speed*dt*.5;
            }
            if (Math.abs(to-x)<.05 && Math.abs(speed)<.5) {
                x=to;
                speed=0;
            }
        }
        /** The light with which it comes, from 1 to 0. */
        double flash() { return gone>=0?Math.exp(-Math.pow((gone-LEAVE)/.12,2)):come<0?0:Math.exp(-come*3.4)*Math.min(1,come*22); }
        void wave() {
            if (wave<WAVE) return;
            wave=0;
            calm=6;
        }
        private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
        private static double smooth(double t) {
            t=Math.clamp(t,0.,1.);
            return t*t*(3-2*t);
        }
        /**
         * The cursor from the corner of the picture. The attention goes to the other one while something is about to happen. The pair says
         * whether there is another one, and aside that something is open at the right.
         */
        void advance(double dt,double px,double py,boolean near,boolean hovered,boolean attention,double pair,boolean aside) {
            time+=dt;
            wave=Math.min(WAVE,wave+dt);
            calm=Math.max(0,calm-dt);
            if (come>=0) come+=dt;
            if (gone>=0) gone+=dt;
            double pace=Math.min(1,Math.abs(speed)/330);
            step+=Math.abs(speed)*dt/LobbyScene.BLOCK*4.3;
            stride=.78*pace*Math.sin(step);
            face=follow(face,side*-.30*pair+(1-pair)*(aside?.34:0)*(1-pace)+Math.copySign(1.05*pace,speed),dt,9);
            if (hovered && !over && calm==0) wave();
            over=hovered;
            double breath=Math.sin(time*1.9),up=smooth(wave/.32)*(1-smooth((wave-WAVE+.42)/.42)),swing=Math.sin(wave*11)*up;
            double air=come<0?0:1-smooth(come/FALL);
            var p=limbs;
            // Both wave with the arm that is away from the other one.
            float out=(float)(.075+.022*breath+2.5*up+.27*swing+.42*air),still=(float)(.075+.022*breath+.42*air),front=(float)(.035*breath*(1-up)+.16*up),swings=(float)(.8*stride);
            p.rightArm=(side<0?front:(float)(.035*breath))+swings;
            p.leftArm=(side<0?(float)(-.035*breath):front)-swings;
            p.rightOut=side<0?out:still;
            p.leftOut=side<0?still:out;
            p.rightLeg=(float)(.20*air-stride);
            p.leftLeg=(float)(-.26*air+stride);
            // Now and then they look at each other.
            double glance=pair*(attention?1:smooth((Math.sin(time*.43+side*.8)-.55)/.3)),look=near?Math.clamp(Math.atan2(px-W*.5-x,620),-.62,.62):.12*Math.sin(time*.5);
            yaw=follow(yaw,Math.clamp(look*(1-glance)-side*.95*glance-turn(),-.95,.95),dt,5);
            pitch=follow(pitch,(near?Math.clamp(Math.atan2(py-330,900),-.30,.36):.02)*(1-glance),dt,5);
            p.headYaw=(float)yaw;
            p.headPitch=(float)pitch;
        }
        /** Two stand a little towards each other, and whoever walks looks where the way goes. */
        private double turn() { return face+.05*Math.sin(time*.55+side); }
        /** Above the ground, in blocks. A short one after the landing gives it weight. */
        private float height() {
            if (come<0) return 0;
            if (gone>=0) return (float)(1.5*gone*gone/(LEAVE*LEAVE)*.3);
            double t=come/FALL;
            return (float)(t<1?.46*(1-t*t):.05*Math.sin(Math.PI*Math.clamp((come-FALL)/.22,0.,1.)));
        }
    }

    // The picture in the units of the menu, see lobby() in friends.fsh.
    static final int FEET=838;
    private static final int W=Studio.W,H=Studio.H;
    /** From how many blocks further away the camera comes when the page opens. */
    private static final double BACK=2.2;
    private static final float BLOCK=LobbyScene.BLOCK,LENS=BLOCK*LobbyScene.AWAY;
    /** The same body as in Studio, in the light of the evening. */
    static final RenderPipeline BODY=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/lobby_avatar"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/studio_avatar"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/lobby_avatar"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    private static final double LIMIT=2_400_000;
    private static final long KEEP=8_000_000_000L;
    private static final Optional<Vector4fc> DUSK=Optional.of(new Vector4f(.043f,.043f,.075f,1));
    private static final Vector3f NONE=new Vector3f();

    private static LobbyStage scene;
    private static Actor own,friend;
    private static Appearance look;
    /** Where the cursor pulls the camera, how close the way to the friend is, whether the friend is online, whether there is
     * one, how far the camera has come, and how far the whole picture has moved aside. */
    private static double pullX,pullY,way,present,there,inside,pan;

    private final int width,height;
    private final TextureTarget target;
    private final PlayerAuras auras=new PlayerAuras();
    private final Matrix4f projection=new Matrix4f(),blade=new Matrix4f();
    private final Vector4f accent=new Vector4f();
    private final Vector4f ghost=new Vector4f();
    private final Vector3f eye=new Vector3f();
    private final LobbyScene scenery=new LobbyScene();
    private final WingHalo halo=new WingHalo();
    private double time,shown;
    private long lastUse;
    private float phase;

    private LobbyStage(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova lobby",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    }

    /** Both are drawn before the GUI of this frame. The unit is one step of the menu in pixels. */
    static void submit(Actor left,Actor right,Appearance style,double unit,double x,double y,double close,double online,double second,double open,double aside) {
        double detail=Math.min(2,Math.sqrt(LIMIT/(W*H*unit*unit)));
        int w=Math.max(16,(int)Math.round(W*unit*detail)),h=Math.max(16,(int)Math.round(H*unit*detail));
        if (scene!=null && (scene.width!=w || scene.height!=h)) release();
        if (scene==null) scene=new LobbyStage(w,h);
        own=left;
        friend=right;
        look=style;
        pullX=x;
        pullY=y;
        way=close;
        present=online;
        there=second;
        inside=open;
        pan=aside;
    }
    /** The page with the last picture of the two. */
    static TextureSetup setup(TextureSetup page) {
        boolean there=scene!=null;
        return new TextureSetup(page.texure0(),page.texure1(),there?scene.target.getColorTextureView():page.texure0(),page.sampler0(),page.sampler1(),
                there?RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR):page.sampler0());
    }

    /** The blocks come softly out of the dark, from 0 to 1. */
    static double shown() { return scene==null?0:scene.shown; }

    static void renderPending() {
        if (scene==null) return;
        if (own==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var left=own;
        var right=friend;
        own=friend=null;
        scene.render(left,right);
    }
    static void release() {
        if (scene==null) return;
        scene.target.destroyBuffers();
        scene.halo.close();
        scene.scenery.close();
        scene=null;
        own=friend=null;
        WingRenderer.trim();
    }

    /** Where somebody stands in the scene, in blocks. */
    private static float place(Actor actor) { return (float)((actor.x-pan)/BLOCK); }
    private void stand(Actor actor) {
        actor.view.rotationY((float)actor.turn());
        actor.offset.set(place(actor)-eye.x,actor.height()-eye.y,-eye.z).mulTransposeDirection(actor.view);
    }
    /** The camera moves, but the place where the two stand keeps its place on the card, and so do the words below them. */
    private void aim(double dt) {
        time+=dt;
        double x=.62*pullX+.13*Math.sin(time*.23),y=-.20*pullY+.045*Math.sin(time*.31+1);
        eye.set((float)x,(float)(LobbyScene.EYE+y),(float)(LobbyScene.AWAY+BACK*(1-inside)));
        float middle=(FEET-H*.5f)/BLOCK;
        projection.zero().m00(2*LENS/W).m11(2*LENS/H).m20((float)(-2*(BLOCK*eye.x+pan*eye.z/LobbyScene.AWAY)/W)).m21(-2*BLOCK*(eye.y-middle)/H).m23(-1).m32(.05f);
    }
    private void render(Actor left,Actor right) {
        long now=System.nanoTime();
        double dt=Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        boolean wings=left.here() && Wings.enabled && WingRenderer.preparePreview(),aura=left.here() && Auras.enabled && Auras.Param.OPACITY.value>0;
        EffectQuads.prepare(6*2048);
        boolean ready=scenery.prepare();
        shown=ready?Math.min(1,shown+dt*1.9):0;
        int rgb=look.visibleAccent();
        accent.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,0);
        phase+=(float)(dt*.01*Auras.Param.SPEED.value);
        // A skin that is new goes to the graphics card here, which is not possible inside of the pass.
        var mine=left.here()?skin(left):null;
        var other=right.here()?skin(right):null;
        var uniforms=RenderSystem.getDynamicUniforms();
        aim(dt);
        stand(left);
        if (wings) {
            WingRenderer.tick(dt,Wings.style);
            WingRenderer.previewHalo(halo,StudioRenderer.upper(blade,left.view,left.offset,left.limbs),NONE,Wings.style,true);
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova lobby",target.getColorTextureView(),DUSK,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            if (ready) scenery.draw(pass,eye,accent,(float)(time%4096),(float)way,(float)left.flash(),(float)right.flash(),(float)present,place(left),place(right),(float)there);
            if (left.here()) {
                halo.draw(pass);
                body(pass,left,mine,aura?Auras.Param.LIGHT.value*.01f*Auras.Param.OPACITY.value*.01f*.55f:0);
                if (wings) WingRenderer.preview(pass,blade,NONE,Wings.style);
                if (aura) auras.drawStyle(pass,Auras.style,phase,left.view,left.offset);
            }
            if (right.here()) {
                stand(right);
                body(pass,right,other,0);
            }
            if (ready) scenery.light(pass);
        }
    }
    private static GpuTextureView skin(Actor actor) {
        return Minecraft.getInstance().getTextureManager().getTexture(actor.skin.body().texturePath()).getTextureView();
    }
    private void body(RenderPass pass,Actor actor,GpuTextureView skin,float glow) {
        int first=Auras.light(Auras.style,0);
        var pose=actor.limbs;
        actor.pose.set(pose.rightArm,pose.rightOut,pose.leftArm,pose.leftOut,
                  pose.rightLeg,pose.leftLeg,pose.headYaw,pose.headPitch,
                  0,actor.skin.model()==PlayerModelType.SLIM?1:0,actor.height(),(float)(time%4096),
                  (first>>16&255)/255f,(first>>8&255)/255f,(first&255)/255f,glow);
        pass.setPipeline(RenderSystem.getCompiledPipeline(BODY));
        // Whoever is not here is only a projection.
        if (actor.side>0) ghost.set(accent.x,accent.y,accent.z,(float)(1-present));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(actor.view,actor.side>0?ghost:accent,actor.offset,actor.pose));
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,6*6*6*2);
    }
}
