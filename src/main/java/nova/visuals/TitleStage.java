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
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * The scene behind the menus of the game, and on the title screen you in everything that you wear: the night before the new year with
 * WinterScene, a summer on a beach with BeachScene, a small planet with SpaceScene, or a violet sky above a dark mirror. All of them show you once more below your feet. It is drawn into the picture of the game before the GUI, so the glass of the buttons shows it. The settings have a small
 * one of their own.
 */
final class TitleStage {
    private static final Identifier CLOUDS_SHADER=id("core/title_clouds"),SKY_SHADER=id("core/title_sky");
    static final RenderPipeline CLOUDS=RenderPipeline.builder().withLocation(id("pipeline/title_clouds"))
            .withVertexShader("core/screenquad").withFragmentShader(CLOUDS_SHADER)
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL)).withCull(false).build();
    static final RenderPipeline SKY=RenderPipeline.builder().withLocation(id("pipeline/title_sky"))
            .withVertexShader("core/screenquad").withFragmentShader(SKY_SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Clouds",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Player",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Mirror",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL)).withCull(false).build();
    private static final Optional<Vector4fc> CLEAR=Optional.of(new Vector4f(0,0,0,0));
    private static final long KEEP=8_000_000_000L;
    /** The player and the winter have at most so many pixels, still more than a 4K screen has. */
    private static final double LIMIT=17_000_000;
    /** They are painted larger than they are shown: so small lamps and needles stay sharp and all edges are smooth. */
    private static final double FINE=2;
    // The camera: how far from the player and how high above the mirror and above the snow.
    private static final float AWAY=6.5f,LOW=.50f,HIGH=.62f,BEACH=1.35f,PLANET=1.70f;
    /** The light of the night, for the player and the ground. */
    private static final int NIGHT=0x9a6cf5,FROST=0xa9c6ff,STARLIGHT=0xb4b8ff,NOON=0xffeed2,EVENING=0xffb27c,MOONLIGHT=0x6f92d8;
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }

    /** What is around the player, built out of blocks. All of it is called by the main thread. */
    interface Scene {
        /** Outside of a pass. False as long as something is on its way. */
        boolean prepare();
        /** Everything that throws a shadow, as the sun sees it. */
        void cast(RenderPass pass,WinterScene.Look look);
        /** Whether the ground shows everything once more. */
        default boolean mirrors() { return true; }
        /** The projection is already set. Without a mirror this is the picture that the ground will show. */
        void draw(RenderPass pass,WinterScene.Look look,GpuTextureView mirror);
        /** Lights and everything small in the air, after the player. */
        void light(RenderPass pass,WinterScene.Look look,boolean all);
        void close();
    }

    /** The one of the screen, the one of the settings, and what both share: the clouds of the Milky Way, or the winter. */
    private static final TitleStage SCREEN=new TitleStage(),PREVIEW=new TitleStage();
    private static TextureTarget clouds;
    private static Scene blockScene;
    private static int built;
    // ---- What is wanted for this frame ----
    private boolean wanted,player;
    private double cursorX,cursorY;
    /** How large a block at the place of the player is, and where the feet are, in parts of the height. */
    private float block,feet;
    private TextureTarget output;

    private LobbyStage.Actor me=new LobbyStage.Actor(0);
    private LobbyStage.Costume costume;
    private TextureTarget blocks,mirror;
    private SceneLight sun;
    private final Vector3f way=new Vector3f();
    /** Repeated in beach.glsl and winter.glsl: where the light comes from by day, in the evening and at night, and in the winter. */
    private static final Vector3f DAY=new Vector3f(-.623f,.744f,.241f),DUSK=new Vector3f(.352f,.302f,-.886f),MOON=new Vector3f(-.458f,.859f,.229f),COLD=new Vector3f(-.42f,.60f,-.68f),
            /** The one of space.glsl. */
            FAR=new Vector3f(-.460f,.505f,-.730f);
    // It does not begin the same way every time.
    private double time=Math.random()*3000,there,dawn,pullX,pullY,fallen=-1,rest=3;
    private float fallX,fallY,fallWay;
    private long last;
    private int width,height;
    private int shown=-1;
    /** How much it is evening and night on the beach. */
    private double evening,midnight;
    private final WinterScene.Look look=new WinterScene.Look(),ice=new WinterScene.Look();
    // DynamicUniforms compares with the last objects it has got, so each draw needs its own.
    private final Matrix4f identity=new Matrix4f(),projection=new Matrix4f(),upside=new Matrix4f(),space=new Matrix4f(),near=new Matrix4f();
    private final Vector4f ink=new Vector4f(),accent=new Vector4f();
    private final Vector3f eye=new Vector3f();
    private TitleStage() {}

    /** Shows the sky in this frame. With the player only on the title screen. */
    static void show(boolean player) {
        var s=SCREEN;
        s.player=player || s.wanted && s.player;
        s.wanted=true;
        var game=Minecraft.getInstance();
        var window=game.getWindow();
        s.cursorX=game.mouseHandler.xpos()/Math.max(1,window.getScreenWidth())*2-1;
        s.cursorY=game.mouseHandler.ypos()/Math.max(1,window.getScreenHeight())*2-1;
        s.block=.200f;
        s.feet=.735f;
    }
    /** The small one for the settings. Null until its first picture is ready. */
    static TextureSetup preview(int w,int h,double x,double y) {
        var s=PREVIEW;
        if (s.output!=null && (s.output.width!=w || s.output.height!=h)) s.free();
        if (s.output==null) {
            s.output=new TextureTarget("Nova title preview",w,h,GpuFormat.RGBA8_UNORM,null);
            s.last=0;
        }
        s.wanted=s.player=true;
        s.cursorX=x;
        s.cursorY=y;
        int scene=Panels.TITLE_SCREEN.scene.value;
        s.block=scene==TitleView.GALAXY?.34f:.262f;
        s.feet=scene==TitleView.GALAXY?.81f:.80f;
        return s.last==0?null:TextureSetup.singleTexture(s.output.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }
    static LobbyStage.Actor me() { return SCREEN.me; }
    /** From 0 to 1, how much of the player has come. */
    static double there() { return SCREEN.there; }
    /** Where a place above the feet of the player is on the screen, in parts of its size. */
    static float screenX() { return .5f+.5f*(SCREEN.projection.m00()*-SCREEN.eye.x/SCREEN.eye.z-SCREEN.projection.m20()); }
    static float screenY(double up) {
        var s=SCREEN;
        return .5f-.5f*(s.projection.m11()*((float)up+s.me.height()-s.eye.y)/s.eye.z-s.projection.m21());
    }

    /** Before the GUI, and before the glass takes its picture. */
    static void renderPending() {
        SCREEN.next();
        PREVIEW.next();
        if (clouds==null && blockScene==null) return;
        boolean nobody=SCREEN.last==0 && PREVIEW.last==0;
        int scene=Panels.TITLE_SCREEN.scene.value;
        // Only the scene that is chosen stays in the memory.
        if (nobody || scene!=TitleView.GALAXY) dropClouds();
        if (nobody || scene!=built) dropBlocks();
    }
    static void release() {
        SCREEN.free();
        PREVIEW.free();
        dropClouds();
        dropBlocks();
    }
    private static void dropBlocks() {
        if (blockScene!=null) blockScene.close();
        blockScene=null;
        SceneLight.drop();
    }
    private static void dropClouds() {
        if (clouds!=null) clouds.destroyBuffers();
        clouds=null;
    }

    private void next() {
        if (!wanted) {
            if (last!=0 && System.nanoTime()-last>KEEP) free();
            return;
        }
        wanted=false;
        render();
    }
    private void free() {
        if (blocks!=null) unstand();
        if (output!=null) output.destroyBuffers();
        if (costume!=null) {
            costume.close();
            WingRenderer.trim();
        }
        costume=null;
        output=null;
        me=new LobbyStage.Actor(0);
        there=dawn=0;
        last=0;
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    private void render() {
        var game=Minecraft.getInstance();
        var main=game.gameRenderer.mainRenderTarget();
        GpuTextureView target=output!=null?output.getColorTextureView():main.getColorTextureView();
        if (target==null) return;
        int w=output!=null?output.width:main.width,h=output!=null?output.height:main.height;
        if (w<16 || h<16) return;
        var view=Panels.TITLE_SCREEN;
        boolean solid=view.scene.value!=TitleView.GALAXY,beach=view.beach(),planet=view.planet();
        if (view.scene.value!=shown) {
            // The other scene comes out of the dark.
            shown=view.scene.value;
            dawn=0;
            if (blocks!=null) unstand();
        }
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        double speed=view.speed.value*.01;
        time+=dt*speed;
        boolean moves=view.show.on(TitleView.PARALLAX);
        pullX=follow(pullX,moves?Math.clamp(cursorX,-1.,1.):0,dt,3.2);
        pullY=follow(pullY,moves?Math.clamp(cursorY,-1.,1.):0,dt,3.2);

        width=w;
        height=h;
        // The hours of the beach go over into each other.
        double low=view.hours.value==TitleView.SUNSET?1:0,dark=view.hours.value==TitleView.MIDNIGHT?1:0;
        evening=dawn==0?low:follow(evening,low,dt,2.6);
        midnight=dawn==0?dark:follow(midnight,dark,dt,2.6);
        int rgb=beach?hour():planet?STARLIGHT:solid?FROST:view.colors.value==TitleView.OWN?view.tint.rgb():NIGHT;
        accent.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,0);
        boolean ready=true;
        if (solid) {
            if (blockScene!=null && built!=view.scene.value) dropBlocks();
            if (blockScene==null) blockScene=beach?new BeachScene():planet?new SpaceScene():new WinterScene();
            built=view.scene.value;
            ready=blockScene.prepare();
        } else if (clouds==null) paint(main.height);
        if (ready) dawn=Math.min(1,dawn+dt/.9);

        // The camera follows the cursor and is never quite still. The player nearly keeps the place on the screen.
        float high=beach?BEACH:planet?PLANET:solid?HIGH:LOW;
        eye.set((float)(.62*pullX+.10*Math.sin(time*.23)),(float)(high-.13*pullY+.015*Math.sin(time*.31+1)),AWAY);
        float lens=block*AWAY*2,down=(1-feet)*2-1;
        projection.zero().m00(lens*h/w).m11(lens).m23(-1).m32(.05f);
        projection.m20(.80f*projection.m00()*-eye.x/AWAY).m21(-(down+lens*(high+.35f*(eye.y-high))/AWAY));

        boolean stand=player && view.show.on(TitleView.PLAYER);
        people(stand,dt);
        if (solid) {
            if (blocks==null || wide!=w || tall!=h) stand(w,h,blockScene.mirrors());
            if (ready) {
                numbers(look,blocks,false);
                numbers(ice,mirror,true);
                sunny(blockScene);
            }
            frame(target,view.light.value*.01f);
        } else {
            if (me.here()) {
                if (blocks==null || wide!=w || tall!=h) stand(w,h,true);
                figure(null);
            } else if (blocks!=null && !player) unstand();
            comet(view.show.on(TitleView.COMETS)?dt*Math.max(.3,speed):-1);
            sky(target,view.light.value*.01f);
        }
        if (costume!=null) costume.finish();
    }
    /** The color of the light on the player at this hour. */
    private int hour() {
        int c=0;
        for (int s=0;s<24;s+=8) c|=(int)Math.clamp(Math.round((NOON>>s&255)*(1-evening-midnight)+(EVENING>>s&255)*evening+(MOONLIGHT>>s&255)*midnight),0,255)<<s;
        return c;
    }
    /** What the winter or the beach has to know for the screen or for its mirror. */
    private void numbers(WinterScene.Look to,TextureTarget picture,boolean mirrored) {
        var view=Panels.TITLE_SCREEN;
        int rgb=view.tint.rgb();
        to.color.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,view.lamps.value);
        to.offset.set(-eye.x,-eye.y,-eye.z);
        to.more.zero().m00(view.show.on(TitleView.COMETS)?1:0).m01((float)evening).m02((float)midnight).m03(projection.m11());
        to.numbers.zero().m00((float)(time%4096)).m01(mirrored?1:0).m02(picture.width).m03(picture.height).m10((float)pullX).m11((float)-pullY)
                .m12(me.here()?(float)Math.clamp(1-me.height()*1.4,.25,1.):0).m13((float)me.flash());
    }
    private void frame(GpuTextureView target,float light) {
        near.zero().m00((float)(time%4096)).m01(light).m02((float)(dawn*dawn*(3-2*dawn))).m03(output!=null?1:0).m10(width).m11(height).m12(Panels.TITLE_SCREEN.beach()?.45f:Panels.TITLE_SCREEN.planet()?.7f:1);
        ink.set(0,0,0,0);
        space.zero();
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova title frame",target,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(WinterScene.FRAME));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(space,ink,eye,near));
            pass.setUniform("Scene",blocks.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    /** The picture of the clouds, which stays as it is. */
    private static void paint(int rows) {
        // About one point for every pixel of the screen.
        int size=Math.clamp(rows*2L,1024,2560);
        clouds=new TextureTarget("Nova title clouds",size,size*2/3,GpuFormat.RGBA8_UNORM,null);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova title clouds",clouds.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(CLOUDS));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(),new Vector4f(),new Vector3f(),new Matrix4f()));
            pass.draw(3,1,0,0);
        }
    }
    private void sky(GpuTextureView target,float light) {
        boolean figure=me.here() && blocks!=null;
        space.zero().m00((float)pullX).m01((float)-pullY).m02(Panels.TITLE_SCREEN.colors.value==TitleView.OWN?1:0);
        near.zero().m00((float)(time%4096)).m01(projection.m11()).m02((float)width/height).m03(height)
                .m10(projection.m20()).m11(projection.m21()).m12(light).m13((float)(dawn*dawn*(3-2*dawn)))
                .m20((float)fallen).m21(fallX).m22(fallY).m23(fallWay)
                .m30(1-feet).m31(me.here()?(float)Math.clamp(1-me.height()*1.4,.25,1.):0).m32((float)me.flash()).m33(output!=null?1:0);
        ink.set(accent.x,accent.y,accent.z,figure?1:0);
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        try (var pass=encoder.createRenderPass(()->"Nova title",target,Optional.empty())) {
            var soft=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            pass.setPipeline(RenderSystem.getCompiledPipeline(SKY));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(space,ink,eye,near));
            pass.setUniform("Clouds",clouds.getColorTextureView(),soft);
            pass.setUniform("Player",(figure?blocks:clouds).getColorTextureView(),soft);
            pass.setUniform("Mirror",(figure?mirror:clouds).getColorTextureView(),soft);
            pass.draw(3,1,0,0);
        }
    }
    /** Every few seconds a star falls. A negative time takes it away. */
    private void comet(double dt) {
        if (dt<0) {
            fallen=-1;
            return;
        }
        if (fallen>=0) {
            fallen+=dt/1.05;
            if (fallen>1.25) {
                fallen=-1;
                rest=3.5+6*Math.random();
            }
        } else if ((rest-=dt)<=0) {
            fallen=0;
            fallWay=Math.random()<.5?-1:1;
            fallX=(float)(-fallWay*(.45+.95*Math.random()));
            fallY=(float)(.72+.42*Math.random());
        }
    }

    // ---- The player ----
    private int wide,tall;
    private void stand(int w,int h,boolean twice) {
        if (blocks!=null) unstand();
        double detail=Math.min(FINE,Math.sqrt(LIMIT/((double)w*h)));
        int bw=Math.max(16,(int)Math.round(w*detail)),bh=Math.max(16,(int)Math.round(h*detail));
        blocks=new TextureTarget("Nova title player",bw,bh,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        mirror=new TextureTarget("Nova title mirror",twice?bw:16,twice?bh:16,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        wide=w;
        tall=h;
    }
    private void unstand() {
        blocks.destroyBuffers();
        mirror.destroyBuffers();
        blocks=mirror=null;
        if (sun!=null) sun.free();
        sun=null;
    }
    /** The player comes and goes in a light, as in the lobby. */
    private void people(boolean stand,double dt) {
        if (stand && dawn>.35) {
            if (me.leaves()) {
                double spin=me.spin;
                me=new LobbyStage.Actor(0);
                me.spin=spin;
            }
            me.arrive();
        } else if (!stand) me.leave();
        there=me.here() && !me.leaves()?Math.min(1,there+dt/.9):Math.max(0,there-dt/.15);
        var worn=Outfit.own();
        me.skin=Lobby.mine(Minecraft.getInstance());
        // Trails and jump waves belong to the world.
        me.worn=worn.trail()==null && worn.pulse()==null?worn:new Outfit(worn.wing(),worn.cape(),worn.aura(),null,null);
        // Where the head is on the screen, in the units in which the player looks around.
        double unit=height*block/270,x=(cursorX*.5+.5)*width-width*.5,y=(cursorY*.5+.5)*height-(feet-1.62*block)*height;
        me.advance(dt,Studio.W*.5+x/unit,330+y/unit,0,true,false,false,0,false);
        me.view.rotationY((float)me.turn());
        me.offset.set(-eye.x,me.height()-eye.y,-eye.z).mulTransposeDirection(me.view);
        if (costume==null) costume=new LobbyStage.Costume();
        costume.prepare(me,dt);
    }
    /** How this scene is lit. The hours of the beach go over into each other. */
    private void light(Scene scene) {
        float low=(float)evening,dark=(float)midnight,day=Math.max(0,1-low-dark);
        sun.seconds=(float)(time%4096);
        sun.pullX=(float)pullX;
        sun.pullY=(float)-pullY;
        if (scene instanceof SpaceScene) {
            sun.haze.set(.09f,.13f,.30f);
            sun.shade.set(.006f,.007f,.022f);
            sun.sunX=-.330f;
            sun.sunY=.205f;
            sun.rgb=0xd4deff;
            sun.mist=.05f;
            sun.rays=.06f;
            sun.bounce=.85f;
            // The sun of space has the large flare of a photo, see scene_flare.fsh.
            sun.flare=1.46f;
            sun.glow=.60f;
            sun.from=.50f;
            sun.sky=500;
            sun.turn(FAR,-8.5f,-3.4f,-4,8.5f,3.2f,6,eye,projection,width,height);
            sun.rows(look.more);
        } else if (scene instanceof BeachScene) {
            way.set(DAY).mul(day).fma(low,DUSK).fma(dark,MOON);
            sun.haze.set(.60f*day+.96f*low+.075f*dark,.82f*day+.70f*low+.125f*dark,.95f*day+.52f*low+.26f*dark);
            sun.shade.set(.020f*day+.070f*low+.004f*dark,.050f*day+.030f*low+.010f*dark,.085f*day+.055f*low+.028f*dark);
            sun.sunX=-.235f*day+.225f*low-.215f*dark;
            sun.sunY=.262f*day+.062f*low+.235f*dark;
            sun.rgb=color(0xfff0d0,0xffac5a,0xb4d2ff,low,dark);
            sun.mist=.15f;
            sun.rays=.17f*day+.20f*low+.13f*dark;
            sun.bounce=.34f*day+.50f*low+.75f*dark;
            sun.flare=.85f*day+low+.34f*dark;
            sun.glow=.36f*day+.46f*low+.75f*dark;
            sun.from=.84f*day+.80f*low+.42f*dark;
            sun.sky=500;
            sun.turn(way,-15,-.4f,-19,15,6.4f,5.2f,eye,projection,width,height);
            sun.rows(look.more);
            sun.rows(ice.more);
        } else {
            sun.haze.set(.16f,.20f,.40f);
            sun.shade.set(.008f,.013f,.040f);
            sun.sunX=-.290f;
            sun.sunY=.345f;
            sun.rgb=0xb4ccff;
            sun.mist=.075f;
            sun.rays=.12f;
            sun.bounce=.80f;
            sun.flare=.30f;
            sun.glow=.58f;
            sun.from=.52f;
            sun.sky=99;
            sun.turn(COLD,-15,-.2f,-21,17,8.8f,5,eye,projection,width,height);
        }
    }
    private static int color(int noon,int low,int dark,float evening,float midnight) {
        int c=0;
        for (int s=0;s<24;s+=8) c|=Math.clamp(Math.round((noon>>s&255)*Math.max(0,1-evening-midnight)+(low>>s&255)*evening+(dark>>s&255)*midnight),0,255)<<s;
        return c;
    }
    /** A scene of blocks with its light: the shadows, the picture for the mirror, the scene, and what SceneLight adds to it. */
    private void sunny(Scene scene) {
        EffectQuads.prepare(6*2048);
        if (sun==null) sun=new SceneLight();
        look.light=ice.light=sun;
        var skin=me.here()?LobbyStage.skin(me):null;
        light(scene);
        sun.cast(pass->{
            scene.cast(pass,look);
            if (skin!=null) {
                LobbyStage.body(pass,me,skin,accent,time);
                costume.solid(pass,me);
            }
        });
        upside.set(projection).translate(0,-2*eye.y,0).scale(1,-1,1);
        if (scene.mirrors()) draw(mirror,upside,skin,true,scene);
        var uniforms=RenderSystem.getDynamicUniforms();
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        try (var pass=encoder.createRenderPass(()->"Nova title scene",blocks.getColorTextureView(),CLEAR,blocks.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            look.lens(projection);
            scene.draw(pass,look,mirror.getColorTextureView());
            if (skin!=null) {
                LobbyStage.body(pass,me,skin,accent,time,scene instanceof BeachScene?look:null);
                costume.solid(pass,me);
            }
        }
        sun.breathe(blocks);
        try (var pass=encoder.createRenderPass(()->"Nova title lights",blocks.getColorTextureView(),Optional.empty(),blocks.getDepthTextureView(),OptionalDouble.empty())) {
            pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
            if (skin!=null) {
                costume.halo.draw(pass);
                costume.light(pass,me);
            }
            scene.light(pass,look,true);
        }
        sun.shine(blocks);
    }
    /** The player and what is around, first as the ground shows them. */
    private void figure(Scene scene) {
        EffectQuads.prepare(6*2048);
        var skin=me.here()?LobbyStage.skin(me):null;
        // Everything once more on its head, below the plane at the feet.
        upside.set(projection).translate(0,-2*eye.y,0).scale(1,-1,1);
        draw(mirror,upside,skin,true,scene);
        draw(blocks,projection,skin,false,scene);
    }
    private void draw(TextureTarget target,Matrix4f lens,GpuTextureView skin,boolean mirrored,Scene scene) {
        var uniforms=RenderSystem.getDynamicUniforms();
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova title player",target.getColorTextureView(),CLEAR,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",uniforms.writeTransform(lens).slice(0,64));
            (mirrored?ice:look).lens(lens);
            if (scene!=null) scene.draw(pass,mirrored?ice:look,mirrored?null:mirror.getColorTextureView());
            if (skin!=null) {
                // The light around the wings can be drawn only once.
                if (!mirrored) costume.halo.draw(pass);
                LobbyStage.body(pass,me,skin,accent,time,scene instanceof BeachScene?look:null);
                costume.solid(pass,me);
            }
            if (skin!=null) costume.light(pass,me);
            if (scene!=null) scene.light(pass,mirrored?ice:look,!mirrored);
        }
    }
}