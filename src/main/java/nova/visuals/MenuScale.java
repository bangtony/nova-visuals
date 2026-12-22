package nova.visuals;

/** The window holds still while the pointer moves the preview. */
final class MenuScale {
    private static final int SHRINK_COLOR=0xff888e;
    private static final double COLOR_SECONDS=.038;
    private double window, preview, start;
    private int target;
    private double fade;
    private double redMix, redSpeed;
    private long last, since, duration, pressedAt;
    private boolean dragging;

    MenuScale(int size) { window=preview=target=size; }

    boolean dragging() { return dragging; }
    double value() { return window; }
    boolean moving() { return !dragging && window!=target; }
    double preview() { return preview; }
    double opacity() { return fade*fade*(3-2*fade); }
    double elapsed() { return (last-pressedAt)*1e-9; }
    private boolean shrinking() { return target<(dragging?window:start); }

    int frameColor(int accent) {
        if (redMix==0) return accent;
        if (redMix==1) return SHRINK_COLOR;
        int rgb=0;
        for (int shift=0;shift<=16;shift+=8) {
            int from=(accent>>shift)&255, to=(SHRINK_COLOR>>shift)&255;
            rgb|=(int)Math.round(from+(to-from)*redMix)<<shift;
        }
        return rgb;
    }

    private void advanceColor(double dt) {
        double goal=shrinking()?1:0;
        if (redMix==goal && redSpeed==0) return;
        // Critically damped step keeps both color and velocity continuous on reversal.
        double offset=redMix-goal;
        double decay=Math.exp(-dt/COLOR_SECONDS);
        double travel=(redSpeed+offset/COLOR_SECONDS)*dt;
        redMix=goal+(offset+travel)*decay;
        redSpeed=(redSpeed-travel/COLOR_SECONDS)*decay;
        if (Math.abs(redMix-goal)<.001 && Math.abs(redSpeed)<.03) {
            redMix=goal;
            redSpeed=0;
        }
    }

    void begin(double localX,long now) {
        // Freeze the last frame, even if a second drag interrupts the resize.
        last=now;
        dragging=true;
        target=Menu.sizeAt(localX);
        if (fade==0) {
            pressedAt=now;
            redMix=shrinking()?1:0;
            redSpeed=0;
        }
    }

    void drag(double localX,long now) {
        advance(now);
        target=Menu.sizeAt(localX);
    }

    int release(long now) {
        advance(now);
        dragging=false;
        animateWindow(now,300_000_000L);
        return target;
    }

    void aim(int size,long now) {
        advance(now);
        target=size;
        animateWindow(now,155_000_000L);
    }

    private void animateWindow(long now,long duration) {
        start=window;
        since=now;
        this.duration=duration;
    }

    void advance(long now) {
        double dt=(now-last)*1e-9;
        last=now;
        if (dt<=0 || (!dragging && fade==0 && window==target && preview==target)) return;
        fade=Math.clamp(fade+dt/(dragging?.18:-.27),0.0,1.0);
        if (fade>0) advanceColor(dt);
        double gap=(preview-target)*Math.exp(-dt/.032);
        preview=Math.abs(gap)<.003?target:target+gap;
        if (!dragging && window!=target) {
            double t=(now-since)/(double)duration;
            window=t>=1?target:start+(target-start)*ThemeTransition.radiusFraction(t);
        }
    }
}
