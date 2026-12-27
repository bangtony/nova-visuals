package nova.visuals;

import static nova.visuals.TrailPanel.*;

/** The aura editor shares the player effect controls and their action IDs. */
final class AuraPanel {
    /** The colors under two rows of tiles. The other galleries use it too. */
    static final int COLORS=681;
    static int tileY(int i) { return 238+260*(i/3); }

    // Each tab covers a consecutive range of styles.
    static final String[] PAGES={"Energy","Creatures","Matter"};
    static final MenuIcon[] PAGE_ICONS={MenuIcon.AURAS,MenuIcon.BAT,MenuIcon.SHATTER};
    private static final int[] FIRST={0,Auras.NOCTURNE,Auras.SHARDS,Auras.STYLES.length};
    static final int PAGE_Y=144, SHIFT=80, AURA_COLORS=COLORS+SHIFT, HEIGHT=1080+SHIFT;
    /** Pages with one or two styles use full-height previews. */
    static final int HERO_Y=TrackerDialog.HEADER+22+SHIFT, HERO_H=508, HERO_VIEW=456;
    static int largeWidth(int count) { return 708/count-12; }
    static int largeX(int count,int i) { return 26+354*(2*i+1)/count; }
    static int page(int style) { return style<Auras.NOCTURNE?0:style==Auras.NOCTURNE?1:2; }
    static int first(int page) { return FIRST[page]; }
    static int count(int page) { return FIRST[page+1]-FIRST[page]; }
    static int rowY(int i) { return AURA_COLORS+93+64*i; }
    static int hit(int page,double x,double y) {
        if(Math.abs(y-PAGE_Y)<=34) {
            int tab=Menu.segmentAt(x,32,696,PAGES.length);
            return tab<0?-1:MODE+tab;
        }
        int n=count(page);
        if(n<=2) {
            if(y>=HERO_Y && y<HERO_Y+HERO_H)
                for(int i=0;i<n;i++) if(Math.abs(x-largeX(n,i))<largeWidth(n)/2) return STYLE+first(page)+i;
            return hit(x,y,0,AURA_COLORS,rowY(0),Auras.PARAMS.length);
        }
        int id=hit(x,y-SHIFT,count(page),COLORS,rowY(0)-SHIFT,Auras.PARAMS.length);
        return id>=STYLE && id<STYLE+count(page)?id+first(page):id;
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
