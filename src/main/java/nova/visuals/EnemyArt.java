package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** One reusable 2x atlas, repainted in the background when a name, theme or absorption changes.
 * The animation samples it without changing the pixels. */
final class EnemyArt extends DynamicTexture {
    static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","enemy_panel");
    static final int W=384,H=328;
    private final BufferedImage image=new BufferedImage(W*2,H*2,BufferedImage.TYPE_INT_ARGB_PRE);
    private final PixelPatch.Tracker pixels=new PixelPatch.Tracker();
    private record Content(String name,Appearance style,int bonus,String title) {
        boolean is(String n,Appearance s,int b,String t) { return b==bonus && n.equals(name) && t.equals(title) && s.equals(style); }
    }
    private Content requested;
    private Future<PixelPatch> job;

    EnemyArt() {
        super("Nova enemy panel",W*2,H*2,true);
        sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        Minecraft.getInstance().getTextureManager().register(ID,this);
        upload();
    }

    void prepare(String username,Appearance theme,int absorption) {
        prepare(username,theme,absorption,"Enemy tracker");
    }

    void prepare(String username,Appearance theme,int absorption,String title) {
        if (job!=null && job.isDone()) {
            PixelPatch.result(job).upload(getTexture());
            job=null;
        }
        if (job!=null || requested!=null && requested.is(username,theme,absorption,title)) return;
        var content=requested=new Content(username,theme,absorption,title);
        job=Workers.ART.submit(()->{
            draw(content);
            return pixels.changes(image);
        });
    }

    @Override public void close() {
        var last=job;
        job=null;
        if (last!=null) Workers.ART.execute(()->PixelPatch.discard(()->last.get().rgba()));
        super.close();
    }

    private void draw(Content content) {
        Graphics2D g=image.createGraphics();
        try {
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,W*2,H*2);
            g.setComposite(AlphaComposite.SrcOver);
            g.scale(2,2);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            paint(g,content.name,content.style,content.bonus,content.title);
        } finally { g.dispose(); }
    }

    private static void center(Graphics2D g,String value,int cx,int cy) {
        var metrics=g.getFontMetrics();
        g.drawString(value,cx-metrics.stringWidth(value)*.5f,cy+(metrics.getAscent()-metrics.getDescent())*.5f);
    }

    private static void paint(Graphics2D g,String name,Appearance style,int bonus,String editorTitle) {
        boolean light=style.light();
        Color ink=light?new Color(0x20212c):Color.WHITE;
        Color panel=new Color(light?0xf7fafafe:0xe9101014,true);
        int titleWidth=234;
        if (bonus>0) {
            String extra="+"+EnemyHud.value(bonus);
            g.setFont(Menu.SEMIBOLD.deriveFont(17f));
            int length=g.getFontMetrics().stringWidth(extra);
            g.setColor(new Color(light?0x986214:0xffdb79));
            g.drawString(extra,346-length,33);
            titleWidth-=length+8;
        }
        Font font=Menu.MEDIUM.canDisplayUpTo(name)<0?Menu.MEDIUM:new Font(Font.SANS_SERIF,Font.PLAIN,22);
        g.setFont(font.deriveFont(22f));
        g.setColor(ink);
        int width=g.getFontMetrics().stringWidth(name);
        var transform=g.getTransform();
        g.translate(112,34);
        g.scale(Math.min(1,titleWidth/(double)Math.max(1,width)),1);
        g.drawString(name,0,0);
        g.setTransform(transform);

        MenuIcon.RADIUS.draw(g,124,70,21,HudTag.accent(style));
        MenuIcon.PING.draw(g,154,70,21,HudTag.accent(style));

        // Target tab, partially tucked behind the card.
        g.setColor(new Color(style.visibleAccent()));
        g.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawOval(12,125,16,16);
        for(int i=0;i<4;i++) {
            g.drawLine(20,122,20,127);
            g.rotate(Math.PI/2,20,133);
        }
        g.fillOval(18,131,4,4);
        g.setFont(Menu.MEDIUM.deriveFont(18f));
        g.setColor(ink);
        center(g,"Target",68,133);

        // Tint these white glyphs at draw time for HP and the size readout.
        g.setColor(Color.WHITE);
        g.setFont(Menu.SEMIBOLD.deriveFont(20f));
        for(int i=0;i<=10;i++) center(g,i==10?".":Integer.toString(i),120+8+16*i,135);
        center(g,"%",312,135);

        // The health shader samples this solid accent swatch at (8,170) in logical units.
        g.setColor(new Color(style.accent()));
        g.fillRect(0,162,16,16);
        g.setColor(new Color(light?0x32242b48:0x36ffffff,true));
        g.fillRect(16,162,16,16);
        g.setColor(new Color(light?0xdf900c:0xffbc24));
        g.fillRect(128,162,16,16);
        g.setColor(panel);
        g.fillRoundRect(36,160,84,28,16,16);

        // Layout handles are only drawn by the editor.
        g.setColor(Color.WHITE);
        g.fillRoundRect(100,192,12,12,3,3);
        g.setColor(panel);
        g.fillRoundRect(116,192,262,82,26,26);
        g.setColor(ink);
        g.setFont(Menu.SEMIBOLD.deriveFont(19f));
        center(g,editorTitle,215,214);
        g.setFont(Menu.REGULAR.deriveFont(15f));
        center(g,"Drag to move  ·  Scroll to resize",247,245);
        g.setColor(panel);
        g.fillRoundRect(0,288,374,38,18,18);
        g.setColor(ink);
        g.setFont(Menu.MEDIUM.deriveFont(16f));
        center(g,"R   Reset       Esc   Save and return",187,307);
    }
}
