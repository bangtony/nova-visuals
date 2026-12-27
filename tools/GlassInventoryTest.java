package nova.visuals;

import java.util.Properties;

/** Run with -ea and the client classpath. The screen, HUD inventory and hotbar have separate switches. */
public final class GlassInventoryTest {
    public static void main(String[] args) {
        var panel=Panels.GLASS_INVENTORY;
        var settings=new Properties();
        settings.setProperty("inventory","true");
        settings.setProperty("hotbar","true");
        panel.load(settings);
        assert !panel.enabled && panel.tint().custom==-1;
        settings.setProperty("glass_inventory","true");
        settings.setProperty("glass_inventory.color","123456");
        settings.setProperty("glass_inventory.radius","10");
        panel.load(settings);
        assert panel.enabled && panel.tint().rgb()==123456;
        var saved=new Properties();
        panel.save(saved);
        assert saved.getProperty("glass_inventory.radius").equals("10");
        assert !saved.containsKey("inventory") && !saved.containsKey("hotbar");
        panel.reset();
        assert panel.tint().custom==-1;
        panel.load(saved);
        assert panel.enabled && panel.tint().rgb()==123456;

        int page=Panels.page(panel.widget);
        assert Menu.rowCount(page)<=15;
        for (int language=0;language<Lang.CODES.length;language++) {
            Lang.use(language,Lang.read(language));
            if (language!=Lang.ENGLISH) {
                assert !Lang.of(panel.title).equals(panel.title);
                assert !Lang.of(panel.description).equals(panel.description);
            }
            var search=new MenuSearch();
            search.insert(Lang.of(panel.title),System.nanoTime());
            var hit=search.results.getFirst();
            assert hit.page()==page && hit.name().equals(panel.title);
            int row=hit.cell();
            int toggle=Menu.controlAt(page,Menu.switchX(row),Menu.cellY(row)+Menu.SWITCH_Y);
            assert Menu.switchIndex(toggle)==row;
            int gear=Menu.controlAt(page,Menu.actionX(row)+100,Menu.cellY(row)+Menu.ACTION_Y);
            assert Menu.gearTarget(page,gear)==panel.widget;
        }
    }
}
