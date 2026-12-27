package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.BufferUtils;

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
    private final Matrix4f[] glassProjs=java.util.stream.IntStream.range(0,Shatter.STYLES.length).mapToObj(i->new Matrix4f()).toArray(Matrix4f[]::new);
    private final Matrix4f[] clips=java.util.stream.IntStream.range(0,Shatter.STYLES.length).mapToObj(i->new Matrix4f()).toArray(Matrix4f[]::new);
    private final Matrix4f[] targetProjs={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final Matrix4f[] targetViews={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final Vector3f[] targetOffsets={new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
    private final com.mojang.renderpearl.api.buffers.GpuBufferSlice[] projections=new com.mojang.renderpearl.api.buffers.GpuBufferSlice[Shatter.STYLES.length];
    private PlayerTrails.Gallery trails;
    private boolean pending,showAuras,showPulses,showStars,showGlass,showPearls,showTargetEsp,showPerson,showWings,showCapes;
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
        boolean wasAuras=atlas.showAuras,wasTarget=atlas.showTargetEsp;
        atlas.showAuras=panel.auras();
        atlas.showPulses=panel.jumpPulse();
        atlas.showStars=panel.constellations();
        atlas.showGlass=panel.shatter();
        atlas.showPearls=panel.pearl();
        atlas.showTargetEsp=panel.targetEsp();
        atlas.showPerson=atlas.showWings=atlas.showCapes=false;
        boolean tall=atlas.showAuras || atlas.showPulses || atlas.showStars || atlas.showGlass || atlas.showPearls || atlas.showTargetEsp;
        atlas.hover=atlas.showTargetEsp?panel.hover-TargetEsp.MODE:panel.hover-TrailPanel.STYLE;
        atlas.pending=true;
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        float slide=0;
        boolean paged=atlas.showAuras || atlas.showTargetEsp;
        if(paged) {
            if(atlas.showAuras!=wasAuras || atlas.showTargetEsp!=wasTarget) {
                atlas.auraPage=page;
                atlas.turned=now-TURN;
            } else if(atlas.auraPage!=page) {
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
            int y=AuraPanel.HERO_Y+6,n=atlas.count(),w=AuraPanel.largeWidth(n);
            for(int i=0;i<n;i++) {
                int x=AuraPanel.largeX(n,i);
                atlas.blit(gui,TrackerPipelines.text,pose,x-w/2+6,y,x+w/2-6,y+AuraPanel.HERO_VIEW,
                        (float)i/n+.5f/W,(float)(i+1)/n-.5f/W,1-.5f/H,.5f/H,alpha,
                        light,x,AuraPanel.HERO_Y+AuraPanel.HERO_H/2,w,AuraPanel.HERO_H,AuraPanel.HERO_Y+AuraPanel.HERO_H-30);
            }
            return;
        }
        pose.translate(slide,paged?AuraPanel.SHIFT:0);
        int rows=tall?2:5;
        int count=atlas.count();
        int height=tall?AURA_H:TRAIL_H;
        for(int i=0;i<count;i++) {
            int width=atlas.showGlass?Shatter.tileW(i)-9:CARD_W,columns=atlas.showGlass?count:3;
            int x=(atlas.showGlass?Shatter.tileX(i):TrailPanel.styleX(i))-width/2;
            int middle=atlas.showGlass?Shatter.tileY(i):tall?AuraPanel.tileY(i):TrailPanel.styleY(i),y=middle-(tall?117:51);
            float du=atlas.showGlass?(W/columns)/(float)W:1f/columns;
            float u=(i%columns)*du,v=(float)(i/columns)/rows;
            atlas.blit(gui,tall?TrackerPipelines.text:TrackerPipelines.trailPreview,pose,
                    x,y,x+width,y+height,u+.5f/W,u+du-.5f/W,v+1f/rows-.5f/H,v+.5f/H,alpha,
                    light,x+width/2,middle,atlas.showGlass?Shatter.tileW(i):TrailPanel.TILE_W,tall?248:TrailPanel.TILE_H,middle+(tall?94:29));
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
        atlas.showWings=atlas.showCapes=false;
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
        atlas.showCapes=false;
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

    /** Your own model from behind with every cape, in the tiles of their window. */
    static void capes(GuiGraphicsExtractor g,int over,int alpha,boolean light) {
        if(atlas==null) atlas=new EffectPreviews();
        atlas.showAuras=atlas.showPulses=atlas.showStars=atlas.showGlass=atlas.showPearls=atlas.showTargetEsp=atlas.showPerson=atlas.showWings=false;
        atlas.showCapes=true;
        atlas.pending=true;
        atlas.hover=over;
        if(atlas.capeShape==null || atlas.capeLight!=light) atlas.layCapes(light);
        int left=Capes.tileX(0)-Capes.TILE_W/2,top=Capes.tileY(0)-Capes.TILE_H/2,last=Capes.STYLES.length-1;
        Quads.draw(atlas.capeShape,atlas.texture,g.pose(),left,top,Capes.tileX(3)+Capes.TILE_W/2-left,Capes.tileY(last)+Capes.TILE_H/2-top,alpha/255.);
    }
    /** The same pieces in every frame, so they are cut only once for a theme and go to the screen together. */
    private Quads.Shape capeShape;
    private boolean capeLight;
    private void layCapes(boolean light) {
        capeLight=light;
        var out=new Quads();
        for(int i=0;i<Capes.STYLES.length;i++) {
            int x=Capes.tileX(i),middle=Capes.tileY(i),y=middle-117;
            // The legs go out softly above the name, so that the cape itself can be large.
            int half=CAPE_W/2,end=light?Math.min(y+AURA_H,middle+Capes.LABEL-Menu.SCREEN_END):y+AURA_H,solid=end-FADE*STRIP;
            for(int k=0;k<=FADE;k++) {
                int from=k==0?y:solid+(k-1)*STRIP,to=solid+k*STRIP;
                float left=1-k/(FADE+1f);
                int x0=x-half,x1=x+half;
                float u0=(i%4)/4f+.5f/W,u1=(i%4+1)/4f-.5f/W;
                if(light) {
                    // Nothing may leave the screen of the tile, see blit.
                    float du=(u1-u0)/(x1-x0);
                    int l=Math.max(x0,x-Capes.TILE_W/2+Menu.SCREEN),r=Math.min(x1,x+Capes.TILE_W/2-Menu.SCREEN);
                    from=Math.max(from,middle-Capes.TILE_H/2+Menu.SCREEN);
                    u1=u0+du*(r-x0);
                    u0+=du*(l-x0);
                    x0=l;
                    x1=r;
                }
                out.add(x0,from,x1,to,u0,row(i,from-y),u1,row(i,to-y),Quads.fade(0xffffff,left*left*(3-2*left)));
            }
        }
        capeShape=out.shape();
    }
    private static final int FADE=11,STRIP=2,CAPE_W=157,CAPE_CELL=W/4;
    /** Where this line of a tile is in the atlas. */
    private static float row(int tile,int y) {
        float v=(tile/4)/2f;
        return Math.clamp(v+.5f*(1-(float)y/AURA_H),v+.5f/H,v+.5f-.5f/H);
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
        return showPerson?1:showTargetEsp?TargetEsp.count(auraPage):showPearls?PearlHelper.STYLES.length:showGlass?Shatter.STYLES.length:showStars?Constellations.STYLES.length:showPulses?JumpPulse.STYLES.length:showAuras?AuraPanel.count(auraPage):Trails.STYLES.length;
    }
    /** One style on the whole atlas. */
    private boolean hero() { return (showAuras && AuraPanel.count(auraPage)<=2) || (showTargetEsp && TargetEsp.count(auraPage)==1); }

    private void render() {
        long now=System.nanoTime();
        double dt=Math.clamp((now-previous)*1e-9,0.,.075);
        previous=now;
        if(showWings) { renderWings(dt); return; }
        if(showCapes) { renderCapes(dt); return; }
        boolean tall=showPerson || showAuras || showPulses || showStars || showGlass || showPearls || showTargetEsp;
        phase+=dt*.01*(showPerson?0:showTargetEsp?TargetEsp.values[0]:showPearls?PearlHelper.Param.SPEED.value:showGlass?Shatter.Param.SPEED.value:showStars?Constellations.Param.SPEED.value:showPulses?JumpPulse.Param.SPEED.value:showAuras?Auras.Param.SPEED.value:Trails.Param.SPEED.get());
        var mc=Minecraft.getInstance();
        var skin=Lobby.mine(mc);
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
        int columns=showGlass?Shatter.STYLES.length:3,cell=hero?W/count():W/columns,height=hero?H:tall?H/2:H/5;
        int count=count(),first=showAuras?AuraPanel.first(auraPage):showTargetEsp?TargetEsp.first(auraPage):0;
        var uniforms=RenderSystem.getDynamicUniforms();
        for(int i=0;i<count;i++) focus[i]+=((hover==first+i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*10.));
        if(showTargetEsp) {
            for(int i=0;i<count;i++) {
                int tx=(i%3)*cell,ty=(i/3)*height;
                float tZoom=(1+.04f*focus[i])/2.95f;
                float sx=cell*tZoom,sy=height*CARD_W*tZoom/AURA_H;
                if(hero) {
                    sy=H*(1+.03f*focus[i])/2.8f;
                    sx=sy*W*AuraPanel.HERO_VIEW/(H*HERO_W);
                }
                targetProjs[i].identity().m00(2*sx/W).m11(2*sy/H).m22(.08f)
                        .m30((2f*tx+cell)/W-1).m31((2f*ty+height)/H-1).m32(.88f);
                targetViews[i].rotationX(.20f).rotateY(-.36f+.52f*focus[i]);
                targetOffsets[i].set(0,0,-5).mulTransposeDirection(targetViews[i]).add(0,-.96f,0);
            }
            TargetRenderer.preparePreviews(first,count,targetProjs,targetViews,targetOffsets,phase);
            if(hero && first==TargetRenderer.OUTLINE) {
                float previewSize=Math.clamp(TargetEsp.values[1]*.01f,.5f,1.35f);
                TargetScan.preparePreview(phase,previewSize,TargetRenderer.previewHit);
            }
        }
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova effect previews",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            for(int i=0;i<count;i++) {
                int x=(i%columns)*cell,y=(i/columns)*height;
                pass.enableScissor(x,y,cell,height);
                float auraScale=showAuras?PlayerAuras.scale(first+i):1f;
                float size=showPerson?1.66f:showTargetEsp?2.95f:showPearls?PearlRenderer.Preview.SIZE:showGlass?(Shatter.tileW(i)-9)/(i==Shatter.RIFT?49f:71f):showStars?4.3f:showPulses?1.92f:showAuras?2.83f*Math.max(1f,auraScale):trails.viewWidth(i);
                // A shard carries the picture of a body that stood still, so this gallery does not zoom.
                float zoom=(showGlass?1:1+.04f*focus[i])/size;
                // Account for the atlas-to-card aspect ratio. One block must
                // occupy the same number of displayed pixels on both axes.
                float scaleX=cell*zoom;
                float scaleY=height*(showGlass?Shatter.tileW(i)-9:CARD_W)*zoom/(tall?AURA_H:TRAIL_H);
                if(hero) {
                    scaleY=H*(1+.03f*focus[i])/(HERO_BLOCKS*Math.max(1f,auraScale));
                    scaleX=scaleY*cell*AuraPanel.HERO_VIEW/(H*(AuraPanel.largeWidth(count)-12));
                }
                // Projection is a single mat4. Allocate it from the frame's
                // uniform arena, so no per-tile GPU buffer has to be created.
                projection.identity().m00(2*scaleX/W).m11(2*scaleY/H).m22(.08f)
                        .m30((2f*x+cell)/W-1).m31((2f*y+height)/H-1).m32(.88f);
                // Something that flies around needs depth: what is nearer is larger.
                float distance=hero?HERO_DISTANCE*Math.max(1f,auraScale):5;
                // Shift each perspective view in clip space in proportion to its depth.
                if(hero) projection.m00(projection.m00()*distance).m11(projection.m11()*distance)
                        .m20(-projection.m30()).m30(0).m22(0).m23(-1).m32(.05f).m33(0);
                if(showTargetEsp) projection.set(targetProjs[i]);
                else if(!tall) projection.m31(projection.m31()-trails.centerY(i)*projection.m11());
                // Consecutive broken avatars skip the transform between projections. The uniform
                // cache retains the matrix reference, so each glass tile needs a distinct one.
                var written=uniforms.writeTransform(showGlass?glassProjs[i].set(projection):projection).slice(0,64);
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
                    if(first+i==TargetRenderer.OUTLINE) TargetScan.drawPreview(pass,skin.body().texturePath());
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
        if(showTargetEsp) TargetRenderer.drawPreviews(target,first,count,cell,height);
        if(showGlass) glass.draw(target,view,offset,clips,projections,phase,cell,height,skin.body().texturePath());
        if(!tall) trails.finish();
        if(showPearls) pearls.finish();
    }
    /** Where each tile of the capes is, how it is turned, and the player in it. All of that goes to the graphics card at once. */
    private final Matrix4f[] capeTiles=new Matrix4f[Capes.STYLES.length],capeViews=new Matrix4f[Capes.STYLES.length];
    private final Vector3f[] capeOffsets=new Vector3f[Capes.STYLES.length];
    private final DynamicGpuData.Transform[] capeParts=new DynamicGpuData.Transform[3*Capes.STYLES.length];
    private GpuBuffer capeData;
    private ByteBuffer capeBytes;
    private int capeStride;
    {
        for(int i=0;i<capeTiles.length;i++) {
            capeParts[3*i]=new DynamicGpuData.Transform(capeTiles[i]=new Matrix4f(),avatar,offset,identity);
            capeParts[3*i+1]=new DynamicGpuData.Transform(capeViews[i]=new Matrix4f(),avatar,capeOffsets[i]=new Vector3f(),identity);
        }
    }
    private void renderCapes(double dt) {
        phase+=dt;
        var mc=Minecraft.getInstance();
        var skin=Lobby.mine(mc);
        // It cannot load any more once the pass is open.
        mc.getTextureManager().getTexture(skin.body().texturePath());
        EffectQuads.prepare(6*6*6*2);
        var gallery=CapeRenderer.gallery();
        boolean ready=gallery.prepare(dt,focus);
        final int height=H/2,count=Capes.STYLES.length;
        avatar.set(skin.model()==PlayerModelType.SLIM?1:0,(float)phase,0,0);
        for(int i=0;i<count;i++) {
            focus[i]+=((hover==i?1f:0f)-focus[i])*(float)(1.-Math.exp(-dt*7.));
            int x=(i%4)*CAPE_CELL,y=(i/4)*height;
            float zoom=(1+.06f*focus[i])/1.52f;
            capeTiles[i].identity().m00(2*CAPE_CELL*zoom/W).m11(2*height*CAPE_W*zoom/AURA_H/H).m22(.08f)
                    .m30((2f*x+CAPE_CELL)/W-1).m31((2f*y+height)/H-1).m32(.88f);
            // All of them turn slowly. The one under the cursor turns its back to us and flies.
            capeViews[i].rotationX(.10f).rotateY((float)(Math.PI+(.42+.20*Math.sin(phase*Math.PI/5-i*.35))*(1-.75*focus[i])));
            capeOffsets[i].set(0,0,-5).mulTransposeDirection(capeViews[i]).add(0,-1.15f,0);
            capeParts[3*i+2]=gallery.place(capeViews[i],capeOffsets[i],i);
        }
        if(capeData==null) {
            capeStride=CapeRenderer.aligned(DynamicGpuData.TRANSFORM_UBO_SIZE);
            capeData=RenderSystem.getDevice().createBuffer(()->"Nova cape tiles",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,capeStride*capeParts.length);
            capeBytes=BufferUtils.createByteBuffer(capeStride*capeParts.length);
        }
        for(int i=0;i<capeParts.length;i++) capeParts[i].write(capeBytes.position(i*capeStride));
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(capeData.slice(),capeBytes.clear());
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova capes preview",target.getColorTextureView(),TRANSPARENT,
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(AVATAR));
            skin(pass,skin);
            for(int i=0;i<count;i++) {
                capeTile(pass,i);
                pass.setUniform("DynamicTransforms",capePart(3*i+1));
                EffectQuads.draw(pass,6*6*6*2);
            }
            if(!ready) return;
            gallery.begin(pass);
            for(int i=0;i<count;i++) {
                capeTile(pass,i);
                gallery.draw(pass,capePart(3*i+2),i);
            }
        }
    }
    private com.mojang.renderpearl.api.buffers.GpuBufferSlice capePart(int part) { return capeData.slice(part*capeStride,DynamicGpuData.TRANSFORM_UBO_SIZE); }
    private void capeTile(com.mojang.renderpearl.api.commands.RenderPass pass,int i) {
        pass.enableScissor((i%4)*CAPE_CELL,(i/4)*(H/2),CAPE_CELL,H/2);
        pass.setUniform("Projection",capeData.slice(3*i*capeStride,64));
    }
    private void renderWings(double dt) {
        phase+=dt;
        var mc=Minecraft.getInstance();
        var skin=Lobby.mine(mc);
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
        skin(pass,skin);
        EffectQuads.draw(pass,6*6*6*2);
    }
    private static void skin(com.mojang.renderpearl.api.commands.RenderPass pass,net.minecraft.world.entity.player.PlayerSkin skin) {
        pass.setUniform("Skin",Minecraft.getInstance().getTextureManager().getTexture(skin.body().texturePath()).getTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
    }

    public static void release() {
        CapeRenderer.rest();
        if(atlas==null) return;
        if(atlas.trails!=null) atlas.trails.close();
        atlas.pulses.releasePreview();
        if(atlas.stars!=null) atlas.stars.close();
        if(atlas.glass!=null) atlas.glass.close();
        if(atlas.pearls!=null) atlas.pearls.close();
        TargetRenderer.releasePreviews();
        for(var halo:atlas.halos) halo.close();
        if(atlas.capeData!=null) atlas.capeData.close();
        atlas.target.destroyBuffers();
        atlas=null;
        WingRenderer.trim();
    }
}
