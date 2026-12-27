package nova.visuals;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static nova.visuals.TargetCard.*;

/**
 * Moves the card that stands beside the target. It looks and works like the editor of every other widget. The opponent is the
 * real target when there is one in front of the player, and an example otherwise. What the card shows is chosen in the window.
 */
final class TargetEditor {
    private static final int NONE=0,MOVE=1,SIZE_UP=2;
    private final TrackerLayout layout;
    private final HudTag hint=new HudTag();
    private LivingEntity rival;
    private int hold;
    private boolean changed;
    private double startX,startY,reach;
    private int side,up,depth,size;
    private float dragBlock,dragAcross,dragX;
    private String held="";

    TargetEditor(TrackerLayout layout) { this.layout=layout; }

    // The frame around the card and its tab, in units of the screen.
    private static float unit(int w,int h) { return EnemyHud.unit(w,h); }
    private static int halfWidth(float unit) { return Math.round(EnemyHud.WIDTH*.5f*zoom/unit)+9; }
    private static int halfHeight(float unit) { return Math.round((EnemyHud.HEIGHT+EnemyHud.TAG)*.5f*zoom/unit)+9; }
    /** What is under this point. */
    private int at(double mx,double my) {
        var window=Minecraft.getInstance().getWindow();
        float unit=unit(window.getGuiScaledWidth(),window.getGuiScaledHeight());
        double dx=(mx-x)/unit,dy=(my-y)/unit;
        double across=dx*Math.cos(angle)+dy*Math.sin(angle),down=(dy*Math.cos(angle)-dx*Math.sin(angle))/tilt+EnemyHud.TAG*.5f*zoom/unit;
        double right=Math.abs(across)-halfWidth(unit),under=Math.abs(down)-halfHeight(unit);
        if (Math.abs(right)<=18 && Math.abs(under)<=18) return SIZE_UP;
        return right<=1 && under<=1?MOVE:NONE;
    }

    void draw(GuiGraphicsExtractor g,int mx,int my) {
        int width=g.guiWidth(),height=g.guiHeight();
        float unit=unit(width,height);
        var mc=Minecraft.getInstance();
        var tracked=EnemyTracker.pinned(mc);
        if (tracked==null && mc.crosshairPickEntity instanceof Player other && other!=mc.player) tracked=other;
        boolean real=mc.player!=null && tracked!=null && TargetCard.project(mc,tracked,width,height);
        int cx=width/2,cy=Math.round(height*.52f),tall=Math.round(height*285/1080f);
        if (!real) {
            TargetCard.place(width,height,cx,cy,tall,3,1.8f,unit);
            if (!behind) rival(g,cx,cy,tall,mx,my);
        }
        EnemyHud.layout(g,false);
        if (behind) {
            if (real) TargetCover.queue(g);
            else rival(g,cx,cy,tall,mx,my);
        }

        int aimed=hold!=NONE?hold:at(mx,my);
        if (aimed!=NONE) g.requestCursor(aimed==MOVE?CursorTypes.RESIZE_ALL:CursorTypes.RESIZE_NS);
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(TargetCard.x,TargetCard.y);
        TargetCard.transform(pose);
        pose.translate(0,-EnemyHud.TAG*.5f*zoom).scale(unit,unit);
        TrackerLayout.frame(g,halfWidth(unit),halfHeight(unit),aimed!=NONE);
        pose.popMatrix();

        // The card holds on to a shoulder, or the hand moves it to and from the camera.
        boolean deep=hold==MOVE && deeper;
        if (deep) held=Lang.unit(String.format(java.util.Locale.ROOT,"%+.2f m",values[DEPTH]*.01f));
        else if (dock!=0) held=dock<0?"Left shoulder":"Right shoulder";
        var style=HudSettings.style();
        if (hint.follow(deep || dock!=0)) {
            float half=(float)(halfHeight(unit)+EnemyHud.WIDTH*.5*zoom/unit*Math.abs(Math.sin(angle)));
            float below=TargetCard.y-EnemyHud.TAG*.5f*zoom+(half+14)*unit;
            hint.draw(g,deep?MenuIcon.CUBE:MenuIcon.LINK,held,null,HudTag.accent(style),HudPaint.ink(style.light()),
                    TargetCard.x,Math.min(below,height-(84+HudTag.H)*unit),unit,1,0);
        }
        layout.labels(g);
    }
    private boolean deeper;

    private static final class Gear {
        static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
        static final Item[] ITEMS={Items.DIAMOND_SWORD,Items.GOLDEN_APPLE,Items.DIAMOND_HELMET,Items.DIAMOND_CHESTPLATE,Items.DIAMOND_LEGGINGS,Items.DIAMOND_BOOTS};
    }
    private void rival(GuiGraphicsExtractor g,int cx,int cy,int size,int mx,int my) {
        var level=Minecraft.getInstance().level;
        if (level==null) return;
        if (rival==null) {
            // Never in the world, and never the player.
            rival=new RemotePlayer(level,new GameProfile(UUID.nameUUIDFromBytes("NovaVisuals:Rival".getBytes(StandardCharsets.UTF_8)),"Rival"));
            // The game asks everybody who holds something for a number.
            rival.setId(170003090);
            for (int i=0;i<Gear.SLOTS.length;i++) rival.setItemSlot(Gear.SLOTS[i],new ItemStack(Gear.ITEMS[i]));
        }
        g.nextStratum();
        InventoryScreen.extractEntityInInventoryFollowsMouse(g,cx-size,cy-size-16,cx+size,cy+size+16,size,0,cx+(mx-cx)*.12f,cy+(my-cy)*.08f,rival);
    }

    boolean click(MouseButtonEvent e) {
        hold=at(e.x(),e.y());
        if (hold==NONE) return false;
        startX=e.x();
        startY=e.y();
        dragX=TargetCard.x;
        side=dock==0?values[SIDE]:Math.round((dragX-playerX)*100/across);
        up=values[HEIGHT];
        depth=values[DEPTH];
        size=values[SIZE];
        reach=Math.max(1,Math.hypot(startX-TargetCard.x,startY-TargetCard.y));
        dragBlock=block;
        dragAcross=across;
        deeper=false;
        return true;
    }
    boolean drag(MouseButtonEvent e) {
        if (hold==NONE) return false;
        changed=true;
        if (hold==SIZE_UP) {
            // The corner stays below the hand.
            set(SIZE,(int)Math.round(size*Math.hypot(e.x()-TargetCard.x,e.y()-TargetCard.y)/reach));
            return true;
        }
        int dx=(int)Math.round(100*(e.x()-startX)/dragAcross),dy=(int)Math.round(100*(e.y()-startY)/dragBlock);
        deeper=e.hasShiftDown();
        if (deeper) set(DEPTH,depth-dy);
        else {
            var window=Minecraft.getInstance().getWindow();
            if (Math.abs(e.x()-startX)>3*unit(window.getGuiScaledWidth(),window.getGuiScaledHeight())) {
                dock=snap(dragX+(float)(e.x()-startX));
                if (dock==0) set(SIDE,side+dx);
            }
            set(HEIGHT,up-dy);
        }
        return true;
    }
    boolean release(MouseButtonEvent e) {
        if (hold==NONE || e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        hold=NONE;
        return true;
    }
    boolean scroll(double delta) {
        if (delta==0 || hold!=NONE) return false;
        set(SIZE,values[SIZE]+HudSettings.STEP*(int)Math.signum(delta));
        changed=true;
        return true;
    }
    void reset() {
        hold=NONE;
        resetPlace();
        changed=true;
    }
    void finish() {
        rival=null;
        if (changed) HudSettings.save();
        changed=false;
    }
}
