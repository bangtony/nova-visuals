package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;

/** Holds the sprint key for the player. Everything else about running stays as in the game. */
final class AutoSprint extends Panel {
    static final int LAND=0,WATER=1,AIR=2;
    final Options where=add(new Options("where",names("On land","In water","In flight"),icons(MenuIcon.WALK,MenuIcon.BUCKET,MenuIcon.WINGS),true,true,true));

    AutoSprint() {
        super("auto_sprint","Auto Sprint",MenuIcon.SPEED,
                "Run without holding the sprint key.",
                "run sprint walk swim біг спринт бігти бег бежать");
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.RUN; }

    /** After the game has read the keys of this tick. */
    void press(KeyboardInput input) {
        var keys=input.keyPresses;
        var player=Minecraft.getInstance().player;
        if (player==null || keys.sprint() || !keys.forward() || keys.shift()) return;
        int place=player.isInWater()?WATER:player.getAbilities().flying?AIR:LAND;
        if (where.on(place)) input.keyPresses=new Input(true,keys.backward(),keys.left(),keys.right(),keys.jump(),false,true);
    }
}
