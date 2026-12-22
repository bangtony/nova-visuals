package nova.visuals;

/** Check targeting against the same coordinates used by the animated menu. */
public final class MenuGridTest {
    public static void main(String[] args) {
        for (int page:new int[]{Menu.VISUALS,Menu.PLAYER,Menu.PLAYERS,Menu.COMBAT,Menu.SETTINGS}) {
            for (int i=0;i<3;i++) {
                int x=Menu.switchX(i), y=Menu.cellY(i)+Menu.SWITCH_Y;
                assert Menu.cellY(i)==Menu.ROW_TOP;
                assert Menu.featureAt(page,Menu.cellX(i),y)==null;
                if (i>=Menu.rowCount(page)) {
                    assert Menu.featureAt(page,x,y)==null;
                    assert Menu.controlAt(page,x,y)==-1;
                    continue;
                }
                assert Menu.featureAt(page,x,y)!=null;
                assert Menu.cellAt(page,x,y)==i;
                assert Menu.controlAt(page,Menu.cellX(i)+65,y)==-1;
                int action=Menu.controlAt(page,Menu.actionX(i)+150,Menu.cellY(i)+Menu.ACTION_Y);
                if (page==Menu.VISUALS) {
                    assert Menu.worldRow(x,y)==i && Menu.worldRow(x,y+70)==-1;
                    assert action==Menu.worldGear(i);
                } else if (page==Menu.SETTINGS) {
                    assert action==new int[]{Menu.SIZE_CONTROL,Menu.PALETTE,Menu.BLUR}[i];
                } else {
                    assert Menu.switchIndex(Menu.controlAt(page,x,y))==i;
                    assert action==new int[]{Menu.GEAR,Menu.ARMOR_GEAR,Menu.POTION_GEAR}[i];
                }
                int index=page==Menu.SETTINGS && i==2?3:i;
                var hit=new MenuSearch.Hit(page,index,"","");
                assert hit.cell()==i && hit.top()==Menu.cellY(i);
            }
        }
        for (int i=0;i<=100;i++) {
            double x=Menu.SLIDER_X+Menu.SLIDER_W*i/100.;
            assert Math.abs(Menu.sizeAt(x)-(70+i*.3))<=.500001;
            assert Menu.blurAt(x+2*Menu.CELL_W)==i;
        }
        System.out.println("Grid OK: controls, blank cells, tooltips, highlights, sliders");
    }
}
