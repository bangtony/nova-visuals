package nova.visuals;

/** Check only the pointer-relative placement and edge transition. */
public class HintSideTest {
    public static void main(String[] args) {
        var hint=new FeatureHint();
        var row=Menu.featureAt(Menu.VISUALS,900,515);
        for(int x:new int[]{900,2074}) {
            hint.clear();
            hint.advance(row,x,515,0);
            hint.advance(row,x,515,1_700_000_000L);
            assert x==900?hint.left()>x:hint.left()+FeatureHint.WIDTH<x;
        }
        double start=hint.left();
        hint.advance(row,1974,515,1_800_000_000L);
        assert hint.left()==start-100;
        hint.advance(row,1450,515,1_900_000_000L);
        hint.advance(row,1450,515,2_200_000_000L);
        assert hint.left()+FeatureHint.WIDTH<1450;
        hint.advance(row,1400,515,2_300_000_000L);
        double prev=hint.left();
        for(int ms=1;ms<=260;ms++) {
            hint.advance(row,1400,515,2_300_000_000L+ms*1_000_000L);
            assert hint.left()>=prev && hint.left()-prev<5;
            prev=hint.left();
        }
        assert prev>1400;
        System.out.println("Initial side, tracking, hysteresis and smooth return passed.");
    }
}
