package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Live preview and HUD use identical sprites and the same cached timer glyphs. */
final class PotionArt extends DynamicTexture {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","potion_clock");
    private static final String CHARS="0123456789:∞";
    private static final int CELL=24,W=CELL*12,H=30;
    private static PotionArt atlas;

    private PotionArt() {
        super("Nova effect timers",W*3,H*3,false);
        sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        getPixels().getPixelBytes().order(ByteOrder.BIG_ENDIAN).asIntBuffer().put(Painted.RGBA);
        Minecraft.getInstance().getTextureManager().register(ID,this);
        upload();
    }
    /** Painted once. */
    private static final class Painted { static final int[] RGBA=paint(); }
    /** Background thread. */
    static void warmUp() { Painted.RGBA.clone(); }
    private static int[] paint() {
        var image=new BufferedImage(W*3,H*3,BufferedImage.TYPE_INT_ARGB_PRE);
        var g=image.createGraphics();
        try {
            g.scale(3,3);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setColor(Color.WHITE);
            for (int i=0;i<CHARS.length();i++) {
                var font=i==11?new Font(Font.SANS_SERIF,Font.BOLD,24):Menu.SEMIBOLD.deriveFont(19f);
                var glyph=font.createGlyphVector(g.getFontRenderContext(),CHARS.substring(i,i+1));
                var b=glyph.getVisualBounds();
                g.fill(glyph.getOutline(i*CELL+CELL/2-(float)b.getCenterX(),H/2-(float)b.getCenterY()));
            }
        } finally { g.dispose(); }
        int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        for(int i=0;i<pixels.length;i++) pixels[i]=Integer.rotateLeft(pixels[i],8);
        return pixels;
    }

    static void release() {
        if (atlas!=null) Minecraft.getInstance().getTextureManager().release(ID);
        atlas=null;
    }

    private static int advance(char c) { return c==':'?6:c=='∞'?22:12; }
    private static void number(GuiGraphicsExtractor g,String text,int cx,int cy,int maxWidth,float scale,int color) {
        int width=0;
        for (int i=0;i<text.length();i++) width+=advance(text.charAt(i));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cx,cy).scale(Math.min(maxWidth/(float)width,scale),scale);
        int x=-width/2;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            int step=advance(c);
            g.blit(TrackerPipelines.text,ID,x+step/2-CELL/2,-H/2,CHARS.indexOf(c)*CELL,0,CELL,H,CELL,H,W,H,color);
            x+=step;
        }
        pose.popMatrix();
    }

    static void preview(GuiGraphicsExtractor g, PotionHud.Effect effect,int iconX,int clockX,int cy,boolean light,int alpha) {
        if (atlas==null) atlas=new PotionArt();
        g.blitSprite(TrackerPipelines.potion,effect.icon,iconX-18,cy-18,36,36,(alpha<<24)|0xffffff);
        int color=alpha<<24|(light?0x585a69:0xc6c6ce);
        number(g,effect.time,clockX,cy,74,1.17f,timerColor(effect,light,color));
    }

    private static int timerColor(PotionHud.Effect effect,boolean light,int color) {
        return effect.seconds>=0 && effect.seconds<=10 ? (color&0xff000000)|(light?0xbf3448:0xff9595) : color;
    }

    static void row(GuiGraphicsExtractor g,PotionHud.Effect effect,int cx,int y,boolean light,int alpha) {
        if (atlas==null) atlas=new PotionArt();
        int color=alpha<<24|(light?0x20212c:0xffffff);
        int timer=timerColor(effect,light,color);
        int shift=effect.level>1?7:0;
        g.blitSprite(TrackerPipelines.potion,effect.icon,cx-15-shift,y+1,30,30,(alpha<<24)|0xffffff);
        if (shift!=0) number(g,effect.rank,cx+18,y+18,20,.84f,color);
        number(g,effect.time,cx,y+42,57,1,timer);
    }
}
