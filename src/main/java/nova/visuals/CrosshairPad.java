package nova.visuals;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;

/** The window beside the crosshair settings, in which one draws a crosshair pixel by pixel. All places are its own units. */
final class CrosshairPad {
    static final int N=21,W=600,H=846,GAP=22,HEADER=TrackerDialog.HEADER;
    static final int GRID_X=106,GRID_Y=112,CELL=22,GRID=N*CELL;
    static final int TOOL_X=24,TOOL=58,TOOL_STEP=(GRID-TOOL)/6;
    static final int SV_X=24,SV_Y=600,SV_W=328,SV_H=146,HUE_Y=784;
    static final int SIDE_X=374,SIDE_W=W-24-SIDE_X,SAMPLE_H=50,SWATCH=43,SWATCH_STEP=(SIDE_W-SWATCH)/3,SWATCH_Y=664;
    static final int CLEAR_X=450;

    // What is under the cursor. Everything from CELLS on is a pixel of the drawing.
    static final int ID=90000,CLOSE=ID+1,MOVE=ID+2,CLEAR=ID+3,NOTHING=ID+4,TOOLS=ID+10,SV=ID+20,HUE=ID+21,SWATCHES=ID+30,CELLS=ID+100;
    static final int DRAW=0,ERASE=1,FILL=2,PICK=3,MIRROR=4,UNDO=5,REDO=6;
    static final MenuIcon[] ICONS={MenuIcon.BRUSH,MenuIcon.ERASER,MenuIcon.BUCKET,MenuIcon.DROPPER,MenuIcon.FLIP,MenuIcon.UNDO,MenuIcon.REDO};
    /** The last one is the accent color. */
    private static final int[] COLORS={0xffffff,0x9aa0ae,0xff3b4e,0xff8a1f,0xffd93b,0x5ee65a,0x1fd6b0,0x35c8ff,0x3b6cff,0x8b5cf6,0xff5ac8,-1};
    static final int SWATCHES_COUNT=COLORS.length;

    /** The drawing: zero is empty, everything else has a full alpha. Main thread only. */
    static int[] cells=cross();
    /** Goes up with every change of the drawing. */
    static int revision;

    private boolean open;
    private double progress;
    int hover=-1,tool;
    boolean mirror=true;
    double hue,sat,value=1;
    /** What the painting of the window depends on besides the cursor. */
    int look;

    private final ArrayDeque<int[]> before=new ArrayDeque<>(),after=new ArrayDeque<>();
    private static final int STEPS=80;
    // While a button of the mouse is held.
    private int pressed=-1,lastX,lastY;
    private boolean erasing,other;
    private int[] start;

    /** The crosshair of the game, to begin with. */
    private static int[] cross() {
        var out=new int[N*N];
        for (int i=-4;i<=4;i++) out[N/2*N+N/2+i]=out[(N/2+i)*N+N/2]=0xffffffff;
        return out;
    }

    private static int far,farOf=-1;
    /** How many pixels the drawing goes away from its middle, but at least as far as the one of the game. */
    static int reach() {
        if (farOf==revision) return far;
        farOf=revision;
        far=4;
        for (int i=0;i<cells.length;i++)
            if (cells[i]!=0) far=Math.max(far,Math.max(Math.abs(i%N-N/2),Math.abs(i/N-N/2)));
        return far;
    }

    boolean isOpen() { return open; }
    boolean visible() { return open || progress>0; }
    void open() { open=true; }
    void close() {
        release();
        open=false;
        hover=-1;
    }
    double amount() { return ThemeTransition.radiusFraction(progress); }
    void advance(double dt,boolean ready) { progress=Math.clamp(progress+(open?ready?dt/.195:0:-dt/.135),0,1); }

    /** The other button of the mouse is held. */
    boolean erasing() { return pressed>=CELLS && other; }
    boolean canUndo() { return !before.isEmpty(); }
    boolean canRedo() { return !after.isEmpty(); }
    int rgb() { return Color.HSBtoRGB((float)hue,(float)sat,(float)value)&0xffffff; }
    private void rgb(int color) {
        var hsv=Color.RGBtoHSB(color>>16&255,color>>8&255,color&255,null);
        if (hsv[1]>0) hue=hsv[0];
        sat=hsv[1];
        value=hsv[2];
        look++;
    }
    static int swatch(int i) { return (COLORS[i]<0?HudSettings.style().visibleAccent():COLORS[i])&0xffffff; }
    static int swatchX(int i) { return SIDE_X+i%4*SWATCH_STEP; }
    static int swatchY(int i) { return SWATCH_Y+i/4*(SWATCH+8); }
    static int toolY(int i) { return GRID_Y+i*TOOL_STEP; }

    int hit(double x,double y) {
        if (!open || x<0 || y<0 || x>W || y>H) return -1;
        if (y<HEADER) return x>=W-80?CLOSE:Math.abs(x-CLEAR_X)<=60?CLEAR:MOVE;
        if (x>=GRID_X && y>=GRID_Y && x<GRID_X+GRID && y<GRID_Y+GRID) return CELLS+(int)((y-GRID_Y)/CELL)*N+(int)((x-GRID_X)/CELL);
        if (x>=TOOL_X-6 && x<TOOL_X+TOOL+6)
            for (int i=0;i<ICONS.length;i++) if (y>=toolY(i) && y<=toolY(i)+TOOL) return TOOLS+i;
        if (x>=SV_X-10 && x<=SV_X+SV_W+10) {
            if (y>=SV_Y-8 && y<=SV_Y+SV_H+8) return SV;
            if (Math.abs(y-HUE_Y)<=24) return HUE;
        }
        for (int i=0;i<COLORS.length;i++)
            if (x>=swatchX(i)-3 && x<swatchX(i)+SWATCH+3 && y>=swatchY(i)-3 && y<swatchY(i)+SWATCH+3) return SWATCHES+i;
        return NOTHING;
    }

    /** The other button of the mouse always erases. */
    void press(int id,double x,double y,boolean other) {
        pressed=id;
        this.other=other;
        if (id>=CELLS) {
            erasing=other || tool==ERASE;
            lastX=(id-CELLS)%N;
            lastY=(id-CELLS)/N;
            if (!other && tool==PICK) {
                int color=cells[id-CELLS];
                if (color!=0) rgb(color);
                tool=DRAW;
                look++;
                pressed=-1;
                UiSounds.play(UiSounds.Kind.CLICK);
                return;
            }
            start=cells;
            cells=cells.clone();
            if (!other && tool==FILL) each(lastX,lastY,this::flood);
            else each(lastX,lastY,this::dab);
            revision++;
        } else if (id==SV || id==HUE) drag(x,y);
        else if (id>=SWATCHES) {
            rgb(swatch(id-SWATCHES));
            if (tool!=FILL) tool=DRAW;
            UiSounds.play(UiSounds.Kind.CLICK);
        } else if (id>=TOOLS) {
            int i=id-TOOLS;
            if (i==UNDO) undo();
            else if (i==REDO) redo();
            else {
                if (i==MIRROR) mirror=!mirror;
                else tool=i;
                look++;
                UiSounds.play(UiSounds.Kind.CLICK);
            }
        } else if (id==CLEAR) {
            start=cells;
            cells=new int[N*N];
            revision++;
            UiSounds.play(UiSounds.Kind.CLICK);
        } else if (id==CLOSE) close();
    }
    void drag(double x,double y) {
        if (pressed==SV) {
            sat=Math.clamp((x-SV_X)/SV_W,0,1);
            value=1-Math.clamp((y-SV_Y)/SV_H,0,1);
            look++;
        } else if (pressed==HUE) {
            hue=Math.clamp((x-SV_X)/SV_W,0,1);
            look++;
        } else if (pressed>=CELLS && (erasing || tool==DRAW)) {
            // A fast hand skips pixels, so the way between two events is drawn as a line.
            int nx=(int)Math.floor((x-GRID_X)/CELL),ny=(int)Math.floor((y-GRID_Y)/CELL),steps=Math.max(Math.abs(nx-lastX),Math.abs(ny-lastY));
            for (int i=1;i<=steps;i++) each(lastX+Math.round((nx-lastX)*i/(float)steps),lastY+Math.round((ny-lastY)*i/(float)steps),this::dab);
            lastX=nx;
            lastY=ny;
            if (steps>0) revision++;
        }
    }
    void release() {
        pressed=-1;
        if (start==null) return;
        if (!Arrays.equals(start,cells)) {
            before.push(start);
            if (before.size()>STEPS) before.removeLast();
            after.clear();
            HudSettings.save();
        }
        start=null;
        look++;
    }
    void undo() { step(before,after); }
    void redo() { step(after,before); }
    private void step(ArrayDeque<int[]> from,ArrayDeque<int[]> to) {
        if (from.isEmpty() || start!=null) return;
        to.push(cells);
        cells=from.pop();
        revision++;
        look++;
        HudSettings.save();
        UiSounds.play(UiSounds.Kind.CLICK);
    }

    private interface Cell { void at(int x,int y); }
    /** The pixel itself and, with the mirror, its places on the other sides. */
    private void each(int x,int y,Cell action) {
        action.at(x,y);
        if (!mirror) return;
        int mx=N-1-x,my=N-1-y;
        if (mx!=x) action.at(mx,y);
        if (my!=y) action.at(x,my);
        if (mx!=x && my!=y) action.at(mx,my);
    }
    private void dab(int x,int y) { if (x>=0 && y>=0 && x<N && y<N) cells[y*N+x]=erasing?0:0xff000000|rgb(); }
    private void flood(int x,int y) {
        int old=cells[y*N+x],color=0xff000000|rgb();
        if (old==color) return;
        var next=new ArrayDeque<Integer>();
        next.push(y*N+x);
        while (!next.isEmpty()) {
            int at=next.pop(),cx=at%N;
            if (cells[at]!=old) continue;
            cells[at]=color;
            if (cx>0) next.push(at-1);
            if (cx<N-1) next.push(at+1);
            if (at>=N) next.push(at-N);
            if (at<N*(N-1)) next.push(at+N);
        }
    }

    // The drawing itself is live, so that a pixel is there at once.
    private int shown=-1,aimed=-1;
    private int[] body={},aim={};
    void draw(GuiGraphicsExtractor g,double opacity) {
        if (shown!=revision) {
            shown=revision;
            int count=0;
            var out=new int[5*N*N];
            for (int y=0;y<N;y++) for (int x=0,w;x<N;x+=w) {
                int color=cells[y*N+x];
                w=1;
                if (color==0) continue;
                while (x+w<N && cells[y*N+x+w]==color) w++;
                count=add(out,count,x,y,x+w,y+1,color);
            }
            body=Arrays.copyOf(out,count);
        }
        int over=hover>=CELLS?hover-CELLS:-1,key=over<0?-1:over*2+(mirror?1:0);
        if (aimed!=key) {
            aimed=key;
            aim=over<0?new int[0]:frames(over%N,over/N);
        }
        int strength=(int)Math.round(255*opacity);
        g.nextStratum();
        CrosshairHud.rectangles(body,new Matrix3x2f(g.pose()).translate(GRID_X,GRID_Y).scale(CELL),RenderPipelines.GUI,-1,strength);
        if (aim.length==0) return;
        g.nextStratum();
        CrosshairHud.rectangles(aim,new Matrix3x2f(g.pose()).translate(GRID_X,GRID_Y).scale(CELL*.1f),RenderPipelines.GUI_INVERT,0xd0d0d0,strength);
    }
    /** Thin frames around the pixels that a click would change, in tenths of a pixel. */
    private int[] frames(int cx,int cy) {
        var out=new int[4*4*5];
        var count=new int[1];
        each(cx,cy,(x,y)->{
            int l=10*x,t=10*y;
            count[0]=add(out,count[0],l,t,l+10,t+1,-1);
            count[0]=add(out,count[0],l,t+9,l+10,t+10,-1);
            count[0]=add(out,count[0],l,t+1,l+1,t+9,-1);
            count[0]=add(out,count[0],l+9,t+1,l+10,t+9,-1);
        });
        return Arrays.copyOf(out,count[0]);
    }
    private static int add(int[] out,int at,int l,int t,int r,int b,int color) {
        out[at]=l;
        out[at+1]=t;
        out[at+2]=r;
        out[at+3]=b;
        out[at+4]=color;
        return at+5;
    }

    // One line in the settings: how many equal pixels follow each other, and their color.
    static String saved() {
        var out=new StringBuilder();
        for (int i=0,n;i<cells.length;i+=n) {
            n=1;
            while (i+n<cells.length && cells[i+n]==cells[i]) n++;
            if (i>0) out.append(',');
            out.append(n);
            if (cells[i]!=0) out.append('x').append(Integer.toHexString(cells[i]&0xffffff));
        }
        return out.toString();
    }
    static void load(String line) {
        var next=cross();
        if (line!=null) try {
            int at=0;
            var read=new int[N*N];
            for (String part:line.split(",")) {
                int x=part.indexOf('x'),n=Integer.parseInt(x<0?part:part.substring(0,x)),color=x<0?0:0xff000000|Integer.parseInt(part.substring(x+1),16)&0xffffff;
                Arrays.fill(read,at,at+n,color);
                at+=n;
            }
            if (at==read.length) next=read;
        } catch (RuntimeException ignored) { /* The one of the game. */ }
        if (Arrays.equals(next,cells)) return;
        cells=next;
        revision++;
    }
}
