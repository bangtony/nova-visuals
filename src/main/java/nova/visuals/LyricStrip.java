package nova.visuals;

import java.awt.Graphics2D;
import org.joml.Matrix3x2f;

/** A strip of seven ready lines. Move the quads, never repaint for motion or for a change of theme. */
final class LyricStrip {
    static final int W=240;
    private static final int H=38,ROWS=7,MID=ROWS/2;

    /** Lay out once per track. A long verse can wrap without stretching every short one. */
    static int measure(TimedLyrics.Line[] lines) {
        var context=new java.awt.font.FontRenderContext(null,true,true);
        int[] counts=new int[W+1];
        int total=0;
        for (var line:lines) {
            String text=line.words();
            if (text.isEmpty()) continue;
            var font=HudPaint.font(Menu.SEMIBOLD,16,text);
            int width=(int)Math.ceil(font.getStringBounds(text,context).getWidth())+6;
            counts[Math.clamp(width,154,W)]++;
            total++;
        }
        int threshold=(int)Math.ceil(total*.9);
        for (int i=154;i<W;i++) if ((threshold-=counts[i])<=0) return (i+1)&~1;
        return W;
    }
    // The artwork thread fills the layout together with the glyphs. Only paper.shown()
    // publishes the completed pair to the render thread.
    private record Window(TimedLyrics.Song song,int middle,float[] widths) {}
    private final PaintedTexture paper=new PaintedTexture("lyrics",W,H*ROWS);
    private final Quads pen=new Quads();
    private double focus;
    private Window wanted;
    private double opacity;
    private final Glide span=new Glide();

    /** Use actual painted widths (including wraps). Make room just before the next line slides in. */
    float fit(TimedLyrics.Song song,double position,double dt) {
        int index=song.index(position);
        if (wanted==null || wanted.song!=song || Math.abs(index-wanted.middle)>=2)
            wanted=new Window(song,index,new float[ROWS]);
        var request=wanted;
        if (!paper.shows(request)) paper.request(request,g->paint(g,request));
        var visible=(Window)paper.shown();
        if (visible==null || visible.song!=song || Math.abs(index-visible.middle)>2) {
            span.set(song.width());
            return (float)span.at;
        }
        float target=visibleWidth(visible,index,position);
        if (opacity==0 || Math.abs(index-focus)>2) span.set(target);
        else span.go(target,dt,target>span.at?24:12);
        return (float)span.at;
    }

    private static float visibleWidth(Window visible,int index,double position) {
        var song=visible.song;
        int center=index-visible.middle+MID;
        boolean soon=index+1<song.lines().length && song.lines()[index+1].time()-position<.32;
        float target=80;
        for (int i=Math.max(0,center-1);i<=Math.min(ROWS-1,center+(soon?2:1));i++) {
            float width=visible.widths[i];
            if (width==0) continue;
            boolean active=i==center || soon && i==center+1;
            target=Math.max(target,active?width+3:width*.90f+8);
        }
        return Math.min(song.width(),target);
    }

    void draw(Matrix3x2f pose,TimedLyrics.Song song,double position,double dt,int ink,double strength) {
        int index=song.index(position);
        var visible=(Window)paper.shown();
        if (visible==null || visible.song!=song || Math.abs(index-visible.middle)>2) {
            opacity=0;
            focus=index;
            return;
        }
        focus=song.focus(index,position);
        opacity=Math.min(1,opacity+dt*6);
        compose(pen,visible.widths,focus-visible.middle+MID,(float)span.at,ink);
        Quads.draw(pen.shape(),paper.setup(),pose,246,5,(int)Math.ceil(span.at),122,strength*opacity);
    }

    /** Move the entire cue, including both halves of a wrapped line, as one surface. */
    static void compose(Quads pen,float[] widths,double focus,float room,int ink) {
        pen.clear();
        for (int i=0;i<ROWS;i++) {
            float width=widths[i];
            if (width<=0) continue;
            double distance=i-focus,away=Math.abs(distance);
            if (away>=1.58) continue;
            double side=smooth(away);
            double alpha=(1-.54*side)*smooth((1.58-away)/.64);
            // Adjacent lines sit slightly farther back. The incoming one glides
            // up and left to the text baseline, without a wipe across the words.
            float inset=(float)Math.min(5*side,Math.max(0,room-width*.90));
            float scale=Math.min((float)(1-.10*side),(room-inset)/width);
            float cy=66+(float)distance*H;
            float height=H*scale,origin=cy-height*.5f;
            float top=Math.max(5,origin),bottom=Math.min(127,origin+height);
            if (bottom<=top || scale<=0) continue;
            pen.add(246+inset,top,246+inset+width*scale,bottom,0,(i+(top-origin)/height)/ROWS,
                    width/W,(i+(bottom-origin)/height)/ROWS,Quads.fade(ink,alpha));
        }
    }

    private static double smooth(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    private static int paint(Graphics2D g,Window window) {
        var lines=window.song.lines();
        int room=window.song.width()-4;
        for (int i=0;i<ROWS;i++) {
            int index=window.middle+i-MID;
            if (index<0 || index>=lines.length) continue;
            var source=lines[index];
            var text=source.words();
            if (text.isEmpty()) continue;
            var font=HudPaint.font(Menu.SEMIBOLD,16,text);
            double y=(i+.5)*H-1;
            float single=HudPaint.width(g,font,text);
            if (single<=room) {
                HudPaint.text(g,font,text,0xffffff,1,y);
                window.widths[i]=single+3;
                continue;
            }
            // Balance two lines, including scripts without spaces.
            font=font.deriveFont(14.5f);
            int split=text.length()/2,a=text.lastIndexOf(' ',split),b=text.indexOf(' ',split);
            if (a>0 || b>0) split=a<=0 || b>0 && b-split<split-a?b:a;
            if (Character.isLowSurrogate(text.charAt(split))) split--;
            for (int j=0;j<2;j++) {
                String line=(j==0?text.substring(0,split):text.substring(split)).strip();
                float width=HudPaint.width(g,font,line);
                var face=font.deriveFont(Math.clamp(font.getSize2D()*room/Math.max(width,1),12f,14.5f));
                if (HudPaint.width(g,face,line)>room) {
                    int cut=Math.min(48,line.length());
                    while (cut>0 && (Character.isHighSurrogate(line.charAt(cut-1))
                            || HudPaint.width(g,face,line.substring(0,cut)+"…")>room)) cut--;
                    line=line.substring(0,cut)+"…";
                }
                HudPaint.text(g,face,line,0xffffff,1,y+(j==0?-8.5:8.5));
                window.widths[i]=Math.max(window.widths[i],HudPaint.width(g,face,line)+3);
            }
        }
        return 1;
    }

    void release() { paper.release(); }
}
