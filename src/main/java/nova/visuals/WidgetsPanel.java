package nova.visuals;

/** The window for all widgets together: how clear their outline is, and whether attached ones become one piece of glass. */
final class WidgetsPanel {
    private WidgetsPanel() {}

    static final int STAGE_H=232, SLIDER_Y=404, JOIN_Y=498, DIALOG_H=560;
    static final int TRACK=7700, LESS=7710, MORE=7720, JOIN=7730;
    static final String[] JOINS={"Merged","Separate"};
    static final MenuIcon[] JOIN_ICONS={MenuIcon.LINK,MenuIcon.UNLINK};
    static final int JOIN_X=314;
    /** The three small widgets on the stage. */
    static final float ZOOM=1.3f, LEFT=380-HudMerge.DEMO_W*.5f*ZOOM, TOP=Menu.STAGE_Y+STAGE_H*.5f-HudMerge.DEMO_H*.5f*ZOOM;

    static boolean isTrack(int id) { return id==TRACK; }

    static int hit(double x,double y) {
        if (Math.abs(y-SLIDER_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        if (Math.abs(y-JOIN_Y)<=34 && x>=JOIN_X && x<728) return JOIN+(int)((x-JOIN_X)*JOINS.length/(728-JOIN_X));
        return -1;
    }

    static boolean set(int value) {
        int before=HudSettings.outline();
        HudSettings.outline(value);
        return before!=HudSettings.outline();
    }
    static boolean drag(double x) {
        return set((int)Math.round(Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.)*100));
    }
    static void reset() {
        HudSettings.outline(HudSettings.OUTLINE);
        HudSettings.merge(true);
    }
}
