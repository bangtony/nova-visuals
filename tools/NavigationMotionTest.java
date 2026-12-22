package nova.visuals;

/** Check the visible edges, including switches made during an unfinished slide. */
public final class NavigationMotionTest {
    private static final double EPS=1e-7;
    private static final int[] PAGES={Menu.HOME,Menu.PLAYER,Menu.VISUALS,Menu.SETTINGS};

    public static void main(String[] args) {
        int count=0;
        for (int from:PAGES) for (int to:PAGES) {
            if (from==to) continue;
            for (long step:new long[]{1_000_000,6_944_444,16_666_667,33_333_333}) {
                check(new Navigation(from),to,0,step);
                count++;
            }
            for (int next:PAGES) if (next!=to) {
                for (int ms:new int[]{20,80,140,220,340,520}) {
                    var nav=new Navigation(from);
                    nav.select(to);
                    nav.advance(0);
                    nav.advance(ms*1_000_000L);
                    check(nav,next,ms*1_000_000L,1_000_000);
                    count++;
                }
            }
        }
        System.out.println("Navigation motion passed: "+count+" slides and redirects");
    }

    private static void check(Navigation nav,int page,long start,long step) {
        var previous=nav.outline();
        var target=new Navigation(page).outline();
        double peak=previous.getHeight();
        boolean shrinking=false;
        nav.select(page);
        nav.advance(start);
        assert nav.outline().equals(previous) : "Jump on click";
        long duration=ThemeTransition.DURATION_NS;
        for (long t=0;t<duration;) {
            t=Math.min(t+step,duration);
            nav.advance(start+t);
            var r=nav.outline();
            assert r.getX()==target.getX() && r.getWidth()==target.getWidth();
            assert r.getHeight()>=target.getHeight()-EPS;
            assert between(r.getMinY(),previous.getMinY(),target.getMinY()) : "Top reversed at "+t;
            assert between(r.getMaxY(),previous.getMaxY(),target.getMaxY()) : "Bottom reversed at "+t;
            if (r.getHeight()<previous.getHeight()-EPS) shrinking=true;
            assert !shrinking || r.getHeight()<=previous.getHeight()+EPS : "Second stretch at "+t;
            peak=Math.max(peak,r.getHeight());
            previous=r;
        }
        assert start!=0 || peak>target.getHeight()+1 : "Missing stretch";
        assert !nav.moving() && previous.equals(target);
    }

    private static boolean between(double value,double a,double b) {
        return value>=Math.min(a,b)-EPS && value<=Math.max(a,b)+EPS;
    }
}
