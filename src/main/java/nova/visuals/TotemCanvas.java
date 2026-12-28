package nova.visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The totem that is being drawn: its pixels, the tools and the way back. Main thread. */
final class TotemCanvas {
    static final int PENCIL=0,ERASER=1,BUCKET=2,DROPPER=3;
    static final int[] SIZES={1,2,4};
    static final int[] COLORS={0x17131f,0x4a4657,0x8f8c9e,0xd3d2dc,0xffffff,0x6b3f2a,0xb97a4b,0xf0bd8e,
            0xd8363f,0xff8a34,0xffd04a,0x4fbf5b,0x2fb8a8,0x3f8cf0,0x7a4be0,0xf078b4};
    private static final int S=Totems.SIDE,BACK=80;
    /** What the player has chosen last stays for the next totem. */
    static int tool=PENCIL,size=1;
    static boolean mirror=true;
    static float hue=.72f,sat=.70f,value=.88f;

    /** The one it was made from. Null for a new one. */
    Totems.Totem totem;
    final int[] pixels;
    /** How much of every pixel is there. A new one grows, one that was wiped away shrinks. */
    final float[] grown=new float[Totems.PIXELS];
    private final int[] seen;
    private final ArrayDeque<int[]> before=new ArrayDeque<>(),after=new ArrayDeque<>();
    private int[] held;
    private int lastX=-1,lastY;
    boolean changed;
    /** The scene has not shown the last pixels yet. */
    boolean moved=true;
    /** Counts everything that can be seen in the controls. */
    int revision;

    TotemCanvas(Totems.Totem totem,int[] from) {
        this.totem=totem;
        pixels=from==null?new int[Totems.PIXELS]:from.clone();
        seen=pixels.clone();
        for (int i=0;i<Totems.PIXELS;i++) grown[i]=pixels[i]==0?0:1;
    }
    static int color() { return java.awt.Color.HSBtoRGB(hue,sat,value)|0xff000000; }
    static void color(int rgb) {
        var hsv=java.awt.Color.RGBtoHSB(rgb>>16&255,rgb>>8&255,rgb&255,null);
        if (hsv[1]>0 && hsv[2]>0) hue=hsv[0];
        sat=hsv[1];
        value=hsv[2];
    }
    boolean empty() {
        for (int c:pixels) if (c!=0) return false;
        return true;
    }
    boolean undoes() { return !before.isEmpty(); }
    boolean redoes() { return !after.isEmpty(); }

    /** The upper left pixel of the brush whose middle is at this place. */
    static int corner(double at,int size) { return (int)Math.floor(at-(size-1)*.5); }

    void begin(double x,double y) {
        held=pixels.clone();
        lastX=-1;
        go(x,y);
    }
    void go(double x,double y) {
        if (held==null) return;
        int brush=tool==BUCKET || tool==DROPPER?1:SIZES[size],px=corner(x,brush),py=corner(y,brush);
        if (lastX<0) {
            lastX=px;
            lastY=py;
        } else if (px==lastX && py==lastY || tool==BUCKET) return;
        if (tool==DROPPER) {
            if (inside(px,py) && pixels[py*S+px]!=0) {
                color(pixels[py*S+px]);
                revision++;
            }
        } else if (tool==BUCKET) {
            if (!inside(px,py)) return;
            fill(px,py);
            if (mirror) fill(S-1-px,py);
        } else {
            // A quick hand leaves no holes.
            int steps=Math.max(Math.abs(px-lastX),Math.abs(py-lastY));
            for (int i=0;i<=steps;i++) {
                double part=steps==0?0:i/(double)steps;
                stamp((int)Math.round(lastX+(px-lastX)*part),(int)Math.round(lastY+(py-lastY)*part),brush);
            }
        }
        lastX=px;
        lastY=py;
    }
    /** True when the stroke has changed something. */
    boolean end() {
        var last=held;
        held=null;
        if (last==null || java.util.Arrays.equals(last,pixels)) return false;
        remember(last);
        return true;
    }
    private void remember(int[] last) {
        before.push(last);
        while (before.size()>BACK) before.removeLast();
        after.clear();
        changed=true;
        revision++;
    }
    private static boolean inside(int x,int y) { return x>=0 && y>=0 && x<S && y<S; }
    private void stamp(int left,int top,int brush) {
        int c=tool==ERASER?0:color();
        for (int y=top;y<top+brush;y++) for (int x=left;x<left+brush;x++) {
            if (!inside(x,y)) continue;
            pixels[y*S+x]=c;
            if (mirror) pixels[y*S+S-1-x]=c;
        }
    }
    private void fill(int x,int y) {
        int from=pixels[y*S+x],to=color();
        if (from==to) return;
        var next=new ArrayDeque<Integer>();
        next.add(y*S+x);
        pixels[y*S+x]=to;
        while (!next.isEmpty()) {
            int at=next.poll(),cx=at%S,cy=at/S;
            for (int k=0;k<4;k++) {
                int nx=cx+(k==0?1:k==1?-1:0),ny=cy+(k==2?1:k==3?-1:0);
                if (!inside(nx,ny) || pixels[ny*S+nx]!=from) continue;
                pixels[ny*S+nx]=to;
                next.add(ny*S+nx);
            }
        }
    }
    void undo() { swap(before,after); }
    void redo() { swap(after,before); }
    private void swap(ArrayDeque<int[]> from,ArrayDeque<int[]> to) {
        if (held!=null || from.isEmpty()) return;
        to.push(pixels.clone());
        System.arraycopy(from.pop(),0,pixels,0,pixels.length);
        changed=true;
        revision++;
    }
    /** Everything at once: nothing, or a picture of the player. */
    void all(int[] next) {
        var last=pixels.clone();
        if (next==null) java.util.Arrays.fill(pixels,0);
        else System.arraycopy(next,0,pixels,0,pixels.length);
        if (!java.util.Arrays.equals(last,pixels)) remember(last);
    }
    /** The colors that are on it the most, for the palette. */
    List<Integer> used(int most) {
        var count=new java.util.HashMap<Integer,Integer>();
        for (int c:pixels) if (c!=0) count.merge(c&0xffffff,1,Integer::sum);
        var list=new ArrayList<>(count.entrySet());
        list.sort((a,b)->a.getValue().equals(b.getValue())?a.getKey()-b.getKey():b.getValue()-a.getValue());
        var out=new ArrayList<Integer>();
        for (int i=0;i<Math.min(most,list.size());i++) out.add(list.get(i).getKey());
        return List.copyOf(out);
    }

    /** What the scene shows of it. True while something still moves. */
    boolean grow(double dt) {
        boolean moved=false;
        float step=(float)(dt/.15);
        for (int i=0;i<Totems.PIXELS;i++) {
            float goal=pixels[i]==0?0:1;
            if (pixels[i]!=0 && seen[i]!=pixels[i]) {
                seen[i]=pixels[i];
                // Another color comes with a small step out of the plate.
                if (grown[i]>.55f) grown[i]=.55f;
                moved=true;
            }
            if (grown[i]!=goal) {
                grown[i]=goal>grown[i]?Math.min(goal,grown[i]+step):Math.max(goal,grown[i]-step);
                moved=true;
            }
        }
        return moved;
    }
    int shown(int i) {
        float a=grown[i];
        return seen[i]&0xffffff|Math.round(255*a*a*(3-2*a))<<24;
    }
}
