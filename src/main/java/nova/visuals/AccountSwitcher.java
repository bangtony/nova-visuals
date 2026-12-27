package nova.visuals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;

/** Offline names inside the game. The session of the launcher stays as it is, Patches.currentUser hands out the other one. */
final class AccountSwitcher extends Panel {
    private static final int MOST=16;
    private static final Pattern VALID=Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final String[] PREFIX={"Nova","Frost","Dusk","Aero","Drift","Echo","Lumen","Void"};
    private static final List<RowList.Tool> REMOVE=List.of(new RowList.Tool(MenuIcon.TRASH));

    { list=new RowList(1,6); }
    private final Text nickname=add(new Text("nickname","Nickname",MenuIcon.PENCIL,"","3-16 chars (A-Z, 0-9, _)",16));
    { add(new Action("Add account",MenuIcon.ADD_FRIEND,MenuIcon.CHECK,()->"Add & switch",this::addFromField)); }

    private final ArrayList<String> names=new ArrayList<>();
    /** The rows as the window shows them. The first one is the session of the launcher. */
    private List<String> shown=List.of();

    private static volatile User originalUser,activeUser;
    private static volatile String activeName="";

    AccountSwitcher() {
        super("account_switcher","Account Switcher",MenuIcon.ACCOUNTS,
                "Switch between local offline nicknames in-game without restarting.",
                "account switcher alt login nick username profile session аккаунт свитчер ник профиль вход логин");
    }

    /** Every call of Minecraft.getUser() ends here. */
    static User resolve(User own) {
        if (originalUser==null && own!=null) originalUser=own;
        // Only set while the switcher is on, so a call this early does not load every panel.
        var other=activeUser;
        return other!=null?other:own;
    }
    private static String original() { return originalUser!=null?originalUser.getName():Minecraft.getInstance().getUser().getName(); }
    static String currentName() {
        var other=activeUser;
        return other!=null?other.getName():original();
    }
    private static User offline(String name) { return new User(name,UUIDUtil.createOfflinePlayerUUID(name),"",Optional.empty(),Optional.empty()); }
    private static boolean valid(String name) { return name!=null && VALID.matcher(name).matches(); }

    private boolean known(String name) {
        for (var one:names) if (one.equalsIgnoreCase(name)) return true;
        return false;
    }

    private void use(String name) {
        if (ServerPolicy.refuses(widget)) return;
        if (name.equalsIgnoreCase(original())) { restore(); return; }
        if (!valid(name)) { Helper.tell(title,"Use 3-16 characters: A-Z, 0-9, _"); return; }
        if (!known(name)) {
            if (names.size()>=MOST) { Helper.tell(title,"Remove an account first"); return; }
            names.add(name);
        }
        enabled=true;
        activeName=name;
        activeUser=offline(name);
        report(name,"Offline");
    }
    private void restore() {
        activeName="";
        activeUser=null;
        report(original(),"Original");
    }
    private void report(String name,String kind) {
        HudSettings.save();
        // A server only learns a name when somebody joins it.
        NotificationsHud.done(icon,title,Minecraft.getInstance().level==null?Lang.with("Active: {0}",name):Lang.with("{0} after you join again",name),Lang.of(kind),true);
    }
    private void addFromField() {
        String name=nickname.value.trim();
        use(name);
        if (known(name)) nickname.value="";
    }
    private void random() {
        var chance=ThreadLocalRandom.current();
        use(PREFIX[chance.nextInt(PREFIX.length)]+"_"+chance.nextInt(100,10_000));
    }

    @Override void switched() { activeUser=enabled && valid(activeName)?offline(activeName):null; }
    @Override void loaded(Properties p) {
        names.clear();
        for (var part:p.getProperty(id+".list","").split(",")) {
            String name=part.trim();
            if (valid(name) && !known(name) && names.size()<MOST) names.add(name);
        }
        activeName=p.getProperty(id+".active","").trim();
        switched();
    }
    @Override void saved(Properties p) {
        p.setProperty(id+".list",String.join(",",names));
        p.setProperty(id+".active",activeName);
    }
    @Override void restored() {
        names.clear();
        activeName="";
        activeUser=null;
    }

    @Override RowList.View view() {
        String own=original(),now=currentName();
        var all=new ArrayList<String>(names.size()+1);
        all.add(own);
        for (var name:names) if (!name.equalsIgnoreCase(own)) all.add(name);
        shown=all;
        var rows=new ArrayList<RowList.Row>(all.size());
        for (int i=0;i<all.size();i++) {
            boolean active=all.get(i).equalsIgnoreCase(now);
            rows.add(new RowList.Row(i==0?MenuIcon.KEY:MenuIcon.PERSON,0,all.get(i),Lang.of(i==0?"Original session":"Offline profile"),
                    active?Lang.of("Active"):null,null,active,false,i==0?List.of():REMOVE));
        }
        return new RowList.View(Lang.count(all.size(),"{0} account","{0} accounts"),MenuIcon.DICE,Lang.of("Random nick"),false,rows,icon,"","");
    }
    @Override void picked(int row,int tool) {
        if (row<0) { random(); return; }
        if (row>=shown.size()) return;
        String name=shown.get(row);
        if (tool==0) { use(name); return; }
        names.removeIf(name::equalsIgnoreCase);
        if (name.equalsIgnoreCase(activeName)) restore();
        else HudSettings.save();
    }
}
