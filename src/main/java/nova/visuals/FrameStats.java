package nova.visuals;

/** Measurements and the two independently animated readouts in the sidebar. */
final class FrameStats {
    static final String[] GLYPHS={"0","1","2","3","4","5","6","7","8","9",".","—","ms","FPS","GPU"};
    static final int WIDTH=72, ROW=52, HEIGHT=GLYPHS.length*ROW, CENTER=1348;
    private static final int SIDEBAR_WIDTH=530, READING_GAP=80;
    private static final long INTERVAL=500_000_000L;
    private long since, changedAt, gpuNanos;
    private int frames, samples;
    private int completedQueries=-1; // First beginProfile has no completed frame in this menu.
    private double progress=1;
    private int fps, oldFps, gpu=-1, oldGpu=-1;
    private final Reading rate=new Reading(false), time=new Reading(true);
    private long revision;
    long revision() { return revision; }
    int fps() { return fps; }
    /** Hundredths of a millisecond, or -1. */
    int gpu() { return gpu; }

    void gpuSample(long nanos) {
        // Vanilla returns the mean of the last three completed timestamp pairs.
        // Skip the initial stale readings and then take non-overlapping groups.
        if (++completedQueries<3) return;
        completedQueries=0;
        if (nanos<=0) return;
        gpuNanos+=nanos;
        samples++;
    }

    void frame(long now,int initialFps) {
        if (since==0) {
            since=now;
            fps=oldFps=initialFps;
        } else frames++;
        long elapsed=now-since;
        if (elapsed>=INTERVAL) {
            oldFps=fps;
            oldGpu=gpu;
            fps=(int)Math.round(frames*1e9/elapsed);
            // Hundredths of a millisecond. No estimate from FPS if timestamps are unavailable.
            gpu=samples==0?-1:(int)Math.round(gpuNanos/(samples*10000.0));
            since=now;
            frames=samples=0;
            gpuNanos=0;
            if (fps!=oldFps || gpu!=oldGpu) changedAt=now;
        }
        double t=Math.clamp((now-changedAt)/260_000_000.0,0.0,1.0);
        double next=t*t*(3-2*t);
        if (revision!=0 && progress==next && elapsed<INTERVAL) return;
        if (progress==1 && next==1 && revision!=0 && fps==oldFps && gpu==oldGpu) return;
        progress=next;
        revision++;
        rate.update(oldFps,fps,progress);
        time.update(oldGpu,gpu,progress);
    }

    // Home has the same numbers on a card, so there the readings leave the sidebar one after the other.
    private static final double COME=.34,LEAVE=.24,STEP=.28;
    private double shown=-1;
    private long moved;
    void show(boolean wanted,long now) {
        double dt=Math.clamp((now-moved)*1e-9,0,.05);
        moved=now;
        shown=shown<0?wanted?1:0:Math.clamp(shown+(wanted?dt/COME:-dt/LEAVE),0,1);
    }
    /** Nothing moves and both readings are there. */
    boolean settled() { return shown==1; }

    void draw(PageMotion.Painter out,double x,double y,double zoom,double opacity) {
        if (shown==0) return;
        double cy=y+CENTER*zoom;
        double left=x+(SIDEBAR_WIDTH-rate.width-READING_GAP-time.width)*zoom/2;
        draw(rate,0,out,left,cy,zoom,opacity);
        draw(time,STEP,out,left+(rate.width+READING_GAP)*zoom,cy,zoom,opacity);
    }
    private void draw(Reading reading,double delay,PageMotion.Painter out,double left,double cy,double zoom,double opacity) {
        double t=Math.clamp((shown-delay)/(1-STEP),0,1),come=t*t*(3-2*t);
        if (come==0) return;
        double size=zoom*(.90+.10*come);
        reading.draw(out,left+reading.width*(zoom-size)/2,cy+22*zoom*(1-come),size,opacity*come);
    }

    // Each glyph is cached once. Fixed digit positions keep the decimal point steady.
    private static final class Reading {
        private final boolean millis;
        private final int labelWidth;
        private int shown=Integer.MIN_VALUE;
        private String digits;
        private double scale;
        private int width;

        Reading(boolean millis) {
            this.millis=millis;
            labelWidth=millis?55:45;
        }

        void update(int old,int value,double p) {
            boolean counting=old>=0 && value>=0;
            scale=counting?1+Integer.compare(value,old)*.07*4*p*(1-p):1;
            int next=counting?(int)Math.round(old+(value-old)*p):value;
            if (next==shown) return;
            shown=next;
            if (next<0 || (!millis && next==0)) digits="—";
            else if (!millis) digits=Integer.toString(next);
            else if (next<10000) digits=(next/100)+"."+(next/10%10)+(next%10);
            else digits=Long.toString(Math.round(next/100.0));
            width=labelWidth+16+(millis?8+36:0);
            for (int i=0;i<digits.length();i++) width+=advance(digits.charAt(i));
        }

        private static int advance(char c) {
            return switch(c) { case '.' -> 9; case '—' -> 31; default -> 21; };
        }

        private static void glyph(PageMotion.Painter out,int row,double x,double y,double factor,double opacity) {
            out.slice(PageMotion.Surface.STATS,row*ROW,ROW,x-WIDTH*factor/2,y-ROW*factor/2,factor,opacity);
        }

        void draw(PageMotion.Painter out,double left,double cy,double zoom,double opacity) {
            glyph(out,millis?14:13,left+labelWidth*zoom/2,cy,zoom,opacity);
            left+=(labelWidth+16)*zoom;
            for (int i=0;i<digits.length();i++) {
                char c=digits.charAt(i);
                int row=switch(c) { case '.' -> 10; case '—' -> 11; default -> c-'0'; };
                int advance=advance(c);
                glyph(out,row,left+advance*zoom/2,cy,zoom*scale,opacity);
                left+=advance*zoom;
            }
            if (millis) glyph(out,12,left+(8+18)*zoom,cy,zoom,opacity);
        }
    }
}
