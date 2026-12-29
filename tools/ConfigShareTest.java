package nova.visuals;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.imageio.ImageIO;
import static nova.visuals.FriendsApi.*;

/** Run with -ea from test_configs.py, which provides two disposable sessions and a loopback service. */
public final class ConfigShareTest {
    public static void main(String[] args) throws Exception {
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
        var entry=ConfigBook.checked(reply.name(),reply.code(),reply.config(),current);
        assert entry.values().equals(local.values());
        var bad=new HashMap<>(entry.values());
        bad.put("auto_command.text","private");
        bad.put("account_switcher.active","private");
        bad.put("zoom.key","1");
        assert ConfigBook.checked(reply.name(),key,bad,current).equals(entry);
        bad.put("widgetBlur","NaN");
        try { ConfigBook.checked(reply.name(),key,bad,current); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        var file=Path.of(args[2],"test.properties");
        try (var out=Files.newOutputStream(file)) { ConfigBook.store(List.of(entry)).store(out,"test"); }
        var saved=ConfigBook.read(file,current);
        assert saved.equals(List.of(entry));
        assert current.getProperty("inventory").equals("false") && current.getProperty("widgetBlur").equals("50");
        var applied=ConfigBook.merge(saved.getFirst(),current);
        assert applied.getProperty("inventory").equals("true") && applied.getProperty("widgetBlur").equals("75");
        assert !applied.containsKey("blockOutline.color") && !applied.containsKey("attach.armor");
        System.out.println("PASS code, chat card, local add, reload, explicit merge, private keys and invalid input");
        pictures(entry);
    }

    @SuppressWarnings("unchecked")
    private static void pictures(ConfigBook.Entry entry) throws Exception {
        var panel=Panels.CONFIGS;
        var dialog=new TrackerDialog();
        var widget=TrackerDialog.class.getDeclaredField("widget");
        widget.setAccessible(true);
        widget.set(dialog,TrackerDialog.Widget.CONFIGS);
        var entries=ConfigPanel.class.getDeclaredField("entries");
        entries.setAccessible(true);
        var saved=(List<ConfigBook.Entry>)entries.get(panel);
        saved.add(entry);
        for (int i=1;i<=8;i++) saved.add(new ConfigBook.Entry("Nova "+i,"",entry.values()));
        var ready=ConfigPanel.class.getDeclaredField("ready");
        ready.setAccessible(true);
        ready.set(panel,true);
        var dir=Files.createDirectories(Path.of("build/config-shots"));
        for (boolean light:new boolean[]{false,true}) {
            Lang.use(light?Lang.UKRAINIAN:Lang.ENGLISH,Lang.read(light?Lang.UKRAINIAN:Lang.ENGLISH));
            var look=Appearance.DEFAULT.withLight(light);
            for (int page=0;page<Menu.PAGE_COUNT;page++) {
                assert Menu.controlAt(page,Menu.CONFIG_X,Menu.THEME_Y)==Menu.CONFIGS;
                assert Menu.controlAt(page,Menu.THEME_X,Menu.THEME_Y)==Menu.THEME_BUTTON;
                assert Menu.controlAt(page,Menu.CONFIG_X+46,Menu.THEME_Y)==-1;
            }
            var menu=new BufferedImage(Menu.WIDTH,Menu.HEIGHT,BufferedImage.TYPE_INT_ARGB);
            Menu.paintShell(menu,look);
            Menu.paintIcon(menu,light?1:0);
            ImageIO.write(menu.getSubimage(Menu.CONFIG_X-50,15,200,100),"png",dir.resolve("header-"+light+".png").toFile());
            for (String mode:List.of("library","code","chat")) {
                panel.open(mode.equals("chat")?"Alice":"");
                panel.picked(0,0);
                if (mode.equals("code")) panel.picked(-1,0);
                panel.list.show(panel.view());
                panel.layout();
                assert dialog.height()<=dialog.textureHeight();
                assert panel.added(entry.code());
                var image=new BufferedImage(dialog.textureWidth(),dialog.textureHeight(),BufferedImage.TYPE_INT_ARGB);
                Menu.paintTrackerDialog(image,dialog,look);
                ImageIO.write(image.getSubimage(0,0,dialog.width(),dialog.height()),"png",dir.resolve(mode+"-"+light+".png").toFile());
            }
        }
        System.out.println("PASS header, library, import and chat picker in two themes");
    }
}
