package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Sends the healing command when there is little health left. */
final class AutoHeal extends Panel {
    private final Slider level=add(new Slider("level","At health","%",10,95,40,5));
    private final Slider wait=add(Helper.time("pause","Pause",1,300,30,1));
    private final Text command=add(new Text("text","Command",MenuIcon.COMMAND,"/heal","/heal",256));
    private final Helper.Pause pause=new Helper.Pause();

    AutoHeal() {
        super("auto_heal","Auto Heal",MenuIcon.HEAL,
                "Send the healing command of the server when you have little health left.",
                "health heart hp heal лікування здоров'я хіл лечение здоровье хил");
    }
    @Override void closed() { pause.stop(); }
    @Override void tick(Minecraft game) {
        var player=Helper.player(game);
        if (player==null || !pause.over() || player.getHealth()*100>level.value*player.getMaxHealth()) return;
        if (Helper.send(command.value)) pause.begin(wait.value);
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        HelperStage.draw(g,opacity,style,new HelperStage.Trigger(MenuIcon.HEART,1,level.value*.01f,level.value*.01f,
                left->Math.round(left*100)+"%"),command.value,false);
    }
}
