package nova.visuals;

import java.awt.*;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Formats item enchantment tooltips: converts Roman numerals to Arabic numbers
 * and highlights selected enchantments in the chosen accent/custom color.
 */
final class EnchantHelper {
    static final String[] OPTIONS={"Numeric levels","Highlight"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.SLIDERS,MenuIcon.ENCHANT};
    static final String[] ENCHANTS={
            "Sharpness","Protection","Unbreaking","Mending","Efficiency",
            "Fortune","Density","Breach","Wind Burst","Looting"
    };
    // Match both English/Russian display names and translation keys for server compatibility.
    private static final String[][] MATCHERS={
            {"sharpness","острота","гострота"},
            {"protection","защита","захист"},
            {"unbreaking","прочность","міцність"},
            {"mending","починка","лагодження"},
            {"efficiency","эффективность","ефективність"},
            {"fortune","удача","удача"},
            {"density","плотность","щільність"},
            {"breach","прорыв","прорив","пробитие"},
            {"wind_burst","wind burst","порыв ветра","порив вітру"},
            {"looting","добыча","здобич"}
    };
    static final int HEIGHT=668, STAGE_H=180, OPT_Y=342, CHIP_Y=442, CHIP_STEP=54, COLOR_Y=606;
    static final int OPT=8900, CHIP=8910;

    static volatile boolean enabled;
    static final boolean[] options={true,true}; // Numeric levels, Highlight
    static final boolean[] selected={true,true,false,true,false,false,true,true,true,false};
    static volatile int custom=-1; // -1=Accent, >=0=RGB

    private EnchantHelper() {}

    static int color() { return custom>=0?custom:HudSettings.style().visibleAccent(); }

    /** Called from Patches.enchantmentName on Enchantment.getFullname RETURN. */
    static Component format(Component original) {
        if (!enabled || original==null) return original;
        boolean doNum=options[0];
        boolean doHi=options[1] && matches(original);
        if (!doNum && !doHi) return original;

        int level=extractLevel(original);
        MutableComponent out;
        if (doNum && level>1) {
            out=original.plainCopy();
            // Copy base description (preserving translation if present) and swap the Roman level sibling.
            out=Component.empty().setStyle(original.getStyle());
            if (original.getContents() instanceof TranslatableContents tc) {
                out.append(Component.translatable(tc.getKey(),tc.getArgs()));
            } else {
                out.append(original.plainCopy());
            }
            List<Component> siblings=original.getSiblings();
            boolean replaced=false;
            for (Component sib:siblings) {
                if (!replaced && sib.getContents() instanceof TranslatableContents stc
                        && stc.getKey().startsWith("enchantment.level.")) {
                    out.append(Component.literal(Integer.toString(level)));
                    replaced=true;
                } else {
                    out.append(sib.copy());
                }
            }
            if (!replaced) return original.copy().withStyle(s->doHi?s.withColor(color()&0xffffff):s);
        } else {
            out=original.copy();
        }
        if (doHi) out.withColor(color()&0xffffff);
        return out;
    }

    private static int extractLevel(Component c) {
        for (Component sib:c.getSiblings()) {
            if (sib.getContents() instanceof TranslatableContents tc && tc.getKey().startsWith("enchantment.level.")) {
                try { return Integer.parseInt(tc.getKey().substring("enchantment.level.".length())); }
                catch (NumberFormatException ignored) {}
            }
        }
        return -1;
    }

    private static boolean matches(Component c) {
        // Skip curses (vanilla red styling stays untouched).
        String key=c.getContents() instanceof TranslatableContents tc?tc.getKey().toLowerCase(Locale.ROOT):"";
        if (key.contains("curse")) return false;
        String text=c.getString().toLowerCase(Locale.ROOT);
        for (int i=0;i<MATCHERS.length;i++) {
            if (!selected[i]) continue;
            for (String token:MATCHERS[i]) {
                if (key.contains(token) || text.contains(token)) return true;
            }
        }
        return false;
    }

    static int chipX(int i) {
        return 32+(i%5)*141;
    }
    static int chipY(int i) {
        return CHIP_Y+(i/5)*CHIP_STEP;
    }
    static final int CHIP_W=132, CHIP_H=44;

    static void preview(Graphics2D g,int stageY,Appearance style) {
        boolean light=style.light();
        int x=32,w=696,h=STAGE_H,accent=custom>=0?custom:style.visibleAccent();
        g.setColor(new Color(light?0x667085:0x1b1b1b));
        g.fillRoundRect(x,stageY,w,h,22,22);
        int tx=x+168, ty=stageY+16, tw=360, th=148;
        g.setColor(new Color(0xe8100816,true));
        g.fillRoundRect(tx,ty,tw,th,12,12);
        g.setColor(new Color(0x904b2b8a,true));
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(tx+2,ty+2,tw-4,th-4,10,10);

        g.setFont(Menu.SEMIBOLD.deriveFont(22f));
        g.setColor(new Color(0x55ffff));
        g.drawString("Netherite Mace",tx+18,ty+34);
        String[] names={"Density","Breach","Wind Burst","Unbreaking"};
        int[] levels={5,4,3,3};
        String[] roman={"V","IV","III","III"};
        int[] map={6,7,8,2};
        g.setFont(Menu.REGULAR.deriveFont(19f));
        for (int i=0;i<names.length;i++) {
            String lv=options[0]?Integer.toString(levels[i]):roman[i];
            boolean hi=options[1] && selected[map[i]];
            g.setColor(new Color(hi?accent:0xa8a8a8));
            g.drawString(names[i]+" "+lv,tx+18,ty+64+i*24);
        }
    }

    static int hit(double x,double y) {
        if (Math.abs(y-OPT_Y)<=42) {
            for (int i=0;i<OPTIONS.length;i++) {
                double ox=Menu.optionX(i,OPTIONS.length);
                if (Math.abs(x-ox)<=164) return OPT+i;
            }
        }
        for (int i=0;i<ENCHANTS.length;i++) {
            int cx=chipX(i), cy=chipY(i);
            if (x>=cx && x<=cx+CHIP_W && y>=cy && y<=cy+CHIP_H) return CHIP+i;
        }
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
        }
        return -1;
    }

    static void reset() {
        options[0]=true;
        options[1]=true;
        boolean[] def={true,true,false,true,false,false,true,true,true,false};
        System.arraycopy(def,0,selected,0,def.length);
        custom=-1;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("enchantHelper","false"));
        options[0]=Boolean.parseBoolean(p.getProperty("enchantHelper.numeric","true"));
        options[1]=Boolean.parseBoolean(p.getProperty("enchantHelper.highlight","true"));
        for (int i=0;i<selected.length;i++)
            selected[i]=Boolean.parseBoolean(p.getProperty("enchantHelper.e"+i,Boolean.toString(selected[i])));
        custom=read(p,"enchantHelper.custom",-1,-1,0xffffff);
    }

    static void save(Properties p) {
        p.setProperty("enchantHelper",Boolean.toString(enabled));
        p.setProperty("enchantHelper.numeric",Boolean.toString(options[0]));
        p.setProperty("enchantHelper.highlight",Boolean.toString(options[1]));
        for (int i=0;i<selected.length;i++)
            p.setProperty("enchantHelper.e"+i,Boolean.toString(selected[i]));
        p.setProperty("enchantHelper.custom",Integer.toString(custom));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
