package nova.visuals;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3x2f;

/** One key throws an ender pearl, the way the game does it with the mouse, and brings the previous slot back. */
final class ClickPearl extends Panel {
    private static final int SWITCH_BACK=0,OFFHAND=1,NOTIFY=2;

    final Key key=add(new Key("key","Throw key",0));
    final Options options=add(new Options("options",names("Switch back","Off hand","Notify"),
            icons(MenuIcon.SWAP,MenuIcon.HANDS,MenuIcon.BELL),true,true,true));

    /** The slot to come back to, and the one of the pearls. */
    private int back=-1,thrown;

    ClickPearl() {
        super("click_pearl","Click Pearl",MenuIcon.QUICK_PEARL,
                "Throw an ender pearl from the hotbar or the off hand with one key, and hold your previous item again.",
                "clickpearl pearl throw ender hotkey keybind жемчуг перл перлина бросок кинути кликперл");
    }

    @Override void switched() { closed(); }
    @Override void closed() { back=-1; }

    @Override void tick(Minecraft game) {
        if (back<0) return;
        var player=game.player;
        // Whoever has turned the wheel meanwhile keeps the new slot.
        if (player!=null && player.getInventory().getSelectedSlot()==thrown) player.getInventory().setSelectedSlot(back);
        back=-1;
    }

    @Override void pressed(Key pressed) {
        var game=Minecraft.getInstance();
        var player=Helper.player(game);
        if (player==null || game.gameMode==null || player.isSpectator() || player.isHandsBusy() || game.gameMode.isDestroying()) return;
        var bag=player.getInventory();
        boolean second=options.on(OFFHAND) && player.getOffhandItem().is(Items.ENDER_PEARL);
        int found=-1,now=bag.getSelectedSlot();
        // The pearls in the hand come first, then the others from the left.
        if (!second) for (int i=-1;i<9 && found<0;i++) if (bag.getItem(i<0?now:i).is(Items.ENDER_PEARL)) found=i<0?now:i;
        if (!second && found<0) {
            tell("No pearls in the hotbar",null,false);
            return;
        }
        var pearls=second?player.getOffhandItem():bag.getItem(found);
        if (player.getCooldowns().isOnCooldown(pearls)) {
            tell("Not ready yet",Lang.unit(String.format(Locale.ROOT,"%.1f s",CooldownHud.left(player,pearls))),false);
            return;
        }
        if (!second && found!=now) {
            // After a second throw within one tick the first slot is still the one to come back to.
            if (options.on(SWITCH_BACK) && back<0) back=now;
            thrown=found;
            bag.setSelectedSlot(found);
        }
        if (use(game,player,second?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND)) tell("Pearl thrown",Lang.with("{0} left",count(player)),true);
    }
    /** As in the game: the hand only moves when the item has been used. */
    private static boolean use(Minecraft game,LocalPlayer player,InteractionHand hand) {
        var swing=player.getItemInHand(hand).getInteractAnimation();
        if (!(game.gameMode.useItem(player,hand) instanceof InteractionResult.Success success)) return false;
        if (success.swingSource()==InteractionResult.SwingSource.PREDICTED) player.swing(hand,swing,false);
        player.itemUsed(hand);
        return true;
    }
    private static int count(LocalPlayer player) {
        int sum=player.getOffhandItem().is(Items.ENDER_PEARL)?player.getOffhandItem().getCount():0;
        for (int i=0;i<9;i++) if (player.getInventory().getItem(i).is(Items.ENDER_PEARL)) sum+=player.getInventory().getItem(i).getCount();
        return sum;
    }
    private void tell(String what,String value,boolean calm) { if (options.on(NOTIFY)) NotificationsHud.done(icon,title,what,value,calm); }

    // ---- The window ----
    /** Not before the window opens: the items have to exist. */
    private static final class Samples {
        static final ItemStack PEARL=new ItemStack(Items.ENDER_PEARL);
        static ItemStack[] bag(int pearls,boolean second) {
            return new ItemStack[]{new ItemStack(Items.NETHERITE_SWORD),new ItemStack(Items.BOW),ItemStack.EMPTY,new ItemStack(Items.COOKED_BEEF,48),
                    second?ItemStack.EMPTY:new ItemStack(Items.ENDER_PEARL,pearls),new ItemStack(Items.WATER_BUCKET),ItemStack.EMPTY,new ItemStack(Items.TORCH,64),
                    ItemStack.EMPTY,second?new ItemStack(Items.ENDER_PEARL,pearls):new ItemStack(Items.TOTEM_OF_UNDYING)};
        }
        static final ItemStack[][] ALL={bag(16,false),bag(15,false),bag(16,true),bag(15,true)};
    }
    private static final double ROUND=3.8,PRESS=.95;
    private static final int SLOT=4;
    private static final float S=2.6f;
    private HudItems models;
    private final HudTag note=new HudTag();
    private double time;
    private float place;
    private long last;

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            place=0;
            note.rest();
        }
        double dt=Math.clamp((now-last)*1e-9,0.,.05);
        time+=dt;
        last=now;
        if (!HudText.ready()) return;
        if (models==null) models=new HudItems(11);
        double t=time%ROUND,since=t-PRESS;
        // Every second throw comes from the off hand, when that is allowed.
        boolean second=options.on(OFFHAND) && (int)(time/ROUND)%2==1,gone=since>=0;
        int slot=!second && gone && (!options.on(SWITCH_BACK) || since<.42) && t<ROUND-.35?SLOT:0;
        place+=(slot-place)*(float)-Math.expm1(-dt*22);
        float x=TrackerDialog.W*.5f-(182-29)*.5f*S,y=Menu.STAGE_Y+STAGE_H-22*S-22;
        Panels.HOTBAR.stage(g,models,Samples.ALL[(second?2:0)+(gone?1:0)],place,x,y,S,opacity);
        String name=key.code==0?"Key":ShortcutDialog.key(key.code);
        note.follow(options.on(NOTIFY) && since>.18 && since<2.1);
        HelperStage.cap(g,opacity,style,name,Menu.STAGE_Y+24,0,(float)IconMotion.arch((since+.14)/.42));
        note.draw(g,icon,Lang.of("Pearl thrown"),Lang.with("{0} left",15),HudTag.accent(style),HudPaint.ink(style.light()),TrackerDialog.W*.5f+206,Menu.STAGE_Y+31,1.05f,opacity,(float)IconMotion.arch((since-.2)/.5));
        // The pearl flies up from its slot in the curve of a throw.
        double fly=since/.95;
        if (fly<=0 || fly>=1) return;
        float from=x+S*(second?-29+11:3+20*SLOT+8),size=S*(1-.45f*(float)fly);
        float px=from+(float)(-170*fly)*(second?.25f:1),py=y+S*11-(float)(178*fly-92*fly*fly);
        g.nextStratum();
        var matrix=new Matrix3x2f(g.pose()).translate(px,py).rotate((float)(-2.4*fly)).scale(size,size).translate(-8,-8);
        int alpha=(int)Math.round(255*opacity*Math.min(1,(1-fly)*3));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(matrix,models.get(10,Samples.PEARL,null,alpha),0,0,null));
    }
    @Override void previewClosed() {
        if (models!=null) models.clear();
        models=null;
    }
}