package nova.visuals;

import java.awt.Color;
import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** The look of the studio itself: its colors, light, stars and mirrors. */
final class StudioPanel {
    static final int ACCENT=0, PALETTE=1, CUSTOM=2, RGB=3;
    static final String[] MODES={"Accent","Palette","Custom","RGB"}, STOPS={"Background","Light"};
    /** Background and light. */
    static final int[][] PALETTES={
        {0x4636ff,0xff4fd8}, {0x0b6bff,0x4fe3ff}, {0x0fa88a,0x8dff9a}, {0xff5a1f,0xffc24a},
        {0xd01f3c,0xff7a5c}, {0x8a2be2,0xc9a0ff}, {0xff5fa8,0xffc4dd}, {0x5c6478,0xf2f5ff}};
    private static final int[] DEFAULTS={0x4636ff,0xff4fd8};
    private static final int[] colors=DEFAULTS.clone();
    static int mode,palette;

    /** The color a picker shows, also while another mode is on. */
    static int color(int stop) { return colors[stop]; }
    static void color(int stop,int rgb) { colors[stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[stop]; }
    /** The color to draw with: 0 is the background, 1 is the light. */
    static int swatch(int stop,double seconds) {
        return switch(mode) {
            case PALETTE -> PALETTES[palette][stop];
            case CUSTOM -> colors[stop];
            case RGB -> Color.HSBtoRGB((float)(seconds*.035+(stop==0?0:.10)),.78f,1)&0xffffff;
            default -> HudSettings.style().visibleAccent()&0xffffff;
        };
    }

    /** The same for the small room of a search result, which does not run through the spectrum. */
    static int card(int stop) { return mode==RGB?HudSettings.style().visibleAccent()&0xffffff:swatch(stop,0); }

    enum Param {
        BRIGHTNESS("Brightness",0,200,100), CLOUDS("Clouds",0,200,100), EDGE("Wall light",0,200,100),
        STARS("Stars",0,300,100), STAR_SIZE("Star size",50,250,100), MOTION("Movement",0,300,100),
        WALL("Wall reflection",0,100,60), FLOOR("Floor reflection",0,100,80), ROOM("Room size",60,200,100);

        final String label,key;
        final int min,max,initial;
        volatile int value;
        Param(String label,int min,int max,int initial) {
            this.label=label;
            key="studio."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.initial=value=initial;
        }
        float part() { return value*.01f; }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if(next==value) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();

    static final int MODE_Y=TrackerDialog.HEADER+56, COLORS=MODE_Y+78, HEIGHT=COLORS+93+64*PARAMS.length-14;
    private static final int CHIP=STYLE;
    static int rowY(int i) { return COLORS+93+64*i; }
    static int hit(double x,double y) {
        if(Math.abs(y-MODE_Y)<=34) {
            int i=Menu.segmentAt(x,32,696,MODES.length);
            return i<0?-1:MODE+i;
        }
        if(mode==PALETTE && Math.abs(y-COLORS)<=Wings.CHIP_H/2)
            for(int i=0;i<PALETTES.length;i++) if(x>=Wings.chipX(i) && x<Wings.chipX(i)+Wings.CHIP_W) return CHIP+i;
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
            mode=ACCENT;
            palette=0;
            System.arraycopy(DEFAULTS,0,colors,0,2);
            for(var p:PARAMS) p.set(p.initial);
        } else if(id==SWAP) {
            int first=colors[0];
            colors[0]=colors[1];
            colors[1]=first;
        } else if(id>=CHIP && id<CHIP+PALETTES.length) palette=id-CHIP;
        else if(id>=MODE && id<MODE+MODES.length) mode=id-MODE;
        else return false;
        return true;
    }

    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch(NumberFormatException ignored) { return fallback; }
    }
    static void load(Properties values) {
        mode=Math.clamp(read(values,"studio.mode",ACCENT),0,RGB);
        palette=Math.clamp(read(values,"studio.palette",0),0,PALETTES.length-1);
        for(int i=0;i<colors.length;i++) colors[i]=read(values,"studio.color."+i,DEFAULTS[i])&0xffffff;
        for(var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("studio.mode",Integer.toString(mode));
        values.setProperty("studio.palette",Integer.toString(palette));
        for(int i=0;i<colors.length;i++) values.setProperty("studio.color."+i,Integer.toString(colors[i]));
        for(var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
