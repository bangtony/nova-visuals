package nova.visuals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Whom the player fights, for the effects that make a scene out of a kill. */
final class KillWatch {
    /** What they wore at the last hit. A server may take it away before it tells of the death. */
    static final class Foe {
        final AbstractClientPlayer player;
        private final CombatTarget life;
        String[] armor;
        private long hit;
        double x,y,z;
        float turn;
        private Foe(AbstractClientPlayer player) {
            this.player=player;
            life=CombatTarget.watch(player);
        }
        private void see() {
            x=player.getX();
            y=player.getY();
            z=player.getZ();
            turn=player.yBodyRot;
        }
    }
    private static final long FORGET=20_000_000_000L;
    private final List<Foe> foes=new ArrayList<>();

    void damaged(ClientboundDamageEventPacket packet) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || packet.sourceCauseId()!=mc.player.getId() || packet.sourceType().is(DamageTypes.THORNS)) return;
        if (mc.level.getEntity(packet.entityId()) instanceof Player target) struck(target);
    }
    /** The player has hit somebody. */
    void struck(Player target) {
        if (target==Minecraft.getInstance().player || target.isInvisible() || !(target instanceof AbstractClientPlayer player)) return;
        Foe foe=null;
        for (var f:foes) if (f.player==player && !f.life.dead()) foe=f;
        if (foe==null) {
            if (foes.size()>=8) forget(foes.getFirst());
            foes.add(foe=new Foe(player));
        }
        foe.life.hit();
        foe.hit=System.nanoTime();
        foe.armor=ExecutionStage.armor(player);
        foe.see();
    }
    private void forget(Foe foe) {
        foe.life.release();
        foes.remove(foe);
    }
    /** The beginning of a frame, after the end of every life is known. */
    void frame(ClientLevel level,Consumer<Foe> fallen) {
        long now=System.nanoTime();
        for (int i=foes.size()-1;i>=0;i--) {
            var foe=foes.get(i);
            if (foe.life.dead()) {
                fallen.accept(foe);
                forget(foe);
            } else if (now-foe.hit>FORGET || foe.player.level()!=level) forget(foe);
            else if (!foe.player.isRemoved()) foe.see();
        }
    }
    void clear() { while (!foes.isEmpty()) forget(foes.getLast()); }

    // ---- The place ----
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    static boolean solid(ClientLevel level,double x,double y,double z) {
        var shape=level.getBlockState(spot.set((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z))).getCollisionShape(level,spot,CollisionContext.empty());
        if (shape.isEmpty()) return false;
        double u=x-spot.getX(),v=y-spot.getY(),w=z-spot.getZ();
        for (var box:shape.toAabbs()) if (u>=box.minX && u<=box.maxX && v>=box.minY && v<=box.maxY && w>=box.minZ && w<=box.maxZ) return true;
        return false;
    }
    /** The ground below this place, NaN when there is none. Whoever dies in a jump is met there. */
    static double ground(ClientLevel level,double x,double y,double z) {
        for (double at=y+.55;at>y-7;at-=.0625) if (solid(level,x,at-.0625,z)) return Math.ceil(at*16-1)/16.;
        return Double.NaN;
    }
    static ExecutionFlight.Room room(ClientLevel world,double x,double y,double z) { return (px,py,pz)->solid(world,x+px,y+py,z+pz); }
}
