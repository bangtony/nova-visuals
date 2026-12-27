package nova.visuals;

import java.util.Locale;
import net.minecraft.client.Minecraft;

/** The world as on a screen with other sides, stretched over the whole window. The HUD and the menus stay as they are. */
final class AspectRatio extends Panel {
    private static final int CUSTOM=3;
    private static final float[] RATIOS={4f/3f,5f/4f,16f/10f};

    private final Choice preset=add(new Choice("preset",names("4:3","5:4","16:10","Custom"),null,0));
    private final Slider custom=only(()->preset.value==CUSTOM,add(new Slider("ratio","Ratio","",60,240,133,1) {
        @Override String display() { return String.format(Locale.ROOT,"%.2f",value*.01f); }
    }));

    AspectRatio() {
        super("aspect_ratio","Aspect Ratio",MenuIcon.ASPECT,
                "Stretch or widen the 3D world aspect ratio (4:3, 5:4, 16:10 or custom) while keeping the HUD sharp.",
                "aspect ratio stretch stretched res 4:3 5:4 16:10 21:9 wide camera resolution соотношение сторон растяг растянутый 4 на 3 экран");
    }

    float ratio() { return preset.value==CUSTOM?custom.value*.01f:RATIOS[preset.value]; }
    /** How much wider than usual everything looks in this window. */
    float stretch() {
        var window=Minecraft.getInstance().getWindow();
        return window.getHeight()<=0?1:(float)window.getWidth()/window.getHeight()/ratio();
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ASPECT; }
}
