package nova.visuals;

import net.minecraft.world.phys.AABB;

/** Two critically damped stages in world space. No player, level or camera references. */
public final class OutlineMotion {
    private AABB lead, current, goal;
    private long last;
    private static final double CORNER_WINDOW=.050;
    private double pending, visibility;
    private long fadeTime;

    public void reset() {
        clearPath();
        visibility=0;
        fadeTime=0;
    }
    void clearPath() { goal=lead=current=null; }

    // Keep the fade independent of Follow speed. Reversals resume at the visible level.
    public float fade(boolean visible,long now) {
        double dt=(now-fadeTime)*1e-9;
        if (fadeTime==0 || dt<0 || dt>.35) {
            reset();
            dt=0;
        }
        fadeTime=now;
        visibility=Math.clamp(visibility+dt/(visible?.17:-.23),0.,1.);
        if (!visible && visibility==0) clearPath();
        return opacity();
    }

    AABB advance(AABB target,long now,int speed) {
        double dt=(now-last)*1e-9;
        last=now;
        if (goal==null || dt>.25 || dt<0 || far(target,goal)) {
            pending=0;
            return goal=lead=current=target;
        }
        double rate=speed*.01;
        if (target.equals(goal)) {
            pending=0;
        } else {
            // A diagonal sweep often clips a side block for one or two frames.
            // Keep travelling to the last confirmed goal until both axes are known.
            double window=Math.max(CORNER_WINDOW,.028/rate);
            double wait=Math.min(dt,Math.max(0,window-pending));
            move(wait*rate);
            pending+=wait;
            if (pending<window) return current;
            pending=0;
            dt-=wait;
            retarget(target);
        }
        move(dt*rate);
        return current;
    }

    private void retarget(AABB target) {
        // Carry only forward momentum along the new diagonal. Position and size
        // then share the same interpolation fraction on all three axes.
        var origin=current.getCenter();
        var direction=target.getCenter().subtract(origin);
        double lengthSquared=direction.lengthSqr();
        double carry=lengthSquared<1e-12?0:Math.clamp(
                lead.getCenter().subtract(origin).dot(direction)/lengthSquared,0.,1.);
        lead=carry==0?current:blend(current,target,current,carry,0);
        goal=target;
    }

    private void move(double step) {
        if (current==goal || step<=0) return;
        // Exact solution for two cascaded low-pass filters, independent of frame rate.
        double k=32*step, decay=Math.exp(-k);
        current=blend(goal,current,lead,decay,k*decay);
        lead=blend(goal,lead,lead,decay,0);
        if (distance(current,goal)<.001 && distance(lead,goal)<.001) current=lead=goal;
    }
    float opacity() {
        double t=visibility;
        return (float)(t*t*(3-2*t));
    }
    private static double distance(AABB a,AABB b) {
        return Math.abs(a.minX-b.minX)+Math.abs(a.minY-b.minY)+Math.abs(a.minZ-b.minZ)
                +Math.abs(a.maxX-b.maxX)+Math.abs(a.maxY-b.maxY)+Math.abs(a.maxZ-b.maxZ);
    }
    private static boolean far(AABB a,AABB b) {
        return Math.abs(a.minX-b.minX)>7 || Math.abs(a.minY-b.minY)>7 || Math.abs(a.minZ-b.minZ)>7;
    }
    private static AABB blend(AABB g,AABB a,AABB b,double x,double y) {
        return new AABB(
                g.minX+(a.minX-g.minX)*x+(b.minX-g.minX)*y,
                g.minY+(a.minY-g.minY)*x+(b.minY-g.minY)*y,
                g.minZ+(a.minZ-g.minZ)*x+(b.minZ-g.minZ)*y,
                g.maxX+(a.maxX-g.maxX)*x+(b.maxX-g.maxX)*y,
                g.maxY+(a.maxY-g.maxY)*x+(b.maxY-g.maxY)*y,
                g.maxZ+(a.maxZ-g.maxZ)*x+(b.maxZ-g.maxZ)*y);
    }
}
