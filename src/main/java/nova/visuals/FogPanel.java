package nova.visuals;

import java.util.Locale;
import java.util.Properties;

/** The control ranges, layout and persistent values for atmospheric fog. */
final class FogPanel {
    static volatile boolean enabled;
    static volatile int mode;
    static final String[] MODES={"Sunset","Day cycle","Custom"};
    static final String[] STOPS={"Haze","Horizon","Sunlight","Night"};
    private static final int[] DEFAULTS={0x657487,0xd48464,0xffb47c,0x233958};
    static final int[] colors=DEFAULTS.clone();
    static int defaultColor(int i) { return DEFAULTS[i]; }

    enum Param {
        DENSITY("Density",0,200,115,"%"), START("Start",0,128,13," m"),
        OPACITY("Opacity",0,100,98,"%"), BASE("Altitude",-64,320,70," m"),
        HEIGHT("Layer depth",4,192,35," m"), FALLOFF("Falloff",0,100,66,"%"),
        GLOW("Sun glow",0,200,90,"%"), WIDTH("Horizon size",5,100,48,"%"),
        WEATHER("Weather",0,100,80,"%"), VARIATION("Variation",0,100,62,"%"),
        SPEED("Wind speed",0,300,70,"%"), ANGLE("Direction",0,359,32,"°");

        final String label,key,unit;
        final int min,max,initial;
        volatile int value;
        Param(String label,int min,int max,int initial,String unit) {
            this.label=label;
            key="fog."+name().toLowerCase(Locale.ROOT);
            this.unit=unit;
            this.min=min;
            this.max=max;
            value=this.initial=initial;
        }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if(value==next) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();
    static final String[] TABS={"Atmosphere","Light & wind"};
    static final int NIGHT=3;
    static final MenuIcon[] MODE_ICONS={MenuIcon.SUNSET,MenuIcon.CLOCK,MenuIcon.BRUSH},TAB_ICONS={MenuIcon.FOG,MenuIcon.SUN};
    /** The stage with the valley comes first. */
    static final int H=1054,MODE_Y=370,COLOR_Y=472,TAB_Y=588;
    /** In the custom mode it is always day. */
    static boolean colorOn(int i) { return i!=NIGHT || mode!=2; }
    static final int MODE=3000,COLOR=3010,TAB=3020,TRACK=3030,LESS=3040,MORE=3050;
    static int rowY(int i) { return 672+64*i; }
    static int colorX(int i) { return 119+174*i; }
    static boolean track(int id) { return id>=TRACK && id<TRACK+6; }
    static int hit(double x,double y) {
        if (Math.abs(y-MODE_Y)<=34) {
            int i=Menu.segmentAt(x,32,696,MODES.length);
            return i<0?-1:MODE+i;
        }
        if (Math.abs(y-COLOR_Y)<48)
            for(int i=0;i<4;i++) if(Math.abs(x-colorX(i))<82) return colorOn(i)?COLOR+i:-1;
        if (Math.abs(y-TAB_Y)<=34) {
            int i=Menu.segmentAt(x,32,696,TABS.length);
            return i<0?-1:TAB+i;
        }
        for(int i=0;i<6;i++) {
            if(Math.abs(y-rowY(i))>27) continue;
            if(Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if(Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if(x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }
    static boolean drag(int tab,int id,double x) {
        Param p=PARAMS[tab*6+id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+(int)Math.round(t*(p.max-p.min)));
    }
    static boolean adjust(int tab,int id,int delta) {
        if(id<TRACK) return false;
        int index=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if(index>=6) return false;
        var p=PARAMS[tab*6+index];
        return p.set(p.value+delta);
    }
    static void reset() {
        mode=0;
        System.arraycopy(DEFAULTS,0,colors,0,colors.length);
        for (var p:PARAMS) p.value=p.initial;
    }
    private static int read(Properties props,String key,int fallback,int min,int max) {
        try { return Math.clamp(Integer.parseInt(props.getProperty(key)),min,max); }
        catch(NumberFormatException e) { return fallback; }
    }
    /** The fog of a config, which is not the one of the game. */
    record Settings(int mode,int[] colors,int[] values) {
        static Settings of(Properties props) {
            var colors=new int[DEFAULTS.length];
            var values=new int[PARAMS.length];
            for (int i=0;i<colors.length;i++) colors[i]=read(props,"fog.color"+i,DEFAULTS[i],0,0xffffff);
            for (var p:PARAMS) values[p.ordinal()]=read(props,p.key,p.initial,p.min,p.max);
            return new Settings(read(props,"fog.mode",0,0,MODES.length-1),colors,values);
        }
    }
    static void load(Properties props) {
        enabled=Boolean.parseBoolean(props.getProperty("fog","false"));
        mode=read(props,"fog.mode",0,0,MODES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(props,"fog.color"+i,DEFAULTS[i],0,0xffffff);
        for(var p:PARAMS) p.value=read(props,p.key,p.initial,p.min,p.max);
    }
    static void save(Properties props) {
        props.setProperty("fog",Boolean.toString(enabled));
        props.setProperty("fog.mode",Integer.toString(mode));
        for(int i=0;i<colors.length;i++) props.setProperty("fog.color"+i,Integer.toString(colors[i]));
        for(var p:PARAMS) props.setProperty(p.key,Integer.toString(p.value));
    }
}
