package nova.visuals;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A player to practise on and to look at the effects alone. Only this game knows about it. */
final class FakePlayer {
    static final String[] ARMOR={"None","Diamond","Netherite","Copy me"};
    static final String[] OPTIONS={"Look at you","Auto heal","Copy skin"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.EYE,MenuIcon.HEART,MenuIcon.PERSON};
    static final MenuIcon[] ARMOR_ICONS={MenuIcon.BLOCKED,MenuIcon.GEM,MenuIcon.ARMOR,MenuIcon.COPY};
    static final int STAGE_H=MiniWorld.H, ARMOR_Y=Menu.STAGE_Y+STAGE_H+52, OPT_Y=ARMOR_Y+92, DIST_Y=OPT_Y+110, MOVE_Y=DIST_Y+84, HEIGHT=MOVE_Y+60;
    static final int ARMOR_ID=8500, OPT=8510, TRACK=8520, LESS=8521, MORE=8522, MOVE=8530;

    private static final int COPY=3;
    static volatile boolean enabled;
    static volatile int armorMode=2; // 0=None, 1=Diamond, 2=Netherite, 3=Copy me
    static final boolean[] options={true,true,true}; // 0=lookAtYou, 1=autoHeal, 2=copySkin
    static volatile int distance=3; // 1..8 blocks

    private static final class Gear {
        static final EquipmentSlot[] SLOTS={
            EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET
        };
        static final Item[] DIAMOND_SET={
            Items.DIAMOND_SWORD,Items.TOTEM_OF_UNDYING,
            Items.DIAMOND_HELMET,Items.DIAMOND_CHESTPLATE,Items.DIAMOND_LEGGINGS,Items.DIAMOND_BOOTS
        };
        static final Item[] NETHERITE_SET={
            Items.NETHERITE_SWORD,Items.TOTEM_OF_UNDYING,
            Items.NETHERITE_HELMET,Items.NETHERITE_CHESTPLATE,Items.NETHERITE_LEGGINGS,Items.NETHERITE_BOOTS
        };
    }

    private static ClientLevel owner;
    private static Dummy dummy,fallen;
    private static int lastArmor=-1;
    private static boolean pendingMove;
    /** Ticks until a new one takes the place of the one that has died. */
    private static int gone;

    private FakePlayer() {}

    static final class Dummy extends RemotePlayer {
        int cooldown, healDelay;
        /** It is not in the list of players, from which the game takes the skins. */
        @Override public PlayerSkin getSkin() {
            return options[2] || armorMode==COPY?Lobby.mine(Minecraft.getInstance()):DefaultPlayerSkin.get(getUUID());
        }
        /** The same layers of clothes as the player. */
        void dress(Player self) { entityData.set(DATA_PLAYER_MODE_CUSTOMISATION,self.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION)); }
        Dummy(ClientLevel level,GameProfile profile) {
            super(level,profile);
            int id=170003100;
            while (level.getEntity(id)!=null) id++;
            setId(id);
            setNoGravity(true);
        }
    }

    static void moveHere() { pendingMove=true; }
    /** The world that is known already. In a new one nobody stands around until the player asks for it. */
    private static ClientLevel met;

    static void tick(Minecraft mc) {
        ClientLevel level=mc.level;
        Player self=mc.player;
        if (level==null) met=null;
        else if (self!=null && met!=level) {
            met=level;
            // After an update of the mod the player has been here for a while.
            if (enabled && self.tickCount<100) {
                enabled=false;
                HudSettings.save();
            }
        }
        if (!enabled) {
            remove();
            return;
        }
        if (level==null || self==null) {
            remove();
            return;
        }
        if (owner!=level) {
            remove();
            owner=level;
        }
        if (dummy!=null && dummy.getHealth()<=0) {
            if (dummy.hurtTime>0) return;
            var place=dummy;
            remove();
            owner=level;
            fallen=place;
            gone=35;
        }
        if (gone>0 && (--gone>0 || Panels.EXECUTION.busy() || Panels.SUKUNA.busy() || Panels.RASENGAN.busy() || Panels.CHIDORI.busy() || Panels.HOLLOW.busy())) {
            gone=Math.max(gone,1);
            return;
        }
        boolean respawn=dummy==null || dummy.isRemoved();
        if (respawn) {
            remove();
            owner=level;
            UUID dummyId=UUID.nameUUIDFromBytes("NovaVisuals:FakePlayer".getBytes(StandardCharsets.UTF_8));
            dummy=new Dummy(level,new GameProfile(dummyId,"Fake Player"));
            // After a fight it comes back to the same place.
            if (fallen==null || pendingMove || fallen.distanceToSqr(self)>32*32) placeInFront(dummy,self);
            else dummy.snapTo(fallen.getX(),fallen.getY(),fallen.getZ(),fallen.getYRot(),0);
            fallen=null;
            applyArmor(dummy,self);
            lastArmor=armorMode;
            level.addEntity(dummy);
            pendingMove=false;
        } else {
            if (pendingMove) {
                placeInFront(dummy,self);
                pendingMove=false;
            }
            if (lastArmor!=armorMode || armorMode==COPY) {
                applyArmor(dummy,self);
                lastArmor=armorMode;
            }
        }
        dummy.dress(self);
        if (dummy.cooldown>0) dummy.cooldown--;
        if (options[1] && dummy.healDelay>0 && --dummy.healDelay==0) {
            dummy.setHealth(dummy.getMaxHealth());
        }
        if (options[0]) {
            double dx=self.getX()-dummy.getX();
            double dy=self.getEyeY()-dummy.getEyeY();
            double dz=self.getZ()-dummy.getZ();
            double horiz=Math.sqrt(dx*dx+dz*dz);
            float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
            float pitch=(float)Math.toDegrees(-Math.atan2(dy,horiz));
            dummy.setYRot(yaw);
            dummy.setXRot(pitch);
            dummy.setYHeadRot(yaw);
            dummy.setYBodyRot(yaw);
        }
    }

    private static void placeInFront(Dummy bot,Player self) {
        double yawRad=Math.toRadians(self.getYRot());
        double x=self.getX()-Math.sin(yawRad)*distance;
        double z=self.getZ()+Math.cos(yawRad)*distance;
        double y=self.getY();
        float facing=self.getYRot()+180f;
        bot.snapTo(x,y,z,facing,0f);
        bot.setYHeadRot(facing);
        bot.setYBodyRot(facing);
    }

    private static void applyArmor(Dummy bot,Player self) {
        if (armorMode==COPY) {
            // Whatever the player puts on later as well.
            for (EquipmentSlot slot:Gear.SLOTS) {
                var item=self.getItemBySlot(slot);
                if (!ItemStack.matches(item,bot.getItemBySlot(slot))) bot.setItemSlot(slot,item.copy());
            }
            return;
        }
        Item[] set=armorMode==1?Gear.DIAMOND_SET:armorMode==2?Gear.NETHERITE_SET:null;
        for (int i=0;i<Gear.SLOTS.length;i++) {
            bot.setItemSlot(Gear.SLOTS[i],set==null?ItemStack.EMPTY:new ItemStack(set[i]));
        }
    }

    static boolean hit(Player attacker,Entity target) {
        if (!(target instanceof Dummy bot) || dummy==null || bot!=dummy || attacker!=Minecraft.getInstance().player) return false;
        if (bot.cooldown>0 || !bot.isAlive()) return true;
        bot.cooldown=8;
        bot.healDelay=20*6;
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
        bot.setHealth(Math.max(options[1]?2:0,bot.getHealth()-4));
        attacker.resetAttackStrengthTicker();
        if (owner!=null) owner.playLocalSound(bot,SoundEvents.PLAYER_ATTACK_STRONG,SoundSource.PLAYERS,.65f,1f);
        return true;
    }

    static void remove() {
        if (dummy!=null && owner!=null && !dummy.isRemoved()) {
            owner.removeEntity(dummy.getId(),Entity.RemovalReason.DISCARDED);
        }
        dummy=fallen=null;
        owner=null;
        lastArmor=-1;
        gone=0;
        pendingMove=false;
    }

    static boolean setDistance(int next) {
        next=Math.clamp(next,1,8);
        if (distance==next) return false;
        distance=next;
        return true;
    }

    static int hitUi(double x,double y) {
        if (Math.abs(y-ARMOR_Y)<=34 && x>=32 && x<728)
            return ARMOR_ID+Menu.segmentAt(x,32,696,ARMOR.length);
        int opt=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (opt>=0) return OPT+opt;
        if (Math.abs(y-DIST_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        if (Math.abs(y-MOVE_Y)<=32 && x>=TrackerDialog.EDIT_X && x<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W) return MOVE;
        return -1;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setDistance(1+(int)Math.round(t*7));
    }

    static boolean adjust(int delta) { return setDistance(distance+delta); }

    static void reset() {
        armorMode=2;
        options[0]=true; options[1]=true; options[2]=true;
        distance=3;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("fakePlayer","false"));
        armorMode=read(p,"fakePlayer.armor",2,0,ARMOR.length-1);
        for (int i=0;i<OPTIONS.length;i++)
            options[i]=Boolean.parseBoolean(p.getProperty("fakePlayer.opt"+i,"true"));
        distance=read(p,"fakePlayer.distance",3,1,8);
    }

    static void save(Properties p) {
        p.setProperty("fakePlayer",Boolean.toString(enabled));
        p.setProperty("fakePlayer.armor",Integer.toString(armorMode));
        for (int i=0;i<OPTIONS.length;i++) p.setProperty("fakePlayer.opt"+i,Boolean.toString(options[i]));
        p.setProperty("fakePlayer.distance",Integer.toString(distance));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
