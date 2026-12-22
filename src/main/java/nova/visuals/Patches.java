package nova.visuals;

/**
 * New places where the mod connects to the game. The mixins stay in the game until it closes, and a change to them needs
 * a restart. These methods come and go with an update of the running game, so everything new belongs here:
 *
 * <pre>
 * &#64;Patch(in="net.minecraft.client.gui.Hud",method="extractCrosshair")
 * static boolean crosshair(Hud hud,GuiGraphicsExtractor graphics) { return Sight.draw(graphics); }
 * </pre>
 *
 * A patch checks the switch of its feature first, like every other hook. See Patch for the arguments.
 */
final class Patches {
    private Patches() {}
}
