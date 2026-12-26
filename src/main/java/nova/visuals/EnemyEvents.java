package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;

/** Only the current target owns this short history. No inference from projectiles near a player. */
final class EnemyEvents {
    enum Event {
        IDLE("Idle",MenuIcon.TARGET), FIGHT("In combat",MenuIcon.SWORDS), HEAL("Healing",MenuIcon.HEAL),
        LOW("Target low",MenuIcon.HEART), DANGER("You are low",MenuIcon.ALERT),
        PEARL("Pearl thrown",MenuIcon.PEARL), TOTEM("Totem used",MenuIcon.STAR),
        APPLE("Eating apple",MenuIcon.HEAL), POTION("Drinking",MenuIcon.POTION), COMBO("Combo",MenuIcon.COMBO);
        final String text;
        final MenuIcon icon;
        Event(String text,MenuIcon icon) { this.text=text; this.icon=icon; }
    }

    static final EnemyEvents live=new EnemyEvents();
    private static final long SECOND=1_000_000_000L,COMBO=2*SECOND,FIGHT=3*SECOND,NOTICE=2*SECOND;
    /** The damage of a hit and its number of health points come one shortly after the other, in either order. */
    private static final long LATE=SECOND/4;
    /** So much health within a short time is healing. Less is what everybody gets back by being fed. */
    private static final float HEALED=3;
    private long lastHit,until,combatUntil,lastGain,lastLoss;
    private float previous=Float.NaN,shield,gain,loss,dealt;
    private Event notice;
    private int hits;

    EnemyEvents() { clear(); }
    void clear() {
        hits=0;
        previous=Float.NaN;
        shield=gain=loss=dealt=0;
        notice=null;
        // The clock of the computer may begin below zero.
        lastHit=until=combatUntil=lastGain=lastLoss=Long.MIN_VALUE/2;
    }
    void hit(long now) {
        boolean goes=hits>0 && now-lastHit<=COMBO;
        hits=goes?hits+1:1;
        float early=now-lastLoss<=LATE?loss:0;
        dealt=goes?dealt+early:early;
        loss=0;
        lastHit=now;
        combatUntil=now+FIGHT;
    }
    /** The target has hit back. */
    void hurt(long now) {
        hits=0;
        dealt=0;
        combatUntil=now+FIGHT;
    }
    void flash(Event event,long now) {
        notice=event;
        until=now+NOTICE;
        if (event==Event.TOTEM) hits=0;
    }
    /** The hits in a row, and how many health points they have taken. Zero when the server does not tell the health. */
    int hits() { return hits; }
    float dealt() { return dealt; }

    Event state(long now,float hp,float absorption,float max,boolean danger,Event using) {
        if (hp>previous+.01f) {
            gain=now-lastGain<=1.5*SECOND?gain+hp-previous:hp-previous;
            lastGain=now;
        }
        // Absorption that runs out is no hit, but a hit takes it first.
        float lost=previous+shield-hp-absorption;
        if (lost>.01f) {
            if (now-lastHit<=LATE) dealt+=lost;
            else {
                loss=lost;
                lastLoss=now;
            }
        }
        previous=hp;
        shield=absorption;
        if (gain>=HEALED) {
            gain=0;
            if (notice==null || now>=until) flash(Event.HEAL,now);
        }
        boolean fighting=now<combatUntil,noted=notice!=null && now<until;
        if (noted && notice!=Event.HEAL) return notice;
        if (danger && fighting) return Event.DANGER;
        if (using!=null) return using;
        if (noted) return notice;
        if (hits>1 && now-lastHit<=COMBO) return Event.COMBO;
        if (max>0 && hp<=max*.25f) return Event.LOW;
        return fighting?Event.FIGHT:Event.IDLE;
    }
    Event read(Player target,Player self,long now) {
        var stack=target.getUseItem();
        Event using=stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)?Event.APPLE:
                stack.is(Items.POTION)?Event.POTION:null;
        return state(now,target.getHealth(),target.getAbsorptionAmount(),target.getMaxHealth(),
                self.getHealth()+self.getAbsorptionAmount()<=self.getMaxHealth()*.25f,using);
    }
    static void added(Entity entity) {
        if (!HudSettings.enabled() || !TargetCard.show[TargetCard.EVENT] || !(entity instanceof ThrownEnderpearl pearl)) return;
        var target=EnemyTracker.pinned(Minecraft.getInstance());
        if (target!=null && pearl.getOwner()==target) live.flash(Event.PEARL,System.nanoTime());
    }
    static void event(ClientboundEntityEventPacket packet) {
        if (!HudSettings.enabled() || !TargetCard.show[TargetCard.EVENT] || packet.getEventId()!=EntityEvent.PROTECTED_FROM_DEATH) return;
        var mc=Minecraft.getInstance();
        var target=EnemyTracker.pinned(mc);
        if (target!=null && packet.getEntity(mc.level)==target) live.flash(Event.TOTEM,System.nanoTime());
    }
}
