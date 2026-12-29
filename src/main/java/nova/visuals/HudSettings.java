package nova.visuals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** The position is the normalized centre of the card, independent of GUI scale. */
final class HudSettings {
    static final int MIN=50,MAX=200,STEP=5;
    static final Path CONFIG=Minecraft.getInstance().gameDirectory.toPath().resolve("config");
    private static final Path FILE=CONFIG.resolve("nova-visuals-hud.properties");
    static final MenuState menu=new MenuState();
    private static int size=100,blur=60,menuOpacity=98;
    private static boolean titleAccent,merge=true;
    /** In percent. The first look of the outline. */
    static final int OUTLINE=30;
    private static int outline=OUTLINE;
    /** What is behind the players in the lobby of Friends, see LobbyStage. The guests see it as well. */
    private static int lobby;
    enum Dock { TOP, BOTTOM, FREE }
    private static boolean tracking,armor,inventory;
    static final double INVENTORY_X=.81,INVENTORY_Y=.37;
    private static double inventoryX=INVENTORY_X,inventoryY=INVENTORY_Y;
    private static int inventoryScale=100;
    private static Dock armorDock=Dock.BOTTOM;
    private static double armorX=.76,armorY=.5;
    private static int armorScale=100;
    private static double x=.5,y=.68;
    private static Appearance style;
    private static int language=Lang.ENGLISH;

    static { load(); }

    static void load() {
        style=Appearance.load(CONFIG.resolve("nova-visuals.properties"));
        if (Files.isRegularFile(FILE)) {
            var values=new Properties();
            try (var in=Files.newInputStream(FILE)) {
                values.load(in);
                menu.load(values);
                readVisuals(values);
                Studio.load(values);
                KillStudio.load(values);
                EmoteStudio.load(values);
                Totems.load(values);
                MediaHud.load(values);
                FakePlayer.load(values);
                MaceHelper.load(values);
                Panels.load(values);
                UiSounds.load(values);
                language=Lang.find(values.getProperty("language","en"));
                titleAccent=Boolean.parseBoolean(values.getProperty("menuTitleAccent","false"));
                if (values.containsKey("menuOpacity")) menuOpacity(Integer.parseInt(values.getProperty("menuOpacity")));
                lobby(Integer.parseInt(values.getProperty("lobbyScene","0")));
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("[Nova Visuals] Invalid HUD settings: "+e);
            }
        }
        if (language!=Lang.now()) Lang.use(language,Lang.read(language));
    }

    static boolean playerArrows() { return ArrowPanel.effective(); }
    static boolean blockOutline() { return BlockOutline.enabled; }
    static boolean hands() { return Hands.enabled; }
    static boolean fog() { return FogPanel.enabled; }
    static boolean active(WorldEffect effect) { return effect.enabled; }
    static boolean enabled() { return tracking && !ServerPolicy.current().blocks(TrackerDialog.Widget.ENEMY); }
    static void enabled(boolean value) {
        tracking=value;
        if (!value) EnemyTracker.reset();
    }
    static boolean inventory() { return inventory; }
    static void inventory(boolean value) { inventory=value; }
    static int inventoryScale() { return inventoryScale; }
    static void inventoryScale(int value) { inventoryScale=Math.clamp(value,MIN,MAX); }
    static double inventoryX() { return inventoryX; }
    static double inventoryY() { return inventoryY; }
    static void inventoryPosition(double x,double y) {
        if (Double.isFinite(x) && Double.isFinite(y)) {
            inventoryX=Math.clamp(x,0,1);
            inventoryY=Math.clamp(y,0,1);
        }
    }
    static boolean armor() { return armor; }
    static void armor(boolean value) { armor=value; }
    static Dock armorDock() { return armorDock; }
    static void armorDock(Dock dock) { armorDock=dock; }
    static double armorY() { return armorY; }
    static void armorY(double value) { if (Double.isFinite(value)) armorY=Math.clamp(value,0,1); }
    static double armorX() { return armorX; }
    static void armorX(double value) { if (Double.isFinite(value)) armorX=Math.clamp(value,0,1); }
    static int armorScale() { return armorScale; }
    static void armorScale(int value) { armorScale=Math.clamp(value,MIN,MAX); }
    static int lobby() { return lobby; }
    static void lobby(int scene) { lobby=Math.clamp(scene,0,LobbyStage.GALAXY); }
    static int menuOpacity() { return menuOpacity; }
    /** The title of the menu is in the accent instead of the violet of the logo. */
    static boolean titleAccent() { return titleAccent; }
    static void titleAccent(boolean on) { titleAccent=on; }
    /** Attached widgets flow together into one piece of glass. */
    static boolean merge() { return merge; }
    static void merge(boolean on) { merge=on; }
    /** How clear the outline of the widgets is, in percent. */
    static int outline() { return outline; }
    static void outline(int value) { outline=Math.clamp(value,0,100); }
    /** The same for the shaders: how much lighter or darker the edge is than the glass. */
    static float rim() { return .4667f*outline*outline/10000; }
    static void menuOpacity(int value) { menuOpacity=Math.clamp(value,0,100); }
    static int blur() { return blur; }
    static void blur(int value) { blur=Math.clamp(value,0,100); }
    static int scale() { return size; }
    static void scale(int value) { size=Math.clamp(value,MIN,MAX); }
    /** The language of the mod. Lang holds its words, LetterStorm brings them onto the page. */
    static int language() { return language; }
    static void language(int value) { language=value; }
    static Appearance style() { return style; }
    static void style(Appearance value) { style=value; }
    static double x() { return x; }
    static double y() { return y; }
    static void position(double cx,double cy) {
        if (Double.isFinite(cx) && Double.isFinite(cy)) {
            x=Math.clamp(cx,0,1);
            y=Math.clamp(cy,0,1);
        }
    }

    static void save() {
        var values=new Properties();
        menu.save(values);
        writeVisuals(values);
        Studio.save(values);
        KillStudio.save(values);
        EmoteStudio.save(values);
        Totems.save(values);
        MediaHud.save(values);
        FakePlayer.save(values);
        MaceHelper.save(values);
        Panels.save(values);
        UiSounds.save(values);
        values.setProperty("language",Lang.CODES[language]);
        values.setProperty("menuTitleAccent",Boolean.toString(titleAccent));
        values.setProperty("menuOpacity",Integer.toString(menuOpacity));
        values.setProperty("lobbyScene",Integer.toString(lobby));
        SettingsFile.save(FILE,values,"Nova Visuals HUD","[Nova Visuals] Cannot save HUD layout: ");
    }

    // The visual controls are separate from identity, commands and menu state.
    private static void readVisuals(Properties values) {
        TargetCard.load(values);
        for (var effect:WorldEffect.values()) effect.load(values);
        Aurora.load(values);
        FogPanel.load(values);
        Trails.load(values);
        Auras.load(values);
        JumpPulse.load(values);
        Constellations.load(values);
        Shatter.load(values);
        PearlHelper.load(values);
        Wings.load(values);
        Capes.load(values);
        StudioPanel.load(values);
        Hands.load(values);
        BlockOutline.load(values);
        ArrowPanel.load(values);
        PotionHud.load(values);
        Minimap.load(values);
        WatermarkHud.load(values);
        HudLinks.load(values);
        TimeWeather.load(values);
        CrosshairHud.load(values);
        SmoothUi.load(values);
        NotificationsHud.load(values);
        NameTagHud.load(values);
        Fullbright.load(values);
        MotionBlur.load(values);
        TargetEsp.load(values);
        Zoom.load(values);
        Freelook.load(values);
        SpawnerZone.load(values);
        BeaconRange.load(values);
        EnchantHelper.load(values);
        inventory=Boolean.parseBoolean(values.getProperty("inventory","false"));
        inventoryScale(Integer.parseInt(values.getProperty("inventoryScale","100")));
        inventoryPosition(Double.parseDouble(values.getProperty("inventoryX",Double.toString(INVENTORY_X))),
                          Double.parseDouble(values.getProperty("inventoryY",Double.toString(INVENTORY_Y))));
        tracking=Boolean.parseBoolean(values.getProperty("enemyTracker","false"));
        armor=Boolean.parseBoolean(values.getProperty("armorInfo","false"));
        String previous=Boolean.parseBoolean(values.getProperty("armorTop","false"))?"TOP":"BOTTOM";
        armorDock=switch(values.getProperty("armorDock",previous)) {
            case "TOP" -> Dock.TOP;
            case "FREE" -> Dock.FREE;
            default -> Dock.BOTTOM;
        };
        armorY(Double.parseDouble(values.getProperty("armorY","0.5")));
        armorX(Double.parseDouble(values.getProperty("armorX","0.76")));
        armorScale(Integer.parseInt(values.getProperty("armorScale","100")));
        blur(Integer.parseInt(values.getProperty("widgetBlur","60")));
        merge=Boolean.parseBoolean(values.getProperty("widgetMerge","true"));
        outline(Integer.parseInt(values.getProperty("widgetOutline",Integer.toString(OUTLINE))));
        scale(Integer.parseInt(values.getProperty("scale","100")));
        position(Double.parseDouble(values.getProperty("x","0.5")),
                 Double.parseDouble(values.getProperty("y","0.68")));
    }

    private static void writeVisuals(Properties values) {
        TargetCard.save(values);
        for (var effect:WorldEffect.values()) effect.save(values);
        Aurora.save(values);
        FogPanel.save(values);
        Trails.save(values);
        Auras.save(values);
        JumpPulse.save(values);
        Constellations.save(values);
        Shatter.save(values);
        PearlHelper.save(values);
        Wings.save(values);
        Capes.save(values);
        StudioPanel.save(values);
        Hands.save(values);
        BlockOutline.save(values);
        ArrowPanel.save(values);
        PotionHud.save(values);
        Minimap.save(values);
        WatermarkHud.save(values);
        HudLinks.save(values);
        TimeWeather.save(values);
        CrosshairHud.save(values);
        SmoothUi.save(values);
        NotificationsHud.save(values);
        NameTagHud.save(values);
        Fullbright.save(values);
        MotionBlur.save(values);
        TargetEsp.save(values);
        Zoom.save(values);
        Freelook.save(values);
        SpawnerZone.save(values);
        BeaconRange.save(values);
        EnchantHelper.save(values);
        values.setProperty("enemyTracker",Boolean.toString(tracking));
        values.setProperty("inventory",Boolean.toString(inventory));
        values.setProperty("inventoryScale",Integer.toString(inventoryScale));
        values.setProperty("inventoryX",Double.toString(inventoryX));
        values.setProperty("inventoryY",Double.toString(inventoryY));
        values.setProperty("armorInfo",Boolean.toString(armor));
        values.setProperty("armorDock",armorDock.name());
        values.setProperty("armorY",Double.toString(armorY));
        values.setProperty("armorX",Double.toString(armorX));
        values.setProperty("armorScale",Integer.toString(armorScale));
        values.setProperty("widgetMerge",Boolean.toString(merge));
        values.setProperty("widgetOutline",Integer.toString(outline));
        values.setProperty("widgetBlur",Integer.toString(blur));
        values.setProperty("scale",Integer.toString(size));
        values.setProperty("x",Double.toString(x));
        values.setProperty("y",Double.toString(y));
    }

    static Properties visuals() {
        var values=new Properties();
        writeVisuals(values);
        Panels.visuals(values,false);
        values.remove("capes.art");
        values.remove("zoom.key");
        values.remove("freelook.key");
        return values;
    }

    static void applyVisuals(Properties values) {
        values.setProperty("capes.art",Long.toHexString(Capes.art));
        values.setProperty("zoom.key",Integer.toString(Zoom.keyCode));
        values.setProperty("freelook.key",Integer.toString(Freelook.keyCode));
        readVisuals(values);
        Panels.visuals(values,true);
        if (!tracking) EnemyTracker.reset();
    }
}
