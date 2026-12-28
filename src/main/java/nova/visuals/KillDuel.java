package nova.visuals;

import java.util.UUID;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The duel on the arena of the kill effects. You strike somebody again and again until they die by the chosen effect, and then the next one
 * comes. The effects are the ones of the game with their current settings. The victim stands in the middle of the arena, blocks are the unit.
 * KillStage draws it, and closes it as well.
 */
final class KillDuel {
    /** Whether the camera of the game belongs to a film now. */
    static boolean films() { return Panels.EXECUTION.films() || alone(); }
    /** Whether that film is one in which nobody has a name over them. */
    static boolean alone() { return Panels.SUKUNA.films() || Panels.RASENGAN.films() || Panels.CHIDORI.films() || Panels.HOLLOW.films(); }
    static final int STARS=0,GLASS=1,SHOT=2,CUTS=3,BALL=4,BIRDS=5,PURPLE=6;
    /** The effects that are films. Null for the others. */
    static KillFilm film(int effect) { return effect==SHOT?Panels.EXECUTION:effect==CUTS?Panels.SUKUNA:effect==BALL?Panels.RASENGAN:effect==BIRDS?Panels.CHIDORI:effect==PURPLE?Panels.HOLLOW:null; }
    /** Only one effect of a kill is on at a time. The one that is switched on takes the place of the others. */
    static void only(int effect) {
        if (effect!=STARS) Constellations.enabled=false;
        if (effect!=GLASS) Shatter.enabled=false;
        for (int i=SHOT;i<=PURPLE;i++) {
            var other=(Panel)film(i);
            if (i==effect || !other.enabled) continue;
            other.enabled=false;
            other.switched();
        }
    }
    /** The settings may come from a version that allowed several effects. A film stays rather than Shatter, and that rather than Constellations. Nothing of the others runs yet. */
    static void loaded() {
        boolean taken=false;
        for (var film:new Panel[]{Panels.SUKUNA,Panels.RASENGAN,Panels.CHIDORI,Panels.HOLLOW,Panels.EXECUTION}) {
            if (taken) film.enabled=false;
            taken|=film.enabled;
        }
        if (taken) Shatter.enabled=false;
        if (taken || Shatter.enabled) Constellations.enabled=false;
    }
    /** One of both. */
    static final class Fighter {
        final StudioRenderer.Pose limbs=new StudioRenderer.Pose();
        final Vector3f place=new Vector3f();
        float turn;
        /** How far it leans back from a blow, how much that hurts, and how much of it is gone. */
        float tilt,hurt,gone=1;
        PlayerSkin skin;
        /** From the model to the arena, without the way into the model of the game. */
        Matrix4f stand(Matrix4f out) { return out.translate(place).rotateY(turn).rotateX(-tilt); }
    }
    /** Six blows, and the last one kills. */
    static final int HITS=6;
    private static final double RAISE=.13,LAND=.19,SWING=.52,PAUSE=.62;
    /** Where the blows go on the body: across, up and towards the front. */
    private static final float[][] AIMS={{.10f,1.28f,.13f},{-.08f,1.74f,.25f},{-.10f,.94f,.13f},{.36f,1.20f,.13f},{.12f,.46f,.13f},{0,1.36f,.13f}};
    /** The parts of a standing body: half of the width, from, to, half of the depth. */
    private static final float[][] BODY={{.25f,1.5f,2,.25f},{.5f,.75f,1.5f,.125f},{.25f,0,.75f,.125f}};

    final Fighter own=new Fighter(),foe=new Fighter();
    final ConstellationRenderer.Arena stars=new ConstellationRenderer.Arena();
    final ShatterRenderer.Arena glass=new ShatterRenderer.Arena();
    int effect=-1;
    private KillFilm film;
    /** How much of the arena is charged by the blows, and how long ago somebody died, below 0 while nobody has. */
    float charge;
    double dead=-1;
    /** A short light with every blow. */
    float flash;
    private int hits,skin=-1;
    private double time=40,swing=-1,wait,here,rest,kick;
    private boolean landed,closed;
    /** A blow of the player of the menu: the eye, the way and the place. */
    private record Blow(Vec3 eye,Vec3 way,Vector3f place) {}
    private Blow asked,now;
    private final Vector3f eye=new Vector3f(0,1.2f,8);

    KillDuel() {
        own.place.set(-1.9f,0,1.25f);
        own.turn=(float)Math.atan2(-own.place.x,-own.place.z);
        own.gone=1;
        foe.turn=-.75f;
    }
    double time() { return time; }
    boolean acting() { return film!=null && dead>=0; }
    /** The film of the chosen effect, or null. */
    KillFilm film() { return film; }

    /** The next one comes. */
    private void begin() {
        hits=0;
        dead=swing=-1;
        here=0;
        rest=0;
        wait=1.15;
        kick=0;
        foe.gone=1;
        foe.hurt=0;
        asked=now=null;
        int next;
        do next=(int)(Math.random()*18); while (next==skin);
        skin=next;
        foe.skin=DefaultPlayerSkin.get(new UUID(0,next));
        if (effect==STARS) stars.begin(Math.atan2(eye.x,eye.z));
        else if (effect==GLASS) glass.begin();
        leave();
        film=film(effect);
        if (film==null) return;
        film.arenaBegin(own.place,foe.turn,foe.skin);
        shooter=this;
        playing=film;
    }
    /** Shows another effect, or this one from the start. */
    void play(int effect) {
        this.effect=effect;
        begin();
        // Somebody who asks does not want to wait.
        wait=.75;
    }
    /** A click on the victim. */
    void strike(Vec3 eye,Vec3 way,Vector3f place) {
        if (dead>=0 || here<.5) return;
        var blow=new Blow(eye,way,place);
        if (swing<0) {
            now=blow;
            swing=0;
            landed=false;
        } else asked=blow;
        // Whoever fights by hand has time for it.
        wait=3;
    }

    /** The place where a ray meets the victim, or null. */
    Vector3f meets(Vector3f eye,Vector3f way) {
        if (dead>=0 || here<.4) return null;
        var o=new Vector3f(eye).rotateY(-foe.turn);
        var d=new Vector3f(way).rotateY(-foe.turn);
        float best=Float.MAX_VALUE;
        for (var part:BODY) {
            float in=0,out=1e6f;
            for (int a=0;a<3;a++) {
                float lo=a==1?part[1]:-part[a==0?0:3],hi=a==1?part[2]:part[a==0?0:3],v=d.get(a),p=o.get(a);
                if (Math.abs(v)<1e-6f) {
                    if (p<lo || p>hi) in=1e9f;
                    continue;
                }
                in=Math.max(in,Math.min((lo-p)/v,(hi-p)/v));
                out=Math.min(out,Math.max((lo-p)/v,(hi-p)/v));
            }
            if (in<=out) best=Math.min(best,in);
        }
        return best==Float.MAX_VALUE?null:new Vector3f(way).mul(best).add(eye);
    }

    private static double smooth(double a,double b,double t) { return MiniWorld.smooth((t-a)/(b-a)); }
    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    /** The eye is a place on the arena. Every frame, before it is drawn. */
    void advance(double dt,Vector3f eye) {
        this.eye.set(eye);
        time+=dt;
        if (film!=null && film.arenaStale()) begin();
        here=Math.min(1,here+dt/.65);
        flash=(float)follow(flash,0,dt,7);
        kick=follow(kick,0,dt,6.5);
        foe.hurt=(float)follow(foe.hurt,0,dt,6);
        if (film==null || dead<0) wait-=dt;
        if (dead<0) {
            foe.gone=(float)(1-smooth(0,1,here));
            if (swing<0 && wait<=0 && here>=1) {
                now=null;
                swing=0;
                landed=false;
            }
        }
        if (swing>=0) {
            swing+=dt;
            if (!landed && swing>=LAND) {
                landed=true;
                if (dead<0) land();
            }
            if (swing>=SWING) {
                swing=-1;
                if (asked!=null && dead<0) {
                    now=asked;
                    asked=null;
                    swing=0;
                    landed=false;
                }
            }
        }
        charge=(float)follow(charge,dead>=0?0:film!=null?.18*here:hits/(double)HITS,dt,dead>=0?2.2:7);
        if (film!=null) film.arenaAdvance(dt,dead>=0);
        if (dead>=0) die(dt);
        pose(dt);
    }
    private void land() {
        boolean last=film!=null || hits+1>=HITS;
        // The pieces are still being cut on a worker.
        if (last && effect==GLASS && !glass.ready()) last=false;
        else hits++;
        var blow=now;
        if (blow==null) {
            var aim=AIMS[(film!=null?0:last?HITS-1:hits-1)%AIMS.length];
            var at=new Vector3f(aim).rotateY(foe.turn);
            var from=new Vector3f(own.place).add(0,1.62f,0);
            var way=new Vector3f(at).sub(from).normalize();
            blow=new Blow(new Vec3(from.x,from.y,from.z),new Vec3(way.x,way.y,way.z),at);
        }
        float wound=Math.min(1,hits/(float)HITS);
        flash=1;
        kick=1;
        // In the last picture of somebody who breaks nothing is red.
        foe.hurt=last?0:1;
        if (effect==STARS) {
            stars.hit(blow.place,last?1:wound);
            if (last) stars.kill();
        } else if (effect==GLASS) {
            glass.hit(blow.eye,blow.way,last?1:wound);
            if (last) glass.kill();
        }
        if (last) dead=0;
        else wait=Math.max(wait,PAUSE-LAND);
    }
    private void die(double dt) {
        dead+=dt;
        boolean over;
        if (effect==STARS) {
            foe.gone=(float)Math.max(foe.gone,smooth(.02,.62,dead));
            over=stars.over();
        } else if (effect==GLASS) over=glass.over();
        // The copy of the player takes over, and at the end it gives the place back.
        else over=film.arenaOver();
        if (over && (rest+=dt)>.45) begin();
    }
    /** Seconds since the death as the arena shows it: the shot falls later than the blow. */
    double age() { return dead<0?-1:film!=null?film.arenaAge():dead; }

    private void pose(double dt) {
        double taken=acting()?film.arenaTaken():0;
        // At the very beginning the player comes as well.
        own.gone=(float)Math.max(taken,1-smooth(0,.7,time-40));
        double breath=Math.sin(time*1.9),s=swing<0?SWING:swing;
        double up=smooth(0,RAISE,s)*(1-smooth(RAISE,LAND+.03,s)),down=smooth(RAISE,LAND+.03,s)*(1-smooth(LAND+.06,SWING,s));
        var a=own.limbs;
        a.rightArm=(float)(.80+.03*breath+1.55*up-.42*down);
        a.rightOut=(float)(.10+.012*breath+.16*up-.22*down);
        a.leftArm=(float)(.16-.03*breath-.42*up+.30*down);
        a.leftOut=(float)(.12+.02*breath);
        a.rightLeg=(float)(-.20-.08*down);
        a.leftLeg=(float)(.22+.14*down);
        a.lean=(float)(.035+.10*down-.05*up);
        a.headPitch=(float)(.03+.02*breath);
        a.headYaw=(float)(.04*Math.sin(time*.7));
        own.turn=(float)(Math.atan2(-own.place.x,-own.place.z)-.16*up+.20*down);

        double wide=Math.sin(time*1.7+2),shock=kick*(dead>=0 && effect!=STARS?0:1);
        foe.tilt=(float)(.13*shock);
        var b=foe.limbs;
        b.rightArm=(float)(.05+.035*wide-.35*shock);
        b.leftArm=(float)(.05-.035*wide-.28*shock);
        b.rightOut=(float)(.085+.022*wide+.42*shock);
        b.leftOut=(float)(.085+.022*wide+.36*shock);
        b.rightLeg=(float)(.05+.22*shock);
        b.leftLeg=(float)(-.05-.10*shock);
        // They look at whoever strikes them.
        double look=Math.IEEEremainder(Math.atan2(own.place.x,own.place.z)-foe.turn,2*Math.PI);
        b.headYaw=(float)(Math.clamp(look,-.7,.7)+.05*Math.sin(time*.9));
        b.headPitch=(float)(-.34*shock+.03*wide);
    }
    void close() {
        if (closed) return;
        closed=true;
        stars.close();
        glass.close();
        leave();
    }
    /** There is only one film on an arena, and it may belong to a newer duel already. */
    private static KillDuel shooter;
    private static KillFilm playing;
    private void leave() {
        if (shooter!=this) return;
        shooter=null;
        playing.arenaClose();
        playing=null;
    }
    boolean closed() { return closed; }
}
