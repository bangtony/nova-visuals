package nova.visuals;

import java.util.Properties;

/**
 * The Studio page: your own model in the middle of a scene, a tile for every cosmetic below it, and the settings of the
 * chosen one beside it. This class holds the camera, the movement of the model and the controls. StudioRenderer draws it.
 */
final class Studio {
    static final int TRAILS=0,AURAS=1,JUMP_PULSE=2,WINGS=3,HANDS=4,CAPES=5;
    static final String[] NAMES={"Trails","Auras","Jump Pulse","Wings","Hands","Capes"};
    static final MenuIcon[] ICONS={MenuIcon.TRAILS,MenuIcon.AURAS,MenuIcon.JUMP_PULSE,MenuIcon.WINGS,MenuIcon.HANDS,MenuIcon.CAPE};
    static final TrackerDialog.Widget[] WIDGETS={TrackerDialog.Widget.TRAILS,TrackerDialog.Widget.AURAS,
            TrackerDialog.Widget.JUMP_PULSE,TrackerDialog.Widget.WINGS,TrackerDialog.Widget.HANDS,TrackerDialog.Widget.CAPES};
    /** With the last one the player walks through the room with the keys of the game. */
    static final String[] POSES={"Stand","Walk","Run","Jump","Control"};
    static final int STAND=0,WALK=1,RUN=2,JUMP=3,CONTROL=4;

    // The stage is the whole page below the line of its header, up to the edges of the pane in Menu.shell.
    // The controls lie on it as one block that follows the player. Both give way to the window of the settings.
    static final int X=530,Y=115,W=1605,H=1269,RADIUS=26;
    /** How far the frame of the stage goes on behind the header, so that only the lower corners are round. */
    static final int OVER=32;
    static final int TILES=6,TILE_W=128,TILE_H=136,TILE_GAP=10,BUTTON=68,BUTTON_GAP=12;
    static final int DOCK_W=TILES*TILE_W+(TILES-1)*TILE_GAP, BUTTONS=4, SEGMENTS_W=DOCK_W-BUTTONS*(BUTTON+BUTTON_GAP), TILES_Y=BUTTON+14, DOCK_H=TILES_Y+TILE_H;
    // Leave room for the antialiased outlines at the texture edges, outside the hit boxes.
    static final int PAD=4, ART_W=DOCK_W+2*PAD, ART_H=DOCK_H+2*PAD;
    private static final int BELOW=26,DOCK_Y=Y+H-BELOW-DOCK_H;
    /** The right ends of the poses. Longer words get more room. */
    static final int[] POSE_ENDS={94,180,256,344,SEGMENTS_W};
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
    private double pan,wantedPan,light=-1,space=StudioPanel.Param.ROOM.part(),sway=1,appeared,velocity;
    // The model.
    static final int JUMPS=6;
    private static final double AIR=.56,HIGH=.62;
    private final double[] jumps={-100,-100,-100,-100,-100,-100};
    private double time=60,flow=60,step,lift,hold,travelX,travelZ,walked,walking,running,auraPhase,trailPhase,passed,nextJump=61.2;
    // Control. The place of the player in the room and the way they look, both 0 in the other poses. The camera comes a little late.
    private double right,near,free,placeX,placeZ,speedX,speedZ,heading,cameraX,cameraZ;
    private boolean fast,leap;
    private final double[] contactX=new double[JUMPS],contactZ=new double[JUMPS];
    // Where the player has been in the last seconds, for the trail.
    private static final int STEPS=256;
    private static final double STEP=3.05/(STEPS-2);
    private final double[] pastX=new double[STEPS],pastZ=new double[STEPS],pastTime=new double[STEPS];
    private int past;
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
            case TRAILS -> look(2.66,.30,.96,.92);
            case AURAS -> look(-.46,.24,Math.clamp(1.32/(Auras.Param.RADIUS.value*.01),.72,1),.92);
            case JUMP_PULSE -> look(-.5,.44,Math.clamp(4.2/JumpPulse.Param.RADIUS.value,.66,1),.62);
            case WINGS -> look(Math.PI-.45,.12,.96,1.02);
            case CAPES -> look(Math.PI-.35,.10,1.08,.96);
            case HANDS -> look(1.02,.12,1.9,1.12);
            default -> front();
        }
    }
    private void look(double yaw,double pitch,double zoom,double aim) {
        // The short way round. The view is that of the player, wherever they look.
        wantedYaw=this.yaw+Math.IEEEremainder(yaw-heading-this.yaw,2*Math.PI);
        viewPitch=pitch;
        viewZoom=zoom;
        viewAim=aim;
        velocity=0;
        frame();
    }
    /** Whoever walks needs to see the floor, so the camera stands farther away and a little higher. */
    private void frame() {
        wantedPitch=led?Math.max(viewPitch,.24):viewPitch;
        wantedZoom=led?Math.min(viewZoom,1)*.62:viewZoom;
        wantedAim=led?.72:viewAim;
        wantedPan=0;
    }
    private double viewPitch=PITCH,viewZoom=1,viewAim=.98;
    private boolean led;
    void front() { look(FRONT,PITCH,1,.98); }

    /** Whether the model shows it: it is switched on, or its settings are open. */
    boolean shows(int cosmetic) {
        return cosmetic==open || switch(cosmetic) {
            case TRAILS -> Trails.enabled;
            case AURAS -> Auras.enabled;
            case JUMP_PULSE -> JumpPulse.enabled;
            case WINGS -> Wings.enabled;
            case CAPES -> Capes.enabled;
            default -> Hands.enabled;
        };
    }

    /** How far the room is turned before the camera, and the player in it. */
    double yaw() { return yaw+.10*sway*Math.sin(time*.55); }
    double turn() { return yaw()+heading; }
    double pitch() { return pitch; }
    double light() { return Math.max(0,light); }
    double time() { return time; }
    /** The time of the clouds and the stars. */
    double flow() { return flow; }
    double passed() { return passed; }
    double walked() { return walked; }
    /** The stars stay behind while the player walks. */
    double travelX() { return travelX+placeX/roomSize(); }
    double travelZ() { return travelZ+placeZ/roomSize(); }
    double walking() { return walking; }
    /** How fast the player goes where they look, and to their left, in blocks per second. In the middle of the room they walk on the spot. */
    double ahead() { return (4.3+1.5*running)*walking*(1-free)+(speedX*Math.sin(heading)+speedZ*Math.cos(heading))*free; }
    double aside() { return (speedX*Math.cos(heading)-speedZ*Math.sin(heading))*free; }
    double auraPhase() { return auraPhase; }
    double trailPhase() { return trailPhase; }

    /** A value that runs after its target, gets going softly and stops softly. */
    private static final class Glide {
        private double value=Double.NaN,speed;
        void to(double target,double dt) {
            if(Double.isNaN(value)) { value=target; return; }
            double e=Math.exp(-RATE*dt),d=value-target,t=(speed+RATE*d)*dt;
            speed=(speed-RATE*t)*e;
            value=target+(d+t)*e;
        }
        private static final double RATE=10.5;
    }
    private final Glide centerX=new Glide(),centerY=new Glide(),block=new Glide(),dockCenter=new Glide(),dockTop=new Glide(),dockSize=new Glide();
    /** The middle of the player on the page. */
    private double centerX() { return centerX.value; }
    /** The controls: left, top and size. In a narrow place they get smaller. */
    double dockX() { return dockCenter.value-DOCK_W*.5*dockSize.value; }
    double dockY() { return dockTop.value; }
    double dockSize() { return dockSize.value; }

    /** A free part of the stage beside the window of the settings: the middle of the player, the size of a block and the controls. */
    private static final class Place {
        double x,y,unit,dockX,dockY,size,score;
        /** The window is above or below the free part when it is "wide", otherwise beside it. */
        void set(double left,double top,double right,double bottom,boolean wide,boolean under) {
            left=Math.max(left,X);
            top=Math.max(top,Y);
            right=Math.min(right,X+W);
            bottom=Math.min(bottom,Y+H);
            x=dockX=(left+right)*.5;
            double across=right-left;
            size=wide || under?1:Math.clamp((across-24)/DOCK_W,.5,1.);
            // Where the window ends above them, the controls keep their size and go under it.
            if(under) dockX=Math.clamp(x,X+12+DOCK_W*.5,X+W-12-DOCK_W*.5);
            dockY=bottom-BELOW-DOCK_H*size;
            double high=Math.min(FREE,dockY-top);
            y=(top+dockY)*.5+38*high/FREE;
            unit=across<240 || high<170?0:288*Math.pow(Math.min(1,across/960),.8)*Math.pow(high/FREE,.8);
            // Between equal places the one nearer to the middle wins.
            score=unit*size*(1.3-.6*Math.abs(x-X-W*.5)/W);
        }
        private static final double FREE=DOCK_Y-Y;
    }
    private final Place[] places={new Place(),new Place(),new Place(),new Place()};
    private int place=-1;
    /** The scene and its controls move to the free place beside a window with these edges. */
    private void arrange(double left,double top,double right,double bottom,double dt) {
        boolean under=bottom+12<=DOCK_Y;
        places[0].set(X,Y,left,Y+H,false,under);
        places[1].set(right,Y,X+W,Y+H,false,under);
        places[2].set(X,Y,X+W,top,true,false);
        places[3].set(X,bottom,X+W,Y+H,true,false);
        int best=0;
        for(int i=1;i<places.length;i++) if(places[i].score>places[best].score) best=i;
        // A slightly better place is no reason to run there.
        if(place<0 || places[place].score*1.1<places[best].score) place=best;
        var p=places[place];
        centerX.to(p.x,dt);
        centerY.to(p.y,dt);
        block.to(Math.max(90,p.unit),dt);
        dockCenter.to(p.dockX,dt);
        dockTop.to(p.dockY,dt);
        dockSize.to(p.size,dt);
    }

    // There are four mirrors around the room, one of them is always more or less behind the player.
    private static final double MIRROR=Math.toRadians(38),QUARTER=Math.PI/2;
    /** The angle between the mirror in sight and the view. */
    double mirrorTurn() { return Math.IEEEremainder(yaw()+MIRROR,QUARTER); }
    double mirrorDistance() {
        double a=mirrorTurn()-yaw();
        return Math.max(.3,wall()+Math.sin(a)*placeX+Math.cos(a)*placeZ);
    }
    /** The mirror shows nothing any more before the next one takes over. */
    double mirrorShare() {
        double u=Math.clamp((Math.toRadians(45)-Math.abs(mirrorTurn()))/Math.toRadians(8),0.,1.);
        return u*u*(3-2*u);
    }
    double shiftX() { return 2*(centerX()-X-W*.5)/W; }
    double shiftY() { return -2*(centerY.value-Y-H*.5)/H; }
    /** Design pixels of one block at the place of the player. */
    private double unit() { return unit(zoom); }
    private double unit(double zoom) { return block.value*zoom; }
    private double distance() { return LENS*H*.5/unit(); }
    /** The room is round. The camera is always inside: farther away than usual, the room grows with the distance. */
    double roomSize() { return Math.max(1,distance()/9.3); }
    double wall() { return 5.4*space*roomSize(); }
    private double inside() { return Math.max(0,(distance()+1-wall())*.5); }
    double roomRadius() { return inside()+wall(); }
    /** The middle of the room, as the camera sees it from the player: across and towards the camera. */
    double roomX() { return -across(placeX,placeZ); }
    double roomZ() { return inside()-towards(placeX,placeZ); }
    private double across(double x,double z) { return x*Math.cos(yaw())+z*Math.sin(yaw()); }
    private double towards(double x,double z) { return z*Math.cos(yaw())-x*Math.sin(yaw()); }
    double eyeX() { return pan+across(cameraX-placeX,cameraZ-placeZ); }
    double eyeY() { return Math.max(.10,aim+lift+distance()*Math.sin(pitch)); }
    double eyeZ() { return distance()*Math.cos(pitch)+towards(cameraX-placeX,cameraZ-placeZ); }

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
    /** Where that was, seen from the player: to the side and forwards. */
    double contactSide(int i) { return free*side(contactX[i]-placeX,contactZ[i]-placeZ); }
    double contactAhead(int i) { return free*ahead(contactX[i]-placeX,contactZ[i]-placeZ); }
    private double side(double x,double z) { return x*Math.cos(heading)-z*Math.sin(heading); }
    private double ahead(double x,double z) { return x*Math.sin(heading)+z*Math.cos(heading); }

    /** 1 while the player is led by the keys. */
    double free() { return free; }
    /** The places where the player was at these times, seen from the player. The times run forwards. */
    void past(double[] times,double[] side,double[] ahead) {
        int k=Math.max(0,past-STEPS+1);
        for(int i=0;i<times.length;i++) {
            while(k<past && pastTime[k%STEPS]<times[i]) k++;
            double x=placeX,z=placeZ;
            if(past>0) {
                int a=Math.max(Math.max(0,past-STEPS+1),k-1)%STEPS;
                boolean last=k>=past;
                double toX=last?placeX:pastX[k%STEPS],toZ=last?placeZ:pastZ[k%STEPS],to=last?time:pastTime[k%STEPS];
                double u=to-pastTime[a]<1e-6?1:Math.clamp((times[i]-pastTime[a])/(to-pastTime[a]),0.,1.);
                x=pastX[a]+(toX-pastX[a])*u;
                z=pastZ[a]+(toZ-pastZ[a])*u;
            }
            side[i]=side(x-placeX,z-placeZ);
            ahead[i]=ahead(x-placeX,z-placeZ);
        }
    }
    /** What the keys ask for: to the right, towards the camera, sprint and jump. */
    void steer(double right,double near,boolean fast,boolean leap) {
        this.right=right;
        this.near=near;
        this.fast=fast;
        this.leap=leap;
    }

    /** The middle of the head on the page: x, y and design pixels per block. */
    private void head(double[] out) {
        double y=1.645+hop()-eyeY(),z=-eyeZ(),c=Math.cos(pitch),s=Math.sin(pitch);
        double vy=c*y-s*z,vz=s*y+c*z,scale=LENS*H*.5/-vz;
        out[0]=centerX()-eyeX()*scale;
        out[1]=centerY.value-vy*scale;
        out[2]=scale;
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    /** The window of the settings has these edges. Without one, all of the stage lies to the right of them. */
    void advance(long now,double px,double py,double left,double top,double right,double bottom,boolean lightTheme,boolean over) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        passed=dt;
        time+=dt;
        flow+=dt*StudioPanel.Param.MOTION.part();
        space=follow(space,StudioPanel.Param.ROOM.part(),dt,9);
        appeared=Math.min(1,appeared+dt/.9);
        arrange(left,top,right,bottom,dt);
        if(led!=(pose==CONTROL)) {
            led=!led;
            frame();
        }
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
        sway=follow(sway,spin || grabbed || pose==CONTROL || now-lastDrag<2_500_000_000L?0:1,dt,1.6);
        hover=grabbed?STAGE:over?-1:hit(px,py);
        pointerX=px;
        pointerY=py;
        move(dt);
    }
    private void move(double dt) {
        boolean control=pose==CONTROL,goes=control?right!=0 || near!=0:pose==WALK || pose==RUN;
        walking=follow(walking,goes?1:0,dt,control?12:7);
        running=follow(running,goes && (control?fast:pose==RUN)?1:0,dt,7);
        step+=dt*(7.2+4.6*running);
        double way=dt*(.55+.75*running)*walking*(1-free);
        travelX=(travelX+way*Math.sin(heading))%STARS;
        travelZ=(travelZ+way*Math.cos(heading))%STARS;
        walked+=dt*(1.72+(.9+1.5*running)*walking)*(1-free)+free*walk(dt,control,goes);
        auraPhase+=dt*.01*Auras.Param.SPEED.value;
        trailPhase+=dt*.01*Trails.Param.SPEED.get();
        // A wave needs a jump.
        double pause=control?0:pose==JUMP?1.35:open==JUMP_PULSE?1.7:shows(JUMP_PULSE)?2.6:0;
        if(pause==0) nextJump=time+.5;
        else {
            nextJump=Math.min(nextJump,time+pause);
            if(time>=nextJump) {
                jump();
                nextJump=time+pause;
            }
        }
        if(control && leap && time>=jumps[0]+AIR+.03) jump();
        if(JumpPulse.landing && time<jumps[0]+AIR) {
            contactX[0]=placeX;
            contactZ[0]=placeZ;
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
        double turn=Math.IEEEremainder(Math.atan2(dx,2.2)-turn(),2*Math.PI);
        // Whoever walks by themselves looks where they go.
        double reach=Math.abs(turn)>1.9?0:1-.9*walking*free;
        p.headYaw=(float)follow(p.headYaw,reach*Math.clamp(turn,-.72,.72),dt,7);
        p.headPitch=(float)follow(p.headPitch,reach*Math.clamp(-Math.atan2(dy,3.4)-pitch*.4,-.36,.30),dt,7);
    }
    private final double[] spot=new double[3];
    private void jump() {
        System.arraycopy(jumps,0,jumps,1,JUMPS-1);
        System.arraycopy(contactX,0,contactX,1,JUMPS-1);
        System.arraycopy(contactZ,0,contactZ,1,JUMPS-1);
        jumps[0]=time;
        contactX[0]=placeX;
        contactZ[0]=placeZ;
    }
    /** The field of the stars repeats after so many blocks, see studio_stars.vsh. */
    private static final double STARS=13;
    /** Leads the player through the room and returns the length of the step. */
    private double walk(double dt,boolean control,boolean goes) {
        free=follow(free,control?1:0,dt,control?9:5);
        if(!control && free<.002) {
            free=placeX=placeZ=speedX=speedZ=heading=cameraX=cameraZ=0;
            past=0;
            return 0;
        }
        heading=Math.IEEEremainder(heading,2*Math.PI);
        double oldX=placeX,oldZ=placeZ;
        if(control) {
            double toX=0,toZ=0;
            if(goes) {
                double way=Math.atan2(right,near)-yaw(),speed=2.7+1.7*running;
                toX=speed*Math.sin(way);
                toZ=speed*Math.cos(way);
                heading+=Math.IEEEremainder(way-heading,2*Math.PI)*(1-Math.exp(-dt*13));
            }
            double grip=hop()>0?4:13;
            speedX=follow(speedX,toX,dt,grip);
            speedZ=follow(speedZ,toZ,dt,grip);
            placeX+=speedX*dt;
            placeZ+=speedZ*dt;
            // Along the wall the player slides.
            double far=Math.hypot(placeX,placeZ),room=5.4*space-.85;
            if(far>room) {
                placeX*=room/far;
                placeZ*=room/far;
            }
        } else {
            // Back to the middle.
            heading=follow(heading,0,dt,6);
            placeX=follow(placeX,0,dt,6);
            placeZ=follow(placeZ,0,dt,6);
            speedX=speedZ=0;
        }
        cameraX=follow(cameraX,placeX,dt,7);
        cameraZ=follow(cameraZ,placeZ,dt,7);
        if(past==0 || time-pastTime[(past-1)%STEPS]>=STEP) {
            pastX[past%STEPS]=placeX;
            pastZ[past%STEPS]=placeZ;
            pastTime[past%STEPS]=time;
            past++;
        }
        return Math.hypot(placeX-oldX,placeZ-oldZ);
    }

    int hit(double px,double py) {
        double x=(px-dockX())/dockSize(),y=(py-dockY())/dockSize();
        if(x>=0 && x<DOCK_W && y>=0 && y<DOCK_H) {
            if(y<BUTTON) {
                for(int i=0;i<POSES.length;i++) if(x<POSE_ENDS[i]) return POSE+i;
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
                :Math.clamp(wantedAim+(centerY.value-py)/unit*part,.98-1.0*reach,.98+1.15*reach);
    }
    /** Shows the other side. */
    void flip() {
        wantedYaw+=wantedYaw>yaw?-Math.PI:Math.PI;
        velocity=0;
    }
}
