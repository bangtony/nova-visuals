package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

/** Vertical dock. Keep the order of the four equipment slots at either edge. */
public final class ArmorHud {
    // Logical dimensions shared with the armor silhouette in tracker_glass.fsh.
    static final int W=66,ROW_HEIGHT=54,PADDING=10;
    static int height(int count) { return count==0?0:PADDING*2+ROW_HEIGHT*count; }
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.HEAD,EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","armor_labels");
    private static Labels labels;
    private ArmorHud() {}

    static int equipped() {
        var player=Minecraft.getInstance().player;
        if (player==null || player.isSpectator()) return 0;
        int count=0;
        for (var slot:SLOTS) if (!player.getItemBySlot(slot).isEmpty()) count++;
        return count;
    }

    static float baseScale(int width,int height) {
        // At 100% the dock is about 39 x 139 physical pixels at 1080p.
        // Keep three-digit percentages readable in smaller windows.
        float unit=EnemyHud.unit(width,height);
        float pixel=1f/Minecraft.getInstance().getWindow().getGuiScale();
        return Math.min(unit,.59f*Math.max(unit,pixel));
    }
    static float scale(int width,int height) {
        return baseScale(width,height)*HudSettings.armorScale()/100;
    }
    static float center(int width,float scale) {
        return center(width,scale,HudSettings.armorX());
    }
    static float center(int width,float scale,double x) {
        float pad=W*.5f*scale;
        return (float)Math.clamp(x*width,pad,width-pad);
    }
    static float top(int height,float s,int reserved,int count) {
        return top(height,s,reserved,count,HudSettings.armorY(),HudSettings.armorDock());
    }
    static float top(int height,float s,int reserved,int count,double y,HudSettings.Dock edge) {
        float panelHeight=s*height(count);
        float bottom=Math.max(0,height-reserved-panelHeight);
        return switch(edge) {
            case TOP -> 0;
            case BOTTOM -> bottom;
            case FREE -> (float)Math.clamp(y*height-panelHeight*.5,0,bottom);
        };
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!HudSettings.armor()) return;
        var mc=Minecraft.getInstance();
        var screen=mc.gui.screen();
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        int count=equipped();
        if (count==0) return;
        float s=scale(g.guiWidth(),g.guiHeight());
        var dock=HudSettings.armorDock();
        draw(g,center(g.guiWidth(),s),top(g.guiHeight(),s,0,count),s,count,dock==HudSettings.Dock.TOP,dock==HudSettings.Dock.FREE?0:1);
    }

    static int durability(ItemStack stack) {
        int max=stack.getMaxDamage(),left=max-stack.getDamageValue();
        if (left<=0) return 0;
        if (left>=max) return 100;
        return Math.clamp(Math.round(left*100.0/max),1,99);
    }
    private static int color(int value,boolean light) {
        if (value<=20) return light?0xffb41932:0xffff777a;
        if (value<=50) return light?0xff915200:0xffffca5c;
        return light?0xff006a38:0xff76f896;
    }

    static void draw(GuiGraphicsExtractor g,float center,float top,float s,int count,boolean atTop,double docked) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.player.isSpectator()) return;
        if (labels==null) labels=new Labels();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(center-W*.5f*s,top).scale(s,s);
        g.nextStratum();
        TrackerGlass.armor(pose,atTop,docked,count);
        g.nextStratum();
        boolean light=HudSettings.style().light();
        // Widen the vertical band for numbers when the dock is very small.
        float pixels=s*mc.getWindow().getGuiScale();
        int labelHeight=Math.clamp(Math.round(14f/pixels),26,36);
        int row=0;
        for (int i=0;i<SLOTS.length;i++) {
            ItemStack stack=mc.player.getItemBySlot(SLOTS[i]);
            if (stack.isEmpty()) continue;
            int y=PADDING+1+row++*ROW_HEIGHT;
            boolean wears=stack.isDamageableItem();
            var gear=items.get(i,stack,mc.player,255);
            var matrix=new Matrix3x2f(pose).translate(W*.5f,y+(wears?17:27)).scale(2.125f).translate(-8,-8);
            mc.gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(matrix,gear,0,0,null));
            if (wears) {
                int remaining=durability(stack);
                labels.blit(g,y+40-labelHeight/2,remaining,color(remaining,light),labelHeight);
            }
        }
        pose.popMatrix();
    }

    static void sizeBadge(GuiGraphicsExtractor g,int y,int percent) {
        if (labels==null) labels=new Labels();
        labels.blit(g,y,201,HudSettings.style().light()?0xf7fafafd:0xf0141416);
        labels.blit(g,y,percent,HudSettings.style().light()?0xff252539:0xfffafafa);
    }

    private static final HudItems items=new HudItems(SLOTS.length);
    /** Background thread. */
    static void warmUp() {
        if (Labels.ready.get()!=null) return;
        var before=Labels.ready.getAndSet(Labels.paint());
        if (before!=null) before.close();
    }
    public static void reset() {
        items.clear();
        if (labels!=null) Minecraft.getInstance().getTextureManager().release(ID);
        labels=null;
    }

    // Render the finite set of possible values once. Damage changes only the atlas UVs.
    private static final class Labels extends DynamicTexture {
        static final int CELL=62,ROW=36,WIDTH=CELL*11,HEIGHT=ROW*19;
        /** Painted ahead by a new version of the mod. The next texture takes it. */
        static final AtomicReference<NativeImage> ready=new AtomicReference<>();
        Labels() { this(ready.getAndSet(null)); }
        private Labels(NativeImage image) {
            super(()->"Nova armor labels",image!=null?image:paint());
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            Minecraft.getInstance().getTextureManager().register(ID,this);
            upload();
        }
        static NativeImage paint() {
            var image=new BufferedImage(WIDTH*2,HEIGHT*2,BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            try {
                g.scale(2,2);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                g.setColor(Color.WHITE);
                g.setFont(Menu.SEMIBOLD.deriveFont(18f).deriveFont(
                        java.awt.geom.AffineTransform.getScaleInstance(1,36.0/26.0)));
                for (int i=0;i<=200;i++) {
                    int x=i%11*CELL+CELL/2,y=i/11*ROW+ROW/2;
                    var glyphs=g.getFont().createGlyphVector(g.getFontRenderContext(),i+"%");
                    var box=glyphs.getVisualBounds();
                    g.drawGlyphVector(glyphs,x-(float)box.getCenterX(),y-(float)box.getCenterY());
                }
                g.fillRoundRect(201%11*CELL+2,201/11*ROW+1,58,34,13,18);
            } finally { g.dispose(); }
            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for (int i=0;i<pixels.length;i++) pixels[i]=(pixels[i]>>>24)*0x01010101;
            var target=new NativeImage(WIDTH*2,HEIGHT*2,false);
            target.getPixelBytes().order(ByteOrder.BIG_ENDIAN).asIntBuffer().put(pixels);
            return target;
        }

        void blit(GuiGraphicsExtractor g,int y,int index,int color) {
            blit(g,y,index,color,26);
        }
        void blit(GuiGraphicsExtractor g,int y,int index,int color,int height) {
            int width=CELL+(height-26);
            g.blit(TrackerPipelines.text,ID,(W-width)/2,y,index%11*CELL,index/11*ROW,
                    width,height,CELL,ROW,WIDTH,HEIGHT,color);
        }
    }
}
