package nova.visuals;

import java.awt.Color;
import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Settings and Studio panel layout for custom animated capes with cloth physics. */
final class Capes {
    static final int PALETTE=0, ACCENT=1, CUSTOM=2, RGB=3;
    static final int SILK=0, NOVA=1, ANGEL=2, FLAME=3;
    static final String[] STYLES={"Silk","Nova","Angel","Flame"};
    static final String[] MODES={"Palette","Accent","Custom","RGB"};
    static final String[] STOPS={"Base","Highlight"};
    static final String[] MOTION={"Physics","Vanilla"};
    /** Base cloth, primary artwork color, bright highlight/rim. */
    static final int[][] PALETTES={
        {0x0d0d14,0x7c5cff,0xe6dcff}, {0x140b10,0xd62848,0xffa6b8},
        {0x0b101d,0x2b8eff,0xb8f4ff}, {0x130c18,0xc43be8,0xffb3ef},
        {0x081713,0x19b87a,0xd2ff8a}, {0x1a0e07,0xeb6e1a,0xffe48f},
        {0x0e0e11,0xa8b0c4,0xffffff}, {0x1b0b18,0xee5fa2,0xffd6e7}};
    private static final int[] DEFAULTS={0x0e0e18,0xb48cff};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled,physics=true;
    static int mode,style,palette;

    static int color(int stop) { return colors[stop]; }
    static void color(int stop,int rgb) { colors[stop]=rgb&0xffffff; }
    static int defaultColor(int stop) { return DEFAULTS[stop]; }

    /** 0 = base cloth, 1 = primary glow/emblem, 2 = bright rim/highlight. */
    static int shade(int part) {
        if (mode==PALETTE) return PALETTES[palette][part];
        int accent=HudSettings.style().accent()&0xffffff;
        int base=mode==ACCENT?Wings.mix(accent,0x09090e,.78):colors[0];
        int bright=mode==ACCENT?Wings.mix(accent,0xffffff,.42):colors[1];
        return switch(part) {
            case 0 -> base;
            case 1 -> mode==ACCENT?accent:Wings.mix(base,bright,.68);
            default -> bright;
        };
    }

    /** Colors behind the style tile in Studio. */
    static int[] glow(int style) {
        if (mode==RGB) return Menu.RAINBOW;
        return new int[]{shade(1),shade(2)};
    }

    /** Whether to suppress the vanilla Mojang cape on the local player. */
    static boolean hidesVanilla(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
        if (!enabled) return false;
        var self=net.minecraft.client.Minecraft.getInstance().player;
        return self!=null && state.id==self.getId();
    }

    enum Param {
        SIZE("Size",60,140,100), WIND("Wind",0,200,80),
        FLUTTER("Flutter",0,200,100), INERTIA("Inertia",0,200,115),
        SHINE("Shine",0,200,100), GLOW("Glow",0,100,25);

        final String label,key;
        final int min,max,initial;
        volatile int value;
        Param(String label,int min,int max,int initial) {
            this.label=label;
            key="capes."+name().toLowerCase(Locale.ROOT);
            this.min=min;
            this.max=max;
            this.initial=value=initial;
        }
        boolean set(int next) {
            next=Math.clamp(next,min,max);
            if (next==value) return false;
            value=next;
            return true;
        }
    }
    static final Param[] PARAMS=Param.values();

    // 2x2 grid of crisp style tiles, followed by color modes, palettes/stops, and sliders.
    static final int TILE_W=340, TILE_H=132, TILE_GAP=16;
    static final int TILE_Y0=Menu.STAGE_Y+TILE_H/2;
    static final int TILE_Y1=Menu.STAGE_Y+TILE_H+TILE_GAP+TILE_H/2;
    static final int MODE_Y=Menu.STAGE_Y+2*TILE_H+TILE_GAP+48;
    static final int COLORS=MODE_Y+78;
    static final int PHYSICS_Y=COLORS+92;
    static final int HEIGHT=PHYSICS_Y+78+64*PARAMS.length-14;
    static final int PALETTE_ID=STYLE+4;
    static final int PHYSICS_ID=STYLE+12;

    static int tileX(int i) { return 32+TILE_W/2+(i%2)*(TILE_W+TILE_GAP); }
    static int tileY(int i) { return i<2?TILE_Y0:TILE_Y1; }
    static int rowY(int i) { return PHYSICS_Y+78+64*i; }
    static Color chip(int rgb) { return new Color(rgb); }

    static int hit(double x,double y) {
        for (int i=0;i<STYLES.length;i++)
            if (Math.abs(x-tileX(i))<=TILE_W/2 && Math.abs(y-tileY(i))<=TILE_H/2) return STYLE+i;
        if (Math.abs(y-MODE_Y)<=34) {
            int i=Menu.choiceAt(x,MODES.length);
            return i<0?-1:MODE+i;
        }
        if (mode==PALETTE && Math.abs(y-COLORS)<=Wings.CHIP_H/2)
            for (int i=0;i<PALETTES.length;i++) if (x>=Wings.chipX(i) && x<Wings.chipX(i)+Wings.CHIP_W) return PALETTE_ID+i;
        if (Math.abs(y-PHYSICS_Y)<=30) {
            int i=Menu.segmentAt(x,32,696,MOTION.length);
            return i<0?-1:PHYSICS_ID+i;
        }
        int id=AuraPanel.hit(x,y,0,COLORS,rowY(0),PARAMS.length);
        return id>=COLOR && id<=SWAP && mode!=CUSTOM?-1:id;
    }
    static boolean drag(int id,double x) {
        if (id-TRACK>=PARAMS.length) return false;
        var p=PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return p.set(p.min+5*(int)Math.round(t*(p.max-p.min)/5));
    }
    static boolean adjust(int id,int direction) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        return i>=0 && i<PARAMS.length && PARAMS[i].set(PARAMS[i].value+direction*5);
    }
    static boolean select(int id) {
        if (id==RESET) {
            mode=PALETTE;
            palette=0;
            style=NOVA;
            physics=true;
            System.arraycopy(DEFAULTS,0,colors,0,2);
            for (var p:PARAMS) p.set(p.initial);
        } else if (id==SWAP) {
            int first=colors[0];
            colors[0]=colors[1];
            colors[1]=first;
        } else if (id>=PHYSICS_ID && id<PHYSICS_ID+MOTION.length) {
            physics=id==PHYSICS_ID;
        } else if (id>=PALETTE_ID && id<PALETTE_ID+PALETTES.length) {
            palette=id-PALETTE_ID;
        } else if (id>=STYLE && id<STYLE+STYLES.length) {
            style=id-STYLE;
        } else if (id>=MODE && id<MODE+MODES.length) {
            mode=id-MODE;
        } else return false;
        return true;
    }

    private static int read(Properties values,String key,int fallback) {
        try { return Integer.parseInt(values.getProperty(key,"")); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("capes.enabled","false"));
        physics=Boolean.parseBoolean(values.getProperty("capes.physics","true"));
        style=Math.clamp(read(values,"capes.style",NOVA),0,STYLES.length-1);
        mode=Math.clamp(read(values,"capes.mode",PALETTE),0,RGB);
        palette=Math.clamp(read(values,"capes.palette",0),0,PALETTES.length-1);
        for (int i=0;i<colors.length;i++) colors[i]=read(values,"capes.color."+i,DEFAULTS[i])&0xffffff;
        for (var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("capes.enabled",Boolean.toString(enabled));
        values.setProperty("capes.physics",Boolean.toString(physics));
        values.setProperty("capes.style",Integer.toString(style));
        values.setProperty("capes.mode",Integer.toString(mode));
        values.setProperty("capes.palette",Integer.toString(palette));
        for (int i=0;i<colors.length;i++) values.setProperty("capes.color."+i,Integer.toString(colors[i]));
        for (var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
