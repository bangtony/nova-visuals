package nova.visuals;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** Client-side practice partners, scoped to the supplied offline save. */
public final class PracticeArena {
    private static ClientLevel checked;
    private static PracticeArena active;
    private static final String[] NAMES={"Ember","Iris","Orion","Jade","Frost"};
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final Item[][] LOADOUTS={
        {Items.GOLDEN_AXE,Items.TOTEM_OF_UNDYING,Items.GOLDEN_HELMET,Items.GOLDEN_CHESTPLATE,Items.GOLDEN_LEGGINGS,Items.GOLDEN_BOOTS},
        {Items.BOW,Items.ARROW,Items.AIR,Items.LEATHER_CHESTPLATE,Items.LEATHER_LEGGINGS,Items.LEATHER_BOOTS},
        {Items.DIAMOND_SWORD,Items.SHIELD,Items.DIAMOND_HELMET,Items.DIAMOND_CHESTPLATE,Items.DIAMOND_LEGGINGS,Items.DIAMOND_BOOTS},
        {Items.NETHERITE_SWORD,Items.AIR,Items.NETHERITE_HELMET,Items.NETHERITE_CHESTPLATE,Items.NETHERITE_LEGGINGS,Items.NETHERITE_BOOTS},
        {Items.TRIDENT,Items.SNOWBALL,Items.IRON_HELMET,Items.IRON_CHESTPLATE,Items.IRON_LEGGINGS,Items.IRON_BOOTS}
    };
    private int returnDelay;
    private final Dummy[] bots=new Dummy[NAMES.length];
    private final int[] respawn=new int[NAMES.length];
    private static final class Dummy extends RemotePlayer {
        int cooldown,healDelay;
        Dummy(ClientLevel level,int i) {
            super(level,new GameProfile(UUID.nameUUIDFromBytes(("NovaVisuals:"+NAMES[i]).getBytes(StandardCharsets.UTF_8)),NAMES[i]));
            int id=170002120+i;
            while (level.getEntity(id)!=null) id+=NAMES.length;
            setId(id);
            snapTo(.5+3*(i-2),4,3.5,180,0);
            setYHeadRot(180);
            setYBodyRot(180);
            setNoGravity(true);
            for(int slot=0;slot<SLOTS.length;slot++) {
                Item item=LOADOUTS[i][slot];
                if (item!=Items.AIR) setItemSlot(SLOTS[slot],new ItemStack(item));
            }
        }
    }

    public static void tick(Minecraft mc) {
        ClientLevel level=mc.level;
        if (level!=checked) {
            checked=level;
            active=null;
            var server=mc.getSingleplayerServer();
            if (level!=null && server!=null && level.dimension().equals(Level.OVERWORLD)
                    && Files.isRegularFile(server.getWorldPath(LevelResource.ROOT).resolve("nova-training-v1.marker")))
                active=new PracticeArena();
        }
        if (active==null || mc.player==null || mc.isPaused()) return;
        var server=mc.getSingleplayerServer();
        if (server==null || server.isPublished()) {
            for (Dummy bot:active.bots) if (bot!=null && !bot.isRemoved())
                level.removeEntity(bot.getId(),Entity.RemovalReason.DISCARDED);
            active=null;
            return;
        }
        // A new profile can spawn on the superflat base, below the raised court.
        // Recover on the integrated server so the player's actual position is saved.
        if (active.returnDelay>0) active.returnDelay--;
        if (mc.player.getY()<2 && active.returnDelay==0) {
            active.returnDelay=20;
            UUID id=mc.player.getUUID();
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(id);
                if (player!=null && !server.isPublished() && player.level()==server.overworld() && player.getY()<2)
                    player.teleportTo(server.overworld(),.5,4,-5.5,java.util.Set.of(),0,5,true);
            });
        }
        active.update(level,mc.player);
    }

    private void update(ClientLevel level,Player player) {
        for(int i=0;i<bots.length;i++) {
            Dummy bot=bots[i];
            if (bot==null || bot.isRemoved()) {
                if (respawn[i]>0) { respawn[i]--; continue; }
                bot=bots[i]=new Dummy(level,i);
                level.addEntity(bot);
            }
            if (bot.getHealth()<=0) {
                if (bot.hurtTime<=0) {
                    level.removeEntity(bot.getId(),Entity.RemovalReason.DISCARDED);
                    bots[i]=null;
                    respawn[i]=35;
                }
                continue;
            }
            if (bot.cooldown>0) bot.cooldown--;
            if (bot.healDelay>0 && --bot.healDelay==0) bot.setHealth(bot.getMaxHealth());
            float facing=(float)Math.toDegrees(Math.atan2(bot.getX()-player.getX(),player.getZ()-bot.getZ()));
            bot.setYHeadRot(facing);
            bot.setYBodyRot(facing);
            bot.setYRot(facing);
        }
    }

    // Simulate a hit locally. These entities have no server-side ID.
    public static boolean hit(Player attacker,Entity target) {
        if (!(target instanceof Dummy bot) || active==null || attacker!=Minecraft.getInstance().player) return false;
        if (bot.cooldown>0 || !bot.isAlive()) return true;
        bot.cooldown=8;
        bot.healDelay=20*12;
        bot.hurtDuration=bot.hurtTime=10;
        bot.animateHurt(0);
        EnemyTracker.practiceHit(bot);
        ConstellationRenderer.hit(bot);
        ShatterRenderer.hit(bot);
        Panels.EXECUTION.struck(bot);
        Panels.SUKUNA.struck(bot);
        Panels.RASENGAN.struck(bot);
        Panels.CHIDORI.struck(bot);
        Panels.HOLLOW.struck(bot);
        bot.setHealth(Math.max(0,bot.getHealth()-4));
        attacker.resetAttackStrengthTicker();
        checked.playLocalSound(bot,SoundEvents.PLAYER_ATTACK_STRONG,SoundSource.PLAYERS,.65f,1f);
        return true;
    }
}
