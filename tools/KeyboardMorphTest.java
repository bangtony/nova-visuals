package nova.visuals;

import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import static org.lwjgl.sdl.SDLScancode.*;

/** Run headless with -ea against the mod JAR and lwjgl-sdl. */
public final class KeyboardMorphTest {
    private static RoundRectangle2D button(List<Integer> keys) {
        var bounds=new RoundRectangle2D.Double();
        var image=new BufferedImage(Menu.LAYER_W,Menu.SHORTCUT_H,BufferedImage.TYPE_INT_ARGB);
        Menu.paintShortcut(image,Appearance.DEFAULT,keys,true,bounds);
        return bounds;
    }

    private static void near(double actual,double expected) {
        assert Math.abs(actual-expected)<1e-6 : actual+" != "+expected;
    }

    private record Frame(double x,double y,double w,double h) {
        static Frame read(ShortcutDialog d) {
            return new Frame(d.frameX(),d.frameY(),d.frameWidth(),d.frameHeight());
        }
        static Frame at(RoundRectangle2D button,double top) {
            return new Frame(button.getX()-2,top+button.getY()-2,button.getWidth()+4,button.getHeight()+4);
        }
        void check(ShortcutDialog d,double t,Frame target) {
            near(d.frameX(),x+(target.x-x)*t);
            near(d.frameY(),y+(target.y-y)*t);
            near(d.frameWidth(),w+(target.w-w)*t);
            near(d.frameHeight(),h+(target.h-h)*t);
        }
    }

    private static void transition(List<Integer> keys,RoundRectangle2D source,RoundRectangle2D dest,int steps) {
        var d=new ShortcutDialog();
        d.show(keys);
        double top=Menu.SHORTCUT_TOP+12.5;
        d.anchor(source,top);
        var start=Frame.at(source,top);
        var full=new Frame((Menu.WIDTH-ShortcutDialog.W)/2.0,(Menu.HEIGHT-ShortcutDialog.H)/2.0,
                ShortcutDialog.W,ShortcutDialog.H);
        for(int i=0;i<=steps;i++) {
            d.advance(1+ThemeTransition.DURATION_NS*i/16,0,0);
            double t=ThemeTransition.radiusFraction(i/16.0);
            near(d.amount(),t);
            start.check(d,t,full);
        }

        // Save may change the width of the target button before the opening finishes.
        var closing=Frame.read(d);
        var end=Frame.at(dest,Menu.SHORTCUT_TOP);
        double initial=d.amount();
        d.hide();
        d.anchor(dest,Menu.SHORTCUT_TOP);
        closing.check(d,0,end);
        double previous=initial;
        long now=System.nanoTime();
        for(int i=0;i<=40;i++) {
            d.advance(now+i*10_000_000L,0,0);
            assert d.amount()>=0 && d.amount()<=previous;
            closing.check(d,1-d.amount()/initial,end);
            previous=d.amount();
        }
        assert !d.visible();
        near(d.amount(),0);
    }

    private static void wave(boolean extra,boolean interrupt) {
        var d=new ShortcutDialog();
        var keys=List.of(extra?SDL_SCANCODE_KP_5:SDL_SCANCODE_RSHIFT);
        d.show(keys);
        d.anchor(button(keys),Menu.SHORTCUT_TOP);
        var caps=new java.util.ArrayList<>(List.of(d.keys()));
        caps.addAll(List.of(ShortcutDialog.ACTIONS));
        double[] prev=new double[caps.size()];
        int last=interrupt?48:100;
        for (int i=0;i<=last;i++) {
            d.advance(1+ThemeTransition.DURATION_NS*i/100,0,0);
            for (int j=0;j<caps.size();j++) {
                var cap=caps.get(j);
                double a=d.arrival(cap);
                assert a>=prev[j] && a<=1;
                if (i==0 || i==100) near(a,i/100.0);
                if (i==40 && cap.code()==SDL_SCANCODE_ESCAPE) near(a,0);
                if (i==40 && cap.code()==keys.getFirst()) assert a>.25;
                prev[j]=a;
            }
        }
        d.physical(SDL_SCANCODE_ESCAPE,true);
        for (int j=0;j<caps.size();j++) near(d.arrival(caps.get(j)),prev[j]);
        long now=System.nanoTime();
        for(int i=0;i<=40;i++) {
            d.advance(now+i*10_000_000L,0,0);
            for (int j=0;j<caps.size();j++) {
                double a=d.arrival(caps.get(j));
                assert a>=0 && a<=prev[j]+1e-9;
                prev[j]=a;
            }
        }
        for(double a:prev) near(a,0);
        assert !d.visible();
    }

    public static void main(String[] args) {
        var single=List.of(SDL_SCANCODE_K);
        var chord=List.of(SDL_SCANCODE_LCTRL,SDL_SCANCODE_RSHIFT,SDL_SCANCODE_K);
        var small=button(single);
        var large=button(chord);
        assert large.getWidth()>small.getWidth();
        transition(single,small,large,6);
        transition(chord,large,small,16);
        wave(false,true);
        wave(true,false);
        System.out.println("Keyboard morph geometry, timing and key wave passed");
    }
}
