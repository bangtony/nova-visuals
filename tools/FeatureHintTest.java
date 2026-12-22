package nova.visuals;

import java.awt.image.BufferedImage;

/** Targeted hover timing and placement checks. Run with -ea. */
public final class FeatureHintTest {
    private static final long MS=1_000_000L;

    private static void follow(int page,int rowY,BufferedImage image) {
        var hint=new FeatureHint();
        var row=Menu.featureAt(page,700,rowY);
        assert row!=null && row==Menu.featureAt(page,2010,rowY);
        hint.advance(row,700,rowY,0);
        hint.advance(row,850,rowY+10,1499*MS);
        assert hint.row()==null && hint.opacity()==0;
        hint.advance(row,900,rowY,1550*MS);
        assert hint.row()==row && hint.opacity()>0 && hint.opacity()<1;
        hint.advance(row,900,rowY,1700*MS);
        assert hint.opacity()==1;
        double left=hint.left(),top=hint.top(200);
        hint.advance(row,1100,rowY+10,1800*MS);
        assert hint.left()==left+200 && hint.top(200)==top+10;
        for (boolean light:new boolean[]{false,true}) {
            int h=FeatureHint.paint(image,row,Appearance.DEFAULT.withLight(light));
            assert h<=FeatureHint.MAX_HEIGHT;
            hint.advance(row,2074,rowY+40,1900*MS);
            assert hint.left()>=0 && hint.left()+FeatureHint.WIDTH<=Menu.WIDTH;
            assert hint.top(h)>0 && hint.top(h)+h<=Menu.HEIGHT;
        }
        left=hint.left();
        hint.advance(null,0,0,2000*MS);
        hint.advance(null,0,0,2075*MS);
        assert hint.opacity()>0 && hint.opacity()<1 && hint.left()==left;
        hint.advance(null,0,0,2160*MS);
        assert hint.opacity()==0 && hint.row()==null;
    }

    public static void main(String[] args) {
        var image=new BufferedImage(FeatureHint.WIDTH*3/2,FeatureHint.MAX_HEIGHT*3/2,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<Menu.WORLD_COUNT;i++) follow(Menu.VISUALS,Menu.ROW_TOP+i*Menu.ROW_H+Menu.ROW_H/2,image);
        for(int y:new int[]{340,530,845}) follow(Menu.SETTINGS,y,image);
        assert Menu.featureAt(Menu.VISUALS,800,206)==null;
        assert Menu.featureAt(Menu.SETTINGS,850,710)==null;
        assert Menu.featureAt(Menu.SETTINGS,2075,820)==null;

        var hint=new FeatureHint();
        var first=Menu.featureAt(Menu.VISUALS,800,310);
        var second=Menu.featureAt(Menu.VISUALS,800,440);
        hint.advance(first,800,310,0);
        hint.advance(second,800,440,1490*MS);
        hint.advance(second,810,440,1800*MS);
        assert hint.row()==null;
        hint.advance(second,815,440,3300*MS);
        assert hint.row()==second;
        hint.advance(first,800,310,3400*MS);
        hint.advance(null,100,310,3500*MS);
        hint.advance(null,100,310,3560*MS);
        assert hint.row()==null;
        System.out.println("All ten hover descriptions passed timing, placement and fade checks.");
    }
}
