package nova.visuals;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Glass cards about switched features and worn out armor. */
public final class NotificationsHud {
    /** The last one is a button: it opens the editor in which the cards are moved. */
    static final String[] CHIPS={"Modules","Low armor","Position"};
    static final int POSITION=2;
    static final String[] LABELS={"Duration","Max toasts","Scale"};
    static final int[] MIN={1,1,60};
    static final int[] MAX={8,6,150};
    static final int[] INIT={3,4,100};
    static final String[] UNITS={" s","","%"};

    static final MenuIcon[] ICONS={MenuIcon.SWITCH,MenuIcon.ARMOR,MenuIcon.MOVE};

    static final int STAGE_H=210, TILE_Y=384, TEST_Y=702, DIALOG_H=764;
    static final int CHIP=7400, TEST=7405, TRACK=7410, LESS=7420, MORE=7430;

    static volatile boolean enabled;
    /** Switched features, worn armor, and the upper corner for those who have not moved the cards yet. */
    static final boolean[] chips={true,true,false};
    /** The middle of the first card in parts of the screen. Nobody has moved it while this is not a number. */
    private static double placeX=Double.NaN,placeY=Double.NaN;
    static final int[] values=INIT.clone();

    // The height and the corners are shared with tracker_glass.fsh.
    static final int CARD_W=312, CARD_H=64;
    private static final int GAP=8, MAX_SLOTS=6;
    private static final EquipmentSlot[] ARMOR_SLOTS={
            EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] SLOT_NAMES={"Helmet","Chestplate","Leggings","Boots"};

    private static final class Toast {
        final String title, value;
        final MenuIcon icon;
        final Toggle toggle;
        String subtitle;
        long durationNs;
        PaintedTexture card;
        Look look;
        // Zero until its picture is ready.
        long startNs;
        // The place in the stack. It glides when an older one leaves.
        float place=-1;
        /** The value is a plain number, not a warning. */
        boolean calm;
        /** From Friends: a click leads there. */
        boolean news;
        Toast(MenuIcon icon,String title,String subtitle,String value,Toggle toggle,long durationNs) {
            this.icon=icon;
            this.title=title;
            this.subtitle=subtitle;
            this.value=value;
            this.toggle=toggle;
            this.durationNs=durationNs;
        }
    }
    /** Everything that affects the pixels. The switch is a copy of its own, so a new one means a new picture. */
    private record Look(MenuIcon icon,String title,String subtitle,String value,boolean calm,Toggle toggle,int accent,Appearance style) {}

    /** Cards of one place on the screen. Main thread only. */
    private static final class Stack {
        final ArrayList<Toast> active=new ArrayList<>(MAX_SLOTS);
        final ArrayList<PaintedTexture> spare=new ArrayList<>(MAX_SLOTS);
        long last;

        void push(Toast toast,int limit) {
            while (active.size()>=limit) drop(0);
            active.add(toast);
        }
        void drop(int index) {
            var card=active.remove(index).card;
            if (card!=null) spare.add(card);
        }
        void clear() {
            while (!active.isEmpty()) drop(active.size()-1);
            for (var card:spare) card.release();
            spare.clear();
        }

        /** Above a menu the glass is drawn after everything else, see GlassAbove. */
        boolean above;
        /** The right end of the cards and the edge from which they grow, in the units of the pose. They come from this side. */
        void draw(GuiGraphicsExtractor g,float right,float edge,float s,boolean top,int side,double opacity) {
            long now=System.nanoTime();
            float dt=Math.clamp((now-last)*1e-9f,0f,.1f);
            last=now;
            for (int i=active.size()-1;i>=0;i--) {
                var t=active.get(i);
                if (t.startNs!=0 && now-t.startNs>=t.durationNs) drop(i);
            }
            var style=HudSettings.style();
            var pose=g.pose();
            for (int i=0;i<active.size();i++) {
                var t=active.get(i);
                if (t.card==null) t.card=spare.isEmpty()?new PaintedTexture("notification",CARD_W,CARD_H):spare.removeLast();
                // The switch turns once the card has arrived.
                boolean moved=t.toggle!=null && t.startNs!=0 && now-t.startNs>FLIP && t.toggle.advance(dt,false);
                if (moved || t.look==null || !t.look.style.equals(style))
                    t.look=new Look(t.icon,Lang.of(t.title),t.news && t.icon==MenuIcon.CHAT?t.subtitle:Lang.of(t.subtitle),t.value,t.calm,t.toggle==null?null:t.toggle.still(),style.visibleAccent(),style);
                var look=t.look;
                t.card.request(look,paper->paint(paper,look));
                if (t.startNs==0) {
                    if (!t.card.shows(look)) continue;
                    t.startNs=now;
                }
                t.place=t.place<0?i:t.place+(i-t.place)*(float)-Math.expm1(-dt*14f);
                double age=now-t.startNs;
                double in=ThemeTransition.radiusFraction(Math.clamp(age/IN,0,1));
                double out=Math.clamp((t.durationNs-age)/OUT,0,1);
                double shown=Math.min(in,out*out*(3-2*out))*opacity;
                if (shown<=.01) continue;
                float x=right-CARD_W*s+(float)(34*side*(1-Math.min(in,out)))*s;
                float y=edge+(top?t.place:-t.place)*(CARD_H+GAP)*s-(top?0:CARD_H*s);
                if (above) {
                    GlassAbove.add(x,y,CARD_W*s,CARD_H*s,17*s,shown,t.card.setup());
                    continue;
                }
                pose.pushMatrix();
                pose.translate(x,y).scale(s,s);
                g.nextStratum();
                TrackerGlass.card(pose,TrackerGlass.Card.TOAST,CARD_W,shown);
                g.nextStratum();
                t.card.draw(g,CARD_W,CARD_H,(int)Math.round(shown*255));
                pose.popMatrix();
            }
        }
    }
    private static final long IN=230_000_000L,OUT=260_000_000L,FLIP=190_000_000L;
    private static final Stack live=new Stack(),sample=new Stack(),placing=new Stack();
    /** Above the menu of the mod the cards stand in its lower right corner, a little larger than in the game. */
    private static final double MENU=1.12;
    private static boolean pressed;
    private static final boolean[] warnedArmor=new boolean[4];
    private static final long ARMOR_CHECK=250_000_000L;
    private static long armorAt;

    private NotificationsHud() {}

    static int rowY(int i) { return 476+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    private static Toast feature(String name,boolean on,long duration) {
        var toggle=new Toggle(!on);
        toggle.flip();
        return new Toast(Menu.iconOf(name),name,on?"Enabled":"Disabled",null,toggle,duration);
    }

    public static void module(String name,boolean on) {
        if (!enabled || !chips[0]) return;
        // A second click on the same feature turns the switch of its card instead of adding another card.
        for (var t:live.active) {
            if (t.toggle==null || !t.title.equals(name)) continue;
            if (t.toggle.isOn()!=on) t.toggle.flip();
            t.subtitle=on?"Enabled":"Disabled";
            if (t.startNs!=0) t.startNs=Math.max(t.startNs,System.nanoTime()-Math.max(IN,FLIP));
            t.look=null;
            return;
        }
        // The switch itself is heard already, a second sound on top of it is too much.
        live.push(feature(name,on,values[0]*1_000_000_000L),values[1]);
    }

    public static void info(String title,String subtitle) {
        if (enabled) push(new Toast(Menu.iconOf(title),title,subtitle,null,null,values[0]*1_000_000_000L));
    }

    /** What a feature has just done. A second one changes the card that is still there. The value stands on the right. */
    static void done(MenuIcon icon,String title,String subtitle,String value,boolean calm) {
        if (!enabled) return;
        long now=System.nanoTime();
        var toast=new Toast(icon,title,subtitle,value,null,values[0]*1_000_000_000L);
        toast.calm=calm;
        for (int i=0;i<live.active.size();i++) {
            var t=live.active.get(i);
            if (t.icon!=icon || t.toggle!=null || !t.title.equals(title)) continue;
            // It keeps its place and its picture until the new one is painted.
            toast.card=t.card;
            toast.place=t.place;
            if (t.startNs!=0) toast.startNs=Math.max(t.startNs,now-IN);
            live.active.set(i,toast);
            return;
        }
        push(toast);
    }

    /** News from Friends. That page has its own switches, so the cards come also while this feature is off. */
    static void friend(MenuIcon icon,String title,String subtitle) {
        long now=System.nanoTime(),duration=(values[0]+1)*1_000_000_000L;
        if (icon!=MenuIcon.CHAT) subtitle=Lang.of(subtitle);
        // A long message is cut, or its letters would get too narrow to read.
        if (subtitle.codePointCount(0,subtitle.length())>34) subtitle=subtitle.substring(0,subtitle.offsetByCodePoints(0,32)).stripTrailing()+"…";
        // Another message of the same friend changes the card that is still there.
        for (var t:live.active) {
            if (t.icon!=icon || t.toggle!=null || !t.title.equals(title)) continue;
            t.subtitle=subtitle;
            if (t.startNs!=0) t.startNs=Math.max(t.startNs,now-IN);
            t.look=null;
            UiSounds.play(UiSounds.Kind.NOTIFY);
            return;
        }
        var toast=new Toast(icon,title,subtitle,null,null,duration);
        toast.news=true;
        push(toast);
    }

    /** Works also while the feature is off, so that one can look at it first. */
    static void testToast() {
        push(new Toast(MenuIcon.BELL,"Notifications","This is where they appear",null,null,values[0]*1_000_000_000L));
    }

    private static void push(Toast toast) {
        live.push(toast,values[1]);
        UiSounds.play(UiSounds.Kind.NOTIFY);
    }

    /** True while the cards need a place above the menu. */
    static boolean busy() { return enabled || !live.active.isEmpty(); }

    public static void render(GuiGraphicsExtractor g) {
        long now=System.nanoTime();
        if (enabled && chips[1] && now-armorAt>=ARMOR_CHECK) {
            armorAt=now;
            checkLowArmor();
        }
        var screen=Minecraft.getInstance().gui.screen();
        if (live.active.isEmpty()) {
            if (!enabled && !live.spare.isEmpty()) live.clear();
            return;
        }
        if (screen instanceof EnemyEditor editor && editor.piece()==HudPiece.TOASTS) return;
        live.above=screen instanceof NovaScreen;
        if (live.above) {
            var menu=(NovaScreen)screen;
            live.draw(g,(float)menu.cardsRight(),(float)menu.cardsBottom(),menuScale(),false,1,1);
        } else draw(g,live);
    }
    private static float menuScale() {
        var window=Minecraft.getInstance().getWindow();
        return (float)(MENU*UpdateCard.size(window.getHeight())/window.getGuiScale());
    }
    /** A click on a card above the menu puts it away, and one from Friends opens what it is about. */
    static boolean mouse(net.minecraft.client.input.MouseButtonInfo button,int action) {
        if (action!=com.mojang.blaze3d.platform.InputConstants.PRESS) {
            boolean taken=pressed;
            pressed=false;
            return taken;
        }
        var game=Minecraft.getInstance();
        if (live.active.isEmpty() || !live.above || !(game.gui.screen() instanceof NovaScreen menu)) return false;
        var window=game.getWindow();
        float s=menuScale();
        double x=menu.cardsRight()-game.mouseHandler.getScaledXPos(window),y=game.mouseHandler.getScaledYPos(window)-menu.cardsBottom();
        if (x<0 || x>CARD_W*s) return false;
        for (var t:live.active) {
            double top=-t.place*(CARD_H+GAP)*s-CARD_H*s;
            // One that is already leaving lets the click through.
            if (t.startNs==0 || System.nanoTime()-t.startNs>t.durationNs-OUT || y<top || y>=top+CARD_H*s) continue;
            pressed=true;
            t.startNs=Math.min(t.startNs,System.nanoTime()-t.durationNs+OUT);
            if (t.news && button.button()==com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) Friends.get().about(t.title,t.icon,game);
            return true;
        }
        return false;
    }
    private static void draw(GuiGraphicsExtractor g,Stack stack) {
        int w=g.guiWidth(),h=g.guiHeight();
        float s=scale(w,h),x=centerX(w,h),y=centerY(w,h);
        boolean down=down(w,h);
        float room=moved()?0:armorRoom(w,h,x-CARD_W*.5f*s,down,16*s,CARD_H*s);
        stack.draw(g,x+CARD_W*.5f*s,down?y-CARD_H*.5f*s+room:y+CARD_H*.5f*s-room,s,down,side(w,h),1);
    }

    // The place of the first card. The others stand beside it, away from the edge or from the widget that holds it.
    static float scale(int w,int h) { return EnemyHud.unit(w,h)*values[2]/100f; }
    static boolean moved() { return !Double.isNaN(placeX); }
    static float centerX(int w,int h) {
        float s=scale(w,h),half=CARD_W*.5f*s;
        return moved()?Math.clamp((float)(placeX*w),Math.min(half,w*.5f),Math.max(w-half,w*.5f)):w-16*s-half;
    }
    static float centerY(int w,int h) {
        float s=scale(w,h),half=CARD_H*.5f*s;
        return moved()?Math.clamp((float)(placeY*h),Math.min(half,h*.5f),Math.max(h-half,h*.5f)):chips[2]?16*s+half:h-16*s-half;
    }
    static void position(double x,double y) {
        placeX=Math.clamp(x,0,1);
        placeY=Math.clamp(y,0,1);
    }
    private static boolean down(int w,int h) {
        var link=HudLinks.of(HudPiece.TOASTS.id);
        if (link!=null && link.now.upright() && HudPiece.shown(link.parent)!=null) return link.now==HudLinks.Side.BELOW;
        return moved()?centerY(w,h)<h*.5f:chips[2];
    }
    private static int side(int w,int h) { return centerX(w,h)<w*.42f?-1:1; }
    /** Back to the corner. */
    static void home() {
        HudLinks.free(HudPiece.TOASTS.id);
        chips[2]=false;
        placeX=placeY=Double.NaN;
    }
    /** Cards that stay, for the editor. */
    static void layout(GuiGraphicsExtractor g) {
        int count=Math.min(values[1],3);
        while (placing.active.size()>count) placing.drop(placing.active.size()-1);
        while (placing.active.size()<count) {
            int i=placing.active.size();
            placing.active.add(i==1?worn(1,18,Long.MAX_VALUE/2):feature(i==0?"Minimap":"Constellations",i==0,Long.MAX_VALUE/2));
        }
        draw(g,placing);
    }
    /** Whether a card or a sample is on the screen. */
    static boolean visible() { return !live.active.isEmpty() || !placing.active.isEmpty(); }

    private static int turn;
    private static long pushed;
    /** The same cards inside the settings, with the chosen time, number, size and corner. */
    static void preview(GuiGraphicsExtractor g,double opacity) {
        float s=.9f*values[2]/100f;
        int room=Math.max(1,(int)((STAGE_H-28+GAP*s)/((CARD_H+GAP)*s)));
        int count=Math.min(values[1],room);
        long now=System.nanoTime(),duration=values[0]*1_000_000_000L;
        while (sample.active.size()>count) sample.drop(0);
        if ((chips[0] || chips[1]) && (sample.active.isEmpty() || now-pushed>duration/count+60_000_000L)) {
            pushed=now;
            boolean armor=chips[1] && (!chips[0] || turn%3==1);
            sample.push(armor?worn(1,18,duration):feature(turn%3==0?"Constellations":"Minimap",turn%2==0,duration),count);
            turn++;
        }
        var window=Minecraft.getInstance().getWindow();
        int w=window.getGuiScaledWidth(),h=window.getGuiScaledHeight();
        boolean down=down(w,h);
        // On the stage they stand on the same side as on the screen.
        float left=32+16+CARD_W*s,right=TrackerDialog.W-32-16,part=(float)Math.clamp((centerX(w,h)/w-.2)/.6,0,1);
        sample.draw(g,left+(right-left)*part,down?Menu.STAGE_Y+14:Menu.STAGE_Y+STAGE_H-14,s,down,side(w,h),opacity);
    }
    static void releasePreview() {
        sample.clear();
        placing.clear();
    }

    private static Toast worn(int slot,int percent,long duration) {
        return new Toast(MenuIcon.ARMOR,"Low armor",Lang.with("{0} is wearing out",Lang.of(SLOT_NAMES[slot])),percent+"%",null,duration);
    }

    private static void checkLowArmor() {
        var player=Minecraft.getInstance().player;
        if (player==null || player.isSpectator()) return;
        for (int i=0;i<ARMOR_SLOTS.length;i++) {
            ItemStack stack=player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                warnedArmor[i]=false;
                continue;
            }
            int pct=ArmorHud.durability(stack);
            if (pct<=20 && !warnedArmor[i]) {
                warnedArmor[i]=true;
                push(worn(i,pct,values[0]*1_000_000_000L));
            } else if (pct>25) {
                warnedArmor[i]=false;
            }
        }
    }

    /** How far the stack moves so that the armor widget in the same corner stays readable. */
    private static float armorRoom(int gw,int gh,float left,boolean top,float margin,float card) {
        if (!HudSettings.armor() || Minecraft.getInstance().gui.screen()!=null) return 0;
        int count=ArmorHud.equipped();
        if (count==0) return 0;
        float s=ArmorHud.scale(gw,gh);
        if (ArmorHud.center(gw,s)+ArmorHud.W*.5f*s<=left) return 0;
        float from=ArmorHud.top(gh,s,0,count),to=from+ArmorHud.height(count)*s;
        // Only an armor widget that reaches into the first card moves the stack.
        if (top) return from<margin+card?to:0;
        return to>gh-margin-card?gh-from:0;
    }

    public static void resetRender() {
        live.clear();
        releasePreview();
        for (int i=0;i<4;i++) warnedArmor[i]=false;
    }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,TILE_Y,CHIPS.length);
        if (option>=0) return CHIP+option;
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        if (Math.abs(y-TEST_Y)<=35 && x>=TrackerDialog.EDIT_X && x<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W) return TEST;
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        int step=i==2?5:1;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        chips[0]=chips[1]=true;
        home();
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("notifications","false"));
        boolean[] def={true,true,false};
        for (int i=0;i<CHIPS.length;i++)
            chips[i]=Boolean.parseBoolean(p.getProperty("notifications.chip"+i,Boolean.toString(def[i])));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"notifications.p"+i,INIT[i],MIN[i],MAX[i]);
        placeX=placeY=Double.NaN;
        try {
            double x=Double.parseDouble(p.getProperty("notifications.x","NaN")),y=Double.parseDouble(p.getProperty("notifications.y","NaN"));
            if (Double.isFinite(x) && Double.isFinite(y)) position(x,y);
        } catch (NumberFormatException ignored) { /* The corner. */ }
    }

    static void save(Properties p) {
        p.setProperty("notifications",Boolean.toString(enabled));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("notifications.chip"+i,Boolean.toString(chips[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("notifications.p"+i,Integer.toString(values[i]));
        if (moved()) {
            p.setProperty("notifications.x",Double.toString(placeX));
            p.setProperty("notifications.y",Double.toString(placeY));
        } else {
            p.remove("notifications.x");
            p.remove("notifications.y");
        }
    }

    /** Artwork thread. */
    private static int paint(Graphics2D g,Look look) {
        boolean light=look.style.light();
        boolean off=look.toggle!=null && !look.toggle.isOn();
        int color=look.value!=null && !look.calm?HudPaint.warning(light):off?HudPaint.dim(light):look.accent;
        g.setColor(new Color((off?0x20000000:0x30000000)|color&0xffffff,true));
        g.fillRoundRect(12,12,40,40,24,24);
        look.icon.draw(g,32.,32.,23.,color);

        double end=CARD_W-16;
        if (look.toggle!=null) {
            look.toggle.draw(g,end-22,CARD_H*.5,44/75.,look.style);
            end-=54;
        } else if (look.value!=null) {
            var font=Menu.SEMIBOLD.deriveFont(20f);
            float width=HudPaint.width(g,font,look.value);
            HudPaint.text(g,font,look.value,color,end-width,CARD_H*.5);
            end-=width+10;
        }
        line(g,look.title,18f,HudPaint.ink(light),23,end);
        line(g,look.subtitle,14.5f,HudPaint.dim(light),43,end);
        return 0;
    }
    private static void line(Graphics2D g,String text,float size,int ink,int cy,double end) {
        var font=HudPaint.font(size>16?Menu.SEMIBOLD:Menu.MEDIUM,size,text);
        double fit=Math.min(1,(end-64)/HudPaint.width(g,font,text));
        var before=g.getTransform();
        g.translate(64,cy);
        g.scale(fit,1);
        HudPaint.text(g,font,text,ink,0,0);
        g.setTransform(before);
    }
}
