package nova.visuals;

import java.awt.image.BufferedImage;
import java.util.Properties;

/** Targeted check for UiSounds: all 6 packs x 7 events decode, hit-testing, persistence and dialog render. Run with -ea. */
public final class UiSoundsTest {
    public static void main(String[] args) throws Exception {
        UiSounds.reset();
        assert UiSounds.enabled && UiSounds.volume==75 && UiSounds.packIndex==0;
        assert UiSounds.currentPack()==UiSounds.Pack.POP_CLICK;

        UiSounds.warmUp();
        long deadline=System.nanoTime()+5_000_000_000L;
        while (!UiSounds.isLoaded() && System.nanoTime()<deadline) Thread.sleep(10);
        assert UiSounds.isLoaded() : "UiSounds did not finish loading";

        for (var pack:UiSounds.PACKS) {
            for (var kind:UiSounds.KINDS) {
                int samples=UiSounds.sampleCount(pack,kind);
                assert samples>300 : "Missing or tiny WAV for "+pack+"/"+kind+" ("+samples+")";
            }
        }
        UiSounds.play(UiSounds.Kind.OPEN);
        UiSounds.play(UiSounds.Kind.CLOSE);
        UiSounds.play(UiSounds.Kind.CLICK);

        // Hit-testing
        assert UiSounds.hit(380,UiSounds.ENABLE_Y)==UiSounds.ENABLE;
        for (int i=0;i<UiSounds.PACKS.length;i++)
            assert UiSounds.hit(UiSounds.packX(i),UiSounds.packY(i))==UiSounds.PACK+i;
        assert UiSounds.hit(AuroraPanel.MINUS,UiSounds.VOL_Y)==UiSounds.LESS;
        assert UiSounds.hit(AuroraPanel.PLUS,UiSounds.VOL_Y)==UiSounds.MORE;
        assert UiSounds.hit((AuroraPanel.START+AuroraPanel.END)/2.0,UiSounds.VOL_Y)==UiSounds.TRACK;
        for (int i=0;i<UiSounds.KINDS.length;i++)
            assert UiSounds.hit(UiSounds.previewX(i),UiSounds.PREVIEW_Y)==UiSounds.PREVIEW+i;

        // Drag / adjust / persist / restore
        assert UiSounds.drag(AuroraPanel.END) && UiSounds.volume==100;
        assert UiSounds.adjust(-2) && UiSounds.volume==90;
        UiSounds.enabled=false;
        UiSounds.packIndex=UiSounds.Pack.KENNEY.ordinal();

        Properties p=new Properties();
        UiSounds.save(p);
        UiSounds.reset();
        assert UiSounds.enabled && UiSounds.volume==75 && UiSounds.packIndex==0;
        UiSounds.load(p);
        assert !UiSounds.enabled && UiSounds.volume==90 && UiSounds.currentPack()==UiSounds.Pack.KENNEY;

        // Settings card hit-test + UI_SOUNDS dialog render smoke test (dark & light)
        assert Menu.controlAt(Menu.SETTINGS,Menu.cellX(4)+100,Menu.cellY(4)+Menu.ACTION_Y)==Menu.UI_SOUNDS;

        var dialog=new TrackerDialog();
        dialog.show(TrackerDialog.Widget.UI_SOUNDS);
        var buf=new BufferedImage(dialog.width(),dialog.height(),BufferedImage.TYPE_INT_ARGB);
        for (boolean light:new boolean[]{false,true})
            Menu.paintTrackerDialog(buf,dialog,new Appearance(94,0xC989FA,light));

        UiSounds.reset();
        UiSounds.release();
        System.out.println("UiSounds OK (6 packs x 7 WAV clips verified, dialog rendered)");
    }
}
