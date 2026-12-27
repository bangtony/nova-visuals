package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

/** What several features put on the slots of an open window, and the buttons beside it. Main thread. */
final class Slots {
    private static final VarHandle LEFT,TOP,WIDTH,HOVERED;
    private static final MethodHandle CLICK;
    static {
        try {
            var type=AbstractContainerScreen.class;
            var lookup=MethodHandles.privateLookupIn(type,MethodHandles.lookup());
            LEFT=lookup.findVarHandle(type,"leftPos",int.class);
            TOP=lookup.findVarHandle(type,"topPos",int.class);
            WIDTH=lookup.findVarHandle(type,"imageWidth",int.class);
            HOVERED=lookup.findVarHandle(type,"hoveredSlot",Slot.class);
            CLICK=lookup.findVirtual(type,"slotClicked",MethodType.methodType(void.class,Slot.class,int.class,int.class,ContainerInput.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot reach the slots of a window",e);
        }
    }
    private Slots() {}

    static int left(AbstractContainerScreen<?> screen) { return (int)LEFT.get(screen); }
    static int top(AbstractContainerScreen<?> screen) { return (int)TOP.get(screen); }
    static int width(AbstractContainerScreen<?> screen) { return (int)WIDTH.get(screen); }
    static Slot hovered(AbstractContainerScreen<?> screen) { return (Slot)HOVERED.get(screen); }
    /** The same as a click of the player on this slot. */
    static void click(AbstractContainerScreen<?> screen,Slot slot,int button,ContainerInput input) {
        try { CLICK.invoke(screen,slot,slot.index,button,input); }
        catch (Throwable e) { throw new IllegalStateException("Cannot click a slot",e); }
    }
    /** The cursor in pixels of the game. */
    static double mouseX() {
        var game=Minecraft.getInstance();
        return game.mouseHandler.getScaledXPos(game.getWindow());
    }
    static double mouseY() {
        var game=Minecraft.getInstance();
        return game.mouseHandler.getScaledYPos(game.getWindow());
    }
    /** Whether the slot belongs to the bag of the player and not to the opened thing. */
    static boolean own(Slot slot) { return slot.container==Minecraft.getInstance().player.getInventory(); }

    /** Before the items. The pose begins at the corner of the window. */
    static void behind(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        if (Panels.AUCTION_HELPER.effective()) Panels.AUCTION_HELPER.behind(screen,g);
    }
    /** Above the items and below the hints. */
    static void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        if (Panels.KIT_COLLECTOR.effective()) Panels.KIT_COLLECTOR.front(screen,g);
        if (Panels.AUCTION_HELPER.effective()) Panels.AUCTION_HELPER.front(screen,g);
        if (Panels.SLOT_TIMER.effective()) Panels.SLOT_TIMER.front(screen,g);
        if (Panels.LOCK_SLOTS.enabled) Panels.LOCK_SLOTS.front(screen,g);
    }
    /** The last button of the mouse went down on one of our cards. */
    private static boolean held;
    /** Every click beside the slots. The other buttons of the mouse do nothing on a card. */
    static boolean clicked(AbstractContainerScreen<?> screen,net.minecraft.client.input.MouseButtonEvent event) {
        if (Panels.LOCK_SLOTS.enabled && Panels.LOCK_SLOTS.click(screen,event)) return held=true;
        double x=event.x(),y=event.y();
        boolean left=event.button()==com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        return held=Panels.KIT_COLLECTOR.effective() && (left?Panels.KIT_COLLECTOR.clicked(screen,x,y):Panels.KIT_COLLECTOR.over(screen,x,y))
                || Panels.AUCTION_HELPER.effective() && (left?Panels.AUCTION_HELPER.clicked(screen,x,y):Panels.AUCTION_HELPER.over(screen,x,y));
    }
    /** The game throws away what the cursor holds when the button comes up outside of the window. Not on our cards. */
    static boolean released() {
        boolean ours=held;
        held=false;
        return ours;
    }

    /** An item of 16 pixels with its corner at x and y, as pale as wanted. */
    static void item(GuiGraphicsExtractor g,HudItems models,int place,ItemStack stack,float x,float y,float zoom,double opacity) {
        int alpha=(int)Math.round(255*opacity);
        if (alpha<=0 || stack.isEmpty()) return;
        var game=Minecraft.getInstance();
        game.gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(
                new Matrix3x2f(g.pose()).translate(x,y).scale(zoom),models.get(place,stack,game.player,alpha),0,0,null));
    }

    /** The number of items as Inventory shows it, on the slot whose corner is at x and y. Only after InventoryHud.numbers(). */
    static void count(GuiGraphicsExtractor g,float x,float y,int n,double opacity) {
        int alpha=(int)Math.round(255*opacity);
        if (n<2 || alpha<=0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x+8,y+8).scale(.58f,.58f);
        InventoryHud.number(g,Math.min(n,99),alpha);
        pose.popMatrix();
    }

    /** A card of glass beside the window that one can click. Its place is in pixels of the whole screen. */
    static final class Button {
        private final HudTag tag=new HudTag();
        private float hover,left,top,right,bottom;
        private long last;
        boolean draw(GuiGraphicsExtractor g,MenuIcon icon,String words,float cx,float y,boolean visible,boolean active,double mouseX,double mouseY) {
            if (!HudText.ready() || !tag.follow(visible)) {
                right=left;
                return false;
            }
            long now=System.nanoTime();
            double dt=Math.clamp((now-last)*1e-9,0.,.1);
            last=now;
            hover=HudText.toward(hover,active && inside(mouseX,mouseY),dt,.12,.16);
            var style=HudSettings.style();
            float over=HudText.smooth(hover),s=scale(g)*(1+.04f*over),wide=tag.half(words,null)*2*s;
            left=cx-wide*.5f;
            right=visible && active?cx+wide*.5f:left;
            top=y;
            bottom=y+HudTag.H*s;
            tag.draw(g,icon,words,null,HudTag.accent(style),Wings.mix(HudPaint.ink(style.light()),HudTag.accent(style),over),cx,y,s,active?1:.6,0);
            return true;
        }
        static float scale(GuiGraphicsExtractor g) { return EnemyHud.unit(g.guiWidth(),g.guiHeight())*.95f; }
        boolean inside(double x,double y) { return x>=left && x<right && y>=top && y<bottom; }
        void rest() {
            tag.rest();
            hover=0;
            right=left;
        }
    }
}
