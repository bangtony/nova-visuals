package nova.visuals;

import java.util.ArrayList;
import java.util.List;

/**
 * The page of the totems, see TotemGrove for the place around them. The totem in the middle is large, the others stand around it and come when the player drags,
 * scrolls or clicks. They can all line up on a wall, and the middle one comes apart into its pixels and becomes a canvas. This class holds
 * the places, the camera and the controls. TotemStage draws the scene, TotemPaint the controls.
 */
final class TotemStudio {
    private static final int X=Studio.X,Y=Studio.Y,W=Studio.W,H=Studio.H;
    // The parts of the controls.
    static final int OPTIONS=0,GROUPS=1,NAME=2,BAR=3,TINT=4,TOOLS=5,COLORS=6,EDIT=7,PARTS=8;
    static final int PAD=4,EDGE=30,GAP=12,ROW=64;
    static final int OPTIONS_W=356,OPTIONS_H=4*ROW+20,GROUPS_W=720,GROUPS_H=68,NAME_W=760,NAME_H=112,BAR_H=76;
    static final int USE_W=286,DRAW_W=190,SMALL=56,BAR_W=10+SMALL+10+USE_W+10+SMALL+22+DRAW_W+10+4*(SMALL+6)+4;
    static final int TINT_W=356,TINT_H=186,STRIP_X=26,STRIP_W=TINT_W-2*STRIP_X,STRIP_Y=92;
    static final int TOOLS_W=92,TOOL=68,TOOLS_H=12+4*(TOOL+6)+20+3*(56+4)+20+TOOL+12;
    static final int COLORS_W=356,FIELD_X=22,FIELD_Y=22,FIELD_W=COLORS_W-2*FIELD_X,FIELD_H=208,HUE_Y=262,CODE_Y=312,SWATCH=33,SWATCH_GAP=7,SWATCH_Y=372,COLORS_H=SWATCH_Y+3*SWATCH+3*SWATCH_GAP+36;
    static final int DONE_W=230,EDIT_W=10+4*(SMALL+8)+14+DONE_W+10;
    private static final int[] WIDE={OPTIONS_W,GROUPS_W,NAME_W,BAR_W,TINT_W,TOOLS_W,COLORS_W,EDIT_W},HIGH={OPTIONS_H,GROUPS_H,NAME_H,BAR_H,TINT_H,TOOLS_H,COLORS_H,BAR_H};
    // What can be pressed.
    static final int SWITCH=0,GROUP=10,PREV=20,USE=21,NEXT=22,DRAW=23,COLOR=24,WALL=25,PICTURE=26,DELETE=27,HUE=30,PLAIN=31,
            TOOL_=40,SIZE=44,MIRROR=47,FIELD=50,HUES=51,SWATCHES=60,UNDO=90,REDO=91,CLEAR=92,PASTE=93,DONE=94,CANVAS=95,STAGE=96,ITEM=100;
    static final String[] SWITCHES={"Replace totems","Glint","Colored sparks","Server totems"};

    // ---- What stands in the room ----
    /** One of them, in the order of the ring. */
    static final class Place {
        /** Null is the place for a new one, after all others. */
        final Totems.Totem totem;
        double x,y,z,size,yaw,burst,shrink,flash,away;
        double hot;
        /** On the page: its middle, and half of its height. */
        double px,py,half;
        private Place(Totems.Totem totem) { this.totem=totem; }
    }
    final List<Place> places=new ArrayList<>();
    /** -1 for all of them. */
    static int group=-1;
    private int nextGroup=group;
    private double dealt;
    /** Where the ring is, where it goes, and how fast the hand and the ring itself are. */
    private double pos,wantedPos,speed,running,taken;
    private static final double PULL=9.5;
    private boolean wall,tint;
    private double walled;
    private int catalog=-1;
    /** What is in the middle, or will be there. */
    int middle() { return places.isEmpty()?0:Math.floorMod((int)Math.round(wantedPos),places.size()); }
    Totems.Totem totem() { return places.isEmpty()?null:places.get(middle()).totem; }

    private void collect(Totems.Totem keep) {
        places.clear();
        var all=Totems.all();
        if (all==null) return;
        for (var t:all) if (group<0 || t.group==group) places.add(new Place(t));
        if (group<0 || group==Totems.MINE) places.add(new Place(null));
        int at=0;
        for (int i=0;i<places.size();i++) if (places.get(i).totem==keep && keep!=null) at=i;
        pos=wantedPos=at;
        speed=running=0;
        catalog=all.size();
    }
    private void bring(int index) {
        int n=places.size();
        double way=Math.IEEEremainder(index-wantedPos,n);
        wantedPos=Math.round(wantedPos+way);
        speed=0;
    }

    // ---- The canvas ----
    TotemCanvas canvas;
    /** How far the canvas is open. The one that is closed stays until it is gone. */
    double opened;
    private boolean drawing;
    boolean drawing() { return drawing; }
    double brushX=-1,brushY=-1,brush;
    private void draw(Totems.Totem from) {
        // A ready totem stays as it is. The player works on a copy.
        canvas=new TotemCanvas(from!=null && from.own()?from:null,from==null?null:from.pixels());
        drawing=true;
        ring();
    }
    /** Back to the others. What was drawn is kept. */
    void finish() {
        if (!drawing) return;
        drawing=false;
        canvas.end();
        if (!canvas.changed || canvas.empty()) return;
        var t=canvas.totem;
        if (t!=null) Totems.change(t,canvas.pixels.clone());
        else {
            t=Totems.add(canvas.pixels.clone());
            if (t==null) {
                NotificationsHud.friend(MenuIcon.TOTEM,"Totems","There is no room for another totem");
                return;
            }
            canvas.totem=t;
            if (group>=0) group=nextGroup=Totems.MINE;
        }
        collect(t);
        HudSettings.save();
    }

    // ---- The clock ----
    private long last;
    double time,passed;
    /** A ring of light that runs through the hall: since when. */
    double ringAge=9;
    private void ring() {
        ringAge=0;
    }
    /** The one that was just taken into use flies apart, and another one stays. */
    double popped=9;
    private double spun,swing,swingSpeed;
    double tilt=.12,pan,pullX,pullY;
    private final double[] seen=new double[PARTS];
    int hover=-1;
    int tone=0x9a9aa6;
    private double toneR=154,toneG=154,toneB=166;

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    static double smooth(double u) {
        u=Math.clamp(u,0.,1.);
        return u*u*(3-2*u);
    }
    /** A way through the middle that gets going softly and stops softly. */
    private static double glide(double u) {
        u=Math.clamp(u,0.,1.);
        return u<.5?4*u*u*u:1-Math.pow(2-2*u,3)*.5;
    }

    void advance(long now,double px,double py,boolean over) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        passed=dt;
        time+=dt;
        ringAge+=dt;
        popped+=dt;
        var all=Totems.all();
        if (all==null) return;
        if (catalog<0) {
            collect(Totems.chosen());
            if (places.size()==1 && group>=0) {
                group=nextGroup=-1;
                collect(Totems.chosen());
            }
        }
        int[] picture=Totems.picture();
        if (picture!=null) {
            if (!drawing) draw(null);
            canvas.all(picture);
        }
        // Other ones: these leave, then the next ones come.
        if (nextGroup!=group) {
            dealt-=dt/.24;
            if (dealt<=0) {
                dealt=0;
                var keep=totem();
                group=nextGroup;
                collect(keep);
                ring();
            }
        } else dealt=Math.min(1,dealt+dt/.62);
        walled=Math.clamp(walled+(wall && !drawing?dt:-dt)/.72,0.,1.);
        opened=Math.clamp(opened+(drawing?dt:-dt)/.95,0.,1.);
        if (opened==0 && !drawing) canvas=null;
        if (canvas!=null && canvas.grow(dt)) canvas.moved=true;

        if (pressed==STAGE && moved && !turning) {
            pos=follow(pos,wantedPos,dt,26);
            running=speed;
        } else {
            // A spring that keeps the speed it has, starts softly and never runs past its place.
            double off=pos-wantedPos,push=(running+PULL*off)*dt,rest=Math.exp(-PULL*dt);
            pos=wantedPos+(off+push)*rest;
            running=(running-PULL*push)*rest;
        }

        boolean inside=!over && px>=X && py>=Y;
        pullX=follow(pullX,inside?Math.clamp((px-X-W*.5)/(W*.5),-1.,1.):0,dt,4);
        pullY=follow(pullY,inside?Math.clamp((py-Y-H*.45)/(H*.5),-1.,1.):0,dt,4);
        if (!turning) {
            swing+=swingSpeed*dt;
            swingSpeed*=Math.exp(-dt*2.4);
            // It looks at the player again in the end.
            if (Math.abs(swingSpeed)<1.2) swing=follow(swing,Math.round(swing/(2*Math.PI))*2*Math.PI,dt,2.6);
        }
        spun=popped<1.05?2*Math.PI*glide(popped/1.05):0;
        double open=glide(opened);
        // The eye wanders a little and follows the pointer, but not the ring: it would have to come back afterwards.
        tilt=(.125-.055*smooth(walled)+.045*pullY)*(1-open);
        pan=(.115*pullX+.016*Math.sin(time*.23))*(1-open)*(1-.6*smooth(walled));
        move(dt,open,px,py,inside);

        var t=drawing && canvas!=null?null:totem();
        int goal=drawing?TotemCanvas.color():t==null?0x9a9aa6:t.tone;
        toneR=follow(toneR,goal>>16&255,dt,6);
        toneG=follow(toneG,goal>>8&255,dt,6);
        toneB=follow(toneB,goal&255,dt,6);
        tone=(int)Math.round(toneR)<<16|(int)Math.round(toneG)<<8|(int)Math.round(toneB);

        boolean ready=time>.25;
        for (int i=0;i<PARTS;i++) seen[i]=follow(seen[i],ready && wanted(i)?1:0,dt,wanted(i)?9:15);
        name(dt);
        hover=pressed==STAGE?STAGE:pressed==CANVAS?CANVAS:over && pressed<0?-1:hit(px,py);
        boolean on=drawing && opened>.9 && (hover==CANVAS || pressed==CANVAS);
        brush=follow(brush,on?1:0,dt,18);
        if (on) {
            int size=TotemCanvas.tool==TotemCanvas.BUCKET || TotemCanvas.tool==TotemCanvas.DROPPER?1:TotemCanvas.SIZES[TotemCanvas.size];
            brushX=TotemCanvas.corner(cellX(px),size);
            brushY=TotemCanvas.corner(cellY(py),size);
        }
    }
    private boolean wanted(int part) {
        return switch(part) {
            case OPTIONS -> !drawing && !wall;
            case GROUPS,NAME,BAR -> !drawing;
            case TINT -> !drawing && !wall && tint && totem()!=null;
            default -> drawing;
        };
    }

    // ---- The places ----
    /** From the middle of the stage to its edge at the depth of the middle totem, and how many design pixels one block has there. */
    static final double LENS=1/Math.tan(Math.toRadians(26)),UNIT=250,AWAY=LENS*H*.5/UNIT;
    /** Where the middle totem stands on the page, and the middle of the canvas. */
    static final double MIDDLE=H*.445,PIXEL=27,BOARD=PIXEL*Totems.SIDE,BOARD_Y=30+BOARD*.5;
    static double board() { return BOARD/(2*UNIT); }
    /** The height of the picture at which the scene has its middle. */
    double center() { return MIDDLE+(BOARD_Y-MIDDLE)*glide(opened); }

    private void move(double dt,double open,double px,double py,boolean inside) {
        int n=places.size();
        if (n==0) return;
        int cols=n<=6?n:n<=12?6:n<=21?7:n<=32?8:9,rows=(n+cols-1)/cols;
        double cell=Math.min(6.1/cols,3.5/rows),size=cell*.45;
        double board=board();
        int chosen=middle(),under=hover>=ITEM?hover-ITEM:-1;
        for (int i=0;i<n;i++) {
            var p=places.get(i);
            double d=Math.IEEEremainder(i-pos,n),a=Math.abs(d),s=Math.signum(d);
            // On the ring.
            double x=s*(1.38*a+.72*(1-Math.exp(-a*1.7))),z=-(1.0*(1-Math.exp(-a*1.15))+.30*a),big=.47+.49*Math.exp(-a*a*1.7);
            double edge=1-smooth((a-1.30)/.55);
            // Those that come from another side have to be gone before they change it.
            if (n<4) edge*=1-smooth((a-n*.5+.55)/.5);
            double close=Math.exp(-a*a*3);
            double y=(.045*close+.02)*Math.sin(time*1.5+i*1.7)-.22*(1-big);
            double yaw=-s*.55*(1-Math.exp(-a*1.5))+close*(.16*Math.sin(time*.6)+.30*pullX+swing+spun);
            // On the wall. One after another goes there.
            double late=(i%cols+i/cols)/(double)(cols+rows),part=glide(walled*1.45-.45*late);
            double wx=(i%cols-(i/cols==rows-1?(n-1)%cols:cols-1)*.5)*cell*1.0,wy=((rows-1)*.5-i/cols)*cell*1.06-.02;
            p.hot=follow(p.hot,i==under || walled>.5 && i==chosen?1:0,dt,14);
            double raised=1+.09*p.hot;
            p.x=x+(wx-x)*part;
            p.y=y+(wy-y)*part;
            p.z=z+(.25-z)*part+Math.sin(part*Math.PI)*.9*(i%2==0?1:.4);
            p.size=(big*edge+(size-big*edge)*part)*raised;
            p.yaw=yaw*(1-part)+(.22*pullX+.10*Math.sin(time*.9+i))*part+Math.sin(part*Math.PI)*s*.8;
            // They come one after another, from the middle.
            double there=glide(dealt*1.5-.5*Math.min(1,a/4));
            p.size*=there;
            p.y-=(1-there)*.5;
            p.burst=p.shrink=p.flash=0;
            p.away=(1-Math.exp(-a*.55))*.30*(1-part);
            if (i==chosen) {
                if (popped<1.2) p.flash=Math.exp(-popped*5)*smooth(popped/.06);
                // It becomes the canvas: apart, straight and together again.
                p.burst=.62*Math.sin(Math.PI*smooth(opened))*(1-.25*open);
                p.x*=1-open;
                p.y*=1-open;
                p.z*=1-open;
                p.yaw*=1-open;
                p.size+=(board-p.size)*open;
                p.away*=1-open;
            } else {
                p.size*=1-smooth(opened*2.2);
                p.x*=1+open*.6;
            }
            project(p);
        }
    }
    /** To the page, as in the shader. */
    private void project(Place p) {
        double cp=Math.cos(pan),sp=Math.sin(pan),x=p.x*cp+p.z*sp,z=p.z*cp-p.x*sp,c=Math.cos(tilt),s=Math.sin(tilt),y=p.y*c-z*s,deep=AWAY-(p.y*s+z*c);
        double unit=LENS*H*.5/deep;
        p.px=X+W*.5+x*unit;
        p.py=Y+center()-y*unit;
        p.half=p.size*unit;
    }
    /** The plane of the picture lies a little in front of the middle. */
    private double pixel() { return PIXEL*AWAY/(AWAY-.0625*BOARD/(2*UNIT)); }
    private double cellX(double px) { return (px-X-W*.5)/pixel()+16; }
    private double cellY(double py) { return (py-Y-BOARD_Y)/pixel()+16; }

    // ---- The controls ----
    double shown(int part) { return seen[part]; }
    /** How far all of them stand in rows, and how far the land behind them has moved. */
    double walled() { return smooth(walled); }
    double left(int part) {
        return switch(part) {
            case OPTIONS,TOOLS -> X+EDGE;
            case TINT,COLORS -> X+W-EDGE-WIDE[part];
            default -> X+(W-WIDE[part])/2;
        };
    }
    double top(int part) {
        return switch(part) {
            case OPTIONS,GROUPS,TINT,COLORS -> Y+EDGE;
            case NAME -> Y+H-StageRoom.BELOW-BAR_H-24-NAME_H;
            case TOOLS -> Y+BOARD_Y-TOOLS_H*.5;
            default -> Y+H-StageRoom.BELOW-BAR_H;
        };
    }
    static int artW(int part) { return WIDE[part]+2*PAD; }
    static int artH(int part) { return HIGH[part]+2*PAD; }
    /** The small totem that turns below the colors: its middle on the page. */
    static final double SMALL_X=X+W-EDGE-COLORS_W*.5,SMALL_Y=Y+EDGE+COLORS_H+210;

    static int useX() { return 10+SMALL+10; }
    static int nextX() { return useX()+USE_W+10; }
    static int drawX() { return nextX()+SMALL+22; }
    static int smallX(int i) { return drawX()+DRAW_W+10+i*(SMALL+6); }
    static int toolY(int i) { return 12+i*(TOOL+6); }
    static int sizeY(int i) { return toolY(4)+14+i*60; }
    static int mirrorY() { return sizeY(3)+14; }
    static int swatchX(int i) { return FIELD_X+i%8*(SWATCH+SWATCH_GAP)-(8*(SWATCH+SWATCH_GAP)-SWATCH_GAP-FIELD_W)/2; }
    static int swatchY(int i) { return SWATCH_Y+i/8*(SWATCH+SWATCH_GAP)+(i>=16?28:0); }
    static int editX(int i) { return 10+i*(SMALL+8); }

    int hit(double px,double py) {
        for (int part=0;part<PARTS;part++) {
            if (part==NAME || seen[part]<.5) continue;
            double x=px-left(part),y=py-top(part);
            if (x<0 || y<0 || x>=WIDE[part] || y>=HIGH[part]) continue;
            switch(part) {
                case OPTIONS -> { return y>=10 && y<10+4*ROW?SWITCH+(int)((y-10)/ROW):-1; }
                case GROUPS -> { return GROUP+(int)(x*(Totems.GROUPS.length+1)/GROUPS_W); }
                case TINT -> { return y>=STRIP_Y-26 && y<STRIP_Y+40?HUE:y>=TINT_H-56?PLAIN:-1; }
                case BAR -> {
                    if (Math.abs(y-BAR_H*.5)>SMALL*.5) return -1;
                    if (x>=10 && x<10+SMALL) return PREV;
                    if (x>=useX() && x<useX()+USE_W) return USE;
                    if (x>=nextX() && x<nextX()+SMALL) return NEXT;
                    if (x>=drawX() && x<drawX()+DRAW_W) return DRAW;
                    for (int i=0;i<4;i++) if (x>=smallX(i) && x<smallX(i)+SMALL) return COLOR+i;
                    return -1;
                }
                case TOOLS -> {
                    for (int i=0;i<4;i++) if (y>=toolY(i) && y<toolY(i)+TOOL) return TOOL_+i;
                    for (int i=0;i<3;i++) if (y>=sizeY(i) && y<sizeY(i)+56) return SIZE+i;
                    return y>=mirrorY() && y<mirrorY()+TOOL?MIRROR:-1;
                }
                case COLORS -> {
                    if (y>=FIELD_Y-12 && y<FIELD_Y+FIELD_H+8) return FIELD;
                    if (Math.abs(y-HUE_Y)<20) return HUES;
                    for (int i=0;i<24;i++) if (x>=swatchX(i)-3 && x<swatchX(i)+SWATCH+3 && y>=swatchY(i)-3 && y<swatchY(i)+SWATCH+3) return i<16+used.size()?SWATCHES+i:-1;
                    return -1;
                }
                case EDIT -> {
                    if (Math.abs(y-BAR_H*.5)>SMALL*.5) return -1;
                    for (int i=0;i<4;i++) if (x>=editX(i) && x<editX(i)+SMALL) return UNDO+i;
                    return x>=EDIT_W-10-DONE_W && x<EDIT_W-10?DONE:-1;
                }
                default -> {}
            }
        }
        if (px<X || px>=X+W || py<Y || py>=Y+H) return -1;
        if (drawing) {
            double x=cellX(px),y=cellY(py);
            return x>=-1.5 && x<33.5 && y>=-1.5 && y<33.5?CANVAS:STAGE;
        }
        // The one in front wins.
        int best=-1;
        double front=-99;
        for (int i=0;i<places.size();i++) {
            var p=places.get(i);
            if (p.half<14 || Math.abs(px-p.px)>p.half*.92 || Math.abs(py-p.py)>p.half*1.05 || p.z<=front) continue;
            best=i;
            front=p.z;
        }
        return best>=0?ITEM+best:STAGE;
    }

    private int pressed=-1;
    private double downX,downY,grabX;
    private boolean moved,turning;
    private long lastDrag;
    boolean dragging() { return pressed>=0; }

    boolean press(double px,double py) {
        pressed=hit(px,py);
        downX=grabX=px;
        downY=py;
        moved=turning=false;
        lastDrag=System.nanoTime();
        if (pressed==CANVAS) {
            if (opened>.9) canvas.begin(cellX(px),cellY(py));
        } else if (pressed==FIELD || pressed==HUES || pressed==HUE) slide(px,py);
        else if (pressed==STAGE) speed=0;
        return pressed>=0;
    }
    private void slide(double px,double py) {
        double x=px-left(pressed==HUE?TINT:COLORS),y=py-top(COLORS);
        if (pressed==HUE) {
            var t=totem();
            if (t!=null) Totems.hue(t,(int)Math.round(Math.clamp((x-STRIP_X)/STRIP_W,0.,1.)*359));
        } else if (pressed==HUES) TotemCanvas.hue=(float)Math.clamp((x-FIELD_X)/FIELD_W,0.,.9999);
        else {
            TotemCanvas.sat=(float)Math.clamp((x-FIELD_X)/FIELD_W,0.,1.);
            TotemCanvas.value=(float)(1-Math.clamp((y-FIELD_Y)/FIELD_H,0.,1.));
        }
    }
    void drag(double px,double py) {
        if (pressed==CANVAS) {
            canvas.go(cellX(px),cellY(py));
            return;
        }
        if (pressed==FIELD || pressed==HUES || pressed==HUE) {
            slide(px,py);
            return;
        }
        if (!moved && Math.hypot(px-downX,py-downY)<8) return;
        if (!moved) {
            moved=true;
            grabX=px;
            // The one in the middle turns, everything else moves the ring.
            turning=pressed==ITEM+middle() && walled<.5;
            if (pressed>=ITEM && !turning && walled<.5) pressed=STAGE;
            // The hand takes the ring where it is now.
            taken=Math.round(wantedPos);
            if (pressed==STAGE && !turning && !drawing && walled<.5) wantedPos=pos;
        }
        long now=System.nanoTime();
        double dt=Math.max(.001,(now-lastDrag)*1e-9),by=px-grabX;
        lastDrag=now;
        grabX=px;
        if (turning) {
            swing+=by*.009;
            swingSpeed+=(Math.clamp(by*.009/dt,-14.,14.)-swingSpeed)*(1-Math.exp(-dt*24));
        } else if (pressed==STAGE && !drawing && walled<.5) {
            double steps=-by/330;
            wantedPos+=steps;
            speed+=(Math.clamp(steps/dt,-14.,14.)-speed)*(1-Math.exp(-dt*24));
        }
    }
    /** What was clicked or changed, or -1. */
    int release(double px,double py) {
        int was=pressed;
        boolean dragged=moved;
        long rest=System.nanoTime()-lastDrag;
        pressed=-1;
        if (was==CANVAS) return canvas!=null && canvas.end()?CANVAS:-1;
        if (was==HUE) return HUE;
        if (was==FIELD || was==HUES) return -1;
        if (dragged) {
            if (turning) {
                if (rest>70_000_000L) swingSpeed=0;
                turning=false;
            } else if (was==STAGE) {
                if (rest>70_000_000L) speed=0;
                settle();
            }
            return -1;
        }
        return was==hit(px,py)?act(was):-1;
    }
    /** The ring stops at one of them, on the way it was pushed: a short pull is enough for the next one, and it does not come back. */
    private void settle() {
        double aim=wantedPos+speed/4.2,goal=Math.round(aim);
        if (goal==taken && Math.abs(aim-taken)>.12) goal+=Math.signum(aim-taken);
        if (Math.abs(speed)>.9 && (goal-pos)*speed<0) goal+=Math.signum(speed);
        wantedPos=goal;
        double most=PULL*Math.abs(goal-pos);
        running=(goal-pos)*speed<=0?0:Math.clamp(speed,-most,most);
        speed=0;
    }
    void letGo() {
        if (pressed==CANVAS && canvas!=null) canvas.end();
        if (pressed==STAGE && moved && !turning) settle();
        pressed=-1;
        turning=false;
    }
    void wheel(double steps,double px,double py) {
        if (drawing) {
            TotemCanvas.size=Math.clamp(TotemCanvas.size+(steps>0?1:-1),0,2);
            return;
        }
        if (walled>.5) return;
        step(steps>0?-1:1);
    }
    void step(int by) {
        if (places.size()<2) return;
        speed=0;
        wantedPos=Math.round(wantedPos)+by;
    }
    /** Returns what the menu has to answer with a sound. */
    private int act(int action) {
        var t=totem();
        if (action>=ITEM) {
            int i=action-ITEM;
            if (i==middle() && !wall) {
                // Another click on the one in the middle uses it.
                if (t==null) draw(null);
                else return use(t);
                return DRAW;
            }
            if (wall && i==middle()) {
                wall=false;
                return WALL;
            }
            if (wall) {
                pos=wantedPos=i;
                wall=false;
            } else bring(i);
            return PREV;
        }
        if (action>=GROUP && action<=GROUP+Totems.GROUPS.length) {
            if (action==GROUP) {
                // All of them: in rows, and a second click goes back to the ring.
                wall=nextGroup>=0 || !wall;
                if (nextGroup<0) {
                    ring();
                    return WALL;
                }
            } else if (nextGroup==action-GROUP-1) return -1;
            nextGroup=action-GROUP-1;
            return GROUP;
        }
        if (action>=SWATCHES && action<SWATCHES+24) {
            int i=action-SWATCHES;
            TotemCanvas.color(i<16?TotemCanvas.COLORS[i]:used.get(i-16));
            if (TotemCanvas.tool==TotemCanvas.ERASER || TotemCanvas.tool==TotemCanvas.DROPPER) TotemCanvas.tool=TotemCanvas.PENCIL;
            return action;
        }
        if (action>=TOOL_ && action<TOOL_+4) {
            TotemCanvas.tool=action-TOOL_;
            return action;
        }
        if (action>=SIZE && action<SIZE+3) {
            TotemCanvas.size=action-SIZE;
            return action;
        }
        switch(action) {
            case PREV -> step(-1);
            case NEXT -> step(1);
            case USE -> {
                if (t==null) draw(null);
                else return use(t);
            }
            case DRAW -> {
                if (t==null) Totems.ask();
                else draw(t);
            }
            case COLOR -> {
                if (t==null) return -1;
                tint=!tint;
            }
            case WALL -> {
                wall=!wall;
                ring();
            }
            case PICTURE,PASTE -> Totems.ask();
            case DELETE -> {
                if (t==null || !t.own()) return -1;
                int at=middle();
                Totems.remove(t);
                collect(null);
                pos=wantedPos=Math.min(at,places.size()-1);
                ring();
            }
            case PLAIN -> {
                if (t==null || t.hue()<0) return -1;
                Totems.hue(t,-1);
            }
            case MIRROR -> TotemCanvas.mirror=!TotemCanvas.mirror;
            case UNDO -> canvas.undo();
            case REDO -> canvas.redo();
            case CLEAR -> canvas.all(null);
            case DONE -> finish();
            default -> {}
        }
        return action;
    }
    private int use(Totems.Totem t) {
        // Reuse the Replace totems switch so the menu saves the change
        // and keeps the selected artwork for the next time it is enabled.
        if (Totems.enabled && Totems.chosen()==t) return SWITCH;
        Totems.choose(t);
        Totems.enabled=true;
        popped=0;
        ring();
        return USE;
    }

    /** The keys of the canvas and of the ring. */
    boolean key(net.minecraft.client.input.KeyEvent key) {
        int k=key.key();
        if (!drawing) {
            if (k!=com.mojang.blaze3d.platform.InputConstants.KEY_LEFT && k!=com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT || walled>.5) return false;
            step(k==com.mojang.blaze3d.platform.InputConstants.KEY_LEFT?-1:1);
            UiSounds.play(UiSounds.Kind.TAB);
            return true;
        }
        if (k==com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) finish();
        else if (key.hasControlDown() && k==com.mojang.blaze3d.platform.InputConstants.KEY_Z) {
            if (key.hasShiftDown()) canvas.redo();
            else canvas.undo();
        } else if (key.hasControlDown() && k==com.mojang.blaze3d.platform.InputConstants.KEY_Y) canvas.redo();
        else return false;
        UiSounds.play(UiSounds.Kind.CLICK);
        return true;
    }

    // ---- The name ----
    private Title title=new Title("",0,false,0,0,null);
    private double named;
    double named() { return smooth(named); }
    private void name(double dt) {
        int at=hover>=ITEM && walled>.5?hover-ITEM:middle();
        if (at>=places.size()) return;
        var t=places.get(at).totem;
        var next=new Title(t==null?"New totem":t.name,t==null?-1:t.group,t!=null && Totems.enabled && t==Totems.chosen(),at+1,places.size(),null);
        boolean same=next.name.equals(title.name);
        if (same) title=next;
        named=Math.clamp(named+(same?dt/.20:-dt/.09),0.,1.);
        if (named==0) title=next;
    }

    // ---- What the painting of the controls depends on ----
    private List<Integer> used=List.of();
    private int usedAt=-1;
    private TotemCanvas usedOf;
    sealed interface Face permits Options,Groups,Title,Bar,Tint,Tools,Colors,Edit { Appearance style(); }
    record Options(int hover,Appearance style) implements Face {}
    record Groups(int hover,int group,Appearance style) implements Face {}
    record Title(String name,int group,boolean used,int number,int count,Appearance style) implements Face {}
    record Bar(int hover,boolean blank,boolean used,boolean own,boolean tint,boolean wall,Appearance style) implements Face {}
    record Tint(int hover,int hue,int from,int tone,Appearance style) implements Face {}
    record Tools(int hover,int tool,int size,boolean mirror,Appearance style) implements Face {}
    record Colors(int hover,float hue,float sat,float value,List<Integer> used,Appearance style) implements Face {}
    record Edit(int hover,boolean undoes,boolean redoes,boolean empty,Appearance style) implements Face {}
    private int between(int first,int end) { return hover>=first && hover<end && (pressed<0 || pressed==hover)?hover:-1; }
    Face face(int part,Appearance style) {
        var t=totem();
        return switch(part) {
            case OPTIONS -> new Options(between(SWITCH,GROUP),style);
            case GROUPS -> new Groups(between(GROUP,PREV)-GROUP,nextGroup+1,style);
            case NAME -> new Title(title.name,title.group,title.used,title.number,title.count,style);
            case BAR -> new Bar(between(PREV,HUE),t==null,t!=null && Totems.enabled && t==Totems.chosen(),t!=null && t.own(),tint && t!=null && !wall,wall,style);
            case TINT -> new Tint(between(HUE,TOOL_),t==null?-1:t.hue(),t==null?0:t.ownHue(),t==null?0:t.tone,style);
            case TOOLS -> new Tools(between(TOOL_,FIELD),TotemCanvas.tool,TotemCanvas.size,TotemCanvas.mirror,style);
            case COLORS -> {
                if (canvas!=null && (canvas!=usedOf || canvas.revision!=usedAt)) {
                    used=canvas.used(8);
                    usedAt=canvas.revision;
                    usedOf=canvas;
                }
                yield new Colors(between(SWATCHES,UNDO),TotemCanvas.hue,TotemCanvas.sat,TotemCanvas.value,used,style);
            }
            default -> new Edit(between(UNDO,CANVAS),canvas!=null && canvas.undoes(),canvas!=null && canvas.redoes(),canvas==null || canvas.empty(),style);
        };
    }
}
