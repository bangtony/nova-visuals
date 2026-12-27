package nova.visuals;

import java.util.ArrayList;
import java.util.Objects;
import java.util.regex.Pattern;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The seconds until an item can be used again, right on its slot. Also those that a server only writes into the chat. */
final class SlotTimer extends Panel {
    private static final int HOTBAR=0,INVENTORY=1,SERVER=2,FIGHT=3;
    private static final int TENTHS=1;
    /** A message belongs to the item that was used this long ago at most. */
    private static final long ANSWER=2_000_000_000L;
    private static final double FIGHTING=15;

    private final Options where=add(new Options("where",names("Hotbar","Inventory","Server delays","Food in fights"),
            icons(MenuIcon.HOTBAR,MenuIcon.INVENTORY,MenuIcon.CHAT,MenuIcon.SWORDS),true,true,true,false));
    private final Choice digits=add(new Choice("digits",names("Whole seconds","With tenths"),icons(MenuIcon.CLOCK,MenuIcon.HOURGLASS),TENTHS));
    private final Slider size=add(new Slider("size","Size","%",60,150,100,5));
    private final Tint color=add(new Tint("color"));

    SlotTimer() {
        super("slot_timer","Slot Timer",MenuIcon.SLOT_TIMER,
                "See the seconds until an item can be used again right on its slot, also when the server only writes them into the chat.",
                "slot timer cooldown delay seconds hotbar inventory pearl gapple слот таймер кулдаун кд затримка задержка перл яблоко секунди секунды");
        where.restrict(SERVER);
    }

    // ---- What a server writes ----
    private static final Pattern WAIT=Pattern.compile("(?iu)подожд|зачека|почека|через|остал|залиш|перезаряд|кулдаун|нельзя|не можете|не можна|wait|cooldown|remaining|again in|seconds left|(?<!\\p{L})кд(?!\\p{L})"),
            TIME=Pattern.compile("(?iu)(\\d+(?:[.,]\\d+)?)\\s*(час\\p{L}*|годин\\p{L}*|ч|h(?:ours?)?|мин\\p{L}*|хв\\p{L}*|м|m(?:in\\p{L}*)?|сек\\p{L}*|с|s(?:ec\\p{L}*)?)(?!\\p{L})"),
            CLOCK=Pattern.compile("(?<!\\d)(\\d{1,2}):(\\d{2})(?!\\d)");
    /** The seconds in a message about waiting. Below 0 when it is about something else. */
    static double seconds(String line) {
        String text=Auction.plain(line);
        if (text.length()>300 || !WAIT.matcher(text).find()) return -1;
        double sum=0;
        boolean found=false;
        for (var one=TIME.matcher(text);one.find();) {
            double n=Double.parseDouble(one.group(1).replace(',','.'));
            char unit=Character.toLowerCase(one.group(2).charAt(0));
            sum+=n*(unit=='ч' || unit=='г' || unit=='h'?3600:unit=='м' || unit=='х' || unit=='m'?60:1);
            found=true;
        }
        if (!found) {
            var clock=CLOCK.matcher(text);
            if (clock.find()) {
                sum=60*Integer.parseInt(clock.group(1))+Integer.parseInt(clock.group(2));
                found=true;
            }
        }
        return found && sum>0 && sum<=3600?sum:-1;
    }

    private record Kind(Item item,Component name) {
        Kind(ItemStack stack) { this(stack.getItem(),stack.get(DataComponents.CUSTOM_NAME)); }
        boolean is(ItemStack stack) { return stack.is(item) && Objects.equals(name,stack.get(DataComponents.CUSTOM_NAME)); }
    }
    private record Delay(Kind kind,long until) {}
    private final ArrayList<Delay> delays=new ArrayList<>();
    private Kind used;
    private long usedAt;
    private final Helper.Pause fight=new Helper.Pause();

    /** The player begins to use this item. */
    void used(ItemStack stack) {
        if (stack.isEmpty() || !where.on(SERVER)) return;
        used=new Kind(stack);
        usedAt=System.nanoTime();
    }
    @Override void message(Component text) {
        if (used==null || !where.on(SERVER) || System.nanoTime()-usedAt>ANSWER) return;
        double wait=seconds(text.getString());
        if (wait<0) return;
        var kind=used;
        delays.removeIf(one->one.kind.equals(kind));
        delays.add(new Delay(kind,System.nanoTime()+(long)(wait*1e9)));
        used=null;
    }
    @Override void tick(Minecraft game) {
        long now=System.nanoTime();
        for (int i=delays.size()-1;i>=0;i--) if (delays.get(i).until-now<=0) delays.remove(i);
    }
    @Override void attacked(LocalPlayer player,Entity target) { if (PvpSave.person(target)) fight.begin(FIGHTING); }
    @Override void damaged(ClientboundDamageEventPacket packet) {
        var game=Minecraft.getInstance();
        if (game.player!=null && packet.entityId()==game.player.getId() && PvpSave.person(game.level.getEntity(packet.sourceCauseId()))) fight.begin(FIGHTING);
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        delays.clear();
        used=null;
        fight.stop();
        samples.clear();
    }

    // ---- The numbers ----
    private static final String[] WHOLE=new String[3601],PARTS=new String[100];
    private String text(float left) {
        if (left<9.95f && digits.value==TENTHS) {
            int tenths=Math.clamp((int)Math.ceil(left*10-.001),0,99);
            if (PARTS[tenths]==null) PARTS[tenths]=tenths/10+"."+tenths%10;
            return PARTS[tenths];
        }
        int whole=Math.clamp((int)Math.ceil(left-.001),0,3600);
        if (WHOLE[whole]==null) WHOLE[whole]=whole<60?Integer.toString(whole):whole/60+(whole%60<10?":0":":")+whole%60;
        return WHOLE[whole];
    }
    private static boolean healing(ItemStack stack) { return stack.has(DataComponents.FOOD) || stack.has(DataComponents.POTION_CONTENTS); }
    private float left(LocalPlayer player,ItemStack stack) {
        if (stack.isEmpty() || where.on(FIGHT) && healing(stack) && (!fight.running() || fight.over())) return 0;
        float left=CooldownHud.left(player,stack);
        if (where.on(SERVER)) for (int i=0;i<delays.size();i++) {
            var delay=delays.get(i);
            if (delay.kind.is(stack)) left=Math.max(left,(delay.until-System.nanoTime())*1e-9f);
        }
        return left;
    }
    private final Quads pen=new Quads();
    private boolean any;
    /** The corner of the slot is at x and y. */
    private void number(float x,float y,float left) {
        if (left<=0) return;
        String text=text(left);
        float zoom=size.value/100f,type=9.4f*zoom;
        // Never wider than its slot, so that two of them side by side stay apart.
        type*=Math.min(1,14.6f/HudText.width(text,type));
        float half=HudText.width(text,type)*.5f,pad=Math.min(2.2f*zoom,9.2f-half);
        HudText.bar(pen,x+8-half-pad,x+8+half+pad,y+6.4f,9.4f*zoom,Quads.fade(0x08080c,.72));
        HudText.put(pen,text,x+8-half,y+6.5f,type,Quads.fade(shade(),1));
        any=true;
    }
    /** The words stand on a dark ground in both themes. */
    private int shade() { return Wings.mix(color.rgb(),0xffffff,.38); }
    private void flush(GuiGraphicsExtractor g,int l,int t,int w,int h,double opacity) {
        if (any) {
            g.nextStratum();
            HudText.draw(g,pen.shape(),l,t,w,h,opacity);
            g.nextStratum();
        }
        any=false;
        pen.clear();
    }
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var game=Minecraft.getInstance();
        var player=game.player;
        if (!where.on(HOTBAR) || player==null || player.isSpectator() || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || game.gui.screen() instanceof NovaScreen || !HudText.ready()) return;
        var bag=player.getInventory();
        int x=g.guiWidth()/2-88,y=g.guiHeight()-19-(Panels.HOTBAR.enabled?Panels.HOTBAR.edge():0);
        for (int i=0;i<9;i++) number(x+20*i,y,left(player,bag.getItem(i)));
        number(player.getMainArm()==HumanoidArm.RIGHT?x-29:x+182+7,y,left(player,player.getOffhandItem()));
        flush(g,x-40,y-6,270,30,1);
    }
    void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        var player=Minecraft.getInstance().player;
        if (!where.on(INVENTORY) || player==null || !HudText.ready()) return;
        var slots=screen.getMenu().slots;
        for (int i=0;i<slots.size();i++) {
            var slot=slots.get(i);
            if (slot.isActive() && slot.hasItem()) number(slot.x,slot.y,left(player,slot.getItem()));
        }
        flush(g,-20,-20,screen.width+40,screen.height+40,1);
    }

    // ---- The window ----
    private static final class Samples {
        static final ItemStack[] BAG={new ItemStack(Items.NETHERITE_SWORD),new ItemStack(Items.ENDER_PEARL,16),new ItemStack(Items.GOLDEN_APPLE,24),ItemStack.EMPTY,
                new ItemStack(Items.WIND_CHARGE,32),new ItemStack(Items.CHORUS_FRUIT,12),ItemStack.EMPTY,new ItemStack(Items.TRIAL_KEY),new ItemStack(Items.SHIELD),new ItemStack(Items.TOTEM_OF_UNDYING)};
        /** How long each of them has to wait, and how far the first round is already. */
        static final float[] WAIT={0,14,30,0,3,18,0,95,5},BEGIN={0,4,9,0,1,14,0,20,2};
        static final int APPLE=2,KEY=7;
    }
    private final HudItems samples=new HudItems(10);
    private final HudTag tag=new HudTag();
    private double time;
    private long last;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            tag.rest();
        }
        time+=Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        if (!HudText.ready()) return;
        // The chat begins the time of the key. In a fight the apple gets its number as well.
        double round=time%9;
        boolean fighting=where.on(FIGHT) && round>4.5,wrote=where.on(SERVER) && round<4.5;
        int accent=HudTag.accent(style),ink=HudPaint.ink(style.light());
        tag.follow(fighting || wrote);
        tag.draw(g,fighting?MenuIcon.SWORDS:MenuIcon.CHAT,Lang.of(fighting?"In a fight":"Wait 1 min 35 sec"),null,accent,ink,TrackerDialog.W*.5f,Menu.STAGE_Y+20,1.15f,opacity,(float)IconMotion.arch(round/.6));
        if (!where.on(HOTBAR) && !where.on(INVENTORY)) opacity*=.45;
        final float s=3;
        float x=TrackerDialog.W*.5f-(182-29)*.5f*s,y=Menu.STAGE_Y+STAGE_H-66-28;
        Panels.HOTBAR.stage(g,samples,Samples.BAG,1,x,y,s,opacity);
        if (where.on(HOTBAR) || where.on(INVENTORY)) for (int i=0;i<9;i++) {
            float whole=Samples.WAIT[i];
            if (whole==0 || i==Samples.KEY && !where.on(SERVER) || i==Samples.APPLE && where.on(FIGHT) && !fighting) continue;
            float at=i==Samples.KEY?(float)round:(float)((time+Samples.BEGIN[i])%(whole+1.4));
            number(3+20*i,3,whole-at);
        }
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(s,s);
        flush(g,-34,-6,230,34,opacity);
        pose.popMatrix();
    }
    @Override void previewClosed() { samples.clear(); }
}
