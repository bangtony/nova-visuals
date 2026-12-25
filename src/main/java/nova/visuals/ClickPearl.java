package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;

/** Throws an Ender Pearl on a hotkey, optionally swapping back to the previous slot on the next tick. */
final class ClickPearl extends Panel {
    private static final int SWITCH_BACK=0,OFFHAND=1,NOTIFY=2;

    final Key key=add(new Key("key","Throw key",0));
    final Options options=add(new Options("options",names("Switch back","Off hand","Notify"),
            icons(MenuIcon.SWAP,MenuIcon.HANDS,MenuIcon.BELL),true,true,true));

    private int restoreSlot=-1;
    private int restoreTicks;

    ClickPearl() {
        super("click_pearl","Click Pearl",MenuIcon.PEARL,
                "Throw an ender pearl from your hotbar or off hand with a single key and switch right back.",
                "clickpearl pearl throw ender hotkey keybind жемчуг перл бросок кликперл");
    }

    @Override void switched() { closed(); }
    @Override void closed() {
        restoreSlot=-1;
        restoreTicks=0;
    }

    @Override void tick(Minecraft game) {
        if (restoreSlot<0) return;
        if (--restoreTicks>0) return;
        var player=game.player;
        if (player!=null && restoreSlot>=0 && restoreSlot<9) {
            player.getInventory().setSelectedSlot(restoreSlot);
        }
        restoreSlot=-1;
    }

    @Override void pressed(Key pressed) {
        var game=Minecraft.getInstance();
        var player=Helper.player(game);
        if (player==null || game.gameMode==null) return;
        if (player.getCooldowns().isOnCooldown(Items.ENDER_PEARL.getDefaultInstance())) {
            if (options.on(NOTIFY)) NotificationsHud.info(title,"Cooldown");
            return;
        }
        if (options.on(OFFHAND) && player.getOffhandItem().is(Items.ENDER_PEARL)) {
            game.gameMode.useItem(player,InteractionHand.OFF_HAND);
            if (options.on(NOTIFY)) NotificationsHud.info(title,"Thrown");
            return;
        }
        var inv=player.getInventory();
        int found=-1;
        for (int i=0;i<9;i++) {
            if (inv.getItem(i).is(Items.ENDER_PEARL)) {
                found=i;
                break;
            }
        }
        if (found<0) {
            if (options.on(NOTIFY)) NotificationsHud.info(title,"No pearls");
            return;
        }
        int prev=inv.getSelectedSlot();
        if (found!=prev) inv.setSelectedSlot(found);
        game.gameMode.useItem(player,InteractionHand.MAIN_HAND);
        if (options.on(SWITCH_BACK) && found!=prev) {
            restoreSlot=prev;
            restoreTicks=1;
        }
        if (options.on(NOTIFY)) NotificationsHud.info(title,"Thrown");
    }
}
