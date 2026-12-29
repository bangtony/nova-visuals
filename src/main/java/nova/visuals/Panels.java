package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.EnumMap;
import java.util.Properties;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import nova.visuals.TrackerDialog.Widget;

/** All features whose windows are made of ready parts, in the order of their cards, after the other cards of the page. */
final class Panels {
    static final ScoreboardHud SCOREBOARD=new ScoreboardHud();
    static final NameProtect NAME_PROTECT=new NameProtect();
    static final HotbarHud HOTBAR=new HotbarHud();
    static final GlassInventory GLASS_INVENTORY=new GlassInventory();
    static final PlayerListHud PLAYER_LIST=new PlayerListHud();
    static final BossBars BOSS_BARS=new BossBars();
    static final SlotTimer SLOT_TIMER=new SlotTimer();
    static final NoRender NO_RENDER=new NoRender();
    static final Atmosphere ATMOSPHERE=new Atmosphere();
    static final AuctionHelper AUCTION_HELPER=new AuctionHelper();
    static final AuctionFilter AUCTION_FILTER=new AuctionFilter();
    static final AuctionSell AUCTION_SELL=new AuctionSell();
    static final KitCollector KIT_COLLECTOR=new KitCollector();
    static final TitleView TITLE_SCREEN=new TitleView();
    static final CooldownHud COOLDOWNS=new CooldownHud();
    static final ChunkAnimator CHUNK_ANIMATOR=new ChunkAnimator();
    static final CustomFov CUSTOM_FOV=new CustomFov();
    static final AspectRatio ASPECT_RATIO=new AspectRatio();
    static final HandHighlight HAND_HIGHLIGHT=new HandHighlight();
    static final Hands3d HANDS_3D=new Hands3d();
    static final ViewModel VIEW_MODEL=new ViewModel();
    static final Prediction PREDICTION=new Prediction();
    static final CustomHitbox CUSTOM_HITBOX=new CustomHitbox();
    static final Execution EXECUTION=new Execution();
    static final Sukuna SUKUNA=new Sukuna();
    static final Rasengan RASENGAN=new Rasengan();
    static final Chidori CHIDORI=new Chidori();
    static final Hollow HOLLOW=new Hollow();
    static final ChorusPreview CHORUS_PREVIEW=new ChorusPreview();
    static final InventoryHelper.Tool AUTO_TOOL=new InventoryHelper.Tool();
    static final ShulkerPreview SHULKER_PREVIEW=new ShulkerPreview();
    static final InventoryHelper.Locks LOCK_SLOTS=new InventoryHelper.Locks();
    static final InventoryHelper.Refill AUTO_REFILL=new InventoryHelper.Refill();
    static final Graffiti GRAFFITI=new Graffiti();
    static final EmotePanel EMOTES=new EmotePanel();
    static final AutoSprint AUTO_SPRINT=new AutoSprint();
    static final CartFinder CART_FINDER=new CartFinder();
    static final ItemRadius ITEM_RADIUS=new ItemRadius();
    static final PvpSave PVP_SAVE=new PvpSave();
    static final QuickReport QUICK_REPORT=new QuickReport();
    static final RegionHelper REGION_HELPER=new RegionHelper();
    static final TntTimer TNT_TIMER=new TntTimer();
    static final Waypoints LOCAL=new Waypoints(false), SHARED=new Waypoints(true);
    static final FtEvents FT_EVENTS=new FtEvents();
    static final ChatEnhancer CHAT_ENHANCER=new ChatEnhancer();
    static final AccountSwitcher ACCOUNT_SWITCHER=new AccountSwitcher();
    static final RtxSounds RTX_SOUNDS=new RtxSounds();

    static final ConfigPanel CONFIGS=new ConfigPanel();
    /** Its card stands before the others of its page and has the switch of HudSettings. */
    static final EnemyPanel ENEMY=new EnemyPanel();

    private static final Panel[] NONE={},HUD={COOLDOWNS,SLOT_TIMER,HOTBAR,PLAYER_LIST,SCOREBOARD,NAME_PROTECT},WORLD={ATMOSPHERE,TITLE_SCREEN,CHUNK_ANIMATOR,NO_RENDER,GLASS_INVENTORY,BOSS_BARS,FT_EVENTS},PLAYERS={ACCOUNT_SWITCHER,CHAT_ENHANCER},FIRST={CUSTOM_FOV,ASPECT_RATIO,HAND_HIGHLIGHT,HANDS_3D,VIEW_MODEL,AUTO_TOOL,LOCK_SLOTS,AUTO_REFILL,RTX_SOUNDS,SHULKER_PREVIEW},COMBAT={PREDICTION,CUSTOM_HITBOX,CHORUS_PREVIEW},
            HELPER={new AutoCommand(),new AutoFix(),new AutoHeal(),new AutoSell(),new AutoSetHome(),AUTO_SPRINT,new KeyCommand(),new CoordDropper(),
                    CART_FINDER,new HitCounter(),ITEM_RADIUS,TNT_TIMER,PVP_SAVE,QUICK_REPORT,REGION_HELPER},
            POINTS={LOCAL,SHARED},TRADE={AUCTION_HELPER,AUCTION_FILTER,AUCTION_SELL,KIT_COLLECTOR};
    /** These have no card. The Studio shows them on a page of its own. */
    private static final Panel[] STUDIO={EXECUTION,SUKUNA,RASENGAN,CHIDORI,HOLLOW,EMOTES,GRAFFITI};
    private static final Panel[][] PAGES={HUD,WORLD,PLAYERS,FIRST,COMBAT,HELPER,TRADE,POINTS,STUDIO};
    private static final EnumMap<Widget,Panel> WINDOWS=new EnumMap<>(Widget.class);
    static {
        for (var page:PAGES) for (var panel:page) WINDOWS.put(panel.widget,panel);
        WINDOWS.put(ENEMY.widget,ENEMY);
        WINDOWS.put(CONFIGS.widget,CONFIGS);
    }

    private Panels() {}

    static Panel[] on(int page) {
        return switch(page) {
            case Menu.HUD -> HUD;
            case Menu.VISUALS -> WORLD;
            case Menu.PLAYERS -> PLAYERS;
            case Menu.FIRST_PERSON -> FIRST;
            case Menu.COMBAT -> COMBAT;
            case Menu.HELPER -> HELPER;
            case Menu.AUCTION -> TRADE;
            case Menu.POINTS -> POINTS;
            case Menu.STUDIO -> STUDIO;
            default -> NONE;
        };
    }
    /** Null for a window that draws itself. */
    static Panel of(Widget widget) { return WINDOWS.get(widget); }
    /** The page with the card of this window. Below 0 for the other windows. */
    static int page(Widget widget) {
        var panel=of(widget);
        if (panel!=null) for (int page=0;page<Menu.LINK_COUNT;page++) for (var one:on(page)) if (one==panel) return page;
        return -1;
    }

    // Never load helper, account, auction or social panels from another player's properties.
    private static final Panel[] VISUAL_CONFIG={COOLDOWNS,SLOT_TIMER,HOTBAR,PLAYER_LIST,SCOREBOARD,
            ATMOSPHERE,TITLE_SCREEN,CHUNK_ANIMATOR,NO_RENDER,GLASS_INVENTORY,BOSS_BARS,
            CUSTOM_FOV,ASPECT_RATIO,HAND_HIGHLIGHT,HANDS_3D,VIEW_MODEL,PREDICTION,CUSTOM_HITBOX,CHORUS_PREVIEW,
            EXECUTION,SUKUNA,RASENGAN,CHIDORI,HOLLOW};
    /** The panel of a config with this id. Null for a setting that has none. */
    static Panel visual(int i) { return i<VISUAL_CONFIG.length?VISUAL_CONFIG[i]:null; }
    static void visuals(Properties p,boolean apply) {
        for (var panel:VISUAL_CONFIG) {
            if (!apply) panel.save(p);
            else {
                boolean before=panel.enabled;
                panel.load(p);
                if (before!=panel.enabled) panel.switched();
            }
        }
        if (apply) KillDuel.loaded();
    }

    static void load(Properties p) {
        for (var page:PAGES) for (var panel:page) panel.load(p);
        KillDuel.loaded();
    }
    static void previewClosed() { for (var panel:WINDOWS.values()) panel.previewClosed(); }
    static void save(Properties p) { for (var page:PAGES) for (var panel:page) panel.save(p); }

    // ---- The game. Only what is switched on ----
    static void tick(Minecraft game) { for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.tick(game); }
    static void attacked(Player attacker,Entity target) {
        if (!(attacker instanceof LocalPlayer player) || target==null) return;
        for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.attacked(player,target);
    }
    static void damaged(ClientboundDamageEventPacket packet) { for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.damaged(packet); }
    static void message(Component text) { for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.message(text); }
    static void render(GuiGraphicsExtractor g,DeltaTracker delta) { for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.render(g,delta); }
    static void draw(LevelRenderState state,RenderTarget target) { for (var page:PAGES) for (var panel:page) if (panel.effective()) panel.draw(state,target); }
    static void closed() { for (var page:PAGES) for (var panel:page) panel.closed(); }
    /** Whether something on the HUD stands at a place of the world, see HudSpace. */
    static boolean labels() { return LOCAL.shows() || SHARED.shows() || TNT_TIMER.effective() || CART_FINDER.effective() || PREDICTION.effective() && PREDICTION.what.on(Prediction.DISTANCE) || FT_EVENTS.effective() && FT_EVENTS.hasWaypoints(); }

    /** The key that a window waits for, or one that does something in the game. */
    static boolean key(long window,int action,KeyEvent event) {
        var mc=Minecraft.getInstance();
        if (action!=InputConstants.PRESS || mc.gui==null || window!=0 && window!=mc.getWindow().handle()) return false;
        var waiting=Panel.listening;
        int code=event.key();
        if (waiting!=null) {
            waiting.code=code==InputConstants.KEY_ESCAPE?0:code;
            Panel.listening=null;
            Panel.revision++;
            HudSettings.save();
            return true;
        }
        if (mc.player==null || mc.gui.screen()!=null || mc.gui.overlay()!=null || code==0) return false;
        for (var page:PAGES) for (var panel:page) {
            if (!panel.effective()) continue;
            for (int i=0;i<panel.parts.size();i++) {
                var part=panel.parts.get(i);
                var key=part instanceof Panel.Key own?own:part instanceof Panel.Text text?text.hot:null;
                if (key!=null && key.code==code) panel.pressed(key);
            }
        }
        // The key keeps what it does in the game.
        return false;
    }
}
