package nova.visuals;

import static nova.visuals.TrailPanel.*;

/** The aura editor shares the player effect controls and their action IDs. */
final class AuraPanel {
    static final int HEIGHT=1016, COLORS=681;
    static int tileY(int i) { return 238+260*(i/3); }
    static int rowY(int i) { return COLORS+93+64*i; }
    static int hit(double x,double y) {
        return hit(x,y,Auras.STYLES.length,COLORS,rowY(0),Auras.PARAMS.length);
    }
    static int hit(double x,double y,int styleCount,int colors,int firstRow,int paramCount) {
        for(int i=0;i<styleCount;i++)
            if(Math.abs(x-styleX(i))<112 && Math.abs(y-tileY(i))<124) return STYLE+i;
        if(Math.abs(y-colors)<30) {
            if(Math.abs(x-380)<33) return SWAP;
            for(int i=0;i<2;i++) if(Math.abs(x-(182+396*i))<150) return COLOR+i;
        }
        for(int i=0;i<paramCount;i++) {
            if(Math.abs(y-(firstRow+64*i))>27) continue;
            if(Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if(Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if(x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }
    static boolean drag(int id,double x) {
        var p=Auras.PARAMS[id-TRACK];
        double f=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+5*(int)Math.round(f*(p.max-p.min)/5));
    }
    static boolean adjust(int id,int direction) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if(i<0 || i>=Auras.PARAMS.length) return false;
        var p=Auras.PARAMS[i];
        return p.set(p.value+direction*5);
    }
    static boolean select(int id) {
        if(id==RESET) Auras.reset();
        else if(id==SWAP) {
            int first=Auras.color(0);
            Auras.color(0,Auras.color(1));
            Auras.color(1,first);
        } else if(id>=STYLE && id<STYLE+Auras.STYLES.length) Auras.style=id-STYLE;
        else return false;
        return true;
    }
}
