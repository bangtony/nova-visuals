package nova.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * FunTime events tracker and world waypoints, designed in Nova Visuals' native style.
 * Locally parses /events delay and server chat announcements (no external API).
 */
final class FtEvents extends Panel {
    // ---- Event types matching FunTime event_* identifiers ----
    enum Kind {
        DEATH_CHEST("event_deathchest", "Death Chest", MenuIcon.CHEST, "сундук смерти", "death chest", "deathchest"),
        VOLCANO("event_volcano", "Volcano", MenuIcon.VOLCANO, "вулкан", "volcano"),
        METEOR("event_meteor", "Meteor Shower", MenuIcon.COMET, "метеорит", "meteor"),
        BEACON("event_beacon", "Killer Beacon", MenuIcon.BEACON, "маяк-убийца", "маяк убийца", "killer beacon"),
        MYST_BEACON("event_myst_beacon", "Mysterious Beacon", MenuIcon.STAR, "загадочный маяк", "mysterious beacon", "myst beacon"),
        MYSTIC("event_mystic", "Mystic Chest", MenuIcon.GEM, "мистический сундук", "мистик", "mystic chest", "mystic"),
        AIRDROP("event_airdrop", "Airdrop", MenuIcon.AIRDROP, "аирдроп", "airdrop", "air drop"),
        ALTAR_UNDEAD("event_altarundead", "Undead Altar", MenuIcon.SKULL, "алтарь нежити", "undead altar", "altarundead"),
        ALTAR("event_altar", "Altar", MenuIcon.ALTAR, "алтарь", "altar"),
        GEYSER("event_geyser", "Geyser", MenuIcon.GEYSER, "гейзер", "geyser"),
        HELL_MASSACRE("event_hellm", "Hell Massacre", MenuIcon.SWORDS, "адская резня", "hell massacre", "hellm");

        final String id, title;
        final MenuIcon icon;
        final String[] keys;
        Kind(String id, String title, MenuIcon icon, String... keys) {
            this.id = id;
            this.title = title;
            this.icon = icon;
            this.keys = keys;
        }
        static Kind detect(String lower) {
            for (var k : values()) {
                for (var key : k.keys) {
                    if (lower.contains(key)) return k;
                }
            }
            return null;
        }
    }

    enum Stage {
        SOON("Soon"), ACTIVE("Active"), LOOT("Loot open");
        final String label;
        Stage(String label) { this.label = label; }
    }

    enum Rarity {
        UNKNOWN("Unknown", 0), COMMON("Common", 1), RICH("Rich", 2),
        EPIC("Epic", 3), MYTHIC("Mythic", 4), LEGENDARY("Legendary", 5);
        final String label;
        final int rank;
        Rarity(String label, int rank) { this.label = label; this.rank = rank; }
    }

    private static final class Entry {
        final Kind kind;
        int anarchy; // 0 if unknown
        Stage stage;
        Rarity rarity;
        long targetMs; // epoch millis when timer reaches 0 (or start time)
        long updatedMs;
        boolean hasCoords;
        double x, y, z;
        int count = 1; // merged duplicates on same anarchy
        boolean notifiedStart, notifiedLoot;
        final HudTag tag = new HudTag();
        String cachedLabel = "", cachedMeta = "";
        int cachedSec = -1, cachedMeters = -1;

        Entry(Kind kind, int anarchy, Stage stage, Rarity rarity, long targetMs) {
            this.kind = kind;
            this.anarchy = anarchy;
            this.stage = stage;
            this.rarity = rarity;
            this.targetMs = targetMs;
            this.updatedMs = System.currentTimeMillis();
        }
    }

    // ---- Panel controls ----
    private static final int OPT_START = 0, OPT_LOOT = 1, OPT_WAYPOINTS = 2, OPT_GROUP = 3;
    private static final int SORT_TIMER = 0, SORT_ANARCHY = 1;
    private static final int SERIES_ALL = 0; // 1=100, 2=200, 3=300, 4=400, 5=500+
    private static final int STAGE_ALL = 0;  // 1=Soon, 2=Active, 3=Loot open
    private static final int RARITY_ALL = 0; // 1=Rich+, 2=Epic+, 3=Legendary
    private static final int MAX_LIVE = 48;

    { list = new RowList(3, 4); }
    private final Text search = add(new Text("search", "Search", MenuIcon.SEARCH, "", "Event or anarchy", 28));
    private final Options options = add(new Options("options",
            names("Notify start", "Notify loot", "Waypoints", "Group same"),
            icons(MenuIcon.BELL, MenuIcon.GEM, MenuIcon.WAYPOINT, MenuIcon.COPY),
            true, true, true, true));
    private final Choice sort = add(new Choice("sort",
            names("Nearest timer", "Anarchy number"),
            icons(MenuIcon.CLOCK, MenuIcon.SLIDERS), SORT_TIMER));
    private final Choice series = add(new Choice("series",
            names("All", "100", "200", "300", "400", "500+"), null, SERIES_ALL));
    private final Choice stageFilter = add(new Choice("stage",
            names("All", "Soon", "Active", "Loot open"),
            icons(MenuIcon.FILTER, MenuIcon.HOURGLASS, MenuIcon.PULSE, MenuIcon.OPEN), STAGE_ALL));
    private final Choice rarityFilter = add(new Choice("rarity",
            names("All", "Rich+", "Epic+", "Legendary"),
            icons(MenuIcon.FILTER, MenuIcon.COIN, MenuIcon.GEM, MenuIcon.STAR), RARITY_ALL));
    private final Slider notifyBefore = add(Helper.time("notify_before", "Notify before", 5, 180, 30, 5));
    private final Slider wpSize = add(only(() -> options.on(OPT_WAYPOINTS), new Slider("wp_size", "Waypoint size", "%", 60, 180, 100, 5)));
    private final Action scan = add(new Action("Scan server", MenuIcon.SEARCH, MenuIcon.SEND, () -> "Run /events delay", this::requestScan));

    // ---- State ----
    private static final Pattern P_ANARCHY = Pattern.compile("(?<![\\p{L}\\d])(?:/?an|анархи[яийюе]|ан)[-№#\\s]*(\\d{2,4})(?!\\d)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_HMS = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})");
    private static final Pattern P_MS = Pattern.compile("(\\d{1,3}):(\\d{2})");
    private static final Pattern P_MIN_SEC = Pattern.compile("(?<!\\d)(?:(\\d{1,3})\\s*(?:мин(?:ут[аыу]?)?|м|min(?:utes?)?|m)\\.?\\s*)?(\\d{1,3})\\s*(?:сек(?:унд[аыу]?)?|с|sec(?:onds?)?|s)(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_MIN_ONLY = Pattern.compile("(?<!\\d)(\\d{1,3})\\s*(?:мин(?:ут[аыу]?)?|м|min(?:utes?)?|m)(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_COORDS = Pattern.compile("(-?\\d{1,6})\\s*[,;\\s]+(-?\\d{1,3})\\s*[,;\\s]+(-?\\d{1,6})");

    private final ArrayList<Entry> live = new ArrayList<>();
    private final ArrayList<Entry> sample = new ArrayList<>();
    private final ArrayList<Entry> view = new ArrayList<>();
    private final HudSpace.Spot spot = new HudSpace.Spot();
    private int currentAnarchy;
    private Object lastLevel;
    private long lastScanMs;
    private int typeFilter = -1; // -1 = all, else Kind.ordinal()

    FtEvents() {
        super("ft_events", "FT Events", MenuIcon.EVENTS,
                "Track FunTime events from /events delay with filters, notifications and waypoints.",
                "funtime events ftevents event airdrop volcano meteor beacon mystic deathchest altar geyser hellm ивенты фантайм анархия сундук смерти вулкан метеорит маяк мистик аирдроп алтарь гейзер адская резня");
        buildSample();
    }

    private void buildSample() {
        long now = System.currentTimeMillis();
        sample.clear();
        sample.add(new Entry(Kind.DEATH_CHEST, 104, Stage.SOON, Rarity.RICH, now + 65_000L));
        sample.add(new Entry(Kind.DEATH_CHEST, 104, Stage.SOON, Rarity.RICH, now + 95_000L));
        sample.add(new Entry(Kind.VOLCANO, 201, Stage.SOON, Rarity.LEGENDARY, now + 142_000L));
        sample.add(new Entry(Kind.METEOR, 212, Stage.ACTIVE, Rarity.EPIC, now + 215_000L));
        sample.add(new Entry(Kind.MYSTIC, 305, Stage.LOOT, Rarity.MYTHIC, now + 48_000L));
        sample.add(new Entry(Kind.AIRDROP, 408, Stage.SOON, Rarity.LEGENDARY, now + 310_000L));
        sample.add(new Entry(Kind.BEACON, 107, Stage.ACTIVE, Rarity.RICH, now + 188_000L));
    }

    boolean hasWaypoints() {
        if (!options.on(OPT_WAYPOINTS) || live.isEmpty()) return false;
        for (int i = 0; i < live.size(); i++) if (live.get(i).hasCoords) return true;
        return false;
    }

    private void requestScan() {
        long now = System.currentTimeMillis();
        if (now - lastScanMs < 1500L) return;
        if (Helper.send("/events delay")) {
            lastScanMs = now;
        } else {
            Helper.tell("FT Events", "Join a server to scan /events delay");
        }
    }

    @Override void switched() {
        if (!enabled) closed();
    }

    @Override void closed() {
        live.clear();
        view.clear();
        currentAnarchy = 0;
        lastLevel = null;
        lastScanMs = 0;
    }

    @Override void tick(Minecraft game) {
        var player = Helper.player(game);
        if (player == null) {
            lastLevel = null;
            return;
        }
        long now = System.currentTimeMillis();
        // Auto-send /events delay once when entering a new world/anarchy if waypoints are on
        if (game.level != lastLevel) {
            lastLevel = game.level;
            if (!ServerPolicy.limited(widget) && options.on(OPT_WAYPOINTS) && now - lastScanMs > 5_000L && funTime(game)) {
                lastScanMs = now;
                Helper.send("/events delay");
            }
        }
        // Expire old events and fire start / loot notifications
        int warnMs = notifyBefore.value * 1000;
        for (int i = live.size() - 1; i >= 0; i--) {
            var e = live.get(i);
            long left = e.targetMs - now;
            if (left < -180_000L || now - e.updatedMs > 900_000L) {
                live.remove(i);
                continue;
            }
            if (e.stage == Stage.SOON && left <= 0) e.stage = Stage.ACTIVE;
            if (options.on(OPT_START) && !e.notifiedStart && e.stage == Stage.SOON && left > 0 && left <= warnMs) {
                e.notifiedStart = true;
                String sub = where(e) + rarity(e);
                NotificationsHud.done(e.kind.icon, e.kind.title, sub, Helper.time(Math.max(0, (int)(left / 1000L))), true);
            }
            if (options.on(OPT_LOOT) && !e.notifiedLoot && e.stage == Stage.LOOT) {
                e.notifiedLoot = true;
                String sub = where(e) + " · " + Lang.of("Loot open");
                NotificationsHud.done(e.kind.icon, e.kind.title, sub, e.anarchy > 0 ? "/an" + e.anarchy : "!", true);
            }
        }
    }

    private static String where(Entry e) { return e.anarchy > 0 ? Lang.with("Anarchy {0}", e.anarchy) : Lang.of("Current server"); }
    private static String rarity(Entry e) { return e.rarity == Rarity.UNKNOWN ? "" : " · " + Lang.of(e.rarity.label); }

    /** Other servers do not know the command and would answer it in the chat. */
    private static boolean funTime(Minecraft game) {
        var server = game.getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("funtime");
    }

    // ---- Chat parsing for /events delay and server announcements ----
    @Override void message(Component text) {
        String raw = text.getString();
        if (raw == null || raw.isEmpty()) return;
        String clean = stripFormatting(raw).trim();
        if (clean.isEmpty()) return;
        String lower = clean.toLowerCase(Locale.ROOT);

        // Remember current anarchy if mentioned in welcome/scoreboard line
        Matcher mAn = P_ANARCHY.matcher(lower);
        int anarchy = 0;
        if (mAn.find()) {
            try {
                anarchy = Integer.parseInt(mAn.group(1));
                if (lower.contains("подключ") || lower.contains("зашли") || lower.contains("joined") || lower.contains("connected")) {
                    currentAnarchy = anarchy;
                }
            } catch (NumberFormatException ignored) {}
        }

        Kind kind = Kind.detect(lower);
        if (kind == null) return;

        if (anarchy == 0) anarchy = currentAnarchy;
        long delayMs = parseDelayMs(lower);
        Stage stage = parseStage(lower, delayMs);
        Rarity rarity = parseRarity(lower);
        double[] coords = parseCoords(clean);
        // Players also talk about altars and volcanoes. An event has a time, a place or a state.
        if (delayMs < 0 && coords == null && stage == Stage.SOON) return;
        long now = System.currentTimeMillis();
        long targetMs = delayMs >= 0 ? now + delayMs : now + 60_000L;

        // Update matching entry if recent, otherwise add new
        Entry match = null;
        for (int i = 0; i < live.size(); i++) {
            var e = live.get(i);
            if (e.kind == kind && e.anarchy == anarchy && (delayMs < 0 || Math.abs(e.targetMs - targetMs) < 15_000L)) {
                match = e;
                break;
            }
        }
        if (match == null) {
            if (live.size() >= MAX_LIVE) live.remove(0);
            match = new Entry(kind, anarchy, stage, rarity, targetMs);
            live.add(match);
        } else {
            match.stage = stage;
            if (rarity != Rarity.UNKNOWN) match.rarity = rarity;
            if (delayMs >= 0) match.targetMs = targetMs;
            match.updatedMs = now;
        }
        if (coords != null) {
            match.hasCoords = true;
            match.x = coords[0];
            match.y = coords[1];
            match.z = coords[2];
        }
        if (stage == Stage.ACTIVE && options.on(OPT_START) && !match.notifiedStart) {
            match.notifiedStart = true;
            NotificationsHud.done(kind.icon, kind.title,
                    where(match) + rarity(match),
                    anarchy > 0 ? "/an" + anarchy : "!", true);
        }
        if (stage == Stage.LOOT && options.on(OPT_LOOT) && !match.notifiedLoot) {
            match.notifiedLoot = true;
            NotificationsHud.done(kind.icon, kind.title,
                    where(match) + " · " + Lang.of("Loot open"),
                    anarchy > 0 ? "/an" + anarchy : "!", true);
        }
    }

    private static String stripFormatting(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) { i++; continue; }
            sb.append(c);
        }
        return sb.toString();
    }

    private static long parseDelayMs(String lower) {
        Matcher m = P_HMS.matcher(lower);
        if (m.find()) {
            long h = Long.parseLong(m.group(1));
            long min = Long.parseLong(m.group(2));
            long sec = Long.parseLong(m.group(3));
            return (h * 3600L + min * 60L + sec) * 1000L;
        }
        m = P_MS.matcher(lower);
        if (m.find()) {
            long min = Long.parseLong(m.group(1));
            long sec = Long.parseLong(m.group(2));
            return (min * 60L + sec) * 1000L;
        }
        m = P_MIN_SEC.matcher(lower);
        if (m.find()) {
            long min = m.group(1) != null ? Long.parseLong(m.group(1)) : 0L;
            long sec = Long.parseLong(m.group(2));
            return (min * 60L + sec) * 1000L;
        }
        m = P_MIN_ONLY.matcher(lower);
        if (m.find()) {
            return Long.parseLong(m.group(1)) * 60_000L;
        }
        return -1L;
    }

    private static Stage parseStage(String lower, long delayMs) {
        if (lower.contains("открыт") || lower.contains("лут") || lower.contains("loot open") || lower.contains("opened")) return Stage.LOOT;
        if (lower.contains("начался") || lower.contains("идёт") || lower.contains("идет") || lower.contains("активен") || lower.contains("started") || lower.contains("active") || delayMs == 0L) return Stage.ACTIVE;
        return Stage.SOON;
    }

    private static Rarity parseRarity(String lower) {
        if (lower.contains("легенд") || lower.contains("legend")) return Rarity.LEGENDARY;
        if (lower.contains("мифич") || lower.contains("mythic")) return Rarity.MYTHIC;
        if (lower.contains("элит") || lower.contains("epic") || lower.contains("elite")) return Rarity.EPIC;
        if (lower.contains("богат") || lower.contains("rich")) return Rarity.RICH;
        if (lower.contains("обыч") || lower.contains("common")) return Rarity.COMMON;
        return Rarity.UNKNOWN;
    }

    private static double[] parseCoords(String clean) {
        Matcher m = P_COORDS.matcher(clean);
        while (m.find()) {
            try {
                int x = Integer.parseInt(m.group(1));
                int y = Integer.parseInt(m.group(2));
                int z = Integer.parseInt(m.group(3));
                if (y >= -64 && y <= 320 && (Math.abs(x) > 5 || Math.abs(z) > 5)) {
                    return new double[]{x + 0.5, y + 1.5, z + 0.5};
                }
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    // ---- Filtering, grouping & sorting ----
    private void refreshView() {
        view.clear();
        List<Entry> source = preview() ? sample : live;
        long now = System.currentTimeMillis();
        if (source == sample && !sample.isEmpty() && sample.get(0).targetMs < now - 30_000L) {
            buildSample();
        }
        String query = search.value.trim().toLowerCase(Locale.ROOT);
        int seriesIdx = series.value;
        int stageIdx = stageFilter.value;
        int rarityIdx = rarityFilter.value;
        int minRank = switch (rarityIdx) {
            case 1 -> Rarity.RICH.rank;
            case 2 -> Rarity.EPIC.rank;
            case 3 -> Rarity.LEGENDARY.rank;
            default -> 0;
        };

        for (int i = 0; i < source.size(); i++) {
            var e = source.get(i);
            if (typeFilter >= 0 && e.kind.ordinal() != typeFilter) continue;
            if (seriesIdx > 0 && e.anarchy > 0) {
                int bucket = e.anarchy / 100;
                if (seriesIdx < 5 && bucket != seriesIdx) continue;
                if (seriesIdx == 5 && bucket < 5) continue;
            } else if (seriesIdx > 0) {
                continue;
            }
            if (stageIdx == 1 && e.stage != Stage.SOON) continue;
            if (stageIdx == 2 && e.stage != Stage.ACTIVE) continue;
            if (stageIdx == 3 && e.stage != Stage.LOOT) continue;
            if (minRank > 0 && e.rarity.rank < minRank) continue;
            if (!query.isEmpty()) {
                String title = Lang.of(e.kind.title).toLowerCase(Locale.ROOT);
                String en = e.kind.title.toLowerCase(Locale.ROOT);
                String an = e.anarchy > 0 ? Integer.toString(e.anarchy) : "";
                if (!title.contains(query) && !en.contains(query) && !e.kind.id.contains(query) && !an.contains(query)) {
                    continue;
                }
            }
            if (options.on(OPT_GROUP)) {
                Entry dup = null;
                for (int k = 0; k < view.size(); k++) {
                    var v = view.get(k);
                    if (v.kind == e.kind && v.anarchy == e.anarchy) {
                        dup = v;
                        break;
                    }
                }
                if (dup != null) {
                    dup.count++;
                    if (e.targetMs < dup.targetMs) dup.targetMs = e.targetMs;
                    if (e.rarity.rank > dup.rarity.rank) dup.rarity = e.rarity;
                    continue;
                }
            }
            var copy = new Entry(e.kind, e.anarchy, e.stage, e.rarity, e.targetMs);
            copy.hasCoords = e.hasCoords;
            copy.x = e.x; copy.y = e.y; copy.z = e.z;
            copy.count = 1;
            view.add(copy);
        }
        if (sort.value == SORT_TIMER) {
            view.sort(Comparator.comparingLong(a -> a.targetMs));
        } else {
            view.sort(Comparator.comparingInt(a -> a.anarchy == 0 ? Integer.MAX_VALUE : a.anarchy));
        }
    }

    // ---- The list: a row joins its anarchy, the button above goes through the kinds that are there ----
    /** Examples, until there is something real or a server that could send it. */
    private boolean preview() { return live.isEmpty() && !funTime(Minecraft.getInstance()); }

    @Override RowList.View view() {
        refreshView();
        boolean preview = preview();
        long now = System.currentTimeMillis();
        int accent = HudTag.accent(HudSettings.style());
        var rows = new ArrayList<RowList.Row>(view.size());
        for (var e : view) {
            int sec = (int)((e.targetMs - now + 999) / 1000L);
            boolean loot = e.stage == Stage.LOOT;
            rows.add(new RowList.Row(e.kind.icon, loot ? accent : 0, Lang.of(e.kind.title) + (e.count > 1 ? " \u00d7" + e.count : ""),
                    where(e) + " · " + Lang.of(e.stage.label) + rarity(e), sec > 0 ? Helper.time(sec) : null,
                    e.anarchy > 0 ? "/an" + e.anarchy : null, false, false, List.of()));
        }
        String count = Lang.count(view.size(), "{0} event", "{0} events");
        var kind = typeFilter < 0 ? null : Kind.values()[typeFilter];
        boolean nothing = !preview && live.isEmpty();
        return new RowList.View(preview ? Lang.of("Preview") + " · " + count : count, kind == null ? MenuIcon.FILTER : kind.icon,
                Lang.of(kind == null ? "All types" : kind.title), kind != null, rows, icon,
                Lang.of(nothing ? "No events yet" : "No matching events"), Lang.of(nothing ? "Scan the server to see them" : "Change the filters below"));
    }

    @Override void picked(int row, int tool) {
        if (row < 0) {
            nextType();
            return;
        }
        if (row >= view.size()) return;
        var e = view.get(row);
        if (e.anarchy <= 0) return;
        if (preview()) Helper.tell(title, Lang.with("Preview: /an{0}", e.anarchy));
        else Helper.send("/an" + e.anarchy);
    }
    private void nextType() {
        var source = preview() ? sample : live;
        while (++typeFilter < Kind.values().length) {
            for (var e : source) if (e.kind.ordinal() == typeFilter) return;
        }
        typeFilter = -1;
    }

    // ---- World waypoints via HudSpace + HudTag ----
    @Override void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (!options.on(OPT_WAYPOINTS) || live.isEmpty()) return;
        var game = Minecraft.getInstance();
        if (game.player == null || game.level == null || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || game.gui.screen() instanceof NovaScreen || game.gui.screen() instanceof EnemyEditor) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (!HudSpace.begin(w, h)) return;

        long now = System.currentTimeMillis();
        var style = HudSettings.style();
        int ink = HudPaint.ink(style.light());
        int accent = HudTag.accent(style);
        float unit = EnemyHud.unit(w, h) * wpSize.value / 100f;

        for (int i = 0; i < live.size(); i++) {
            var e = live.get(i);
            // A place on another anarchy is nowhere near this one.
            if (!e.hasCoords || e.anarchy > 0 && currentAnarchy > 0 && e.anarchy != currentAnarchy) continue;
            if (!e.tag.follow(true)) continue;
            if (!HudSpace.at(e.x, e.y, e.z, 1.05f, spot)) continue;
            int sec = Math.max(0, (int)((e.targetMs - now) / 1000L));
            int meters = (int)Math.round(spot.far);
            if (sec != e.cachedSec || meters != e.cachedMeters) {
                e.cachedSec = sec;
                e.cachedMeters = meters;
                e.cachedLabel = Lang.of(e.kind.title);
                e.cachedMeta = Lang.unit(meters + " m") + " · " + Helper.time(sec);
            }
            float s = unit * (float)Math.clamp(16 / Math.max(spot.far, 1), 0.75, 1.15);
            e.tag.draw(g, e.kind.icon, e.cachedLabel, e.cachedMeta, accent, ink, spot.x, spot.y - HudTag.H * s, s, 1, 0);
        }
    }
}
