package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** Your own player for the card of the Studio on Home, with the wings and the aura that are on. home.fsh puts it on its stage. */
final class HomeStage {
    /** How the player stands. It breathes, looks at the cursor, waves when the cursor comes and turns around in a new outfit. */
    static final class Figure {
        private static final double WAVE=1.9,TURN=1.15;
        private final StudioRenderer.Pose limbs=new StudioRenderer.Pose();
        private double time,yaw,pitch,wave=WAVE,turn=TURN,calm,size=1;
        private boolean over;

        /** With wings the player is smaller, so that they have room. */
        double size() { return size; }
        void turn() { turn=turn<TURN*.6?turn:0; }
        private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
        private static double smooth(double t) {
            t=Math.clamp(t,0.,1.);
            return t*t*(3-2*t);
        }
        /** The cursor is in the units of the menu, far away without one. */
        void advance(double dt,double px,double py,boolean hovered) {
            time+=dt;
            wave=Math.min(WAVE,wave+dt);
            turn=Math.min(TURN,turn+dt);
            calm=Math.max(0,calm-dt);
            if (hovered && !over && calm==0) {
                wave=0;
                calm=7;
            }
            over=hovered;
            double breath=Math.sin(time*1.9),up=smooth(wave/.32)*(1-smooth((wave-WAVE+.42)/.42)),swing=Math.sin(wave*11)*up;
            var p=limbs;
            // The arm goes up at the side, so that the hand does not hide the face.
            p.rightArm=(float)(.035*breath*(1-up)+.16*up);
            p.rightOut=(float)(.075+.022*breath+2.5*up+.27*swing);
            p.leftArm=(float)(-.035*breath);
            p.leftOut=(float)(.075+.022*breath);
            // The head follows the cursor as far as a neck allows.
            var card=HomePage.CARDS[HomePage.PLAYER];
            double dx=px-card.x()-card.w()*.5,dy=py-card.y()-215,near=px>0?1:0;
            yaw=follow(yaw,near*Math.clamp(Math.atan2(dx,520),-.72,.72)-sway(),dt,6);
            pitch=follow(pitch,near*Math.clamp(-Math.atan2(dy,900),-.36,.30),dt,6);
            p.headYaw=(float)yaw;
            p.headPitch=(float)pitch;
            size=follow(size,Wings.enabled?Math.clamp(2/WingRenderer.top(),.6,.86):1,dt,6);
        }
        private double sway() { return -.30+.13*Math.sin(time*.55); }
        private float yaw() {
            double t=turn/TURN;
            return (float)(sway()+2*Math.PI*t*t*t*(t*(6*t-15)+10));
        }
        private float hop() { return (float)(.16*Math.sin(Math.PI*Math.clamp(turn/.5,0.,1.))); }
    }

    // The picture in the units of the card, see body() in home.fsh.
    private static final int W=480,H=732;
    private static final float FEET=592,BLOCK=232,DISTANCE=6,TILT=.13f;
    private static final double LIMIT=2_200_000;
    private static final long KEEP=8_000_000_000L;
    private static final Optional<Vector4fc> TRANSPARENT=Optional.of(new Vector4f(0,0,0,0));

    private static HomeStage scene;
    private static Figure pending;
    private static Appearance look;

    private final int width,height;
    private final TextureTarget target;
    private final PlayerAuras auras=new PlayerAuras();
    private final Matrix4f projection=new Matrix4f(),view=new Matrix4f(),limbs=new Matrix4f(),blade=new Matrix4f();
    private final Vector4f accent=new Vector4f();
    private static final Vector3f NONE=new Vector3f();
    private final Vector3f offset=new Vector3f();
    private final WingHalo halo=new WingHalo();
    private long lastUse;
    private float phase;

    private HomeStage(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova home",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    }

    /** The page and the player as they are drawn before the GUI of this frame. The unit is one step of the menu in pixels. */
    static TextureSetup submit(Figure figure,TextureSetup page,Appearance style,double unit) {
        double detail=Math.min(2,Math.sqrt(LIMIT/(W*H*unit*unit)));
        int w=Math.max(16,(int)Math.round(W*unit*detail)),h=Math.max(16,(int)Math.round(H*unit*detail));
        if (scene!=null && (scene.width!=w || scene.height!=h)) release();
        if (scene==null) scene=new HomeStage(w,h);
        pending=figure;
        look=style;
        return setup(page);
    }
    /** The same player with another page. */
    static TextureSetup setup(TextureSetup page) {
        var smooth=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var smoke=HomeSmoke.view();
        return new TextureSetup(page.texure0(),scene==null?page.texure0():scene.target.getColorTextureView(),smoke==null?page.texure0():smoke,
                page.sampler0(),scene==null?page.sampler0():smooth,smoke==null?page.sampler0():HomeSmoke.sampler());
    }

    static void renderPending() {
        HomeSmoke.advance();
        if (scene==null) return;
        if (pending==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var figure=pending;
        pending=null;
        scene.render(figure);
    }
    static void close() {
        HomeSmoke.release();
        release();
    }
    static void release() {
        if (scene==null) return;
        scene.target.destroyBuffers();
        scene.halo.close();
        scene=null;
        pending=null;
        WingRenderer.trim();
    }

    private void render(Figure figure) {
        long now=System.nanoTime();
        double dt=Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        var game=Minecraft.getInstance();
        var skin=game.player==null?DefaultPlayerSkin.get(game.getGameProfile()):game.player.getSkin();
        // On the title screen nobody has shown this skin yet. It loads here, because a pass that is open does not allow it.
        var body=game.getTextureManager().getTexture(skin.body().texturePath()).getTextureView();
        boolean wings=Wings.enabled && WingRenderer.preparePreview(),aura=Auras.enabled && Auras.Param.OPACITY.value>0;
        EffectQuads.prepare(6*2048);
        float hop=figure.hop(),scale=(float)(BLOCK*figure.size),lens=2*scale*DISTANCE;
        projection.zero().m00(lens/W).m11(lens/H).m23(-1).m32(.05f);
        view.rotationX(TILT).rotateY(figure.yaw());
        // The middle of the picture looks at this height of the player.
        offset.set(0,0,-DISTANCE).mulTransposeDirection(view).add(0,-(FEET-H*.5f)/scale+hop,0);
        int rgb=look.visibleAccent();
        accent.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,look.light()?1:0);
        phase+=(float)(dt*.01*Auras.Param.SPEED.value);
        float glow=aura?Auras.Param.LIGHT.value*.01f*Auras.Param.OPACITY.value*.01f*.55f:0;
        int first=Auras.light(Auras.style,0);
        var pose=figure.limbs;
        limbs.set(pose.rightArm,pose.rightOut,pose.leftArm,pose.leftOut,
                  0,0,pose.headYaw,pose.headPitch,
                  0,skin.model()==PlayerModelType.SLIM?1:0,hop,0,
                  (first>>16&255)/255f,(first>>8&255)/255f,(first&255)/255f,glow);
        var uniforms=RenderSystem.getDynamicUniforms();
        if (wings) {
            WingRenderer.tick(dt,Wings.style);
            WingRenderer.previewHalo(halo,StudioRenderer.upper(blade,view,offset,pose),NONE,Wings.style,true);
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova home",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            halo.draw(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(StudioRenderer.AVATAR));
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,accent,offset,limbs));
            pass.setUniform("Skin",body,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            EffectQuads.draw(pass,6*6*6*2);
            if (wings) WingRenderer.preview(pass,blade,NONE,Wings.style);
            if (aura) auras.drawStyle(pass,Auras.style,phase,view,offset);
        }
    }
}
