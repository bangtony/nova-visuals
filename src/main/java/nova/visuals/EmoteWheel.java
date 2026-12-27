package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import net.minecraft.resources.Identifier;
import static org.lwjgl.sdl.SDLScancode.*;

/** Radial frosted-glass emote wheel using the shared TrackerGlass world blur and SDF rounded annular sectors. */
final class EmoteWheel extends Screen {
    static final int NONE=0,CIGAR_3D=1,CIGAR_1P=2,CAGE=3,EMOTE_COUNT=4;
    static final int MAX_SLOTS=8;
    static final int[] SLOT_COUNTS={3,4,6,8};
    static final int[] DEFAULT_SLOTS={CIGAR_3D,CIGAR_1P,CAGE,NONE,NONE,NONE,NONE,NONE};

    private static final String[] EMOTE_NAMES={"Empty slot","Terminator","Cigar (1P)","Johnny Cage"};
    private static final String[] SHORT_NAMES={"+","Terminator","Cigar 1P","Cage"};
    private static final MenuIcon[] EMOTE_ICONS={null,MenuIcon.FIRE,MenuIcon.HANDS,MenuIcon.MASK};

    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/emote_wheel"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/emote_wheel"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("InSampler",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Art",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private static final int ART_W=512,ART_H=768,CELL_W=256,CELL_H=51;
    private static final int CELL_STOP=8;
    private static final double TWO_PI=Math.PI*2.;

    // Base proportions at 1080p (scaled by viewport height / 1080 * wheelScale).
    private static final float BASE_OUTER=258f,BASE_INNER=142f,BASE_GAP=8.5f,BASE_CORNER=14f,BASE_POP=14f;
    private static final float BASE_PILL_W=236f,BASE_PILL_H=52f;
    private static final float ART_SPAN=BASE_OUTER*2.32f;

    private record AtlasKey(int count,int slotsHash,boolean light,int accent,int langRev)
            implements ToIntFunction<Graphics2D> {
        @Override public int applyAsInt(Graphics2D g) { return paintAtlas(g,this); }
    }
    private record PreviewKey(int count,int slotsHash,boolean light,int accent,int langRev,int hovered)
            implements ToIntFunction<Graphics2D> {
        @Override public int applyAsInt(Graphics2D g) { return paintPreviewImage(g,this); }
    }

    private static PaintedTexture atlas;
    private static PaintedTexture previewTex;
    private static AtlasKey atlasKey;
    private static PreviewKey previewKey;
    private static int previewHover;
    private static long previewStart;

    private static final Matrix4f matA=new Matrix4f();
    private static final Matrix4f matB=new Matrix4f();
    private static final Matrix3x2f glassPlace=new Matrix3x2f();
    private static final Vector4f vecColor=new Vector4f();
    private static final Vector3f vecOffset=new Vector3f();

    private static final float[] hover=new float[MAX_SLOTS];
    private static float centerHover;
    private static float progress;
    private static float labelAlpha;
    private static int lastLabelCell=-1;
    private static int hovered=-1;
    private static boolean hoverCenter;
    private static boolean open;
    private static boolean holdOpened;
    private static long lastFrame;
    private static long artVersion;
    private static int cachedSlotsHash;

    private static EmoteWheel activeScreen;

    private EmoteWheel(boolean hold) {
        super(Component.empty());
        holdOpened=hold;
    }

    static boolean active() { return open || progress>.004f; }
    static boolean isOpen() { return open; }

    static String emoteName(int id) { return Lang.of(EMOTE_NAMES[Math.clamp(id,0,EMOTE_COUNT-1)]); }
    static String shortName(int id) { return Lang.of(SHORT_NAMES[Math.clamp(id,0,EMOTE_COUNT-1)]); }

    static void open(boolean hold) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.gui==null || mc.gui.overlay()!=null) return;
        if (!Panels.EMOTES.enabled) return;
        if (open) {
            if (!hold) close();
            return;
        }
        hovered=-1;
        hoverCenter=false;
        open=true;
        lastFrame=System.nanoTime();
        activeScreen=new EmoteWheel(hold);
        mc.gui.setScreen(activeScreen);
        UiSounds.play(UiSounds.Kind.OPEN);
    }

    static void close() {
        if (!open) return;
        open=false;
        holdOpened=false;
        var mc=Minecraft.getInstance();
        if (mc.gui!=null && mc.gui.screen() instanceof EmoteWheel) mc.gui.setScreen(null);
        activeScreen=null;
    }

    static void release() {
        if (atlas!=null) { atlas.release(); atlas=null; }
        if (previewTex!=null) { previewTex.release(); previewTex=null; }
        atlasKey=null;
        previewKey=null;
        open=false;
        progress=0f;
        labelAlpha=0f;
        lastLabelCell=-1;
        hovered=-1;
        hoverCenter=false;
        activeScreen=null;
    }

    static void previewClosed() {
        if (previewTex!=null) { previewTex.release(); previewTex=null; }
        previewKey=null;
        previewStart=0;
    }

    static void markDirty() {
        artVersion++;
        previewKey=null;
    }

    private static int slotsHash(int[] slots,int count) {
        int h=count;
        for (int i=0;i<count;i++) h=h*31+slots[i];
        return h;
    }

    private static float angleOffset(int count) {
        // 3-slot wheel matches the iconic top-gap triangle (top-right, bottom, top-left).
        // Even slot counts (4/6/8) put slot 0 cleanly at 12 o'clock.
        return count==3?(float)(-Math.PI*.5+Math.PI/3.):(float)(-Math.PI*.5);
    }

    private static float halfSpan(int count) {
        return (float)(Math.PI/count);
    }

    private static float wheelScale(int height) {
        return Math.clamp(height/1080f,.55f,2.6f)*Panels.EMOTES.wheelScale();
    }

    static boolean key(int action,KeyEvent event) {
        if (!Panels.EMOTES.enabled) return false;
        int code=event.key();
        int wheelKey=Panels.EMOTES.wheelKey();
        if (code!=wheelKey || wheelKey==0) return false;
        if (event.hasControlDown() || event.hasAltDown() || InputConstants.isKeyDown(SDL_SCANCODE_F3)) return false;

        if (action==InputConstants.PRESS) {
            var mc=Minecraft.getInstance();
            if (open) {
                if (!Panels.EMOTES.holdMode()) close();
                return true;
            }
            if (mc.player==null || mc.gui==null || mc.gui.screen()!=null || mc.gui.overlay()!=null) return false;
            if (Freelook.active()) return false;
            open(Panels.EMOTES.holdMode());
            return true;
        } else if (action==InputConstants.RELEASE && open && holdOpened) {
            commitSelection();
            return true;
        }
        return false;
    }

    static void tick(Minecraft mc) {
        if (open && holdOpened) {
            int wheelKey=Panels.EMOTES.wheelKey();
            if (wheelKey==0 || !mc.isWindowActive() || !InputConstants.isKeyDown(wheelKey)) {
                commitSelection();
            }
        }
        if (open && (mc.player==null || !mc.player.isAlive() || !Panels.EMOTES.enabled)) close();
    }

    private static void commitSelection() {
        int slot=hovered;
        boolean center=hoverCenter;
        close();
        if (center) {
            if (Emotes.playing()) Emotes.stop();
            return;
        }
        if (slot<0) return;
        int id=Panels.EMOTES.slot(slot);
        if (id!=NONE) Emotes.play(id);
    }

    private void updateHover(double mx,double my) {
        var window=Minecraft.getInstance().getWindow();
        float gs=window.getGuiScale();
        float px=(float)(mx*gs)-window.getWidth()*.5f;
        float py=(float)(my*gs)-window.getHeight()*.5f;
        float s=wheelScale(window.getHeight());
        float dist=(float)Math.hypot(px,py);
        float inner=BASE_INNER*s;
        float outer=(BASE_OUTER+BASE_POP+24f)*s;
        if (dist<inner) {
            hoverCenter=Emotes.playing();
            hovered=-1;
            return;
        }
        hoverCenter=false;
        if (dist>outer) {
            hovered=-1;
            return;
        }
        int count=Panels.EMOTES.slotCount();
        double angle=Math.atan2(py,px)-angleOffset(count)+Math.PI/count;
        angle=((angle%TWO_PI)+TWO_PI)%TWO_PI;
        hovered=Math.clamp((int)(angle/(TWO_PI/count)),0,count-1);
    }

    // ---- Screen overrides ----
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float delta) {}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        updateHover(mx,my);
    }
    @Override public void mouseMoved(double mx,double my) { updateHover(mx,my); }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
        updateHover(event.x(),event.y());
        if (event.button()==InputConstants.MOUSE_BUTTON_RIGHT) {
            if (hovered>=0) {
                Panels.EMOTES.cycleSlot(hovered);
                UiSounds.play(UiSounds.Kind.CLICK);
                return true;
            }
            close();
            return true;
        }
        if (event.button()==InputConstants.MOUSE_BUTTON_LEFT) {
            if (hoverCenter) {
                Emotes.stop();
                UiSounds.play(UiSounds.Kind.TOGGLE_OFF);
                close();
                return true;
            }
            if (hovered>=0) {
                int id=Panels.EMOTES.slot(hovered);
                if (id==NONE) {
                    Panels.EMOTES.cycleSlot(hovered);
                    UiSounds.play(UiSounds.Kind.CLICK);
                } else {
                    UiSounds.play(UiSounds.Kind.TOGGLE_ON);
                    close();
                    Emotes.play(id);
                }
                return true;
            }
            close();
            return true;
        }
        return false;
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int code=event.key();
        if (code==SDL_SCANCODE_ESCAPE) { close(); return true; }
        if (code>=SDL_SCANCODE_1 && code<=SDL_SCANCODE_8) {
            int slot=code-SDL_SCANCODE_1;
            if (slot<Panels.EMOTES.slotCount()) {
                int id=Panels.EMOTES.slot(slot);
                if (id!=NONE) {
                    UiSounds.play(UiSounds.Kind.TOGGLE_ON);
                    close();
                    Emotes.play(id);
                    return true;
                }
            }
        }
        if (code==Panels.EMOTES.wheelKey() && !holdOpened) {
            close();
            return true;
        }
        return super.keyPressed(event);
    }
    @Override public boolean keyReleased(KeyEvent event) {
        if (holdOpened && event.key()==Panels.EMOTES.wheelKey()) {
            commitSelection();
            return true;
        }
        return super.keyReleased(event);
    }
    @Override public void onClose() { close(); }
    @Override public void removed() {
        open=false;
        holdOpened=false;
        activeScreen=null;
    }

    // ---- Rendering in Core.guiEnd() ----
    static void draw() {
        if (!open && progress<=.004f) return;
        long now=System.nanoTime();
        float dt=lastFrame==0?0f:(float)Math.clamp((now-lastFrame)*1e-9,0.,.05);
        lastFrame=now;

        float target=open?1f:0f;
        progress+=(target-progress)*(1f-(float)Math.exp(-dt*(open?16f:14f)));
        if (!open && progress<.005f) {
            progress=0f;
            labelAlpha=0f;
            lastLabelCell=-1;
            return;
        }

        int count=Panels.EMOTES.slotCount();
        float hoverRate=1f-(float)Math.exp(-dt*18f);
        for (int i=0;i<MAX_SLOTS;i++) {
            float want=open && i==hovered?1f:0f;
            hover[i]+=(want-hover[i])*hoverRate;
        }
        centerHover+=((open && hoverCenter?1f:0f)-centerHover)*hoverRate;

        int wantCell=hoverCenter?CELL_STOP:(hovered>=0?hovered:-1);
        if (wantCell>=0) lastLabelCell=wantCell;
        float wantLabel=open && wantCell>=0?1f:0f;
        labelAlpha+=(wantLabel-labelAlpha)*(1f-(float)Math.exp(-dt*16f));

        var mc=Minecraft.getInstance();
        var window=mc.getWindow();
        var main=mc.gameRenderer.mainRenderTarget();
        var view=main.getColorTextureView();
        var pipeline=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (view==null || pipeline==null) return;

        var style=HudSettings.style();
        boolean light=style.light();
        int accent=style.visibleAccent()&0xffffff;
        int[] slots=Panels.EMOTES.slots();
        int hash=slotsHash(slots,count);
        if (atlasKey==null || atlasKey.count!=count || atlasKey.slotsHash!=hash || atlasKey.light!=light
                || atlasKey.accent!=accent || atlasKey.langRev!=Lang.revision() || cachedSlotsHash!=hash) {
            cachedSlotsHash=hash;
            atlasKey=new AtlasKey(count,hash,light,accent,Lang.revision());
        }
        if (atlas==null) atlas=new PaintedTexture("emote_wheel",ART_W,ART_H);
        atlas.request(atlasKey,atlasKey);
        if (!atlas.ready()) return;

        int width=main.getColorTexture().getWidth(0),height=main.getColorTexture().getHeight(0);
        float s=wheelScale(height);
        float cx=width*.5f,cy=height*.5f;
        float outerR=BASE_OUTER*s,innerR=BASE_INNER*s;
        float reach=outerR+BASE_POP*s+6f;
        float unit=window.getGuiScale();

        // Capture blur strictly inside the wheel bounding square.
        if (HudSettings.blur()>0) {
            TrackerGlass.prepare(glassPlace.identity().scale(1f/unit),
                    (int)(cx-reach),(int)(cy-reach),(int)Math.ceil(cx+reach),(int)Math.ceil(cy+reach));
            TrackerGlass.capture();
        }
        var scene=TrackerGlass.scene();
        boolean blurs=HudSettings.blur()>0 && scene!=null;

        float ar=((accent>>16)&255)/255f,ag=((accent>>8)&255)/255f,ab=(accent&255)/255f;
        matA.zero()
                .m00(cx).m01(cy).m02(outerR).m03(innerR)
                .m10(count).m11(BASE_GAP*s).m12(BASE_CORNER*s).m13(progress)
                .m20(width).m21(height).m22(light?1f:0f).m23(HudSettings.rim())
                .m30(ar).m31(ag).m32(ab).m33(blurs?1f:0f);
        matB.zero()
                .m00(hover[0]).m01(hover[1]).m02(hover[2]).m03(hover[3])
                .m10(hover[4]).m11(hover[5]).m12(hover[6]).m13(hover[7])
                .m20(angleOffset(count)).m21(halfSpan(count)).m22(BASE_POP*s).m23(ART_SPAN*s)
                .m30(lastLabelCell).m31(labelAlpha).m32(Emotes.playing()?1f:0f).m33(s);
        vecColor.set(BASE_PILL_W*s,BASE_PILL_H*s,centerHover,0f);
        vecOffset.set(0f,0f,0f);

        int left=Math.clamp((int)(cx-reach),0,width),right=Math.clamp((int)Math.ceil(cx+reach),0,width);
        int low=Math.clamp(height-(int)Math.ceil(cy+reach),0,height),high=Math.clamp(height-(int)(cy-reach),0,height);
        if (right<=left || high<=low) return;

        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var artView=atlas.setup().texure0();
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova emote wheel",view,Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.enableScissor(left,low,right-left,high-low);
            pass.setUniform("InSampler",blurs?scene:artView,linear);
            pass.setUniform("Art",artView,linear);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(matA,vecColor,vecOffset,matB));
            pass.draw(3,1,0,0);
        }
    }

    // ---- Artwork painting (Workers.ART thread) ----
    private static int paintAtlas(Graphics2D g,AtlasKey key) {
        int ink=key.light?0x20212c:0xf4f5f8;
        int dim=key.light?0x5b5e70:0xd4d7e0;
        int count=key.count;
        int[] slots=Panels.EMOTES.slots();
        double pxPerBase=ART_W/(double)ART_SPAN;
        double rMid=(BASE_INNER+BASE_OUTER)*.5*pxPerBase;
        double offset=angleOffset(count);
        double step=TWO_PI/count;
        Font labelFont=Menu.SEMIBOLD.deriveFont(count>=8?11.5f:count>=6?12.5f:14f);
        Font badgeTitle=Menu.SEMIBOLD.deriveFont(17.5f);
        Font badgeHint=Menu.REGULAR.deriveFont(11.5f);
        double maxArcLabel=(count>=8?48.:count>=6?62.:78.);

        for (int i=0;i<count;i++) {
            int id=slots[i];
            double mid=offset+i*step;
            double sx=ART_W*.5+Math.cos(mid)*rMid;
            double sy=ART_W*.5+Math.sin(mid)*rMid;
            if (id==NONE) {
                // Crisp '+' matching screenshot 2.
                float arm=count>=8?8f:10.5f;
                g.setColor(new Color(ink));
                g.setStroke(new BasicStroke(2.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(sx-arm,sy,sx+arm,sy));
                g.draw(new Line2D.Double(sx,sy-arm,sx,sy+arm));
            } else {
                double iconSize=count>=8?21.:count>=6?25.:28.;
                double iy=sy-(count>=8?8.:9.5);
                EMOTE_ICONS[id].draw(g,sx,iy,iconSize,ink);
                String name=shortName(id);
                Font lf=labelFont;
                float tw=HudPaint.width(g,lf,name);
                if (tw>maxArcLabel) {
                    lf=labelFont.deriveFont((float)(labelFont.getSize2D()*maxArcLabel/tw));
                    tw=HudPaint.width(g,lf,name);
                }
                HudPaint.text(g,lf,name,ink,sx-tw*.5,sy+(count>=8?12.5:14.5));
            }

            // Center badge cell for slot i (row i/2, col i%2 in bottom strip y=512..768).
            int cx=(i%2)*CELL_W+CELL_W/2;
            int cy=512+(i/2)*CELL_H+CELL_H/2;
            if (id==NONE) {
                String title=Lang.of("Empty slot");
                String hint=Lang.of("Click to assign");
                drawCellText(g,badgeTitle,badgeHint,title,hint,cx,cy,ink,dim);
            } else {
                String title=emoteName(id);
                String hint=Lang.of("LMB play · RMB change");
                drawCellText(g,badgeTitle,badgeHint,title,hint,cx,cy,ink,dim);
            }
        }
        // Cell 8: Stop badge.
        int scx=(CELL_STOP%2)*CELL_W+CELL_W/2;
        int scy=512+(CELL_STOP/2)*CELL_H+CELL_H/2;
        drawCellText(g,badgeTitle,badgeHint,Lang.of("Stop"),Lang.of("Cancel active emote"),scx,scy,key.light?0xb41932:0xff777a,dim);
        return key.hashCode();
    }

    private static void drawCellText(Graphics2D g,Font titleFont,Font hintFont,String title,String hint,int cx,int cy,int ink,int dim) {
        Font tf=titleFont;
        float tw=HudPaint.width(g,tf,title);
        if (tw>CELL_W-22) {
            tf=titleFont.deriveFont(titleFont.getSize2D()*(CELL_W-22)/tw);
            tw=HudPaint.width(g,tf,title);
        }
        HudPaint.text(g,tf,title,ink,cx-tw*.5,cy-7);
        Font hf=hintFont;
        float hw=HudPaint.width(g,hf,hint);
        if (hw>CELL_W-22) {
            hf=hintFont.deriveFont(hintFont.getSize2D()*(CELL_W-22)/hw);
            hw=HudPaint.width(g,hf,hint);
        }
        HudPaint.text(g,hf,hint,dim,cx-hw*.5,cy+11);
    }

    // ---- Live preview inside EmotePanel stage (neutral floor background per STYLE.md) ----
    static void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (previewStart==0) previewStart=now;
        int count=Panels.EMOTES.slotCount();
        int step=(int)(((now-previewStart)/1_450_000_000L)%count);
        int[] slots=Panels.EMOTES.slots();
        int hash=slotsHash(slots,count);
        boolean light=style.light();
        int accent=style.visibleAccent()&0xffffff;
        if (previewKey==null || previewKey.count!=count || previewKey.slotsHash!=hash || previewKey.light!=light
                || previewKey.accent!=accent || previewKey.langRev!=Lang.revision() || previewKey.hovered!=step) {
            previewHover=step;
            previewKey=new PreviewKey(count,hash,light,accent,Lang.revision(),step);
        }
        if (previewTex==null) previewTex=new PaintedTexture("emote_wheel_preview",MiniWorld.W,Panel.STAGE_H);
        previewTex.request(previewKey,previewKey);
        if (!previewTex.ready()) return;
        var pose=new Matrix3x2f(g.pose());
        WindowFrame.draw(previewTex.setup(),pose.translate(32,Menu.STAGE_Y),0,MiniWorld.W,Panel.STAGE_H,MiniWorld.W,Panel.STAGE_H,22,(int)Math.round(255*opacity));
    }

    private static int paintPreviewImage(Graphics2D g,PreviewKey key) {
        int w=MiniWorld.W,h=Panel.STAGE_H;
        g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        // Calm neutral preview floor (STYLE.md: dark neutral / light slate).
        g.setColor(new Color(key.light?0x7a859c:0x1b1b1b));
        g.fill(new RoundRectangle2D.Double(0,0,w,h,22,22));

        double cx=w*.5,cy=h*.5;
        double rOut=94,rIn=50,gap=3.2,pop=5.0;
        int count=key.count;
        int[] slots=Panels.EMOTES.slots();
        double offset=angleOffset(count);
        double step=TWO_PI/count;
        int ink=0xf4f5f8;
        Font nameFont=Menu.SEMIBOLD.deriveFont(count>=8?9.5f:10.5f);
        Font centerFont=Menu.SEMIBOLD.deriveFont(12f);

        for (int i=0;i<count;i++) {
            boolean hot=i==key.hovered;
            double mid=offset+i*step;
            double dx=Math.cos(mid)*(hot?pop:0),dy=Math.sin(mid)*(hot?pop:0);
            double a0=mid-step*.5,a1=mid+step*.5;
            double gapAngIn=Math.asin(Math.min(.45,gap/rIn));
            double gapAngOut=Math.asin(Math.min(.45,gap/rOut));
            var shape=new java.awt.geom.Path2D.Double();
            int steps=24;
            for (int k=0;k<=steps;k++) {
                double a=a0+gapAngOut+(a1-a0-gapAngOut*2)*(k/(double)steps);
                double px=cx+dx+Math.cos(a)*rOut,py=cy+dy+Math.sin(a)*rOut;
                if (k==0) shape.moveTo(px,py); else shape.lineTo(px,py);
            }
            for (int k=steps;k>=0;k--) {
                double a=a0+gapAngIn+(a1-a0-gapAngIn*2)*(k/(double)steps);
                shape.lineTo(cx+dx+Math.cos(a)*rIn,cy+dy+Math.sin(a)*rIn);
            }
            shape.closePath();

            Color fill=hot?blend(0x1f2129,key.accent,.24f):new Color(0x1c1e26,false);
            g.setColor(new Color(fill.getRed(),fill.getGreen(),fill.getBlue(),hot?228:188));
            g.fill(shape);
            g.setStroke(new BasicStroke(hot?2.1f:1.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(hot?new Color((0xe0<<24)|key.accent,true):new Color(0x3affffff,true));
            g.draw(shape);

            double rm=(rIn+rOut)*.5;
            double sx=cx+dx+Math.cos(mid)*rm,sy=cy+dy+Math.sin(mid)*rm;
            int id=slots[i];
            if (id==NONE) {
                float arm=count>=8?5.5f:6.5f;
                g.setColor(new Color(ink));
                g.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(sx-arm,sy,sx+arm,sy));
                g.draw(new Line2D.Double(sx,sy-arm,sx,sy+arm));
            } else {
                EMOTE_ICONS[id].draw(g,sx,sy-(count>=8?4:5.5),count>=8?13.5:15.5,hot?key.accent:ink);
                String lbl=shortName(id);
                Font nf=nameFont;
                float tw=HudPaint.width(g,nf,lbl);
                double maxW=count>=6?34:46;
                if (tw>maxW) {
                    nf=nameFont.deriveFont((float)(nameFont.getSize2D()*maxW/tw));
                    tw=HudPaint.width(g,nf,lbl);
                }
                if (count<=6) HudPaint.text(g,nf,lbl,ink,sx-tw*.5,sy+8.5);
            }
        }
        // Center readout of the highlighted sector.
        int activeId=slots[key.hovered];
        String label=activeId==NONE?Lang.of("Empty slot"):emoteName(activeId);
        float tw=HudPaint.width(g,centerFont,label);
        double pw=Math.max(88,tw+24),ph=26;
        g.setColor(new Color(0xd014161d,true));
        g.fill(new RoundRectangle2D.Double(cx-pw*.5,cy-ph*.5,pw,ph,ph,ph));
        g.setStroke(new BasicStroke(1.2f));
        g.setColor(new Color(0x66000000|key.accent,true));
        g.draw(new RoundRectangle2D.Double(cx-pw*.5,cy-ph*.5,pw,ph,ph,ph));
        HudPaint.text(g,centerFont,label,0xf4f5f8,cx-tw*.5,cy);
        return key.hashCode();
    }

    private static Color blend(int a,int b,float t) {
        int ar=a>>16&255,ag=a>>8&255,ab=a&255;
        int br=b>>16&255,bg=b>>8&255,bb=b&255;
        return new Color(Math.round(ar+(br-ar)*t),Math.round(ag+(bg-ag)*t),Math.round(ab+(bb-ab)*t));
    }
}
