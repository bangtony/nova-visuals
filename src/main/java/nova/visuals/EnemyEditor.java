package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Full-screen position and size editor for rectangular widgets. */
final class EnemyEditor extends Screen {
    private final Screen parent;
    private final TrackerLayout layout;
    private final HudPiece piece;

    EnemyEditor(Screen parent,TrackerDialog.Widget widget) {
        super(Component.literal(TrackerLayout.title(widget)));
        layout=new TrackerLayout(false,widget);
        piece=HudPiece.of(widget);
        this.parent=parent;
    }

    HudPiece piece() { return piece; }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float delta) {
        if (minecraft.level==null) extractPanorama(g,delta);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        super.extractRenderState(g,mx,my,delta);
        g.fill(0,0,width,height,0x64000000);
        HudGuides.update(width,height);
        layout.draw(g,mx,my);
        HudGuides.draw(g,mx,my,piece);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (!HudGuides.click(e.x(),e.y()) && !layout.click(e) && layout.footer(e.x(),e.y())) {
            if (layout.resetButton(e.x())) layout.reset();
            else onClose();
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) { return layout.drag(e); }
    @Override public boolean mouseReleased(MouseButtonEvent e) { return layout.release(e); }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        return layout.scroll(x,y,vertical);
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key()==InputConstants.KEY_R) {
            layout.reset();
            return true;
        }
        if (key.key()==InputConstants.KEY_ESCAPE || key.key()==InputConstants.KEY_RETURN) {
            onClose();
            return true;
        }
        return super.keyPressed(key);
    }
    @Override public void removed() {
        layout.finish();
        HudGuides.release();
        NotificationsHud.releasePreview();
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
