package nova.visuals;

/** A reversible reveal driven by the render clock, independent of Minecraft ticks. */
final class ThemeTransition {
    static final long DURATION_NS=550_000_000L;
    final boolean startedLight;
    private final long born=System.nanoTime();
    private long last;
    private double progress;

    ThemeTransition(boolean light) { startedLight=light; }

    boolean advance(boolean toLight,long now) {
        double step = last==0 ? 0 : (now-last)/(double)DURATION_NS;
        last=now;
        boolean forward=toLight!=startedLight;
        progress=Math.clamp(progress+(forward?step:-step),0.0,1.0);
        return progress!=(forward?1:0);
    }

    /** The first frame has asked for the pictures of both themes, and the circle waits for them, but never for long. */
    boolean waits(long now) { return last!=0 && progress==0 && now-born<400_000_000L; }
    void hold(long now) { last=now; }
    long born() { return born; }
    boolean begun() { return progress>0; }
    double icon() { return startedLight ? 1-progress : progress; }

    double radius() {
        return (Math.hypot(Menu.THEME_X,Menu.HEIGHT-Menu.THEME_Y)+1)*radiusFraction(progress);
    }

    static double radiusFraction(double t) {
        // cubic-bezier(0.25, 0.03, 0.11, 0.91). Solve x(u) = elapsed time.
        if (t<=0 || t>=1) return Math.clamp(t,0.0,1.0);
        double low=0, high=1;
        for (int i=0;i<32;i++) {
            double u=(low+high)*0.5;
            if (bezier(u,0.25,0.11)<t) low=u;
            else high=u;
        }
        return bezier((low+high)*0.5,0.03,0.91);
    }

    /** When the circle has come that far, in seconds. */
    static double time(double fraction) {
        double low=0,high=1;
        for (int i=0;i<24;i++) {
            double u=(low+high)*.5;
            if (bezier(u,.03,.91)<fraction) low=u;
            else high=u;
        }
        return bezier((low+high)*.5,.25,.11)*DURATION_NS*1e-9;
    }

    private static double bezier(double u,double a,double b) {
        double v=1-u;
        return 3*v*v*u*a+3*v*u*u*b+u*u*u;
    }
}
