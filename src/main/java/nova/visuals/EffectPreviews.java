package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** One depth-tested atlas for the visible gallery. No readback or world camera changes. */
public final class EffectPreviews {
    public static final RenderPipeline BACKLIGHT=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/preview_light"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/preview_light"))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("PreviewLight",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL))
            .withCull(false).build();
    private static final Identifier SKIN=Identifier.fromNamespaceAndPath("nova_visuals","core/preview_avatar");
    public static final RenderPipeline AVATAR=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/preview_avatar"))
            .withVertexShader(SKIN).withFragmentShader(SKIN)
            .withBindGroupLayout(BindGroupLayout.builder()
                .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private static final int W=972,H=600,CELL=W/3;
    private static final int CARD_W=216,AURA_H=200,TRAIL_H=70;
    // JOML's zero-argument Vector4f has w=1, which would paint an opaque rectangle.
    private static final Optional<Vector4fc> TRANSPARENT=Optional.of(new Vector4f(0,0,0,0));
    private static EffectPreviews atlas;
    private final TextureTarget target=new TextureTarget("Nova previews",W,H,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    private final TextureSetup texture=TextureSetup.singleTexture(target.getColorTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    private final Matrix4f projection=new Matrix4f(),view=new Matrix4f(),identity=new Matrix4f();
    private final Vector3f offset=new Vector3f();
    private final Vector4f avatar=new Vector4f();
    private final PlayerAuras auras=new PlayerAuras();
    private final JumpPulseRenderer pulses=new JumpPulseRenderer();
    private ConstellationRenderer.Preview stars;
    private PlayerTrails.Gallery trails;
    private final Matrix4f swatches=new Matrix4f(),spans=new Matrix4f();
    private final Vector4f lighting=new Vector4f();
    private boolean pending,showAuras,showPulses,showStars,lightTheme;
    private long previous;
    private double phase;
    private long lastUse;
    private int hover;
    private final float[] focus=new float[Trails.STYLES.length];

    static void submit(GuiGraphicsExtractor g,TrackerDialog panel,int alpha,boolean light) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=panel.auras();
        atlas.showPulses=panel.jumpPulse();
        atlas.showStars=panel.constellations();
        boolean tall=atlas.showAuras || atlas.showPulses || atlas.showStars;
        atlas.lightTheme=light;
        atlas.hover=panel.hover-TrailPanel.STYLE;
        atlas.pending=true;
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        int rows=tall?2:5;
        int count=atlas.count();
        int height=tall?AURA_H:TRAIL_H;
        for(int i=0;i<count;i++) {
            int x=TrailPanel.styleX(i)-CARD_W/2;
            int y=tall?AuraPanel.tileY(i)-117:TrailPanel.styleY(i)-51;
            float u=(i%3)/3f,v=(float)(i/3)/rows;
            gui.addGuiElement(new BlitRenderState(tall?TrackerPipelines.text:TrackerPipelines.trailPreview,atlas.texture,pose,
                    x,y,x+CARD_W,y+height,u+.5f/W,u+1f/3-.5f/W,v+1f/rows-.5f/H,v+.5f/H,
                    alpha<<24|(tall||light?0xffffff:0),null));
        }
    }

    public static void renderPending() {
        if(atlas==null) return;
        if(!atlas.pending) {
            if(System.nanoTime()-atlas.lastUse>12_000_000_000L) release();
            return;
        }
        atlas.pending=false;
        atlas.lastUse=System.nanoTime();
        atlas.render();
    }

    private int count() {
        return showStars?Constellations.STYLES.length:showPulses?JumpPulse.STYLES.length:showAuras?Auras.STYLES.length:Trails.STYLES.length;
    }

    private void render() {
        long now=System.nanoTime();
        double dt=Math.clamp((now-previous)*1e-9,0.,.075);
        previous=now;
        boolean tall=showAuras || showPulses || showStars;
        phase+=dt*.01*(showStars?Constellations.Param.SPEED.value:showPulses?JumpPulse.Param.SPEED.value:showAuras?Auras.Param.SPEED.value:Trails.Param.SPEED.get());
        var mc=Minecraft.getInstance();
        var skin=mc.player==null?DefaultPlayerSkin.get(mc.getGameProfile()):mc.player.getSkin();
        if(!tall) {
            if(trails==null) trails=new PlayerTrails.Gallery();
            trails.prepare(phase);
        }
        if(showStars) {
            if(stars==null) stars=new ConstellationRenderer.Preview();
            stars.prepare();
        }
        if(tall) EffectQuads.prepare(showStars?ConstellationRenderer.INDICES:showAuras?6*2048:6);
        int height=tall?H/2:H/5;
        int count=count();
        var uniforms=RenderSystem.getDynamicUniforms();
        // One draw for the entire atlas, under the models. RGB24 integers are
        // exactly representable as floats in the frame's uniform arena.
        for(int i=0;i<count;i++) {
            focus[i]+=((hover==i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*10.));
            if(tall) {
                for(int j=0;j<2;j++) swatches.set(i/2,2*(i%2)+j,
                        showStars?Constellations.swatch(i,j):showPulses?JumpPulse.swatch(i,j):Auras.swatch(i,j));
            } else spans.set(i/4,i%4,trails.ageSpan(i,1+.04f*focus[i]));
        }
        if(!tall) swatches.m00(Trails.startColor).m01(Trails.end());
        lighting.set((float)phase,tall?-1:Trails.mode(),lightTheme?1:0,
                showStars?Constellations.style:showPulses?JumpPulse.style:showAuras?Auras.style:Trails.style);
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova effect previews",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BACKLIGHT));
            pass.setUniform("PreviewLight",uniforms.writeTransform(swatches,lighting,offset.zero(),spans));
            pass.draw(3,1,0,0);
            for(int i=0;i<count;i++) {
                int x=(i%3)*CELL,y=(i/3)*height;
                pass.enableScissor(x,y,CELL,height);
                float auraScale=showAuras?PlayerAuras.scale(i):1f;
                float size=showStars?4.3f:showPulses?1.92f:showAuras?2.83f*Math.max(1f,auraScale):trails.viewWidth(i);
                float zoom=(1+.04f*focus[i])/size;
                // Account for the atlas-to-card aspect ratio. One block must
                // occupy the same number of displayed pixels on both axes.
                float scaleX=CELL*zoom;
                float scaleY=height*CARD_W*zoom/(tall?AURA_H:TRAIL_H);
                // Projection is a single mat4. Allocate it from the frame's
                // uniform arena, so no per-tile GPU buffer has to be created.
                projection.identity().m00(2*scaleX/W).m11(2*scaleY/H).m22(.08f)
                        .m30((2f*x+CELL)/W-1).m31((2f*y+height)/H-1).m32(.88f);
                if(!tall) projection.m31(projection.m31()-trails.centerY(i)*projection.m11());
                pass.setUniform("Projection",uniforms.writeTransform(projection).slice(0,64));
                if(showStars) {
                    view.rotationX(.05f).rotateY(-.24f+.48f*focus[i]);
                    stars.draw(pass,i,view,phase);
                } else if(showPulses) {
                    view.rotationX(.78f+.12f*focus[i]).rotateY(-.47f);
                    pulses.preview(pass,i,view,phase+.38+.10*(i%3));
                } else if(showAuras) {
                    view.rotationX(i==2?.40f:.23f).rotateY(-.44f+.63f*focus[i]);
                    float center=Math.max(1f,auraScale+PlayerAuras.lift(i,auraScale));
                    offset.set(0,0,-5).mulTransposeDirection(view).add(0,-center,0);
                    avatar.set(skin.model()==PlayerModelType.SLIM?1:0,(float)phase,0,0);
                    pass.setPipeline(RenderSystem.getCompiledPipeline(AVATAR));
                    pass.setUniform("DynamicTransforms",uniforms.writeTransform(view,avatar,offset,identity));
                    pass.setUniform("Skin",mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView(),
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    EffectQuads.draw(pass,6*6*6*2);
                    auras.drawStyle(pass,i,(float)phase,view,offset);
                } else {
                    pass.setUniform("DynamicTransforms",uniforms.writeTransform(identity));
                    trails.draw(pass,i);
                }
            }
        }
        if(!tall) trails.finish();
    }

    public static void release() {
        if(atlas==null) return;
        if(atlas.trails!=null) atlas.trails.close();
        atlas.pulses.releasePreview();
        if(atlas.stars!=null) atlas.stars.close();
        atlas.target.destroyBuffers();
        atlas=null;
    }
}
