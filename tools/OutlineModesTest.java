package nova.visuals;

import java.util.Properties;
import static nova.visuals.OutlinePanel.*;

public final class OutlineModesTest {
    public static void main(String[] args) throws InterruptedException {
        var p=new Properties();
        load(p);
        assert mode==Mode.OUTLINE;
        for (var m:MODES) {
            assert hit(center(m.ordinal()),top(m.ordinal())+45)==STYLE+m.ordinal();
            mode=m;
            save(p);
            mode=null;
            load(p);
            assert mode==m;
        }
        for (int i=0;i<PARAMS.length;i++) {
            var param=PARAMS[i];
            int id=hit(AuroraPanel.START,rowY(i));
            assert track(id);
            drag(id,AuroraPanel.END+100);
            assert param.value==param.max;
            drag(id,AuroraPanel.START-10);
            assert param.value==param.min;
            adjust(hit(AuroraPanel.PLUS,rowY(i)),1);
            assert param.value==param.min+5;
            save(p);
            param.set(100);
            load(p);
            assert param.value==param.min+5;
        }
        Param.SPEED.set(0);
        int start=phase();
        Thread.sleep(40);
        assert phase()==start;
        Param.SPEED.set(300);
        Thread.sleep(40);
        assert phase()!=start;
        p.setProperty("blockOutline.mode","unknown");
        p.setProperty("blockOutline.width","oops");
        load(p);
        assert mode==Mode.OUTLINE && Param.WIDTH.value==100;
        System.out.println("Outline modes OK");
    }
}
