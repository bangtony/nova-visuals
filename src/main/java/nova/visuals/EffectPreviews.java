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
    private ShatterRenderer.Preview glass;
    private PearlRenderer.Preview pearls;
    private final Matrix4f[] clips={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final com.mojang.renderpearl.api.buffers.GpuBufferSlice[] projections=new com.mojang.renderpearl.api.buffers.GpuBufferSlice[3];
    private PlayerTrails.Gallery trails;
    private final Matrix4f swatches=new Matrix4f(),spans=new Matrix4f();
    private final Vector4f lighting=new Vector4f();
    private boolean pending,showAuras,showPulses,showStars,showGlass,showPearls,showPerson,showWings,lightTheme;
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
        atlas.showGlass=panel.shatter();
        atlas.showPearls=panel.pearl();
        atlas.showPerson=atlas.showWings=false;
        boolean tall=atlas.showAuras || atlas.showPulses || atlas.showStars || atlas.showGlass || atlas.showPearls;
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

    /** Your own model on the stage of the name tag, down to the belt. The lower edge is at y. */
    static void person(GuiGraphicsExtractor g,int x,int y,int alpha,boolean light) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=atlas.showPulses=atlas.showStars=atlas.showGlass=atlas.showPearls=false;
        atlas.showPerson=true;
        atlas.showWings=false;
        atlas.lightTheme=light;
        atlas.hover=-1;
        atlas.pending=true;
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new BlitRenderState(TrackerPipelines.text,atlas.texture,new Matrix3x2f(g.pose()),
                        x-CARD_W/2,y-AURA_H,x+CARD_W/2,y,.5f/W,1f/3-.5f/W,.5f-.5f/H,.5f/H,alpha<<24|0xffffff,null));
    }

    private static final int WINGS_W=696,WINGS_H=W*Wings.STAGE_H/WINGS_W;
    /** Your own model with the wings on the stage of their window, seen from behind. */
    static void wings(GuiGraphicsExtractor g,int x,int y,int alpha) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=atlas.showPulses=atlas.showStars=atlas.showGlass=atlas.showPearls=atlas.showPerson=false;
        atlas.showWings=true;
        atlas.pending=true;
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new BlitRenderState(TrackerPipelines.text,atlas.texture,new Matrix3x2f(g.pose()),
                        x,y,x+WINGS_W,y+Wings.STAGE_H,.5f/W,1-.5f/W,(WINGS_H-.5f)/H,.5f/H,alpha<<24|0xffffff,null));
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
        return showPerson?1:showPearls?PearlHelper.STYLES.length:showGlass?Shatter.STYLES.length:showStars?Constellations.STYLES.length:showPulses?JumpPulse.STYLES.length:showAuras?Auras.STYLES.length:Trails.STYLES.length;
    }

    private void render() {
        long now=System.nanoTime();
        double dt=Math.clamp((now-previous)*1e-9,0.,.075);
        previous=now;
        if(showWings) { renderWings(dt); return; }
        boolean tall=showPerson || showAuras || showPulses || showStars || showGlass || showPearls;
        phase+=dt*.01*(showPerson?0:showPearls?PearlHelper.Param.SPEED.value:showGlass?Shatter.Param.SPEED.value:showStars?Constellations.Param.SPEED.value:showPulses?JumpPulse.Param.SPEED.value:showAuras?Auras.Param.SPEED.value:Trails.Param.SPEED.get());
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
        if(showGlass) {
            if(glass==null) glass=new ShatterRenderer.Preview();
            var wearer=new net.minecraft.client.renderer.entity.state.AvatarRenderState();
            wearer.skin=skin;
            glass.prepare(mc.getEntityRenderDispatcher().getRenderer(wearer).getModel());
        }
        if(showPearls) {
            if(pearls==null) pearls=new PearlRenderer.Preview();
            pearls.prepare(phase);
        }
        if(tall) EffectQuads.prepare(showPearls?PearlRenderer.INDICES:showStars?ConstellationRenderer.INDICES:showAuras?6*2048:6);
        int height=tall?H/2:H/5;
        int count=count();
        var uniforms=RenderSystem.getDynamicUniforms();
        // One draw for the entire atlas, under the models. RGB24 integers are
        // exactly representable as floats in the frame's uniform arena.
        for(int i=0;i<count;i++) {
            focus[i]+=((hover==i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*10.));
            if(tall) {
                for(int j=0;j<2;j++) swatches.set(i/2,2*(i%2)+j,
                        showPerson?HudSettings.style().accent()&0xffffff:showPearls?j==0?PearlHelper.core(phase):PearlHelper.swatch(phase):showGlass?Shatter.swatch(i,j):showStars?Constellations.swatch(i,j):showPulses?JumpPulse.swatch(i,j):Auras.swatch(i,j));
            } else spans.set(i/4,i%4,trails.ageSpan(i,1+.04f*focus[i]));
        }
        if(!tall) swatches.m00(Trails.startColor).m01(Trails.end());
        lighting.set((float)phase,tall?-1:Trails.mode(),lightTheme?1:0,
                showPerson?-1:showPearls?PearlHelper.style:showGlass?Shatter.style:showStars?Constellations.style:showPulses?JumpPulse.style:showAuras?Auras.style:Trails.style);
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova effect previews",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BACKLIGHT));
            pass.setUniform("PreviewLight",uniforms.writeTransform(swatches,lighting,offset.zero(),spans));
            // The stage of the name tag has its own light.
            if(!showPerson) pass.draw(3,1,0,0);
            for(int i=0;i<count;i++) {
                int x=(i%3)*CELL,y=(i/3)*height;
                pass.enableScissor(x,y,CELL,height);
                float auraScale=showAuras?PlayerAuras.scale(i):1f;
                float size=showPerson?1.66f:showPearls?PearlRenderer.Preview.SIZE:showGlass?3.5f:showStars?4.3f:showPulses?1.92f:showAuras?2.83f*Math.max(1f,auraScale):trails.viewWidth(i);
                // A shard carries the picture of a body that stood still, so this gallery does not zoom.
                float zoom=(showGlass?1:1+.04f*focus[i])/size;
                // Account for the atlas-to-card aspect ratio. One block must
                // occupy the same number of displayed pixels on both axes.
                float scaleX=CELL*zoom;
                float scaleY=height*CARD_W*zoom/(tall?AURA_H:TRAIL_H);
                // Projection is a single mat4. Allocate it from the frame's
                // uniform arena, so no per-tile GPU buffer has to be created.
                projection.identity().m00(2*scaleX/W).m11(2*scaleY/H).m22(.08f)
                        .m30((2f*x+CELL)/W-1).m31((2f*y+height)/H-1).m32(.88f);
                if(!tall) projection.m31(projection.m31()-trails.centerY(i)*projection.m11());
                var written=uniforms.writeTransform(projection).slice(0,64);
                pass.setUniform("Projection",written);
                if(showPerson) {
                    view.rotationX(.06f).rotateY(-.36f+.16f*(float)Math.sin(now%8_000_000_000L*1e-9*Math.PI/4));
                    offset.set(0,0,-5).mulTransposeDirection(view).add(0,-1.56f,0);
                    avatar(pass,skin,0);
                } else if(showPearls) {
                    view.rotationX(.30f).rotateY(-.30f+.20f*focus[i]);
                    pearls.draw(pass,i,view);
                } else if(showGlass) {
                    view.rotationX(.10f).rotateY(-.38f);
                    offset.set(0,0,-5).mulTransposeDirection(view).add(0,-1.12f,0);
                    projections[i]=written;
                    projection.mul(view,clips[i]);
                    if(!glass.alive(i,phase)) continue;
                    avatar(pass,skin,0);
                } else if(showStars) {
                    view.rotationX(.05f).rotateY(-.24f+.48f*focus[i]);
                    stars.draw(pass,i,view,phase);
                } else if(showPulses) {
                    view.rotationX(.78f+.12f*focus[i]).rotateY(-.47f);
                    pulses.preview(pass,i,view,phase+.38+.10*(i%3));
                } else if(showAuras) {
                    view.rotationX(i==2?.40f:.23f).rotateY(-.44f+.63f*focus[i]);
                    float center=Math.max(1f,auraScale+PlayerAuras.lift(i,auraScale));
                    offset.set(0,0,-5).mulTransposeDirection(view).add(0,-center,0);
                    avatar(pass,skin,(float)phase);
                    auras.drawStyle(pass,i,(float)phase,view,offset);
                } else {
                    pass.setUniform("DynamicTransforms",uniforms.writeTransform(identity));
                    trails.draw(pass,i);
                }
            }
        }
        if(showGlass) glass.draw(target,view,offset,clips,projections,phase,CELL,height);
        if(!tall) trails.finish();
        if(showPearls) pearls.finish();
    }
    private void renderWings(double dt) {
        phase+=dt;
        var mc=Minecraft.getInstance();
        var skin=mc.player==null?DefaultPlayerSkin.get(mc.getGameProfile()):mc.player.getSkin();
        EffectQuads.prepare(6*6*6*2);
        WingRenderer.preparePreview();
        // The model stays whole at every size of the wings.
        float top=Math.max(2.05f,WingRenderer.top()),zoom=WINGS_H/(top+.24f);
        projection.identity().m00(2*zoom/W).m11(2*zoom/H).m22(.08f).m31((float)WINGS_H/H-1).m32(.88f);
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova wings preview",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.enableScissor(0,0,W,WINGS_H);
            pass.setUniform("Projection",RenderSystem.getDynamicUniforms().writeTransform(projection).slice(0,64));
            view.rotationX(.10f).rotateY((float)(Math.PI+.62*Math.sin(phase*Math.PI/5)));
            offset.set(0,0,-5).mulTransposeDirection(view).add(0,-top*.5f,0);
            avatar(pass,skin,(float)phase);
            WingRenderer.preview(pass,view,offset,dt);
        }
    }
    private void avatar(com.mojang.renderpearl.api.commands.RenderPass pass,net.minecraft.world.entity.player.PlayerSkin skin,float time) {
        avatar.set(skin.model()==PlayerModelType.SLIM?1:0,time,0,0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(AVATAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,avatar,offset,identity));
        pass.setUniform("Skin",Minecraft.getInstance().getTextureManager().getTexture(skin.body().texturePath()).getTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,6*6*6*2);
    }

    public static void release() {
        if(atlas==null) return;
        if(atlas.trails!=null) atlas.trails.close();
        atlas.pulses.releasePreview();
        if(atlas.stars!=null) atlas.stars.close();
        if(atlas.glass!=null) atlas.glass.close();
        if(atlas.pearls!=null) atlas.pearls.close();
        atlas.target.destroyBuffers();
        atlas=null;
        WingRenderer.trim();
    }
}
