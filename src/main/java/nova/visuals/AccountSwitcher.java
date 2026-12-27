package nova.visuals;

import java.util.ArrayList;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.UUIDUtil;

/**
 * In-game local/offline account switcher in Nova Visuals' native style.
 * Keeps the original launch session untouched and swaps Minecraft.getUser() via @Patch.
 */
final class AccountSwitcher extends Panel {
    private static final int MAX_ACCOUNTS = 16, MAX_STAGE_ROWS = 4;
    private static final int CARD_X = 44, CARD_W = 672, CARD_H = 38, CARD_GAP = 5, LIST_TOP = Menu.STAGE_Y + 34;
    private static final int PILL_W = 86;
    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private static final String[] PREFIX = {"Nova", "Frost", "Dusk", "Aero", "Drift", "Echo", "Lumen", "Void"};

    private final Text nickname = add(new Text("nickname", "Nickname", MenuIcon.PERSON, "", "3-16 chars (A-Z, 0-9, _)", 16));
    private final Action addSwitch = add(new Action("Add account", MenuIcon.ADD_FRIEND, MenuIcon.CHECK, () -> "Add & switch", this::addFromField));
    private final Action randomNick = add(new Action("Random account", MenuIcon.DICE, MenuIcon.SPARKLES, () -> "Random nick", this::switchRandom));
    private final Action removeActive = add(new Action("Remove active", MenuIcon.TRASH, MenuIcon.CROSS, () -> "Remove", this::removeCurrent));
    private final Action restoreOrig = add(new Action("Original session", MenuIcon.RESET, MenuIcon.BACK, () -> "Restore", this::restoreOriginal));

    private final ArrayList<String> saved = new ArrayList<>();
    private final Quads pen = new Quads();
    private final ArrayList<IconLayer.Icon> iconsBuf = new ArrayList<>(MAX_STAGE_ROWS + 1);

    private static volatile User originalUser;
    private static volatile User activeUser;
    private static volatile String activeName = "";

    AccountSwitcher() {
        super("account_switcher", "Account Switcher", MenuIcon.PERSON,
                "Switch between local offline nicknames in-game without restarting.",
                "account switcher alt login nick username profile session аккаунт свитчер ник профиль вход логин");
    }

    /** Called by Patches.currentUser on Minecraft.getUser() return. Zero cost when off. */
    static User resolve(User own) {
        if (originalUser == null && own != null) originalUser = own;
        if (!Panels.ACCOUNT_SWITCHER.effective()) return own;
        User cur = activeUser;
        return cur != null ? cur : own;
    }

    static String currentName() {
        User orig = originalUser;
        User cur = activeUser;
        if (Panels.ACCOUNT_SWITCHER.effective() && cur != null) return cur.getName();
        if (orig != null) return orig.getName();
        return Minecraft.getInstance().getUser().getName();
    }

    private static User offlineUser(String name) {
        return new User(name, UUIDUtil.createOfflinePlayerUUID(name), "", Optional.empty(), Optional.empty());
    }

    private static boolean valid(String name) {
        return name != null && VALID_NAME.matcher(name).matches();
    }

    private void switchTo(String name) {
        String origName = originalUser != null ? originalUser.getName() : "";
        if (!origName.isEmpty() && name.equalsIgnoreCase(origName)) {
            restoreOriginal();
            return;
        }
        if (!valid(name)) {
            Helper.tell("Account Switcher", "Use 3-16 characters: A-Z, 0-9, _");
            return;
        }
        if (!containsIgnoreCase(name) && saved.size() < MAX_ACCOUNTS) {
            saved.add(name);
        }
        activeName = name;
        activeUser = offlineUser(name);
        HudSettings.save();
        NotificationsHud.done(MenuIcon.PERSON, "Account Switcher", Lang.with("Active: {0}", name), "Offline", true);
    }

    private void restoreOriginal() {
        activeName = "";
        activeUser = null;
        HudSettings.save();
        String origName = originalUser != null ? originalUser.getName() : "";
        if (!origName.isEmpty()) {
            NotificationsHud.done(MenuIcon.PERSON, "Account Switcher", Lang.with("Active: {0}", origName), "Original", true);
        }
    }

    private void addFromField() {
        String name = nickname.value.trim();
        if (!valid(name)) {
            Helper.tell("Account Switcher", "Use 3-16 characters: A-Z, 0-9, _");
            return;
        }
        if (!enabled) enabled = true;
        switchTo(name);
        nickname.value = "";
    }

    private void switchRandom() {
        if (!enabled) enabled = true;
        String p = PREFIX[ThreadLocalRandom.current().nextInt(PREFIX.length)];
        int num = ThreadLocalRandom.current().nextInt(100, 9999);
        switchTo(p + "_" + num);
    }

    private void removeCurrent() {
        if (activeName.isEmpty()) {
            Helper.tell("Account Switcher", "Original session cannot be removed");
            return;
        }
        saved.removeIf(s -> s.equalsIgnoreCase(activeName));
        restoreOriginal();
    }

    private boolean containsIgnoreCase(String name) {
        for (int i = 0; i < saved.size(); i++) {
            if (saved.get(i).equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    @Override void switched() {
        if (!enabled) {
            activeUser = null;
        } else if (!activeName.isEmpty() && valid(activeName)) {
            activeUser = offlineUser(activeName);
        }
    }

    @Override void loaded(Properties p) {
        saved.clear();
        String list = p.getProperty(id + ".list", "");
        if (!list.isBlank()) {
            for (String part : list.split(",")) {
                String n = part.trim();
                if (valid(n) && !containsIgnoreCase(n) && saved.size() < MAX_ACCOUNTS) saved.add(n);
            }
        }
        String last = p.getProperty(id + ".active", "").trim();
        if (enabled && valid(last)) {
            activeName = last;
            activeUser = offlineUser(last);
        } else {
            activeName = last;
            activeUser = null;
        }
    }

    @Override void saved(Properties p) {
        p.setProperty(id + ".list", String.join(",", saved));
        p.setProperty(id + ".active", activeName == null ? "" : activeName);
    }

    @Override void restored() {
        saved.clear();
        activeName = "";
        activeUser = null;
    }

    // ---- Stage rows: row 0 is always original session, then saved offline profiles ----
    private ArrayList<String> rows() {
        var list = new ArrayList<String>(saved.size() + 1);
        String orig = originalUser != null ? originalUser.getName() : "";
        if (!orig.isEmpty()) list.add(orig);
        for (int i = 0; i < saved.size(); i++) {
            String s = saved.get(i);
            if (!s.equalsIgnoreCase(orig)) list.add(s);
        }
        return list;
    }

    @Override int stageHit(double x, double y) {
        var list = rows();
        int shown = Math.min(MAX_STAGE_ROWS, list.size());
        for (int i = 0; i < shown; i++) {
            int ry = LIST_TOP + i * (CARD_H + CARD_GAP);
            if (x >= CARD_X && x <= CARD_X + CARD_W && y >= ry && y <= ry + CARD_H) return i;
        }
        return -1;
    }

    @Override void stageClick(int at) {
        var list = rows();
        if (at >= 0 && at < list.size()) {
            if (!enabled) enabled = true;
            switchTo(list.get(at));
        }
    }

    @Override void preview(GuiGraphicsExtractor g, double opacity, Appearance style) {
        if (!HudText.ready() || opacity <= 0.01) return;
        boolean light = style.light();
        int ink = HudPaint.ink(light);
        int dim = HudPaint.dim(light);
        int accent = HudTag.accent(style);
        int tile = light ? 0xeceef6 : 0x222226;
        int iconBg = light ? 0xe2e6ef : 0x1a1a1d;

        pen.clear();
        iconsBuf.clear();

        String orig = originalUser != null ? originalUser.getName() : "";
        String cur = currentName();
        HudText.put(pen, Lang.of("Active account"), CARD_X + 2, Menu.STAGE_Y + 17, 13.5f, Quads.fade(dim, 0.95));
        float curW = HudText.width(cur, 13.0f);
        HudText.put(pen, cur, CARD_X + CARD_W - curW - 2, Menu.STAGE_Y + 17, 13.0f, Quads.fade(accent, 0.98));

        var list = rows();
        int shown = Math.min(MAX_STAGE_ROWS, list.size());
        if (shown == 0) {
            String empty = Lang.of("No saved accounts");
            HudText.put(pen, empty, CARD_X + (CARD_W - HudText.width(empty, 15)) * 0.5f, LIST_TOP + 68, 15, Quads.fade(dim, 0.9));
        } else {
            for (int i = 0; i < shown; i++) {
                String name = list.get(i);
                boolean isOrig = !orig.isEmpty() && name.equalsIgnoreCase(orig);
                boolean isActive = name.equalsIgnoreCase(cur);
                float ry = LIST_TOP + i * (CARD_H + CARD_GAP);
                float cy = ry + CARD_H * 0.5f;

                HudText.bar(pen, CARD_X + 14, CARD_X + CARD_W - 14, cy, CARD_H, Quads.fade(tile, 0.94));
                HudText.bar(pen, CARD_X + 20, CARD_X + 22, cy, 26, Quads.fade(iconBg, 0.95));
                iconsBuf.add(HudText.icon(isOrig ? MenuIcon.KEY : MenuIcon.PERSON, CARD_X + 21, cy, 16, isActive ? accent : dim));

                HudText.put(pen, name, CARD_X + 46, ry + 13.0f, 14.0f, Quads.fade(ink, 0.98));
                HudText.put(pen, Lang.of(isOrig ? "Original session" : "Offline profile"), CARD_X + 46, ry + 26.5f, 11.5f, Quads.fade(dim, 0.92));

                float px = CARD_X + CARD_W - PILL_W - 12;
                String pill = Lang.of(isActive ? "Active" : "Use");
                HudText.bar(pen, px + 11, px + PILL_W - 11, cy, 22, Quads.fade(isActive ? accent : iconBg, isActive ? 0.22 : 0.95));
                float pw = HudText.width(pill, 12.0f);
                HudText.put(pen, pill, px + (PILL_W - pw) * 0.5f, cy, 12.0f, Quads.fade(isActive ? accent : dim, 1.0));
            }
        }

        HudText.draw(g, pen.shape(), 32, Menu.STAGE_Y, MiniWorld.W, STAGE_H, opacity);
        if (!iconsBuf.isEmpty()) {
            HudText.icons(g, iconsBuf.toArray(new IconLayer.Icon[0]), 32, Menu.STAGE_Y, MiniWorld.W, STAGE_H, opacity);
        }
    }
}
