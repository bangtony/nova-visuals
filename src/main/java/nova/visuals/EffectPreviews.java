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
    private static final int CARD_W=216,AURA_H=200,TRAIL_H=70,HERO_W=684;
    private static final float HERO_BLOCKS=3.2f,HERO_DISTANCE=5.5f; // the height of the view and its camera
    private static final long TURN=220_000_000L;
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
    private final Matrix4f[] targetProjs={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final Matrix4f[] targetViews={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final Vector3f[] targetOffsets={new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
    private final com.mojang.renderpearl.api.buffers.GpuBufferSlice[] projections=new com.mojang.renderpearl.api.buffers.GpuBufferSlice[3];
    private PlayerTrails.Gallery trails;
    private boolean pending,showAuras,showPulses,showStars,showGlass,showPearls,showTargetEsp,showPerson,showWings;
    private long previous;
    private double phase;
    private long lastUse;
    private int hover;
    private int auraPage;
    private long turned;
    private final float[] focus=new float[Trails.STYLES.length];
    private final WingHalo[] halos={new WingHalo(),new WingHalo()};

    /** The page is the one that the drawing of the window shows now. */
    static void submit(GuiGraphicsExtractor g,TrackerDialog panel,int page,int alpha,boolean light) {
        long now=System.nanoTime();
        if(atlas==null) {
            atlas=new EffectPreviews();
            atlas.auraPage=panel.auras()?page:0;
            atlas.turned=now-TURN;
        }
        atlas.showAuras=panel.auras();
        atlas.showPulses=panel.jumpPulse();
        atlas.showStars=panel.constellations();
        atlas.showGlass=panel.shatter();
        atlas.showPearls=panel.pearl();
        atlas.showTargetEsp=panel.targetEsp();
        atlas.showPerson=atlas.showWings=false;
        boolean tall=atlas.showAuras || atlas.showPulses || atlas.showStars || atlas.showGlass || atlas.showPearls || atlas.showTargetEsp;
        atlas.hover=atlas.showTargetEsp?panel.hover-TargetEsp.MODE:panel.hover-TrailPanel.STYLE;
        atlas.pending=true;
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        float slide=0;
        if(atlas.showAuras) {
            if(atlas.auraPage!=page) {
                // A window that has just opened already appears by itself.
                atlas.turned=now-(now-atlas.lastUse>200_000_000L?TURN:0);
                atlas.auraPage=page;
            }
            double shown=ThemeTransition.radiusFraction(Math.clamp((now-atlas.turned)/(double)TURN,0.,1.));
            alpha=(int)Math.round(alpha*shown);
            slide=(float)((page==0?-16:16)*(1-shown));
        }
        if(atlas.hero()) {
            pose.translate(slide,0);
            int y=AuraPanel.HERO_Y+6;
            atlas.blit(gui,TrackerPipelines.text,pose,380-HERO_W/2,y,380+HERO_W/2,y+AuraPanel.HERO_VIEW,.5f/W,1-.5f/W,1-.5f/H,.5f/H,alpha,
                    light,380,AuraPanel.HERO_Y+AuraPanel.HERO_H/2,696,AuraPanel.HERO_H,AuraPanel.HERO_Y+AuraPanel.HERO_H-30);
            return;
        }
        pose.translate(slide,atlas.showAuras?AuraPanel.SHIFT:0);
        int rows=tall?2:5;
        int count=atlas.count();
        int height=tall?AURA_H:TRAIL_H;
        for(int i=0;i<count;i++) {
            int x=TrailPanel.styleX(i)-CARD_W/2;
            int middle=tall?AuraPanel.tileY(i):TrailPanel.styleY(i),y=middle-(tall?117:51);
            float u=(i%3)/3f,v=(float)(i/3)/rows;
            atlas.blit(gui,tall?TrackerPipelines.text:TrackerPipelines.trailPreview,pose,
                    x,y,x+CARD_W,y+height,u+.5f/W,u+1f/3-.5f/W,v+1f/rows-.5f/H,v+.5f/H,alpha,
                    light,x+CARD_W/2,middle,TrailPanel.TILE_W,tall?248:TrailPanel.TILE_H,middle+(tall?94:29));
        }
    }

    /** In the light theme nothing may leave the screen of the tile, see Menu.galleryTile. */
    private void blit(net.minecraft.client.renderer.state.gui.GuiRenderState gui,RenderPipeline pipeline,Matrix3x2f pose,
                      int x0,int y0,int x1,int y1,float u0,float u1,float v0,float v1,int alpha,
                      boolean light,int x,int y,int w,int h,int labelY) {
        if(light) {
            int left=Math.max(x0,x-w/2+Menu.SCREEN),right=Math.min(x1,x+w/2-Menu.SCREEN);
            int top=Math.max(y0,y-h/2+Menu.SCREEN),bottom=Math.min(y1,labelY-Menu.SCREEN_END);
            float du=(u1-u0)/(x1-x0),dv=(v1-v0)/(y1-y0);
            u1=u0+du*(right-x0);
            u0+=du*(left-x0);
            v1=v0+dv*(bottom-y0);
            v0+=dv*(top-y0);
            x0=left; x1=right; y0=top; y1=bottom;
        }
        gui.addGuiElement(new BlitRenderState(pipeline,texture,pose,x0,y0,x1,y1,u0,u1,v0,v1,alpha<<24|0xffffff,null));
    }

    /** Your own model on the stage of the name tag, down to the belt. The lower edge is at y. */
    static void person(GuiGraphicsExtractor g,int x,int y,int alpha) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=atlas.showPulses=atlas.showStars=atlas.showGlass=atlas.showPearls=atlas.showTargetEsp=false;
        atlas.showPerson=true;
        atlas.showWings=false;
        atlas.hover=-1;
        atlas.pending=true;
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new BlitRenderState(TrackerPipelines.text,atlas.texture,new Matrix3x2f(g.pose()),
                        x-CARD_W/2,y-AURA_H,x+CARD_W/2,y,.5f/W,1f/3-.5f/W,.5f-.5f/H,.5f/H,alpha<<24|0xffffff,null));
    }

    private static final int WINGS_W=Wings.TILE_W-12,WINGS_H=Wings.LABEL_Y-Wings.TILE_Y+Wings.TILE_H/2-18,WINGS_CELL=W/2,WINGS_ROWS=WINGS_CELL*WINGS_H/WINGS_W;
    /** Your own model with each kind of wings in the tiles of their window, seen from behind. */
    static void wings(GuiGraphicsExtractor g,int over,int alpha,boolean light) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=atlas.showPulses=atlas.showStars=atlas.showGlass=atlas.showPearls=atlas.showTargetEsp=atlas.showPerson=false;
        atlas.showWings=true;
        atlas.pending=true;
        atlas.hover=over;
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        for(int i=0;i<Wings.STYLES.length;i++) {
            int x=Wings.tileX(i),y=Wings.TILE_Y-Wings.TILE_H/2+4;
            atlas.blit(gui,TrackerPipelines.text,pose,x-WINGS_W/2,y,x+WINGS_W/2,y+WINGS_H,
                    (i*WINGS_CELL+.5f)/W,((i+1)*WINGS_CELL-.5f)/W,(WINGS_ROWS-.5f)/H,.5f/H,alpha,light,x,Wings.TILE_Y,Wings.TILE_W,Wings.TILE_H,Wings.LABEL_Y);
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
        return showPerson?1:showTargetEsp?TargetEsp.MODES.length:showPearls?PearlHelper.STYLES.length:showGlass?Shatter.STYLES.length:showStars?Constellations.STYLES.length:showPulses?JumpPulse.STYLES.length:showAuras?AuraPanel.count(auraPage):Trails.STYLES.length;
    }
    /** One aura on the whole atlas. */
    private boolean hero() { return showAuras && AuraPanel.count(auraPage)==1; }

    private void render() {
        long now=System.nanoTime();
        double dt=Math.clamp((now-previous)*1e-9,0.,.075);
        previous=now;
        if(showWings) { renderWings(dt); return; }
        boolean tall=showPerson || showAuras || showPulses || showStars || showGlass || showPearls || showTargetEsp;
        phase+=dt*.01*(showPerson?0:showTargetEsp?TargetEsp.values[0]:showPearls?PearlHelper.Param.SPEED.value:showGlass?Shatter.Param.SPEED.value:showStars?Constellations.Param.SPEED.value:showPulses?JumpPulse.Param.SPEED.value:showAuras?Auras.Param.SPEED.value:Trails.Param.SPEED.get());
        var mc=Minecraft.getInstance();
        var skin=mc.player==null?DefaultPlayerSkin.get(mc.getGameProfile()):mc.player.getSkin();
        // It cannot load any more once the pass is open.
        mc.getTextureManager().getTexture(skin.body().texturePath());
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
        boolean hero=hero();
        int cell=hero?W:CELL,height=hero?H:tall?H/2:H/5;
        int count=count(),first=showAuras?AuraPanel.first(auraPage):0;
        var uniforms=RenderSystem.getDynamicUniforms();
        for(int i=0;i<count;i++) focus[i]+=((hover==first+i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*10.));
        if(showTargetEsp) {
            for(int i=0;i<count;i++) {
                int tx=(i%3)*cell,ty=(i/3)*height;
                float tZoom=(1+.04f*focus[i])/2.95f;
                float sx=cell*tZoom,sy=height*CARD_W*tZoom/AURA_H;
                targetProjs[i].identity().m00(2*sx/W).m11(2*sy/H).m22(.08f)
                        .m30((2f*tx+cell)/W-1).m31((2f*ty+height)/H-1).m32(.88f);
                targetViews[i].rotationX(.20f).rotateY(-.36f+.52f*focus[i]);
                targetOffsets[i].set(0,0,-5).mulTransposeDirection(targetViews[i]).add(0,-.96f,0);
            }
            TargetRenderer.preparePreviews(targetProjs,targetViews,targetOffsets,phase);
        }
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova effect previews",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            for(int i=0;i<count;i++) {
                int x=(i%3)*cell,y=(i/3)*height;
                pass.enableScissor(x,y,cell,height);
                float auraScale=showAuras?PlayerAuras.scale(first+i):1f;
                float size=showPerson?1.66f:showTargetEsp?2.95f:showPearls?PearlRenderer.Preview.SIZE:showGlass?3.5f:showStars?4.3f:showPulses?1.92f:showAuras?2.83f*Math.max(1f,auraScale):trails.viewWidth(i);
                // A shard carries the picture of a body that stood still, so this gallery does not zoom.
                float zoom=(showGlass?1:1+.04f*focus[i])/size;
                // Account for the atlas-to-card aspect ratio. One block must
                // occupy the same number of displayed pixels on both axes.
                float scaleX=cell*zoom;
                float scaleY=height*CARD_W*zoom/(tall?AURA_H:TRAIL_H);
                if(hero) {
                    scaleY=H*(1+.03f*focus[i])/(HERO_BLOCKS*Math.max(1f,auraScale));
                    scaleX=scaleY*W*AuraPanel.HERO_VIEW/(H*HERO_W);
                }
                // Projection is a single mat4. Allocate it from the frame's
                // uniform arena, so no per-tile GPU buffer has to be created.
                projection.identity().m00(2*scaleX/W).m11(2*scaleY/H).m22(.08f)
                        .m30((2f*x+cell)/W-1).m31((2f*y+height)/H-1).m32(.88f);
                // Something that flies around needs depth: what is nearer is larger.
                float distance=hero?HERO_DISTANCE*Math.max(1f,auraScale):5;
                if(hero) projection.m00(projection.m00()*distance).m11(projection.m11()*distance)
                        .m22(0).m23(-1).m32(.05f).m33(0);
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
                } else if(showTargetEsp) {
                    view.set(targetViews[i]);
                    offset.set(targetOffsets[i]);
                    avatar(pass,skin,(float)phase);
                } else if(showAuras) {
                    view.rotationX(first+i==2?.40f:hero?.12f:.23f).rotateY(-.44f+.63f*focus[i]);
                    float center=hero?1.22f*Math.max(1f,auraScale):Math.max(1f,auraScale+PlayerAuras.lift(first+i,auraScale));
                    offset.set(0,0,-distance).mulTransposeDirection(view).add(0,-center,0);
                    avatar(pass,skin,(float)phase);
                    auras.drawStyle(pass,first+i,(float)phase,view,offset);
                } else {
                    pass.setUniform("DynamicTransforms",uniforms.writeTransform(identity));
                    trails.draw(pass,i);
                }
            }
        }
        if(showTargetEsp) TargetRenderer.drawPreviews(target,cell,height);
        if(showGlass) glass.draw(target,view,offset,clips,projections,phase,CELL,height);
        if(!tall) trails.finish();
        if(showPearls) pearls.finish();
    }
    private void renderWings(double dt) {
        phase+=dt;
        var mc=Minecraft.getInstance();
        var skin=mc.player==null?DefaultPlayerSkin.get(mc.getGameProfile()):mc.player.getSkin();
        // It cannot load any more once the pass is open.
        mc.getTextureManager().getTexture(skin.body().texturePath());
        EffectQuads.prepare(6*6*6*2);
        WingRenderer.tick(dt,Wings.style);
        for(int i=0;i<halos.length;i++) {
            focus[i]+=((hover==i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*10.));
            if(!WingRenderer.preparePreview(i)) continue;
            if(Wings.Param.GLOW.value==0) halos[i].close();
            else {
                wingView(i);
                WingRenderer.previewHalo(halos[i],view,offset,i,false);
            }
        }
        // The player and the wings fill the tile at every size of the wings.
        float wide=3.7f*Math.max(1f,.25f+.75f*Wings.Param.SIZE.value*.01f);
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova wings preview",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            for(int i=0;i<halos.length;i++) {
                float zoom=WINGS_CELL*(1+.05f*focus[i])/wide;
                projection.identity().m00(2*zoom/W).m11(2*zoom/H).m22(.08f)
                        .m30((2f*i+1)*WINGS_CELL/W-1).m31((float)WINGS_ROWS/H-1).m32(.88f);
                pass.enableScissor(i*WINGS_CELL,0,WINGS_CELL,WINGS_ROWS);
                pass.setUniform("Projection",RenderSystem.getDynamicUniforms().writeTransform(projection).slice(0,64));
                wingView(i);
                halos[i].draw(pass);
                avatar(pass,skin,(float)phase);
                WingRenderer.preview(pass,view,offset,i);
            }
        }
    }
    /** From behind, and from the side to which the player turns. */
    private void wingView(int i) {
        view.rotationX(.10f).rotateY((float)(Math.PI+(i==0?-1:1)*(.30+.24*Math.sin(phase*Math.PI/5))*(1-.8*focus[i])));
        offset.set(0,0,-5).mulTransposeDirection(view).add(0,-1.17f,0);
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
        TargetRenderer.releasePreviews();
        for(var halo:atlas.halos) halo.close();
        atlas.target.destroyBuffers();
        atlas=null;
        WingRenderer.trim();
    }
}
