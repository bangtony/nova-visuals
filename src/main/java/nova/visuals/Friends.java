package nova.visuals;

import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import static nova.visuals.FriendsApi.*;

/** One in-memory account for this game session. The game thread alone changes the view. */
final class Friends {
    // Same three 480-unit columns, 22-unit gutters and outside edges as Home.
    static final int X=590,Y=152,W=1484,H=1190;
    static final int SIDE=480, GAP=22, RIGHT=SIDE+GAP, MAIN=W-RIGHT, HERO=436, LOWER=HERO+GAP;
    static final int ROWS=7;
    static final List<String> STATUSES=List.of("Online","Away","Busy","Invisible");
    enum Page { LOGIN, GOOGLE, MICROSOFT, REGISTER, WELCOME, ADD, STATUS, PROFILE, CHAT }
    record View(Page page,String name,String status,String note,List<Contact> contacts,String tab,int offset,
                Contact other,List<Message> messages,int scroll,boolean older,boolean newer,
                String code,String error,String confirm,boolean busy,Appearance style) {}
    record Editor(Page page,String input,int caret,boolean selected,Appearance style) {}
    private Editor editor;
    Editor editor() { return editor; }
    Page page() { return page; }
    private static Friends live;
    static Friends get() { if (live==null) live=new Friends(); return live; }
    static void tick() { if (live!=null) live.update(false); }
    static void close() { if (live!=null) { live.clear(); live=null; } }

    private Page page=Page.LOGIN;
    private String session,ticket,url,code="",tab="friends",peer="",status="Online",error="",confirm="";
    private String draft="",sending="",nonce="";
    private boolean focus,selected;
    private int caret,offset,scroll;
    private final ArrayDeque<Long> pages=new ArrayDeque<>();
    private Response data;
    private Callback callback;
    private Future<Response> job;
    private String action="";
    private Map<String,?> queued;
    private long next,visibleUntil;
    private View view;
    private boolean dirty=true;

    View view(Appearance style) {
        update(true);
        if (dirty || view==null || !style.equals(view.style())) {
            boolean ready=data!=null && data.name()!=null;
            var contacts=ready?List.copyOf(data.contacts()):List.<Contact>of();
            var thread=ready && peer.equals(data.peer())?List.copyOf(data.messages()):List.<Message>of();
            view=new View(page,ready?data.name():"",status,ready?data.note():"",contacts,tab,offset,find(peer),
                    thread,scroll,ready && data.older(),!pages.isEmpty(),code,error,confirm,
                    queued!=null || job!=null && !background(),style);
            editor=new Editor(page,draft,focus?caret:-1,selected,style);
            dirty=false;
        }
        return view;
    }
    private Contact find(String target) {
        if (data!=null && data.contacts()!=null) for (var c:data.contacts()) if (c.name().equals(target)) return c;
        return null;
    }
    private int count() {
        int n=0;
        if (data!=null && data.contacts()!=null) for (var c:data.contacts()) if (c.kind().equals(tab)) n++;
        return n;
    }
    private boolean background() { return action.equals("sync") || action.equals("ping"); }
    private void post(Map<String,?> fields) {
        if (job!=null) {
            if (background() && queued==null) { queued=fields; dirty=true; }
            return;
        }
        action=(String)fields.get("op");
        String bearer=session;
        job=Workers.POOL.submit(()->FriendsApi.post(bearer,fields));
        if (!background()) { dirty=true; error=""; }
    }
    private void clear() {
        if (callback!=null) callback.close();
        if (job!=null) job.cancel(true);
        callback=null;
        job=null;
        queued=null;
        data=null;
        session=ticket=url=null;
        code=error=peer=nonce=sending="";
        tab="friends";
        status="Online";
        offset=0;
        editor=null;
        view=null;
        show(Page.LOGIN,"");
    }
    private void show(Page target,String initial) {
        page=target;
        error=confirm="";
        scroll=0;
        pages.clear();
        draft=initial;
        caret=draft.length();
        selected=false;
        focus=page==Page.REGISTER || page==Page.ADD || page==Page.STATUS || page==Page.CHAT;
        dirty=true;
        next=0;
    }
    private void google() {
        show(Page.GOOGLE,"");
        action="google";
        var local=callback=new Callback();
        job=Workers.POOL.submit(()->FriendsApi.post(null,Map.of("op","google","port",local.bind())));
    }
    private void update(boolean visible) {
        long now=System.nanoTime();
        if (visible) visibleUntil=now+500_000_000L;
        if (job!=null) {
            if (!job.isDone()) return;
            var done=job;
            job=null;
            try {
                var r=done.get();
                if (!background()) dirty=true;
                if (action.equals("google")) {
                    var listener=callback;
                    url=r.url();
                    action="finish";
                    job=Workers.POOL.submit(()->{
                        try (listener) {
                            FriendsApi.open(r.url());
                            String value=listener.code(r.state());
                            return FriendsApi.post(null,Map.of("op","finish","ticket",r.ticket(),"state",r.state(),"code",value));
                        }
                    });
                    return;
                }
                if (action.equals("microsoft")) {
                    code=r.userCode();
                    ticket=r.ticket();
                    url=MICROSOFT;
                    browser();
                }
                if (r.delay()>0) { next=now+r.delay()*1_000_000_000L; return; }
                if (r.session()!=null) {
                    session=r.session();
                    ticket=url=null;
                    callback=null;
                    code="";
                    post(Map.of("op","sync"));
                    return;
                }
                if (r.register()) {
                    if (page!=Page.REGISTER) show(Page.REGISTER,"");
                    return;
                }
                if (r.name()!=null) {
                    boolean fresh=data==null;
                    if (!r.equals(data)) { dirty=true; data=r; }
                    if (page!=Page.STATUS || action.equals("status")) status=r.status();
                    if (fresh || action.equals("status")) show(Page.WELCOME,"");
                    if (action.equals("invite")) { tab="sent"; offset=0; show(Page.WELCOME,""); }
                    if (action.equals("accept")) { tab="friends"; offset=0; show(Page.CHAT,""); }
                    if (action.equals("send")) {
                        if (draft.equals(sending)) { draft=""; caret=0; }
                        else if (draft.startsWith(sending)) { draft=draft.substring(sending.length()); caret=draft.length(); }
                        sending=nonce="";
                        scroll=0;
                        pages.clear();
                    }
                    var contact=find(peer);
                    if (page==Page.CHAT && (contact==null || !contact.kind().equals("friends"))
                            || page==Page.PROFILE && (contact==null || !contact.kind().equals(tab))) {
                        peer="";
                        show(Page.WELCOME,"");
                    }
                    offset=Math.min(offset,Math.max(0,count()-ROWS));
                    if (error.equals("Connection lost. Retrying…")) { error=""; dirty=true; }
                }
                next=now+(visibleUntil>now?2_000_000_000L:25_000_000_000L);
                if (action.equals("accept") || visibleUntil>now && page==Page.CHAT && !peer.equals(data.peer())) next=0;
            } catch (Exception e) {
                String msg="Connection lost. Retrying…";
                if (e.getCause() instanceof Failure f) {
                    msg=f.getMessage();
                    if (f.expired) clear();
                }
                if (session==null) { clear(); if (!(e.getCause() instanceof Failure)) msg="Sign-in failed. Try again"; }
                if (!background() && msg.startsWith("Connection")) msg="Connection lost. Try again";
                error=msg;
                next=now+4_000_000_000L;
                dirty=true;
            }
            if (queued!=null) {
                var pending=queued;
                queued=null;
                post(pending);
                return;
            }
        }
        if (visible && next-now>4_000_000_000L && session!=null) next=0;
        if (now<next) return;
        if (ticket!=null) post(Map.of("op","finish","ticket",ticket));
        else if (session!=null && page!=Page.REGISTER) {
            if (visibleUntil<=now) post(Map.of("op","ping"));
            else if (page==Page.CHAT) post(Map.of("op","sync","peer",peer,"before",pages.isEmpty()?0L:pages.peek()));
            else post(Map.of("op","sync"));
        }
    }

    private void browser() {
        String address=url;
        if (address!=null) Workers.POOL.execute(()->{
            try { FriendsApi.open(address); } catch (Exception ignored) {}
        });
    }
    boolean typing() { return focus; }
    void blur() { if (focus) { focus=selected=false; dirty=true; } }
    void insert(String value) {
        if (!focus || value.isEmpty()) return;
        int max=page==Page.CHAT?320:page==Page.STATUS?48:20;
        if (selected) { draft=""; caret=0; selected=false; }
        StringBuilder text=new StringBuilder();
        value.codePoints().filter(c->!Character.isISOControl(c) && Character.getType(c)!=Character.FORMAT)
                .limit(Math.max(0,max-draft.codePointCount(0,draft.length()))).forEach(text::appendCodePoint);
        draft=draft.substring(0,caret)+text+draft.substring(caret);
        caret+=text.length();
        dirty=true;
    }
    void key(KeyEvent key,Minecraft mc) {
        dirty=true;
        if (key.isConfirmation()) { click("submit",mc); return; }
        if (key.isPaste()) { insert(mc.keyboardHandler.getClipboard()); return; }
        if (key.isSelectAll()) { selected=true; return; }
        if (key.isCopy() || key.isCut()) {
            if (selected) {
                mc.keyboardHandler.setClipboard(draft);
                if (key.isCut()) { draft=""; caret=0; selected=false; }
            }
            return;
        }
        switch (key.key()) {
            case InputConstants.KEY_ESCAPE -> blur();
            case InputConstants.KEY_HOME -> caret=0;
            case InputConstants.KEY_END -> caret=draft.length();
            case InputConstants.KEY_LEFT -> caret=selected?0:caret>0?draft.offsetByCodePoints(caret,-1):0;
            case InputConstants.KEY_RIGHT -> caret=selected?draft.length():caret<draft.length()?draft.offsetByCodePoints(caret,1):caret;
            case InputConstants.KEY_BACKSPACE,InputConstants.KEY_DELETE -> {
                if (selected) { draft=""; caret=0; }
                else if (key.key()==InputConstants.KEY_BACKSPACE && caret>0) {
                    int prev=draft.offsetByCodePoints(caret,-1);
                    draft=draft.substring(0,prev)+draft.substring(caret);
                    caret=prev;
                } else if (key.key()==InputConstants.KEY_DELETE && caret<draft.length())
                    draft=draft.substring(0,caret)+draft.substring(draft.offsetByCodePoints(caret,1));
            }
            default -> { return; }
        }
        selected=false;
    }
    void wheel(double x,double delta,int limit) {
        if (x<RIGHT) offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,count()-ROWS));
        else if (page==Page.CHAT) scroll=Math.clamp(scroll+(int)(delta*110),0,limit);
        dirty=true;
    }
    void click(String cmd,Minecraft mc) {
        if (cmd==null) { blur(); return; }
        if (cmd.equals("cancel")) { clear(); return; }
        if (cmd.equals("browser")) { browser(); return; }
        if (cmd.equals("copy")) { mc.keyboardHandler.setClipboard(code); return; }
        if (queued!=null || job!=null && !background()) return;
        dirty=true;
        error="";
        if (cmd.equals("input")) { focus=true; caret=draft.length(); return; }
        if (cmd.startsWith("tab:")) {
            tab=cmd.substring(4);
            offset=0;
            peer="";
            show(Page.WELCOME,"");
        } else if (cmd.startsWith("peer:")) {
            var c=find(cmd.substring(5));
            if (c==null) return;
            if (!tab.equals(c.kind())) { tab=c.kind(); offset=0; }
            peer=c.name();
            show(c.kind().equals("friends")?Page.CHAT:Page.PROFILE,"");
        } else if (cmd.startsWith("status:")) status=cmd.substring(7);
        else switch(cmd) {
            case "google" -> google();
            case "microsoft" -> { show(Page.MICROSOFT,""); post(Map.of("op","microsoft")); }
            case "logout" -> {
                String last=session;
                clear();
                if (last!=null) Workers.POOL.execute(()->{
                    try { FriendsApi.post(last,Map.of("op","logout")); } catch (Exception ignored) {}
                });
            }
            case "back" -> {
                status=data.status();
                peer="";
                show(Page.WELCOME,"");
            }
            case "add" -> { peer=""; show(Page.ADD,""); }
            case "edit" -> { peer=""; show(Page.STATUS,data.note()); }
            case "older" -> {
                if (!data.messages().isEmpty()) { pages.push(data.messages().getFirst().id()); next=0; scroll=0; }
            }
            case "newer" -> { if (!pages.isEmpty()) { pages.pop(); next=0; scroll=0; } }
            case "remove","block","accept","unblock" -> {
                if ((cmd.equals("block") || cmd.equals("remove") && page==Page.CHAT) && !cmd.equals(confirm)) {
                    confirm=cmd;
                    return;
                }
                confirm="";
                post(Map.of("op",cmd,"peer",peer));
            }
            case "submit" -> {
                if (draft.isBlank() && page!=Page.STATUS) return;
                switch (page) {
                    case REGISTER -> post(Map.of("op","register","name",draft.strip()));
                    case ADD -> post(Map.of("op","invite","peer",draft.strip()));
                    case STATUS -> post(Map.of("op","status","status",status,"note",draft.strip()));
                    case CHAT -> {
                        if (!draft.equals(sending)) { sending=draft; nonce=UUID.randomUUID().toString(); }
                        post(Map.of("op","send","peer",peer,"text",sending,"nonce",nonce));
                    }
                    default -> {}
                }
            }
            default -> {}
        }
    }
}
