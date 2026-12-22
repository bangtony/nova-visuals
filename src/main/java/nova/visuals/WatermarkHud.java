package nova.visuals;

import java.awt.Graphics2D;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

/** Status bar on the shared HUD glass: mark, brand, ping, FPS, player, coordinates, time and speed. */
public final class WatermarkHud {
    // The height and the corners are shared with tracker_glass.fsh.
    static final int H=44, MAX_W=1020;
    static final double DEFAULT_X=.5, DEFAULT_Y=.045;
    static final String[] CHIPS={"Logo","Title","Ping","FPS","Player","Coords","Time","Speed"};
    static final MenuIcon[] ICONS={MenuIcon.LOGO,MenuIcon.TITLE,MenuIcon.PING,MenuIcon.GAUGE,
            MenuIcon.PERSON,MenuIcon.PIN,MenuIcon.CLOCK,MenuIcon.SPEED};

    static final int STAGE_H=130, TILE_Y=304, SIZE_Y=512, DIALOG_H=694;
    static final int CHIP=7000;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,true,false,false,false,false};
    static volatile int size=100;
    static volatile double x=DEFAULT_X, y=DEFAULT_Y;

    private static PaintedTexture texture;
    private static int width=296;
    // The game itself changes these values at most once per tick.
    private static final long TICK=50_000_000L;
    private static long collected;
    /** Everything that affects the pixels. */
    private record Look(boolean logo,List<Segment> segments,boolean light,int accent) {}
    private record Segment(MenuIcon icon,String value,String unit) {}

    private WatermarkHud() {}

    static int tileX(int i) { return Menu.optionX(i%4,4); }
    static int tileY(int i) { return TILE_Y+i/4*(Menu.OPTION_H+Menu.OPTION_GAP); }

    static int hit(double px,double py) {
        int i=Menu.optionAt(px,py,TILE_Y,4);
        if (i>=0) return CHIP+i;
        i=Menu.optionAt(px,py,tileY(4),4);
        return i>=0?CHIP+4+i:-1;
    }

    static boolean toggleChip(int i) {
        if (i<0 || i>=CHIPS.length) return false;
        chips[i]=!chips[i];
        return true;
    }

    static void reset() {
        chips[0]=true; chips[1]=true; chips[2]=true; chips[3]=true;
        chips[4]=false; chips[5]=false; chips[6]=false; chips[7]=false;
        size=100;
        x=DEFAULT_X; y=DEFAULT_Y;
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
        boolean[] def={true,true,true,true,false,false,false,false};
        for (int i=0;i<CHIPS.length;i++)
            chips[i]=Boolean.parseBoolean(p.getProperty("watermark.chip"+i,Boolean.toString(def[i])));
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
        float pad=(panelWidth()*.5f+12)*scale(w,h);
        return (float)Math.clamp(x*w,pad,Math.max(pad,w-pad));
    }
    static float centerY(int w,int h) {
        float pad=(H*.5f+10)*scale(w,h);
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
            texture=new PaintedTexture("watermark",MAX_W,H);
            collected=0;
        }
        long now=System.nanoTime();
        if (collected==0 || now-collected>=TICK) {
            collected=now;
            var style=HudSettings.style();
            var look=new Look(chips[0],List.copyOf(collectSegments()),style.light(),style.visibleAccent());
            texture.request(look,paper->paint(paper,look));
        }
        if (!texture.ready() || texture.result()==0) return false;
        width=texture.result();
        return true;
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
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cx-width*.5f*s,cy-H*.5f*s).scale(s,s);
        g.nextStratum();
        TrackerGlass.card(pose,TrackerGlass.Card.BAR,width,opacity);
        g.nextStratum();
        texture.draw(g,width,H,(int)Math.round(255*opacity));
        pose.popMatrix();
    }

    private static ArrayList<Segment> collectSegments() {
        var mc=Minecraft.getInstance();
        var list=new ArrayList<Segment>(7);
        if (chips[1]) list.add(new Segment(null,"Nova Visuals",""));
        if (chips[2]) {
            int ping=0;
            if (mc.player!=null && mc.getConnection()!=null) {
                var info=mc.getConnection().getPlayerInfo(mc.player.getUUID());
                if (info!=null) ping=info.getLatency();
            }
            list.add(new Segment(MenuIcon.PING,Integer.toString(ping),"ms"));
        }
        if (chips[3]) list.add(new Segment(MenuIcon.GAUGE,Integer.toString(mc.getFps()),"FPS"));
        if (chips[4]) list.add(new Segment(MenuIcon.PERSON,mc.player!=null?mc.player.getName().getString():mc.getUser().getName(),""));
        if (chips[5]) {
            String coords=mc.player!=null
                    ?(int)Math.floor(mc.player.getX())+", "+(int)Math.floor(mc.player.getY())+", "+(int)Math.floor(mc.player.getZ())
                    :"0, 64, 0";
            list.add(new Segment(MenuIcon.PIN,coords,""));
        }
        if (chips[6]) {
            var now=LocalTime.now();
            list.add(new Segment(MenuIcon.CLOCK,String.format("%02d:%02d",now.getHour(),now.getMinute()),""));
        }
        if (chips[7]) {
            double bps=0;
            if (mc.player!=null) {
                double dx=mc.player.getX()-mc.player.xo;
                double dz=mc.player.getZ()-mc.player.zo;
                bps=Math.hypot(dx,dz)*20.0;
            }
            list.add(new Segment(MenuIcon.SPEED,String.format(Locale.ROOT,"%.1f",bps),"b/s"));
        }
        return list;
    }

    public static void resetRender() {
        if (texture!=null) texture.release();
        texture=null;
    }

    private static final int PAD=17,GAP=14,LOGO_W=34,LOGO_GAP=12,ICON_W=24,UNIT_GAP=5;

    /** Artwork thread. Returns the width of the glass, zero when there is nothing on it. */
    private static int paint(Graphics2D g,Look look) {
        var segments=look.segments;
        boolean light=look.light;
        if (!look.logo && segments.isEmpty()) return 0;
        float content=layout(g,look,false);
        int full=TrackerGlass.Card.BAR.fit((int)Math.ceil(content)+2*PAD);
        // A long name with every part switched on still fits.
        double fit=Math.min(1,(full-2*PAD)/(double)content);
        g.translate(full*.5,H*.5);
        g.scale(fit,fit);
        g.translate(-content*.5,0);
        layout(g,look,true);
        return full;
    }
    private static float layout(Graphics2D g,Look look,boolean paint) {
        boolean light=look.light;
        float at=0;
        if (look.logo) {
            if (paint) NovaMark.draw(g,LOGO_W*.5,0,LOGO_W,light);
            at+=LOGO_W+(look.segments.isEmpty()?0:LOGO_GAP);
        }
        for (int i=0;i<look.segments.size();i++) {
            var part=look.segments.get(i);
            if (i>0) {
                if (paint) HudPaint.divider(g,light,at+GAP,0,18);
                at+=2*GAP;
            }
            if (part.icon!=null) {
                if (paint) part.icon.draw(g,at+8.5,0,17,look.accent);
                at+=ICON_W;
            }
            var font=HudPaint.font(Menu.SEMIBOLD,part.icon==null?18.5f:17f,part.value);
            at+=paint?HudPaint.text(g,font,part.value,HudPaint.ink(light),at,0):HudPaint.width(g,font,part.value);
            if (!part.unit.isEmpty()) {
                at+=UNIT_GAP;
                font=Menu.MEDIUM.deriveFont(14.5f);
                at+=paint?HudPaint.text(g,font,part.unit,HudPaint.dim(light),at,.6):HudPaint.width(g,font,part.unit);
            }
        }
        return at;
    }
}
