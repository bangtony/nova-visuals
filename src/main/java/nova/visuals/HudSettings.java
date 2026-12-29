package nova.visuals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.regex.Pattern;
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

    /** One group of settings. */
    private record Section(String name,Consumer<Properties> load,Consumer<Properties> save) {}
    private static final Section MENU=new Section("menu",menu::load,menu::save);
    /** What a config takes along, together with the panels of Panels.visuals and the totem. Each one is loaded on its own. */
    private static final List<Section> VISUALS=List.of(
            new Section("target card",TargetCard::load,TargetCard::save),
            new Section("sky and particles",p->{ for (var effect:WorldEffect.values()) effect.load(p); },p->{ for (var effect:WorldEffect.values()) effect.save(p); }),
            new Section("aurora",Aurora::load,Aurora::save),
            new Section("fog",FogPanel::load,FogPanel::save),
            new Section("trails",Trails::load,Trails::save),
            new Section("auras",Auras::load,Auras::save),
            new Section("jump pulse",JumpPulse::load,JumpPulse::save),
            new Section("constellations",Constellations::load,Constellations::save),
            new Section("shatter",Shatter::load,Shatter::save),
            new Section("pearl helper",PearlHelper::load,PearlHelper::save),
            new Section("wings",Wings::load,Wings::save),
            new Section("capes",Capes::load,Capes::save),
            new Section("cosmetic colors",StudioPanel::load,StudioPanel::save),
            new Section("hands",Hands::load,Hands::save),
            new Section("block outline",BlockOutline::load,BlockOutline::save),
            new Section("player arrows",ArrowPanel::load,ArrowPanel::save),
            new Section("potions",PotionHud::load,PotionHud::save),
            new Section("minimap",Minimap::load,Minimap::save),
            new Section("watermark",WatermarkHud::load,WatermarkHud::save),
            new Section("media player",MediaHud::load,MediaHud::save),
            new Section("attached widgets",HudLinks::load,HudLinks::save),
            new Section("time and weather",TimeWeather::load,TimeWeather::save),
            new Section("crosshair",CrosshairHud::load,CrosshairHud::save),
            new Section("smooth UI",SmoothUi::load,SmoothUi::save),
            new Section("notifications",NotificationsHud::load,NotificationsHud::save),
            new Section("name tag",NameTagHud::load,NameTagHud::save),
            new Section("fullbright",Fullbright::load,Fullbright::save),
            new Section("motion blur",MotionBlur::load,MotionBlur::save),
            new Section("target ESP",TargetEsp::load,TargetEsp::save),
            new Section("zoom",Zoom::load,Zoom::save),
            new Section("freelook",Freelook::load,Freelook::save),
            new Section("spawner zone",SpawnerZone::load,SpawnerZone::save),
            new Section("beacon range",BeaconRange::load,BeaconRange::save),
            new Section("enchants",EnchantHelper::load,EnchantHelper::save),
            new Section("HUD layout",HudSettings::readLayout,HudSettings::writeLayout));
    /** What belongs to this player alone. */
    private static final List<Section> OWN=List.of(
            new Section("studio",Studio::load,Studio::save),
            new Section("kill effects",KillStudio::load,KillStudio::save),
            new Section("emotes",EmoteStudio::load,EmoteStudio::save),
            new Section("totems",Totems::load,Totems::save),
            new Section("fake player",FakePlayer::load,FakePlayer::save),
            new Section("mace helper",MaceHelper::load,MaceHelper::save),
            new Section("panels",Panels::load,Panels::save),
            new Section("sounds",UiSounds::load,UiSounds::save),
            new Section("preferences",HudSettings::readPreferences,HudSettings::writePreferences));
    /** Keys, pictures and lists of this player among the visual settings. They never go into a config, and no config changes them. */
    private static final Pattern PRIVATE=Pattern.compile("capes\\.art|zoom\\.key|freelook\\.key|totem\\.(?:own|hues)|mediaPlayer\\.lyricsDelayMs|hands_3d\\.editor\\.\\d+\\..+");
    private static final String ACCENT="style.accent";

    static { load(); }

    static void load() {
        style=Appearance.load(CONFIG.resolve("nova-visuals.properties"));
        if (Files.isRegularFile(FILE)) {
            var values=new Properties();
            try (var in=Files.newInputStream(FILE)) { values.load(in); }
            catch (IOException | IllegalArgumentException e) { System.err.println("[Nova Visuals] Cannot read the HUD settings: "+e); }
            read(MENU,values);
            for (var section:VISUALS) read(section,values);
            for (var section:OWN) read(section,values);
        }
        if (language!=Lang.now()) Lang.use(language,Lang.read(language));
    }

    /** A wrong value costs its own group and not all that would have come after it. */
    private static void read(Section section,Properties values) {
        try { section.load.accept(values); }
        catch (RuntimeException e) { System.err.println("[Nova Visuals] Invalid settings of "+section.name+": "+e); }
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
        MENU.save.accept(values);
        for (var section:VISUALS) section.save.accept(values);
        for (var section:OWN) section.save.accept(values);
        SettingsFile.save(FILE,values,"Nova Visuals HUD","[Nova Visuals] Cannot save HUD layout: ");
    }

    private static void readPreferences(Properties values) {
        language=Lang.find(values.getProperty("language","en"));
        titleAccent=Boolean.parseBoolean(values.getProperty("menuTitleAccent","false"));
        menuOpacity(Integer.parseInt(values.getProperty("menuOpacity",Integer.toString(menuOpacity))));
        lobby(Integer.parseInt(values.getProperty("lobbyScene","0")));
    }
    private static void writePreferences(Properties values) {
        values.setProperty("language",Lang.CODES[language]);
        values.setProperty("menuTitleAccent",Boolean.toString(titleAccent));
        values.setProperty("menuOpacity",Integer.toString(menuOpacity));
        values.setProperty("lobbyScene",Integer.toString(lobby));
    }

    private static void readLayout(Properties values) {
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

    private static void writeLayout(Properties values) {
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

    // ---- Configs ----
    private static Properties snapshot() {
        var values=new Properties();
        for (var section:VISUALS) section.save.accept(values);
        Totems.save(values);
        Panels.visuals(values,false);
        values.setProperty(ACCENT,Integer.toString(style.accent()));
        return values;
    }
    /** The settings of this moment, as a config holds them. */
    static Properties visuals() {
        var values=snapshot();
        values.keySet().removeIf(key->PRIVATE.matcher((String)key).matches());
        return values;
    }
    /** All or nothing: with a wrong value it throws, and the settings are as before. */
    static void applyVisuals(Properties next) {
        var before=snapshot();
        var values=new Properties();
        before.forEach((key,value)->{ if (PRIVATE.matcher((String)key).matches()) values.put(key,value); });
        next.forEach((key,value)->{ if (!PRIVATE.matcher((String)key).matches()) values.put(key,value); });
        try { loadVisuals(values); }
        catch (RuntimeException e) {
            loadVisuals(before);
            throw e;
        }
    }
    private static void loadVisuals(Properties values) {
        for (var section:VISUALS) section.load.accept(values);
        Totems.look(values);
        Panels.visuals(values,true);
        style=style.withAccent(Integer.parseInt(values.getProperty(ACCENT,Integer.toString(style.accent()))));
        if (!tracking) EnemyTracker.reset();
    }
}
