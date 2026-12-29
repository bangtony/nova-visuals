package nova.visuals;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

record Appearance(int size, int accent, boolean light) {
    static final int MIN = 70, MAX = 100;
    static final int[] COLORS = {
        0xa054ff, 0xa08afa, 0x808afa, 0x529bff, 0x42ceeb,
        0x44d7ac, 0xffc153, 0xff855c, 0xfa6f9d
    };
    /** The first color until 0.5.9. It was saved like a chosen one, so without this mark it becomes the new one. */
    private static final int OLD = 0xc989fa;
    private static final String COLORS_KEY = "colors", COLORS_NOW = "2";
    static final Appearance DEFAULT = new Appearance(94,COLORS[0],false);

    Appearance {
        size = Math.clamp(size,MIN,MAX);
        if (accent<0 || accent>0xffffff) accent = COLORS[0];
    }

    Appearance withSize(int next) { return new Appearance(next,accent,light); }
    Appearance withAccent(int next) { return new Appearance(size,next,light); }
    Appearance withLight(boolean next) { return new Appearance(size,accent,next); }

    String hex() { return "#%06X".formatted(accent); }

    int visibleAccent() {
        int brightness=(54*(accent>>16)+183*(accent>>8&255)+19*(accent&255))>>8;
        if (light && brightness>185) return (accent&0xfefefe)>>1;
        if (!light && brightness<65) return 0x808080+((accent&0xfefefe)>>1);
        return accent;
    }

    static Appearance load(Path file) {
        SettingsFile.flush();
        if (!Files.isRegularFile(file)) return DEFAULT;
        var p = new Properties();
        try (var in = Files.newInputStream(file)) {
            p.load(in);
            int accent = Integer.decode(p.getProperty("accent",DEFAULT.hex()));
            if (accent==OLD && !p.containsKey(COLORS_KEY)) accent = COLORS[0];
            return new Appearance(Integer.parseInt(p.getProperty("size","94")),accent,
                    Boolean.parseBoolean(p.getProperty("light","false")));
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("[Nova Visuals] Cannot load appearance: "+ex);
            return DEFAULT;
        }
    }

    void save(Path file) {
        var p = new Properties();
        p.setProperty("size",Integer.toString(size));
        p.setProperty("accent",hex());
        p.setProperty("light",Boolean.toString(light));
        p.setProperty(COLORS_KEY,COLORS_NOW);
        SettingsFile.save(file,p,"Nova Visuals","[Nova Visuals] Cannot save appearance: ");
    }
}
