package nova.visuals;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import nova.visuals.HudLinks.Side;

/**
 * Moves the widgets. With Shift held it shows lines of the screen and of the other widgets, and the widget is drawn softly to
 * the nearest ones. Beside another widget it can be let go to stay attached, see HudLinks. A small chain between the two
 * separates them again.
 */
final class HudGuides {
    private HudGuides() {}

    // What the hand holds. All places are middles in pixels of the GUI.
    private static HudPiece piece,subject;
    private static int width,height;
    private static double mouseX,mouseY,startX,startY,fromX,fromY;
    private static boolean guiding,dragged;
    private static long last;
    // From the hand to the line.
    private static final Glide pullX=new Glide(),pullY=new Glide();
    private static double targetX,targetY;
    // The widget beside which it would be attached.
    private static HudPiece join;
    private static Side side;
    private static boolean corner;

    private static final ArrayList<HudPiece> others=new ArrayList<>();
    private static final ArrayList<Guide> guides=new ArrayList<>();

    static boolean guiding() { return guiding; }

    static void grab(HudPiece taken,double mx,double my,int w,int h) {
        piece=taken;
        width=w;
        height=h;
        mouseX=mx;
        mouseY=my;
        guiding=dragged=false;
        join=null;
        HudLinks.loosen(taken.id);
        hold(HudLinks.root(taken));
    }
    private static void hold(HudPiece moved) {
        subject=moved;
        startX=mouseX;
        startY=mouseY;
        fromX=moved.x(width,height);
        fromY=moved.y(width,height);
        pullX.set(0);
        pullY.set(0);
    }
    static void drag(double mx,double my) {
        dragged=true;
        mouseX=mx;
        mouseY=my;
        apply(0);
    }
    static void drop() {
        if (piece!=null && guiding && join!=null) {
            HudLinks.attach(piece,join,side,targetX,targetY,width,height);
            HudSettings.save();
        }
        cancel();
    }
    static void cancel() {
        HudLinks.offer(null,null,null,0);
        piece=subject=null;
        guiding=false;
    }

    /** Once a frame, before the widgets are drawn. */
    static void update(int w,int h) {
        long now=System.nanoTime();
        double dt=Math.min((now-last)*1e-9,.05);
        last=now;
        width=w;
        height=h;
        apply(dt);
        for (var guide:guides) guide.seen=false;
        if (guiding) lines(true);
        for (int i=guides.size()-1;i>=0;i--) {
            var guide=guides.get(i);
            guide.alpha+=((guide.seen?guide.wanted:0)-guide.alpha)*(1-Math.exp(-dt*(guide.seen?15:20)));
            guide.bright+=((guide.seen && guide.active?1:0)-guide.bright)*(1-Math.exp(-dt*22));
            if (!guide.seen && guide.alpha<.01) guides.remove(i);
        }
        frame+=((guiding?1:0)-frame)*(1-Math.exp(-dt*16));
        hint+=((piece!=null && !guiding?1:0)-hint)*(1-Math.exp(-dt*(piece!=null?7:18)));
        boolean beside=guiding && join!=null;
        HudLinks.offer(piece,beside?join:null,side,dt);
        if (beside) {
            bondJoin=join;
            bondSide=side;
        }
        bond+=((beside?1:0)-bond)*(1-Math.exp(-dt*17));
        gone=Math.max(0,gone-dt/.24);
        advance=dt;
    }

    private static void apply(double dt) {
        if (piece==null) return;
        boolean shift=Minecraft.getInstance().hasShiftDown();
        if (shift!=guiding) {
            guiding=shift;
            if (shift && HudLinks.of(piece.id)!=null) {
                // With Shift it leaves its group and can go to another place.
                HudLinks.free(piece.id);
                HudSettings.save();
            }
        }
        var moved=guiding?piece:HudLinks.root(piece);
        if (moved!=subject) hold(moved);
        double x=fromX+mouseX-startX,y=fromY+mouseY-startY;
        targetX=x;
        targetY=y;
        join=null;
        if (guiding) snap();
        if (dt>0) {
            pullX.go(targetX-x,dt,30);
            pullY.go(targetY-y,dt,30);
        }
        // A click without a drag must not rewrite the pin, especially above the chat input.
        if (dragged || guiding) subject.move(x+pullX.at,y+pullY.at,width,height);
        HudLinks.follow(width,height);
    }

    // The lines.

    /** What a line belongs to: how far it reaches in units, how it yields to others, and how bright it is while nothing stands on it. */
    private enum Kind {
        CENTER(11,.4,.8), MARGIN(8,.8,.5), THIRD(6,1,.46), HOTBAR(6,1,.5), WIDGET(8,.7,0), MIRROR(5,1.4,0);
        final float reach;
        final double weight,alpha;
        Kind(float reach,double weight,double alpha) {
            this.reach=reach;
            this.weight=weight;
            this.alpha=alpha;
        }
    }
    private static final class Guide {
        final boolean upright;
        final Kind kind;
        final HudPiece source;
        final int part;
        float at,from,to;
        // The dots: on the other widget and on this one.
        float far,near;
        double alpha,bright,wanted;
        boolean seen,active;
        Guide(boolean upright,Kind kind,HudPiece source,int part) {
            this.upright=upright;
            this.kind=kind;
            this.source=source;
            this.part=part;
        }
    }
    private static Guide guide(boolean upright,Kind kind,HudPiece source,int part) {
        for (int i=0;i<guides.size();i++) {
            var guide=guides.get(i);
            if (guide.upright==upright && guide.kind==kind && guide.source==source && guide.part==part) return guide;
        }
        var guide=new Guide(upright,kind,source,part);
        guides.add(guide);
        return guide;
    }

    // The best line of the search, for both directions.
    private static double score,shift;
    private static float unit,wide,high;

    private static void snap() {
        unit=EnemyHud.unit(width,height);
        wide=piece.wide(width,height);
        high=piece.high(width,height);
        others.clear();
        for (int i=0;i<HudPiece.FIXED.size();i++) other(HudPiece.FIXED.get(i));
        var potions=PotionHud.panels();
        for (int i=0;i<potions.size();i++) other(potions.get(i).piece);
        inside();
        beside();
        if (join==null || !side.upright()) targetY+=nearest(false);
        if (join==null || side.upright() && !corner) targetX+=nearest(true);
        inside();
    }
    /** Nothing leads it off the screen. */
    private static void inside() {
        targetX=Math.clamp(targetX,Math.min(wide*.5,width*.5),Math.max(width-wide*.5,width*.5));
        targetY=Math.clamp(targetY,Math.min(high*.5,height*.5),Math.max(height-high*.5,height*.5));
    }
    private static void other(HudPiece one) { if (one!=piece && one!=HudPiece.TOASTS && one.shown() && !HudLinks.under(one.id,piece.id)) others.add(one); }

    /** Looks for the side of another widget that is close enough to attach to. */
    private static void beside() {
        double best=22*unit;
        float gap=HudLinks.GAP*unit;
        double l=targetX-wide*.5,r=l+wide,t=targetY-high*.5,b=t+high,to=0,sideways=0;
        corner=false;
        for (int i=0;i<others.size();i++) {
            var one=others.get(i);
            float ow=one.wide(width,height),oh=one.high(width,height),ol=one.x(width,height)-ow*.5f,ot=one.y(width,height)-oh*.5f;
            double alongX=Math.min(r,ol+ow)-Math.max(l,ol),alongY=Math.min(b,ot+oh)-Math.max(t,ot);
            for (var next:SIDES) {
                boolean upright=next.upright();
                double along=upright?alongX:alongY,least=Math.min(34*unit,.4*(upright?Math.min(wide,ow):Math.min(high,oh)));
                // With so little in common only the corners hold together. Then one card stands above the other.
                boolean corners=upright && along<least && along>-26*unit;
                if (along<least && !corners) continue;
                double slide=!corners?targetX:targetX>ol+ow*.5?ol+ow+wide*.5:ol-wide*.5;
                double place=switch(next) {
                    case ABOVE -> ot-gap-high*.5;
                    case BELOW -> ot+oh+gap+high*.5;
                    case LEFT -> ol-gap-wide*.5;
                    case RIGHT -> ol+ow+gap+wide*.5;
                };
                double half=upright?high*.5:wide*.5,far=Math.max(Math.abs(place-(upright?targetY:targetX)),Math.abs(slide-targetX)*.8);
                if (far>=best || place<half || place>(upright?height:width)-half) continue;
                if (corners && (slide<wide*.5 || slide>width-wide*.5)) continue;
                best=far;
                join=one;
                side=next;
                to=place;
                corner=corners;
                sideways=slide;
            }
        }
        if (join==null) return;
        if (corner) targetX=sideways;
        if (side.upright()) targetY=to;
        else targetX=to;
    }
    private static final Side[] SIDES=Side.values();

    /** How far the widget is from the nearest line. */
    private static double nearest(boolean upright) {
        score=9;
        shift=0;
        axis=upright;
        lines(false);
        return shift;
    }
    private static boolean axis;

    /** Goes through all lines: either looks for the nearest one, or keeps what is to be drawn. */
    private static void lines(boolean show) {
        for (int turn=0;turn<2;turn++) {
            boolean upright=turn==0;
            if (!show && upright!=axis) continue;
            float size=upright?width:height,margin=16*unit;
            line(show,upright,Kind.CENTER,null,1,size*.5f,1);
            line(show,upright,Kind.THIRD,null,0,size/3f,1);
            line(show,upright,Kind.THIRD,null,2,size*2/3f,1);
            line(show,upright,Kind.MARGIN,null,0,margin,0);
            line(show,upright,Kind.MARGIN,null,2,size-margin,2);
            if (upright) {
                // Both ends of the hotbar.
                line(show,true,Kind.HOTBAR,null,0,size*.5f-91,0);
                line(show,true,Kind.HOTBAR,null,2,size*.5f+91,2);
            }
            for (int i=0;i<others.size();i++) {
                var one=others.get(i);
                float middle=upright?one.x(width,height):one.y(width,height),half=(upright?one.wide(width,height):one.high(width,height))*.5f;
                for (int part=0;part<3;part++) {
                    line(show,upright,Kind.WIDGET,one,part,middle+(part-1)*half,part);
                    // The same place on the other half of the screen.
                    if (upright) line(show,true,Kind.MIRROR,one,part,size-middle-(part-1)*half,2-part);
                }
            }
        }
    }
    /** The anchor is the part of the moved widget that goes to this line: its beginning, its middle or its end. */
    private static void line(boolean show,boolean upright,Kind kind,HudPiece source,int part,float at,int anchor) {
        double own=(upright?targetX:targetY)+(anchor-1)*(upright?wide:high)*.5,far=at-own;
        if (!show) {
            // Beside a widget its own lines are the strongest.
            boolean bound=join!=null && source==join && kind==Kind.WIDGET;
            double value=Math.abs(far)/(kind.reach*unit*(bound?1.7:1));
            if (value<1 && value*(bound?.3:kind.weight)<score) {
                score=value*(bound?.3:kind.weight);
                shift=far;
            }
            return;
        }
        boolean active=Math.abs(far)<.6;
        double near=Math.max(0,1-Math.abs(far)/(64*unit)),wanted=active?1:kind==Kind.WIDGET?.85*near*near:kind.alpha;
        if (wanted<.02) return;
        var guide=guide(upright,kind,source,part);
        guide.seen=true;
        guide.active=active;
        guide.wanted=wanted;
        guide.at=at;
        float size=upright?height:width;
        guide.from=kind==Kind.HOTBAR && !active?size-64:0;
        guide.to=size;
        if (source!=null) {
            float middle=upright?source.y(width,height):source.x(width,height),half=(upright?source.high(width,height):source.wide(width,height))*.5f;
            double mine=upright?targetY:targetX,reach=(upright?high:wide)*.5;
            guide.from=(float)Math.min(middle-half,mine-reach)-30*unit;
            guide.to=(float)Math.max(middle+half,mine+reach)+30*unit;
            guide.far=middle;
        }
        guide.near=(float)(upright?targetY:targetX);
    }

    // The chains between attached widgets.

    private static final float CHIP=13;
    private static double advance,frame,hint,bond,gone;
    private static float goneX,goneY;
    private static HudPiece bondJoin;
    private static Side bondSide=Side.BELOW;

    /** The middle of the gap between two widgets. */
    private static float jointX(HudPiece a,HudPiece b,Side side) {
        float ax=a.x(width,height),aw=a.wide(width,height)*.5f,bx=b.x(width,height),bw=b.wide(width,height)*.5f;
        return side.upright()?(Math.max(ax-aw,bx-bw)+Math.min(ax+aw,bx+bw))*.5f:side==Side.RIGHT?(ax+aw+bx-bw)*.5f:(ax-aw+bx+bw)*.5f;
    }
    private static float jointY(HudPiece a,HudPiece b,Side side) {
        float ay=a.y(width,height),ah=a.high(width,height)*.5f,by=b.y(width,height),bh=b.high(width,height)*.5f;
        return !side.upright()?(Math.max(ay-ah,by-bh)+Math.min(ay+ah,by+bh))*.5f:side==Side.BELOW?(ay+ah+by-bh)*.5f:(ay-ah+by+bh)*.5f;
    }
    private static boolean over(HudPiece one,double mx,double my) {
        return Math.abs(mx-one.x(width,height))<=one.wide(width,height)*.5 && Math.abs(my-one.y(width,height))<=one.high(width,height)*.5;
    }
    private static boolean overChip(HudLinks.Link link,HudPiece parent,HudPiece child,double mx,double my) {
        float reach=(CHIP+2)*EnemyHud.unit(width,height);
        double x=mx-jointX(parent,child,link.now),y=my-jointY(parent,child,link.now);
        return x*x+y*y<=reach*reach;
    }
    /** Separates two widgets when their chain was pressed. */
    static boolean click(double mx,double my) {
        if (width==0 || piece!=null) return false;
        for (int i=HudLinks.size()-1;i>=0;i--) {
            var link=HudLinks.get(i);
            var parent=HudPiece.shown(link.parent);
            var child=parent==null?null:HudPiece.shown(link.child);
            if (child==null || child==HudPiece.TOASTS && !NotificationsHud.visible() || link.shown<.3 || !overChip(link,parent,child,mx,my)) continue;
            gone=1;
            goneX=jointX(parent,child,link.now);
            goneY=jointY(parent,child,link.now);
            HudLinks.separate(link.child);
            HudSettings.save();
            return true;
        }
        return false;
    }

    // Drawing. Everything comes from one picture and goes to the screen in one call.

    private static PaintedTexture picture;
    private static final Quads pen=new Quads();

    /** Above the widgets. In the editor the other widgets are not there, so it shows their places. */
    static void draw(GuiGraphicsExtractor g,int mx,int my,HudPiece edited) {
        if (piece==null && guides.isEmpty() && HudLinks.none() && hint<.01 && frame<.01 && gone==0 && edited==null) return;
        if (picture==null) picture=new PaintedTexture("guides",Sheet.W,Sheet.H);
        picture.request("guides",Sheet::paint);
        if (!picture.ready()) return;
        var style=HudSettings.style();
        int accent=style.accent()&0xffffff;
        unit=EnemyHud.unit(width,height);
        pen.clear();
        if (edited!=null) places(edited);
        for (int i=0;i<guides.size();i++) if (!guides.get(i).active) stroke(guides.get(i),accent);
        for (int i=0;i<guides.size();i++) if (guides.get(i).active) stroke(guides.get(i),accent);
        var shown=piece;
        if (frame>.01 && shown!=null) {
            // The exact edges of what is moved.
            float x=shown.x(width,height),y=shown.y(width,height),w=shown.wide(width,height)*.5f,h=shown.high(width,height)*.5f;
            box(Sheet.RING,x-w,y-h,x+w,y+h,15*unit,Quads.fade(0xffffff,.85*frame));
        }
        if (bond>.01 && bondJoin!=null) bond(shown,accent);
        chains(g,mx,my,accent,edited!=null);
        if (hint>.01) hint(accent,style.light());
        g.nextStratum();
        Quads.draw(pen.shape(),picture.setup(),g.pose(),0,0,width,height,1);
    }

    private static void stroke(Guide guide,int accent) {
        double alpha=guide.alpha,bright=guide.bright;
        if (alpha<.01) return;
        boolean up=guide.upright;
        // A line that is hit grows out of the widget to both sides.
        float from=guide.from,to=guide.to,at=guide.at,thin=(float)(1+.3*bright)*unit*2.2f,soft=(float)(8+4*bright)*unit;
        int color=Wings.mix(0xffffff,accent,bright);
        int glow=Quads.fade(Wings.mix(0x12131c,accent,bright),alpha*(.3+.45*bright)),line=Quads.fade(color,alpha*(.75+.25*bright));
        // It ends softly at the moved widget and goes on behind it.
        float middle=(float)(up?targetY:targetX),half=(up?high:wide)*.5f,side=(float)(up?targetX:targetY),reach=(up?wide:high)*.5f;
        boolean behind=piece!=null && Math.abs(at-side)<reach-2*unit && middle-half>from && middle+half<to;
        for (int i=0;i<(behind?2:1);i++) {
            float a=i==0?from:middle+half,b=behind && i==0?middle-half:to;
            strip(up,Sheet.GLOW,at,soft,a,b,glow);
            strip(up,Sheet.LINE,at,thin,a,b,line);
        }
        if (bright<.02 || guide.source==null) return;
        double size=(2.2+1.6*bright)*unit;
        dot(up?at:guide.far,up?guide.far:at,size,accent,alpha*bright);
        if (!behind) dot(up?at:guide.near,up?guide.near:at,size,accent,alpha*bright);
    }
    private static void strip(boolean up,int cell,float at,float half,float from,float to,int color) {
        float a=cell*Sheet.STEP+.5f,b=a+Sheet.THICK-1;
        if (up) pen.add(at-half,from,at+half,to,(Sheet.UPRIGHT+a)/Sheet.W,0,(Sheet.UPRIGHT+b)/Sheet.W,Sheet.LONG/(float)Sheet.H,color);
        else pen.add(from,at-half,to,at+half,0,a/Sheet.H,Sheet.LONG/(float)Sheet.W,b/Sheet.H,color);
    }
    private static void dot(float x,float y,double half,int accent,double alpha) {
        spot(x,y,half*1.45,Quads.fade(accent,alpha));
        spot(x,y,half*.75,Quads.fade(0xffffff,alpha));
    }
    private static void spot(float x,float y,double half,int color) { cell(Sheet.SPOT,x,y,(float)half*24/22,color); }
    /** One of the square cells with 24 units each. */
    private static void cell(int i,float x,float y,float half,int color) {
        float u=Sheet.CELLS_X+i*Sheet.CELL,v=Sheet.CELLS_Y;
        pen.add(x-half,y-half,x+half,y+half,u/Sheet.W,v/Sheet.H,(u+24)/Sheet.W,(v+24)/Sheet.H,color);
    }
    /** A rounded box of any size: its corners keep their shape. */
    private static void box(int i,float l,float t,float r,float b,float corner,int color) {
        corner=Math.min(corner,Math.min(r-l,b-t)*.5f);
        // The ring stands a little outside, so that it does not cover the edge of the widget.
        float grow=corner/16;
        l-=grow; t-=grow; r+=grow; b+=grow;
        float c=corner*18/16f,u=Sheet.BOX_X+i*Sheet.BOX_STEP,v=Sheet.BOX_Y,a=18,full=Sheet.BOX;
        float x0=l,y0=t;
        for (int row=0;row<3;row++) {
            float y1=row==0?t+c:row==1?b-c:b,v0=row==0?0:row==1?a:full-a,v1=row==0?a:row==1?full-a:full;
            x0=l;
            for (int column=0;column<3;column++) {
                float x1=column==0?l+c:column==1?r-c:r,u0=column==0?0:column==1?a:full-a,u1=column==0?a:column==1?full-a:full;
                if (x1-x0>.01f && y1-y0>.01f) pen.add(x0,y0,x1,y1,(u+u0)/Sheet.W,(v+v0)/Sheet.H,(u+u1)/Sheet.W,(v+v1)/Sheet.H,color);
                x0=x1;
            }
            y0=y1;
        }
    }

    /** Where the other widgets stand, with their names. */
    private static void places(HudPiece edited) {
        for (int i=0;i<HudPiece.FIXED.size();i++) if (HudPiece.FIXED.get(i)!=edited && HudPiece.FIXED.get(i).shown()) place(HudPiece.FIXED.get(i),i);
        var potions=PotionHud.panels();
        for (int i=0;i<potions.size();i++) place(potions.get(i).piece,HudPiece.FIXED.size());
    }
    private static void place(HudPiece one,int name) {
        float x=one.x(width,height),y=one.y(width,height),w=one.wide(width,height)*.5f,h=one.high(width,height)*.5f;
        box(Sheet.FULL,x-w,y-h,x+w,y+h,15*unit,Quads.fade(0x17171b,.42));
        box(Sheet.RING,x-w,y-h,x+w,y+h,15*unit,Quads.fade(0xffffff,.3+.25*frame));
        float zoom=Math.min(unit,(2*w-8*unit)/Sheet.room[name]);
        if (zoom>.6f*unit) text(name,x,y,zoom,Quads.fade(0xffffff,.72));
    }
    private static void text(int name,float x,float y,float zoom,int color) {
        float half=Sheet.room[name]*.5f+2,v=Sheet.TEXT_Y+name*Sheet.TEXT_H;
        pen.add(x-half*zoom,y-Sheet.TEXT_H*.5f*zoom,x+half*zoom,y+Sheet.TEXT_H*.5f*zoom,
                (Sheet.TEXT_X-2)/(float)Sheet.W,v/Sheet.H,(Sheet.TEXT_X+Sheet.room[name]+2)/Sheet.W,(v+Sheet.TEXT_H)/Sheet.H,color);
    }

    /** Both edges that would hold together light up, with the chain between them. */
    private static void bond(HudPiece moved,int accent) {
        float x=bondJoin.x(width,height),y=bondJoin.y(width,height),w=bondJoin.wide(width,height)*.5f,h=bondJoin.high(width,height)*.5f;
        box(Sheet.FULL,x-w,y-h,x+w,y+h,15*unit,Quads.fade(accent,.13*bond));
        box(Sheet.RING,x-w,y-h,x+w,y+h,15*unit,Quads.fade(accent,bond));
        if (moved==null) return;
        chain(jointX(bondJoin,moved,bondSide),jointY(bondJoin,moved,bondSide),(float)(.55+.6*bond),0,accent,bond,true);
    }
    private static boolean aimed;
    /** Whether the cursor is on the button between two widgets. Then it is not about the widgets themselves. */
    static boolean aimed() { return aimed; }
    private static void chains(GuiGraphicsExtractor g,int mx,int my,int accent,boolean editor) {
        aimed=false;
        for (int i=0;i<HudLinks.size();i++) {
            var link=HudLinks.get(i);
            var parent=HudPiece.shown(link.parent);
            var child=parent==null?null:HudPiece.shown(link.child);
            if (child==HudPiece.TOASTS && !NotificationsHud.visible()) child=null;
            boolean over=child!=null && piece==null && overChip(link,parent,child,mx,my);
            // On one piece of glass it only comes with the cursor.
            boolean wanted=child!=null && (link.merged<.5 || piece==null && (over(parent,mx,my) || over(child,mx,my)));
            link.shown+=((!wanted?0:guiding?.35:1)-link.shown)*(1-Math.exp(-advance*(wanted?14:9)));
            link.grown=Math.clamp(link.grown+(over?advance/.17:-advance/.23),0,1);
            if (child==null) continue;
            if (over) {
                aimed=true;
                g.requestCursor(CursorTypes.POINTING_HAND);
            }
            double grown=link.grown*link.grown*(3-2*link.grown);
            chain(jointX(parent,child,link.now),jointY(parent,child,link.now),(float)((.8+.2*link.shown)*(1+.18*grown)),grown,accent,link.shown,false);
        }
        if (gone>0) chain(goneX,goneY,(float)(1.18-.5*(1-gone)),1,accent,gone,false);
    }
    /** A round button. Under the cursor its chain opens. */
    private static void chain(float x,float y,float zoom,double open,int accent,double alpha,boolean strong) {
        float half=CHIP*unit*zoom,icon=half*(float)(.74+.045*Math.sin(last*1e-9%(2*Math.PI)*2));
        spot(x,y,half*1.14,Quads.fade(strong?accent:Wings.mix(0xffffff,accent,open),(strong?1:.3+.7*open)*alpha));
        boolean light=HudSettings.style().light();
        spot(x,y,half,Quads.fade(light?0xfafafd:0x17171b,alpha*(strong?.97:.93)));
        cell(Sheet.LINKED,x,y,icon,Quads.fade(Wings.mix(HudPaint.ink(light),accent,strong?.7:.0),alpha*(1-open)));
        cell(Sheet.OPENED,x,y,icon,Quads.fade(accent,alpha*open));
    }

    /** Which key brings the lines, while something is moved without them. */
    private static void hint(int accent,boolean light) {
        int name=Sheet.NAMES.length-1;
        float key=Sheet.room[name-1],words=Sheet.room[name],w=(key+words+58)*.5f*unit,x=width*.5f,y=height-122*unit+(float)(8*unit*(1-hint)),h=19*unit;
        int ink=HudPaint.ink(light);
        box(Sheet.FULL,x-w,y-h,x+w,y+h,14*unit,Quads.fade(light?0xfafafd:0x17171b,.9*hint));
        float left=x-w+9*unit,right=left+(key+18)*unit;
        box(Sheet.FULL,left,y-h+7*unit,right,y+h-7*unit,7*unit,Quads.fade(accent,.26*hint));
        text(name-1,(left+right)*.5f,y,unit,Quads.fade(ink,hint));
        text(name,right+(13+words*.5f)*unit,y,unit,Quads.fade(HudPaint.dim(light),hint));
    }

    static void release() {
        cancel();
        guides.clear();
        others.clear();
        join=bondJoin=null;
        frame=hint=bond=gone=0;
        width=0;
        for (int i=0;i<HudLinks.size();i++) HudLinks.get(i).shown=HudLinks.get(i).grown=0;
        if (picture!=null) picture.release();
        picture=null;
    }

    /** All shapes, white, to be tinted. The artwork thread paints them once. */
    private static final class Sheet {
        // Two long lines with soft ends lie at the top, the same two stand at the right.
        static final int LONG=240,THICK=16,STEP=18,LINE=0,GLOW=1,UPRIGHT=300,W=340,H=270;
        static final int CELLS_X=2,CELLS_Y=40,CELL=26,SPOT=0,LINKED=1,OPENED=2;
        static final int BOX_X=90,BOX_Y=40,BOX=48,BOX_STEP=52,FULL=0,RING=1;
        static final int TEXT_X=6,TEXT_Y=92,TEXT_H=17;
        static final String[] NAMES=new String[HudPiece.FIXED.size()+3];
        static final float[] room=new float[NAMES.length];
        static {
            for (int i=0;i<HudPiece.FIXED.size();i++) NAMES[i]=HudPiece.FIXED.get(i).name;
            NAMES[NAMES.length-3]="Potions";
            NAMES[NAMES.length-2]="Shift";
            NAMES[NAMES.length-1]="Align and attach";
        }

        static int paint(Graphics2D g) {
            // The ends fade out over a seventh of the length.
            var lines=new BufferedImage(LONG*2,THICK*2,BufferedImage.TYPE_INT_ARGB);
            for (int kind=0;kind<2;kind++) {
                for (int y=0;y<THICK*2;y++) {
                    double far=Math.abs(y+.5-THICK),across=kind==LINE?Math.clamp(4.1-far,0,1):Math.exp(-far*far/42)*Math.clamp((THICK-far)/4,0,1);
                    for (int x=0;x<LONG*2;x++) {
                        double end=Math.clamp(Math.min(x+.5,LONG*2-x-.5)/(LONG*2/7.),0,1);
                        lines.setRGB(x,y,(int)Math.round(255*across*end*end*(3-2*end))<<24|0xffffff);
                    }
                }
                g.drawImage(lines,0,kind*STEP,LONG,THICK,null);
                var before=g.getTransform();
                g.translate(UPRIGHT+kind*STEP+THICK,0);
                g.rotate(Math.PI/2);
                g.drawImage(lines,0,0,LONG,THICK,null);
                g.setTransform(before);
            }
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(CELLS_X+1,CELLS_Y+1,22,22));
            MenuIcon.LINK.draw(g,CELLS_X+CELL+12.,CELLS_Y+12.,22.,0xffffff);
            MenuIcon.UNLINK.draw(g,CELLS_X+2*CELL+12.,CELLS_Y+12.,22.,0xffffff);
            g.fill(new RoundRectangle2D.Double(BOX_X+1,BOX_Y+1,BOX-2,BOX-2,34,34));
            var ring=new Path2D.Double(new RoundRectangle2D.Double(BOX_X+BOX_STEP+1,BOX_Y+1,BOX-2,BOX-2,34,34));
            g.setStroke(new BasicStroke(1.7f));
            g.draw(ring);
            for (int i=0;i<NAMES.length;i++)
                room[i]=HudPaint.text(g,HudPaint.font(i==NAMES.length-1?Menu.MEDIUM:Menu.SEMIBOLD,14,Lang.of(NAMES[i])),Lang.of(NAMES[i]),0xffffff,TEXT_X,TEXT_Y+(i+.5)*TEXT_H);
            return 1;
        }
    }
}
