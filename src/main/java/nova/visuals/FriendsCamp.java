package nova.visuals;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;

/** Orthographic camp diorama. All parts share one camera and one block scale. */
final class FriendsCamp {
    // Camera turned 39 degrees and looking down 14 degrees.
    private static final double C=.777146, S=.629320, SIN=.241922, COS=.970296;
    private final Graphics2D g;
    private final AffineTransform camera;

    private FriendsCamp(Graphics2D g) {
        this.g=g;
        camera=g.getTransform();
    }

    static void draw(Graphics2D target,int x,int y) {
        var scene=(Graphics2D)target.create();
        scene.translate(x,y);
        scene.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        for (int i=0;i<2;i++) {
            var local=(Graphics2D)scene.create();
            local.translate(i==0?99:381,435);
            local.scale(i==0?13:-13,13);
            new FriendsCamp(local).camper(i==1);
            local.dispose();
        }
        scene.translate(240,561);
        scene.scale(11,11);
        new FriendsCamp(scene).hearth();
        scene.dispose();
    }

    // Local axes are shoulder to shoulder, down, and forward (towards the fire).
    private void plane(double x,double y,double z,double a,double b,double c,double d) {
        g.setTransform(camera);
        g.transform(new AffineTransform(a,b,c,d,C*x+S*z,COS*y+SIN*(C*z-S*x)));
    }
    private void front(double x,double y,double z) {
        plane(x,y,z,C,-S*SIN,0,COS);
    }
    private void side(double x,double y,double z) {
        plane(x,y,z,S,C*SIN,0,COS);
    }
    private void rect(int color,double x,double y,double w,double h) {
        g.setColor(new Color(color));
        g.fill(new java.awt.geom.Rectangle2D.Double(x,y,w,h));
    }

    // The order of the visible planes also lets a face carry its own pixel pattern.
    private void box(double x,double y,double z,double w,double h,double depth,int face,int shadow,int top) {
        plane(x,y,z,C,-S*SIN,S,C*SIN);
        rect(top,0,0,w,depth);
        side(x,y,z);
        rect(shadow,0,0,depth,h);
        front(x,y,z+depth);
        rect(face,0,0,w,h);
    }

    private void camper(boolean right) {
        int jacket=right?0xca4554:0x208f94,shade=right?0x6a2b47:0x174169;
        int trim=right?0xffad54:0x74e6cc,skin=right?0xffbf88:0xe79d69;
        int collar=right?0x773044:0x103653;
        // Tree stump with a raised bark edge and growth rings.
        box(-5,0,-4,10,7,7,0x763d37,0x422635,0xb3764e);
        side(-5,0,-4);
        rect(0x623038,1,0,1,6);
        rect(0x311f34,4,1,1,6);
        box(-5.2,0,-4.2,10.4,1,7.4,0xb36a42,0x744036,0xd2995b);

        // Far sleeve, torso, bent legs, and the hand resting on the near knee.
        box(3.6,-10,-1.8,3.3,7,3.5,jacket,shade,trim);
        box(3.6,-5.8,1.6,3.3,3.3,3.4,jacket,shade,trim);
        box(3.7,-5.6,5,3,2.9,2,skin,0xb76546,0xffd299);
        box(-4,-10.6,-2,8,10.6,4,jacket,shade,trim);
        rect(collar,3.75,0,.5,8);
        rect(0xffdf9b,2,1,.5,3);
        rect(0xffdf9b,5.5,1,.5,2.5);
        rect(shade,0,8,8,1);
        box(-4.5,-10.7,-2.55,9,1.8,5.4,trim,shade,collar);
        leg(.1,4.7);
        leg(-4.1,5.8);
        box(-7.1,-10,-1.8,3.5,6.6,3.6,jacket,shade,trim);
        box(-7.1,-6.5,1.8,3.5,3.1,3.4,jacket,shade,jacket);
        box(-7.2,-6.55,4.4,3.7,3.2,1.1,trim,shade,trim);
        box(-6.9,-6.4,5.5,3.1,2.9,2.3,skin,0xa95542,0xffce91);
        head(right,skin,trim);
    }

    private void leg(double x,double z) {
        box(x,-3,1,3.9,3,z+1,0x46446a,0x22233e,0x55577e);
        box(x,-3,z,3.9,8.6,3.4,0x43405c,0x252541,0x686580);
        rect(0x77617a,0,1,3.9,.65);
        box(x-.1,4,z-.1,4.1,2.5,4.8,0x9c5137,0x512d32,0xd4824b);
        box(x-.1,6.4,z-.1,4.1,.65,4.8,0xf1ba7f,0x936249,0xb67751);
    }

    private void head(boolean right,int skin,int trim) {
        int hair=right?0xa14129:0x422539,lock=right?0xeb6f32:0x603443;
        int dark=right?0x6c2f32:0x201b32;
        box(-4,-18.5,-3.5,8,8,8,skin,dark,lock);
        rect(hair,0,0,8,2);
        rect(hair,0,2,1,right?6:3);
        rect(hair,1,2,1,1);
        rect(hair,right?3:5,2,2,1);
        rect(lock,2,1,1,1);
        rect(lock,6,0,1,1);
        rect(0xffecd6,1,4,2,1);
        rect(0xffecd6,5,4,2,1);
        rect(0x2c1e2a,2,4,1,1);
        rect(0x2c1e2a,6,4,1,1);
        rect(0xee8558,1,5,1,1);
        rect(0xee8558,6,5,1,1);
        rect(0x904236,3.4,6,1.6,.55);
        side(-4,-18.5,-3.5);
        rect(hair,0,0,8,3);
        rect(hair,2,3,2,3);
        rect(hair,7,2,1,4);
        rect(0xac5540,5,4,2,2);
        if (right) {
            rect(hair,0,4,3,4);
            box(-4.2,-14.2,3.9,1.25,6,1.2,lock,hair,lock);
            box(-4.45,-17,1.7,.85,1.55,1.6,trim,0xf6b958,0xffecad);
        } else {
            box(-4.15,-19,-3.65,8.3,1.65,8.3,0x208994,0x225570,0x47b6be);
            box(-4.3,-17.9,-3.8,8.6,.9,8.6,trim,0x397e95,0x59b5b9);
        }
    }

    private void hearth() {
        for (int i=0;i<14;i++) {
            double a=i*Math.PI/7;
            double x=6.35*Math.cos(a)-.8,z=6.35*Math.sin(a)-.8;
            box(x,0,z,1.65,1.15,1.65,0x8f5147,0x442737,0xffb069);
        }
        box(-4,-.7,-2.6,8,1.6,2,0xd44c1f,0x572231,0xffb735);
        box(-3,-1.1,-4,2,1.75,8,0xff8730,0x702923,0xffbe42);
        box(-4,-.6,1,8,1.6,2,0x7e3021,0x3a2032,0xff7126);
    }
}
