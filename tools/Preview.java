package nova.visuals;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class Preview {
    private static void testMotion() {
        Toggle t = new Toggle(false);
        assert !t.advance(0.01,false);
        t.flip();
        t.advance(1.0/60,true);
        assert Math.abs(t.position()-175.0/3600)<1e-10;
        assert Math.abs(t.color()-(1-Math.exp(-14.0/60)))<1e-10;
        assert Math.abs(t.pulse()-0.965)<1e-10;
        t.flip();
        assert !t.isOn() && t.pulse()==0;
        for (int i=0;i<150;i++) t.advance(1.0/60,false);
        assert t.position()==0 && t.color()==0;
        for (int fps : new int[]{30,60,144,240}) {
            t.flip();
            boolean overshoot = false;
            for (int i=0;i<fps*2;i++) {
                double previous = t.color();
                t.advance(1.0/fps,false);
                assert t.color()>=previous && t.color()<=1;
                overshoot |= t.position()>1;
            }
            assert overshoot && t.position()==1 && !t.advance(1.0/fps,false);
            t.flip();
            for (int i=0;i<fps*2;i++) t.advance(1.0/fps,false);
            assert t.position()==0 && t.color()==0;
        }
        for (int i=0;i<Menu.WORLD_COUNT;i++) assert Menu.worldRow(Menu.switchX(i),Menu.cellY(i)+Menu.SWITCH_Y)==i;
        assert Menu.worldRow(2010,Menu.WORLD_BOTTOM)==-1;
    }

    public static void main(String[] args) throws Exception {
        testMotion();
        for (boolean light : new boolean[]{false,true}) {
            var logo = new BufferedImage(512,288,BufferedImage.TYPE_INT_ARGB);
            var g = logo.createGraphics();
            NovaMark.draw(g,256,144,512,light);
            g.dispose();
            assert logo.getRGB(0,0)==0 && logo.getRGB(232,86)==0;
            assert (logo.getRGB(232,16)>>>24)==255;
            ImageIO.write(logo,"png",new File("build/nova-mark-"+(light?"light":"dark")+".png"));
        }
        assert Menu.linkAt(168,670)==Menu.SETTINGS;
        for (int i=0;i<=30;i++) {
            double x=Menu.SLIDER_X+i*Menu.SLIDER_W/30.;
            assert Menu.sizeAt(x)==70+i;
            assert Menu.controlAt(Menu.SETTINGS,x,Menu.SLIDER_Y)==Menu.SIZE_CONTROL;
        }
        assert Menu.controlAt(Menu.SETTINGS,Menu.SLIDER_X-42,Menu.SLIDER_Y)==Menu.SMALLER;
        assert Menu.controlAt(Menu.SETTINGS,Menu.SLIDER_X+Menu.SLIDER_W+42,Menu.SLIDER_Y)==Menu.LARGER;
        assert Menu.controlAt(Menu.SETTINGS,Menu.actionX(1)+100,Menu.SLIDER_Y)==Menu.PALETTE;
        var picker=new ColorPicker();
        picker.show(0x112233);
        picker.progress=1;
        picker.focus(0);
        picker.type("#ff8822",true);
        assert picker.rgb==0xff8822;
        picker.focus(2);
        picker.type("83",false);
        assert picker.rgb==0xff5322;
        picker.focus(-1);
        picker.drag=ColorPicker.HUE;
        picker.dragTo(picker.left()+ColorPicker.W/2,picker.top()+ColorPicker.HUE_Y);
        picker.drag=ColorPicker.SV;
        picker.dragTo(picker.left()+ColorPicker.W-ColorPicker.PAD,picker.top()+ColorPicker.SV_Y);
        assert picker.rgb==0x00ffff;
        for (boolean light : new boolean[]{false,true}) {
            var img=new BufferedImage(1290,840,BufferedImage.TYPE_INT_ARGB);
            var panel=new BufferedImage((int)(ColorPicker.W*.6),(int)(ColorPicker.H*.6),BufferedImage.TYPE_INT_ARGB);
            var appearance=Appearance.DEFAULT.withLight(light);
            picker.setRgb(appearance.accent());
            Menu.paint(img,Menu.SETTINGS,Menu.PALETTE_OPEN,appearance);
            Menu.paintPicker(panel,picker,appearance);
            var g=img.createGraphics();
            g.drawImage(panel,(int)(picker.left()*.6),(int)(picker.top()*.6),null);
            g.dispose();
            ImageIO.write(img,"png",new File("build/picker-"+light+".png"));
        }
        assert Menu.controlAt(Menu.SETTINGS,1970,720)==-1;
        for (int page : new int[]{Menu.HOME,Menu.PLAYER,Menu.VISUALS,Menu.SETTINGS}) {
            assert Menu.controlAt(page,2068,65)==Menu.THEME_BUTTON;
            for (int ms=0;ms<=700;ms+=5) {
                PageMotion.draw((surface,srcY,height,x,y,scale,alpha) -> {
                    assert srcY>=0 && srcY+height<=surface.height;
                    assert scale>0 && alpha>=0 && alpha<=1;
                },page,ms,1,true,new Navigation(page));
            }
        }
        var style=Appearance.DEFAULT.withSize(80).withLight(true).withAccent(Appearance.COLORS[3]);
        var file = java.nio.file.Path.of("build/test-appearance.properties");
        style.save(file);
        assert Appearance.load(file).equals(style);
        var preview = new BufferedImage(1075,700,BufferedImage.TYPE_INT_ARGB);
        Menu.paint(preview,Menu.SETTINGS,-1,Appearance.DEFAULT);
        ImageIO.write(preview,"png",new File("build/dark.png"));
        var transition = new ThemePreview(preview,Appearance.DEFAULT,Menu.SETTINGS,Menu.toggles());
        assert ThemeTransition.radiusFraction(0)==0 && ThemeTransition.radiusFraction(1)==1;
        var nav=new Navigation(Menu.HOME);
        nav.select(Menu.VISUALS);
        nav.advance(0);
        nav.advance(143_000_000L);
        assert Math.abs(nav.y-(295+160*0.4775))<1e-6;
        double atClick=nav.y;
        var outline=nav.outline();
        assert outline.getBounds2D().getHeight()>150;
        nav.select(Menu.SETTINGS);
        nav.advance(150_000_000L);
        assert nav.y==atClick;
        assert nav.outline().getBounds2D().equals(outline.getBounds2D());
        nav.advance(700_000_000L);
        assert nav.y==630 && nav.sub==0 && !nav.moving();
        for(int source:new int[]{0,1,2,4}) for(int target:new int[]{0,1,2,4}) {
            var motion=new Navigation(source);
            motion.select(target);
            for(int ms=0;ms<=550;ms++) {
                motion.advance(ms*1_000_000L);
                var path=motion.outline();
                var bounds=path.getBounds2D();
                assert bounds.getWidth()==Navigation.W && bounds.getHeight()>=75-1e-8;
                assert path.getArcWidth()==40 && path.getArcHeight()==40;
                assert path.contains(bounds.getMinX()+21,bounds.getMinY()+.01,
                        bounds.getWidth()-42,bounds.getHeight()-.02);
                double body=Navigation.PAD+motion.y-Menu.linkBounds(Menu.HOME).y;
                assert path.contains(Navigation.PAD+.1,body+21,Navigation.W-.2,33);
                assert bounds.getMinX()>=0 && bounds.getMaxX()<=Navigation.MASK_W;
                assert bounds.getMinY()>=0 && bounds.getMaxY()<=Navigation.MASK_H;
            }
            assert !motion.moving() && motion.y==Menu.linkBounds(target).y;
        }
        assert Math.abs(ThemeTransition.radiusFraction(0.26)-0.4775)<1e-8;
        for (int i=1;i<=1000;i++)
            assert ThemeTransition.radiusFraction(i/1000.0)>ThemeTransition.radiusFraction((i-1)/1000.0);
        transition.paint(preview,0.26);
        assert preview.getRGB(100,550)==0xff0e0e0e;
        assert preview.getRGB(918,205)==0xffffffff;
        transition.paint(preview,1);
        assert preview.getRGB(15,685)==0xfffafafd;
        var reverse = new ThemePreview(preview,style,Menu.SETTINGS,Menu.toggles());
        reverse.paint(preview,0.26);
        assert preview.getRGB(100,550)==0xfffafafd;
        assert preview.getRGB(918,205)==0xff0b0b0b;
        reverse.paint(preview,1);
        assert preview.getRGB(15,685)==0xff0e0e0e;
        Menu.paint(preview,Menu.SETTINGS,-1,style);
        assert (preview.getRGB(500,380)&255) <= 235;
        assert (preview.getRGB(500,200)&255) == 255;
        ImageIO.write(preview,"png",new File("build/light.png"));
        assert Menu.linkAt(100,320)==Menu.HOME;
        assert Menu.linkAt(130,398)==Menu.PLAYER;
        assert Menu.linkAt(86,488)==Menu.VISUALS;
        assert Menu.pageFor(Menu.linkAt(167,560))==Menu.VISUALS;
        assert Menu.linkAt(2012,310)==-1;
        for (int page=0;page<3;page++) {
            for (int w : new int[]{1075,2150}) {
                var img = new BufferedImage(w,w*Menu.HEIGHT/Menu.WIDTH,BufferedImage.TYPE_INT_ARGB);
                Menu.paint(img,page,-1,Appearance.DEFAULT);
                assert img.getRGB(0,0)==0;
                if (page==Menu.VISUALS) {
                    var strip = new BufferedImage(Menu.STRIP_W,Menu.STRIP_H,BufferedImage.TYPE_INT_ARGB);
                    Menu.paintSwitches(strip,Menu.toggles(),Appearance.DEFAULT);
                    var g = img.createGraphics();
                    g.scale(w/(double)Menu.WIDTH,w/(double)Menu.WIDTH);
                    for (int i=0;i<Menu.WORLD_COUNT;i++) {
                        int x=Menu.switchX(i)-Menu.STRIP_W/2,y=Menu.cellY(i)+Menu.SWITCH_Y-Menu.ROW_H/2;
                        g.drawImage(strip,x,y,x+Menu.STRIP_W,y+Menu.ROW_H,0,i*Menu.ROW_H,Menu.STRIP_W,(i+1)*Menu.ROW_H,null);
                    }
                    g.dispose();
                }
                ImageIO.write(img,"png",new File("build/preview-"+page+"-"+w+".png"));
            }
        }
    }
}




