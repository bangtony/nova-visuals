package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Display;

/** Another name on the screen instead of the own one, and numbers instead of the names of friends. Only this player sees it. */
final class NameProtect extends Panel {
    static final int NAMETAGS=0,CHAT=1,TAB=2,HUD=3;
    private static final int YOU=0,FRIENDS=1;
    private static final String DEFAULT_NAME="NovaPlayer";
    private static final String[] FIRST={"Silent","Lucky","Frosty","Hidden","Cosmic","Swift","Misty","Golden","Lunar","Velvet","Solar","Quiet"},
            SECOND={"Fox","Otter","Comet","Raven","Panda","Tiger","Nova","Wolf","Koala","Falcon","Lynx","Orca"};
    private static final MethodHandle REFRESH_CHAT;
    static {
        try {
            REFRESH_CHAT=MethodHandles.privateLookupIn(ChatComponent.class,MethodHandles.lookup())
                    .findVirtual(ChatComponent.class,"refreshTrimmedMessages",MethodType.methodType(void.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind ChatComponent.refreshTrimmedMessages",e);
        }
    }

    final Options where=add(new Options("where",names("Nametags","Chat","Tab","HUD"),
            icons(MenuIcon.NAMETAG,MenuIcon.CHAT,MenuIcon.PLAYER_LIST,MenuIcon.HUD),true,true,true,true));
    private final Options who=add(new Options("who",names("You","Friends"),icons(MenuIcon.PERSON,MenuIcon.PLAYERS),true,false));
    final Text fake=add(new Text("name","Fake name",MenuIcon.MASK,DEFAULT_NAME,DEFAULT_NAME,24));
    private final Action random=add(new Action("Surprise me",MenuIcon.SPARKLES,MenuIcon.DICE,()->"Random name",this::roll));

    /** The names of now. A new list means that the chat has to be written anew. */
    private List<NameMask.Pair> pairs=List.of();
    private boolean chat;

    NameProtect() {
        super("name_protect","Name Protect",MenuIcon.MASK,
                "Show another name instead of yours, for videos and streams. Your friends can be hidden too.",
                "nameprotect nick nickname hide spoof stream streamer privacy friends random ник нік сховати скрыть имя імя стрим друзі");
    }

    // ---- What is hidden ----
    @Override void switched() { update(true); }
    @Override void changed() { update(false); }
    @Override void tick(Minecraft game) { update(false); }
    @Override void closed() {
        pairs=List.of();
        chat=false;
        labels.clear();
    }
    private void update(boolean always) {
        var next=new ArrayList<NameMask.Pair>();
        if (enabled) {
            var game=Minecraft.getInstance();
            if (who.on(YOU)) {
                add(next,game.player==null?null:game.player.getGameProfile().name(),alias());
                add(next,game.getUser()==null?null:game.getUser().getName(),alias());
            }
            if (who.on(FRIENDS)) {
                int n=0;
                for (var friend:Friends.get().contacts()) {
                    if (!friend.friend()) continue;
                    String name="Friend "+ ++n;
                    add(next,friend.game(),name);
                    add(next,friend.name(),name);
                }
            }
        }
        boolean now=enabled && where.on(CHAT);
        if (!always && now==chat && next.equals(pairs)) return;
        boolean write=now || chat;
        pairs=List.copyOf(next);
        chat=now;
        labels.clear();
        if (write) refreshChat();
    }
    private static void add(List<NameMask.Pair> all,String name,String other) {
        if (name==null || name.isBlank()) return;
        for (var pair:all) if (pair.from().equalsIgnoreCase(name)) return;
        all.add(new NameMask.Pair(name,other));
    }
    private static void refreshChat() {
        var game=Minecraft.getInstance();
        if (game.gui==null || game.gui.hud==null || game.gui.hud.getChat()==null) return;
        try { REFRESH_CHAT.invokeExact(game.gui.hud.getChat()); }
        catch (Throwable e) { throw new IllegalStateException("Cannot write the chat anew",e); }
    }
    String alias() {
        String raw=fake.value;
        return raw==null || raw.isBlank()?DEFAULT_NAME:raw.strip();
    }
    private void roll() {
        String next;
        var random=ThreadLocalRandom.current();
        do {
            next=FIRST[random.nextInt(FIRST.length)]+SECOND[random.nextInt(SECOND.length)];
            if (random.nextInt(3)==0) next+=random.nextInt(10,100);
        } while (next.equals(fake.value));
        fake.value=next;
    }

    // ---- The places ----
    /** The server inside of the game asks for names on its own thread. It always gets the real ones. */
    private boolean active(int place) { return enabled && where.on(place) && !pairs.isEmpty() && Minecraft.getInstance().isSameThread(); }
    Component mask(int place,Component text) { return active(place)?NameMask.mask(text,pairs):text; }
    String mask(int place,String text) { return active(place)?NameMask.mask(text,pairs):text; }

    void entity(EntityRenderState state) {
        if (!active(NAMETAGS)) return;
        state.nameTag=NameMask.mask(state.nameTag,pairs);
        state.scoreText=NameMask.mask(state.scoreText,pairs);
    }
    /** The lines of a floating text are kept by the game, so the ones with another name are kept here. */
    private record Label(Component text,int width,Display.TextDisplay.CachedInfo lines) {}
    private final WeakHashMap<Display.TextDisplay,Label> labels=new WeakHashMap<>();
    Display.TextDisplay.CachedInfo label(Display.TextDisplay display,Display.TextDisplay.LineSplitter splitter) {
        var state=display.textRenderState();
        if (state==null || !active(NAMETAGS)) return display.cacheDisplay(splitter);
        var known=labels.get(display);
        if (known==null || known.text!=state.text() || known.width!=state.lineWidth()) {
            var masked=NameMask.mask(state.text(),pairs);
            known=new Label(state.text(),state.lineWidth(),masked==state.text()?null:splitter.split(masked,state.lineWidth()));
            labels.put(display,known);
        }
        return known.lines==null?display.cacheDisplay(splitter):known.lines;
    }
    List<FormattedCharSequence> chatLines(GuiMessage message,Font font,int width) {
        var text=mask(CHAT,message.content());
        return text==message.content()?message.splitLines(font,width)
                :new GuiMessage(message.addedTime(),text,message.signature(),message.source(),message.tag()).splitLines(font,width);
    }

    // ---- The window ----
    private static final String REAL="YourName",OTHER="YourFriend";
    private static final double ROUND=4.4;
    private final HudTag[] tags={new HudTag(),new HudTag(),new HudTag(),new HudTag()};
    private final HudSpace.Spot head=new HudSpace.Spot();
    private double time;
    private long last;

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.NAME; }
    /** The real name is not shown here either: somebody may be watching. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            for (var tag:tags) tag.rest();
        }
        time+=Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        int ink=HudPaint.ink(style.light()),accent=HudTag.accent(style);
        double t=time%ROUND;
        boolean standing=MiniWorld.place(20.5,MiniWorld.GROUND+2.02,17.6,1,head);
        for (int i=0;i<tags.length;i++) {
            // One place after the other gets the new name, letter by letter, and at the end the old one comes back.
            double begin=.55+i*.22,part=t<ROUND-.6?(t-begin)/.55:1-(t-ROUND+.6)/.5;
            float way=where.on(i)?(float)Math.clamp(part,0.,1.):0,pulse=where.on(i)?(float)IconMotion.arch((t-begin)/.7):0;
            String own=letters(REAL,who.on(YOU)?alias():REAL,way),friend=letters(OTHER,who.on(FRIENDS)?"Friend 1":OTHER,way);
            tags[i].follow(i!=NAMETAGS || standing);
            float x=i==NAMETAGS?head.x:i==CHAT?158:TrackerDialog.W-158,y=i==NAMETAGS?Math.max(head.y-44,Menu.STAGE_Y+10):Menu.STAGE_Y+(i==HUD?18:STAGE_H-HudTag.H*1.05f-18);
            int color=Wings.mix(ink,accent,way);
            switch (i) {
                case NAMETAGS -> tags[i].draw(g,MenuIcon.NAMETAG,own,null,accent,color,x,y,1.1f,opacity,pulse);
                case CHAT -> tags[i].draw(g,MenuIcon.CHAT,own,"gg",accent,color,x,y,1.05f,opacity,pulse);
                case TAB -> tags[i].draw(g,MenuIcon.PLAYER_LIST,friend,"24 ms",accent,who.on(FRIENDS)?color:ink,x,y,1.05f,opacity,pulse);
                default -> tags[i].draw(g,MenuIcon.HUD,own,"20 HP",accent,color,x,y,1.05f,opacity,pulse);
            }
        }
    }
    private static String letters(String from,String to,float way) {
        if (way<=0) return from;
        if (way>=1) return to;
        int n=Math.round(way*Math.max(from.length(),to.length()));
        return to.substring(0,Math.min(n,to.length()))+from.substring(Math.min(n,from.length()));
    }
}