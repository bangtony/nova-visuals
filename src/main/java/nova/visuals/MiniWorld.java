package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryUtil;

/**
 * A small piece of land for the live previews of features that change the camera, the light or the world. It is made of the
 * blocks of the game. Every scene shows what the real code does with the settings of this moment.
 */
final class MiniWorld {
    private static final Identifier WORLD=Identifier.fromNamespaceAndPath("nova_visuals","core/mini_world"),
            BODY=Identifier.fromNamespaceAndPath("nova_visuals","core/mini_player");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/mini_world"))
            .withVertexShader(WORLD).withFragmentShader(WORLD)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Sprite",GpuFormat.RG32_FLOAT)
                    .addAttribute("Tint",GpuFormat.RGBA8_UNORM)
                    .addAttribute("Light",GpuFormat.RGBA8_UNORM).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    static final RenderPipeline PLAYER=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/mini_player"))
            .withVertexShader(BODY).withFragmentShader(BODY)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    enum Scene {
        LIGHT, BLUR, ZOOM, FREELOOK, PLAYER, SPAWNER, BEACON, FALL, RUN, HIT, TNT, CART, RADIUS, REGION, CHUNKS, ANGLE, GLOW, VIEW, ARMS, SHOT, BOXES, CHORUS, NAME, RIVAL, CLUTTER, FOG, WEATHER, EXECUTION, DOMAIN, CLONES, CHIDORI, HOLLOW, ASPECT, CONFIG, ACOUSTICS;
        private int land() {
            return switch(this) {
                case SPAWNER -> DUNGEON;
                case BEACON -> ISLAND_BEACON;
                case TNT -> ISLAND_TNT;
                case ACOUSTICS -> ISLAND_SOUND;
                case CART -> ISLAND_CART;
                case CHUNKS -> ISLAND_CHUNKS;
                case FOG, CONFIG -> VALLEY;
                default -> ISLAND;
            };
        }
        private boolean marked() { return this==SPAWNER || this==BEACON || this==RADIUS || this==REGION || this==CHORUS; }
    }

    /** The stage of these windows. */
    static final int W=696,H=200;
    private static final int ISLAND=0,ISLAND_BEACON=1,DUNGEON=2,ISLAND_TNT=3,ISLAND_CART=4,ISLAND_CHUNKS=5,VALLEY=6,ISLAND_SOUND=7;
    private static final long KEEP=6_000_000_000L;
    private static final float FOV=70;
    private static final Optional<Vector4fc> EMPTY=Optional.of(new Vector4f(0,0,0,0)),SOLID=Optional.of(new Vector4f(0,0,0,1));

    private static MiniWorld world;
    /** The seconds of the falling player and the height from which the drop began. */
    private static double fallen;
    private static float drop;

    private final Land[] lands=new Land[8];
    private TextureTarget target;
    /** The large picture of the valley at half its size: 16 points for a pixel of the screen, so that no edge has steps. */
    private TextureTarget half;
    private Scene scene,wanted;
    private boolean light;
    /** The config whose valley is shown, see Scene.CONFIG. */
    static ConfigScene config;
    private int accent;
    private final HandStage hands=new HandStage();
    private TextureTarget layer;
    /** The layer has the player of this scene. */
    private boolean fronted;
    /** Where the opponent stands on the stage. */
    private float stand;
    /** How much wider everything is on the stage of Aspect Ratio. Zero before its first picture. */
    private float across;
    private final HandHighlight.Passes glow=new HandHighlight.Passes();
    private long lastUse,previous;
    private double time;
    private float shown;
    private Object marked;
    // New ones for every picture: the game compares the inputs of a draw with those of the next one.
    private Matrix4f projection,view;
    private final Vector3f eye=new Vector3f();
    private float yaw,pitch;
    private final Vector3f stageEye=new Vector3f(),stageGoal=new Vector3f();
    private final Zoom.Lens lens=new Zoom.Lens();
    private final MotionBlur.Motion motion=new MotionBlur.Motion();
    private final MotionBlur.Passes passes=new MotionBlur.Passes();
    private final ZoneOverlay.Layer zone=new ZoneOverlay.Layer("Nova zone preview");

    private final ChorusZone.Look chorus=new ChorusZone.Look();
    private final FogStage air=new FogStage();

    private MiniWorld() {}

    // ---- The window ----
    /** Shows the scene on the stage of a settings window and asks for its next picture. */
    static void preview(GuiGraphicsExtractor g,Scene scene,double opacity,Appearance style) {
        var game=Minecraft.getInstance();
        if (world==null) world=new MiniWorld();
        var m=world;
        long now=System.nanoTime();
        if (m.scene!=scene || now-m.lastUse>400_000_000L) {
            m.scene=scene;
            m.shown=0;
            m.time=0;
            m.lens.part=1;
            m.motion.stop();
            m.passes.forget();
            m.chorus.forget();
            m.air.begin();
            m.follow[1]=0;
            m.fronted=false;
            m.stand=0;
            m.across=0;
            drop=0;
            fallen=0;
        }
        m.lastUse=now;
        m.light=style.light();
        m.accent=style.visibleAccent();
        var pose=new Matrix3x2f(g.pose());
        double unit=pose.m00*game.getWindow().getGuiScale();
        // The picture is averaged down, that keeps the edges of the blocks smooth.
        int pw=scene==Scene.ARMS?SwingEditor.PW:scene==Scene.CONFIG?ConfigPreview.W:W,ph=scene==Scene.ARMS?SwingEditor.PH:scene==Scene.CONFIG?ConfigPreview.H:H;
        boolean fine=scene==Scene.CONFIG;
        int w=fine?Math.clamp(2*(int)Math.round(2*pw*unit),64,3840):Math.clamp((int)Math.round(2*pw*unit),64,2784),h=Math.max(16,w*ph/pw);
        if (fine) h&=~1;
        if (m.target!=null && (m.target.width!=w || m.target.height!=h)) {
            m.target.destroyBuffers();
            m.target=null;
            m.passes.close();
            m.dropHalf();
        }
        if (m.target==null) {
            m.target=new TextureTarget("Nova preview world",w,h,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
            m.shown=0;
        }
        m.wanted=scene;
        if (scene!=Scene.ARMS && !m.land(scene).ready()) return;
        m.shown=Math.min(1,m.shown+.05f+(float)Math.clamp((now-m.previous)*1e-9/.22,0.,.2));
        var setup=TextureSetup.singleTexture((fine && m.half!=null?m.half:m.target).getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        WindowFrame.draw(setup,pose.translate(scene==Scene.ARMS?SwingEditor.PX:scene==Scene.CONFIG?ConfigPreview.X:32,scene==Scene.ARMS?SwingEditor.PY:Menu.STAGE_Y),0,pw,ph,pw,ph,22,(int)Math.round(255*opacity*m.shown*m.shown*(3-2*m.shown)));
    }
    /** How far the player of the last scene has fallen, in blocks. Zero while standing. */
    static float drop() { return drop; }

    static final float TNT_X=20.5f,TNT_Y=7,TNT_Z=19.5f,CART_X=21.5f,CART_Y=7,CART_Z=17.5f;
    /** Where a place of the scene is in the window. False when it is not on the stage, 1 is its edge. */
    static boolean place(double x,double y,double z,float edge,HudSpace.Spot out) {
        var m=world;
        if (m==null || m.view==null || m.scene==null) return false;
        var v=m.view.transformDirection(new Vector3f((float)(x-m.eye.x),(float)(y-m.eye.y),(float)(z-m.eye.z)));
        out.far=v.length();
        if (v.z>-.08f) return false;
        float across=m.projection.m00()*v.x/-v.z,down=m.projection.m11()*v.y/-v.z;
        out.x=32+W*(across*.5f+.5f);
        out.y=Menu.STAGE_Y+H*(down*.5f+.5f);
        out.depth=-v.z;
        out.block=Math.abs(m.projection.m11())*H*.5f/-v.z;
        return Math.abs(across)<=edge && Math.abs(down)<=edge;
    }
    /** The player of the scene alone, over what a window has drawn above the stage. */
    static void front(GuiGraphicsExtractor g,double opacity) {
        var m=world;
        if (m==null || m.layer==null || !m.fronted) return;
        var pose=new Matrix3x2f(g.pose());
        g.nextStratum();
        int alpha=(int)Math.round(255*opacity*smooth(m.shown));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(TrackerPipelines.text,
                TextureSetup.singleTexture(m.layer.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
                pose,32,Menu.STAGE_Y,32+W,Menu.STAGE_Y+H,0,1,0,1,alpha<<24|0xffffff,null));
    }
    /** How far a place is to the right of the view, clockwise. */
    static double turn(double x,double z) {
        var m=world;
        return m==null?0:Math.IEEEremainder(Math.atan2(x-m.eye.x,-(z-m.eye.z))-m.yaw,Math.TAU);
    }

    static void renderPending() {
        if (world==null) return;
        if (world.wanted==null) {
            if (System.nanoTime()-world.lastUse>KEEP) release();
            return;
        }
        var scene=world.wanted;
        world.wanted=null;
        world.render(scene);
    }
    private void dropHalf() {
        if (half!=null) half.destroyBuffers();
        half=null;
    }
    private void halve() {
        var copy=RenderSystem.getCompiledPipelineNullable(MotionBlur.CAPTURE);
        if (copy==null) return;
        if (half==null) half=new TextureTarget("Nova preview half",target.width/2,target.height/2,GpuFormat.RGBA8_UNORM,null);
        // The copy leaves the alpha alone.
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview half",half.getColorTextureView(),SOLID)) {
            pass.setPipeline(copy);
            pass.setUniform("InSampler",target.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    static void release() {
        if (world==null) return;
        world.dropHalf();
        if (world.target!=null) world.target.destroyBuffers();
        world.passes.close();
        world.zone.close();
        world.hands.close();
        world.glow.close();
        world.air.close();
        if (world.layer!=null) world.layer.destroyBuffers();
        for (var land:world.lands) if (land!=null) land.close();
        world=null;
        Panels.PREDICTION.previewClosed();
        Panels.EXECUTION.previewClosed();
        Panels.SUKUNA.previewClosed();
        Panels.RASENGAN.previewClosed();
        Panels.CHIDORI.previewClosed();
        Panels.HOLLOW.previewClosed();
        Panels.CUSTOM_HITBOX.previewClosed();
    }

    // ---- The scenes ----
    private void look(float x,float y,float z,double yaw,double pitch) {
        eye.set(x,y,z);
        this.yaw=(float)yaw;
        this.pitch=(float)pitch;
    }
    /** The camera looks at a place from here. */
    private void look(float x,float y,float z,float tx,float ty,float tz) {
        double dx=tx-x,dy=ty-y,dz=tz-z;
        look(x,y,z,Math.atan2(dx,-dz),Math.atan2(-dy,Math.hypot(dx,dz)));
    }
    /** The camera stands on a circle around a place. */
    private void around(float x,float y,float z,double angle,double down,double far) {
        double flat=Math.cos(down)*far;
        look((float)(x-Math.sin(angle)*flat),(float)(y+Math.sin(down)*far),(float)(z+Math.cos(angle)*flat),angle,down);
    }
    static double smooth(double t) {
        t=Math.clamp(t,0.,1.);
        return t*t*(3-2*t);
    }

    static final float GROUND=7;
    private static final float EYES=1.62f;
    /** The light and the sky: above, at the horizon, on the blocks. */
    private static final float[][] NIGHT={{.010f,.014f,.034f},{.045f,.060f,.115f},{.115f,.135f,.225f}},
            EVENING={{.090f,.115f,.255f},{.560f,.375f,.385f},{.560f,.520f,.600f}},
            DAY={{.300f,.520f,.900f},{.700f,.840f,.985f},{.960f,.960f,.940f}},
            DUSK={{.020f,.028f,.080f},{.095f,.110f,.215f},{.430f,.455f,.630f}},
            CAVE={{.030f,.031f,.038f},{.044f,.045f,.055f},{0,0,0}};

    private void render(Scene scene) {
        if (scene==Scene.ARMS) {
            previous=System.nanoTime();
            if (!hands.prepare()) return;
            var lens=new Matrix4f().zero().m00(1.428f*target.height/target.width).m11(-1.428f).m23(-1).m32(.05f);
            var projection=RenderSystem.getDynamicUniforms().writeTransform(lens).slice(0,64);
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova swing preview",
                    target.getColorTextureView(),EMPTY,target.getDepthTextureView(),OptionalDouble.of(0.))) {
                hands.draw(pass,projection,new Matrix4f(),true,Panels.HANDS_3D.editor.phase,1);
            }
            return;
        }
        var land=land(scene);
        long now=System.nanoTime();
        double dt=Math.clamp((now-previous)*1e-9,0.,.05);
        previous=now;
        if (!land.prepare()) return;
        time+=dt;
        float fov=FOV,split=0,before=.5f,after=.5f,night=0,haze=11,wide=6,cx=MIDDLE,cz=MIDDLE,day=1;
        float[][] sky=light?DAY:EVENING;
        double way=0;
        switch (scene) {
            case LIGHT -> {
                sky=NIGHT;
                around(17,8.2f,12.5f,.10+.16*Math.sin(time*.42),.40,16.5);
                fov=44;
                // Both sides of the switch, the border goes slowly to and fro.
                split=(float)(.5+.24*Math.sin(time*.55));
                before=Minecraft.getInstance().options.gamma().get().floatValue();
                after=Fullbright.brightness(before);
                night=Fullbright.nightVision(0);
            }
            case BLUR -> {
                if (MotionBlur.mode==3) {
                    float z=(float)(23+6.5*Math.cos(time*1.55));
                    way=Math.abs(z-eye.z);
                    look(21.5f,GROUND+EYES+.6f,z,.02,.03);
                } else look(19.5f,GROUND+EYES,22.5f,.05+.95*Math.sin(time*1.35),.02+.05*Math.sin(time*.7));
            }
            case ZOOM -> {
                look(17.2f,GROUND+EYES+.2f,27.5f,23.6f,8.7f,15.5f);
                double round=time%5.2;
                fov*=lens.follow(round>.9 && round<3.3?Zoom.values[0]:1,now);
            }
            case FREELOOK -> around(20.5f,GROUND+1.45f,20.5f,1.9*Math.sin(time*.62),.20+.10*Math.sin(time*.9),Freelook.options[1]?3.7:.35);
            case ASPECT -> {
                around(20.5f,GROUND+1.05f,20.5f,.55*Math.sin(time*.4),.16,4.4);
                float goal=Panels.ASPECT_RATIO.stretch();
                across=across==0?goal:across+(goal-across)*(float)(1-Math.exp(-9*dt));
            }
            case PLAYER -> look(20.5f+.10f*(float)Math.sin(time*.8),GROUND+EYES,17.6f+FakePlayer.distance,.06*Math.sin(time*.55),.10);
            case SPAWNER -> {
                sky=CAVE;
                around(8.5f,1.55f,8.8f,.42*Math.sin(time*.36),.66,11.2);
                fov=42;
                haze=60;
                before=after=1.6f;
            }
            case BEACON -> {
                // The thin walls are easier to see before a dark sky.
                if (!light) sky=DUSK;
                around(17.5f,8.7f,19.2f,.52+.26*Math.sin(time*.30),.34,24);
                fov=44;
                haze=13;
            }
            case FALL -> fall(dt);
            case RUN -> {
                around(20.3f,GROUND+.95f,20.3f,.34*Math.sin(time*.31),.36,8.4);
                fov=40;
                // As fast as in the game, with and without the feature.
                boolean fast=Panels.AUTO_SPRINT.where.on(AutoSprint.LAND);
                pace+=((fast?1:0)-pace)*(float)(1-Math.exp(-5*dt));
                double speed=4.317+(5.612-4.317)*pace;
                walked+=speed*dt;
            }
            case HIT -> {
                look(20.5f+.06f*(float)Math.sin(time*.9),GROUND+EYES,17.6f+2.9f,.03*Math.sin(time*.6),.13);
                fov=50;
            }
            case TNT -> {
                around(TNT_X,GROUND+.95f,TNT_Z,.40*Math.sin(time*.33),.26,6.6);
                fov=40;
            }
            case CART -> {
                look(20.5f,GROUND+EYES+.4f,24.2f,1.2*Math.sin(time*.55),.16);
                fov=46;
            }
            case ACOUSTICS -> {
                around(21.5f,GROUND+1.06f,20.5f,.14+.105*Math.sin(time*.42),.30,7.6);
                fov=29;
                haze=18;
                if (!light) sky=DUSK;
            }
            case RADIUS -> {
                around(20.5f,GROUND+.4f,20.5f,-.12+.26*Math.sin(time*.34),.44,12.5);
                if (!light) sky=DUSK;
                fov=38;
            }
            case CHUNKS -> {
                around(17.5f,GROUND-1.4f,17.5f,.42+.30*Math.sin(time*.26),.40,36);
                haze=15;
                fov=38;
            }
            case ANGLE -> {
                look(17.2f,GROUND+EYES+.2f,27.5f,.24+.10*Math.sin(time*.4),.10);
                fov=CustomFov.shown(time);
            }
            case SHOT -> {
                around(21.2f,GROUND+1.75f,20.1f,-1.12+.16*Math.sin(time*.31),.16,10.4);
                fov=30;
            }
            case BOXES -> {
                around(20.7f,GROUND+.95f,17.8f,.10+.42*Math.sin(time*.34),.14,6.4);
                fov=30;
            }
            case CHORUS -> {
                jump(dt);
                // The camera goes softly after the player, up to the roof as well.
                float ease=follow[1]==0?1:(float)(1-Math.exp(-dt*2.6));
                for (int i=0;i<3;i++) follow[i]+=(at[i]+(i==1?1.1f:i==2?-2.6f:0)-follow[i])*ease;
                around(follow[0],follow[1],follow[2],-.34+.20*Math.sin(time*.27),.60,15.5);
                if (!light) sky=DUSK;
                fov=36;
                haze=14;
            }
            case NAME -> {
                look(20.5f+.16f*(float)Math.sin(time*.7),GROUND+1.30f,17.6f+3.5f,.05*Math.sin(time*.45),-.06);
                fov=52;
            }
            case CLUTTER -> {
                look(20.5f+.10f*(float)Math.sin(time*.7),GROUND+1.05f,17.6f+4.6f,.03*Math.sin(time*.45),.02);
                fov=46;
            }
            case RIVAL -> {
                float goal=EnemyPanel.figureX();
                stand=stand==0?goal:stand+(goal-stand)*(float)(1-Math.exp(-dt*7));
                // 190 pixels for a block: the head and the chest fill the stage.
                fov=30;
                float far=(float)(H/(2*Math.tan(Math.toRadians(fov)*.5)*190));
                look(EnemyPanel.RIVAL_X-(stand-W*.5f)/190+.05f*(float)Math.sin(time*.8),GROUND+1.42f+.02f*(float)Math.sin(time*1.1),EnemyPanel.RIVAL_Z+far,0,0);
            }
            case FOG, CONFIG -> {
                boolean own=scene==Scene.CONFIG;
                air.hold(own?config:null);
                air.step(dt);
                look(FogValley.X,FogValley.Y,FogValley.Z,-Math.PI/2+.10*Math.sin(time*.21),.035+.012*Math.sin(time*.33));
                fov=own?58:41;
                sky=air.sky;
                cx=FogValley.X;
                cz=FogValley.Z;
                haze=118;
                wide=(float)FogValley.FAR-119;
                day=air.code();
                before=after=.35f;
            }
            case WEATHER -> {
                around(20.9f,GROUND+1.55f,19.6f,-.18+.16*Math.sin(time*.23),.27,12.2);
                fov=36;
                haze=60;
                walked+=3.4*dt;
                double turn=walked/RING;
                Panels.ATMOSPHERE.sampleStep(walked,20.3+RING*Math.cos(turn),20.3+RING*Math.sin(turn),(float)(turn+Math.PI/2));
            }
            case EXECUTION -> {
                Panels.EXECUTION.stage(dt,stageEye,stageGoal);
                fov=Panels.EXECUTION.stageFov();
                look(20.5f+stageEye.x,GROUND+stageEye.y,17.6f+stageEye.z,20.5f+stageGoal.x,GROUND+stageGoal.y,17.6f+stageGoal.z);
            }
            case DOMAIN, CLONES, CHIDORI, HOLLOW -> {
                fov=scene==Scene.HOLLOW?Panels.HOLLOW.stage(dt,stageEye,stageGoal):scene==Scene.CHIDORI?Panels.CHIDORI.stage(dt,stageEye,stageGoal):scene==Scene.CLONES?Panels.RASENGAN.stage(dt,stageEye,stageGoal):Panels.SUKUNA.stage(dt,stageEye,stageGoal);
                look(20.5f+stageEye.x,GROUND+stageEye.y,17.6f+stageEye.z,20.5f+stageGoal.x,GROUND+stageGoal.y,17.6f+stageGoal.z);
            }
            case GLOW, VIEW, ARMS -> look(17.2f,GROUND+EYES+.2f,27.5f,.40+.05*Math.sin(time*.5),.34);
            case REGION -> {
                around(22.5f,GROUND+2.3f,11.5f,.48+.24*Math.sin(time*.30),.34,24);
                if (!light) sky=DUSK;
                fov=40;
            }
        }
        float aspect=scene==Scene.CONFIG?(float)ConfigPreview.W/ConfigPreview.H:(float)W/H,f=(float)(1/Math.tan(Math.toRadians(fov)*.5));
        // Upside down, as a picture of the menu.
        projection=new Matrix4f().zero().m00(f/aspect*(scene==Scene.ASPECT?across:1)).m11(-f).m23(-1).m32(.05f);
        view=new Matrix4f().rotationX(pitch).rotateY(yaw);
        var offset=new Vector3f(-eye.x,-eye.y,-eye.z);
        if (scene.marked()) mark(scene);
        boolean held=(scene==Scene.ANGLE || scene==Scene.GLOW || scene==Scene.VIEW || scene==Scene.ARMS || scene==Scene.SHOT || scene==Scene.CONFIG) && hands.prepare();
        if (scene==Scene.SHOT) Panels.PREDICTION.stage(time,eye.x,eye.y,eye.z);
        if (scene==Scene.BOXES) Panels.CUSTOM_HITBOX.stage(time,eye.x,eye.y,eye.z);
        zone.prepare();
        EffectQuads.prepare(6*Math.max(land.quads,72));
        var game=Minecraft.getInstance();
        boolean weather=scene==Scene.WEATHER && land.open!=null && Panels.ATMOSPHERE.stage(land,land.open,SIDE,dt,new Matrix4f(projection).mul(view),eye.x,eye.y,eye.z,
                target.width,target.height,light?.9f:-.09f,sky[2]);
        if (scene==Scene.EXECUTION) Panels.EXECUTION.stagePrepare(new Matrix4f(projection).mul(view),view,stageEye,light?1:.80f,aspect);
        if (scene==Scene.DOMAIN) Panels.SUKUNA.stagePrepare(new Matrix4f(projection).mul(view),view,stageEye,light?1:.80f,aspect);
        if (scene==Scene.CLONES) Panels.RASENGAN.stagePrepare(new Matrix4f(projection).mul(view),view,stageEye,light?1:.80f,aspect);
        if (scene==Scene.CHIDORI) Panels.CHIDORI.stagePrepare(new Matrix4f(projection).mul(view),view,stageEye,light?1:.80f,aspect);
        if (scene==Scene.HOLLOW) Panels.HOLLOW.stagePrepare(new Matrix4f(projection).mul(view),view,stageEye,light?1:.80f,aspect);
        var uniforms=RenderSystem.getDynamicUniforms();
        var written=uniforms.writeTransform(projection).slice(0,64);
        var numbers=new Matrix4f().m00(sky[0][0]).m01(sky[0][1]).m02(sky[0][2]).m03(before)
                .m10(sky[1][0]).m11(sky[1][1]).m12(sky[1][2]).m13(after)
                .m20(sky[2][0]).m21(sky[2][1]).m22(sky[2][2]).m23(night)
                .m30(split*target.width).m31(scene.land()==VALLEY?air.stars:sky==NIGHT?1:sky==EVENING?.35f:0).m32(haze).m33((float)(time%3600));
        var middle=new Vector4f(cx,cz,wide,day);
        // A texture may only be loaded while nothing is being drawn.
        if (scene==Scene.PLAYER) dress(FakePlayer.options[2],FakePlayer.armorMode);
        else if (scene==Scene.ASPECT || scene==Scene.FALL || scene==Scene.FREELOOK || scene==Scene.RUN || scene==Scene.RADIUS || scene==Scene.ACOUSTICS || scene==Scene.CHORUS || scene==Scene.NAME || scene==Scene.WEATHER) dress(true,0);
        else if (scene==Scene.CLUTTER) dress(false,0);
        else if (scene==Scene.HIT) dress(false,0);
        else if (scene==Scene.RIVAL) dress(false,1);
        else if (scene==Scene.SHOT || scene==Scene.BOXES) {
            dress(false,0);
            other=body;
            otherSlim=slim;
            dress(true,0);
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview world",target.getColorTextureView(),EMPTY,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("Projection",written);
            var atlas=game.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,middle,offset,numbers));
            pass.setVertexBuffer(0,land.buffer.slice());
            if (land.pieces==null) EffectQuads.draw(pass,6*land.rain);
            else pieces(pass,land,middle,offset,numbers);
            float lit=light?1:.80f;
            if (scene==Scene.FREELOOK && Freelook.options[1])
                player(pass,20.5f,GROUND,20.5f,(float)Math.PI,0,0,.42f*(float)Math.sin(time*5.2),lit);
            if (scene==Scene.ASPECT) player(pass,20.5f,GROUND,20.5f,(float)Math.PI,0,.05f*(float)Math.sin(time*1.7),.03f*(float)Math.sin(time*1.7),lit);
            if (scene==Scene.PLAYER) {
                // Without the option it looks where it was placed.
                float turn=FakePlayer.options[0]?-yaw:.75f,breath=(float)Math.sin(time*1.7);
                player(pass,20.5f,GROUND,17.6f,turn,0,.05f*breath,.03f*breath,lit);
            }
            if (scene==Scene.NAME || scene==Scene.CLUTTER) player(pass,20.5f,GROUND,17.6f,.10f*(float)Math.sin(time*.6),.22f*(float)Math.sin(time*.9),.04f,.03f*(float)Math.sin(time*1.7),lit);
            if (scene==Scene.FALL) player(pass,20.5f,GROUND,20.5f,.3f,0,-.55f,.03f,lit);
            if (scene==Scene.RUN) {
                double turn=walked/RING;
                float stride=(.72f+.34f*pace)*(float)Math.cos(walked/.215*.6662*.5);
                player(pass,20.3f+RING*(float)Math.cos(turn),GROUND,20.3f+RING*(float)Math.sin(turn),(float)-turn,0,.04f,stride,lit);
            }
            if (scene==Scene.HIT) {
                // Every hit throws the player back a little and lets them flash.
                double since=HitCounter.struck();
                red=(float)(since<.26?.8*(1-since/.26):0);
                player(pass,20.5f,GROUND,17.6f-.30f*(float)IconMotion.arch(since/.6),0,0,.04f,.03f+.25f*(float)IconMotion.arch(since/.5),lit);
                red=0;
            }
            if (scene==Scene.RIVAL) rival(pass,lit);
            if (scene==Scene.EXECUTION) Panels.EXECUTION.stageDraw(pass);
            if (scene==Scene.ACOUSTICS)
                player(pass,17.5f,GROUND,20.5f,1.22f,.09f*(float)Math.sin(time*1.6),.14f,.03f*(float)Math.sin(time*2),lit);
            if (scene==Scene.RADIUS) {
                player(pass,20.5f,GROUND,20.5f,.9f+.2f*(float)Math.sin(time*.5),0,.05f,.04f*(float)Math.sin(time*1.7),lit);
                offset=new Vector3f(20.5f-eye.x,GROUND+.03f-eye.y,20.5f-eye.z);
            }
            if (scene==Scene.SHOT) {
                aim=(float)Math.PI/2-Prediction.pitch(time);
                player(pass,Prediction.BOW_X,GROUND,Prediction.BOW_Z,Prediction.bodyTurn(time),0,Prediction.pitch(time),.05f,lit);
                aim=0;
                if (held) hands.bow(pass,written,new Matrix4f(view).translate(-eye.x,-eye.y,-eye.z),Prediction.bow(time),Prediction.ahead(time),lit);
                body=other;
                slim=otherSlim;
                player(pass,Prediction.GOAL_X,GROUND,Prediction.GOAL_Z,0,.25f*(float)Math.sin(time*.8),.04f,.03f*(float)Math.sin(time*1.7),lit);
                Panels.PREDICTION.stage(pass,written,view);
            }
            if (scene==Scene.BOXES) {
                for (int i=0;i<2;i++) {
                    player(pass,CustomHitbox.STAND[i][0],GROUND,CustomHitbox.STAND[i][1],CustomHitbox.turn(i,time),CustomHitbox.head(i,time),CustomHitbox.nod(i,time),
                            .03f*(float)Math.sin(time*1.7+i),lit);
                    body=other;
                    slim=otherSlim;
                }
                Panels.CUSTOM_HITBOX.stage(pass,written,view);
            }
            if (scene==Scene.CHORUS) {
                player(pass,at[0],at[1],at[2],at[3],0,at[5],at[4],lit);
                ChorusZone.draw(pass,written,view,new Vector3f(-eye.x,SPOTS_Y-eye.y,-eye.z),zone,Panels.CHORUS_PREVIEW,chorus,at[0],at[1]-SPOTS_Y,at[2],time);
            } else if (scene.marked()) zone.draw(pass,written,view,offset);
            if (held && scene!=Scene.GLOW && scene!=Scene.VIEW && scene!=Scene.SHOT && scene!=Scene.CONFIG) hands(pass,scene,aspect,lit);
        }
        if (scene==Scene.DOMAIN) Panels.SUKUNA.stageDraw(target);
        if (scene==Scene.CLONES) Panels.RASENGAN.stageDraw(target);
        if (scene==Scene.CHIDORI) Panels.CHIDORI.stageDraw(target);
        if (scene==Scene.HOLLOW) Panels.HOLLOW.stageDraw(target);
        if (scene==Scene.WEATHER) {
            // The snow lies on the ground, and only then somebody walks there.
            if (weather) Panels.ATMOSPHERE.sampleGround(target);
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview walker",target.getColorTextureView(),Optional.empty(),
                    target.getDepthTextureView(),OptionalDouble.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(PLAYER));
                pass.setUniform("Projection",written);
                double turn=walked/RING;
                player(pass,20.3f+RING*(float)Math.cos(turn),GROUND,20.3f+RING*(float)Math.sin(turn),(float)-turn,0,.04f,.62f*(float)Math.cos(walked/.215*.6662*.5),light?1:.80f);
            }
            if (weather) Panels.ATMOSPHERE.sampleAir(target);
        }
        if (held && scene==Scene.GLOW) {
            // The hands come from their own layer, as in the game.
            layer();
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview hands",layer.getColorTextureView(),EMPTY,
                    layer.getDepthTextureView(),OptionalDouble.of(0.))) { hands(pass,scene,aspect,light?1:.80f); }
            glow.draw(Panels.HAND_HIGHLIGHT,layer.getColorTextureView(),target.getColorTextureView(),target.width,target.height,target.height/(float)H*1.15f,false);
        }
        if (held && scene==Scene.VIEW) {
            var own=Panels.VIEW_MODEL;
            own.stage();
            var projection=lens(1,0,0,70,aspect);
            // The chosen hand comes last and has a line around it.
            for (int i=0;i<2;i++) {
                int which=i==0?1-own.chosen():own.chosen();
                layer();
                try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview hand",layer.getColorTextureView(),EMPTY,
                        layer.getDepthTextureView(),OptionalDouble.of(0.))) { hands.sword(pass,projection,own.stage(which,sway()),which==0?1:-1,light?1:.80f); }
                glow.draw(i==0?ViewModel.PLAIN:own.edge(),layer.getColorTextureView(),target.getColorTextureView(),target.width,target.height,target.height/(float)H*1.15f,false);
            }
        }
        fronted=scene==Scene.RIVAL && TargetCard.anchored && TargetCard.behind;
        if (fronted) {
            layer();
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview player",layer.getColorTextureView(),EMPTY,
                    layer.getDepthTextureView(),OptionalDouble.of(0.))) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(PLAYER));
                pass.setUniform("Projection",written);
                rival(pass,light?1:.80f);
            }
        }
        if (scene.land()==VALLEY) {
            air.fog(target,written,view,eye,land.surface);
            // The rain comes after the fog. Its threads would be holes in it.
            if (air.wet>.02f) try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova preview rain",target.getColorTextureView(),Optional.empty(),
                    target.getDepthTextureView(),OptionalDouble.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
                pass.setUniform("Projection",written);
                var atlas=game.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
                pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
                pass.setVertexBuffer(0,land.buffer.slice());
                float fall=(float)(time*17%FogValley.RAIN);
                int drops=Math.round((land.quads-land.rain)*Math.min(1,air.wet));
                for (int i=0;i<2;i++) {
                    pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,middle,new Vector3f(offset).add(0,i*FogValley.RAIN-fall,0),numbers));
                    EffectQuads.draw(pass,land.rain,drops);
                }
            }
        }
        // The hand is closer than the fog and the rain.
        if (held && scene==Scene.CONFIG) try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova config hand",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            hands.draw(pass,lens(1,0,0,70,aspect),sway(),false,0,.35f+.65f*Math.clamp(sky[2][1],0,1));
        }
        if (scene==Scene.CONFIG) halve();
        if (scene==Scene.BLUR) {
            motion.step((float)dt,(float)Math.toDegrees(yaw),(float)Math.toDegrees(pitch),way);
            passes.draw(target.getColorTextureView(),target.width,target.height,motion);
        }
    }

    private void layer() {
        if (layer!=null && layer.width==target.width && layer.height==target.height) return;
        if (layer!=null) layer.destroyBuffers();
        layer=new TextureTarget("Nova preview layer",target.width,target.height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    }
    /** The opponent in the window of the enemy tracker. Every blow of its fight throws them back a little. */
    private void rival(RenderPass pass,float lit) {
        double since=EnemyPanel.Sample.struck;
        red=(float)(since<.26?.8*(1-since/.26):0);
        flash=1.6f*red;
        player(pass,EnemyPanel.RIVAL_X,GROUND,EnemyPanel.RIVAL_Z-.16f*(float)IconMotion.arch(since/.5),.10f*(float)Math.sin(time*.6),
                .16f*(float)Math.sin(time*.9),.04f,.03f*(float)Math.sin(time*1.7)+.14f*(float)IconMotion.arch(since/.5),lit);
        red=flash=0;
    }

    // ---- The hands of the first person ----
    private void hands(RenderPass pass,Scene scene,float aspect,float lit) {
        float angle=scene==Scene.ANGLE?Panels.CUSTOM_FOV.hands.value:70;
        float near=scene==Scene.ANGLE?1:1.55f,right=scene==Scene.ANGLE?0:-.24f,up=scene==Scene.ANGLE?0:.66f;
        double blow=(time%3.5-1.9)/.42;
        float swing=blow>0 && blow<1?(float)blow:0;
        hands.draw(pass,lens(near,right,up,angle,aspect),sway(),false,swing,lit);
    }
    private static com.mojang.renderpearl.api.buffers.GpuBufferSlice lens(float near,float right,float up,float angle,float aspect) {
        float f=(float)(1/Math.tan(Math.toRadians(angle)*.5));
        return RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f().zero().m00(f*near/aspect).m11(-f*near).m20(-right).m21(up).m23(-1).m32(.05f)).slice(0,64);
    }
    private Matrix4f sway() {
        return new Matrix4f().translate(.010f*(float)Math.sin(time*1.5),.012f*(float)Math.sin(time*2.1),0).rotateZ(.012f*(float)Math.sin(time*1.1));
    }

    // ---- The land comes in piece by piece ----
    private static final int PIECE=9,ACROSS=4,PIECES=ACROSS*ACROSS;
    private void pieces(RenderPass pass,Land land,Vector4f middle,Vector3f offset,Matrix4f numbers) {
        var uniforms=RenderSystem.getDynamicUniforms();
        var on=Panels.CHUNK_ANIMATOR;
        int style=on.style.value;
        final double each=.042,hold=1.5,out=.45;
        double seconds=on.time.value*.1,in=each*26+seconds,t=time%(in+hold+out);
        EffectQuads.draw(pass,0,land.pieces[0]);
        // Water lies over everything solid.
        for (int water=0;water<2;water++) for (int i=0;i<PIECES;i++) {
            int first=land.pieces[water*PIECES+i],count=land.pieces[water*PIECES+i+1]-first;
            if (count==0) continue;
            float x=(i%ACROSS+.5f)*PIECE,z=(i/ACROSS+.5f)*PIECE;
            double part=t<in+hold?(t-each*Math.hypot(x-20,z-22))/seconds:1-(t-in-hold)/out,seen=ChunkAnimator.shown(part);
            if (seen<=0) continue;
            float left=(float)ChunkAnimator.left(part),way=left*on.from.value*.45f,size=style==ChunkAnimator.GROW?1-left:1;
            var place=new Vector3f(offset);
            if (style==ChunkAnimator.RISE) place.y-=way;
            else if (style==ChunkAnimator.DROP) place.y+=way;
            else if (style==ChunkAnimator.GLIDE) {
                float dx=x-eye.x,dz=z-eye.z,far=Math.max(1,(float)Math.hypot(dx,dz));
                place.add(dx/far*way,0,dz/far*way);
            } else {
                if (size<.01f) continue;
                // The shader has no size, so the camera comes closer instead.
                place.add(x*(1-size),0,z*(1-size)).div(size);
            }
            var own=new Matrix4f(numbers);
            own.m32((float)(numbers.m32()*seen-26*(1-seen)));
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(new Matrix4f(view).scale(size),middle,place,own));
            EffectQuads.draw(pass,first,count);
        }
    }

    /** The circle of the runner. */
    private static final float RING=2.7f;
    private double walked;
    private float pace=1,red;
    /** More red than the picture has, for armor that has none. */
    private float flash;
    /** How high both arms are held in front of the body. Zero lets them hang. */
    private float aim;

    /** Where the player of the chorus fruit is: the place, the turn, the step and the nod. */
    private final float[] at=new float[6],follow=new float[3];
    private static final float[][] JUMPS={{21.2f,GROUND,22.4f},{22.5f,GROUND+6,11.5f},{18.4f,GROUND,17.2f}};
    private int jumped=-1;
    /** Walks a little, eats the fruit and is somewhere else. */
    private void jump(double dt) {
        final double round=4.6;
        int n=(int)(time/round)%JUMPS.length;
        double t=time%round,walk=smooth((t-.9)/1.9),eat=t<3.2?0:t-3.2;
        if (n!=jumped) {
            jumped=n;
            chorus.again();
        }
        var spot=JUMPS[n];
        boolean left=n==1;
        at[0]=spot[0]+(left?-2.2f:2.2f)*(float)walk;
        at[1]=spot[1];
        at[2]=spot[2];
        at[3]=(float)((left?-1:1)*Math.PI/2*(1-smooth((t-2.8)/.4))*smooth((t-.5)/.4))+.35f;
        at[4]=(float)(.62*Math.sin(t*9.5)*Math.sin(Math.PI*Math.clamp((t-.9)/1.9,0.,1.)));
        at[5]=.05f+(float)(eat==0?0:.18*smooth(eat/.2)+.07*Math.sin(eat*24));
        chorus.step(Panels.CHORUS_PREVIEW,true,dt,false);
    }

    /** From high above onto the head of a player, with the gravity of the game. Then it waits and rises again. */
    private void fall(double dt) {
        final double top=16,air=1.62,rest=.95,rise=1.9;
        fallen+=dt;
        double round=air+rest+rise+.5,t=fallen%round,height;
        if (t<air) {
            // Every tick the speed grows by .08 and loses two percent.
            double ticks=t*20,down=3.92*(ticks+49.5*(Math.pow(.98,ticks)-1));
            height=Math.max(0,top-down);
            drop=(float)(top-height);
        } else if (t<air+rest) {
            height=0;
            drop=(float)top;
        } else {
            height=top*smooth((t-air-rest)/rise);
            drop=0;
        }
        float back=1.15f+(float)(height*.10),y=GROUND+EYES+.55f+(float)height;
        look(20.5f+.12f*(float)Math.sin(time*.7),y,20.5f+back,20.5f,GROUND+1.55f,20.5f);
    }

    /** The volume of the feature around the block of this scene, made by the code that shows it in the world. */
    private void mark(Scene scene) {
        record Spawner(int settings,int accent) {}
        record Beacon(int color,int opacity,boolean fill) {}
        record Field(Scene scene,int color,int opacity) {}
        if (scene==Scene.RADIUS || scene==Scene.REGION) {
            var key=scene==Scene.RADIUS?new Field(scene,Panels.ITEM_RADIUS.rgb(),Panels.ITEM_RADIUS.strength())
                    :new Field(scene,Panels.REGION_HELPER.rgb(),Panels.REGION_HELPER.strength());
            if (key.equals(marked)) return;
            marked=key;
            var out=new ZoneOverlay.Builder();
            if (scene==Scene.RADIUS) ItemRadius.emit(out,3.6f,key.color,key.opacity);
            else RegionHelper.emit(out,17,GROUND+.03f,6,28,GROUND+6.6f,17,key.color,key.opacity);
            zone.upload(out.build(0,0,0));
            return;
        }
        if (scene==Scene.CHORUS) {
            var land=lands[ISLAND];
            if (land==marked) return;
            marked=land;
            zone.upload(land.spots);
            return;
        }
        if (scene==Scene.SPAWNER) {
            var key=new Spawner(SpawnerZone.settings(),accent);
            if (key.equals(marked)) return;
            marked=key;
            var out=new ZoneOverlay.Builder();
            SpawnerZone.emit(out,8,2,8,lands[DUNGEON].cells,accent,key.settings);
            zone.upload(out.build(0,0,0));
            return;
        }
        var key=new Beacon(BeaconRange.custom>=0?BeaconRange.custom:accent&0xffffff,BeaconRange.opacity,BeaconRange.options[0]);
        if (key.equals(marked)) return;
        marked=key;
        var out=new ZoneOverlay.Builder();
        // The land is smaller than the range, so the picture shows it smaller too.
        BeaconRange.emit(out,BEACON_X,GROUND+1,BEACON_Z,8.5f,5,key.color,key.opacity,key.fill,1);
        zone.upload(out.build(0,0,0));
    }

    // ---- Players ----
    private static Identifier armor(String name,boolean leggings) {
        return Identifier.withDefaultNamespace("textures/entity/equipment/humanoid"+(leggings?"_leggings/":"/")+name+".png");
    }
    private static final EquipmentSlot[] WORN={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    /** The cuboids that each piece covers: head, body, arms, legs. */
    private static final int[] PARTS={1,2|4|8,2|16|32,16|32};

    private final String[] materials=new String[WORN.length];
    private final Identifier[] pieces=new Identifier[WORN.length];
    private final GpuTextureView[] armor=new GpuTextureView[WORN.length];
    private GpuTextureView body,other;
    private boolean slim,otherSlim;
    /** What the player of this scene wears. Outside of a render pass. */
    private void dress(boolean own,int mode) {
        var game=Minecraft.getInstance();
        var textures=game.getTextureManager();
        var skin=!own?DefaultPlayerSkin.getDefaultSkin():Lobby.mine(game);
        body=textures.getTexture(skin.body().texturePath()).getTextureView();
        slim=skin.model()==PlayerModelType.SLIM;
        for (int i=0;i<WORN.length;i++) {
            var name=mode==0?null:mode==1?"diamond":mode==2?"netherite":worn(WORN[i]);
            if (!Objects.equals(name,materials[i])) {
                materials[i]=name;
                var picture=name==null?null:armor(name,i==2);
                pieces[i]=picture!=null && game.getResourceManager().getResource(picture).isPresent()?picture:null;
            }
            armor[i]=pieces[i]==null?null:textures.getTexture(pieces[i]).getTextureView();
        }
    }

    private void player(RenderPass pass,float x,float y,float z,float turn,float headYaw,float headPitch,float swing,float lit) {
        var uniforms=RenderSystem.getDynamicUniforms();
        var place=new Vector3f(x-eye.x,y-eye.y,z-eye.z);
        var color=new Vector4f(lit*(1+flash),lit*(1-.55f*red),(light?lit:lit*1.06f)*(1-.55f*red),1);
        pass.setPipeline(RenderSystem.getCompiledPipeline(PLAYER));
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,color,place,new Matrix4f().zero()
                .m00(swing).m01(swing*1.1f).m02(headYaw).m03(headPitch)
                .m10(slim?1:0).m13(64).m20(turn).m21(aim)));
        pass.setUniform("Skin",body,nearest);
        EffectQuads.draw(pass,72*6);
        for (int i=0;i<WORN.length;i++) {
            if (armor[i]==null) continue;
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,color,place,new Matrix4f().zero()
                    .m00(swing).m01(swing*1.1f).m02(headYaw).m03(headPitch)
                    .m11(i==2?.5f:1).m12(PARTS[i]).m13(32).m20(turn).m21(aim)));
            pass.setUniform("Skin",armor[i],nearest);
            EffectQuads.draw(pass,36*6);
        }
    }
    /** The material of what you wear yourself. */
    private static String worn(EquipmentSlot slot) {
        var player=Minecraft.getInstance().player;
        var worn=player==null?null:player.getItemBySlot(slot).get(DataComponents.EQUIPPABLE);
        return worn==null || worn.slot()!=slot || worn.assetId().isEmpty()?null:worn.assetId().get().identifier().getPath();
    }

    // ---- The land ----
    private Land land(Scene scene) {
        int i=scene.land();
        return lands[i]==null?lands[i]=new Land(i):lands[i];
    }

    /** Finished blocks on the graphics card. They are built in the background once. */
    private static final class Land {
        private final Future<Builder> job;
        private static final int PART=512*1024;
        private GpuBuffer buffer,filling;
        private int quads;
        private byte[] cells;
        private ZoneOverlay.Mesh spots;
        /** Where the quads of every piece begin, first the solid ones. Null for a land that stays in one piece. */
        private int[] pieces;
        /** Where the quads of the rain begin. The end for a land without any. */
        private int rain;
        private short[] surface;
        /** What lies under the open sky, see WeatherGround. */
        private ByteBuffer open;
        private boolean closed;
        private Builder coming;
        private int sent;

        Land(int kind) {
            var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            var sprites=new TextureAtlasSprite[Sprite.values().length];
            for (var sprite:Sprite.values())
                sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(java.util.Locale.ROOT)));
            job=Workers.POOL.submit(()->new Builder(kind,sprites).build());
        }
        boolean ready() { return buffer!=null; }
        /** Main thread, outside of a render pass. */
        boolean prepare() {
            if (buffer!=null) return true;
            if (closed || !job.isDone()) return false;
            var device=RenderSystem.getDevice();
            if (coming==null) {
                try { coming=job.get(); }
                catch (Exception failed) {
                    closed=true;
                    return false;
                }
                filling=device.createBuffer(()->"Nova preview land",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,4L*coming.at);
            }
            var done=coming;
            // A large land goes to the graphics card in parts, one in a frame.
            int part=Math.min(PART,done.at-sent);
            ByteBuffer bytes=MemoryUtil.memAlloc(4*part);
            try {
                bytes.asIntBuffer().put(done.data,sent,part);
                device.createCommandEncoder().writeToBuffer(filling.slice(4L*sent,4L*part),bytes);
            } finally { MemoryUtil.memFree(bytes); }
            sent+=part;
            if (sent<done.at) return false;
            buffer=filling;
            filling=null;
            coming=null;
            quads=done.at/(4*Builder.VERTEX);
            cells=done.cells;
            spots=done.spots;
            pieces=done.pieces;
            rain=done.rain<0?quads:done.rain;
            surface=done.surface;
            open=done.top;
            return true;
        }
        void close() {
            closed=true;
            job.cancel(false);
            if (buffer!=null) buffer.close();
            if (filling!=null) filling.close();
            buffer=filling=null;
            coming=null;
        }
    }

    enum Sprite {
        GRASS_BLOCK_TOP, GRASS_BLOCK_SIDE, DIRT, STONE, COBBLESTONE, MOSSY_COBBLESTONE, STONE_BRICKS, OAK_PLANKS, SPRUCE_PLANKS, OAK_LOG, OAK_LOG_TOP,
        OAK_LEAVES, WATER_STILL, GLASS, DIRT_PATH_TOP, DIRT_PATH_SIDE, SAND, LANTERN, REDSTONE_TORCH, SHORT_GRASS, POPPY, DANDELION, SPAWNER, IRON_BLOCK,
        TNT_TOP, TNT_SIDE, TNT_BOTTOM, RAIL, HOPPER_OUTSIDE, HOPPER_INSIDE,
        BEACON, OBSIDIAN, DIAMOND_ORE, GOLD_ORE, OAK_DOOR_BOTTOM, OAK_DOOR_TOP, WHITE_CONCRETE, NOTE_BLOCK
    }
    private enum Block {
        AIR, GRASS(Sprite.GRASS_BLOCK_TOP,Sprite.GRASS_BLOCK_SIDE,Sprite.DIRT), DIRT(Sprite.DIRT), STONE(Sprite.STONE), COBBLE(Sprite.COBBLESTONE),
        MOSSY(Sprite.MOSSY_COBBLESTONE), BRICKS(Sprite.STONE_BRICKS), PLANKS(Sprite.OAK_PLANKS), ROOF(Sprite.SPRUCE_PLANKS),
        LOG(Sprite.OAK_LOG_TOP,Sprite.OAK_LOG,Sprite.OAK_LOG_TOP), LEAVES(Sprite.OAK_LEAVES), WATER(Sprite.WATER_STILL), GLASS(Sprite.GLASS),
        PATH(Sprite.DIRT_PATH_TOP,Sprite.DIRT_PATH_SIDE,Sprite.DIRT), SAND(Sprite.SAND), TNT(Sprite.TNT_TOP,Sprite.TNT_SIDE,Sprite.TNT_BOTTOM), IRON(Sprite.IRON_BLOCK), DIAMOND(Sprite.DIAMOND_ORE), NOTE(Sprite.NOTE_BLOCK), GOLD(Sprite.GOLD_ORE),
        LANTERN, POST, TORCH, PLANT(Sprite.SHORT_GRASS), POPPY(Sprite.POPPY), DANDELION(Sprite.DANDELION), SPAWNER(Sprite.SPAWNER), BEACON, DOOR, DOOR_TOP, RAIL, CART;

        final Sprite top,side,bottom;
        Block() { this(null); }
        Block(Sprite all) { this(all,all,all); }
        Block(Sprite top,Sprite side,Sprite bottom) {
            this.top=top;
            this.side=side;
            this.bottom=bottom;
        }
        /** Nothing can be seen through it. */
        boolean solid() { return this!=AIR && ordinal()<=GOLD.ordinal() && this!=LEAVES && this!=WATER && this!=GLASS; }
        boolean cube() { return this!=AIR && ordinal()<=GOLD.ordinal() || this==SPAWNER; }
        boolean cross() { return this==PLANT || this==POPPY || this==DANDELION; }
        int glow() { return this==LANTERN || this==BEACON?15:this==TORCH?7:0; }
    }

    private static final int SIDE=36,TALL=20,SPOTS_Y=8;
    private static final float MIDDLE=17.5f;
    private static final int BEACON_X=17,BEACON_Z=19;

    /** Builds the blocks, their light and their faces. Worker thread. */
    static final class Builder {
        static final int VERTEX=7;
        private static final int GREEN=0x86c25a,LEAF=0x5fa03c,BLUE=0x4a7fe0,WHITE=0xffffff;
        private final int kind;
        final TextureAtlasSprite[] sprites;
        private final Block[] blocks=new Block[SIDE*SIDE*TALL];
        private final byte[] lamps=new byte[SIDE*SIDE*TALL],open=new byte[SIDE*SIDE*TALL];
        private int[] data=new int[6000*4*VERTEX];
        int at,rain=-1;
        short[] surface;
        private ByteBuffer top;
        private byte[] cells;
        private ZoneOverlay.Mesh spots;
        private int[] pieces;

        Builder(int kind,TextureAtlasSprite[] sprites) {
            this.kind=kind;
            this.sprites=sprites;
            Arrays.fill(blocks,Block.AIR);
        }
        private static boolean inside(int x,int y,int z) { return x>=0 && y>=0 && z>=0 && x<SIDE && y<TALL && z<SIDE; }
        private static int index(int x,int y,int z) { return (y*SIDE+z)*SIDE+x; }
        private Block get(int x,int y,int z) { return inside(x,y,z)?blocks[index(x,y,z)]:Block.AIR; }
        private void set(int x,int y,int z,Block block) { if (inside(x,y,z)) blocks[index(x,y,z)]=block; }
        /** Always the same number for a place. */
        private static float chance(int x,int y,int z) {
            int h=x*374761393+y*668265263+z*1274126177;
            h=(h^h>>>13)*1103515245;
            return ((h^h>>>16)&0xffff)/65536f;
        }

        Builder build() {
            if (kind==VALLEY) {
                new FogValley(this).build();
                return this;
            }
            if (kind==DUNGEON) dungeon();
            else island();
            light();
            sky();
            // What can be seen through comes last.
            if (kind==ISLAND_CHUNKS) {
                pieces=new int[2*PIECES+1];
                for (int i=0;i<2*PIECES;i++) {
                    pieces[i]=at/(4*VERTEX);
                    int x0=i%ACROSS*PIECE,z0=i%PIECES/ACROSS*PIECE;
                    for (int y=0;y<TALL;y++) for (int z=z0;z<z0+PIECE;z++) for (int x=x0;x<x0+PIECE;x++) {
                        var block=blocks[index(x,y,z)];
                        if (block!=Block.AIR && (block==Block.WATER)==(i>=PIECES)) block(x,y,z,block);
                    }
                }
                pieces[2*PIECES]=at/(4*VERTEX);
                return this;
            }
            for (int pass=0;pass<2;pass++)
                for (int y=0;y<TALL;y++) for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) {
                    var block=blocks[index(x,y,z)];
                    if (block!=Block.AIR && (block==Block.WATER)==(pass==1)) block(x,y,z,block);
                }
            if (kind==ISLAND_BEACON) beam();
            if (kind==ISLAND) {
                spots();
                top();
            }
            return this;
        }

        /** What the weather needs to know about every column. */
        private void top() {
            top=ByteBuffer.allocateDirect(SIDE*SIDE*8).order(java.nio.ByteOrder.nativeOrder());
            for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) {
                int y=TALL-1;
                while (y>=0 && free(x,y,z)) y--;
                if (y<0) {
                    top.putLong(0);
                    continue;
                }
                int run=0,ground=y;
                while (y-run>=0 && get(x,y-run,z)==Block.LEAVES) run++;
                for (ground-=run;ground>0 && (free(x,ground,z) || get(x,ground,z)==Block.LEAVES);) ground--;
                var block=get(x,y,z);
                int high=ground*16+(get(x,ground,z)==Block.PATH?15:16);
                WeatherGround.put(top,run>0?(y+1)*16:high,high,run>0?WeatherGround.LEAVES:block==Block.WATER?WeatherGround.WATER:block==Block.LANTERN?WeatherGround.WARM:WeatherGround.SOLID,run,
                        get(x,ground+1,z).cross(),get(x,ground,z)==Block.GRASS,Math.min(11,lamps[index(x,Math.min(TALL-1,y+1),z)]));
            }
            top.flip();
        }
        /** Every place where one can stand, for the chorus fruit. */
        private void spots() {
            var out=new ZoneOverlay.Builder();
            for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) for (int y=0;y<TALL-2;y++) {
                if (!carries(x,y,z) || !free(x,y+1,z) || !free(x,y+2,z)) continue;
                int end=y+3;
                while (end<TALL && !carries(x,end,z)) end++;
                ChorusZone.tile(out,x,y+(get(x,y,z)==Block.PATH?.9375f:1)-SPOTS_Y,z,y+1-SPOTS_Y,end<TALL?end+1-SPOTS_Y:18,!free(x,y+3,z));
            }
            ChorusZone.walls(out);
            spots=out.build(0,SPOTS_Y,0);
        }
        private boolean carries(int x,int y,int z) { return get(x,y,z).cube() && get(x,y,z)!=Block.WATER; }
        private boolean free(int x,int y,int z) { return get(x,y,z)==Block.AIR || get(x,y,z).cross(); }

        // ---- What stands where ----
        private void island() {
            for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) {
                double r=Math.hypot(x-MIDDLE,z-MIDDLE);
                if (r>17) continue;
                double hill=kind==ISLAND_BEACON?0:7.4*Math.exp(-((x-8.5)*(x-8.5)+(z-9)*(z-9))/21);
                double wave=.75*Math.sin(x*.42+.6)*Math.cos(z*.37+1.2)+.35*Math.sin(x*.9+z*.7);
                boolean flat=x>=17 && x<=27 && z>=6 && z<=25 || Math.hypot((x-28)/4.5,(z-22)/4.5)<1.15 || kind==ISLAND_BEACON && r<9;
                int ground=6+(flat?0:(int)Math.round(wave*.7+hill));
                for (int y=0;y<=ground;y++) set(x,y,z,y==ground?hill>2.4?Block.STONE:Block.GRASS:y>ground-3 && hill<=2.4?Block.DIRT:Block.STONE);
            }
            if (kind!=ISLAND_BEACON) {
                cave();
                house();
                pond();
                tree(13,21,5);
                tree(30,15,4);
                tree(10,27,4);
            } else {
                tree(8,11,5);
                tree(28,11,4);
                tree(27,27,5);
                for (int dz=-1;dz<=1;dz++) for (int dx=-1;dx<=1;dx++) set(BEACON_X+dx,7,BEACON_Z+dz,Block.IRON);
                set(BEACON_X,8,BEACON_Z,Block.BEACON);
            }
            for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) for (int y=4;y<TALL-1;y++)
                if (get(x,y,z)==Block.GRASS && get(x,y+1,z)==Block.AIR) {
                    float c=chance(x,y,z);
                    if (c<.17f) set(x,y+1,z,Block.PLANT);
                    else if (c<.20f) set(x,y+1,z,Block.POPPY);
                    else if (c<.235f) set(x,y+1,z,Block.DANDELION);
                }
            // Nothing grows where a player stands.
            if (kind!=ISLAND_BEACON) for (int z=15;z<=25;z++) for (int x=17;x<=23;x++) if (get(x,7,z).cross()) set(x,7,z,Block.AIR);
            if (kind==ISLAND_SOUND) {
                for (int x=16;x<=27;x++) for (int z=18;z<=23;z++) {
                    set(x,6,z,Block.GRASS);
                    for (int y=7;y<=10;y++) set(x,y,z,Block.AIR);
                }
                for (int z=18;z<=20;z++) for (int y=7;y<=8;y++) set(21,y,z,Block.BRICKS);
                set(21,9,18,Block.LANTERN);
                set(25,7,20,Block.NOTE);
                set(26,7,19,Block.POPPY);
                set(16,7,21,Block.DANDELION);
            }
            if (kind==ISLAND_TNT) set((int)TNT_X,(int)TNT_Y,(int)TNT_Z,Block.TNT);
            if (kind==ISLAND_CART) for (int z=15;z<=24;z++) set((int)CART_X,(int)CART_Y,z,z==(int)CART_Z?Block.CART:Block.RAIL);
        }
        private void cave() {
            for (int i=0;i<=20;i++) {
                double t=i/20.,cx=12.5-6*t,cy=8.1-.2*t,cz=14.5-7.5*t;
                for (int y=7;y<=10;y++) for (int z=2;z<18;z++) for (int x=2;x<18;x++)
                    if (Math.hypot(Math.hypot(x-cx,z-cz),(y-cy)*1.1)<1.9) set(x,y,z,Block.AIR);
            }
            for (int y=6;y<12;y++) for (int z=2;z<17;z++) for (int x=2;x<17;x++) {
                if (get(x,y,z)!=Block.STONE) continue;
                float c=chance(x+5,y,z+3);
                if (c<.045f) set(x,y,z,Block.DIAMOND);
                else if (c<.085f) set(x,y,z,Block.GOLD);
            }
        }
        private void house() {
            final int x0=19,x1=25,z0=8,z1=13;
            for (int z=z0;z<=z1;z++) for (int x=x0;x<=x1;x++) {
                boolean wall=x==x0 || x==x1 || z==z0 || z==z1,corner=(x==x0 || x==x1) && (z==z0 || z==z1);
                set(x,6,z,wall?Block.COBBLE:Block.PLANKS);
                for (int y=7;y<=9;y++) set(x,y,z,corner?Block.LOG:wall?y==7?Block.BRICKS:Block.PLANKS:Block.AIR);
            }
            for (int x:new int[]{20,24}) set(x,8,z1,Block.GLASS);
            for (int z:new int[]{10,11}) {
                set(x0,8,z,Block.GLASS);
                set(x1,8,z,Block.GLASS);
            }
            set(22,7,z1,Block.DOOR);
            set(22,8,z1,Block.DOOR_TOP);
            set(21,7,10,Block.LANTERN);
            // The roof with its edge over the walls.
            for (int k=0;k<4;k++) for (int x=x0-1;x<=x1+1;x++) {
                set(x,9+k,z0-1+k,Block.ROOF);
                set(x,9+k,z1+1-k,Block.ROOF);
                if (x==x0 || x==x1) for (int z=z0+k;z<=z1-k;z++) if (k>0) set(x,9+k,z,Block.PLANKS);
            }
            set(24,7,16,Block.POST);
            set(24,8,16,Block.LANTERN);
            for (int z=14;z<=27;z++) {
                int x=22-(z>17?1:0)-(z>21?1:0);
                for (int i=0;i<2;i++) if (get(x-i,6,z)==Block.GRASS) set(x-i,6,z,Block.PATH);
            }
        }
        private void pond() {
            for (int z=16;z<30;z++) for (int x=22;x<35;x++) {
                double r=Math.hypot((x-28)/3.6,(z-22)/3.4);
                if (r<1) {
                    set(x,6,z,Block.WATER);
                    set(x,5,z,Block.SAND);
                } else if (r<1.35 && get(x,6,z)==Block.GRASS && get(x,7,z)==Block.AIR) set(x,6,z,Block.SAND);
            }
        }
        private void tree(int x,int z,int tall) {
            int ground=TALL-1;
            while (ground>0 && get(x,ground,z)==Block.AIR) ground--;
            int top=ground+tall;
            for (int y=top-2;y<=top+1;y++) {
                int wide=y<top?2:1;
                for (int dz=-wide;dz<=wide;dz++) for (int dx=-wide;dx<=wide;dx++) {
                    boolean corner=Math.abs(dx)==wide && Math.abs(dz)==wide;
                    if (corner && (y>top || chance(x+dx,y,z+dz)<.5f)) continue;
                    if (get(x+dx,y,z+dz)==Block.AIR) set(x+dx,y,z+dz,Block.LEAVES);
                }
            }
            for (int y=ground+1;y<=top;y++) set(x,y,z,Block.LOG);
        }
        /** A room with a spawner in the middle. The front is open, and one weak torch keeps a part of it free. */
        private void dungeon() {
            for (int z=0;z<17;z++) for (int x=0;x<17;x++) {
                set(x,1,z,chance(x,1,z)<.42f?Block.MOSSY:Block.COBBLE);
                set(x,0,z,Block.STONE);
                int high=z==0?4:x==0 || x==16?Math.max(0,4-Math.max(0,z-3)/3):0;
                for (int y=2;y<2+high;y++) set(x,y,z,chance(x,y,z)<.3f?Block.MOSSY:Block.COBBLE);
            }
            set(8,2,8,Block.SPAWNER);
            set(12,2,4,Block.TORCH);
            set(5,2,6,Block.COBBLE);
            set(5,2,5,Block.MOSSY);
            set(11,2,11,Block.COBBLE);
        }

        // ---- Light ----
        private void light() {
            var queue=new ArrayDeque<Integer>();
            for (int i=0;i<blocks.length;i++) if (blocks[i].glow()>0) {
                lamps[i]=(byte)blocks[i].glow();
                queue.add(i);
            }
            spread(lamps,queue);
            for (int z=0;z<SIDE;z++) for (int x=0;x<SIDE;x++) for (int y=TALL-1;y>=0 && !blocks[index(x,y,z)].solid();y--) {
                open[index(x,y,z)]=(byte)(kind==DUNGEON?0:blocks[index(x,y,z)]==Block.LEAVES?13:15);
                queue.add(index(x,y,z));
            }
            spread(open,queue);
            if (kind!=DUNGEON) return;
            cells=new byte[SpawnerZone.CELLS];
            for (int dy=-1;dy<=1;dy++) for (int dz=-4;dz<=4;dz++) for (int dx=-4;dx<=4;dx++) {
                int x=8+dx,y=2+dy,z=8+dz;
                if (get(x,y,z).solid() || get(x,y,z)==Block.SPAWNER || !get(x,y-1,z).solid()) continue;
                cells[SpawnerZone.cell(dx,dy,dz)]=(byte)(lamps[index(x,y,z)]==0 && get(x,y,z)==Block.AIR && get(x,y+1,z)==Block.AIR?1:2);
            }
        }
        private void spread(byte[] map,ArrayDeque<Integer> queue) {
            while (!queue.isEmpty()) {
                int i=queue.remove(),x=i%SIDE,z=i/SIDE%SIDE,y=i/SIDE/SIDE,next=map[i]-1;
                if (next<=0) continue;
                for (var face:FACES) {
                    int nx=x+face[0],ny=y+face[1],nz=z+face[2];
                    if (!inside(nx,ny,nz)) continue;
                    int j=index(nx,ny,nz);
                    if (blocks[j].solid() || map[j]>=next) continue;
                    map[j]=(byte)next;
                    queue.add(j);
                }
            }
        }

        // ---- Faces ----
        private static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{0,0,-1},{1,0,0},{-1,0,0}};
        private static final float[] SHADE={1,.5f,.8f,.8f,.6f,.6f},CORNER={1,.80f,.64f,.50f};
        /** The corners of each face, from the upper left one of its picture against the clock. */
        static final int[][][] CORNERS={
                {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},
                {{0,1,1},{0,0,1},{1,0,1},{1,1,1}},{{1,1,0},{1,0,0},{0,0,0},{0,1,0}},
                {{1,1,1},{1,0,1},{1,0,0},{1,1,0}},{{0,1,0},{0,0,0},{0,0,1},{0,1,1}}};
        static final int[][] PICTURE={{0,0},{0,1},{1,1},{1,0}};

        void vertex(float x,float y,float z,float u,float v,int rgb,float opacity,float lamp,float sky,float shade,int what) {
            if (at+VERTEX>data.length) data=Arrays.copyOf(data,2*data.length);
            data[at++]=Float.floatToRawIntBits(x);
            data[at++]=Float.floatToRawIntBits(y);
            data[at++]=Float.floatToRawIntBits(z);
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=rgb>>16&255|rgb&0xff00|(rgb&255)<<16|Math.round(255*opacity)<<24;
            data[at++]=Math.round(255*lamp)|Math.round(255*sky)<<8|Math.round(255*shade)<<16|what<<24;
        }
        private void block(int x,int y,int z,Block block) {
            if (block.cube()) {
                boolean low=block==Block.WATER || block==Block.PATH;
                for (int face=0;face<6;face++) {
                    int nx=x+FACES[face][0],ny=y+FACES[face][1],nz=z+FACES[face][2];
                    var next=get(nx,ny,nz);
                    // A piece that comes in alone is closed on all sides.
                    boolean side=kind==ISLAND_CHUNKS && next.solid() && block!=Block.WATER && (nx/PIECE!=x/PIECE || nz/PIECE!=z/PIECE);
                    if (side) next=Block.AIR;
                    if (next.solid() && !(low && face==0) || next==block && (block==Block.GLASS || block==Block.WATER)) continue;
                    var sprite=face==0?block.top:face==1?block.bottom:block.side;
                    int tint=block==Block.LEAVES?LEAF:block==Block.WATER?BLUE:sprite==Sprite.GRASS_BLOCK_TOP?GREEN:WHITE;
                    float cut=block==Block.WATER?.12f:block==Block.PATH?.0625f:0;
                    var picture=sprites[sprite.ordinal()];
                    var corners=new float[4][];
                    for (int i=0;i<4;i++) corners[i]=corner(x,y,z,face,CORNERS[face][i]);
                    // The light bends over the darker corners.
                    int first=corners[0][2]+corners[2][2]>=corners[1][2]+corners[3][2]?0:1;
                    for (int k=0;k<4;k++) {
                        int i=(k+first)%4;
                        var c=CORNERS[face][i];
                        float v=PICTURE[i][1];
                        if (cut>0 && face>1 && v==0) v=cut;
                        vertex(x+c[0],y+c[1]-(c[1]==1?cut:0),z+c[2],picture.getU(PICTURE[i][0]),picture.getV(v),tint,block==Block.WATER?.80f:1,
                                corners[i][0],side?.7f:corners[i][1],(side?.8f:corners[i][2])*SHADE[face],0);
                    }
                }
                return;
            }
            float lamp=lamps[index(x,y,z)]/15f,sky=open[index(x,y,z)]/15f;
            if (block.cross()) {
                var picture=sprites[block.top.ordinal()];
                float dx=(chance(x,3,z)-.5f)*.4f,dz=(chance(x,5,z)-.5f)*.4f;
                for (int i=0;i<2;i++) for (int k=0;k<4;k++) {
                    int across=PICTURE[k][0],down=PICTURE[k][1];
                    vertex(x+dx+(across==0?.12f:.88f),y+1-down,z+dz+((across==0)==(i==0)?.12f:.88f),picture.getU(across),picture.getV(down),
                            block==Block.PLANT?GREEN:WHITE,1,lamp,sky,.95f,0);
                }
                return;
            }
            switch (block) {
                case LANTERN -> {
                    box(x,y,z,5,0,5,11,7,11,Sprite.LANTERN,0,9,6,15,0,2,6,9,1);
                    box(x,y,z,6,7,6,10,9,10,Sprite.LANTERN,1,10,5,14,1,0,5,2,1);
                }
                case POST -> box(x,y,z,6,0,6,10,16,10,Sprite.OAK_PLANKS,6,6,10,10,6,0,10,16,lamp);
                case TORCH -> box(x,y,z,7,0,7,9,10,9,Sprite.REDSTONE_TORCH,7,6,9,8,7,6,9,16,1);
                case DOOR,DOOR_TOP -> {
                    var sprite=block==Block.DOOR?Sprite.OAK_DOOR_BOTTOM:Sprite.OAK_DOOR_TOP;
                    box(x,y,z,0,0,11,16,16,14,sprite,0,13,16,16,0,0,16,16,lamp);
                }
                case BEACON -> {
                    box(x,y,z,2,.1f,2,14,3,14,Sprite.OBSIDIAN,2,2,14,14,2,13,14,16,1);
                    box(x,y,z,3,3,3,13,14,13,Sprite.BEACON,3,3,13,13,3,2,13,13,1);
                    box(x,y,z,0,0,0,16,16,16,Sprite.GLASS,0,0,16,16,0,0,16,16,1);
                }
                case RAIL -> rail(x,y,z,lamp);
                case CART -> {
                    rail(x,y,z,lamp);
                    box(x,y,z,0,3,-2,16,5,18,Sprite.HOPPER_INSIDE,0,0,16,16,0,14,16,16,lamp);
                    box(x,y,z,0,5,-2,2,13,18,Sprite.HOPPER_OUTSIDE,0,0,2,16,0,2,16,10,lamp);
                    box(x,y,z,14,5,-2,16,13,18,Sprite.HOPPER_OUTSIDE,0,0,2,16,0,2,16,10,lamp);
                    box(x,y,z,2,5,-2,14,13,0,Sprite.HOPPER_OUTSIDE,2,0,14,2,2,2,14,10,lamp);
                    box(x,y,z,2,5,16,14,13,18,Sprite.HOPPER_OUTSIDE,2,0,14,2,2,2,14,10,lamp);
                }
                default -> {}
            }
        }
        private void rail(int x,int y,int z,float lamp) { box(x,y,z,0,0,0,16,.5f,16,Sprite.RAIL,0,0,16,16,0,15.5f,16,16,lamp); }
        /** Lamp, sky and shade at a corner, from the four cells that touch it. */
        private float[] corner(int x,int y,int z,int face,int[] corner) {
            var n=FACES[face];
            int lamp=0,sky=0,free=0,closed=0;
            int a=n[0]!=0?1:0,b=n[2]!=0?1:2;
            for (int i=0;i<4;i++) {
                int[] p={x+n[0],y+n[1],z+n[2]};
                if ((i&1)!=0) p[a]+=corner[a]*2-1;
                if ((i&2)!=0) p[b]+=corner[b]*2-1;
                if (get(p[0],p[1],p[2]).solid()) { closed++; continue; }
                free++;
                if (inside(p[0],p[1],p[2])) {
                    int j=index(p[0],p[1],p[2]);
                    lamp+=lamps[j];
                    sky+=open[j];
                } else sky+=kind==DUNGEON?0:15;
            }
            return new float[]{lamp/15f/Math.max(1,free),sky/15f/Math.max(1,free),CORNER[Math.min(3,closed)]};
        }
        /** A part of a block in sixteenths, with the places of its pictures on the sprite. */
        private void box(int x,int y,int z,float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,
                         float topU0,float topV0,float topU1,float topV1,float u0,float v0,float u1,float v1,float lamp) {
            var picture=sprites[sprite.ordinal()];
            float sky=open[index(x,y,z)]/15f;
            float[][] ends={{x0,y0,z0},{x1,y1,z1}};
            for (int face=0;face<6;face++) for (int i=0;i<4;i++) {
                var c=CORNERS[face][i];
                float across=PICTURE[i][0],down=PICTURE[i][1];
                float u=face<2?topU0+(topU1-topU0)*across:u0+(u1-u0)*across,v=face<2?topV0+(topV1-topV0)*down:v0+(v1-v0)*down;
                vertex(x+ends[c[0]][0]/16,y+ends[c[1]][1]/16,z+ends[c[2]][2]/16,picture.getU(u/16),picture.getV(v/16),WHITE,1,
                        lamp,sky,lamp==1?1:SHADE[face],0);
            }
        }
        /** The ray of the beacon, two shells of light. */
        private void beam() {
            var picture=sprites[Sprite.WHITE_CONCRETE.ordinal()];
            float u=picture.getU(.5f),v=picture.getV(.5f);
            for (int shell=0;shell<2;shell++) {
                float half=shell==0?.16f:.30f,opacity=shell==0?.95f:.22f;
                float[][] at={{-half,-half},{half,-half},{half,half},{-half,half}};
                for (int side=0;side<4;side++) {
                    var a=at[side];
                    var b=at[(side+1)%4];
                    float cx=BEACON_X+.5f,cz=BEACON_Z+.5f;
                    vertex(cx+a[0],60,cz+a[1],u,v,WHITE,opacity,1,1,1,128);
                    vertex(cx+a[0],8.9f,cz+a[1],u,v,WHITE,opacity,1,1,1,128);
                    vertex(cx+b[0],8.9f,cz+b[1],u,v,WHITE,opacity,1,1,1,128);
                    vertex(cx+b[0],60,cz+b[1],u,v,WHITE,opacity,1,1,1,128);
                }
            }
        }
        /** A box around the camera, see mini_world.vsh. It is drawn first. */
        void sky() { sky(90); }
        /** The land has to end before the sky. */
        void sky(float far) {
            for (int face=0;face<6;face++) for (int i=0;i<4;i++) {
                var c=CORNERS[face][i];
                vertex((c[0]*2-1)*far,(c[1]*2-1)*far,(c[2]*2-1)*far,0,0,WHITE,1,0,0,1,255);
            }
        }
    }
}
