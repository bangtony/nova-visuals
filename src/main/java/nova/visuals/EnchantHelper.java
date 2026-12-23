package nova.visuals;

import java.util.Map;
import java.util.Properties;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;

/** The names of enchantments on items: levels as digits, and a color for those that matter. */
final class EnchantHelper {
    static final String[] OPTIONS={"Numeric levels","Highlight"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.GAUGE,MenuIcon.BRUSH};
    static final String[] ENCHANTS={
            "Sharpness","Protection","Unbreaking","Mending","Efficiency",
            "Fortune","Density","Breach","Wind Burst","Looting"
    };
    static final MenuIcon[] ICONS={
            MenuIcon.KNIFE,MenuIcon.ARMOR,MenuIcon.LINK,MenuIcon.SPARKLES,MenuIcon.SPEED,
            MenuIcon.GEM,MenuIcon.MACE,MenuIcon.SHATTER,MenuIcon.SPIRAL,MenuIcon.SWORDS
    };
    private static final String NAME="enchantment.minecraft.",LEVEL="enchantment.level.";
    private static final Map<String,Integer> KEYS=Map.of(NAME+"sharpness",0,NAME+"protection",1,NAME+"unbreaking",2,NAME+"mending",3,NAME+"efficiency",4,
            NAME+"fortune",5,NAME+"density",6,NAME+"breach",7,NAME+"wind_burst",8,NAME+"looting",9);
    static final int ROW=5, STAGE_H=236, OPT_Y=Menu.STAGE_Y+STAGE_H+66, TITLE_Y=OPT_Y+96, CHIP_Y=TITLE_Y+70, CHIP_STEP=Menu.OPTION_H+Menu.OPTION_GAP,
            COLOR_Y=CHIP_Y+CHIP_STEP+98, HEIGHT=COLOR_Y+60;
    static final int OPT=8900, CHIP=8910;

    static volatile boolean enabled;
    static final boolean[] options={true,true}; // Numeric levels, Highlight
    static final boolean[] selected={true,true,false,true,false,false,true,true,true,false};
    static volatile int custom=-1; // -1=Accent, >=0=RGB

    private EnchantHelper() {}

    static int color() { return custom>=0?custom:HudSettings.style().visibleAccent(); }

    /** The finished name of an enchantment, see Patches.enchantmentName. */
    static Component format(Component name) { return enabled && name!=null?look(name):name; }

    private static Component look(Component name) {
        boolean bright=false,digits=false;
        if (options[1]) {
            int which=which(name);
            bright=which>=0 && selected[which];
        }
        if (options[0]) for (var part:name.getSiblings()) digits|=level(part)!=null;
        if (!bright && !digits) return name;
        MutableComponent out;
        if (digits) {
            out=MutableComponent.create(name.getContents()).setStyle(name.getStyle());
            for (var part:name.getSiblings()) {
                var level=level(part);
                out.append(level==null?part:Component.literal(level).setStyle(part.getStyle()));
            }
        } else out=name.copy();
        return bright?out.withColor(color()&0xffffff):out;
    }
    private static String level(Component part) {
        return part.getContents() instanceof TranslatableContents text && text.getKey().startsWith(LEVEL)?text.getKey().substring(LEVEL.length()):null;
    }
    /** Which of the list it is, or -1. */
    private static int which(Component name) {
        if (name.getContents() instanceof TranslatableContents text) return KEYS.getOrDefault(text.getKey(),-1);
        // Some servers send the name itself.
        String plain=name.plainCopy().getString();
        for (var entry:KEYS.entrySet()) if (plain.equalsIgnoreCase(Component.translatable(entry.getKey()).getString())) return entry.getValue();
        return -1;
    }

    // Two books with every enchantment of the list, in the order in which they can be chosen.
    private static final int[][] BOOKS={{0,1,2,3,4},{5,6,7,8,9}};
    private static final int[] LEVELS={5,4,3,1,5,3,5,4,3,3};
    private static final Identifier BACK=Identifier.withDefaultNamespace("tooltip/background"),FRAME=Identifier.withDefaultNamespace("tooltip/frame");

    /** Real tooltips of the game with the settings of this moment. */
    static void preview(GuiGraphicsExtractor g,int hover,double opacity) {
        var game=Minecraft.getInstance();
        var font=game.font;
        var pose=g.pose();
        // One pixel of the font covers whole pixels of the screen.
        float pixel=pose.m00*game.getWindow().getGuiScale();
        float s=Math.max(1,(float)Math.floor(2.9*pixel+.08))/pixel;
        int alpha=(int)Math.round(255*opacity);
        if (alpha<8) return;
        int h=10+2+10*BOOKS[0].length-2;
        for (int book=0;book<BOOKS.length;book++) {
            var lines=new Component[BOOKS[book].length+1];
            lines[0]=Component.translatable("item.minecraft.enchanted_book").withStyle(ChatFormatting.YELLOW);
            int w=font.width(lines[0]);
            for (int i=0;i<BOOKS[book].length;i++) {
                int which=BOOKS[book][i];
                var name=Component.translatable(KEY[which]).withStyle(ChatFormatting.GRAY);
                if (which!=3) name.append(" ").append(Component.translatable(LEVEL+LEVELS[which]));
                lines[i+1]=look(name);
                w=Math.max(w,font.width(lines[i+1]));
            }
            pose.pushMatrix();
            pose.translate(Math.round((206+348*book-w*s*.5f)*pixel)/pixel,Math.round((Menu.STAGE_Y+(STAGE_H-h*s)*.5f)*pixel)/pixel).scale(s,s);
            g.nextStratum();
            g.blitSprite(RenderPipelines.GUI_TEXTURED,BACK,-12,-12,w+24,h+24,(float)opacity);
            g.blitSprite(RenderPipelines.GUI_TEXTURED,FRAME,-12,-12,w+24,h+24,(float)opacity);
            g.nextStratum();
            for (int i=0;i<lines.length;i++) {
                int y=i==0?0:2+10*i;
                // The one under the cursor gets a soft light.
                if (i>0 && hover==CHIP+BOOKS[book][i-1]) g.fill(-2,y-1,w+2,y+9,alpha*30/255<<24|0xffffff);
                g.text(font,lines[i],0,y,alpha<<24|0xffffff,true);
            }
            pose.popMatrix();
        }
    }
    private static final String[] KEY=new String[ENCHANTS.length];
    static { KEYS.forEach((key,i)->KEY[i]=key); }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (option>=0) return OPT+option;
        for (int row=0;row<ENCHANTS.length/ROW;row++) {
            int chip=Menu.optionAt(x,y,CHIP_Y+row*CHIP_STEP,ROW);
            if (chip>=0) return CHIP+row*ROW+chip;
        }
        if (Math.abs(y-COLOR_Y)<=32) {
            int choice=Menu.choiceAt(x,2);
            return choice<0?-1:choice==0?TrackerDialog.ACCENT:TrackerDialog.COLOR;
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
