package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;

/**
 * The third page of the Studio: a theatre in which the own player performs the emotes. The emotes are on the left, the wheel of the game
 * is on the right and takes them by drag and drop, and the time of the emote runs below the stage. This class holds the camera, the clock
 * and the controls. EmoteStage draws the theatre, Menu.paintEmotes the controls.
 */
final class EmoteStudio {
    /** Every emote, in the order of the cards. */
    static final int[] EMOTES={EmoteWheel.CAGE,EmoteWheel.CIGAR_3D,EmoteWheel.CIGAR_1P};

    // The three parts of the controls, then what is only moved over them.
    static final int LIST=0,WHEEL=1,BAR=2,PARTS=3,KNOB=3,GHOST=4;
    static final int PAD=4,EDGE=30,GAP=12;
    static final int LIST_W=376,HEAD=72,CARD_H=108,LIST_H=HEAD+EMOTES.length*(GAP+CARD_H)+GAP+HEAD;
    static final int OUTER=224,INNER=104,POP=9,DISC=2*(OUTER+POP+3),ROW=68,WHEEL_W=DISC,WHEEL_H=DISC+GAP+ROW,COUNTS_W=WHEEL_W-2*(ROW+GAP);
    static final int BAR_W=786,GAME_W=202,BAR_H=76,TRACK_X=88,TRACK_W=260,TIME_X=TRACK_X+TRACK_W+46,LOOP_X=446,VIEW_X=LOOP_X+62,GAME_X=VIEW_X+66,SMALL=56;
    static final int KNOB_SIZE=34,GHOST_SIZE=92;
    // What can be pressed.
    static final int CARD=0,SPRAY_SWITCH=8,SPRAY=9,SWITCH=10,SLOT=20,COUNT=30,CLEAR=40,SETUP=41,PLAY=50,TRACK=51,LOOP=52,VIEW=53,GAME=54,STAGE=60;

    /** The emote on the stage, and whether it begins again after its end. */
    static int chosen=EMOTES[0];
    static boolean loop=true;
    static void load(Properties p) {
        try { chosen=Integer.parseInt(p.getProperty("studio.emote","")); }
        catch (NumberFormatException e) { chosen=EMOTES[0]; }
        if (card(chosen)<0) chosen=EMOTES[0];
        loop=Boolean.parseBoolean(p.getProperty("studio.emoteLoop","true"));
    }
    static void save(Properties p) {
        p.setProperty("studio.emote",Integer.toString(chosen));
        p.setProperty("studio.emoteLoop",Boolean.toString(loop));
    }
    static int card(int emote) {
        for (int i=0;i<EMOTES.length;i++) if (EMOTES[i]==emote) return i;
        return -1;
    }
    static boolean firstPerson(int emote) { return emote==EmoteWheel.CIGAR_1P; }

    // ---- The clock ----
    final Emotes.Stage stage=new Emotes.Stage();
    private boolean playing=true;
    private double at,rest=.9;
    /** The emote that is still on the stage. Another one comes while it is dark. */
    int shown=chosen;
    double dark=1,curtain,time,passed;
    /** Whether the blocks of the theatre are there, see EmoteStage. */
    boolean ready;
    double part() { return Math.clamp(at/Emotes.Stage.length(shown),0.,1.); }
    private boolean ended() { return at>=Emotes.Stage.length(shown); }
    private void clock(double dt) {
        if (shown!=chosen) {
            dark=Math.min(1,dark+dt/.13);
            if (dark<1) return;
            shown=chosen;
            at=0;
            rest=.25;
            wantedYaw=yaw=firstPerson(shown)?0:Math.clamp(yaw,-LIMIT,LIMIT);
        } else dark=Math.max(0,dark-dt/.34);
        if (!ready) return;
        curtain=Math.min(1,curtain+dt/1.7);
        if (pressed!=TRACK && playing) {
            if (rest>0) {
                rest-=dt;
                if (rest<=0 && ended()) at=0;
            } else {
                at+=dt;
                if (ended()) {
                    at=Emotes.Stage.length(shown);
                    if (loop) rest=.8;
                    else playing=false;
                }
            }
        }
        stage.emote=shown;
        stage.at=ended() || at<=0?-1f:(float)at;
    }
    private void choose(int emote) {
        if (chosen==emote) {
            at=0;
            rest=0;
        }
        chosen=emote;
        playing=true;
    }
    /** Whether the player stands in a world where the emote can be played now. */
    boolean playable() { return Panels.EMOTES.enabled && Minecraft.getInstance().player!=null; }

    // ---- The camera ----
    static final double LENS=1/Math.tan(Math.toRadians(15));
    private static final double LIMIT=.80,TILT=.055;
    private static final int W=Studio.W,H=Studio.H;
    private double yaw=-.5,pitch=.16,zoom=.8,wantedYaw,wantedPitch=TILT,wantedZoom=1,velocity,near,pullX,pullY;
    private double middle=Double.NaN;
    double pullX() { return pullX; }
    double pullY() { return pullY; }
    final StudioRenderer.Pose limbs=new StudioRenderer.Pose();
    /** Where the eye is and how it looks. */
    double eyeX,eyeY,eyeZ,turn,tilt,lens,shiftX,shiftY;

    void front() {
        wantedYaw=0;
        wantedPitch=TILT;
        wantedZoom=1;
        velocity=0;
    }
    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    private static double smooth(double u) {
        u=Math.clamp(u,0.,1.);
        return u*u*(3-2*u);
    }

    private long last;
    int hover=-1;
    /** The window of the settings has these edges. Without one, all of the stage lies to the right of them. */
    void advance(long now,double px,double py,double left,double top,double right,double bottom,boolean over) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        passed=dt;
        time+=dt;
        for (int i=0;i<PARTS;i++) {
            boolean covered=right>left && left<left(i)+width(i) && right>left(i) && top<top(i)+height(i) && bottom>top(i);
            // The time runs beside the window, so it stays.
            seen[i]=follow(seen[i],covered && i!=BAR?0:1,dt,13);
        }
        double from=left(LIST)+LIST_W*seen[LIST],to=left(WHEEL)+WHEEL_W*(1-seen[WHEEL]);
        if (right>left) {
            if ((left+right)*.5>Studio.X+W*.5) to=Math.min(to,Math.max(left,from+260));
            else from=Math.max(from,Math.min(right,to-260));
        }
        double goal=(from+to)*.5;
        middle=Double.isNaN(middle)?goal:follow(middle,goal,dt,9);
        clock(dt);
        boolean grabbed=pressed==STAGE;
        if (!grabbed) {
            wantedYaw=Math.clamp(wantedYaw+velocity*dt,-LIMIT,LIMIT);
            velocity*=Math.exp(-dt*3.8);
        }
        double rate=grabbed?24:time<1.4?2.6:7;
        yaw=follow(yaw,wantedYaw,dt,rate);
        pitch=follow(pitch,wantedPitch,dt,rate);
        zoom=Math.exp(follow(Math.log(zoom),Math.log(wantedZoom),dt,time<1.4?2.6:9));
        // The camera comes closer as long as there is something to see.
        double s=stage.at<0?0:smooth((stage.at-.15)/1.5)*(1-smooth((stage.at-Emotes.Stage.length(shown)+1.1)/1.1));
        near=follow(near,s,dt,5);
        boolean inside=!over && px>=Studio.X && py>=Studio.Y;
        pullX=follow(pullX,inside?Math.clamp((px-middle)/(W*.5),-1.,1.):0,dt,3.5);
        pullY=follow(pullY,inside?Math.clamp((py-Studio.Y-H*.45)/(H*.5),-1.,1.):0,dt,3.5);
        look();
        move(dt);
        lift=follow(lift,carrying?1:0,dt,18);
        aimed=follow(aimed,hover==TRACK || pressed==TRACK?1:0,dt,16);
        hover=grabbed?STAGE:over && pressed<0?-1:hit(px,py);
    }
    private void look() {
        double high=(H-Math.max(0,StageRoom.BELOW+BAR_H))*.5,down=-2*(high-H*.5)/H;
        if (firstPerson(shown)) {
            // From the stage into the hall, with the eyes of the player.
            eyeX=0;
            eyeY=1.62;
            eyeZ=.12;
            turn=Math.PI-yaw*.8-pullX*.05-Math.toRadians(stage.lookAside());
            tilt=(pitch-TILT)*.7+pullY*.03+Math.toRadians(stage.lookDown());
            lens=1/Math.tan(Math.toRadians(35))*Math.max(1,zoom*.8+.2);
            shiftX=shiftY=0;
            return;
        }
        double unit=318*zoom*(1+.44*near),aim=1.02+.36*near,away=LENS*H*.5/unit;
        turn=yaw+.045*Math.sin(time*.27)+.05*pullX;
        tilt=Math.clamp(pitch+.010*Math.sin(time*.21+1)+.016*pullY,.004,.5);
        eyeX=Math.sin(turn)*Math.cos(tilt)*away;
        eyeY=aim+Math.sin(tilt)*away;
        eyeZ=Math.cos(turn)*Math.cos(tilt)*away;
        lens=LENS;
        shiftX=2*(middle-Studio.X-W*.5)/W;
        shiftY=down;
    }
    /** Between the emotes the player breathes and looks at the cursor. */
    private void move(double dt) {
        double breath=Math.sin(time*1.9);
        var p=limbs;
        p.rightArm=(float)(.035*breath);
        p.leftArm=-p.rightArm;
        p.rightOut=p.leftOut=(float)(.07+.022*breath);
        p.headYaw=(float)follow(p.headYaw,Math.clamp(pullX*.55+turn*.4,-.6,.6),dt,6);
        p.headPitch=(float)follow(p.headPitch,Math.clamp(pullY*.26+.02,-.3,.3),dt,6);
    }

    // ---- The controls ----
    private final double[] seen={1,1,1};
    double shown(int part) { return seen[part]; }
    double left(int part) {
        return switch(part) {
            case LIST -> Studio.X+EDGE;
            case WHEEL -> Studio.X+W-EDGE-WHEEL_W;
            default -> Double.isNaN(middle)?Studio.X+(W-BAR_W)*.5:Math.clamp(middle-BAR_W*.5,Studio.X+EDGE,Studio.X+W-EDGE-BAR_W);
        };
    }
    double top(int part) { return part==BAR?Studio.Y+H-StageRoom.BELOW-BAR_H:Studio.Y+(H-60-height(part))*.5; }
    private static int width(int part) { return part==LIST?LIST_W:part==WHEEL?WHEEL_W:BAR_W; }
    private static int height(int part) { return part==LIST?LIST_H:part==WHEEL?WHEEL_H:BAR_H; }
    static int artW(int part) { return width(part)+2*PAD; }
    static int artH(int part) { return height(part)+2*PAD; }
    static int cardY(int i) { return HEAD+GAP+i*(CARD_H+GAP); }

    /** The place of the wheel here, as in EmoteWheel, or -1. */
    private int slot(double px,double py) {
        if (seen[WHEEL]<.5) return -1;
        double x=px-left(WHEEL)-DISC*.5,y=py-top(WHEEL)-DISC*.5,far=Math.hypot(x,y);
        if (far<INNER || far>OUTER+POP) return -1;
        int count=Panels.EMOTES.slotCount();
        double step=2*Math.PI/count,angle=Math.atan2(y,x)-EmoteWheel.angleOffset(count)+step*.5;
        return Math.clamp((int)((angle%(2*Math.PI)+2*Math.PI)%(2*Math.PI)/step),0,count-1);
    }
    int hit(double px,double py) {
        double x=px-left(BAR),y=py-top(BAR);
        if (x>=0 && x<BAR_W && y>=0 && y<BAR_H) {
            if (x<TRACK_X-18) return PLAY;
            if (x<TRACK_X+TRACK_W+14) return TRACK;
            if (Math.abs(y-BAR_H*.5)>SMALL*.5) return -1;
            return x>=LOOP_X && x<LOOP_X+SMALL?LOOP:x>=VIEW_X && x<VIEW_X+SMALL?VIEW:x>=GAME_X && x<GAME_X+GAME_W?GAME:-1;
        }
        x=px-left(LIST);
        y=py-top(LIST);
        if (seen[LIST]>.5 && x>=0 && x<LIST_W && y>=0 && y<LIST_H) {
            if (y>=LIST_H-HEAD) return x>=LIST_W-104?SPRAY_SWITCH:SPRAY;
            if (y<HEAD) return x>=LIST_W-104?SWITCH:-1;
            int i=(int)((y-HEAD-GAP)/(CARD_H+GAP));
            return i<EMOTES.length && y>=HEAD+GAP && y<cardY(i)+CARD_H?CARD+i:-1;
        }
        x=px-left(WHEEL);
        y=py-top(WHEEL);
        if (seen[WHEEL]>.5 && x>=0 && x<WHEEL_W && y>=0 && y<WHEEL_H) {
            int slot=slot(px,py);
            if (slot>=0) return SLOT+slot;
            if (y<DISC+GAP) return Math.hypot(x-DISC*.5,y-DISC*.5)<=OUTER?-1:STAGE;
            if (x<COUNTS_W) return COUNT+Math.min(EmoteWheel.SLOT_COUNTS.length-1,(int)(x*EmoteWheel.SLOT_COUNTS.length/COUNTS_W));
            return x>=COUNTS_W+GAP && x<COUNTS_W+GAP+ROW?CLEAR:x>=WHEEL_W-ROW?SETUP:-1;
        }
        return px>=Studio.X && px<Studio.X+W && py>=Studio.Y && py<Studio.Y+H?STAGE:-1;
    }

    private int pressed=-1,cargo,origin=-1;
    private double grabX,grabY,downX,downY,cursorX,cursorY,lift,aimed;
    private boolean carrying;
    private long lastDrag;
    boolean carrying() { return carrying; }
    double carriedX() { return cursorX; }
    double carriedY() { return cursorY; }
    /** How far the carried emote has come out of its place. */
    double lifted() { return .6+.4*lift; }
    /** The size of the knob on the line of the time. */
    double knob() { return .62+.38*aimed; }

    /** True when the press belongs to the scene or its controls. */
    boolean press(double px,double py) {
        pressed=hit(px,py);
        carrying=false;
        cargo=EmoteWheel.NONE;
        origin=-1;
        grabX=downX=cursorX=px;
        grabY=downY=cursorY=py;
        if (pressed==STAGE) {
            velocity=0;
            lastDrag=System.nanoTime();
        } else if (pressed>=CARD && pressed<CARD+EMOTES.length) cargo=EMOTES[pressed-CARD];
        else if (pressed>=SLOT && pressed<SLOT+EmoteWheel.MAX_SLOTS) {
            origin=pressed-SLOT;
            cargo=Panels.EMOTES.slot(origin);
        } else if (pressed==TRACK) scrub(px);
        return pressed>=0;
    }
    boolean dragging() { return pressed>=0; }
    private void scrub(double px) {
        at=Math.clamp((px-left(BAR)-TRACK_X)/TRACK_W,0.,1.)*Emotes.Stage.length(shown);
        rest=0;
    }
    void drag(double px,double py) {
        cursorX=px;
        cursorY=py;
        if (pressed==TRACK) scrub(px);
        else if (pressed==STAGE) {
            long now=System.nanoTime();
            double turn=-(px-grabX)*.0042,dt=Math.max(.001,(now-lastDrag)*1e-9);
            wantedYaw=Math.clamp(wantedYaw+turn,-LIMIT,LIMIT);
            velocity+=(Math.clamp(turn/dt,-3.,3.)-velocity)*(1-Math.exp(-dt*24));
            wantedPitch=Math.clamp(wantedPitch+(py-grabY)*.0026,.005,.46);
            grabX=px;
            grabY=py;
            lastDrag=now;
        } else if (cargo!=EmoteWheel.NONE && !carrying && Math.hypot(px-downX,py-downY)>=9) {
            carrying=true;
            lift=0;
        }
    }
    /** What was clicked or changed, or -1. */
    int release(double px,double py) {
        int was=pressed,action=was==hit(px,py)?was:-1;
        boolean carried=carrying;
        letGo();
        if (carried) return drop(slot(px,py),px,py);
        if (was==TRACK) return -1;
        if (was==STAGE) {
            if (System.nanoTime()-lastDrag>70_000_000L) velocity=0;
            return -1;
        }
        if (action<0) return -1;
        if (action<CARD+EMOTES.length) choose(EMOTES[action-CARD]);
        else if (action>=SLOT && action<SLOT+EmoteWheel.MAX_SLOTS) {
            // An empty place takes the emote of the stage, any other one shows its own.
            int there=Panels.EMOTES.slot(action-SLOT);
            if (there==EmoteWheel.NONE) Panels.EMOTES.assign(action-SLOT,chosen);
            else choose(there);
        } else if (action>=COUNT && action<COUNT+EmoteWheel.SLOT_COUNTS.length) {
            if (Panels.EMOTES.slotCount.value==action-COUNT) return -1;
            Panels.EMOTES.slotCount.value=action-COUNT;
            Panels.EMOTES.changed();
        } else switch(action) {
            case CLEAR -> Panels.EMOTES.restoreSlots();
            case PLAY -> {
                if (playing && ended()) {
                    at=0;
                    rest=0;
                } else {
                    playing=!playing;
                    if (playing && ended()) at=0;
                    if (playing) rest=0;
                }
            }
            case LOOP -> loop=!loop;
            case VIEW -> front();
            default -> {}
        }
        return action;
    }
    /** The carried emote goes to this place. Two places change their emotes, and beside the wheel an emote is taken off it. */
    private int drop(int slot,double px,double py) {
        var wheel=Panels.EMOTES;
        if (slot>=0) {
            if (slot==origin) return -1;
            if (origin>=0) wheel.assign(origin,wheel.slot(slot));
            wheel.assign(slot,cargo);
            return SLOT+slot;
        }
        if (origin<0 || Math.hypot(px-left(WHEEL)-DISC*.5,py-top(WHEEL)-DISC*.5)<=OUTER+24) return -1;
        wheel.assign(origin,EmoteWheel.NONE);
        return SLOT+origin;
    }
    void letGo() {
        pressed=-1;
        carrying=false;
    }
    void zoom(double steps) { wantedZoom=Math.clamp(wantedZoom*Math.pow(1.13,steps),.72,2.3); }

    /** Everything the drawing of the controls depends on. */
    record Look(int hover,int shown,boolean playing,boolean loop,boolean playable,boolean setup,int cargo,int origin,int target,
                int count,java.util.List<Integer> slots,String key,Appearance style) {
        /** What this part shows of it. The others are not painted again. */
        Look only(int part) {
            int over=switch(part) {
                case LIST -> hover<SLOT?hover:-1;
                case WHEEL -> hover>=SLOT && hover<PLAY?hover:-1;
                case BAR -> hover>=PLAY && hover<STAGE && hover!=TRACK?hover:-1;
                default -> -1;
            };
            boolean list=part==LIST,wheel=part==WHEEL,bar=part==BAR;
            return new Look(over,part<=BAR?shown:0,bar && playing,bar && loop,bar && playable,wheel && setup,part>=GHOST || wheel?cargo:0,wheel?origin:-1,wheel?target:-1,
                    list || wheel?count:0,list || wheel?slots:java.util.List.of(),wheel?key:"",style);
        }
    }
    Look look(Appearance style,boolean setup) {
        var wheel=Panels.EMOTES;
        var slots=new Integer[wheel.slotCount()];
        for (int i=0;i<slots.length;i++) slots[i]=wheel.slot(i);
        boolean ends=ended() && !loop;
        return new Look(carrying?-1:hover,chosen,playing && !ends,loop,playable(),setup,carrying?cargo:EmoteWheel.NONE,carrying?origin:-1,carrying?slot(cursorX,cursorY):-1,
                slots.length,java.util.List.of(slots),wheel.wheelKeyPart.name(true),style);
    }
}
