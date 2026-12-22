package nova.visuals;

import java.util.Properties;

/** Keep only the menu location, never a reference to a screen, level or player. */
final class MenuState {
    private final Properties data=new Properties();
    private java.util.List<Integer> shortcutDraft;

    void load(Properties p) {
        data.clear();
        for(String key:p.stringPropertyNames())
            if(key.startsWith("menu.")) data.setProperty(key,p.getProperty(key));
    }
    void save(Properties p) { p.putAll(data); }
    private int number(String key,int fallback) {
        try { return Integer.parseInt(data.getProperty("menu."+key)); }
        catch(NumberFormatException e) { return fallback; }
    }
    private void put(String key,int value) { data.setProperty("menu."+key,Integer.toString(value)); }
    int page() {
        int page=number("page",Menu.VISUALS);
        if (page==Menu.PLAYER && switch(data.getProperty("menu.dialog","")) {
            case "INVENTORY","ARMOR","POTIONS" -> true;
            default -> false;
        }) return Menu.HUD;
        if (page==Menu.PLAYERS && "HANDS".equals(data.getProperty("menu.dialog"))) return Menu.FIRST_PERSON;
        return page>=0 && page<Menu.LINK_COUNT?Menu.pageFor(page):Menu.VISUALS;
    }

    void remember(int page,TrackerDialog panel,ColorPicker picker,ShortcutDialog keyboard) {
        put("page",page);
        data.setProperty("menu.dialog",panel.isOpen()?panel.widget().name():keyboard.open?"SHORTCUT":"");
        shortcutDraft=keyboard.open?java.util.List.copyOf(keyboard.selected):null;
        if(panel.isOpen()) {
            put("left",panel.savedX());
            put("top",panel.savedY());
            put("auroraTab",panel.auroraTab);
            put("fogTab",panel.fogTab);
        }
        if (keyboard.open) {
            put("keyboardX",keyboard.savedX());
            put("keyboardY",keyboard.savedY());
        }
        put("pickerMoved",picker.moved()?1:0);
        put("pickerX",picker.savedX());
        put("pickerY",picker.savedY());
        put("pickerStop",picker.open?picker.stop:-2);
    }

    void restore(TrackerDialog panel,ColorPicker picker,ShortcutDialog keyboard,Appearance style) {
        int px=number("pickerX",-1),py=number("pickerY",-1);
        // Older profiles used (-1,-1) for automatic placement.
        if(number("pickerMoved",px>=0 && py>=0?1:0)==1) picker.position(px,py);
        String dialog=data.getProperty("menu.dialog","");
        int stop=number("pickerStop",-2);
        if(page()==Menu.SETTINGS) {
            if(dialog.equals("SHORTCUT")) {
                keyboard.show(shortcutDraft==null?MenuKey.current():shortcutDraft);
                keyboard.position(number("keyboardX",keyboard.savedX()),number("keyboardY",keyboard.savedY()));
            }
            else if(dialog.equals("UI_SOUNDS")) {
                panel.restore(TrackerDialog.Widget.UI_SOUNDS,number("left",695),number("top",192),0);
            }
            else if(stop==-1) picker.show(style.accent());
            return;
        }
        if(dialog.isEmpty()) return;
        TrackerDialog.Widget widget;
        try { widget=TrackerDialog.Widget.valueOf(dialog); }
        catch(IllegalArgumentException invalid) { return; }
        int owner=switch(widget) {
            case SKY,PARTICLES,FOG,TIME_WEATHER -> Menu.VISUALS;
            case ENEMY,CONSTELLATIONS,SHATTER,PEARL -> Menu.COMBAT;
            case INVENTORY,ARMOR,POTIONS,MINIMAP,WATERMARK,SMOOTH_UI,NOTIFICATIONS -> Menu.HUD;
            case TRAILS,AURAS,JUMP_PULSE,NAMETAG,WINGS -> Menu.PLAYERS;
            case HANDS,OUTLINE,ARROWS,CROSSHAIR -> Menu.FIRST_PERSON;
            case UI_SOUNDS -> Menu.SETTINGS;
            case STUDIO -> Menu.STUDIO;
        };
        if(page()!=owner && !(page()==Menu.STUDIO && Studio.of(widget)>=0)) return;
        panel.restore(widget,number("left",695),number("top",192),number("auroraTab",0));
        panel.fogTab=Math.clamp(number("fogTab",0),0,1);
        if((panel.outline() || panel.arrows() || panel.pearl() || panel.crosshair()) && stop==0
                || panel.fog() && stop>=0 && stop<FogPanel.colors.length
                || panel.playerEffect() && (stop==0 || stop==1)
                || panel.effect()!=null && stop==-1
                || panel.aurora() && stop>=0 && stop<Aurora.colors.length)
            picker.showFor(panel,stop);
    }
}
