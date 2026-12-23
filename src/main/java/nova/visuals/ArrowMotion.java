package nova.visuals;

/** Clockwise screen bearing from the top of the crosshair. */
final class ArrowMotion {
    private double lead,angle,visibility;
    private boolean initialized;

    record Tilt(double heading,double bank,double pitch) {}

    // Positive elevation means the other player is higher. Lift the tip
    // toward the viewer and cant side arrows upward, reversing both below.
    static Tilt tilt(double angle,double range,double elevation) {
        double near=1/(1+range*range/30.25);
        double height=Math.tanh(3.0*elevation);
        double pitch=(.09+.71*near)*(1-Math.abs(height))-(.69+.15*near)*height;
        double bank=.08*Math.sin(angle)+.23*near;
        double heading=angle-.52*Math.sin(angle)*height;
        return new Tilt(heading,bank,pitch);
    }

    static double bearing(double dx,double dz,double yawDegrees) {
        // Minecraft faces +Z at yaw 0, with -X to the right.
        return Math.IEEEremainder(Math.atan2(-dx,dz)-Math.toRadians(yawDegrees),Math.TAU);
    }

    double follow(double target,double seconds,int speed) {
        if (!initialized) {
            initialized=true;
            return lead=angle=target;
        }
        // Same two-stage damping as OutlineMotion, on the shortest circular arc.
        double goal=angle+Math.IEEEremainder(target-angle,Math.TAU);
        double k=32*seconds*speed/100, decay=Math.exp(-k);
        double next=goal+((angle-goal)+k*(lead-goal))*decay;
        angle=Math.IEEEremainder(next,Math.TAU);
        lead=goal+(lead-goal)*decay+(angle-next);
        return angle;
    }
    // Fade inside the selected interval, so even a one-block band has a solid centre.
    static double distanceAlpha(double distance,int near,int far) {
        double margin=Math.min(near==0?Double.POSITIVE_INFINITY:distance-near,
                far==ArrowPanel.Param.FAR.max?Double.POSITIVE_INFINITY:far-distance);
        double width=Math.min(2,Math.min(.1*far,.25*(far-near)));
        double t=Math.clamp(margin/width,0,1);
        return t*t*(3-2*t);
    }

    double fade(boolean present,double seconds) {
        visibility=Math.clamp(visibility+seconds/(present?.17:-.23),0.,1.);
        return visibility*visibility*(3-2*visibility);
    }
}
