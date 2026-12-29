package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import static nova.visuals.FogPanel.Param.*;

/** Composite against world depth before clouds. */
public final class AtmosphericFog {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/atmosphere");
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/atmosphere"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Relief",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();

    private final FogTerrain terrain=new FogTerrain();
    private final Matrix4f view=new Matrix4f();
    private final Look look=new Look();
    private long last;
    private float visibility;

    public void reset() { last=0; visibility=0; terrain.close(); }

    public boolean active(LevelRenderState state,RenderTarget target) {
        if (last==0 && (!HudSettings.fog() || DENSITY.value==0 || OPACITY.value==0)) return false;
        var camera=state.cameraRenderState;
        if (state.skyRenderState.skybox!=DimensionType.Skybox.OVERWORLD || camera.fogType!=FogType.NONE
                || camera.entityRenderState.doesMobEffectBlockSky || target.getDepthTextureView()==null) {
            reset();
            return false;
        }
        return true;
    }

    private static float smooth(float f) {
        f=Math.clamp(f,0,1);
        return f*f*(3-2*f);
    }

    public void draw(LevelRenderState state,RenderTarget target) {
        boolean on=HudSettings.fog();
        var camera=state.cameraRenderState;
        var sky=state.skyRenderState;
        long now=System.nanoTime();
        boolean first=last==0;
        float dt=first?0:Math.clamp((now-last)*1e-9f,0,.15f);
        last=now;
        visibility=Math.clamp(visibility+dt*(on?1.65f:-2.7f),0,1);
        if (!on && visibility==0) { reset(); return; }
        var pos=camera.pos;
        // Smooth time skips, rain transitions and mode changes without tying drift to the frame rate.
        if (!look.step(dt,first,first?1:1-(float)Math.exp(-dt*1.8),sky.sunAngle,1-sky.rainBrightness,pos.x,pos.y,pos.z,smooth(visibility))) { reset(); return; }
        view.set(camera.viewRotationMatrix);
        var relief=terrain.prepare(view,pos.x,pos.y,pos.z,look.sunX,look.sunY);
        look.draw(target.getColorTextureView(),target.getDepthTextureView(),null,view,relief);
    }

    /** The fog that the settings make at one moment of the day. The world has one, and the valley in the settings window has its own. */
    static final class Look {
        private final Matrix4f optics=new Matrix4f();
        private final Vector4f params=new Vector4f();
        private final Vector3f eye=new Vector3f();
        private final Vector3f haze=new Vector3f(),horizon=new Vector3f(),sunlight=new Vector3f(),night=new Vector3f();
        private final float[] values=new float[FogPanel.PARAMS.length];
        private double windX,windZ,phase;
        /** Null follows the settings of the game. */
        FogPanel.Settings own;
        private float day,warmth,rain;
        float sunX,sunY;

        private static void color(Vector3f out,int rgb,float t) {
            out.x+=((rgb>>16)/255f-out.x)*t;
            out.y+=((rgb>>8&255)/255f-out.y)*t;
            out.z+=((rgb&255)/255f-out.z)*t;
        }
        private float value(FogPanel.Param p) { return values[p.ordinal()]; }

        /** Follows the settings. The light of the day follows by the share slow, and wet is how much it rains. False when nothing can be seen. */
        boolean step(float dt,boolean first,float slow,float sunAngle,float wet,double x,double y,double z,float seen) {
            float t=first?1:1-(float)Math.exp(-dt*10);
            for(var p:FogPanel.PARAMS) values[p.ordinal()]+=((own==null?p.value:own.values()[p.ordinal()])-value(p))*t;
            var colors=own==null?FogPanel.colors:own.colors();
            color(haze,colors[0],t);
            color(horizon,colors[1],t);
            color(sunlight,colors[2],t);
            color(night,colors[3],t);
            float elevation=(float)Math.cos(sunAngle);
            float twilight=1-smooth((Math.abs(elevation)-.04f)/.44f);
            int mode=own==null?FogPanel.mode:own.mode();
            day+=((mode==2?1:smooth((elevation+.27f)/.38f))-day)*slow;
            warmth+=((mode==1?twilight:1)-warmth)*slow;
            rain+=(wet*value(WEATHER)*.01f-rain)*slow;
            sunX+=(-(float)Math.sin(sunAngle)-sunX)*slow;
            sunY+=(elevation-sunY)*slow;
            double angle=Math.toRadians(value(ANGLE)),travel=dt*value(SPEED)*.01;
            windX+=travel*Math.cos(angle);
            windZ+=travel*Math.sin(angle);
            phase=(phase+travel*.16)%(Math.PI*2);
            eye.set((float)((x-windX)%512), (float)(y-value(BASE)),(float)((z-windZ)%512));

            float depth=value(DENSITY)*.01f*(1+.75f*rain+.24f*twilight*(1-warmth));
            if (depth<.0001f || value(OPACITY)<.01f) return false;
            float amber=warmth*(1-.8f*rain);
            float strength=value(GLOW)*.01f*day*(1-.85f*rain)*(.18f+.82f*warmth);
            optics.m00(night.x+(haze.x-night.x)*day).m01(night.y+(haze.y-night.y)*day)
                  .m02(night.z+(haze.z-night.z)*day).m03(value(OPACITY)*.01f*seen)
                  .m10(optics.m00()+(horizon.x-haze.x)*amber*day).m11(optics.m01()+(horizon.y-haze.y)*amber*day)
                  .m12(optics.m02()+(horizon.z-haze.z)*amber*day).m13(depth)
                  .m20(sunlight.x*strength).m21(sunlight.y*strength).m22(sunlight.z*strength).m23(value(START))
                  .m30(sunX).m31(sunY).m32(value(WIDTH)*.01f).m33(value(FALLOFF)*.01f);
            return true;
        }
        /** Over the finished picture of this depth. Without a projection it is the one of the world. */
        void draw(GpuTextureView color,GpuTextureView depth,GpuBufferSlice projection,Matrix4f view,GpuTextureView relief) {
            var device=RenderSystem.getDevice();
            params.set(value(HEIGHT),value(VARIATION)*.01f,(float)phase,
                    device.getDeviceInfo().isZZeroToOne()?1:2);
            var transform=RenderSystem.getDynamicUniforms().writeTransform(view,params,eye,optics);
            try(var pass=device.createCommandEncoder().createRenderPass(()->"Nova atmospheric fog",color,Optional.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
                if (projection!=null) pass.setUniform("Projection",projection);
                pass.setUniform("DynamicTransforms",transform);
                pass.setUniform("Relief",relief,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setUniform("WorldDepth",depth,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3,1,0,0);
            }
        }
    }
}
