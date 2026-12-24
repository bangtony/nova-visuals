package nova.visuals;

import java.util.Arrays;

/** Run with -ea against the built mod. Exercises only the tab entrance. */
public final class PageEntryTest implements PageMotion.Painter {
    private final PageMotion motion=new PageMotion();
    private final Navigation nav=new Navigation(Menu.HUD);
    private final double[] top=new double[Menu.STRIP_H/Menu.ROW_H];
    private final double[] opacity=new double[top.length];
    private final int[] controls=new int[top.length];
    private int page,edge,faces;
    private double alpha;
    private boolean shortcut;

    private void control(int i,double y,double a,int bit) {
        assert i<Menu.rowCount(page) && opacity[i]>0;
        assert Math.abs(top[i]-y)<1e-6 && opacity[i]==a : "detached control "+i;
        assert (controls[i]&bit)==0;
        controls[i]|=bit;
    }

    @Override public void slice(PageMotion.Surface surface,int src,int h,double x,double y,double scale,double a) {
        assert src>=0 && h>0 && src+h<=surface.height : surface+" "+src+"+"+h;
        assert a>=0 && a<=1;
        switch (surface) {
            case PAGE -> {
                if (src>=Menu.ROW_OFFSET+Menu.ROW_TOP) {
                    faces++;
                    assert h%Menu.CELL_H==0 && scale==1;
                    for (int i=0;i<Menu.rowCount(page);i++) {
                        int dy=Menu.ROW_OFFSET+Menu.cellY(i)-src;
                        if (dy<0 || dy>=h) continue;
                        assert opacity[i]==0;
                        top[i]=y+dy;
                        opacity[i]=a;
                        assert top[i]>=Menu.cellY(i) && top[i]<=Menu.cellY(i)+10;
                        assert top[i]+Menu.CELL_H-12<=edge : "card outside panel "+i;
                    }
                } else if (y>=340) {
                    edge=(int)y+h-15;
                    alpha=a;
                }
            }
            case SWITCHES -> control(src/h,y-Menu.SWITCH_Y+h/2,a,1);
            case GEARS -> control(src/h,y-Menu.ACTION_Y+h/2,a,2);
            case CONTROLS, BLUR -> control(src/h+(surface==PageMotion.Surface.BLUR?2:0),y-Menu.ACTION_Y+h/2,a,1);
            case SHORTCUT -> shortcut=true;
            default -> {}
        }
    }

    private void frame(int page,double ms,boolean opening) {
        this.page=page;
        faces=edge=0;
        shortcut=false;
        Arrays.fill(controls,0);
        Arrays.fill(opacity,0);
        motion.paint(this,page,ms,1,opening,nav,null);
        for (int i=0;i<Menu.rowCount(page);i++) {
            assert controls[i]==(opacity[i]==0?0:page==Menu.SETTINGS?1:3) : "missing control "+i;
            if (i>0) assert opacity[i]<=opacity[i-1];
        }
    }

    private void enter(int page,boolean opening,int fps) {
        int end=PageMotion.duration(page,opening);
        assert end<=(opening?310:245);
        int last=Menu.rowCount(page)-1;
        var prev=opacity.clone();
        for (double ms=0;ms<end;ms+=1000.0/fps) {
            frame(page,ms,opening);
            for (int i=0;i<=last;i++) {
                assert opacity[i]>=prev[i];
                prev[i]=opacity[i];
            }
            if (PageMotion.clock(ms,opening)>80) assert opacity[last]>0;
        }
        frame(page,end,opening);
        assert alpha==1 && edge==Menu.cardBottom(page) && faces==1;
        for (int i=0;i<=last;i++) assert opacity[i]==1 && top[i]==Menu.cellY(i);
        if (page==Menu.SETTINGS) assert shortcut && motion.shortcutTop()==Menu.SHORTCUT_TOP;
    }

    private void interrupt(int page,int next,int ms) {
        frame(page,ms,false);
        double opacity=alpha;
        int before=edge;
        motion.retarget(page,next);
        frame(next,0,false);
        assert edge==before && alpha==opacity && faces==0;
        frame(next,PageMotion.duration(next,false),false);
        assert edge==Menu.cardBottom(next) && faces==1;
    }

    public static void main(String[] args) {
        if (!PageEntryTest.class.desiredAssertionStatus()) throw new AssertionError("Run with -ea");
        for (int page:new int[]{Menu.HUD,Menu.HELPER,Menu.VISUALS,Menu.FIRST_PERSON,Menu.PLAYERS,Menu.COMBAT,Menu.SETTINGS}) {
            for (int fps:new int[]{30,60,144,240,1000}) {
                new PageEntryTest().enter(page,true,fps);
                new PageEntryTest().enter(page,false,fps);
            }
            System.out.printf("page %d: %d cells, %d ms%n",page,Menu.rowCount(page),PageMotion.duration(page,false));
        }
        for (int ms=0;ms<250;ms++) {
            new PageEntryTest().interrupt(Menu.HUD,Menu.HELPER,ms);
            new PageEntryTest().interrupt(Menu.HELPER,Menu.VISUALS,ms);
        }
        System.out.println("Tab entrance and interrupted transitions passed");
    }
}
