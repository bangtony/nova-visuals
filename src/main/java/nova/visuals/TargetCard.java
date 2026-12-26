package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3x2f;

/** The screen layout stays in HudSettings. Offsets here are hundredths of a block in camera space. */
final class TargetCard {
    static boolean anchored,behind=true;
    /** -1 and 1 hold a shoulder, 0 leaves the saved Side offset free. */
    static int dock;
    static float playerX,shoulder,worldDepth;
    static final int SIDE=0, HEIGHT=1, DEPTH=2, TURN=3, TILT=4, SIZE=5;
    static final String[] PARAMS={"Side","Height","Depth","Rotation","Tilt","Size"};
    static final int[] MIN={-300,-120,-150,-30,0,50}, MAX={300,300,150,30,45,200};
    private static final int[] DEFAULTS={-146,100,0,0,0,100};
    static final int[] values=DEFAULTS.clone();
    static final int FACE=0, NAME=1, HEALTH=2, GEAR=3, RANGE=4, PING=5, EVENT=6;
    static final String[] FIELDS={"Face","Name","Health","Gear","Distance","Ping","Events"};
    static final boolean[] show={true,true,true,true,true,true,true};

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
    static void reset() {
        dock=0;
        behind=true;
        System.arraycopy(DEFAULTS,0,values,0,values.length);
        java.util.Arrays.fill(show,true);
    }
    static void set(int i,int v) { values[i]=Math.clamp(v,MIN[i],MAX[i]); }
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

    private static final HudSpace.Spot spot=new HudSpace.Spot();
    private static int checked=-1,subject;
    private static boolean visible;
    static void clear() { checked=-1; }
    static boolean project(Minecraft mc,Player target,int w,int h) {
        if (target.isInvisibleTo(mc.player) || !target.isAlive() || target.isSpectator() || !HudSpace.begin(w,h)) return false;
        if (checked!=mc.player.tickCount || subject!=target.getId()) {
            visible=mc.player.hasLineOfSight(target);
            checked=mc.player.tickCount;
            subject=target.getId();
        }
        if (!visible) return false;
        var pos=target.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        if (!HudSpace.at(pos.x,pos.y+target.getBbHeight()*.5,pos.z,1,spot)) return false;
        edge=HudText.smooth(Math.clamp(Math.min(Math.min(spot.x,w-spot.x),Math.min(spot.y,h-spot.y))/(h*.075f),0,1));
        place(w,h,spot.x,spot.y,spot.block,spot.depth,target.getBbHeight(),EnemyHud.unit(w,h));
        return true;
    }

    // Preview and live card use the same transform and the same bounds, including the event tab.
    static float x,y,zoom,angle,tilt,block,across,edge;
    static void place(int w,int h,float cx,float cy,float pixels,float depth,float height,float unit) {
        playerX=cx;
        worldDepth=depth;
        float factor=depth/Math.max(.7f,depth-values[DEPTH]*.01f);
        block=Math.min(pixels*factor,h*.49f);
        zoom=unit*values[SIZE]*.01f*Math.clamp(block/(235*unit),.68f,1.18f);
        angle=(float)Math.toRadians(values[TURN]);
        tilt=(float)Math.cos(Math.toRadians(values[TILT]));
        float sin=Math.abs((float)Math.sin(angle)),cos=(float)Math.cos(angle);
        float wide=zoom*(180*cos+92*sin*tilt)+3*unit;
        float high=zoom*(180*sin+92*cos*tilt)+3*unit;
        // At long range the card stops shrinking. Keep the same minimum room beside the model.
        across=Math.max(block,158*unit);
        float dx=values[SIDE]*.01f*across,dy=(height*.5f-values[HEIGHT]*.01f)*block;
        // Keep the inside edge at the shoulder even as the scale and perspective change.
        // Leave a narrow strip under the arm, or a gap when the card is on top.
        shoulder=wide+pixels*.55f+(behind?-Math.min(24*zoom,.25f*pixels):HudLinks.GAP*unit);
        if (dock!=0) dx=dock*shoulder;
        // Switch shoulders near an edge only when the other side has room for the entire card.
        if (Math.abs(dx)>wide && (cx+dx<wide || cx+dx>w-wide) && cx-dx>=wide && cx-dx<=w-wide) {
            dx=-dx;
            across=-across;
        }
        x=Math.clamp(cx+dx,Math.min(w*.5f,wide),Math.max(w*.5f,w-wide));
        y=Math.clamp(cy+dy,Math.min(h*.5f,high),Math.max(h*.5f,h-high));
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
