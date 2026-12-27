package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/** Three inventory rows and a separate hotbar in vanilla slot order. */
public final class InventoryHud {
    static final int W=316,H=151;
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","inventory_labels");
    private static Labels labels;
    private InventoryHud() {}

    private static float scale(int width,int height) {
        return EnemyHud.unit(width,height)*HudSettings.inventoryScale()/100;
    }
    static float centerX(int width,int height) {
        float pad=W*.5f*scale(width,height)+HudLinks.margin(HudPiece.INVENTORY,17)*EnemyHud.unit(width,height);
        return (float)Math.clamp(HudSettings.inventoryX()*width,pad,width-pad);
    }
    static float centerY(int width,int height) {
        float pad=H*.5f*scale(width,height)+HudLinks.margin(HudPiece.INVENTORY,17)*EnemyHud.unit(width,height);
        return (float)Math.clamp(HudSettings.inventoryY()*height,pad,height-pad);
    }

    static boolean hasItems() {
        var player=Minecraft.getInstance().player;
        if (player==null || player.isSpectator()) return false;
        var inv=player.getInventory();
        // Armor, crafting slots and the offhand aren't part of this panel.
        for (int i=0;i<36;i++) if (!inv.getItem(i).isEmpty()) return true;
        return false;
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!HudSettings.inventory()) return;
        var mc=Minecraft.getInstance();
        var screen=mc.gui.screen();
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        if (hasItems()) draw(g);
    }

    private static int x(int i) { return 26+33*(i%9); }
    private static int y(int i) { return 26+33*(i/9); }
    private static int slot(int i) { return (i+9)%36; }

    static void draw(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        int width=g.guiWidth(),height=g.guiHeight();
        float s=scale(width,height);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(centerX(width,height)-W*.5f*s,centerY(width,height)-H*.5f*s).scale(s,s);
        g.nextStratum();
        TrackerGlass.inventory(pose);
        g.nextStratum();
        boolean light=HudSettings.style().light();
        if (labels==null) labels=new Labels();
        var inv=mc.player==null?null:mc.player.getInventory();
        int selected=inv==null?-1:inv.getSelectedSlot();
        int flags=light?128:0;
        g.blit(TrackerPipelines.grid,ID,0,0,0f,0f,W,H,W,H,1,1,(flags<<24)|0xffffff);
        if (selected>=0) {
            // The choice glides from slot to slot like the one of the hotbar.
            g.nextStratum();
            pose.pushMatrix();
            pose.translate(26+33*HotbarHud.place(selected),y(27)).scale(1.7f,1.7f);
            TrackerGlass.tile(pose,-10,-10,20,20,true,0xff000000|Panels.HOTBAR.color());
            pose.popMatrix();
            g.nextStratum();
        }
        // Keep the count inside its slot while using more space at small scales.
        float pixels=s*mc.getWindow().getGuiScale();
        int labelHeight=Math.clamp(Math.round(13f/pixels),16,23);
        long counts=0;
        for (int i=0;i<36;i++) {
            int slot=slot(i);
            int cx=x(i),cy=y(i);
            if (inv==null) break;
            var stack=inv.getItem(slot);
            if (stack.isEmpty()) continue;
            var gear=items.get(slot,stack,mc.player,255);
            var matrix=new Matrix3x2f(pose).translate(cx,cy).scale(1.7f).translate(-8,-8);
            mc.gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(matrix,gear,0,0,null));
            if (stack.getCount()>1) counts|=1L<<i;
        }
        if (counts!=0) {
            g.nextStratum();
            while (counts!=0) {
                int i=Long.numberOfTrailingZeros(counts);
                int n=inv.getItem(slot(i)).getCount();
                labels.count(g,x(i),y(i),n,labelHeight);
                counts&=counts-1;
            }
        }
        pose.popMatrix();
    }

    private static final HudItems items=new HudItems(36);
    /** Background thread. */
    static void warmUp() {
        Labels.Painted.RGBA.clone();
        HudPaint.ink(false);
        painted=true;
    }
    private static volatile boolean painted;
    private static boolean asked;
    /** Whether the numbers can be drawn. They are painted in the background when somebody asks for the first time. */
    static boolean numbers() {
        if (labels!=null) return true;
        if (!painted) {
            if (!asked) Workers.ART.execute(InventoryHud::warmUp);
            asked=true;
            return false;
        }
        // The upload has a frame of its own.
        labels=new Labels();
        return false;
    }
    /** The number of items in the corner of a slot of the game, whose middle is at 0. Only after numbers(). */
    static void number(GuiGraphicsExtractor g,int n,int alpha) { labels.count(g,0,0,n,19,alpha<<24|0xffffff); }
    public static void reset() {
        items.clear();
        if (labels!=null) Minecraft.getInstance().getTextureManager().release(ID);
        labels=null;
    }

    // Oversampled stack counts with transparent gutters between neighboring glyphs.
    private static final class Labels extends DynamicTexture {
        static final int CELL=36,ROW=24,WIDTH=CELL*10,HEIGHT=ROW*10;
        /** Painted once. */
        private static final class Painted { static final int[] RGBA=paint(); }
        Labels() {
            super("Nova inventory labels",WIDTH*2,HEIGHT*2,false);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            getPixels().getPixelBytes().order(ByteOrder.BIG_ENDIAN).asIntBuffer().put(Painted.RGBA);
            Minecraft.getInstance().getTextureManager().register(ID,this);
            upload();
        }
        private static int[] paint() {
            var image=new BufferedImage(WIDTH*2,HEIGHT*2,BufferedImage.TYPE_INT_ARGB_PRE);
            var g=image.createGraphics();
            try {
                g.scale(2,2);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                g.setFont(Menu.SEMIBOLD.deriveFont(20f));
                g.setStroke(new BasicStroke(3.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                for (int i=2;i<=99;i++) {
                    var glyphs=g.getFont().createGlyphVector(g.getFontRenderContext(),Integer.toString(i));
                    var box=glyphs.getVisualBounds();
                    var shape=glyphs.getOutline((i%10+1)*CELL-4-(float)box.getMaxX(),
                            i/10*ROW+ROW/2-(float)box.getCenterY());
                    g.setColor(new Color(0,0,0,220));
                    g.draw(shape);
                    g.setColor(Color.WHITE);
                    g.fill(shape);
                }
            } finally { g.dispose(); }
            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for (int i=0;i<pixels.length;i++) pixels[i]=Integer.rotateLeft(pixels[i],8);
            return pixels;
        }
        void count(GuiGraphicsExtractor g,int x,int y,int n,int height) { count(g,x,y,n,height,-1); }
        void count(GuiGraphicsExtractor g,int x,int y,int n,int height,int color) {
            if (n>=100) {
                // Servers with larger stacks can exceed the vanilla two-digit range.
                var font=Minecraft.getInstance().font;
                String value=Integer.toString(n);
                g.text(font,value,x+14-font.width(value),y+5,color,true);
                return;
            }
            int width=Math.min(34,Math.round(height*1.5f));
            g.blit(TrackerPipelines.text,ID,x+17-width,y+17-height,n%10*CELL,n/10*ROW,
                    width,height,CELL,ROW,WIDTH,HEIGHT,color);
        }
    }
}
