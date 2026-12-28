package nova.visuals;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;

/**
 * The time of the icons of the menu. An icon sets off gently a moment after its page has appeared and then never stops.
 * Under the cursor it moves faster and takes the accent color. Render thread only.
 */
final class IconStage {
    /** The icons of a new page set off one after another, this far apart in seconds. */
    private static final double STEP=.09;
    private static final double FASTER=1.9,WARM=.15,FORGET=.4;

    /** The icons of one surface. A repaint of the surface does not interrupt them. */
    static final class Clock {
        private final double lead;
        private IconLayer.Icon[] icons=IconLayer.NONE;
        // The time until the start, the rounds since then and their speed.
        private double[] wait={},phase={},seen={};
        private float[] speed={},warmth={};
        /** An icon that has just been on this surface goes on here in the middle of its motion. */
        private Clock twin;

        /** The first icon waits this long. */
        Clock(double lead) { this.lead=lead; }
        void share(Clock other) {
            twin=other;
            other.twin=this;
        }

        private void follow(IconLayer.Icon[] next) {
            if (next==icons) return;
            int n=next.length;
            var before=icons;
            double[] oldWait=wait,oldPhase=phase,oldSeen=seen;
            float[] oldSpeed=speed,oldWarmth=warmth;
            icons=next;
            wait=new double[n];
            phase=new double[n];
            seen=new double[n];
            speed=new float[n];
            warmth=new float[n];
            for (int i=0;i<n;i++) {
                int old=i<before.length && before[i].same(next[i])?i:-1;
                for (int j=0;old<0 && j<before.length;j++) if (before[j].same(next[i])) old=j;
                // An icon that has not been seen yet starts with its first frame.
                if (old<0) continue;
                wait[i]=oldWait[old];
                phase[i]=oldPhase[old];
                seen[i]=oldSeen[old];
                speed[i]=oldSpeed[old];
                warmth[i]=oldWarmth[old];
            }
        }
        /** The place in reading order. A reflection moves together with its icon. */
        private int order(int i) {
            var own=icons[i];
            if (own.sizeY()<0) for (var other:icons)
                if (other.sizeY()>0 && other.symbol()==own.symbol() && Math.abs(other.x()-own.x())<3 && Math.abs(other.y()-own.y())<60) own=other;
            int order=0;
            for (var other:icons) {
                double dy=other.y()-own.y();
                if (other.sizeY()>0 && (dy<-12 || dy<=12 && other.x()<own.x())) order++;
            }
            return order;
        }
        private void begin(int i,double now) {
            for (int j=0;twin!=null && j<twin.icons.length;j++) {
                if (twin.icons[j].symbol()!=icons[i].symbol() || now-twin.seen[j]>.1) continue;
                wait[i]=twin.wait[j];
                phase[i]=twin.phase[j];
                speed[i]=twin.speed[j];
                warmth[i]=twin.warmth[j];
                return;
            }
            wait[i]=lead+order(i)*STEP;
            phase[i]=0;
            speed[i]=warmth[i]=0;
        }

        /** One icon, once per frame. */
        private void step(int i,double now,double dt,boolean hovered) {
            if (seen[i]==now) return;
            // It is new, or it was away: a closed window, another page.
            if (now-seen[i]>FORGET) begin(i,now);
            seen[i]=now;
            wait[i]-=dt;
            if (wait[i]<=0 || hovered) {
                wait[i]=0;
                speed[i]+=(float)(((hovered?FASTER:1)-speed[i])*(1-Math.exp(-dt*4)));
                phase[i]+=dt*speed[i]/IconMotion.seconds(icons[i].symbol());
                phase[i]-=Math.floor(phase[i]);
            }
            warmth[i]=Math.clamp(warmth[i]+(float)(hovered?dt/WARM:-dt/(1.6*WARM)),0f,1f);
        }
        private float progress(int i) { return (float)Math.min(phase[i],.99999); }
        private float warmth(int i) {
            float t=warmth[i];
            return t*t*(3-2*t);
        }
    }

    private final Clock[] surfaces=new Clock[PageMotion.Surface.values().length];
    final Clock window=new Clock(.16),dock=new Clock(.3),results=new Clock(.25),field=new Clock(.2),hint=new Clock(.1),picker=new Clock(.15),pad=new Clock(.2),board=new Clock(.3),pages=new Clock(.25);
    private final Clock theme=new Clock(.8);
    /** The button of the theme is a picture of its own, only its motion comes from here. */
    private static final IconLayer.Icon[] THEME={new IconLayer.Icon(MenuIcon.SUN,Menu.THEME_X,Menu.THEME_Y,1,1,0,1,null,
            Menu.THEME_X-44,Menu.THEME_Y-44,Menu.THEME_X+44,Menu.THEME_Y+44)};
    private final ArrayList<IconLayer.Run> runs=new ArrayList<>();
    private long last;
    private double now=1,dt,px,py;
    private float circle,circleX=Menu.THEME_X,circleY=Menu.THEME_Y;
    private int warm;

    IconStage() {
        for (var surface:PageMotion.Surface.values()) surfaces[surface.ordinal()]=new Clock(switch(surface) {
            case NAV -> .15;
            case GEARS,BLUR,SHORTCUT -> .3;
            default -> .2;
        });
        board.share(surfaces[PageMotion.Surface.SHORTCUT.ordinal()]);
        field.share(surfaces[PageMotion.Surface.SHELL.ordinal()]);
    }

    /** Before the first icon of a frame. */
    void frame(long nanos,Appearance style) {
        // A long frame is no reason to jump or to begin anew.
        dt=last==0?0:Math.clamp((nanos-last)*1e-9,0,.1);
        last=nanos;
        now+=dt;
        warm=Wings.mix(style.visibleAccent(),0xffffff,style.light()?.15:.46);
        runs.clear();
        circle=0;
        still();
    }
    /** The cursor on the surface of the next icons. */
    void cursor(double x,double y) {
        px=x;
        py=y;
    }
    /** Without a cursor, for example under a window. */
    void still() { cursor(Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY); }
    /** The next icons are only inside this circle around the button of the theme. */
    void circle(double radius) { circle(radius,Menu.THEME_X,Menu.THEME_Y); }
    /** The same on a surface with a pose of its own. */
    void circle(double radius,float x,float y) {
        circle=(float)Math.max(1e-3,radius);
        circleX=x;
        circleY=y;
    }

    /** The next icons are only outside of it. */
    void outside(double radius,float x,float y) {
        circle(radius,x,y);
        circle=-circle;
    }

    /** How far the sun or the moon is turned. */
    double theme(double moon) {
        theme.follow(THEME);
        theme.step(0,now,dt,THEME[0].near(px,py));
        return (.55-.33*moon)*IconMotion.sway(theme.progress(0));
    }

    void add(PageMotion.Surface surface,MenuTextures.Palette palette,int top,int height,double x,double y,double scale,double opacity) {
        add(surfaces[surface.ordinal()],palette.icons(surface),0,top,surface.width,height,x,y,scale,opacity,
                surface==PageMotion.Surface.NAV?palette.selection():null);
    }
    /** A rectangle of a surface, and where its corner is on the screen of the menu. */
    void add(Clock clock,IconLayer.Icon[] icons,int left,int top,int width,int height,double x,double y,double scale,double opacity) {
        add(clock,icons,left,top,width,height,x,y,scale,opacity,null);
    }
    private void add(Clock clock,IconLayer.Icon[] icons,int left,int top,int width,int height,double x,double y,double scale,double opacity,
                     IconLayer.Selection selection) {
        if (icons.length==0 || opacity<=0) return;
        int right=left+width,bottom=top+height;
        float[] state=null;
        // The second theme shows the same moment of the same icons.
        boolean twin=circle>0;
        if (!twin) clock.follow(icons);
        double cx=(px-x)/scale+left,cy=(py-y)/scale+top;
        for (int i=0;i<icons.length;i++) {
            var icon=icons[i];
            if (icon.y()<top || icon.y()>=bottom || icon.x()<left || icon.x()>=right) continue;
            if (state==null) {
                state=new float[2*icons.length];
                Arrays.fill(state,-1);
            }
            if (twin) {
                boolean known=clock.icons.length==icons.length && clock.icons[i].symbol()==icon.symbol();
                state[2*i]=known?clock.progress(i):0;
                state[2*i+1]=known?clock.warmth(i):0;
                continue;
            }
            clock.step(i,now,dt,cx>=left && cx<right && cy>=top && cy<bottom && icon.near(cx,cy));
            state[2*i]=clock.progress(i);
            state[2*i+1]=clock.warmth(i)*.92f;
        }
        if (state!=null) runs.add(new IconLayer.Run(icons,state,left,top,right,bottom,(float)x,(float)y,(float)scale,(float)opacity,selection));
    }

    /** Draws what has been added, above everything drawn so far inside these bounds. */
    void submit(Matrix3x2f pose,int width,int height) { submit(pose,0,0,width,height); }
    void submit(Matrix3x2f pose,int left,int top,int width,int height) {
        if (runs.isEmpty()) return;
        var matrix=new Matrix3x2f(pose);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new IconLayer.Layer(runs.toArray(IconLayer.Run[]::new),
                matrix,new ScreenRectangle(left,top,width,height).transformMaxBounds(matrix),warm,circle,circleX,circleY,IconLayer.setup()));
        runs.clear();
        circle=0;
    }
}
