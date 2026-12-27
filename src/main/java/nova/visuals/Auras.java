package nova.visuals;

import java.util.Locale;
import java.util.Properties;

/** Settings for the local player's stationary and moving aura. */
final class Auras {
    static final String[] STYLES={"Eclipse","Inferno","Sanctum","Tempest","Sakura","Aegis","Nocturne","Shards","Rift"};
    static final int NOCTURNE=6, SHARDS=7, RIFT=8;
    private static final int[] DEFAULTS={0x53e5ff,0xb977ff,0xffd45e,0xff3854,0x60ffcc,0x4691ff,
                                         0x80eaff,0x684aff,0xffdfec,0xff4184,0x44ffe5,0x147aff,
                                         0x020001,0x1a0202,0xff8167,0xff1746,0xff85ad,0xe81553};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled;
    static volatile int style;
    static int color(int stop) { return colors[2*style+stop]; }
    static int swatch(int i,int stop) { return colors[2*i+stop]; }
    static void color(int stop,int rgb) { colors[2*style+stop]=rgb&0xffffff; }
    /** The color of the light. Bats are nearly black, so their light has the bright shade of the wings. */
    static int light(int i,int stop) { return light(i,swatch(i,0),swatch(i,1),stop); }
    static int light(int i,int core,int edge,int stop) {
        if (i!=NOCTURNE) return stop==0?core:edge;
        int rgb=edge,top=Math.max(rgb>>16&255,Math.max(rgb>>8&255,rgb&255));
        if (top==0 || top>=0xb0) return rgb;
        return (rgb>>16&255)*0xb0/top<<16|(rgb>>8&255)*0xb0/top<<8|(rgb&255)*0xb0/top;
    }
    static int defaultColor(int stop) { return DEFAULTS[2*style+stop]; }

    enum Param {
        RADIUS("Radius",65,160,100), SPEED("Speed",0,300,100),
        OPACITY("Opacity",0,100,90), GLOW("Glow",0,200,100),
        LIGHT("Light on blocks",0,200,100);

        final String label,key;
        final int min,max,initial;
        volatile int value;
        Param(String label,int min,int max,int initial) {
            this.label=label;
            key="auras."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.initial=value=initial;
        }
        boolean set(int v) {
            int next=Math.clamp(v,min,max);
            if (next==value) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();
    static void reset() {
        for(int i=0;i<2;i++) color(i,defaultColor(i));
        for(Param p:PARAMS) p.set(p.initial);
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("auras","false"));
        style=Math.clamp(read(values,"auras.style",0),0,STYLES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"auras.color."+i,DEFAULTS[i])&0xffffff;
        for(Param p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch(NumberFormatException ignored) { return fallback; }
    }
    static void save(Properties values) {
        values.setProperty("auras",Boolean.toString(enabled));
        values.setProperty("auras.style",Integer.toString(style));
        for(int i=0;i<colors.length;i++) values.setProperty("auras.color."+i,Integer.toString(colors[i]));
        for(Param p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
