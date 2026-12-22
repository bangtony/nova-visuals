package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Fight constellation settings. Each style keeps its own palette. */
final class Constellations {
    static final int ASTRAL=0, NEBULA=1, ZODIAC=2;
    static final String[] STYLES={"Astral","Nebula","Zodiac"};
    private static final int[] DEFAULTS={0xcfe6ff,0x4f86ff, 0xffc4ee,0x9a45ff, 0xffe3a1,0xff9a2e};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled,playersOnly;
    static volatile int style;
    static int swatch(int type,int stop) { return colors[2*type+stop]; }
    static int color(int stop) { return swatch(style,stop); }
    static void color(int stop,int rgb) { colors[2*style+stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[2*style+stop]; }

    enum Param {
        SIZE("Size",50,200,5,100,"%"),
        STARS("Stars",5,ConstellationFigure.MAX_STARS,1,14,""),
        LIFETIME("Lifetime",3,60,1,20," s"),
        SPEED("Speed",25,250,5,100,"%"),
        GLOW("Glow",0,200,5,100,"%"),
        LIGHT("Light on blocks",0,200,5,100,"%"),
        OPACITY("Opacity",0,100,1,100,"%");

        final String label,key,unit;
        final int min,max,step,initial;
        volatile int value;
        Param(String label,int min,int max,int step,int initial,String unit) {
            this.label=label;
            this.key="constellations."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.step=step;
            this.unit=unit;
            this.initial=value=initial;
        }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if(next==value) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();
    // The gallery has one row, so everything below it moves up by a row of tiles.
    static final int COLORS=AuraPanel.COLORS-260, TARGET_Y=COLORS+96, HEIGHT=TARGET_Y+68+64*PARAMS.length-14;
    static int rowY(int index) { return TARGET_Y+68+64*index; }
    static int hit(double x,double y) {
        if(Math.abs(y-TARGET_Y)<=30) {
            for(int i=0;i<2;i++) if(Math.abs(x-JumpPulse.triggerX(i))<110) return MODE+i;
        }
        return AuraPanel.hit(x,y,STYLES.length,COLORS,rowY(0),PARAMS.length);
    }
    static boolean drag(int id,double x) {
        var p=PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+p.step*(int)Math.round(t*(p.max-p.min)/p.step));
    }
    static boolean adjust(int id,int direction) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if(i<0 || i>=PARAMS.length) return false;
        var p=PARAMS[i];
        return p.set(p.value+direction*p.step);
    }
    static boolean select(int id) {
        if(id==RESET) {
            playersOnly=false;
            for(int i=0;i<2;i++) color(i,defaultColor(i));
            for(var p:PARAMS) p.set(p.initial);
        } else if(id==MODE || id==MODE+1) {
            playersOnly=id==MODE+1;
        } else if(id==SWAP) {
            int first=color(0);
            color(0,color(1));
            color(1,first);
        } else if(id>=STYLE && id<STYLE+STYLES.length) style=id-STYLE;
        else return false;
        return true;
    }

    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch(NumberFormatException ignored) { return fallback; }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("constellations","false"));
        playersOnly=Boolean.parseBoolean(values.getProperty("constellations.playersOnly","false"));
        style=Math.clamp(read(values,"constellations.style",ASTRAL),0,STYLES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"constellations.color."+i,DEFAULTS[i])&0xffffff;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("constellations",Boolean.toString(enabled));
        values.setProperty("constellations.playersOnly",Boolean.toString(playersOnly));
        values.setProperty("constellations.style",Integer.toString(style));
        for(int i=0;i<colors.length;i++) values.setProperty("constellations.color."+i,Integer.toString(colors[i]));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
