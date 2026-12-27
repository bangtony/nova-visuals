package nova.visuals;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** A ping names a player once. Each viewer follows only what their own client can see. */
final class BattleMarker {
    static final String[] TYPES={"Enemy","Danger","Need help"};
    static final MenuIcon[] ICONS={MenuIcon.TARGET,MenuIcon.ALERT,MenuIcon.HEART};
    static final int[] COLORS={0xff545d,0xffac37,0x42c8fa};
    final int type;
    final String target;
    final String nick;
    private final UUID uuid;
    private Player player;
    BlockPos position;
    boolean live;

    BattleMarker(int type,String target,String nick,BlockPos position) {
        this.type=Math.clamp(type,0,TYPES.length-1);
        UUID id=null;
        if (target!=null && !target.isEmpty()) {
            try { id=UUID.fromString(target); } catch (IllegalArgumentException ignored) {}
        }
        uuid=id;
        this.target=id==null?"":id.toString();
        this.nick=id==null || nick==null?"":nick;
        this.position=position;
    }

    private static boolean eligible(Minecraft mc,Player p) {
        return p!=mc.player && p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isInvisibleTo(mc.player);
    }

    static BattleMarker aim(Minecraft mc,int type) {
        var eye=mc.player.getEyePosition();
        var end=eye.add(mc.player.getViewVector(1f).scale(128));
        var hit=mc.level.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
        double best=eye.distanceToSqr(hit.getLocation());
        Player found=null;
        for (var p:mc.level.players()) {
            if (!eligible(mc,p)) continue;
            var at=p.getBoundingBox().inflate(.08).clip(eye,end).orElse(null);
            if (at==null || eye.distanceToSqr(at)>=best || !mc.player.hasLineOfSight(p)) continue;
            best=eye.distanceToSqr(at);
            found=p;
        }
        if (found!=null) {
            var mark=new BattleMarker(type,found.getUUID().toString(),found.getGameProfile().name(),found.blockPosition());
            mark.follow(mc);
            return mark;
        }
        return hit.getType()==HitResult.Type.MISS?null:new BattleMarker(type,"","",hit.getBlockPos());
    }

    void follow(Minecraft mc) {
        live=false;
        if (uuid==null || mc.player==null) return;
        if (player==null || player.isRemoved() || player.level()!=mc.level) {
            player=null;
            for (var p:mc.level.players()) if (uuid.equals(p.getUUID())) { player=p; break; }
        }
        if (player==null || !eligible(mc,player) || !mc.player.hasLineOfSight(player)) return;
        position=player.blockPosition();
        live=true;
    }

    String label() { return Lang.of(TYPES[type])+(nick.isEmpty()?"":" · "+nick); }
    /** Where its label stands in this frame. */
    Vec3 at(float partial) {
        return live?player.getPosition(partial).add(0,player.getBbHeight()+.65,0):new Vec3(position.getX()+.5,position.getY()+(uuid==null?1.15:2.35),position.getZ()+.5);
    }
}
