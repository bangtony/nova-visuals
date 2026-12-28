package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.chat.GuiMessage;

/** Collect the native background pass. Draw once before vanilla starts the glyph pass. */
final class ChatGlass {
    private GuiGraphicsExtractor graphics;
    private int top,bottom,width,step,count;
    private float opacity;
    private GuiMessage previous;
    private final int[] starts=new int[100],ends=new int[100],colors=new int[100];

    static int accent() {
        var style=HudSettings.style();
        return (style.light()?style.accent():style.visibleAccent())&0xffffff;
    }

    static void sheet(GuiGraphicsExtractor g,int x,int y,int w,int h,int radius,double alpha) {
        if (w<=0 || h<=0 || alpha<.01) return;
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(x,y);
        TrackerGlass.sheet(pose,w,h,Math.min(radius,Math.min(w,h)/2),alpha,false);
        pose.popMatrix();
        g.nextStratum();
    }

    void begin(GuiGraphicsExtractor g) {
        graphics=g;
        opacity=0;
        count=0;
        previous=null;
    }

    boolean line(int base,int height,int span,float background,GuiMessage.Line line,int row,float fade) {
        if (graphics==null) return false;
        int y=base-(row+1)*height;
        if (previous==null) {
            top=y;
            width=span+12;
            step=height;
        }
        bottom=y+height;
        float alpha=fade*Math.min(1,background*2);
        opacity=Math.max(opacity,alpha);
        if (line.parent()!=previous && count<starts.length) {
            previous=line.parent();
            boolean own=Panels.CHAT_ENHANCER.highlight(previous);
            starts[count]=y;
            colors[count++]=own?Math.round(46*alpha)<<24|accent():Math.round(15*alpha)<<24|0xffffff;
        }
        ends[count-1]=bottom;
        return true;
    }

    void finish() {
        var g=graphics;
        graphics=null;
        previous=null;
        if (g==null || count==0 || opacity<.01f) return;
        var panel=Panels.CHAT_ENHANCER;
        int pad=Math.max(3,Math.min(6,step/2));
        sheet(g,-4,top-pad,width,bottom-top+2*pad,panel.radius(),opacity);
        if (panel.rows()) {
            for (int i=0;i<count;i++)
                TrackerGlass.tile(g.pose(),-2,starts[i],width-5,ends[i]-starts[i]-1,false,colors[i]);
            g.nextStratum();
        }
    }

    void clear() { graphics=null; previous=null; }
}
