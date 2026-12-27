package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Map;
import java.util.Properties;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3x2f;

/** The items that cannot be used yet, with the time that is left, on one bar of glass. */
final class CooldownHud extends Panel {
    static final int H=WatermarkHud.H;
    static final double DEFAULT_X=.5,DEFAULT_Y=.80;
    private static final int TIME=0,LINE=1,FLASH=2;
    private static final int PAD=15,GAP=13,MOST=8;
    private static final float ITEM=25,TEXT=17,ROOM=7,ENDING=.55f;
    private static final VarHandle COOLDOWNS,TICKS;
    /** The first and the last tick of a running cooldown. */
    private static final MethodHandle BEGIN,END;
    static {
        try {
            var lookup=MethodHandles.privateLookupIn(ItemCooldowns.class,MethodHandles.lookup());
            COOLDOWNS=lookup.findVarHandle(ItemCooldowns.class,"cooldowns",Map.class);
            TICKS=lookup.findVarHandle(ItemCooldowns.class,"tickCount",int.class);
            var type=lookup.findClass(ItemCooldowns.class.getName()+"$CooldownInstance");
            var number=MethodType.methodType(int.class);
            BEGIN=lookup.findVirtual(type,"startTime",number).asType(MethodType.methodType(int.class,Object.class));
            END=lookup.findVirtual(type,"endTime",number).asType(MethodType.methodType(int.class,Object.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read the cooldowns of items",e);
        }
    }

    final Options show=add(new Options("show",names("Time","Progress","Flash"),icons(MenuIcon.CLOCK,MenuIcon.HOURGLASS,MenuIcon.PULSE),true,true,true));
    final Slider size=add(new Slider("size","Size","%",HudSettings.MIN,HudSettings.MAX,100,HudSettings.STEP));
    private final Action place=add(Action.layout());
    private volatile double x=DEFAULT_X,y=DEFAULT_Y;

    /** One item on the bar. It goes away a little after it can be used again. */
    private static final class Entry {
        final Identifier group;
        final ItemStack stack;
        float left,total,shown,over;
        boolean live;
        Entry(Identifier group,ItemStack stack) {
            this.group=group;
            this.stack=stack;
        }
    }
    /** The bar in the game, or the one in the window with made up times. */
    private final class Bar {
        final ArrayList<Entry> entries=new ArrayList<>(MOST);
        private final HudItems items=new HudItems(MOST);
        private final Quads pen=new Quads();
        private long last;
        private float seen;
        private int width=96;

        boolean empty() { return entries.isEmpty() && seen==0; }
        /** The times of this frame are in the entries already. */
        void advance() {
            long now=System.nanoTime();
            double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
            last=now;
            float content=0;
            for (int i=0;i<entries.size();i++) {
                var entry=entries.get(i);
                if (!entry.live) entry.over+=(float)dt;
                boolean stays=entry.live || entry.over<(show.on(FLASH)?ENDING:0);
                entry.shown=HudText.toward(entry.shown,stays,dt,.20,.22);
                if (entry.shown==0 && !entry.live) {
                    entries.remove(i--);
                    items.clear();
                    continue;
                }
                content+=(cell(entry)+(i>0?2*GAP:0))*HudText.smooth(entry.shown);
            }
            seen=HudText.toward(seen,!entries.isEmpty(),dt,.16,.20);
            if (!entries.isEmpty()) width=TrackerGlass.Card.BAR.fit((int)Math.ceil(content)+2*PAD);
        }
        private float cell(Entry entry) { return ITEM+(show.on(TIME) && HudText.ready()?ROOM+HudText.width(entry.total>=9.95f?"00":"0.0",TEXT):0); }

        void draw(GuiGraphicsExtractor g,HudPiece piece,float cx,float cy,float s,double opacity) {
            if (seen==0 || !HudText.ready()) return;
            float seen=HudText.smooth(this.seen);
            s*=.94f+.06f*seen;
            opacity*=seen;
            var style=HudSettings.style();
            boolean light=style.light(),line=show.on(LINE);
            int accent=style.visibleAccent(),ink=HudPaint.ink(light);
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(cx-width*.5f*s,cy-H*.5f*s).scale(s,s);
            g.nextStratum();
            TrackerGlass.card(pose,TrackerGlass.Card.BAR,piece,width,opacity);
            g.nextStratum();
            float middle=line?H*.5f-3.5f:H*.5f,at=PAD;
            pen.clear();
            for (int i=0;i<entries.size();i++) {
                var entry=entries.get(i);
                float shown=HudText.smooth(entry.shown),cell=cell(entry);
                if (i>0) {
                    // A thin slash between two items, like on the watermark.
                    float room=2*GAP*shown;
                    HudText.put(pen,"/",at+room*.5f-3.2f,middle,14,Quads.fade(ink,.30*shown));
                    at+=room;
                }
                // It swells once when the item is ready.
                float flash=entry.live?0:(float)IconMotion.arch(entry.over/ENDING);
                float zoom=ITEM/16*(.7f+.3f*shown)*(1+.16f*flash);
                var gear=items.get(i,entry.stack,Minecraft.getInstance().player,(int)Math.round(255*opacity*shown));
                Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(
                        new Matrix3x2f(pose).translate(at+ITEM*.5f,middle).scale(zoom).translate(-8,-8),gear,0,0,null));
                if (show.on(TIME)) {
                    String text=number(entry);
                    float wide=HudText.width(text,TEXT),room=cell-ITEM-ROOM;
                    HudText.put(pen,text,at+ITEM+ROOM+(room-wide)*.5f,middle+.3f,TEXT,Quads.fade(entry.live?ink:accent,shown*(entry.live?1:.35+.65*flash)));
                }
                if (line) {
                    float end=at+cell*shown,part=entry.live?Math.clamp(entry.left/Math.max(.05f,entry.total),0f,1f):1;
                    HudText.bar(pen,at,end,H-8,3,Quads.fade(ink,.13*shown));
                    if (part>.004f) HudText.bar(pen,at,at+Math.max(3,(end-at)*part),H-8,3,Quads.fade(accent,shown*(entry.live?1:.4+.6*flash)));
                }
                at+=cell*shown;
            }
            HudText.draw(g,pen.shape(),0,0,width,H,opacity);
            pose.popMatrix();
        }
        private String number(Entry entry) {
            float left=entry.live?entry.left:0;
            if (entry.total>=9.95f) return Integer.toString((int)Math.ceil(left));
            int tenths=(int)Math.ceil(left*10-.001);
            return tenths/10+"."+tenths%10;
        }
        void clear() {
            entries.clear();
            items.clear();
            seen=0;
            last=0;
        }
    }
    private final Bar bar=new Bar(),sample=new Bar();

    CooldownHud() {
        super("cooldowns","Cooldowns",MenuIcon.HOURGLASS,
                "Show the items that cannot be used yet and the time that is left, like ender pearls, shields or wind charges.",
                "cooldown timer pearl shield wind charge chorus gapple кулдаун кд перезарядка затримка таймер перл щит яблуко задержка");
    }

    // ---- The game ----
    @Override void switched() { if (!effective()) bar.clear(); }
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if (mc.player==null) return;
        collect(mc.player,delta.getGameTimeDeltaPartialTick(false));
        var screen=mc.gui.screen();
        // There TrackerLayout draws it.
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        if (!bar.empty()) draw(g);
    }
    private void collect(LocalPlayer player,float partial) {
        var cooldowns=player.getCooldowns();
        var running=(Map<?,?>)COOLDOWNS.get(cooldowns);
        for (int i=0;i<bar.entries.size();i++) bar.entries.get(i).live=false;
        if (!running.isEmpty()) {
            int ticks=(int)TICKS.get(cooldowns);
            for (var one:running.entrySet()) {
                var group=(Identifier)one.getKey();
                int begin=number(BEGIN,one.getValue()),end=number(END,one.getValue());
                float left=(end-ticks-partial)/20f;
                if (left<=0) continue;
                var entry=find(group);
                if (entry==null) {
                    if (bar.entries.size()>=MOST) continue;
                    entry=new Entry(group,item(player,cooldowns,group));
                    bar.entries.add(entry);
                }
                entry.live=true;
                entry.over=0;
                entry.left=left;
                entry.total=(end-begin)/20f;
            }
        }
        bar.advance();
    }
    /** The seconds until this item can be used again. */
    static float left(LocalPlayer player,ItemStack stack) {
        var cooldowns=player.getCooldowns();
        var one=((Map<?,?>)COOLDOWNS.get(cooldowns)).get(cooldowns.getCooldownGroup(stack));
        return one==null?0:Math.max(0,(number(END,one)-(int)TICKS.get(cooldowns))/20f);
    }
    private static int number(MethodHandle part,Object cooldown) {
        try { return (int)part.invokeExact(cooldown); }
        catch (Throwable e) { throw new IllegalStateException("Cannot read a cooldown",e); }
    }
    private Entry find(Identifier group) {
        for (int i=0;i<bar.entries.size();i++) if (bar.entries.get(i).group.equals(group)) return bar.entries.get(i);
        return null;
    }
    /** The item in the inventory shows its real look. A group without one has the name of its item. */
    private static ItemStack item(LocalPlayer player,ItemCooldowns cooldowns,Identifier group) {
        var bag=player.getInventory();
        for (int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            if (!stack.isEmpty() && cooldowns.getCooldownGroup(stack).equals(group)) return stack.copyWithCount(1);
        }
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(group).orElse(Items.CLOCK));
    }

    /** Whether there is something to see or to move. */
    boolean present() { return effective() && (editing() || !bar.empty()); }
    private boolean editing() { return Minecraft.getInstance().gui.screen() instanceof EnemyEditor; }
    void draw(GuiGraphicsExtractor g) {
        int w=g.guiWidth(),h=g.guiHeight();
        var shown=bar;
        if (editing()) {
            samples();
            shown=sample;
        }
        shown.draw(g,HudPiece.COOLDOWNS,centerX(w,h),centerY(w,h),scale(w,h),1);
    }
    int panelWidth() { return editing()?sample.width:bar.width; }
    static float unit(int w,int h) { return EnemyHud.unit(w,h); }
    float scale(int w,int h) { return unit(w,h)*size.value/100f; }
    float centerX(int w,int h) {
        float pad=(panelWidth()*.5f+HudLinks.margin(HudPiece.COOLDOWNS,12))*scale(w,h);
        return (float)Math.clamp(x*w,pad,Math.max(pad,w-pad));
    }
    float centerY(int w,int h) {
        float pad=(H*.5f+HudLinks.margin(HudPiece.COOLDOWNS,10))*scale(w,h);
        return (float)Math.clamp(y*h,pad,Math.max(pad,h-pad));
    }
    void position(double cx,double cy) {
        if (Double.isFinite(cx) && Double.isFinite(cy)) {
            x=Math.clamp(cx,0,1);
            y=Math.clamp(cy,0,1);
        }
    }

    // ---- The window ----
    private record Sample(net.minecraft.world.item.Item item,float total,float begin) {}
    /** Not before the window opens: the items have to exist. */
    private static final class Samples {
        static final Sample[] ALL={new Sample(Items.ENDER_PEARL,8,0),new Sample(Items.SHIELD,5,2.4f),new Sample(Items.CHORUS_FRUIT,14,5)};
    }
    /** Three items whose times run and begin again. */
    private void samples() {
        double time=System.nanoTime()*1e-9;
        for (var one:Samples.ALL) {
            float total=one.total,at=(float)((time+one.begin)%(total+1.6));
            var item=one.item;
            var group=BuiltInRegistries.ITEM.getKey(item);
            Entry entry=null;
            for (int k=0;k<sample.entries.size();k++) if (sample.entries.get(k).group.equals(group)) entry=sample.entries.get(k);
            if (at<total) {
                if (entry==null) sample.entries.add(entry=new Entry(group,new ItemStack(item)));
                entry.live=true;
                entry.over=0;
                entry.total=total;
                entry.left=total-at;
            } else if (entry!=null) entry.live=false;
        }
        sample.advance();
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        samples();
        float s=Math.min(1.45f*size.value/100f,Math.min(650f/sample.width,(STAGE_H-28f)/H));
        sample.draw(g,null,TrackerDialog.W*.5f,Menu.STAGE_Y+STAGE_H*.5f,s,opacity);
    }
    @Override void previewClosed() { sample.clear(); }
    @Override void restored() {
        position(DEFAULT_X,DEFAULT_Y);
        HudLinks.free(HudPiece.COOLDOWNS.id);
    }
    @Override void closed() {
        bar.clear();
        sample.clear();
    }
    @Override void loaded(Properties p) {
        try { position(Double.parseDouble(p.getProperty("cooldowns.x",Double.toString(DEFAULT_X))),Double.parseDouble(p.getProperty("cooldowns.y",Double.toString(DEFAULT_Y)))); }
        catch (NumberFormatException e) { position(DEFAULT_X,DEFAULT_Y); }
    }
    @Override void saved(Properties p) {
        p.setProperty("cooldowns.x",Double.toString(x));
        p.setProperty("cooldowns.y",Double.toString(y));
    }
}
