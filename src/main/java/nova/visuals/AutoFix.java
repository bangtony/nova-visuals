package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Sends the repair command when an item is almost broken, or by a timer. */
final class AutoFix extends Panel {
    private static final int WORN=0;
    private final Choice when=add(new Choice("when",names("Worn items","Timer"),icons(MenuIcon.HAMMER,MenuIcon.CLOCK),WORN));
    private final Slider level=add(only(()->when.value==WORN,new Slider("level","Durability left","%",5,90,20,5)));
    private final Slider wait=add(Helper.time("pause","Pause",10,600,60,10));
    private final Text command=add(new Text("text","Command",MenuIcon.COMMAND,"/fix all","/fix all",256));
    private final Helper.Pause pause=new Helper.Pause();
    private int ticks;

    AutoFix() {
        super("auto_fix","Auto Fix",MenuIcon.HAMMER,
                "Send the repair command of the server when an item is almost broken, or by a timer.",
                "repair durability fix all armor починка ремонт полагодити міцність прочность броня фикс");
    }
    @Override void switched() { pause.stop(); }
    @Override void closed() { pause.stop(); }
    @Override void tick(Minecraft game) {
        var player=Helper.player(game);
        if (player==null || ++ticks%10!=0) return;
        if (when.value!=WORN && !pause.running()) pause.begin(wait.value);
        if (!pause.over()) return;
        if (when.value==WORN) {
            var bag=player.getInventory();
            boolean worn=false;
            for (int i=0;i<bag.getContainerSize() && !worn;i++) {
                var item=bag.getItem(i);
                worn=item.isDamaged() && (item.getMaxDamage()-item.getDamageValue())*100L<=(long)level.value*item.getMaxDamage();
            }
            if (!worn) return;
        }
        Helper.send(command.value);
        pause.begin(wait.value);
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        var trigger=when.value!=WORN?new HelperStage.Trigger(MenuIcon.CLOCK,1,0,-1,left->Helper.time(Helper.seconds(left*wait.value)))
                :new HelperStage.Trigger(MenuIcon.HAMMER,1,level.value*.01f,level.value*.01f,left->Math.round(left*100)+"%");
        HelperStage.draw(g,opacity,style,trigger,command.value,false);
    }
}
