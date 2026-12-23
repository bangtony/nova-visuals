package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Four commands or messages, each with its own key. */
final class KeyCommand extends Panel {
    private final Text[] lines={line(0,"/spawn"),line(1,"/home"),line(2,"/shop"),line(3,"A message")};
    private Text line(int i,String hint) { return add(new Text("text"+i,hint,"",256,new Key("key"+i,"",0))); }

    KeyCommand() {
        super("key_command","Key Command",MenuIcon.KEYBOARD,
                "Send your own commands and messages by keys.",
                "bind key command chat клавіша клавиша команда бинд бінд повідомлення сообщение макрос");
    }
    @Override void pressed(Key key) { for (var line:lines) if (line.hot==key) Helper.send(line.value); }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        // One after the other. While a line is being written, that one.
        var shown=focused;
        if (shown==null || !parts.contains(shown)) {
            int count=0;
            for (var line:lines) if (!line.value.isBlank()) count++;
            int skip=count==0?-1:HelperStage.round()%count;
            shown=lines[0];
            for (var line:lines) if (!line.value.isBlank() && skip--==0) shown=line;
        }
        HelperStage.draw(g,opacity,style,HelperStage.Trigger.key(shown.hot.name(false)),shown.value,false);
    }
}
