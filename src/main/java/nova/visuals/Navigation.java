package nova.visuals;

import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;

/** The indicator moves behind stationary text. A new click starts at its visible position. */
final class Navigation {
    static final int W=Menu.LINK_W;
    static final int PAD=16, MASK_W=W+2*PAD;
    private static final Rectangle FIRST=Menu.linkBounds(Menu.HOME), WORLD=Menu.linkBounds(Menu.WORLD);
    /** The picture and the list on the screen begin here, with the heading above the first link. */
    static final int TOP=FIRST.y-58;
    static final int MASK_H=Menu.linkBounds(Menu.SETTINGS).y+FIRST.height+PAD-TOP;
    /** On the picture the links that stay begin here. */
    private static final int CUT=Menu.linkBounds(Menu.FRIENDS).y-18;
    static final int SOFT=24, BAR_END=Menu.SIDE-9;
    private static final int BAR_W=6, BAR_WIDE=10;
    /** On the screen the links that scroll end here. */
    private static int view=CUT-Menu.OVERFLOW;
    private double scroll, wanted, barTime, grip=-1;
    private long scrollFrame;
    private double startY, endY, startSub, endSub;
    private long since;
    private boolean pending;
    private boolean moving;
    private long revision;
    private Outline from, shape, subFrom, subShape;
    private double subTarget;
    double y, sub;
    private final double[] hoverTime=new double[Menu.LINK_COUNT];
    private long hoverFrame;
    private int hoverTarget=-1;

    Navigation(int page) {
        int link=Menu.pageLink(page);
        boolean child=Menu.subLink(link);
        startY=endY=y=Menu.linkBounds(child?Menu.VISUALS:link).y;
        startSub=endSub=sub=child?1:0;
        from=shape=Outline.rest(y,FIRST.height);
        subTarget=child?Menu.linkBounds(link).y:WORLD.y;
        subFrom=subShape=Outline.rest(subTarget,WORLD.height);
    }

    void select(int page) {
        int link=Menu.pageLink(page);
        boolean child=Menu.subLink(link);
        double target=Menu.linkBounds(child?Menu.VISUALS:link).y;
        double nextSub=child?Menu.linkBounds(link).y:subTarget;
        reveal(link);
        if (endY==target && subTarget==nextSub) return;
        startY=y;
        startSub=sub;
        from=shape;
        endY=target;
        endSub=child?1:0;
        // Move between visible children, but fade in directly at the destination
        // when returning from a different section of the menu.
        subTarget=nextSub;
        if (sub==0) subShape=Outline.rest(subTarget,WORLD.height);
        subFrom=subShape;
        pending=moving=true;
    }

    // Each link keeps its own fade so adjacent links can cross-fade on a fast pass.
    void updateHover(int link,long now) {
        double ms=hoverFrame==0?0:(now-hoverFrame)*1e-6;
        hoverFrame=now;
        for (int i=0;i<hoverTime.length;i++) {
            hoverTime[i]=Math.clamp(hoverTime[i]+ms/(i==hoverTarget?170:-210),0.0,1.0);
        }
        hoverTarget=link;
    }

    double hoverOpacity(int index) {
        double p=hoverTime[index];
        return p*p*(3-2*p);
    }

    // ---- The links that do not fit are reached by scrolling, and the heading goes with them ----
    // It rests only where a whole link is the first one, or half a word would stand below the search.
    private static int rest(int link) { return link==Menu.HOME?0:Menu.linkBounds(link).y-TOP-4; }
    private static final int[] STOPS=java.util.stream.IntStream.range(0,Menu.LINK_COUNT).filter(i->!Menu.pinned(i)).map(Navigation::rest).sorted().toArray();
    private double steps;
    private static int stop(double from) {
        int i=0;
        while (i<STOPS.length-1 && STOPS[i]<from) i++;
        return i;
    }
    /** How far the list can be scrolled, 0 when everything fits. */
    static int range() { return CUT<=view?0:STOPS[stop(CUT-view)]; }
    private int offset() { return (int)Math.round(scroll); }
    void wheel(double by) {
        // A touchpad sends small parts of a step.
        steps+=by;
        int whole=(int)steps;
        steps-=whole;
        if (whole!=0) wanted=Math.min(range(),STOPS[Math.clamp(stop(wanted-.5)-whole,0,STOPS.length-1)]);
    }
    private void reveal(int link) {
        if (range()==0 || Menu.pinned(link)) return;
        var r=Menu.linkBounds(link);
        if (rest(link)<wanted) wanted=rest(link);
        // One that is seen already stays where it is.
        else if (r.y+r.height-view>wanted) wanted=Math.min(range(),STOPS[stop(r.y+r.height+SOFT-view)]);
    }
    /** The pointer is in the units of the menu. */
    void scroll(long now,double x,double y) {
        double dt=scrollFrame==0?0:Math.clamp((now-scrollFrame)*1e-9,0,.1);
        scrollFrame=now;
        if (range()==0) return;
        scroll=wanted+(scroll-wanted)*Math.exp(-dt*1000*(grip>=0?.045:.016));
        if (Math.abs(scroll-wanted)<.1) scroll=wanted;
        barTime=Math.clamp(barTime+dt*1000/(grip>=0 || overBar(x,y)?200:-260),0.0,1.0);
    }
    static boolean over(double x,double y) { return range()>0 && x>=0 && x<=Menu.SIDE && y>=TOP && y<view; }
    int linkAt(double x,double y) {
        if (y>=CUT-Menu.OVERFLOW) {
            int link=Menu.linkAt(x,y+Menu.OVERFLOW);
            return link>=0 && Menu.pinned(link)?link:-1;
        }
        int link=y<TOP || y>=view?-1:Menu.linkAt(x,y+offset());
        return link<0 || Menu.pinned(link)?-1:link;
    }
    /** Where a link stands on the screen of the menu. */
    int top(int link) { return Menu.linkBounds(link).y-(Menu.pinned(link)?Menu.OVERFLOW:offset()); }
    static int listTop() { return TOP; }
    static int listBottom() { return view; }
    int scrolled() { return offset(); }
    /** How much of the first link is already gone, from 0 to 1 and back at the next one. A whole one does not fade. */
    double between() {
        int after=stop(scroll),before=Math.max(0,after-1);
        return Math.min(Math.abs(STOPS[after]-scroll),Math.abs(scroll-STOPS[before]))/70;
    }
    double barTop() { return TOP+10; }
    double barHeight() { return view-barTop(); }
    double thumbHeight() { return Math.max(60,barHeight()*barHeight()/(barHeight()+range())); }
    double thumbTop() { return barTop()+(barHeight()-thumbHeight())*scroll/Math.max(1,range()); }
    double barHeat() { return barTime*barTime*(3-2*barTime); }
    double barWidth() { return BAR_W+(BAR_WIDE-BAR_W)*barHeat(); }
    boolean overBar(double x,double y) { return range()>0 && x>=Menu.SIDE-23 && x<Menu.SIDE && y>=barTop() && y<barTop()+barHeight(); }
    boolean grabbed() { return grip>=0; }
    void grab(double y) {
        double top=thumbTop(),height=thumbHeight();
        grip=y>=top && y<top+height?y-top:height*.5;
        drag(y);
    }
    void drag(double y) { wanted=Math.clamp((y-grip-barTop())/Math.max(1,barHeight()-thumbHeight()),0.0,1.0)*range(); }
    void letGo() {
        grip=-1;
        int after=stop(wanted),before=Math.max(0,after-1);
        wanted=Math.min(range(),wanted-STOPS[before]<STOPS[after]-wanted?STOPS[before]:STOPS[after]);
    }

    void advance(long now) {
        if (pending) { since=now; pending=false; }
        if (!moving) return;
        revision++;
        double time=Math.clamp((now-since)/(double)ThemeTransition.DURATION_NS,0.0,1.0);
        double t=ThemeTransition.radiusFraction(time);
        y=startY+(endY-startY)*t;
        sub=startSub+(endSub-startSub)*t;
        if (time>=1) {
            moving=false;
            shape=Outline.rest(endY,FIRST.height);
            subShape=Outline.rest(subTarget,WORLD.height);
        } else {
            shape=from.towards(endY,FIRST.height,t);
            subShape=subFrom.towards(subTarget,WORLD.height,t);
        }
    }

    boolean moving() { return moving; }
    long revision() { return revision; }
    RoundRectangle2D subOutline() {
        return new RoundRectangle2D.Double(WORLD.x-FIRST.x+PAD,subShape.top-TOP,
                WORLD.width,subShape.bottom-subShape.top,40,40);
    }
    RoundRectangle2D outline() {
        return new RoundRectangle2D.Double(PAD,shape.top-TOP,
                FIRST.width,shape.bottom-shape.top,40,40);
    }

    private record Outline(double top,double bottom) {
        static Outline rest(double y,double height) { return new Outline(y,y+height); }

        Outline towards(double target,double height,double p) {
            double dt=target-top, db=target+height-bottom;
            // Stretch only along travel shared by both edges, even after a new click.
            double travel=Math.max(0,Math.max(db,-dt));
            // q*(1+q) peaks once at 5/16. Its slope stays within [-1,1],
            // so neither edge can reverse, and extra height is capped at 80.
            double q=p*(1-p);
            double spread=Math.min(travel,128)*q*(1+q);
            return new Outline(top+dt*p-spread,bottom+db*p+spread);
        }
    }

    void draw(PageMotion.Painter out,double x0,double y0,double scale,double opacity) {
        double left=x0+(FIRST.x-PAD)*scale;
        if (range()==0) {
            out.slice(PageMotion.Surface.NAV,0,MASK_H,left,y0+TOP*scale,scale,opacity);
            return;
        }
        out.slice(PageMotion.Surface.NAV,offset(),Math.min(view-TOP,CUT-TOP-offset()),left,y0+TOP*scale,scale,opacity);
        out.slice(PageMotion.Surface.NAV,CUT-TOP,MASK_H-(CUT-TOP),left,y0+(CUT-Menu.OVERFLOW)*scale,scale,opacity);
    }
}
