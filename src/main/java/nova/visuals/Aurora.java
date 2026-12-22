package nova.visuals;

import java.util.Locale;
import java.util.Properties;
import org.joml.Matrix4f;

/** All Aurora controls are independent of the star clock and of other sky modes. */
final class Aurora {
    enum Param {
        BRIGHTNESS("Brightness",200), GLOW("Glow",200), SOFTNESS("Softness",100),
        RAYS("Ray detail",200), SATURATION("Saturation",200), STARS("Starlight",200),
        ALTITUDE("Altitude",100), HEIGHT("Height",200), WIDTH("Width",200),
        FOLDS("Folds",200), LAYERS("Layers",1,5,""), DIRECTION("Direction",0,359,"°"),
        DRIFT("Drift",200), RIPPLE("Ripples",200), SHIMMER("Shimmer",200),
        TILT("Tilt",-60,60,"°"), SCATTER("Diffusion",200), SEED("Pattern",0,99,"");

        final String label,unit,key;
        final int min,max;
        private volatile int value;
        Param(String label,int max) { this(label,0,max,"%"); }
        Param(String label,int min,int max,String unit) {
            this.label=label;
            this.min=min;
            this.max=max;
            this.unit=unit;
            key=".aurora."+name().toLowerCase(Locale.ROOT);
        }
        int get() { return value; }
        void set(int number) { value=Math.clamp(number,min,max); }
    }
    private record Profile(String name,int speed,int[] palette,int... values) {}
    // Palette order is lower edge, main emission, high altitude, zenith, horizon.
    private static final Profile[] PROFILES={
        new Profile("Boreal",80,new int[]{0xbfff6f,0x31f389,0x25adcd,0x07152f,0x153452},
                118,91,42,99,117,127, 44,115,78,132,3,0, 80,94,55,-8,92,17),
        new Profile("Glacier",85,new int[]{0xe35bff,0x5aeaff,0x5192ff,0x182b5b,0x322452},
                131,127,48,115,120,88, 45,112,92,138,4,12, 78,105,55,3,122,26),
        new Profile("Solar",110,new int[]{0xaffe61,0xfe488b,0xd247ef,0x100e2c,0x513254},
                119,81,35,192,125,124, 16,198,133,51,2,5, 52,88,115,9,81,15),
        new Profile("Horizon",40,new int[]{0xb2e644,0x5ccb31,0x26884c,0x07131b,0x17252f},
                75,65,68,57,112,80, 6,58,84,42,2,350, 57,65,48,6,38,9),
        new Profile("Twilight",73,new int[]{0xff9c9c,0xff54b3,0x559fff,0x0d1a47,0x6a476d},
                104,124,58,144,112,62, 12,151,106,56,3,0, 60,70,92,-8,100,18),
        new Profile("Arctic",68,new int[]{0xbaff4a,0x4dea48,0x17a583,0x081420,0x142f3b},
                103,72,26,82,126,90, 36,93,72,108,3,7, 96,76,60,-6,52,34)
    };
    static final String[] PRESETS=new String[PROFILES.length];
    static final int[] DEFAULTS=PROFILES[0].palette.clone();
    static final int[] colors=DEFAULTS.clone();
    static volatile int speed;
    static int preset;
    private static final Param[] SETTINGS=Param.values();
    private static long last;
    private static double elapsed;
    static {
        for (int i=0;i<PROFILES.length;i++) PRESETS[i]=PROFILES[i].name;
        applyPreset(0);
    }

    static int[] palette(int index) { return PROFILES[index].palette.clone(); }
    static void applyPreset(int index) {
        selectStyle(index);
        speed=PROFILES[preset].speed;
    }

    // Browsing styles keeps the user's playback rate, including a deliberate pause.
    static void selectStyle(int index) {
        preset=Math.clamp(index,0,PROFILES.length-1);
        Profile p=PROFILES[preset];
        System.arraycopy(p.palette,0,colors,0,colors.length);
        for (Param setting:SETTINGS) setting.set(p.values[setting.ordinal()]);
    }

    // The untextured sky has a free 4x4 texture transform. Exact 24-bit RGB and
    // pairs of integer controls fit into floats. Only the three vertices unpack them.
    static Matrix4f uniforms() {
        long now=System.nanoTime();
        if (last!=0) elapsed+=Math.min(.25,(now-last)*1e-9)*speed*.01;
        last=now;
        var data=new Matrix4f();
        for (int i=0;i<colors.length;i++) data.set(i/4,i%4,colors[i]);
        for (int i=0;i<SETTINGS.length;i+=2) {
            int slot=i/2;
            if (slot>=7) slot++; // m30 is the high-precision phase
            int packed=SETTINGS[i].get()*1024+SETTINGS[i+1].get()+64;
            data.set((slot+5)/4,(slot+5)%4,packed);
        }
        // Polar mode uses ModelOffset for the camera, so carry the RGB star tint here.
        return data.m30((float)elapsed).m33(WorldEffect.SKY.color);
    }

    static void load(Properties p) {
        var sky=WorldEffect.SKY;
        applyPreset(sky.read(p,".aurora.preset",0,PROFILES.length-1));
        speed=sky.read(p,".aurora.speed",speed,WorldEffect.MAX_SPEED);
        for (int i=0;i<colors.length;i++) colors[i]=sky.read(p,".aurora."+i,colors[i],0xffffff);
        // Only upgrade the original, untouched three-colour palette.
        if (!p.containsKey(sky.key+".aurora.preset") && colors[0]==0xcaff49
                && colors[1]==0x50e63a && colors[2]==0x29a290) {
            System.arraycopy(DEFAULTS,0,colors,0,3);
        }
        for (Param setting:SETTINGS) {
            String raw=p.getProperty(sky.key+setting.key);
            if (raw==null) continue;
            try { setting.set(Integer.parseInt(raw)); }
            catch (NumberFormatException ignored) { /* Keep the profile default. */ }
        }
    }

    static void save(Properties p) {
        String prefix=WorldEffect.SKY.key+".aurora.";
        p.setProperty(prefix+"preset",Integer.toString(preset));
        p.setProperty(prefix+"speed",Integer.toString(speed));
        for (int i=0;i<colors.length;i++) p.setProperty(prefix+i,Integer.toString(colors[i]));
        for (Param setting:SETTINGS) p.setProperty(WorldEffect.SKY.key+setting.key,Integer.toString(setting.get()));
    }
}
