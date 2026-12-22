package nova.visuals;

/** Run with -ea against the built mod. Exercises only the tab entrance. */
public final class PageEntryTest implements PageMotion.Painter {
    private final PageMotion motion=new PageMotion();
    private final Navigation nav=new Navigation(Menu.VISUALS);
    private int edge;
    private double alpha;
    private int controls,page;

    @Override public void slice(PageMotion.Surface surface,int src,int h,double x,double y,double scale,double a) {
        assert src>=0 && h>0 && src+h<=surface.height;
        assert a>=0 && a<=1;
        if (surface==PageMotion.Surface.PAGE && src>=340 && src<Menu.ROW_OFFSET+Menu.ROW_TOP-8) {
            assert y==340 && scale==1;
            edge=(int)y+h-15;
            alpha=a;
        }
        if (surface==PageMotion.Surface.PAGE && src>=Menu.ROW_OFFSET+Menu.ROW_TOP && a>0) {
            int padding=(h-50)/2;
            assert y+h-padding<=edge : "label outside unfolding card at "+y+" h="+h+" edge="+edge;
        }
        if (surface==PageMotion.Surface.SWITCHES || surface==PageMotion.Surface.CONTROLS) {
            int rowH=surface==PageMotion.Surface.SWITCHES?Menu.ROW_H:Menu.CONTROLS_H/2;
            assert scale==1 && y==Menu.ROW_TOP+src;
            if (a>0) {
                assert y+h-35<=edge : "control outside unfolding card";
                controls+=h/rowH;
            }
        }
    }

    private void frame(int page,double ms,boolean opening) {
        this.page=page;
        controls=0;
        motion.paint(this,page,ms,1,opening,nav,null);
    }

    private void enter(int page,boolean opening,int fps) {
        int prev=0;
        double opacity=0;
        int end=PageMotion.duration(page,opening);
        for (double ms=0;ms<end;ms+=1000.0/fps) {
            frame(page,ms,opening);
            assert edge>=prev && alpha>=opacity;
            prev=edge;
            opacity=alpha;
        }
        frame(page,end,opening);
        assert alpha==1 && edge==Menu.cardBottom(page);
        assert controls==(page==Menu.VISUALS?Menu.WORLD_COUNT:2);
    }

    private void interrupt(int page,int next,int ms) {
        frame(page,ms,false);
        double opacity=alpha;
        int before=edge;
        motion.retarget(page,next);
        frame(next,0,false);
        assert edge==before && alpha==opacity;
        assert controls==0;
    }

    public static void main(String[] args) {
        for (int fps:new int[]{30,60,144,240}) {
            new PageEntryTest().enter(Menu.VISUALS,true,fps);
            new PageEntryTest().enter(Menu.SETTINGS,false,fps);
        }
        for (int ms=0;ms<550;ms++) {
            var test=new PageEntryTest();
            test.interrupt(Menu.VISUALS,Menu.SETTINGS,ms);
            test.interrupt(Menu.SETTINGS,Menu.VISUALS,ms/2);
            test.frame(Menu.VISUALS,600,false);
            assert test.edge==Menu.WORLD_BOTTOM && test.controls==Menu.WORLD_COUNT;
        }
        System.out.println("Tab entrance and interrupted transitions passed");
    }
}
