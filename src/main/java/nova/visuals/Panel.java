package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;

/**
 * A feature with a settings window put together from ready parts. The parts are laid out from top to bottom in the order of
 * their creation. They answer the mouse, keep their values and are written to the settings under the id of the feature.
 * Menu.panelControls draws them, and Panels knows the page of every feature.
 */
abstract class Panel {
    /** The first number of all parts. Every part has room for this many places of its own. */
    static final int FIRST=20000, ROOM=100, STAGE_FIRST=FIRST-64;
    static final int STAGE_H=MiniWorld.H;

    final String id,title,description,words;
    final MenuIcon icon;
    final TrackerDialog.Widget widget;
    final List<Part> parts=new ArrayList<>();
    volatile boolean enabled;
    final boolean effective() { return enabled && !ServerPolicy.current().blocks(widget); }
    private Tint tint;
    int height=Menu.STAGE_Y+STAGE_H+32;
    private boolean lines;

    /** The description is for the card, the words are for the search. The window has the same name as the settings. */
    Panel(String id,String title,MenuIcon icon,String description,String words) {
        this.id=id;
        this.title=title;
        this.icon=icon;
        this.description=description;
        this.words=words;
        widget=TrackerDialog.Widget.valueOf(id.toUpperCase(java.util.Locale.ROOT));
    }

    /** The small world on the stage. Null when the window shows something else there. */
    MiniWorld.Scene scene() { return null; }
    /** Draws over the stage with the current settings. Only while the window is open. */
    void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {}
    /** Frees what the preview has used. */
    void previewClosed() {}
    /** Stands in the place of the stage. Set before the first part is added. */
    RowList list;
    int stageHeight() { return list==null?STAGE_H:list.height(); }
    /** The parts and the list always take the usual width on the left. What a wider window has on its right is painted by itself. */
    int width() { return TrackerDialog.W; }
    int least() { return 0; }
    void beside(Menu m) {}
    /** Whether the header has the button Reset. */
    boolean resets() { return true; }
    /** What the list shows now. */
    RowList.View view() { return null; }
    /** A click on a row of the list, or on its button from 1. The row -1 is the button above the list. */
    void picked(int row,int tool) {}
    /** Something in the window is different now. */
    void changed() {}
    /** The feature was switched on or off. */
    void switched() {}
    /** The key of a part was pressed in the game. */
    void pressed(Key key) {}

    // All of these only happen while the feature is on.
    void tick(Minecraft game) {}
    void attacked(LocalPlayer player,Entity target) {}
    void damaged(ClientboundDamageEventPacket packet) {}
    void message(Component text) {}
    /** Puts its cards on the HUD. */
    void render(GuiGraphicsExtractor g,DeltaTracker delta) {}
    /** Draws into the world, after everything solid. */
    void draw(LevelRenderState state,RenderTarget target) {}

    /** The world is gone, or this version of the mod. Everything held for it goes as well. Also without being on. */
    void closed() {}

    /** One row of the window. */
    abstract static class Part {
        final String key;
        /** The middle of the row, and the number of its first place. */
        int cy,first;
        /** Above this row there is a line across the window. Below 0 without one. */
        int separator=-1;
        /** Whether it does anything with the other settings as they are. Null when it always does. */
        BooleanSupplier when;

        Part(String key) { this.key=key; }
        final boolean active() { return when==null || when.getAsBoolean(); }
        abstract int half();
        /** The place under this point, from 0. Below 0 without one. */
        abstract int at(double x,double y);
        void reset() {}
        void load(Properties p,String name) {}
        void save(Properties p,String name) {}
    }

    /** Up to four things in a row that are switched on or off. */
    static final class Options extends Part {
        final String[] names;
        final MenuIcon[] icons;
        final boolean[] initial,on;
        Options(String key,String[] names,MenuIcon[] icons,boolean... initial) {
            super(key);
            this.names=names;
            this.icons=icons;
            this.initial=initial;
            on=initial.clone();
        }
        private int restrictedMask;
        private TrackerDialog.Widget owner;
        void restrict(int... indices) {
            for (int i:indices) restrictedMask|=1<<i;
        }
        boolean locked(int i) { return (restrictedMask & (1<<i))!=0 && ServerPolicy.limited(owner); }
        boolean on(int i) { return on[i] && !locked(i); }
        @Override int half() { return Menu.OPTION_H/2; }
        @Override int at(double x,double y) { return Menu.optionAt(x,y,cy,names.length); }
        @Override void reset() { for (int i=0;i<on.length;i++) if (!locked(i)) on[i]=initial[i]; }
        @Override void load(Properties p,String name) {
            for (int i=0;i<on.length;i++) on[i]=Boolean.parseBoolean(p.getProperty(name+i,Boolean.toString(initial[i])));
        }
        @Override void save(Properties p,String name) { for (int i=0;i<on.length;i++) p.setProperty(name+i,Boolean.toString(on[i])); }
    }

    /** Many names in rows of four. Each click makes one of them needed, not wanted, or neither again. */
    static final class Marks extends Part {
        static final int NEEDED=1,UNWANTED=2;
        private static final int STEP=60,HIGH=50;
        private volatile int rows=1;
        // The feature owns the states and writes them down.
        volatile String[] names={};
        volatile byte[] states={};
        Marks(String key) { super(key); }
        void show(String[] names,byte[] states) {
            this.states=states;
            this.names=names;
            rows=Math.max(1,(names.length+3)/4);
        }
        int x(int i) { return Menu.optionX(i%4,4); }
        int y(int i) { return cy-half()+HIGH/2+i/4*STEP; }
        int high() { return HIGH; }
        @Override int half() { return ((rows-1)*STEP+HIGH)/2; }
        @Override int at(double x,double y) {
            int row=(int)Math.floor((y-cy+half())/STEP);
            if (row<0 || row>=rows || Math.abs(y-(cy-half()+HIGH/2.+row*STEP))>HIGH/2.) return -1;
            int column=Menu.optionAt(x,cy,cy,4),i=column<0?-1:row*4+column;
            return i<names.length?i:-1;
        }
    }

    /** Up to four commands for the chosen thing, at a place of their own. Each one says what it would do now. */
    static final class Commands extends Part {
        /** The main one has the accent. One that is over has a pale name and does not answer. */
        record Face(MenuIcon icon,String label,boolean main,boolean works,boolean warning) {
            static Face of(MenuIcon icon,String label) { return new Face(icon,label,false,true,false); }
            static Face main(MenuIcon icon,String label) { return new Face(icon,label,true,true,false); }
            static Face over(MenuIcon icon,String label,boolean main) { return new Face(icon,label,main,false,false); }
        }
        volatile List<Face> faces=List.of();
        private final Runnable[] run;
        private final int x,wide;
        Commands(int x,int wide,int cy,Runnable... run) {
            super("");
            this.x=x;
            this.wide=wide;
            this.cy=cy;
            this.run=run;
        }
        int width() { return (wide-(run.length-1)*Menu.OPTION_GAP)/run.length; }
        int left(int i) { return x+i*(width()+Menu.OPTION_GAP); }
        void run(int i) { if (i<faces.size() && faces.get(i).works) run[i].run(); }
        @Override int half() { return Menu.OPTION_H/2; }
        @Override int at(double x,double y) {
            if (Math.abs(y-cy)>half()) return -1;
            for (int i=0;i<faces.size();i++) if (x>=left(i) && x<=left(i)+width()) return faces.get(i).works?i:-1;
            return -1;
        }
    }

    /** One of several. */
    static final class Choice extends Part {
        final String[] names;
        final MenuIcon[] icons;
        final int initial;
        volatile int value;
        Choice(String key,String[] names,MenuIcon[] icons,int initial) {
            super(key);
            this.names=names;
            this.icons=icons;
            this.initial=value=initial;
        }
        /** Without icons there is room for more in one row. */
        int split() { return icons!=null && names.length>5?(names.length+1)/2:names.length; }
        int size() { return names.length>3?20:23; }
        @Override int half() { return split()<names.length?74:34; }
        @Override int at(double x,double y) {
            if (split()==names.length) return Math.abs(y-cy)>34?-1:Menu.segmentAt(x,32,696,names.length);
            int s=split();
            if (Math.abs(y-(cy-40))<=34) return Menu.segmentAt(x,32,696,s);
            if (Math.abs(y-(cy+40))<=34) {
                int i=Menu.segmentAt(x,32,696,names.length-s);
                return i<0?-1:s+i;
            }
            return -1;
        }
        @Override void reset() { value=initial; }
        @Override void load(Properties p,String name) { value=number(p,name,initial,0,names.length-1); }
        @Override void save(Properties p,String name) { p.setProperty(name,Integer.toString(value)); }
    }

    static class Slider extends Part {
        static final int TRACK=0,LESS=1,MORE=2;
        final String label,unit;
        final int min,max,initial,step;
        volatile int value;
        Slider(String key,String label,String unit,int min,int max,int initial,int step) {
            super(key);
            this.label=label;
            this.unit=unit;
            this.min=min;
            this.max=max;
            this.step=step;
            this.initial=value=initial;
        }
        String display() { return value+unit; }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if (value==next) return false;
            value=next;
            return true;
        }
        boolean drag(double x) {
            double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
            return set(min+(int)Math.round(t*(max-min)/step)*step);
        }
        @Override int half() { return 22; }
        @Override int at(double x,double y) {
            if (Math.abs(y-cy)>27) return -1;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            return x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18?TRACK:-1;
        }
        @Override void reset() { value=initial; }
        @Override void load(Properties p,String name) { value=number(p,name,initial,min,max); }
        @Override void save(Properties p,String name) { p.setProperty(name,Integer.toString(value)); }
    }

    /** The accent of the menu or an own color. */
    static final class Tint extends Part {
        volatile int custom=-1;
        Tint(String key) { super(key); }
        int rgb() { return (custom>=0?custom:HudSettings.style().visibleAccent())&0xffffff; }
        @Override int half() { return 32; }
        @Override int at(double x,double y) { return Math.abs(y-cy)>32?-1:Menu.choiceAt(x,2); }
        @Override void reset() { custom=-1; }
        @Override void load(Properties p,String name) { custom=number(p,name,-1,-1,0xffffff); }
        @Override void save(Properties p,String name) { p.setProperty(name,Integer.toString(custom)); }
    }

    /** A key of the keyboard. 0 means none, and Escape takes it away. */
    static final class Key extends Part {
        final String label;
        final int initial;
        volatile int code;
        Key(String key,String label,int initial) {
            super(key);
            this.label=label;
            this.initial=code=initial;
        }
        String name(boolean narrow) {
            if (listening==this) return narrow?"Press...":"Press key...";
            if (code==0) return "None";
            return ShortcutDialog.key(code);
        }
        @Override int half() { return 35; }
        @Override int at(double x,double y) { return button(x,y,cy)?0:-1; }
        @Override void reset() { code=initial; }
        @Override void load(Properties p,String name) { code=number(p,name,initial,0,1024); }
        @Override void save(Properties p,String name) { p.setProperty(name,Integer.toString(code)); }
    }

    /** A line of text that the player writes. With a key beside it, it is used when the key is pressed. */
    static final class Text extends Part {
        static final int FIELD=0,KEY=1;
        /** The field stands beside its label, or it takes the room up to the key. */
        static final int LEFT=250,KEY_W=168;
        final String label,initial,hint;
        final MenuIcon icon;
        final int max;
        final Key hot;
        /** With a button beside the field instead of a key. Enter does the same. */
        final java.util.function.Supplier<Commands.Face> button;
        final Runnable run;
        volatile String value;
        Text(String key,String label,MenuIcon icon,String initial,int max) { this(key,label,icon,initial,"",max,null); }
        Text(String key,String label,MenuIcon icon,String initial,String hint,int max) { this(key,label,icon,initial,hint,max,null); }
        Text(String key,String hint,String initial,int max,Key hot) { this(key,null,null,initial,hint,max,hot); }
        private Text(String key,String label,MenuIcon icon,String initial,String hint,int max,Key hot) {
            super(key);
            this.label=label;
            this.icon=icon;
            this.initial=value=initial;
            this.hint=hint;
            this.max=max;
            this.hot=hot;
            button=null;
            run=null;
        }
        Text(String key,MenuIcon icon,String hint,int max,java.util.function.Supplier<Commands.Face> button,Runnable run) {
            super(key);
            label=null;
            initial=value="";
            hot=null;
            this.icon=icon;
            this.hint=hint;
            this.max=max;
            this.button=button;
            this.run=run;
        }
        int left() { return label!=null?LEFT:32; }
        int right() { return hot==null && button==null?728:728-KEY_W-12; }
        /** Where the words begin, counted from the left edge of the field. */
        int inset() { return button==null?22:62; }
        @Override int half() { return 32; }
        @Override int at(double x,double y) {
            if (Math.abs(y-cy)>32) return -1;
            return x>=left() && x<=right()?FIELD:(hot!=null || button!=null) && x>=728-KEY_W && x<=728?KEY:-1;
        }
        @Override void reset() {
            value=initial;
            if (hot!=null) hot.reset();
        }
        @Override void load(Properties p,String name) {
            String read=p.getProperty(name,initial);
            value=read.length()>max?read.substring(0,max):read;
            if (hot!=null) hot.load(p,name+".key");
        }
        @Override void save(Properties p,String name) {
            p.setProperty(name,value);
            if (hot!=null) hot.save(p,name+".key");
        }
    }

    /** A line with a button that does something. */
    static final class Action extends Part {
        final String label;
        final MenuIcon icon,buttonIcon;
        final java.util.function.Supplier<String> button;
        /** Null opens the layout editor. */
        final Runnable run;
        Action(String label,MenuIcon icon,MenuIcon buttonIcon,java.util.function.Supplier<String> button,Runnable run) {
            super("");
            this.label=label;
            this.icon=icon;
            this.buttonIcon=buttonIcon;
            this.button=button;
            this.run=run;
        }
        static Action layout() { return new Action("Widget position",MenuIcon.MOVE,MenuIcon.HUD,()->"Edit layout",null); }
        @Override int half() { return 35; }
        @Override int at(double x,double y) { return button(x,y,cy)?0:-1; }
    }

    private static boolean button(double x,double y,int cy) {
        return Math.abs(y-cy)<=35 && x>=TrackerDialog.EDIT_X && x<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W;
    }
    static int number(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    // ---- The layout ----
    private static boolean line(Part part) { return part instanceof Key || part instanceof Text || part instanceof Action; }
    /** Puts a part below the previous one. */
    final <T extends Part> T add(T part) {
        place(part,parts.isEmpty()?null:parts.getLast());
        part.first=FIRST+parts.size()*ROOM;
        parts.add(part);
        if (part instanceof Tint color) tint=color;
        if (part instanceof Options options) options.owner=widget;
        return part;
    }
    /** Every choice has parts of its own here, and those of the others take no room instead of being pale. */
    boolean folds() { return false; }
    final boolean shown(Part part) { return !folds() || part.active(); }
    /** Again, after a part has got another height or others are shown. */
    final void layout() {
        Part last=null;
        for (var part:parts) {
            if (!shown(part)) continue;
            place(part,last);
            if (!(part instanceof Commands)) last=part;
        }
    }
    private void place(Part part,Part last) {
        if (part instanceof Commands) return;
        int end=last==null?Menu.STAGE_Y+stageHeight():last.cy+last.half();
        if (line(part)) {
            if (last!=null && line(last)) part.cy=last.cy+82;
            else {
                part.separator=end+24;
                part.cy=part.separator+(part instanceof Text?54:56);
            }
        } else if (part instanceof Slider) part.cy=last instanceof Slider?last.cy+64:end+(last!=null && line(last)?56:46);
        else part.cy=end+(last instanceof Slider?28:last==null?24:20)+part.half();
        height=Math.max(least(),part.cy+(line(part)?60:part instanceof Slider?56:part.half()+32));
    }
    final Tint tint() { return tint; }
    /** A part that only does something together with certain other settings. Otherwise it is pale and does not answer. */
    static <T extends Part> T only(BooleanSupplier when,T part) {
        part.when=when;
        return part;
    }

    // ---- The mouse ----
    final Part part(int place) {
        int i=(place-FIRST)/ROOM;
        return place<FIRST || i>=parts.size()?null:parts.get(i);
    }
    final int hit(double x,double y) {
        int row=list==null?-1:list.hit(x,y);
        if (row>=0) return STAGE_FIRST+row;
        for (int i=0;i<parts.size();i++) {
            var part=parts.get(i);
            int at=part.active()?part.at(x,y):-1;
            if (at<0 || part instanceof Options o && o.locked(at)) continue;
            return part instanceof Tint?at==0?TrackerDialog.ACCENT:TrackerDialog.COLOR:part.first+at;
        }
        return -1;
    }
    /** The slider of which this is the track. Null for another place. */
    final Slider track(int place) { return part(place) instanceof Slider slider && place-slider.first==Slider.TRACK?slider:null; }
    /** One step of the slider under this place. */
    final boolean adjust(int place,int direction) { return part(place) instanceof Slider slider && slider.set(slider.value+direction*slider.step); }
    /** A finished click. True when the layout editor has to open. */
    final boolean select(int place) {
        if (place>=STAGE_FIRST && place<FIRST) {
            UiSounds.play(UiSounds.Kind.CLICK);
            picked(list.row(place-STAGE_FIRST),list.tool(place-STAGE_FIRST));
            return false;
        }
        int at=place%ROOM;
        switch (part(place)) {
            case Options options -> {
                if (options.locked(at)) return false;
                options.on[at]=!options.on[at];
            }
            case Choice choice -> choice.value=at;
            case Marks marks -> { if (at<marks.states.length) marks.states[at]=(byte)((marks.states[at]+1)%3); }
            case Key key -> listen(key);
            case Text text -> {
                if (at==Text.FIELD) focus(text);
                else if (text.hot!=null) listen(text.hot);
                else {
                    UiSounds.play(UiSounds.Kind.CLICK);
                    text.run.run();
                }
            }
            case Commands commands -> {
                UiSounds.play(UiSounds.Kind.CLICK);
                commands.run(at);
            }
            case Action action -> {
                if (action.run==null) return true;
                UiSounds.play(UiSounds.Kind.CLICK);
                action.run.run();
            }
            case null,default -> {}
        }
        if (folds()) layout();
        return false;
    }

    // ---- The keyboard. Only one field and one key at a time ----
    static volatile Key listening;
    static volatile Text focused;
    static int caret;
    /** The whole text is chosen, so the next letter replaces it. */
    static boolean all;
    /** Grows whenever the keyboard has changed something. */
    static volatile int revision;

    private static void listen(Key key) {
        var next=listening==key?null:key;
        blur();
        listening=next;
    }
    static void focus(Text text) {
        listening=null;
        if (focused!=text) all=true;
        else all=false;
        focused=text;
        caret=text.value.length();
    }
    /** Whether a click at this place goes on with what the keyboard is doing. */
    final boolean keeps(int place) {
        var part=part(place);
        return part!=null && (part==focused && place%ROOM==Text.FIELD || part==listening
                || part instanceof Text text && text.hot!=null && text.hot==listening && place%ROOM==Text.KEY);
    }
    static void blur() {
        if (focused==null && listening==null) return;
        if (focused!=null) {
            focused=null;
            HudSettings.save();
        }
        listening=null;
        revision++;
    }
    static void type(String more) {
        var text=focused;
        if (text==null) return;
        more=more.replaceAll("[\\p{Cntrl}§]","");
        String before=all?"":text.value.substring(0,Math.min(caret,text.value.length())),after=all?"":text.value.substring(before.length());
        int room=text.max-before.length()-after.length();
        if (more.length()>room) more=more.substring(0,Math.max(0,room));
        text.value=before+more+after;
        caret=before.length()+more.length();
        all=false;
        revision++;
    }
    static void key(KeyEvent key) {
        var text=focused;
        if (text==null) return;
        String value=text.value;
        caret=Math.clamp(caret,0,value.length());
        if (key.isConfirmation() || key.key()==InputConstants.KEY_ESCAPE) {
            blur();
            if (key.isConfirmation() && text.run!=null) text.run.run();
        }
        else if (key.isSelectAll()) all=true;
        else if (key.isCopy() || key.isCut()) {
            Minecraft.getInstance().keyboardHandler.setClipboard(value);
            if (key.isCut()) {
                all=true;
                type("");
            }
        } else if (key.isPaste()) type(Minecraft.getInstance().keyboardHandler.getClipboard());
        else switch (key.key()) {
            case InputConstants.KEY_BACKSPACE,InputConstants.KEY_DELETE -> {
                if (all) type("");
                else {
                    boolean back=key.key()==InputConstants.KEY_BACKSPACE;
                    if (back?caret==0:caret==value.length()) return;
                    int other=value.offsetByCodePoints(caret,back?-1:1),from=Math.min(caret,other);
                    text.value=value.substring(0,from)+value.substring(Math.max(caret,other));
                    caret=from;
                }
            }
            case InputConstants.KEY_LEFT -> {
                caret=all || caret==0?0:value.offsetByCodePoints(caret,-1);
                all=false;
            }
            case InputConstants.KEY_RIGHT -> {
                caret=all || caret==value.length()?value.length():value.offsetByCodePoints(caret,1);
                all=false;
            }
            case InputConstants.KEY_HOME -> { caret=0; all=false; }
            case InputConstants.KEY_END -> { caret=value.length(); all=false; }
            default -> {}
        }
        revision++;
    }

    // ---- The settings ----
    final void reset() {
        blur();
        for (var part:parts) part.reset();
        restored();
        if (folds()) layout();
        changed();
    }
    /** All parts have their first values again. */
    void restored() {}
    final void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty(id,"false"));
        for (var part:parts) part.load(p,id+"."+part.key);
        loaded(p);
        if (folds()) layout();
    }
    final void save(Properties p) {
        p.setProperty(id,Boolean.toString(enabled));
        for (var part:parts) part.save(p,id+"."+part.key);
        saved(p);
    }
    /** For values without a part in the window. */
    void loaded(Properties p) {}
    void saved(Properties p) {}

    static String[] names(String... names) { return names; }
    static MenuIcon[] icons(MenuIcon... icons) { return icons; }
    @Override public String toString() { return id+Arrays.asList(parts.toArray()); }
}
