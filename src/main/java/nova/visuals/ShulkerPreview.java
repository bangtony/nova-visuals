package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.TooltipDisplay;

/** A read-only view of the container component on the hovered stack. */
final class ShulkerPreview extends Panel {
    static final Identifier GLASS=Identifier.fromNamespaceAndPath("nova_visuals","shulker_preview");
    private static final int COLS=9,ROWS=3,SIZE=COLS*ROWS,CELL=18;
    private final Options options=add(new Options("show",names("Only with Shift","Item counts"),
            icons(MenuIcon.KEYBOARD,MenuIcon.INVENTORY),false,true));

    ShulkerPreview() {
        super("shulker_preview","Shulker Preview",MenuIcon.CHEST,
                "Hover over a shulker box to see the slots shared by the server.",
                "shulker box container contents inventory tooltip шалкер содержимое інвентар");
    }

    // The public overload accepts only vanilla tooltip images. Schedule our
    // component in the same deferred pass so it cannot cover other tooltips.
    private static final MethodHandle DEFER=defer();
    private static MethodHandle defer() {
        try {
            var type=GuiGraphicsExtractor.class;
            return MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVirtual(type,"setTooltipForNextFrameInternal",
                    MethodType.methodType(void.class,Font.class,List.class,int.class,int.class,
                            ClientTooltipPositioner.class,Identifier.class,boolean.class,boolean.class));
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    private ItemContainerContents source;
    private Grid cached;

    boolean show(Slot slot,GuiGraphicsExtractor g,Font font,List<Component> lines,int x,int y,boolean spacing) {
        if (DEFER==null || slot==null || lines.isEmpty() || !effective()) return false;
        ItemStack stack=slot.getItem();
        if (!stack.is(ItemTags.SHULKER_BOXES) || options.on(0) && !Minecraft.getInstance().hasShiftDown()) return false;
        var display=stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY,TooltipDisplay.DEFAULT);
        if (display.hideTooltip() || !display.shows(DataComponents.CONTAINER) || stack.has(DataComponents.CONTAINER_LOOT)) return false;
        var contents=stack.get(DataComponents.CONTAINER);
        if (contents==null || contents.size()==0 || contents.size()>SIZE) return false;
        if (contents!=source || cached.counts()!=options.on(1)) {
            var items=NonNullList.withSize(SIZE,ItemStack.EMPTY);
            contents.copyInto(items);
            cached=new Grid(items,options.on(1));
            source=contents;
        }
        var parts=new ArrayList<ClientTooltipComponent>(lines.size()+1);
        for (var line:lines) {
            if (!parts.isEmpty() && line.getContents() instanceof TranslatableContents text
                    && (text.getKey().equals("item.container.item_count") || text.getKey().equals("item.container.more_items"))) continue;
            parts.add(ClientTooltipComponent.create(line.getVisualOrderText()));
        }
        parts.add(1,cached);
        try {
            DEFER.invoke(g,font,parts,x,y,DefaultTooltipPositioner.INSTANCE,GLASS,false,spacing);
            return true;
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot schedule shulker preview",failure);
        }
    }

    @Override void switched() { source=null; cached=null; }

    private record Grid(List<ItemStack> items,boolean counts) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return COLS*CELL; }
        @Override public int getHeight(Font font) { return ROWS*CELL+4; }
        @Override public void extractImage(Font font,int x,int y,int w,int h,GuiGraphicsExtractor g) {
            draw(g,font,x,y+1,null,1.);
        }
        void draw(GuiGraphicsExtractor g,Font font,int x,int y,HudItems preview,double opacity) {
            boolean numbers=counts && InventoryHud.numbers();
            int shade=(int)Math.round(opacity*21)<<24 | HudPaint.ink(false);
            for (int i=0;i<SIZE;i++)
                TrackerGlass.tile(g.pose(),x+i%COLS*CELL+1,y+i/COLS*CELL+1,16,16,false,shade);
            g.nextStratum();
            for (int i=0;i<SIZE;i++) {
                int left=x+i%COLS*CELL,top=y+i/COLS*CELL;
                ItemStack stack=items.get(i);
                if (stack.isEmpty()) continue;
                if (preview==null) {
                    g.item(stack,left+1,top+1,i);
                    boolean vanilla=counts && (!numbers || stack.getCount()>99);
                    g.itemDecorations(font,stack,left+1,top+1,vanilla?null:"");
                } else {
                    Slots.item(g,preview,i,stack,left+1,top+1,1,opacity);
                }
                if (numbers && stack.getCount()<=99) Slots.count(g,left+1,top+1,stack.getCount(),opacity);
            }
        }
    }

    private HudItems models;
    private Grid example;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (models==null) {
            models=new HudItems(SIZE);
            var items=NonNullList.withSize(SIZE,ItemStack.EMPTY);
            items.set(0,new ItemStack(Items.DIAMOND_SWORD));
            items.set(1,new ItemStack(Items.DIAMOND_PICKAXE));
            items.set(4,new ItemStack(Items.GOLDEN_APPLE,8));
            items.set(8,new ItemStack(Items.TOTEM_OF_UNDYING));
            items.set(10,new ItemStack(Items.ENDER_PEARL,16));
            items.set(13,new ItemStack(Items.OBSIDIAN,32));
            items.set(18,new ItemStack(Items.WATER_BUCKET));
            items.set(26,new ItemStack(Items.FIREWORK_ROCKET,64));
            example=new Grid(items,options.on(1));
        }
        if (example.counts()!=options.on(1)) example=new Grid(example.items(),options.on(1));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((TrackerDialog.W-COLS*CELL*3)/2f,Menu.STAGE_Y+(STAGE_H-ROWS*CELL*3)/2f).scale(3,3);
        Panels.GLASS_INVENTORY.sheet(g,-6,-5,COLS*CELL+12,ROWS*CELL+10,false,opacity);
        g.nextStratum();
        example.draw(g,Minecraft.getInstance().font,0,0,models,opacity);
        pose.popMatrix();
    }
    @Override void previewClosed() { models=null; example=null; }
}
