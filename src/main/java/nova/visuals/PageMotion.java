package nova.visuals;

/** Layout of the animated texture slices. All timing is in milliseconds. */
final class PageMotion {
    enum Surface {
        NAV(Navigation.MASK_W,Navigation.MASK_H),
        STATS(FrameStats.WIDTH,FrameStats.HEIGHT),
        SHELL(Menu.WIDTH,Menu.HEIGHT), PAGE(Menu.LAYER_W,Menu.LAYER_H), SWITCHES(Menu.STRIP_W,Menu.STRIP_H),
        GEARS(Menu.GEARS_W,Menu.GEARS_H),
        CONTROLS(Menu.CONTROLS_W,Menu.CONTROLS_H), SHORTCUT(Menu.LAYER_W,Menu.SHORTCUT_H),
        BLUR(Menu.CONTROLS_W,Menu.GLASS_H), BACK(Menu.BACK_W,Menu.BACK_H);
        final int width, height;
        Surface(int width,int height) { this.width=width; this.height=height; }
    }
    interface Painter {
        void slice(Surface surface,int srcY,int height,double x,double y,double scale,double opacity);
    }

    private static double time(double ms,double delay,double duration) {
        return Math.clamp((ms-delay)/duration,0.0,1.0);
    }

    private static double fade(double t) { return t*t*(3-2*t); }

    private static double ease(double t) {
        double r=1-t;
        return 1-r*r*r*r;
    }

    private static double spring(double t) {
        double r=1-t;
        return 1+r*r*(1.45-2.45*r);
    }

    // The window and every dimming mask must share the same pose, including
    // the brief overshoot beyond the resting bounds.
    record Shell(float x,float y,float zoom,double opacity) {
        static final Shell REST=new Shell(0,0,1,1);

        static Shell openingAt(double ms) {
            if (ms>=220) return REST;
            double enter=time(ms,0,220);
            double zoom=1-.045*(1-spring(enter));
            return new Shell((float)(Menu.WIDTH*(1-zoom)/2),
                    (float)(Menu.HEIGHT*(1-zoom)/2+18*(1-ease(enter))),
                    (float)zoom,fade(time(ms,0,130)));
        }
    }
    private Shell shell=Shell.REST;
    Shell shell() { return shell; }

    private static final int OPEN_DELAY=62, TITLE_TIME=218, ROW_TIME=160;
    private static final int ROW_STEP=20, MAX_STAGGER=64;
    private static final int START_BOTTOM=400;
    private int startBottom=START_BOTTOM, bottom=START_BOTTOM;
    private double startAlpha, cardAlpha;
    private double shortcutTop=Double.NaN;

    double shortcutTop() {
        return Double.isFinite(shortcutTop)?shortcutTop:Menu.SHORTCUT_TOP;
    }

    boolean overShortcut(java.awt.geom.RoundRectangle2D bounds,double x,double y) {
        return Double.isFinite(shortcutTop) && bounds.contains(x,y-shortcutTop);
    }

    // Carry the actual visible edge across list tabs, even if the previous
    // transition was interrupted before reaching its destination.
    void retarget(int page,int next) {
        shortcutTop=Double.NaN;
        if (!list(page) || !list(next)) {
            bottom=START_BOTTOM;
            cardAlpha=0;
        }
        startBottom=bottom;
        startAlpha=cardAlpha;
    }

    static boolean list(int page) {
        return page==Menu.SETTINGS || Menu.widgetPage(page);
    }

    void settled(int page) {
        shell=Shell.REST;
        shortcutTop=page==Menu.SETTINGS?Menu.SHORTCUT_TOP:Double.NaN;
        bottom=Menu.cardBottom(page);
        cardAlpha=1;
    }

    // Zero speed at both ends, with most of the motion in the first half.
    private static double glide(double t) {
        double r=1-t;
        return 1-r*r*r*(1+3*t);
    }

    private static int rowDelay(int page,int index) {
        // Stagger whole rows within a fixed window, even as the grid grows.
        int lastRow=(Menu.rowCount(page)-1)/Menu.COLUMNS;
        int spread=Math.min(lastRow*ROW_STEP,MAX_STAGGER);
        return 12+(index/Menu.COLUMNS)*spread/Math.max(1,lastRow);
    }

    /** How long a page has been coming in. After the menu has been opened, that begins a little later. */
    static double clock(double ms,boolean opening) { return ms-(opening?OPEN_DELAY:0); }

    /** The stage of the studio comes in together with the title. */
    static double stageOpacity(double ms,boolean opening) { return fade(time(ms-(opening?OPEN_DELAY:0),0,240)); }

    /** How much of a card is there, and how far below its place it still is. */
    static double rowOpacity(int page,int index,double ms,boolean opening) { return fade(time(clock(ms,opening)-rowDelay(page,index),0,130)); }
    static double rowDrop(int page,int index,double ms,boolean opening) { return 10*(1-glide(time(clock(ms,opening)-rowDelay(page,index),0,ROW_TIME))); }

    static double rowReadyMs(MenuSearch.Hit hit,boolean opening) {
        int last=Menu.rowCount(hit.page())-1;
        int index=hit.cell()<0?last:Math.min(hit.cell(),last);
        return (opening?OPEN_DELAY:0)+rowDelay(hit.page(),index)+ROW_TIME;
    }

    static int duration(int page,boolean opening) {
        int end=list(page)?Math.max(TITLE_TIME,rowDelay(page,Menu.rowCount(page)-1)+ROW_TIME):324;
        return (opening?OPEN_DELAY:0)+end;
    }

    static void draw(Painter out,int page,double ms,int direction,boolean opening,Navigation nav) {
        new PageMotion().paint(out,page,ms,direction,opening,nav,null);
    }

    void paint(Painter out,int page,double ms,int direction,boolean opening,Navigation nav,FrameStats stats) {
        shell=opening?Shell.openingAt(ms):Shell.REST;
        out.slice(Surface.SHELL,0,Menu.HEIGHT,shell.x,shell.y,shell.zoom,shell.opacity);
        nav.draw(out,shell.x,shell.y,shell.zoom,shell.opacity);
        if (stats!=null) stats.draw(out,shell.x,shell.y,shell.zoom,shell.opacity);

        double clock=clock(ms,opening);
        double title=glide(time(clock,0,TITLE_TIME));
        out.slice(Surface.PAGE,0,120,Menu.LAYER_X+direction*24*(1-title),0,1,fade(time(clock,0,165)));
        if (Menu.hasBack(page)) back(out,page,direction*24*(1-title),fade(time(clock,0,165)));
        // HomePage and the Studio draw the rest themselves.
        if (page==Menu.STUDIO || page==Menu.HOME || page==Menu.FRIENDS || page==Menu.SHADERS || page==Menu.TOTEMS || page==Menu.HUB) return;
        if (!list(page)) {
            double p=glide(time(clock,0,290));
            out.slice(Surface.PAGE,550,320,Menu.LAYER_X,550+32*(1-p),1,fade(time(clock,0,195)));
            return;
        }

        int count=Menu.rowCount(page);
        int target=Menu.cardBottom(page);
        int lastDelay=rowDelay(page,count-1);
        // Expand just ahead of the arriving rows. A shrinking panel has more time.
        int unfold=startBottom<target?lastDelay:TITLE_TIME;
        double progress=glide(time(clock,0,unfold));
        bottom=startBottom+(int)Math.round((target-startBottom)*progress);
        cardAlpha=startAlpha+(1-startAlpha)*fade(time(clock,0,128));
        // Sample the two rounded ends at native scale. Only the blank area
        // between them grows, so the label and outlines never stretch.
        // Keep the concave corner fixed at the end of the last full row while the
        // shorter final row unfolds. Only slice through straight edges.
        int split=Menu.partialRow(page)?Menu.fullBottom(page)+26:340;
        bottom=Math.max(bottom,split+26);
        int skip=Menu.MAX_BOTTOM-bottom;
        out.slice(Surface.PAGE,140,split-140,Menu.LAYER_X,140,1,cardAlpha);
        out.slice(Surface.PAGE,split+skip,bottom-split+15,Menu.LAYER_X,split,1,cardAlpha);

        if (page==Menu.SETTINGS) {
            double local=clock-lastDelay;
            if (local>0) {
                double dy=10*(1-glide(time(local,0,ROW_TIME)));
                shortcutTop=Math.max(Menu.SHORTCUT_TOP+dy,bottom+18);
                out.slice(Surface.SHORTCUT,0,Menu.SHORTCUT_H,Menu.LAYER_X,
                        shortcutTop,1,fade(time(local,0,130)));
            }
        }
        // The page texture holds the card faces. Give their live controls the
        // same translation and opacity, then batch the faces again at rest.
        boolean settled=clock>=lastDelay+ROW_TIME;
        if (settled) out.slice(Surface.PAGE,Menu.ROW_OFFSET+Menu.ROW_TOP,
                target-Menu.ROW_TOP,Menu.LAYER_X,Menu.ROW_TOP,1,1);
        for (int first=0;first<count;first+=Menu.COLUMNS) {
            double local=clock-rowDelay(page,first);
            if (local<=0) break;
            int top=Menu.cellY(first);
            double alpha=fade(time(local,0,130));
            double y=top+10*(1-glide(time(local,0,ROW_TIME)));
            if (!settled) out.slice(Surface.PAGE,Menu.ROW_OFFSET+top,Menu.CELL_H,Menu.LAYER_X,y,1,alpha);
            int limit=Math.min(first+Menu.COLUMNS,count);
            for (int i=first;i<limit;i++) {
                if (page==Menu.SETTINGS) {
                    // This card is alive, see LanguageCard.
                    if (i==Menu.LANGUAGE_CELL) continue;
                    int h=Menu.CONTROLS_H/2;
                    out.slice(i>=2?Surface.BLUR:Surface.CONTROLS,(i>=2?i-2:i)*h,h,Menu.actionX(i),y+Menu.ACTION_Y-h/2,1,alpha);
                } else {
                    out.slice(Surface.SWITCHES,i*Menu.ROW_H,Menu.ROW_H,Menu.switchX(i)-Menu.STRIP_W/2,y+Menu.SWITCH_Y-Menu.ROW_H/2,1,alpha);
                    int gearH=Menu.GEAR_H;
                    out.slice(Surface.GEARS,i*gearH,gearH,Menu.actionX(i),y+Menu.ACTION_Y-gearH/2,1,alpha);
                }
            }
        }
    }

    // How far the way back in the title has grown under the cursor.
    private static final double GROW=.17,SHRINK=.23;
    private double grown;
    private long aimed;
    void aim(boolean back,long now) {
        double dt=Math.clamp((now-aimed)*1e-9,0,.05);
        aimed=now;
        grown=Math.clamp(grown+(back?dt/GROW:-dt/SHRINK),0,1);
    }
    /** The way back in front of the title of a page. */
    void back(Painter out,int page,double dx,double opacity) {
        double t=fade(grown),zoom=1+(Menu.BACK_GROWTH-1)*t;
        // One name takes over from the other without a gap between them.
        if (t<1) row(out,page,0,dx,zoom,opacity*Math.min(1,2-2*t));
        if (t>0) row(out,page,1,dx,zoom/Menu.BACK_GROWTH,opacity*Math.min(1,2*t));
        row(out,page,2,dx,zoom,opacity);
    }
    private static void row(Painter out,int page,int row,double dx,double zoom,double opacity) {
        out.slice(Surface.BACK,row*Menu.BACK_ROW,Menu.BACK_ROW,Menu.backX(page)+dx-Menu.BACK_W*.5*zoom,
                Menu.BACK_Y-Menu.BACK_ROW*.5*zoom,zoom,opacity);
    }
}
