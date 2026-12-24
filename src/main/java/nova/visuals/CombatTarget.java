package nova.visuals;

import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/** One life of an enemy, shared by every effect tracking it. Client thread only. */
final class CombatTarget {
    private static final ArrayList<CombatTarget> active=new ArrayList<>();
    private final LivingEntity entity;
    private int effects;
    private long hitTime;
    private float health;
    private boolean signalled;
    private boolean dead;

    private CombatTarget(LivingEntity entity) {
        this.entity=entity;
        health=entity.getHealth();
    }

    static boolean enabled() { return Shatter.enabled || Constellations.enabled; }

    static void damage(ClientboundDamageEventPacket packet) {
        if(!enabled()) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || packet.sourceCauseId()!=mc.player.getId()
                || packet.sourceType().is(DamageTypes.THORNS)) return;
        if(mc.level.getEntity(packet.entityId()) instanceof LivingEntity target) {
            if(Constellations.enabled) ConstellationRenderer.hit(target);
            if(Shatter.enabled) ShatterRenderer.hit(target);
        }
    }

    static CombatTarget watch(LivingEntity entity) {
        for(int i=active.size()-1;i>=0;i--) {
            var t=active.get(i);
            if(t.entity==entity && !t.dead) {
                t.effects++;
                return t;
            }
        }
        var t=new CombatTarget(entity);
        t.effects=1;
        active.add(t);
        return t;
    }

    void release() { if(--effects==0) active.remove(this); }
    void hit() { hitTime=System.nanoTime(); }
    boolean dead() { return dead; }

    // The remote player's DEATH event may only play a sound. Keep it through removal
    // or a health reset, even if both packets arrive before the next frame.
    static void event(ClientboundEntityEventPacket packet) {
        if(active.isEmpty()) return;
        byte event=packet.getEventId();
        if(event!=EntityEvent.DEATH && event!=EntityEvent.POOF && event!=EntityEvent.PROTECTED_FROM_DEATH) return;
        var level=Minecraft.getInstance().level;
        if(level==null) return;
        var target=packet.getEntity(level);
        for(int i=active.size()-1;i>=0;i--) {
            var t=active.get(i);
            if(t.entity!=target || t.dead) continue;
            t.signalled=event!=EntityEvent.PROTECTED_FROM_DEATH;
            if(!t.signalled) t.hitTime=0;
            return;
        }
    }

    static void captureDeaths() {
        for(int i=active.size()-1;i>=0;i--) {
            var t=active.get(i);
            if(!t.dead && t.entity instanceof Player && t.dying()) t.signalled=true;
        }
    }

    boolean dying() {
        return entity.isDeadOrDying() || entity.deathTime>0 || entity.getPose()==Pose.DYING
                || entity.getRemovalReason()==Entity.RemovalReason.KILLED;
    }

    // Decide once, before any renderer advances. A new life can start while the
    // previous burst and shards are still in flight.
    static void frame() {
        if(active.isEmpty()) return;
        var mc=Minecraft.getInstance();
        long now=System.nanoTime();
        for(int i=active.size()-1;i>=0;i--) {
            var t=active.get(i);
            if(t.dead || t.entity.level()!=mc.level) continue;
            t.dead=t.signalled || t.dying() || t.arenaElimination(mc,now);
            if(!t.dead && !t.entity.isRemoved()) t.health=t.entity.getHealth();
        }
    }

    // Some arenas send spectator mode or discard a low-health player instead.
    // Never count a distant unload, a totem or an ordinary disappearance as a kill.
    private boolean arenaElimination(Minecraft mc,long now) {
        if(!(entity instanceof Player player) || hitTime==0 || now-hitTime>1_000_000_000L) return false;
        if(player.isSpectator()) return true;
        if(player.getRemovalReason()!=Entity.RemovalReason.DISCARDED || player.isInvisible()
                || now-hitTime>800_000_000L || health>player.getMaxHealth()*.35f) return false;
        return mc.player!=null && player.distanceToSqr(mc.player)<144 && mc.getConnection()!=null
                && mc.getConnection().getPlayerInfo(player.getUUID())!=null;
    }
}
