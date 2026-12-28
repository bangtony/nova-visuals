package nova.visuals;

import java.util.Properties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The second page of the Studio: every kill effect on an arena of its own. A card for each of them below the scene, and above the cards the
 * main choice of the chosen one. This class holds the camera and the controls, KillDuel the fight, KillStage draws both.
 */
final class KillStudio {
    static final String[] NAMES={"Constellations","Shatter","Execution","Ryoiki Tenkai","Rasengan","Chidori","Hollow Purple"},
            HINTS={"Stars light up with every hit","Cracks, then a rain of glass","A Deagle to the temple","A red night, a storm of cuts","A clone, a ball of power","Red eyes, a thousand birds","Blue and red become purple"};
    static final MenuIcon[] ICONS={MenuIcon.CONSTELLATIONS,MenuIcon.SHATTER,MenuIcon.PISTOL,MenuIcon.DOMAIN,MenuIcon.RASENGAN,MenuIcon.CHIDORI,MenuIcon.HOLLOW};
    static final TrackerDialog.Widget[] WIDGETS={TrackerDialog.Widget.CONSTELLATIONS,TrackerDialog.Widget.SHATTER,TrackerDialog.Widget.EXECUTION,TrackerDialog.Widget.SUKUNA,TrackerDialog.Widget.RASENGAN,TrackerDialog.Widget.CHIDORI,TrackerDialog.Widget.HOLLOW};
    /** The controls: a card for each effect, above them the main choice, the button of the place and four round buttons. */
    static final int CARDS=NAMES.length,CARD_W=226,CARD_H=142,GAP=12,BUTTON=68,BUTTONS=4,DOCK_W=CARDS*CARD_W+(CARDS-1)*GAP,PLACE_W=184,CHOICE_W=DOCK_W-BUTTONS*(BUTTON+GAP)-PLACE_W-GAP,
            CARDS_Y=BUTTON+14,DOCK_H=CARDS_Y+CARD_H,PAD=4,ART_W=DOCK_W+2*PAD,ART_H=DOCK_H+2*PAD;
    /** In a card, from above: the name, two lines about it, the gear and the switch. */
    static final int NAME_Y=33,HINT_Y=73,GEAR=46,GEAR_X=36,GEAR_Y=CARD_H-28,SWITCH_X=CARD_W-46,SWITCH_Y=CARD_H-28;
    static final int CARD=0,SWITCH=10,SETUP=20,CHOICE=30,SLOW=40,AGAIN=41,SPIN=42,RESET=43,PLACE=44,STAGE=50;
    /** Where the fight takes place. A click on the button shows the next one, see KillStage. */
    static final String[] PLACES={"Arena","Test Room","Dojo"};
    static final MenuIcon[] PLACE_ICONS={MenuIcon.FIRE,MenuIcon.CUBE,MenuIcon.NIGHT};

    /** Which page of the Studio is shown, and which effect on this one. */
    static int page,chosen,scene;
    static void load(Properties p) {
        page=number(p,"studio.page",Pages.EMOTES);
        chosen=number(p,"studio.kill",CARDS-1);
        scene=number(p,"studio.place",PLACES.length-1);
    }
    private static int number(Properties p,String key,int most) {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key,"0")),0,most); }
        catch (NumberFormatException e) { return 0; }
    }
    static void save(Properties p) {
        p.setProperty("studio.page",Integer.toString(page));
        p.setProperty("studio.kill",Integer.toString(chosen));
        p.setProperty("studio.place",Integer.toString(scene));
    }
    /** The effect with these settings, or -1. */
    static int of(TrackerDialog.Widget widget) {
        for (int i=0;i<CARDS;i++) if (WIDGETS[i]==widget) return i;
        return -1;
    }
    static boolean enabled(int i) { return i==0?Constellations.enabled:i==1?Shatter.enabled:film(i).enabled; }
    /** The settings of an effect that is a film. */
    private static Panel film(int i) { return i==6?Panels.HOLLOW:i==5?Panels.CHIDORI:i==4?Panels.RASENGAN:i==3?Panels.SUKUNA:Panels.EXECUTION; }
    private static Panel.Choice view() { return chosen==6?Panels.HOLLOW.view:chosen==5?Panels.CHIDORI.view:chosen==4?Panels.RASENGAN.view:chosen==3?Panels.SUKUNA.view:Panels.EXECUTION.view; }

    // ---- The main choice of an effect ----
    static String[] choices() { return chosen==0?Constellations.STYLES:chosen==1?Shatter.STYLES:view().names; }
    /** One for each place in the ring. */
    static MenuIcon[] choiceIcons() {
        if (chosen<2) return null;
        var icons=new MenuIcon[slots()];
        for (int i=0;i<icons.length;i++) icons[i]=view().icons[inSlot(i)];
        return icons;
    }
    /** More choices than fit stand in a ring: the chosen one in the middle, its neighbours beside it. */
    static final int SHOWN=3;
    static int slots() { return Math.min(SHOWN,choices().length); }
    static int inSlot(int slot) {
        int all=choices().length;
        return all<=SHOWN?slot:Math.floorMod(choice()+slot-1,all);
    }
    static int choice() { return chosen==0?Constellations.style:chosen==1?Shatter.style:view().value; }
    static void choose(int i) {
        if (chosen==0) Constellations.select(TrailPanel.STYLE+i);
        else if (chosen==1) Shatter.select(TrailPanel.STYLE+i);
        else view().value=i;
    }

    // ---- The camera ----
    /** What the picture of this moment is taken with. The lens is moved instead of tilted, so the pillars stay upright. */
    static final class Shot {
        final Vector3f eye=new Vector3f();
        double yaw,pitch,lens,sideways,upwards;
        /** How much of it belongs to the film of an effect. */
        double taken;
    }
    private static final double LENS=1/Math.tan(Math.toRadians(18)),FAR=7.8,FRONT=.10,AIM=1.02,MIN=.55,MAX=3.6;
    /** The camera goes around this place, between both. */
    private static final float PIVOT_X=-.42f,PIVOT_Z=.22f;
    /** The test room is seen from above. */
    private static double tilted() { return scene==1?.40:.115; }
    final Shot shot=new Shot();
    final KillDuel duel;
    private double yaw=FRONT+.62,tilt=.30,zoom=.74,wantedYaw=FRONT,wantedTilt=tilted(),wantedZoom=1,velocity,pan,wantedPan,aim=AIM,wantedAim=AIM,sway=1,appeared,time,freed;
    double passed,pullX,pullY,closeness;
    boolean slow,spin;
    private double pace=1,above=scene==1?1:0;
    private int round;
    private final StageRoom room=new StageRoom(DOCK_W,DOCK_H);
    double dockX() { return room.dockX(); }
    double dockY() { return room.dockY(); }
    double dockSize() { return room.dockSize(); }

    int hover=-1;
    private int pressed=-1,open=-1;
    private double grabX,grabY,downX,downY;
    private long last,lastDrag;
    private boolean moved;
    private final Matrix4f work=new Matrix4f();
    private final Vector3f filmEye=new Vector3f(),filmGoal=new Vector3f(),ray=new Vector3f();
    private Vector3f aimed;

    KillStudio(KillDuel duel) {
        this.duel=duel;
        duel.play(chosen);
    }
    /** The effect whose settings are open, or -1. */
    int open() { return open; }
    void open(int effect) {
        if (effect==open) return;
        open=effect;
        if (effect>=0 && effect!=chosen) show(effect);
    }
    void show(int effect) {
        chosen=effect;
        freed=0;
        duel.play(effect);
    }
    void nextPlace() {
        scene=(scene+1)%PLACES.length;
        front();
    }
    void again() {
        freed=0;
        if (KillDuel.film(chosen)!=null) KillDuel.film(chosen).arenaHeard();
        duel.play(chosen);
    }
    void front() {
        wantedYaw=yaw+Math.IEEEremainder(FRONT-yaw,2*Math.PI);
        wantedTilt=tilted();
        wantedZoom=1;
        wantedPan=0;
        wantedAim=AIM;
        velocity=0;
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    /** The window of the settings has these edges. Without one, all of the stage lies to the right of them. */
    void advance(long now,double px,double py,double left,double top,double right,double bottom,boolean over) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        time+=dt;
        appeared=Math.min(1,appeared+dt/1.1);
        room.arrange(left,top,right,bottom,dt);
        boolean grabbed=pressed==STAGE && moved;
        if (!grabbed) {
            wantedYaw+=velocity*dt;
            velocity*=Math.exp(-dt*3.6);
            if (spin) wantedYaw+=.42*dt;
        }
        double rate=grabbed?26:appeared<1?3.6:7.5;
        yaw=follow(yaw,wantedYaw,dt,rate);
        tilt=follow(tilt,wantedTilt,dt,rate);
        zoom=Math.exp(follow(Math.log(zoom),Math.log(wantedZoom),dt,appeared<1?3.6:9));
        pan=follow(pan,wantedPan,dt,9);
        aim=follow(aim,wantedAim,dt,7.5);
        sway=follow(sway,spin || grabbed || now-lastDrag<2_500_000_000L?0:1,dt,1.6);
        pace=follow(pace,slow?.28:1,dt,8);
        passed=dt*pace;
        // The scene gives way to the cursor a little.
        boolean inside=!over && px>=Studio.X && px<Studio.X+Studio.W && py>=Studio.Y && py<Studio.Y+Studio.H;
        pullX=follow(pullX,inside?Math.clamp((px-room.centerX())/(Studio.W*.5),-1.,1.):0,dt,4);
        pullY=follow(pullY,inside?Math.clamp((room.centerY()-py)/(Studio.H*.5),-1.,1.):0,dt,4);
        if (!duel.acting()) freed=follow(freed,0,dt,5);
        duel.advance(passed,shot.eye);
        look();
        hover=grabbed?STAGE:over?-1:hit(px,py);
        aimed=hover==STAGE && !grabbed?target(px,py):null;
        closeness=follow(closeness,aimed!=null?1:0,dt,14);
    }
    boolean onTarget() { return aimed!=null; }

    /** Places the camera. */
    private void look() {
        double unit=room.unit()*.90*zoom,h=Studio.H,away=LENS*h*.5/unit,lens=LENS;
        if (away>FAR) {
            // The camera stays inside of the ring of pillars. For more it takes a wider lens.
            lens=unit*2*FAR/h;
            away=FAR;
        }
        double turn=yaw+sway*(.045*Math.sin(time*.31)+.075*pullX),low=Math.clamp(tilt+sway*(.012*Math.sin(time*.23+1)-.022*pullY),.004,.62);
        double up=Math.max(.16,aim+away*Math.tan(low)-.55*Math.exp(-low*9)),shiftX=2*(room.centerX()-Studio.X-Studio.W*.5)/Studio.W,shiftY=-2*(room.centerY()-Studio.Y-h*.5)/h;
        double m00=lens*h/Studio.W;
        double c=Math.cos(turn),s=Math.sin(turn);
        // From the picture to the arena: the turn the other way round.
        shot.eye.set((float)(PIVOT_X+c*pan-s*away),(float)up,(float)(PIVOT_Z+s*pan+c*away));
        shot.yaw=turn;
        shot.pitch=0;
        shot.lens=lens;
        shot.sideways=-m00*pan/away-shiftX;
        shot.upwards=lens*(aim-up)/away-shiftY;
        shot.taken=0;
        // From above, the camera itself looks down, and only from low places the lens is moved.
        above=follow(above,scene==1?1:0,passed,3);
        if (above>.001) {
            double down=Math.atan2(aim-up,away)*above;
            shot.pitch=down;
            double rest=Math.atan2(aim-up,away)-down;
            shot.upwards=lens*Math.tan(rest)-shiftY;
        }
        if (duel.film()==null) return;
        double k=duel.film().arenaCamera(filmEye,filmGoal)*(1-freed);
        if (k<=0) return;
        double dx=filmGoal.x-filmEye.x,dy=filmGoal.y-filmEye.y,dz=filmGoal.z-filmEye.z,to=Math.atan2(dx,-dz);
        shot.taken=k;
        shot.eye.lerp(filmEye,(float)k);
        shot.yaw=turn+Math.IEEEremainder(to-turn,2*Math.PI)*k;
        shot.pitch+=(Math.atan2(dy,Math.hypot(dx,dz))-shot.pitch)*k;
        double film=1/Math.tan(Math.toRadians(duel.film().arenaFov()*.5));
        shot.lens=Math.exp(Math.log(lens)+(Math.log(film)-Math.log(lens))*k);
        shot.sideways+=(-shiftX-shot.sideways)*k;
        shot.upwards+=(-shiftY-shot.upwards)*k;
    }
    /** The place on the victim below the cursor, and the way there in "ray". */
    private Vector3f target(double px,double py) {
        double nx=2*(px-Studio.X)/Studio.W-1,ny=1-2*(py-Studio.Y)/Studio.H,m00=shot.lens*Studio.H/Studio.W;
        ray.set((float)((nx+shot.sideways)/m00),(float)((ny+shot.upwards)/shot.lens),-1).normalize();
        work.rotationX((float)-shot.pitch).rotateY((float)shot.yaw).transpose().transformDirection(ray);
        return duel.meets(shot.eye,ray);
    }

    // ---- The controls ----
    static int cardX(int i) { return i*(CARD_W+GAP); }
    static int buttonX(int i) { return CHOICE_W+GAP+PLACE_W+GAP+i*(BUTTON+GAP); }
    int hit(double px,double py) {
        double x=(px-dockX())/dockSize(),y=(py-dockY())/dockSize();
        if (x>=0 && x<DOCK_W && y>=0 && y<DOCK_H) {
            if (y<BUTTON) {
                if (x<CHOICE_W) return CHOICE+inSlot(Math.min(slots()-1,(int)(x*slots()/CHOICE_W)));
                if (x>=CHOICE_W+GAP && x<CHOICE_W+GAP+PLACE_W) return PLACE;
                for (int i=0;i<BUTTONS;i++) if (x>=buttonX(i) && x<buttonX(i)+BUTTON) return SLOW+i;
            } else if (y>=CARDS_Y) {
                int i=(int)(x/(CARD_W+GAP));
                double u=x-cardX(i),v=y-CARDS_Y;
                if (u>=CARD_W) return -1;
                if (Math.abs(u-GEAR_X)<=GEAR*.5 && Math.abs(v-GEAR_Y)<=GEAR*.5) return SETUP+i;
                return (Math.abs(u-SWITCH_X)<=40 && Math.abs(v-SWITCH_Y)<=24?SWITCH:CARD)+i;
            }
            return -1;
        }
        return px>=Studio.X && px<Studio.X+Studio.W && py>=Studio.Y && py<Studio.Y+Studio.H?STAGE:-1;
    }
    /** True when the press belongs to the scene or its controls. */
    boolean press(double px,double py) {
        pressed=hit(px,py);
        moved=false;
        if (pressed==STAGE) {
            grabX=downX=px;
            grabY=downY=py;
            velocity=0;
        }
        return pressed>=0;
    }
    boolean dragging() { return pressed>=0; }
    void drag(double px,double py) {
        if (pressed!=STAGE) return;
        long now=System.nanoTime();
        if (!moved) {
            // A click that trembles is still a click.
            if (Math.hypot(px-downX,py-downY)<7) return;
            moved=true;
            if (shot.taken>.02) {
                // The camera belongs to whoever takes it, until the next one comes.
                freed=1;
                wantedYaw=yaw=shot.yaw;
            } else wantedYaw=yaw=shot.yaw;
            sway=0;
            lastDrag=now;
            grabX=px;
            grabY=py;
            return;
        }
        double turn=(px-grabX)*.0074,dt=Math.max(.001,(now-lastDrag)*1e-9);
        wantedYaw+=turn;
        velocity+=(Math.clamp(turn/dt,-6.,6.)-velocity)*(1-Math.exp(-dt*24));
        wantedTilt=Math.clamp(wantedTilt+(py-grabY)*.0030,.005,.60);
        grabX=px;
        grabY=py;
        lastDrag=now;
    }
    /** The control that was clicked, or -1. A click on the victim is a blow. */
    int release(double px,double py) {
        int action=pressed==hit(px,py)?pressed:-1;
        if (pressed==STAGE) {
            if (moved) {
                boolean rested=System.nanoTime()-lastDrag>70_000_000L;
                drag(px,py);
                if (rested) velocity=0;
                action=-1;
            } else {
                var at=target(px,py);
                if (at!=null) duel.strike(new Vec3(shot.eye.x,shot.eye.y,shot.eye.z),new Vec3(ray.x,ray.y,ray.z),at);
            }
        }
        pressed=-1;
        moved=false;
        return action;
    }
    void letGo() {
        pressed=-1;
        moved=false;
    }
    /** The wheel brings closer what is under the pointer. */
    void zoom(double steps,double px,double py) {
        double before=wantedZoom,unit=room.unit()*.90*before;
        wantedZoom=Math.clamp(before*Math.pow(1.15,steps),MIN,MAX);
        double part=1-before/wantedZoom,reach=Math.max(0,1-1/wantedZoom);
        wantedPan=Math.clamp(wantedPan+(px-room.centerX())/unit*part,-1.9*reach,1.9*reach);
        wantedAim=wantedZoom<=1?wantedAim+(AIM-wantedAim)*Math.min(1,Math.abs(steps)*.25)
                :Math.clamp(wantedAim+(room.centerY()-py)/unit*part,AIM-.9*reach,AIM+1.0*reach);
    }

    // ---- The pages ----
    /** All pages of the Studio, in the middle of the line of the header. */
    static final class Pages {
        static final String[] NAMES={"Cosmetics","Kill Effects","Emotes","Totems"};
        static final int COSMETICS=0,KILLS=1,EMOTES=2,TOTEMS=3;
        static final MenuIcon[] ICONS={MenuIcon.CAPE,MenuIcon.SWORDS,MenuIcon.EMOTE,MenuIcon.TOTEM};
        static final int W=900,H=68,X=Studio.X+(Studio.W-W)/2,Y=64-H/2,PAD=4,ART_W=W+2*PAD,ART_H=H+2*PAD;
        static int hit(double px,double py) { return px>=X && px<X+W && py>=Y && py<Y+H?(int)((px-X)*NAMES.length/W):-1; }
        /** The page on which this window opens. */
        static int of(TrackerDialog.Widget widget) {
            return widget==TrackerDialog.Widget.EMOTES || widget==TrackerDialog.Widget.GRAFFITI?EMOTES:KillStudio.of(widget)>=0?KILLS:COSMETICS;
        }
    }
}
