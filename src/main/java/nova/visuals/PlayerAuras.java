package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.util.Optional;
import java.util.OptionalDouble;

/** A single depth-tested batch around one player: the own one in third person, or a friend. */
public final class PlayerAuras {
    public static final RenderPipeline PIPELINE=aura("player_auras",false);
    static final RenderPipeline SHARDS=aura("aura_shards",true);

    private static RenderPipeline aura(String name,boolean writeDepth) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/"+name);
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,writeDepth))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false).build();
    }

    private static RenderPipeline.Builder bats(String name) {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/bats");
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    /** Small models that cover each other, so they write their depth. */
    public static final RenderPipeline BATS=bats("bats")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();
    /** Only the depth, so that nothing inside a translucent bat shows through. */
    public static final RenderPipeline BATS_DEPTH=bats("bats_depth")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_NONE)).build();
    public static final RenderPipeline BATS_GLOW=bats("bats_glow")
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
    private static final int BAT_COUNT=20,BAT_QUADS=21;

    /** The light on the blocks around the player, added to the finished surfaces. */
    public static final RenderPipeline LIGHTS=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/aura_light"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/aura_light"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/aura_light"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();

    /** What is worn, and where the feet are. */
    private Outfit.Aura look;
    private double x,y,z;
    private final Vector3f lag=new Vector3f();

    // Integrate a moving target over the frame, in game ticks. Snap on teleports or long gaps.
    private void follow(double dx,double dy,double dz,double ticks) {
        if (!(ticks>=0 && ticks<=5) || dx*dx+dy*dy+dz*dz>2.25) {
            lag.zero();
            return;
        }
        double rate=ticks/1.55;
        float gain=rate==0?1f:(float)(-Math.expm1(-rate)/rate);
        lag.mul((float)Math.exp(-rate)).add((float)-dx*gain,(float)-dy*gain*.45f,(float)-dz*gain);
        if (lag.lengthSquared()>.48f*.48f) lag.normalize(.48f);
    }

    private static boolean fragments(int style) {
        return style==Auras.SHARDS || style==Auras.RIFT;
    }
    private final Matrix4f lightView=new Matrix4f();
    private final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private float ambient=-1;
    private long lastFrame;
    private boolean shown,copied;

    private final Matrix4f params=new Matrix4f(),halo=new Matrix4f();
    private final Vector4f core=new Vector4f();
    private final Vector3f origin=new Vector3f();
    private double previous=Double.NaN,phase;

    /** The aura of the own player. */
    public void prepare(LevelRenderState state) {
        var camera=state.cameraRenderState;
        var player=state.playerRenderState.avatarRenderState;
        if (camera.isFirstPerson || !Auras.enabled || Auras.Param.OPACITY.value==0 ||
                !state.playerRenderState.hasPlayer || player==null || player.isSpectator ||
                player.isInvisible || player.deathTime>0 || camera.entityRenderState.doesMobEffectBlockSky) {
            hide();
            if (copied && !Auras.enabled) close();
            return;
        }
        prepare(state,Outfit.Aura.own(Auras.style),player.x,player.y,player.z);
    }
    void hide() {
        shown=false;
        previous=Double.NaN;
        ambient=-1;
    }
    /** Moves the aura on, so that the light and the aura itself show the same moment. */
    void prepare(LevelRenderState state,Outfit.Aura aura,double x,double y,double z) {
        double now=state.gameTime+(double)state.worldPartialTicks;
        if (shown && fragments(aura.style()) && fragments(look.style()))
            follow(x-this.x,y-this.y,z-this.z,now-previous);
        else lag.zero();
        shown=true;
        look=aura;
        this.x=x;
        this.y=y;
        this.z=z;
        if (Double.isFinite(previous)) phase+=Math.clamp(now-previous,0.,4.)*.0005*look.speed();
        previous=now;
        var level=Minecraft.getInstance().level;
        if (look.light()==0 || level==null) return;
        long time=System.nanoTime();
        float dt=(float)Math.clamp((time-lastFrame)*1e-9,0.,.1);
        lastFrame=time;
        float bright=ConstellationRenderer.brightness(level,spot.set(x,y+.5,z),state);
        ambient=ambient<0?bright:ambient+(bright-ambient)*(1-(float)Math.exp(-dt*4));
    }

    /** Runs after the surfaces are drawn and before the clouds. */
    void lightBlocks(LevelRenderState state,RenderTarget target) {
        if (!lights() || target.getDepthTextureView()==null) return;
        ConstellationLight.capture(target);
        copied=true;
        light(state,target);
    }
    boolean lights() { return shown && look.light()>0 && ambient>=0; }
    /** The scene has to be captured already. Several players share one copy of it. */
    void light(LevelRenderState state,RenderTarget target) {
        var device=RenderSystem.getDevice();
        var eye=state.cameraRenderState.pos;
        lightView.set(state.cameraRenderState.viewRotationMatrix)
                .m03(.12f+.88f*ambient).m13(device.getDeviceInfo().isZZeroToOne()?1:2);
        origin.set((float)(x-eye.x),(float)(y-eye.y),(float)(z-eye.z));
        settings(look,(float)phase);
        if (fragments(look.style())) {
            origin.add(lag);
            params.m03(8);
        }
        if (look.style()==Auras.NOCTURNE) {
            int rgb=look.lamp(0);
            core.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,core.w);
        }
        params.m11(1.7f*look.light()*.01f*look.opacity()*.01f*(1-.8f*ambient));
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova aura light",
                target.getColorTextureView(),Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LIGHTS));
            pass.setUniform("Scene",ConstellationLight.scene(),sampler);
            pass.setUniform("WorldDepth",target.getDepthTextureView(),sampler);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(lightView,core,origin,params));
            pass.draw(3,1,0,0);
        }
    }
    public void close() {
        shown=false;
        if (copied) ConstellationLight.close();
        copied=false;
    }

    public void drawAfterOit(LevelRenderState state,RenderTarget target) {
        if (!shown) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova auras",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            render(state,pass);
        }
    }

    public void draw(LevelRenderState state,RenderPass pass) {
        if (shown) render(state,pass);
    }

    private void render(LevelRenderState state,RenderPass pass) {
        var eye=state.cameraRenderState.pos;
        origin.set((float)(x-eye.x),(float)(y-eye.y),(float)(z-eye.z));
        drawStyle(pass,look,(float)phase,RenderSystem.getModelViewMatrixCopy(),origin);
    }

    static float scale(int style) { return scale(style,Auras.Param.RADIUS.value); }
    private static float scale(int style,int size) {
        float radius=size*.01f;
        // At the smallest setting the sphere still needs room for the head and hands.
        return style==5 && radius<1f ? 1f+(radius-1f)*.19f : radius;
    }

    static float lift(int style,float scale) {
        if (style==5) return Math.max(1f-scale,.13f*(scale-1f));
        if (style==0) return Math.max(0f,1f-scale);
        return 0f;
    }

    private void settings(Outfit.Aura look,float time) {
        int a=look.core(),b=look.edge(),style=look.style();
        float scale=scale(style,look.radius());
        core.set((a>>16&255)/255f,(a>>8&255)/255f,(a&255)/255f,time);
        params.m00((b>>16&255)/255f).m01((b>>8&255)/255f).m02((b&255)/255f).m03(style)
              .m10(scale).m11(look.opacity()*.01f).m12(look.glow()*.01f).m13(lift(style,scale));
    }

    void drawStyle(RenderPass pass,int style,float time,Matrix4f view,Vector3f offset) { drawStyle(pass,Outfit.Aura.own(style),time,view,offset); }
    void drawStyle(RenderPass pass,Outfit.Aura look,float time,Matrix4f view,Vector3f offset) {
        settings(look,time);
        if (fragments(look.style())) {
            params.m20(lag.x).m21(lag.y).m22(lag.z);
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHARDS));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,core,offset,params));
            // Eight triangles per chip, eight pairs of triangles per tear.
            pass.draw(look.style()==Auras.RIFT?24*132+48*13:24*210,1,0,0);
            return;
        }
        if (look.style()==Auras.NOCTURNE) { bats(pass,look,view,offset); return; }
        int quads=switch(look.style()) {
            case 0 -> 3*192*2+3+68;
            case 1 -> 1+40+25+144; // hearth, volume slices, flame fronts, embers
            case 2 -> 1+8+8*8+52;
            case 3 -> 6*(24+2*8)+6+36; // bolts, forks, flashes, motes
            case 4 -> 12+72+36; // flowers, petals, pollen
            case 5 -> 64*32; // shield
            default -> 0;
        };
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms()
                .writeTransform(view,core,offset,params));
        EffectQuads.draw(pass,6*quads);
    }

    private void bats(RenderPass pass,Outfit.Aura look,Matrix4f view,Vector3f offset) {
        var uniforms=RenderSystem.getDynamicUniforms();
        params.m23(0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(look.opacity()<90?BATS_DEPTH:BATS));
        pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,core,offset,params));
        EffectQuads.draw(pass,6*BAT_COUNT*BAT_QUADS);
        if (look.opacity()<90) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BATS));
            EffectQuads.draw(pass,6*BAT_COUNT*BAT_QUADS);
        }
        // Dark wings do not shine by themselves, only bright ones and a glow above the usual one.
        int skin=look.edge(),light=look.lamp(1);
        float g=look.glow()*.01f,seen=look.opacity()*.01f/255;
        float own=.32f*g*seen*Math.max(skin>>16&255,Math.max(skin>>8&255,skin&255))/255,common=.18f*Math.max(0,g-1)*seen;
        // Another matrix, because the game takes a changed one for the same uniform.
        halo.set(params);
        halo.m20(Math.max((skin>>16&255)*own,(light>>16&255)*common))
            .m21(Math.max((skin>>8&255)*own,(light>>8&255)*common))
            .m22(Math.max((skin&255)*own,(light&255)*common)).m23(1);
        if (Math.max(halo.m20(),Math.max(halo.m21(),halo.m22()))<.006f) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(BATS_GLOW));
        pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,core,offset,halo));
        EffectQuads.draw(pass,6*BAT_COUNT);
    }
}
