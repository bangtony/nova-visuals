package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.ArrayList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;

/** Immutable draw commands for a stationary layout. The textures can still animate. */
final class SettledPage {
    private final int page,scrolled;
    private final int opacity=HudSettings.menuOpacity();
    private final MenuTextures.Palette palette;
    private final Matrix3x2f pose;
    private final ArrayList<GuiElementRenderState> body=new ArrayList<>();
    private record Piece(PageMotion.Surface surface,int top,int height,double x,double y,double scale) {}
    private final ArrayList<Piece> pieces=new ArrayList<>();
    private final ScreenRectangle digitBounds;
    final GuiElementRenderState shell;
    private Group digits;
    private long revision=-1;

    SettledPage(int page,MenuTextures.Palette palette,Matrix3x2f matrix,Navigation nav,TextureSetup setup) {
        this.page=page;
        scrolled=nav.scrolled();
        this.palette=palette;
        pose=new Matrix3x2f(matrix);
        digitBounds=bounds(0,1300,Menu.SIDE,95);
        // Avoid shading the wallpaper behind the opaque part of the card.
        // Below the last full row the shorter panel exposes the wallpaper.
        int bottom=Menu.fullBottom(page)-15;
        shell=new Group(setup,bounds(0,0,Menu.WIDTH,Menu.HEIGHT),new BlitRenderState[]{
                background(setup,0,0,Menu.WIDTH,260),
                background(setup,0,260,Menu.LEFT+30,bottom),
                background(setup,Menu.panelRight(page)-30,260,Menu.WIDTH,bottom),
                background(setup,0,bottom,Menu.WIDTH,Menu.HEIGHT)});
        var card=new ArrayList<BlitRenderState>(4);
        PageMotion.draw((surface,sy,h,x,y,z,a) -> {
            // It answers to the cursor, see NovaScreen.drawPage.
            if (surface==PageMotion.Surface.BACK) return;
            pieces.add(new Piece(surface,sy,h,x,y,z));
            if (surface==PageMotion.Surface.PAGE) card.add(slice(surface,sy,h,x,y,z));
            else if (surface!=PageMotion.Surface.SHELL) body.add(slice(surface,sy,h,x,y,z));
        },page,PageMotion.duration(page,false)+1,1,false,nav);
        // Header, card and labels all sample the same atlas, in painter's order.
        body.addFirst(new Group(palette.get(PageMotion.Surface.PAGE).setup(),bounds(Menu.LAYER_X,0,Menu.LAYER_W,Menu.cardBottom(page)+15),
                card.toArray(BlitRenderState[]::new)));
    }

    boolean matches(int current,MenuTextures.Palette colors,Matrix3x2f matrix,TextureSetup backdrop,Navigation nav) {
        return page==current && scrolled==nav.scrolled() && opacity==HudSettings.menuOpacity() && colors==palette && pose.equals(matrix,0f)
                && shell.textureSetup().texure1()==backdrop.texure1();
    }

    void draw(GuiRenderState gui,FrameStats stats) {
        for (int i=0;i<body.size();i++) gui.addGuiElement(body.get(i));
        if (revision!=stats.revision()) {
            var parts=new ArrayList<BlitRenderState>(10);
            stats.draw((s,sy,h,x,y,z,a) -> parts.add(slice(s,sy,h,x,y,z)),0,0,1,1);
            digits=new Group(palette.get(PageMotion.Surface.STATS).setup(),digitBounds,
                    parts.toArray(BlitRenderState[]::new));
            revision=stats.revision();
        }
        gui.addGuiElement(digits);
    }

    void icons(IconStage stage) {
        for (int i=0;i<pieces.size();i++) {
            var piece=pieces.get(i);
            stage.add(piece.surface,palette,piece.top,piece.height,piece.x,piece.y,piece.scale,1);
        }
    }

    private ScreenRectangle bounds(int x,int y,int w,int h) {
        return new ScreenRectangle(x,y,w,h).transformMaxBounds(pose);
    }

    private BlitRenderState background(TextureSetup setup,int l,int t,int r,int b) {
        return new BlitRenderState(RenderPipelines.GUI_TEXTURED,setup,pose,l,t,r,b,
                (float)l/Menu.WIDTH,(float)r/Menu.WIDTH,(float)t/Menu.HEIGHT,(float)b/Menu.HEIGHT,TrackerGlass.menuColor(setup,-1),null);
    }

    private BlitRenderState slice(PageMotion.Surface surface,int sy,int h,double x,double y,double zoom) {
        var matrix=new Matrix3x2f(pose).translate((float)x,(float)y).scale((float)zoom);
        return new BlitRenderState(RenderPipelines.GUI_TEXTURED,palette.get(surface).setup(),matrix,
                0,0,surface.width,h,0,1,(float)sy/surface.height,(float)(sy+h)/surface.height,-1,null);
    }

    private record Group(TextureSetup textureSetup,ScreenRectangle bounds,BlitRenderState[] parts)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return TrackerGlass.menuPipeline(textureSetup); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            for (var part:parts) part.buildVertices(out);
        }
    }
}
