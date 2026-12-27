package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.concurrent.Future;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * A small HUD picture at twice its size. It is painted on the artwork thread, and only the changed part
 * goes to the graphics card. Until a new painting is ready, the previous one stays.
 */
final class PaintedTexture extends AbstractTexture {
    private static int count;
    private record Painting(int result,PixelPatch patch) {}

    private final int width,height;
    private final Identifier id;
    private final TextureSetup setup;
    // Both belong to the artwork thread.
    private final BufferedImage image;
    private final PixelPatch.Tracker pixels=new PixelPatch.Tracker();
    private Future<Painting> job;
    private Object next,shown;
    private int nextWords,shownWords;
    private int result;

    PaintedTexture(String name,int width,int height) {
        this.width=width;
        this.height=height;
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova "+name,GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM,width*2,height*2,1,1);
        textureView=device.createTextureView(texture);
        sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        setup=TextureSetup.singleTexture(textureView,sampler);
        image=new BufferedImage(width*2,height*2,BufferedImage.TYPE_INT_ARGB_PRE);
        // Two versions of the mod can hold a picture at once during an update.
        id=Identifier.fromNamespaceAndPath("nova_visuals",name+"_"+Integer.toHexString(System.identityHashCode(this))+"_"+count++);
        Minecraft.getInstance().getTextureManager().register(id,this);
    }

    /** Main thread. The painter gets only finished values, and the number it returns belongs to its picture. */
    void request(Object key,ToIntFunction<Graphics2D> painter) {
        int words=Lang.revision();
        if(!collect() || key.equals(shown) && words==shownWords) return;
        next=key;
        nextWords=words;
        job=Workers.ART.submit(()->{
            var g=image.createGraphics();
            int value;
            try {
                g.setBackground(new Color(0,true));
                g.clearRect(0,0,width*2,height*2);
                g.scale(2,2);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                value=painter.applyAsInt(g);
            } finally { g.dispose(); }
            return new Painting(value,pixels.changes(image));
        });
    }
    /** False while a painting is still on its way. */
    private boolean collect() {
        if(job==null) return true;
        if(!job.isDone()) return false;
        var done=PixelPatch.result(job);
        job=null;
        done.patch().upload(texture);
        result=done.result();
        shown=next;
        shownWords=nextWords;
        return true;
    }
    boolean ready() {
        collect();
        return shown!=null;
    }
    boolean shows(Object key) {
        collect();
        return key.equals(shown) && shownWords==Lang.revision();
    }
    int result() { return result; }
    /** The key of the painting that is on the graphics card. Null before the first one. */
    Object shown() {
        collect();
        return shown;
    }
    /** For an element with its own shader. */
    TextureSetup setup() { return setup; }

    void draw(GuiGraphicsExtractor g,int w,int h,int alpha) {
        g.blit(TrackerPipelines.text,id,0,0,0,0,w,h,w,h,width,height,(alpha<<24)|0xffffff);
    }
    /** One piece of it with its corner at x, y. All numbers are pixels of the picture. */
    void piece(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int color) {
        g.blit(TrackerPipelines.text,id,x,y,u,v,w,h,w,h,width*2,height*2,color);
    }
    void release() {
        var last=job;
        job=null;
        if(last!=null) Workers.ART.execute(()->PixelPatch.discard(()->last.get().patch().rgba()));
        Minecraft.getInstance().getTextureManager().release(id);
    }
}
