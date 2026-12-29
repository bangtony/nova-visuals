package nova.visuals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.Minecraft;
import nova.visuals.ConfigBook.Entry;

/** One library for the menu header and the conversation. Picking a row never applies it. */
final class ConfigPanel extends Panel {
    private enum Page { LIBRARY, IMPORT, FRIENDS, CHAT }
    private Page page=Page.LIBRARY;
    private final ArrayList<Entry> entries=new ArrayList<>();
    private List<FriendsApi.Contact> people=List.of();
    private Entry chosen,removing;
    private String recipient="",notice="",waiting="",generated="",adding="";
    private long until,removeUntil;
    private boolean loading,ready,failed;
    private int visit;
    private final Text name,code,search;

    ConfigPanel() {
        super("configs","Configs",MenuIcon.CONFIGS,"Save and share visual settings and HUD layouts.","config preset");
        list=new RowList(3,7);
        name=add(only(this::library,new Text("name","Name",MenuIcon.PENCIL,"","Config name",32)));
        add(only(this::library,new Action("Current settings",MenuIcon.CONFIGS,MenuIcon.CHECK,()->"Save",this::saveCurrent)));
        add(only(this::selected,new Action("Selected config",MenuIcon.CONFIGS,MenuIcon.CHECK,()->"Apply",this::apply)));
        add(only(this::selected,new Action("Config code",MenuIcon.LINK,MenuIcon.COPY,()->"Create code",()->share(""))));
        add(only(this::selected,new Action("Share with a friend",MenuIcon.PLAYERS,MenuIcon.SEND,()->"Share",()->change(Page.FRIENDS))));
        code=add(only(()->page==Page.IMPORT,new Text("code","Config code",MenuIcon.LINK,"","Paste code",40)));
        add(only(()->page==Page.IMPORT,new Action("Add by code",MenuIcon.LINK,MenuIcon.CHECK,()->"Add",()->receive(ConfigBook.code(code.value),""))));
        search=add(only(()->page==Page.FRIENDS,new Text("search","Search",MenuIcon.SEARCH,"","Nickname",20)));
        add(only(()->page==Page.FRIENDS || page==Page.CHAT,new Action("Share config",MenuIcon.CONFIGS,MenuIcon.SEND,()->"Send",this::send)));
        layout();
    }

    private boolean library() { return page==Page.LIBRARY; }
    private boolean selected() { return library() && chosen!=null; }
    @Override boolean folds() { return true; }
    @Override void restored() { if (page!=Page.CHAT) change(Page.LIBRARY); }
    private Path file() { return HudSettings.CONFIG.resolve("nova-visuals-configs.properties"); }

    void open(String friend) {
        visit++;
        recipient=friend;
        name.value="";
        change(friend.isEmpty()?Page.LIBRARY:Page.CHAT);
        transition=0;
        shift=0;
        failed=false;
        loadLibrary();
    }
    // Move the cached window and its icon layer together. No artwork is repainted for motion.
    private long transition;
    private double shift;
    void advance(long now) {
        double t=Math.clamp((now-transition)/220e6,0.,1.);
        shift=transition==0 || t>=1?0:(library()?-28:28)*(1-ThemeTransition.radiusFraction(t));
    }
    double shift() { return shift; }

    private void change(Page next) {
        if (page!=next) transition=System.nanoTime();
        page=next;
        blur();
        search.value=code.value=notice="";
        if (next==Page.FRIENDS) recipient="";
        removing=null;
        list.rest();
        layout();
        revision++;
    }
    boolean back() {
        if (library() || page==Page.CHAT) return false;
        change(Page.LIBRARY);
        return true;
    }

    void loadLibrary() {
        if (ready || loading || failed) return;
        loading=true;
        var path=file();
        var schema=HudSettings.visuals();
        var game=Minecraft.getInstance();
        CompletableFuture.supplyAsync(()->{
            try { return ConfigBook.read(path,schema); }
            catch (IOException e) { throw new CompletionException(e); }
        },Workers.FILES).whenCompleteAsync((loaded,error)->{
            loading=false;
            failed=error!=null;
            if (!failed) {
                entries.addAll(loaded);
                ready=true;
                select(entries.isEmpty()?null:entries.getFirst());
            }
            revision++;
            Friends.changedWords();
        },game);
    }
    private void persist() {
        var copy=List.copyOf(entries);
        SettingsFile.save(file(),()->ConfigBook.store(copy),"Nova Visuals configs","[Nova Visuals] Cannot save configs: ");
        Friends.changedWords();
    }
    private void select(Entry entry) {
        chosen=entry;
        removing=null;
        generated=notice="";
        layout();
        revision++;
    }
    private void note(String text) {
        notice=text;
        until=System.nanoTime()+4_000_000_000L;
        revision++;
    }
    private boolean room() {
        if (!ready) { note(Lang.of(failed?"Cannot read configs":"Please wait a moment")); return false; }
        if (entries.size()<ConfigBook.LIMIT) return true;
        note(Lang.of("Config library full"));
        return false;
    }
    private void saveCurrent() {
        if (!waiting.isEmpty() || !room()) return;
        String title=name.value.strip();
        if (!ConfigBook.validName(title)) { note(Lang.of("Check config name")); return; }
        insert(ConfigBook.capture(title,HudSettings.visuals()));
        name.value="";
    }
    private void insert(Entry entry) {
        entries.addFirst(entry);
        select(entry);
        list.reveal(0);
        persist();
        note(Lang.of("Config added"));
    }
    private void apply() {
        if (!selected() || !waiting.isEmpty()) return;
        var before=HudSettings.visuals();
        try {
            HudSettings.applyVisuals(ConfigBook.merge(chosen,before));
        } catch (RuntimeException bad) {
            HudSettings.applyVisuals(before);
            note(Lang.of("Invalid config"));
            return;
        }
        if (Minecraft.getInstance().gui.screen() instanceof NovaScreen screen) screen.configApplied();
        HudSettings.save();
        note(Lang.of("Config applied"));
    }

    private boolean online() {
        if (!waiting.isEmpty()) { note(Lang.of("Please wait a moment")); return false; }
        if (Friends.get().known()) return true;
        note(Lang.of("Sign in to Friends"));
        return false;
    }
    private void send() {
        if (recipient.isEmpty() || chosen==null) { note(Lang.of(chosen==null?"Choose a config":"Choose a friend")); return; }
        share(recipient);
    }
    private void share(String peer) {
        if (chosen==null || !online()) return;
        var entry=chosen;
        var friends=Friends.get();
        var owner=friends.name();
        int opened=visit;
        waiting=peer.isEmpty()?"Create code":"Sending";
        friends.ask(()->Map.of("op","publish_config","name",entry.name(),"config",entry.values()))
                .whenCompleteAsync((reply,error)->{
            waiting="";
            if (!friends.current(owner)) return;
            String key=reply==null?"":ConfigBook.code(reply.code());
            if (key.isEmpty()) { note(problem(error)); return; }
            if (peer.isEmpty()) {
                String result=ConfigBook.display(key);
                if (opened==visit && chosen==entry) generated=result;
                if (opened==visit && visible()) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(result);
                    note(Lang.of("Copied"));
                }
            } else {
                if (!friends.sendConfig(peer,ConfigBook.message(key,entry.name()))) {
                    note(Lang.of("You are no longer friends"));
                    return;
                }
                if (opened==visit && visible()) {
                    if (page==Page.CHAT) ((NovaScreen)Minecraft.getInstance().gui.screen()).closeConfigs();
                    else change(Page.LIBRARY);
                    note(Lang.of("Sending"));
                }
            }
        },Minecraft.getInstance());
    }
    void delivered(String peer,boolean sent) {
        String result=Lang.with(sent?"Sent to {0}":"Could not send to {0}",peer);
        note(result);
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
    void receive(String key,String expectedName) {
        var friends=Friends.get();
        boolean chat=!expectedName.isEmpty();
        if (key.isEmpty()) { note(Lang.of("Invalid config code")); return; }
        if (added(key)) { note(Lang.of("Already added")); return; }
        if (!room() || !online()) {
            if (chat) friends.said(notice,true);
            return;
        }
        adding=key;
        waiting="Please wait a moment";
        friends.changed();
        String owner=friends.name();
        int opened=visit;
        var schema=HudSettings.visuals();
        friends.ask(()->Map.of("op","config","code",key)).thenApplyAsync(reply->{
            if (!key.equals(reply.code()) || chat && !expectedName.equals(reply.name())) return null;
            return ConfigBook.checked(reply.name(),key,reply.config(),schema);
        },Workers.FILES).whenCompleteAsync((entry,error)->{
            waiting=adding="";
            if (!friends.current(owner)) return;
            if (entry==null || !room()) {
                if (entry==null) note(problem(error));
                if (chat) friends.said(notice,true);
                return;
            }
            if (!chat && opened==visit && page==Page.IMPORT) change(Page.LIBRARY);
            insert(entry);
            if (chat) friends.said(notice,false);
        },Minecraft.getInstance());
    }

    @Override RowList.View view() {
        var rows=new ArrayList<RowList.Row>();
        boolean picker=page==Page.FRIENDS;
        String heading=switch(page) {
            case LIBRARY -> Lang.of("My configs");
            case IMPORT -> Lang.of("Add by code");
            case FRIENDS -> chosen==null?Lang.of("Choose a friend"):chosen.name();
            case CHAT -> Lang.with("Send to {0}",recipient);
        };
        String empty=Lang.of(failed?"Cannot read configs":ready?"No configs yet":"Please wait a moment");
        String hint=Lang.of(page==Page.CHAT?"Save a config first":"Save your current settings");
        long now=System.nanoTime();
        if (picker) {
            var friends=Friends.get();
            String match=search.value.strip().toLowerCase(Locale.ROOT);
            var found=new ArrayList<FriendsApi.Contact>();
            boolean present=false;
            for (var person:friends.recent(Integer.MAX_VALUE)) {
                if (!person.name().toLowerCase(Locale.ROOT).contains(match)) continue;
                found.add(person);
                boolean on=person.name().equals(recipient);
                present|=on;
                rows.add(new RowList.Row(MenuIcon.PERSON,0,person.name(),Lang.of(person.status()),null,null,on,false,List.of()));
            }
            people=found;
            if (!present) recipient="";
            empty=Lang.of(!friends.known()?"Sign in to Friends":match.isEmpty()?"No friends yet":"No results");
            hint=Lang.of("Choose a friend");
        } else if (page==Page.IMPORT) {
            empty=Lang.of("Add by code");
            hint=Lang.of("Apply later in My configs");
        } else for (var entry:entries) {
            boolean on=entry==chosen,remove=entry==removing && now<removeUntil;
            String sub=remove?Lang.of("Press again to remove"):on && !generated.isEmpty()?generated:
                    entry.code().isEmpty()?Lang.of("Local config"):Lang.of("Shared config");
            rows.add(new RowList.Row(MenuIcon.CONFIGS,0,entry.name(),sub,null,null,on,false,
                    library()?List.of(new RowList.Tool(remove?MenuIcon.CHECK:MenuIcon.TRASH,false,remove)):List.of()));
        }
        if (!waiting.isEmpty()) heading=Lang.of(waiting);
        else if (!notice.isEmpty() && now<until) heading=notice;
        return new RowList.View(heading,library()?MenuIcon.LINK:MenuIcon.BACK,
                page==Page.CHAT?null:Lang.of(library()?"Add by code":"Back"),false,rows,
                picker?MenuIcon.PLAYERS:page==Page.IMPORT?MenuIcon.LINK:icon,empty,hint);
    }
    @Override void picked(int row,int tool) {
        if (!waiting.isEmpty()) return;
        if (row<0) { change(library()?Page.IMPORT:Page.LIBRARY); return; }
        if (page==Page.FRIENDS) {
            if (row>=people.size()) return;
            String peer=people.get(row).name();
            recipient=peer;
            return;
        }
        if (page==Page.IMPORT || row>=entries.size()) return;
        var entry=entries.get(row);
        if (tool==0) { select(entry); return; }
        long now=System.nanoTime();
        if (removing!=entry || now>=removeUntil) {
            removing=entry;
            removeUntil=now+3_000_000_000L;
            return;
        }
        entries.remove(row);
        if (entry==chosen) select(entries.isEmpty()?null:entries.getFirst());
        removing=null;
        persist();
    }
}
