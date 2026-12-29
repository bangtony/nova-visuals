package nova.visuals;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import nova.visuals.ConfigBook.Entry;

/**
 * One library for the menu header and the conversation. The big preview shows the chosen config, the tiles below it act on it, and
 * every button says what it would do now. Picking a row never applies it.
 */
final class ConfigPanel extends Panel {
    private enum Page { LIBRARY, FRIENDS, CHAT }
    /** What a server answer is awaited for. */
    private enum Busy { NO, CODE, ADD, SEND }
    /** The button that has just done its work says so for a moment. */
    private enum Done { NOTHING, APPLIED, COPIED, UPDATED, SAVED, ADDED, RENAMED }
    /** A click that takes something away has to come twice. */
    private enum Ask { NOTHING, REMOVE, UPDATE }
    /** The library has one field more than the other pages, which have a row more. */
    private static final int ROWS=10,RENAME=1,REMOVE=2;
    private static final long SHORT=1_400_000_000L,QUESTION=3_000_000_000L,LONG=4_000_000_000L;
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm"),DAY=DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private Page page=Page.LIBRARY;
    private final ArrayList<Entry> entries=new ArrayList<>();
    private List<String> unread=List.of();
    private List<FriendsApi.Contact> people=List.of();
    /** The chosen one, the one that the game looks like now, and the one that gets another name. */
    private Entry chosen,used,renaming;
    /** The settings from before the last Apply, while nothing else has changed since then. */
    private Properties before;
    /** The codes that this player has made since the start. */
    private final IdentityHashMap<Entry,String> codes=new IdentityHashMap<>();
    private String recipient="",notice="",adding="",sending="";
    private final HashSet<String> sent=new HashSet<>();
    private Busy busy=Busy.NO;
    private Done done=Done.NOTHING;
    private Ask ask=Ask.NOTHING;
    private Entry asked;
    private long noticeUntil,doneUntil,askUntil;
    private boolean loading,ready,failed;
    private int visit;
    private volatile Shown shown;
    private final Commands commands;
    private final Text name,rename,code,search;

    /** What stands beside the list. */
    private record Shown(ConfigPreview preview,String name,String note,boolean code) {}

    ConfigPanel() {
        super("configs","Configs",MenuIcon.CONFIGS,"Save and share visual settings and HUD layouts.","config preset");
        list=new RowList(ROWS,ROWS);
        commands=add(only(()->page==Page.LIBRARY && chosen!=null,new Commands(ConfigPreview.X,ConfigPreview.W,ConfigPreview.TILES_Y,this::applyOrUndo,this::codeOrCopy,()->change(Page.FRIENDS),this::update)));
        name=add(only(()->page==Page.LIBRARY && renaming==null,new Text("name",MenuIcon.PENCIL,"Name for the current settings",ConfigBook.NAME_LENGTH,
                ()->finished(Done.SAVED)?face(MenuIcon.CHECK,"Done"):Commands.Face.main(MenuIcon.CHECK,"Save"),this::saveCurrent)));
        rename=add(only(()->page==Page.LIBRARY && renaming!=null,new Text("rename",MenuIcon.PENCIL,"New name",ConfigBook.NAME_LENGTH,
                ()->Commands.Face.main(MenuIcon.CHECK,"Rename"),this::finishRename)));
        code=add(only(()->page==Page.LIBRARY,new Text("code",MenuIcon.LINK,"Paste a config code",64,this::addFace,this::addCode)));
        search=add(only(()->page==Page.FRIENDS,new Text("search","Search",MenuIcon.SEARCH,"","Nickname",20)));
        add(only(()->page==Page.CHAT && chosen!=null,new Action("Selected config",MenuIcon.CONFIGS,MenuIcon.SEND,()->busy==Busy.SEND?"Sending":"Send",()->send(recipient))));
        layout();
    }

    @Override boolean folds() { return true; }
    @Override boolean resets() { return false; }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CONFIG; }
    @Override int least() { return ConfigPreview.HEIGHT; }
    @Override int width() { return ConfigPreview.X+ConfigPreview.W+32; }
    private Path file() { return HudSettings.CONFIG.resolve("nova-visuals-configs.properties"); }

    void open(String friend) {
        visit++;
        recipient=friend;
        sending="";
        name.value=code.value="";
        change(friend.isEmpty()?Page.LIBRARY:Page.CHAT);
        transition=0;
        shift=0;
        failed=false;
        loadLibrary();
        compare();
        if (used!=null) select(used);
    }
    // Move the cached window and its icon layer together. No artwork is repainted for motion.
    private long transition;
    private double shift;
    void advance(long now) {
        double t=Math.clamp((now-transition)/220e6,0.,1.);
        shift=transition==0 || t>=1?0:(page==Page.LIBRARY?-28:28)*(1-ThemeTransition.radiusFraction(t));
    }
    double shift() { return shift; }

    private void change(Page next) {
        if (page!=next) transition=System.nanoTime();
        page=next;
        blur();
        search.value=notice="";
        renaming=null;
        ask=Ask.NOTHING;
        list.rest();
        list.rows(next==Page.LIBRARY?ROWS:ROWS+1);
        show();
    }
    boolean back() {
        if (renaming!=null) {
            renaming=null;
            layout();
            revision++;
            return true;
        }
        if (page!=Page.FRIENDS) return false;
        change(Page.LIBRARY);
        return true;
    }

    // ---- The library ----
    void loadLibrary() {
        if (ready || loading || failed) return;
        loading=true;
        var path=file();
        var schema=HudSettings.visuals();
        CompletableFuture.supplyAsync(()->{
            try { return ConfigBook.read(path,schema); }
            catch (IOException e) { throw new CompletionException(e); }
        },Workers.FILES).whenCompleteAsync((loaded,error)->{
            loading=false;
            failed=error!=null;
            if (!failed) {
                entries.addAll(loaded.entries());
                unread=List.copyOf(loaded.unread());
                ready=true;
                compare();
                select(used!=null?used:entries.isEmpty()?null:entries.getFirst());
            }
            revision++;
            Friends.changedWords();
        },Minecraft.getInstance());
    }
    private void persist() {
        var copy=List.copyOf(entries);
        var kept=unread;
        SettingsFile.save(file(),()->ConfigBook.store(copy,kept),"Nova Visuals configs","[Nova Visuals] Cannot save configs: ");
        Friends.changedWords();
    }
    /** Which config the settings of this moment belong to. A change by hand since then ends the way back. */
    private void compare() {
        var now=HudSettings.visuals();
        var last=used;
        used=null;
        if (last!=null && entries.contains(last) && ConfigBook.same(last,now)) used=last;
        else for (var entry:entries) if (ConfigBook.same(entry,now)) { used=entry; break; }
        if (used==null || used!=last) before=null;
    }
    private void select(Entry entry) {
        if (chosen!=entry) {
            sent.clear();
            renaming=null;
        }
        chosen=entry;
        ask=Ask.NOTHING;
        notice="";
        if (entry!=null) list.reveal(entries.indexOf(entry));
        show();
    }
    /** Another preview. Without a config it is the one of the current settings. */
    private void show() {
        var entry=chosen;
        String key=entry==null?null:codes.get(entry);
        var preview=entry==null?ConfigPreview.of(ConfigBook.capture("",HudSettings.visuals()).values()):ConfigPreview.of(entry.values());
        shown=entry==null?new Shown(preview,Lang.of("Current settings"),Lang.of("Not saved yet"),false):
                new Shown(preview,entry.name(),key!=null?ConfigBook.display(key):note(entry,DAY),key!=null);
        MiniWorld.config=preview.scene();
        layout();
        revision++;
    }
    private static String note(Entry entry,DateTimeFormatter time) {
        String from=Lang.of(entry.code().isEmpty()?"Local config":"Shared config");
        return entry.saved()<=0?from:from+" · "+time.format(Instant.ofEpochMilli(entry.saved()).atZone(ZoneId.systemDefault()));
    }
    @Override void beside(Menu m) {
        var now=shown;
        if (now!=null) now.preview.paint(m,now.name,now.note,now.code,!commands.faces.isEmpty());
    }

    // ---- What the buttons say ----
    private void note(String text) {
        notice=text;
        noticeUntil=System.nanoTime()+LONG;
        revision++;
    }
    private void finish(Done what) {
        done=what;
        doneUntil=System.nanoTime()+SHORT;
        notice="";
        revision++;
    }
    private boolean finished(Done what) { return done==what && System.nanoTime()<doneUntil; }
    /** True at the second click. */
    private boolean sure(Ask what,Entry about) {
        if (asks(what,about)) {
            ask=Ask.NOTHING;
            return true;
        }
        ask=what;
        asked=about;
        askUntil=System.nanoTime()+QUESTION;
        revision++;
        return false;
    }
    private boolean asks(Ask what,Entry about) { return ask==what && asked==about && System.nanoTime()<askUntil; }
    private static Commands.Face face(MenuIcon icon,String label) { return Commands.Face.over(icon,label,true); }

    private List<Commands.Face> faces() {
        if (page!=Page.LIBRARY || chosen==null) return List.of();
        boolean now=used==chosen;
        var first=now?before!=null && !finished(Done.APPLIED)?Commands.Face.of(MenuIcon.UNDO,"Undo"):face(MenuIcon.CHECK,"Applied"):Commands.Face.main(MenuIcon.CHECK,"Apply");
        var second=busy==Busy.CODE?Commands.Face.over(MenuIcon.HOURGLASS,"Creating",false):finished(Done.COPIED)?face(MenuIcon.CHECK,"Copied"):
                codes.containsKey(chosen)?Commands.Face.of(MenuIcon.COPY,"Copy code"):Commands.Face.of(MenuIcon.LINK,"Create code");
        var fourth=finished(Done.UPDATED)?face(MenuIcon.CHECK,"Updated"):asks(Ask.UPDATE,chosen)?new Commands.Face(MenuIcon.ALERT,"Press again",false,true,true):
                now?Commands.Face.over(MenuIcon.SWAP,"Update",false):Commands.Face.of(MenuIcon.SWAP,"Update");
        return List.of(first,second,Commands.Face.of(MenuIcon.SEND,"Share"),fourth);
    }
    private Commands.Face addFace() {
        if (busy==Busy.ADD) return Commands.Face.over(MenuIcon.HOURGLASS,"Adding",false);
        if (finished(Done.ADDED)) return face(MenuIcon.CHECK,"Added");
        return ConfigBook.code(code.value).isEmpty()?Commands.Face.over(MenuIcon.DOWN,"Add",false):Commands.Face.main(MenuIcon.DOWN,"Add");
    }

    // ---- What they do ----
    private boolean room() {
        if (!ready) { note(Lang.of(failed?"Cannot read configs":"Please wait a moment")); return false; }
        if (entries.size()<ConfigBook.LIMIT) return true;
        note(Lang.of("Config library full"));
        return false;
    }
    /** The name in this field as it may be used, or null after a hint. */
    private String title(Text field,Entry self) {
        String title=field.value.strip();
        if (title.isEmpty() && self==null) title="Config "+(entries.size()+1);
        if (!ConfigBook.validName(title)) { note(Lang.of("Check config name")); return null; }
        return ConfigBook.free(title,entries,self);
    }
    private void saveCurrent() {
        if (!room()) return;
        String title=title(name,null);
        if (title==null) return;
        name.value="";
        insert(ConfigBook.capture(title,HudSettings.visuals()),Done.SAVED);
        used=chosen;
        before=null;
    }
    private void insert(Entry entry,Done what) {
        entries.addFirst(entry);
        select(entry);
        persist();
        finish(what);
    }
    private void replace(Entry old,Entry next) {
        int at=entries.indexOf(old);
        if (at<0) return;
        entries.set(at,next);
        if (used==old) used=next;
        // The code belongs to the old name and the old values.
        codes.remove(old);
        select(next);
        persist();
    }
    private void finishRename() {
        var entry=renaming;
        if (entry==null) return;
        String title=title(rename,entry);
        if (title==null) return;
        renaming=null;
        if (title.equals(entry.name())) show();
        else replace(entry,entry.named(title));
        finish(Done.RENAMED);
    }
    private void update() {
        var entry=chosen;
        if (entry==null || used==entry || !sure(Ask.UPDATE,entry)) return;
        var next=ConfigBook.capture(entry.name(),HudSettings.visuals());
        replace(entry,next);
        used=next;
        before=null;
        finish(Done.UPDATED);
    }
    private void applyOrUndo() {
        if (chosen==null) return;
        boolean undo=used==chosen;
        if (undo && (before==null || finished(Done.APPLIED))) return;
        var now=HudSettings.visuals();
        try { HudSettings.applyVisuals(undo?before:ConfigBook.merge(chosen,now)); }
        catch (RuntimeException bad) {
            note(Lang.of("Invalid config"));
            return;
        }
        if (Minecraft.getInstance().gui.screen() instanceof NovaScreen screen) screen.configApplied();
        HudSettings.save();
        if (undo) {
            before=null;
            compare();
        } else {
            used=chosen;
            before=now;
            finish(Done.APPLIED);
        }
        show();
    }
    private void codeOrCopy() {
        var entry=chosen;
        if (entry==null || busy!=Busy.NO) return;
        String key=codes.get(entry);
        if (key!=null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(ConfigBook.display(key));
            finish(Done.COPIED);
        } else publish(entry,Busy.CODE,fresh->{});
    }
    private void send(String peer) {
        var entry=chosen;
        if (entry==null || peer.isEmpty() || busy!=Busy.NO || !sending.isEmpty() || sent.contains(peer)) return;
        int opened=visit;
        Consumer<String> then=key->{
            if (!Friends.get().sendConfig(peer,ConfigBook.message(key,entry.name()))) {
                note(Lang.of("You are no longer friends"));
                return;
            }
            sending=peer;
            revision++;
            if (opened==visit && page==Page.CHAT && visible()) ((NovaScreen)Minecraft.getInstance().gui.screen()).closeConfigs();
        };
        String key=codes.get(entry);
        if (key==null) publish(entry,Busy.SEND,then);
        else if (online()) then.accept(key);
    }

    // ---- The service ----
    private boolean online() {
        if (busy!=Busy.NO) { note(Lang.of("Please wait a moment")); return false; }
        if (Friends.get().known()) return true;
        note(Lang.of("Sign in to Friends"));
        return false;
    }
    /** Gets the code of a config and then does something with it. */
    private void publish(Entry entry,Busy why,Consumer<String> then) {
        if (!online()) return;
        var friends=Friends.get();
        var owner=friends.name();
        busy=why;
        revision++;
        friends.ask(()->Map.of("op","publish_config","name",entry.name(),"config",entry.values()))
                .whenCompleteAsync((reply,error)->{
            busy=Busy.NO;
            revision++;
            if (!friends.current(owner)) return;
            String key=reply==null?"":ConfigBook.code(reply.code());
            if (key.isEmpty()) { note(problem(error)); return; }
            if (entries.contains(entry)) codes.put(entry,key);
            show();
            then.accept(key);
        },Minecraft.getInstance());
    }
    void delivered(String peer,boolean arrived) {
        if (sending.equals(peer)) sending="";
        if (arrived) sent.add(peer);
        String result=Lang.with(arrived?"Sent to {0}":"Could not send to {0}",peer);
        if (!arrived) note(result);
        revision++;
        if (!visible()) NotificationsHud.done(icon,Lang.of(title),result,"",true);
    }
    private boolean visible() {
        return Minecraft.getInstance().gui.screen() instanceof NovaScreen screen && screen.configsOpen();
    }
    private static String problem(Throwable error) {
        if (error instanceof CompletionException) error=error.getCause();
        if (error instanceof IllegalArgumentException) return Lang.of("Invalid config");
        if (error instanceof FriendsApi.Failure fail) return Lang.of(fail.getMessage());
        return Lang.of(error==null?"Config sharing unavailable":"No connection. Try again");
    }
    boolean added(String key) {
        for (var entry:entries) if (key.equals(entry.code())) return true;
        return false;
    }
    boolean adding(String key) { return !key.isEmpty() && key.equals(adding); }
    private void addCode() {
        String key=ConfigBook.code(code.value);
        if (key.isEmpty()) note(Lang.of(code.value.isBlank()?"Paste a config code":"Invalid config code"));
        else receive(key,"");
    }
    void receive(String key,String expectedName) {
        var friends=Friends.get();
        boolean chat=!expectedName.isEmpty();
        if (added(key)) note(Lang.of("Already added"));
        else if (room() && online()) {
            download(friends,key,expectedName);
            return;
        }
        if (chat) friends.said(notice,true);
    }
    private void download(Friends friends,String key,String expectedName) {
        boolean chat=!expectedName.isEmpty();
        adding=key;
        busy=Busy.ADD;
        revision++;
        friends.changed();
        String owner=friends.name();
        var schema=HudSettings.visuals();
        friends.ask(()->Map.of("op","config","code",key)).thenApplyAsync(reply->{
            if (!key.equals(reply.code()) || chat && !expectedName.equals(reply.name())) return null;
            return ConfigBook.checked(reply.name(),key,reply.config(),schema,System.currentTimeMillis(),true);
        },Workers.FILES).whenCompleteAsync((entry,error)->{
            busy=Busy.NO;
            adding="";
            revision++;
            friends.changed();
            if (!friends.current(owner)) return;
            if (entry==null) note(problem(error));
            else if (room()) {
                code.value="";
                insert(entry.named(ConfigBook.free(entry.name(),entries,null)),Done.ADDED);
                if (chat) friends.said(Lang.of("Config added"),false);
                return;
            }
            if (chat) friends.said(notice,true);
        },Minecraft.getInstance());
    }

    // ---- The list ----
    @Override RowList.View view() {
        var next=faces();
        if (!next.equals(commands.faces)) {
            commands.faces=next;
            revision++;
        }
        long now=System.nanoTime();
        if (done!=Done.NOTHING && now>=doneUntil) {
            done=Done.NOTHING;
            revision++;
        }
        boolean alert=!notice.isEmpty() && now<noticeUntil,friends=page==Page.FRIENDS;
        var rows=friends?friendRows():configRows();
        String heading=alert?notice:switch(page) {
            case LIBRARY -> entries.isEmpty()?Lang.of("My configs"):Lang.of("My configs")+" · "+entries.size();
            case FRIENDS -> Lang.of("Share with a friend");
            case CHAT -> Lang.with("Send to {0}",recipient);
        };
        String empty,hint;
        if (friends) {
            boolean known=Friends.get().known(),searches=!search.value.isBlank();
            empty=Lang.of(!known?"Sign in to Friends":searches?"No results":"No friends yet");
            hint=Lang.of("You can also send a code");
        } else {
            empty=Lang.of(failed?"Cannot read configs":ready?"No configs yet":"Please wait a moment");
            hint=Lang.of(page==Page.CHAT?"Save a config first":"Save your current settings");
        }
        return new RowList.View(heading,MenuIcon.BACK,friends?Lang.of("Back"):null,false,rows,friends?MenuIcon.PLAYERS:icon,empty,hint,alert);
    }
    private List<RowList.Row> configRows() {
        var rows=new ArrayList<RowList.Row>(entries.size());
        int accent=HudSettings.style().visibleAccent()&0xffffff;
        for (var entry:entries) {
            boolean remove=asks(Ask.REMOVE,entry);
            rows.add(new RowList.Row(entry.code().isEmpty()?MenuIcon.CONFIGS:MenuIcon.PLAYERS,entry==used?accent:0,entry.name(),remove?Lang.of("Press again to remove"):note(entry,TIME),
                    entry==used?Lang.of("Applied"):null,null,entry==chosen,false,page!=Page.LIBRARY?List.of():
                    List.of(new RowList.Tool(MenuIcon.PENCIL,entry==renaming,false),new RowList.Tool(remove?MenuIcon.ALERT:MenuIcon.TRASH,false,remove))));
        }
        return rows;
    }
    private List<RowList.Row> friendRows() {
        String match=search.value.strip().toLowerCase(Locale.ROOT);
        var found=new ArrayList<FriendsApi.Contact>();
        var rows=new ArrayList<RowList.Row>();
        for (var person:Friends.get().recent(Integer.MAX_VALUE)) {
            String peer=person.name();
            if (!peer.toLowerCase(Locale.ROOT).contains(match)) continue;
            found.add(person);
            boolean waits=busy==Busy.SEND && peer.equals(recipient) || peer.equals(sending),arrived=sent.contains(peer);
            rows.add(new RowList.Row(arrived?MenuIcon.CHECK:MenuIcon.PERSON,0,peer,Lang.of(person.status()),
                    waits?Lang.of("Sending"):arrived?Lang.of("Sent"):null,waits || arrived?null:Lang.of("Send"),arrived,false,List.of()));
        }
        people=found;
        return rows;
    }
    @Override void picked(int row,int tool) {
        if (row<0) { change(Page.LIBRARY); return; }
        if (page==Page.FRIENDS) {
            // Only the button sends. A message cannot be taken back.
            if (row>=people.size() || tool!=RowList.BUTTON) return;
            recipient=people.get(row).name();
            send(recipient);
            return;
        }
        if (row>=entries.size()) return;
        var entry=entries.get(row);
        switch(tool) {
            case RENAME -> {
                boolean ends=renaming==entry;
                select(entry);
                renaming=ends?null:entry;
                rename.value=entry.name();
                layout();
                if (!ends) focus(rename);
            }
            case REMOVE -> {
                if (sure(Ask.REMOVE,entry)) remove(row,entry);
            }
            default -> select(entry);
        }
    }
    private void remove(int row,Entry entry) {
        entries.remove(row);
        codes.remove(entry);
        if (used==entry) {
            used=null;
            before=null;
        }
        // The next one moves up under the cursor.
        if (entry==chosen) select(entries.isEmpty()?null:entries.get(Math.min(row,entries.size()-1)));
        persist();
    }
}
