package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

/** The HUD widgets that can be moved and resized while one chat screen is open. */
final class ChatLayouts {
    final Screen chat;
    private final TrackerLayout watermark=TrackerLayout.watermark(),map=TrackerLayout.minimap(),inventory=new TrackerLayout(true,true),enemy=new TrackerLayout(true);
    private final PotionLayout potions=new PotionLayout();
    private final ArmorLayout armor=new ArmorLayout();

    ChatLayouts(Screen chat) { this.chat=chat; }

    void draw(GuiGraphicsExtractor g,int x,int y) {
        enemy.draw(g,x,y);
        inventory.draw(g,x,y);
        armor.draw(g,x,y);
        potions.draw(g,x,y);
        map.draw(g,x,y);
        watermark.draw(g,x,y);
    }
    boolean click(MouseButtonEvent e) {
        return watermark.click(e) || map.click(e) || potions.click(e) || armor.click(e) || inventory.click(e) || enemy.click(e);
    }
    boolean drag(MouseButtonEvent e) {
        return watermark.drag(e) || map.drag(e) || potions.drag(e) || armor.drag(e) || inventory.drag(e) || enemy.drag(e);
    }
    boolean release(MouseButtonEvent e) {
        return watermark.release(e) || map.release(e) || potions.release(e) || armor.release(e) || inventory.release(e) || enemy.release(e);
    }
    boolean scroll(double x,double y,double amount) {
        return watermark.scroll(x,y,amount) || map.scroll(x,y,amount) || potions.scroll(x,y,amount) || armor.scroll(x,y,amount)
                || inventory.scroll(x,y,amount) || enemy.scroll(x,y,amount);
    }
    void finish() {
        watermark.finish();
        map.finish();
        potions.finish();
        armor.finish();
        inventory.finish();
        enemy.finish();
    }
}
