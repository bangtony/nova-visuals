package nova.visuals;

import java.util.Properties;

/**
 * The Studio page: your own model in the middle of a scene, a tile for every cosmetic below it, and the settings of the
 * chosen one beside it. This class holds the camera, the movement of the model and the controls. StudioRenderer draws it.
 */
final class Studio {
    static final int TRAILS=0,AURAS=1,JUMP_PULSE=2,WINGS=3,HANDS=4;
    static final String[] NAMES={"Trails","Auras","Jump Pulse","Wings","Hands"};
    static final MenuIcon[] ICONS={MenuIcon.TRAILS,MenuIcon.AURAS,MenuIcon.JUMP_PULSE,MenuIcon.WINGS,MenuIcon.HANDS};
    static final TrackerDialog.Widget[] WIDGETS={TrackerDialog.Widget.TRAILS,TrackerDialog.Widget.AURAS,
            TrackerDialog.Widget.JUMP_PULSE,TrackerDialog.Widget.WINGS,TrackerDialog.Widget.HANDS};
    static final String[] POSES={"Stand","Walk","Run","Jump"};
    static final int STAND=0,WALK=1,RUN=2,JUMP=3;

    // The stage is the whole page below the line of its header, up to the edges of the pane in Menu.shell.
    // The controls lie on it as one block that follows the player.
    static final int X=530,Y=115,W=1605,H=1269,RADIUS=26;
    /** How far the frame of the stage goes on behind the header, so that only the lower corners are round. */
    static final int OVER=32;
    static final int TILES=5,TILE_W=136,TILE_H=136,TILE_GAP=12,BUTTON=68,BUTTON_GAP=12;
    static final int DOCK_W=TILES*TILE_W+(TILES-1)*TILE_GAP, BUTTONS=4, SEGMENTS_W=DOCK_W-BUTTONS*(BUTTON+BUTTON_GAP), TILES_Y=BUTTON+14, DOCK_H=TILES_Y+TILE_H;
    static final int DOCK_Y=Y+H-26-DOCK_H;
    /** The settings open here. */
    static final int RIGHT=X+W-16,PANEL_X=RIGHT-TrackerDialog.W;
    static final int TILE=0,SWITCH=10,POSE=20,SPIN=30,FLIP=31,RESET=32,SETUP=33,STAGE=40;

    static int pose;
    static boolean spin;
    static void load(Properties p) {
        try { pose=Math.clamp(Integer.parseInt(p.getProperty("studio.pose","0")),0,POSES.length-1); }
        catch(NumberFormatException e) { pose=STAND; }
        spin=Boolean.parseBoolean(p.getProperty("studio.spin","false"));
    }
    static void save(Properties p) {
        p.setProperty("studio.pose",Integer.toString(pose));
        p.setProperty("studio.spin",Boolean.toString(spin));
    }

    /** The cosmetic with these settings, or -1. */
    static int of(TrackerDialog.Widget widget) {
        for(int i=0;i<WIDGETS.length;i++) if(WIDGETS[i]==widget) return i;
        return -1;
    }
    static int tileX(int i) { return i*(TILE_W+TILE_GAP); }
    static int buttonX(int i) { return SEGMENTS_W+BUTTON_GAP+i*(BUTTON+BUTTON_GAP); }

    // The camera. Every value runs after its target.
    static final double LENS=1/Math.tan(Math.toRadians(15));
    private static final double FRONT=-.42,PITCH=.13,MIN_ZOOM=.045,MAX_ZOOM=11;
    private double yaw=FRONT-1.1,pitch=.34,zoom=.72,aim=.98;
    private double wantedYaw=FRONT,wantedPitch=PITCH,wantedZoom=1,wantedAim=.98;
    private double pan,wantedPan,docked,light=-1,space=StudioPanel.Param.ROOM.part(),sway=1,appeared,velocity;
    // The model.
    static final int JUMPS=6;
    private static final double AIR=.56,HIGH=.62;
    private final double[] jumps={-100,-100,-100,-100,-100,-100};
    private double time=60,flow=60,step,lift,hold,travelX,travelZ,walked,walking,running,auraPhase,trailPhase,passed,nextJump=61.2;
    private double pointerX,pointerY;
    final StudioRenderer.Pose limbs=new StudioRenderer.Pose();

    private int open=-1,pressed=-1;
    private double grabX,grabY;
    private long last,lastDrag;
    int hover=-1;

    /** The cosmetic whose settings are open, or -1. */
    int open() { return open; }
    void open(int cosmetic) {
        if(cosmetic==open) return;
        open=cosmetic;
        // Show the side on which the cosmetic can be seen.
        switch(cosmetic) {
            case TRAILS -> look(2.55,.30,.96,.92);
            case AURAS -> look(-.36,.24,Math.clamp(1.32/(Auras.Param.RADIUS.value*.01),.72,1),.92);
            case JUMP_PULSE -> look(-.5,.44,Math.clamp(4.2/JumpPulse.Param.RADIUS.value,.66,1),.62);
            case WINGS -> look(Math.PI-.52,.12,.96,1.02);
            case HANDS -> look(.86,.12,1.9,1.12);
            default -> front();
        }
    }
    private void look(double yaw,double pitch,double zoom,double aim) {
        // The short way round.
        wantedYaw=this.yaw+Math.IEEEremainder(yaw-this.yaw,2*Math.PI);
        wantedPitch=pitch;
        wantedZoom=zoom;
        wantedAim=aim;
        wantedPan=0;
        velocity=0;
    }
    void front() { look(FRONT,PITCH,1,.98); }

    /** Whether the model shows it: it is switched on, or its settings are open. */
    boolean shows(int cosmetic) {
        return cosmetic==open || switch(cosmetic) {
            case TRAILS -> Trails.enabled;
            case AURAS -> Auras.enabled;
            case JUMP_PULSE -> JumpPulse.enabled;
            case WINGS -> Wings.enabled;
            default -> Hands.enabled;
        };
    }

    double yaw() { return yaw+.15*sway*Math.sin(time*.55); }
    double pitch() { return pitch; }
    double light() { return Math.max(0,light); }
    double time() { return time; }
    /** The time of the clouds and the stars. */
    double flow() { return flow; }
    double passed() { return passed; }
    double walked() { return walked; }
    /** The stars stay behind while the player walks. */
    double travelX() { return travelX; }
    double travelZ() { return travelZ; }
    double walking() { return walking; }
    double auraPhase() { return auraPhase; }
    double trailPhase() { return trailPhase; }
    /** The middle of the player on the page. */
    private double centerX() { return X+W*.5+((X+PANEL_X)*.5-X-W*.5)*docked; }
    private static final double CENTER_Y=(Y+DOCK_Y)*.5+38;
    double dockX() { return centerX()-DOCK_W*.5; }
    /**
     * The wall is a mirror that is turned by this angle, so the reflection stands on the left and not behind the player.
     * Beside open settings there is less room for it.
     */
    double mirrorTurn() { return Math.toRadians(14-4*docked); }
    double shiftX() { return 2*(centerX()-X-W*.5)/W; }
    double shiftY() { return -2*(CENTER_Y-Y-H*.5)/H; }
    /** Design pixels of one block at the place of the player. */
    private double unit() { return unit(zoom); }
    private double unit(double zoom) { return (288-32*docked)*zoom; }
    private double distance() { return LENS*H*.5/unit(); }
    /** The room is round. The camera is always inside: farther away than usual, the room grows with the distance. */
    double roomSize() { return Math.max(1,distance()/9.3); }
    double wall() { return 5.4*space*roomSize(); }
    double roomCenter() { return Math.max(0,(distance()+1-wall())*.5); }
    double eyeX() { return pan; }
    double eyeY() { return Math.max(.10,aim+lift+distance()*Math.sin(pitch)); }
    double eyeZ() { return distance()*Math.cos(pitch); }

    double height(double at) {
        for(double start:jumps) {
            double u=(at-start)/AIR;
            if(u>0 && u<1) return HIGH*4*u*(1-u);
        }
        return 0;
    }
    double hop() { return height(time); }
    /** Seconds since one of the last jumps started its wave. */
    double sinceContact(int i) { return time-jumps[i]-(JumpPulse.landing?AIR:0); }

    /** The middle of the head on the page: x, y and design pixels per block. */
    private void head(double[] out) {
        double y=1.645+hop()-eyeY(),z=-eyeZ(),c=Math.cos(pitch),s=Math.sin(pitch);
        double vy=c*y-s*z,vz=s*y+c*z,scale=LENS*H*.5/-vz;
        out[0]=centerX()-pan*scale;
        out[1]=Y+H*.5-shiftY()*H*.5-vy*scale;
        out[2]=scale;
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    void advance(long now,double px,double py,boolean panel,boolean lightTheme,boolean over) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        passed=dt;
        time+=dt;
        flow+=dt*StudioPanel.Param.MOTION.part();
        space=follow(space,StudioPanel.Param.ROOM.part(),dt,9);
        appeared=Math.min(1,appeared+dt/.9);
        docked=follow(docked,panel?1:0,dt,9);
        if(Math.abs(docked-(panel?1:0))<.0005) docked=panel?1:0;
        light=light<0?(lightTheme?1:0):follow(light,lightTheme?1:0,dt,9);
        boolean grabbed=pressed==STAGE;
        if(!grabbed) {
            // A push goes on for a moment.
            wantedYaw+=velocity*dt;
            velocity*=Math.exp(-dt*3.6);
            if(spin) wantedYaw+=.55*dt;
        }
        double rate=grabbed?26:appeared<1?4.2:7.5;
        yaw=follow(yaw,wantedYaw,dt,rate);
        pitch=follow(pitch,wantedPitch,dt,rate);
        zoom=Math.exp(follow(Math.log(zoom),Math.log(wantedZoom),dt,appeared<1?4.2:9));
        pan=follow(pan,wantedPan,dt,9);
        aim=follow(aim,wantedAim,dt,7.5);
        // The camera goes along with a jump, a little late.
        lift=follow(lift,hop()*.8,dt,6);
        sway=follow(sway,spin || grabbed || now-lastDrag<2_500_000_000L?0:1,dt,1.6);
        hover=grabbed?STAGE:over?-1:hit(px,py);
        pointerX=px;
        pointerY=py;
        move(dt);
    }
    private void move(double dt) {
        boolean goes=pose==WALK || pose==RUN;
        walking=follow(walking,goes?1:0,dt,7);
        running=follow(running,pose==RUN?1:0,dt,7);
        step+=dt*(7.2+4.6*running);
        double way=dt*(.55+.75*running)*walking;
        travelX=(travelX+way*Math.sin(yaw()))%11;
        travelZ=(travelZ+way*Math.cos(yaw()))%5;
        walked+=dt*(1.72+(.9+1.5*running)*walking);
        auraPhase+=dt*.01*Auras.Param.SPEED.value;
        trailPhase+=dt*.01*Trails.Param.SPEED.get();
        // A wave needs a jump.
        double pause=pose==JUMP?1.35:open==JUMP_PULSE?1.7:shows(JUMP_PULSE)?2.6:0;
        if(pause==0) nextJump=time+.5;
        else {
            nextJump=Math.min(nextJump,time+pause);
            if(time>=nextJump) {
                System.arraycopy(jumps,0,jumps,1,JUMPS-1);
                jumps[0]=time;
                nextJump=time+pause;
            }
        }
        double air=Math.min(1,hop()*2.2),swing=walking*(.52+.42*running)*(1-.45*air);
        double a=Math.cos(step),breath=Math.sin(time*1.9);
        var p=limbs;
        p.rightLeg=(float)(1.25*swing*a+.34*air);
        p.leftLeg=(float)(-1.25*swing*a-.24*air);
        p.rightArm=(float)(-swing*a*1.1-.20*air+.035*breath);
        p.leftArm=(float)(swing*a*1.1-.30*air-.035*breath);
        // A raised hand shows the knife.
        hold=follow(hold,!shows(HANDS)?0:open==HANDS?1:.25,dt,7);
        p.rightArm+=(float)((.86-.5*walking)*hold);
        p.rightOut=p.leftOut=(float)(.075+.022*breath+.20*air+.05*running);
        p.lean=(float)(.085*running*walking);
        // The head follows the pointer, as far as a neck allows.
        head(spot);
        double dx=(pointerX-spot[0])/spot[2],dy=(spot[1]-pointerY)/spot[2];
        double turn=Math.IEEEremainder(Math.atan2(dx,2.2)-yaw(),2*Math.PI);
        double reach=Math.abs(turn)>1.9?0:1;
        p.headYaw=(float)follow(p.headYaw,reach*Math.clamp(turn,-.72,.72),dt,7);
        p.headPitch=(float)follow(p.headPitch,reach*Math.clamp(-Math.atan2(dy,3.4)-pitch*.4,-.36,.30),dt,7);
    }
    private final double[] spot=new double[3];

    int hit(double px,double py) {
        double x=px-dockX(),y=py-DOCK_Y;
        if(x>=0 && x<DOCK_W && y>=0 && y<DOCK_H) {
            if(y<BUTTON) {
                if(x<SEGMENTS_W) return POSE+Menu.segmentAt(x,0,SEGMENTS_W,POSES.length);
                for(int i=0;i<BUTTONS;i++) if(x>=buttonX(i) && x<buttonX(i)+BUTTON) return SPIN+i;
            } else if(y>=TILES_Y) {
                int i=(int)(x/(TILE_W+TILE_GAP));
                if(x-tileX(i)<TILE_W) return (y>=TILES_Y+TILE_H-50?SWITCH:TILE)+i;
            }
            return -1;
        }
        return px>=X && px<X+W && py>=Y && py<Y+H?STAGE:-1;
    }

    /** True when the press belongs to the scene or its controls. */
    boolean press(double px,double py) {
        pressed=hit(px,py);
        if(pressed==STAGE) {
            grabX=px;
            grabY=py;
            velocity=0;
            wantedYaw=yaw();
            yaw=wantedYaw;
            sway=0;
            lastDrag=System.nanoTime();
        }
        return pressed>=0;
    }
    boolean dragging() { return pressed>=0; }
    void drag(double px,double py) {
        if(pressed!=STAGE) return;
        long now=System.nanoTime();
        double turn=(px-grabX)*.0082,dt=Math.max(.001,(now-lastDrag)*1e-9);
        wantedYaw+=turn;
        velocity+=(Math.clamp(turn/dt,-7.,7.)-velocity)*(1-Math.exp(-dt*24));
        wantedPitch=Math.clamp(wantedPitch+(py-grabY)*.0052,-.10,1.15);
        grabX=px;
        grabY=py;
        lastDrag=now;
    }
    /** The control that was clicked, or -1. */
    int release(double px,double py) {
        int action=pressed==hit(px,py)?pressed:-1;
        if(pressed==STAGE) {
            // A pointer that has stopped before the release does not push.
            boolean rested=System.nanoTime()-lastDrag>70_000_000L;
            drag(px,py);
            if(rested) velocity=0;
        }
        pressed=-1;
        return action;
    }
    void letGo() { pressed=-1; }
    /** The wheel brings closer what is under the pointer. */
    void zoom(double steps,double px,double py) {
        double before=wantedZoom,unit=unit(before);
        wantedZoom=Math.clamp(before*Math.pow(1.16,steps),MIN_ZOOM,MAX_ZOOM);
        double part=1-before/wantedZoom,reach=Math.max(0,1-1/wantedZoom);
        wantedPan=Math.clamp(wantedPan+(px-centerX())/unit*part,-1.3*reach,1.3*reach);
        wantedAim=wantedZoom<=1?wantedAim+(.98-wantedAim)*Math.min(1,Math.abs(steps)*.25)
                :Math.clamp(wantedAim+(CENTER_Y-py)/unit*part,.98-1.0*reach,.98+1.15*reach);
    }
    /** Shows the other side. */
    void flip() {
        wantedYaw+=wantedYaw>yaw?-Math.PI:Math.PI;
        velocity=0;
    }
}
