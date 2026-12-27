package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Pearl Helper settings. The color follows the theme until the user picks another one. */
final class PearlHelper {
    static final int COMET=0, HELIX=1, DOTS=2;
    static final String[] STYLES={"Comet","Helix","Dots"};
    /** The marker where the pearl lands. */
    static final String[] TARGETS={"Rings","Vortex","Sigil"};
    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.PEARL); }
    static int target;
    /** @see #early the beam rises as soon as the pearl is thrown, not when it lands */
    static boolean sky=true,map=true,early;
    /** Values of {@link #custom} that are not a color: the theme accent and a running rainbow. */
    static final int THEME=-1, RAINBOW=-2;
    static int style,custom=THEME;
    static boolean rainbow() { return custom==RAINBOW; }
    static int color() { return custom<0?HudSettings.style().accent():custom; }
    /** The color behind a preview tile. The rainbow runs as fast as in pearl.glsl. */
    static int swatch(double clock) {
        return rainbow()?java.awt.Color.HSBtoRGB((float)(.35-clock*.25),.92f,1)&0xffffff:color();
    }
    /** The hot middle of the light. */
    static int core(double clock) {
        int rgb=swatch(clock),out=0;
        for(int shift=0;shift<24;shift+=8) {
            int c=rgb>>shift&255;
            out|=c+(255-c)*3/5<<shift;
        }
        return out;
    }

    enum Param {
        WIDTH("Line width",40,250,5,100,"%"),
        OPACITY("Line opacity",20,100,5,100,"%"),
        GLOW("Glow",0,200,5,100,"%"),
        LIGHT("Light on blocks",0,200,5,100,"%"),
        TARGET("Target size",50,250,5,100,"%"),
        SPIN("Target spin",0,300,5,100,"%"),
        SPEED("Speed",0,250,5,100,"%"),
        LASTS("Marker lasts",10,100,5,25," s");

        final String label,key,unit;
        final int min,max,step,initial;
        volatile int value;
        Param(String label,int min,int max,int step,int initial,String unit) {
            this.label=label;
            this.key="pearlHelper."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.step=step;
            this.unit=unit;
            this.initial=value=initial;
        }
        /** Time is stored in tenths of a second. */
        String display() { return this==LASTS?value/10+(value%10==0?"":"."+value%10)+unit:value+unit; }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if(next==value) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();

    static final int SKY=MODE, MAP=MODE+2, RGB=MODE+4, EARLY=MODE+5, TARGET=MODE+7;
    static final int COLORS=AuraPanel.COLORS-260, SKY_Y=COLORS+97, EARLY_Y=SKY_Y+72, MAP_Y=EARLY_Y+72, TARGET_Y=MAP_Y+72, HEIGHT=TARGET_Y+68+64*PARAMS.length-14;
    static final int COLOR_W=221;
    static int colorX(int index) { return 32+index*475/2; }
    static int rowY(int index) { return TARGET_Y+68+64*index; }
    static int targetX(int index) { return 508+144*(index-1); }
    static int switchY(int row) { return row==0?SKY_Y:row==1?EARLY_Y:MAP_Y; }
    static int switchId(int row) { return row==0?SKY:row==1?EARLY:MAP; }
    static boolean earlyBeam() { return early && !ServerPolicy.limited(TrackerDialog.Widget.PEARL); }
    static boolean switched(int row) { return row==0?sky:row==1?sky && earlyBeam():map; }
    static int hit(double x,double y) {
        for(int row=0;row<3;row++) if(Math.abs(y-switchY(row))<=30) {
            for(int i=0;i<2;i++) if(Math.abs(x-JumpPulse.triggerX(i))<110 && (row!=1 || !ServerPolicy.limited(TrackerDialog.Widget.PEARL))) return switchId(row)+i;
            return -1;
        }
        if(Math.abs(y-TARGET_Y)<=30) {
            for(int i=0;i<TARGETS.length;i++) if(Math.abs(x-targetX(i))<71) return TARGET+i;
            return -1;
        }
        if(Math.abs(y-COLORS)<=32) {
            for(int i=0;i<3;i++) if(x>=colorX(i) && x<=colorX(i)+COLOR_W) return i==0?TrackerDialog.ACCENT:i==1?TrackerDialog.COLOR:RGB;
            return -1;
        }
        return AuraPanel.hit(x,y,STYLES.length,-1000,rowY(0),PARAMS.length);
    }
    static boolean drag(int id,double x) {
        if(id-TRACK>=PARAMS.length) return false;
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
            sky=map=true;
            early=false;
            target=0;
            custom=THEME;
            for(var p:PARAMS) p.set(p.initial);
        } else if(id==SKY || id==SKY+1) sky=id>SKY;
        else if(id>=TARGET && id<TARGET+TARGETS.length) target=id-TARGET;
        else if(id==EARLY || id==EARLY+1) {
            if (ServerPolicy.limited(TrackerDialog.Widget.PEARL)) return false;
            early=id>EARLY;
            sky|=early;
        } else if(id==RGB) custom=RAINBOW;
        else if(id==MAP || id==MAP+1) map=id>MAP;
        else if(id>=STYLE && id<STYLE+STYLES.length) style=id-STYLE;
        else return false;
        return true;
    }

    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch(NumberFormatException ignored) { return fallback; }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("pearlHelper","false"));
        sky=Boolean.parseBoolean(values.getProperty("pearlHelper.sky","true"));
        map=Boolean.parseBoolean(values.getProperty("pearlHelper.map","true"));
        early=Boolean.parseBoolean(values.getProperty("pearlHelper.early","false"));
        target=Math.clamp(read(values,"pearlHelper.mark",0),0,TARGETS.length-1);
        style=Math.clamp(read(values,"pearlHelper.style",COMET),0,STYLES.length-1);
        int rgb=read(values,"pearlHelper.color",-1);
        custom=rgb>=RAINBOW && rgb<=0xffffff?rgb:THEME;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("pearlHelper",Boolean.toString(enabled));
        values.setProperty("pearlHelper.sky",Boolean.toString(sky));
        values.setProperty("pearlHelper.early",Boolean.toString(early));
        values.setProperty("pearlHelper.mark",Integer.toString(target));
        values.setProperty("pearlHelper.map",Boolean.toString(map));
        values.setProperty("pearlHelper.style",Integer.toString(style));
        values.setProperty("pearlHelper.color",Integer.toString(custom));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
