package nova.visuals;

import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

/** Each free effect keeps its own drag state even when the active list changes. */
public final class PotionLayout {
    private final ArrayList<ArmorLayout> frames=new ArrayList<>();
    private ArmorLayout grabbed;

    public void draw(GuiGraphicsExtractor g,int mx,int my) {
        var panels=PotionHud.panels();
        for (int i=frames.size()-1;i>=0;i--) {
            var frame=frames.get(i);
            if (!panels.contains(frame.potions)) {
                frame.finish();
                if (frame==grabbed) grabbed=null;
                frames.remove(i);
            }
        }
        for (int i=0;i<panels.size();i++) {
            var panel=panels.get(i);
            if (i>=frames.size() || frames.get(i).potions!=panel) {
                int j=i;
                while (j<frames.size() && frames.get(j).potions!=panel) j++;
                frames.add(i,j==frames.size()?new ArmorLayout(panel):frames.remove(j));
            }
            frames.get(i).draw(g,mx,my);
        }
    }
    public boolean click(MouseButtonEvent e) {
        for (int i=frames.size()-1;i>=0;i--) {
            if (frames.get(i).click(e)) { grabbed=frames.get(i); return true; }
        }
        return false;
    }
    public boolean drag(MouseButtonEvent e) { return grabbed!=null && grabbed.drag(e); }
    public boolean release(MouseButtonEvent e) {
        if (grabbed==null || !grabbed.release(e)) return false;
        grabbed=null;
        return true;
    }
    public boolean scroll(double x,double y,double dy) {
        for (int i=frames.size()-1;i>=0;i--) if (frames.get(i).scroll(x,y,dy)) return true;
        return false;
    }
    public void finish() {
        for (var frame:frames) frame.finish();
        frames.clear();
        grabbed=null;
    }
}
