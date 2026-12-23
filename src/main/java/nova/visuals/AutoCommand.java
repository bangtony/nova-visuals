package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Sends one command again and again. */
final class AutoCommand extends Panel {
    private final Slider every=add(Helper.time("every","Interval",5,600,60,5));
    private final Text command=add(new Text("text","Command",MenuIcon.COMMAND,"","/command or a message",256));
    private final Helper.Pause pause=new Helper.Pause();

    AutoCommand() {
        super("auto_command","Auto Command",MenuIcon.COMMAND,
                "Repeat your own command or message by a timer.",
                "timer repeat interval chat автокоманда команда таймер повтор інтервал интервал чат");
    }
    @Override void switched() { pause.stop(); }
    @Override void changed() { pause.stop(); }
    @Override void closed() { pause.stop(); }
    @Override void tick(Minecraft game) {
        if (Helper.player(game)==null) return;
        if (!pause.running()) pause.begin(every.value);
        else if (pause.over()) {
            Helper.send(command.value);
            pause.begin(every.value);
        }
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        HelperStage.draw(g,opacity,style,new HelperStage.Trigger(MenuIcon.CLOCK,1,0,-1,
                left->Helper.time(Helper.seconds(left*every.value))),command.value,false);
    }
}
