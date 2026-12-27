package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Full-screen position and size editor for rectangular widgets. */
final class EnemyEditor extends Screen {
    /** How dark the world is behind the editor. */
    static final int SHADE=100;
    private final Screen parent;
    private final TrackerLayout layout;
    private final HudPiece piece;
    /** For the card that stands beside the target. */
    private final TargetEditor target;

    EnemyEditor(Screen parent,TrackerDialog.Widget widget) {
        super(Component.literal(Lang.of(TrackerLayout.title(widget))));
        layout=new TrackerLayout(false,widget);
        piece=HudPiece.of(widget);
        target=widget==TrackerDialog.Widget.ENEMY && TargetCard.anchored?new TargetEditor(layout):null;
        this.parent=parent;
    }

    HudPiece piece() { return piece; }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float delta) {
        if (minecraft.level==null) extractPanorama(g,delta);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        super.extractRenderState(g,mx,my,delta);
        g.fill(0,0,width,height,SHADE<<24);
        if (target!=null) { target.draw(g,mx,my); return; }
        HudGuides.update(width,height);
        layout.draw(g,mx,my);
        HudGuides.draw(g,mx,my,piece);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (!(target!=null?target.click(e):HudGuides.click(e.x(),e.y()) || layout.click(e)) && layout.footer(e.x(),e.y())) {
            if (layout.resetButton(e.x())) reset();
            else onClose();
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) { return target!=null?target.drag(e):layout.drag(e); }
    @Override public boolean mouseReleased(MouseButtonEvent e) { return target!=null?target.release(e):layout.release(e); }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        return target!=null?target.scroll(vertical):layout.scroll(x,y,vertical);
    }

    private void reset() {
        if (target!=null) target.reset();
        else layout.reset();
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key()==InputConstants.KEY_R) {
            reset();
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
        if (target!=null) target.finish();
        EnemyHud.endPreview();
        Panels.ENEMY.sync();
        HudGuides.release();
        NotificationsHud.releasePreview();
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
