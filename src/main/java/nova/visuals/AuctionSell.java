package nova.visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Looks up what others ask for an item and puts it on the auction for a fitting price. It begins with a key and never by itself. */
final class AuctionSell extends Panel {
    private static final int HELD=0,SAME=1,HOTBAR=2;
    private static final int OWN=3;
    private static final int SUGGEST=0,EACH=1;
    /** Seconds: for the window with the prices, for prices in it, and for the server to take the item. */
    private static final double WINDOW=6,PRICES=3,TAKEN=4;

    private final Choice what=add(new Choice("what",names("Held stack","All of it","Hotbar","Whole bag"),
            icons(MenuIcon.HANDS,MenuIcon.COPY,MenuIcon.HOTBAR,MenuIcon.INVENTORY),HELD));
    private final Choice mode=add(new Choice("mode",names("Popular","Average","Lowest","My price"),
            icons(MenuIcon.PLAYERS,MenuIcon.GAUGE,MenuIcon.DROP,MenuIcon.PRICE_TAG),Auction.POPULAR));
    private final Options how=add(new Options("how",names("Only suggest","My price per piece"),icons(MenuIcon.CHAT,MenuIcon.COIN),false,false));
    private final Slider change=add(only(()->mode.value!=OWN,new Slider("change","Price change","%",-50,50,0,1) {
        @Override String display() { return (value>0?"+":"")+value+"%"; }
    }));
    private final Text own=add(only(()->mode.value==OWN,new Text("own","My price",MenuIcon.COIN,"1000","1000",12)));
    private final Text search=add(only(()->mode.value!=OWN,new Text("search","Search",MenuIcon.SEARCH,"/ah search {item}","/ah search {item}",100)));
    private final Text sell=add(new Text("sell","Sell",MenuIcon.AUCTION,"/ah sell {price}","/ah sell {price}",100));
    private final Key key=add(new Key("key","Sell by a key",0));

    AuctionSell() {
        super("auction_sell","Auction Seller",MenuIcon.PRICE_TAG,
                "Put items on the auction with one key. It looks up what others ask and takes the popular, average or lowest price.",
                "auction sell autosell ah price market auto продать продажа аукцион аукціон продаж цена ціна авто выставить виставити лот");
    }

    // ---- The work ----
    private enum Step { NEXT,WINDOW,PRICES,CLOSED,TAKEN }
    private Step step;
    private final Helper.Pause pause=new Helper.Pause(),rest=new Helper.Pause();
    private final ArrayDeque<Integer> places=new ArrayDeque<>();
    /** The price of one piece of what was already looked up in this run. */
    private final HashMap<String,Double> known=new HashMap<>();
    private ItemStack held=ItemStack.EMPTY;
    private int count,sold;
    private long price;

    @Override void switched() { closed(); }
    @Override void closed() {
        stop();
        samples.clear();
    }
    private void stop() {
        step=null;
        places.clear();
        known.clear();
        held=ItemStack.EMPTY;
        pause.stop();
        rest.stop();
        sold=0;
    }
    private void end(String words) {
        stop();
        Helper.tell(title,words);
    }
    @Override void pressed(Key pressed) {
        var player=Helper.player(Minecraft.getInstance());
        if (player==null) return;
        if (step!=null) {
            end("Stopped");
            return;
        }
        stop();
        var bag=player.getInventory();
        int hand=bag.getSelectedSlot();
        var now=player.getMainHandItem();
        if (what.value<=SAME) {
            if (now.isEmpty()) {
                end("Take an item in your hand");
                return;
            }
            places.add(hand);
        }
        if (what.value!=HELD) for (int i=0;i<(what.value==HOTBAR?Inventory.getSelectionSize():Inventory.INVENTORY_SIZE);i++) {
            var stack=bag.getItem(i);
            if (stack.isEmpty() || i==hand && what.value==SAME) continue;
            if (what.value==SAME?ItemStack.isSameItemSameComponents(stack,now):plain(stack)) places.add(i);
        }
        if (places.isEmpty()) end("Nothing to sell");
        else step=Step.NEXT;
    }
    /** Gear, named things and boxes with something inside are never sold by accident. */
    private static boolean plain(ItemStack stack) {
        return !stack.has(DataComponents.CUSTOM_NAME) && !stack.isEnchanted() && !stack.isDamageableItem()
                && !stack.has(DataComponents.CONTAINER) && !stack.has(DataComponents.BUNDLE_CONTENTS) && !stack.has(DataComponents.WRITTEN_BOOK_CONTENT);
    }

    @Override void tick(Minecraft game) {
        if (step==null) return;
        var player=Helper.player(game);
        if (player==null) {
            stop();
            return;
        }
        if (rest.running() && !rest.over()) return;
        var screen=game.gui.screen();
        var opened=screen instanceof AbstractContainerScreen<?> one && one.getMenu()!=player.inventoryMenu?one:null;
        switch (step) {
            case NEXT -> {
                if (screen!=null) return;
                if (places.isEmpty()) {
                    end(Lang.count(sold,"1 lot is on the auction","{0} lots are on the auction"));
                    return;
                }
                int place=places.poll();
                hold(game,player,place);
                held=player.getMainHandItem().copy();
                count=held.getCount();
                if (held.isEmpty()) return;
                if (mode.value==OWN) {
                    double mine=AuctionFilter.limit(own.value);
                    if (mine<=0) {
                        end("Write your price first");
                        return;
                    }
                    price=Math.round(mine*(how.on(EACH)?count:1));
                    step=Step.CLOSED;
                    rest.begin(.25);
                } else if (known.containsKey(name(held))) ask(known.get(name(held)));
                else if (Helper.send(Auction.search(search.value,held))) {
                    step=Step.WINDOW;
                    pause.begin(WINDOW);
                } else end("Write the search command first");
            }
            case WINDOW -> {
                if (opened!=null) {
                    step=Step.PRICES;
                    pause.begin(PRICES);
                } else if (pause.over()) end("The auction did not open");
            }
            case PRICES -> {
                if (opened==null) {
                    // The player has closed it.
                    end("Stopped");
                    return;
                }
                var lots=Auction.lots(opened);
                boolean late=pause.over();
                if (!late && (lots.isEmpty() || Auction.calm()<.3)) return;
                double one=Auction.choose(lots.stream().filter(lot->alike(lot.stack(),held)).mapToDouble(Auction.Lot::unit).toArray(),mode.value);
                player.closeContainer();
                if (one<=0) {
                    end(Lang.with("No price for {0}",held.getHoverName().getString()));
                    return;
                }
                known.put(name(held),one);
                ask(one);
            }
            case CLOSED -> {
                if (screen!=null) return;
                // Somebody may have taken another item in the meantime.
                if (!ItemStack.isSameItemSameComponents(player.getMainHandItem(),held) || player.getMainHandItem().getCount()!=count) {
                    end("The item in your hand has changed");
                    return;
                }
                String line=sell.value.replace("{price}",Long.toString(price)).replace("{count}",Integer.toString(count));
                if (how.on(SUGGEST)) {
                    stop();
                    game.gui.setScreen(new ChatScreen(line,false));
                    return;
                }
                if (!sell.value.contains("{price}") || !Helper.send(line)) {
                    end("The command needs {price}");
                    return;
                }
                step=Step.TAKEN;
                pause.begin(TAKEN);
            }
            case TAKEN -> {
                // The server may ask once more in a window.
                if (screen!=null) {
                    pause.begin(TAKEN);
                    return;
                }
                var now=player.getMainHandItem();
                if (now.isEmpty() || !ItemStack.isSameItemSameComponents(now,held) || now.getCount()<count) {
                    sold++;
                    Helper.tell(title,Lang.with("{0} for {1}",Auction.text(price),held.getHoverName().getString()));
                    step=Step.NEXT;
                    rest.begin(.8);
                } else if (pause.over()) end("The server did not take it");
            }
        }
    }
    private void ask(double one) {
        price=price(one,count);
        step=Step.CLOSED;
        rest.begin(.35);
    }
    private long price(double one,int count) { return Math.max(1,Math.round(one*count*(1+change.value/100.))); }
    private static void hold(Minecraft game,LocalPlayer player,int place) {
        var bag=player.getInventory();
        if (place<Inventory.getSelectionSize()) bag.setSelectedSlot(place);
        else game.gameMode.handleContainerInput(player.inventoryMenu.containerId,place,bag.getSelectedSlot(),ContainerInput.SWAP,player);
    }
    private static String name(ItemStack stack) { return stack.getItem()+"|"+stack.getHoverName().getString()+"|"+stack.get(DataComponents.POTION_CONTENTS); }
    /** The lines below an item are those of the auction, so only what makes it the same thing counts. */
    private static boolean alike(ItemStack lot,ItemStack own) {
        return lot.is(own.getItem()) && java.util.Objects.equals(lot.get(DataComponents.POTION_CONTENTS),own.get(DataComponents.POTION_CONTENTS))
                && java.util.Objects.equals(lot.get(DataComponents.ENCHANTMENTS),own.get(DataComponents.ENCHANTMENTS))
                && java.util.Objects.equals(lot.get(DataComponents.STORED_ENCHANTMENTS),own.get(DataComponents.STORED_ENCHANTMENTS));
    }

    // ---- The window ----
    private static final int[] COUNT={16,64,8,32,64,48};
    private static final double[] UNIT={42,40,55,40.5,48,31};
    private final HudItems samples=new HudItems(1);
    private ItemStack sample;
    private final Quads pen=new Quads();
    /** The offers of others, those that count for the chosen price are bright, and then the command. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!HudText.ready()) return;
        if (sample==null) sample=new ItemStack(Items.GOLDEN_CARROT);
        boolean mine=mode.value==OWN;
        double limit=AuctionFilter.limit(own.value),one=mine?0:Auction.choose(UNIT,mode.value);
        long price=mine?Math.round(limit*(how.on(EACH)?64:1)):price(one,64);
        HelperStage.draw(g,opacity,style,HelperStage.Trigger.key(key.code==0?"Key":key.name(true)),sell.value.replace("{price}",Long.toString(price)).replace("{count}","64"),false,22);
        // The stage is dark in both themes.
        int accent=Wings.mix(style.visibleAccent()&0xffffff,0xffffff,.2),dim=0xffffff;
        float step=106,cy=Menu.STAGE_Y+STAGE_H-25,left=TrackerDialog.W*.5f-step*(UNIT.length-1)*.5f;
        pen.clear();
        for (int i=0;i<UNIT.length;i++) {
            boolean counts=!mine && (mode.value==Auction.AVERAGE || Math.abs(UNIT[i]-one)<=one*.03);
            String text=Auction.text(Math.round(UNIT[i]*COUNT[i]));
            float x=left+i*step,wide=HudText.width(text,15);
            HudText.put(pen,text,x+18-wide*.5f+4,cy,15,Quads.fade(counts?accent:dim,counts?1:.58));
            if (counts) HudText.bar(pen,x+22-wide*.5f,x+22+wide*.5f,cy+13,2.4f,Quads.fade(accent,.8));
            Slots.item(g,samples,0,sample,x+18-wide*.5f-23,cy-11,1.35f,opacity*(counts?1:.55));
        }
        HudText.draw(g,pen.shape(),32,Menu.STAGE_Y,MiniWorld.W,STAGE_H,opacity);
    }
    @Override void previewClosed() { samples.clear(); }
}
