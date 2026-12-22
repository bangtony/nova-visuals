package nova.visuals;

import java.awt.*;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

/** Sleek customizable status pill HUD with accent micro-icons (logo | player | fps | ping | time | coords | bps). */
public final class WatermarkHud {
    static final int H=44, MAX_W=760;
    static final double DEFAULT_X=.5, DEFAULT_Y=.045;
    static final String[] CHIPS={"Logo","Title","Ping","FPS","Player","Coords","Time","BPS"};
    static final String[] SLIDER_LABELS={"Widget size","Background","Icon glow"};
    static final int[] SLIDER_MIN={HudSettings.MIN,0,0};
    static final int[] SLIDER_MAX={HudSettings.MAX,100,150};

    static final int DIALOG_H=564, CHIP_Y0=148, CHIP_Y1=216, EDIT_Y=506;
    static final int CHIP=7000, TRACK=7010, LESS=7020, MORE=7030;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,true,false,false,false,false};
    static volatile int size=100, opacity=84, glow=100;
    static volatile double x=DEFAULT_X, y=DEFAULT_Y;

    private static PaintedTexture texture;
    private static int cachedW=296;
    // The game itself changes these values at most once per tick.
    private static final long TICK=50_000_000L;
    private static long collected;
    /** Everything that affects the pixels. */
    private record Look(boolean logo,List<Segment> segments,boolean light,int accent,int opacity,int glow) {}

    private record Segment(int kind,String value,String unit) {}
    // kind: 0=title, 1=player, 2=fps, 3=ping, 4=time, 5=coords, 6=bps

    private WatermarkHud() {}

    static int chipX(int i) { return 119+174*(i%4); }
    static int chipY(int i) { return i<4?CHIP_Y0:CHIP_Y1; }
    static int chipHalf(int i) { return 82; }
    static int rowY(int i) { return 300+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+3; }

    static int sliderValue(int i) {
        return switch(i) {
            case 0 -> size;
            case 1 -> opacity;
            default -> glow;
        };
    }

    static boolean setSlider(int i,int next) {
        next=Math.clamp(next,SLIDER_MIN[i],SLIDER_MAX[i]);
        int prev=sliderValue(i);
        if (prev==next) return false;
        if (i==0) size=next;
        else if (i==1) opacity=next;
        else glow=next;
        return true;
    }

    static int hit(double px,double py) {
        for (int i=0;i<CHIPS.length;i++) {
            if (Math.abs(py-chipY(i))<=28 && Math.abs(px-chipX(i))<=chipHalf(i)) return CHIP+i;
        }
        for (int i=0;i<3;i++) {
            if (Math.abs(py-rowY(i))>27) continue;
            if (Math.abs(px-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(px-AuroraPanel.PLUS)<=20) return MORE+i;
            if (px>=AuroraPanel.START-18 && px<=AuroraPanel.END+18) return TRACK+i;
        }
        if (Math.abs(py-EDIT_Y)<=32 && px>=TrackerDialog.EDIT_X && px<=TrackerDialog.EDIT_X+TrackerDialog.EDIT_W)
            return Menu.EDIT_LAYOUT;
        return -1;
    }

    static boolean drag(int id,double px) {
        int i=id-TRACK;
        if (i<0 || i>=3) return false;
        double t=Math.clamp((px-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setSlider(i,SLIDER_MIN[i]+(int)Math.round(t*(SLIDER_MAX[i]-SLIDER_MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=3) return false;
        return setSlider(i,sliderValue(i)+delta*5);
    }

    static boolean toggleChip(int i) {
        if (i<0 || i>=CHIPS.length) return false;
        chips[i]=!chips[i];
        return true;
    }

    static void reset() {
        chips[0]=true; chips[1]=true; chips[2]=true; chips[3]=true;
        chips[4]=false; chips[5]=false; chips[6]=false; chips[7]=false;
        size=100; opacity=84; glow=100;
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
        opacity=readInt(p,"watermark.opacity",84,0,100);
        glow=readInt(p,"watermark.glow",100,0,150);
        try { position(Double.parseDouble(p.getProperty("watermark.x",Double.toString(DEFAULT_X))),
                       Double.parseDouble(p.getProperty("watermark.y",Double.toString(DEFAULT_Y)))); }
        catch (NumberFormatException e) { position(DEFAULT_X,DEFAULT_Y); }
    }

    static void save(Properties p) {
        p.setProperty("watermark",Boolean.toString(enabled));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("watermark.chip"+i,Boolean.toString(chips[i]));
        p.setProperty("watermark.size",Integer.toString(size));
        p.setProperty("watermark.opacity",Integer.toString(opacity));
        p.setProperty("watermark.glow",Integer.toString(glow));
        p.setProperty("watermark.x",Double.toString(x));
        p.setProperty("watermark.y",Double.toString(y));
    }

    static int panelWidth() { return cachedW; }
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
        if (!enabled) {
            if (texture!=null) resetRender();
            return;
        }
        var screen=Minecraft.getInstance().gui.screen();
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        draw(g);
    }

    static void draw(GuiGraphicsExtractor g) {
        if (texture==null) {
            texture=new PaintedTexture("watermark",MAX_W,H);
            collected=0;
        }
        long now=System.nanoTime();
        if (collected==0 || now-collected>=TICK) {
            collected=now;
            var style=HudSettings.style();
            var look=new Look(chips[0],List.copyOf(collectSegments()),style.light(),style.visibleAccent(),opacity,glow);
            texture.request(look,paper->paint(paper,look));
        }
        if (!texture.ready()) return;
        cachedW=texture.result();
        if (cachedW==0) return;

        int gw=g.guiWidth(), gh=g.guiHeight();
        float s=scale(gw,gh);
        float cx=centerX(gw,gh), cy=centerY(gw,gh);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cx-cachedW*.5f*s,cy-H*.5f*s).scale(s,s);
        texture.draw(g,cachedW,H,255);
        pose.popMatrix();
    }

    private static ArrayList<Segment> collectSegments() {
        var mc=Minecraft.getInstance();
        var list=new ArrayList<Segment>(7);
        if (chips[1]) list.add(new Segment(0,"Nova Visuals",""));
        if (chips[4]) list.add(new Segment(1,mc.player!=null?mc.player.getName().getString():"Player",""));
        if (chips[3]) list.add(new Segment(2,Integer.toString(mc.getFps())," fps"));
        if (chips[2]) {
            int ping=0;
            if (mc.player!=null && mc.getConnection()!=null) {
                var info=mc.getConnection().getPlayerInfo(mc.player.getUUID());
                if (info!=null) ping=info.getLatency();
            }
            list.add(new Segment(3,Integer.toString(ping)," ms"));
        }
        if (chips[6]) {
            var now=LocalTime.now();
            list.add(new Segment(4,String.format("%02d:%02d",now.getHour(),now.getMinute()),""));
        }
        if (chips[5]) {
            String coords=mc.player!=null
                    ?(int)Math.floor(mc.player.getX())+", "+(int)Math.floor(mc.player.getY())+", "+(int)Math.floor(mc.player.getZ())
                    :"0, 64, 0";
            list.add(new Segment(5,coords,""));
        }
        if (chips[7]) {
            double bps=0;
            if (mc.player!=null) {
                double dx=mc.player.getX()-mc.player.xo;
                double dz=mc.player.getZ()-mc.player.zo;
                bps=Math.hypot(dx,dz)*20.0;
            }
            list.add(new Segment(6,String.format(Locale.ROOT,"%.2f",bps)," bps"));
        }
        return list;
    }

    public static void resetRender() {
        if (texture!=null) texture.release();
        texture=null;
    }

    private static void drawMicroIcon(Graphics2D g,int kind,float cx,float cy,int accent) {
        Graphics2D ic=(Graphics2D)g.create();
        try {
            ic.translate(cx,cy);
            ic.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            ic.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            ic.setColor(new Color(accent));
            ic.setStroke(new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch (kind) {
                case 1 -> { // Player: user in circle
                    ic.drawOval(-6,-6,12,12);
                    ic.fillOval(-2,-3,4,4);
                    ic.drawArc(-4,1,8,5,0,180);
                }
                case 2 -> { // FPS: monitor icon
                    ic.fillRoundRect(-6,-5,12,8,3,3);
                    ic.drawLine(-3,5,3,5);
                    ic.drawLine(0,3,0,5);
                }
                case 3 -> { // Ping: 4 ascending signal bars
                    int[] h={3,5,8,11};
                    for (int b=0;b<4;b++) ic.fillRoundRect(-6+b*4,5-h[b],2,h[b],1,1);
                }
                case 4 -> { // Time: stopwatch
                    ic.fillOval(-5,-4,10,10);
                    ic.drawLine(-2,-6,2,-6);
                    ic.drawLine(0,-6,0,-4);
                    ic.setColor(new Color(0x13151e));
                    ic.drawLine(0,1,0,-2);
                    ic.drawLine(0,1,2,2);
                }
                case 5 -> { // Coords: crosshair / target icon
                    ic.drawOval(-5,-5,10,10);
                    ic.fillOval(-2,-2,4,4);
                    ic.drawLine(-7,0,-4,0);
                    ic.drawLine(4,0,7,0);
                    ic.drawLine(0,-7,0,-4);
                    ic.drawLine(0,4,0,7);
                }
                case 6 -> { // BPS: speedometer circle
                    ic.drawOval(-6,-6,12,12);
                    ic.drawLine(0,0,3,-3);
                    ic.fillOval(-1,-1,3,3);
                }
                default -> {}
            }
        } finally { ic.dispose(); }
    }

    /** Artwork thread. Returns the width of the pill. */
    private static int paint(Graphics2D g,Look look) {
        boolean logo=look.logo,light=look.light;
        var segments=look.segments;
        int accent=look.accent,bgOpacity=look.opacity,glowPct=look.glow;
        if (!logo && segments.isEmpty()) return 0;
        Font valFont=Menu.SEMIBOLD.deriveFont(14.5f);
        Font unitFont=Menu.REGULAR.deriveFont(13.5f);
        FontMetrics fmVal=g.getFontMetrics(valFont);
        FontMetrics fmUnit=g.getFontMetrics(unitFont);
        int divW=20;
        int iconSlot=18;

        int contentW=0;
        if (logo) contentW+=26;
        for (int i=0;i<segments.size();i++) {
            var seg=segments.get(i);
            if (logo || i>0) contentW+=divW;
            if (seg.kind>0) contentW+=iconSlot;
            contentW+=fmVal.stringWidth(seg.value);
            if (!seg.unit.isEmpty()) contentW+=fmUnit.stringWidth(seg.unit);
        }
        int padX=16;
        int pillW=Math.clamp(contentW+padX*2,60,MAX_W);

        int bgAlpha=Math.round(bgOpacity*2.55f);
        int bgRgb=light?0xf5f6fb:0x14151c;
        if (bgAlpha>0) {
            g.setColor(new Color((bgAlpha<<24)|bgRgb,true));
            g.fillRoundRect(1,1,pillW-2,H-2,16,16);
            int borderAlpha=Math.min(255,bgAlpha/3+32);
            g.setColor(new Color((borderAlpha<<24)|(light?0xcbd0e0:0x36394a),true));
            g.setStroke(new BasicStroke(1.2f));
            g.drawRoundRect(1,1,pillW-2,H-2,16,16);
        }

        int divColor=light?0x669aa0b8:0x55757a94;
        int valInk=light?0x1c1e2c:0xf2f4fa;
        int unitInk=light?0x6a6f85:0x8e93a8;
        int baseValY=Math.round((H+fmVal.getAscent()-fmVal.getDescent())*.5f);
        int baseUnitY=Math.round((H+fmUnit.getAscent()-fmUnit.getDescent())*.5f);

        float cursor=padX;
        if (logo) {
            float cx=cursor+13f, cy=H*.5f;
            if (glowPct>0) {
                int ga=Math.clamp(Math.round(glowPct*.85f),0,150);
                g.setPaint(new RadialGradientPaint(cx,cy,20f,new float[]{0f,1f},
                        new Color[]{new Color((ga<<24)|accent,true),new Color(accent,true)}));
                g.fillOval((int)(cx-20),(int)(cy-20),40,40);
            }
            NovaMark.draw(g,cx,cy,24,light);
            cursor+=26;
        }

        for (int i=0;i<segments.size();i++) {
            var seg=segments.get(i);
            if (logo || i>0) {
                float dx=cursor+divW*.5f;
                g.setColor(new Color(divColor,true));
                g.setStroke(new BasicStroke(1.2f));
                g.drawLine(Math.round(dx),13,Math.round(dx),H-13);
                cursor+=divW;
            }
            if (seg.kind>0) {
                drawMicroIcon(g,seg.kind,cursor+7f,H*.5f,accent);
                cursor+=iconSlot;
            }
            g.setFont(valFont);
            g.setColor(new Color(valInk));
            g.drawString(seg.value,cursor,baseValY);
            cursor+=fmVal.stringWidth(seg.value);
            if (!seg.unit.isEmpty()) {
                g.setFont(unitFont);
                g.setColor(new Color(unitInk));
                g.drawString(seg.unit,cursor,baseUnitY);
                cursor+=fmUnit.stringWidth(seg.unit);
            }
        }
        return pillW;
    }
}
