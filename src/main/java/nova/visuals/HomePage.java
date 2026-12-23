package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/**
 * Home: living cards of different sizes. The words and the digits are painted once, home.fsh draws everything that moves.
 * All cards of a theme are one element, so the page needs one draw call and never paints anything anew.
 */
final class HomePage {
    /** Loaded together with the other pipelines. */
    static final class Pipeline {
        private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/home");
        static final RenderPipeline CARDS=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/home"))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withShaderDefine("SHEET_W",Menu.LAYER_W).withShaderDefine("SHEET_H",Menu.LAYER_H)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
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

    // ---- The layout, in units of the menu. home.fsh knows the sizes. ----
    record Place(int x,int y,int w,int h) {
        boolean has(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }
    static final int RADIUS=28;
    static final int HERO=0,PLAYER=1,SKY=2,SPEED=3,QUICK=4,PARTS=5;
    static final Place[] CARDS={new Place(590,152,982,430),new Place(1594,152,480,732),new Place(590,604,480,280),
            new Place(1092,604,480,280),new Place(590,906,982,436),new Place(1594,906,480,436)};
    private static final int TILE_W=221,TILE_H=156,ROW_H=52,DISC=31,DISC_ROOM=48;
    static final int DISC_Y=834,VERSION_X=384;

    /** The switches on the page: a page of the menu and the feature on it. */
    static final int[][] FAVORITES={{Menu.VISUALS,Menu.NEBULA_ROW},{Menu.VISUALS,Menu.PARTICLE_ROW},{Menu.HUD,3},{Menu.HUD,7},
            {Menu.COMBAT,0},{Menu.COMBAT,2},{Menu.COMBAT,3},{Menu.FIRST_PERSON,2}};
    /** The pages with features, and their icons. The Studio is the last one. */
    static final int[] PAGES={Menu.VISUALS,Menu.HUD,Menu.COMBAT,Menu.FIRST_PERSON,Menu.PLAYERS,Menu.STUDIO};
    private static final MenuIcon[] PAGE_ICONS={MenuIcon.WORLD,MenuIcon.HUD,MenuIcon.SWORDS,MenuIcon.TARGET,MenuIcon.PLAYERS,MenuIcon.STUDIO};
    private static final int WORN=PAGES.length-1,OUTFIT=Studio.NAMES.length;

    private static final Place[] TILES=new Place[FAVORITES.length],ROWS=new Place[PAGES.length];
    static {
        Arrays.setAll(TILES,i->new Place(614+(int)Math.round(i%4*237.67),990+i/4*(TILE_H+16),TILE_W,TILE_H));
        Arrays.setAll(ROWS,i->new Place(1610,983+i*56,448,ROW_H));
    }
    static Place tile(int i) { return TILES[i]; }
    static Place row(int i) { return ROWS[i]; }
    static int discX(int i) { return 1834+(i-2)*82; }

    // What can be pressed.
    static final int TILE=100,DISCS=200,ROW=300,CARD=400;
    static int hit(double x,double y) {
        for (int i=0;i<TILES.length;i++) if (TILES[i].has(x,y)) return TILE+i;
        for (int i=0;i<OUTFIT;i++) if (Math.hypot(x-discX(i),y-DISC_Y)<=DISC+3) return DISCS+i;
        for (int i=0;i<ROWS.length;i++) if (ROWS[i].has(x,y)) return ROW+i;
        return CARDS[PLAYER].has(x,y)?CARD+PLAYER:CARDS[SKY].has(x,y)?CARD+SKY:-1;
    }

    // ---- The words ----
    /** What the words of the page depend on. It stays the same while the menu is open. */
    record Words(String name,String greeting,String version) {
        static Words now(String name) {
            int hour=LocalTime.now().getHour();
            return new Words(name,hour<5 || hour>=22?"Good night":hour<12?"Good morning":hour<18?"Good afternoon":"Good evening",
                    nova.boot.Boot.version());
        }
    }
    /** Digits of one size and color on the lower part of the picture of the page. */
    record Digits(int x,int y,int cell,int h,float size,boolean white,boolean quiet) {
        /** With even digits a number that changes all the time stands still. */
        float advance(char c,boolean even) {
            return size*(!even?widths[glyph(c)]:switch(c) { case '.' -> .29f; case ':' -> .33f; case '/' -> .46f; default -> .677f; });
        }
    }
    static final String GLYPHS="0123456789:/.";
    private static int glyph(char c) { return c>='0' && c<='9'?c-'0':c==':'?10:c=='/'?11:12; }
    /** The own widths of the glyphs. They are measured when the page is painted. */
    static volatile float[] widths=new float[GLYPHS.length()];
    private static final Digits LARGE=new Digits(0,1352,46,86,64,false,false),CLOCK=new Digits(610,1352,42,86,58,true,false),
            MIDDLE=new Digits(0,1442,32,56,43,true,false),SMALL=new Digits(430,1442,22,56,29,false,false),
            COUNT=new Digits(730,1442,20,56,25,false,true),DAY=new Digits(1000,1442,20,56,25,true,false);
    static final Digits[] ALL_DIGITS={LARGE,CLOCK,MIDDLE,SMALL,COUNT,DAY};
    /** Beside the icon of the clock and of the graphics card. */
    private static final int TEXT=86;
    static final int WORD_Y=1504,WORD_H=44,WORD_W=190,UNIT=0,DAYS=1,YOURS=2,CLEAR=3,RAIN=4,STORM=5;
    static final String[] WORDS={"FPS","Day","Your time","Clear","Rain","Storm"};
    static int wordX(int i) { return 8+i*(WORD_W+10); }
    static boolean whiteWord(int i) { return i>UNIT; }
    static boolean rightWord(int i) { return i>=CLEAR; }

    // ---- The speed of the last minute ----
    static final class Speed {
        private static final int SECONDS=66;
        private static final int[] ring=new int[SECONDS];
        private static int next;
        private static long last;
        /** Main thread, on every tick. It costs one comparison until a second has passed. */
        static void sample(int fps) {
            long now=System.nanoTime();
            if (last!=0 && now-last<1_000_000_000L) return;
            // The graph goes on evenly, only a long pause begins anew.
            last=last==0 || now-last>1_500_000_000L?now:last+1_000_000_000L;
            ring[next]=fps;
            next=(next+1)%SECONDS;
        }
        /** So many seconds ago, 0 is the newest one. Nothing has been measured yet where it is 0. */
        static int back(int seconds) { return ring[Math.floorMod(next-1-Math.min(seconds,SECONDS-1),SECONDS)]; }
        static double phase(long now) { return Math.clamp((now-last)*1e-9,0.,1.); }
    }
    private static volatile long started;
    /** Any background thread: when the game was started. */
    static void warmUp() {
        if (started==0) started=ProcessHandle.current().info().startInstant().orElseGet(Instant::now).toEpochMilli();
    }

    /** What the page shows of the game: ticks of the day, the day, the weather from 0 to 1. */
    record World(boolean real,int ticks,long day,float rain,float thunder) {
        static World now(Minecraft game) {
            var level=game.level;
            if (level==null) {
                // Without a world it is the time of the player, and the sun rises at six there as well.
                int seconds=LocalTime.now().toSecondOfDay();
                return new World(false,(int)(seconds*24000L/86400+18000)%24000,0,0,0);
            }
            long ticks=level.getOverworldClockTime(),all=ticks;
            if (TimeWeather.overrideTime()) {
                var server=game.getSingleplayerServer();
                all=server!=null && server.overworld()!=null?server.overworld().getOverworldClockTime():level.getGameTime();
            }
            return new World(true,(int)Math.floorMod(ticks,24000L),Math.max(0,all/24000),level.getRainLevel(1),level.getThunderLevel(1));
        }
    }
    /** The cursor while something else has it. */
    static final double AWAY=-1e5;

    /** A number that counts to its new value and swells a little on the way. */
    private static final class Count {
        private double from,to=Double.NaN;
        private long since,length;
        void show(double value,long now,double seconds) {
            if (value==to) return;
            from=Double.isNaN(to)?0:value(now);
            to=value;
            since=now;
            length=(long)(seconds*1e9);
        }
        boolean empty() { return length==0; }
        private double part(long now) { return length==0?1:Math.clamp((now-since)/(double)length,0.,1.); }
        double value(long now) {
            double r=1-part(now);
            return Double.isNaN(to)?0:to+(from-to)*r*r*r;
        }
        double swell(long now) {
            double p=part(now);
            return 1+Math.signum(to-from)*.07*4*p*(1-p);
        }
    }

    private final float[] cardHover=new float[CARDS.length],tileHover=new float[TILES.length],tilePress=new float[TILES.length],
            discHover=new float[OUTFIT],discPress=new float[OUTFIT],discPulse=new float[OUTFIT],discOn=new float[OUTFIT],rowHover=new float[ROWS.length];
    private final float[][] pips=new float[PAGES.length][];
    private final Count fps=new Count(),gpu=new Count(),average=new Count(),features=new Count(),day=new Count();
    private final Count[] counts=new Count[PAGES.length];
    private final Toggle[] tiles;
    private final Toggle[][] parts;
    private long last,shownAt;
    private double cursorX=1300,cursorY=700,lookX,lookY;
    private double ticks=Double.NaN,rain,thunder,low=Double.NaN,high,marked;
    private int markAt=-1;
    private World world;
    /** The player on the card of the Studio. */
    final HomeStage.Figure figure=new HomeStage.Figure();

    /** The switches of the menu: the ones of the tiles, and all of each page. */
    HomePage(Toggle[] tiles,Toggle[][] parts) {
        this.tiles=tiles;
        this.parts=parts;
        for (int i=0;i<PAGES.length;i++) {
            pips[i]=new float[parts[i].length];
            counts[i]=new Count();
        }
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    private static double fade(double t) { return t*t*(3-2*t); }
    private static double time(double ms,double delay,double length) { return Math.clamp((ms-delay)/length,0.,1.); }
    private static double glide(double t) {
        double r=1-t;
        return 1-r*r*r*(1+3*t);
    }

    /** Once per frame. The cursor is far away while something else is open, and the time is the one since the page is shown. */
    void advance(long now,double px,double py,int pressed,World state,FrameStats stats,double ms) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        boolean fresh=last==0 || now-last>400_000_000L;
        last=now;
        world=state;
        int over=hit(px,py);
        boolean here=px>0;
        // The light and the layers follow the cursor softly.
        if (here) {
            cursorX=follow(cursorX,px,dt,14);
            cursorY=follow(cursorY,py,dt,14);
        }
        lookX=follow(lookX,here?Math.clamp((px-1200)/900,-1.,1.):0,dt,3.2);
        lookY=follow(lookY,here?Math.clamp((py-600)/700,-1.,1.):0,dt,3.2);
        for (int i=0;i<CARDS.length;i++) cardHover[i]=(float)follow(cardHover[i],CARDS[i].has(px,py)?1:0,dt,9);
        for (int i=0;i<TILES.length;i++) {
            tileHover[i]=(float)follow(tileHover[i],over==TILE+i?1:0,dt,14);
            tilePress[i]=(float)follow(tilePress[i],pressed==TILE+i?1:0,dt,26);
            if (dt>0) tiles[i].advance(dt,over==TILE+i);
        }
        for (int i=0;i<OUTFIT;i++) {
            boolean on=parts[WORN][i].isOn();
            discHover[i]=(float)follow(discHover[i],over==DISCS+i?1:0,dt,14);
            discPress[i]=(float)follow(discPress[i],pressed==DISCS+i?1:0,dt,26);
            discOn[i]=fresh?on?1:0:(float)follow(discOn[i],on?1:0,dt,11);
            discPulse[i]=(float)Math.max(0,discPulse[i]-dt*1.9);
        }
        for (int i=0;i<ROWS.length;i++) rowHover[i]=(float)follow(rowHover[i],over==ROW+i?1:0,dt,14);

        int all=0;
        for (int i=0;i<PAGES.length;i++) {
            int on=0;
            for (var feature:parts[i]) if (feature.isOn()) on++;
            all+=on;
            // What is on fills up from the left, one after another.
            for (int k=0;k<pips[i].length;k++)
                pips[i][k]=(float)follow(pips[i][k],k<on && ms>delay(PARTS)+90+i*45+k*70?1:0,dt,13);
            if (ms>delay(PARTS)+i*45) counts[i].show(on,now,counts[i].empty()?.6:.26);
        }
        if (ms>delay(HERO)+120) features.show(all,now,features.empty()?1.1:.26);
        if (ms>delay(SPEED)) {
            // Twice in a second, like the readout below the sidebar.
            if (shownAt==0 || now-shownAt>=500_000_000L) {
                boolean first=shownAt==0;
                shownAt=first || now-shownAt>1_000_000_000L?now:shownAt+500_000_000L;
                if (markAt<0) fps.show(stats.fps(),now,first?.9:.26);
                if (stats.gpu()>0) gpu.show(stats.gpu(),now,gpu.empty()?.6:.26);
                average.show(mean(),now,first?.9:.26);
            }
        }
        if (state.real) day.show(state.day,now,.5);

        weather(state,fresh,dt);
        scale(dt,fresh);
        mark(px,py,now,dt);
        figure.advance(dt,px,py,over==CARD+PLAYER || over>=DISCS && over<ROW);
    }

    private void weather(World state,boolean fresh,double dt) {
        // The sky does not jump when somebody changes the time.
        if (fresh || Double.isNaN(ticks)) {
            ticks=state.ticks;
            rain=state.rain;
            thunder=state.thunder;
        } else {
            double ahead=Math.IEEEremainder(state.ticks-ticks,24000);
            ticks=(ticks+ahead*(1-Math.exp(-dt*4))+24000)%24000;
            rain=follow(rain,state.rain,dt,2.5);
            thunder=follow(thunder,state.thunder,dt,2.5);
        }
    }
    /** When a card begins to appear. */
    private static double delay(int card) {
        return switch(card) { case HERO -> 0; case PLAYER -> 70; case SKY -> 120; case SPEED -> 165; case QUICK -> 205; default -> 250; };
    }
    /** A piece of the outfit was switched: its button sends out a wave, and the player turns around to show it. */
    void switched(int cosmetic,boolean on) {
        if (!on) return;
        discPulse[cosmetic]=1;
        figure.turn();
    }

    // ---- The graph ----
    private static final int POINTS=64,GRAPH_H=128,BOTTOM=14;
    private static final float STEP=8;
    private static int mean() {
        long sum=0;
        int n=0;
        for (int i=0;i<60;i++) if (Speed.back(i)>0) {
            sum+=Speed.back(i);
            n++;
        }
        return n==0?0:(int)(sum/n);
    }
    /** The slowest second stands low, the fastest one high, and equal ones in the middle. */
    private void scale(double dt,boolean fresh) {
        int least=Integer.MAX_VALUE,most=0;
        for (int i=0;i<POINTS;i++) {
            int v=Speed.back(i);
            if (v<=0) continue;
            least=Math.min(least,v);
            most=Math.max(most,v);
        }
        if (most==0) return;
        double room=Math.max(most-least,most*.18),middle=(most+least)*.5,from=middle-room*.72,to=middle+room*.58;
        boolean first=fresh || Double.isNaN(low);
        low=first?from:follow(low,from,dt,4);
        high=first?to:follow(high,to,dt,4);
    }
    /** How high a second stands above the lower edge of the card. */
    private double height(int back) {
        int v=Speed.back(back);
        if (v<=0 || Double.isNaN(low)) return BOTTOM;
        return BOTTOM+Math.clamp((v-low)/(high-low),0.,1.)*(GRAPH_H-BOTTOM);
    }
    private void mark(double px,double py,long now,double dt) {
        var card=CARDS[SPEED];
        int at=-1;
        if (card.has(px,py)) {
            at=Math.clamp(POINTS-3-Math.round((px-card.x)/STEP+Speed.phase(now)),1,59);
            if (Speed.back(at)<=0) at=-1;
        }
        if (at>=0) fps.show(Speed.back(at),now,.12);
        else if (markAt>=0) shownAt=now-500_000_000L;
        if (at>=0) markAt=at;
        else if (marked<.02) markAt=-1;
        marked=follow(marked,at>=0?1:0,dt,14);
    }

    // ---- One frame ----
    // The kinds of home.fsh. The cards follow after the words.
    private static final int WORDING=0,GRAPH=7,SWITCH=8,PIP=9,ROUND=10,LINE=11,MARK=12;
    private static final int SIZE=9,CODES=3;
    // The corners, the places at the corners and one packed number. The color, the kind and a pair.
    private float[] numbers=new float[200*SIZE];
    private int[] codes=new int[200*CODES];
    private int count;
    // The movement of the current card or tile.
    private double shiftX,shiftY,zoom=1,opacity,whole=1;
    private int accent,theme;

    private void at(double x,double y,double scale,double alpha) {
        shiftX=x;
        shiftY=y;
        zoom=scale;
        opacity=alpha*whole;
    }
    /** Grows around its middle and comes from below. */
    private void move(Place p,double scale,double down,double alpha) {
        at((p.x+p.w*.5)*(1-scale),(p.y+p.h*.5)*(1-scale)+down,scale,alpha);
    }
    private void put(int kind,double hover,double extra,double a,double b,int rgb,double alpha,double x,double y,double w,double h,
                     double u0,double v0,double u1,double v1) {
        int solid=(int)Math.round(255*Math.clamp(alpha*opacity,0.,1.));
        if (solid==0) return;
        if (count*CODES==codes.length) {
            numbers=Arrays.copyOf(numbers,2*numbers.length);
            codes=Arrays.copyOf(codes,2*codes.length);
        }
        int i=count*SIZE,j=count*CODES;
        numbers[i]=(float)(shiftX+x*zoom);
        numbers[i+1]=(float)(shiftY+y*zoom);
        numbers[i+2]=(float)(shiftX+(x+w)*zoom);
        numbers[i+3]=(float)(shiftY+(y+h)*zoom);
        numbers[i+4]=(float)u0;
        numbers[i+5]=(float)v0;
        numbers[i+6]=(float)u1;
        numbers[i+7]=(float)v1;
        numbers[i+8]=(float)extra;
        codes[j]=solid<<24|rgb&0xffffff;
        codes[j+1]=kind|(int)Math.round(63*Math.clamp(hover,0.,1.))<<4|theme<<10;
        codes[j+2]=(int)Math.clamp(Math.round(a*8),-32767,32767)<<16|Math.clamp(Math.round(b*8),-32767,32767)&0xffff;
        count++;
    }
    private void card(int i,double extra,double a,double b) {
        var p=CARDS[i];
        put(1+i,cardHover[i],extra,a,b,accent,1,p.x,p.y,p.w,p.h,0,0,p.w,p.h);
    }
    /** The words of a rectangle of the page. */
    private void words(int x,int y,int w,int h) {
        put(WORDING,0,0,0,0,0xffffff,1,x,y,w,h,x-Menu.LAYER_X,y,x-Menu.LAYER_X+w,y+h);
    }
    private void word(int i,double x,double cy,double alpha) {
        int left=wordX(i);
        put(WORDING,0,0,0,0,0xffffff,alpha,rightWord(i)?x-WORD_W:x,cy-WORD_H*.5,WORD_W,WORD_H,left,WORD_Y,left+WORD_W,WORD_Y+WORD_H);
    }
    private final char[] text=new char[12];
    private int length;
    private void write(char c) { text[length++]=c; }
    private void write(long value) {
        int from=length;
        value=Math.clamp(value,0,999_999);
        do {
            text[length++]=(char)('0'+value%10);
            value/=10;
        } while (value>0);
        for (int i=from,j=length-1;i<j;i++,j--) {
            char c=text[i];
            text[i]=text[j];
            text[j]=c;
        }
    }
    private void two(long value) {
        write((char)('0'+value/10%10));
        write((char)('0'+value%10));
    }
    /** Shows what has been written and forgets it. Returns its width. */
    private double digits(Digits set,double x,double cy,boolean right,double swell,boolean even) {
        double width=0;
        for (int i=0;i<length;i++) width+=set.advance(text[i],even);
        if (right) x-=width;
        for (int i=0;i<length;i++) {
            char c=text[i];
            int left=set.x+glyph(c)*set.cell;
            double advance=set.advance(c,even);
            put(WORDING,0,0,0,0,0xffffff,1,x+(advance-set.cell*swell)*.5,cy-set.h*.5*swell,set.cell*swell,set.h*swell,
                    left,set.y,left+set.cell,set.y+set.h);
            x+=advance;
        }
        length=0;
        return width;
    }

    private void enter(int card,double ms,double lift) {
        double p=glide(time(ms,delay(card),430));
        move(CARDS[card],(1-.035*(1-p))*(1+.008*lift),30*(1-p),fade(time(ms,delay(card),220)));
    }
    private void enterTile(int i,double ms) {
        double come=glide(time(ms,delay(QUICK)+50+i*34,340));
        move(TILES[i],(1-.06*(1-come))*(1+.018*tileHover[i]-.035*tilePress[i]),18*(1-come),come*fade(time(ms,delay(QUICK),220)));
    }
    private double discCome(int i,double ms) { return glide(time(ms,delay(PLAYER)+190+i*45,300)); }
    private double discSize(int i,double come) { return (.7+.3*come)*(1+.07*discHover[i]-.08*discPress[i]); }
    private static double rowCome(int i,double ms) { return glide(time(ms,delay(PARTS)+60+i*40,320)); }

    /**
     * Draws the page of one theme. The circle is the radius of the reveal around the button of the theme, 0 without one.
     * The pictures are the page and the player.
     */
    GuiElementRenderState draw(Matrix3x2f pose,TextureSetup pictures,Appearance style,double ms,double circle,double alpha) {
        long now=last;
        whole=alpha;
        count=0;
        accent=style.visibleAccent();
        theme=style.light()?1:0;

        // The black hole, the name and three numbers.
        var p=CARDS[HERO];
        enter(HERO,ms,0);
        double intro=1-Math.pow(1-Math.min(time(ms,delay(HERO)+40,1500),time(HomeSmoke.age(System.nanoTime()),0,1500)),3);
        card(HERO,intro,-18*lookX,-11*lookY);
        words(p.x,p.y,p.w,p.h);
        write(Math.round(features.value(now)));
        digits(MIDDLE,p.x+40,p.y+340,false,features.swell(now),false);
        long minutes=started==0?0:Math.max(0,(System.currentTimeMillis()-started)/60_000);
        write(minutes/60);
        write(':');
        two(minutes%60);
        digits(MIDDLE,p.x+212,p.y+340,false,1,false);

        // The player.
        p=CARDS[PLAYER];
        enter(PLAYER,ms,cardHover[PLAYER]);
        card(PLAYER,0,cursorX-p.x,cursorY-p.y);
        words(p.x,p.y,p.w,90);
        double cardX=shiftX,cardY=shiftY,cardZoom=zoom,cardAlpha=opacity/whole;
        for (int i=0;i<OUTFIT;i++) {
            double come=discCome(i,ms),r=DISC_ROOM*discSize(i,come);
            at(cardX,cardY+14*(1-come),cardZoom,cardAlpha*come);
            put(ROUND,discHover[i],Math.round(63*discOn[i])+64*Math.round(63*discPulse[i]),0,0,accent,1,
                    discX(i)-r,DISC_Y-r,2*r,2*r,-DISC_ROOM,-DISC_ROOM,DISC_ROOM,DISC_ROOM);
        }

        // The sky.
        p=CARDS[SKY];
        enter(SKY,ms,cardHover[SKY]);
        card(SKY,Math.floor(ticks)*256+Math.round(rain*15)*16+Math.round(thunder*15),cursorX-p.x,cursorY-p.y);
        long clock=(long)(ticks+6000)%24000;
        two(clock/1000);
        write(':');
        two(clock%1000*60/1000);
        digits(CLOCK,p.x+TEXT,p.y+60,false,1,false);
        if (world.real) {
            word(DAYS,p.x+TEXT+2,p.y+112,1);
            write(Math.round(day.value(now)));
            digits(DAY,p.x+TEXT+56,p.y+112,false,1,false);
        } else word(YOURS,p.x+TEXT+2,p.y+112,1);
        // One word leaves before the next one comes.
        double wet=Math.clamp(6*rain-3,-1.,1.),storm=Math.clamp(6*thunder-3,-1.,1.);
        word(CLEAR,p.x+p.w-76,p.y+46,-wet);
        word(RAIN,p.x+p.w-76,p.y+46,Math.min(wet,-storm));
        word(STORM,p.x+p.w-76,p.y+46,Math.min(wet,storm));

        // The speed.
        p=CARDS[SPEED];
        enter(SPEED,ms,0);
        card(SPEED,0,cursorX-p.x,cursorY-p.y);
        graph(p,now,ms);
        words(p.x,p.y,p.w,140);
        write(Math.round(fps.value(now)));
        digits(LARGE,p.x+TEXT-2,p.y+60,false,fps.swell(now),true);
        // Below the number, as the day is below the time. So there is room for four digits.
        word(UNIT,p.x+TEXT+2,p.y+112,1);
        if (!gpu.empty()) {
            long part=Math.round(gpu.value(now));
            write(part/100);
            write('.');
            two(part%100);
            digits(SMALL,p.x+p.w-28,p.y+46,true,gpu.swell(now),true);
        }
        if (!average.empty()) {
            write(Math.round(average.value(now)));
            digits(SMALL,p.x+p.w-124,p.y+46,true,average.swell(now),true);
        }

        // The switches.
        p=CARDS[QUICK];
        enter(QUICK,ms,0);
        card(QUICK,0,cursorX-p.x,cursorY-p.y);
        words(p.x,p.y,p.w,76);
        for (int i=0;i<TILES.length;i++) {
            var t=TILES[i];
            var toggle=tiles[i];
            enterTile(i,ms);
            put(SWITCH,tileHover[i],Math.round(63*Math.clamp(toggle.color(),0.,1.))+64*Math.round(255*Math.clamp((toggle.position()+.1)/1.2,0.,1.))
                    +16384*Math.round(63*toggle.pulse()),0,0,accent,1,t.x,t.y,t.w,t.h,0,0,t.w,t.h);
            words(t.x,t.y+80,t.w,t.h-80);
        }

        // The pages.
        p=CARDS[PARTS];
        enter(PARTS,ms,0);
        card(PARTS,0,cursorX-p.x,cursorY-p.y);
        words(p.x,p.y,p.w,76);
        cardX=shiftX;
        cardY=shiftY;
        cardZoom=zoom;
        cardAlpha=opacity/whole;
        for (int i=0;i<ROWS.length;i++) {
            var r=ROWS[i];
            double come=rowCome(i,ms),middle=r.y+r.h*.5;
            at(cardX+22*(1-come),cardY,cardZoom,cardAlpha*come);
            put(LINE,rowHover[i],0,0,0,accent,1,r.x,r.y,r.w,r.h,0,0,r.w,r.h);
            words(r.x,r.y,240,r.h);
            int n=pips[i].length;
            double w=(130-5*(n-1))/(double)n;
            for (int k=0;k<n;k++) {
                double x=246+k*(w+5);
                put(PIP,0,Math.round(63*pips[i][k])+64*Math.round(w),x+i*150,0,accent,1,r.x+x,middle-4.5,w,9,0,0,Math.round(w),9);
            }
            write(Math.round(counts[i].value(now)));
            write('/');
            write(n);
            digits(COUNT,r.x+r.w-14,middle,true,counts[i].swell(now),false);
        }

        var matrix=new Matrix3x2f(pose);
        // The time repeats after 64 seconds.
        int phase=(int)(System.nanoTime()/976_562L&0xffff);
        return new Layer(pictures,matrix,new ScreenRectangle(580,115,1504,1260).transformMaxBounds(matrix),
                Arrays.copyOf(numbers,count*SIZE),Arrays.copyOf(codes,count*CODES),phase,(float)circle);
    }
    // Friends uses the same world, live figure, card shader and time base, in local page coordinates.
    private static final int PANORAMA=13,FRIENDS_ART=14,FRIENDS_HOVER=15;
    private FriendsArt.Hit friendTarget;
    private double friendHover,campX,campY;
    private long stoked;
    void stoke() { stoked=System.nanoTime(); }
    GuiElementRenderState friends(Matrix3x2f pose,TextureSetup pictures,FriendsArt.Layout layout,
                                  double x,double y,double alpha,World state) {
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        weather(state,last==0 || now-last>400_000_000L,dt);
        last=now;
        var view=layout.view();
        boolean login=view.name().isEmpty(),chat=view.page()==Friends.Page.CHAT && view.other()!=null;
        int left=login?0:Friends.RIGHT,width=Friends.W-left;
        boolean here=x>0 && y>0 && x<Friends.W && y<Friends.H;
        lookX=follow(lookX,here?Math.clamp((x-left)/width-.5,-.5,.5)*14:0,dt,4);
        lookY=follow(lookY,here?Math.clamp(y/Friends.H-.5,-.5,.5)*10:0,dt,4);
        count=0;
        theme=view.style().light()?1:0;
        accent=view.style().visibleAccent();
        whole=alpha;
        at(0,0,1,1);
        int height=chat?FriendsArt.CHAT_HEAD:Friends.HERO;
        // The landscape and camp composite their own moving cutouts directly from the page.
        put(PANORAMA,login?1:chat?.5:0,ticks,lookX,lookY,accent,1,left,0,width,height,0,0,width,height);
        if (login) {
            int dx=Friends.MAIN+Friends.GAP,dy=Friends.LOWER;
            boolean over=x>=dx && x<Friends.W && y>=dy && y<Friends.H;
            campX=follow(campX,over?(x-dx-240)*.055:0,dt,6);
            campY=follow(campY,over?(y-dy-366)*.03:0,dt,6);
            double age=stoked==0?4:Math.min(4,(now-stoked)*1e-9);
            put(PANORAMA,.25,age,campX,campY,accent,1,dx,dy,480,732,0,0,480,732);
        } else {
            friendPanel(0,0,left,height);
        }
        friendPanel(0,height,login?Friends.MAIN:Friends.W,Friends.H-height);
        var hit=layout.at(x,y);
        if (friendTarget!=null && hit==null && !layout.hits().contains(friendTarget)) friendTarget=null;
        if (hit!=null && !hit.equals(friendTarget)) { friendTarget=hit; friendHover=0; }
        friendHover=follow(friendHover,hit==null?0:1,dt,17);
        if (friendHover<=.01 && hit==null) friendTarget=null;
        if (friendTarget!=null && friendHover>.01) {
            var r=friendTarget;
            put(FRIENDS_HOVER,0,0,r.w(),r.h(),accent,.105*friendHover,r.x(),r.y(),r.w(),r.h(),0,0,r.w(),r.h());
        }
        var matrix=new Matrix3x2f(pose);
        return new Layer(pictures,matrix,new ScreenRectangle(0,0,Friends.W,Friends.H).transformMaxBounds(matrix),
                Arrays.copyOf(numbers,count*SIZE),Arrays.copyOf(codes,count*CODES),(int)(now/976_562L&0xffff),0);
    }

    private void friendPanel(int x,int y,int w,int h) {
        put(FRIENDS_ART,0,0,0,0,0xffffff,1,x,y,w,h,
                x/(double)Friends.W,y/(double)Friends.H,(x+w)/(double)Friends.W,(y+h)/(double)Friends.H);
    }

    private void graph(Place p,long now,double ms) {
        if (Double.isNaN(low)) return;
        double shift=Speed.phase(now),grow=time(ms,delay(SPEED)+80,900);
        for (int i=0;i<POINTS-3;i++) {
            // The right point of the last piece is still outside of the card.
            int back=POINTS-3-i;
            if (Speed.back(back)<=0) continue;
            double rise=glide(Math.clamp(grow*2-i/61.,0.,1.));
            double a=height(back+1)*rise,b=height(back)*rise,c=height(back-1)*rise,d=height(Math.max(0,back-2))*rise;
            double left=Math.max(0,(i-shift)*STEP),right=Math.min(p.w,(i+1-shift)*STEP),top=Math.min(p.h,Math.max(b,c)+34);
            if (right<=left) continue;
            put(GRAPH,shift*64/63,Math.round(a*8)*2048+Math.round(d*8),b,c,accent,1,p.x+left,p.y+p.h-top,right-left,top,
                    left/STEP+shift,p.h-top,right/STEP+shift,p.h);
        }
        if (markAt<0) return;
        double y=height(markAt);
        put(MARK,1,0,0,0,accent,marked,p.x+(POINTS-3-markAt-shift)*STEP-20,p.y+p.h-y-20,40,y+20,-20,-20,20,y);
    }

    private record Layer(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float[] numbers,int[] codes,int phase,float circle)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return Pipeline.CARDS; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            for (int i=0,j=0;i<numbers.length;i+=SIZE,j+=CODES) {
                vertex(out,i,j,0,1);
                vertex(out,i,j,0,3);
                vertex(out,i,j,2,3);
                vertex(out,i,j,2,1);
            }
        }
        private void vertex(VertexConsumer out,int i,int j,int side,int level) {
            float x=numbers[i+side],y=numbers[i+level];
            out.addVertexWith2DPose(pose,x,y).setColor(codes[j]).setUv(numbers[i+4+side],numbers[i+4+level])
               .setUv1(codes[j+1],(short)phase).setUv2(codes[j+2]>>16,(short)codes[j+2]);
            if (circle>0) out.setUv3((x-Menu.THEME_X)/circle,(y-Menu.THEME_Y)/circle);
            else out.setUv3(0,0);
            out.setLineWidth(numbers[i+8]);
        }
    }

    // ---- The icons ----
    private static final int SETS=5;
    private final IconStage.Clock[] clocks={new IconStage.Clock(.35),new IconStage.Clock(.45),new IconStage.Clock(.5),new IconStage.Clock(.6),new IconStage.Clock(.55)};
    // For the dark theme and then for the light one.
    private final IconLayer.Icon[][] sets=new IconLayer.Icon[2*SETS][];
    private final long[] keys=new long[2*SETS];
    private static IconLayer.Icon icon(MenuIcon symbol,double x,double y,float size,int ink,Place zone) {
        return new IconLayer.Icon(symbol,(float)x,(float)y,size/24,size/24,ink,1,null,zone.x,zone.y,zone.x+zone.w,zone.y+zone.h);
    }
    private static long state(int rgb) { return 1L<<62|rgb; }
    private static Place heading(int card) { return new Place(CARDS[card].x+20,CARDS[card].y+15,320,60); }
    /** Hands the icons of one theme to the stage. A set is only made anew when a switch or a color has changed. */
    void icons(IconStage stage,Appearance style,double ms,double alpha) {
        whole=alpha;
        int offset=style.light()?SETS:0,ink=style.light()?0x202129:0xeeeeee,quiet=style.light()?0x555764:0xa5a5a5,on=style.visibleAccent();
        long state=1L<<62|on;
        for (int i=0;i<tiles.length;i++) if (tiles[i].isOn()) state|=1L<<24+i;
        if (keys[offset]!=state) {
            keys[offset]=state;
            var next=sets[offset]=new IconLayer.Icon[tiles.length+1];
            next[tiles.length]=icon(MenuIcon.SWITCH,CARDS[QUICK].x+44,CARDS[QUICK].y+45,33,ink,heading(QUICK));
            for (int i=0;i<tiles.length;i++)
                next[i]=icon(Menu.featureIcon(FAVORITES[i][0],FAVORITES[i][1]),TILES[i].x+42,TILES[i].y+44,42,tiles[i].isOn()?on:quiet,TILES[i]);
        }
        long worn=1L<<62|on;
        for (int i=0;i<OUTFIT;i++) if (parts[WORN][i].isOn()) worn|=1L<<24+i;
        if (keys[offset+1]!=worn) {
            keys[offset+1]=worn;
            var card=CARDS[PLAYER];
            var next=sets[offset+1]=new IconLayer.Icon[OUTFIT+2];
            next[OUTFIT]=icon(MenuIcon.STUDIO,card.x+44,card.y+45,33,ink,card);
            next[OUTFIT+1]=icon(MenuIcon.EXPAND,card.x+card.w-42,card.y+45,29,quiet,card);
            for (int i=0;i<OUTFIT;i++)
                next[i]=icon(Studio.ICONS[i],discX(i),DISC_Y,32,parts[WORN][i].isOn()?on:quiet,new Place(discX(i)-DISC,DISC_Y-DISC,2*DISC,2*DISC));
        }
        int weather=rain<.5?ticks>13000 && ticks<23000?3:0:thunder<.5?1:2;
        if (keys[offset+2]!=weather+1) {
            keys[offset+2]=weather+1;
            sets[offset+2]=new IconLayer.Icon[]{icon(MenuIcon.CLOCK,CARDS[SKY].x+50,CARDS[SKY].y+60,43,0xffffff,CARDS[SKY]),icon(weather==0?MenuIcon.SUN:weather==1?MenuIcon.RAIN:weather==2?MenuIcon.WEATHER:MenuIcon.NEBULA,
                    CARDS[SKY].x+CARDS[SKY].w-46,CARDS[SKY].y+46,36,0xffffff,CARDS[SKY])};
        }
        if (keys[offset+4]!=state(on)) {
            keys[offset+4]=state(on);
            sets[offset+4]=new IconLayer.Icon[]{icon(MenuIcon.GRAPHICS_CARD,CARDS[SPEED].x+50,CARDS[SPEED].y+61,46,on,CARDS[SPEED])};
        }
        if (sets[offset+3]==null) {
            var next=sets[offset+3]=new IconLayer.Icon[PAGES.length+1];
            next[PAGES.length]=icon(MenuIcon.SPARKLES,CARDS[PARTS].x+44,CARDS[PARTS].y+45,33,ink,heading(PARTS));
            for (int i=0;i<PAGES.length;i++) next[i]=icon(PAGE_ICONS[i],ROWS[i].x+30,ROWS[i].y+26,30,quiet,ROWS[i]);
        }

        enter(QUICK,ms,0);
        add(stage,0,offset,CARDS[QUICK].x,CARDS[QUICK].y,CARDS[QUICK].w,76);
        for (int i=0;i<TILES.length;i++) {
            enterTile(i,ms);
            add(stage,0,offset,TILES[i].x,TILES[i].y,TILES[i].w,TILES[i].h);
        }
        enter(PLAYER,ms,cardHover[PLAYER]);
        add(stage,1,offset,CARDS[PLAYER].x,CARDS[PLAYER].y,CARDS[PLAYER].w,90);
        double cardX=shiftX,cardY=shiftY,cardZoom=zoom,cardAlpha=opacity/whole;
        for (int i=0;i<OUTFIT;i++) {
            double come=discCome(i,ms),size=discSize(i,come);
            at(cardX+cardZoom*discX(i)*(1-size),cardY+cardZoom*DISC_Y*(1-size)+14*(1-come),cardZoom*size,cardAlpha*come);
            add(stage,1,offset,discX(i)-40,DISC_Y-40,80,80);
        }
        enter(SKY,ms,cardHover[SKY]);
        add(stage,2,offset,CARDS[SKY].x,CARDS[SKY].y,CARDS[SKY].w,CARDS[SKY].h);
        enter(SPEED,ms,0);
        add(stage,4,offset,CARDS[SPEED].x,CARDS[SPEED].y,CARDS[SPEED].w,140);
        enter(PARTS,ms,0);
        add(stage,3,offset,CARDS[PARTS].x,CARDS[PARTS].y,CARDS[PARTS].w,76);
        cardX=shiftX;
        cardY=shiftY;
        cardZoom=zoom;
        cardAlpha=opacity/whole;
        for (int i=0;i<ROWS.length;i++) {
            double come=rowCome(i,ms);
            at(cardX+22*(1-come),cardY,cardZoom,cardAlpha*come);
            add(stage,3,offset,ROWS[i].x,ROWS[i].y,ROWS[i].w,ROWS[i].h);
        }
    }
    private void add(IconStage stage,int set,int offset,int x,int y,int w,int h) {
        stage.add(clocks[set],sets[offset+set],x,y,w,h,shiftX+x*zoom,shiftY+y*zoom,zoom,opacity);
    }
}
