package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import nova.visuals.FriendsAtlas.Tile;
import nova.visuals.ShaderLab.Entry;
import nova.visuals.ShaderLab.Stage;
import nova.visuals.ShaderPack.Option;
import nova.visuals.ShaderPack.Type;
import org.joml.Matrix3x2f;
import static nova.visuals.FriendsAtlas.*;

/**
 * The Shader Editor: finished shader packs that the player has added, and all their settings. The picture of the game is always at the
 * same place, and below it stand either the packs or the settings of the chosen one. What runs is WorldShader, what is seen here is one
 * element with one draw call. Render thread only.
 */
final class ShaderPage {
    /** Loaded together with the other pipelines. */
    static final class Pipeline {
        private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/lab"),SHAPES=Identifier.fromNamespaceAndPath("nova_visuals","core/friends");
        static final RenderPipeline PAGE=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/lab"))
                .withVertexShader(SHAPES).withFragmentShader(SHADER)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withVertexBinding(0,VertexFormat.builder(0)
                        .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                        .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                        .addAttribute("UV1",GpuFormat.RG16_SINT)
                        .addAttribute("UV2",GpuFormat.RG16_SINT)
                        .addAttribute("UV3",GpuFormat.RG32_FLOAT)
                        .addAttribute("LineWidth",GpuFormat.R32_FLOAT).build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false).build();
    }

    // ---- The layout, in units of the menu from the corner of the page. lab.fsh knows the sizes of the pictures. ----
    static final int X=Studio.X,Y=Studio.Y,W=Studio.W,H=Studio.H;
    /** The picture is always at the same place. Only what lies below it changes. */
    static final int STAGE_W=W-64,STAGE_H=720,TILE_W=386,TILE_H=217;
    private static final int LEFT=32,TOP=24,RIGHT=LEFT+STAGE_W,FLOOR=TOP+STAGE_H,DECK=FLOOR+20,DECK_H=H-DECK-32,END=DECK+DECK_H;
    // The library: the place for a file, and the shaders beside it in two rows.
    private static final int BLOCK_W=430,STRIP=LEFT+BLOCK_W+20,STRIP_W=RIGHT-STRIP,GAP=16;
    // The studio: what there is on the left, and its settings in three columns.
    private static final int RAIL_W=226,MAIN=LEFT+RAIL_W+16,MAIN_W=RIGHT-MAIN,COLUMNS=3,ROW_W=(MAIN_W-78)/3,ROW_H=56,LIST=DECK+70,LIST_H=END-14-LIST;
    private static double column(int i) { return MAIN+18+i*(ROW_W+12); }
    private static final int GAME_W=330,SCENES_W=650,TOOL_H=54;

    // The kinds and the pictures of lab.fsh.
    private static final int WORDS=0,BOX=1,FRAME=2,DOT=3,SPINNER=4,ROOM=5,BLOCK=6,PROGRESS=7,TILE=8,MONITOR=9,AMBIENT=10,GLASS=13,
            SWITCH=14,PRISM=17,SHADE=18;

    // ---- The colors by what they mean ----
    private int text() { return theme==1?0x202129:0xeeeeee; }
    private int second() { return theme==1?0x555764:0xa5a5a5; }
    private int muted() { return theme==1?0x696b77:0x919191; }
    private int warn() { return theme==1?0xb41932:0xff777a; }
    /** Small words in the accent have to be readable on white too. */
    private int ink() { return theme==1?mix(accent,0x202129,.36):accent; }
    private int soft(double hover) { return theme==1?mix(0xeceef6,0xdfe3f0,hover):mix(0x222226,0x303036,hover); }
    private static int mix(int a,int b,double t) { return t<=0?a:t>=1?b:Wings.mix(a,b,t)&0xffffff; }
    private static final int WHITE=0xf6f3fa,SNOW=0xb7b0bd,GLASS_INK=0x17151e;

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    private static double near(double from,double to,double dt,double rate,double close) {
        double next=follow(from,to,dt,rate);
        return Math.abs(next-to)<close?to:next;
    }
    private static float light(float from,boolean on,double dt,double rate) { return (float)near(from,on?1:0,dt,rate,.004); }
    private static double fade(double t) {
        t=Math.clamp(t,0.,1.);
        return t*t*(3-2*t);
    }
    private static double glide(double t) {
        double r=1-Math.clamp(t,0.,1.);
        return 1-r*r*r*(4-3*r);
    }
    private static double lerp(double a,double b,double t) { return a+(b-a)*t; }

    // ---- What can be pressed ----
    private enum Look { SOFT,GLASS,DISC,SEGMENT,DARK,ROW }
    private final class Button {
        final Look look;
        final Runnable action;
        MenuIcon icon;
        Tile word;
        double x,y,w,h;
        boolean lit,off,gone,warn;
        /** It lies on the picture, so it is dark glass with white words in both themes. */
        boolean above;
        /** One of the list on the left, that has a ground only when it is chosen. */
        boolean rail;
        float hover,press,on;
        private final IconStage.Clock clock;
        private final IconLayer.Icon[][] icons=new IconLayer.Icon[2][];
        private final int[] inks=new int[2];
        private double iconX;
        Button(Look look,MenuIcon icon,Runnable action) {
            this.look=look;
            this.icon=icon;
            this.action=action;
            clock=new IconStage.Clock(.3);
        }
        Button at(double x,double y,double w,double h) {
            this.x=x;
            this.y=y;
            this.w=w;
            this.h=h;
            return this;
        }
        Button word(String english,float size) { return name(Lang.of(english),size); }
        /** A name of a pack stays as it is. */
        Button name(String s,float size) {
            int room=(int)(w-(icon==null?0:size+16)-20);
            // A longer word of another language gets smaller before it would be cut.
            word=atlas.text(s,SEMIBOLD,Math.max(size*.68f,Math.min(size,(float)Math.floor(2*size*room/Math.max(1,width(s,SEMIBOLD,size)))*.5f)),room);
            return this;
        }
        void advance(double dt,boolean here) {
            boolean over=here && hold==Hold.NONE && has(px,py);
            hover=light(hover,over,dt,14);
            press=light(press,pressed==this && over,dt,26);
            on=light(on,lit,dt,12);
        }
        boolean has(double px,double py) { return !gone && !off && px>=x && px<x+w && py>=y && py<y+h; }
        IconLayer.Icon[] icon(int rgb,double size,double at) {
            if (icons[theme]==null || inks[theme]!=rgb || iconX!=at || icons[theme][0].symbol()!=icon) {
                if (iconX!=at) icons[0]=icons[1]=null;
                iconX=at;
                inks[theme]=rgb;
                float s=(float)size/24;
                icons[theme]=new IconLayer.Icon[]{new IconLayer.Icon(icon,0,0,s,s,rgb,1,null,(float)-at,(float)(-h*.5),(float)(w-at),(float)(h*.5))};
            }
            return icons[theme];
        }
    }
    /** Buttons in one row, of which one is chosen. The light glides from one to the next. */
    private final class Segments {
        final Button[] all;
        double at=-1,wide;
        float seen=1;
        Segments(int count,MenuIcon[] icons,java.util.function.IntConsumer choose) {
            all=new Button[count];
            for (int i=0;i<count;i++) {
                int own=i;
                all[i]=new Button(Look.SEGMENT,icons==null?null:icons[i],()->choose.accept(own));
            }
        }
        /** Every word gets the room that it needs. */
        void lay(String[] english,double x,double y,double w,double h,float size) { names(java.util.Arrays.stream(english).map(Lang::of).toArray(String[]::new),x,y,w,h,size); }
        void names(String[] words,double x,double y,double w,double h,float size) {
            double sum=0;
            var need=new double[words.length];
            for (int i=0;i<words.length;i++) sum+=need[i]=width(words[i],SEMIBOLD,size)+(all[i].icon==null?30:size+44);
            for (int i=0;i<words.length;i++) {
                double own=need[i]*w/sum;
                all[i].at(x,y,own,h).name(words[i],size);
                x+=own;
            }
        }
        /** Below zero is none of them. */
        void advance(int chosen,double dt) {
            seen=light(seen,chosen>=0,dt,12);
            for (int i=0;i<all.length;i++) all[i].lit=i==chosen;
            if (chosen<0 || chosen>=all.length) return;
            var b=all[chosen];
            if (seen<.05) at=-1;
            at=at<0?b.x:near(at,b.x,dt,17,.1);
            wide=wide==0?b.w:near(wide,b.w,dt,17,.1);
        }
    }
    private record Job(Button button,int rgb,double size,double at,double x,double y,double scale,double opacity) {}
    private final ArrayList<Job> jobs=new ArrayList<>();

    /** A setting of the shader. */
    private final class Row {
        final Option o;
        final int index;
        double x,y,w=ROW_W,h;
        /** Red, green and blue that belong together in a pack, or null. */
        int[] trio;
        /** Which word of two means that it is on. */
        int yes=1;
        /** Where a slider with steps stands. It glides from one to the next. */
        double at=-1;
        final double[] ats={-1,-1,-1};
        Tile title;
        float hover,held,changed;
        Toggle toggle;
        double seen=Double.NaN;
        String value="";
        Tile valueWord;
        Tile[] words;
        /** The same in the closed row, where there is less room. */
        Tile[] brief;
        /** The choices side by side in the row, when they fit there. Otherwise the row opens to a list of them. */
        double[] wordX,wordW;
        float[] on;
        boolean opened;
        float open;
        /** Where the light of the chosen one is. It glides to the next. */
        double lit=-1,litW;
        /** What is said about it when the mouse rests there: its whole name if it did not fit, and the words of its file. */
        String name="",about="";
        Row(Option o,int index) {
            this.o=o;
            this.index=index;
        }
        double[] v() { return entry.values()[index]; }
        /** Too many choices for buttons become a slider with their words. */
        boolean slides() { return trio==null && o.type==Type.CHOICE && (o.values.length>9 || o.values.length>4 && WorldPack.numeric(o)); }
        /** Which of the choices lies there, or below zero. */
        int choice(double lx,double ly) {
            if (lists()) {
                int k=(int)Math.floor((ly-ROW_H)/CHOICE_H);
                return open<.9 || lx<0 || lx>=w || k<0 || k>=words.length?-1:k;
            }
            for (int k=0;k<words.length;k++) if (lx>=wordX[k] && lx<wordX[k]+wordW[k] && ly>=0 && ly<ROW_H) return k;
            return -1;
        }
        boolean lists() { return words!=null && wordX==null; }
        boolean switches() { return o.type==Type.SWITCH || toggle!=null; }
        boolean isOn() { return o.type==Type.SWITCH?v()[0]>=.5:chosen()==yes; }
        double step(int index) { return entry.values()[index][0]/Math.max(1,o.values.length-1); }
        double part() { return at<0?chosen()/(double)(o.values.length-1):at; }
        double partStart() { return o.start[0]/(o.values.length-1); }
        int chosen() {
            for (int i=0;i<o.values.length;i++) if (o.values[i]==v()[0]) return i;
            return 0;
        }
    }
    /** The way to another page of a pack. */
    private final class Door {
        final WorldPack.Page page;
        final Tile title;
        final Button button;
        private final int[] all;
        double y;
        float changed;
        Tile count;
        private int counted=-1;
        Door(WorldPack.Page page) {
            this.page=page;
            title=fit(page.title,SEMIBOLD,21,ROW_W-150);
            button=new Button(Look.ROW,icon(page),()->turn(page,1)).at(0,0,ROW_W,ROW_H);
            var inside=new java.util.LinkedHashSet<Integer>();
            page.all(inside);
            all=inside.stream().mapToInt(i->i).toArray();
        }
        void advance(double dt) {
            int n=0;
            for (int i:all) if (entry.values()[i][0]!=entry.pack.options.get(i).start[0]) n++;
            changed=light(changed,n>0,dt,10);
            if (n==counted) return;
            counted=n;
            count=atlas.text(Integer.toString(n>0?n:all.length),SEMIBOLD,19,0);
        }
        private static MenuIcon icon(WorldPack.Page page) {
            String s=(page.id+' '+page.title).toUpperCase(java.util.Locale.ROOT);
            for (int i=0;i<DOORS.length;i++) if (s.matches(".*(?:"+DOORS[i]+").*")) return DOOR_ICONS[i];
            return MenuIcon.SLIDERS;
        }
    }
    private static final String[] DOORS={"PERFORMANCE|QUALITY","WATER|OCEAN|RAIN|WEATHER|PUDDLE","CLOUD|FOG|ATMOSPH","NETHER|LAVA|FIRE","END_|THE END","NIGHT|MOON|STAR","AURORA|NEBULA","SHADOW","BLUR|MOTION","CAMERA|VIEW|LENS","COLOR|GRADING|TONE",
            "GLOW|BLOOM|EMISS|ORE","LIGHT|SUN","WAV|WIND|FOLIAGE","PBR|MATERIAL|BLOCK|REFLECT","OUTLINE|SELECT","HAND","PLAYER|ENTIT","WORLD|DIMENSION","SKY"};
    private static final MenuIcon[] DOOR_ICONS={MenuIcon.GAUGE,MenuIcon.RAIN,MenuIcon.FOG,MenuIcon.FIRE,MenuIcon.PLANET,MenuIcon.NIGHT,MenuIcon.NEBULA,MenuIcon.SHADOW,MenuIcon.MOTION_BLUR,MenuIcon.EYE,MenuIcon.DROPPER,
            MenuIcon.SPARKLES,MenuIcon.SUN,MenuIcon.LEAF,MenuIcon.CUBE,MenuIcon.HIGHLIGHT,MenuIcon.HANDS,MenuIcon.PERSON,MenuIcon.WORLD,MenuIcon.SUNSET};
    private final ArrayList<Door> doors=new ArrayList<>();
    /** The sliders below the picture of a pack. */
    private final ArrayList<Row> quick=new ArrayList<>();
    /** A heading between the settings. */
    private record Group(Tile title,double y) {}
    private final ArrayList<Row> rows=new ArrayList<>();
    private final ArrayList<Group> groups=new ArrayList<>();

    /** A shader in the library. */
    private final class Card {
        final Entry entry;
        double x,y;
        Tile name,kind,badge,trouble;
        float hover,press,shown,ask,chosen;
        final Button trash=new Button(Look.DARK,MenuIcon.TRASH,this::remove);
        long asked;
        /** Its place among the small pictures in this frame, or below zero. */
        int region=-1;
        Card(Entry entry) { this.entry=entry; }
        private void remove() {
            if (now-asked<2_600_000_000L) {
                ShaderLab.remove(entry);
                return;
            }
            asked=now;
        }
    }
    private final IdentityHashMap<Entry,Card> known=new IdentityHashMap<>();
    private final ArrayList<Card> cards=new ArrayList<>();
    private final ArrayList<Entry> visible=new ArrayList<>();

    final FriendsAtlas atlas;
    private final long created=System.nanoTime();
    private long start,now,last;
    private int built=-1,words=-1;
    ShaderPage(FriendsAtlas atlas) {
        this.atlas=atlas;
        ShaderLab.calm();
        if (ShaderLab.loaded()) WorldShader.sync();
    }

    // ---- Which of both is seen ----
    /** What stands on the stage. The studio works on it, and in the library it is the chosen one. */
    private Entry entry;
    private boolean studio;
    /** 1 when there is no shader yet. Then the place for a file is as large as the page. */
    private double bare;
    /** From the library, 0, to the studio, 1. Everything that changes between them follows this one number, so it can turn around anywhere. */
    private double way;
    /** The light that brings the next picture, from 0 to 1, and how the two places of the stage were when it began. */
    private double wipe=1;
    private int slot,came;
    private final boolean[] blank={true,true};
    private Tile oldTitle,oldAuthor;
    private long picked;

    /** Takes another shader onto the stage. */
    private void pick(Entry e) {
        if (entry==e) return;
        if (entry!=null) ShaderLab.save();
        oldTitle=title;
        oldAuthor=author;
        picked=now;
        entry=e;
        page=null;
        profiles=null;
        // Another pack has other profiles, or none.
        profileOf=-1;
        fpsAt=0;
        quick.clear();
        rows.clear();
        doors.clear();
        order.clear();
        rowsOf=null;
        section=0;
        next=null;
        seeking=false;
        find.clear();
        scroll=wanted=0;
        built=-1;
    }
    private void open(Entry e) {
        if (studio) return;
        pick(e);
        studio=true;
        UiSounds.play(UiSounds.Kind.OPEN);
    }
    private void back() {
        if (!studio) return;
        studio=false;
        ShaderLab.save();
        if (ShaderLab.entries.contains(entry)) WorldShader.shoot(entry);
        seek(false);
        UiSounds.play(UiSounds.Kind.CLOSE);
        layCards();
        show(known.get(entry));
    }
    /** Escape. False when the menu itself has to answer. */
    boolean close() {
        if (!studio) return false;
        if (section==0 && page!=null && page.parent!=null) turn(page.parent,-1);
        else back();
        return true;
    }

    // ---- The library ----
    private double libScroll,libWanted,libLimit;
    private float heat,failed;
    private double shake;
    private final ArrayList<Tile> blockTitle=new ArrayList<>(),blockDetail=new ArrayList<>(),blockMore=new ArrayList<>();
    private final Button choose=new Button(Look.GLASS,MenuIcon.UPLOAD,()->{
        ShaderLab.calm();
        ShaderLab.ask();
    }),
            adjust=new Button(Look.GLASS,MenuIcon.SLIDERS,()->open(entry));

    private void layCards() {
        cards.clear();
        // The newest file comes first.
        for (int i=ShaderLab.entries.size()-1;i>=0;i--) {
            var e=ShaderLab.entries.get(i);
            var c=known.computeIfAbsent(e,Card::new);
            int n=cards.size();
            c.x=STRIP+n/2*(TILE_W+GAP);
            c.y=DECK+n%2*(TILE_H+GAP);
            c.trash.at(c.x+TILE_W-58,c.y+14,44,44);
            c.trash.gone=!e.mine;
            cards.add(c);
        }
        libLimit=Math.max(0,(cards.size()+1)/2*(TILE_W+GAP)-GAP-STRIP_W);
        libWanted=Math.min(libWanted,libLimit);
    }
    /** Moves the strip so that the whole card is seen. */
    private void show(Card c) {
        if (c==null || !cards.contains(c)) return;
        double x=c.x-STRIP;
        libWanted=Math.clamp(libWanted,Math.min(libLimit,Math.max(0,x+TILE_W+40-STRIP_W)),Math.min(libLimit,Math.max(0,x-40)));
    }
    private static String kind(Entry e) {
        return e.pack==null || e.pack.author.isEmpty()?"Iris":"Iris  ·  "+e.pack.author;
    }
    private void block(ArrayList<Tile> to,String s,int face,float size,int most,int room) {
        to.clear();
        if (s.isBlank()) return;
        for (String line:FriendsAtlas.lines(s.strip().replaceAll("\\s+"," "),face,size,room)) if (to.size()<most) to.add(atlas.text(line,face,size,room+6));
    }
    private final String[] said={"","",""};
    private void words(boolean wide) {
        block(blockTitle,said[0],SEMIBOLD,wide?46:28,2,wide?1200:BLOCK_W-56);
        block(blockDetail,said[1],REGULAR,wide?25:19,3,wide?1000:BLOCK_W-56);
        block(blockMore,said[2],REGULAR,wide?20:17,2,wide?1000:BLOCK_W-56);
    }
    private void buildLibrary() {
        layCards();
        for (var c:cards) {
            var e=c.entry;
            c.name=fit(e.title(),SEMIBOLD,24,TILE_W-48);
            c.kind=atlas.text(kind(e),REGULAR,17,TILE_W-48);
            c.badge=ShaderLab.used(e)?atlas.text(Lang.of("In the game"),SEMIBOLD,17,0):null;
            c.trouble=e.refusal==null?null:atlas.text(Lang.of(e.refusal.why),MEDIUM,18,TILE_W-48);
        }
        String title,detail,more="";
        switch(ShaderLab.stage) {
            case READ -> { title=ShaderLab.coming; detail=Lang.of("Reading the file"); }
            case CHECK -> { title=ShaderLab.coming; detail=Lang.of("Checking the shader pack"); }
            case DONE -> { title=ShaderLab.coming; detail=Lang.of("Added to your shader packs"); }
            case FAILED -> {
                title=Lang.of("This file does not fit");
                detail=Lang.of(ShaderLab.refused.why);
                more=ShaderLab.refused.detail;
            }
            default -> {
                title=Lang.of("Drop a shader pack here");
                detail=Lang.of("The archive as you have downloaded it, or its folder");
                more=Lang.with("For example {0}","Complementary, BSL, Photon");
            }
        }
        said[0]=title;
        said[1]=detail;
        said[2]=more;
        words(wideWords=bare>.5);
        choose.at(0,0,270,56).word(ShaderLab.stage==Stage.FAILED?"Choose another":"Choose a file",22);
        adjust.at(LEFT+28,FLOOR-24-58,250,58).word("Adjust",23);
    }

    // ---- The studio ----
    /** Where the line between before and after stands, and where it goes. */
    private double split;
    /** Both sides are seen from the beginning. Later it stays where the player has left it. */
    private static double rest=STAGE_W*.5;
    private boolean comparing;
    private float pairs;
    private double scroll,wanted,length;
    private float barHeat;
    private Tile title,author,studioTitle,studioAuthor,settings,before,after,noOptions,gameWord;
    private final Toggle game=new Toggle(false);
    private float gameHover;
    /** Whether the game gets the changes of the page by itself. */
    private final Toggle auto=new Toggle(ShaderLab.auto);
    private float autoHover;
    private Tile autoTitle,autoWord;
    private static final int AUTO=DECK+168,AUTO_H=52;
    private boolean overAuto() { return px>=LEFT+14 && px<LEFT+RAIL_W-14 && py>=AUTO && py<AUTO+AUTO_H; }
    private final Button home=new Button(Look.DISC,MenuIcon.BACK,this::back),
            compare=new Button(Look.SOFT,MenuIcon.EYE,()->{}),
            surprise=new Button(Look.SOFT,MenuIcon.DICE,this::surprise),
            reset=new Button(Look.SOFT,MenuIcon.RESET,this::reset);
    private static final MenuIcon[] SCENE_ICONS={MenuIcon.WORLD,MenuIcon.SUN,MenuIcon.SUNSET,MenuIcon.NIGHT,MenuIcon.RAIN};
    private static final String[] SCENES={"Your world","Day","Sunset","Night","Rain"},LOOKS={"A","B","C"};
    private final Segments scenes=new Segments(5,SCENE_ICONS,i->ShaderLab.view=ShaderLab.View.values()[i]),
            looks=new Segments(3,null,i->{ entry.look=i; ShaderLab.save(); });
    {
        for (var b:scenes.all) b.above=true;
        home.above=compare.above=true;
    }
    /** What the right side of the studio shows: the settings of the pack, or its profiles and what it costs. */
    private int section;
    private final Button[] sections={new Button(Look.ROW,MenuIcon.SLIDERS,()->section(0)),new Button(Look.ROW,MenuIcon.GAUGE,()->section(1))};
    private double sectionAt=-1;
    private Tile looksTitle;
    private final ArrayList<Tile> footer=new ArrayList<>();
    private Object footerOf;
    private Row overRow;

    // What lies in the middle goes first and only then the next comes, so nothing ever changes in one leap.
    private Runnable next;
    private double gone;
    private void change(int direction,Runnable to) {
        if (next==null) gone=0;
        next=to;
        turnWay=direction;
    }
    private void section(int to) {
        if (section==to && next==null) return;
        if (seeking) seek(false);
        change(to>section?1:-1,()->section=to);
        sectionTo=to;
    }
    private int sectionTo;

    private void buildStudio() {
        var e=entry;
        String name=e.title();
        title=fit(name,SEMIBOLD,54,840);
        author=atlas.text(kind(e),REGULAR,23,840);
        studioTitle=fit(name,SEMIBOLD,24,440);
        studioAuthor=atlas.text(kind(e),REGULAR,17,440);
        before=atlas.text(Lang.of("Before"),SEMIBOLD,19,0);
        after=atlas.text(Lang.of("After"),SEMIBOLD,19,0);
        change=atlas.text(Lang.of("Applying the change"),MEDIUM,19,0);
        details=atlas.text(Lang.of("Adding the details"),MEDIUM,19,0);
        begins=atlas.text(Lang.of("Starting the shader"),MEDIUM,19,0);
        gameWord=fit(Lang.of("Use in the game"),SEMIBOLD,22,GAME_W-130);
        home.at(LEFT+20,TOP+20,56,56);
        compare.at(LEFT+20,FLOOR-20-TOOL_H,200,TOOL_H).word("Compare",21);
        scenes.lay(SCENES,RIGHT-20-SCENES_W,FLOOR-20-TOOL_H,SCENES_W,TOOL_H,19);
        for (int i=0;i<5;i++) scenes.all[i].off=!ShaderLab.inWorld();
        String[] rail={"Settings","Profile"};
        for (int i=0;i<2;i++) sections[i].at(LEFT+14,DECK+14+i*58,RAIL_W-28,52).word(rail[i],21);
        reset.at(LEFT+14,END-14-50,RAIL_W-28,50).word("Reset",20);
        surprise.at(LEFT+14,END-14-50-58,RAIL_W-28,50).word("Random look",20);
        looks.lay(LOOKS,LEFT+14,END-14-50-58-58,RAIL_W-28,50,21);
        looksTitle=atlas.text(Lang.of("Looks"),MEDIUM,18,0);
        autoTitle=fit(Lang.of("Auto-apply"),MEDIUM,18,RAIL_W-36);
        autoWord=fit(Lang.with("after {0} s",7),SEMIBOLD,20,RAIL_W-28-75-30);
        noOptions=atlas.text(Lang.of("This shader has no settings of its own."),MEDIUM,21,900);
        buildPack();
    }
    private Entry rowsOf;
    private Row row(int i) {
        var o=entry.pack.options.get(i);
        var r=new Row(o,i);
        boolean two=o.type==Type.CHOICE && o.words.length==2 && (o.words[0]+o.words[1]).toUpperCase(java.util.Locale.ROOT).matches("OFFON|ONOFF");
        if (two) r.yes=o.words[0].equalsIgnoreCase("ON")?0:1;
        if (o.type==Type.SWITCH || two) r.toggle=new Toggle(r.isOn());
        else if (!r.slides()) {
            int n=o.words.length;
            r.words=new Tile[n];
            r.on=new float[n];
            double all=8,widest=0;
            for (int k=0;k<n;k++) {
                double wide=width(o.words[k],SEMIBOLD,18);
                all+=wide+24;
                widest=Math.max(widest,wide);
            }
            if (n<5 && width(o.title,MEDIUM,21)*.85+all+40<=ROW_W) {
                r.wordX=new double[n];
                r.wordW=new double[n];
                double at=ROW_W-8-all+4;
                for (int k=0;k<n;k++) {
                    r.words[k]=atlas.text(o.words[k],SEMIBOLD,18,0);
                    r.wordX[k]=at;
                    at+=r.wordW[k]=width(o.words[k],SEMIBOLD,18)+24;
                }
                title(r,o.title,(int)(ROW_W-all-38));
            } else {
                int room=(int)Math.min(180,widest+4);
                for (int k=0;k<n;k++) r.words[k]=fit(o.words[k],SEMIBOLD,19,ROW_W-90);
                r.brief=new Tile[n];
                for (int k=0;k<n;k++) r.brief[k]=fit(o.words[k],SEMIBOLD,19,room);
                title(r,o.title,ROW_W-84-room);
            }
        }
        if (r.words==null) title(r,o.title,ROW_W-110);
        if (!o.hint.isBlank()) r.about=o.hint;
        return r;
    }
    private void title(Row r,String s,int room) {
        r.title=fit(s,MEDIUM,21,room);
        r.name=width(s,MEDIUM,21)*.8>room?s:"";
    }

    // ---- A pack that Iris runs: the world itself is the picture, and the settings lie on many pages ----
    private WorldPack pack() { return entry==null || entry.pack==null?null:entry.pack.world; }
    private WorldPack.Page page;
    private final ArrayList<Object> order=new ArrayList<>();
    private Segments profiles;
    private Tile profileTitle,plain,ownValues,crumb;
    private double turned;
    private int turnWay=1;
    private boolean ran;
    private final FriendsField find=new FriendsField(40);
    private boolean seeking;
    private float seekOpen,upOpen;
    private int found=-1;
    private Tile findText,findHint,nothing;
    private final Button up=new Button(Look.DISC,MenuIcon.BACK,()->{ if (seeking) seek(false); else if (page!=null && page.parent!=null) turn(page.parent,-1); }),
            search=new Button(Look.DISC,MenuIcon.SEARCH,()->seek(!seeking)),
            apply=new Button(Look.GLASS,MenuIcon.CHECK,()->{ if (entry!=null) ShaderLab.commit(entry); }),
            retry=new Button(Look.GLASS,MenuIcon.RESET,WorldShader::again);
    /** The frames per second of the last seconds. */
    private final float[] history=new float[72];
    private int historyAt;
    private double historyTime,historyFrames,historyTop=60;
    private String fps="";

    private void buildPack() {
        var e=entry;
        fpsWord=atlas.text("FPS",MEDIUM,18,0);
        sizes=null;
        profileTitle=atlas.text(Lang.of("Profile"),SEMIBOLD,27,0);
        ownValues=atlas.text(Lang.of("Your own values"),MEDIUM,20,0);
        plain=WorldShader.plain<0?null:atlas.text(Lang.with("{0} without the shader",Math.round(WorldShader.plain)),MEDIUM,20,0);
        findHint=atlas.text(Lang.of("Find a setting"),REGULAR,21,ROW_W-140);
        nothing=atlas.text(Lang.of("Nothing has this name."),MEDIUM,21,ROW_W);
        up.at(MAIN+18,DECK+13,46,46);
        search.at(RIGHT-18-46,DECK+13,46,46);
        apply.at(search.x-14-250,DECK+11,250,50).word("Apply",22);
        retry.at(LEFT+STAGE_W*.5-120,TOP+STAGE_H*.5+44,240,52).word("Try again",21);
        footerOf=this;
        if (e.pack==null) {
            rows.clear();
            doors.clear();
            order.clear();
            settings=atlas.text(Lang.of("Settings"),SEMIBOLD,27,0);
            return;
        }
        var w=pack();
        if (profiles==null) {
            int n=w.profiles.size();
            profiles=new Segments(n,null,i->{
                for (var v:w.profiles.get(i).values().entrySet()) {
                    int at=w.number(v.getKey());
                    double to=WorldPack.hear(w.pack.options.get(at),v.getValue());
                    if (to>=0) entry.values()[at][0]=to;
                }
                ShaderLab.save();
            });
            quick.clear();
            for (int i:w.quick) quick.add(row(i));
        }
        var names=new String[w.profiles.size()];
        for (int i=0;i<names.length;i++) names[i]=w.profiles.get(i).title();
        if (names.length>0) profiles.names(names,column(0),LIST,3*ROW_W+24,54,20);
        for (int i=0;i<quick.size();i++) {
            var r=quick.get(i);
            r.x=column(i%3);
            r.y=LIST+(names.length>0?72:0)+i/3*65;
            r.h=ROW_H;
            title(r,r.o.title,ROW_W-100);
        }
        if (page==null || rowsOf!=e || found!=find.revision || !rows.isEmpty() && !e.pack.options.contains(rows.getFirst().o)) {
            if (page==null || rowsOf!=e) page=w.root;
            makePage();
        }
        head();
    }
    private void head() {
        settings=fit(page==null || page.parent==null?Lang.of("Settings"):page.title,SEMIBOLD,page==null || page.parent==null?27:25,460);
        var way=new StringBuilder();
        if (page!=null && page.parent!=null) for (var p=page.parent;p!=null;p=p.parent) way.insert(0,(p.parent==null?Lang.of("Settings"):p.title)+(way.isEmpty()?"":"  ›  "));
        crumb=way.isEmpty()?null:atlas.text(way.toString(),REGULAR,17,460);
    }
    private void turn(WorldPack.Page to,int direction) {
        change(direction,()->{
            page=to;
            seeking=false;
            find.clear();
            scroll=wanted=0;
            makePage();
            head();
        });
    }
    private void seek(boolean on) {
        if (seeking==on) return;
        seeking=on;
        boolean had=!find.empty();
        find.clear();
        found=find.revision;
        if (!on && had && pack()!=null && page!=null) change(0,()->{
            scroll=wanted=0;
            makePage();
        });
    }
    /** The place of the line for the keyboard of the system, or null while nobody writes. */
    HomePage.Place typing() { return studio && seeking?new HomePage.Place(X+(int)search.x-430,Y+(int)search.y,420,46):null; }
    void type(String s) { find.insert(s); }
    void key(net.minecraft.client.input.KeyEvent key,net.minecraft.client.Minecraft game) {
        if (key.key()==com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) seek(false);
        else find.key(key,game);
    }
    private void makePage() {
        rows.clear();
        doors.clear();
        order.clear();
        rowsOf=entry;
        found=find.revision;
        String[] asked=find.text.strip().toLowerCase(java.util.Locale.ROOT).split("\\s+");
        if (asked[0].isEmpty()) fill(page,null,null);
        else {
            fill(pack().root,asked,"");
            for (int i=order.size()-1;i>=0;i--) if (order.get(i) instanceof String && (i==order.size()-1 || order.get(i+1) instanceof String)) order.remove(i);
        }
        layRows();
        footerOf=this;
    }
    private static boolean fits(String s,String[] asked) {
        s=s.toLowerCase(java.util.Locale.ROOT);
        for (String a:asked) if (!s.contains(a)) return false;
        return true;
    }
    private void fill(WorldPack.Page from,String[] asked,String path) {
        var w=pack();
        if (asked!=null) order.add(path.isEmpty()?Lang.of("Settings"):path);
        var done=new java.util.HashSet<Integer>();
        for (var item:from.items) {
            if (rows.size()+doors.size()>=80) return;
            if (item instanceof WorldPack.Page p) {
                if (asked!=null && !fits(p.title,asked)) continue;
                var d=new Door(p);
                doors.add(d);
                order.add(d);
                continue;
            }
            int i=(Integer)item;
            if (done.contains(i)) continue;
            int[] c=w.color(i);
            boolean three=c!=null && from.items.contains(c[1]) && from.items.contains(c[2]);
            var o=entry.pack.options.get(i);
            if (asked!=null && !fits(o.title+' '+o.name.replace('_',' '),asked)) continue;
            var r=row(i);
            if (three) {
                for (int k:c) done.add(k);
                r.trio=c;
                String s=o.title.replaceFirst("(?i)\\s*\\b(?:red|r)\\b(?:\\s*[:-])?"," ").replaceAll("\\s+"," ").strip();
                title(r,s.isEmpty()?o.title:s,ROW_W-110);
            }
            rows.add(r);
            order.add(r);
        }
        if (asked!=null) for (var item:from.items) if (item instanceof WorldPack.Page p) fill(p,asked,path.isEmpty()?p.title:path+"  ›  "+p.title);
    }
    private double height(Row r) {
        if (r.trio!=null) return ROW_H+3*44+8;
        return r.lists()?ROW_H+fade(r.open)*(r.words.length*CHOICE_H+8):ROW_H;
    }
    private static final int CHOICE_H=46;
    // Everything goes into the shortest of the three columns. A list that is open counts as closed there, or its neighbours would change
    // their column while it opens.
    private final double[] ends=new double[COLUMNS],closed=new double[COLUMNS];
    private int shortest() {
        int at=0;
        for (int i=1;i<COLUMNS;i++) if (closed[i]<closed[at]-.5) at=i;
        return at;
    }
    /** The next one begins below all columns. */
    private void even(double gap) {
        double a=0,b=0;
        for (int i=0;i<COLUMNS;i++) {
            a=Math.max(a,ends[i]);
            b=Math.max(b,closed[i]);
        }
        Arrays.fill(ends,a==0?0:a+gap);
        Arrays.fill(closed,b==0?0:b+gap);
    }
    private void group(Tile t,double high) {
        groups.add(new Group(t,ends[0]+16));
        for (int i=0;i<COLUMNS;i++) {
            ends[i]+=high;
            closed[i]+=high;
        }
    }
    private void lay(Row r) {
        int at=shortest();
        r.x=column(at);
        r.y=ends[at];
        r.h=height(r);
        ends[at]+=r.h+9;
        closed[at]+=(r.lists()?ROW_H:r.h)+9;
    }
    private void laid() {
        length=0;
        for (double y:ends) length=Math.max(length,y-9);
        wanted=Math.clamp(wanted,0.,Math.max(0,length-LIST_H));
    }
    private void layRows() {
        groups.clear();
        Arrays.fill(ends,0);
        Arrays.fill(closed,0);
        Object last=null;
        // Settings and the ways to other pages stand apart, unless the pack has mixed them. Then they would leave holes.
        int turns=0;
        for (int i=1;i<order.size();i++) if (order.get(i-1) instanceof Row && order.get(i) instanceof Door || order.get(i-1) instanceof Door && order.get(i) instanceof Row) turns++;
        boolean apart=turns<3;
        for (var item:order) {
            if (item instanceof String s) {
                even(12);
                group(atlas.text(s,SEMIBOLD,20,3*ROW_W),42);
            } else if (item instanceof Door d) {
                if (apart && last instanceof Row) even(8);
                int at=shortest();
                d.button.x=column(at);
                d.y=ends[at];
                ends[at]+=ROW_H+9;
                closed[at]+=ROW_H+9;
            } else if (item instanceof Row r) {
                if (apart && last instanceof Door) even(8);
                lay(r);
            }
            last=item;
        }
        laid();
    }
    private void reset() {
        if (entry.pack!=null) for (int i=0;i<entry.pack.options.size();i++) entry.values()[i]=entry.pack.options.get(i).start.clone();
        ShaderLab.save();
    }
    /** Only what changes at once, and never far from the values of the pack. */
    private void surprise() {
        var w=pack();
        if (w==null) return;
        var random=java.util.concurrent.ThreadLocalRandom.current();
        var v=entry.values();
        for (int i:w.quick) {
            var o=w.pack.options.get(i);
            int n=o.values.length;
            if (w.live(o)) v[i][0]=Math.clamp(Math.round(o.start[0]+random.nextGaussian()*.11*n),0,n-1);
        }
        for (int i=0;i<v.length;i++) {
            var o=w.pack.options.get(i);
            int[] c=w.live(o)?w.color(i):null;
            if (c==null) continue;
            boolean tint=random.nextDouble()<.4;
            for (int k:c) v[k][0]=Math.clamp(Math.round(o.start[0]+(tint?random.nextGaussian()*.07*o.values.length:0)),0,o.values.length-1);
        }
        flash=1;
        ShaderLab.save();
    }
    private double flash;

    private static int rgb(double[] c) {
        return (int)Math.round(255*Math.clamp(c[0],0.,1.))<<16|(int)Math.round(255*Math.clamp(c[1],0.,1.))<<8|(int)Math.round(255*Math.clamp(c[2],0.,1.));
    }

    // ---- One frame ----
    private double px,py,cursorX=800,cursorY=400;
    private Button pressed;
    private Card pressedCard;
    /** What the mouse holds: nothing, a slider, one of three colors, the line in the picture, a bar. */
    private enum Hold { NONE,ROW,TRIO,SPLIT,BAR,LIBRARY_BAR }
    private Hold hold=Hold.NONE;
    private Row held;
    private int heldPart;
    private double grab,grabValue;

    /** Once per frame, in units of the page. The cursor is far away while something else is open. */
    void advance(long time,double x,double y,double unit,double aspect) {
        now=time;
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        px=x-X;
        py=y-Y;
        boolean here=x>0;
        if (ShaderLab.stage==Stage.READ && studio) back();
        if (ShaderLab.stage==Stage.DONE && ShaderLab.newest!=null && now-ShaderLab.staged>260_000_000L) {
            var e=ShaderLab.newest;
            ShaderLab.newest=null;
            ShaderLab.calm();
            open(e);
        }
        if (ShaderLab.loaded() && !ShaderLab.entries.contains(entry)) {
            if (studio) back();
            // The one of the game is the first that somebody wants to see, and then the newest.
            Entry first=null;
            for (var e:ShaderLab.entries) if (first==null || !ShaderLab.used(first)) first=e;
            pick(first);
            layCards();
            show(known.get(first));
        }
        boolean none=ShaderLab.loaded() && entry==null;
        // On the first look the page is already as it has to be.
        bare=start==0?none?1:0:Math.clamp(bare+(none?dt:-dt)/.6,0.,1.);
        if (built!=ShaderLab.revision || words!=Lang.revision()) {
            built=ShaderLab.revision;
            words=Lang.revision();
            buildLibrary();
            if (entry!=null) buildStudio();
        }
        if (start==0) {
            atlas.frame(now);
            // The words come together with the page. They take a few milliseconds.
            if (!atlas.settled() && now-created<300_000_000L) return;
            start=now;
        }
        if (here) {
            cursorX=follow(cursorX,px,dt,12);
            cursorY=follow(cursorY,py,dt,12);
        }
        way=Math.clamp(way+(studio?dt:-dt)/.56,0.,1.);
        flash=Math.max(0,flash-dt*1.6);
        if (next!=null) {
            gone+=dt/.10;
            if (gone>=1) {
                next.run();
                next=null;
                turned=0;
            }
        } else turned+=dt;
        library(dt,here && !studio && way<.4);
        if (entry!=null) stage(dt,here);
        if (entry!=null && way>0) studio(dt,here && studio);
        boolean calm=here && !studio;
        choose.advance(dt,calm);
        adjust.advance(dt,calm && entry!=null);
        for (var b:scenes.all) b.advance(dt,here && entry!=null);
        for (var b:lab) b.advance(dt,here && studio && way>.5);
        if (studio && section==1 && profiles!=null) for (var b:profiles.all) b.advance(dt,here && way>.5);
        ShaderLab.show(entry,studio?null:visible,unit,aspect);
        atlas.frame(now);
    }
    /** The way of the light to the next picture. ShaderLab waits with the one after it. */
    private void picture(double dt) {
        if (came!=ShaderLab.pictures) {
            came=ShaderLab.pictures;
            wipe=ShaderLab.sudden?1:0;
            ShaderLab.sudden=false;
        } else wipe=Math.min(1,wipe+dt/(ShaderLab.waits?.34:.85));
        slot=ShaderLab.place;
        blank[0]=ShaderLab.blank[slot];
        blank[1]=ShaderLab.blank[1-slot];
        ShaderLab.rests=wipe>=1;
    }
    /** Files are held over this place. */
    void aim(double x,double y) {
        cursorX=follow(cursorX,x-X,.016,9);
        cursorY=follow(cursorY,y-Y,.016,9);
    }
    boolean ready() { return start!=0; }
    TextureSetup pictures() {
        var own=atlas.setup();
        return TextureSetup.doubleTexture(own.texure0(),own.sampler0(),ShaderLab.pictures(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    private void library(double dt,boolean here) {
        libWanted=Math.clamp(libWanted,0.,libLimit);
        libScroll=near(libScroll,libWanted,dt,hold==Hold.LIBRARY_BAR?40:13,.2);
        boolean busy=ShaderLab.stage==Stage.READ || ShaderLab.stage==Stage.CHECK || ShaderLab.stage==Stage.DONE;
        boolean over=here && overBlock();
        heat=(float)near(heat,ShaderLab.hovering!=null || busy?1:over?.45:0,dt,7,.004);
        boolean fails=ShaderLab.stage==Stage.FAILED;
        if (fails && failed==0) shake=1;
        failed=light(failed,fails,dt,9);
        shake=Math.max(0,shake-dt*1.7);
        visible.clear();
        for (var c:cards) {
            double x=c.x-libScroll;
            boolean seen=x+TILE_W>STRIP-10 && x<RIGHT+10 && visible.size()<ShaderLab.ACROSS*ShaderLab.ROWS;
            c.region=seen?visible.size():-1;
            if (seen) visible.add(c.entry);
            boolean mine=here && hold==Hold.NONE && seen && px>=STRIP && px<RIGHT && px>=x && px<x+TILE_W && py>=c.y && py<c.y+TILE_H;
            c.hover=light(c.hover,mine,dt,11);
            c.press=light(c.press,mine && pressedCard==c,dt,24);
            c.chosen=light(c.chosen,c.entry==entry,dt,11);
            c.shown=light(c.shown,c.entry.cover!=null && c.entry.cover.ready,dt,5);
            boolean asks=now-c.asked<2_600_000_000L;
            c.ask=light(c.ask,asks,dt,14);
            c.trash.lit=asks;
            c.trash.warn=asks;
            c.trash.hover=light(c.trash.hover,mine && c.trash.has(px+libScroll,py),dt,14);
            c.trash.press=light(c.trash.press,pressed==c.trash,dt,26);
        }
        libBar=light(libBar,hold==Hold.LIBRARY_BAR || here && overLibraryBar(),dt,14);
    }
    private float libBar;
    private boolean overBlock() { return px>=LEFT && py<END && (bare>.5?px<RIGHT && py>=TOP:px<LEFT+BLOCK_W && py>=DECK); }
    private double libBarW() { return Math.max(90,STRIP_W*STRIP_W/(STRIP_W+libLimit)); }
    private double libBarX() { return STRIP+(STRIP_W-libBarW())*(libLimit==0?0:libScroll/libLimit); }
    private boolean overLibraryBar() { return libLimit>0 && px>=STRIP && px<RIGHT && py>=END-18 && py<END+14; }

    /** What belongs to the picture, in the library and in the studio. */
    private void stage(double dt,boolean here) {
        var e=entry;
        picture(dt);
        world(dt);
        pairs=light(pairs,studio && !blank[0] && !compare.off,dt,9);
        split=near(split,comparing?STAGE_W:studio && !compare.off?rest:0,dt,hold==Hold.SPLIT?38:10,.2);
        game.advance(dt>0?dt:.001,gameHover>.5);
        boolean on=ShaderLab.used(e);
        if (game.isOn()!=on) game.flip();
        gameHover=light(gameHover,here && overGame(),dt,14);
        scenes.advance(ShaderLab.view().ordinal(),dt);
        boolean busy=WorldShader.step!=WorldShader.Step.CALM && WorldShader.loaded!=e || studio && e.pack==null && e.refusal==null;
        working=light(working,busy,dt,8);
    }
    private void studio(double dt,boolean here) {
        var e=entry;
        looks.advance(e.look,dt);
        auto.advance(dt>0?dt:.001,autoHover>.5);
        if (auto.isOn()!=ShaderLab.auto) auto.flip();
        autoHover=light(autoHover,here && hold==Hold.NONE && overAuto(),dt,14);
        for (int i=0;i<2;i++) sections[i].lit=i==(next==null?section:sectionTo);
        double to=sections[next==null?section:sectionTo].y;
        sectionAt=sectionAt<0 || way<.4?to:near(sectionAt,to,dt,17,.1);
        reset.off=e.pack==null || !e.changedFromFile();
        surprise.off=e.pack==null;

        double limit=Math.max(0,length-LIST_H);
        wanted=Math.clamp(wanted,0.,limit);
        scroll=near(scroll,wanted,dt,hold==Hold.BAR?40:15,.1);
        barHeat=light(barHeat,hold==Hold.BAR || here && overBar(),dt,14);
        boolean inList=here && overList();
        Row over=null;
        boolean moves=false;
        for (var r:rows) {
            double y=LIST-scroll+r.y;
            boolean mine=inList && hold==Hold.NONE && px>=r.x && px<r.x+r.w && py>=y && py<y+r.h || held==r && hold!=Hold.NONE;
            if (mine) over=r;
            r.hover=light(r.hover,mine,dt,14);
            r.held=light(r.held,held==r && hold!=Hold.NONE,dt,18);
            advance(r,dt);
            if (r.toggle!=null) r.toggle.advance(dt>0?dt:.001,mine);
            if (r.open!=(r.opened?1:0)) {
                r.open=(float)Math.clamp(r.open+(r.opened?dt:-dt)/.24,0.,1.);
                moves=true;
                // The whole list has to be seen.
                if (r.opened) wanted=Math.max(wanted,Math.min(r.y,r.y+ROW_H+r.words.length*CHOICE_H+8-LIST_H));
            }
        }
        if (moves) layRows();
        over=pages(dt,here,over);
        overRow=over;
        tip(over,dt);
        foot();
        compare.lit=comparing;
    }
    private float working;
    private void advance(Row r,double dt) {
        boolean other=!Arrays.equals(r.v(),r.o.start);
        if (r.trio!=null) for (int k=0;k<3;k++) {
            other|=entry.values()[r.trio[k]][0]!=r.o.start[0];
            double to=r.step(r.trio[k]);
            r.ats[k]=r.ats[k]<0?to:near(r.ats[k],to,dt,22,.0005);
        }
        r.changed=light(r.changed,other,dt,10);
        if (r.toggle!=null && r.toggle.isOn()!=r.isOn()) r.toggle.flip();
        if (r.on!=null) for (int k=0;k<r.on.length;k++) r.on[k]=light(r.on[k],r.o.values[k]==r.v()[0],dt,14);
        if (r.words!=null) {
            int k=r.chosen();
            double at=r.lists()?k*CHOICE_H:r.wordX[k],wide=r.lists()?1:r.wordW[k];
            r.lit=r.lit<0?at:near(r.lit,at,dt,19,.1);
            r.litW=r.litW==0?wide:near(r.litW,wide,dt,19,.1);
        }
        if (!r.slides()) return;
        double to=r.chosen()/(double)(r.o.values.length-1);
        r.at=r.at<0?to:near(r.at,to,dt,22,.0005);
        if (r.seen==r.v()[0]) return;
        r.seen=r.v()[0];
        String s=r.o.words[r.chosen()];
        // Numbers are put together from their digits, whole words are written once.
        boolean digits=s.length()<8 && s.matches("[-+]?[0-9.]+[%x]?");
        r.value=digits?s:"";
        r.valueWord=digits?null:fit(s,SEMIBOLD,20,170);
    }
    private Row tip;
    private double tipSince,tipX,tipY,tipH;
    private static final int TIP_W=430;
    private float tipSeen;
    private final ArrayList<Tile> tipLines=new ArrayList<>();
    private Row tipOf;
    private float waits,told,loading,changing;
    private double partly;
    private Tile change,details,begins,news;
    private String toldText="";
    private Tile told1,told2;
    /** What the pack does right now, and how fast the game is with it. */
    private void world(double dt) {
        var e=entry;
        boolean pair=studio && (WorldShader.loaded==e || WorldShader.rests(e)) && ShaderLab.paired(e);
        if (!pair && hold==Hold.SPLIT) hold=Hold.NONE;
        compare.off=!pair;
        WorldShader.held=hold==Hold.ROW || hold==Hold.TRIO;
        tell(dt);
        if (way==0) return;
        historyTime+=dt;
        historyFrames++;
        if (historyTime>.11) {
            history[historyAt=(historyAt+1)%history.length]=(float)(historyFrames/historyTime);
            historyTime=historyFrames=0;
        }
        double top=60;
        for (float f:history) top=Math.max(top,f);
        historyTop=follow(historyTop,top*1.08,dt,4);
        if (e.pack==null) return;
        if (now-fpsAt>400_000_000L) {
            fpsAt=now;
            fps=Integer.toString(net.minecraft.client.Minecraft.getInstance().getFps());
            profileOf=pack().profile(e.values());
        }
        profiles.advance(profileOf,dt);
    }
    /** The settings of a pack. Gives back what the mouse is on. */
    private Row pages(double dt,boolean here,Row over) {
        var e=entry;
        boolean runs=WorldShader.loaded==e;
        for (var r:quick) {
            boolean mine=here && overProfile() && hold==Hold.NONE && px>=r.x && px<r.x+r.w && py>=r.y && py<r.y+r.h || held==r && hold!=Hold.NONE;
            if (mine) over=r;
            r.hover=light(r.hover,mine,dt,14);
            r.held=light(r.held,held==r && hold!=Hold.NONE,dt,18);
            advance(r,dt);
        }
        seekOpen=light(seekOpen,seeking,dt,13);
        upOpen=light(upOpen,seeking || page!=null && page.parent!=null,dt,13);
        search.icon=seeking?MenuIcon.CROSS:MenuIcon.SEARCH;
        up.gone=!seeking && (page==null || page.parent==null);
        if (seeking && found!=find.revision) {
            boolean other=findText==null || !find.text.equals(foundText);
            foundText=find.text;
            findText=find.empty()?null:atlas.text(find.text,MEDIUM,21,380);
            found=find.revision;
            if (other) {
                scroll=wanted=0;
                makePage();
            }
        }
        boolean inList=here && hold==Hold.NONE && overList();
        for (var d:doors) {
            d.button.y=LIST-scroll+d.y;
            d.button.advance(dt,inList);
            d.advance(dt);
        }
        waits=light(waits,ShaderLab.unapplied(e) && !WorldShader.wrong(e),dt,12);
        apply.gone=waits<.5;
        return over;
    }
    private int profileOf=-1;
    private long fpsAt;
    private String foundText="";
    /** What stands on the picture while there is none, or while it stands still. */
    private void tell(double dt) {
        String one="",two="";
        retry.gone=!(studio && WorldShader.failed==entry && WorldShader.step==WorldShader.Step.CALM);
        boolean loads=WorldShader.step==WorldShader.Step.LOAD,over=way==0 && !(blank[0] && wipe>=1);
        if (entry.refusal!=null) one=entry.refusal.why;
        // In the library the picture from the last time says enough.
        else if (over && WorldShader.failed!=entry || way==0 && now-picked<700_000_000L) { /* Nothing. */ }
        else if (!WorldShader.present()) {
            boolean later=Guests.later() && !Guests.strange();
            one=later?"Start the game once more":"Your own Iris or Sodium does not fit";
            two=later?"Packs like this need Iris. It has come with this version and is there after the next start.":"Update them or take them out of the mods folder. This mod brings both along.";
        } else if (WorldShader.step==WorldShader.Step.PICTURES) {
            one="Looking at your world";
            two="A picture of every time of the day without the shader";
        } else if (WorldShader.step!=WorldShader.Step.CALM && WorldShader.loaded!=entry && ShaderLab.inWorld()) {
            one="Starting the shader";
            two="Your game goes on without it.";
        } else if (WorldShader.failed==entry && entry.trouble!=null) {
            one=entry.trouble.why;
            two=entry.trouble.detail;
        } else if (!ShaderLab.inWorld()) {
            one="Go into a world to see it";
            two=studio?"Everything can already be set here.":"";
        }
        told=light(told,!one.isEmpty() && (toldText.equals(one+two+Lang.revision()) || told<.02),dt,12);
        loading=light(loading,loads,dt,10);
        // It already runs, and what is seldom seen still comes.
        double whole=WorldShader.complete();
        boolean adds=studio && !loads && whole<1 && WorldShader.loaded==entry;
        boolean starts=loads && WorldShader.loaded!=entry;
        changing=light(changing,loads && !starts || starts && over && one.isEmpty() || adds,dt,10);
        if (loads || adds) news=adds?details:starts?begins:change;
        double part=adds?whole:WorldShader.progress();
        // It comes in leaps, but the bar glides.
        if (loads || adds) partly=part<partly-.3 || loading<.05?part:partly+(Math.max(part,partly)-partly)*.09;
        // The words change while they are not seen.
        if (one.isEmpty() || toldText.equals(one+two+Lang.revision()) || told>.02) return;
        toldText=one+two+Lang.revision();
        told1=atlas.text(Lang.of(one),SEMIBOLD,26,1100);
        told2=two.isBlank()?null:atlas.text(Lang.of(two.strip().replaceAll("\\s+"," ")),REGULAR,20,1100);
    }
    /** What is said below the settings: a mistake, the words of the file about a setting, or how a value is moved. */
    private void foot() {
        Object of=entry.trouble!=null?entry.trouble:entry.refusal!=null?entry.refusal:overRow!=null?pack()!=null && pack().live(overRow.o)?"live":"built":"help";
        if (of.equals(footerOf)) return;
        footerOf=of;
        footer.clear();
        if (of instanceof ShaderPack.Refusal r) {
            footer.add(atlas.text(Lang.of(r.why),MEDIUM,18,700));
            if (!r.detail.isBlank()) footer.add(atlas.text(r.detail.strip().replaceAll("\\s+"," "),REGULAR,17,700));
            return;
        }
        String s=of.equals("live")?"Changes at once while you move it.":of.equals("built")?"Is built into the shader, so it starts anew after a change.":
                "Double click sets a value back, Shift moves it finely.";
        footer.add(atlas.text(Lang.of(s),REGULAR,18,700));
    }
    /** The words of the pack about a setting. They come when the mouse rests on it. */
    private void tip(Row over,double dt) {
        if (over!=tip) {
            tip=over;
            tipSince=0;
        } else tipSince+=dt;
        boolean on=tip!=null && hold==Hold.NONE && pressed==null && !tip.opened && tipSince>.45 && !(tip.about.isBlank() && tip.name.isEmpty());
        tipSeen=light(tipSeen,on,dt,on?11:20);
        if (!on || tipOf==tip) return;
        tipOf=tip;
        tipLines.clear();
        for (String part:(tip.name.isEmpty()?tip.about:tip.name+"\n"+tip.about).split("\n")) for (String line:FriendsAtlas.lines(part.strip().replaceAll("\\s+"," "),REGULAR,18,TIP_W-48)) if (tipLines.size()<16 && !line.isBlank()) tipLines.add(atlas.text(line,REGULAR,18,TIP_W-44));
        tipH=tipLines.size()*24+36;
        // Above the setting, over the picture.
        double top=section==1?tip.y:LIST-scroll+tip.y;
        tipX=Math.clamp(tip.x+tip.w*.5-TIP_W*.5,LEFT+8.,RIGHT-8.-TIP_W);
        tipY=Math.max(TOP+8.,top-tipH-12);
    }
    private final Button[] front={choose,adjust},lab=labButtons();
    private Button[] labButtons() {
        var all=new ArrayList<Button>(List.of(home,compare,surprise,reset,up,search,apply,retry,sections[0],sections[1]));
        for (var b:sections) b.rail=true;
        all.addAll(List.of(looks.all));
        return all.toArray(Button[]::new);
    }

    // ---- Where the mouse is ----
    private boolean overStage() { return px>=LEFT && px<RIGHT && py>=TOP && py<FLOOR; }
    private boolean overGame() { return px>=RIGHT-20-GAME_W && px<RIGHT-20 && py>=TOP+20 && py<TOP+76; }
    /** The settings can be touched as soon as they stand still. */
    private boolean overList() { return section==0 && next==null && px>=MAIN && px<RIGHT-26 && py>=LIST && py<LIST+LIST_H; }
    private boolean overProfile() { return section==1 && next==null; }
    private boolean overBar() { return section==0 && length>LIST_H && px>=RIGHT-26 && px<RIGHT && py>=LIST && py<LIST+LIST_H; }
    private double barH() { return Math.max(60,(double)LIST_H*LIST_H/length); }
    private double barY() { return LIST+(LIST_H-barH())*scroll/Math.max(1,length-LIST_H); }
    void press(double x,double y,boolean twice) {
        px=x-X;
        py=y-Y;
        hold=Hold.NONE;
        held=null;
        pressed=null;
        pressedCard=null;
        if (start==0) return;
        // These two are always there.
        if (entry!=null) for (var b:scenes.all) if (b.has(px,py)) {
            pressed=b;
            return;
        }
        if (entry!=null && overGame()) {
            boolean on=!ShaderLab.used(entry);
            if (entry.pack==null && !ShaderLab.open(entry) || on && entry.refusal!=null) return;
            UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
            ShaderLab.use(entry,on);
            return;
        }
        if (!studio) {
            if (way>.4) return;
            if (overLibraryBar()) {
                hold=Hold.LIBRARY_BAR;
                double at=libBarX();
                grab=px>=at && px<at+libBarW()?px-at:libBarW()*.5;
                drag(x,y,false);
                return;
            }
            for (var b:front) if (b.has(px,py) && (b!=adjust || entry!=null)) {
                pressed=b;
                return;
            }
            if (overBlock()) {
                if (ShaderLab.stage==Stage.FAILED) ShaderLab.calm();
                return;
            }
            if (px>=STRIP && px<RIGHT) for (var c:cards) {
                double left=c.x-libScroll;
                if (c.region<0 || px<left || px>=left+TILE_W || py<c.y || py>=c.y+TILE_H) continue;
                if (c.trash.has(px+libScroll,py)) pressed=c.trash;
                else if (twice && c.entry==entry) open(entry);
                else pressedCard=c;
            }
            return;
        }
        if (way<.6) return;
        for (var b:lab) if (b.has(px,py) && there(b)) {
            pressed=b;
            if (b==compare) comparing=true;
            return;
        }
        if (overAuto()) {
            ShaderLab.auto(!ShaderLab.auto);
            UiSounds.play(ShaderLab.auto?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
            return;
        }
        if (pressPack(x,y,twice)) return;
        if (overStage()) {
            if (pairs<.5) return;
            if (twice) {
                rest=0;
                return;
            }
            hold=Hold.SPLIT;
            drag(x,y,false);
            return;
        }
        if (overBar()) {
            hold=Hold.BAR;
            double at=barY();
            grab=py>=at && py<at+barH()?py-at:barH()*.5;
            drag(x,y,false);
            return;
        }
        if (!overList()) return;
        for (var r:rows) {
            double top=LIST-scroll+r.y,ly=py-top,lx=px-r.x;
            if (ly<0 || ly>=r.h || lx<0 || lx>=r.w) continue;
            if (twice && (r.slides() || r.trio!=null)) {
                entry.values()[r.index]=r.o.start.clone();
                if (r.trio!=null) for (int k:r.trio) entry.values()[k]=r.o.start.clone();
                ShaderLab.save();
                return;
            }
            held=r;
            if (r.trio!=null) {
                heldPart=(int)Math.floor((ly-ROW_H)/44);
                if (heldPart<0 || heldPart>2) {
                    held=null;
                    return;
                }
                hold=Hold.TRIO;
            } else if (r.toggle!=null && r.o.type==Type.CHOICE) {
                r.v()[0]=1-r.v()[0];
                UiSounds.play(r.isOn()?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
                ShaderLab.save();
            } else if (r.o.type==Type.SWITCH) {
                r.v()[0]=r.v()[0]>=.5?0:1;
                UiSounds.play(r.v()[0]>=.5?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
                ShaderLab.save();
            } else if (r.slides()) hold=Hold.ROW;
            else if (r.lists() && ly<ROW_H) {
                // One at a time, or the page would jump around.
                boolean opens=!r.opened;
                for (var other:rows) other.opened=false;
                r.opened=opens;
                UiSounds.play(UiSounds.Kind.CLICK);
            } else {
                int k=r.choice(lx,ly);
                if (k>=0 && r.v()[0]!=r.o.values[k]) {
                    r.v()[0]=r.o.values[k];
                    UiSounds.play(UiSounds.Kind.CLICK);
                    ShaderLab.save();
                }
            }
            if (hold==Hold.NONE) held=null;
            else {
                grab=px;
                grabValue=r.trio!=null?r.step(r.trio[heldPart]):r.chosen()/(double)(r.o.values.length-1);
                drag(x,y,false);
            }
            return;
        }
    }
    /** Whether a button of the studio is on the side that is shown. */
    private boolean there(Button b) {
        if (b==up || b==search || b==apply) return section==0 && next==null;
        return true;
    }
    private boolean pressPack(double x,double y,boolean twice) {
        if (overProfile() && profiles!=null) for (var b:profiles.all) if (b.has(px,py)) {
            pressed=b;
            return true;
        }
        if (overProfile()) for (var r:quick) if (px>=r.x && px<r.x+r.w && py>=r.y && py<r.y+r.h) {
            if (twice) {
                entry.values()[r.index]=r.o.start.clone();
                ShaderLab.save();
                return true;
            }
            held=r;
            hold=Hold.ROW;
            grab=px;
            grabValue=r.chosen()/(double)(r.o.values.length-1);
            drag(x,y,false);
            return true;
        }
        if (overList()) for (var d:doors) if (d.button.has(px,py)) {
            pressed=d.button;
            return true;
        }
        return false;
    }
    /** Shift makes a slider ten times finer. */
    void drag(double x,double y,boolean fine) {
        px=x-X;
        py=y-Y;
        switch(hold) {
            case SPLIT -> {
                rest=Math.clamp(px-LEFT,0.,STAGE_W);
                if (rest<14) rest=0;
                if (rest>STAGE_W-14) rest=STAGE_W;
            }
            case BAR -> wanted=Math.clamp((py-grab-LIST)/(LIST_H-barH()),0.,1.)*Math.max(0,length-LIST_H);
            case LIBRARY_BAR -> libWanted=Math.clamp((px-grab-STRIP)/(STRIP_W-libBarW()),0.,1.)*libLimit;
            case ROW -> {
                double t=slide(held.x,held.w,fine);
                var o=held.o;
                held.v()[0]=o.values[(int)Math.round(t*(o.values.length-1))];
            }
            case TRIO -> {
                double t=slide(held.x+44,held.w-44-16,fine);
                entry.values()[held.trio[heldPart]][0]=Math.round(t*(held.o.values.length-1));
            }
            default -> {}
        }
    }
    private double slide(double x,double w,boolean fine) {
        if (!fine) {
            grab=px;
            return grabValue=Math.clamp((px-x)/w,0.,1.);
        }
        grabValue=Math.clamp(grabValue+(px-grab)/w*.1,0.,1.);
        grab=px;
        return grabValue;
    }
    void release(double x,double y) {
        px=x-X;
        py=y-Y;
        var button=pressed;
        var card=pressedCard;
        boolean kept=hold!=Hold.NONE && hold!=Hold.SPLIT && hold!=Hold.BAR && hold!=Hold.LIBRARY_BAR;
        pressed=null;
        pressedCard=null;
        hold=Hold.NONE;
        held=null;
        comparing=false;
        if (kept) ShaderLab.save();
        if (button!=null) {
            boolean trash=false;
            for (var c:cards) trash|=c.trash==button;
            if (button.has(trash?px+libScroll:px,py)) {
                if (button!=home && button!=up && button!=adjust) UiSounds.play(UiSounds.Kind.CLICK);
                button.action.run();
            }
        } else if (card!=null && !studio) {
            double left=card.x-libScroll;
            if (px<left || px>=left+TILE_W || py<card.y || py>=card.y+TILE_H || card.entry==entry) return;
            UiSounds.play(UiSounds.Kind.CLICK);
            pick(card.entry);
            show(card);
        }
    }
    void wheel(double x,double y,double by) {
        px=x-X;
        py=y-Y;
        if (!studio) {
            if (py>=DECK) libWanted=Math.clamp(libWanted-by*(TILE_W+GAP)*.6,0.,libLimit);
        } else if (section==0 && py>=DECK && px>=MAIN) wanted=Math.clamp(wanted-by*130,0.,Math.max(0,length-LIST_H));
    }

    // ---- Drawing. See FriendsPage for the numbers of a piece ----
    private static final int SIZE=11,CODES=3;
    private float[] numbers=new float[SIZE*400];
    private int[] codes=new int[CODES*400];
    private int pieces,accent,theme;
    private double shiftX,shiftY,zoom=1,opacity,unit=1;
    /** The piece belongs to a list with soft ends, above and below or on its two sides. */
    private boolean inside,beside;
    private double clipTop,clipBottom;

    private void put(int kind,double hover,double extra,double a,double b,int rgb,double alpha,double x,double y,double w,double h,double u0,double v0,double u1,double v1) {
        int solid=(int)Math.round(255*Math.clamp(alpha*opacity,0.,1.));
        if (solid==0 || w<=0 || h<=0) return;
        float top=(float)(shiftY+y*zoom),bottom=(float)(shiftY+(y+h)*zoom);
        float left=(float)(shiftX+x*zoom),right=(float)(shiftX+(x+w)*zoom);
        if (inside && (beside?right<=clipTop || left>=clipBottom:bottom<=clipTop || top>=clipBottom)) return;
        if (pieces*CODES==codes.length) {
            numbers=Arrays.copyOf(numbers,2*numbers.length);
            codes=Arrays.copyOf(codes,2*codes.length);
        }
        int i=pieces*SIZE,j=pieces*CODES;
        numbers[i]=left;
        numbers[i+1]=top;
        numbers[i+2]=right;
        numbers[i+3]=bottom;
        numbers[i+4]=(float)u0;
        numbers[i+5]=(float)v0;
        numbers[i+6]=(float)u1;
        numbers[i+7]=(float)v1;
        numbers[i+8]=(float)extra;
        numbers[i+9]=(float)clipTop;
        numbers[i+10]=(float)clipBottom;
        codes[j]=solid<<24|rgb&0xffffff;
        codes[j+1]=kind|(int)Math.round(63*Math.clamp(hover,0.,1.))<<5|theme<<11|(inside?1<<12:0)|(beside?1<<13:0);
        codes[j+2]=(int)Math.clamp(Math.round(a*8),-32767,32767)<<16|Math.clamp(Math.round(b*8),-32767,32767)&0xffff;
        pieces++;
    }
    private static double pack(double w,double h) { return Math.round(w)*2048.+Math.round(h); }
    /** A piece with a rounded edge gets room around it, or the soft half of the edge would be cut off. */
    private void round(int kind,double hover,double extra,double a,double b,int rgb,double alpha,double x,double y,double w,double h,double room) {
        put(kind,hover,extra,a,b,rgb,alpha,x-room,y-room,w+2*room,h+2*room,-room,-room,w+room,h+room);
    }
    private void box(int rgb,double alpha,double x,double y,double w,double h,double r) {
        put(BOX,r/63,pack(w,h),0,0,rgb,alpha,x,y,w,h,0,0,Math.round(w),Math.round(h));
    }
    private void frame(int rgb,double alpha,double x,double y,double w,double h,double r) {
        put(FRAME,r/63,pack(w,h),0,0,rgb,alpha,x,y,w,h,0,0,Math.round(w),Math.round(h));
    }
    private void glass(double x,double y,double w,double h) {
        boolean here=px>=x && px<x+w && py>=y && py<y+h;
        round(GLASS,here?1:0,pack(w,h),cursorX-x,cursorY-y,accent,1,x,y,w,h,3);
    }
    /** A name that is a little too long gets a little smaller. Only then it ends in dots. */
    private Tile fit(String s,int face,float size,int room) {
        float wide=FriendsAtlas.width(s,face,size);
        return atlas.text(s,face,wide<=room?size:Math.max(size*.8f,(float)Math.floor(2*size*room/wide)*.5f),room);
    }
    private void words(Tile t,double x,double cy,int rgb,double alpha) {
        atlas.touch(t);
        if (!t.ready()) return;
        double left=x-PAD,top=cy-t.height*.5;
        if (zoom==1) {
            // A still word stands on whole pixels, so it is sharp.
            left=Math.round((left+shiftX)*unit)/unit-shiftX;
            top=Math.round((top+shiftY)*unit)/unit-shiftY;
        }
        put(WORDS,0,0,0,0,rgb,alpha*t.shown(now),left,top,t.width,t.height,t.left,t.top,t.right,t.bottom);
    }
    private void centered(Tile t,double cx,double cy,int rgb,double alpha) { words(t,cx-t.wide*.5,cy,rgb,alpha); }
    private final Tile[] digits=new Tile[128];
    private Tile minus;
    /** A number that changes in every frame, letter by letter. It ends at this place. */
    private void number(String s,double right,double cy,int rgb,double alpha) {
        double x=right;
        for (int i=s.length()-1;i>=0;i--) {
            char c=s.charAt(i);
            Tile t=c<128?digits[c]:minus;
            if (t==null) {
                t=atlas.text(String.valueOf(c),SEMIBOLD,20,0);
                if (c<128) digits[c]=t;
                else minus=t;
            }
            // The digits stand in columns, so nothing trembles.
            double wide=c>='0' && c<='9'?12.6:t.wide;
            x-=wide;
            words(t,x+(wide-t.wide)*.5,cy,rgb,alpha);
        }
    }

    private double keepX,keepY,keepZoom;
    private void enter(double x,double y,double w,double h,double s) {
        keepX=shiftX;
        keepY=shiftY;
        keepZoom=zoom;
        shiftX+=(x+w*.5)*(1-s)*zoom;
        shiftY+=(y+h*.5)*(1-s)*zoom;
        zoom*=s;
    }
    private void leave() {
        shiftX=keepX;
        shiftY=keepY;
        zoom=keepZoom;
    }
    private void icon(Button b,int rgb,double size,double at,double alpha) {
        if (inside) {
            double middle=beside?shiftX+(b.x+at)*zoom:shiftY+(b.y+b.h*.5)*zoom;
            alpha*=Math.clamp(Math.min(middle-clipTop-16,clipBottom-middle-16)/26,0.,1.);
        }
        // The icons lie above the page, so they make room for the words over them.
        if (tipSeen>0) {
            double ix=shiftX-X+(b.x+at)*zoom,iy=shiftY-Y+(b.y+b.h*.5)*zoom;
            if (ix>tipX-14 && ix<tipX+TIP_W+14 && iy>tipY-14 && iy<tipY+tipH+14) alpha*=1-tipSeen;
        }
        if (alpha*opacity>.004) jobs.add(new Job(b,rgb,size,at,shiftX+(b.x+at)*zoom,shiftY+(b.y+b.h*.5)*zoom,zoom,opacity*alpha));
    }
    /** Hands the icons of the last drawing to the stage. */
    void icons(IconStage stage) {
        for (var j:jobs) {
            var b=j.button;
            var set=b.icon(j.rgb,j.size,j.at);
            int left=(int)Math.floor(-j.at),top=(int)Math.floor(-b.h*.5),w=(int)Math.ceil(b.w),h=(int)Math.ceil(b.h);
            stage.add(b.clock,set,left,top,w,h,j.x+left*j.scale,j.y+top*j.scale,j.scale,j.opacity);
        }
    }

    /** Draws the page in one theme. The circle is the radius of the reveal around the button of the theme, 0 without one. */
    GuiElementRenderState draw(Matrix3x2f pose,TextureSetup pictures,Appearance style,double circle,double alpha,double scale) {
        unit=scale;
        pieces=0;
        jobs.clear();
        accent=style.visibleAccent();
        theme=style.light()?1:0;
        shiftX=X;
        shiftY=Y;
        zoom=1;
        inside=beside=false;
        opacity=alpha*fade((now-start)/240e6);
        double whole=opacity;
        put(ROOM,fade(way),Math.round(63*heat)+64*Math.round(63*flash),cursorX,cursorY,accent,1,0,0,W,H,0,0,W,H);
        if (!ShaderLab.loaded()) put(SPINNER,0,26,0,0,accent,1,W*.5-32,H*.5-32,64,64,-32,-32,32,32);
        else {
            opacity=whole*fade(1-bare*1.6);
            if (opacity>0) drawStage(opacity);
            // The lower half goes away first, and then the other one comes to its place.
            double out=Math.clamp(way/.42,0.,1.);
            if (out<1) {
                opacity=whole*(1-fade(out));
                shiftY=Y+34*out*out;
                drawLibrary();
            }
            if (way>.34 && entry!=null) {
                double rail=Math.clamp((way-.34)/.52,0.,1.),main=Math.clamp((way-.44)/.56,0.,1.);
                opacity=whole*fade(rail);
                shiftY=Y+34*(1-glide(rail));
                drawRail();
                opacity=whole*fade(main);
                shiftY=Y+34*(1-glide(main));
                if (opacity>0) drawMain();
            }
            shiftY=Y;
            opacity=whole*fade(way*3-2);
            if (opacity>0 && entry!=null) drawTip();
        }
        var matrix=new Matrix3x2f(pose);
        int phase=(int)(System.nanoTime()/976_562L&0xffff);
        return new Layer(pictures,matrix,new ScreenRectangle(X,Y,W,H).transformMaxBounds(matrix),Arrays.copyOf(numbers,pieces*SIZE),Arrays.copyOf(codes,pieces*CODES),phase,(float)circle);
    }

    /** How far something has come that begins so many milliseconds after the page. */
    private double come(double delay) { return Math.clamp(((now-start)*1e-6-delay)/420,0.,1.); }
    private void bar(double end,double y,double h,double thumb,double thumbH,double hot) {
        double w=6+4*hot;
        box(theme==1?0xe4e7ef:0x1b1b1b,1,end-w,y,w,h,w*.5);
        box(mix(theme==1?0xaeb6c9:0x4a4a4f,accent,.35+.65*hot),1,end-w,thumb,w,thumbH,w*.5);
    }

    // ---- The stage ----
    private void drawStage(double whole) {
        double near=1-fade(way);
        double code=slot+(blank[0]?2:0)+(blank[1]?4:0)+8*Math.round(63*working)+512*Math.round(63*near);
        double path=wipe>=1?2000:Math.min(1999,2000*fade(wipe));
        put(AMBIENT,0,code,0,path,accent,theme==1?.65:.75,LEFT-32,TOP-24,STAGE_W+64,STAGE_H+24+212,-32,-24,STAGE_W+32,STAGE_H+212);
        round(MONITOR,pairs,code,split,path,accent,1,LEFT,TOP,STAGE_W,STAGE_H,3);
        if (working>0 && told<.5 && now-picked>500_000_000L) put(SPINNER,0,24,0,0,mix(accent,0xffffff,.3),working*(1-2*told),LEFT+STAGE_W*.5-32,TOP+STAGE_H*.5-32,64,64,-32,-32,32,32);

        if (entry==null || title==null) return;
        // What is there in both.
        double x=RIGHT-20-GAME_W,y=TOP+20,on=game.color();
        box(GLASS_INK,.62+.10*gameHover,x,y,GAME_W,56,20);
        if (on>0) {
            box(accent,.26*on,x,y,GAME_W,56,20);
            frame(accent,on*.9,x,y,GAME_W,56,20);
        }
        words(gameWord,x+22,y+28,WHITE,1);
        toggle(game,gameHover,x+GAME_W-18-75,y+28);
        segments(scenes);

        // The name lies large on the picture, and in the studio small above it.
        double large=(1-fade(way/.42))*fade(1-bare*2.5),small=fade((way-.40)/.5);
        if (large>0) {
            opacity=whole*large;
            shiftY=Y+16*(1-large);
            double old=1-fade((now-picked)/130e6),fresh=fade(((now-picked)*1e-6-(oldTitle==null?0:90))/260);
            if (old>0 && oldTitle!=null) drawName(oldTitle,oldAuthor,-14*(1-old),old);
            drawName(title,author,14*(1-fresh),fresh);
            button(adjust,1);
            shiftY=Y;
        }
        if (small>0) {
            opacity=whole*small;
            shiftY=Y-16*(1-small);
            capsule(LEFT+20,TOP+20,Math.max(studioTitle.wide,studioAuthor.wide)+92,56,1);
            button(home,1);
            words(studioTitle,LEFT+88,TOP+37,WHITE,1);
            words(studioAuthor,LEFT+88,TOP+62,SNOW,1);
            shiftY=Y+16*(1-small);
            button(compare,1);
            shiftY=Y;
        }
        opacity=whole;
        drawSides();
        drawTold();
        drawChange();
    }
    private void drawName(Tile name,Tile by,double lift,double alpha) {
        words(name,LEFT+30,FLOOR-168+lift,WHITE,alpha);
        words(by,LEFT+32,FLOOR-116+lift,SNOW,alpha);
    }
    private void capsule(double x,double y,double w,double h,double alpha) { box(GLASS_INK,.66*alpha,x,y,w,h,Math.min(h*.5,20)); }
    /** The two sides say beside the handle what they are. */
    private void drawSides() {
        if (pairs<=0) return;
        double cy=TOP+STAGE_H*.5;
        double wb=before.wide+36,wa=after.wide+36;
        double left=pairs*Math.clamp((split-wb-44)/30,0.,1.),right=pairs*Math.clamp((STAGE_W-split-wa-44)/30,0.,1.)*Math.clamp(split/40,0.,1.);
        if (left>0) {
            capsule(LEFT+split-36-wb,cy-20,wb,40,left);
            words(before,LEFT+split-18-wb,cy,WHITE,left);
        }
        if (right>0) {
            capsule(LEFT+split+36,cy-20,wa,40,right);
            words(after,LEFT+split+54,cy,WHITE,right);
        }
    }
    /** The picture goes on with the old value until the new one is built in. */
    private void drawChange() {
        if (changing<=0 || news==null) return;
        double w=news.wide+124,x=LEFT+(STAGE_W-w)*.5,y=TOP+24-8*(1-changing);
        box(GLASS_INK,.74*changing,x,y,w,46,19);
        words(news,x+22,y+19,WHITE,changing);
        number(Math.round(partly*100)+"%",x+w-20,y+19,mix(accent,WHITE,.35),changing);
        box(WHITE,.16*changing,x+22,y+36,w-44,3,1.5);
        box(mix(accent,WHITE,.25),changing,x+22,y+36,Math.max(3,(w-44)*partly),3,1.5);
    }
    /** The words on the picture, on a dark glass, so that they are readable on every world. */
    private void drawTold() {
        if (told<=0 || told1==null) return;
        double w=Math.max(told1.wide,told2==null?0:told2.wide)+72,h=(told2==null?72:104)+14*loading,x=LEFT+(STAGE_W-w)*.5,y=TOP+(STAGE_H-h)*.5-(retry.gone?0:40);
        box(GLASS_INK,.74*told,x,y,w,h,26);
        frame(accent,.30*told,x,y,w,h,26);
        centered(told1,x+w*.5,y+(told2==null?36:38),WHITE,told);
        if (told2!=null) centered(told2,x+w*.5,y+70,SNOW,told);
        if (loading>0) {
            box(WHITE,.16*told*loading,x+36,y+h-22,w-72,5,2.5);
            box(mix(accent,WHITE,.25),told*loading,x+36,y+h-22,Math.max(5,(w-72)*partly),5,2.5);
        }
        button(retry,told);
    }

    // ---- The library below it ----
    private void drawLibrary() {
        double c=come(60),saved=opacity,base=shiftY;
        opacity=saved*fade(c);
        shiftY=base+30*(1-glide(c));
        drawBlock();
        shiftY=base;
        inside=beside=true;
        clipTop=shiftX+STRIP-26+Math.min(26,libScroll);
        clipBottom=shiftX+RIGHT+26-Math.min(26,libLimit-libScroll);
        shiftX-=libScroll;
        int i=0;
        for (var card:cards) {
            if (card.region<0) continue;
            double t=come(110+38*Math.min(8,i++));
            // The place for a file is still over them while it is as large as the page.
            opacity=saved*fade(t)*fade(1-bare*3);
            shiftY=base+30*(1-glide(t));
            drawCard(card);
        }
        shiftX=X;
        shiftY=base;
        opacity=saved;
        inside=beside=false;
        clipTop=clipBottom=0;
        if (libLimit>0) {
            opacity=saved*fade(come(260));
            double h=6+4*libBar,y=END+3-h*.5;
            box(theme==1?0xe4e7ef:0x1b1b1b,1,STRIP,y,STRIP_W,h,h*.5);
            box(mix(theme==1?0xaeb6c9:0x4a4a4f,accent,.35+.65*libBar),1,libBarX(),y,libBarW(),h,h*.5);
            opacity=saved;
        }
    }
    /** The place for a file. Without any shader it has the whole page, and it goes to its corner with the first one. */
    private void drawBlock() {
        double large=fade(bare),shaking=Math.sin(shake*32)*12*shake*shake;
        double x=LEFT+shaking,y=lerp(DECK,TOP,large),w=lerp(BLOCK_W,STAGE_W,large),h=END-y,mid=x+w*.5;
        // The words are written in two sizes. They go before the place changes and come after it.
        boolean wide=bare>.5;
        double seen=fade(Math.abs(bare-.5)*2.6-.3),size=lerp(.95,1.75,large),prism=y+lerp(104,h*.32,large),g=110*size;
        int tone=mix(accent,warn(),failed);
        round(BLOCK,heat,pack(w,h),w*.5,prism-y,tone,1,x,y,w,h,14);
        float progress=ShaderLab.progress();
        if (progress>0) round(PROGRESS,0,pack(w,h),4000*shownProgress(progress),0,tone,1,x,y,w,h,14);
        else shown=0;
        put(PRISM,Math.max(heat,failed),failed,0,0,tone,1,mid-g,prism-g,2*g,2*g,-110,-110,110,110);
        boolean calm=ShaderLab.stage==Stage.NONE || ShaderLab.stage==Stage.FAILED;
        if (wideWords!=wide) {
            wideWords=wide;
            words(wide);
        }
        double at=wide?y+h*.32+190:y+212;
        for (var t:blockTitle) {
            centered(t,mid,at,mix(text(),warn(),failed*.85),seen);
            at+=wide?56:36;
        }
        at+=wide?6:4;
        for (var t:blockDetail) {
            centered(t,mid,at,second(),seen);
            at+=wide?34:26;
        }
        at+=8;
        for (var t:blockMore) {
            centered(t,mid,at,muted(),seen);
            at+=wide?28:23;
        }
        chips=light(chips,calm,.016,9);
        choose.gone=!calm;
        choose.x=mid-choose.w*.5;
        choose.y=wide?y+h*.32+350:END-86;
        if (chips>0 && calm) button(choose,chips*seen);
    }
    private boolean wideWords;
    private double shown;
    private float chips=1;
    private double shownProgress(double to) {
        shown=Math.max(shown,Math.min(to,shown+.018));
        return shown;
    }
    private void drawCard(Card c) {
        enter(c.x,c.y,TILE_W,TILE_H,1-.02*c.press);
        double kx=keepX,ky=keepY,kz=keepZoom;
        put(TILE,c.hover,c.region+64*Math.round(63*c.chosen)+4096.*Math.round(63*c.shown),0,0,accent,1,c.x-4,c.y-4,TILE_W+8,TILE_H+8,-4,-4,TILE_W+4,TILE_H+4);
        double y=c.y+TILE_H;
        words(c.name,c.x+22,y-53,WHITE,1);
        words(c.trouble!=null?c.trouble:c.kind,c.x+22,y-25,c.trouble!=null?0xff9a9c:SNOW,1);
        if (c.badge!=null) {
            double w=c.badge.wide+46;
            box(GLASS_INK,.70,c.x+14,c.y+14,w,36,18);
            box(accent,.30,c.x+14,c.y+14,w,36,18);
            put(DOT,1,c.x*.01,0,0,mix(accent,0xffffff,.35),1,c.x+14+20-16,c.y+32-16,32,32,-16,-16,16,16);
            words(c.badge,c.x+14+33,c.y+32,WHITE,1);
        }
        if (!c.trash.gone && (c.hover>0 || c.ask>0)) {
            var b=c.trash;
            double a=Math.max(c.hover,c.ask),r=22+2*b.hover-2*b.press;
            box(mix(GLASS_INK,0xc02840,c.ask),.78*a,b.x+22-r,b.y+22-r,2*r,2*r,r);
            icon(b,WHITE,24,22,a);
        }
        shiftX=kx;
        shiftY=ky;
        zoom=kz;
    }

    // ---- The studio below it ----
    private void drawRail() {
        glass(LEFT,DECK,RAIL_W,DECK_H);
        double x=LEFT+14,w=RAIL_W-28;
        if (sectionAt>=0) {
            box(mix(soft(0),accent,theme==1?.26:.30),1,x,sectionAt,w,52,17);
            box(accent,1,x+5,sectionAt+15,4,22,2);
        }
        for (var b:sections) button(b,1);
        words(autoTitle,x+4,AUTO-17,muted(),1);
        box(soft(autoHover),1,x,AUTO,w,AUTO_H,18);
        words(autoWord,x+16,AUTO+AUTO_H*.5,mix(second(),text(),Math.max(autoHover,auto.color())),1);
        toggle(auto,autoHover,x+w-75-8,AUTO+AUTO_H*.5);
        words(looksTitle,x+4,looks.all[0].y-17,muted(),1);
        segments(looks);
        button(surprise,1);
        button(reset,1);
    }
    private void drawTip() {
        if (tipSeen<=0) return;
        double y0=tipY+8*(1-fade(tipSeen));
        box(0,.22*tipSeen,tipX-3,y0+3,TIP_W+6,tipH+6,24);
        box(theme==1?0xffffff:0x1a1a1e,.985*tipSeen,tipX,y0,TIP_W,tipH,22);
        frame(mix(theme==1?0xccd2e0:0x3a3a40,accent,.45),tipSeen,tipX,y0,TIP_W,tipH,22);
        for (int i=0;i<tipLines.size();i++) words(tipLines.get(i),tipX+24,y0+30+i*24,i==0?text():second(),tipSeen);
    }
    private void toggle(Toggle t,double hover,double x,double cy) {
        put(SWITCH,hover,Math.round(63*Math.clamp(t.color(),0.,1.))+64*Math.round(255*Math.clamp((t.position()+.1)/1.2,0.,1.))+16384*Math.round(63*t.pulse()),
                0,0,accent,1,x-8,cy-29,91,58,-8,-29,83,29);
    }
    private void segments(Segments s) {
        var a=s.all[0];
        var z=s.all[s.all.length-1];
        if (a.above) box(GLASS_INK,.66,a.x,a.y,z.x+z.w-a.x,a.h,19);
        else box(soft(0),1,a.x,a.y,z.x+z.w-a.x,a.h,18);
        if (a.above) box(accent,.42*s.seen,s.at+4,a.y+4,s.wide-8,a.h-8,15);
        else box(mix(soft(0),accent,theme==1?.30:.34),s.seen,s.at+4,a.y+4,s.wide-8,a.h-8,14);
        frame(accent,.75*s.seen,s.at+4,a.y+4,s.wide-8,a.h-8,a.above?15:14);
        for (var b:s.all) button(b,1);
    }
    private void button(Button b,double alpha) {
        if (b.gone) return;
        double saved=opacity;
        opacity*=alpha*(b.off?.42:1);
        enter(b.x,b.y,b.w,b.h,1+(b.look==Look.SEGMENT || b.look==Look.ROW?0:.02)*b.hover-.03*b.press);
        double kx=keepX,ky=keepY,kz=keepZoom;
        int ink=b.above?WHITE:text(),mark=b.above?SNOW:second(),lit=b.above?mix(accent,WHITE,.35):accent;
        switch(b.look) {
            case SOFT -> {
                if (b.above) {
                    box(GLASS_INK,.66+.12*b.hover,b.x,b.y,b.w,b.h,19);
                    box(accent,.42*b.on,b.x,b.y,b.w,b.h,19);
                } else box(mix(soft(b.hover),accent,.26*b.on),1,b.x,b.y,b.w,b.h,17);
                mark=mix(mark,lit,Math.max(b.on,b.hover));
            }
            case GLASS -> {
                box(mix(theme==1?0xffffff:0x1d1b22,accent,(theme==1?.80:.50)+.14*b.hover),1,b.x,b.y,b.w,b.h,22);
                frame(mix(accent,0xffffff,.25+.25*b.hover),.75,b.x,b.y,b.w,b.h,22);
                ink=mark=theme==1 && bright(accent)?0x202129:WHITE;
            }
            case DISC -> {
                if (b.above) box(WHITE,.04+.10*b.hover,b.x+5,b.y+5,b.w-10,b.h-10,16);
                else box(soft(b.hover),1,b.x,b.y,b.w,b.h,b.h*.5);
                mark=mix(mark,lit,b.hover);
            }
            case ROW -> {
                box(soft(b.lit?0:.35*b.hover),b.lit || b.rail?b.lit?0:b.hover:1,b.x,b.y,b.w,b.h,17);
                ink=mix(b.rail?second():text(),text(),Math.max(b.on,b.hover));
                mark=mix(second(),accent,Math.max(b.on,b.hover));
            }
            case SEGMENT -> {
                ink=mix(mark,ink,Math.max(b.on,b.hover));
                mark=mix(mark,lit,Math.max(b.on,b.hover*.6));
            }
            default -> {}
        }
        double room=b.icon==null?0:b.word==null?0:b.look==Look.SEGMENT?30:38,wide=b.word==null?0:b.word.wide,x=b.x+(b.w-room-wide)*.5;
        if (b.look==Look.ROW) {
            if (b.word!=null) words(b.word,b.x+54,b.y+b.h*.5,ink,1);
            icon(b,mark,25,32,1);
        } else {
            if (b.word!=null) words(b.word,x+room,b.y+b.h*.5,ink,1);
            if (b.icon!=null) icon(b,mark,b.word==null?30:b.look==Look.SEGMENT?23:27,b.word==null?b.w*.5:x-b.x+room*.5-5,1);
        }
        shiftX=kx;
        shiftY=ky;
        zoom=kz;
        opacity=saved;
    }
    private static boolean bright(int rgb) { return .30*(rgb>>16&255)+.59*(rgb>>8&255)+.11*(rgb&255)>150; }
    /** A slider that is as large as its row: the row itself fills. */
    private void slider(double x,double y,double w,Tile name,String value,Tile valueWord,double part,double start,double hover,double held,double changed) {
        box(soft(.35*hover),1,x,y,w,ROW_H,17);
        double fill=Math.max(part*w,0);
        if (fill>1) put(BOX,17/63.,pack(w,ROW_H),0,0,mix(soft(0),accent,(theme==1?.30:.33)+.08*hover+.06*held),1,x,y,fill,ROW_H,0,0,fill,ROW_H);
        // The mark of the value that the file has, and the edge of the light.
        if (start>.01 && start<.99) box(theme==1?0x9aa1b3:0x5a5a62,.8,x+start*w-1,y+ROW_H-9,2,6,1);
        double edge=Math.clamp(x+fill,x+9,x+w-9);
        box(mix(accent,0xffffff,theme==1?0:.25*held),.75+.25*Math.max(hover,held),edge-2-held*.5,y+11-3*held,4+held,ROW_H-22+6*held,2);
        if (changed>0) put(DOT,0,0,0,0,accent,changed,x+15-16,y+ROW_H*.5-16,32,32,-22,-22,22,22);
        words(name,x+20+8*changed,y+ROW_H*.5,text(),1);
        if (valueWord!=null) words(valueWord,x+w-18-valueWord.wide,y+ROW_H*.5,mix(second(),text(),Math.max(hover,held)),1);
        else number(value,x+w-18,y+ROW_H*.5,mix(second(),text(),Math.max(hover,held)),1);
    }
    private void drawMain() {
        glass(MAIN,DECK,MAIN_W,DECK_H);
        double saved=opacity,base=shiftX;
        double leaves=next==null?1:1-fade(gone);
        opacity=saved*leaves;
        shiftX=base-turnWay*18*(1-leaves);
        if (section==1) {
            drawProfile(base,opacity);
        } else drawSettings(base,opacity,saved);
        shiftX=base;
        opacity=saved;
    }
    /** Every piece comes a little after the one before it, from the side on which its page lies. */
    private void come(double x,double y,double baseX,double whole) {
        if (next!=null) return;
        double t=Math.clamp((turned-Math.clamp((x-MAIN)/MAIN_W,0.,1.)*.06-Math.clamp((y-LIST)/LIST_H,0.,1.)*.12)/.32,0.,1.);
        shiftX=baseX+turnWay*34*(1-glide(t));
        opacity=whole*fade(t);
    }
    private void heading(Tile t,double cy) { words(t,MAIN+26,cy,text(),1); }
    /** A mistake, or how a value is moved. It stands on the right of the heading. */
    private void drawFoot(double right,double alpha) {
        boolean bad=footerOf instanceof ShaderPack.Refusal;
        double y=DECK+37-(footer.size()-1)*12;
        for (int i=0;i<footer.size();i++) {
            var t=footer.get(i);
            words(t,right-t.wide,y+i*24,bad && i==0?warn():muted(),alpha);
        }
    }
    private void drawSettings(double baseX,double seen,double full) {
        double open=fade(seekOpen);
        come(MAIN,LIST-60,baseX,seen);
        double side=58*fade(upOpen);
        if (crumb!=null) {
            words(settings,MAIN+26+side,DECK+48,text(),1);
            words(crumb,MAIN+26+side,DECK+23,muted(),1);
        } else words(settings,MAIN+26+side,DECK+36,text(),1);
        shiftX=baseX;
        opacity=full;
        // One of them goes before the other one comes.
        drawFoot(search.x-20,fade(1-2*waits)*(1-open));
        if (open>0) {
            double x=lerp(search.x,search.x-430,open),w=search.x-10-x;
            if (w>40) {
                box(soft(.4),open,x,search.y,w,46,16);
                frame(accent,.8*open,x,search.y,w,46,16);
                if (findText==null || find.empty()) words(findHint,x+16,search.y+23,muted(),open*open);
                else words(findText,x+16,search.y+23,text(),open);
                double caret=find.caret==0?0:width(find.text.substring(0,find.caret),MEDIUM,21);
                if (find.from()!=find.to()) {
                    double a=width(find.text.substring(0,find.from()),MEDIUM,21),b=width(find.text.substring(0,find.to()),MEDIUM,21);
                    box(accent,.30*open,x+16+a,search.y+9,b-a,28,5);
                }
                double blink=(now-find.touched)*1e-9;
                if (blink<.5 || blink%1.06<.53) box(accent,open,x+15+Math.min(caret,w-32),search.y+11,2,24,1);
            }
        }
        button(up,fade(upOpen));
        button(search,1);
        if (waits>0 && open<1) {
            // It fills until the game gets the change by itself.
            double clear=fade(2*waits-1)*(1-open);
            button(apply,clear);
            if (ShaderLab.auto && ShaderLab.unapplied(entry)) {
                box(WHITE,.85*clear,apply.x+22,apply.y+apply.h-8,Math.max(3,(apply.w-44)*ShaderLab.part()),3,1.5);
                number(Integer.toString((int)Math.ceil(ShaderLab.left())),apply.x+apply.w-18,apply.y+apply.h*.5,WHITE,.8*clear);
            }
        }
        opacity=seen;
        if (entry.pack==null) {
            if (entry.refusal==null) put(SPINNER,0,20,0,0,accent,1,MAIN+MAIN_W*.5-32,LIST+LIST_H*.5-60,64,64,-32,-32,32,32);
            return;
        }
        if (rows.isEmpty() && doors.isEmpty()) {
            come(MAIN,LIST,baseX,seen);
            words(seeking?nothing:noOptions,column(0)+6,LIST+22,muted(),1);
            return;
        }
        double base=shiftY,limit=Math.max(0,length-LIST_H);
        double hidden=next!=null?baseX-turnWay*18*fade(gone):baseX;
        shiftX=hidden;
        inside=true;
        clipTop=base+LIST-26+Math.min(26,scroll);
        clipBottom=base+LIST+LIST_H+26-Math.min(26,limit-scroll);
        shiftY=base+LIST-scroll;
        for (var g:groups) if (g.y>scroll-40 && g.y<scroll+LIST_H+40) {
            come(MAIN,LIST+g.y-scroll,baseX,seen);
            words(g.title,column(0)+5,g.y,ink(),1);
        }
        for (var d:doors) if (d.y+ROW_H>scroll-20 && d.y<scroll+LIST_H+20) {
            var b=d.button;
            come(b.x,LIST+d.y-scroll,baseX,seen);
            double kept=b.y;
            b.y=d.y;
            button(b,1);
            b.y=kept;
            double cy=d.y+ROW_H*.5,right=b.x+ROW_W;
            words(d.title,b.x+58,cy,text(),1);
            chevron(right-28+3*b.hover,cy,mix(muted(),accent,b.hover));
            if (d.count!=null) words(d.count,right-44-d.count.wide,cy,mix(muted(),ink(),d.changed),1);
            if (d.changed>0) put(DOT,0,0,0,0,accent,d.changed,right-44-(d.count==null?0:d.count.wide)-15-16,cy-16,32,32,-22,-22,22,22);
        }
        for (var r:rows) if (r.y+r.h>scroll-20 && r.y<scroll+LIST_H+20) {
            come(r.x,LIST+r.y-scroll,baseX,seen);
            drawRow(r);
        }
        shiftX=baseX;
        shiftY=base;
        opacity=seen;
        inside=false;
        clipTop=clipBottom=0;
        if (limit>0) bar(RIGHT-10,LIST,LIST_H,barY(),barH(),barHeat);
    }
    /** The profiles of a pack, the values that everybody looks for, and what it costs right now. */
    private void drawProfile(double baseX,double seen) {
        come(MAIN,LIST-60,baseX,seen);
        heading(profileTitle,DECK+36);
        if (profileOf<0 && profiles!=null && profiles.all.length>0) words(ownValues,MAIN+26+profileTitle.wide+18,DECK+37,ink(),1-profiles.seen);
        if (entry.pack==null) return;
        words(sizes(),RIGHT-26-sizes().wide,DECK+37,muted(),1);
        come(MAIN,LIST,baseX,seen);
        if (profiles!=null && profiles.all.length>0) segments(profiles);
        for (var r:quick) {
            come(r.x,r.y,baseX,seen);
            slider(r.x,r.y,r.w,r.title,r.value,r.valueWord,r.part(),r.partStart(),r.hover,r.held,r.changed);
        }
        come(MAIN,LIST+LIST_H*.7,baseX,seen);
        double top=LIST+(profiles!=null && profiles.all.length>0?72:0)+(quick.size()+2)/3*65+14,high=END-24-top,left=column(0),x=left+240,step=(column(2)+ROW_W-x)/history.length;
        number(fps,left+8+Math.max(1,fps.length())*12.6,top+high*.5-18,text(),1);
        words(fpsWord,left+16+Math.max(1,fps.length())*12.6,top+high*.5-17,muted(),1);
        if (plain!=null) words(plain,left+8,top+high*.5+14,muted(),1);
        for (int i=0;i<history.length;i++) {
            float f=history[(historyAt+1+i)%history.length];
            double h=Math.max(3,high*Math.min(1,f/historyTop));
            box(mix(accent,0xffffff,theme==1?0:.15),(.14+.60*i/history.length)*(f>0?1:.3),x+i*step,top+high-h,step*.58,h,3);
        }
    }
    private Tile fpsWord;
    private Tile sizes;
    private int sizesOf=-1;
    private Tile sizes() {
        int n=0;
        for (int i=0;i<entry.pack.options.size();i++) if (entry.values()[i][0]!=entry.pack.options.get(i).start[0]) n++;
        if (sizesOf!=n || sizes==null) {
            sizesOf=n;
            sizes=atlas.text(n==0?Lang.with("Settings: {0}",entry.pack.options.size()):Lang.with("Settings: {0}, changed: {1}",entry.pack.options.size(),n),MEDIUM,20,0);
        }
        return sizes;
    }
    private void chevron(double x,double cy,int rgb) {
        for (int i=0;i<5;i++) {
            double d=Math.abs(i-2)*3;
            box(rgb,1,x+6-d,cy-7.5+i*3,2.6,3.4,1.3);
        }
    }
    private static final int[] TRIO={0xff4d5e,0x3fd07a,0x4b8dff};
    private void drawTrio(Row r) {
        double x=r.x,y=r.y;
        box(soft(.35*r.hover),1,x,y,ROW_W,r.h,17);
        if (r.changed>0) put(DOT,0,0,0,0,accent,r.changed,x+15-16,y+ROW_H*.5-16,32,32,-22,-22,22,22);
        words(r.title,x+20+8*r.changed,y+ROW_H*.5,text(),1);
        // What the three make of white light.
        double most=Math.max(1e-6,Math.max(value(r,0),Math.max(value(r,1),value(r,2))));
        for (int k=0;k<3;k++) scratch[k]=Math.clamp(value(r,k)/most,0.,1.);
        int rgb=rgb(scratch);
        box(rgb,1,x+ROW_W-18-64,y+12,64,32,11);
        frame(theme==1?0xb9c0cf:0x3f3f46,.9,x+ROW_W-18-64,y+12,64,32,11);
        for (int k=0;k<3;k++) {
            double ty=y+ROW_H+k*44,tx=x+44,tw=ROW_W-44-16;
            put(DOT,0,0,0,0,TRIO[k],1,x+24-16,ty+18-16,32,32,-16,-16,16,16);
            box(theme==1?0xffffff:0x18181b,1,tx,ty,tw,36,12);
            double fill=Math.max(24,r.ats[k]*tw);
            boolean mine=held==r && hold==Hold.TRIO && heldPart==k;
            box(mix(soft(0),TRIO[k],mine?.62:.46),1,tx,ty,fill,36,12);
            box(TRIO[k],1,tx+fill-6,ty+9,3,18,1.5);
            number(r.o.words[(int)entry.values()[r.trio[k]][0]],tx+tw-14,ty+18,mix(second(),text(),mine?1:.4),1);
        }
    }
    private double value(Row r,int k) { return Double.parseDouble(r.o.spelled[(int)entry.values()[r.trio[k]][0]]); }
    private void drawRow(Row r) {
        if (r.trio!=null) {
            drawTrio(r);
            return;
        }
        double x=r.x,y=r.y;
        var o=r.o;
        if (r.slides()) {
            slider(x,y,ROW_W,r.title,r.value,r.valueWord,r.part(),r.partStart(),r.hover,r.held,r.changed);
            return;
        }
        if (r.words!=null) {
            drawChoice(r);
            return;
        }
        box(soft(.35*r.hover),1,x,y,ROW_W,r.h,17);
        if (r.changed>0) put(DOT,0,0,0,0,accent,r.changed,x+15-16,y+ROW_H*.5-16,32,32,-22,-22,22,22);
        words(r.title,x+20+8*r.changed,y+ROW_H*.5,text(),1);
        toggle(r.toggle,r.hover,x+ROW_W-18-75,y+ROW_H*.5);
    }
    /** One of a few. All rows have the same height, whatever they hold. */
    private void drawChoice(Row r) {
        double x=r.x,y=r.y,cy=y+ROW_H*.5;
        int over=r.hover>0?r.choice(px-x,py-LIST+scroll-y):-1;
        box(soft(.35*r.hover),1,x,y,ROW_W,r.h,17);
        if (r.changed>0) put(DOT,0,0,0,0,accent,r.changed,x+15-16,cy-16,32,32,-22,-22,22,22);
        words(r.title,x+20+8*r.changed,cy,text(),1);
        int n=r.words.length,ground=theme==1?0xffffff:0x17171a,light=mix(ground,accent,theme==1?.30:.42);
        if (!r.lists()) {
            double left=x+r.wordX[0]-4,all=r.wordX[n-1]+r.wordW[n-1]-r.wordX[0]+8;
            box(ground,1,left,y+8,all,ROW_H-16,13);
            box(light,1,x+r.lit,y+12,r.litW,ROW_H-24,10);
            for (int k=0;k<n;k++) centered(r.words[k],x+r.wordX[k]+r.wordW[k]*.5,cy,mix(muted(),text(),Math.max(r.on[k],over==k?.7:0)),1);
            return;
        }
        double open=fade(r.open),mark=x+ROW_W-26;
        var now=r.brief[r.chosen()];
        words(now,mark-20-now.wide,cy,mix(theme==1?ink():mix(accent,WHITE,.45),text(),.25*r.hover),1);
        // The arrow turns around while the list opens.
        for (int i=-2;i<=2;i++) box(mix(muted(),accent,Math.max(r.hover,open)),1,mark+i*2.6-1.5,cy-1.6+(1-Math.abs(i))*2.6*(1-2*open)*1.05,3,3.2,1.5);
        if (open<=0) return;
        double saved=opacity,top=y+ROW_H;
        for (int k=0;k<n;k++) {
            // A choice comes when there is room for it.
            double seen=Math.clamp((r.h-ROW_H-k*CHOICE_H-10)/(CHOICE_H-10.),0.,1.);
            if (seen<=0) break;
            opacity=saved*seen;
            double ty=top+k*CHOICE_H;
            if (over==k) box(theme==1?0xffffff:0x2b2b30,.8*r.hover,x+8,ty,ROW_W-16,CHOICE_H-4,12);
        }
        opacity=saved*open*open;
        box(light,1,x+8,top+r.lit,ROW_W-16,CHOICE_H-4,12);
        for (int k=0;k<n;k++) {
            double seen=Math.clamp((r.h-ROW_H-k*CHOICE_H-10)/(CHOICE_H-10.),0.,1.);
            if (seen<=0) break;
            opacity=saved*seen;
            double ty=top+k*CHOICE_H+(CHOICE_H-4)*.5;
            words(r.words[k],x+24,ty,mix(second(),text(),Math.max(r.on[k],over==k?1:0)),1);
            if (r.on[k]>0) put(DOT,0,0,0,0,mix(accent,WHITE,theme==1?0:.35),r.on[k],x+ROW_W-30-16,ty-16,32,32,-16,-16,16,16);
        }
        opacity=saved;
    }
    private final double[] scratch=new double[3];

    private record Layer(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float[] numbers,int[] codes,int phase,float circle) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return Pipeline.PAGE; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            for (int i=0,j=0;i<numbers.length;i+=SIZE,j+=CODES) {
                vertex(out,i,j,0,1);
                vertex(out,i,j,0,3);
                vertex(out,i,j,2,3);
                vertex(out,i,j,2,1);
            }
        }
        private static short eighths(float v) { return (short)Math.clamp(Math.round(v*8),-32767,32767); }
        private void vertex(VertexConsumer out,int i,int j,int side,int level) {
            float x=numbers[i+side],y=numbers[i+level];
            out.addVertexWith2DPose(pose,x,y).setColor(codes[j]).setUv(numbers[i+4+side],numbers[i+4+level]).setUv1(codes[j+1],(short)phase);
            if ((codes[j+1]>>12&1)==1) {
                float at=(codes[j+1]>>13&1)==1?x:y;
                out.setUv2(eighths(at-numbers[i+9]),eighths(numbers[i+10]-at));
            }
            else out.setUv2(codes[j+2]>>16,(short)codes[j+2]);
            if (circle>0) out.setUv3((x-Menu.THEME_X)/circle,(y-Menu.THEME_Y)/circle);
            else out.setUv3(0,0);
            out.setLineWidth(numbers[i+8]);
        }
    }
}
