package nova.visuals;

import java.util.Locale;
import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Settings and Studio panel layout for custom animated capes with cloth physics. */
final class Capes {
    static final int PALETTE=0, ACCENT=1, CUSTOM=2, RGB=3;
    static final int SILK=0, NOVA=1, ANGEL=2, FLAME=3, AURORA=4, CRYSTAL=5, OWN=6;
    static final String[] STYLES={"Silk","Nova","Angel","Flame","Aurora","Crystal","Own"};
    static final String[] MODES={"Palette","Accent","Custom","RGB"};
    static final String[] STOPS={"Base","Highlight"};
    static final String[] MOTION={"Physics","Vanilla"};
    static final MenuIcon[] MOTION_ICONS={MenuIcon.WIND,MenuIcon.CUBE};
    /** Base cloth, primary artwork color, bright highlight/rim. */
    static final int[][] PALETTES={
        {0x0d0d14,0x7c5cff,0xe6dcff}, {0x140b10,0xd62848,0xffa6b8},
        {0x0b101d,0x2b8eff,0xb8f4ff}, {0x130c18,0xc43be8,0xffb3ef},
        {0x081713,0x19b87a,0xd2ff8a}, {0x1a0e07,0xeb6e1a,0xffe48f},
        {0x0e0e11,0xa8b0c4,0xffffff}, {0x1b0b18,0xee5fa2,0xffd6e7}};
    /** How the own picture lies on the cape, and what can be done with it. */
    static final String[] FITS={"Fill","Fit","Stretch"}, ACTIONS={"Change","Turn","Remove"};
    static final MenuIcon[] FIT_ICONS={MenuIcon.FILL,MenuIcon.FIT,MenuIcon.STRETCH}, ACTION_ICONS={MenuIcon.UPLOAD,MenuIcon.TURN,MenuIcon.TRASH};
    /** Whose capes are drawn besides the own one. */
    static final String[] AROUND={"Everyone","Friends"};
    static final MenuIcon[] AROUND_ICONS={MenuIcon.GLOBE,MenuIcon.PLAYERS};
    private static final int[] DEFAULTS={0x0e0e18,0xb48cff};
    private static final int[] colors=DEFAULTS.clone();
    static volatile boolean enabled,physics=true,everyone=true;
    static int mode,style,palette;
    /** The own picture, see CapeArt, or 0. Its colors stand for the palette: the cloth, the main one and a bright one. */
    static long art;
    private static int[] tones={0x17171d,0x8a8a96,0xffffff};
    static int fit,turn;
    static boolean own() { return style==OWN; }
    static int tone(int part) { return tones[part]; }
    static void wear(long picture,int[] colors) {
        art=picture;
        tones=colors;
        style=OWN;
    }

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

    /** The light behind the models of the gallery. */
    static int[] glow(int style) {
        if (style==OWN) return new int[]{tones[1],tones[2]};
        return glow();
    }
    private static int[] glow() {
        if (mode==RGB) return Menu.RAINBOW;
        return new int[]{shade(1),shade(2)};
    }

    /** Whether to suppress the vanilla Mojang cape on the local player or on a friend with a cape of the Studio. */
    static boolean hidesVanilla(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
        if (FriendLooks.wearsCape(state.id)) return true;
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

    // The gallery of the live models, then the colors, the kind of motion and the sliders.
    static final int TILE_W=165, TILE_H=248, LABEL=94, OWN_W=342;
    static final int MODE_Y=AuraPanel.tileY(3)+TILE_H/2+46, COLORS=MODE_Y+74, AROUND_X=300;
    /** Only the two own colors and the own picture need a second row there. With it the window is as high as one can be, see TrackerDialog.MAX_H. */
    private static boolean second() { return own() || mode==CUSTOM; }
    static int physicsY() { return (second()?COLORS:MODE_Y)+78; }
    /** The last row, below the sliders. */
    static int aroundY() { return rowY(PARAMS.length)+20; }
    static int height() { return aroundY()+54; }
    static final int ACTION_ID=STYLE+STYLES.length;
    static final int PHYSICS_ID=ACTION_ID+ACTIONS.length;
    static final int AROUND_ID=PHYSICS_ID+MOTION.length;

    /** Four in a row. The own picture has room for two. */
    static int tileX(int i) { return 32+TILE_W/2+177*(i%4); }
    static int tileY(int i) { return AuraPanel.tileY(i/4*3); }
    static int tileW(int i) { return i==OWN?OWN_W:TILE_W; }
    static int rowY(int i) { return physicsY()+78+64*i; }

    static int hit(double x,double y) {
        for (int i=0;i<STYLES.length;i++)
            if (x>=tileX(i)-TILE_W/2 && x<=tileX(i)-TILE_W/2+tileW(i) && Math.abs(y-tileY(i))<=TILE_H/2) return STYLE+i;
        if (Math.abs(y-MODE_Y)<=34) {
            int i=own()?Menu.segmentAt(x,32,696,FITS.length):Menu.choiceAt(x,MODES.length);
            return i<0 || own() && art==0?-1:MODE+i;
        }
        if (own()) {
            if (Math.abs(y-COLORS)<=32) {
                int i=Menu.choiceAt(x,ACTIONS.length);
                if (i>=0 && (art!=0 || i==0)) return ACTION_ID+i;
            }
        }
        if (Math.abs(y-physicsY())<=34) {
            int i=Menu.segmentAt(x,32,696,MOTION.length);
            return i<0?-1:PHYSICS_ID+i;
        }
        if (Math.abs(y-aroundY())<=34) {
            int i=Menu.segmentAt(x,AROUND_X,728-AROUND_X,AROUND.length);
            return i<0?-1:AROUND_ID+i;
        }
        return AuraPanel.hit(x,y,0,!own() && mode==CUSTOM?COLORS:-100,rowY(0),PARAMS.length);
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
            physics=everyone=true;
            System.arraycopy(DEFAULTS,0,colors,0,2);
            for (var p:PARAMS) p.set(p.initial);
        } else if (id==SWAP) {
            int first=colors[0];
            colors[0]=colors[1];
            colors[1]=first;
        } else if (id>=PHYSICS_ID && id<PHYSICS_ID+MOTION.length) {
            physics=id==PHYSICS_ID;
        } else if (id>=AROUND_ID && id<AROUND_ID+AROUND.length) {
            everyone=id==AROUND_ID;
        } else if (own() && id>=ACTION_ID && id<ACTION_ID+ACTIONS.length) {
            if (id==ACTION_ID) CapeArt.ask();
            else if (id==ACTION_ID+1) {
                turn=turn+1&3;
                CapeArt.again();
            } else {
                // The file stays on the disk until other capes need its place.
                art=0;
                style=NOVA;
            }
        } else if (id>=STYLE && id<STYLE+STYLES.length) {
            if (id==STYLE+OWN && art==0) {
                CapeArt.ask();
                return true;
            }
            style=id-STYLE;
        } else if (own() && id>=MODE && id<MODE+FITS.length) {
            if (fit==id-MODE) return true;
            fit=id-MODE;
            CapeArt.again();
        } else if (id>=MODE && id<MODE+MODES.length) {
            // Another click on it takes the next palette. The button shows its colors.
            if (id==MODE+PALETTE && mode==PALETTE) palette=(palette+1)%PALETTES.length;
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
        everyone=Boolean.parseBoolean(values.getProperty("capes.everyone","true"));
        art=CapeArt.id(values.getProperty("capes.art"));
        fit=Math.clamp(read(values,"capes.fit",CapeArt.FILL),0,FITS.length-1);
        turn=read(values,"capes.turn",0)&3;
        var saved=new int[3];
        for (int i=0;i<3;i++) saved[i]=read(values,"capes.tone."+i,tones[i])&0xffffff;
        tones=saved;
        style=Math.clamp(read(values,"capes.style",NOVA),0,STYLES.length-1);
        if (own() && art==0) style=NOVA;
        mode=Math.clamp(read(values,"capes.mode",PALETTE),0,RGB);
        palette=Math.clamp(read(values,"capes.palette",0),0,PALETTES.length-1);
        for (int i=0;i<colors.length;i++) colors[i]=read(values,"capes.color."+i,DEFAULTS[i])&0xffffff;
        for (var p:PARAMS) p.set(read(values,p.key,p.initial));
    }
    static void save(Properties values) {
        values.setProperty("capes.enabled",Boolean.toString(enabled));
        values.setProperty("capes.physics",Boolean.toString(physics));
        values.setProperty("capes.everyone",Boolean.toString(everyone));
        values.setProperty("capes.art",Long.toHexString(art));
        values.setProperty("capes.fit",Integer.toString(fit));
        values.setProperty("capes.turn",Integer.toString(turn));
        for (int i=0;i<3;i++) values.setProperty("capes.tone."+i,Integer.toString(tones[i]));
        values.setProperty("capes.style",Integer.toString(style));
        values.setProperty("capes.mode",Integer.toString(mode));
        values.setProperty("capes.palette",Integer.toString(palette));
        for (int i=0;i<colors.length;i++) values.setProperty("capes.color."+i,Integer.toString(colors[i]));
        for (var p:PARAMS) values.setProperty(p.key,Integer.toString(p.value));
    }
}
