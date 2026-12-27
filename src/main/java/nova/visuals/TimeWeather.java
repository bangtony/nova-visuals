package nova.visuals;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

/**
 * The time of the day and the weather (Visuals -> World). The time changes only the picture. The weather also changes what
 * one hears, and a local world really gets it.
 */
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
    static final int WEATHER_TICKS=5000;
    static int shownTicks(int mode) { return mode==4?customTime:PICTURE_TICKS[mode]; }
    static boolean isTrack(int id) { return id==TRACK; }

    // The studio for shader packs shows the same place at other times of the day.
    public static boolean overrideTime() { return enabled && timeMode>0 || WorldShader.overrideTime(); }
    public static long targetTicks() {
        if (WorldShader.overrideTime()) return WorldShader.targetTicks();
        return timeMode==4?customTime:PRESET_TICKS[Math.clamp(timeMode,0,PRESET_TICKS.length-1)];
    }

    public static boolean overrideWeather() { return enabled && weatherMode>0 || WorldShader.overrideTime(); }
    public static float rainLevel() { return WorldShader.overrideTime()?WorldShader.rainLevel():weatherMode>=2?1f:0f; }
    public static float thunderLevel() { return WorldShader.overrideTime()?WorldShader.thunderLevel():weatherMode==3?1f:0f; }

    // ---- The weather of a local world ----
    /** What the world had before the choice. */
    private record Kept(MinecraftServer server,int clear,int rain,int thunder,boolean raining,boolean thundering) {}
    private static volatile Kept kept;
    private static MinecraftServer world;
    private static int applied,ticks;
    private static boolean silent;

    static void tick(Minecraft game) {
        var server=game.level==null?null:game.getSingleplayerServer();
        int wanted=server!=null && enabled?weatherMode:0;
        // The world goes on with its own weather, so look again every second.
        if (server!=world || wanted!=applied || wanted>0 && ++ticks%20==0) {
            world=server;
            applied=wanted;
            if (server==null) kept=null;
            else server.execute(()->apply(server,wanted));
        }
        boolean clear=weatherMode==1 && enabled && game.level!=null;
        if (clear!=silent) {
            silent=clear;
            // The last drops would be heard for some seconds more.
            if (clear) game.getSoundManager().stop(null,SoundSource.WEATHER);
        }
    }
    /** Gives the world its own weather back. */
    static void release() {
        var server=world;
        if (server!=null && applied>0) server.execute(()->apply(server,0));
        world=null;
        applied=0;
    }
    private static void apply(MinecraftServer server,int mode) {
        var weather=server.getWeatherData();
        var before=kept;
        if (before!=null && before.server!=server) before=null;
        if (mode==0) {
            kept=null;
            if (before==null) return;
            weather.setClearWeatherTime(before.clear);
            weather.setRainTime(before.rain);
            weather.setThunderTime(before.thunder);
            weather.setRaining(before.raining);
            weather.setThundering(before.thundering);
            return;
        }
        boolean rain=mode>1,thunder=mode>2;
        if (weather.isRaining()==rain && weather.isThundering()==thunder) return;
        if (before==null) kept=new Kept(server,weather.getClearWeatherTime(),weather.getRainTime(),weather.getThunderTime(),
                weather.isRaining(),weather.isThundering());
        server.setWeatherParameters(rain?0:24000,rain?12000:0,rain,thunder);
    }

    // ---- The sound of a server ----
    private static final class Storm {
        static final VarHandle LEVEL;
        static {
            try { LEVEL=MethodHandles.privateLookupIn(Level.class,MethodHandles.lookup()).findVarHandle(Level.class,"thunderLevel",float.class); }
            catch(ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
        }
        /** A server also strikes with lightning when somebody wins a fight. That one belongs to the game and stays. */
        static boolean real() {
            var level=Minecraft.getInstance().level;
            return level!=null && (float)LEVEL.get(level)>0;
        }
    }
    /** A sound of the weather that is not chosen. */
    static boolean hides(SoundInstance sound) {
        if (sound.getSource()!=SoundSource.WEATHER) return false;
        var id=sound.getIdentifier();
        if (id.equals(SoundEvents.WEATHER_RAIN.location()) || id.equals(SoundEvents.WEATHER_RAIN_ABOVE.location())) return weatherMode==1;
        return weatherMode<3 && (id.equals(SoundEvents.LIGHTNING_BOLT_THUNDER.location())
                || id.equals(SoundEvents.LIGHTNING_BOLT_IMPACT.location())) && Storm.real();
    }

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
