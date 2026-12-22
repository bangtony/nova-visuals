package nova.visuals;

import java.util.Properties;

/** Client-side time-of-day lock and weather override (Visuals -> World). */
public final class TimeWeather {
    static final String[] TIME_MODES={"Default","Day","Sunset","Night","Custom"};
    static final String[] WEATHER_MODES={"Default","Clear","Rain","Thunder"};
    private static final long[] PRESET_TICKS={0L,1000L,12700L,18000L,6000L};

    /** Tops of the two rows with landscapes. Each has a heading, and the slider belongs to the time. */
    static final int TIME_Y=154, SLIDER_Y=354, WEATHER_Y=458, TILE_H=160, ART_H=112, DIALOG_H=646;
    static final int TIME_W=130, WEATHER_W=165;
    static final int TIME=7100, WEATHER=7110, TRACK=7120, LESS=7130, MORE=7140;

    static volatile boolean enabled;
    static volatile int timeMode;     // 0=as the server has it, 1=Day, 2=Sunset, 3=Night, 4=Custom
    static volatile int weatherMode;  // 0=as the server has it, 1=Clear, 2=Rain, 3=Thunder
    static volatile int customTime=6000;

    private TimeWeather() {}

    /** Left sides of the tiles. */
    static int timeX(int i) { return 32+(696-TIME_W)*i/(TIME_MODES.length-1); }
    static int weatherX(int i) { return 32+(696-WEATHER_W)*i/(WEATHER_MODES.length-1); }
    // A little off the real presets, where the sun stands too low for a small picture.
    private static final int[] PICTURE_TICKS={0,3500,11800,18000};
    /** The time on a picture. The server's own time gets no sky, because nobody knows it in advance. */
    static int shownTicks(int mode) { return mode==4?customTime:PICTURE_TICKS[mode]; }
    static boolean isTrack(int id) { return id==TRACK; }

    public static boolean overrideTime() { return enabled && timeMode>0; }
    public static long targetTicks() {
        return timeMode==4?customTime:PRESET_TICKS[Math.clamp(timeMode,0,PRESET_TICKS.length-1)];
    }

    public static boolean overrideWeather() { return enabled && weatherMode>0; }
    public static float rainLevel() { return weatherMode>=2?1f:0f; }
    public static float thunderLevel() { return weatherMode==3?1f:0f; }

    static String formatted(int time) {
        int ticks=Math.floorMod(time+6000,24000);
        int hour=ticks/1000;
        int min=(ticks%1000)*60/1000;
        return String.format("%02d:%02d",hour,min);
    }

    static int hit(double x,double y) {
        if (y>=TIME_Y && y<TIME_Y+TILE_H)
            for (int i=0;i<TIME_MODES.length;i++) if (x>=timeX(i) && x<timeX(i)+TIME_W) return TIME+i;
        if (y>=WEATHER_Y && y<WEATHER_Y+TILE_H)
            for (int i=0;i<WEATHER_MODES.length;i++) if (x>=weatherX(i) && x<weatherX(i)+WEATHER_W) return WEATHER+i;
        if (Math.abs(y-SLIDER_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        return -1;
    }

    static boolean setCustom(int next) {
        next=Math.clamp(next,0,24000);
        if (customTime==next && timeMode==4) return false;
        customTime=next;
        timeMode=4;
        return true;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setCustom((int)Math.round(t*96)*250);
    }

    static boolean adjust(int delta) {
        return setCustom(customTime+delta*250);
    }

    static void reset() {
        timeMode=0;
        weatherMode=0;
        customTime=6000;
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("timeWeather","false"));
        timeMode=read(p,"timeWeather.timeMode",0,0,TIME_MODES.length-1);
        weatherMode=read(p,"timeWeather.weatherMode",0,0,WEATHER_MODES.length-1);
        customTime=read(p,"timeWeather.customTime",6000,0,24000);
    }

    static void save(Properties p) {
        p.setProperty("timeWeather",Boolean.toString(enabled));
        p.setProperty("timeWeather.timeMode",Integer.toString(timeMode));
        p.setProperty("timeWeather.weatherMode",Integer.toString(weatherMode));
        p.setProperty("timeWeather.customTime",Integer.toString(customTime));
    }
}
