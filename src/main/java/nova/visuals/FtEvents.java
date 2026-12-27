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
        DEATH_CHEST("event_deathchest", "Death Chest", MenuIcon.INVENTORY, "сундук смерти", "death chest", "deathchest"),
        VOLCANO("event_volcano", "Volcano", MenuIcon.FIRE, "вулкан", "volcano"),
        METEOR("event_meteor", "Meteor Shower", MenuIcon.COMET, "метеорит", "meteor"),
        BEACON("event_beacon", "Killer Beacon", MenuIcon.BEACON, "маяк-убийца", "маяк убийца", "killer beacon"),
        MYST_BEACON("event_myst_beacon", "Mysterious Beacon", MenuIcon.STAR, "загадочный маяк", "mysterious beacon", "myst beacon"),
        MYSTIC("event_mystic", "Mystic Chest", MenuIcon.GEM, "мистический сундук", "мистик", "mystic chest", "mystic"),
        AIRDROP("event_airdrop", "Airdrop", MenuIcon.DROP, "аирдроп", "airdrop", "air drop"),
        ALTAR_UNDEAD("event_altarundead", "Undead Altar", MenuIcon.SPAWNER, "алтарь нежити", "undead altar", "altarundead"),
        ALTAR("event_altar", "Altar", MenuIcon.CONSTELLATIONS, "алтарь", "altar"),
        GEYSER("event_geyser", "Geyser", MenuIcon.BUBBLES, "гейзер", "geyser"),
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
    private static final int MAX_LIVE = 48, MAX_BOARD_ROWS = 4;
    private static final int CARD_X = 44, CARD_W = 672, CARD_H = 38, CARD_GAP = 5, LIST_TOP = Menu.STAGE_Y + 34;
    private static final int JOIN_W = 72;

    private final Text search = add(new Text("search", "Search", MenuIcon.SEARCH, "", "Event or anarchy", 28));
    private final Options options = add(new Options("options",
            names("Notify start", "Notify loot", "Waypoints", "Group same"),
            icons(MenuIcon.BELL, MenuIcon.GEM, MenuIcon.PIN, MenuIcon.COPY),
            true, true, true, true));
    private final Choice sort = add(new Choice("sort",
            names("Nearest timer", "Anarchy number"),
            icons(MenuIcon.CLOCK, MenuIcon.SLIDERS), SORT_TIMER));
    private final Choice series = add(new Choice("series",
            names("All", "100", "200", "300", "400", "500+"),
            icons(MenuIcon.WORLD, MenuIcon.DOT, MenuIcon.DOT, MenuIcon.DOT, MenuIcon.DOT, MenuIcon.DOT), SERIES_ALL));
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
    private static final Pattern P_ANARCHY = Pattern.compile("(?:/?an|анархи[яийю]-?|ан-?)\\s*(\\d{2,4})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_HMS = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})");
    private static final Pattern P_MS = Pattern.compile("(\\d{1,3}):(\\d{2})");
    private static final Pattern P_MIN_SEC = Pattern.compile("(?:(\\d{1,3})\\s*(?:мин|м|m|min)\\.?\\s*)?(\\d{1,3})\\s*(?:сек|с|s|sec)\\.?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_MIN_ONLY = Pattern.compile("(\\d{1,3})\\s*(?:мин|м|m|min)\\.?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern P_COORDS = Pattern.compile("(-?\\d{1,6})\\s*[,;\\s]+(-?\\d{1,3})\\s*[,;\\s]+(-?\\d{1,6})");

    private final ArrayList<Entry> live = new ArrayList<>();
    private final ArrayList<Entry> sample = new ArrayList<>();
    private final ArrayList<Entry> view = new ArrayList<>();
    private final HudSpace.Spot spot = new HudSpace.Spot();
    private final Quads pen = new Quads();
    private final ArrayList<IconLayer.Icon> iconsBuf = new ArrayList<>(MAX_BOARD_ROWS + 2);
    private int currentAnarchy;
    private Object lastLevel;
    private long lastScanMs;
    private int typeFilter = -1; // -1 = all, else Kind.ordinal()

    FtEvents() {
        super("ft_events", "FT Events", MenuIcon.COMET,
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

    @Override void changed() {
        refreshView();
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
            if (!ServerPolicy.limited(TrackerDialog.Widget.FT_EVENTS) && options.on(OPT_WAYPOINTS) && now - lastScanMs > 5_000L) {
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
            if (options.on(OPT_START) && !e.notifiedStart && e.stage == Stage.SOON && left > 0 && left <= warnMs) {
                e.notifiedStart = true;
                String sub = (e.anarchy > 0 ? Lang.with("Anarchy {0}", e.anarchy) : Lang.of("Current server"))
                        + " · " + Lang.of(e.rarity.label);
                NotificationsHud.done(e.kind.icon, e.kind.title, sub, Helper.time(Math.max(0, (int)(left / 1000L))), true);
            }
            if (options.on(OPT_LOOT) && !e.notifiedLoot && e.stage == Stage.LOOT) {
                e.notifiedLoot = true;
                String sub = (e.anarchy > 0 ? Lang.with("Anarchy {0}", e.anarchy) : Lang.of("Current server"))
                        + " · " + Lang.of("Loot open");
                NotificationsHud.done(e.kind.icon, e.kind.title, sub, e.anarchy > 0 ? "/an" + e.anarchy : "!", true);
            }
        }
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
        long now = System.currentTimeMillis();
        long targetMs = delayMs >= 0 ? now + delayMs : now + 60_000L;

        // Update matching entry if recent, otherwise add new
        Entry match = null;
        for (int i = 0; i < live.size(); i++) {
            var e = live.get(i);
            if (e.kind == kind && e.anarchy == anarchy && Math.abs(e.targetMs - targetMs) < 15_000L) {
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
                    (anarchy > 0 ? Lang.with("Anarchy {0}", anarchy) : Lang.of("Started")) + " · " + Lang.of(match.rarity.label),
                    anarchy > 0 ? "/an" + anarchy : "NOW", true);
        }
        if (stage == Stage.LOOT && options.on(OPT_LOOT) && !match.notifiedLoot) {
            match.notifiedLoot = true;
            NotificationsHud.done(kind.icon, kind.title,
                    (anarchy > 0 ? Lang.with("Anarchy {0}", anarchy) : Lang.of("Loot open")),
                    anarchy > 0 ? "/an" + anarchy : "OPEN", true);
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
        List<Entry> source = live.isEmpty() ? sample : live;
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

    // ---- Interactive stage: click any event row to join /anXXX, or header type pill to cycle ----
    @Override int stageHit(double x, double y) {
        if (y >= Menu.STAGE_Y + 6 && y <= Menu.STAGE_Y + 28 && x >= 520 && x <= 716) {
            return 0; // cycle event type filter
        }
        int rows = Math.min(MAX_BOARD_ROWS, view.size());
        for (int i = 0; i < rows; i++) {
            int ry = LIST_TOP + i * (CARD_H + CARD_GAP);
            if (x >= CARD_X && x <= CARD_X + CARD_W && y >= ry && y <= ry + CARD_H) {
                return 1 + i;
            }
        }
        return -1;
    }

    @Override void stageClick(int at) {
        if (at == 0) {
            typeFilter++;
            if (typeFilter >= Kind.values().length) typeFilter = -1;
            refreshView();
            return;
        }
        int idx = at - 1;
        if (idx >= 0 && idx < view.size()) {
            var e = view.get(idx);
            if (e.anarchy > 0) {
                if (live.isEmpty()) {
                    Helper.tell("FT Events", Lang.with("Preview: /an{0}", e.anarchy));
                } else {
                    Helper.send("/an" + e.anarchy);
                }
            }
        }
    }

    // ---- Calm Nova-native board preview inside the Panel stage (696×200) ----
    @Override void preview(GuiGraphicsExtractor g, double opacity, Appearance style) {
        if (!HudText.ready() || opacity <= 0.01) return;
        refreshView();
        long now = System.currentTimeMillis();
        boolean light = style.light();
        int ink = HudPaint.ink(light);
        int dim = HudPaint.dim(light);
        int accent = HudTag.accent(style);
        int tile = light ? 0xeceef6 : 0x222226;
        int iconBg = light ? 0xe2e6ef : 0x1a1a1d;

        pen.clear();
        iconsBuf.clear();

        // Top header bar inside stage: status on left, clickable event type filter on right
        boolean isPreview = live.isEmpty();
        String headerLeft = isPreview
                ? Lang.of("Preview") + " · " + Lang.with("{0} events", view.size())
                : Lang.of("Live") + " · " + Lang.with("{0} events", view.size());
        HudText.put(pen, headerLeft, CARD_X + 2, Menu.STAGE_Y + 17, 13.5f, Quads.fade(dim, 0.95));

        // Type filter capsule
        String typeLabel = typeFilter < 0 ? Lang.of("All types") : Lang.of(Kind.values()[typeFilter].title);
        float typeW = Math.min(190, HudText.width(typeLabel, 12.5f) + 28);
        float typeX = CARD_X + CARD_W - typeW;
        HudText.bar(pen, typeX + 11, typeX + typeW - 11, Menu.STAGE_Y + 17, 22, Quads.fade(typeFilter >= 0 ? accent : tile, typeFilter >= 0 ? 0.22 : 0.95));
        float tlW = HudText.width(typeLabel, 12.5f);
        HudText.put(pen, typeLabel, typeX + (typeW - tlW) * 0.5f, Menu.STAGE_Y + 17, 12.5f, Quads.fade(typeFilter >= 0 ? accent : ink, 0.95));

        // Event rows (up to 4 cleanly fitted cards)
        int shown = Math.min(MAX_BOARD_ROWS, view.size());
        if (shown == 0) {
            String empty = Lang.of("No matching events");
            HudText.put(pen, empty, CARD_X + (CARD_W - HudText.width(empty, 15)) * 0.5f, LIST_TOP + 68, 15, Quads.fade(dim, 0.9));
        } else {
            for (int i = 0; i < shown; i++) {
                var e = view.get(i);
                float ry = LIST_TOP + i * (CARD_H + CARD_GAP);
                float cy = ry + CARD_H * 0.5f;
                // Card surface (calm rounded pill bar)
                HudText.bar(pen, CARD_X + 14, CARD_X + CARD_W - 14, cy, CARD_H, Quads.fade(tile, 0.94));

                // Quiet neutral icon tile on left
                HudText.bar(pen, CARD_X + 20, CARD_X + 22, cy, 26, Quads.fade(iconBg, 0.95));
                iconsBuf.add(HudText.icon(e.kind.icon, CARD_X + 21, cy, 16, e.stage == Stage.LOOT ? accent : dim));

                // Title + optional xN merge badge
                String title = Lang.of(e.kind.title);
                if (e.count > 1) title = title + " \u00d7" + e.count;
                HudText.put(pen, title, CARD_X + 46, ry + 13.0f, 14.0f, Quads.fade(ink, 0.98));

                // Single muted metadata line
                String anPart = e.anarchy > 0 ? Lang.with("Anarchy {0}", e.anarchy) : Lang.of("Server");
                String meta = anPart + " \u00b7 " + Lang.of(e.stage.label);
                if (e.rarity != Rarity.UNKNOWN) meta += " \u00b7 " + Lang.of(e.rarity.label);
                HudText.put(pen, meta, CARD_X + 46, ry + 26.5f, 11.5f, Quads.fade(dim, 0.92));

                // Right: tabular timer + clean /anXXX button
                int sec = Math.max(0, (int)((e.targetMs - now) / 1000L));
                String timer = e.stage == Stage.LOOT ? Lang.of("Open") : Helper.time(sec);
                float tw = HudText.width(timer, 13.5f);
                float jx = CARD_X + CARD_W - JOIN_W - 12;
                HudText.put(pen, timer, jx - tw - 14, cy, 13.5f, Quads.fade(e.stage == Stage.LOOT ? accent : ink, 0.95));

                if (e.anarchy > 0) {
                    String join = "/an" + e.anarchy;
                    HudText.bar(pen, jx + 11, jx + JOIN_W - 11, cy, 22, Quads.fade(accent, 0.18));
                    float jw = HudText.width(join, 12.0f);
                    HudText.put(pen, join, jx + (JOIN_W - jw) * 0.5f, cy, 12.0f, Quads.fade(accent, 1.0));
                }
            }
        }

        HudText.draw(g, pen.shape(), 32, Menu.STAGE_Y, MiniWorld.W, STAGE_H, opacity);
        if (!iconsBuf.isEmpty()) {
            HudText.icons(g, iconsBuf.toArray(new IconLayer.Icon[0]), 32, Menu.STAGE_Y, MiniWorld.W, STAGE_H, opacity);
        }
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
            if (!e.hasCoords) continue;
            if (!e.tag.follow(true)) continue;
            if (!HudSpace.at(e.x, e.y, e.z, 1.05f, spot)) continue;
            int sec = Math.max(0, (int)((e.targetMs - now) / 1000L));
            int meters = (int)Math.round(spot.far);
            if (sec != e.cachedSec || meters != e.cachedMeters) {
                e.cachedSec = sec;
                e.cachedMeters = meters;
                e.cachedLabel = Lang.of(e.kind.title);
                e.cachedMeta = meters + (Lang.cyrillic() ? " м" : " m") + " · " + Helper.time(sec);
            }
            float s = unit * (float)Math.clamp(16 / Math.max(spot.far, 1), 0.75, 1.15);
            e.tag.draw(g, e.kind.icon, e.cachedLabel, e.cachedMeta, accent, ink, spot.x, spot.y - HudTag.H * s, s, 1, 0);
        }
    }
}
