package nova.visuals;

import java.awt.image.BufferedImage;
import java.util.Properties;

/** Targeted check for WatermarkHud settings, hit-testing, persistence, reset and dialog rendering. Run with -ea. */
public final class WatermarkHudTest {
    public static void main(String[] args) {
        WatermarkHud.reset();
        WatermarkHud.enabled=false;
        assert WatermarkHud.chips[0] && WatermarkHud.chips[1] && WatermarkHud.chips[2] && WatermarkHud.chips[3];
        assert !WatermarkHud.chips[4] && !WatermarkHud.chips[5] && !WatermarkHud.chips[6] && !WatermarkHud.chips[7];
        assert WatermarkHud.size==100;

        // HUD tab wiring
        assert Menu.rowCount(Menu.HUD)==7;
        assert "Watermark".equals(Menu.hudName(4));
        assert Menu.switchIndex(Menu.WATERMARK)==4;

        // Dialog hit-testing
        for (int i=0;i<WatermarkHud.CHIPS.length;i++)
            assert WatermarkHud.hit(Menu.optionX(i%4,4),WatermarkHud.tileY(i))==WatermarkHud.CHIP+i;
        assert WatermarkHud.hit(380,WatermarkHud.SIZE_Y)<0;

        // Toggle, persist & restore
        assert WatermarkHud.toggleChip(4);
        assert WatermarkHud.chips[4];
        WatermarkHud.size(125);
        WatermarkHud.position(0.25,0.12);
        WatermarkHud.enabled=true;

        Properties p=new Properties();
        WatermarkHud.save(p);
        WatermarkHud.reset();
        WatermarkHud.enabled=false;
        assert !WatermarkHud.chips[4] && WatermarkHud.size==100;

        WatermarkHud.load(p);
        assert WatermarkHud.enabled && WatermarkHud.chips[4];
        assert WatermarkHud.size==125;
        assert Math.abs(WatermarkHud.x-0.25)<1e-6 && Math.abs(WatermarkHud.y-0.12)<1e-6;

        // Dialog render smoke test in dark and light themes
        var dialog=new TrackerDialog();
        dialog.show(TrackerDialog.Widget.WATERMARK);
        var buf=new BufferedImage(dialog.width(),dialog.height(),BufferedImage.TYPE_INT_ARGB);
        for (boolean light:new boolean[]{false,true}) {
            Menu.paintTrackerDialog(buf,dialog,new Appearance(94,0xC989FA,light));
        }

        WatermarkHud.reset();
        WatermarkHud.enabled=false;
        System.out.println("WatermarkHud OK");
    }
}
