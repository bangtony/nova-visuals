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
        LOW("Target low",MenuIcon.HEART), DANGER("Low on HP",MenuIcon.REPORT),
        PEARL("Pearl thrown",MenuIcon.PEARL), TOTEM("Totem used",MenuIcon.STAR),
        APPLE("Eating apple",MenuIcon.HEAL), POTION("Drinking",MenuIcon.POTION), COMBO("Combo",MenuIcon.COMBO);
        final String text;
        final MenuIcon icon;
        Event(String text,MenuIcon icon) { this.text=text; this.icon=icon; }
    }

    static final EnemyEvents live=new EnemyEvents();
    private long lastHit,until,combatUntil;
    private float previous=Float.NaN;
    private Event notice;
    private int hits;
    private String combo="";
    void clear() {
        hits=0;
        previous=Float.NaN;
        notice=null;
        lastHit=until=combatUntil=0;
    }
    void hit(long now) {
        hits=hits>0 && now-lastHit<=2_000_000_000L?hits+1:1;
        if (hits>1) combo="x"+hits;
        lastHit=now;
        combatUntil=now+3_000_000_000L;
    }
    void hurt(long now) {
        hits=0;
        combatUntil=now+3_000_000_000L;
    }
    void flash(Event event,long now) {
        notice=event;
        until=now+2_000_000_000L;
        if (event==Event.TOTEM) hits=0;
    }
    String count() { return combo; }
    Event state(long now,float hp,float max,boolean danger,Event using) {
        boolean healed=hp>previous+.01f;
        previous=hp;
        if (notice!=null && now<until && notice!=Event.HEAL) return notice;
        if (danger) return Event.DANGER;
        if (using!=null) return using;
        if (healed) flash(Event.HEAL,now);
        if (now<until && notice==Event.HEAL) return notice;
        if (max>0 && hp<=max*.25f) return Event.LOW;
        if (hits>1 && now-lastHit<=2_000_000_000L) return Event.COMBO;
        return now<combatUntil?Event.FIGHT:Event.IDLE;
    }
    Event read(Player target,Player self,long now) {
        var stack=target.getUseItem();
        Event using=stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)?Event.APPLE:
                stack.is(Items.POTION)?Event.POTION:null;
        return state(now,target.getHealth(),target.getMaxHealth(),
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
