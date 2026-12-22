package nova.visuals;

import java.awt.image.BufferedImage;
import java.util.Properties;

/** Targeted check for TimeWeather, CrosshairHud, SmoothUi and NotificationsHud. Run with -ea. */
public final class VisualsPackTest {
    public static void main(String[] args) {
        // 1. Time & Weather
        TimeWeather.reset();
        TimeWeather.enabled=false;
        assert !TimeWeather.overrideTime() && !TimeWeather.overrideWeather();
        TimeWeather.enabled=true;
        TimeWeather.timeMode=2; // Sunset
        assert TimeWeather.overrideTime() && TimeWeather.targetTicks()==12700L;
        TimeWeather.weatherMode=1; // Clear
        assert TimeWeather.overrideWeather() && TimeWeather.rainLevel()==0f && TimeWeather.thunderLevel()==0f;
        TimeWeather.weatherMode=3; // Thunder
        assert TimeWeather.rainLevel()==1f && TimeWeather.thunderLevel()==1f;
        assert TimeWeather.hit(TimeWeather.timeX(4),TimeWeather.TIME_Y)==TimeWeather.TIME+4;
        assert TimeWeather.hit(TimeWeather.weatherX(2),TimeWeather.WEATHER_Y)==TimeWeather.WEATHER+2;
        assert TimeWeather.drag(AuroraPanel.END) && TimeWeather.customTime==24000 && TimeWeather.timeMode==4;

        Properties p=new Properties();
        TimeWeather.save(p);
        TimeWeather.reset();
        TimeWeather.enabled=false;
        TimeWeather.load(p);
        assert TimeWeather.enabled && TimeWeather.timeMode==4 && TimeWeather.weatherMode==3 && TimeWeather.customTime==24000;

        // 2. Crosshair
        CrosshairHud.reset();
        CrosshairHud.enabled=true;
        CrosshairHud.style=1;
        CrosshairHud.custom=0x55ff99;
        assert CrosshairHud.hit(CrosshairHud.styleX(2),CrosshairHud.STYLE_Y+20)==CrosshairHud.STYLE+2;
        assert CrosshairHud.hit(Menu.optionX(3,4),CrosshairHud.TILE_Y)==CrosshairHud.CHIP+3;
        assert CrosshairHud.hit(100,CrosshairHud.COLOR_Y)==TrackerDialog.ACCENT;
        assert CrosshairHud.hit(500,CrosshairHud.COLOR_Y)==TrackerDialog.COLOR;
        assert CrosshairHud.adjust(CrosshairHud.MORE+0,2); // length 6 -> 8
        assert CrosshairHud.values[0]==8;
        CrosshairHud.save(p);
        CrosshairHud.reset();
        CrosshairHud.enabled=false;
        CrosshairHud.load(p);
        assert CrosshairHud.enabled && CrosshairHud.style==1 && CrosshairHud.custom==0x55ff99 && CrosshairHud.values[0]==8;

        // 3. Smooth UI
        SmoothUi.reset();
        SmoothUi.enabled=true;
        assert SmoothUi.hotbarActive() && SmoothUi.chatActive();
        assert SmoothUi.smoothHotbarX(100,3)==160;
        SmoothUi.onChatMessage();
        assert SmoothUi.chatOffsetY()>0f;
        assert SmoothUi.hit(SmoothUi.tileX(1)+20,SmoothUi.TILE_Y+20)==SmoothUi.CHIP+1;
        assert SmoothUi.adjust(SmoothUi.MORE+0,3) && SmoothUi.values[0]==23;
        SmoothUi.save(p);
        SmoothUi.reset();
        SmoothUi.enabled=false;
        SmoothUi.load(p);
        assert SmoothUi.enabled && SmoothUi.values[0]==23;

        // 4. Notifications
        NotificationsHud.reset();
        NotificationsHud.enabled=true;
        assert NotificationsHud.hit(Menu.optionX(2,3),NotificationsHud.TILE_Y)==NotificationsHud.CHIP+2;
        assert NotificationsHud.hit(TrackerDialog.EDIT_X+50,NotificationsHud.TEST_Y)==NotificationsHud.TEST;
        assert NotificationsHud.adjust(NotificationsHud.MORE+0,2) && NotificationsHud.values[0]==5;
        NotificationsHud.module("Crosshair",true);
        NotificationsHud.save(p);
        NotificationsHud.reset();
        NotificationsHud.enabled=false;
        NotificationsHud.load(p);
        assert NotificationsHud.enabled && NotificationsHud.values[0]==5;

        // 5. NameTag
        NameTagHud.reset();
        NameTagHud.enabled=true;
        assert NameTagHud.hit(Menu.optionX(0,4),NameTagHud.TILE_Y)==NameTagHud.CHIP;
        assert NameTagHud.hit(Menu.optionX(3,4),NameTagHud.TILE_Y)==NameTagHud.CHIP+3;
        assert NameTagHud.adjust(NameTagHud.MORE+0,2) && NameTagHud.values[0]==110;
        assert NameTagHud.drag(NameTagHud.TRACK+1,AuroraPanel.END) && NameTagHud.values[1]==100;
        NameTagHud.save(p);
        NameTagHud.reset();
        NameTagHud.enabled=false;
        NameTagHud.load(p);
        assert NameTagHud.enabled && NameTagHud.values[0]==110 && NameTagHud.values[1]==100;

        // 6. Render smoke check for all 5 dialogs + World/Players/HUD/FirstPerson pages in dark & light themes
        var dialog=new TrackerDialog();
        TrackerDialog.Widget[] widgets={
            TrackerDialog.Widget.TIME_WEATHER, TrackerDialog.Widget.CROSSHAIR,
            TrackerDialog.Widget.SMOOTH_UI, TrackerDialog.Widget.NOTIFICATIONS,
            TrackerDialog.Widget.NAMETAG
        };
        for (var w:widgets) {
            dialog.show(w);
            var buf=new BufferedImage(dialog.width(),dialog.height(),BufferedImage.TYPE_INT_ARGB);
            for (boolean light:new boolean[]{false,true})
                Menu.paintTrackerDialog(buf,dialog,new Appearance(94,0xC989FA,light));
        }
        var pageBuf=new BufferedImage(Menu.WIDTH,Menu.HEIGHT,BufferedImage.TYPE_INT_ARGB);
        for (int pg:new int[]{Menu.VISUALS,Menu.PLAYERS,Menu.FIRST_PERSON,Menu.HUD})
            Menu.paint(pageBuf,pg,-1,new Appearance(94,0xC989FA,false));

        TimeWeather.reset(); TimeWeather.enabled=false;
        CrosshairHud.reset(); CrosshairHud.enabled=false;
        SmoothUi.reset(); SmoothUi.enabled=false;
        NotificationsHud.reset(); NotificationsHud.enabled=false;
        NameTagHud.reset(); NameTagHud.enabled=false;
        System.out.println("VisualsPack OK");
    }
}
