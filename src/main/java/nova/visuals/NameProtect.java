package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.scores.PlayerTeam;

/** Other names, skins, ranks and numbers on the screen instead of the real ones. Only this player sees it. */
final class NameProtect extends Panel {
    static final int NAMETAGS=0,CHAT=1,TAB=2,HUD=3;
    private static final int YOU=0,FRIENDS=1,OTHERS=2,PASSWORDS=3;
    private static final int REAL_SKINS=0,YOURS=1,FRIENDS_TOO=2,EVERYONE=3;
    private static final String DEFAULT_NAME="NovaPlayer";
    private static final String[] FIRST={"Silent","Lucky","Frosty","Hidden","Cosmic","Swift","Misty","Golden","Lunar","Velvet","Solar","Quiet"},
            SECOND={"Fox","Otter","Comet","Raven","Panda","Tiger","Nova","Wolf","Koala","Falcon","Lynx","Orca"};
    /** The skins that the game brings along: first the slim ones, then the same ones with wide arms. */
    private static final String[] SKINS={"Alex","Ari","Efe","Kai","Makena","Noor","Steve","Sunny","Zuri"};
    private static final PlayerSkin[] LOOKS;
    private static final int STEVE=6;
    private static final MethodHandle REFRESH_CHAT;
    static {
        try {
            REFRESH_CHAT=MethodHandles.privateLookupIn(ChatComponent.class,MethodHandles.lookup())
                    .findVirtual(ChatComponent.class,"refreshTrimmedMessages",MethodType.methodType(void.class));
            LOOKS=(PlayerSkin[])MethodHandles.privateLookupIn(DefaultPlayerSkin.class,MethodHandles.lookup())
                    .findStaticVarHandle(DefaultPlayerSkin.class,"DEFAULT_SKINS",PlayerSkin[].class).get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot reach the chat and the skins",e);
        }
    }

    final Options where=add(new Options("where",names("Nametags","Chat","Tab","HUD"),
            icons(MenuIcon.NAMETAG,MenuIcon.CHAT,MenuIcon.PLAYER_LIST,MenuIcon.HUD),true,true,true,true));
    private final Options who=add(new Options("who",names("You","Friends","Others","Passwords"),
            icons(MenuIcon.PERSON,MenuIcon.PLAYERS,MenuIcon.PLAYER_LIST,MenuIcon.LOCK),true,false,false,true));
    final Text fake=add(new Text("name","Fake name",MenuIcon.MASK,DEFAULT_NAME,DEFAULT_NAME,24));
    private final Action random=add(new Action("Surprise me",MenuIcon.SPARKLES,MenuIcon.DICE,()->"Random name",this::roll));
    private final Choice skins=add(new Choice("skins",names("Real skins","Yours","Friends too","Everyone"),
            icons(MenuIcon.EYE,MenuIcon.PERSON,MenuIcon.PLAYERS,MenuIcon.PLAYER_LIST),REAL_SKINS));
    private int skin=STEVE;
    private final Action look=add(only(()->skins.value!=REAL_SKINS,new Action("Shown skin",MenuIcon.PERSON,MenuIcon.SWAP,()->SKINS[skin],()->skin=(skin+1)%SKINS.length)));
    private final Choice arms=add(only(()->skins.value!=REAL_SKINS,new Choice("arms",names("Wide arms","Slim arms"),icons(MenuIcon.HANDS,MenuIcon.HANDS),0)));
    private final Text rank=add(new Text("rank","Your rank",MenuIcon.STAR,"","Unchanged",24));
    private final Text replace=add(new Text("replace","Replace",MenuIcon.SWAP,"","Tokens: # = Tokens: 999, ...",160));

    /** The names of now. A new list means that the chat has to be written anew. */
    private NameMask.Names pairs=NameMask.Names.NONE;
    private List<NameMask.Pair> known=List.of();
    private boolean chat,others;

    NameProtect() {
        super("name_protect","Name Protect",MenuIcon.MASK,
                "Show another name instead of yours, for videos and streams. Hide friends, everyone else, skins, ranks and passwords too.",
                "nameprotect nick nickname hide spoof stream streamer privacy friends random skin rank donate password scoreboard anarchy tokens скін скин донат пароль ранг анархія анархия токены ник нік сховати скрыть имя імя стрим друзі");
    }

    // ---- What is hidden ----
    @Override void switched() { update(true); }
    @Override void changed() {
        looks.clear();
        update(false);
    }
    private int ticks;
    @Override void tick(Minecraft game) { if (!who.on(OTHERS) || ticks++%10==0) update(false); }
    @Override void restored() { skin=STEVE; }
    @Override void loaded(Properties p) { skin=number(p,id+".skin",STEVE,0,SKINS.length-1); }
    @Override void saved(Properties p) { p.setProperty(id+".skin",Integer.toString(skin)); }
    @Override void closed() {
        pairs=NameMask.Names.NONE;
        known=List.of();
        chat=false;
        labels.clear();
        looks.clear();
        numbers.clear();
        friends.clear();
    }
    private void update(boolean always) {
        var next=new ArrayList<NameMask.Pair>();
        if (enabled) {
            var game=Minecraft.getInstance();
            for (var one:replace.value.split(",")) {
                int cut=one.indexOf('=');
                if (cut>0) add(next,one.substring(0,cut).strip(),one.substring(cut+1).strip());
            }
            rank(next,game);
            if (who.on(YOU)) {
                add(next,game.player==null?null:game.player.getGameProfile().name(),alias());
                add(next,game.getUser()==null?null:game.getUser().getName(),alias());
            }
            friends.clear();
            if (who.on(FRIENDS) || skins.value==FRIENDS_TOO) {
                int n=0;
                for (var friend:Friends.get().contacts()) {
                    if (!friend.friend()) continue;
                    if (friend.game()!=null) friends.add(friend.game().toLowerCase(Locale.ROOT));
                    if (!who.on(FRIENDS)) continue;
                    String name=Lang.with("Friend {0}",++n);
                    add(next,friend.game(),name);
                    add(next,friend.name(),name);
                }
            }
        }
        // Somebody who comes or goes is no reason to write the whole chat anew.
        boolean people=!next.equals(known);
        known=List.copyOf(next);
        if (enabled && who.on(OTHERS)) others(next);
        boolean now=enabled && where.on(CHAT);
        if (!always && now==chat && pairs.same(next)) return;
        boolean write=(now || chat) && (always || people || now!=chat || others!=who.on(OTHERS));
        others=who.on(OTHERS);
        pairs=next.isEmpty()?NameMask.Names.NONE:new NameMask.Names(next);
        chat=now;
        labels.clear();
        if (write) refreshChat();
    }
    private final HashSet<String> friends=new HashSet<>();
    /** Everybody keeps the same number until the game is closed. */
    private final HashMap<UUID,Integer> numbers=new HashMap<>();
    private void others(List<NameMask.Pair> all) {
        var net=Minecraft.getInstance().getConnection();
        if (net==null) return;
        var used=new HashSet<String>();
        for (var pair:all) used.add(pair.from().toLowerCase(Locale.ROOT));
        for (var player:net.getOnlinePlayers()) {
            var profile=player.getProfile();
            // Lines of a list that a server draws with made up players have no names of people.
            if (profile.name().length()<3 || !used.add(profile.name().toLowerCase(Locale.ROOT)) || own(profile.id()) || friends.contains(profile.name().toLowerCase(Locale.ROOT))) continue;
            Integer number=numbers.get(profile.id());
            if (number==null) numbers.put(profile.id(),number=numbers.size()+1);
            all.add(new NameMask.Pair(profile.name(),Lang.with("Player {0}",number)));
        }
    }
    private static boolean own(UUID id) {
        var game=Minecraft.getInstance();
        return game.player!=null && id.equals(game.player.getUUID()) || game.getUser()!=null && id.equals(game.getUser().getProfileId());
    }
    /** What stands before the own name in the list of players, and the same in the chat. */
    private void rank(List<NameMask.Pair> all,Minecraft game) {
        if (rank.value.isBlank() || game.player==null) return;
        String name=game.player.getGameProfile().name();
        var info=game.getConnection()==null?null:game.getConnection().getPlayerInfo(game.player.getUUID());
        if (info!=null && info.getTabListDisplayName()!=null) {
            String shown=letters(info.getTabListDisplayName());
            int at=shown.indexOf(name);
            if (at>0) rank(all,shown.substring(0,at),name);
        }
        if (game.player.getTeam() instanceof PlayerTeam team) rank(all,letters(team.getPlayerPrefix()),name);
    }
    private void rank(List<NameMask.Pair> all,String prefix,String name) {
        String begin=prefix.stripLeading();
        if (begin.isBlank()) return;
        // The space before the name stays, and the name itself is hidden by its own pair.
        int keep=begin.length()-begin.stripTrailing().length()+name.length();
        var pair=new NameMask.Pair(begin+name,rank.value.strip(),keep);
        if (!all.contains(pair)) all.add(0,pair);
    }
    /** The text without the marks of its colors. */
    private static String letters(Component text) { return text.getString().replaceAll("\u00a7.",""); }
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

    boolean hidesSkin() { return enabled && skins.value!=REAL_SKINS; }
    private record Look(PlayerSkin real,PlayerSkin shown) {}
    private final WeakHashMap<PlayerInfo,Look> looks=new WeakHashMap<>();
    PlayerSkin skin(PlayerInfo player,PlayerSkin real) {
        if (skins.value==REAL_SKINS || real==null || !Minecraft.getInstance().isSameThread()) return real;
        var known=looks.get(player);
        if (known!=null && known.real==real) return known.shown;
        var profile=player.getProfile();
        boolean hidden=skins.value==EVERYONE || own(profile.id()) || skins.value==FRIENDS_TOO && friends.contains(profile.name().toLowerCase(Locale.ROOT));
        var shown=real;
        if (hidden) {
            // The cape belongs to the look of the player as much as the skin does.
            var other=LOOKS[skin+(arms.value==0?SKINS.length:0)];
            shown=new PlayerSkin(other.body(),null,null,other.model(),real.secure());
        }
        looks.put(player,new Look(real,shown));
        return shown;
    }

    private static final java.util.regex.Pattern SECRET=java.util.regex.Pattern.compile(
            "(?iu)^\\s*[/.]?\\s*(?:l|login|log|reg|register|changepass(?:word)?|changepw|cp|unregister|unreg|2fa|логин|рег)\\s+");
    private static final String STARS="*".repeat(256);
    /** Stars for everything behind a command with a password. The field shows the letters from a place on. */
    FormattedCharSequence secret(EditBox field,String shown,int from) {
        if (!who.on(PASSWORDS) || shown.isEmpty() || !(Minecraft.getInstance().gui.screen() instanceof ChatScreen)) return null;
        String all=field.getValue();
        if (all.length()>STARS.length() || all.isEmpty() || all.charAt(0)!='/') return null;
        var command=SECRET.matcher(all);
        if (!command.find()) return null;
        int open=Math.clamp(command.end()-from,0,shown.length());
        var out=new StringBuilder(shown.length()).append(shown,0,open);
        for (int i=open;i<shown.length();i++) out.append(shown.charAt(i)==' '?' ':'*');
        return FormattedCharSequence.forward(out.toString(),Style.EMPTY);
    }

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
    private static final String REAL="YourName",OTHER="YourFriend",STRANGER="Somebody";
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
            String own=letters(REAL,who.on(YOU)?alias():REAL,way),friend=letters(OTHER,who.on(FRIENDS)?Lang.with("Friend {0}",1):OTHER,way),
                    other=letters(STRANGER,who.on(OTHERS)?Lang.with("Player {0}",7):STRANGER,way);
            tags[i].follow(i!=NAMETAGS || standing);
            float x=i==NAMETAGS?head.x:i==CHAT?158:TrackerDialog.W-158,y=i==NAMETAGS?Math.max(head.y-44,Menu.STAGE_Y+10):Menu.STAGE_Y+(i==HUD?18:STAGE_H-HudTag.H*1.05f-18);
            int color=Wings.mix(ink,accent,way);
            switch (i) {
                case NAMETAGS -> tags[i].draw(g,MenuIcon.NAMETAG,own,null,accent,color,x,y,1.1f,opacity,pulse);
                case CHAT -> tags[i].draw(g,MenuIcon.CHAT,other,"gg",accent,who.on(OTHERS)?color:ink,x,y,1.05f,opacity,who.on(OTHERS)?pulse:0);
                case TAB -> tags[i].draw(g,MenuIcon.PLAYER_LIST,friend,"24 ms",accent,who.on(FRIENDS)?color:ink,x,y,1.05f,opacity,who.on(FRIENDS)?pulse:0);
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