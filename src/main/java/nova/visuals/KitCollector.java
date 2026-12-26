package nova.visuals;

import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

/** Remembers a filled bag. Later it shows what is missing, takes it out of chests and looks for the rest on the auction. */
final class KitCollector extends Panel {
    private static final int KITS=4,PLACES=41;
    private static final int GHOSTS=0,CHESTS=1,AUCTION=2,POTIONS=3;
    private final Choice kit=add(new Choice("kit",names("Kit 1","Kit 2","Kit 3","Kit 4"),icons(MenuIcon.KIT,MenuIcon.KIT,MenuIcon.KIT,MenuIcon.KIT),0));
    private final Options show=add(new Options("show",names("Missing items","Chest button","Search button","Same potions"),
            icons(MenuIcon.EYE,MenuIcon.CUBE,MenuIcon.SEARCH,MenuIcon.POTION),true,true,true,true));
    private final Slider pale=add(only(()->show.on(GHOSTS),new Slider("pale","Missing items","%",10,90,45,5)));
    private final Slider wear=add(new Slider("wear","Least durability","%",0,95,0,5));
    private final Text search=add(only(()->show.on(AUCTION),new Text("search","Search",MenuIcon.SEARCH,"/ah search {item}","/ah search {item}",100)));
    private final Action save=add(new Action("Fill the kit",MenuIcon.INVENTORY,MenuIcon.UPLOAD,()->"Save my bag",this::keep));
    private final Action empty=add(new Action("Empty the kit",MenuIcon.ERASER,MenuIcon.CROSS,()->pieces()==0?"Empty":"Clear",this::forget));

    /** The place in the bag: 0 to 8 the hotbar, to 35 the rest, then the armor and the second hand. */
    private record Piece(Identifier item,int count,String potion) {}
    private final Piece[][] kits=new Piece[KITS][PLACES];
    /** The pieces of one kit as stacks. Made when the game has all items. */
    private final ItemStack[] stacks=new ItemStack[PLACES];
    private int made=-1;

    KitCollector() {
        super("kit_collector","Kit Collector",MenuIcon.KIT,
                "Save a filled bag as a kit. Then see what is missing, take it out of chests with one click and find the rest on the auction.",
                "kit collector loadout inventory chest missing layout auction кит набор набір інвентар сундук скриня собрать зібрати раскладка розкладка недостающее");
    }

    // ---- The kits ----
    private void keep() {
        var player=Minecraft.getInstance().player;
        if (player==null) return;
        for (int i=0;i<PLACES;i++) {
            var stack=player.getInventory().getItem(i);
            kits[kit.value][i]=stack.isEmpty()?null:new Piece(BuiltInRegistries.ITEM.getKey(stack.getItem()),stack.getCount(),potion(stack));
        }
        renew();
    }
    private void forget() {
        kits[kit.value]=new Piece[PLACES];
        renew();
    }
    private void renew() {
        made=-1;
        items.clear();
        missing.clear();
        checked=0;
    }
    private int pieces() {
        int n=0;
        for (var piece:kits[kit.value]) if (piece!=null) n++;
        return n;
    }
    private static String potion(ItemStack stack) {
        var contents=stack.get(DataComponents.POTION_CONTENTS);
        return contents==null?"":contents.potion().flatMap(one->one.unwrapKey()).map(key->key.identifier().toString()).orElse("");
    }
    private ItemStack[] stacks() {
        if (made==kit.value) return stacks;
        made=kit.value;
        for (int i=0;i<PLACES;i++) {
            var piece=kits[made][i];
            stacks[i]=ItemStack.EMPTY;
            if (piece==null) continue;
            var item=BuiltInRegistries.ITEM.getOptional(piece.item).orElse(Items.AIR);
            var potion=Identifier.tryParse(piece.potion);
            var kind=piece.potion.isEmpty() || potion==null?null:BuiltInRegistries.POTION.get(potion).orElse(null);
            stacks[i]=kind==null?new ItemStack(item,piece.count):PotionContents.createItemStack(item,kind);
        }
        return stacks;
    }
    @Override void changed() { renew(); }
    @Override void restored() { renew(); }
    @Override void loaded(Properties p) {
        for (int k=0;k<KITS;k++) {
            kits[k]=new Piece[PLACES];
            for (var one:p.getProperty(id+".kit"+k,"").split(";")) {
                var parts=one.split("~",-1);
                if (parts.length!=4) continue;
                try {
                    int place=Integer.parseInt(parts[0]);
                    var item=Identifier.tryParse(parts[1]);
                    if (place>=0 && place<PLACES && item!=null) kits[k][place]=new Piece(item,Math.clamp(Integer.parseInt(parts[2]),1,99),parts[3]);
                } catch (NumberFormatException e) { /* A broken entry is left out. */ }
            }
        }
        renew();
    }
    @Override void saved(Properties p) {
        for (int k=0;k<KITS;k++) {
            var out=new StringBuilder();
            for (int i=0;i<PLACES;i++) {
                var piece=kits[k][i];
                if (piece!=null) out.append(out.isEmpty()?"":";").append(i).append('~').append(piece.item).append('~').append(piece.count).append('~').append(piece.potion);
            }
            p.setProperty(id+".kit"+k,out.toString());
        }
    }

    // ---- What is missing ----
    private boolean fits(ItemStack stack,ItemStack wanted) {
        return !stack.isEmpty() && stack.is(wanted.getItem())
                && (!show.on(POTIONS) || potion(stack).equals(potion(wanted)))
                && (!stack.isDamageableItem() || 100*(stack.getMaxDamage()-stack.getDamageValue())>=wear.value*stack.getMaxDamage());
    }
    /** One of each thing that is still needed, with the number that is needed. */
    private final ArrayList<ItemStack> missing=new ArrayList<>();
    private long checked;
    private void check(LocalPlayer player) {
        long now=System.nanoTime();
        if (checked!=0 && now-checked<150_000_000L) return;
        checked=now;
        missing.clear();
        var wanted=stacks();
        var bag=player.getInventory();
        for (int i=0;i<PLACES;i++) {
            if (wanted[i].isEmpty()) continue;
            boolean done=false;
            for (int k=0;k<i && !done;k++) done=!wanted[k].isEmpty() && fits(wanted[i],wanted[k]);
            if (done) continue;
            int need=0,have=0;
            for (int k=0;k<PLACES;k++) {
                if (!wanted[k].isEmpty() && (k==i || fits(wanted[k],wanted[i]))) need+=wanted[k].getCount();
                var stack=bag.getItem(k);
                if (fits(stack,wanted[i])) have+=stack.getCount();
            }
            if (have<need) missing.add(wanted[i].copyWithCount(need-have));
        }
    }

    // ---- The open window ----
    private final HudItems items=new HudItems(PLACES),next=new HudItems(1);
    private final Quads pen=new Quads();
    private final Slots.Button button=new Slots.Button();
    /** What the button does now. */
    private static final int NOTHING=0,TAKE=1,FIND=2;
    private int does;
    private String words="";
    private Object said;
    private record Said(int does,int count,ItemStack first) {}

    void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        var player=Minecraft.getInstance().player;
        if (player==null || !HudText.ready() || screen instanceof CreativeModeInventoryScreen) return;
        var wanted=stacks();
        check(player);
        if (show.on(GHOSTS)) ghosts(screen,g,wanted);
        boolean own=screen.getMenu()==player.inventoryMenu,shop=!own && !Auction.lots(screen).isEmpty();
        does=missing.isEmpty()?NOTHING:own || shop?show.on(AUCTION) && !search.value.isBlank()?FIND:NOTHING:show.on(CHESTS) && source(screen)!=null?TAKE:NOTHING;
        if (working!=null) does=TAKE;
        if (does!=NOTHING) {
            var now=new Said(does,missing.size(),does==FIND?missing.getFirst():null);
            if (!now.equals(said)) {
                said=now;
                words=does==TAKE?"Take the kit":"Find "+name(missing.getFirst())+(missing.size()>1?" +"+(missing.size()-1):"");
            }
        }
        int left=Slots.left(screen),top=Slots.top(screen);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(-left,-top);
        float s=Slots.Button.scale(g);
        button.draw(g,does==FIND?MenuIcon.SEARCH:MenuIcon.KIT,words,left+Slots.width(screen)*.5f,Math.max(2,top-HudTag.H*s-5),does!=NOTHING,working==null,Slots.mouseX(),Slots.mouseY());
        pose.popMatrix();
    }
    private static String name(ItemStack stack) {
        String name=stack.getHoverName().getString();
        if (name.length()>24) name=name.substring(0,23).stripTrailing()+"..";
        return stack.getCount()>1?name+" x"+stack.getCount():name;
    }
    private void ghosts(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g,ItemStack[] wanted) {
        double opacity=pale.value/100.;
        var slots=screen.getMenu().slots;
        pen.clear();
        boolean any=false;
        for (int i=0;i<slots.size();i++) {
            var slot=slots.get(i);
            int place=slot.getContainerSlot();
            if (!slot.isActive() || !Slots.own(slot) || place<0 || place>=PLACES || wanted[place].isEmpty()) continue;
            var stack=slot.getItem();
            if (stack.isEmpty()) {
                Slots.item(g,items,place,wanted[place],slot.x,slot.y,1,opacity);
            } else if (stack.getCount()<wanted[place].getCount() && fits(stack,wanted[place])) {
                String n="+"+(wanted[place].getCount()-stack.getCount());
                HudText.bar(pen,slot.x-1,slot.x+2.6f+HudText.width(n,7),slot.y+3.2f,7.4f,Quads.fade(0x08080c,.72));
                HudText.put(pen,n,slot.x+.8f,slot.y+3.3f,7,Quads.fade(Wings.mix(HudSettings.style().visibleAccent()&0xffffff,0xffffff,.4),1));
                any=true;
            }
        }
        g.nextStratum();
        if (InventoryHud.numbers()) for (int i=0;i<slots.size();i++) {
            var slot=slots.get(i);
            int place=slot.getContainerSlot();
            if (slot.isActive() && Slots.own(slot) && place>=0 && place<PLACES && !slot.hasItem())
                Slots.count(g,slot.x,slot.y,wanted[place].getCount(),Math.min(1,opacity+.25));
        }
        if (!any) return;
        HudText.draw(g,pen.shape(),-4,-4,screen.width+8,screen.height+8,1);
    }
    boolean clicked(AbstractContainerScreen<?> screen,double x,double y) {
        if (does==NOTHING || working!=null || !button.inside(x,y)) return false;
        UiSounds.play(UiSounds.Kind.CLICK);
        var game=Minecraft.getInstance();
        if (does==TAKE) {
            if (screen.getMenu().getCarried().isEmpty()) {
                working=screen;
                ticks=0;
            }
        } else if (!missing.isEmpty()) {
            String line=Auction.search(search.value,missing.getFirst());
            game.player.closeContainer();
            Helper.send(line);
        }
        return true;
    }

    // ---- Out of the chest ----
    private AbstractContainerScreen<?> working;
    private int ticks,moves;
    @Override void tick(Minecraft game) {
        if (working==null) return;
        var player=Helper.player(game);
        if (player==null || game.gui.screen()!=working || moves>200) {
            finish(null);
            return;
        }
        // Every server can follow at this speed.
        if (++ticks%3!=0) return;
        if (!move(working,player)) {
            checked=0;
            check(player);
            finish(missing.isEmpty()?"Everything is there":missing.size()==1?"1 thing is still missing":missing.size()+" things are still missing");
        } else moves++;
    }
    private void finish(String words) {
        working=null;
        moves=0;
        if (words!=null) Helper.tell(kit.names[kit.value],words);
    }
    /** Some slot of the chest with something that the kit needs. */
    private Slot source(AbstractContainerScreen<?> screen) {
        for (int i=0;i<missing.size();i++) {
            var slot=source(screen,missing.get(i));
            if (slot!=null) return slot;
        }
        return null;
    }
    private Slot source(AbstractContainerScreen<?> screen,ItemStack wanted) {
        var slots=screen.getMenu().slots;
        for (int i=0;i<slots.size();i++) {
            var slot=slots.get(i);
            if (!Slots.own(slot) && fits(slot.getItem(),wanted)) return slot;
        }
        return null;
    }
    /** Moves one stack to its place. False when nothing is left to do. */
    private boolean move(AbstractContainerScreen<?> screen,LocalPlayer player) {
        var wanted=stacks();
        var bag=player.getInventory();
        for (var goal:screen.getMenu().slots) {
            int place=goal.getContainerSlot();
            if (!Slots.own(goal) || place<0 || place>=Inventory.INVENTORY_SIZE || wanted[place].isEmpty()) continue;
            var now=goal.getItem();
            if (!now.isEmpty() && (!fits(now,wanted[place]) || now.getCount()>=wanted[place].getCount())) continue;
            var from=source(screen,wanted[place]);
            if (from==null || !now.isEmpty() && !ItemStack.isSameItemSameComponents(now,from.getItem())) continue;
            if (now.isEmpty() && place<Inventory.getSelectionSize()) Slots.click(screen,from,place,ContainerInput.SWAP);
            else {
                Slots.click(screen,from,0,ContainerInput.PICKUP);
                Slots.click(screen,goal,0,ContainerInput.PICKUP);
                if (!screen.getMenu().getCarried().isEmpty()) Slots.click(screen,from,0,ContainerInput.PICKUP);
            }
            return true;
        }
        // The slots of the armor are not in this window, so the armor goes anywhere into the bag.
        checked=0;
        check(player);
        if (bag.getFreeSlot()<0) return false;
        for (int place=Inventory.INVENTORY_SIZE;place<PLACES;place++) {
            if (wanted[place].isEmpty() || !needed(wanted[place])) continue;
            var from=source(screen,wanted[place]);
            if (from==null) continue;
            Slots.click(screen,from,0,ContainerInput.QUICK_MOVE);
            return true;
        }
        return false;
    }
    private boolean needed(ItemStack wanted) {
        for (var one:missing) if (fits(one,wanted)) return true;
        return false;
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        finish(null);
        renew();
        button.rest();
        previewClosed();
        said=null;
    }

    // ---- The window ----
    private static final class Sample {
        static final ItemStack[] KIT=new ItemStack[PLACES];
        static {
            java.util.Arrays.fill(KIT,ItemStack.EMPTY);
            Item[] bar={Items.NETHERITE_SWORD,Items.GOLDEN_APPLE,Items.ENDER_PEARL,Items.BOW,Items.WATER_BUCKET,Items.COBWEB,Items.OBSIDIAN,Items.COOKED_BEEF,Items.TOTEM_OF_UNDYING};
            int[] count={1,32,16,1,1,24,64,64,1};
            for (int i=0;i<9;i++) KIT[i]=new ItemStack(bar[i],count[i]);
            for (int i=27;i<36;i++) KIT[i]=new ItemStack(i<31?Items.TOTEM_OF_UNDYING:i<33?Items.ENDER_PEARL:i<35?Items.EXPERIENCE_BOTTLE:Items.ARROW,i<31?1:i<33?16:64);
            for (int i=20;i<25;i++) KIT[i]=new ItemStack(i<22?Items.GOLDEN_APPLE:Items.WIND_CHARGE,i<22?64:48);
        }
    }
    private final HudItems stage=new HudItems(PLACES);
    private final HudTag tag=new HudTag(),left=new HudTag();
    private double time;
    private long last;
    private int drawn=-2;
    private final float[] shades=new float[PLACES];
    /** The bag with the kit: pale things become real one after another. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            tag.rest();
            left.rest();
        }
        time+=Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        if (!HudText.ready()) return;
        int which=pieces()==0?-1:kit.value;
        if (which!=drawn || which>=0 && made!=which) stage.clear();
        drawn=which;
        var bag=which<0?Sample.KIT:stacks();
        int all=0;
        for (int i=0;i<Inventory.INVENTORY_SIZE;i++) if (!bag[i].isEmpty()) all++;
        double each=Math.min(.16,2.6/Math.max(1,all)),begin=1.5,round=begin+all*each+2.1,t=time%round;
        boolean light=style.light();
        int ink=HudPaint.ink(light),accent=HudTag.accent(style);
        var pose=g.pose();
        final float s=2.12f;
        float h=4*18+4,x=56,y=Menu.STAGE_Y+(STAGE_H-h*s)*.5f;
        pose.pushMatrix();
        pose.translate(x,y).scale(s,s);
        g.nextStratum();
        TrackerGlass.sheet(pose,9*18,(int)h,6,opacity,light);
        g.nextStratum();
        for (int i=0;i<36;i++) TrackerGlass.tile(pose,i%9*18+1,row(i),16,16,false,Quads.fade(ink,opacity*.07));
        g.nextStratum();
        int n=0,done=0;
        for (int row=1;row<=4;row++) for (int c=0;c<9;c++) {
            int i=row%4*9+c;
            if (bag[i].isEmpty()) continue;
            double way=Math.clamp((t-begin-n++*each)/.22,0.,1.),out=Math.clamp((round-t)/.3,0.,1.);
            way*=out;
            if (way>.5) done++;
            double ghost=show.on(GHOSTS)?pale.value/100.:0,seen=ghost+(1-ghost)*way;
            float zoom=1+.18f*(float)IconMotion.arch(way);
            Slots.item(g,stage,i,bag[i],c*18+9-8*zoom,row(i)+8-8*zoom,zoom,opacity*seen);
            shades[i]=(float)Math.min(1,seen+.1);
        }
        g.nextStratum();
        if (InventoryHud.numbers()) for (int i=0;i<36;i++) if (!bag[i].isEmpty()) Slots.count(g,i%9*18+1,row(i),bag[i].getCount(),opacity*shades[i]);
        pose.popMatrix();
        float cx=(x+9*18*s+728)*.5f;
        tag.follow(show.on(CHESTS) || show.on(AUCTION));
        tag.draw(g,show.on(CHESTS)?MenuIcon.KIT:MenuIcon.SEARCH,show.on(CHESTS)?"Take the kit":"Find the rest",null,accent,ink,cx,Menu.STAGE_Y+STAGE_H*.5f-HudTag.H*1.15f-6,1.15f,opacity,(float)IconMotion.arch((t-begin+.3)/.4));
        left.follow(true);
        left.draw(g,done==all?MenuIcon.CHECK:MenuIcon.INVENTORY,done+" of "+all,null,accent,done==all?accent:ink,cx,Menu.STAGE_Y+STAGE_H*.5f+6,1.05f,opacity,0);
    }
    /** The hotbar is the last row, a little below the others. */
    private static int row(int i) { return i<9?3*18+5:(i/9-1)*18+1; }
    @Override void previewClosed() {
        stage.clear();
        drawn=-2;
    }
}
