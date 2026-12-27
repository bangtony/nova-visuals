package nova.visuals;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3x2f;

/** The hotbar of the game on glass. Every slot stays where Minecraft has it, so the hearts and other mods still fit around it. */
final class HotbarHud extends Panel {
    private static final int W=182,H=22,OFFHAND=9;
    private static final int[] SAMPLE_SLOTS={0,3,4,8,6,2};
    private static final Identifier ATTACK=Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_background"),
            ATTACK_READY=Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_progress");

    private final Tint color=add(new Tint("color"));
    private final Slider lift=add(new Slider("lift","Edge gap"," px",0,8,3,1));
    private final Slider radius=add(new Slider("radius","Corner radius"," px",2,11,7,1));

    private final HudItems items=new HudItems(10),samples=new HudItems(10);
    private final ItemStack[] row=new ItemStack[10];

    HotbarHud() {
        super("hotbar","Hotbar",MenuIcon.HOTBAR,
                "Put the hotbar and the second hand on widget glass, with rounded slots and the selected one in your color.",
                "hotbar slots items offhand second hand selection bar хотбар слоти предмети панель рука швидкий доступ слоты");
    }

    // ---- The game ----
    private GuiGraphicsExtractor lifted;
    private int by;
    void lift(GuiGraphicsExtractor g) {
        by=lift.value;
        lifted=g;
        g.pose().translate(0,-by);
    }
    /** Where the choice is on its way to this slot, for the hotbar and the inventory on the screen. */
    static float place(int slot) {
        return !SmoothUi.enabled?SmoothUi.place(slot,SmoothUi.INIT[0]):SmoothUi.hotbarActive()?SmoothUi.place(slot,SmoothUi.values[0]):slot;
    }
    int color() { return color.rgb()&0xffffff; }
    /** How far the hotbar stands above the edge of the screen. */
    int edge() { return lift.value; }
    /** Always takes back exactly what lift has done. */
    void lower() {
        if (lifted==null) return;
        lifted.pose().translate(0,by);
        lifted=null;
    }

    /** How many slots have been drawn for the first time. */
    private int warmed;
    /** One item in a frame, right below the same item in the hotbar of the game, so nobody sees it and no frame is long. */
    private boolean warm(GuiGraphicsExtractor g,Player player,boolean left) {
        while (warmed<10 && row[warmed].isEmpty()) warmed++;
        if (warmed==10) return true;
        int i=warmed++;
        var matrix=new Matrix3x2f(g.pose()).translate(g.guiWidth()/2-W/2+at(i,left?-29:W+7),g.guiHeight()-H+3);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(matrix,items.get(i,row[i],player,255),0,0,null));
        g.nextStratum();
        return false;
    }

    /** False while something is not ready yet. Then the game draws its own hotbar. */
    boolean show(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if (!(mc.getCameraEntity() instanceof Player player) || !InventoryHud.numbers()) return false;
        var bag=player.getInventory();
        for (int i=0;i<9;i++) row[i]=bag.getItem(i);
        row[OFFHAND]=player.getOffhandItem();
        boolean left=player.getMainArm()==HumanoidArm.RIGHT;
        if (!warm(g,player,left)) return false;
        int slot=bag.getSelectedSlot();
        float place=place(slot);

        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(g.guiWidth()/2-W/2,g.guiHeight()-H);
        draw(g,items,player,place,left,delta.getGameTimeDeltaPartialTick(false),1);
        if (Patches.charge(mc.options.attackIndicator())==AttackIndicatorStatus.HOTBAR && mc.player!=null) {
            float ready=mc.player.getAttackStrengthScale(0);
            if (ready<1) {
                int x=left?W+6:-22,high=(int)(ready*19);
                g.blitSprite(RenderPipelines.GUI_TEXTURED,ATTACK,x,2,18,18);
                g.blitSprite(RenderPipelines.GUI_TEXTURED,ATTACK_READY,18,18,0,18-high,x,2+18-high,18,high);
            }
        }
        pose.popMatrix();
        java.util.Arrays.fill(row,null);
        return true;
    }

    /** The same hotbar with these items in the window of another feature. */
    void stage(GuiGraphicsExtractor g,HudItems models,ItemStack[] bag,float place,float x,float y,float s,double opacity) {
        if (!InventoryHud.numbers()) return;
        System.arraycopy(bag,0,row,0,10);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(s,s);
        draw(g,models,null,place,true,0,opacity);
        pose.popMatrix();
        java.util.Arrays.fill(row,null);
    }

    /** The upper left corner of the slots is at 0. */
    private void draw(GuiGraphicsExtractor g,HudItems models,Player player,float place,boolean left,float partial,double opacity) {
        var style=HudSettings.style();
        boolean light=style.light(),second=!row[OFFHAND].isEmpty();
        int alpha=(int)Math.round(255*opacity),slot=(int)Math.round((light?20:15)*opacity)<<24|HudPaint.ink(light);
        int hand=left?-29:W+7;
        var pose=g.pose();
        g.nextStratum();
        TrackerGlass.sheet(pose,W,H,radius.value,opacity,light);
        if (second) {
            pose.pushMatrix();
            pose.translate(hand,0);
            TrackerGlass.sheet(pose,H,H,radius.value,opacity,light);
            pose.popMatrix();
        }
        g.nextStratum();
        for (int i=0;i<9;i++) TrackerGlass.tile(pose,2+20*i,2,18,18,false,slot);
        if (second) TrackerGlass.tile(pose,hand+2,2,18,18,false,slot);
        pose.pushMatrix();
        pose.translate(20*place,0);
        TrackerGlass.tile(pose,1,1,20,20,true,alpha<<24|color.rgb());
        pose.popMatrix();
        g.nextStratum();
        var gui=Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState;
        for (int i=0;i<10;i++) {
            var stack=row[i];
            if (stack.isEmpty()) continue;
            var matrix=new Matrix3x2f(pose).translate(at(i,hand),3);
            // A new item is squeezed for a moment, like in the game.
            float pop=stack.getPopTime()-partial;
            if (pop>0) {
                float s=1+pop/5;
                matrix.translate(8,12).scale(1/s,(s+1)*.5f).translate(-8,-12);
            }
            gui.addItem(new GuiItemRenderState(matrix,models.get(i,stack,player,alpha),0,0,null));
        }
        g.nextStratum();
        for (int i=0;i<10;i++) {
            var stack=row[i];
            if (stack.isEmpty()) continue;
            int x=at(i,hand),count=stack.getCount();
            // The game adds the wear and the cooldown. The number is ours.
            if (player!=null) g.itemDecorations(Minecraft.getInstance().font,stack,x,3,count==1?null:"");
            if (count>1) {
                pose.pushMatrix();
                pose.translate(x+8,11).scale(.58f,.58f);
                InventoryHud.number(g,count,alpha);
                pose.popMatrix();
            }
        }
    }
    private static int at(int i,int hand) { return i==OFFHAND?hand+3:3+20*i; }

    // ---- The window ----
    /** Not before the window opens: the items have to exist. */
    private static final class Samples {
        static final ItemStack[] ALL={new ItemStack(Items.NETHERITE_SWORD),new ItemStack(Items.BOW),new ItemStack(Items.ENDER_PEARL,16),ItemStack.EMPTY,
                new ItemStack(Items.COOKED_BEEF,48),new ItemStack(Items.WATER_BUCKET),ItemStack.EMPTY,new ItemStack(Items.TORCH,64),new ItemStack(Items.TOTEM_OF_UNDYING),
                new ItemStack(Items.GOLDEN_APPLE,53)};
    }
    private long last;
    private float place;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!InventoryHud.numbers()) return;
        long now=System.nanoTime();
        int slot=SAMPLE_SLOTS[(int)(now/950_000_000L%SAMPLE_SLOTS.length)];
        float dt=Math.clamp((now-last)*1e-9f,0f,.1f);
        last=now;
        place+=(slot-place)*(float)-Math.expm1(-dt*SmoothUi.INIT[0]);
        System.arraycopy(Samples.ALL,0,row,0,10);
        float s=3;
        var pose=g.pose();
        pose.pushMatrix();
        // The second hand belongs to the picture, so both together are in the middle.
        pose.translate(TrackerDialog.W*.5f-(W-29)*.5f*s,Menu.STAGE_Y+(STAGE_H-H*s)*.5f).scale(s,s);
        draw(g,samples,null,place,true,0,opacity);
        pose.popMatrix();
    }
    @Override void previewClosed() { samples.clear(); }
    private void forget() {
        items.clear();
        warmed=0;
    }
    @Override void switched() { if (!enabled) forget(); }
    @Override void closed() {
        forget();
        samples.clear();
    }
}