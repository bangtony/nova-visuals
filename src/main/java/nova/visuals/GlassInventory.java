package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Glass behind the slots of the two player inventories. Minecraft keeps ownership of the slots and input. */
final class GlassInventory extends Panel {
    private static final int TOP=2,X=8,Y=84,STEP=18,BAR=142;
    private static final int CREATIVE_X=9,CREATIVE_BAR=112,TRASH_X=173;
    private final Tint color=add(new Tint("color"));
    private final Slider radius=add(new Slider("radius","Corner radius"," px",2,10,7,1));

    private final Options tips=add(new Options("tips",names("Glass tooltips"),icons(MenuIcon.CHAT),true));

    GlassInventory() {
        super("glass_inventory","Glass inventory",MenuIcon.INVENTORY,
                "Give the inventory screen rounded slots and highlight the item under the cursor in your color.",
                "inventory screen slots armor crafting hotbar инвентарь слоты броня крафт хотбар інвентар комірки");
    }

    void sheet(GuiGraphicsExtractor g,int x,int y,int width,int height,boolean light,double opacity) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y);
        TrackerGlass.sheet(pose,width,height,radius.value,opacity,light);
        pose.popMatrix();
    }

    boolean tooltips() { return enabled && tips.on(0); }

    void tooltip(GuiGraphicsExtractor g,int x,int y,int w,int h,double opacity) {
        // Vanilla text and server lore use colors chosen for a dark background.
        int padX=Math.clamp(Math.min(x,g.guiWidth()-x-w),3,6);
        int padY=Math.clamp(Math.min(y,g.guiHeight()-y-h),3,5);
        g.nextStratum();
        sheet(g,x-padX,y-padY,w+2*padX,h+2*padY,false,opacity);
        g.nextStratum();
    }

    private static int ink(boolean light,double opacity) {
        return (int)Math.round((light?20:15)*opacity)<<24|HudPaint.ink(light);
    }

    private static int x(int i) { return X+i%9*STEP; }
    private static int y(int i) { return i<27?Y+i/9*STEP:BAR; }

    private void storage(GuiGraphicsExtractor g,boolean light,double opacity) {
        sheet(g,4,Y-2,168,56,light,opacity);
        sheet(g,4,BAR-2,168,20,light,opacity);
        g.nextStratum();
        int tint=ink(light,opacity);
        for (int i=0;i<36;i++) TrackerGlass.tile(g.pose(),x(i),y(i),16,16,false,tint);
    }

    void background(GuiGraphicsExtractor g,int left,int top) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(left,top);
        boolean light=HudSettings.style().light();
        int tint=ink(light,1);
        g.nextStratum();
        sheet(g,4,TOP,168,78,light,1);
        storage(g,light,1);
        TrackerGlass.tile(pose,26,8,49,70,false,tint);
        for (int i=0;i<4;i++) {
            TrackerGlass.tile(pose,8,8+STEP*i,16,16,false,tint);
            TrackerGlass.tile(pose,98+STEP*(i%2),18+STEP*(i/2),16,16,false,tint);
        }
        TrackerGlass.tile(pose,77,62,16,16,false,tint);
        TrackerGlass.tile(pose,154,28,16,16,false,tint);
        // The small arrow between the crafting grid and its result, in game pixels.
        int arrow=0xd0000000|HudPaint.ink(light);
        g.fill(138,35,148,37,arrow);
        for (int i=0;i<3;i++) {
            g.fill(143+i,32+i,145+i,33+i,arrow);
            g.fill(143+i,39-i,145+i,40-i,arrow);
        }
        pose.popMatrix();
        g.nextStratum();
    }

    /** Creative uses three storage rows on the player tab and five rows in the catalogue. */
    void creative(GuiGraphicsExtractor g,int left,int top,boolean player) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(left,top);
        boolean light=HudSettings.style().light();
        int tint=ink(light,1);
        g.nextStratum();
        if (player) {
            sheet(g,53,4,72,47,light,1);
            sheet(g,34,18,18,20,light,1);
            sheet(g,1,52,193,80,light,1);
        } else sheet(g,1,3,193,129,light,1);
        g.nextStratum();
        if (player) {
            TrackerGlass.tile(pose,73,6,32,43,false,tint);
            for (int i=0;i<4;i++) TrackerGlass.tile(pose,54+i/2*54,6+i%2*27,16,16,false,tint);
            TrackerGlass.tile(pose,35,20,16,16,false,tint);
            int warning=HudPaint.warning(light);
            TrackerGlass.tile(pose,TRASH_X,CREATIVE_BAR,16,16,false,0x27000000|warning);
            pose.pushMatrix();
            pose.translate(TRASH_X+8,CREATIVE_BAR+8).rotate((float)(Math.PI/4));
            g.fill(-6,-1,6,1,0xff000000|warning);
            g.fill(-1,-6,1,6,0xff000000|warning);
            pose.popMatrix();
        }
        for (int x=CREATIVE_X;x<CREATIVE_X+9*STEP;x+=STEP) {
            for (int y=player?54:18;y<=90;y+=STEP) TrackerGlass.tile(pose,x,y,16,16,false,tint);
            TrackerGlass.tile(pose,x,CREATIVE_BAR,16,16,false,tint);
        }
        pose.popMatrix();
        g.nextStratum();
    }

    void tab(GuiGraphicsExtractor g,int x,int y,boolean top,boolean selected) {
        // The game offsets the centre of the icon by one pixel towards the panel.
        int left=x+1,upper=y+(top?5:3);
        boolean light=HudSettings.style().light();
        sheet(g,left,upper,24,24,light,1);
        double mx=Slots.mouseX()-left,my=Slots.mouseY()-upper;
        boolean hovered=mx>=0 && mx<24 && my>=0 && my<24;
        int tint=selected?0xff000000|color.rgb():hovered?0x40000000|color.rgb():ink(light,1);
        TrackerGlass.tile(g.pose(),left+1,upper+1,22,22,selected,tint);
    }

    void scroll(GuiGraphicsExtractor g,int center,int y,int h,int top,boolean disabled) {
        int ink=HudPaint.ink(HudSettings.style().light());
        TrackerGlass.tile(g.pose(),center-2,top+18,4,110,false,0x20000000|ink);
        TrackerGlass.tile(g.pose(),center-3,y,6,h,false,disabled?0x40000000|ink:0xff000000|color.rgb());
    }

    private ItemStack book;
    void book(GuiGraphicsExtractor g,int x,int y,int w,int h,boolean focused) {
        if (book==null) book=new ItemStack(Items.KNOWLEDGE_BOOK);
        TrackerGlass.tile(g.pose(),x,y,w,h,focused,focused?0xff000000|color.rgb():ink(HudSettings.style().light(),1));
        g.fakeItem(book,x+(w-16)/2,y+(h-16)/2);
    }

    /** Vanilla starts at topPos. Move the entire column and keep compact effect tooltips under the pointer. */
    void effects(EffectsInInventory effects,GuiGraphicsExtractor g,int mouseX,int mouseY) {
        var pose=g.pose();
        pose.pushMatrix();
        try {
            pose.translate(0,TOP);
            effects.extractRenderState(g,mouseX,mouseY-TOP);
        } finally {
            pose.popMatrix();
        }
    }

    void effect(GuiGraphicsExtractor g,int x,int y,int w,int h,boolean ambient) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y);
        // Like the scoreboard, keep the game's white text legible on either theme.
        TrackerGlass.scoreboard(pose,w,h,radius.value,1);
        if (ambient) TrackerGlass.tile(pose,3,3,26,26,true,0xff000000|color.rgb());
        pose.popMatrix();
    }

    private void outline(GuiGraphicsExtractor g,int x,int y,double opacity) {
        TrackerGlass.tile(g.pose(),x-1,y-1,18,18,true,(int)Math.round(opacity*255)<<24|color.rgb());
    }

    void highlight(GuiGraphicsExtractor g,Slot slot,boolean creative) {
        if (slot!=null && slot.isHighlightable()) {
            if (creative && slot.x==TRASH_X && slot.y==CREATIVE_BAR)
                TrackerGlass.tile(g.pose(),slot.x-1,slot.y-1,18,18,true,0xff000000|HudPaint.warning(HudSettings.style().light()));
            else outline(g,slot.x,slot.y,1);
        }
    }

    // The preview uses the same four rows, without a second player model.
    private static final class Samples {
        static final int[] POS={0,1,3,7,11,12,16,17,18,22,25,27,28,29,30,31,32,34,35};
        static final ItemStack[] STACKS={
            new ItemStack(Items.OAK_LOG,32),new ItemStack(Items.COBBLESTONE,64),new ItemStack(Items.CRAFTING_TABLE),
            new ItemStack(Items.TORCH,48),new ItemStack(Items.DIAMOND,5),new ItemStack(Items.IRON_INGOT,24),
            new ItemStack(Items.BOW),new ItemStack(Items.ARROW,32),new ItemStack(Items.WATER_BUCKET),
            new ItemStack(Items.ELYTRA),new ItemStack(Items.FIREWORK_ROCKET,64),new ItemStack(Items.NETHERITE_SWORD),
            new ItemStack(Items.DIAMOND_PICKAXE),new ItemStack(Items.ENDER_PEARL,12),new ItemStack(Items.GOLDEN_APPLE,4),
            new ItemStack(Items.COOKED_BEEF,16),new ItemStack(Items.GRASS_BLOCK,32),new ItemStack(Items.POTION),
            new ItemStack(Items.TOTEM_OF_UNDYING)};
    }
    private HudItems samples;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!InventoryHud.numbers()) return;
        if (samples==null) samples=new HudItems(Samples.POS.length);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(TrackerDialog.W*.5f,Menu.STAGE_Y+STAGE_H*.5f).scale(2.2f).translate(-88,-121);
        g.nextStratum();
        storage(g,style.light(),opacity);
        int focus=Samples.POS[(int)(System.nanoTime()/900_000_000L%Samples.POS.length)];
        outline(g,x(focus),y(focus),opacity);
        g.nextStratum();
        for (int i=0;i<Samples.POS.length;i++) {
            int pos=Samples.POS[i];
            Slots.item(g,samples,i,Samples.STACKS[i],x(pos),y(pos),1,opacity);
        }
        g.nextStratum();
        for (int i=0;i<Samples.POS.length;i++) {
            int pos=Samples.POS[i];
            Slots.count(g,x(pos),y(pos),Samples.STACKS[i].getCount(),opacity);
        }
        pose.popMatrix();
    }
    @Override void previewClosed() { samples=null; }
    @Override void switched() { if (!enabled) book=null; }
    @Override void closed() { book=null; previewClosed(); }
}
