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
        final Options sources=add(new Options("sources",names("Hotbar","Inventory"),icons(MenuIcon.HOTBAR,MenuIcon.INVENTORY),true,true));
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
            super("auto_tool","Auto Tool",MenuIcon.HAMMER,"Use the fastest tool and switch back after mining.","pickaxe shovel axe кирка топор инструмент");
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
        void start(MultiPlayerGameMode mode,BlockPos pos) {
            var game=Minecraft.getInstance();
            var p=game.player;
            if (owner!=null) restore(game);
            if (!ready(p) || p.isUsingItem() || game.gui.screen()!=null) return;
            var state=game.level.getBlockState(pos);
            if (state.getDestroySpeed(game.level,pos)<=0) return;
            var bag=p.getInventory();
            original=bag.getSelectedSlot();
            int best=original;
            float fastest=speed(bag.getSelectedItem(),state);
            for (int i=0;i<36;i++) {
                if (i==original || !sources.on(i<9?0:1)) continue;
                var stack=bag.getItem(i);
                if (stack.isEmpty()) continue;
                float rate=speed(stack,state);
                if (rate>fastest) { best=i; fastest=rate; }
            }
            if (best==original) return;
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
            if (owner!=null && (owner!=game.player || game.gameMode==null || !game.gameMode.isDestroying()
                    || game.gui.screen()!=null || !game.options.keyAttack.isDown())) restore(game);
        }
        @Override void switched() { if (!enabled) closed(); }
        @Override void closed() { if (owner!=null) restore(Minecraft.getInstance()); }
    }

    static final class Refill extends InventoryHelper {
        final Options hands=add(new Options("hands",names("Main hand","Off hand"),icons(MenuIcon.HANDS,MenuIcon.HOTBAR),true,true));
        private ItemStack last;
        private int slot;
        Refill() {
            super("auto_refill","Auto Refill",MenuIcon.BLOCK,"Refill a stack after placing its last block.","restock blocks пополнение блоки");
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
            super("lock_slots","Lock Slots",MenuIcon.LOCK,"Alt + click a slot to protect it from Q and Ctrl + Q.","drop lock защита выброс блокировка слотов");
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
        void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
            if (mask==0) return;
            int accent=HudTag.accent(HudSettings.style());
            var slots=screen.getMenu().slots;
            for (int i=0;i<slots.size();i++) {
                var s=slots.get(i);
                if (locked(index(screen,s))) mark(g,s.x,s.y,accent,1);
            }
        }
        private static void mark(GuiGraphicsExtractor g,int x,int y,int accent,double alpha) {
            g.fill(x-1,y-1,x+7,y+8,Quads.fade(0x141416,alpha*.94));
            int color=Quads.fade(accent,alpha);
            g.fill(x,y+3,x+6,y+7,color);
            g.fill(x+1,y+1,x+2,y+3,color);
            g.fill(x+4,y+1,x+5,y+3,color);
            g.fill(x+2,y,x+4,y+1,color);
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
        if (this instanceof Locks && active) {
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(x,y).scale(3,3);
            Locks.mark(g,3,3,accent,opacity);
            pose.popMatrix();
        }
        if (!HudText.ready()) return;
        note.follow(true);
        note.draw(g,icon,Lang.of(this instanceof Locks?"Alt + Click":title),null,accent,HudPaint.ink(style.light()),
                TrackerDialog.W*.5f,Menu.STAGE_Y+24,1.15f,opacity,(float)IconMotion.arch(t/4));
    }
}
