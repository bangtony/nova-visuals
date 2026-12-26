package nova.visuals;

import java.awt.Font;
import java.awt.Graphics2D;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ChatScreen;
import org.joml.Matrix3x2f;

/** Status bar on the shared HUD glass: mark, brand, the connection, FPS, player, coordinates, speed and times. */
public final class WatermarkHud {
    // The height and the corners are shared with tracker_glass.fsh.
    static final int H=44, MAX_W=1020;
    static final double DEFAULT_X=.5, DEFAULT_Y=.045;
    static final String[] CHIPS={"Logo","Title","Ping","FPS","Player","Coords","Time","Speed","Jitter","Loss","Players","Session"};
    static final MenuIcon[] ICONS={MenuIcon.LOGO,MenuIcon.TITLE,MenuIcon.PING,MenuIcon.GAUGE,
            MenuIcon.PERSON,MenuIcon.PIN,MenuIcon.CLOCK,MenuIcon.SPEED,MenuIcon.JITTER,MenuIcon.LOSS,MenuIcon.PLAYERS,MenuIcon.SESSION};
    /** Everything about the connection stands together on the bar. */
    private static final int[] ORDER={1,2,8,9,3,10,4,5,7,6,11};

    static final int STAGE_H=130, TILE_Y=304, SIZE_Y=512+Menu.OPTION_H+Menu.OPTION_GAP, DIALOG_H=694+Menu.OPTION_H+Menu.OPTION_GAP;
    static final int CHIP=7000;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,true,false,false,false,false,false,false,false,false};
    static volatile int size=100;
    static volatile double x=DEFAULT_X, y=DEFAULT_Y;

    // One holds the glyphs of the bar, the other one the shapes of the logo and the name. TitleMark brings those to life.
    private static PaintedTexture texture,title;
    private static int width=296;
    // The game itself changes these values at most once per tick.
    private static final long TICK=50_000_000L;
    private static long collected,advanced;
    private static String player="";

    private WatermarkHud() {}

    static int tileX(int i) { return Menu.optionX(i%4,4); }
    static int tileY(int i) { return TILE_Y+i/4*(Menu.OPTION_H+Menu.OPTION_GAP); }

    static int hit(double px,double py) {
        for (int row=0;row<CHIPS.length;row+=4) {
            int i=Menu.optionAt(px,py,tileY(row),4);
            if (i>=0) return CHIP+row+i;
        }
        return -1;
    }
    /** Whether something on the bar needs the measurements of the connection. */
    static boolean network() { return chips[2] || chips[8] || chips[9]; }

    static boolean toggleChip(int i) {
        if (i<0 || i>=CHIPS.length) return false;
        chips[i]=!chips[i];
        return true;
    }

    static void reset() {
        for (int i=0;i<chips.length;i++) chips[i]=i<4;
        size=100;
        x=DEFAULT_X; y=DEFAULT_Y;
        HudLinks.free(HudPiece.WATERMARK.id);
    }

    static void size(int value) { size=Math.clamp(value,HudSettings.MIN,HudSettings.MAX); }
    static void position(double cx,double cy) {
        if (Double.isFinite(cx) && Double.isFinite(cy)) {
            x=Math.clamp(cx,0,1);
            y=Math.clamp(cy,0,1);
        }
    }

    private static int readInt(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("watermark","false"));
        for (int i=0;i<CHIPS.length;i++) {
            // Before 0.5.0 the ping showed all three numbers.
            boolean first=i<4 || (i==8 || i==9) && Boolean.parseBoolean(p.getProperty("watermark.chip2","false"));
            chips[i]=Boolean.parseBoolean(p.getProperty("watermark.chip"+i,Boolean.toString(first)));
        }
        size=readInt(p,"watermark.size",100,HudSettings.MIN,HudSettings.MAX);
        try { position(Double.parseDouble(p.getProperty("watermark.x",Double.toString(DEFAULT_X))),
                       Double.parseDouble(p.getProperty("watermark.y",Double.toString(DEFAULT_Y)))); }
        catch (NumberFormatException e) { position(DEFAULT_X,DEFAULT_Y); }
    }

    static void save(Properties p) {
        p.setProperty("watermark",Boolean.toString(enabled));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("watermark.chip"+i,Boolean.toString(chips[i]));
        p.setProperty("watermark.size",Integer.toString(size));
        p.setProperty("watermark.x",Double.toString(x));
        p.setProperty("watermark.y",Double.toString(y));
    }

    static int panelWidth() { return width; }
    static float scale(int w,int h) { return EnemyHud.unit(w,h)*size/100f; }
    static float centerX(int w,int h) {
        float pad=(panelWidth()*.5f+HudLinks.margin(HudPiece.WATERMARK,12))*scale(w,h);
        return (float)Math.clamp(x*w,pad,Math.max(pad,w-pad));
    }
    static float centerY(int w,int h) {
        float pad=(H*.5f+HudLinks.margin(HudPiece.WATERMARK,10))*scale(w,h);
        return (float)Math.clamp(y*h,pad,Math.max(pad,h-pad));
    }

    public static void render(GuiGraphicsExtractor g) {
        var screen=Minecraft.getInstance().gui.screen();
        if (!enabled) {
            // The settings show it also while it is off.
            if (texture!=null && !(screen instanceof NovaScreen)) resetRender();
            return;
        }
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        draw(g);
    }

    /** False while there is nothing to show. */
    private static boolean prepare() {
        if (texture==null) {
            texture=new PaintedTexture("watermark",SHEET_W,H);
            title=new PaintedTexture("watermark_title",TitleMark.SMALL_W,TitleMark.SMALL_H);
            title.request(NAME,paper->TitleMark.paintSmall(paper,HudPaint.font(Menu.SEMIBOLD,NAME_SIZE,NAME),NAME));
            collected=0;
        }
        long now=System.nanoTime();
        var style=HudSettings.style();
        if (collected==0 || now-collected>=TICK) {
            collected=now;
            collect();
            if (wanted==null || wanted.light!=style.light() || !wanted.player.equals(player)) wanted=new Sheet(style.light(),player);
            var sheet=wanted;
            texture.request(sheet,sheet::paint);
        }
        var sheet=(Sheet)texture.shown();
        if (sheet==null || !title.ready()) return false;
        double seconds=(now-advanced)*1e-9;
        advanced=now;
        boolean moved=false;
        // After a pause there is nothing to count from.
        for (var count:COUNTS) moved|=count.advance(sheet,Math.min(seconds,.05),seconds>.5);
        int on=0;
        for (int i=0;i<chips.length;i++) if (chips[i]) on|=1<<i;
        if (moved || sheet!=composed || on!=parts || accent!=style.visibleAccent()) {
            composed=sheet;
            parts=on;
            accent=style.visibleAccent();
            compose(sheet);
        }
        return content>0;
    }

    static void draw(GuiGraphicsExtractor g) {
        if (!prepare()) return;
        int gw=g.guiWidth(), gh=g.guiHeight();
        card(g,centerX(gw,gh),centerY(gw,gh),scale(gw,gh),1);
    }

    /** The same bar inside its settings. It follows the size, as far as the stage has room for it. */
    static void preview(GuiGraphicsExtractor g,double opacity) {
        if (prepare()) card(g,TrackerDialog.W*.5f,Menu.STAGE_Y+STAGE_H*.5f,
                Math.min(1.2f*size/100f,Math.min(660f/width,(STAGE_H-24f)/H)),opacity);
    }

    private static void card(GuiGraphicsExtractor g,float cx,float cy,float s,double opacity) {
        if (opacity<=0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cx-width*.5f*s,cy-H*.5f*s).scale(s,s);
        g.nextStratum();
        TrackerGlass.card(pose,TrackerGlass.Card.BAR,width,opacity);
        g.nextStratum();
        // A long name with every part switched on still fits.
        float fit=Math.min(1,(width-2*PAD)/content);
        pose.translate((width-content*fit)*.5f,H*.5f).scale(fit,fit);
        var matrix=new Matrix3x2f(pose);
        var bounds=new ScreenRectangle(-PAD,-H/2,(int)Math.ceil(content)+2*PAD,H).transformMaxBounds(matrix);
        Quads.draw(glyphs,texture.setup(),matrix,-PAD,-H/2,(int)Math.ceil(content)+2*PAD,H,opacity);
        if (icons.length>0) {
            // They never stop, each one at its own moment of the round.
            var state=new float[2*icons.length];
            double time=System.nanoTime()*1e-9;
            for (int i=0;i<icons.length;i++) {
                double round=time/IconMotion.seconds(icons[i].symbol())+i*.29;
                state[2*i]=(float)Math.min(round-Math.floor(round),.99999);
            }
            Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new IconLayer.Layer(new IconLayer.Run[]{new IconLayer.Run(icons,state,-PAD,-H/2,MAX_W+PAD,H/2,-PAD,-H/2f,1,(float)opacity,null)},
                    matrix,bounds,0,0,IconLayer.setup()));
        }
        if (chips[0] || chips[1]) TitleMark.drawSmall(pose,title.setup(),HudSettings.style(),opacity,chips[0],chips[1],title.result());
        pose.popMatrix();
    }

    private static void collect() {
        var mc=Minecraft.getInstance();
        var self=mc.player;
        if (network()) {
            var connection=mc.getConnection();
            var info=self==null || connection==null?null:connection.getPlayerInfo(self.getUUID());
            var s=WatermarkPing.stats(connection,net.minecraft.util.Util.getMillis(),info==null?0:info.getLatency());
            PING.show(s.rtt());
            JITTER.show(s.jitter());
            LOSS.show(s.loss());
        } else {
            PING.hide();
            JITTER.hide();
            LOSS.hide();
        }
        if (chips[10]) {
            var connection=mc.getConnection();
            PLAYERS.show(connection==null?1:connection.getListedOnlinePlayers().size());
        } else PLAYERS.hide();
        if (chips[11]) SESSION.show((int)(java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime()/60_000));
        else SESSION.hide();
        if (chips[3]) FPS.show(mc.getFps());
        else FPS.hide();
        if (chips[4]) player=Panels.NAME_PROTECT.mask(NameProtect.HUD,self!=null?self.getName().getString():mc.getUser().getName());
        if (chips[5]) {
            EAST.show(self==null?0:(int)Math.floor(self.getX()));
            UP.show(self==null?64:(int)Math.floor(self.getY()));
            SOUTH.show(self==null?0:(int)Math.floor(self.getZ()));
        } else {
            EAST.hide();
            UP.hide();
            SOUTH.hide();
        }
        if (chips[6]) {
            var now=LocalTime.now();
            TIME.show(now.getHour()*60+now.getMinute());
        } else TIME.hide();
        if (chips[7]) SPEED.show(self==null?0:(int)Math.round(Math.hypot(self.getX()-self.xo,self.getZ()-self.zo)*200));
        else SPEED.hide();
    }

    public static void resetRender() {
        WatermarkPing.reset();
        PING.hide();
        JITTER.hide();
        LOSS.hide();
        if (texture!=null) {
            texture.release();
            title.release();
        }
        texture=title=null;
        wanted=composed=null;
    }

    static final int LOGO_GAP=12;
    private static final int PAD=17,GAP=14,UNIT_GAP=5;
    private static final float NAME_SIZE=18.5f,ICON=20.5f,ICON_GAP=7;
    private static final String NAME="Nova Visuals";

    // The picture: every glyph once, side by side.
    private static final int SHEET_W=640,REACH=15;
    private static final String SIGNS="0123456789.:-,";
    private static final int COMMA=13,MS=14,FRAMES=15,BLOCKS=16,PM=17,PCT=18,SLASH=19,PLAYER=20,ONLINE=21,CELLS=22;
    private static Sheet wanted,composed;

    /** The glyphs for one theme and one player. The artwork thread fills it in before the picture appears. */
    private static final class Sheet {
        private final boolean light;
        private final String player;
        private final float[] left=new float[CELLS],room=new float[CELLS];
        private float name,end=2;

        Sheet(boolean light,String player) {
            this.light=light;
            this.player=player;
        }
        int paint(Graphics2D g) {
            // The icons need their geometry on the first frame with this picture.
            IconLayer.geometry();
            end=2;
            var font=Menu.SEMIBOLD.deriveFont(17f);
            int ink=HudPaint.ink(light),dim=HudPaint.dim(light);
            for (int i=0;i<SIGNS.length();i++) cell(g,i,font,i==COMMA?", ":SIGNS.substring(i,i+1),ink,0);
            var small=Menu.MEDIUM.deriveFont(14.5f);
            cell(g,MS,small,"ms",dim,.6);
            cell(g,FRAMES,small,"FPS",dim,.6);
            cell(g,BLOCKS,small,"b/s",dim,.6);
            cell(g,PM,small,"±",dim,.6);
            cell(g,PCT,small,"%",dim,.6);
            cell(g,ONLINE,small,"online",dim,.6);
            HudPaint.slash(g,light,end+4,H*.5,11);
            put(SLASH,8);
            if (!player.isEmpty()) cell(g,PLAYER,HudPaint.font(Menu.SEMIBOLD,17,player),player,ink,0);
            name=HudPaint.width(g,HudPaint.font(Menu.SEMIBOLD,NAME_SIZE,NAME),NAME);
            return 1;
        }
        private void cell(Graphics2D g,int i,Font font,String text,int rgb,double lower) {
            put(i,HudPaint.text(g,font,text,rgb,end,H*.5+lower));
        }
        private void put(int i,float wide) {
            left[i]=end;
            room[i]=wide;
            end=(float)Math.ceil(end+wide)+4;
        }
    }

    /**
     * A number that counts to its new value and swells a little meanwhile, like the readouts of the menu in FrameStats. It
     * always finishes one count before the next one, so a value that keeps changing does not tremble.
     */
    private static final class Count {
        private static final double SECONDS=.26;
        private static final int PLAIN=0,TENTHS=1,CLOCK=2,DAY=24*60;
        private final int kind;
        private int from,to,latest,shown;
        private double progress=1,swell,room;
        private boolean known,wanted;
        private String text="";

        Count(int kind) { this.kind=kind; }
        void show(int value) {
            latest=value;
            wanted=true;
        }
        void hide() { known=wanted=false; }

        /** True when it looks different now. */
        boolean advance(Sheet sheet,double dt,boolean jump) {
            if (!wanted) return false;
            if (jump || !known) {
                known=true;
                from=to=latest;
                progress=1;
                swell=0;
                write(latest);
                room=measure(sheet);
                return true;
            }
            if (progress>=1) {
                from=to;
                if (latest!=to) {
                    // Midnight is one minute after 23:59, not a day before it.
                    if (kind==CLOCK && latest<to) from=latest-1;
                    to=latest;
                    progress=0;
                }
            }
            boolean moved=progress<1;
            progress=Math.min(1,progress+dt/SECONDS);
            int next=(int)Math.round(from+(to-from)*(progress*progress*(3-2*progress))),way=Integer.compare(to,from);
            if (next!=shown) write(next);
            boolean grow=progress<.5 || progress<1 && Integer.compare(latest,to)==way;
            double before=swell,wide=room,target=measure(sheet);
            swell+=((grow?way:0)-swell)*(1-Math.exp(-dt*16));
            if (!grow && Math.abs(swell)<.01) swell=0;
            room+=(target-room)*(1-Math.exp(-dt*22));
            if (Math.abs(target-room)<.05) room=target;
            return moved || swell!=before || room!=wide;
        }
        private void write(int value) {
            shown=value;
            text=switch(kind) {
                case TENTHS -> value/10+"."+value%10;
                case CLOCK -> {
                    int minutes=Math.floorMod(value,DAY);
                    yield ""+minutes/600+minutes/60%10+":"+minutes%60/10+minutes%60%10;
                }
                default -> Integer.toString(value);
            };
        }
        private double measure(Sheet sheet) {
            double sum=0;
            for (int i=0;i<text.length();i++) sum+=sheet.room[SIGNS.indexOf(text.charAt(i))];
            return sum;
        }
        /** Returns where the next part begins. */
        float draw(Sheet sheet,float at) {
            float zoom=(float)(1+.07*swell),x=0;
            for (int i=0;i<text.length();i++) {
                int sign=SIGNS.indexOf(text.charAt(i));
                float wide=sheet.room[sign];
                // A new digit appears together with the room for it.
                glyph(sheet,sign,at+x,zoom,(float)Math.clamp((room-x)/wide,0,1));
                x+=wide;
            }
            return at+(float)room;
        }
    }
    private static final Count PING=new Count(Count.PLAIN),JITTER=new Count(Count.PLAIN),LOSS=new Count(Count.PLAIN),
            FPS=new Count(Count.PLAIN),EAST=new Count(Count.PLAIN),UP=new Count(Count.PLAIN),
            SOUTH=new Count(Count.PLAIN),TIME=new Count(Count.CLOCK),SPEED=new Count(Count.TENTHS),
            PLAYERS=new Count(Count.PLAIN),SESSION=new Count(Count.CLOCK);
    private static final Count[] COUNTS={PING,JITTER,LOSS,FPS,EAST,UP,SOUTH,TIME,SPEED,PLAYERS,SESSION};

    // The line, put together anew only when something in it has changed. It begins at 0 and stands around 0.
    private static final Quads pen=new Quads();
    private static int parts=-1,accent;
    private static float content;
    private static Quads.Shape glyphs=Quads.NONE;
    private static IconLayer.Icon[] icons=IconLayer.NONE;

    private static void compose(Sheet sheet) {
        pen.clear();
        var found=new ArrayList<IconLayer.Icon>(6);
        float at=chips[0]?TitleMark.SMALL_LOGO:0;
        boolean first=true;
        for (int i:ORDER) {
            if (!chips[i]) continue;
            if (!first) {
                glyph(sheet,SLASH,at+GAP-sheet.room[SLASH]*.5f,1,1);
                at+=2*GAP;
            } else if (chips[0]) at+=LOGO_GAP;
            first=false;
            if (i>1) {
                found.add(new IconLayer.Icon(ICONS[i],at+ICON*.5f,0,ICON/24,ICON/24,accent&0xffffff,1,null,0,0,0,0));
                at+=ICON+ICON_GAP;
            }
            at=switch(i) {
                case 1 -> at+sheet.name;
                case 2 -> unit(sheet,MS,PING.draw(sheet,at));
                case 8 -> unit(sheet,MS,JITTER.draw(sheet,glyph(sheet,PM,at,1,1)+1));
                case 9 -> glyph(sheet,PCT,LOSS.draw(sheet,at)+1,1,1);
                case 10 -> unit(sheet,ONLINE,PLAYERS.draw(sheet,at));
                case 11 -> SESSION.draw(sheet,at);
                case 3 -> unit(sheet,FRAMES,FPS.draw(sheet,at));
                case 4 -> glyph(sheet,PLAYER,at,1,1);
                case 5 -> {
                    at=glyph(sheet,COMMA,EAST.draw(sheet,at),1,1);
                    at=glyph(sheet,COMMA,UP.draw(sheet,at),1,1);
                    yield SOUTH.draw(sheet,at);
                }
                case 6 -> TIME.draw(sheet,at);
                default -> unit(sheet,BLOCKS,SPEED.draw(sheet,at));
            };
        }
        content=at;
        width=TrackerGlass.Card.BAR.fit((int)Math.ceil(at)+2*PAD);
        glyphs=pen.shape();
        icons=found.toArray(IconLayer.Icon[]::new);
    }
    private static float unit(Sheet sheet,int cell,float at) { return glyph(sheet,cell,at+UNIT_GAP,1,1); }
    /** Zooms around its own middle. Returns where the next one begins. */
    private static float glyph(Sheet sheet,int cell,float at,float zoom,float opacity) {
        float wide=sheet.room[cell],half=wide*.5f+2,middle=at+wide*.5f;
        if (wide>0) pen.add(middle-half*zoom,-REACH*zoom,middle+half*zoom,REACH*zoom,(sheet.left[cell]-2)/SHEET_W,(H*.5f-REACH)/H,
                (sheet.left[cell]+wide+2)/SHEET_W,(H*.5f+REACH)/H,Quads.fade(0xffffff,opacity));
        return at+wide;
    }
}
