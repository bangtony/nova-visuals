package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Broken glass settings. Each style keeps its own palette. */
final class Shatter {
    static final int CRYSTAL=0, PRISM=1, MOLTEN=2, DISPERSION=3, QUANTUM=4, SINGULARITY=5, RIFT=6, VERDICT=7;
    /** As many as one uniform block can carry. */
    static final int MAX_SHARDS=200;
    static final String[] STYLES={"Crystal","Prism","Molten","Dispersion","Quantum","Singularity","Rift","Verdict"};
    private static final int[] DEFAULTS={0xeaf6ff,0x5cb4ff, 0xffffff,0xb07cff, 0xffd98a,0xff4d14, 0xff956e,0xff153c, 0x9dffff,0x7654ff, 0xffe6aa,0xff682f, 0xd7ffff,0x7651ff, 0xfff0ae,0xff481c};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled,playersOnly;
    static volatile int style;
    static int swatch(int type,int stop) { return colors[2*type+stop]; }
    static int color(int stop) { return swatch(style,stop); }
    static void color(int stop,int rgb) { colors[2*style+stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[2*style+stop]; }

    enum Param {
        SHARDS("Shards",60,MAX_SHARDS,10,160,""),
        FORCE("Burst force",0,250,5,100,"%"),
        SPEED("Speed",25,200,5,100,"%"),
        LIFETIME("Cracks last",5,60,5,30," s"),
        FALL("Shards last",1,8,1,3," s"),
        GLOW("Glow",0,200,5,100,"%"),
        LIGHT("Light on blocks",0,200,5,100,"%"),
        SOUND("Kill sound",0,100,5,45,"%");

        final String label,key,unit;
        final int min,max,step,initial;
        volatile int value;
        Param(String label,int min,int max,int step,int initial,String unit) {
            this.label=label;
            this.key="shatter."+name().toLowerCase(Locale.ROOT);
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
    static final int COLORS=AuraPanel.COLORS, TARGET_Y=COLORS+96, HEIGHT=TARGET_Y+68+64*PARAMS.length-14;
    static int rowY(int index) { return TARGET_Y+68+64*index; }
    private static final int FIRST_ROW=4;
    private static int columns(int i) { return i<FIRST_ROW?FIRST_ROW:STYLES.length-FIRST_ROW; }
    static int tileW(int i) { return Menu.optionW(columns(i)); }
    static int tileX(int i) { return Menu.optionX(i%FIRST_ROW,columns(i)); }
    static int tileY(int i) { return AuraPanel.tileY(i<FIRST_ROW?0:3); }
    static int hit(double x,double y) {
        for(int i=0;i<STYLES.length;i++)
            if(Math.abs(y-tileY(i))<124 && Math.abs(x-tileX(i))<tileW(i)/2.) return STYLE+i;
        if(Math.abs(y-TARGET_Y)<=30) {
            for(int i=0;i<2;i++) if(Math.abs(x-JumpPulse.triggerX(i))<110) return MODE+i;
        }
        return AuraPanel.hit(x,y,0,COLORS,rowY(0),PARAMS.length);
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
        enabled=Boolean.parseBoolean(values.getProperty("shatter","false"));
        playersOnly=Boolean.parseBoolean(values.getProperty("shatter.playersOnly","false"));
        style=Math.clamp(read(values,"shatter.style",CRYSTAL),0,STYLES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"shatter.color."+i,DEFAULTS[i])&0xffffff;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("shatter",Boolean.toString(enabled));
        values.setProperty("shatter.playersOnly",Boolean.toString(playersOnly));
        values.setProperty("shatter.style",Integer.toString(style));
        for(int i=0;i<colors.length;i++) values.setProperty("shatter.color."+i,Integer.toString(colors[i]));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
