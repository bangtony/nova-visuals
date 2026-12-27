package nova.visuals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Finds the best offers in the open window of an auction. A click on a line of the list is a click on its slot, nothing more. */
final class AuctionHelper extends Panel {
    private static final int CHEAPEST=0,PIECE=1,ALONE=2,PALE=3;
    private static final int LIST=0,CLICK=1,SHULKERS=2;
    /** The best price of one piece. The accent belongs to the cheapest lot. */
    private static final int GOLD=0xffb938;

    private final Options mark=add(new Options("mark",names("Cheapest","Best per piece","Per item","Pale the rest"),
            icons(MenuIcon.PRICE_TAG,MenuIcon.STAR,MenuIcon.INVENTORY,MenuIcon.FILTER),true,true,false,true));
    private final Options list=add(new Options("list",names("List beside","Click to choose","Skip shulkers"),
            icons(MenuIcon.PLAYER_LIST,MenuIcon.CURSOR,MenuIcon.BLOCKED),true,true,true));
    private final Slider size=add(only(()->list.on(LIST),new Slider("size","List size","%",70,130,100,5)));
    private final Slider wear=add(new Slider("wear","Least durability","%",0,95,0,5));
    private final Tint color=add(new Tint("color"));
    private final Text most=add(new Text("most","Max price",MenuIcon.COIN,"","Any price",12));

    AuctionHelper() {
        super("auction_helper","Auction Helper",MenuIcon.AUCTION,
                "Mark the cheapest lot and the best price per piece on an auction, with a sorted list beside the window.",
                "auction ah price cheap lot market shop best deal список аукцион аукціон цена ціна дешево лот выгодно вигідно покупка маркет");
    }

    /** One offer in the list. */
    private static final class Row {
        final Slot slot;
        final ItemStack stack,snapshot;
        final long price;
        final double unit;
        final String name,cost,piece,count;
        boolean cheapest,best;
        float y=-1;
        Row(Slot slot,ItemStack stack,long price) {
            this.slot=slot;
            this.stack=stack;
            snapshot=slot==null?stack:stack.copy();
            this.price=price;
            unit=price/(double)Math.max(1,stack.getCount());
            name=stack.getHoverName().getString().strip();
            cost=Auction.text(price);
            piece=stack.getCount()>1?Lang.with("{0} each",Auction.text(unit)):"";
            count=stack.getCount()>1?"x"+stack.getCount():"";
        }
    }
    private void judge(ArrayList<Row> rows) {
        rows.sort((a,b)->Double.compare(a.unit,b.unit));
        var cheapest=new HashMap<Item,Row>();
        var best=new HashMap<Item,Row>();
        for (var row:rows) {
            row.cheapest=row.best=false;
            var key=mark.on(ALONE)?row.stack.getItem():null;
            if (mark.on(CHEAPEST)) cheapest.merge(key,row,(a,b)->b.price<a.price?b:a);
            if (mark.on(PIECE)) best.merge(key,row,(a,b)->b.unit<a.unit?b:a);
        }
        for (var row:cheapest.values()) row.cheapest=true;
        for (var row:best.values()) row.best=true;
    }
    private boolean passes(ItemStack stack,long price) {
        if (list.on(SHULKERS) && stack.is(ItemTags.SHULKER_BOXES)) return false;
        if (stack.isDamageableItem() && 100*(stack.getMaxDamage()-stack.getDamageValue())<wear.value*stack.getMaxDamage()) return false;
        double limit=AuctionFilter.limit(most.value);
        return (limit<=0 || price<=limit) && (!Panels.AUCTION_FILTER.effective() || Panels.AUCTION_FILTER.passes(stack,price));
    }

    // ---- The open window ----
    private List<Auction.Lot> lots=List.of();
    private AbstractContainerScreen<?> drawn;
    private int first,state;
    private long nextClick;
    private final ArrayList<Row> rows=new ArrayList<>();
    private final ArrayList<Slot> rest=new ArrayList<>();
    private final Paper paper=new Paper();
    private Slot pointed;
    private void read(AbstractContainerScreen<?> screen) {
        if (drawn!=screen) first=0;
        drawn=null;
        var now=Auction.lots(screen);
        if (now==lots) return;
        lots=now;
        var old=new HashMap<ItemStack,Row>();
        for (var row:rows) old.put(row.stack,row);
        rows.clear();
        rest.clear();
        for (var lot:now) {
            if (!passes(lot.stack(),lot.price())) {
                rest.add(lot.slot());
                continue;
            }
            var row=new Row(lot.slot(),lot.stack(),lot.price());
            var before=old.get(lot.stack());
            if (before!=null) row.y=before.y;
            rows.add(row);
        }
        judge(rows);
        paper.items.clear();
    }
    @Override void changed() {
        drawn=null;
        lots=List.of();
        rows.clear();
        rest.clear();
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        changed();
        pointed=null;
        paper.rest();
        stage.rest();
        stageRows.clear();
        Auction.forget();
    }
    /** The filter has another opinion now. */
    void refresh() { changed(); }

    private int shade(boolean cheapest) { return cheapest?color.rgb():GOLD; }
    void behind(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        read(screen);
        double pulse=.5+.12*Math.sin(System.nanoTime()*1e-9*3.4);
        for (int i=0;i<rows.size();i++) {
            var row=rows.get(i);
            int x=row.slot.x,y=row.slot.y;
            if (row.cheapest || row.best) {
                g.fill(x-1,y-1,x+17,y+17,Quads.fade(shade(row.cheapest),.95));
                g.fill(x,y,x+16,y+16,Quads.fade(0x101014,.72));
                g.fill(x,y,x+16,y+16,Quads.fade(shade(row.cheapest),pulse));
                // The same lot can be both.
                if (row.cheapest && row.best) g.fill(x+8,y-1,x+17,y+17,Quads.fade(GOLD,.62));
            }
            if (row.slot==pointed) g.fill(x-1,y-1,x+17,y+17,Quads.fade(0xffffff,.42));
        }
    }
    void front(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g) {
        if (mark.on(PALE) && !rest.isEmpty()) {
            g.nextStratum();
            for (int i=0;i<rest.size();i++) g.fill(rest.get(i).x,rest.get(i).y,rest.get(i).x+16,rest.get(i).y+16,Quads.fade(0x101014,.66));
        }
        pointed=null;
        boolean visible=list.on(LIST) && !rows.isEmpty() && HudText.ready();
        if (!paper.follow(visible) || rows.isEmpty() || !HudText.ready()) return;
        int left=Slots.left(screen),top=Slots.top(screen),right=left+Slots.width(screen);
        float s=EnemyHud.unit(g.guiWidth(),g.guiHeight())*size.value/100f;
        // On the side with more room, and never over the slots.
        float rightRoom=g.guiWidth()-right-10,leftRoom=left-10;
        boolean onRight=rightRoom>=Paper.W*s || rightRoom>=leftRoom;
        s=Math.min(s,Math.max(rightRoom,leftRoom)/Paper.W);
        if (s<.18f) return;
        int n=Math.clamp((int)((g.guiHeight()-12-Paper.HEAD*s)/(Paper.ROW*s)),1,Math.min(8,rows.size()));
        float h=(Paper.HEAD+n*Paper.ROW+8)*s,x=onRight?right+6:left-6-Paper.W*s,y=Math.clamp((float)top,6f,Math.max(6f,g.guiHeight()-6-h));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x-left,y-top).scale(s,s);
        first=Math.clamp(first,0,rows.size()-n);
        paper.scroll(first,rows.size()-n);
        paper.draw(g,rows,n,1,(Slots.mouseX()-x)/s,(Slots.mouseY()-y)/s,color.rgb());
        pose.popMatrix();
        paper.place(x,y,s,n);
        drawn=screen;
        state=screen.getMenu().getStateId();
        if (paper.over>=0) pointed=rows.get(paper.over).slot;
    }
    boolean scroll(AbstractContainerScreen<?> screen,double x,double y,double delta) {
        if (drawn!=screen || paper.at(x,y)<0) return false;
        first=Math.clamp(first-(int)Math.signum(delta),0,Math.max(0,rows.size()-paper.count));
        return true;
    }
    boolean over(AbstractContainerScreen<?> screen,double x,double y) { return drawn==screen && list.on(LIST) && !rows.isEmpty() && paper.at(x,y)>=0; }
    boolean clicked(AbstractContainerScreen<?> screen,double x,double y) {
        if (drawn!=screen || !list.on(LIST) || rows.isEmpty()) return false;
        int row=paper.at(x,y);
        if (row<0) return false;
        // A click between the lines does nothing, but it is not one outside of the window either.
        var mc=Minecraft.getInstance();
        var menu=screen.getMenu();
        if (paper.at!=first || row>=paper.count || !list.on(CLICK) || System.nanoTime()<nextClick
                || mc.gui.screen()!=screen || mc.player==null || mc.player.containerMenu!=menu || mc.player.isSpectator()
                || menu.getStateId()!=state || !menu.getCarried().isEmpty()) return true;
        var offer=rows.get(first+row);
        if (Math.abs(offer.y-(first+row+.5f)*Paper.ROW)>2 || !ItemStack.matches(offer.snapshot,offer.slot.getItem())) return true;
        nextClick=System.nanoTime()+350_000_000L;
        UiSounds.play(UiSounds.Kind.CLICK);
        Slots.click(screen,offer.slot,0,ContainerInput.PICKUP);
        return true;
    }

    /** The list on glass, in the game and in the window. */
    private static final class Paper {
        static final int W=258,HEAD=40,ROW=37;
        private static final float NAME=14.5f,COST=16,SMALL=12;
        final HudItems items=new HudItems(9);
        private final Quads pen=new Quads();
        private final float[] hot=new float[9];
        /** The first line, also between two of them while the list moves. */
        private float at;
        private float shown,x,y,s;
        private int count,over=-1;
        private long last;
        private double dt;
        boolean follow(boolean visible) {
            long now=System.nanoTime();
            dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
            last=now;
            shown=HudText.toward(shown,visible,dt,.18,.16);
            return shown>0;
        }
        void place(float x,float y,float s,int count) {
            this.x=x;
            this.y=y;
            this.s=s;
            this.count=count;
        }
        void scroll(int first,int most) {
            at=Math.clamp(at+(first-at)*(float)-Math.expm1(-14*dt),0f,(float)most);
            if (Math.abs(at-first)<.004f) at=first;
        }
        /** The line at this place of the screen, a large number on the rest of the list, below 0 outside. */
        int at(double px,double py) {
            if (shown<.5f || s<=0 || px<x || px>x+W*s || py<y || py>y+(HEAD+count*ROW+8)*s) return -1;
            int row=(int)Math.floor((py-y)/s-HEAD)/ROW;
            return (py-y)/s<HEAD || row>=count?1000:row;
        }
        void draw(GuiGraphicsExtractor g,ArrayList<Row> rows,int n,double opacity,double mx,double my,int accentColor) {
            var style=HudSettings.style();
            boolean light=style.light();
            int ink=HudPaint.ink(light),dim=HudPaint.dim(light),accent=HudTag.accent(style,accentColor),gold=HudTag.accent(style,GOLD),h=HEAD+n*ROW+8;
            float seen=HudText.smooth(shown);
            opacity*=seen;
            var pose=g.pose();
            pose.pushMatrix();
            float zoom=.95f+.05f*seen;
            pose.translate(W*.5f*(1-zoom),h*.5f*(1-zoom)).scale(zoom,zoom);
            g.nextStratum();
            TrackerGlass.sheet(pose,W,h,18,opacity,light);
            g.nextStratum();
            boolean longer=rows.size()>n;
            float edge=longer?W-20:W-14;
            over=at==(int)at && mx>=6 && mx<=W-6 && my>=HEAD && my<HEAD+n*ROW?(int)at+(int)((my-HEAD)/ROW):-1;
            for (int i=(int)at;i<rows.size() && i<at+n;i++) {
                int k=i%hot.length;
                hot[k]=HudText.toward(hot[k],i==over,dt,.10,.14);
                if (hot[k]>0) TrackerGlass.tile(pose,6,Math.round(HEAD+(i-at)*ROW)+1,longer?W-22:W-12,ROW-2,false,Quads.fade(ink,opacity*.13*hot[k]*part(i,n)));
            }
            g.nextStratum();
            pen.clear();
            HudText.put(pen,Lang.of("Best offers"),38,21,16,Quads.fade(ink,1));
            String all=Integer.toString(rows.size());
            HudText.put(pen,all,W-14-HudText.width(all,13),21,13,Quads.fade(dim,1));
            for (int i=0;i<rows.size();i++) {
                var row=rows.get(i);
                float goal=(i+.5f)*ROW;
                row.y=row.y<0?goal:row.y+(goal-row.y)*(float)-Math.expm1(-12*dt);
                if (i<(int)at || i>=at+n) continue;
                float cy=HEAD+row.y-at*ROW;
                double part=part(i,n);
                int shade=row.cheapest?accent:row.best?gold:ink;
                boolean two=!row.piece.isEmpty();
                float cost=HudText.width(row.cost,COST),room=edge-46-cost-10;
                HudText.put(pen,row.cost,edge-cost,two?cy-6:cy,COST,Quads.fade(shade,part));
                HudText.put(pen,fit(row.name,room),46,two?cy-6:cy,NAME,Quads.fade(ink,part));
                if (two) {
                    HudText.put(pen,row.count,46,cy+9,SMALL,Quads.fade(dim,part));
                    HudText.put(pen,row.piece,edge-HudText.width(row.piece,SMALL),cy+9,SMALL,Quads.fade(row.best?gold:dim,part));
                }
            }
            if (longer) {
                float top=HEAD+3,run=n*ROW-6,thumb=run*n/rows.size(),from=top+(run-thumb)*at/(rows.size()-n);
                HudText.column(pen,W-9,top,top+run,4,Quads.fade(ink,.10));
                HudText.column(pen,W-9,from,from+thumb,4,Quads.fade(accent,.85));
            }
            HudText.draw(g,pen.shape(),0,0,W,h,opacity);
            HudText.icons(g,new IconLayer.Icon[]{HudText.icon(MenuIcon.AUCTION,23,21,19,accent)},0,0,W,h,opacity);
            for (int i=(int)at;i<rows.size() && i<at+n;i++)
                Slots.item(g,items,i%hot.length,rows.get(i).stack,13,HEAD+rows.get(i).y-at*ROW-12,1.5f,opacity*part(i,n));
            g.nextStratum();
            pose.popMatrix();
        }
        /** A line that leaves or comes in is pale. */
        private double part(int i,int n) { return Math.clamp(Math.min(1+1.6*(i-at),1+1.6*(n-1-i+at)),0.,1.); }
        private static String fit(String name,float room) {
            if (HudText.width(name,NAME)<=room) return name;
            int end=name.length();
            while (end>1 && HudText.width(name.substring(0,end),NAME)>room-8) end--;
            return name.substring(0,end).stripTrailing()+"..";
        }
        void rest() {
            shown=s=at=0;
            last=0;
            over=-1;
            items.clear();
        }
    }

    // ---- The window ----
    private static final class Samples {
        static final Item[] ITEMS={Items.ENDER_PEARL,Items.ENDER_PEARL,Items.ENDER_PEARL,Items.SHULKER_BOX,Items.ENDER_PEARL,Items.ENDER_PEARL,Items.ENDER_PEARL,Items.ENDER_PEARL};
        static final int[] COUNT={16,4,8,1,16,1,12,16};
        static final long[] PRICE={3120,980,1840,96000,2560,340,2700,3900};
    }
    private final Paper stage=new Paper();
    private final ArrayList<Row> stageRows=new ArrayList<>();
    private final ItemStack[] bag=new ItemStack[8];
    private final HudItems bagItems=new HudItems(8);
    private int round=-1;
    private Object looked;
    private record Look(int round,List<Boolean> marks,int wear,String most) {}
    /** A page of the auction. Every few seconds somebody makes a new offer. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!HudText.ready()) return;
        int now=(int)(System.nanoTime()/2_600_000_000L&0xffff);
        var look=new Look(now,List.of(mark.on(0),mark.on(1),mark.on(2),list.on(SHULKERS)),wear.value,most.value);
        if (!look.equals(looked)) {
            looked=look;
            if (round!=now) {
                int turn=now%8==3?4:now%8;
                for (int i=0;i<8;i++) if (bag[i]==null || i==turn && round>=0) bag[i]=new ItemStack(Samples.ITEMS[i],Samples.COUNT[i]);
                round=now;
            }
            var old=new HashMap<ItemStack,Row>();
            for (var row:stageRows) old.put(row.stack,row);
            stageRows.clear();
            for (int i=0;i<8;i++) {
                // The price moves a little with every offer.
                long price=Math.round(Samples.PRICE[i]*(1+.22*Math.sin(2.1*i+(now-(now-i&7))*1.7)));
                if (!passes(bag[i],price)) continue;
                var row=new Row(null,bag[i],price);
                var before=old.get(bag[i]);
                if (before!=null) row.y=before.y;
                stageRows.add(row);
            }
            judge(stageRows);
            stage.items.clear();
        }
        boolean light=style.light(),wide=!list.on(LIST);
        var pose=g.pose();
        final float s=2.75f;
        float w=4*18*s,h=2*18*s,x=wide?TrackerDialog.W*.5f-w*.5f:74,y=Menu.STAGE_Y+(STAGE_H-h)*.5f;
        pose.pushMatrix();
        pose.translate(x,y).scale(s,s);
        g.nextStratum();
        TrackerGlass.sheet(pose,4*18+8-8,2*18,6,opacity,light);
        g.nextStratum();
        for (int i=0;i<8;i++) {
            Row row=null;
            for (var one:stageRows) if (one.stack==bag[i]) row=one;
            int cx=i%4*18+1,cy=i/4*18+1;
            boolean chosen=row!=null && (row.cheapest || row.best);
            TrackerGlass.tile(pose,cx,cy,16,16,chosen,chosen?Quads.fade(HudTag.accent(style,shade(row.cheapest)),opacity):Quads.fade(HudPaint.ink(light),opacity*.07));
            Slots.item(g,bagItems,i,bag[i],cx,cy,1,opacity*(row==null && mark.on(PALE)?.3:1));
        }
        g.nextStratum();
        if (InventoryHud.numbers()) for (int i=0;i<8;i++) Slots.count(g,i%4*18+1,i/4*18+1,bag[i].getCount(),opacity);
        pose.popMatrix();
        if (!stage.follow(!wide && !stageRows.isEmpty())) return;
        int n=Math.min(3,stageRows.size());
        if (n==0) return;
        float zoom=1.12f*Math.min(1.09f,.85f+.15f*size.value/100f);
        pose.pushMatrix();
        pose.translate(TrackerDialog.W-62-Paper.W*zoom,Menu.STAGE_Y+(STAGE_H-(Paper.HEAD+n*Paper.ROW+8)*zoom)*.5f).scale(zoom,zoom);
        stage.draw(g,stageRows,n,opacity,-1,-1,color.rgb());
        pose.popMatrix();
    }
    @Override void previewClosed() {
        stage.rest();
        stageRows.clear();
        bagItems.clear();
        looked=null;
    }
}
