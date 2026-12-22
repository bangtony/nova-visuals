package nova.visuals;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;

/** The opponent of the PvP map. For the server it is an ordinary player, so armor, knockback,
 * critical hits, eating and death all follow the rules of the game. Only its keys are pressed here. */
final class PvpRival extends ServerPlayer {
    static final String NAME="Rival";
    private static final double REACH=2.95, ARENA=20;

    /** There is no client on the other end. Of all the packets only the knockback matters. */
    private static final class Wire extends net.minecraft.network.Connection {
        Vec3 push;
        int id;
        Wire() { super(PacketFlow.SERVERBOUND); }
        @Override public void send(Packet<?> packet,ChannelFutureListener listener,boolean flush) {
            if(packet instanceof ClientboundSetEntityMotionPacket motion && motion.id()==id) push=motion.movement();
        }
        @Override public void send(Packet<?> packet,ChannelFutureListener listener) { send(packet,listener,true); }
        @Override public void send(Packet<?> packet) { send(packet,null,true); }
        @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocol,T listener) {}
        @Override public void setupOutboundProtocol(ProtocolInfo<?> protocol) {}
        @Override public void flushChannel() {}
        @Override public void tick() {}
        @Override public void setReadOnly() {}
        @Override public void handleDisconnection() {}
        @Override public void disconnect(Component reason) {}
        @Override public void disconnect(DisconnectionDetails details) {}
        @Override public boolean isConnected() { return true; }
        @Override public boolean isMemoryConnection() { return true; }
        @Override public String getLoggableAddress(boolean log) { return "practice"; }
    }

    private final Wire wire=new Wire();
    private final RandomSource dice=RandomSource.create();
    private int side=1,sideTicks,release,wait,retreat,hunger,meals;
    // The opponent of the easy map: no apples, no critical hits, and slow hands.
    private final boolean easy;
    private int idle;

    private PvpRival(MinecraftServer server,ServerLevel level,GameProfile profile,ClientInformation client,boolean easy) {
        super(server,level,profile,client);
        this.easy=easy;
    }

    static PvpRival join(MinecraftServer server,ServerPlayer foe,boolean easy) {
        var client=new ClientInformation("en_us",8,ChatVisiblity.HIDDEN,true,127,HumanoidArm.RIGHT,false,true,
                net.minecraft.server.level.ParticleStatus.ALL);
        var profile=new GameProfile(UUID.nameUUIDFromBytes("NovaVisuals:Rival".getBytes(StandardCharsets.UTF_8)),NAME);
        var rival=new PvpRival(server,server.overworld(),profile,client,easy);
        rival.wire.id=rival.getId();
        rival.stand(foe);
        server.getPlayerList().placeNewPlayer(rival.wire,rival,new CommonListenerCookie(profile,0,client,false));
        rival.stand(foe);
        rival.ready();
        return rival;
    }

    private void ready() {
        connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        connection.resetPosition();
        String armor="[enchantments={protection:2},unbreakable={}]";
        PvpArena.command(level().getServer(),
                "gamemode adventure "+NAME,
                "item replace entity "+NAME+" armor.head with diamond_helmet"+armor,
                "item replace entity "+NAME+" armor.chest with diamond_chestplate"+armor,
                "item replace entity "+NAME+" armor.legs with diamond_leggings"+armor,
                "item replace entity "+NAME+" armor.feet with diamond_boots"+armor,
                "item replace entity "+NAME+" weapon.mainhand with diamond_sword[unbreakable={}]",
                "item replace entity "+NAME+" weapon.offhand with "+(easy?"air":"golden_apple 16"));
        setHealth(getMaxHealth());
        retreat=0;
        hunger=100;
        meals=2;
        release=0;
        wait=easy?40:20;
        idle=0;
    }

    /** Opposite the enemy, facing it. */
    private void stand(ServerPlayer foe) {
        double x=-(foe.getX()-PvpArena.CENTER),z=-(foe.getZ()-PvpArena.CENTER),length=Math.hypot(x,z);
        if(length<1) { x=0; z=1; length=1; }
        x=PvpArena.CENTER+x/length*9;
        z=PvpArena.CENTER+z/length*9;
        float yaw=(float)Math.toDegrees(Math.atan2(x-foe.getX(),foe.getZ()-z));
        snapTo(x,PvpArena.FLOOR,z,yaw,0);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
        setDeltaMovement(Vec3.ZERO);
    }

    /** The same player returns to the world, as after the respawn button. */
    void back(ServerPlayer foe) {
        var level=level();
        level.removePlayerImmediately(this,Entity.RemovalReason.KILLED);
        unsetRemoved();
        dead=false;
        deathTime=hurtTime=0;
        removeAllEffects();
        setAbsorptionAmount(0);
        clearFire();
        setPose(Pose.STANDING);
        stopUsingItem();
        wire.push=null;
        stand(foe);
        level.addRespawnedPlayer(this);
        ((nova.visuals.mixin.RespawnStateAccessor)connection).novaVisuals$waitingForRespawn(false);
        ready();
    }

    // The game leaves the movement of players to their clients. This one has none.
    @Override public boolean isClientAuthoritative() { return false; }

    @Override public void tick() {
        if(tickCount%10==0) {
            connection.resetPosition();
            level().getChunkSource().move(this);
        }
        if(wire.push!=null) {
            setDeltaMovement(wire.push);
            wire.push=null;
        }
        think();
        super.tick();
        doTick();
    }

    private void keys(float forward,float left,boolean sprint,boolean jump) {
        zza=forward;
        xxa=left;
        setJumping(jump);
        if(isSprinting()!=sprint) setSprinting(sprint);
    }
    private void turn(double yaw,double pitch,double speed) {
        double dy=Mth.wrapDegrees(yaw-getYRot()),dx=pitch-getXRot();
        double limit=speed+Math.abs(dy)*.38;
        setYRot((float)(getYRot()+Math.clamp(dy,-limit,limit)));
        setXRot((float)Math.clamp(getXRot()+Math.clamp(dx,-12,12)*.6,-85,85));
        setYHeadRot(getYRot());
    }

    private void think() {
        if(!isAlive()) { keys(0,0,false,false); return; }
        // Food never runs out, but there is no spare saturation. Wounds close slowly.
        getFoodData().setFoodLevel(20);
        getFoodData().setSaturation(0);
        if(wait>0) wait--;
        if(release>0) release--;
        if(hunger>0) hunger--;
        ServerPlayer foe=PvpArena.opponent(level(),this);
        if(foe==null) { keys(0,0,false,false); return; }
        if(easy) { amble(foe); return; }

        Vec3 eye=getEyePosition();
        var box=foe.getBoundingBox();
        double gap=Math.sqrt(box.distanceToSqr(eye));
        double dx=foe.getX()-getX(),dz=foe.getZ()-getZ(),flat=Math.hypot(dx,dz);
        // Aim where the enemy will be in a moment. The hand is never perfectly still.
        double lead=Math.min(flat*.12,1.2);
        Vec3 pace=foe.getKnownMovement();
        double ax=dx+pace.x*lead,az=dz+pace.z*lead;
        double yaw=Math.toDegrees(Math.atan2(-ax,az))+2.2*Math.sin(tickCount*.31)+1.3*Math.sin(tickCount*.83);
        double pitch=-Math.toDegrees(Math.atan2(foe.getY()+foe.getBbHeight()*.72-eye.y,Math.max(flat,.3)))+1.5*Math.sin(tickCount*.47);

        if(--sideTicks<=0) {
            side=dice.nextInt(7)==0?0:-side;
            if(side==0 && dice.nextBoolean()) side=dice.nextBoolean()?1:-1;
            sideTicks=8+dice.nextInt(20);
        }
        boolean blocked=horizontalCollision && onGround();
        if(blocked && sideTicks<6) sideTicks=0;

        if(isUsingItem()) {
            // Eat while backing off. Eating slows a player down to a fifth.
            turn(yaw,pitch,10);
            keys(-.2f,.2f*side,false,false);
            return;
        }
        if(retreat==0 && hunger==0 && meals>0 && getHealth()<=9 && dice.nextInt(12)==0) retreat=130;
        if(retreat>0) {
            retreat--;
            if(gap>6.5 && onGround()) {
                hunger=20*16+dice.nextInt(100);
                retreat=0;
                meals--;
                startUsingItem(InteractionHand.OFF_HAND);
                return;
            }
            // Away from the enemy, but around the arena instead of into its wall.
            double cx=getX()-PvpArena.CENTER,cz=getZ()-PvpArena.CENTER,edge=Math.hypot(cx,cz)/ARENA;
            edge=Math.pow(Math.min(edge,1.2),3)*1.7;
            double length=Math.max(flat,.1),spin=dx*cz-dz*cx>0?1:-1;
            double wx=-dx/length-cx/ARENA*edge-spin*cz/ARENA*edge*.8,wz=-dz/length-cz/ARENA*edge+spin*cx/ARENA*edge*.8;
            turn(Math.toDegrees(Math.atan2(-wx,wz)),5,22);
            keys(1,0,true,onGround());
            if(retreat==0) hunger=80;
            return;
        }

        turn(yaw,pitch,9);
        double strength=getAttackStrengthScale(.5f);
        float forward=gap>2.5?1:gap<1.5?-.7f:release>0?0:.35f;
        boolean sprint=forward==1 && release==0 && !isCrouching();
        // Long jumps to close in, short ones for critical hits.
        boolean jump=onGround() && (blocked || gap>5 && dice.nextInt(4)==0
                || gap<3.6 && strength>.45 && strength<.9 && dice.nextInt(7)==0);
        keys(forward,gap<7?side*(gap<4?1:.5f):0,sprint,jump);

        double miss=Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx,dz))-getYRot()));
        if(wait>0 || strength<.94 || gap>REACH || miss>22 || !hasLineOfSight(foe)) return;
        boolean rising=!onGround() && getDeltaMovement().y>-.05;
        if(rising) return;
        if(!onGround()) setSprinting(false);
        strike(foe);
        release=2+dice.nextInt(3);
        wait=dice.nextInt(4);
    }

    /** A beginner: walks up, aims late and roughly, hits when it happens to work, sometimes just stands there. */
    private void amble(ServerPlayer foe) {
        Vec3 eye=getEyePosition();
        double gap=Math.sqrt(foe.getBoundingBox().distanceToSqr(eye));
        double dx=foe.getX()-getX(),dz=foe.getZ()-getZ(),flat=Math.hypot(dx,dz);
        double exact=Math.toDegrees(Math.atan2(-dx,dz));
        double yaw=exact+8*Math.sin(tickCount*.09)+4*Math.sin(tickCount*.23);
        double pitch=-Math.toDegrees(Math.atan2(foe.getY()+foe.getBbHeight()*.6-eye.y,Math.max(flat,.3)))+4*Math.sin(tickCount*.13);
        double dy=Mth.wrapDegrees(yaw-getYRot()),limit=2.5+Math.abs(dy)*.12;
        setYRot((float)(getYRot()+Math.clamp(dy,-limit,limit)));
        setXRot((float)Math.clamp(getXRot()+Math.clamp(pitch-getXRot(),-4,4)*.5,-85,85));
        setYHeadRot(getYRot());

        // A blow confuses it for a moment.
        if(hurtTime==9) wait=Math.max(wait,8+dice.nextInt(8));
        if(idle>0) idle--;
        else if(dice.nextInt(130)==0) idle=15+dice.nextInt(20);
        if(--sideTicks<=0) {
            side=dice.nextInt(3)-1;
            sideTicks=20+dice.nextInt(35);
        }
        boolean blocked=horizontalCollision && onGround();
        if(idle>0) { keys(0,0,false,false); return; }
        keys(gap>2.2?.9f:0,gap<5?side*.4f:0,gap>8,onGround() && (blocked || dice.nextInt(70)==0));

        double miss=Math.abs(Mth.wrapDegrees(exact-getYRot()));
        if(wait>0 || !onGround() || gap>2.6 || miss>16 || getAttackStrengthScale(.5f)<.94 || !hasLineOfSight(foe)) return;
        setSprinting(false);
        strike(foe);
        wait=12+dice.nextInt(16);
    }

    /** A real blow with its sound, knockback and red flash, which takes no health. */
    private void strike(ServerPlayer foe) {
        swing(InteractionHand.MAIN_HAND,getMainHandItem().getAttackAnimation(),false);
        float health=foe.getHealth(),shield=foe.getAbsorptionAmount();
        foe.setHealth(foe.getMaxHealth());
        attack(foe);
        foe.setHealth(health);
        foe.setAbsorptionAmount(shield);
    }
}
