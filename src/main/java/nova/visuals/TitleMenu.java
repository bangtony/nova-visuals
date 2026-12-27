package nova.visuals;

import java.awt.AlphaComposite;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.joml.Matrix3x2f;

/**
 * The words and buttons of the title screen, in the letters and on the glass of the widgets. Only the name of the player has the pixel
 * font of the game, as it has in a world. Every button of the game stays what it was: ours only presses it. The buttons of other mods get
 * a place on the bar as well.
 */
final class TitleMenu {
    private static final MethodHandle CLEAR,ADD,SHOW,REASON;
    static {
        try {
            var screen=MethodHandles.privateLookupIn(Screen.class,MethodHandles.lookup());
            CLEAR=screen.findVirtual(Screen.class,"clearWidgets",MethodType.methodType(void.class));
            ADD=screen.findVirtual(Screen.class,"addWidget",MethodType.methodType(GuiEventListener.class,GuiEventListener.class));
            SHOW=screen.findVirtual(Screen.class,"addRenderableWidget",MethodType.methodType(GuiEventListener.class,GuiEventListener.class));
            REASON=MethodHandles.privateLookupIn(TitleScreen.class,MethodHandles.lookup())
                    .findVirtual(TitleScreen.class,"getMultiplayerDisabledReason",MethodType.methodType(Component.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot reach the title screen",e);
        }
    }
    private static final int BAR=0,RIGHT=1,QUIET=2;
    /** In units of a card: its height, the part that lights up, the room at its sides, an icon with the gap behind it, and the room between two cards. */
    private static final int H=26,TILE=20,PAD=6,ICON=11,ICON_GAP=4,GAP=5,EDGE=10,RADIUS=8,RIM=(H-TILE)/2,STEP=2*RIM+GAP;
    private static final float LETTERS=9.6f,QUIET_LETTERS=7.8f;
    /** The height of a line in the corners. */
    private static final int LINE=12;
    private static final int RED=0xff5468;

    private TitleMenu() {}

    /** One of our buttons. TitleMenu draws all of them at once, they only keep their state. */
    private static final class Key extends AbstractButton {
        final int place;
        final MenuIcon icon;
        final String text;
        private final AbstractButton game;
        private final Runnable run;
        /** Where it stands, in units, and how wide its words are. */
        int x,w,wide;
        float warm,phase;

        Key(int place,MenuIcon icon,Component text,boolean words,AbstractButton game,Runnable run) {
            super(0,0,1,1,text);
            this.place=place;
            this.icon=icon;
            this.game=game;
            this.run=run;
            String said=text.getString();
            // Nothing opens in the middle of a sentence here.
            while (said.endsWith(".") || said.endsWith("…")) said=said.substring(0,said.length()-1);
            this.text=words?said:"";
        }
        int measure(boolean icons) { return place==QUIET?wide:text.isEmpty()?TILE:2*PAD+wide+(icons?ICON+ICON_GAP:0); }
        @Override public void onPress(InputWithModifiers input) {
            if (game!=null) game.onPress(input);
            else run.run();
        }
        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float delta) {}
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        @Override public void playDownSound(SoundManager sounds) { UiSounds.play(UiSounds.Kind.CLICK); }
        boolean chosen() { return isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard(); }
    }

    private static void accounts() { NovaScreen.open(TrackerDialog.Widget.ACCOUNT_SWITCHER,Minecraft.getInstance()); }
    /** The same button on the screen of the game, when the one of Nova is off. It draws itself. */
    private static final class Account extends AbstractButton {
        private static final int HIGH=20;
        private final Quads pen=new Quads();
        private String name="";
        private float warm;
        private long last;
        Account() { super(0,0,HIGH,HIGH,Component.literal(Panels.ACCOUNT_SWITCHER.title)); }
        @Override public void onPress(InputWithModifiers input) { accounts(); }
        @Override public void playDownSound(SoundManager sounds) { UiSounds.play(UiSounds.Kind.CLICK); }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float delta) {
            if (!HudText.ready()) return;
            var mc=Minecraft.getInstance();
            var style=HudSettings.style();
            name=Panels.NAME_PROTECT.mask(NameProtect.HUD,mc.getUser().getName());
            int wide=(int)Math.ceil(HudText.width(name,9))+31;
            if (getWidth()!=wide || getX()!=mc.gui.screen().width-wide-6) setRectangle(wide,HIGH,mc.gui.screen().width-wide-6,6);
            long now=System.nanoTime();
            boolean hot=isHovered() || isFocused();
            warm+=((hot?1:0)-warm)*(float)(1-Math.exp(-16*Math.clamp((now-last)*1e-9,0.,.05)));
            last=now;
            int back=Quads.fade(style.light()?0xf4f5fa:0x17171a,.86);
            float x=getX(),y=getY(),cy=y+HIGH*.5f;
            pen.clear();
            HudText.bar(pen,x,x+wide,cy,HIGH,back);
            if (warm>.01f) HudText.bar(pen,x+2,x+wide-2,cy,HIGH-4,Quads.fade(HudTag.accent(style),.24*warm));
            HudText.put(pen,name,x+23,cy,9,Quads.fade(HudPaint.ink(style.light()),1));
            HudText.draw(g,pen.shape(),getX()-2,getY()-2,wide+4,HIGH+4,1);
            HudText.icons(g,new IconLayer.Icon[]{HudText.icon(MenuIcon.ACCOUNTS,x+13,cy,12,HudTag.accent(style))},getX(),getY(),wide,HIGH,1);
        }
    }
    private static void account(TitleScreen screen) {
        for (var child:screen.children()) if (child instanceof Account) return;
        try { SHOW.invoke((Screen)screen,(GuiEventListener)new Account()); }
        catch (Throwable e) { throw new IllegalStateException("Cannot put the account on the title screen",e); }
    }
    /** Whose name stands on the button. */
    private static String player="";

    private static TitleScreen owner;
    private static final List<Key> keys=new ArrayList<>();
    private static PaintedTexture mark;
    private static PaintedTexture words;
    private static Future<int[]> widths;
    private static String name="",nick="",version="",game="";
    private static int wideNick,wideVersion;
    /** Pixels of the screen for one unit, and whether the buttons have icons. */
    private static float unit;
    private static int shownW,shownH;
    private static boolean icons,arranged;
    private static int barX,barW,rightX,rightW;
    private static double come;
    private static long last;
    private static Font font() { return Minecraft.getInstance().font; }

    // ---- The buttons ----
    private static boolean ours(TitleScreen screen) {
        for (var child:screen.children()) if (child instanceof Key) return true;
        return false;
    }
    private static String translation(Component text) { return text.getContents() instanceof TranslatableContents t?t.getKey():""; }
    /** The screen has just made its own buttons. Ours take their places. */
    private static void install(TitleScreen screen) {
        var mc=Minecraft.getInstance();
        AbstractButton single=null,multi=null,options=null,quit=null,credits=null;
        var others=new ArrayList<AbstractButton>();
        for (var child:screen.children()) {
            if (!(child instanceof AbstractButton b)) continue;
            switch (translation(b.getMessage())) {
                case "menu.singleplayer" -> single=b;
                case "menu.multiplayer" -> multi=b;
                // Realms has no place here.
                case "menu.online" -> {}
                case "menu.options" -> options=b;
                case "menu.quit" -> quit=b;
                case "title.credits" -> credits=b;
                // Language and accessibility are in the options as well.
                default -> { if (!(b instanceof SpriteIconButton) && b.visible && !b.getMessage().getString().isBlank()) others.add(b); }
            }
        }
        keys.clear();
        if (single!=null) add(BAR,MenuIcon.WORLD,single,true);
        if (multi!=null) {
            var key=add(BAR,MenuIcon.PLAYERS,multi,true);
            if (!multi.active) try {
                var why=(Component)REASON.invokeExact(screen);
                if (why!=null) key.setTooltip(Tooltip.create(why));
            } catch (Throwable ignored) {}
        }
        for (var other:others) add(BAR,MenuIcon.CUBE,other,true);
        keys.add(new Key(BAR,MenuIcon.INVITE,Component.literal(Lang.of("Friends")),true,null,()->NovaScreen.open(Menu.FRIENDS,mc)));
        keys.add(new Key(BAR,MenuIcon.LOGO,Component.literal("Nova"),true,null,()->mc.gui.setScreen(new NovaScreen(screen))));
        if (options!=null) add(BAR,MenuIcon.GEAR,options,true);
        player=mc.getUser().getName();
        var account=new Key(RIGHT,MenuIcon.ACCOUNTS,Component.literal(Panels.NAME_PROTECT.mask(NameProtect.HUD,player)),true,null,TitleMenu::accounts);
        account.setTooltip(Tooltip.create(Component.literal(Panels.ACCOUNT_SWITCHER.title)));
        keys.add(account);
        var look=new Key(RIGHT,MenuIcon.NIGHT,Component.literal(Lang.of("Title Screen")),false,null,()->NovaScreen.open(TrackerDialog.Widget.TITLE_SCREEN,mc));
        look.setTooltip(Tooltip.create(look.getMessage()));
        keys.add(look);
        if (quit!=null) add(RIGHT,MenuIcon.POWER,quit,true);
        if (credits!=null) add(QUIET,null,credits,true);
        try {
            CLEAR.invoke((Screen)screen);
            for (var key:keys) ADD.invoke((Screen)screen,(GuiEventListener)key);
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot put buttons on the title screen",e);
        }
        owner=screen;
        measure();
    }
    /** Letters are measured where they are painted. */
    private static void measure() {
        arranged=false;
        if (version.isEmpty()) {
            version="Nova Visuals "+nova.boot.Boot.version();
            game="Minecraft "+net.minecraft.SharedConstants.getCurrentVersion().name();
        }
        var texts=new String[keys.size()+2];
        var quiet=new boolean[texts.length];
        for (int i=0;i<keys.size();i++) {
            texts[i]=keys.get(i).text;
            quiet[i]=keys.get(i).place==QUIET;
        }
        texts[keys.size()]=version;
        texts[keys.size()+1]=game;
        quiet[keys.size()]=quiet[keys.size()+1]=true;
        widths=Workers.ART.submit(()->{
            var g=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB).createGraphics();
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var all=new int[texts.length];
            for (int i=0;i<all.length;i++) all[i]=texts[i].isEmpty()?0:(int)Math.ceil(HudPaint.width(g,letters(quiet[i],8,texts[i]),texts[i])/8);
            g.dispose();
            return all;
        });
    }
    private static java.awt.Font letters(boolean quiet,float size,String text) { return HudPaint.font(quiet?Menu.MEDIUM:Menu.SEMIBOLD,size*(quiet?QUIET_LETTERS:LETTERS),text); }
    private static Key add(int place,MenuIcon icon,AbstractButton game,boolean words) {
        var key=new Key(place,icon,game.getMessage(),words,game,null);
        key.active=game.active;
        keys.add(key);
        return key;
    }
    /** Gives the screen its own buttons back. */
    private static void restore(TitleScreen screen) {
        if (ours(screen)) screen.init(screen.width,screen.height);
        if (owner==screen) {
            owner=null;
            keys.clear();
        }
    }
    static void leave(Minecraft mc) {
        if (mc.gui.screen() instanceof TitleScreen screen) restore(screen);
        release();
    }
    static void release() {
        if (mark!=null) mark.release();
        if (words!=null) words.release();
        mark=words=null;
        widths=null;
        arranged=false;
        owner=null;
        keys.clear();
        come=0;
        last=0;
        held=false;
    }

    // ---- The places ----
    private static int width(int place,boolean icons) {
        int sum=0,count=0;
        for (var key:keys) if (key.place==place) {
            sum+=key.measure(icons);
            count++;
        }
        return count==0?0:sum+STEP*(count-1)+2*RIM;
    }
    /** False until the letters are measured. */
    private static boolean arrange(int w,int h,int scale) {
        if (arranged && shownW==w && shownH==h) return true;
        if (widths==null || !widths.isDone()) return false;
        int[] wide;
        try { wide=widths.get(); }
        catch (Exception failed) { throw new IllegalStateException("Cannot measure the words of the title screen",failed); }
        for (int i=0;i<keys.size();i++) keys.get(i).wide=wide[i];
        wideVersion=Math.max(wide[keys.size()],wide[keys.size()+1]);
        shownW=w;
        shownH=h;
        // The bar stands in the middle and touches neither the name nor the way out. When there is no room, all of it gets smaller.
        float first=Math.max(1,Math.min(h/585f,w/1035f));
        for (int i=0;i<2;i++) {
            icons=i==0;
            unit=Math.min(first,w*.5f/(width(BAR,icons)*.5f+Math.max(LOGO,width(RIGHT,icons))+EDGE+6));
            if (unit>=1) break;
        }
        barW=width(BAR,icons);
        barX=Math.round((w/unit-barW)*.5f);
        rightW=width(RIGHT,icons);
        rightX=Math.round(w/unit)-EDGE-rightW;
        int at=barX+RIM,right=rightX+RIM;
        float size=unit/scale;
        for (var key:keys) {
            key.w=key.measure(icons);
            if (key.place==QUIET) {
                key.x=EDGE;
                key.setRectangle((int)Math.ceil(key.w*size),(int)Math.ceil(LINE*size),Math.round(EDGE*size),Math.round(h/(float)scale-(EDGE+LINE-2)*size));
                continue;
            }
            key.x=key.place==BAR?at:right;
            if (key.place==BAR) at+=key.w+STEP;
            else right+=key.w+STEP;
            key.setRectangle((int)Math.ceil((key.w+2*RIM)*size),(int)Math.ceil(H*size),Math.round((key.x-RIM)*size),Math.round(EDGE*size));
        }
        arranged=true;
        if (words!=null) words.release();
        // The bar, below it the way out, and below that the corners.
        words=new PaintedTexture("title_words",(px(sheet())+2)/2,(2*px(H)+px(2*LINE)+2)/2);
        return true;
    }
    private static int px(float units) { return Math.round(units*unit); }
    private static int sheet() {
        int quiet=0;
        for (var key:keys) if (key.place==QUIET) quiet=key.w;
        return Math.max(Math.max(barW,rightW),quiet+wideVersion+8);
    }
    private record Word(String text,int place,float x,boolean active) {}
    private record Look(boolean light,List<Word> words,float unit,int sheet) {}
    /** The words are painted in the very pixels of the screen, so they are as sharp as they can be. */
    private static void letter(boolean light) {
        if (words.shown() instanceof Look look && look.light==light) return;
        var all=new ArrayList<Word>();
        for (var key:keys) {
            float x=key.place==QUIET?0:key.x-(key.place==BAR?barX:rightX)+PAD+(icons?ICON+ICON_GAP:0);
            if (!key.text.isEmpty()) all.add(new Word(key.text,key.place,x,key.active));
        }
        String mod=version,own=game;
        var look=new Look(light,List.copyOf(all),unit,sheet());
        words.request(look,g->{
            // The painter works in halves of a pixel.
            g.scale(.5,.5);
            int row=Math.round(H*look.unit),line=Math.round(LINE*look.unit);
            var whole=g.getComposite();
            for (var word:look.words) {
                boolean quiet=word.place==QUIET;
                var font=letters(quiet,look.unit,word.text);
                double cy=quiet?2*row+line*.5:row*(word.place==RIGHT?1.5:.5);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,word.active?1:.38f));
                HudPaint.text(g,font,word.text,quiet?0xffffff:HudPaint.ink(look.light),word.x*look.unit,cy);
                g.setComposite(whole);
            }
            for (int i=0;i<2;i++) {
                String text=i==0?own:mod;
                var font=letters(true,look.unit,text);
                HudPaint.text(g,font,text,i==0?0xb6b8c4:0xffffff,look.sheet*look.unit-HudPaint.width(g,font,text),2*row+line*(i+.5));
            }
            return 0;
        });
    }
    /** The width of the logo with the name. */
    private static final int LOGO=129;
    private static final float LOGO_SCALE=.773f;

    // ---- The picture ----
    /** True when the screen of the game has nothing left to draw. */
    static boolean draw(TitleScreen screen,GuiGraphicsExtractor g,int mx,int my,float delta) {
        var mc=Minecraft.getInstance();
        if (!Panels.TITLE_SCREEN.enabled) {
            if (mark!=null || owner!=null) {
                restore(screen);
                release();
            }
            account(screen);
            return false;
        }
        // Somebody else plays now: the button gets another width.
        if (ours(screen) && !player.equals(mc.getUser().getName())) restore(screen);
        if (!ours(screen)) install(screen);
        TitleStage.show(true);
        if (mark==null) {
            mark=new PaintedTexture("title_name",TitleMark.SMALL_W,TitleMark.SMALL_H);
            mark.request("Nova Visuals",paper->{
                // The icons need their geometry on the first frame.
                IconLayer.geometry();
                return TitleMark.paintSmall(paper,HudPaint.font(Menu.SEMIBOLD,18.5f,"Nova Visuals"),"Nova Visuals");
            });
        }
        var window=mc.getWindow();
        int scale=window.getGuiScale();
        boolean light=HudSettings.style().light();
        if (!arrange(window.getWidth(),window.getHeight(),scale)) return true;
        letter(light);
        if (!mark.ready() || !words.ready()) return true;
        name(mc);
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        // Back from another screen everything comes again, only faster.
        if (now-last>400_000_000L) come=last==0?0:.35;
        last=now;
        come=Math.min(1,come+dt/.70);

        double shown=come*come*(3-2*come);
        int accent=HudSettings.style().visibleAccent()&0xffffff;
        float size=unit/scale;
        // Whole pixels while it comes from above, or the letters would tremble.
        int down=(int)Math.round((shown-1)*(H+EDGE)*unit);
        var pose=g.pose();
        pose.pushMatrix();
        pose.scale(size,size).translate(0,down/unit);
        for (var key:keys) {
            key.extractRenderState(g,mx,my,delta);
            boolean hot=key.active && (key.isHovered() || key.chosen());
            key.warm+=((hot?1:0)-key.warm)*(float)(1-Math.exp(-dt*16));
            if (key.warm<.004f) key.warm=0;
            // An icon that has begun to move goes on to the end. The one of this screen always moves, like the night does.
            if (key.icon!=null && (hot || key.phase>0 || key.icon==MenuIcon.NIGHT)) {
                key.phase+=(float)(dt/IconMotion.seconds(key.icon));
                if (key.phase>=1) key.phase=hot || key.icon==MenuIcon.NIGHT?key.phase%1:0;
            }
        }
        // Every button is a card of its own.
        for (var key:keys) if (key.place!=QUIET) {
            pose.pushMatrix();
            pose.translate(key.x-RIM,EDGE);
            TrackerGlass.sheet(pose,key.w+2*RIM,H,RADIUS,shown,light);
            pose.popMatrix();
        }
        g.nextStratum();
        for (var key:keys) if (key.place!=QUIET && key.warm>0) {
            int tint=key.icon==MenuIcon.POWER?RED:accent;
            TrackerGlass.tile(pose,key.x,EDGE+(H-TILE)/2,key.w,TILE,false,Quads.fade(tint,(light?.20:.26)*key.warm*shown));
            if (key.chosen()) TrackerGlass.tile(pose,key.x,EDGE+(H-TILE)/2,key.w,TILE,true,Quads.fade(tint,shown));
        }
        g.nextStratum();
        int count=0;
        for (var key:keys) if (key.place!=QUIET && (icons || key.text.isEmpty())) count++;
        if (count>0) icons(pose,accent,shown,count);
        pose.popMatrix();
        pose.pushMatrix();
        pose.scale(1f/scale,1f/scale);
        int white=Quads.fade(0xffffff,shown),row=px(H);
        words.piece(g,px(barX),px(EDGE)+down,0,0,px(barW),row,white);
        if (rightW>0) words.piece(g,px(rightX),px(EDGE)+down,0,row,px(rightW),row,white);
        // The corners: whose game it is, and the versions.
        int line=px(LINE),low=shownH-px(EDGE-2)-line;
        for (var key:keys) if (key.place==QUIET)
            words.piece(g,px(EDGE),low,0,2*row,px(key.w),line,Quads.fade(0xffffff,(.42+.45*key.warm)*shown));
        int from=px(sheet())-px(wideVersion);
        words.piece(g,shownW-px(EDGE)-px(wideVersion),low-line,from,2*row,px(wideVersion),2*line,Quads.fade(0xffffff,.90*shown));
        pose.popMatrix();
        // The logo and the name look as they do in the menu, always in the accent.
        pose.pushMatrix();
        pose.scale(size,size).translate(EDGE,EDGE+H*.5f).scale(LOGO_SCALE,LOGO_SCALE);
        TitleMark.drawSmall(pose,mark.setup(),HudSettings.style().light()?HudSettings.style().withLight(false):HudSettings.style(),shown,true,true,mark.result());
        pose.popMatrix();

        if (Panels.TITLE_SCREEN.show.on(TitleView.PLAYER)) {
            nick(g,scale);
            turn(mc,dt,mx,my);
        }
        return true;
    }
    private static void icons(Matrix3x2f pose,int accent,double shown,int count) {
        var all=new IconLayer.Icon[count];
        var state=new float[2*count];
        int i=0;
        for (var key:keys) {
            if (key.place==QUIET || !icons && !key.text.isEmpty()) continue;
            // Alone on its card it may be a little larger.
            boolean alone=key.text.isEmpty();
            float size=(alone?13:ICON)/24f;
            all[i]=new IconLayer.Icon(key.icon,key.x+(alone?key.w*.5f:PAD+ICON*.5f),EDGE+H*.5f,size,size,key.icon==MenuIcon.POWER?RED:accent,key.active?1:.4f,null,0,0,0,0);
            state[2*i]=Math.min(key.phase,.99999f);
            i++;
        }
        var matrix=new Matrix3x2f(pose);
        int right=Math.round(shownW/unit);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new IconLayer.Layer(
                new IconLayer.Run[]{new IconLayer.Run(all,state,0,0,right,2*EDGE+H,0,0,1,(float)shown,null)},
                matrix,new ScreenRectangle(0,0,right,2*EDGE+H).transformMaxBounds(matrix),0,0,IconLayer.setup()));
    }
    /** The name is measured only when it is another one. */
    private static void name(Minecraft mc) {
        String now=mc.getUser().getName(),own=Panels.NAME_PROTECT.mask(NameProtect.HUD,now);
        if (!own.equals(nick) || !now.equals(name)) {
            name=now;
            nick=own;
            wideNick=font().width(nick);
        }
    }
    /** The name above the head, in whole steps of the pixel font. */
    private static void nick(GuiGraphicsExtractor g,int scale) {
        var me=TitleStage.me();
        if (!me.here()) return;
        double shown=Math.clamp((TitleStage.there()-.6)/.4,0,1);
        if (shown<=0 || wideNick==0) return;
        int size=Math.max(1,Math.round(Math.min(shownH/312f,shownW/552f)));
        double x=TitleStage.screenX()*shownW,y=TitleStage.screenY(2.16)*shownH;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)(Math.round(x-wideNick*size*.5)/(double)scale),(float)(Math.round(y-9*size)/(double)scale)).scale(size/(float)scale,size/(float)scale);
        g.text(font(),nick,0,0,Quads.fade(0xffffff,shown),true);
        pose.popMatrix();
    }

    // ---- The player can be turned around with the mouse ----
    private static boolean held,pressed,moved;
    private static double from,push,idle;
    private static void turn(Minecraft mc,double dt,int mx,int my) {
        var me=TitleStage.me();
        boolean down=mc.mouseHandler.isLeftPressed() && mc.gui.screen()==owner;
        double x=mc.mouseHandler.xpos()/Math.max(1,mc.getWindow().getScreenWidth());
        double y=mc.mouseHandler.ypos()/Math.max(1,mc.getWindow().getScreenHeight());
        if (down && !pressed) {
            double wide=shownH/(double)shownW;
            held=Math.abs(x-TitleStage.screenX())<.13*wide && y>TitleStage.screenY(2.05) && y<TitleStage.screenY(-.1);
            moved=false;
            from=x;
        }
        pressed=down;
        if (held && down) {
            double by=(x-from)*shownW/(double)shownH*7;
            from=x;
            if (Math.abs(by)>1e-4) moved=true;
            me.spin+=by;
            if (dt>0) push=push*.7+by/dt*.3;
            idle=0;
            return;
        }
        if (held) {
            held=false;
            if (!moved) me.wave();
        }
        idle+=dt;
        me.spin+=push*dt;
        push*=Math.exp(-dt*3.2);
        // After a while the player looks at you again, by the shorter way.
        if (idle>2.6 && me.spin!=0) {
            double home=Math.rint(me.spin/Math.TAU)*Math.TAU;
            me.spin=home+(me.spin-home)*Math.exp(-dt*2.4);
            if (Math.abs(me.spin-home)<1e-3) me.spin=push=0;
        }
    }
}
