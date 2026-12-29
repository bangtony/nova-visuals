package nova.visuals;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.imageio.ImageIO;
import static nova.visuals.FriendsApi.*;

/**
 * Run with -ea. Without arguments it checks the library, applying and the pictures. test_configs.py provides two disposable
 * sessions and a loopback service for the sharing.
 */
public final class ConfigShareTest {
    public static void main(String[] args) throws Exception {
        if (args.length==0) {
            local();
            pictures();
            return;
        }
        if (!service().startsWith("http://127.0.0.1:")) throw new IllegalStateException("Local test only");
        String alice=args[0],bob=args[1];
        post(alice,Map.of("op","register","name","Alice"));
        post(bob,Map.of("op","register","name","Bob"));
        post(alice,Map.of("op","invite","peer","Bob"));
        post(bob,Map.of("op","accept","peer","Alice"));
        var current=new Properties();
        current.setProperty("inventory","false");
        current.setProperty("widgetBlur","50");
        current.setProperty("blockOutline.color","1234");
        current.setProperty("attach.armor","inventory,LEFT,START,0.0");
        var snapshot=new Properties();
        snapshot.setProperty("inventory","true");
        snapshot.setProperty("widgetBlur","75");
        snapshot.setProperty("notifications.x","0.5");
        var local=ConfigBook.capture("Зоряний вечір",snapshot);
        var upload=Map.of("op","publish_config","name",local.name(),"config",local.values());
        var key=post(alice,upload).code();
        assert key.equals(post(alice,upload).code());
        String pasted=ConfigBook.code(ConfigBook.display(key).toLowerCase(java.util.Locale.ROOT));
        assert key.equals(pasted);
        assert ConfigBook.code("NOVA-123").isEmpty();
        assert ConfigBook.card("Nova Config hello")==null;
        String text=ConfigBook.message(key,local.name());
        post(alice,Map.of("op","send","peer","Bob","text",text,"nonce","send1"));
        var received=post(bob,Map.of("op","sync","peer","Alice"));
        assert !received.messages().getFirst().mine();
        var card=ConfigBook.card(received.messages().getFirst().text());
        assert card.equals(ConfigBook.card(received.contacts().getFirst().last().text()));
        assert card.name().equals(local.name()) && card.code().equals(pasted);
        var reply=post(bob,Map.of("op","config","code",card.code()));
        var entry=ConfigBook.checked(reply.name(),reply.code(),reply.config(),current,0,true);
        assert entry.values().equals(local.values());
        var bad=new HashMap<>(entry.values());
        bad.put("auto_command.text","private");
        bad.put("account_switcher.active","private");
        bad.put("zoom.key","1");
        assert ConfigBook.checked(reply.name(),key,bad,current,0,true).equals(entry);
        bad.put("widgetBlur","NaN");
        try { ConfigBook.checked(reply.name(),key,bad,current,0,true); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        var file=Path.of(args[2],"test.properties");
        try (var out=Files.newOutputStream(file)) { ConfigBook.store(List.of(entry),List.of()).store(out,"test"); }
        var saved=ConfigBook.read(file,current).entries();
        assert saved.equals(List.of(entry));
        assert current.getProperty("inventory").equals("false") && current.getProperty("widgetBlur").equals("50");
        var applied=ConfigBook.merge(saved.getFirst(),current);
        assert applied.getProperty("inventory").equals("true") && applied.getProperty("widgetBlur").equals("75");
        assert !applied.containsKey("blockOutline.color") && !applied.containsKey("attach.armor");
        System.out.println("PASS code, chat card, local add, reload, explicit merge, private keys and invalid input");
    }

    /** A game that is only a folder: enough for the settings, which never touch more than that. */
    private static void game() throws Exception {
        var field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var unsafe=(sun.misc.Unsafe)field.get(null);
        var type=net.minecraft.client.Minecraft.class;
        var mc=unsafe.allocateInstance(type);
        var folder=Files.createTempDirectory("nova-configs");
        Files.createDirectories(folder.resolve("config"));
        unsafe.putObject(mc,unsafe.objectFieldOffset(type.getDeclaredField("gameDirectory")),folder.toFile());
        var instance=type.getDeclaredField("instance");
        unsafe.putObject(unsafe.staticFieldBase(instance),unsafe.staticFieldOffset(instance),mc);
    }

    private static void local() throws Exception {
        game();
        assert ConfigBook.code("my look: Nova Config NOVA-0123-4567-89AB-CDEF Evening").equals("0123456789ABCDEF");
        assert ConfigBook.code("nova0123456789abcdef").equals("0123456789ABCDEF") && ConfigBook.code("0123456789ABCDEF0").isEmpty();
        assert ConfigBook.validName("Пам'ять №1".replace("№","")) && !ConfigBook.validName("  ");
        // Attached and moved widgets, colors, media, the accent and a totem come back. Keys and pictures stay.
        HudSettings.style(HudSettings.style().withAccent(0x52aaff));
        MediaHud.enabled=true;
        Minimap.enabled=true;
        Zoom.keyCode=77;
        Panels.HANDS_3D.enabled=true;
        var first=HudSettings.visuals();
        assert !first.containsKey("zoom.key") && !first.containsKey("totem.own") && first.stringPropertyNames().stream().noneMatch(k->k.matches("hands_3d\\.editor\\.\\d.*"));
        var evening=ConfigBook.capture("Evening",first);
        assert ConfigBook.same(evening,HudSettings.visuals());
        HudSettings.style(HudSettings.style().withAccent(0xff0000));
        MediaHud.enabled=Minimap.enabled=false;
        Panels.HANDS_3D.enabled=false;
        Zoom.keyCode=78;
        Totems.enabled=true;
        var other=HudSettings.visuals();
        assert !ConfigBook.same(evening,other);
        HudSettings.applyVisuals(ConfigBook.merge(evening,other));
        assert MediaHud.enabled && Minimap.enabled && Panels.HANDS_3D.enabled && !Totems.enabled && Zoom.keyCode==78 && HudSettings.style().accent()==0x52aaff;
        assert HudSettings.visuals().equals(first);
        // The way back.
        HudSettings.applyVisuals(other);
        assert HudSettings.visuals().equals(other);
        // A wrong value changes nothing at all.
        var wrong=ConfigBook.merge(evening,other);
        wrong.setProperty("widgetBlur","much");
        try { HudSettings.applyVisuals(wrong); throw new AssertionError(); }
        catch (NumberFormatException expected) {}
        assert HudSettings.visuals().equals(other);
        // A config from before some settings existed leaves them alone.
        var old=new HashMap<>(evening.values());
        old.keySet().removeIf(k->k.startsWith("mediaPlayer") || k.startsWith("style."));
        MediaHud.enabled=true;
        HudSettings.applyVisuals(ConfigBook.merge(new ConfigBook.Entry("Old","",old,0),HudSettings.visuals()));
        assert MediaHud.enabled && HudSettings.style().accent()==0xff0000;
        // An attached widget is carried by the other one, so its own place says nothing.
        var held=new Properties();
        held.putAll(first);
        held.setProperty("attach.media","watermark,BELOW,CENTER,0.0");
        var moved=new Properties();
        moved.putAll(held);
        moved.setProperty("mediaPlayer.x","0.123");
        assert ConfigBook.same(ConfigBook.capture("Held",held),moved);
        System.out.println("PASS capture, apply, undo, wrong values, older configs and attached widgets");

        // One broken line does not take the others with it, and is not lost.
        var file=HudSettings.CONFIG.resolve("test.properties");
        var stored=ConfigBook.store(List.of(evening),List.of());
        stored.setProperty("config.1","{broken");
        stored.setProperty("config.2","{\"name\":\"btest\",\"code\":\"\",\"values\":{\"inventory\":\"true\",\"widgetBlur\":\"x\",\"minimap\":\"true\"}}");
        try (var out=Files.newOutputStream(file)) { stored.store(out,"test"); }
        var library=ConfigBook.read(file,first);
        assert library.entries().size()==2 && library.unread().equals(List.of("{broken"));
        assert library.entries().getFirst().equals(evening);
        assert library.entries().getLast().values().equals(Map.of("inventory","true","minimap","true"));
        assert ConfigBook.store(library.entries(),library.unread()).getProperty("unread.0").equals("{broken");
        Files.writeString(file,"config.0=\\u00zz");
        assert ConfigBook.read(file,first).entries().isEmpty() && Files.exists(file.resolveSibling("nova-visuals-configs.broken"));
        var names=new ArrayList<ConfigBook.Entry>(List.of(evening));
        assert ConfigBook.free("evening",names,null).equals("evening 2") && ConfigBook.free("Evening",names,evening).equals("Evening");
        assert ConfigBook.free("x".repeat(32),List.of(evening.named("x".repeat(32))),null).length()==32;
        // One wrong number in the settings of the game costs only its own group.
        var hud=HudSettings.CONFIG.resolve("nova-visuals-hud.properties");
        var all=new Properties();
        all.putAll(first);
        all.setProperty("widgetBlur","x");
        all.setProperty("lobbyScene","1");
        all.setProperty("uiSounds.volume","31");
        try (var out=Files.newOutputStream(hud)) { all.store(out,"test"); }
        HudSettings.load();
        assert UiSounds.volume==31 && HudSettings.lobby()==1;
        System.out.println("PASS broken lines, unreadable file, names and wrong settings of the game");
    }

    private static Object field(Object owner,String name) throws Exception {
        var field=ConfigPanel.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private static void set(Object owner,String name,Object value) throws Exception {
        var field=ConfigPanel.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner,value);
    }
    private static void friends() throws Exception {
        var live=Friends.get();
        var known=Friends.class.getDeclaredField("known");
        known.setAccessible(true);
        known.set(live,true);
        var contacts=Friends.class.getDeclaredField("contacts");
        contacts.setAccessible(true);
        contacts.set(live,List.of("Alice","Bob","Carol").stream().map(n->new FriendsApi.Contact(n,"friends",n.equals("Alice")?"Online":"Offline","",0,0,null,null,null,null)).toList());
    }
    @SuppressWarnings("unchecked")
    private static void pictures() throws Exception {
        var panel=Panels.CONFIGS;
        var dialog=new TrackerDialog();
        var widget=TrackerDialog.class.getDeclaredField("widget");
        widget.setAccessible(true);
        widget.set(dialog,TrackerDialog.Widget.CONFIGS);
        var saved=(List<ConfigBook.Entry>)field(panel,"entries");
        set(panel,"ready",true);
        var dir=Files.createDirectories(Path.of("build/config-shots"));
        var full=new HashMap<String,String>();
        HudSettings.visuals().forEach((k,v)->full.put((String)k,(String)v));
        for (String key:List.of("minimap","inventory","watermark","potions","armorInfo","notifications","cooldowns","enemyTracker","mediaPlayer","fog","crosshair","wings","zoom","trails","rasengan","hotbar")) full.put(key,"true");
        for (int i=0;i<5;i++) full.put("watermark.chip"+i,"true");
        full.put("attach.media","watermark,BELOW,CENTER,0.0");
        full.put("timeWeather","true");
        full.put("timeWeather.timeMode","2");
        full.put("nebulaSky","true");
        full.put("inventoryX","1.0");
        full.put("inventoryY","0.18");
        full.put("style.accent",Integer.toString(0x44d7ac));
        long day=1767020820000L;
        for (boolean light:new boolean[]{false,true}) {
            int language=light?Lang.UKRAINIAN:Lang.ENGLISH;
            Lang.use(language,Lang.read(language));
            var look=Appearance.DEFAULT.withLight(light);
            for (int page=0;page<Menu.PAGE_COUNT;page++) {
                assert Menu.controlAt(page,Menu.CONFIG_X,Menu.THEME_Y)==Menu.CONFIGS;
                assert Menu.controlAt(page,Menu.THEME_X,Menu.THEME_Y)==Menu.THEME_BUTTON;
            }
            saved.clear();
            set(panel,"used",null);
            set(panel,"chosen",null);
            shot(panel,dialog,look,dir,"empty",()->panel.open(""));
            var evening=new ConfigBook.Entry("Зоряний вечір","0123456789ABCDEF",Map.copyOf(full),day);
            saved.add(evening);
            shot(panel,dialog,look,dir,"one",()->{ panel.open(""); panel.picked(0,0); });
            for (int i=1;i<=7;i++) saved.add(new ConfigBook.Entry(i==3?"A very long name of a config 123":"Nova "+i,"",i==2?ConfigBook.capture("",HudSettings.visuals()).values():evening.values(),i==4?0:day-i*90_000_000L));
            shot(panel,dialog,look,dir,"library",()->{ panel.open(""); panel.picked(0,0); });
            ((Map<ConfigBook.Entry,String>)field(panel,"codes")).put(evening,"0123456789ABCDEF");
            shot(panel,dialog,look,dir,"coded",()->{ panel.open(""); panel.picked(2,0); panel.picked(0,0); panel.picked(1,2); });
            shot(panel,dialog,look,dir,"rename",()->{ panel.open(""); panel.picked(3,1); });
            friends();
            shot(panel,dialog,look,dir,"friends",()->{ panel.open(""); panel.picked(0,0); panel.view(); ((Panel.Commands)panel.parts.getFirst()).run(2); try { ((java.util.Set<String>)field(panel,"sent")).add("Bob"); set(panel,"sending","Carol"); } catch (Exception e) { throw new AssertionError(e); } });
            set(panel,"used",evening);
            set(panel,"before",new Properties());
            shot(panel,dialog,look,dir,"chat",()->{ panel.open("Alice"); panel.picked(0,0); });
            Panel.focused=null;
        }
        System.out.println("PASS pictures in two themes");
    }
    private static void shot(ConfigPanel panel,TrackerDialog dialog,Appearance look,Path dir,String name,Runnable open) throws Exception {
        open.run();
        for (int i=0;i<2;i++) panel.list.show(panel.view());
        panel.layout();
        assert dialog.height()<=dialog.textureHeight();
        var image=new BufferedImage(dialog.textureWidth(),dialog.textureHeight(),BufferedImage.TYPE_INT_ARGB);
        Menu.paintTrackerDialog(image,dialog,look);
        ImageIO.write(image.getSubimage(0,0,dialog.width(),dialog.height()),"png",dir.resolve(name+"-"+look.light()+".png").toFile());
    }
}
