package nova.visuals;

/** Run with -ea. Uses a synthetic clock to avoid a real-time minute wait. */
public final class EnemyTrackerTest {
    private static final long MS=1_000_000L;
    public static void main(String[] args) {
        var tracker=new EnemyTracker.Motion();
        tracker.advance(0,true,false);
        tracker.advance(100*MS,true,false);
        double partial=tracker.opacity();
        assert partial>0 && partial<1 && tracker.targetAmount()==0;
        tracker.advance(110*MS,false,false);
        assert tracker.opacity()==partial;
        tracker.advance(135*MS,false,false);
        assert tracker.opacity()<partial && tracker.opacity()>0;
        tracker.advance(145*MS,true,false);
        tracker.advance(400*MS,true,false);
        assert tracker.opacity()==1;

        tracker.hit(500*MS);
        tracker.advance(500*MS,true,true);
        tracker.advance(600*MS,true,true);
        assert tracker.targetAmount()>0 && tracker.targetAmount()<1;
        tracker.advance(800*MS,true,true);
        assert tracker.targetAmount()==1 && tracker.pinned(60_499*MS);
        tracker.hit(60_499*MS);
        long deadline=120_499*MS;
        assert tracker.pinned(60_500*MS) && tracker.pinned(deadline-1);
        assert !tracker.pinned(deadline);
        tracker.advance(deadline,false,false);
        assert tracker.opacity()==1 && tracker.targetAmount()==1;
        tracker.advance(deadline+90*MS,false,false);
        assert tracker.opacity()>0 && tracker.opacity()<1;
        assert tracker.targetAmount()>0 && tracker.targetAmount()<1;
        tracker.advance(deadline+250*MS,false,false);
        assert tracker.opacity()==0 && tracker.targetAmount()==0;
        tracker.hit(deadline+300*MS);
        tracker.clear();
        assert !tracker.pinned(deadline+301*MS);
        System.out.println("Enemy tracker hover, pin refresh, expiry, fades and reset passed.");
    }
}
