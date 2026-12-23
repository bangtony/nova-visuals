package nova.visuals;

import java.util.EnumSet;
import nova.visuals.TrackerDialog.Widget;

/** Run with -ea. Check both the hit boxes and the routes used on press and release. */
public final class MenuActionsTest {
    public static void main(String[] args) {
        int page=Menu.VISUALS;
        int chunk=Menu.rowCount(page)-Panels.on(page).length;
        while (chunk<Menu.rowCount(page) && !Menu.featureName(page,chunk).equals("Chunk Animator")) chunk++;
        assert chunk<Menu.rowCount(page);
        int button=Menu.controlAt(page,Menu.actionX(chunk)+Menu.GEARS_W/2,Menu.cellY(chunk)+Menu.ACTION_Y);
        assert Menu.widgetPage(page) && Menu.gearIndex(button)==chunk : "World / Chunk Animator missed the card handler";
        assert Menu.gearTarget(page,button)==Panels.CHUNK_ANIMATOR.widget;
        var seen=EnumSet.noneOf(Widget.class);
        for (int link=0;link<Menu.LINK_COUNT;link++) {
            var bounds=Menu.linkBounds(link);
            double x=bounds.getCenterX(),y=bounds.getCenterY();
            assert Menu.linkAt(x,y)==link;
            assert Menu.controlAt(link,x,y)==-1;
            assert Menu.controlAt(link,Menu.THEME_X,Menu.THEME_Y)==Menu.THEME_BUTTON;
            if (Menu.pageFor(link)!=link || link==Menu.SETTINGS || !PageMotion.list(link)) continue;
            assert Menu.widgetPage(link);
            var panels=Panels.on(link);
            for (int i=0;i<Menu.rowCount(link);i++) {
                int left=Menu.actionX(i),cy=Menu.cellY(i)+Menu.ACTION_Y;
                int gear=Menu.controlAt(link,left+Menu.GEARS_W/2,cy);
                assert Menu.gearIndex(gear)==i && Menu.switchIndex(gear)==-1;
                assert Menu.controlAt(link,left+1,cy)==gear;
                assert Menu.controlAt(link,left+Menu.GEARS_W-1,cy)==gear;
                assert Menu.controlAt(link,left-1,cy)==-1;
                var widget=Menu.gearTarget(link,gear);
                assert widget!=null && seen.add(widget) : Menu.featureName(link,i);
                int own=i-(Menu.rowCount(link)-panels.length);
                if (own>=0) assert widget==panels[own].widget;
                int toggle=Menu.controlAt(link,Menu.switchX(i),Menu.cellY(i)+Menu.SWITCH_Y);
                assert Menu.switchIndex(toggle)==i && Menu.gearIndex(toggle)==-1;
                assert Menu.gearTarget(link,toggle)==null;
                assert Menu.gearTarget(Menu.SETTINGS,gear)==null;
                assert gear!=Menu.SIZE_CONTROL && toggle!=Menu.SIZE_CONTROL;
            }
        }
        assert Menu.gearTarget(page,Menu.SIZE_CONTROL)==null;
        assert Menu.gearTarget(page,Integer.MAX_VALUE)==null;
        int[] expected={Menu.SIZE_CONTROL,Menu.PALETTE,Menu.BLUR,Menu.OPACITY,
                Menu.UI_SOUNDS,Menu.TITLE_VIOLET,Menu.WIDGETS};
        for (int i=0;i<expected.length;i++)
            assert Menu.controlAt(Menu.SETTINGS,Menu.cellX(i)+180,Menu.cellY(i)+Menu.ACTION_Y)==expected[i];
        assert Menu.controlAt(Menu.SETTINGS,Menu.SLIDER_X-42,Menu.SLIDER_Y)==Menu.SMALLER;
        assert Menu.controlAt(Menu.SETTINGS,Menu.SLIDER_X+Menu.SLIDER_W+42,Menu.SLIDER_Y)==Menu.LARGER;
        System.out.println("PASS: "+seen.size()+" Settings buttons and switches, sidebar, theme and scale controls");
    }
}
