package nova.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Properties;

/**
 * Widgets that hold on to other widgets. Whoever is attached keeps its place beside the other one: it moves with it, makes
 * room when it grows, and changes the side when there is no more room on the screen. HudGuides makes and removes the links.
 */
final class HudLinks {
    enum Side {
        ABOVE, BELOW, LEFT, RIGHT;
        boolean upright() { return this==ABOVE || this==BELOW; }
        Side opposite() { return values()[ordinal()^1]; }
    }
    /** Which lines of the two widgets stay together along the common side. */
    enum Line {
        START, CENTER, END,
        /** Only the corners meet: the child ends where the parent begins, or begins where it ends. */
        BEFORE, AFTER
    }
    /** Between two attached widgets that do not flow together, in units of EnemyHud.unit. */
    static final float GAP=12;
    private static final String KEY="attach.";

    static final class Link {
        final String child,parent;
        final Side side;
        final Line line;
        /** Along the common side, from the line, in units. */
        final double offset;
        /** The side of this moment. */
        Side now;
        // From the middle of the parent to the middle of the child.
        private final Glide dx=new Glide(),dy=new Glide();
        // Where the two would have put it in the last frame, and on which side.
        private double aimX=Double.NaN,aimY;
        private Side aimed;
        private long last;
        // For the button between the two, see HudGuides.
        double shown,grown;
        /** From two cards to one piece of glass, see HudMerge. */
        double merged;
        /** Taken away by hand. The glass between the two only tears. */
        private boolean loose;

        private Link(String child,String parent,Side side,Line line,double offset) {
            this.child=child;
            this.parent=parent;
            this.side=now=side;
            this.line=line;
            this.offset=offset;
        }
    }

    private HudLinks() {}

    /** Parents stand before their children. */
    private static final ArrayList<Link> links=new ArrayList<>();

    static boolean none() { return links.isEmpty(); }
    static int size() { return links.size(); }
    static Link get(int i) { return links.get(i); }
    static Link of(String child) {
        for (int i=0;i<links.size();i++) if (links.get(i).child.equals(child)) return links.get(i);
        return null;
    }
    /** Whether the first one is held by the second one, directly or through others. */
    static boolean under(String id,String above) {
        for (var link=of(id);link!=null;link=of(link.parent)) if (link.parent.equals(above)) return true;
        return false;
    }
    /** The widget that moves the whole group. */
    static HudPiece root(HudPiece piece) {
        for (var link=of(piece.id);link!=null;link=of(piece.id)) {
            var parent=HudPiece.shown(link.parent);
            if (parent==null) break;
            piece=parent;
        }
        return piece;
    }

    /** By hand: the child goes its own way at once. */
    static void free(String child) {
        for (var piece:HudPiece.FIXED) if (piece.id.equals(child)) piece.pins=0;
        var link=of(child);
        links.remove(link);
        if (link!=null) part(link,true);
        loosen(child);
    }
    /** The two move apart and stand beside each other from then on. */
    static void separate(String child) {
        var link=of(child);
        links.remove(link);
        if (link!=null) part(link,false);
    }
    private static void part(Link link,boolean loose) {
        if (link.merged<=0) return;
        link.loose=loose;
        parting.add(link);
    }
    /** Nobody moves this widget any more but the hand. */
    static void loosen(String id) { for (int i=0;i<parting.size();i++) if (parting.get(i).child.equals(id) || parting.get(i).parent.equals(id)) parting.get(i).loose=true; }

    // Those that have just been separated, and the one that would come if the hand let go now.
    private static final ArrayList<Link> parting=new ArrayList<>();
    private static Link offer;

    /** Shows that the two would hold together. Null ends it. */
    static void offer(HudPiece child,HudPiece parent,Side side,double dt) {
        if (offer!=null && (parent==null || !offer.child.equals(child.id) || !offer.parent.equals(parent.id) || offer.side!=side)) {
            part(offer,true);
            offer=null;
        }
        if (parent==null || child==HudPiece.TOASTS || !HudSettings.merge()) return;
        if (offer==null) offer=new Link(child.id,parent.id,side,Line.CENTER,0);
        offer.merged=Math.min(.55,offer.merged+dt/.3);
    }

    /** Which way an attached widget grows, so that the edge at the other one stays: 1 down, -1 up, 0 both. Otherwise the given one. */
    static int grows(String child,int alone) {
        var link=of(child);
        if (link==null || HudPiece.shown(link.parent)==null) return alone;
        return switch(link.now) {
            case BELOW -> 1;
            case ABOVE -> -1;
            default -> switch(link.line) {
                case START,AFTER -> 1;
                case END,BEFORE -> -1;
                case CENTER -> 0;
            };
        };
    }

    /** The room to the edge of the screen. An attached widget keeps its place at the other one instead. */
    static float margin(HudPiece piece,float alone) {
        if (piece.pins!=0) return 0;
        var link=of(piece.id);
        return link==null || HudPiece.shown(link.parent)==null?alone:0;
    }

    /** Whether some widgets flow together now. */
    static boolean merging() { return !links.isEmpty() || !parting.isEmpty() || offer!=null; }
    static void merge(java.util.function.Consumer<Link> out) {
        for (int i=0;i<links.size();i++) if (links.get(i).merged>0) out.accept(links.get(i));
        for (int i=0;i<parting.size();i++) out.accept(parting.get(i));
        if (offer!=null && offer.merged>0) out.accept(offer);
    }
    /** First the gap closes, a moment later the glass grows together. */
    static double closes(double merged) {
        double t=Math.clamp(merged/.62,0,1);
        return t*t*(3-2*t);
    }

    /** From now on the child stays where it stands at this moment, seen from the parent. */
    static void attach(HudPiece child,HudPiece parent,Side side,double x,double y,int w,int h) {
        if (child==parent || under(parent.id,child.id)) return;
        free(child.id);
        double far=side.upright()?x-parent.x(w,h):y-parent.y(w,h);
        double spare=side.upright()?(parent.wide(w,h)-child.wide(w,h))*.5:(parent.high(w,h)-child.high(w,h))*.5;
        double apart=side.upright()?(parent.wide(w,h)+child.wide(w,h))*.5:(parent.high(w,h)+child.high(w,h))*.5;
        var line=Math.abs(far)<1?Line.CENTER:Math.abs(far+spare)<1?Line.START:Math.abs(far-spare)<1?Line.END:
                Math.abs(far+apart)<1?Line.BEFORE:Math.abs(far-apart)<1?Line.AFTER:null;
        var link=new Link(child.id,parent.id,side,line==null?Line.CENTER:line,line==null?far/EnemyHud.unit(w,h):0);
        // From the place under the hand it glides to its own.
        link.dx.set(child.x(w,h)-parent.x(w,h));
        link.dy.set(child.y(w,h)-parent.y(w,h));
        link.last=System.nanoTime();
        if (offer!=null) link.merged=offer.merged;
        offer=null;
        parting.removeIf(one->one.child.equals(child.id));
        add(link);
    }
    private static void add(Link link) {
        links.add(link);
        links.sort(Comparator.comparingInt(one->depth(one.child)));
    }
    private static int depth(String id) {
        int depth=0;
        for (var link=of(id);link!=null;link=of(link.parent)) depth++;
        return depth;
    }

    /** Puts every attached widget beside the one that holds it. While that one cannot be seen, it stays where it is. */
    static void follow(int w,int h) {
        if (links.isEmpty() && parting.isEmpty()) return;
        long now=System.nanoTime();
        for (int i=0;i<links.size();i++) follow(links.get(i),HudSettings.merge()?1:0,now,w,h);
        for (int i=parting.size()-1;i>=0;i--) {
            var link=parting.get(i);
            follow(link,0,now,w,h);
            if (link.merged>0) continue;
            parting.remove(i);
            // The place where it stands now is its own.
            if (!link.loose) HudSettings.save();
        }
    }
    private static void follow(Link link,int merged,long now,int w,int h) {
        var parent=HudPiece.shown(link.parent);
        var child=parent==null?null:HudPiece.shown(link.child);
        if (child==null) {
            link.last=0;
            if (merged==0) link.merged=0;
            return;
        }
        // The cards come and go, so they keep the glass for themselves.
        if (child==HudPiece.TOASTS) merged=0;
        double dt=(now-link.last)*1e-9;
        boolean begins=link.last==0 || dt>.5;
        link.last=now;
        if (begins) link.merged=merged;
        else link.merged=merged>link.merged?Math.min(merged,link.merged+dt/.46):Math.max(merged,link.merged-dt/.4);
        if (link.loose) return;
        float gap=(float)(GAP*EnemyHud.unit(w,h)*(1-closes(link.merged)));
        float px=parent.x(w,h),py=parent.y(w,h),pw=parent.wide(w,h),ph=parent.high(w,h),cw=child.wide(w,h),ch=child.high(w,h);
        boolean upright=link.side.upright();
        float middle=upright?py:px,half=upright?ph*.5f:pw*.5f,room=gap+(upright?ch:cw),end=upright?h:w;
        boolean before=link.side==Side.ABOVE || link.side==Side.LEFT;
        float front=middle-half-room,behind=end-middle-half-room;
        link.now=before?front<0 && behind>=0?link.side.opposite():link.side:behind<0 && front>=0?link.side.opposite():link.side;
        double across=(half+gap+(upright?ch:cw)*.5)*(link.now==Side.ABOVE || link.now==Side.LEFT?-1:1);
        double spare=upright?(pw-cw)*.5:(ph-ch)*.5;
        double apart=upright?(pw+cw)*.5:(ph+ch)*.5;
        double along=link.offset*EnemyHud.unit(w,h)+switch(link.line) {
            case START -> -spare;
            case CENTER -> 0;
            case END -> spare;
            case BEFORE -> -apart;
            case AFTER -> apart;
        };
        double x=upright?along:across,y=upright?across:along;
        if (begins) {
            link.dx.set(x);
            link.dy.set(y);
        } else {
            // While one of the two unfolds or gets another size, their edges stay together, or the glass between them would
            // tear. Two separate cards may glide over a jump, and everyone glides to another side.
            double step=link.merged>0?Double.MAX_VALUE:10*EnemyHud.unit(w,h);
            if (link.aimed==link.now && Math.abs(x-link.aimX)<step && Math.abs(y-link.aimY)<step) {
                link.dx.at+=x-link.aimX;
                link.dy.at+=y-link.aimY;
            }
            link.dx.go(x,dt,32);
            link.dy.go(y,dt,32);
        }
        link.aimX=x;
        link.aimY=y;
        link.aimed=link.now;
        child.place(px+link.dx.at,py+link.dy.at,w,h);
    }

    static void load(Properties values) {
        for (var piece:HudPiece.FIXED) {
            int bits=0;
            try { bits=Integer.parseInt(values.getProperty("screenPin."+piece.id,"0")); }
            catch (NumberFormatException ignored) {}
            piece.pins=bits>=0 && bits<16 && (bits&3)!=3 && (bits&12)!=12 && !values.containsKey(KEY+piece.id)?bits:0;
        }
        links.clear();
        parting.clear();
        offer=null;
        for (String key:values.stringPropertyNames()) {
            if (!key.startsWith(KEY)) continue;
            String child=key.substring(KEY.length());
            String[] parts=values.getProperty(key).split(",");
            try {
                var link=new Link(child,parts[0],Side.valueOf(parts[1]),Line.valueOf(parts[2]),Double.parseDouble(parts[3]));
                if (Double.isFinite(link.offset) && !child.equals(link.parent) && of(child)==null && !under(link.parent,child)) add(link);
            } catch(IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) { /* Only this one is lost. */ }
        }
    }
    static void save(Properties values) {
        for (var piece:HudPiece.FIXED) if (piece.pins!=0) values.setProperty("screenPin."+piece.id,Integer.toString(piece.pins));
        for (var link:links) values.setProperty(KEY+link.child,link.parent+","+link.side+","+link.line+","+link.offset);
    }
}
