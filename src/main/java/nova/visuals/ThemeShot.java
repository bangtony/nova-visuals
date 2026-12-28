package nova.visuals;

import net.minecraft.client.Minecraft;
import org.joml.Matrix3x2f;

/**
 * The last frame in the old theme. The search and the windows of settings have living parts that know only one theme, so they are
 * drawn in the new one, and this picture lies over them wherever the circle of ThemeTransition has not been.
 */
final class ThemeShot implements AutoCloseable {
    private final CloseFade frame;
    private final Matrix3x2f menu,window,pad;
    private final TrackerDialog.Widget widget;
    private final double opacity;
    private final boolean side;

    private ThemeShot(CloseFade frame,Matrix3x2f menu,Matrix3x2f window,Matrix3x2f pad,TrackerDialog.Widget widget,double opacity,boolean side) {
        this.frame=frame;
        this.menu=menu;
        this.window=window;
        this.pad=pad;
        this.widget=widget;
        this.opacity=opacity;
        this.side=side;
    }

    /** Null when nothing of this kind is open. The poses lead from the units of the menu and of the windows to the screen. */
    static ThemeShot capture(Minecraft mc,Matrix3x2f menu,TrackerDialog tracker,double top,boolean side) {
        boolean open=tracker.visible() && tracker.amount()>0 && !Double.isNaN(top);
        if (!open && !side) return null;
        var frame=CloseFade.capture(mc);
        if (frame==null) return null;
        var window=open?new Matrix3x2f(menu).translate((float)tracker.left(),(float)top).scale((float)tracker.zoom()):null;
        var pad=open && tracker.pad.visible()?new Matrix3x2f(menu).translate((float)tracker.padLeft(),(float)tracker.padTop()).scale((float)tracker.padZoom()):null;
        return new ThemeShot(frame,menu,window,pad,open?tracker.widget():null,open?tracker.amount():1,side);
    }

    void side(Minecraft mc,Matrix3x2f pose,int left,int top,int right,int bottom,Circle circle) {
        if (side) frame.outside(mc,pose,menu,left,top,right-left,bottom-top,circle,255);
    }
    void window(Minecraft mc,Matrix3x2f pose,TrackerDialog tracker,int width,int height,Circle circle) {
        if (window!=null && tracker.widget()==widget) frame.outside(mc,pose,window,0,0,width,height,circle,alpha(tracker.amount()));
    }
    void pad(Minecraft mc,Matrix3x2f pose,TrackerDialog tracker,double shown,Circle circle) {
        if (pad!=null && tracker.widget()==widget) frame.outside(mc,pose,pad,0,0,CrosshairPad.W,CrosshairPad.H,circle,alpha(shown));
    }
    private int alpha(double now) { return (int)Math.round(255*Math.clamp(now/opacity,0.,1.)); }

    @Override public void close() { frame.close(); }

    /** The circle of the new theme in the units of the pose that is drawn with. */
    static final class Circle {
        private final Matrix3x2f back=new Matrix3x2f();
        private final org.joml.Vector2f middle=new org.joml.Vector2f();
        float x,y,radius;
        Circle on(Matrix3x2f menu,Matrix3x2f pose,double size) {
            menu.transformPosition(middle.set(Menu.THEME_X,Menu.THEME_Y));
            pose.invert(back).transformPosition(middle);
            x=middle.x;
            y=middle.y;
            radius=(float)(size*menu.m00()/pose.m00());
            return this;
        }
        /** Half of the width of the circle in this row. */
        double half(double row) { return Math.sqrt(Math.max(0,radius*radius-(row-y)*(row-y))); }
    }
}
