package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A small card of glass with a living icon and a short line. A running number needs no new painting. Main thread. */
final class HudTag {
    static final int H=40;
    private static final float TEXT=17.5f,SMALL=14.5f;
    private static final Quads pen=new Quads();
    private float width,shown;
    private long last;
    private double step;

    // ---- The place under the crosshair ----
    private static float taken;
    /** A new frame: nothing is under the crosshair yet. */
    static void begin() { taken=0; }
    /** The upper edge of the next card there. The cards stand one below the other. */
    static float place(int h,float unit,float size) {
        float y=h*.5f+(22+taken)*unit;
        taken+=(H+6)*size;
        return y;
    }

    /** Appears and goes. False when nothing of it can be seen. */
    boolean follow(boolean visible) {
        long now=System.nanoTime();
        step=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        shown=HudText.toward(shown,visible,step,.14,.20);
        return shown>0;
    }
    /** Half of its width, for a card whose end has to stand still. */
    float half(String first,String second) {
        if (!HudText.ready()) return 0;
        return ((width==0?28+HudText.width(first,TEXT)+(second==null?0:23+HudText.width(second,SMALL)):width)+28)*.5f;
    }
    void rest() {
        shown=width=0;
        last=0;
    }

    /**
     * The middle of the upper edge is at x and y. The second part is smaller and behind a slash, null leaves it away.
     * The pulse from 0 to 1 lets the icon and the first part swell.
     */
    void draw(GuiGraphicsExtractor g,MenuIcon icon,String first,String second,int accent,int ink,float x,float y,float s,double opacity,float pulse) {
        if (shown==0 || opacity<=0 || !HudText.ready()) return;
        float t=HudText.smooth(shown);
        opacity*=t;
        s*=.94f+.06f*t;
        boolean light=HudSettings.style().light();
        float one=HudText.width(first,TEXT),two=second==null?0:23+HudText.width(second,SMALL),content=28+one+two;
        // A new digit moves the edges, it does not make them jump.
        width=width==0?content:width+(content-width)*(float)(1-Math.exp(-22*step));
        if (Math.abs(content-width)<.4f) width=content;
        int w=TrackerGlass.Card.TAG.fit((int)Math.ceil(width)+28);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x-w*.5f*s,y).scale(s,s);
        g.nextStratum();
        TrackerGlass.card(pose,TrackerGlass.Card.TAG,w,opacity);
        g.nextStratum();
        // Long words swell less, so that they never reach the icon or the slash.
        float at=(w-content)*.5f,cy=H*.5f,swell=Math.min(.14f,8/Math.max(1,one))*pulse;
        pen.clear();
        HudText.put(pen,first,at+28-one*.35f*swell,cy,TEXT*(1+swell),Quads.fade(ink,1));
        if (second!=null) {
            HudText.put(pen,"/",at+28+one+8.5f,cy,14,Quads.fade(HudPaint.ink(light),.34));
            HudText.put(pen,second,at+28+one+23,cy,SMALL,Quads.fade(HudPaint.dim(light),1));
        }
        HudText.draw(g,pen.shape(),-4,-4,w+8,H+8,opacity);
        HudText.icons(g,new IconLayer.Icon[]{HudText.icon(icon,at+10,cy,21*(1+.18f*pulse),accent)},-4,-4,w+8,H+8,opacity);
        pose.popMatrix();
    }
    /** The accent, easy to read on both kinds of glass. */
    static int accent(Appearance style) { return accent(style,style.visibleAccent()); }
    static int accent(Appearance style,int rgb) { return style.light()?Wings.mix(rgb&0xffffff,0x202129,.34):rgb&0xffffff; }
}
