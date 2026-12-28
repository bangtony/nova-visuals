package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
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
 * You in the lobby with everything that you wear, alone or with up to five friends and theirs. For more than two the camera goes back, so
 * that all of them are in the picture. The host of a lobby chooses what is around everybody in it: the winter clearing of LobbyScene, the
 * bay of LobbyBay, the camp of LobbyCamp or the mirror of LobbyMirage. It is the background of the whole Friends page. When something opens beside the players they walk aside. friends.fsh draws the picture.
 */
final class LobbyStage {
    /** One of the players. It breathes, looks around, waves, and falls onto its place when it comes. */
    static final class Actor {
        private static final double WAVE=1.9,FALL=.62,LEAVE=.17;
        final StudioRenderer.Pose limbs=new StudioRenderer.Pose();
        // DynamicUniforms compares with the last objects it has got, so each of them needs its own.
        final Matrix4f view=new Matrix4f(),pose=new Matrix4f();
        final Vector3f offset=new Vector3f();
        private final Vector4f ink=new Vector4f();
        /** Which side of the middle it stands on, -1 or 1. You are on the left. */
        private int side;
        private Costume costume;
        private double time,yaw,pitch,wave=WAVE,calm,come=-1,gone=-1,step,stride,face;
        /** The place, from the middle of the picture in units of the menu, and how fast it changes. Then how far behind the first row. */
        double x,speed;
        private double z,sink;
        /** How much of it is really there. A friend who is offline is only a projection. */
        double real=1;
        /** How far somebody has turned it around. */
        double spin;
        private boolean over;
        PlayerSkin skin;
        /** The cosmetics. */
        Outfit worn=Outfit.NOTHING;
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
        boolean leaves() { return gone>=0; }
        /** Nothing of it can be seen any more, not even its light. */
        boolean away() { return gone>LEAVE+.6; }
        void side(int next) { side=next; }
        /** Stands there at once, before it comes. */
        void set(double x,double z) {
            this.x=x;
            this.z=z;
            speed=sink=0;
        }
        /** Walks to another place. */
        void go(double to,double back,double dt) {
            for (int i=0;i<2;i++) {
                speed+=(46*(to-x)-13.6*speed)*dt*.5;
                x+=speed*dt*.5;
                sink+=(46*(back-z)-13.6*sink)*dt*.5;
                z+=sink*dt*.5;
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
         * The cursor from the corner of the picture, and where in it the player is seen. The attention goes to the other one while something is about to happen. The pair says
         * whether there is another one, and aside that something is open at the right.
         */
        void advance(double dt,double px,double py,double seen,boolean near,boolean hovered,boolean attention,double pair,boolean aside) {
            time+=dt;
            wave=Math.min(WAVE,wave+dt);
            calm=Math.max(0,calm-dt);
            if (come>=0) come+=dt;
            if (gone>=0) gone+=dt;
            double pace=pace();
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
            double glance=pair*(attention?1:smooth((Math.sin(time*.43+side*.8)-.55)/.3)),look=near?Math.clamp(Math.atan2(px-W*.5-seen,620),-.62,.62):.12*Math.sin(time*.5);
            yaw=follow(yaw,Math.clamp(look*(1-glance)-side*.95*glance-turn(),-.95,.95),dt,5);
            pitch=follow(pitch,(near?Math.clamp(Math.atan2(py-330,900),-.30,.36):.02)*(1-glance),dt,5);
            p.headYaw=(float)yaw;
            p.headPitch=(float)pitch;
        }
        /** Two stand a little towards each other, and whoever walks looks where the way goes. */
        double turn() { return face+spin+.05*Math.sin(time*.55+side); }
        /** Since the feet have touched the ground. */
        private double landed() { return come<0 || gone>=0?-1:come-FALL; }
        private double pace() { return Math.min(1,Math.abs(speed)/330); }
        /** Above the ground, in blocks. A short one after the landing gives it weight. */
        float height() {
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
    /** In the sun of the beach, see SceneLight. */
    static final RenderPipeline SUNNY=sunny("beach_avatar",null),
            /** The same in the bay of the lobby. */
            SUNSET=sunny("bay_avatar","BAY");
    private static RenderPipeline sunny(String name,String place) {
        return BeachScene.as(place,RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name)))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/studio_avatar"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/beach_avatar"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Beach",UniformType.UNIFORM_BUFFER)
                    .withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    }
    private static final double LIMIT=17_000_000;
    private static final long KEEP=8_000_000_000L;
    private static final Optional<Vector4fc> DUSK=Optional.of(new Vector4f(.043f,.043f,.075f,1));
    private static final Vector3f NONE=new Vector3f();

    /** What one of the players wears. */
    static final class Costume {
        final WingRenderer.Wearer wings=new WingRenderer.Wearer();
        final WingHalo halo=new WingHalo();
        final CapeRenderer.Wearer cape=new CapeRenderer.Wearer();
        final PlayerAuras auras=new PlayerAuras();
        final JumpPulseRenderer pulses=new JumpPulseRenderer();
        final Matrix4f back=new Matrix4f();
        final Vector3f ground=new Vector3f();
        PlayerTrails.Ring ring;
        Outfit look=Outfit.NOTHING;
        float phase;
        boolean used,closed;

        /** Outside of the pass: files, buffers and the light around the wings. */
        void prepare(Actor actor,double dt) {
            var worn=actor.here()?actor.worn:Outfit.NOTHING;
            var wing=worn.wing()!=null && WingRenderer.preparePreview(worn.wing().style())?worn.wing():null;
            look=new Outfit(wing,worn.cape()!=null && CapeRenderer.logoReady()?worn.cape():null,worn.aura(),worn.trail(),worn.pulse());
            if (look.empty()) return;
            StudioRenderer.upper(back,actor.view,actor.offset,actor.limbs);
            if (wing!=null) {
                wings.tick(dt,wing);
                wings.shine(halo,wing,back,NONE,true);
            }
            if (look.cape()!=null) cape.walk(dt,look.cape(),actor.turn(),actor.height(),4.3*actor.pace(),0,actor.limbs.lean,actor.limbs.rightLeg,actor.limbs.leftLeg);
            else cape.hide();
            if (look.aura()!=null) phase+=(float)(dt*.01*look.aura().speed());
            if (look.trail()!=null) {
                if (ring==null) ring=new PlayerTrails.Ring();
                ring.prepare(look.trail(),dt,actor.offset);
            }
        }
        void solid(RenderPass pass,Actor actor) {
            if (look.cape()!=null) cape.show(pass,look.cape(),back,NONE);
            if (look.wing()!=null) wings.show(pass,look.wing(),back,NONE);
        }
        void light(RenderPass pass,Actor actor) {
            // The wave of the landing, a little above the snow.
            if (look.pulse()!=null) pulses.studio(pass,look.pulse(),actor.view,ground.set(actor.offset).add(0,.02f-actor.height(),0),actor.landed());
            if (look.trail()!=null) ring.draw(pass,actor.view);
            if (look.aura()!=null) auras.drawStyle(pass,look.aura(),phase,actor.view,actor.offset);
        }
        void finish() {
            if (ring!=null) ring.finish();
        }
        void close() {
            closed=true;
            halo.close();
            cape.close();
            pulses.releasePreview();
            if (ring!=null) ring.close();
        }
    }

    private static LobbyStage scene;
    private static Actor own,friend;
    private static Actor[] others;
    private static Appearance look;
    /** Where the cursor pulls the camera, how close the way to the friend is, whether there is
     * one, how far the camera has come, and how far the whole picture has moved aside. */
    private static double pullX,pullY,way,there,inside,pan;
    /** How many blocks further away than usual the camera is, and how far the presents have made room, from 0 to 1. */
    private static double retreat,room;

    private final int width,height;
    private final TextureTarget target;
    private final ArrayList<Costume> costumes=new ArrayList<>();
    private final ArrayList<Actor> cast=new ArrayList<>();
    private final ArrayList<GpuTextureView> skins=new ArrayList<>();
    private final Matrix4f projection=new Matrix4f();
    private final Vector4f accent=new Vector4f();
    private final Vector3f eye=new Vector3f();
    /** What is around the players now, and what comes instead as soon as it is ready. */
    private Scenery scenery,coming;
    private TextureTarget mirror;
    // DynamicUniforms compares with the last objects it has got, so each picture needs its own.
    private final WinterScene.Look view=new WinterScene.Look(),water=new WinterScene.Look();
    private final Matrix4f upside=new Matrix4f();
    private final SceneLight moon=new SceneLight();
    /** The moon of lobby_scene.fsh stands high on the right behind the hills. */
    private static final Vector3f COLD=new Vector3f(.42f,.60f,-.68f),
            /** Where the light comes from in the bay (beach.glsl), at the camp and below the galaxy (space.glsl). */
            DUSKY=new Vector3f(-.300f,.300f,-.905f),FAR=new Vector3f(.430f,.520f,-.738f),HEART=new Vector3f(.10f,.42f,-.90f);

    /** The backgrounds of the lobby. */
    static final int WINTER=0,BEACH=1,PLANET=2,GALAXY=3;
    static final String[] SCENES={"New Year","Beach","Planet","Galaxy"};
    static final MenuIcon[] SCENE_ICONS={MenuIcon.FIR,MenuIcon.PALM,MenuIcon.PLANET,MenuIcon.NEBULA};
    /** One of them: the winter has its own materials, the others share theirs with the title screen. */
    private static final class Scenery {
        final int kind;
        final LobbyScene winter;
        final TitleStage.Scene place;
        Scenery(int kind) {
            this.kind=kind;
            winter=kind==WINTER?new LobbyScene():null;
            place=switch(kind) { case WINTER -> null; case BEACH -> new BeachScene(true); case PLANET -> new SpaceScene(SpaceScene.CAMP); default -> new SpaceScene(SpaceScene.MIRAGE); };
        }
        boolean prepare() { return winter!=null?winter.prepare():place.prepare(); }
        boolean mirrors() { return place!=null && place.mirrors(); }
        void close() {
            if (winter!=null) winter.close();
            else place.close();
        }
    }
    private double time,shown;
    private long lastUse;

    private LobbyStage(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova lobby",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    }

    /** All are drawn before the GUI of this frame. The unit is one step of the menu in pixels. The rest may have gaps. */
    static void submit(Actor left,Actor right,Actor[] rest,Appearance style,double unit,double x,double y,double close,double second,double open,double aside,double back,double wide) {
        double detail=Math.min(2,Math.sqrt(LIMIT/(W*H*unit*unit)));
        int w=Math.max(16,(int)Math.round(W*unit*detail)),h=Math.max(16,(int)Math.round(H*unit*detail));
        if (scene!=null && (scene.width!=w || scene.height!=h)) release();
        if (scene==null) scene=new LobbyStage(w,h);
        own=left;
        friend=right;
        others=rest;
        look=style;
        pullX=x;
        pullY=y;
        way=close;
        there=second;
        retreat=back;
        room=wide;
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
        var rest=others;
        own=friend=null;
        others=null;
        scene.render(left,right,rest);
    }
    static void release() {
        if (scene==null) return;
        scene.target.destroyBuffers();
        scene.moon.free();
        SceneLight.drop();
        for (var costume:scene.costumes) costume.close();
        if (scene.scenery!=null) scene.scenery.close();
        if (scene.coming!=null) scene.coming.close();
        if (scene.mirror!=null) scene.mirror.destroyBuffers();
        scene=null;
        own=friend=null;
        WingRenderer.trim();
    }

    /** Where in the picture the feet are, from its middle, and how large somebody there is. The camera is the one of the last frame. */
    static double screen(Actor actor,double pan,double back) {
        double far=LobbyScene.AWAY+back,eye=scene==null?0:scene.eye.x;
        return LENS/(far-actor.z)*((actor.x-pan)/BLOCK-eye)+LENS/far*eye+pan;
    }
    static double size(Actor actor,double back) { return LobbyScene.AWAY/(LobbyScene.AWAY+back-actor.z); }
    /** How far above the line of the first row the feet are. */
    static double rise(Actor actor,double back) {
        double far=LobbyScene.AWAY+back;
        return BLOCK*LobbyScene.EYE*(1-far/(far-actor.z));
    }

    /** Where somebody stands in the scene, in blocks. */
    private static float place(Actor actor) { return (float)((actor.x-pan)/BLOCK); }
    private void stand(Actor actor) {
        actor.view.rotationY((float)actor.turn());
        actor.offset.set(place(actor)-eye.x,actor.height()-eye.y,(float)actor.z-eye.z).mulTransposeDirection(actor.view);
    }
    /**
     * The camera moves, but the place where the first row stands keeps its place on the card, and so do the words below it. When it goes
     * back it also rises, so that the horizon stays where it is.
     */
    private void aim(double dt) {
        time+=dt;
        double x=.62*pullX+.13*Math.sin(time*.23),y=-.20*pullY+.045*Math.sin(time*.31+1);
        double far=LobbyScene.AWAY+retreat,k=LENS/far;
        eye.set((float)x,(float)(LobbyScene.EYE*far/LobbyScene.AWAY+y),(float)(far+BACK*(1-inside)));
        float middle=FEET-H*.5f;
        projection.zero().m00(2*LENS/W).m11(2*LENS/H).m20((float)(-2*(k*eye.x+pan*eye.z/far)/W)).m21((float)(-2*(k*eye.y-middle)/H)).m23(-1).m32(.05f);
    }
    private void render(Actor left,Actor right,Actor[] rest) {
        long now=System.nanoTime();
        double dt=Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        EffectQuads.prepare(6*2048);
        boolean ready=choose(dt);
        int rgb=look.visibleAccent();
        accent.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,0);
        cast.clear();
        skins.clear();
        cast.add(left);
        cast.add(right);
        for (var one:rest) if (one!=null) cast.add(one);
        // A skin that is new goes to the graphics card here, which is not possible inside of the pass.
        for (int i=0;i<cast.size();i++) skins.add(cast.get(i).here()?skin(cast.get(i)):null);
        var uniforms=RenderSystem.getDynamicUniforms();
        aim(dt);
        for (int i=0;i<costumes.size();i++) costumes.get(i).used=false;
        for (int i=0;i<cast.size();i++) {
            var actor=cast.get(i);
            stand(actor);
            if (actor.costume==null || actor.costume.closed) costumes.add(actor.costume=new Costume());
            actor.costume.used=true;
            actor.costume.prepare(actor,dt);
        }
        for (int i=costumes.size()-1;i>=0;i--) if (!costumes.get(i).used) costumes.remove(i).close();
        if (ready) {
            if (scenery.winter!=null) {
                scenery.winter.begin(eye,accent,(float)(time%4096),(float)way,(float)retreat,(float)room);
                for (int i=0;i<cast.size();i++) {
                    var actor=cast.get(i);
                    scenery.winter.stand(i,place(actor),(float)actor.z,i==1?(float)there:actor.here()?1:0,(float)actor.real,(float)actor.flash());
                }
            } else {
                numbers(view,left,right,width,height,false);
                if (mirror!=null) numbers(water,left,right,mirror.width,mirror.height,true);
            }
            light();
            moon.cast(pass->{
                if (scenery.winter!=null) scenery.winter.cast(pass);
                else scenery.place.cast(pass,view);
                for (int i=0;i<cast.size();i++) if (cast.get(i).here()) body(pass,cast.get(i),skins.get(i),accent,time);
                for (int i=0;i<cast.size();i++) cast.get(i).costume.solid(pass,cast.get(i));
            });
        }
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        var beach=ready && scenery.kind==BEACH?view:null;
        if (ready && mirror!=null) {
            // Everything once more on its head, below the plane at the feet.
            upside.set(projection).translate(0,-2*eye.y,0).scale(1,-1,1);
            try (var pass=encoder.createRenderPass(()->"Nova lobby mirror",mirror.getColorTextureView(),DUSK,mirror.getDepthTextureView(),OptionalDouble.of(0.))) {
                pass.setUniform("Projection",uniforms.writeTransform(upside).slice(0,64));
                water.lens(upside);
                scenery.place.draw(pass,water,null);
                for (int i=0;i<cast.size();i++) if (cast.get(i).here()) body(pass,cast.get(i),skins.get(i),accent,time,beach);
                for (int i=0;i<cast.size();i++) cast.get(i).costume.solid(pass,cast.get(i));
                scenery.place.light(pass,water,false);
            }
        }
        try (var pass=encoder.createRenderPass(()->"Nova lobby",target.getColorTextureView(),DUSK,target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            view.lens(projection);
            if (ready && scenery.winter!=null) scenery.winter.draw(pass,moon);
            else if (ready) scenery.place.draw(pass,view,mirror==null?null:mirror.getColorTextureView());
            for (int i=0;i<cast.size();i++) if (cast.get(i).here()) body(pass,cast.get(i),skins.get(i),accent,time,beach);
            for (int i=0;i<cast.size();i++) cast.get(i).costume.solid(pass,cast.get(i));
        }
        if (ready) moon.breathe(target);
        try (var pass=encoder.createRenderPass(()->"Nova lobby lights",target.getColorTextureView(),Optional.empty(),target.getDepthTextureView(),OptionalDouble.empty())) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            for (int i=0;i<cast.size();i++) cast.get(i).costume.halo.draw(pass);
            for (int i=0;i<cast.size();i++) cast.get(i).costume.light(pass,cast.get(i));
            if (ready && scenery.winter!=null) scenery.winter.light(pass,moon);
            else if (ready) scenery.place.light(pass,view,true);
        }
        if (ready) moon.shine(target);
        for (int i=0;i<cast.size();i++) cast.get(i).costume.finish();
    }
    /** The scene that is wanted. The one before stays until the new one is ready, then it goes into the dark and the new one comes out of it. */
    private boolean choose(double dt) {
        int wanted=Friends.scene();
        if (scenery==null) scenery=new Scenery(wanted);
        if (coming!=null && coming.kind!=wanted) {
            coming.close();
            coming=null;
        }
        if (coming==null && scenery.kind!=wanted) coming=new Scenery(wanted);
        boolean ready=scenery.prepare();
        if (coming!=null) {
            boolean next=coming.prepare();
            if (next || !ready) shown=Math.max(0,shown-dt*4.5);
            else shown=Math.min(1,shown+dt*1.9);
            if (shown==0 && next) {
                scenery.close();
                scenery=coming;
                coming=null;
                ready=true;
            }
        } else shown=ready?Math.min(1,shown+dt*1.9):0;
        boolean mirrors=scenery.mirrors();
        if (mirrors && mirror==null) {
            // The water and the dark glass blur it anyway, so half of the size is enough.
            mirror=new TextureTarget("Nova lobby mirror",Math.max(16,width/2),Math.max(16,height/2),GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        } else if (!mirrors && mirror!=null) {
            mirror.destroyBuffers();
            mirror=null;
        }
        return ready;
    }
    /** What the shaders of the title screen get, and in the last two rows what belongs only to the lobby, see joined.glsl. */
    private void numbers(WinterScene.Look to,Actor left,Actor right,int w,int h,boolean mirrored) {
        to.bay=scenery.kind==BEACH;
        to.light=moon;
        to.color.set(accent.x,accent.y,accent.z,(float)way);
        to.offset.set(-eye.x,-eye.y,-eye.z);
        to.more.zero().m00(1).m01(to.bay?1:0).m03(projection.m11());
        to.numbers.zero().m00((float)(time%4096)).m01(mirrored?1:0).m02(w).m03(h).m10((float)pullX).m11((float)-pullY).m12((float)left.flash()).m13((float)right.flash())
                .m20((float)room).m21((float)retreat).m22((float)there).m30(place(left)).m31((float)left.z).m32(place(right)).m33((float)right.z);
    }
    /** The light of each scene, see SceneLight. */
    private void light() {
        moon.seconds=(float)(time%4096);
        moon.pullX=(float)pullX;
        moon.pullY=(float)-pullY;
        int w=Math.max(16,width/2),h=Math.max(16,height/2);
        if (scenery.kind==BEACH) {
            moon.haze.set(.96f,.70f,.52f);
            moon.shade.set(.070f,.030f,.055f);
            moon.sunX=-.150f;
            moon.sunY=.070f;
            moon.rgb=0xffac5a;
            moon.mist=.14f;
            moon.rays=.20f;
            moon.bounce=.50f;
            moon.flare=.90f;
            moon.glow=.46f;
            moon.from=.80f;
            moon.sky=500;
            moon.turn(DUSKY,-15,-.4f,-19,16,6.4f,7,eye,projection,w,h);
            moon.rows(view.more);
            moon.rows(water.more);
            return;
        }
        if (scenery.kind==PLANET || scenery.kind==GALAXY) {
            boolean camp=scenery.kind==PLANET;
            if (camp) moon.haze.set(.09f,.13f,.30f);
            else moon.haze.set(.20f,.11f,.34f);
            moon.shade.set(.006f,.007f,.022f);
            moon.sunX=camp?.300f:.02f;
            moon.sunY=camp?.215f:.15f;
            moon.rgb=camp?0xd4deff:0xd8b8ff;
            moon.mist=camp?.05f:.10f;
            moon.rays=camp?.06f:.05f;
            moon.bounce=.85f;
            moon.flare=camp?1.40f:0;
            moon.glow=.60f;
            moon.from=.50f;
            moon.sky=500;
            moon.turn(camp?FAR:HEART,-14,-3.4f,-13,15,6.5f,7,eye,projection,w,h);
            moon.rows(view.more);
            moon.rows(water.more);
            return;
        }
        moon.haze.set(.40f,.38f,.62f);
        moon.shade.set(.020f,.018f,.052f);
        moon.sunX=.305f;
        moon.sunY=.236f;
        moon.rgb=0xc4ccff;
        moon.mist=.06f;
        moon.rays=.12f;
        moon.bounce=.30f;
        moon.flare=.26f;
        moon.glow=.42f;
        moon.from=.80f;
        moon.sky=94;
        moon.turn(COLD,-15,-.2f,-20,15,8.5f,6,eye,projection,Math.max(16,width/2),Math.max(16,height/2));
    }
    static GpuTextureView skin(Actor actor) {
        return Minecraft.getInstance().getTextureManager().getTexture(actor.skin.body().texturePath()).getTextureView();
    }
    static void body(RenderPass pass,Actor actor,GpuTextureView skin,Vector4f accent,double time) { body(pass,actor,skin,accent,time,null); }
    /** On the beach the light comes from there. */
    static void body(RenderPass pass,Actor actor,GpuTextureView skin,Vector4f accent,double time,WinterScene.Look beach) {
        var aura=actor.worn.aura();
        int first=aura==null?0:aura.lamp(0);
        float glow=aura==null?0:aura.shine();
        var pose=actor.limbs;
        actor.pose.set(pose.rightArm,pose.rightOut,pose.leftArm,pose.leftOut,
                  pose.rightLeg,pose.leftLeg,pose.headYaw,pose.headPitch,
                  0,actor.skin.model()==PlayerModelType.SLIM?1:0,actor.height(),(float)(time%4096),
                  (first>>16&255)/255f,(first>>8&255)/255f,(first&255)/255f,glow);
        pass.setPipeline(RenderSystem.getCompiledPipeline(beach==null?BODY:beach.bay?SUNSET:SUNNY));
        if (beach!=null) {
            pass.setUniform("Beach",RenderSystem.getDynamicUniforms().writeTransform(beach.more,beach.color,beach.offset,beach.numbers));
            SceneLight.bind(pass);
        }
        // Whoever is not here is only a projection.
        actor.ink.set(accent.x,accent.y,accent.z,(float)(1-actor.real));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(actor.view,actor.ink,actor.offset,actor.pose));
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,6*6*6*2);
    }
}
