package nova.visuals;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Only the selection mask is exercised here. No other menu surfaces are drawn. */
public final class NavigationMaskTest {
    private static BufferedImage image() {
        return new BufferedImage(Navigation.MASK_W,Navigation.MASK_H,BufferedImage.TYPE_INT_ARGB);
    }

    public static void main(String[] args) throws Exception {
        for (boolean light:new boolean[]{false,true}) check(light);
    }

    private static void check(boolean light) throws Exception {
        int selectedInk=light?0xff292c45:0xffffffff;
        var frame=image();
        var art=new Menu.NavigationArt(frame,Appearance.DEFAULT.withLight(light));
        var home=image();
        var player=image();
        art.paint(home,new Navigation(Menu.HOME));
        art.paint(player,new Navigation(Menu.PLAYER));
        var nav=new Navigation(Menu.HOME);
        nav.select(Menu.PLAYER);
        int split=0;
        for (int ms=0;ms<=550;ms+=2) {
            nav.advance(ms*1_000_000L);
            art.paint(frame,nav);
            var mask=nav.outline();
            boolean selected=false,idle=false;
            // Resolve every interior letter pixel on the departing and arriving rows.
            for (int y=30;y<158;y++) {
                if (Math.abs(y+.5-mask.getMinY())<1 || Math.abs(y+.5-mask.getMaxY())<1) continue;
                for (int x=98;x<270;x++) {
                    boolean first=y<94;
                    int active=(first?home:player).getRGB(x,y);
                    if (active!=selectedInk) continue;
                    int inactive=(first?player:home).getRGB(x,y);
                    boolean covered=mask.contains(x+.5,y+.5);
                    assert frame.getRGB(x,y)==(covered?active:inactive) : "Mask mismatch at "+ms+" ms, "+x+","+y;
                    if (!first) {
                        selected|=covered;
                        idle|=!covered;
                    }
                }
            }
            if (selected && idle) {
                split++;
                if (split==6) ImageIO.write(frame,"png",new File("build/mask-partial-"+light+".png"));
            }
        }
        assert split>0 : "No split glyph";
        // A tab passed on the way to another destination must light up as well.
        nav.select(Menu.SETTINGS);
        boolean passed=false;
        for (int ms=0;ms<=550;ms+=5) {
            nav.advance(1_000_000_000L+ms*1_000_000L);
            art.paint(frame,nav);
            for(int y=200;y<225;y++) for(int x=100;x<235;x++) {
                if (frame.getRGB(x,y)==selectedInk) {
                    assert nav.outline().contains(x+.5,y+.5);
                    passed=true;
                }
            }
        }
        assert passed;
        System.out.println("Navigation mask passed, light="+light+", split frames="+split);
    }
}
