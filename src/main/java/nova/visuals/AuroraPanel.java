package nova.visuals;

/** The modal uses these same coordinates for painting, hit-testing and dragging. */
final class AuroraPanel {
    static final String[] TABS={"Style","Light","Shape","Motion"};
    static final String[] STOPS={"Edge","Body","Top","Sky","Horizon"};
    private static final Aurora.Param[] PARAMS=Aurora.Param.values();

    static final int HEIGHT=996, TAB_Y=536, RESET_X=660, RESET_Y=818, COLOR_Y=903;
    static final int START=300, END=568, MINUS=260, PLUS=608;
    static final int TAB=1000, PRESET=1010, RESET=1020, TRACK=1030, LESS=1040, MORE=1050;
    static final int ROWS=6;
    static int tabX(int i) { return 119+174*i; }
    static int presetX(int i) { return 148+232*(i%3); }
    static int presetY(int i) { return 633+100*(i/3); }
    static int colorX(int i) { return 102+139*i; }
    static int rowY(int i) { return 620+64*i; }

    private AuroraPanel() {}

    static int hit(int tab,double x,double y) {
        if (Math.abs(y-TAB_Y)<=32) {
            for (int i=0;i<TABS.length;i++) if (Math.abs(x-tabX(i))<84) return TAB+i;
        } else if (tab==0) {
            for (int i=0;i<Aurora.PRESETS.length;i++)
                if (Math.abs(x-presetX(i))<110 && Math.abs(y-presetY(i))<44) return PRESET+i;
            if (Math.abs(x-RESET_X)<68 && Math.abs(y-RESET_Y)<25) return RESET;
            if (Math.abs(y-COLOR_Y)<42)
                for (int i=0;i<STOPS.length;i++) if (Math.abs(x-colorX(i))<65) return TrackerDialog.STOP+i;
        } else {
            for (int i=0;i<ROWS;i++) {
                if (Math.abs(y-rowY(i))>27) continue;
                if (Math.abs(x-MINUS)<=20) return LESS+i;
                if (Math.abs(x-PLUS)<=20) return MORE+i;
                if (x>=START-18 && x<=END+18) return TRACK+i;
            }
        }
        return -1;
    }

    static boolean isTrack(int action) { return action>=TRACK && action<TRACK+ROWS; }
    static Aurora.Param param(int tab,int row) {
        return PARAMS[(tab-1)*ROWS+row];
    }
    static boolean drag(int tab,int action,double x) {
        var p=param(tab,action-TRACK);
        int next=p.min+(int)Math.round(Math.clamp((x-START)/(END-START),0,1)*(p.max-p.min));
        if (next==p.get()) return false;
        p.set(next);
        return true;
    }
    static boolean adjust(int tab,int action,int delta) {
        int index=action>=MORE?action-MORE:action>=LESS?action-LESS:action-TRACK;
        if (tab==0 || index<0 || index>=ROWS) return false;
        var p=param(tab,index);
        int next=Math.clamp(p.get()+delta,p.min,p.max);
        if (next==p.get()) return false;
        p.set(next);
        HudSettings.save();
        return true;
    }
}
