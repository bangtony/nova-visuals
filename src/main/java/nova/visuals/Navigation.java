package nova.visuals;

import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;

/** The indicator moves behind stationary text. A new click starts at its visible position. */
final class Navigation {
    static final int W=480;
    static final int PAD=16, MASK_W=W+2*PAD;
    private static final Rectangle FIRST=Menu.linkBounds(Menu.HOME), WORLD=Menu.linkBounds(Menu.WORLD);
    static final int MASK_H=Menu.SETTINGS_Y+FIRST.height-FIRST.y+2*PAD;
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
        startY=endY=y=Menu.linkBounds(child?Menu.VISUALS:page).y;
        startSub=endSub=sub=child?1:0;
        from=shape=Outline.rest(y,FIRST.height);
        subTarget=child?Menu.linkBounds(link).y:WORLD.y;
        subFrom=subShape=Outline.rest(subTarget,WORLD.height);
    }

    void select(int page) {
        int link=Menu.pageLink(page);
        boolean child=Menu.subLink(link);
        double target=Menu.linkBounds(child?Menu.VISUALS:page).y;
        double nextSub=child?Menu.linkBounds(link).y:subTarget;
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
        return new RoundRectangle2D.Double(WORLD.x-FIRST.x+PAD,subShape.top-FIRST.y+PAD,
                WORLD.width,subShape.bottom-subShape.top,40,40);
    }
    RoundRectangle2D outline() {
        return new RoundRectangle2D.Double(PAD,shape.top-FIRST.y+PAD,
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
        out.slice(PageMotion.Surface.NAV,0,MASK_H,x0+(FIRST.x-PAD)*scale,
                y0+(FIRST.y-PAD)*scale,scale,opacity);
    }
}
