package nova.visuals;

import java.util.Properties;

/** Client-side time-of-day lock and weather override (Visuals -> World). */
public final class TimeWeather {
    static final String[] TIME_MODES={"Server","Day","Sunset","Night","Custom"};
    static final String[] WEATHER_MODES={"Server","Clear","Rain","Thunder"};
    private static final long[] PRESET_TICKS={0L,1000L,12700L,18000L,6000L};

    static final int DIALOG_H=442, TIME_Y=150, WEATHER_Y=252, SLIDER_Y=358;
    static final int TIME=7100, WEATHER=7110, TRACK=7120, LESS=7130, MORE=7140;

    static volatile boolean enabled;
    static volatile int timeMode;     // 0=Server, 1=Day, 2=Sunset, 3=Night, 4=Custom
    static volatile int weatherMode;  // 0=Server, 1=Clear, 2=Rain, 3=Thunder
    static volatile int customTime=6000;

    private TimeWeather() {}

    static int timeX(int i) { return 102+139*i; }
    static int weatherX(int i) { return 119+174*i; }
    static boolean isTrack(int id) { return id==TRACK; }

    public static boolean overrideTime() { return enabled && timeMode>0; }
    public static long targetTicks() {
        return timeMode==4?customTime:PRESET_TICKS[Math.clamp(timeMode,0,PRESET_TICKS.length-1)];
    }

    public static boolean overrideWeather() { return enabled && weatherMode>0; }
    public static float rainLevel() { return weatherMode>=2?1f:0f; }
    public static float thunderLevel() { return weatherMode==3?1f:0f; }

    static String formattedTime() {
        int ticks=Math.floorMod((int)targetTicks()+6000,24000);
        int hour=ticks/1000;
        int min=(ticks%1000)*60/1000;
        return String.format("%02d:%02d",hour,min);
    }

    static int hit(double x,double y) {
        if (Math.abs(y-TIME_Y)<=31) {
            for (int i=0;i<TIME_MODES.length;i++) if (Math.abs(x-timeX(i))<67) return TIME+i;
        }
        if (Math.abs(y-WEATHER_Y)<=31) {
            for (int i=0;i<WEATHER_MODES.length;i++) if (Math.abs(x-weatherX(i))<83) return WEATHER+i;
        }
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
