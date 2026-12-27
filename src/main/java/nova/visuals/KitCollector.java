package nova.visuals;

import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Remembers a filled bag. Later it shows what is missing, takes it out of chests and looks for the rest on the auction. */
final class KitCollector extends Panel {
    private static final int KITS=4,PLACES=41;
    private static final int GHOSTS=0,CHESTS=1,AUCTION=2,POTIONS=3;
    /** The names of the servers in the settings, and a part of their addresses. */
    private static final String[] REALMS={"FT","ST","HW"},ADDRESSES={"funtime","spookytime","holyworld"};
    private final Choice realm=add(new Choice("realm",names("FunTime","SpookyTime","HolyWorld"),icons(MenuIcon.GLOBE,MenuIcon.GLOBE,MenuIcon.GLOBE),0));
    private final Choice kit=add(new Choice("kit",names("Kit 1","Kit 2","Kit 3","Kit 4"),icons(MenuIcon.KIT,MenuIcon.KIT,MenuIcon.KIT,MenuIcon.KIT),0));
    private final Options show=add(new Options("show",names("Missing items","Chest button","Search button","Same potions"),
            icons(MenuIcon.EYE,MenuIcon.CUBE,MenuIcon.SEARCH,MenuIcon.POTION),true,true,true,true));
    private final Options collect=add(new Options("collect",names("Auto collect","Auto arrange","Missing list","Variants"),
            icons(MenuIcon.KIT,MenuIcon.INVENTORY,MenuIcon.PLAYER_LIST,MenuIcon.ENCHANT),false,false,true,true));
    private final Slider pale=add(only(()->show.on(GHOSTS),new Slider("pale","Missing items","%",10,90,45,5)));
    private final Slider wear=add(new Slider("wear","Least durability","%",0,95,0,5));
    private final Text search=add(only(()->show.on(AUCTION),new Text("search","Search",MenuIcon.SEARCH,"/ah search {item}","/ah search {item}",100)));
    private final Action save=add(new Action("Current inventory",MenuIcon.INVENTORY,MenuIcon.UPLOAD,()->hasKit()?"Replace":"Save my bag",this::keep));
    private final Action empty=add(new Action("Empty the kit",MenuIcon.ERASER,MenuIcon.CROSS,()->!hasKit()?"Empty":"Clear",this::forget));

    private final String[][] layouts=new String[3][KITS];
    private final int[] active=new int[3];
    private int previous;
    private final CollectorKit plan=new CollectorKit();
    private final ItemStack[] stacks=plan.wants;
    private boolean decoded,invalid;
    private final ArrayList<ItemStack> missing=new ArrayList<>();
    private final KitList list=new KitList();
    private final HudItems items=new HudItems(PLACES);
    private final Quads pen=new Quads();
    private final Slots.Button button=new Slots.Button();
    private AbstractContainerScreen<?> window,shownWindow;
    private boolean own,storage,known,offered,find,running,asked;
    /** The connection for which the server was looked up. */
    private Object joined;
    private int ticks,moves;
    private Slot lastTarget;
    private ItemStack lastResult;
    private long confirm;
    private String searchLabel;
    private final int[] previousMissing=new int[PLACES];

    KitCollector() {
        super("kit_collector","Kit Collector",MenuIcon.KIT,
                "Save a filled bag as a kit. It shows what is missing, takes it out of chests, puts everything in its place and finds the rest on the auction.",
                "kit collector loadout inventory chest missing layout auction кит набор набір інвентар сундук скриня собрать зібрати раскладка розкладка недостающее автосбор сохранение");
        show.restrict(CHESTS,AUCTION);
        collect.restrict(0,1);
    }

    private boolean hasKit() { return layouts[realm.value][kit.value]!=null; }
    private void keep() {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return;
        if (!mc.player.containerMenu.getCarried().isEmpty()) { Helper.tell(title,"Put down the held item first"); return; }
        try {
            String json=CollectorKit.encode(mc.player.getInventory(),mc.level.registryAccess());
            if (json.isEmpty()) { Helper.tell(title,"Inventory empty"); return; }
            layouts[realm.value][kit.value]=json;
            renew();
            Helper.tell(kit.names[kit.value],"Inventory saved");
        } catch (RuntimeException e) { Helper.tell(title,"Cannot save inventory"); }
    }
    private void forget() {
        layouts[realm.value][kit.value]=null;
        renew();
    }
    private void renew() {
        closeWindow();
        decoded=invalid=false;
        stage.clear();
        java.util.Arrays.fill(stacks,ItemStack.EMPTY);
    }
    private ItemStack[] stacks() {
        if (decoded || !hasKit()) return stacks;
        var level=Minecraft.getInstance().level;
        if (level==null) return stacks;
        decoded=true;
        try { plan.decode(layouts[realm.value][kit.value],level.registryAccess()); }
        catch (RuntimeException e) {
            java.util.Arrays.fill(stacks,ItemStack.EMPTY);
            invalid=true;
            Helper.tell(title,"Cannot read this kit in this world");
        }
        return stacks;
    }
    @Override void changed() {
        if (previous!=realm.value) kit.value=active[realm.value];
        previous=realm.value;
        active[previous]=kit.value;
        renew();
    }
    @Override void restored() { previous=0; java.util.Arrays.fill(active,0); renew(); }
    private String key(int r,int k) { return id+"."+(r==0?"":REALMS[r]+".")+"kit"+k; }
    @Override void loaded(Properties p) {
        for (int r=0;r<layouts.length;r++) {
            active[r]=number(p,id+".active."+r,0,0,KITS-1);
            for (int k=0;k<KITS;k++) {
                String value=p.getProperty(key(r,k),p.getProperty("collector."+REALMS[r]+"."+k,""));
                layouts[r][k]=value.isBlank()?null:value;
            }
        }
        previous=realm.value;
        active[previous]=kit.value;
        renew();
    }
    @Override void saved(Properties p) {
        for (int r=0;r<layouts.length;r++) {
            p.setProperty(id+".active."+r,Integer.toString(active[r]));
            for (int k=0;k<KITS;k++) p.setProperty(key(r,k),layouts[r][k]==null?"":layouts[r][k]);
        }
    }

    private boolean fits(ItemStack stack,ItemStack wanted) { return plan.accepts(wanted,stack); }
    private void check() {
        plan.count();
        // The things come after the window. A menu of the server explains its things with lines below the name, a named chest does not.
        if (!own && !known) storage=window instanceof ContainerScreen && plain();
        offered=storage && plan.offered();
        if (java.util.Arrays.equals(previousMissing,plan.missing)) return;
        System.arraycopy(plan.missing,0,previousMissing,0,PLACES);
        missing.clear();
        for (int i=0;i<PLACES;i++) if (plan.missing[i]>0) {
            var wanted=stacks[i];
            int j=0;
            while (j<missing.size() && !fits(missing.get(j),wanted)) j++;
            if (j==missing.size()) missing.add(wanted.copyWithCount(plan.missing[i]));
            else missing.get(j).grow(plan.missing[i]);
        }
        searchLabel=missing.isEmpty()?"":Lang.with("Find {0}",name(missing.getFirst()));
    }

    private boolean plain() {
        for (int i=0;i<plan.storage.size();i++) {
            var lore=plan.storage.get(i).getItem().get(DataComponents.LORE);
            if (lore!=null && !lore.lines().isEmpty()) return false;
        }
        return true;
    }
    /** The storage of the game under its own name. Only there things are taken without a click. */
    private static boolean known(AbstractContainerScreen<?> screen) {
        if (screen instanceof ShulkerBoxScreen) return true;
        if (!(screen instanceof ContainerScreen) || !(screen.getTitle().getContents() instanceof TranslatableContents title)) return false;
        return switch(title.getKey()) {
            case "container.chest","container.chestDouble","container.enderchest","container.barrel","container.shulkerBox" -> true;
            default -> false;
        };
    }

    private void open(AbstractContainerScreen<?> screen,LocalPlayer player) {
        window=screen;
        own=screen instanceof InventoryScreen && screen.getMenu()==player.inventoryMenu;
        storage=known=known(screen);
        stacks();
        plan.variants=collect.on(3);
        plan.potions=show.on(POTIONS);
        plan.durability=wear.value;
        if (!plan.bind(screen.getMenu(),player.getInventory())) { plan.bag=null; own=storage=known=false; return; }
        if (hasKit() && !invalid && (own && collect.on(1) || known && collect.on(0))) start(false);
    }
    /** The kits of the server that was joined. Whoever chooses another one there keeps it. */
    private void follow(Minecraft mc,LocalPlayer player) {
        if (joined==player.connection) return;
        joined=player.connection;
        var server=mc.getCurrentServer();
        if (server==null) return;
        String address=server.ip.toLowerCase(java.util.Locale.ROOT);
        for (int r=0;r<REALMS.length;r++) if (address.contains(ADDRESSES[r]) && realm.value!=r) {
            realm.value=r;
            changed();
            HudSettings.save();
            Helper.tell(title,realm.names[r]+", "+Lang.of(kit.names[kit.value]));
            return;
        }
    }
    private String label() { return kit.names[kit.value]; }
    private void closeWindow() {
        finish(null);
        window=shownWindow=null;
        offered=false;
        confirm=0;
        list.clear();
        button.rest();
        missing.clear();
        java.util.Arrays.fill(previousMissing,-1);
        items.clear();
        plan.storage.clear();
        plan.bag=null;
        java.util.Arrays.fill(plan.own,null);
    }

    void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        if (window!=screen || !HudText.ready() || invalid || plan.bag==null) return;
        boolean shop=!own && !Auction.lots(screen).isEmpty();
        if (!own && !storage && !shop) return;
        if (!hasKit() && !own) return;
        if (show.on(GHOSTS)) ghosts(screen,g,stacks);
        shownWindow=screen;
        find=(own || shop) && !missing.isEmpty() && show.on(AUCTION) && !search.value.isBlank();
        boolean take=!shop && show.on(CHESTS) && offered;
        int left=Slots.left(screen),top=Slots.top(screen);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(-left,-top);
        float s=Slots.Button.scale(g);
        String words=find && !running?searchLabel:Lang.of(running?"Stop":"Take the kit");
        button.draw(g,running?MenuIcon.CROSS:find?MenuIcon.SEARCH:MenuIcon.KIT,words,left+Slots.width(screen)*.5f,
                Math.max(2,top-HudTag.H*s-5),running || find || take,true,Slots.mouseX(),Slots.mouseY());
        if (!shop && (own || collect.on(2))) list.draw(screen,g,missing,
                new KitList.State(label(),hasKit()?plan.full():0,collect.on(2),own,hasKit(),running,System.nanoTime()<confirm));
        else list.clear();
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
    boolean scroll(AbstractContainerScreen<?> screen,double x,double y,double delta) {
        return screen==shownWindow && list.scroll(x,y,delta);
    }
    boolean over(AbstractContainerScreen<?> screen,double x,double y) {
        return screen==shownWindow && (button.inside(x,y) || list.at(x,y)>=0);
    }
    boolean clicked(AbstractContainerScreen<?> screen,double x,double y) {
        if (screen!=shownWindow) return false;
        int action=list.at(x,y);
        boolean top=button.inside(x,y);
        if (!top && action<0) return false;
        var mc=Minecraft.getInstance();
        if (mc.gui.screen()!=screen || mc.player==null || mc.player.containerMenu!=screen.getMenu()
                || !screen.getMenu().getCarried().isEmpty()) return true;
        if (running) {
            if (top || action==KitList.ARRANGE) finish("Stopped");
        } else if (!ServerPolicy.limited(TrackerDialog.Widget.KIT_COLLECTOR) && top && find && !missing.isEmpty()) {
            String line=Auction.search(search.value,missing.getFirst());
            mc.player.closeContainer();
            Helper.send(line);
        } else if (own && action==KitList.SAVE) {
            if (hasKit() && System.nanoTime()>=confirm) confirm=System.nanoTime()+3_000_000_000L;
            else { keep(); HudSettings.save(); }
        } else if (hasKit() && (top && storage || own && action==KitList.ARRANGE)) {
            start(true);
        } else return true;
        UiSounds.play(UiSounds.Kind.CLICK);
        return true;
    }
    private void start(boolean asked) {
        if (ServerPolicy.limited(TrackerDialog.Widget.KIT_COLLECTOR)) return;
        running=true;
        this.asked=asked;
        confirm=0;
        ticks=moves=0;
        lastTarget=null;
    }
    private void finish(String words) {
        running=false;
        lastTarget=null;
        lastResult=null;
        // What begins by itself and finds nothing to do says nothing.
        if (words!=null && (asked || moves>0)) Helper.tell(label(),words);
    }
    @Override void tick(Minecraft mc) {
        var player=Helper.player(mc);
        if (player==null || mc.gameMode==null || player.isSpectator()
                || !(mc.gui.screen() instanceof AbstractContainerScreen<?> on)
                || on instanceof CreativeModeInventoryScreen || player.containerMenu!=on.getMenu()
                || !(on instanceof InventoryScreen || on instanceof ShulkerBoxScreen || on instanceof ContainerScreen)) {
            if (window!=null) closeWindow();
            if (player!=null) follow(mc,player);
            return;
        }
        if (window!=on) { closeWindow(); follow(mc,player); open(on,player); }
        if (plan.bag==null || invalid || !hasKit()) return;
        check();
        if (!running) return;
        if (ServerPolicy.limited(TrackerDialog.Widget.KIT_COLLECTOR)) { closeWindow(); return; }
        if (!on.getMenu().getCarried().isEmpty() || !on.getMenu().stillValid(player)
                || !own && (!storage || !Auction.lots(on).isEmpty())) { finish(null); return; }
        if (++ticks%3!=0) return;
        if (lastTarget!=null && !ItemStack.matches(lastResult,lastTarget.getItem())) { finish("Inventory changed"); return; }
        var move=plan.next();
        if (move==null) {
            boolean ready=true;
            for (int n:plan.need) if (n>0) ready=false;
            finish(!missing.isEmpty()?Lang.with("Still need {0}",name(missing.getFirst()))+(missing.size()>1?" +"+(missing.size()-1):""):
                    ready?"Kit ready":own?"Check blocked slots":"Open inventory to arrange");
        } else if (++moves>256 || !transfer(mc,move)) finish("Check blocked slots");
    }

    private boolean transfer(Minecraft mc,CollectorKit.Move move) {
        var menu=window.getMenu();
        Slot from=move.from(),to=move.to();
        var source=from.getItem();
        int count=source.getCount(),amount=move.amount();
        if (!from.mayPickup(mc.player) || !to.mayPlace(source) || !to.mayPickup(mc.player)
                || !from.isActive() || !to.isActive() || from.isFake() || to.isFake()) return false;
        boolean split=amount<count;
        if (split && !from.mayPlace(source)) return false;
        // At most six inputs, cursor empty between ticks. Use a half stack when it fits.
        boolean half=split && (count+1)/2<=amount;
        int taken=half?(count+1)/2:count;
        int before=to.hasItem() && ItemStack.isSameItemSameComponents(source,to.getItem())?to.getItem().getCount():0;
        int put=taken<=amount?taken:Math.min(amount,4);
        var expected=source.copyWithCount(before+put);
        click(mc,from,half?1:0);
        if (menu.getCarried().getCount()!=taken || !ItemStack.isSameItemSameComponents(expected,menu.getCarried())) return false;
        if (put==taken) click(mc,to,0);
        else for (int i=0;i<put && !menu.getCarried().isEmpty();i++) click(mc,to,1);
        if (!menu.getCarried().isEmpty() && from.mayPlace(menu.getCarried())) click(mc,from,0);
        lastResult=expected;
        lastTarget=to;
        return menu.getCarried().isEmpty() && ItemStack.matches(expected,to.getItem());
    }
    private void click(Minecraft mc,Slot slot,int button) {
        mc.gameMode.handleContainerInput(window.getMenu().containerId,slot.index,button,ContainerInput.PICKUP,mc.player);
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        renew();
        joined=null;
        previewClosed();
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
    private final HudTag tag=new HudTag();
    private final KitList card=new KitList();
    private final ArrayList<ItemStack> rest=new ArrayList<>();
    private int counted=-1;
    /** Where the button and the card begin on the stage. They move when the list gets shorter. */
    private float middle=-1;
    private boolean button() { return show.on(CHESTS) || show.on(AUCTION); }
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
            card.clear();
            middle=-1;
        }
        double dt=Math.clamp((now-last)*1e-9,0.,.05);
        time+=dt;
        last=now;
        if (!HudText.ready()) return;
        int which=!hasKit()?-1:kit.value;
        if (which!=drawn || which>=0 && !decoded) {
            stage.clear();
            counted=-1;
        }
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
        long there=0;
        for (int row=1;row<=4;row++) for (int c=0;c<9;c++) {
            int i=row%4*9+c;
            if (bag[i].isEmpty()) continue;
            double way=Math.clamp((t-begin-n++*each)/.22,0.,1.),out=Math.clamp((round-t)/.3,0.,1.);
            way*=out;
            if (way>.5) {
                done++;
                there|=1L<<i;
            }
            double ghost=show.on(GHOSTS)?pale.value/100.:0,seen=ghost+(1-ghost)*way;
            float zoom=1+.18f*(float)IconMotion.arch(way);
            Slots.item(g,stage,i,bag[i],c*18+9-8*zoom,row(i)+8-8*zoom,zoom,opacity*seen);
            shades[i]=(float)Math.min(1,seen+.1);
        }
        g.nextStratum();
        if (InventoryHud.numbers()) for (int i=0;i<36;i++) if (!bag[i].isEmpty()) Slots.count(g,i%9*18+1,row(i),bag[i].getCount(),opacity*shades[i]);
        pose.popMatrix();
        if (counted!=done) {
            counted=done;
            rest.clear();
            for (int row=1;row<=4;row++) for (int c=0;c<9;c++) {
                int i=row%4*9+c;
                if (!bag[i].isEmpty() && (there&1L<<i)==0) rest.add(bag[i]);
            }
        }
        // The same card as beside a chest, and the button above it.
        final float zoom=.84f,head=button()?HudTag.H*.95f+6:0;
        float goal=(STAGE_H-head-card.height()*zoom)*.5f;
        middle=middle<0?goal:middle+(goal-middle)*(float)-Math.expm1(-9*dt);
        float cx=(x+9*18*s+728)*.5f;
        if (tag.follow(button())) tag.draw(g,show.on(CHESTS)?MenuIcon.KIT:MenuIcon.SEARCH,Lang.of(collect.on(0)?"Auto collect":show.on(CHESTS)?"Take the kit":"Find the rest"),null,accent,ink,
                cx,Menu.STAGE_Y+middle,.95f,opacity,(float)IconMotion.arch((t-begin+.3)/.4));
        pose.pushMatrix();
        pose.translate(cx-KitList.W*.5f*zoom,Menu.STAGE_Y+middle+head).scale(zoom,zoom);
        card.preview(g,rest,new KitList.State(label(),all==0?0:done/(float)all,collect.on(2),false,true,false,false),3,opacity);
        pose.popMatrix();
    }
    /** The hotbar is the last row, a little below the others. */
    private static int row(int i) { return i<9?3*18+5:(i/9-1)*18+1; }
    @Override void previewClosed() {
        stage.clear();
        card.clear();
        rest.clear();
        counted=-1;
        drawn=-2;
    }
}
