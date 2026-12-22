package nova.visuals;

import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Only the Jump Pulse card, controls and persisted options. Run with -ea. */
public final class JumpPulseControlsTest {
    public static void main(String[] args) {
        int x=Menu.switchX(2),y=Menu.cellY(2);
        assert Menu.rowCount(Menu.PLAYERS)==3;
        assert "Jump Pulse".equals(Menu.featureAt(Menu.PLAYERS,x,y+Menu.SWITCH_Y).title());
        assert Menu.controlAt(Menu.PLAYERS,x,y+Menu.ACTION_Y)==Menu.POTION_GEAR;
        var search=new MenuSearch();
        search.insert("Jump Pulse",1L);
        var hit=search.results.getFirst();
        assert hit.page()==Menu.PLAYERS && hit.index()==2;

        Properties p=new Properties();
        JumpPulse.load(p);
        assert !JumpPulse.enabled && !JumpPulse.landing && JumpPulse.style==1;
        JumpPulse.enabled=true;
        assert JumpPulse.select(JumpPulse.hit(JumpPulse.triggerX(1),JumpPulse.TRIGGER_Y));
        assert JumpPulse.landing;
        assert JumpPulse.select(JumpPulse.hit(JumpPulse.triggerX(0),JumpPulse.TRIGGER_Y));
        assert !JumpPulse.landing;
        assert JumpPulse.select(MODE+1);
        int[] rgb={0x120456,0x334455,0xffffff,0,0x12ff34,0xfff1ac,0x556677,0x881155,0xaabbbb,0x7788dd,0xa4ddff,0x21057c};
        assert JumpPulse.STYLES.length==6;
        for(int i=0;i<JumpPulse.STYLES.length;i++) {
            assert JumpPulse.select(JumpPulse.hit(TrailPanel.styleX(i),AuraPanel.tileY(i)));
            assert JumpPulse.style==i;
            JumpPulse.color(0,rgb[2*i]);
            JumpPulse.color(1,rgb[2*i+1]);
        }
        for(int i=0;i<JumpPulse.PARAMS.length;i++) {
            var param=JumpPulse.PARAMS[i];
            int row=JumpPulse.rowY(i);
            int id=JumpPulse.hit(AuroraPanel.START,row);
            assert id==TRACK+i && isTrack(id);
            JumpPulse.drag(id,-100);
            assert param.value==param.min;
            JumpPulse.drag(id,900);
            assert param.value==param.max;
            assert JumpPulse.adjust(JumpPulse.hit(AuroraPanel.MINUS,row),-1);
            assert param.value==param.max-param.step;
        }
        JumpPulse.save(p);
        JumpPulse.load(new Properties());
        JumpPulse.load(p);
        assert JumpPulse.enabled && JumpPulse.landing && JumpPulse.style==5;
        for(int i=0;i<rgb.length;i++) assert JumpPulse.swatch(i/2,i%2)==rgb[i];
        for(var param:JumpPulse.PARAMS) assert param.value==param.max-param.step;
        assert JumpPulse.select(SWAP);
        assert JumpPulse.color(0)==rgb[11] && JumpPulse.color(1)==rgb[10];
        assert JumpPulse.select(RESET);
        assert JumpPulse.enabled && !JumpPulse.landing && JumpPulse.style==5;
        assert JumpPulse.swatch(0,0)==rgb[0] && JumpPulse.swatch(1,1)==0;
        for(var param:JumpPulse.PARAMS) assert param.value==param.initial;
        p.setProperty("jumpPulse.radius","999");
        p.setProperty("jumpPulse.style","-4");
        p.setProperty("jumpPulse.speed","NaN");
        JumpPulse.load(p);
        assert JumpPulse.style==0 && JumpPulse.Param.RADIUS.value==10 && JumpPulse.Param.SPEED.value==100;
        System.out.println("Jump Pulse controls and save/load PASS");
    }
}
