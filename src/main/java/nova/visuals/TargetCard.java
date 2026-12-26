package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import org.joml.Matrix3x2f;

/** Where the card of the enemy tracker stands beside the target. The screen layout stays in HudSettings. Offsets here are hundredths of a block in camera space. */
final class TargetCard {
    static boolean anchored,behind=true;
    /** -1 and 1 hold a shoulder, 0 leaves the saved Side offset free. */
    static int dock;
    static float playerX,shoulder,worldDepth;
    static final int SIDE=0, HEIGHT=1, DEPTH=2, TURN=3, TILT=4, SIZE=5;
    static final String[] PARAMS={"Side","Height","Depth","Rotation","Tilt","Size"};
    static final int[] MIN={-300,-120,-150,-30,0,50}, MAX={300,300,150,30,45,200};
    static final int[] DEFAULTS={-146,100,0,0,0,100};
    static final int[] values=DEFAULTS.clone();
    static final int FACE=0, NAME=1, HEALTH=2, GEAR=3, RANGE=4, PING=5, EVENT=6, WEAR=7;
    static final String[] FIELDS={"Face","Name","Health","Gear","Distance","Ping","Events","Durability"};
    static final boolean[] show={true,true,true,true,true,true,true,true};

    static void load(Properties p) {
        dock=switch (p.getProperty("enemy.attach","")) { case "left" -> -1; case "right" -> 1; default -> 0; };
        behind=Boolean.parseBoolean(p.getProperty("enemy.behind","true"));
        anchored=Boolean.parseBoolean(p.getProperty("enemy.onTarget","false"));
        for (int i=0;i<values.length;i++) {
            try { set(i,Integer.parseInt(p.getProperty("enemy."+PARAMS[i],""))); }
            catch (NumberFormatException e) { values[i]=DEFAULTS[i]; }
        }
        for (int i=0;i<show.length;i++) show[i]=Boolean.parseBoolean(p.getProperty("enemy.show"+FIELDS[i],"true"));
        if (!body()) show[HEALTH]=true;
    }
    static void save(Properties p) {
        p.setProperty("enemy.attach",dock<0?"left":dock>0?"right":"free");
        p.setProperty("enemy.behind",Boolean.toString(behind));
        p.setProperty("enemy.onTarget",Boolean.toString(anchored));
        for (int i=0;i<values.length;i++) p.setProperty("enemy."+PARAMS[i],Integer.toString(values[i]));
        for (int i=0;i<show.length;i++) p.setProperty("enemy.show"+FIELDS[i],Boolean.toString(show[i]));
    }
    /** What the layout editor changes. The rest belongs to the window with the settings. */
    static void resetPlace() {
        dock=0;
        System.arraycopy(DEFAULTS,0,values,0,values.length);
    }
    static void reset() {
        resetPlace();
        behind=true;
        java.util.Arrays.fill(show,true);
    }
    static void set(int i,int v) { values[i]=Math.clamp(v,MIN[i],MAX[i]); }
    /** At least one part of the card itself stays. */
    static void toggle(int field) {
        show[field]=!show[field];
        if (!body()) show[field]=true;
    }
    private static boolean body() {
        for (int i=0;i<EVENT;i++) if (show[i]) return true;
        return false;
    }
    static int scale() { return anchored?values[SIZE]:HudSettings.scale(); }
    static void scale(int value) { if (anchored) set(SIZE,value); else HudSettings.scale(value); }
    static boolean inWorld() { return anchored && (HudSettings.enabled() || Minecraft.getInstance().gui.screen() instanceof EnemyEditor); }

    // ---- In the game ----
    private static final HudSpace.Spot spot=new HudSpace.Spot();
    private static int checked=-1,subject=-1;
    private static boolean visible;
    private static double seenX,seenY,seenZ;
    private static long last;
    private static float presence;
    /** How much of the card can be seen: less at the edge of the screen, behind a wall and while it changes the shoulder. */
    static float fade;

    static void clear() {
        checked=subject=-1;
        last=0;
        presence=0;
    }
    static boolean project(Minecraft mc,Player target,int w,int h) {
        if (target.isInvisibleTo(mc.player) || !target.isAlive() || target.isSpectator()) {
            clear();
            return false;
        }
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        boolean other=subject!=target.getId();
        if (other || checked!=mc.player.tickCount) {
            // Glass does not hide anybody.
            visible=mc.player.hasLineOfSight(target,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,target.getEyeY());
            checked=mc.player.tickCount;
            subject=target.getId();
        }
        if (visible) {
            var pos=target.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            seenX=pos.x;
            seenY=pos.y+target.getBbHeight()*.5;
            seenZ=pos.z;
        }
        // Behind a wall it fades out where the target was seen last, it must not follow somebody who is hidden.
        presence=other?visible?1:0:HudText.toward(presence,visible,dt,.18,.20);
        if (presence==0 || !HudSpace.begin(w,h) || !HudSpace.at(seenX,seenY,seenZ,1,spot)) return false;
        if (other) {
            swapped=false;
            dip=1;
        }
        float edge=HudText.smooth(Math.clamp(Math.min(Math.min(spot.x,w-spot.x),Math.min(spot.y,h-spot.y))/(h*.075f),0,1));
        step=other?-1:(float)dt;
        place(w,h,spot.x,spot.y,spot.block,spot.depth,target.getBbHeight(),EnemyHud.unit(w,h));
        step=-1;
        fade=HudText.smooth(presence)*edge*HudText.smooth(dip);
        return true;
    }

    // Preview and live card use the same transform and the same bounds, including the event tab.
    static float x,y,zoom,angle,tilt,block,across;
    private static float high,wide,offset;
    /** On the other shoulder, because there is no room on the chosen one. */
    private static boolean swapped;
    /** The seconds since the last frame. Below 0 the card changes its side at once, otherwise it fades out and comes back there. */
    private static float step=-1,dip=1;
    static void place(int w,int h,float cx,float cy,float pixels,float depth,float height,float unit) {
        playerX=cx;
        worldDepth=depth;
        float factor=depth/Math.max(.7f,depth-values[DEPTH]*.01f);
        block=Math.min(pixels*factor,h*.49f);
        zoom=unit*values[SIZE]*.01f*Math.clamp(block/(235*unit),.68f,1.18f);
        angle=(float)Math.toRadians(values[TURN]);
        tilt=(float)Math.cos(Math.toRadians(values[TILT]));
        float sin=Math.abs((float)Math.sin(angle)),cos=(float)Math.cos(angle);
        wide=zoom*(180*cos+92*sin*tilt)+3*unit;
        high=zoom*(180*sin+92*cos*tilt)+3*unit;
        // At long range the card stops shrinking. Keep the same minimum room beside the model.
        across=Math.max(block,158*unit);
        float dx=values[SIDE]*.01f*across,dy=(height*.5f-values[HEIGHT]*.01f)*block;
        // Keep the inside edge at the shoulder even as the scale and perspective change.
        // Leave a narrow strip under the arm, or a gap when the card is on top.
        shoulder=wide+pixels*.55f+(behind?-Math.min(24*zoom,.25f*pixels):HudLinks.GAP*unit);
        if (dock!=0) dx=dock*shoulder;
        // Switch shoulders near an edge only when the other side has room for the entire card.
        // Going back needs a little more room, otherwise it would go to and fro at the limit.
        float room=swapped?wide+40*unit:wide;
        boolean other=Math.abs(dx)>wide && (cx+dx<room || cx+dx>w-room) && cx-dx>=wide && cx-dx<=w-wide;
        if (step<0) {
            swapped=other;
            dip=1;
        } else if (other!=swapped) {
            dip-=step/.11f;
            if (dip<=0) {
                dip=0;
                swapped=other;
            }
        } else dip=Math.min(1,dip+step/.15f);
        if (swapped) {
            dx=-dx;
            across=-across;
        }
        offset=dx;
        x=Math.clamp(cx+dx,Math.min(w*.5f,wide),Math.max(w*.5f,w-wide));
        y=Math.clamp(cy+dy,Math.min(h*.5f,high),Math.max(h*.5f,h-high));
    }
    /** On the stage of a window, which shows only a part of the target. The largest card gets smaller there instead of leaving it. */
    static void stage(int w,int h,float cx,float cy,float pixels,float depth,float height,float unit) {
        place(w,3*h,cx,cy+h,pixels,depth,height,unit);
        float most=h*.5f-3;
        if (high>most) {
            float fit=most/high,less=wide*(1-fit);
            zoom*=fit;
            high=most;
            wide-=less;
            shoulder-=less;
            if (dock!=0) offset-=Math.signum(offset)*less;
            x=Math.clamp(cx+offset,Math.min(w*.5f,wide),Math.max(w*.5f,w-wide));
        }
        y=Math.clamp(y-h,high+3,h-high-3);
    }
    static boolean tuckedLeft() { return anchored && behind && dock!=0 && x<playerX; }
    static int snap(float center) {
        float offset=center-playerX;
        return Math.abs(Math.abs(offset)-shoulder)<=28*zoom ? (offset<0?-1:1) : 0;
    }
    static void transform(Matrix3x2f pose) {
        pose.rotate(angle).scale(1,tilt);
    }
}
