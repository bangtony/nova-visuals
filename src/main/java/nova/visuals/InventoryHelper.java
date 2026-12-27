package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

/** Inventory actions use the player's own menu, never a chest or a carried stack. */
abstract class InventoryHelper extends Panel {
    InventoryHelper(String id,String title,MenuIcon icon,String description,String words) {
        super(id,title,icon,description,words);
    }

    static boolean ready(LocalPlayer p) {
        return p!=null && !p.isSpectator() && !p.getAbilities().instabuild &&
                p.containerMenu==p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty();
    }

    static void swap(MultiPlayerGameMode mode,LocalPlayer p,int from,int button) {
        mode.handleContainerInput(p.inventoryMenu.containerId,from<9?36+from:from,button,ContainerInput.SWAP,p);
    }

    static final class Tool extends InventoryHelper {
        final Options sources=add(new Options("sources",names("Hotbar","Inventory","Spare worn tools"),
                icons(MenuIcon.HOTBAR,MenuIcon.INVENTORY,MenuIcon.DURABILITY),true,true,true));
        /** Ticks without breaking anything, until the own item comes back. */
        private static final int REST=8;
        private int idle;
        private LocalPlayer owner;
        private int original,source;
        private ItemStack held,tool;
        private static final MethodHandle SYNC;
        static {
            try {
                var type=MultiPlayerGameMode.class;
                SYNC=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVirtual(type,"ensureHasSentCarriedItem",MethodType.methodType(void.class));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
        Tool() {
            super("auto_tool","Auto Tool",MenuIcon.PICKAXE,"Use the fastest tool and switch back after mining.","pickaxe shovel axe кирка топор инструмент");
        }
        private static void select(MultiPlayerGameMode mode,LocalPlayer p,int slot) {
            p.getInventory().setSelectedSlot(slot);
            try { SYNC.invoke(mode); }
            catch (Throwable e) { throw new IllegalStateException(e); }
        }
        private static float speed(ItemStack stack,BlockState state) {
            float speed=stack.getDestroySpeed(state);
            if (speed>1) for (var entry:stack.getEnchantments().entrySet()) {
                if (entry.getKey().is(Enchantments.EFFICIENCY)) {
                    int level=entry.getIntValue();
                    speed+=level*level+1;
                    break;
                }
            }
            return state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)?speed*.3f:speed;
        }
        /** Only a few uses are left. */
        private static boolean worn(ItemStack stack) {
            return stack.isDamageableItem() && stack.getMaxDamage()-stack.getDamageValue()<=Math.max(5,stack.getMaxDamage()/50);
        }
        void start(MultiPlayerGameMode mode,BlockPos pos) {
            var game=Minecraft.getInstance();
            var p=game.player;
            if (!ready(p) || p.isUsingItem() || game.gui.screen()!=null) {
                if (owner!=null) restore(game);
                return;
            }
            var state=game.level.getBlockState(pos);
            if (state.getDestroySpeed(game.level,pos)<=0) return;
            var bag=p.getInventory();
            int selected=bag.getSelectedSlot();
            // The own item may lie where the tool came from.
            if (owner!=p || (source<9?source:original)!=selected) owner=null;
            int home=owner==null?selected:source<9?original:source,best=home;
            float fastest=speed(bag.getItem(home),state);
            for (int i=0;i<36;i++) {
                boolean using=owner!=null && i==selected;
                if (i==home || !using && !sources.on(i<9?0:1)) continue;
                var stack=bag.getItem(i);
                if (stack.isEmpty() || sources.on(2) && worn(stack)) continue;
                float rate=speed(stack,state);
                if (rate>fastest) { best=i; fastest=rate; }
            }
            idle=0;
            // The next block of the same kind goes on with the tool that is in the hand.
            if (owner!=null && best==selected) return;
            if (owner!=null) restore(game);
            if (best==home) return;
            original=bag.getSelectedSlot();
            owner=p;
            source=best;
            if (best<9) select(mode,p,best);
            else {
                held=bag.getSelectedItem().copy();
                tool=bag.getItem(best).copy();
                swap(mode,p,best,original);
            }
        }
        private void restore(Minecraft game) {
            var p=owner;
            owner=null;
            if (p!=null && p==game.player && game.gameMode!=null) {
                var bag=p.getInventory();
                if (source<9) {
                    if (bag.getSelectedSlot()==source) select(game.gameMode,p,original);
                } else if (ready(p) && ItemStack.matches(held,bag.getItem(source)) &&
                        (bag.getItem(original).isEmpty() || ItemStack.isSameItem(tool,bag.getItem(original)))) {
                    swap(game.gameMode,p,source,original);
                }
            }
            held=tool=null;
        }
        @Override void tick(Minecraft game) {
            if (owner==null) return;
            idle=game.gameMode!=null && game.gameMode.isDestroying()?0:idle+1;
            if (owner!=game.player || game.gameMode==null || idle>REST || game.gui.screen()!=null || !game.options.keyAttack.isDown()
                    || game.hitResult!=null && game.hitResult.getType()==net.minecraft.world.phys.HitResult.Type.ENTITY) restore(game);
        }
        @Override void switched() { if (!enabled) closed(); }
        @Override void closed() { if (owner!=null) restore(Minecraft.getInstance()); }
    }

    static final class Refill extends InventoryHelper {
        final Options hands=add(new Options("hands",names("Main hand","Off hand"),icons(MenuIcon.HANDS,MenuIcon.SHIELD),true,true));
        private ItemStack last;
        private int slot;
        Refill() {
            super("auto_refill","Auto Refill",MenuIcon.REFILL,"Refill a stack after placing its last block.","restock blocks пополнение блоки");
        }
        void before(LocalPlayer p,InteractionHand hand) {
            last=null;
            boolean main=hand==InteractionHand.MAIN_HAND;
            if (!hands.on(main?0:1) || !ready(p)) return;
            var stack=p.getItemInHand(hand);
            if (stack.getCount()!=1 || !(stack.getItem() instanceof BlockItem)) return;
            slot=main?p.getInventory().getSelectedSlot():40;
            last=stack.copy();
        }
        void after(MultiPlayerGameMode mode,boolean success) {
            var match=last;
            last=null;
            var p=Minecraft.getInstance().player;
            if (match==null || !success || !ready(p)) return;
            var bag=p.getInventory();
            if (!bag.getItem(slot).isEmpty()) return;
            // Keep the other hotbar slots intact when the backpack has a match.
            for (int i=9;i<45;i++) {
                int from=i%36;
                if (ItemStack.isSameItemSameComponents(match,bag.getItem(from))) {
                    swap(mode,p,from,slot);
                    return;
                }
            }
        }
        @Override void closed() { last=null; }
    }

    static final class Locks extends InventoryHelper {
        private long mask;
        private static final MethodHandle AT;
        static {
            try {
                var type=AbstractContainerScreen.class;
                AT=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVirtual(type,"getHoveredSlot",MethodType.methodType(Slot.class,double.class,double.class));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
        Locks() {
            super("lock_slots","Lock Slots",MenuIcon.SLOT_LOCK,"Alt + click a slot to protect it from Q and Ctrl + Q.","drop lock защита выброс блокировка слотов");
        }
        @Override void loaded(Properties p) {
            try { mask=Long.parseLong(p.getProperty(id+".mask","0")); }
            catch (NumberFormatException e) { mask=0; }
        }
        @Override void saved(Properties p) { p.setProperty(id+".mask",Long.toString(mask)); }
        @Override void restored() { mask=0; }
        boolean locked(int i) { return i>=0 && i<=40 && (mask & (1L<<i))!=0; }
        private int index(AbstractContainerScreen<?> screen,Slot slot) {
            if (slot==null || !Slots.own(slot) || !slot.isActive()) return -1;
            if (screen instanceof CreativeModeInventoryScreen creative && creative.isInventoryOpen())
                return Minecraft.getInstance().player.inventoryMenu.getSlot(slot.index).getContainerSlot();
            return slot.getContainerSlot();
        }
        boolean protects(AbstractContainerScreen<?> screen) { return locked(index(screen,Slots.hovered(screen))); }
        boolean click(AbstractContainerScreen<?> screen,MouseButtonEvent event) {
            if (event.button()!=com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || !event.hasAltDown()) return false;
            Slot slot;
            try { slot=(Slot)AT.invoke(screen,event.x(),event.y()); }
            catch (Throwable e) { throw new IllegalStateException(e); }
            int i=index(screen,slot);
            if (i<0 || i>40) return false;
            mask^=1L<<i;
            HudSettings.save();
            return true;
        }
        private final Quads chips=new Quads();
        private final java.util.ArrayList<IconLayer.Icon> signs=new java.util.ArrayList<>();
        void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
            if (mask==0 || !HudText.ready()) return;
            var slots=screen.getMenu().slots;
            chips.clear();
            signs.clear();
            for (int i=0;i<slots.size();i++) {
                var s=slots.get(i);
                if (locked(index(screen,s))) mark(s.x,s.y);
            }
            show(g,1);
        }
        /** A small round sign in the corner, so that the item and its number stay easy to see. */
        private void mark(float x,float y) {
            var style=HudSettings.style();
            HudText.bar(chips,x-2,x+6.4f,y+2.2f,8.4f,Quads.fade(style.light()?0xf4f5fa:0x17171a,.96));
            signs.add(HudText.icon(MenuIcon.LOCK,x+2.2f,y+2.1f,6,HudTag.accent(style)));
        }
        private void show(GuiGraphicsExtractor g,double opacity) {
            if (signs.isEmpty()) return;
            HudText.draw(g,chips.shape(),-32,-32,512,512,opacity);
            HudText.icons(g,signs.toArray(new IconLayer.Icon[0]),-32,-32,512,512,opacity);
        }
        void example(GuiGraphicsExtractor g,float x,float y,double opacity) {
            chips.clear();
            signs.clear();
            mark(x,y);
            show(g,opacity);
        }
    }

    private HudItems models;
    @Override void previewClosed() {
        if (models!=null) models.clear();
        models=null;
        note.rest();
    }
    private final HudTag note=new HudTag();
    private static final class Samples {
        static final ItemStack SWORD=new ItemStack(Items.DIAMOND_SWORD),PICK=new ItemStack(Items.DIAMOND_PICKAXE);
        static final ItemStack FULL=new ItemStack(Items.STONE,64),ONE=new ItemStack(Items.STONE);
        static final ItemStack[] ROW={SWORD,PICK,
                new ItemStack(Items.IRON_AXE),new ItemStack(Items.BOW),ONE,ItemStack.EMPTY,new ItemStack(Items.TORCH,32),
                ItemStack.EMPTY,new ItemStack(Items.GOLDEN_APPLE,4),ItemStack.EMPTY};
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (models==null) models=new HudItems(10);
        double time=System.nanoTime()*1e-9,t=time%4;
        boolean active=t>1 && t<3,alternate=time%8>4;
        float x=TrackerDialog.W*.5f-273,y=Menu.STAGE_Y+STAGE_H*.55f;
        int selected=0;
        var row=Samples.ROW;
        row[0]=Samples.SWORD;
        row[1]=Samples.PICK;
        row[4]=Samples.ONE;
        row[9]=ItemStack.EMPTY;
        if (this instanceof Tool tool) {
            if (tool.sources.on(1) && (alternate || !tool.sources.on(0))) {
                row[1]=ItemStack.EMPTY;
                if (active) row[0]=Samples.PICK;
            } else if (active && tool.sources.on(0)) selected=1;
        } else if (this instanceof Refill refill) {
            boolean off=refill.hands.on(1) && (alternate || !refill.hands.on(0));
            selected=off?0:4;
            if (off) x+=43;
            row[off?9:4]=t<1?Samples.ONE:t<1.35 || !refill.hands.on(off?1:0)?ItemStack.EMPTY:Samples.FULL;
        }
        Panels.HOTBAR.stage(g,models,Samples.ROW,selected,x,y,3,opacity);
        int accent=HudTag.accent(style);
        if (this instanceof Locks locks && active && HudText.ready()) {
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(x,y).scale(3,3);
            locks.example(g,3,3,opacity);
            pose.popMatrix();
        }
        if (!HudText.ready()) return;
        note.follow(true);
        note.draw(g,icon,Lang.of(this instanceof Locks?"Alt + Click":title),null,accent,HudPaint.ink(style.light()),
                TrackerDialog.W*.5f,Menu.STAGE_Y+24,1.15f,opacity,(float)IconMotion.arch(t/4));
    }
}
