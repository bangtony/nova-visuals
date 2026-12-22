package nova.visuals;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/** A small landscape with the sky of the game at a given time. Drawn into the cached settings window. */
final class SkyTile {
    static final int CLEAR=1,RAIN=2,THUNDER=3;
    private static final double[][] CLOUD={{0,10,46,14},{10,0,26,16},{30,5,24,14}};

    private SkyTile() {}

    private static int mix(int a,int b,double t) {
        t=Math.clamp(t,0,1);
        int rgb=0;
        for (int shift=0;shift<=16;shift+=8) {
            int from=a>>shift&255,to=b>>shift&255;
            rgb|=(int)Math.round(from+(to-from)*t)<<shift;
        }
        return rgb;
    }
    private static double smooth(double from,double to,double value) {
        double t=Math.clamp((value-from)/(to-from),0,1);
        return t*t*(3-2*t);
    }

    /** Zero ticks is six in the morning. Weather is one of the constants above. */
    static void draw(Graphics2D target,int x,int y,int w,int h,int radius,int ticks,int weather) {
        var g=(Graphics2D)target.create();
        try {
            // Clipping a rounded shape has hard corners, so the corners are cut off with the clip only.
            g.clip(new RoundRectangle2D.Double(x,y,w,h,radius*2,radius*2));
            double angle=ticks/24000.*2*Math.PI,height=Math.sin(angle);
            double day=smooth(-.12,.30,height),dusk=1-smooth(.0,.34,Math.abs(height-.03));
            int top=mix(mix(0x090c20,0x4a86dd,day),0x4b3f86,dusk*.75);
            int bottom=mix(mix(0x232b5c,0xa8d0f7,day),0xf59a5e,dusk);
            if (weather>=RAIN) {
                int gray=weather==RAIN?0x5f6b7d:0x343a49;
                top=mix(top,mix(gray,0,.25),.88);
                bottom=mix(bottom,gray,.82);
            }
            g.setPaint(new GradientPaint(0,y,new Color(top),0,y+h*.86f,new Color(bottom)));
            g.fillRect(x,y,w,h);
            double dark=(1-day)*(weather>=RAIN?0:1);
            if (dark>.02) for (int i=0;i<26;i++) {
                // Fixed places from a simple hash.
                double u=(i*.61803398875)%1,v=(i*.7548776662+.13)%1;
                g.setColor(new Color(0x00ffffff|(int)(dark*(90+i*53%150))<<24,true));
                double size=i%5==0?2.6:1.7;
                g.fill(new Rectangle2D.Double(x+6+u*(w-12),y+5+v*h*.62,size,size));
            }
            if (weather<RAIN) {
                // The sun and the moon of the game are square. They travel from the left to the right.
                boolean sun=height>=-.09;
                double phase=((ticks+(sun?0:12000))%24000+24000)%24000;
                if (sun && phase>18000) phase-=24000;
                double t=Math.clamp(phase/12000,-.05,1.05),size=sun?h*.23:h*.19;
                double cx=x+w*(.14+.72*t),cy=y+h*(.74-.52*Math.sin(Math.PI*Math.clamp(t,0,1)));
                int color=sun?mix(0xfff6c8,0xffd27a,dusk):0xe6ebff;
                for (int i=3;i>0;i--) {
                    g.setColor(new Color((sun?0x24000000:0x14000000)|color,true));
                    double r=size*(1+i*.34);
                    g.fill(new RoundRectangle2D.Double(cx-r/2,cy-r/2,r,r,r*.35,r*.35));
                }
                g.setColor(new Color(color));
                g.fill(new Rectangle2D.Double(cx-size/2,cy-size/2,size,size));
            }
            if (weather==CLEAR) clouds(g,x,y,w,h,mix(0xaeb7d8,0xffffff,day),.55*day+.16,1);
            if (weather>=RAIN) clouds(g,x,y,w,h,weather==RAIN?0xb4bdcb:0x6b7386,.95,2);
            if (weather>=RAIN) {
                g.setStroke(new BasicStroke(2.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.setColor(new Color(0xa8b9d7f5,true));
                for (int i=0;i<17;i++) {
                    double u=(i*.61803398875+.07)%1,v=(i*.7548776662)%1;
                    double px=x+u*w,py=y+h*(.42+.44*v);
                    g.draw(new java.awt.geom.Line2D.Double(px,py,px-h*.035,py+h*.13));
                }
            }
            if (weather==THUNDER) {
                var bolt=new Path2D.Double();
                double[][] at={{.53,.30},{.44,.58},{.51,.58},{.46,.84},{.62,.50},{.54,.50},{.60,.30}};
                for (int i=0;i<at.length;i++) {
                    if (i==0) bolt.moveTo(x+at[i][0]*w,y+at[i][1]*h);
                    else bolt.lineTo(x+at[i][0]*w,y+at[i][1]*h);
                }
                bolt.closePath();
                g.setColor(new Color(0x38ffe9a0,true));
                g.setStroke(new BasicStroke(9f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.draw(bolt);
                g.setColor(new Color(0xfff0b4));
                g.fill(bolt);
            }
            // Two ridges of blocks.
            double shade=Math.max(day,.12)*(weather>=RAIN?.62:1);
            ridge(g,x,y,w,h,.76,new int[]{1,2,2,3,2,1,0,1,1,2,3,3,2,1},mix(0x141a30,0x6ba36b,shade));
            ridge(g,x,y,w,h,.90,new int[]{2,1,1,0,0,1,1,2,1,0,0,1,2,2},mix(0x0b0f1d,0x4a8450,shade));
        } finally { g.dispose(); }
    }
    private static void clouds(Graphics2D g,int x,int y,int w,int h,int color,double opacity,int rows) {
        g.setComposite(AlphaComposite.SrcOver.derive((float)Math.min(1,opacity)));
        g.setColor(new Color(color));
        double s=h/108.;
        double[][] places=rows==1?new double[][]{{.10,.22,.7},{.64,.36,.6}}:new double[][]{{-.06,.10,1.15},{.30,.04,1.25},{.68,.12,1.1}};
        for (var place:places) for (var part:CLOUD)
            g.fill(new RoundRectangle2D.Double(x+place[0]*w+part[0]*s*place[2],y+place[1]*h+part[1]*s*place[2],
                    part[2]*s*place[2],part[3]*s*place[2],3*s,3*s));
        g.setComposite(AlphaComposite.SrcOver);
    }
    private static void ridge(Graphics2D g,int x,int y,int w,int h,double base,int[] steps,int color) {
        var path=new Path2D.Double();
        double cell=w/(double)steps.length,block=h*.045;
        path.moveTo(x,y+h+1);
        for (int i=0;i<steps.length;i++) {
            double level=y+h*base-steps[i]*block;
            path.lineTo(x+i*cell,level);
            path.lineTo(x+(i+1)*cell,level);
        }
        path.lineTo(x+w,y+h+1);
        path.closePath();
        g.setColor(new Color(color));
        g.fill(path);
    }
}
