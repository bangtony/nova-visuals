package nova.visuals;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

/** Custom camera aspect ratio (e.g. 4:3 or 5:4 stretched) without distorting the HUD or menus. */
final class AspectRatio extends Panel {
    static final int P_4_3=0,P_5_4=1,P_16_10=2,P_CUSTOM=3;
    private static final float[] PRESET_RATIOS={4f/3f,5f/4f,16f/10f,1f};
    private static final String[] PRESET_LABELS={"4:3","5:4","16:10","Custom"};

    final Choice preset=add(new Choice("preset",names("4:3","5:4","16:10","Custom"),
            icons(MenuIcon.EXPAND,MenuIcon.CUBE,MenuIcon.HUD,MenuIcon.SLIDERS),P_4_3));
    final Slider custom=only(()->preset.value==P_CUSTOM,add(new Slider("ratio","Ratio","%",60,240,133,1)));
    final Options options=add(new Options("options",names("Wide culling"),icons(MenuIcon.EYE),true));

    private record PreviewKey(int preset,int custom,boolean light,int accent,int langRev)
            implements ToIntFunction<Graphics2D> {
        @Override public int applyAsInt(Graphics2D g) { return paintPreview(g,this); }
    }
    private PaintedTexture previewTex;
    private PreviewKey previewKey;

    AspectRatio() {
        super("aspect_ratio","Aspect Ratio",MenuIcon.EXPAND,
                "Stretch or widen the 3D world aspect ratio (4:3, 5:4, 16:10 or custom) while keeping the HUD sharp.",
                "aspect ratio stretch stretched res 4:3 5:4 16:10 21:9 wide camera resolution соотношение сторон растяг растянутый 4 на 3 экран");
    }

    float ratio() {
        int p=preset.value;
        float r=p==P_CUSTOM?custom.value*.01f:PRESET_RATIOS[Math.clamp(p,0,PRESET_RATIOS.length-1)];
        return Math.clamp(r,.4f,3.2f);
    }

    boolean wideCulling() { return options.on(0); }

    private static float ratioFor(int preset,int customPct) {
        return Math.clamp(preset==P_CUSTOM?customPct*.01f:PRESET_RATIOS[Math.clamp(preset,0,PRESET_RATIOS.length-1)],.4f,3.2f);
    }

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        boolean light=style.light();
        int accent=style.visibleAccent()&0xffffff;
        if (previewKey==null || previewKey.preset!=preset.value || previewKey.custom!=custom.value
                || previewKey.light!=light || previewKey.accent!=accent || previewKey.langRev!=Lang.revision()) {
            previewKey=new PreviewKey(preset.value,custom.value,light,accent,Lang.revision());
        }
        if (previewTex==null) previewTex=new PaintedTexture("aspect_ratio_preview",MiniWorld.W,STAGE_H);
        previewTex.request(previewKey,previewKey);
        if (!previewTex.ready()) return;
        var pose=new Matrix3x2f(g.pose());
        WindowFrame.draw(previewTex.setup(),pose.translate(32,Menu.STAGE_Y),0,MiniWorld.W,STAGE_H,MiniWorld.W,STAGE_H,22,(int)Math.round(255*opacity));
    }

    @Override void previewClosed() {
        if (previewTex!=null) { previewTex.release(); previewTex=null; }
        previewKey=null;
    }

    private static int paintPreview(Graphics2D g,PreviewKey key) {
        int w=MiniWorld.W,h=STAGE_H;
        g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(key.light?0x7a859c:0x1b1b1b));
        g.fill(new RoundRectangle2D.Double(0,0,w,h,22,22));

        double cx=w*.5,cy=h*.5-6;
        // Reference 16:9 frame.
        double refH=146,refW=refH*(16./9.);
        g.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,1f,new float[]{6f,6f},0f));
        g.setColor(new Color(0x66ffffff,true));
        g.draw(new RoundRectangle2D.Double(cx-refW*.5,cy-refH*.5,refW,refH,12,12));

        // Active ratio frame (relative to 16:9).
        float r=ratioFor(key.preset,key.custom);
        double stretch=r/(16./9.);
        double boxW=Math.min(w-76,refW*Math.min(stretch,1.35));
        double boxH=Math.min(refH,refH/Math.max(1.,stretch>1.35?stretch/1.35:1.));
        var active=new RoundRectangle2D.Double(cx-boxW*.5,cy-boxH*.5,boxW,boxH,14,14);
        g.setColor(new Color(0x22000000|key.accent,true));
        g.fill(active);
        g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color((0xe6<<24)|key.accent,true));
        g.draw(active);

        // Subtle grid lines inside active frame showing perceived stretch.
        g.setColor(new Color(0x30ffffff,true));
        g.setStroke(new BasicStroke(1.0f));
        double gx0=cx-boxW*.5,gy0=cy-boxH*.5;
        for (int i=1;i<4;i++) {
            double x=gx0+boxW*i/4.;
            g.drawLine((int)x,(int)(gy0+6),(int)x,(int)(gy0+boxH-6));
        }

        // Center readout.
        String main=PRESET_LABELS[Math.clamp(key.preset,0,PRESET_LABELS.length-1)];
        if (key.preset==P_CUSTOM) main=String.format(Locale.ROOT,"%.2f : 1",r);
        else main=main+String.format(Locale.ROOT,"  ·  %.2f",r);
        Font titleFont=Menu.SEMIBOLD.deriveFont(22f);
        Font subFont=Menu.REGULAR.deriveFont(13f);
        float tw=HudPaint.width(g,titleFont,main);
        HudPaint.text(g,titleFont,main,0xffffff,cx-tw*.5,cy-2);
        String sub=Lang.of("16:9 reference");
        float sw=HudPaint.width(g,subFont,sub);
        HudPaint.text(g,subFont,sub,0xb6b8c4,cx-sw*.5,cy+refH*.5+20);
        return key.hashCode();
    }
}
