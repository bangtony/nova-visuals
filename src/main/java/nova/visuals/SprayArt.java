package nova.visuals;

import java.awt.*;
import java.awt.geom.*;
import java.util.Random;

/** The same stencils in Studio, on the wheel and on the wall. Wire IDs are stable. */
final class SprayArt {
    static final String[] NAMES={"Nova","Crown","Pulse","Bolt","Ghost","Tag"};
    private static final int[] INK={0x35daff,0xffae19,0xff3077,0xb36bff,0x68ffd3,0xff6538};
    private static Path2D line(double... points) {
        var path=new Path2D.Double();
        path.moveTo(points[0],points[1]);
        for (int i=2;i<points.length;i+=2) path.lineTo(points[i],points[i+1]);
        return path;
    }
    private static void stroke(Graphics2D g,Shape path,int color,float width) {
        g.setColor(new Color(color,true));
        g.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(path);
    }
    static void paint(Graphics2D parent,int id,double x,double y,double size) {
        var g=(Graphics2D)parent.create();
        try {
            g.translate(x,y);
            g.scale(size/128.,size/128.);
            g.rotate(-.13);
            var rng=new Random(1301+id);
            int color=INK[id];
            for (int i=0;i<180;i++) {
                double a=rng.nextDouble()*Math.PI*2,r=30+rng.nextDouble()*27,d=rng.nextDouble()*3.5;
                g.setColor(new Color((i%3==0?0xab000000:0x48000000)|color,true));
                g.fill(new Ellipse2D.Double(r*Math.cos(a),r*Math.sin(a)*.82,d,d));
            }
            Path2D p=switch(id) {
                case 0 -> line(-40,30,-21,-32,-5,-32,7,5,21,-34,40,-34,17,30,1,30,-11,-5,-21,30);
                case 1 -> line(-32,23,-42,-23,-17,-5,0,-36,16,-5,42,-23,32,23);
                case 2 -> {
                    var heart=line(0,35);
                    heart.curveTo(-80,-14,-22,-55,0,-21);
                    heart.curveTo(25,-55,77,-14,0,35);
                    yield heart;
                }
                case 3 -> line(-4,-41,32,-41,8,-9,31,-9,-22,42,-9,9,-33,9);
                case 4 -> {
                    var ghost=line(-31,30,-31,-6);
                    ghost.curveTo(-31,-49,31,-49,31,-6);
                    ghost.lineTo(31,30);
                    for (int k=1;k<=5;k++) ghost.lineTo(31-62*k/6.,k%2==1?17:30);
                    yield ghost;
                }
                default -> line(-41,-20,42,-25,38,19,-42,24);
            };
            p.closePath();
            for (int i=0;i<3;i++) {
                int dx=-22+i*19+rng.nextInt(8);
                stroke(g,line(dx,10,dx-4,33+rng.nextInt(18)),0xdc000000|color,2+i);
            }
            stroke(g,p,0x55000000|color,18);
            stroke(g,p,0xff101122,11);
            stroke(g,p,0xfffaffff,5);
            g.setPaint(new GradientPaint(0,-32,Color.WHITE,0,16,new Color(color)));
            g.fill(p);
            switch(id) {
                case 0 -> stroke(g,line(-36,38,38,30),0xffffffff,3);
                case 1 -> stroke(g,line(-26,12,25,12),0xff29172b,4);
                case 2 -> stroke(g,line(-39,-1,-15,-1,-8,-12,1,12,9,-3,15,0,39,0),0xffffffff,4);
                case 3 -> stroke(g,line(-38,-13,-26,-20),0xffffffff,4);
                case 4 -> {
                    stroke(g,line(-13,-12,-12,-4),0xff151427,7);
                    stroke(g,line(11,-12,12,-4),0xff151427,7);
                }
                default -> stroke(g,line(-34,30,40,25),0xffffffff,4);
            }
        } finally { g.dispose(); }
    }

    static void signature(Graphics2D g,String name,int x,int y,int width) {
        var font=Menu.SEMIBOLD.deriveFont(Font.ITALIC,26f);
        var glyph=font.createGlyphVector(g.getFontRenderContext(),name).getOutline();
        var box=glyph.getBounds2D();
        double scale=Math.min(width/Math.max(1,box.getWidth()),width*.26/Math.max(1,box.getHeight()));
        var transform=AffineTransform.getTranslateInstance(x,y);
        transform.rotate(-.18);
        transform.scale(scale,scale);
        transform.translate(-box.getCenterX(),-box.getCenterY());
        g.setColor(new Color(0x171427));
        g.fill(transform.createTransformedShape(glyph));
    }
}
