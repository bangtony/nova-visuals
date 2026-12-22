package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/**
 * Keeps the player moving while the menu is open. The game lets go of every key when a screen opens,
 * so the keys for walking, jumping, sneaking and sprinting are read from the keyboard on each tick.
 * While the player types, the letters belong to the text.
 */
final class MenuWalk {
    private static final int UP=0,WALKS=1,TYPED=2;
    private static final int SNEAK=5,SPRINT=6;

    private final KeyMapping[] keys;
    // -1 for a mouse button: clicks belong to the menu.
    private final int[] codes;
    // A key pressed while typing does not move the player until it is pressed again.
    private final int[] states;
    private boolean started;
    private int repeated=-1;

    MenuWalk(Minecraft game) {
        var options=game.options;
        keys=new KeyMapping[]{options.keyUp,options.keyDown,options.keyLeft,options.keyRight,options.keyJump,options.keyShift,options.keySprint};
        codes=new int[keys.length];
        states=new int[keys.length];
        for(int i=0;i<keys.length;i++) {
            var key=InputConstants.getKey(keys[i].saveString());
            codes[i]=keys[i].isUnbound() || key.getType()!=InputConstants.Type.KEYBOARD?-1:key.getValue();
        }
    }

    private static boolean moves(Minecraft game) { return game.player!=null && game.level!=null && !game.isPaused(); }

    /** Before the player moves in this tick. */
    void tick(Minecraft game,boolean typing) {
        if(!moves(game)) return;
        boolean first=!started;
        if(first) {
            started=true;
            // Sneaking or sprinting that was switched on stays on.
            KeyMapping.restoreToggleStatesOnScreenClosed();
        }
        boolean active=game.isWindowActive();
        for(int i=0;i<keys.length;i++) {
            if(codes[i]<0) continue;
            boolean down=active && InputConstants.isKeyDown(codes[i]);
            boolean pressed=down && states[i]==UP;
            if(!down) states[i]=UP;
            else if(pressed) states[i]=typing?TYPED:WALKS;
            boolean toggle=i==SNEAK && game.options.toggleCrouch().get() || i==SPRINT && game.options.toggleSprint().get();
            if(!toggle) keys[i].setDown(states[i]==WALKS && !typing);
            else if(pressed && !typing && !first) keys[i].setDown(true);
        }
    }

    /** Every event of the keyboard, before the menu sees it. */
    void event(int action,KeyEvent event) {
        repeated=action==InputConstants.REPEAT?event.key():-1;
        // A key can be released and pressed again between two ticks.
        if(action==InputConstants.RELEASE)
            for(int i=0;i<codes.length;i++) if(codes[i]==event.key()) states[i]=UP;
    }

    /** Whether the key moves the player, so that the menu must not use it for itself. */
    boolean takes(Minecraft game,KeyEvent event) {
        if(!moves(game)) return false;
        for(var key:keys) if(key.matches(event)) return true;
        return false;
    }

    /** Whether the letter comes from a key that the player still holds from walking. */
    boolean held() {
        if(repeated<0) return false;
        for(int i=0;i<codes.length;i++) if(codes[i]==repeated && states[i]==WALKS) return true;
        return false;
    }
}
