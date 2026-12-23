package nova.visuals;

import java.util.Properties;
import static nova.visuals.ArrowPanel.Param.*;

/** Player Arrows distance controls, old configurations and fade boundaries. Run with -ea. */
public final class ArrowDistanceTest {
    public static void main(String[] args) throws Exception {
        var p=new Properties();
        p.setProperty("playerArrows.radius","130");
        ArrowPanel.load(p);
        assert RADIUS.value==130 && NEAR.value==0 && FAR.value==FAR.max;
        assert ArrowMotion.distanceAlpha(0,0,FAR.max)==1;
        assert ArrowMotion.distanceAlpha(512,0,FAR.max)==1;
        var dialog=new TrackerDialog();
        var widget=TrackerDialog.class.getDeclaredField("widget");
        widget.setAccessible(true);
        widget.set(dialog,TrackerDialog.Widget.ARROWS);
        for (var param:ArrowPanel.PARAMS) {
            int i=param.ordinal(),y=ArrowPanel.rowY(i);
            assert dialog.hitLocal(AuroraPanel.START,y)==ArrowPanel.TRACK+i;
            assert dialog.hitLocal(AuroraPanel.MINUS,y)==ArrowPanel.LESS+i;
            assert dialog.hitLocal(AuroraPanel.PLUS,y)==ArrowPanel.MORE+i;
            assert y+29<=dialog.height();
        }
        int drag=ArrowPanel.TRACK+NEAR.ordinal();
        ArrowPanel.drag(drag,(AuroraPanel.START+AuroraPanel.END)*.5);
        assert NEAR.value==8;
        ArrowPanel.adjust(ArrowPanel.LESS+FAR.ordinal(),-1);
        assert FAR.value==256;
        ArrowPanel.save(p);
        ArrowPanel.load(new Properties());
        ArrowPanel.load(p);
        assert NEAR.value==8 && FAR.value==256 && RADIUS.value==130;
        assert ArrowMotion.distanceAlpha(8,8,256)==0;
        assert ArrowMotion.distanceAlpha(256,8,256)==0;
        assert ArrowMotion.distanceAlpha(9,8,256)==.5;
        assert ArrowMotion.distanceAlpha(255,8,256)==.5;
        assert ArrowMotion.distanceAlpha(128,8,256)==1;
        FAR.edit(5);
        assert NEAR.value==4 && FAR.value==5;
        NEAR.edit(16);
        assert NEAR.value==16 && FAR.value==17;
        assert ArrowMotion.distanceAlpha(16.5,16,17)==1;
        System.out.println("PASS arrow distances, bounds, persistence and all seven slider hit boxes");
    }
}
