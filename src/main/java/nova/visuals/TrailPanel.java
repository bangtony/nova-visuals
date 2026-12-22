package nova.visuals;

import java.awt.*;


/** Shared geometry for the trail editor and its controls. */
final class TrailPanel {
    static final int HEIGHT=1356, MODE_Y=744, COLOR_Y=826, RESET_X=601;
    static final int TILE_W=224, TILE_H=108;
    static final int STYLE=2000, MODE=2020, COLOR=2030, SWAP=2032, RESET=2033,
            TRACK=2040, LESS=2050, MORE=2060;
    static int styleX(int i) { return (i>=12?262:144)+236*(i%3); }
    static int styleY(int i) { return 168+118*(i/3); }
    static int modeX(int i) { return 148+232*i; }
    static int colorX(int i) { return Trails.solid?380:182+396*i; }
    static int rowY(int i) { return 914+57*i; }
    private TrailPanel() {}

    static int hit(double x,double y) {
        for (int i=0;i<Trails.STYLES.length;i++)
            if (Math.abs(x-styleX(i))<TILE_W/2 && Math.abs(y-styleY(i))<TILE_H/2) return STYLE+i;
        if (Math.abs(y-MODE_Y)<29) {
            for (int i=0;i<Trails.MODES.length;i++) if (Math.abs(x-modeX(i))<110) return MODE+i;
        } else if (Math.abs(y-COLOR_Y)<30 && !Trails.rainbow) {
            if (Trails.solid) return Math.abs(x-380)<348?COLOR:-1;
            if (Math.abs(x-380)<33) return SWAP;
            for (int i=0;i<2;i++) if (Math.abs(x-colorX(i))<150) return COLOR+i;
        } else {
            for (int i=0;i<Trails.PARAMS.length;i++) {
                if (Math.abs(y-rowY(i))>27) continue;
                if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
                if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
                if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
            }
        }
        return -1;
    }
    static boolean isTrack(int id) { return id>=TRACK && id<LESS; }
    static boolean drag(int id,double x) {
        var p=Trails.PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0,1);
        return p.set(p.min+p.step*(int)Math.round(t*(p.max-p.min)/p.step));
    }
    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=Trails.PARAMS.length) return false;
        var p=Trails.PARAMS[i];
        return p.set(p.get()+delta*p.step);
    }
    static boolean select(int id) {
        if (id==RESET) Trails.reset();
        else if (id==SWAP) {
            int temp=Trails.startColor;
            Trails.startColor=Trails.endColor;
            Trails.endColor=temp;
        } else if (id>=MODE && id<MODE+Trails.MODES.length) Trails.mode(id-MODE);
        else if (id>=STYLE && id<STYLE+Trails.STYLES.length) Trails.style=id-STYLE;
        else return false;
        return true;
    }

    // The swatches use the selected colors, including custom gradients.
    private static final float[] STOPS={0,.167f,.333f,.5f,.667f,.833f,1};
    private static final Color[] SPECTRUM={new Color(0xff6f97),new Color(0xffbc6e),new Color(0xf5ef7c),
            new Color(0x50edaf),new Color(0x50ceff),new Color(0x9979ff),new Color(0xfa7bdc)};
    static Paint gradient(int left,int right) {
        if (Trails.rainbow) return spectrum(left,right);
        return new GradientPaint(left,0,new Color(Trails.end()),right,0,new Color(Trails.startColor));
    }
    static Paint spectrum(int left,int right) { return new LinearGradientPaint(left,0,right,0,STOPS,SPECTRUM); }
}
