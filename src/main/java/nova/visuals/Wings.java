package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Settings and controls of the wings on the back of this player. */
final class Wings {
    static final int WHITE=0, ACCENT=1, CUSTOM=2, RGB=3;
    static final int FEATHERED=0, DEMONIC=1;
    static final String[] STYLES={"Feathered","Demonic"};
    private static final String[][] MODES={{"White","Accent","Custom","RGB"},{"Palette","Accent","Custom","RGB"}},
            STOPS={{"Feathers","Tips"},{"Inside","Edge"}};
    /** Demonic wings: next to the bones, the middle of the skin, its free edge, and the bones. */
    static final int[][] PALETTES={
        {0x4a0d14,0xc2261a,0xffa63d,0x2a2022}, {0x3a1216,0x8f2430,0xe0616a,0x2c2627},
        {0x5b1a6e,0xe8417c,0xffb35c,0x2b2030}, {0x24196b,0x8d35e0,0xff7ed2,0x221d36},
        {0x0f2a66,0x2688ea,0xa8f4ff,0x1c2738}, {0x07332c,0x17a566,0xd2ff70,0x1a2622},
        {0x5c2408,0xe08d1a,0xfff0a0,0x2d231a}, {0x5f1f52,0xee639f,0xffdbe4,0x35242f}};
    private static final int[] DEFAULTS={0x9adcff,0xb48cff,0x5a1fd0,0xff6fb5};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled;
    static int mode,style,palette;

    /** The color a picker shows, also while another mode is on. */
    static int color(int stop) { return colors[2*style+stop]; }
    static void color(int stop,int rgb) { colors[2*style+stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[2*style+stop]; }
    static String[] modes() { return MODES[style]; }
    static String[] stops() { return STOPS[style]; }
    /** The color of the feathered wings. The spectrum is made in the shader. */
    static int feather(int stop) {
        return mode==WHITE?0xffffff:mode==ACCENT?HudSettings.style().accent()&0xffffff:colors[stop];
    }
    /** The light that glowing wings throw: 0 next to the body, 1 at the tips. */
    static int lamp(int style,int stop,double hue) {
        if(mode==RGB) return java.awt.Color.HSBtoRGB((float)(hue-.12-.2*stop),.78f,1)&0xffffff;
        return style==DEMONIC?skin(1+stop):feather(stop);
    }
    /** The colors behind the tile of a style. */
    static int[] glow(int style) {
        return mode==RGB?Menu.RAINBOW:style==DEMONIC?new int[]{skin(1),skin(2)}:new int[]{feather(0),feather(1)};
    }
    static int mix(int a,int b,double t) {
        int out=0;
        for(int s=0;s<24;s+=8) out|=(int)Math.round((a>>s&255)+((b>>s&255)-(a>>s&255))*t)<<s;
        return out;
    }
    /** One of the four colors of the demonic wings, in the order of a palette. */
    static int skin(int part) {
        if(mode==WHITE) return PALETTES[palette][part];
        int accent=HudSettings.style().accent()&0xffffff;
        int inside=mode==ACCENT?mix(accent,0x100818,.62):colors[2], edge=mode==ACCENT?mix(accent,0xffffff,.5):colors[3];
        return switch(part) {
            case 0 -> mode==ACCENT?inside:mix(inside,0x0c0610,.30);
            case 1 -> mode==ACCENT?accent:mix(inside,edge,.45);
            case 2 -> edge;
            default -> mix(0x241f23,mode==RGB?0x241f23:inside,.16);
        };
    }

    enum Param {
        SIZE("Size",50,160,100), SPEED("Flap speed",0,300,100),
        SWING("Flap strength",0,150,100), SHINE("Shine",0,200,100), GLOW("Glow",0,100,0);

        final String label,key;
        final int min,max,initial;
        volatile int value;
        Param(String label,int min,int max,int initial) {
            this.label=label;
            key="wings."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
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

    /** One tile with a live player for each style. */
    static final int TILE_W=342, TILE_H=276, TILE_Y=Menu.STAGE_Y+TILE_H/2, LABEL_Y=TILE_Y+TILE_H/2-29, MODE_Y=Menu.STAGE_Y+TILE_H+48, COLORS=MODE_Y+78, HEIGHT=COLORS+93+64*PARAMS.length-14;
    static int tileX(int i) { return 32+TILE_W/2+i*(696-TILE_W); }
    static int rowY(int i) { return COLORS+93+64*i; }
    static final int PALETTE=TrailPanel.STYLE+4, CHIP_W=78, CHIP_H=56;
    /** As dark as on the wings. */
    static java.awt.Color chip(int rgb) { return new java.awt.Color(mix(rgb,0,.18)); }
    static int chipX(int i) { return 32+i*(696-CHIP_W)/(PALETTES.length-1); }
    static int hit(double x,double y) {
        if(Math.abs(y-TILE_Y)<=TILE_H/2)
            for(int i=0;i<STYLES.length;i++) if(Math.abs(x-tileX(i))<=TILE_W/2) return TrailPanel.STYLE+i;
        if(style==DEMONIC && mode==WHITE && Math.abs(y-COLORS)<=CHIP_H/2)
            for(int i=0;i<PALETTES.length;i++) if(x>=chipX(i) && x<chipX(i)+CHIP_W) return PALETTE+i;
        if(Math.abs(y-MODE_Y)<=34) {
            int i=Menu.choiceAt(x,MODES[style].length);
            return i<0?-1:MODE+i;
        }
        int id=AuraPanel.hit(x,y,0,COLORS,rowY(0),PARAMS.length);
        return id>=COLOR && id<=SWAP && mode!=CUSTOM?-1:id;
    }
    static boolean drag(int id,double x) {
        if(id-TRACK>=PARAMS.length) return false;
        var p=PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+5*(int)Math.round(t*(p.max-p.min)/5));
    }
    static boolean adjust(int id,int direction) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        return i>=0 && i<PARAMS.length && PARAMS[i].set(PARAMS[i].value+direction*5);
    }
    static boolean select(int id) {
        if(id==RESET) {
            mode=WHITE;
            palette=0;
            System.arraycopy(DEFAULTS,2*style,colors,2*style,2);
            for(var p:PARAMS) p.set(p.initial);
        } else if(id==SWAP) {
            int first=color(0);
            color(0,color(1));
            color(1,first);
        } else if(id>=PALETTE && id<PALETTE+PALETTES.length) palette=id-PALETTE;
        else if(id>=TrailPanel.STYLE && id<TrailPanel.STYLE+STYLES.length) style=id-TrailPanel.STYLE;
        else if(id>=MODE && id<MODE+MODES[style].length) mode=id-MODE;
        else return false;
        return true;
    }

    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch(NumberFormatException ignored) { return fallback; }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("wings","false"));
        mode=Math.clamp(read(values,"wings.mode",WHITE),0,RGB);
        style=Math.clamp(read(values,"wings.style",FEATHERED),0,STYLES.length-1);
        palette=Math.clamp(read(values,"wings.palette",0),0,PALETTES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"wings.color."+i,DEFAULTS[i])&0xffffff;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("wings",Boolean.toString(enabled));
        values.setProperty("wings.mode",Integer.toString(mode));
        values.setProperty("wings.style",Integer.toString(style));
        values.setProperty("wings.palette",Integer.toString(palette));
        for(int i=0;i<colors.length;i++) values.setProperty("wings.color."+i,Integer.toString(colors[i]));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
