package nova.visuals;

import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** Duels against one opponent on the supplied PvP map. Nothing here runs in any other world. */
public final class PvpArena {
    static final double CENTER=.5, FLOOR=4;
    private static final int RETURN=50;
    private static ClientLevel checked;
    private static volatile PvpArena active;
    private final MinecraftServer server;
    private final Runnable step=this::step;
    private PvpRival rival;
    private boolean welcomed;
    private int down;

    private final boolean easy;

    private PvpArena(MinecraftServer server,boolean easy) { this.server=server; this.easy=easy; }

    private static PvpArena open(MinecraftServer server) {
        var root=server.getWorldPath(LevelResource.ROOT);
        boolean easy=Files.isRegularFile(root.resolve("nova-pvp-easy-v1.marker"));
        return easy || Files.isRegularFile(root.resolve("nova-pvp-v1.marker"))?new PvpArena(server,easy):null;
    }

    public static void tick(Minecraft mc) {
        if(mc.level!=checked) {
            checked=mc.level;
            var server=mc.getSingleplayerServer();
            if(checked==null || server==null) active=null;
            else if(active==null || active.server!=server)
                active=checked.dimension().equals(Level.OVERWORLD)?open(server):null;
        }
        if(active!=null && mc.player!=null && !mc.isPaused()) active.server.execute(active.step);
    }

    /** The opponent belongs to this version of the mod. The next one brings its own. */
    static void close() {
        var arena=active;
        active=null;
        if(arena!=null) arena.server.execute(()->{
            if(arena.rival!=null) arena.server.getPlayerList().remove(arena.rival);
            arena.rival=null;
        });
    }

    static ServerPlayer opponent(ServerLevel level,ServerPlayer self) {
        ServerPlayer best=null;
        for(var p:level.players()) if(p!=self && p.isAlive() && !p.isSpectator()
                && (best==null || p.distanceToSqr(self)<best.distanceToSqr(self))) best=p;
        return best;
    }

    static void command(MinecraftServer server,String... lines) {
        var source=server.createCommandSourceStack().withSuppressedOutput();
        for(var line:lines) server.getCommands().performPrefixedCommand(source,line);
    }

    private void step() {
        if(!server.isRunning() || active!=this) return;
        ServerPlayer foe=opponent(server.overworld(),rival);
        if(foe==null) return;
        // The game puts a new player at the bottom of this world. Nobody belongs below the arena.
        if(foe.getY()<FLOOR-3) {
            foe.teleportTo(server.overworld(),CENTER,FLOOR,CENTER-9,java.util.Set.of(),0,0,true);
            foe.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            foe.resetFallDistance();
            foe.setHealth(foe.getMaxHealth());
        }
        if(!welcomed) {
            welcomed=true;
            if(!foe.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE)) equip(foe);
        }
        // A fight never ends because of an empty stomach.
        foe.getFoodData().setFoodLevel(20);
        if(rival==null) {
            rival=PvpRival.join(server,foe,easy);
            return;
        }
        if(rival.isAlive() && !rival.isRemoved()) {
            down=0;
            if(rival.getY()<FLOOR-3) rival.back(foe);
        } else if(++down>=RETURN) {
            down=0;
            rival.back(foe);
        }
    }

    private void equip(ServerPlayer foe) {
        String name=foe.getGameProfile().name(),armor="protection:4,unbreaking:3,mending:1";
        command(server,
                "item replace entity "+name+" armor.head with netherite_helmet[enchantments={"+armor+",respiration:3,aqua_affinity:1},unbreakable={}]",
                "item replace entity "+name+" armor.chest with netherite_chestplate[enchantments={"+armor+"},unbreakable={}]",
                "item replace entity "+name+" armor.legs with netherite_leggings[enchantments={"+armor+",swift_sneak:3},unbreakable={}]",
                "item replace entity "+name+" armor.feet with netherite_boots[enchantments={"+armor+",feather_falling:4,depth_strider:3},unbreakable={}]",
                "item replace entity "+name+" hotbar.0 with netherite_sword[enchantments={sharpness:5,sweeping_edge:3,unbreaking:3,mending:1},unbreakable={}]",
                "item replace entity "+name+" hotbar.1 with bow[enchantments={power:5,punch:1,infinity:1,unbreaking:3},unbreakable={}]",
                "item replace entity "+name+" hotbar.2 with ender_pearl 16",
                "item replace entity "+name+" hotbar.3 with golden_apple 64",
                "item replace entity "+name+" hotbar.4 with cooked_beef 64",
                "item replace entity "+name+" inventory.0 with arrow 1");
    }
}
