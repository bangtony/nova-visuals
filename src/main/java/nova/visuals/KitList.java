package nova.visuals;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;

/** How full the kit is and what it still needs, on glass beside the window. In the own inventory there are two buttons as well. */
final class KitList {
    static final int SAVE=1,ARRANGE=2,W=258;
    private static final int HEAD=40,GAUGE=11,BUTTONS=45,BUTTON_H=38,ROW=37,LIMIT=8;
    private static final float NAME=14.5f,COUNT=15;

    /** What the card shows now. */
    record State(String label,float full,boolean details,boolean own,boolean saved,boolean running,boolean confirm) {}

    private final HudItems items=new HudItems(LIMIT+1);
    private final Quads pen=new Quads();
    private final ItemStack[] seen=new ItemStack[LIMIT+1];
    private final String[] names=new String[LIMIT+1],counts=new String[LIMIT+1];
    private final float[] hot=new float[2];
    private float x,y,s,shown,at,full;
    private int first,visible,size,high;
    private boolean own,saved;
    private long last;
    private double dt;

    void clear() {
        first=high=0;
        shown=at=full=0;
        last=0;
        java.util.Arrays.fill(seen,null);
        java.util.Arrays.fill(hot,0);
        items.clear();
    }
    /** One of the buttons, 0 for the rest of the card, below 0 outside. */
    int at(double mx,double my) {
        if (high==0 || shown<.5f || mx<x || mx>=x+W*s || my<y || my>=y+high*s) return -1;
        return Math.max(0,button((mx-x)/s,(my-y)/s));
    }
    private int button(double px,double py) {
        int top=buttons();
        if (!own || py<top || py>=top+BUTTON_H || px<6 || px>=W-6) return -1;
        return !saved || px<W*.5-3?SAVE:px>=W*.5+3 && !ServerPolicy.limited(TrackerDialog.Widget.KIT_COLLECTOR)?ARRANGE:-1;
    }
    boolean scroll(double mx,double my,double delta) {
        if (at(mx,my)<0) return false;
        first=Math.clamp(first-(int)Math.signum(delta),0,Math.max(0,size-visible));
        return true;
    }
    private int buttons() { return HEAD+(saved?GAUGE:0); }
    private int body() { return buttons()+(own?BUTTONS:0); }

    /** Beside the window, on the side where nothing of the game stands. */
    void draw(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g,List<ItemStack> missing,State now) {
        int left=Slots.left(screen),wide=Slots.width(screen),from=left+wide+6;
        var player=Minecraft.getInstance().player;
        // The inventory shows the effects at its right side, with their names when there is room.
        if (now.own && player!=null && !player.getActiveEffects().isEmpty()) from+=g.guiWidth()-left-wide-2>=120?122:34;
        // With an open recipe book the window stands further to the right.
        float right=g.guiWidth()-from-5,before=left>(g.guiWidth()-wide)/2+2?0:left-11,unit=EnemyHud.unit(g.guiWidth(),g.guiHeight());
        boolean onRight=right>=W*unit || right>=before;
        s=Math.min(unit,Math.max(right,before)/W);
        if (s<unit*.5f) { high=0; return; }
        follow(now);
        int most=Math.clamp((int)(((g.guiHeight()-12)/s-body()-8)/ROW),0,LIMIT);
        measure(missing,now,most);
        x=onRight?from:left-6-W*s;
        y=Math.clamp((float)Slots.top(screen),6f,Math.max(6f,g.guiHeight()-6-high*s));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(s,s);
        paint(g,missing,now,1,(Slots.mouseX()-x)/s,(Slots.mouseY()-y)/s);
        pose.popMatrix();
    }
    int height() { return high; }
    /** On the stage of the settings, with its corner at the pose. */
    void preview(GuiGraphicsExtractor g,List<ItemStack> missing,State now,int most,double opacity) {
        follow(now);
        measure(missing,now,most);
        paint(g,missing,now,opacity,-1,-1);
    }
    private void follow(State now) {
        long time=System.nanoTime();
        dt=last==0?0:Math.clamp((time-last)*1e-9,0.,.1);
        full=last==0?now.full:full+(now.full-full)*(float)-Math.expm1(-9*dt);
        last=time;
        shown=HudText.toward(shown,true,dt,.18,.16);
        own=now.own;
        saved=now.saved;
    }
    private void measure(List<ItemStack> missing,State now,int most) {
        size=now.details?missing.size():0;
        visible=Math.min(size,most);
        first=Math.clamp(first,0,size-visible);
        at=Math.clamp(at+(first-at)*(float)-Math.expm1(-14*dt),0f,size-visible);
        if (Math.abs(at-first)<.004f) at=first;
        high=body()+visible*ROW+(visible>0?8:own?1:5);
    }

    private void paint(GuiGraphicsExtractor g,List<ItemStack> missing,State now,double opacity,double mx,double my) {
        var style=HudSettings.style();
        boolean light=style.light(),done=saved && missing.isEmpty(),longer=size>visible;
        int ink=HudPaint.ink(light),dim=HudPaint.dim(light),accent=HudTag.accent(style),body=body();
        float seen=HudText.smooth(shown),zoom=.95f+.05f*seen,edge=longer?W-20:W-14;
        opacity*=seen;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(W*.5f*(1-zoom),high*.5f*(1-zoom)).scale(zoom,zoom);
        g.nextStratum();
        TrackerGlass.sheet(pose,W,high,18,opacity,light);
        g.nextStratum();
        pen.clear();
        var signs=new IconLayer.Icon[own?saved?3:2:1];
        signs[0]=HudText.icon(done?MenuIcon.CHECK:MenuIcon.KIT,23,21,19,accent);
        if (own) {
            int over=button(mx,my),wide=saved?(W-18)/2:W-12;
            for (int i=0;i<2;i++) hot[i]=HudText.toward(hot[i],over==(i==0?SAVE:ARRANGE),dt,.10,.14);
            signs[1]=button(pose,6,wide,now.confirm?MenuIcon.ALERT:MenuIcon.UPLOAD,Lang.of(now.confirm?"Sure?":saved?"Replace":"Save my bag"),hot[0],now.confirm,opacity,ink,accent);
            if (saved) signs[2]=button(pose,W/2+3,wide,ServerPolicy.limited(TrackerDialog.Widget.KIT_COLLECTOR)?MenuIcon.LOCK:now.running?MenuIcon.CROSS:MenuIcon.INVENTORY,Lang.of(now.running?"Stop":"Arrange"),hot[1],now.running,opacity,ink,accent);
            g.nextStratum();
        }
        HudText.put(pen,Lang.of(now.label),38,21,16,Quads.fade(ink,1));
        String rest=!saved?Lang.of("No kit yet"):done?Lang.of("Complete"):Lang.with("{0} left",missing.size());
        HudText.put(pen,rest,W-14-HudText.width(rest,13),21,13,Quads.fade(done?accent:dim,1));
        if (saved) {
            HudText.bar(pen,14,W-14,HEAD+1.5f,4,Quads.fade(ink,.13));
            if (full>.005f) HudText.bar(pen,14,14+(W-28)*Math.min(1,full),HEAD+1.5f,4,Quads.fade(accent,1));
        }
        for (int i=(int)at;i<size && i<at+visible;i++) {
            float off=i-at,cy=body+(off+.5f)*ROW;
            double part=part(off);
            int k=i%(LIMIT+1);
            var stack=missing.get(i);
            if (seen(k,stack)) {
                counts[k]="x"+stack.getCount();
                names[k]=fit(stack.getHoverName().getString().strip(),W-20-46-10-HudText.width(counts[k],COUNT));
            }
            HudText.put(pen,names[k],46,cy,NAME,Quads.fade(ink,part));
            HudText.put(pen,counts[k],edge-HudText.width(counts[k],COUNT),cy,COUNT,Quads.fade(dim,part));
        }
        if (longer) {
            float top=body+3,run=visible*ROW-6,thumb=run*visible/size;
            HudText.column(pen,W-9,top,top+run,4,Quads.fade(ink,.10));
            HudText.column(pen,W-9,top+(run-thumb)*at/(size-visible),top+(run-thumb)*at/(size-visible)+thumb,4,Quads.fade(accent,.85));
        }
        HudText.draw(g,pen.shape(),0,0,W,high,opacity);
        HudText.icons(g,signs,0,0,W,high,opacity);
        for (int i=(int)at;i<size && i<at+visible;i++)
            Slots.item(g,items,i%(LIMIT+1),missing.get(i),13,body+(i-at+.5f)*ROW-12,1.5f,opacity*part(i-at));
        g.nextStratum();
        pose.popMatrix();
    }
    /** A row that leaves or comes in is pale. */
    private double part(float off) { return Math.clamp(Math.min(1+1.6*off,1+1.6*(visible-1-off)),0.,1.); }
    private boolean seen(int k,ItemStack stack) {
        if (seen[k]==stack) return false;
        seen[k]=stack;
        return true;
    }
    private IconLayer.Icon button(org.joml.Matrix3x2f pose,int left,int wide,MenuIcon icon,String words,float over,boolean on,double opacity,int ink,int accent) {
        // A long word gets smaller, so that it stays inside.
        float warm=HudText.smooth(over),fit=Math.min(1,(wide-38)/HudText.width(words,NAME)),text=HudText.width(words,NAME)*fit,x0=left+(wide-text-24)*.5f,cy=buttons()+BUTTON_H*.5f;
        TrackerGlass.tile(pose,left,buttons(),wide,BUTTON_H,on,Quads.fade(on?accent:ink,opacity*(on?.30:.08+.08*warm)));
        HudText.put(pen,words,x0+24,cy,NAME*fit,Quads.fade(ink,1));
        return HudText.icon(icon,x0+8,cy,17,on?accent:Wings.mix(ink,accent,warm));
    }
    static String fit(String name,float room) {
        if (HudText.width(name,NAME)<=room) return name;
        int end=name.length();
        while (end>1 && HudText.width(name.substring(0,end),NAME)>room-8) end--;
        return name.substring(0,end).stripTrailing()+"..";
    }
}
