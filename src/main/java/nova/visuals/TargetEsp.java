package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Moving light around the one you fight with. Here is who that is and how far the light has come, TargetRenderer draws it. */
final class TargetEsp {
    static final String[] MODES={"Ghosts","Circle","Square","Orbit","Rings","Ribbons","Outline"};
    static final String[] PAGES={"Effects","Simple"};
    static final MenuIcon[] PAGE_ICONS={MenuIcon.TARGET_ESP,MenuIcon.RINGS};
    private static final int[] FIRST={0,6,MODES.length};
    static final String[] TARGETS={"Pinned","Players","All"};
    static final MenuIcon[] TARGET_ICONS={MenuIcon.PIN,MenuIcon.PLAYERS,MenuIcon.GLOBE};
    static final String[] LABELS={"Speed","Size","Opacity","Glow","Light on blocks"};
    static final int[] MIN={20,40,15,0,0};
    static final int[] MAX={300,220,100,150,200};
    static final int[] INIT={100,100,90,75,100};
    static final String[] UNITS={"%","%","%","%","%"};

    static final int PAGE_Y=AuraPanel.PAGE_Y, SHIFT=AuraPanel.SHIFT;
    static final int HERO_Y=AuraPanel.HERO_Y, HERO_H=AuraPanel.HERO_H;
    static final int HIT_Y=1204+SHIFT, HEIGHT=HIT_Y+58, TARGET_Y=678+SHIFT, COLOR_Y=766+SHIFT;
    static final int MODE=8400, PAGE=8408, TARGET=8410, HIT=8418, TRACK=8420, LESS=8430, MORE=8440;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.TARGET_ESP); }
    static volatile int mode;
    static volatile int targetMode=1;
    /** Every style has its own answer to a blow. Off: the light only grows a little. */
    static volatile boolean hitAnimation=true;
    static volatile int custom=-1;  // -1 follows the accent, -2 is the rainbow
    static int color() { return custom>=0?custom:HudSettings.style().visibleAccent(); }
    static final int[] values=INIT.clone();

    private static final Matrix4f projection=new Matrix4f();
    static final Vector3f right=new Vector3f(), up=new Vector3f();
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private static long last;
    static double time;

    private static Entity current;
    /** Until when it stays although nobody looks at the target any more. In a fight the crosshair is often beside it. */
    private static long until;
    private static final long STAY=700_000_000L, FIGHT=2_500_000_000L;
    private static final double FAR=16;
    private static float appear;
    static final HitMotion hit=new HitMotion();
    static float height=1.8f, radius=.6f;
    /** How bright the place of the target is, from 0 to 1. */
    static float ambient=-1;
    /** From the target to the place of the light. Only a change of the target makes it, so it never drags behind. */
    private static double awayX, awayY, awayZ;

    private TargetEsp() {}

    static int page(int style) { return style<FIRST[1]?0:1; }
    static int first(int page) { return FIRST[Math.clamp(page,0,PAGES.length-1)]; }
    static int count(int page) {
        int p=Math.clamp(page,0,PAGES.length-1);
        return FIRST[p+1]-FIRST[p];
    }
    static int modeX(int i) { return TrailPanel.styleX(i); }
    static int modeY(int i) { return AuraPanel.tileY(i)+SHIFT; }
    static int rowY(int i) { return 868+SHIFT+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static void axes(Matrix4f view) {
        right.set(view.m00(),view.m10(),view.m20());
        up.set(view.m01(),view.m11(),view.m21());
    }

    static void projection(Matrix4f matrix) {
        if (effective()) projection.set(matrix);
    }

    /** Moves the light on, before the frame is drawn. */
    static void prepare(LevelRenderState state) {
        if (!effective()) {
            if (last!=0) close();
            return;
        }
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) {
            forget();
            return;
        }
        long now=System.nanoTime();
        float dt=last==0?0:Math.clamp((now-last)*1e-9f,0f,.1f);
        last=now;
        float partial=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // Who is blind does not see the light either, and it has no place in the film of a kill.
        var found=state.cameraRenderState.entityRenderState.doesMobEffectBlockSky || KillDuel.films()?null:target(mc,now);
        if (found!=null && found!=current) {
            // The light flies over to the next target when it is near. Otherwise it comes anew.
            var to=found.getPosition(partial);
            if (current!=null && appear>.3f && current.distanceToSqr(found)<64) {
                var from=current.getPosition(partial);
                awayX+=from.x-to.x; awayY+=from.y-to.y; awayZ+=from.z-to.z;
            } else {
                appear=0;
                awayX=awayY=awayZ=0;
                height=tall(found);
                radius=wide(found);
            }
            current=found;
            hit.clear();
        }
        appear=found!=null?Math.min(1,appear+dt/.26f):appear-dt/.22f;
        if (current==null || appear<=0 || current.level()!=mc.level) {
            forget();
            return;
        }
        time+=dt*values[0]*.01;
        double keep=Math.exp(-dt*11);
        awayX*=keep; awayY*=keep; awayZ*=keep;
        height+=(tall(current)-height)*(float)(1-Math.exp(-dt*12));
        radius+=(wide(current)-radius)*(float)(1-Math.exp(-dt*12));
        hit.step(dt,hitAnimation);
        if (current instanceof LivingEntity living && living.hurtTime>0 && living.hurtTime>=living.hurtDuration-1 && hit.ready()) hit.hit(hitAnimation);

        float bright=ConstellationRenderer.brightness(mc.level,spot.set(current.getX(),current.getY()+.5,current.getZ()),state);
        ambient=ambient<0?bright:ambient+(bright-ambient)*(float)(1-Math.exp(-dt*4));
    }
    static boolean shown() { return effective() && current!=null && appear>0; }
    static Entity targetEntity() { return current; }
    static float fade() { return appear*appear*(3-2*appear); }
    /** The feet of the target, seen from the camera. */
    static void place(Vec3 from,Vector3f out) {
        var at=current.getPosition(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
        out.set(at.x+awayX-from.x,at.y+awayY-from.y,at.z+awayZ-from.z);
    }
    static void lightBlocks(LevelRenderState state,RenderTarget target) { TargetRenderer.lightBlocks(state,target,projection); }

    private static float tall(Entity entity) { return Math.max(.6f,entity.getBbHeight()); }
    private static float wide(Entity entity) { return Math.max(.45f,entity.getBbWidth()*.95f); }

    /** The pinned player, the one you look at, or for a moment the last of them. */
    private static Entity target(Minecraft mc,long now) {
        Entity found=EnemyTracker.pinned(mc);
        if (found==null && targetMode>0 && mc.hitResult instanceof EntityHitResult hit
                && (hit.getEntity() instanceof Player || targetMode==2 && hit.getEntity() instanceof LivingEntity)) {
            found=hit.getEntity();
            if (seen(mc,found)) until=now+(((LivingEntity)found).hurtTime>0?FIGHT:Math.max(STAY,until-now));
        }
        if (found==null && targetMode>0 && now-until<0 && current!=null && current.distanceToSqr(mc.player)<FAR*FAR
                && (targetMode==2 || current instanceof Player)) found=current;
        return found!=null && seen(mc,found)?found:null;
    }
    /** It must not give away somebody whom the game does not show. */
    private static boolean seen(Minecraft mc,Entity entity) {
        return entity!=mc.player && entity.level()==mc.level && entity.isAlive() && !entity.isRemoved() && !entity.isInvisibleTo(mc.player);
    }
    private static void forget() {
        current=null;
        appear=0;
        hit.clear();
        awayX=awayY=awayZ=0;
        ambient=-1;
    }

    static void close() {
        TargetRenderer.close();
        TargetScan.close();
        forget();
        until=last=0;
    }

    static int hit(int page,double x,double y) {
        if (Math.abs(y-PAGE_Y)<=34) {
            int tab=Menu.segmentAt(x,32,696,PAGES.length);
            return tab<0?-1:PAGE+tab;
        }
        int first=first(page),count=count(page);
        if (count==1) {
            if (x>=32 && x<728 && y>=HERO_Y && y<HERO_Y+HERO_H) return MODE+first;
        } else for (int i=0;i<count;i++) {
            if (Math.abs(x-modeX(i))<112 && Math.abs(y-modeY(i))<124) return MODE+first+i;
        }
        if (Math.abs(y-TARGET_Y)<=34) {
            int target=Menu.segmentAt(x,32,696,TARGETS.length);
            if (target>=0) return TARGET+target;
        }
        if (Math.abs(y-HIT_Y)<=30 && x>=32 && x<=728) return HIT;
        if (Math.abs(y-COLOR_Y)<=32) {
            int choice=Menu.choiceAt(x,3);
            if (choice>=0) return choice==0?TrackerDialog.ACCENT:choice==1?TrackerDialog.COLOR:TrackerDialog.STOP;
        }
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        return set(i,values[i]+delta*5);
    }

    static void reset() {
        mode=0;
        targetMode=1;
        hitAnimation=true;
        custom=-1;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("targetEsp","false"));
        mode=read(p,"targetEsp.mode",0,0,MODES.length-1);
        targetMode=read(p,"targetEsp.target",1,0,TARGETS.length-1);
        hitAnimation=Boolean.parseBoolean(p.getProperty("targetEsp.hitAnimation","true"));
        custom=read(p,"targetEsp.custom",-1,-2,0xffffff);
        for (int i=0;i<LABELS.length;i++) values[i]=read(p,"targetEsp.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("targetEsp",Boolean.toString(enabled));
        p.setProperty("targetEsp.mode",Integer.toString(mode));
        p.setProperty("targetEsp.target",Integer.toString(targetMode));
        p.setProperty("targetEsp.hitAnimation",Boolean.toString(hitAnimation));
        p.setProperty("targetEsp.custom",Integer.toString(custom));
        for (int i=0;i<LABELS.length;i++) p.setProperty("targetEsp.p"+i,Integer.toString(values[i]));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
