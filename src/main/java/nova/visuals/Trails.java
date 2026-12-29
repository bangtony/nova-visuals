package nova.visuals;

import java.util.Locale;
import java.util.Properties;

/** Local-player trail settings. Times are in milliseconds, height is in hundredths of a block. */
final class Trails {
    // Persisted indices also identify the geometry in player_trails.vsh.
    static final int VOLT=4, SAKURA=5, ECHO=6, PRISM=7, LUNA=8;
    static final int CUBES=9, CHAIN=10, ATOM=11, BLADES=12, PLANES=13, RIFT=14, BUBBLES=15, FERROFLUID=16;
    static final String[] STYLES={"Ribbon","Helix","Sparks","Wave","Volt","Sakura","Echo","Prism","Luna",
            "Cubes","Chain","Atom","Blades","Planes","Rift","Bubbles","Ferrofluid"};
    static final String[] MODES={"Solid","Gradient","Rainbow"};
    private static final int START=0x57ECFF, END=0xB475FF;
    static volatile boolean enabled, solid, rainbow;
    static volatile int style, startColor=START, endColor=END;

    enum Param {
        LENGTH("Lifetime",200,3000,50,1100),
        WIDTH("Width",10,200,5,100),
        HEIGHT("Height",0,180,5,90),
        OPACITY("Opacity",0,100,1,85),
        GLOW("Glow",0,200,5,90),
        SPEED("Speed",0,300,5,100),
        TWIST("Twist",0,200,5,100),
        DENSITY("Density",10,200,5,100);

        final String label, key;
        final int min,max,step,initial;
        private volatile int value;
        Param(String label,int min,int max,int step,int initial) {
            this.label=label;
            this.key="trails."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.step=step;
            this.value=this.initial=initial;
        }
        int get() { return value; }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if (next==value) return false;
            value=next;
            return true;
        }
        String display() {
            if (this==LENGTH) return String.format(Locale.ROOT,"%.2f s",value*.001);
            if (this==HEIGHT) return String.format(Locale.ROOT,"%.2f m",value*.01);
            return value+"%";
        }
    }
    static final Param[] PARAMS=Param.values();
    static int mode() { return rainbow?2:solid?0:1; }
    static void mode(int next) { solid=next==0; rainbow=next==2; }
    static int end() { return solid?startColor:endColor; }
    static int color(int stop) { return stop==0?startColor:endColor; }
    static void color(int stop,int rgb) {
        if (stop==0) startColor=rgb&0xFFFFFF;
        else endColor=rgb&0xFFFFFF;
    }
    static int defaultColor(int stop) { return stop==0?START:END; }
    static void reset() {
        style=0;
        mode(1);
        startColor=START;
        endColor=END;
        for (var param:PARAMS) param.set(param.initial);
    }
    private static int read(Properties values,String key,int fallback,int min,int max) {
        try { return Math.clamp(Integer.parseInt(values.getProperty(key)),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("trails","false"));
        style=read(values,"trails.style",0,0,STYLES.length-1);
        mode(read(values,"trails.mode",1,0,MODES.length-1));
        startColor=read(values,"trails.start",START,0,0xFFFFFF);
        endColor=read(values,"trails.end",END,0,0xFFFFFF);
        for (var param:PARAMS) param.set(read(values,param.key,param.initial,param.min,param.max));
    }
    static void save(Properties values) {
        values.setProperty("trails",Boolean.toString(enabled));
        values.setProperty("trails.style",Integer.toString(style));
        values.setProperty("trails.mode",Integer.toString(mode()));
        values.setProperty("trails.start",Integer.toString(startColor));
        values.setProperty("trails.end",Integer.toString(endColor));
        for (var param:PARAMS) values.setProperty(param.key,Integer.toString(param.get()));
    }
}
