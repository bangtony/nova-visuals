package nova.visuals;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;

/** Client-thread state. Keep the live player for the HUD, never a snapshot of their equipment or HP. */
public final class EnemyTracker {
    // HUD extraction may stop entirely on disconnect. Do not retain the old level.
    private static WeakReference<Player> owner,shown;
    private static final Motion motion=new Motion();

    private EnemyTracker() {}

    static void reset() {
        owner=shown=null;
        motion.clear();
        EnemyEvents.live.clear();
        TargetCard.clear();
    }

    private static boolean playing(Minecraft mc) {
        return mc.level!=null && mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator();
    }

    private static boolean eligible(Minecraft mc,Player other) {
        return other!=mc.player && other.level()==mc.level && other.isAlive() && !other.isSpectator() && !other.isInvisibleTo(mc.player)
                && (!ServerPolicy.limited(TrackerDialog.Widget.ENEMY) || ServerPolicy.sees(mc.player,other));
    }

    static Player pinned(Minecraft mc) {
        return HudSettings.enabled() && playing(mc)?current(mc):null;
    }

    private static Player current(Minecraft mc) {
        if (shown==null) return null;
        var player=shown.get();
        if (owner.get()==mc.player && player!=null && player.level()==mc.level && !player.isRemoved() && !player.isInvisibleTo(mc.player)
                && (!ServerPolicy.limited(TrackerDialog.Widget.ENEMY) || ServerPolicy.sees(mc.player,player)))
            return player;
        reset();
        return null;
    }

    private static void show(Minecraft mc,Player player) {
        if (owner==null) owner=new WeakReference<>(mc.player);
        shown=new WeakReference<>(player);
        EnemyEvents.live.clear();
        TargetCard.clear();
    }

    /** A local swing can miss or be rejected. Only server-attributed damage starts the minute. */
    public static void damage(ClientboundDamageEventPacket packet) {
        if (!HudSettings.enabled()) return;
        Minecraft mc=Minecraft.getInstance();
        if (!playing(mc) || packet.sourceType().is(DamageTypes.THORNS)) return;
        if (packet.entityId()==mc.player.getId()) {
            // A fall or a fire is no part of this fight.
            var target=current(mc);
            if (target!=null && packet.sourceCauseId()==target.getId()) EnemyEvents.live.hurt(System.nanoTime());
            return;
        }
        if (packet.sourceCauseId()!=mc.player.getId()) return;
        if (mc.level.getEntity(packet.entityId()) instanceof Player other && eligible(mc,other)) {
            if (other!=current(mc)) show(mc,other);
            hit();
        }
    }

    static void practiceHit(Player player) {
        Minecraft mc=Minecraft.getInstance();
        if (!HudSettings.enabled() || !playing(mc) || !eligible(mc,player)) return;
        if (player!=current(mc)) show(mc,player);
        hit();
    }

    private static void hit() {
        long now=System.nanoTime();
        motion.hit(now);
        EnemyEvents.live.hit(now);
    }

    static Player update(Minecraft mc,boolean enabled,long now) {
        if (!enabled || !HudSettings.enabled() || !playing(mc)) {
            if (shown!=null) reset();
            return null;
        }
        Player player=current(mc);
        if (player!=null && !eligible(mc,player)) motion.unpin();
        boolean pinned=motion.pinned(now);
        Player target=pinned?player:
                mc.crosshairPickEntity instanceof Player other && eligible(mc,other)?other:null;
        if (target!=null && target!=player) {
            show(mc,target);
            player=target;
            motion.badge=0;
        }
        if (player==null) return null;
        motion.advance(now,target!=null,pinned);
        if (target==null && motion.visibility==0) {
            reset();
            return null;
        }
        return player;
    }

    static double opacity() { return motion.opacity(); }
    static double targetAmount() { return motion.targetAmount(); }

    /** Wall-clock pin lifetime, with reversible, frame-rate-independent fades. */
    static final class Motion {
        private static final long MINUTE=60_000_000_000L;
        private long until,lastFrame;
        private boolean locked,wasVisible,wasPinned;
        private double visibility,badge;

        void clear() {
            locked=wasVisible=wasPinned=false;
            lastFrame=0;
            visibility=badge=0;
        }
        void hit(long now) {
            until=now+MINUTE;
            locked=true;
        }
        void unpin() { locked=false; }
        boolean pinned(long now) {
            if (locked && now-until>=0) unpin();
            return locked;
        }

        void advance(long now,boolean visible,boolean pinned) {
            // Never count time spent in another state against a new animation.
            double ms=Math.max(0,now-lastFrame)*1e-6;
            lastFrame=now;
            if (visible==wasVisible) visibility=Math.clamp(visibility+ms/(visible?220:-205),0,1);
            if (pinned==wasPinned) badge=Math.clamp(badge+ms/(pinned?245:-165),0,1);
            wasVisible=visible;
            wasPinned=pinned;
        }
        double opacity() { return visibility*visibility*(3-2*visibility); }
        double targetAmount() { return badge*badge*(3-2*badge); }
    }
}
