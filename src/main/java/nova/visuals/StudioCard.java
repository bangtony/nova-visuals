package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/** The ground of a Studio result in the search: a quiet card, and at its right end a drawing of the thing that it opens. */
final class StudioCard {
    /** So far the middle of the drawing stands from the right end. The arrow has its place behind it. */
    static final int ART=122;
    private StudioCard() {}

    private static Color ink(int rgb,double alpha) { return new Color((int)Math.round(255*Math.clamp(alpha,0,1))<<24|rgb&0xffffff,true); }

    static void paint(Graphics2D g,int index,int x,int y,int w,int h,int radius,int tone,int glow,boolean light,boolean active) {
        // Nearly white light would be lost on a white card.
        int bright=light?Wings.mix(glow,0x101a30,.18):glow,deep=light?Wings.mix(tone,0x101a30,.10):tone;
        int ground=light?Wings.mix(0xeceef6,tone,active?.12:.04):Wings.mix(active?0x222226:0x18181b,tone,active?.08:.04);
        Shape card=new RoundRectangle2D.Float(x,y,w,h,2*radius,2*radius),before=g.getClip();
        g.setColor(new Color(ground));
        g.fill(card);
        float cx=x+w-ART,cy=y+h*.5f;
        // Every layer of light fills the whole card. A round clip would leave its corners ragged.
        g.setPaint(new RadialGradientPaint(cx,cy+h*.2f,h*2.1f,new float[]{0,.45f,1},
                new Color[]{ink(deep,light?(active?.34:.24):(active?.42:.28)),ink(deep,light?(active?.13:.09):(active?.15:.10)),ink(deep,0)}));
        g.fill(card);
        // The drawing is larger than the card and runs out of it above and below.
        g.clip(new Rectangle2D.Float(x+2,y+2,w-4,h-4));
        var art=(Graphics2D)g.create();
        art.translate(cx,cy);
        double unit=h/68.,power=active?1:.82;
        art.scale(unit,unit);
        switch (index) {
            case Studio.TRAILS+1 -> trails(art,bright,deep,power);
            case Studio.AURAS+1 -> auras(art,bright,deep,power);
            case Studio.JUMP_PULSE+1 -> pulse(art,bright,deep,power);
            case Studio.WINGS+1 -> wings(art,bright,deep,power);
            case Studio.HANDS+1 -> knife(art,bright,deep,power,light);
            case Studio.CAPES+1 -> cape(art,bright,deep,power);
            default -> figure(art,bright,deep,power,light);
        }
        art.dispose();
        g.setClip(before);
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(light?ink(Wings.mix(tone,0x59627a,.6),active?.42:.24):ink(active?Wings.mix(0xffffff,glow,.5):0xffffff,active?.24:.08));
        g.draw(new RoundRectangle2D.Float(x+1,y+1,w-2,h-2,2*radius-2,2*radius-2));
    }

    /** Three ribbons that come from the left and end in a spark. */
    private static void trails(Graphics2D g,int bright,int deep,double power) {
        for (int i=2;i>=0;i--) {
            double lift=(i-1)*13,end=46-i*13;
            var above=new Path2D.Double();
            int steps=36;
            double[] xs=new double[steps+1],ys=new double[steps+1];
            for (int k=0;k<=steps;k++) {
                double t=k/(double)steps;
                xs[k]=-120+(end+120)*t;
                ys[k]=lift+Math.sin(t*5.2+i*1.1)*13*(1-.45*t);
            }
            for (int k=0;k<=steps;k++) {
                double wide=.6+(6.4-i)*Math.pow(k/(double)steps,1.6);
                if (k==0) above.moveTo(xs[k],ys[k]-wide*.5);
                else above.lineTo(xs[k],ys[k]-wide*.5);
            }
            for (int k=steps;k>=0;k--) above.lineTo(xs[k],ys[k]+(.6+(6.4-i)*Math.pow(k/(double)steps,1.6))*.5);
            above.closePath();
            int color=Wings.mix(bright,deep,i*.38);
            g.setPaint(new LinearGradientPaint(-120,0,(float)end,0,new float[]{0,.45f,1},
                    new Color[]{ink(color,0),ink(color,.30*power),ink(color,(1-.22*i)*power)}));
            g.fill(above);
            light(g,end,ys[steps],15-2*i,bright,.55*power);
            g.setColor(ink(Wings.mix(bright,0xffffff,.55),power));
            dot(g,end,ys[steps],3.4-.5*i);
        }
    }
    /** Orbits around a core of light. */
    private static void auras(Graphics2D g,int bright,int deep,double power) {
        light(g,0,0,34,bright,.50*power);
        g.setColor(ink(Wings.mix(bright,0xffffff,.6),power));
        star(g,0,0,11);
        for (int i=0;i<3;i++) {
            var at=g.getTransform();
            g.rotate(Math.toRadians(-24+i*60));
            g.setStroke(new BasicStroke(i==0?2.4f:1.7f));
            g.setPaint(new GradientPaint(-50,0,ink(Wings.mix(bright,deep,.35),.12*power),50,0,ink(bright,(i==0?.95:.62)*power)));
            g.draw(new Ellipse2D.Double(-50,-15,100,30));
            g.setTransform(at);
            double a=Math.toRadians(-24+i*60),turn=.35+i*1.9;
            double px=50*Math.cos(turn),py=15*Math.sin(turn);
            double sx=px*Math.cos(a)-py*Math.sin(a),sy=px*Math.sin(a)+py*Math.cos(a);
            light(g,sx,sy,9,bright,.6*power);
            g.setColor(ink(Wings.mix(bright,0xffffff,.6),power));
            star(g,sx,sy,5.5);
        }
    }
    /** Waves that run over the ground from the place of a landing. */
    private static void pulse(Graphics2D g,int bright,int deep,double power) {
        double floor=12;
        g.setPaint(new GradientPaint(0,-34,ink(bright,0),0,(float)floor,ink(bright,.50*power)));
        var beam=new Path2D.Double();
        beam.moveTo(-9,-34);
        beam.lineTo(9,-34);
        beam.lineTo(15,floor);
        beam.lineTo(-15,floor);
        beam.closePath();
        g.fill(beam);
        light(g,0,floor,26,bright,.55*power);
        for (int i=0;i<4;i++) {
            double wide=17+i*20,high=wide*.33;
            g.setStroke(new BasicStroke((float)(3.6-.7*i)));
            g.setColor(ink(Wings.mix(bright,deep,i*.22),(1-.23*i)*power));
            g.draw(new Ellipse2D.Double(-wide,floor-high,2*wide,2*high));
        }
        g.setColor(ink(Wings.mix(bright,0xffffff,.6),power));
        g.fill(new Ellipse2D.Double(-6,floor-2,12,4));
    }
    /** A pair of wings, open towards the player. */
    private static void wings(Graphics2D g,int bright,int deep,double power) {
        light(g,0,2,36,bright,.36*power);
        for (int side=-1;side<=1;side+=2) {
            var at=g.getTransform();
            g.scale(side,1);
            g.translate(5,6);
            // Two rows of feathers. The long ones lie behind.
            for (int row=0;row<2;row++) for (int i=0;i<(row==0?7:5);i++) {
                double t=i/(row==0?6.:4.),angle=Math.toRadians(-46+t*(row==0?104:92)),length=(row==0?64:39)*(1-.46*t),wide=row==0?7.5:7;
                var feather=new Path2D.Double();
                feather.moveTo(2,0);
                feather.curveTo(length*.35,-wide,length*.8,-wide*.8,length,0);
                feather.curveTo(length*.8,wide*.55,length*.35,wide*.6,2,0);
                feather.closePath();
                var turn=AffineTransform.getRotateInstance(angle);
                var before=g.getTransform();
                g.transform(turn);
                int color=row==0?Wings.mix(bright,deep,.18+.5*t):Wings.mix(bright,0xffffff,.42-.25*t);
                g.setPaint(new GradientPaint(0,0,ink(Wings.mix(color,deep,.35),.62*power),(float)length,0,ink(color,power)));
                g.fill(feather);
                g.setStroke(new BasicStroke(.8f));
                g.setColor(ink(Wings.mix(deep,0x08080c,.55),.45));
                g.draw(feather);
                g.setTransform(before);
            }
            g.setTransform(at);
        }
    }
    /** A knife with the light on its edge. */
    private static void knife(Graphics2D g,int bright,int deep,double power,boolean day) {
        light(g,6,-2,38,bright,.34*power);
        var at=g.getTransform();
        g.rotate(Math.toRadians(-27));
        var blade=new Path2D.Double();
        blade.moveTo(-8,-8);
        blade.lineTo(38,-8);
        blade.curveTo(50,-7,57,-3,62,3);
        blade.curveTo(48,9,30,9,-8,8);
        blade.closePath();
        g.setPaint(new LinearGradientPaint(0,-8,0,9,new float[]{0,.5f,.52f,1},new Color[]{ink(Wings.mix(bright,deep,.45),power),
                ink(Wings.mix(bright,deep,.10),power),ink(Wings.mix(bright,0xffffff,.45),power),ink(Wings.mix(bright,0xffffff,.78),power)}));
        g.fill(blade);
        int dark=day?0x3a3f52:0x34343b;
        g.setColor(ink(Wings.mix(dark,deep,.25),1));
        g.fill(new RoundRectangle2D.Double(-13,-13,6,26,5,5));
        g.setPaint(new GradientPaint(0,-7,ink(Wings.mix(dark,0xffffff,.18),1),0,8,ink(Wings.mix(dark,0x000000,.25),1)));
        g.fill(new RoundRectangle2D.Double(-52,-7,40,15,9,9));
        g.setColor(ink(bright,power));
        for (int i=0;i<3;i++) dot(g,-44+i*12,.5,1.9);
        g.setTransform(at);
        g.setColor(ink(Wings.mix(bright,0xffffff,.7),power));
        star(g,42,-28,8);
    }
    /** A cape in the wind. */
    private static void cape(Graphics2D g,int bright,int deep,double power) {
        light(g,4,4,40,bright,.34*power);
        int folds=6;
        for (int i=0;i<folds;i++) {
            double a=i/(double)folds,b=(i+1)/(double)folds;
            var fold=new Path2D.Double();
            fold.moveTo(-20+40*a,-31);
            fold.lineTo(-20+40*b+.4,-31);
            fold.curveTo(-22+46*b,-8,-34+74*b,8,-31+84*b,hem(b));
            fold.lineTo(-31+84*a-.4,hem(a));
            fold.curveTo(-34+74*a,8,-22+46*a,-8,-20+40*a,-31);
            fold.closePath();
            int color=i%2==0?Wings.mix(bright,deep,.22+.06*i):Wings.mix(Wings.mix(bright,deep,.45+.05*i),0x08080c,.26);
            g.setPaint(new GradientPaint(0,-31,ink(Wings.mix(color,0x08080c,.22),power),0,34,ink(color,power)));
            g.fill(fold);
        }
        g.setColor(ink(Wings.mix(bright,0xffffff,.5),power));
        g.fill(new RoundRectangle2D.Double(-23,-34,46,5,5,5));
    }
    private static double hem(double t) { return 27+5*Math.sin(t*9.4+.6); }
    /** A player of the game, seen from the front, on a small stage. */
    private static void figure(Graphics2D g,int bright,int deep,double power,boolean day) {
        light(g,0,-4,44,bright,.48*power);
        for (int i=0;i<2;i++) {
            double wide=38+i*20;
            g.setStroke(new BasicStroke(i==0?2.2f:1.5f));
            g.setColor(ink(bright,(i==0?.75:.34)*power));
            g.draw(new Ellipse2D.Double(-wide,25-wide*.24,2*wide,wide*.48));
        }
        int body=Wings.mix(bright,deep,.30),shade=Wings.mix(body,0x08080c,.34),face=Wings.mix(bright,0xffffff,.42);
        part(g,-19,-6,8,24,shade,power);
        part(g,11,-6,8,24,shade,power);
        part(g,-10.5,-6,21,25,body,power);
        part(g,-10.5,19,10,18,shade,power);
        part(g,.5,19,10,18,shade,power);
        part(g,-11,-29,22,22,face,power);
        g.setColor(ink(Wings.mix(deep,0x08080c,day?.35:.55),power));
        g.fill(new Rectangle2D.Double(-7.5,-19,4.5,4.5));
        g.fill(new Rectangle2D.Double(3,-19,4.5,4.5));
    }
    private static void part(Graphics2D g,double x,double y,double w,double h,int color,double power) {
        g.setPaint(new GradientPaint(0,(float)y,ink(Wings.mix(color,0xffffff,.12),power),0,(float)(y+h),ink(Wings.mix(color,0x08080c,.18),power)));
        g.fill(new RoundRectangle2D.Double(x,y,w,h,2.4,2.4));
    }

    private static void light(Graphics2D g,double x,double y,double radius,int color,double alpha) {
        g.setPaint(new RadialGradientPaint((float)x,(float)y,(float)radius,new float[]{0,.4f,1},new Color[]{ink(color,alpha),ink(color,alpha*.36),ink(color,0)}));
        g.fill(new Ellipse2D.Double(x-radius,y-radius,2*radius,2*radius));
    }
    private static void dot(Graphics2D g,double x,double y,double radius) { g.fill(new Ellipse2D.Double(x-radius,y-radius,2*radius,2*radius)); }
    private static void star(Graphics2D g,double x,double y,double radius) {
        var ray=new Path2D.Double();
        for (int i=0;i<8;i++) {
            double a=i*Math.PI/4,r=i%2==0?radius:radius*.22;
            if (i==0) ray.moveTo(x+r,y);
            else ray.lineTo(x+r*Math.cos(a),y+r*Math.sin(a));
        }
        ray.closePath();
        g.fill(ray);
    }
}
