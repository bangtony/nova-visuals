package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

/** Tells the own coordinates by a key. */
final class CoordDropper extends Panel {
    private static final int CHAT=0;
    private final Choice where=add(new Choice("where",names("To the chat","Copy"),icons(MenuIcon.CHAT,MenuIcon.COPY),CHAT));
    private final Text text=add(new Text("text","Message",MenuIcon.PIN,"{x} {y} {z}","{x} {y} {z}",200));
    private final Key key=add(new Key("key","Key",InputConstants.KEY_H));

    CoordDropper() {
        super("coord_dropper","Coord Dropper",MenuIcon.PIN,
                "Send or copy your coordinates by a key.",
                "coordinates xyz position share координати координаты позиція позиция скинути скинуть корды");
    }
    private String line() {
        var player=Minecraft.getInstance().player;
        var at=player==null?BlockPos.ZERO:player.blockPosition();
        return text.value.replace("{x}",Integer.toString(at.getX())).replace("{y}",Integer.toString(at.getY())).replace("{z}",Integer.toString(at.getZ()));
    }
    @Override void pressed(Key pressed) {
        if (where.value==CHAT) Helper.send(line());
        else {
            Minecraft.getInstance().keyboardHandler.setClipboard(line());
            NotificationsHud.info(title,"Copied");
        }
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        HelperStage.draw(g,opacity,style,HelperStage.Trigger.key(key.name(false)),line(),false);
    }
}
