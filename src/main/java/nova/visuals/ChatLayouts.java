package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

/** The HUD widgets that can be moved and resized while one chat screen is open. */
final class ChatLayouts {
    final Screen chat;
    private final TrackerLayout cooldowns=TrackerLayout.cooldowns(),watermark=TrackerLayout.watermark(),media=TrackerLayout.media(),map=TrackerLayout.minimap(),inventory=new TrackerLayout(true,true),enemy=new TrackerLayout(true);
    private final PotionLayout potions=new PotionLayout();
    private final ArmorLayout armor=new ArmorLayout();

    ChatLayouts(Screen chat) { this.chat=chat; }

    void draw(GuiGraphicsExtractor g,int x,int y) {
        Panels.VIEW_MODEL.draw(g,x,y);
        HudGuides.update(g.guiWidth(),g.guiHeight());
        HudMerge.begin(g.guiWidth(),g.guiHeight());
        enemy.draw(g,x,y);
        inventory.draw(g,x,y);
        armor.draw(g,x,y);
        potions.draw(g,x,y);
        map.draw(g,x,y);
        watermark.draw(g,x,y);
        media.draw(g,x,y);
        cooldowns.draw(g,x,y);
        HudGuides.draw(g,x,y,null);
    }
    boolean click(MouseButtonEvent e) {
        if (Panels.CHAT_ENHANCER.effective() && Panels.CHAT_ENHANCER.copy(e)) return true;
        return e.button()==InputConstants.MOUSE_BUTTON_LEFT && (HudGuides.click(e.x(),e.y()) || MediaHud.press(e.x(),e.y())) || cooldowns.click(e) || media.click(e) || watermark.click(e) || map.click(e) || potions.click(e) || armor.click(e) || inventory.click(e) || enemy.click(e) || Panels.VIEW_MODEL.click(chat,e);
    }
    boolean drag(MouseButtonEvent e) {
        return Panels.VIEW_MODEL.drag(e) || MediaHud.drag(e.x()) || cooldowns.drag(e) || media.drag(e) || watermark.drag(e) || map.drag(e) || potions.drag(e) || armor.drag(e) || inventory.drag(e) || enemy.drag(e);
    }
    boolean release(MouseButtonEvent e) {
        return Panels.VIEW_MODEL.release(e) || MediaHud.release(e.x(),e.y()) || cooldowns.release(e) || media.release(e) || watermark.release(e) || map.release(e) || potions.release(e) || armor.release(e) || inventory.release(e) || enemy.release(e);
    }
    boolean scroll(double x,double y,double amount) {
        return cooldowns.scroll(x,y,amount) || media.scroll(x,y,amount) || watermark.scroll(x,y,amount) || map.scroll(x,y,amount) || potions.scroll(x,y,amount) || armor.scroll(x,y,amount)
                || inventory.scroll(x,y,amount) || enemy.scroll(x,y,amount) || Panels.VIEW_MODEL.scroll(x,y,amount);
    }
    void finish() {
        Panels.VIEW_MODEL.finish();
        HudGuides.release();
        MediaHud.finish();
        cooldowns.finish();
        media.finish();
        watermark.finish();
        map.finish();
        potions.finish();
        armor.finish();
        inventory.finish();
        enemy.finish();
    }
}
