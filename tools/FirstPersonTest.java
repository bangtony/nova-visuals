package nova.visuals;

import java.util.Properties;

/** Only the First Person navigation, controls, search and persisted choices. Run with -ea. */
public final class FirstPersonTest {
    public static void main(String[] args) {
        int page=Menu.FIRST_PERSON;
        assert Menu.adjacentPage(Menu.PLAYERS,1)==page;
        assert Menu.adjacentPage(page,1)==Menu.HUD;
        assert Menu.activeLink(Menu.VISUALS,page) && Menu.activeLink(page,page);
        assert Menu.rowCount(Menu.PLAYERS)==1 && Menu.rowCount(page)==3;
        String[] titles={"Block Outline","Player Arrows","Crosshair"};
        for (int i=0;i<titles.length;i++) {
            int x=Menu.switchX(i), y=Menu.cellY(i);
            assert titles[i].equals(Menu.featureAt(page,x,y+Menu.SWITCH_Y).title());
            assert Menu.switchIndex(Menu.controlAt(page,x,y+Menu.SWITCH_Y))==i;
            assert Menu.gearIndex(Menu.controlAt(page,Menu.actionX(i)+50,y+Menu.ACTION_Y))==i;
            var search=new MenuSearch();
            search.insert(titles[i],1L);
            var hit=search.results.getFirst();
            assert hit.page()==page && hit.index()==i && hit.cell()==i;
        }

        // The cosmetics are only in the Studio.
        for (int i=0;i<Studio.NAMES.length;i++) {
            var search=new MenuSearch();
            search.insert(Studio.NAMES[i],1L);
            var hit=search.results.getFirst();
            assert hit.studio() && hit.index()==i+1 && hit.icon()==Studio.ICONS[i];
            assert Menu.iconOf(Studio.NAMES[i])==Studio.ICONS[i];
        }

        Properties p=new Properties();
        MenuState state=new MenuState();
        p.setProperty("menu.page",Integer.toString(Menu.PLAYERS));
        p.setProperty("menu.dialog","HANDS");
        state.load(p);
        assert state.page()==Menu.STUDIO;
        p.setProperty("menu.dialog","");
        state.load(p);
        assert state.page()==Menu.PLAYERS;

        BlockOutline.load(p);
        assert !BlockOutline.enabled && BlockOutline.custom==-1;
        for (int color:new int[]{0,0x5cddff,0xffffff,-1}) {
            BlockOutline.enabled=true;
            BlockOutline.custom=color;
            BlockOutline.save(p);
            BlockOutline.enabled=false;
            BlockOutline.custom=1;
            BlockOutline.load(p);
            assert BlockOutline.enabled && BlockOutline.custom==color;
        }
        System.out.println("First Person OK");
    }
}
