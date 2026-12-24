package nova.visuals;

import java.util.Arrays;

/** Pack arrow centres on concentric tracks. The actual bearing still controls the tip. */
final class ArrowLayout {
    static final class Position {
        double radius,shift;
        private int lane;
        private boolean placed;
    }

    private static final class Track {
        double[] angles=new double[16];
        int count;
        double radius,gap;

        void start(double r,double pitch) {
            radius=r;
            gap=2*Math.asin(pitch/(2*r));
            count=0;
        }

        void add(double angle) {
            if(count==angles.length) angles=Arrays.copyOf(angles,count*2);
            int i=count;
            while(i>0 && angles[i-1]>angle) {
                angles[i]=angles[i-1];
                i--;
            }
            angles[i]=angle;
            count++;
        }
    }

    // At minimum size even the shortest side of the screen fits fewer than 32 tracks.
    private final Track[] tracks=new Track[32];
    private int count;
    private double orbit,pitch,blend;
    private static double wrap(double angle) {
        if(angle>Math.PI) return angle-Math.TAU;
        if(angle< -Math.PI) return angle+Math.TAU;
        return angle;
    }

    void begin(double unit,double radius,double size,double dt) {
        orbit=radius;
        pitch=size*1.36;
        blend=1-Math.exp(-22*dt);
        count=0;
        track(orbit);
        // Leave the crosshair and the edge of the screen clear even at maximum arrow size.
        double inner=unit*.04+size*.67, outer=unit*.5-size*.67;
        for(int i=1; ;i++) {
            double out=orbit+i*pitch,in=orbit-i*pitch;
            if(out>outer && in<inner) break;
            if(out<=outer) track(out);
            if(in>=inner) track(in);
        }
    }

    private void track(double radius) {
        if(tracks[count]==null) tracks[count]=new Track();
        tracks[count++].start(radius,pitch);
    }

    void place(Position pos,double angle) {
        int best=0;
        double cost=Double.POSITIVE_INFINITY, shift=0, widest=0;
        for(int i=0;i<count;i++) {
            var row=tracks[i];
            double radial=.74*Math.abs(row.radius-orbit);
            if(radial>cost) break;
            // A small preference for the previous lane and side prevents flicker at ties.
            if(pos.placed && i!=pos.lane) radial+=pitch*.13;
            if(row.count==0) {
                if(radial<cost) { best=i; shift=0; }
                break;
            }
            double start=row.angles[row.count-1]-Math.TAU;
            for(int j=0;j<row.count;j++) {
                double end=row.angles[j];
                double half=(end-start)*.5;
                double mid=wrap(start+half-angle);
                start=end;
                if(half+1e-9<row.gap) {
                    // When every track is physically full, split the largest remaining gap.
                    if(cost==Double.POSITIVE_INFINITY && half*row.radius>widest) {
                        widest=half*row.radius;
                        best=i;
                        shift=mid;
                    }
                    continue;
                }
                // At the antipode of a gap both ends are equally close. Keep the same
                // end through the ±π seam rather than flipping the whole stack.
                if((Math.PI-Math.abs(mid))*orbit<pitch*.09 && (pos.shift<0)!=(mid<0))
                    mid-=Math.copySign(Math.TAU,mid);
                double delta=Math.copySign(Math.max(0,Math.abs(mid)-half+row.gap),mid);
                double score=radial+Math.abs(delta)*orbit;
                if(pos.placed && pos.shift*delta<0) score+=pitch*.18;
                if(score+pitch*1e-7<cost) {
                    cost=score;
                    shift=delta;
                    best=i;
                }
            }
        }
        var row=tracks[best];
        row.add(wrap(angle+shift));
        // New arrivals fade in at their own slot, never all at the same point.
        double step=pos.placed?blend:1;
        pos.radius+=(row.radius-pos.radius)*step;
        pos.shift=wrap(pos.shift+wrap(shift-pos.shift)*step);
        pos.placed=true;
        pos.lane=best;
    }
}
