package nova.visuals;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

/** Sends the command of the buyer. When the buyer opens a window, the chosen items are put into it. */
final class AutoSell extends Panel {
    private static final int FULL=0,MOST=12;
    /** The seconds in which the window of the buyer may open. */
    private static final double ANSWER=5;
    private final Choice when=add(new Choice("when",names("Full inventory","Timer"),icons(MenuIcon.INVENTORY,MenuIcon.CLOCK),FULL));
    private final Slider wait=add(Helper.time("pause","Pause",5,600,60,5));
    private final Text command=add(new Text("text","Command",MenuIcon.COMMAND,"/sell all","/sell all",256));
    private final Action take=add(new Action("Items to sell",MenuIcon.COIN,MenuIcon.INVENTORY,()->"Add held item",this::take));
    private final Action empty=add(new Action("Chosen items",MenuIcon.ERASER,MenuIcon.CROSS,()->"Clear",this::forget));
    private final LinkedHashSet<Identifier> chosen=new LinkedHashSet<>();
    private final Helper.Pause pause=new Helper.Pause(),answer=new Helper.Pause();
    private final ArrayList<ItemStack> samples=new ArrayList<>();
    private final HudItems items=new HudItems(MOST);
    /** The slots of the open window that were tried already. */
    private final BitSet tried=new BitSet();
    private int ticks,window=-1;

    AutoSell() {
        super("auto_sell","Auto Sell",MenuIcon.COIN,
                "Send the command of the buyer when your inventory is full or by a timer, and put the chosen items into its window.",
                "sell buyer money shop продаж скупник гроші магазин продажа скупщик деньги баер байер");
    }
    private void take() {
        var player=Minecraft.getInstance().player;
        if (player==null || player.getMainHandItem().isEmpty() || chosen.size()>=MOST) return;
        chosen.add(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
        samples.clear();
    }
    private void forget() {
        chosen.clear();
        samples.clear();
        items.clear();
    }
    @Override void restored() { forget(); }
    @Override void switched() { closed(); }
    @Override void closed() {
        pause.stop();
        answer.stop();
        window=-1;
        items.clear();
    }

    @Override void tick(Minecraft game) {
        var player=Helper.player(game);
        if (player==null) return;
        ticks++;
        if (answer.running() && !answer.over() && game.gui.screen() instanceof AbstractContainerScreen<?> screen && screen.getMenu()!=player.inventoryMenu) {
            put(game,screen);
            return;
        }
        window=-1;
        if (ticks%10!=0 || game.gui.screen()!=null) return;
        if (when.value!=FULL && !pause.running()) pause.begin(wait.value);
        if (!pause.over() || when.value==FULL && player.getInventory().getFreeSlot()>=0) return;
        if (Helper.send(command.value)) answer.begin(ANSWER);
        pause.begin(wait.value);
    }
    /** One stack at a time with a short rest. Then the window closes. */
    private void put(Minecraft game,AbstractContainerScreen<?> screen) {
        if (chosen.isEmpty()) return;
        var menu=screen.getMenu();
        if (window!=menu.containerId) {
            window=menu.containerId;
            tried.clear();
            ticks=1;
        }
        if (ticks%4!=0) return;
        for (var slot:menu.slots) {
            if (slot.container!=game.player.getInventory() || !slot.hasItem() || tried.get(slot.index)) continue;
            var stack=slot.getItem();
            // Named and enchanted things are never sold by accident.
            if (stack.has(DataComponents.CUSTOM_NAME) || stack.isEnchanted() || !chosen.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) continue;
            tried.set(slot.index);
            answer.begin(ANSWER);
            game.gameMode.handleContainerInput(menu.containerId,slot.index,0,ContainerInput.QUICK_MOVE,game.player);
            return;
        }
        answer.stop();
        game.player.closeContainer();
    }

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (samples.size()!=chosen.size()) {
            samples.clear();
            items.clear();
            for (var name:chosen) samples.add(new ItemStack(BuiltInRegistries.ITEM.getValue(name)));
        }
        var trigger=when.value!=FULL?new HelperStage.Trigger(MenuIcon.CLOCK,1,0,-1,left->Helper.time(Helper.seconds(left*wait.value)))
                :new HelperStage.Trigger(MenuIcon.INVENTORY,.35f,1,-1,full->Math.round(full*36)+"/36");
        HelperStage.draw(g,opacity,style,trigger,command.value,false,samples.isEmpty()?0:19);
        if (samples.isEmpty()) return;
        float zoom=1.7f,step=36,x=TrackerDialog.W*.5f-(samples.size()-1)*step*.5f,y=Menu.STAGE_Y+STAGE_H-24;
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        for (int i=0;i<samples.size();i++)
            gui.addItem(new GuiItemRenderState(new Matrix3x2f(g.pose()).translate(x+i*step,y).scale(zoom).translate(-8,-8),
                    items.get(i,samples.get(i),null,(int)Math.round(255*opacity)),0,0,null));
    }
    @Override void previewClosed() { items.clear(); }
    @Override void loaded(Properties p) {
        forget();
        for (var name:p.getProperty(id+".items","").split(",")) {
            var item=Identifier.tryParse(name);
            if (!name.isEmpty() && item!=null && chosen.size()<MOST) chosen.add(item);
        }
    }
    @Override void saved(Properties p) { p.setProperty(id+".items",String.join(",",chosen.stream().map(Identifier::toString).toList())); }
}
