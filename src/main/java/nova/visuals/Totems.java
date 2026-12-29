package nova.visuals;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

/**
 * All totems: the ready ones from the jar and those the player has drawn. Each is a picture of 32 x 32 pixels that are either there or not.
 * TotemItem puts the chosen one into the game, TotemStudio shows them. Everything without another note belongs to the main thread.
 */
final class Totems {
    static final int SIDE=32,PIXELS=SIDE*SIDE;
    /** The own ones. */
    static final int MOST=24;
    static final int MEMES=0,MOBS=1,MINE=2;
    static final String[] GROUPS={"Memes","Mobs","My totems"};
    /** In the order of totems.png, whose second row says which pixels take another color. */
    private static final String[] NAMES={"Trollface","Sad Frog","Wojak","Moai","Sus","Toilet Guy","Grumpy Cat","Chill Dog","Tung Tung","Herobrine","Shiba","Capybara","Banana Cat","Gigachad","Stonks",
            "Creeper","Enderman","Skeleton","Villager","Blaze"};

    static final class Totem {
        /** The name in the settings, and the one of the file of an own totem. */
        final String key;
        final String name;
        final int group;
        private int[] base;
        private final boolean[] main;
        /** The color of its main parts from 0 to 359, or -1 as it was painted. */
        private int hue=-1;
        private int[] pixels;
        /** What most of it looks like, for the light around it. */
        int tone;
        /** Changes with every pixel. */
        int revision;
        private Totem(String key,String name,int group,int[] base,boolean[] main) {
            this.key=key;
            this.name=name;
            this.group=group;
            this.base=base;
            this.main=main;
            paint();
        }
        boolean own() { return group==MINE; }
        int hue() { return hue; }
        /** Nobody writes into them. */
        int[] pixels() { return pixels; }
        void hue(int next) {
            if (hue==next) return;
            hue=next;
            paint();
        }
        private void set(int[] next) {
            base=next;
            hue=-1;
            paint();
        }
        /** The color on its own, before it is turned. */
        int ownHue() {
            double x=0,y=0;
            var hsv=new float[3];
            for (int i=0;i<PIXELS;i++) if (base[i]!=0 && (main==null || main[i])) {
                Color.RGBtoHSB(base[i]>>16&255,base[i]>>8&255,base[i]&255,hsv);
                double weight=hsv[1]*hsv[2]*hsv[2];
                x+=Math.cos(hsv[0]*2*Math.PI)*weight;
                y+=Math.sin(hsv[0]*2*Math.PI)*weight;
            }
            return Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(y,x))),360);
        }
        private void paint() {
            revision++;
            pixels=base;
            if (hue>=0) {
                pixels=base.clone();
                float turn=(hue-ownHue())/360f;
                var hsv=new float[3];
                for (int i=0;i<PIXELS;i++) if (base[i]!=0 && (main==null || main[i])) {
                    int c=base[i];
                    Color.RGBtoHSB(c>>16&255,c>>8&255,c&255,hsv);
                    // Gray parts get a color of their own.
                    boolean gray=hsv[1]<.16f;
                    pixels[i]=Color.HSBtoRGB(gray?hue/360f:hsv[0]+turn,gray?.42f:hsv[1],hsv[2]);
                }
            }
            tone=tone(pixels);
        }
    }
    /** The strongest color of a picture. */
    static int tone(int[] pixels) {
        double r=0,g=0,b=0,all=0;
        var hsv=new float[3];
        for (int c:pixels) if (c!=0) {
            Color.RGBtoHSB(c>>16&255,c>>8&255,c&255,hsv);
            double weight=.02+hsv[1]*hsv[1]*hsv[2]*hsv[2];
            r+=(c>>16&255)*weight;
            g+=(c>>8&255)*weight;
            b+=(c&255)*weight;
            all+=weight;
        }
        return all==0?0x9a9aa6:(int)(r/all)<<16|(int)(g/all)<<8|(int)(b/all);
    }

    // ---- The settings ----
    /** Whether the totems of the game look like the chosen one. */
    static boolean enabled;
    static boolean glint,particles=true,special;
    private static String chosen="trollface";
    /** The totem of the game changed: another one, other pixels or other options. */
    static int revision;

    static void load(Properties p) {
        look(p);
        own=p.getProperty("totem.own","");
        hues=p.getProperty("totem.hues","");
        all=null;
    }
    /** Without the pictures: they stay as they are, also while the page with them is open. */
    static void look(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("totem.enabled","false"));
        glint=Boolean.parseBoolean(p.getProperty("totem.glint","false"));
        particles=Boolean.parseBoolean(p.getProperty("totem.particles","true"));
        special=Boolean.parseBoolean(p.getProperty("totem.special","false"));
        chosen=p.getProperty("totem.chosen","trollface");
        revision++;
    }
    static void save(Properties p) {
        if (all!=null) {
            var names=new StringBuilder();
            var colors=new StringBuilder();
            for (var t:all) {
                if (t.own()) names.append(names.isEmpty()?"":",").append(t.key);
                if (t.hue>=0) colors.append(colors.isEmpty()?"":",").append(t.key).append(':').append(t.hue);
            }
            own=names.toString();
            hues=colors.toString();
        }
        p.setProperty("totem.enabled",Boolean.toString(enabled));
        p.setProperty("totem.glint",Boolean.toString(glint));
        p.setProperty("totem.particles",Boolean.toString(particles));
        p.setProperty("totem.special",Boolean.toString(special));
        p.setProperty("totem.chosen",chosen);
        p.setProperty("totem.own",own);
        p.setProperty("totem.hues",hues);
    }

    // ---- The pictures ----
    private static String own="",hues="";
    private static List<Totem> all;
    private static CompletableFuture<List<Totem>> loading;
    private static Path folder() { return HudSettings.CONFIG.resolve("nova-visuals-totems"); }

    /** All of them, or null while they are still read. The own ones are the last. */
    static List<Totem> all() {
        if (all!=null) return all;
        if (loading==null) {
            String keys=own;
            var folder=folder();
            loading=CompletableFuture.supplyAsync(()->read(folder,keys),Workers.POOL);
        }
        if (!loading.isDone()) return null;
        all=loading.join();
        loading=null;
        for (String part:hues.split(",")) {
            int at=part.indexOf(':');
            var t=at<0?null:find(part.substring(0,at));
            if (t==null) continue;
            try { t.hue(Math.floorMod(Integer.parseInt(part.substring(at+1)),360)); }
            catch (NumberFormatException ignored) { /* Then it keeps its own color. */ }
        }
        revision++;
        return all;
    }
    private static List<Totem> read(Path folder,String keys) {
        var list=new ArrayList<Totem>();
        try (var in=Totems.class.getResourceAsStream("/assets/nova_visuals/totems/totems.png")) {
            if (in==null) throw new IOException("The totems are missing");
            var sheet=ImageIO.read(in);
            for (int i=0;i<NAMES.length;i++) {
                var base=solid(sheet.getRGB(i*SIDE,0,SIDE,SIDE,null,0,SIDE));
                int[] marks=sheet.getRGB(i*SIDE,SIDE,SIDE,SIDE,null,0,SIDE);
                var main=new boolean[PIXELS];
                for (int k=0;k<PIXELS;k++) main[k]=marks[k]<0;
                list.add(new Totem(NAMES[i].toLowerCase(java.util.Locale.ROOT).replace(' ','_'),NAMES[i],i<15?MEMES:MOBS,base,main));
            }
        } catch (IOException e) { throw new CompletionException(e); }
        for (String key:keys.split(",")) {
            if (!key.matches("own-\\d{1,6}")) continue;
            try {
                var picture=ImageIO.read(folder.resolve(key+".png").toFile());
                if (picture==null || picture.getWidth()!=SIDE || picture.getHeight()!=SIDE) throw new IOException("Not a totem: "+key);
                list.add(mine(key,solid(picture.getRGB(0,0,SIDE,SIDE,null,0,SIDE))));
            } catch (IOException e) { System.err.println("Nova Visuals could not read a totem: "+e); }
        }
        return list;
    }
    private static Totem mine(String key,int[] pixels) { return new Totem(key,Lang.with("My totem {0}",Integer.parseInt(key.substring(4))),MINE,pixels,null); }
    /** Every pixel is there completely or not at all. */
    private static int[] solid(int[] argb) {
        for (int i=0;i<argb.length;i++) argb[i]=argb[i]>>>24<128?0:argb[i]|0xff000000;
        return argb;
    }
    static Totem find(String key) {
        if (all!=null) for (var t:all) if (t.key.equals(key)) return t;
        return null;
    }
    /** The one in the game. Null while they are still read. */
    static Totem chosen() {
        if (all()==null) return null;
        var t=find(chosen);
        return t==null?all.getFirst():t;
    }
    static void choose(Totem t) {
        chosen=t.key;
        revision++;
    }
    /** Another color for this one. */
    static void hue(Totem t,int hue) {
        t.hue(hue);
        if (t==chosen()) revision++;
    }

    // ---- The own ones ----
    static int mine() {
        int n=0;
        if (all!=null) for (var t:all) if (t.own()) n++;
        return n;
    }
    /** A new totem of the player. Null when there are too many. */
    static Totem add(int[] pixels) {
        if (all()==null || mine()>=MOST) return null;
        int number=1;
        while (find("own-"+number)!=null) number++;
        var t=mine("own-"+number,pixels);
        all.add(t);
        write(t);
        return t;
    }
    static void change(Totem t,int[] pixels) {
        t.set(pixels);
        write(t);
        if (t==chosen()) revision++;
    }
    static void remove(Totem t) {
        if (!t.own()) return;
        boolean worn=t==chosen();
        all.remove(t);
        if (worn) choose(all.getFirst());
        var file=folder().resolve(t.key+".png");
        Workers.FILES.execute(()->{
            try { Files.deleteIfExists(file); }
            catch (IOException e) { System.err.println("Nova Visuals could not delete a totem: "+e); }
        });
    }
    private static void write(Totem t) {
        var folder=folder();
        int[] pixels=t.base.clone();
        Workers.FILES.execute(()->{
            try {
                Files.createDirectories(folder);
                var picture=new BufferedImage(SIDE,SIDE,BufferedImage.TYPE_INT_ARGB);
                picture.setRGB(0,0,SIDE,SIDE,pixels,0,SIDE);
                var part=folder.resolve(t.key+".tmp");
                ImageIO.write(picture,"png",part.toFile());
                Files.move(part,folder.resolve(t.key+".png"),StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) { System.err.println("Nova Visuals could not save a totem: "+e); }
        });
    }

    // ---- A picture of the player ----
    private static volatile Path picked;
    private static volatile boolean asking;
    private static SDL_DialogFileCallback answer;
    private static SDL_DialogFileFilter.Buffer filters;
    private static ByteBuffer words,endings;
    private static CompletableFuture<int[]> making;

    /** Opens the file window of the system. Its answer comes later, and maybe on another thread. */
    static void ask() {
        if (asking) return;
        if (answer!=null) free();
        asking=true;
        words=MemoryUtil.memUTF8("Pictures");
        endings=MemoryUtil.memUTF8("png;jpg;jpeg;gif;bmp");
        filters=SDL_DialogFileFilter.malloc(1);
        filters.get(0).name(words).pattern(endings);
        answer=SDL_DialogFileCallback.create((user,list,filter)->{
            try {
                long first=list==0?0:MemoryUtil.memGetAddress(list);
                if (first!=0) picked=Path.of(MemoryUtil.memUTF8(first));
            } catch (RuntimeException ignored) { /* A name that Java cannot open. */
            } finally { asking=false; }
        });
        SDLDialog.SDL_ShowOpenFileDialog(answer,0,Minecraft.getInstance().getWindow().handle(),filters,(CharSequence)null,false);
    }
    private static void free() {
        answer.free();
        filters.free();
        MemoryUtil.memFree(words);
        MemoryUtil.memFree(endings);
        answer=null;
    }
    static void use(Path file) { picked=file; }
    /** The picture the player has picked as the pixels of a totem, once. Null as long as there is none. */
    static int[] picture() {
        if (making!=null) {
            if (!making.isDone()) return null;
            var done=making;
            making=null;
            try { return done.join(); }
            catch (CompletionException e) {
                NotificationsHud.friend(MenuIcon.TOTEM,"Totems",e.getCause() instanceof Unreadable?e.getCause().getMessage():"This picture cannot be opened");
                return null;
            }
        }
        var file=picked;
        picked=null;
        if (file!=null) making=CompletableFuture.supplyAsync(()->{
            try {
                if (!Files.isRegularFile(file) || Files.size(file)>40L<<20) throw new Unreadable("This file is too large");
                var picture=ImageIO.read(new ByteArrayInputStream(Files.readAllBytes(file)));
                if (picture==null) throw new Unreadable("Use a PNG, JPG or GIF");
                return shrink(picture);
            } catch (IOException e) { throw new CompletionException(e); }
        },Workers.POOL);
        return null;
    }
    private static final class Unreadable extends IOException {
        Unreadable(String text) { super(text); }
    }
    /** A texture keeps its pixels. Anything else is cut to what is on it and gets the average color of every place. */
    static int[] shrink(BufferedImage from) throws IOException {
        int w=from.getWidth(),h=from.getHeight();
        if ((long)w*h>50_000_000L) throw new Unreadable("This file is too large");
        int[] argb=from.getRGB(0,0,w,h,null,0,w);
        var out=new int[PIXELS];
        if (w==h && w<=SIDE && SIDE%w==0) {
            int step=SIDE/w;
            for (int i=0;i<PIXELS;i++) out[i]=argb[i/SIDE/step*w+i%SIDE/step];
            return solid(out);
        }
        int left=w,right=-1,top=h,bottom=-1;
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) if (argb[y*w+x]>>>24>=128) {
            left=Math.min(left,x);
            right=Math.max(right,x);
            top=Math.min(top,y);
            bottom=Math.max(bottom,y);
        }
        if (right<0) throw new Unreadable("This picture is empty");
        double side=Math.max(right-left+1,bottom-top+1)/(double)SIDE,startX=(left+right+1)*.5-side*SIDE*.5,startY=(top+bottom+1)*.5-side*SIDE*.5;
        for (int j=0;j<SIDE;j++) for (int i=0;i<SIDE;i++) {
            int x0=(int)Math.floor(startX+i*side),x1=Math.max(x0+1,(int)Math.floor(startX+(i+1)*side)),y0=(int)Math.floor(startY+j*side),y1=Math.max(y0+1,(int)Math.floor(startY+(j+1)*side));
            long a=0,r=0,g=0,b=0,n=0;
            for (int y=y0;y<y1;y++) for (int x=x0;x<x1;x++) {
                n++;
                if (x<0 || y<0 || x>=w || y>=h) continue;
                int c=argb[y*w+x],alpha=c>>>24;
                a+=alpha;
                r+=(long)(c>>16&255)*alpha;
                g+=(long)(c>>8&255)*alpha;
                b+=(long)(c&255)*alpha;
            }
            if (a*2>=n*255) out[j*SIDE+i]=0xff000000|(int)(r/a)<<16|(int)(g/a)<<8|(int)(b/a);
        }
        return out;
    }
    /** At the end of this version of the mod. A window that is still open keeps what it needs. */
    static void leave() {
        if (answer!=null && !asking) free();
        TotemItem.release();
        TotemStage.release();
    }
}
