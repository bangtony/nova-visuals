package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.util.Util;
import static nova.visuals.FriendsApi.*;

/**
 * The account, the friends and the conversations. The game thread alone changes them, the network answers through futures.
 * FriendsPage shows what is here and sends the clicks back as commands.
 */
final class Friends {
    /** The page on the menu, with the same edges as Home. */
    static final int X=Menu.LEFT,Y=152,W=Menu.PAGE_W-121,H=1190;
    static final List<String> STATUSES=List.of("Online","Away","Busy","Invisible");
    enum Page {
        LOGIN,GOOGLE,MICROSOFT,NICKNAME,HUB,ADD,PROFILE,CHAT,PERSON,LOBBY;
        boolean outside() { return this==LOGIN || this==GOOGLE || this==MICROSOFT || this==NICKNAME; }
    }
    enum Tab { FRIENDS,REQUESTS,BLOCKED }
    /** What the buttons above the lobby open beside the players. */
    enum Panel { NONE,LIST,CHATS,ALERTS,ME,CIRCLE,SCENE }
    /** The switches on the page. The last one shows friends the server or the world in which you play. */
    static final int MESSAGES=0,REQUESTS=1,ONLINE=2,SERVER=3,COSMETICS=4;
    static final String[] ALERTS={"Messages","Requests","Friends online","Share game","Cosmetics"};
    static final MenuIcon[] ALERT_ICONS={MenuIcon.CHAT,MenuIcon.BELL,MenuIcon.PLAYERS,MenuIcon.GLOBE,MenuIcon.WINGS};
    static final String[] QUICK={"Hi","Want to play?","One minute","Good game"};
    private static final String INVITE="Join me on ";
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{3,20}");
    private static final long SECOND=1_000_000_000L;
    private static final int KEEP=400;
    /** Between two short questions of a game in play. */
    private static final long PULSE=4*SECOND;

    /** A message that is not at the service yet. */
    static final class Draft {
        final String peer,text,nonce=UUID.randomUUID().toString();
        final long stamp=System.currentTimeMillis()/1000;
        boolean failed;
        Draft(String peer,String text) { this.peer=peer; this.text=text; }
    }
    /** What is known of one conversation, the oldest message first. */
    static final class Talk {
        final ArrayList<Message> messages=new ArrayList<>();
        /** There is more before the first one. */
        boolean older;
        boolean loaded;
    }
    /** One request to the service. */
    private record Task(String op,Map<String,?> fields,String peer,long before,Draft draft) {}

    private static Friends live;
    static Friends get() {
        if (live==null) live=new Friends();
        return live;
    }
    /** On every tick of the game, also without the menu. */
    static void tick() { get().update(false); }
    /** The game closes, or another version takes over. The sign-in stays on the disk. */
    static void close() {
        if (live!=null) {
            live.stop();
            live=null;
        }
        FriendsVault.flush();
    }
    /** The version before FriendsVault held the session only in its memory. It moves on during the update. */
    static void inherit(Object running) {
        try {
            var type=Class.forName("nova.visuals.Friends",false,running.getClass().getClassLoader());
            if (type==Friends.class) return;
            var holder=type.getDeclaredField("live");
            var session=type.getDeclaredField("session");
            holder.setAccessible(true);
            session.setAccessible(true);
            var old=holder.get(null);
            if (old!=null && session.get(old) instanceof String value)
                FriendsVault.save(new FriendsVault.Saved(service(),value,"",List.of(),new boolean[]{true,true,true,true,true}));
        } catch (ReflectiveOperationException | RuntimeException ignored) { /* A newer version keeps it on the disk itself. */ }
    }

    // ---- What the page shows ----
    /** Changes with everything that the page shows. */
    int revision=1;
    private Page page=Page.LOGIN;
    private Tab tab=Tab.FRIENDS;
    private Panel panel=Panel.NONE;
    /** The friend in whose lobby the conversation was opened. It leads back there. */
    private String lead="";
    private Future<FriendsVault.Saved> vault;
    private String session,name="",status="Online",note="";
    private boolean known;
    private List<Contact> contacts=List.of();
    List<Contact> contacts() { return contacts; }
    private final Set<String> pins=new HashSet<>();
    final boolean[] alerts={true,true,true,true,true};
    final Lobby lobby=new Lobby(this);
    private String peer="",code="";
    private final Map<String,Talk> talks=new LinkedHashMap<>(16,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Talk> eldest) { return size()>16; }
    };
    private final Map<String,String> unsent=new HashMap<>();
    private final ArrayList<Draft> drafts=new ArrayList<>();
    private String confirm="",notice="";
    private boolean bad;
    private long confirmUntil,noticeUntil,copiedUntil;

    final FriendsField search=new FriendsField(20),nickname=new FriendsField(20),about=new FriendsField(48),message=new FriendsField(320);
    private FriendsField focused;

    private Friends() { vault=Workers.FILES.submit(FriendsVault::load); }

    /** False for a moment after the start, while the sign-in is read. */
    boolean ready() { return vault==null; }
    Page page() { return page; }
    Tab tab() { return tab; }
    Panel panel() { return panel==Panel.SCENE && !lobby.chooses()?Panel.NONE:panel; }
    /** The background of the lobby in which the player stands. */
    static int scene() { return live==null?HudSettings.lobby():live.lobby.scene(); }
    /** The command that closes what is open beside the players, or null when there is only the lobby. */
    String closing() {
        return switch(page) {
            case CHAT,PERSON,ADD,PROFILE -> "back";
            case HUB,LOBBY -> !lobby.peeked().isEmpty()?"peek:":panel()==Panel.NONE?null:"panel:NONE";
            default -> null;
        };
    }
    String name() { return name; }
    String status() { return status; }
    String note() { return note; }
    String code() { return code; }
    /** Whether the service has already told who the friends are. */
    boolean known() { return known; }
    boolean current(String owner) { return this==live && known && name.equals(owner); }
    boolean sendConfig(String person,String text) {
        var contact=find(person);
        if (contact==null || !contact.friend()) return false;
        var draft=new Draft(contact.name(),text);
        drafts.add(draft);
        deliver(draft);
        return true;
    }
    String notice() { return notice; }
    boolean bad() { return bad; }
    /** The address of a server has just gone to the clipboard. */
    boolean copied() { return copiedUntil!=0; }
    boolean confirming(String command) { return confirm.equals(command); }
    boolean pinned(String friend) { return pins.contains(friend); }
    Contact other() { return find(peer); }
    /** Something of this person is still on its way. */
    boolean busy(String person) {
        if (running!=null && person.equals(running.peer) && action(running)) return true;
        for (var task:queue) if (person.equals(task.peer) && action(task)) return true;
        return false;
    }
    /** The button of the form waits for an answer. */
    boolean waiting() {
        if (running!=null && (running.op.equals("register") || running.op.equals("invite") || running.op.equals("google") || running.op.equals("microsoft"))) return true;
        for (var task:queue) if (task.op.equals("register") || task.op.equals("invite")) return true;
        return false;
    }
    private static boolean action(Task task) { return !task.op.equals("sync") && !task.op.equals("ping") && !task.op.equals("send"); }

    Contact find(String person) {
        for (var c:contacts) if (c.name().equalsIgnoreCase(person)) return c;
        return null;
    }
    int count(String kind) {
        int n=0;
        for (var c:contacts) if (c.kind().equals(kind)) n++;
        return n;
    }
    int online() {
        int n=0;
        for (var c:contacts) if (c.online()) n++;
        return n;
    }
    int unread() {
        int n=0;
        for (var c:contacts) n+=c.unread();
        return n;
    }
    /** The friend at the door of the own world. */
    static Lobby.Guest waitingGuest() { return live==null?null:live.lobby.guest(); }
    /** The number beside the page in the sidebar. */
    static int waitingFor() { return live==null?0:live.unread()+live.count("requests"); }

    private static long stamp(Contact c) { return c.last()==null?0:c.last().stamp(); }
    /** The rows of the list: pinned friends, then the ones with news, then the ones who are here. */
    List<Contact> rows() {
        var found=new ArrayList<Contact>();
        String key=search.text.strip().toLowerCase(Locale.ROOT);
        for (var c:contacts) {
            boolean here=switch(tab) {
                case FRIENDS -> c.friend();
                case REQUESTS -> c.kind().equals("requests") || c.kind().equals("sent");
                case BLOCKED -> c.kind().equals("blocked");
            };
            if (here && (key.isEmpty() || c.name().toLowerCase(Locale.ROOT).contains(key) || c.note().toLowerCase(Locale.ROOT).contains(key))) found.add(c);
        }
        found.sort(Comparator.comparing((Contact c)->c.kind().equals("sent")).thenComparing(c->!pinned(c.name())).thenComparing(c->c.unread()==0)
                .thenComparing(c->!c.online()).thenComparing(c->-stamp(c)).thenComparing(c->c.name().toLowerCase(Locale.ROOT)));
        return found;
    }
    /** The friends for the large cards: news first, then the last conversations. */
    List<Contact> recent(int most) {
        var found=new ArrayList<Contact>();
        for (var c:contacts) if (c.friend()) found.add(c);
        found.sort(Comparator.comparing((Contact c)->c.unread()==0).thenComparing(c->-stamp(c)).thenComparing(c->!c.online())
                .thenComparing(c->!pinned(c.name())).thenComparing(c->c.name().toLowerCase(Locale.ROOT)));
        return found.size()>most?new ArrayList<>(found.subList(0,most)):found;
    }
    /** Whoever is here now, players first. */
    List<Contact> around() {
        var found=new ArrayList<Contact>();
        for (var c:contacts) if (c.friend() && c.online()) found.add(c);
        found.sort(Comparator.comparing((Contact c)->!pinned(c.name())).thenComparing(c->!c.world() && c.server().isEmpty()).thenComparing(c->c.name().toLowerCase(Locale.ROOT)));
        return found;
    }
    /** All friends in the order of their names, so that nobody jumps to another place around the star. */
    List<Contact> circle() {
        var found=new ArrayList<Contact>();
        for (var c:contacts) if (c.friend()) found.add(c);
        found.sort(Comparator.comparing(c->c.name().toLowerCase(Locale.ROOT)));
        return found;
    }
    Talk talk() { return talks.get(peer); }
    List<Draft> drafts() {
        var found=new ArrayList<Draft>();
        for (var draft:drafts) if (draft.peer.equals(peer)) found.add(draft);
        return found;
    }
    /** The server inside an invitation, or null for other messages. */
    static String invitation(String text) {
        if (!text.startsWith(INVITE)) return null;
        String address=text.substring(INVITE.length()).strip();
        return address.length()<=64 && address.indexOf(' ')<0 && address.indexOf('.')>0 && ServerAddress.isValidAddress(address)?address:null;
    }
    /** The server on which you play, or null when nobody else can come there. */
    static String here(Minecraft game) {
        var server=game.level==null || game.isLocalServer()?null:game.getCurrentServer();
        if (server==null || server.isLan() || server.isRealm()) return null;
        String address=server.ip.strip().toLowerCase(Locale.ROOT);
        String host=ServerAddress.parseString(address).getHost();
        boolean home=host.equals("localhost") || host.indexOf('.')<0 || host.matches("127\\..*|10\\..*|192\\.168\\..*|169\\.254\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*")
                || host.endsWith(".local") || host.endsWith(".lan");
        return home?null:invitation(INVITE+address);
    }

    // ---- Changes ----
    void changed() { revision++; }
    /** All words of the page are laid out anew in another language. */
    static void changedWords() { if (live!=null) live.changed(); }
    void said(String text,boolean problem) { say(text,problem,problem?6:4); }
    /** On the page itself, or as a card while something else is open. */
    void tell(MenuIcon icon,String person,String text) {
        if (visibleUntil>System.nanoTime()) say(person+": "+Lang.of(text).toLowerCase(Locale.ROOT),false,5);
        else NotificationsHud.friend(icon,person,text);
    }
    /** Opens the menu with the lobby of a friend, also in the middle of a game. */
    void visit(String friend,Minecraft game) { reveal("lobby:"+friend,game); }
    /** What a card in the menu was about. */
    void about(String person,MenuIcon icon,Minecraft game) {
        if (find(person)!=null) reveal("open:"+person,game);
        else reveal(icon==MenuIcon.CHAT?"panel:CHATS":"tab:REQUESTS",game);
    }
    private void reveal(String command,Minecraft game) {
        NovaScreen.open(Menu.FRIENDS,game);
        if (session==null) return;
        // The page is not new for what comes with it.
        if (visibleUntil<System.nanoTime()) {
            panel=Panel.NONE;
            next=0;
        }
        visibleUntil=System.nanoTime()+SECOND/2;
        if (page!=Page.HUB && !page.outside()) show(Page.HUB);
        click(command,game);
    }
    private void say(String text,boolean problem,long seconds) {
        notice=text;
        bad=problem;
        noticeUntil=seconds==0?0:System.nanoTime()+seconds*SECOND;
        changed();
    }
    private void show(Page next) {
        lobby.peek("");
        if (page==Page.CHAT) unsent.put(peer,message.text);
        if (page==Page.LOBBY && next!=Page.LOBBY) lobby.leave(next==Page.CHAT);
        else if (page==Page.CHAT && next!=Page.CHAT && next!=Page.LOBBY) lobby.leave();
        page=next;
        confirm="";
        if (noticeUntil!=0 || !bad) notice="";
        focused=switch(next) {
            case NICKNAME,ADD -> nickname;
            case CHAT -> message;
            default -> null;
        };
        if (next==Page.NICKNAME || next==Page.ADD) nickname.clear();
        if (next==Page.PROFILE) about.set(note);
        if (next==Page.CHAT) message.set(unsent.getOrDefault(peer,""));
        this.next=0;
        changed();
    }
    private void persist() {
        if (session!=null) FriendsVault.save(new FriendsVault.Saved(service(),session,name,List.copyOf(pins),alerts.clone()));
    }
    private void stop() {
        lobby.reset();
        if (callback!=null) callback.close();
        if (job!=null) job.cancel(true);
        callback=null;
        job=null;
        running=null;
        queue.clear();
    }
    /** Back to the sign-in. Nothing of the account stays. */
    void refreshMarks() { next=0; }
    private void leave() {
        Panels.SHARED.clearSession();
        Panels.GRAFFITI.clearNetwork();
        stop();
        session=ticket=url=null;
        name=note=code=peer="";
        status="Online";
        known=false;
        fresh="";
        full=0;
        contacts=List.of();
        talks.clear();
        unsent.clear();
        drafts.clear();
        met.clear();
        lead="";
        panel=Panel.NONE;
        search.clear();
        message.clear();
        tab=Tab.FRIENDS;
        page=Page.LOGIN;
        notice="";
        show(Page.LOGIN);
    }
    /** The session of the disk. */
    private void restore(FriendsVault.Saved saved) {
        if (saved==null) {
            changed();
            return;
        }
        session=saved.session();
        name=saved.name()==null?"":saved.name();
        if (saved.pins()!=null) pins.addAll(saved.pins());
        if (saved.alerts()!=null) System.arraycopy(saved.alerts(),0,alerts,0,Math.min(alerts.length,saved.alerts().length));
        show(Page.HUB);
    }

    // ---- The network ----
    private final ArrayDeque<Task> queue=new ArrayDeque<>();
    private Task running;
    private Future<Response> job;
    private Callback callback;
    private String ticket,url;
    private long next,full,visibleUntil,clockAt,failures;
    /** Changes with the messages and requests at the service. A game in play asks for all of them only after that. */
    private String fresh="";

    private void post(String op,String person,Map<String,?> fields) {
        queue.add(new Task(op,fields,person,0,null));
        changed();
    }
    private void start(Task task) {
        running=task;
        String bearer=session;
        job=network().submit(()->FriendsApi.post(bearer,task.fields));
    }
    /** Whoever waits for an answer from far away stays off the threads that count and draw. */
    private static java.util.concurrent.ExecutorService network() { return Util.ioPool().service(); }
    /** A request beside the queue. The fields are put together there too. */
    CompletableFuture<Response> ask(Callable<Map<String,?>> fields) {
        String bearer=session;
        return CompletableFuture.supplyAsync(()->{
            try { return FriendsApi.post(bearer,fields.call()); }
            catch (Exception e) { throw new CompletionException(e); }
        },network());
    }
    /** Who sees the picture on the own cape. */
    enum CapeNews {
        ALONE(MenuIcon.PERSON,"Only you see it","Sign in to Friends"), OFF(MenuIcon.PERSON,"Only you see it","Cosmetics are off"),
        OLD(MenuIcon.PERSON,"Only you see it","No connection yet"), SAVING(MenuIcon.HOURGLASS,"Saving it","For other players"),
        SHOWN(MenuIcon.GLOBE,"Everyone sees it","Players with Nova");
        final MenuIcon icon;
        final String title,hint;
        CapeNews(MenuIcon icon,String title,String hint) { this.icon=icon; this.title=title; this.hint=hint; }
    }
    static CapeNews capeNews() {
        var f=live;
        return f==null || f.session==null || !f.known?CapeNews.ALONE:!f.alerts[COSMETICS]?CapeNews.OFF:!f.lobby.keepsCapes()?CapeNews.OLD
                :f.lobby.kept()!=Capes.art?CapeNews.SAVING:CapeNews.SHOWN;
    }
    /** The way to the picture on the cape of somebody else. It is prepared here and may be used by any thread. */
    static java.util.function.Supplier<CompletableFuture<byte[]>> capeSource(long id) {
        String bearer=live==null?null:live.session;
        return ()->bearer==null?CompletableFuture.failedFuture(new java.io.IOException("Not signed in")):CompletableFuture.supplyAsync(()->{
            try {
                String data=FriendsApi.post(bearer,Map.of("op","art","id",Long.toHexString(id))).data();
                return data==null?null:java.util.Base64.getDecoder().decode(data);
            } catch (Exception e) { throw new CompletionException(e); }
        },network());
    }
    private void google() {
        show(Page.GOOGLE);
        var local=callback=new Callback();
        running=new Task("google",Map.of(),"",0,null);
        job=network().submit(()->FriendsApi.post(null,Map.of("op","google","port",local.bind())));
    }

    /** Once per frame while the page is on the screen. */
    void visible() { update(true); }
    private void update(boolean seen) {
        if (vault!=null) {
            if (!vault.isDone()) return;
            FriendsVault.Saved saved=null;
            try { saved=vault.get(); }
            catch (Exception ignored) {}
            vault=null;
            restore(saved);
        }
        long now=System.nanoTime();
        if (seen) {
            // The page has just been opened and wants to know everything at once.
            if (visibleUntil<now && session!=null) next=Math.min(next,now);
            // Whoever comes to the page starts in the lobby.
            if (visibleUntil+SECOND<now && session!=null && !page.outside()) {
                if (panel!=Panel.NONE) changed();
                panel=Panel.NONE;
                if (page!=Page.HUB && page!=Page.LOBBY) show(Page.HUB);
            }
            visibleUntil=now+SECOND/2;
            // "5 min ago" goes on.
            if (now-clockAt>30*SECOND) {
                clockAt=now;
                changed();
            }
        }
        if (noticeUntil!=0 && now>noticeUntil) {
            notice="";
            noticeUntil=0;
            changed();
        }
        if (copiedUntil!=0 && now>copiedUntil) {
            copiedUntil=0;
            changed();
        }
        if (!confirm.isEmpty() && now>confirmUntil) {
            confirm="";
            changed();
        }
        if (session!=null && known) lobby.update(Minecraft.getInstance(),now,seen && page==Page.LOBBY,seen && !page.outside());
        if (job!=null) {
            if (!job.isDone()) return;
            var task=running;
            var done=job;
            running=null;
            job=null;
            try { answer(task,done.get(),now); }
            catch (Exception e) { failed(task,e.getCause(),now); }
            if (job!=null) return;
        }
        if (!queue.isEmpty()) {
            start(queue.poll());
            return;
        }
        if (now<next) return;
        if (ticket!=null) start(new Task("finish",Map.of("op","finish","ticket",ticket),"",0,null));
        else if (session!=null && page!=Page.NICKNAME) {
            if (visibleUntil>now || now>=full) sync(now,0);
            else start(new Task("ping",worldFields("ping"),"",0,null));
        }
    }
    private Map<String,Object> worldFields(String op) {
        var fields=Panels.SHARED.fields(op);
        Panels.GRAFFITI.fields(fields);
        return fields;
    }
    private void sync(long now,long before) {
        var fields=worldFields("sync");
        String person=before>0 || page==Page.CHAT && visibleUntil>now?peer:"";
        if (!person.isEmpty()) {
            fields.put("peer",person);
            fields.put("before",before);
        }
        start(new Task("sync",fields,person,before,null));
    }
    /** The page has been scrolled up to the oldest message that it knows. */
    void older() {
        var talk=talk();
        if (talk==null || !talk.older || talk.messages.isEmpty() || job!=null || !queue.isEmpty() || session==null) return;
        sync(System.nanoTime(),talk.messages.getFirst().id());
    }

    private void answer(Task task,Response r,long now) {
        if (task.fields.containsKey("sprayRoom")) Panels.GRAFFITI.receive(task.fields,r.sprays());
        if (task.fields.containsKey("room")) Panels.SHARED.receive(task.fields,r.signals());
        failures=0;
        if (bad && noticeUntil==0) {
            // The connection is back.
            notice="";
            bad=false;
            changed();
        }
        switch(task.op) {
            case "google" -> {
                var listener=callback;
                url=r.url();
                running=new Task("finish",Map.of(),"",0,null);
                job=network().submit(()->{
                    try (listener) {
                        FriendsApi.open(r.url());
                        String value=listener.code(r.state());
                        return FriendsApi.post(null,Map.of("op","finish","ticket",r.ticket(),"state",r.state(),"code",value));
                    }
                });
                changed();
                return;
            }
            case "microsoft" -> {
                code=r.userCode();
                ticket=r.ticket();
                url=MICROSOFT;
                next=now+Math.max(1,r.delay())*SECOND;
                browser();
                changed();
                return;
            }
            case "ping" -> {
                if (r.fresh()!=null && !r.fresh().equals(fresh)) full=0;
                next=full==0?now:now+PULSE;
                lobby.heard(r);
                return;
            }
            default -> {}
        }
        if (r.delay()>0) {
            next=now+r.delay()*SECOND;
            return;
        }
        if (r.session()!=null) {
            session=r.session();
            ticket=url=null;
            callback=null;
            code="";
            next=0;
            persist();
            return;
        }
        if (r.register()) {
            if (page!=Page.NICKNAME) show(Page.NICKNAME);
            return;
        }
        if (r.name()==null) return;
        accept(task,r,now);
        full=now+15*SECOND;
        if (r.fresh()!=null) fresh=r.fresh();
        lobby.heard(r);
        // There may be a guest at the door or an invitation. The question about it is tiny.
        next=visibleUntil>now?now+2*SECOND:r.mark()!=null?now+PULSE:full;
    }
    /** The state after every request of a signed-in player. */
    private void accept(Task task,Response r,long now) {
        boolean first=!known;
        var before=contacts;
        var after=r.contacts()==null?List.<Contact>of():List.copyOf(r.contacts());
        if (first || !after.equals(before) || !r.name().equals(name)) changed();
        if (!r.name().equals(name)) {
            name=r.name();
            persist();
        }
        contacts=after;
        known=true;
        // A change of the own state that is still waiting must not jump back.
        boolean own=task.op.equals("status");
        for (var waiting:queue) own|=waiting.op.equals("status");
        if (!own && (!r.status().equals(status) || !r.note().equals(note))) {
            status=r.status();
            note=r.note();
            changed();
        }
        if (r.peer()!=null && !r.peer().isEmpty()) merge(r,task.before);
        if (page.outside()) show(Page.HUB);
        switch(task.op) {
            case "send" -> {
                drafts.remove(task.draft);
                if (ConfigBook.card(task.draft.text)!=null) Panels.CONFIGS.delivered(task.peer,true);
                if (bad) notice="";
                changed();
            }
            case "invite" -> {
                tab=Tab.REQUESTS;
                panel=Panel.LIST;
                show(Page.HUB);
                say(Lang.with("Request sent to {0}",task.peer),false,5);
            }
            case "accept" -> {
                if (page==Page.PERSON && peer.equals(task.peer)) show(Page.CHAT);
                else if (count("requests")==0 && tab==Tab.REQUESTS) tab=Tab.FRIENDS;
                say(Lang.with("{0} is your friend now",task.peer),false,5);
            }
            default -> {}
        }
        var other=find(peer);
        if ((page==Page.CHAT || page==Page.LOBBY) && (other==null || !other.friend())) {
            peer="";
            show(Page.HUB);
        } else if (page==Page.PERSON && other==null) {
            peer="";
            show(Page.HUB);
        } else if (page==Page.PERSON && other.friend()) show(Page.CHAT);
        news(before,after,first,now);
    }
    private void merge(Response r,long before) {
        var talk=talks.computeIfAbsent(r.peer(),k->new Talk());
        var fresh=r.messages()==null?List.<Message>of():r.messages();
        if (before>0) {
            long limit=talk.messages.isEmpty()?Long.MAX_VALUE:talk.messages.getFirst().id();
            var part=new ArrayList<Message>();
            for (var m:fresh) if (m.id()<limit) part.add(m);
            talk.messages.addAll(0,part);
            talk.older=r.older();
            changed();
            return;
        }
        var held=talk.messages;
        int same=held.size();
        if (!fresh.isEmpty()) {
            long from=fresh.getFirst().id();
            if (!held.isEmpty() && held.getLast().id()<from && r.older()) {
                // So many new ones that there is a gap before them.
                held.clear();
                same=0;
            }
            while (same>0 && held.get(same-1).id()>=from) same--;
        }
        boolean equal=talk.loaded && held.size()-same==fresh.size() && held.subList(same,held.size()).equals(fresh);
        if (equal) return;
        while (held.size()>same) held.removeLast();
        // Whoever has read the newest page has read everything before it.
        if (!fresh.isEmpty() && fresh.getFirst().mine() && fresh.getFirst().read())
            for (int i=held.size()-1;i>=0;i--) {
                var m=held.get(i);
                if (m.mine() && !m.read()) held.set(i,new Message(m.id(),m.text(),true,m.stamp(),true));
            }
        held.addAll(fresh);
        if (same==0) talk.older=r.older();
        if (held.size()>KEEP) {
            held.subList(0,held.size()-KEEP).clear();
            talk.older=true;
        }
        talk.loaded=true;
        changed();
    }
    private void failed(Task task,Throwable cause,long now) {
        if (task.fields.containsKey("spray")) Panels.GRAFFITI.localOnly();
        if (task.fields.containsKey("room")) Panels.SHARED.failed();
        boolean refused=cause instanceof Failure;
        if (cause instanceof Failure f && f.expired) {
            FriendsVault.erase();
            leave();
            say("Please sign in again",true,20);
            return;
        }
        if (session==null) {
            // The sign-in did not work.
            leave();
            say(refused?cause.getMessage():"Sign-in failed. Try again",true,12);
            return;
        }
        switch(task.op) {
            case "send" -> {
                task.draft.failed=true;
                if (ConfigBook.card(task.draft.text)!=null) Panels.CONFIGS.delivered(task.peer,false);
            }
            case "sync","ping" -> {
                failures++;
                next=now+Math.min(30,3+3*failures)*SECOND;
                // One lost answer is nothing to talk about.
                if (failures>1 || !known) say("No connection. Trying again",true,0);
                return;
            }
            case "status" -> next=0;
            default -> {}
        }
        say(refused?cause.getMessage():"No connection. Try again",true,7);
    }
    private void browser() {
        String address=url;
        if (address!=null) network().execute(()->{
            try { FriendsApi.open(address); } catch (Exception ignored) {}
        });
    }

    // ---- The cards beside the game ----
    /** When somebody was last announced, so that a bad connection does not announce them again and again. */
    private final Map<String,Long> met=new HashMap<>();
    private void news(List<Contact> before,List<Contact> after,boolean first,long now) {
        if (visibleUntil>now || status.equals("Busy")) return;
        if (first) {
            int unread=unread(),requests=count("requests");
            if (alerts[MESSAGES] && unread>0) NotificationsHud.friend(MenuIcon.CHAT,"Friends",Lang.count(unread,"1 unread message","{0} unread messages"));
            if (alerts[REQUESTS] && requests>0) NotificationsHud.friend(MenuIcon.BELL,"Friends",Lang.count(requests,"1 friend request","{0} friend requests"));
            for (var c:after) if (c.online()) met.put(c.name(),now);
            return;
        }
        var old=new HashMap<String,Contact>();
        for (var c:before) old.put(c.name(),c);
        for (var c:after) {
            var was=old.get(c.name());
            if (alerts[REQUESTS] && c.kind().equals("requests") && was==null) NotificationsHud.friend(MenuIcon.BELL,c.name(),"Wants to be friends");
            if (alerts[REQUESTS] && c.friend() && was!=null && was.kind().equals("sent")) NotificationsHud.friend(MenuIcon.PLAYERS,c.name(),"Accepted your request");
            if (!c.friend() || was==null || !was.friend()) continue;
            if (alerts[MESSAGES] && c.unread()>was.unread()) {
                String text=c.last()==null || c.last().mine()?Lang.of("New message"):c.last().text();
                var config=ConfigBook.card(text);
                if (config!=null) text=Lang.with("Config · {0}",config.name());
                String server=invitation(text);
                NotificationsHud.friend(MenuIcon.CHAT,c.name(),server==null?text:Lang.with("Invites you to {0}",server));
            }
            if (c.online() && !was.online()) {
                Long last=met.put(c.name(),now);
                if (alerts[ONLINE] && (last==null || now-last>600*SECOND)) NotificationsHud.friend(MenuIcon.PERSON,c.name(),"Is online now");
            } else if (c.online()) met.put(c.name(),now);
        }
    }

    // ---- The keyboard ----
    boolean typing() { return focused!=null; }
    FriendsField focused() { return focused; }
    void focus(FriendsField field) {
        if (focused==field) return;
        focused=field;
        if (field!=null) field.touched=System.nanoTime();
        changed();
    }
    void blur() { focus(null); }
    void insert(String value) {
        if (focused==null) return;
        focused.insert(value);
        changed();
    }
    void key(KeyEvent key,Minecraft game) {
        if (focused==null) return;
        if (key.key()==InputConstants.KEY_ESCAPE) {
            if (focused==search && !search.empty()) search.clear();
            else blur();
            changed();
            return;
        }
        if (key.isConfirmation()) {
            if (focused==search) {
                var rows=rows();
                if (!rows.isEmpty()) click("open:"+rows.getFirst().name(),game);
            } else click("submit",game);
            return;
        }
        if (focused.key(key,game)) changed();
    }

    // ---- The mouse ----
    /** Dangerous things ask once more. True when the second click has come. */
    private boolean sure(String command) {
        if (confirm.equals(command)) {
            confirm="";
            changed();
            return true;
        }
        confirm=command;
        confirmUntil=System.nanoTime()+5*SECOND;
        changed();
        return false;
    }
    private static String word(String command) {
        int mark=command.indexOf(':');
        return mark<0?command:command.substring(0,mark);
    }
    /** Runs the command of a button. True when it did something. */
    boolean click(String command,Minecraft game) {
        String word=word(command),of=command.length()>word.length()?command.substring(word.length()+1):"";
        if (!confirm.isEmpty() && !confirm.equals(command)) {
            confirm="";
            changed();
        }
        switch(word) {
            case "google" -> { if (job==null) google(); }
            case "microsoft" -> {
                if (job!=null) return false;
                show(Page.MICROSOFT);
                post("microsoft","",Map.of("op","microsoft"));
            }
            case "browser" -> browser();
            case "copy" -> {
                game.keyboardHandler.setClipboard(code);
                say("Code copied",false,3);
            }
            case "mine" -> {
                game.keyboardHandler.setClipboard(name);
                say("Nickname copied",false,3);
            }
            case "cancel" -> leave();
            case "logout" -> {
                if (page!=Page.NICKNAME && !sure(command)) return true;
                String last=session;
                pins.clear();
                FriendsVault.erase();
                leave();
                if (last!=null) network().execute(()->{
                    try { FriendsApi.post(last,Map.of("op","logout")); } catch (Exception ignored) {}
                });
            }
            case "tab" -> {
                var chosen=Tab.valueOf(of);
                if (tab==chosen && panel==Panel.LIST) return false;
                tab=chosen;
                panel=Panel.LIST;
                changed();
            }
            case "panel" -> {
                var chosen=Panel.valueOf(of);
                boolean form=page==Page.ADD || page==Page.PROFILE || page==Page.PERSON;
                if (chosen==Panel.NONE && panel==Panel.NONE && !form) return false;
                lobby.peek("");
                // The same button closes what it has opened.
                panel=chosen==panel && !form?Panel.NONE:chosen;
                if (form) show(Page.HUB);
                if (focused==search) focused=null;
                changed();
            }
            case "open" -> {
                var c=find(of);
                if (c==null) return false;
                boolean same=c.name().equals(peer) && (page==Page.CHAT || page==Page.PERSON);
                if (same) return false;
                if (page==Page.CHAT) unsent.put(peer,message.text);
                lead=page==Page.LOBBY?peer:"";
                peer=c.name();
                // The old draft belongs to the old conversation.
                page=Page.HUB;
                show(c.friend()?Page.CHAT:Page.PERSON);
            }
            case "lobby" -> {
                var c=find(of);
                if (c==null || !c.friend()) return false;
                if (page==Page.CHAT) unsent.put(peer,message.text);
                peer=c.name();
                lead="";
                panel=Panel.NONE;
                page=Page.HUB;
                show(Page.LOBBY);
                lobby.enter(peer);
            }
            case "connect" -> lobby.connect(game);
            case "peek" -> {
                if (of.equals(lobby.peeked())) return false;
                lobby.peek(of);
            }
            case "go" -> {
                // The list knows a server also when the short look has not come yet.
                var c=find(of);
                if (c==null) return false;
                if (lobby.peek()==null && !c.server().isEmpty()) join(c.server(),"",game);
                else lobby.connect(game,c.name(),lobby.peek());
            }
            case "ip" -> {
                game.keyboardHandler.setClipboard(of);
                copiedUntil=System.nanoTime()+3*SECOND;
                changed();
            }
            case "call","uncall" -> lobby.call(of,word.equals("call"));
            case "back" -> {
                if (page==Page.CHAT && find(lead)!=null) return click("lobby:"+lead,game);
                show(Page.HUB);
                peer="";
            }
            case "add" -> show(Page.ADD);
            case "profile" -> show(Page.PROFILE);
            case "status" -> {
                if (status.equals(of)) return false;
                status=of;
                post("status","",Map.of("op","status","status",status,"note",note));
            }
            case "alert" -> {
                int i=Integer.parseInt(of);
                alerts[i]=!alerts[i];
                persist();
                changed();
            }
            case "scene" -> {
                int i=Integer.parseInt(of);
                if (HudSettings.lobby()==i || !lobby.chooses()) return false;
                HudSettings.lobby(i);
                HudSettings.save();
                lobby.chosen();
                changed();
            }
            case "pin" -> {
                if (!pins.remove(of)) pins.add(of);
                persist();
                changed();
            }
            case "accept" -> request("accept",of);
            case "unblock" -> request("unblock",of);
            case "decline" -> request("remove",of);
            case "remove","block" -> {
                if (!sure(command)) return true;
                request(word,of);
                pins.remove(of);
                persist();
            }
            case "quick" -> send(QUICK[Integer.parseInt(of)]);
            case "invite" -> {
                String address=here(game);
                if (address!=null) send(INVITE+address);
            }
            case "retry" -> {
                for (var draft:drafts) if (draft.nonce.equals(of) && draft.failed) {
                    draft.failed=false;
                    deliver(draft);
                    break;
                }
            }
            case "join" -> {
                if (invitation(INVITE+of)==null) return false;
                if (!sure(command)) return true;
                join(of,"",game);
            }
            case "submit" -> { return submit(); }
            default -> { return false; }
        }
        return true;
    }
    private void request(String op,String person) {
        if (!busy(person)) post(op,person,Map.of("op",op,"peer",person));
    }
    private boolean submit() {
        switch(page) {
            case NICKNAME,ADD -> {
                String wanted=nickname.text.strip();
                if (wanted.isEmpty() || waiting()) return false;
                if (!NAME.matcher(wanted).matches()) {
                    say("Use 3–20 letters, numbers or underscores",true,7);
                    return true;
                }
                if (page==Page.NICKNAME) {
                    post("register","",Map.of("op","register","name",wanted));
                    return true;
                }
                var c=find(wanted);
                if (wanted.equalsIgnoreCase(name)) say("That is you",true,5);
                else if (c==null) post("invite",wanted,Map.of("op","invite","peer",wanted));
                else if (c.friend()) return click("open:"+c.name(),Minecraft.getInstance());
                else if (c.kind().equals("requests")) request("accept",c.name());
                else say(c.kind().equals("sent")?"Your request is already waiting":"Unblock this player first",true,5);
            }
            case PROFILE -> {
                note=about.text.strip();
                post("status","",Map.of("op","status","status",status,"note",note));
                show(Page.HUB);
                say("Profile saved",false,4);
            }
            case CHAT -> {
                String text=message.text.strip();
                if (text.isEmpty()) return false;
                message.clear();
                send(text);
            }
            default -> { return false; }
        }
        return true;
    }
    private void send(String text) {
        if (page!=Page.CHAT || peer.isEmpty()) return;
        var draft=new Draft(peer,text);
        drafts.add(draft);
        deliver(draft);
    }
    private void deliver(Draft draft) {
        queue.add(new Task("send",Map.of("op","send","peer",draft.peer,"text",draft.text,"nonce",draft.nonce),draft.peer,0,draft));
        changed();
    }
    /** The picture of the server goes along, so that other friends see it too. */
    static void join(String address,String icon,Minecraft game) {
        var server=new ServerData(address,address,ServerData.Type.OTHER);
        try { if (!icon.isEmpty()) server.setIconBytes(Base64.getDecoder().decode(icon)); }
        catch (IllegalArgumentException ignored) { /* Then it has none. */ }
        connect(address,server,game);
    }
    /** Leaves the world the way the game does it itself and connects. False when something has kept the player there. */
    static boolean connect(String address,ServerData server,Minecraft game) {
        if (game.level!=null) game.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
        if (game.level!=null) return false;
        ConnectScreen.startConnecting(new TitleScreen(),game,ServerAddress.parseString(address),server,false,null);
        return true;
    }
}
