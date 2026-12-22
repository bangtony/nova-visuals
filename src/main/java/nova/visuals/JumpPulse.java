package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Jump effects share motion controls and keep separate palettes. */
final class JumpPulse {
    static final String[] STYLES={"Ripple","Mosaic","Solar","Vortex","Lotus","Runes"};
    private static final int[] DEFAULTS={0x47f4ff,0x9e6bff,0x6affc7,0x1daaff,0xffeb87,0xff4873,
            0x5ffff3,0x425dff,0xffd3e7,0xff3896,0xffe198,0xab71ff};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled,landing;
    private static final int MOSAIC=1;
    static volatile int style=MOSAIC;
    static int swatch(int type,int stop) { return colors[2*type+stop]; }
    static int color(int stop) { return swatch(style,stop); }
    static void color(int stop,int rgb) { colors[2*style+stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[2*style+stop]; }

    enum Param {
        RADIUS("Radius",1,10,1,5," m"),
        SPEED("Speed",25,250,5,100,"%"),
        WAVES("Waves",1,3,1,2,""),
        WIDTH("Width",25,200,5,100,"%"),
        GLOW("Glow",0,200,5,100,"%"),
        OPACITY("Opacity",0,100,1,90,"%");

        final String label,key,unit;
        final int min,max,step,initial;
        volatile int value;
        Param(String label,int min,int max,int step,int initial,String unit) {
            this.label=label;
            this.key="jumpPulse."+name().toLowerCase(Locale.ROOT);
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
    static final int TRIGGER_Y=AuraPanel.COLORS+96, HEIGHT=TRIGGER_Y+68+64*PARAMS.length-14;
    static int triggerX(int index) { return 398+220*index; }
    static int rowY(int index) { return TRIGGER_Y+68+64*index; }
    static int hit(double x,double y) {
        if(Math.abs(y-TRIGGER_Y)<=30) {
            for(int i=0;i<2;i++) if(Math.abs(x-triggerX(i))<110) return MODE+i;
        }
        return AuraPanel.hit(x,y,STYLES.length,AuraPanel.COLORS,rowY(0),PARAMS.length);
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
            landing=false;
            for(int i=0;i<2;i++) color(i,defaultColor(i));
            for(var p:PARAMS) p.set(p.initial);
        } else if(id==MODE || id==MODE+1) {
            landing=id==MODE+1;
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
        enabled=Boolean.parseBoolean(values.getProperty("jumpPulse","false"));
        landing=Boolean.parseBoolean(values.getProperty("jumpPulse.landing","false"));
        style=Math.clamp(read(values,"jumpPulse.style",MOSAIC),0,STYLES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"jumpPulse.color."+i,DEFAULTS[i])&0xffffff;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("jumpPulse",Boolean.toString(enabled));
        values.setProperty("jumpPulse.landing",Boolean.toString(landing));
        values.setProperty("jumpPulse.style",Integer.toString(style));
        for(int i=0;i<colors.length;i++) values.setProperty("jumpPulse.color."+i,Integer.toString(colors[i]));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
