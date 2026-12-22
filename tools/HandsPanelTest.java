package nova.visuals;

import java.awt.image.BufferedImage;
import java.util.Properties;

/** Targeted check for extended HandsPanel layout, hit-testing, persistence, reset and swing math. Run with -ea. */
public final class HandsPanelTest {
    public static void main(String[] args) {
        // 1. Default state & zero-cost guards when disabled
        Hands.enabled=false;
        HandsPanel.reset();
        assert !HandsPanel.affectsKnives() && !HandsPanel.affectsItems();
        assert !HandsPanel.hasItemTransform() && !HandsPanel.hasCustomSwing();

        Hands.enabled=true;
        assert HandsPanel.affectsKnives() && HandsPanel.affectsItems();
        HandsPanel.affect=1; // Knives only
        assert HandsPanel.affectsKnives() && !HandsPanel.affectsItems();
        HandsPanel.affect=2; // Items only
        assert !HandsPanel.affectsKnives() && HandsPanel.affectsItems();
        HandsPanel.affect=0;

        // 2. Hit testing across all 4 tabs
        for (int i=0;i<HandsPanel.TABS.length;i++)
            assert HandsPanel.hit(0,HandsPanel.tabX(i),HandsPanel.TAB_Y)==HandsPanel.TAB+i;

        assert HandsPanel.hit(0,380,KnifeGallery.TOP+100)==KnifeGallery.ROTATE;
        assert HandsPanel.hit(0,KnifeGallery.cardX(1)+50,KnifeGallery.CARD_Y+50)==KnifeGallery.MODEL+1;
        assert HandsPanel.hit(0,100,KnifeGallery.BTN_Y+30)==KnifeGallery.SPIN;
        assert HandsPanel.hit(0,500,KnifeGallery.BTN_Y+30)==KnifeGallery.EQUIP;

        // Tab 1: Position (Main/Off hand, 7 sliders, Affect)
        assert HandsPanel.hit(1,40,HandsPanel.SUB_Y)==HandsPanel.HAND;
        assert HandsPanel.hit(1,32+HandsPanel.HAND_W-8,HandsPanel.SUB_Y)==HandsPanel.HAND+1;
        assert HandsPanel.hit(1,720,HandsPanel.SUB_Y)==HandsPanel.AFFECT+2;
        for (int r=0;r<HandsPanel.POS_COUNT;r++) {
            assert HandsPanel.hit(1,AuroraPanel.MINUS,HandsPanel.rowY(r))==HandsPanel.LESS+r;
            assert HandsPanel.hit(1,AuroraPanel.PLUS,HandsPanel.rowY(r))==HandsPanel.MORE+r;
            assert HandsPanel.hit(1,(AuroraPanel.START+AuroraPanel.END)/2.0,HandsPanel.rowY(r))==HandsPanel.TRACK+r;
        }

        // Tab 2: Swing (5 styles, 6 sliders)
        for (int s=0;s<HandsPanel.SWING_STYLES.length;s++)
            assert HandsPanel.hit(2,32+696*(2*s+1)/10,HandsPanel.SUB_Y)==HandsPanel.SWING_STYLE+s;
        assert HandsPanel.rowCount(2)==HandsPanel.SWING_COUNT;

        // Tab 3: Motion (3 affects, 5 sliders)
        for (int a=0;a<HandsPanel.AFFECTS.length;a++)
            assert HandsPanel.hit(3,32+696*(2*a+1)/6,HandsPanel.SUB_Y)==HandsPanel.AFFECT+a;
        assert HandsPanel.rowCount(3)==HandsPanel.MOTION_COUNT;

        // 3. Drag, adjust, persistence & reset
        HandsPanel.handTab=0;
        assert HandsPanel.drag(1,HandsPanel.TRACK,AuroraPanel.END);
        assert HandsPanel.Param.MAIN_X.value==100;
        assert HandsPanel.hasItemTransform();

        HandsPanel.handTab=1;
        assert HandsPanel.adjust(1,HandsPanel.MORE+3,2); // OFF_SCALE 100 -> 110
        assert HandsPanel.Param.OFF_SCALE.value==110;

        HandsPanel.swingStyle=2; // Spin
        assert HandsPanel.adjust(2,HandsPanel.MORE,1); // SWING_POWER 100 -> 105
        assert HandsPanel.hasCustomSwing();
        HandsPanel.Param.SWING_SPEED.set(200);
        // One hit of 0.3 s. The hand must go all the way at every speed, without a jump back.
        for (float speed:new float[]{.25f,.5f,2f}) {
            var hand=new HandsPanel.Swing();
            float last=0,top=0;
            int end=0;
            for (int ms=1;ms<=2000 && end==0;ms++) {
                float raw=ms<300?ms/300f:0,phase=hand.at(raw,speed,1_000_000_000L+ms*1_000_000L);
                assert phase>=last || last>.98f : speed+" fell from "+last+" to "+phase+" at "+ms;
                if (phase<last) end=ms;
                last=phase;
                top=Math.max(top,phase);
            }
            assert top>.98f && Math.abs(end-300/speed)<300/speed*.05f+3 : speed+" ended at "+end;
        }

        assert HandsPanel.adjust(3,HandsPanel.MORE+3,2); // KNIFE_SCALE 100 -> 102
        assert Math.abs(HandsPanel.knifeScale()-1.02f)<1e-5f;

        Properties p=new Properties();
        Hands.style=2;
        Hands.save(p);
        Hands.enabled=false;
        Hands.style=0;
        HandsPanel.reset();
        assert HandsPanel.Param.MAIN_X.value==0 && HandsPanel.swingStyle==0 && !HandsPanel.hasCustomSwing();

        Hands.load(p);
        assert Hands.enabled && Hands.style==2;
        assert HandsPanel.Param.MAIN_X.value==100;
        assert HandsPanel.Param.OFF_SCALE.value==110;
        assert HandsPanel.swingStyle==2;
        assert HandsPanel.Param.SWING_POWER.value==105;
        assert HandsPanel.Param.SWING_SPEED.value==200;
        assert HandsPanel.Param.KNIFE_SCALE.value==102;

        // 4. Render smoke check of all 4 tabs in both dark & light themes
        var dialog=new TrackerDialog();
        dialog.show(TrackerDialog.Widget.HANDS);
        var buf=new BufferedImage(dialog.width(),dialog.height(),BufferedImage.TYPE_INT_ARGB);
        for (boolean light:new boolean[]{false,true}) {
            var style=new Appearance(94,0xC989FA,light);
            for (int tab=0;tab<HandsPanel.TABS.length;tab++) {
                dialog.handsTab=tab;
                Menu.paintTrackerDialog(buf,dialog,style);
            }
        }

        HandsPanel.reset();
        Hands.enabled=false;
        System.out.println("HandsPanel OK");
    }
}
