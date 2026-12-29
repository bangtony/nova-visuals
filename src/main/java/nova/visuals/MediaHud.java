package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import org.joml.Matrix3x2f;

/**
 * The music that plays on this computer. A small card slides in with it and leaves again. While the chat is open, the card
 * unfolds and has the real buttons and the real position of the player, see MediaFeed.
 */
final class MediaHud {
    static final double DEFAULT_X=.5,DEFAULT_Y=.045;
    static final String[] CHIPS={"Cover","Artist","Bars","Any video","Top notch","Online · LRCLIB","Compact","In world"};
    static final MenuIcon[] ICONS={MenuIcon.COVER,MenuIcon.PERSON,MenuIcon.BARS,MenuIcon.VIDEO,MenuIcon.PIN,MenuIcon.MUSIC,MenuIcon.CORNER,MenuIcon.WORLD};
    static final int COVER=0,ARTIST=1,BARS=2,ANY=3,NOTCH=4,ONLINE=5,COMPACT=6,WORLD=7;
    static final int STAGE_H=176,TILE_Y=350,NOTCH_Y=446,DELAY_Y=558,SIZE_Y=662,DIALOG_H=844,CHIP=7600;

    static final int DELAY=7670,EARLIER=7671,LATER=7672,LIMIT=100;
    // Signed 50 ms steps. Positive delays the text, never the audio or the seek bar.
    static int delay;
    static boolean setDelay(int steps) {
        int value=Math.clamp(steps,-LIMIT,LIMIT);
        if (value==delay) return false;
        delay=value;
        return true;
    }
    static double lyricTime(double seconds) { return seconds-delay/20.; }

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,false,true,false,false,false};
    static volatile int size=100;
    static volatile double x=DEFAULT_X,y=DEFAULT_Y;

    private MediaHud() {}

    // Settings.

    static int hit(double px,double py) {
        int i=Menu.optionAt(px,py,NOTCH_Y,CHIPS.length-NOTCH);
        if (i>=0) return CHIP+NOTCH+i;
        i=Menu.optionAt(px,py,TILE_Y,NOTCH);
        return i>=0?CHIP+i:-1;
    }
    static void toggle(int index) {
        chips[index]^=true;
        if (index==COMPACT && chips[COMPACT]) chips[NOTCH]=true;
        if (index==NOTCH && !chips[NOTCH]) chips[COMPACT]=false;
    }
    static void reset() {
        for (int i=0;i<chips.length;i++) chips[i]=i!=ANY && i!=ONLINE && i!=COMPACT && i!=WORLD;
        size=100;
        delay=0;
        home();
    }
    /** Back to the upper edge. */
    static void home() {
        x=DEFAULT_X;
        y=DEFAULT_Y;
        HudLinks.free(HudPiece.MEDIA.id);
    }
    static void size(int value) { size=Math.clamp(value,HudSettings.MIN,HudSettings.MAX); }
    private static void place(double cx,double cy) {
        if (!Double.isFinite(cx) || !Double.isFinite(cy)) return;
        x=Math.clamp(cx,0,1);
        y=Math.clamp(cy,0,1);
    }
    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("mediaPlayer","false"));
        for (int i=0;i<chips.length;i++) chips[i]=Boolean.parseBoolean(p.getProperty("mediaPlayer.chip"+i,Boolean.toString(i!=ANY && i!=ONLINE && i!=COMPACT && i!=WORLD)));
        if (!chips[NOTCH]) chips[COMPACT]=false;
        try { setDelay(Integer.parseInt(p.getProperty("mediaPlayer.lyricsDelayMs","0"))/50); }
        catch (NumberFormatException ignored) { delay=0; }
        try {
            size(Integer.parseInt(p.getProperty("mediaPlayer.size","100")));
            place(Double.parseDouble(p.getProperty("mediaPlayer.x",Double.toString(DEFAULT_X))),
                    Double.parseDouble(p.getProperty("mediaPlayer.y",Double.toString(DEFAULT_Y))));
        } catch(NumberFormatException e) {
            size=100;
            place(DEFAULT_X,DEFAULT_Y);
        }
    }
    static void save(Properties p) {
        p.setProperty("mediaPlayer",Boolean.toString(enabled));
        for (int i=0;i<chips.length;i++) p.setProperty("mediaPlayer.chip"+i,Boolean.toString(chips[i]));
        p.setProperty("mediaPlayer.lyricsDelayMs",Integer.toString(delay*50));
        p.setProperty("mediaPlayer.size",Integer.toString(size));
        p.setProperty("mediaPlayer.x",Double.toString(x));
        p.setProperty("mediaPlayer.y",Double.toString(y));
    }

    // The card on the screen.

    private static Card live,sample;
    // Only the outermost card draws shoulders against the screen. The player
    // below it inherits the expanded layout, but keeps the normal glass joint.
    static boolean docked() { return chips[NOTCH] && HudPiece.MEDIA.atTop(); }
    static boolean inTopStack() {
        if (!chips[NOTCH]) return false;
        var piece=HudPiece.MEDIA;
        while (!piece.atTop()) {
            var link=HudLinks.of(piece.id);
            if (link==null || link.now!=HudLinks.Side.BELOW) return false;
            piece=HudPiece.shown(link.parent);
            if (piece==null) return false;
            // Watermarks placed in 0.2.1 kept only their position, without a screen pin.
            if (piece==HudPiece.WATERMARK && WatermarkHud.y<=WatermarkHud.DEFAULT_Y) return true;
        }
        return true;
    }
    private static final TimedLyrics.Song DEMO=new TimedLyrics.Song(new TimedLyrics.Line[]{
        new TimedLyrics.Line(0,"City lights are fading"),
        new TimedLyrics.Line(2.6,"We follow the moon"),
        new TimedLyrics.Line(5.2,"Over the skyline"),
        new TimedLyrics.Line(7.8,"The night hums in blue"),
        new TimedLyrics.Line(10.4,"City lights are fading"),
        new TimedLyrics.Line(13,"We follow the moon")
    },178);
    /** A paused track stays this long, so that one can go on with it. */
    private static final long REST=10_000_000_000L;
    private static long played;
    private static boolean chat;

    /** Before the attached widgets take their places: they need the size of this frame. */
    static void advance(int w,int h) {
        if (!enabled && live==null && sample==null) return;
        var screen=Minecraft.getInstance().gui.screen();
        // The settings and the editor have closed.
        if (sample!=null && !(screen instanceof NovaScreen || screen instanceof EnemyEditor)) releasePreview();
        if (!enabled) {
            if (live!=null) resetRender();
            else WorldLyrics.close();
            return;
        }
        chat=screen instanceof ChatScreen;
        long now=System.nanoTime();
        var track=MediaFeed.track(now,chat);
        if (live==null) {
            if (track==null) return;
            live=new Card();
            played=now-REST;
        }
        if (track!=null && track.session().playing()) played=now;
        live.show(track!=null && (chat || now-played<REST || inTopStack())?track:null);
        if (screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        live.advance(anchorY(w,h),chat,h);
        live.advanced=true;
    }
    static void render(GuiGraphicsExtractor g) {
        if (!enabled || live==null) return;
        var screen=Minecraft.getInstance().gui.screen();
        // The chat and the editor draw it themselves, together with its frame.
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        draw(g);
    }

    /** Whether there is a card to move or to press. */
    static boolean present() { return enabled && live!=null && live.visible(); }

    /** The place is the middle of the small card. The unfolded one grows away from the edge of the screen. */
    static void draw(GuiGraphicsExtractor g) {
        var card=current();
        int w=g.guiWidth(),h=g.guiHeight();
        if (card!=null) card.draw(g,(float)(x*w),anchorY(w,h),scale(w,h),chat && card==live,1,h);
    }
    private static Card current() {
        if (Minecraft.getInstance().gui.screen() instanceof EnemyEditor && !present()) {
            // Without music there is still something to move.
            var card=sample();
            card.show(example());
            return card;
        }
        return live;
    }
    static float scale(int w,int h) { return EnemyHud.unit(w,h)*size/100f; }
    private static float anchorY(int w,int h) {
        float s=scale(w,h),middle=(float)(y*h);
        if (HudPiece.MEDIA.pins==0 && x==DEFAULT_X && y==DEFAULT_Y && WatermarkHud.enabled) {
            // Until it gets a place of its own, it makes room for the watermark.
            float ws=WatermarkHud.scale(w,h),wx=WatermarkHud.centerX(w,h),wy=WatermarkHud.centerY(w,h),room=(WatermarkHud.H*ws+Card.LOW*s)*.5f+8*s;
            if (Math.abs(wx-w*.5f)<WatermarkHud.panelWidth()*.5f*ws+Card.WIDE*.5f*s && Math.abs(wy-middle)<room) middle=wy+room;
        }
        float pad=(Card.LOW*.5f+HudLinks.margin(HudPiece.MEDIA,10))*s;
        return Math.clamp(middle,pad,Math.max(pad,h-pad));
    }

    // For TrackerLayout: the middle and the size of the card as it is drawn right now.

    static int panelWidth() {
        var card=current();
        return card==null?Card.WIDE:Math.round(card.width);
    }
    static int panelHeight() {
        var card=current();
        return card==null?Card.LOW:Math.round(card.height);
    }
    /** The same without rounding, for the widgets beside it. */
    static float exactWidth() {
        var card=current();
        return card==null?Card.WIDE:card.width;
    }
    static float exactHeight() {
        var card=current();
        return card==null?Card.LOW:card.height;
    }
    static float centerX(int w,int h) {
        var card=current();
        return Card.middle((float)(x*w),scale(w,h),w,card==null?Card.WIDE:card.width);
    }
    static float centerY(int w,int h) {
        var card=current();
        return anchorY(w,h)+(card==null?0:card.shift()*scale(w,h));
    }
    static void position(double cx,double cy,int w,int h) {
        var card=current();
        place(cx,(HudPiece.MEDIA.pins&(HudPiece.TOP|HudPiece.BOTTOM))!=0?cy:cy-(card==null?0:card.shift()*scale(w,h)/h));
    }

    // The buttons, while the chat is open.

    static boolean overControls(double mx,double my) { return holding() || present() && live.control(mx,my)!=Card.NOTHING; }
    static boolean holding() { return live!=null && live.held!=Card.NOTHING; }
    static boolean press(double mx,double my) { return present() && live.press(mx,my); }
    static boolean drag(double mx) { return holding() && live.drag(mx); }
    static boolean release(double mx,double my) { return holding() && live.release(mx,my); }
    static void finish() {
        chat=false;
        if (live!=null) live.held=Card.NOTHING;
    }

    // The settings show both sizes, with the music of this moment or with an example.

    private static MediaFeed.Track example;

    private static Card sample() {
        if (sample==null) sample=new Card();
        return sample;
    }
    private static MediaFeed.Track example() {
        long now=System.nanoTime();
        if (example==null || now-example.at()>150_000_000_000L) {
            var session=new MediaSystem.Session("","Midnight Drive","Nova","",MediaSystem.MUSIC,true,false,42,0,now,214,1,1,true,true,true);
            example=new MediaFeed.Track(session,new MediaFeed.Cover(picture(),1),now);
        }
        return example;
    }
    private static BufferedImage picture() {
        var image=new BufferedImage(8,8,BufferedImage.TYPE_INT_RGB);
        for (int i=0;i<64;i++) image.setRGB(i%8,i/8,Wings.mix(0x5b4bff,0xff6aa9,(i%8+i/8)/14.)&0xffffff);
        return image;
    }
    static void preview(GuiGraphicsExtractor g,double opacity) {
        var card=sample();
        var track=enabled && live!=null?live.track:null;
        card.show(track!=null?track:example());
        double round=System.nanoTime()*1e-9%7.6;
        float s=Math.min(1.35f*size/100f,Math.min(640f/Card.WIDE,(STAGE_H-28f)/Card.HIGH));
        if (chips[NOTCH] && !chips[COMPACT]) s=Math.min(s,Math.min(632f/(Card.DOCK_W+42),(STAGE_H-12f)/Card.DOCK_H));
        float center=chips[NOTCH]?Menu.STAGE_Y+Card.LOW*.5f*s:Menu.STAGE_Y+STAGE_H*.5f-card.shift()*s;
        card.draw(g,TrackerDialog.W*.5f,center,s,round>3.4,opacity,0);
    }
    static void releasePreview() {
        if (sample!=null) sample.release();
        sample=null;
        example=null;
    }

    static void resetRender() {
        if (live!=null) live.release();
        live=null;
        WorldLyrics.close();
        TimedLyrics.clear();
        MediaFeed.stop();
    }

    // The pictures. The name and the cover change with the track, the small parts never do.

    private static final int PICTURE=88,TEXT_W=640,TEXT_H=30;

    /** The name, the artist and the cover of one track, ready to be drawn. */
    private static final class Page {
        private record Look(BufferedImage image,boolean light,int accent) {}
        private record Line(String title,String artist,boolean light) {}
        final PaintedTexture cover=new PaintedTexture("media_cover",PICTURE,PICTURE),text=new PaintedTexture("media_text",TEXT_W,TEXT_H);
        MediaFeed.Track track;
        private Look look;
        private Line line;
        /** The long line began to glide at this second. */
        double begin=-1;

        boolean shows(MediaFeed.Track other) { return track!=null && track.session().sameTrack(other.session()); }
        /** Paints again only what has changed. */
        void update(MediaFeed.Track next,Appearance style) {
            track=next;
            boolean none=next.cover()==null;
            var picture=look=new Look(none?null:next.cover().image(),style.light(),none?style.visibleAccent():0);
            cover.request(picture,g->paint(g,picture));
            var words=line=new Line(next.title(),chips[ARTIST]?next.artist():"",style.light());
            text.request(words,g->paint(g,words));
        }
        /** Whether both pictures belong to the track. A page that is used again has the old ones for a moment. */
        boolean ready() { return cover.shows(look) && text.shows(line); }
        void release() {
            cover.release();
            text.release();
        }

        // Artwork thread.
        private static int paint(Graphics2D g,Look look) {
            var frame=new RoundRectangle2D.Double(.5,.5,PICTURE-1,PICTURE-1,40,40);
            if (look.image==null) {
                g.setColor(new Color(0x30000000|look.accent&0xffffff,true));
                g.fill(frame);
                MenuIcon.MUSIC.draw(g,PICTURE*.5,PICTURE*.5,48.,look.accent);
                return 1;
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            // A paint has smooth corners, a clip would cut them into steps.
            g.setPaint(new TexturePaint(look.image,new Rectangle2D.Double(0,0,PICTURE,PICTURE)));
            g.fill(frame);
            return 1;
        }
        /** Remember the split too, so that the notch can stack the same artwork in two lines. */
        private static int paint(Graphics2D g,Line line) {
            double at=2+write(g,line.title,true,2,HudPaint.ink(line.light),line.artist.isEmpty()?TEXT_W-6:TEXT_W*.62);
            int split=(int)Math.ceil(at)+2;
            if (!line.artist.isEmpty()) at+=11+write(g,line.artist,false,at+11,HudPaint.dim(line.light),TEXT_W-4-at-11);
            return split<<16 | ((int)Math.ceil(at)+2);
        }
        private static double write(Graphics2D g,String text,boolean strong,double x,int ink,double room) {
            var any=new Font(Font.SANS_SERIF,strong?Font.BOLD:Font.PLAIN,18);
            var known=new StringBuilder();
            text.codePoints().filter(c->Menu.SEMIBOLD.canDisplay(c) || any.canDisplay(c)).forEach(known::appendCodePoint);
            String shown=known.toString().strip();
            var font=(strong?Menu.SEMIBOLD:Menu.MEDIUM).deriveFont(18f);
            // Poppins has no Cyrillic. The font of Windows looks closest to it.
            if (font.canDisplayUpTo(shown)>=0) font=new Font(strong?"Segoe UI Semibold":"Segoe UI",Font.PLAIN,18);
            if (font.canDisplayUpTo(shown)>=0) font=any;
            if (HudPaint.width(g,font,shown)>room) {
                do shown=shown.substring(0,shown.offsetByCodePoints(shown.length(),-1)).stripTrailing();
                while (!shown.isEmpty() && HudPaint.width(g,font,shown+"…")>room);
                shown+="…";
            }
            return HudPaint.text(g,font,shown,ink,x,TEXT_H*.5);
        }
    }

    private static final int PARTS_W=360,PARTS_H=40,KEY=28,DOT=12,COLON=10,MINUS=11,DIGITS=12;

    /** All white in one picture: digits, buttons and a dot, from which the bars are made. */
    private static final class Parts {
        final PaintedTexture picture=new PaintedTexture("media_parts",PARTS_W,PARTS_H);
        final float[] left=new float[DIGITS],room=new float[DIGITS];
        float keys,dot;

        int paint(Graphics2D g) {
            var font=Menu.MEDIUM.deriveFont(15f);
            float at=2;
            for (int i=0;i<DIGITS;i++) {
                left[i]=at;
                room[i]=HudPaint.text(g,font,i==COLON?":":i==MINUS?"-":Integer.toString(i),0xffffff,at,PARTS_H*.5);
                at=(float)Math.ceil(at+room[i])+4;
            }
            keys=at;
            g.setColor(Color.WHITE);
            for (int i=0;i<4;i++) {
                var before=g.getTransform();
                g.translate(at+KEY*.5,PARTS_H*.5);
                key(g,i);
                g.setTransform(before);
                at+=KEY+2;
            }
            dot=at;
            g.fill(new Ellipse2D.Double(at,PARTS_H*.5-DOT*.5,DOT,DOT));
            return 1;
        }
        /** Previous, play, pause, next: full shapes with round corners. */
        private static void key(Graphics2D g,int i) {
            if (i==2) {
                for (int side=-1;side<2;side+=2) g.fill(new RoundRectangle2D.Double(side*4.6-2.3,-8.5,4.6,17,3.4,3.4));
                return;
            }
            int way=i==0?-1:1;
            double back=i==1?-5:-6.5,tip=i==1?7.5:3.5,high=i==1?7.6:5.8;
            var arrow=new Path2D.Double();
            arrow.moveTo(way*back,-high);
            arrow.lineTo(way*tip,0);
            arrow.lineTo(way*back,high);
            arrow.closePath();
            g.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.fill(arrow);
            g.draw(arrow);
            if (i!=1) g.fill(new RoundRectangle2D.Double(way*7.4-1.4,-7.3,2.8,14.6,2.8,2.8));
        }
    }

    static final class Card {
        static final int LOW=44,HIGH=116,WIDE=372,DOCK_W=500,DOCK_H=132;
        private static final float[] DOCK_KEYS={73,116,159};
        private boolean notch;
        private TimedLyrics.Song lyrics;
        private LyricStrip strip;
        private float[] keys() { return lyrics==null?KEYS:DOCK_KEYS; }
        private float buttonY(float seekY) { return lyrics==null?seekY:79; }
        static final int NOTHING=-1,PREVIOUS=0,TOGGLE=1,NEXT=2,LINE=3;
        private static final int TEXT_ROOM=240,ROW=30;
        private static final float[] KEYS={290,318,346};
        // As the way back in the title of a page.
        private static final double GROW=.17,SHRINK=.23;

        private final Parts parts=new Parts();
        private Page front,back,spare;
        MediaFeed.Track track;
        private long last;
        private final Glide shown=new Glide(),open=new Glide(),side=new Glide(),wide=new Glide();
        float width=WIDE,height=LOW;
        private double swap=1,energy,beat,play,position,lyricPosition;
        private final double[] grown=new double[4];
        private final Quads pen=new Quads();
        // Where it was drawn, for the cursor.
        private float left,top,unit=1;
        private boolean unfolded;
        private double from,to;
        // What has just been pressed counts until the player itself reports it.
        int held=NOTHING;
        private boolean wish;
        private long wishUntil,movedUntil,movedAt,movedTold;
        private double moved;
        private final Glide fill=new Glide();
        private static final long ANSWER=1_500_000_000L,SILENCE=8_000_000_000L;

        /** Null lets it leave. */
        void show(MediaFeed.Track next) {
            long now=System.nanoTime();
            if (next!=null && track!=null && next!=track) {
                var session=next.session();
                if (!session.sameTrack(track.session())) {
                    movedUntil=wishUntil=0;
                    if (held==LINE) held=NOTHING;
                } else {
                    if (session.playing()==wish) wishUntil=0;
                    // Many players tell their new position only seconds later, and until then the old one arrives.
                    if (movedUntil>now && session.told()!=movedTold && (now-movedAt>ANSWER || Math.abs(next.position(now,session.playing())-position(now))<2.5))
                        movedUntil=0;
                }
            }
            track=next;
        }
        boolean visible() { return shown.at>.01; }
        /** How far its middle is from the place, in its own units. */
        float shift() { return (float)side.at*(height-LOW)*.5f; }
        static float middle(float cx,float s,int w,float width) {
            float pad=(width*.5f+HudLinks.margin(HudPiece.MEDIA,12))*s;
            return Math.clamp(cx,pad,Math.max(pad,w-pad));
        }

        private boolean playing(long now) { return wishUntil>now?wish:track!=null && track.session().playing(); }
        private double position(long now) {
            if (held==LINE) return moved;
            if (movedUntil>now) return Math.clamp(moved+(playing(now)?(now-movedAt)*1e-9*track.session().rate():0),0,track.length());
            return track.position(now,playing(now));
        }

        /** The place is the middle of the small card. Without a height of the screen it is a preview. */
        void draw(GuiGraphicsExtractor g,float cx,float cy,float s,boolean unfold,double opacity,int screen) {
            if (!advanced) advance(cy,unfold,screen);
            advanced=false;
            paint(g,cx,cy,s,opacity,screen);
        }
        // What has been worked out for this frame.
        boolean advanced;
        private boolean ready,begin;
        private double dt,wanted;
        private int way;

        /** Its size and place in this frame. */
        void advance(float cy,boolean unfold,int screen) {
            long now=System.nanoTime();
            dt=Math.min((now-last)*1e-9,.05);
            begin=last==0 || now-last>500_000_000L;
            last=now;
            parts.picture.request("parts",parts::paint);
            ready=pages(HudSettings.style(),dt) && parts.picture.ready();
            // Down from the upper half of the screen, up from the lower one.
            way=screen==0 || cy<screen*.5f?1:-1;
            int grows=screen==0?way:HudLinks.grows(HudPiece.MEDIA.id,way);
            boolean topLayout=screen==0?chips[NOTCH]:inTopStack();
            notch=topLayout && (screen==0 || HudPiece.MEDIA.atTop());
            if (begin || topLayout || screen!=0 && (HudPiece.MEDIA.pins&(HudPiece.TOP|HudPiece.BOTTOM))!=0) side.set(grows);
            side.go(grows,dt,14);
            shown.go(track!=null && ready?1:0,dt,screen==0?40:13);
            // A compact pin still opens its controls in chat. Keep the preview in the selected mode.
            boolean expanded=topLayout && !chips[COMPACT];
            if (expanded) open.set(1);
            else open.go((screen!=0 || !topLayout) && unfold && track!=null && shown.at>.5?1:0,dt,13);
            if (!ready) return;
            float e=(float)Math.clamp(open.at,0,1);
            wanted=Math.min((front.text.result()&0xffff)*.95,TEXT_ROOM);
            if (begin || shown.at<.05) wide.set(wanted);
            wide.go(wanted,dt,14);
            width=mix((float)(textAt(e)+wide.at+(chips[BARS]?14:16)+rightRoom(e)),WIDE,e);
            height=mix(LOW,HIGH,e);
            // Sample once. Layout, highlighting and the displayed time must agree even after a short seek.
            if (track!=null) position=position(now);
            boolean wantWorld=screen!=0 && chips[WORLD];
            if (track!=null && (expanded && front.shows(track) || wantWorld)) {
                var song=track==example?DEMO:TimedLyrics.get(track,chips[ONLINE]);
                lyrics=expanded && front.shows(track)?song:null;
                if (wantWorld) WorldLyrics.sync(song,lyricTime(position),playing(now));
                else WorldLyrics.close();
            } else {
                lyrics=null;
                if (screen!=0) WorldLyrics.sync(null,0,false);
            }
            if (lyrics!=null) {
                if (strip==null) strip=new LyricStrip();
                lyricPosition=lyricTime(position);
                if (lyrics==DEMO) lyricPosition=lyricPosition%10.4+2.6;
                width=DOCK_W-LyricStrip.W+strip.fit(lyrics,lyricPosition,dt);
                height=DOCK_H;
            } else if (strip!=null) {
                strip.release();
                strip=null;
            }
        }
        private static float coverSize(float e) { return chips[COVER]?mix(30,46,e):0; }
        private static float textAt(float e) { return chips[COVER]?mix(7,13,e)+coverSize(e)+mix(11,14,e):17; }
        private static float rightRoom(float e) { return chips[BARS]?mix(21,29,e)+mix(15,18,e):0; }

        private void paint(GuiGraphicsExtractor g,float cx,float cy,float s,double opacity,int screen) {
            long now=last;
            unfolded=false;
            if (!ready || shown.at<=.004) return;
            var style=HudSettings.style();
            boolean light=style.light(),on=playing(now);
            int accent=style.visibleAccent();
            energy+=((on?1:0)-energy)*(1-Math.exp(-dt*6));
            beat+=dt*(.1+.9*energy);
            play+=((on?1:0)-play)*(1-Math.exp(-dt*18));

            // Everything glides between its places in the small and in the unfolded card.
            float e=(float)Math.clamp(open.at,0,1),cover=coverSize(e),edge=mix(7,13,e),line=mix(LOW*.5f,36,e);
            float text=textAt(e),zoom=mix(.95f,1.06f,e);
            float bars=chips[BARS]?mix(21,29,e):0,right=rightRoom(e),gap=chips[BARS]?14:16;
            float body=lyrics==null?width:232;
            if (lyrics!=null) {
                bars*=.78f;
                right=chips[BARS]?bars+10:0;
                gap=10;
                zoom=.88f;
            }
            float room=body-text-gap-right;

            // It slides in from its edge of the screen and leaves the same way.
            double v=Math.clamp(shown.at,0,1),strength=v*opacity;
            unit=s*(float)(.94+.06*v);
            left=(screen==0?cx:middle(cx,s,g.guiWidth(),width))-width*.5f*unit;
            top=cy+shift()*s-(float)(way*26*(1-v))*s-height*.5f*unit;
            unfolded=e>.6f && (screen==0 || chat);

            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(left,top).scale(unit,unit);
            // The chat can lift it above its own line.
            left=pose.m20();
            top=pose.m21();
            g.nextStratum();
            TrackerGlass.media(pose,Math.round(width),Math.round(height),notch,v==1 && opacity==1 && (open.at==0 || open.at==1) && wide.at==wanted,strength);
            g.nextStratum();
            boolean two=swap<1 && back!=null;
            if (chips[COVER]) {
                double t=two?smooth(swap):1;
                if (two) picture(pose,back,edge,cover,1,strength);
                picture(pose,front,edge,cover,(float)(.86+.14*t),strength*t);
            }
            double leaves=smooth(swap*1.8),comes=two?smooth((swap-.35)/.65):1;
            if (two) line(pose,back,text-10*(float)leaves,line,room,zoom,strength*(1-leaves),now);
            line(pose,front,text+12*(float)(1-comes),line,room,zoom,strength*comes,now);

            pen.clear();
            if (chips[BARS]) equalizer(body-right,line,bars,mix(16,25,e),accent);
            double row=smooth((e-.42)/.58);
            if (track!=null) {
                fill.go(track.length()>0?position/track.length():0,dt,held==LINE?70:26);
                if (begin || open.at==0) fill.set(track.length()>0?position/track.length():0);
            }
            if (lyrics!=null) {
                strip.draw(pose,lyrics,lyricPosition,dt,HudPaint.ink(light),strength*comes);
                capsule(231,16,232,height-16,Quads.fade(HudPaint.ink(light),.15));
            }
            if (row>0) controls(dt,seekY()+(float)(7*(1-row)),row,HudPaint.ink(light),HudPaint.dim(light),accent);
            Quads.draw(pen.shape(),parts.picture.setup(),pose,0,0,Math.round(width)+1,Math.round(height)+1,strength);
            pose.popMatrix();
        }

        /** Takes over a new track as soon as its pictures are there. */
        private boolean pages(Appearance style,double dt) {
            if (swap<1) {
                swap=Math.min(1,swap+dt/.38);
                if (swap==1) {
                    spare=back;
                    back=null;
                }
            }
            if (track==null) return front!=null;
            if (front!=null && front.shows(track)) front.update(track,style);
            else if (swap==1) {
                if (spare==null) spare=new Page();
                spare.update(track,style);
                if (spare.ready()) {
                    var before=front;
                    front=spare;
                    front.begin=-1;
                    // Nobody sees the old one while the card is away.
                    if (before==null || !visible()) spare=before;
                    else {
                        back=before;
                        spare=null;
                        swap=0;
                    }
                }
            }
            return front!=null;
        }

        private static void picture(Matrix3x2f pose,Page page,float edge,float size,float zoom,double opacity) {
            float half=size*.5f*zoom,middle=edge+size*.5f;
            var one=new Quads();
            one.add(middle-half,middle-half,middle+half,middle+half,0,0,1,1,-1);
            Quads.draw(one.shape(),page.cover.setup(),pose,(int)edge,(int)edge,(int)Math.ceil(size)+1,(int)Math.ceil(size)+1,opacity);
        }

        /** The name and the artist. What does not fit glides past, slowly there and back, with soft ends. */
        private void line(Matrix3x2f pose,Page page,float x,float cy,float room,float zoom,double opacity,long now) {
            if (opacity<=0 || room<=1) return;
            int layout=page.text.result(),total=layout&0xffff,title=layout>>>16;
            boolean stack=lyrics!=null && title<total;
            if (lyrics!=null && title>0) zoom=Math.clamp(room/title,.80f,zoom);
            if (stack) {
                float artist=title+7;
                // Keep a short name steady even if the other line scrolls.
                marquee(pose,page,x,cy+11,room,.78f,opacity,now,artist,total-artist);
            }
            marquee(pose,page,x,stack?cy-10:cy,room,zoom,opacity,now,0,stack?title:total);
        }
        private static void marquee(Matrix3x2f pose,Page page,float x,float cy,float room,float zoom,double opacity,long now,float start,float length) {
            float shown=Math.min(length,room/zoom),far=length-shown,offset=0;
            if (far>1) {
                if (page.begin<0) page.begin=now*1e-9;
                double way=far/30.,t=(now*1e-9-page.begin)%(2*(way+2.4));
                offset=far*(float)(t<2.4?0:t<2.4+way?smooth((t-2.4)/way):t<4.8+way?1:1-smooth((t-4.8-way)/way));
            }
            float a=Math.min(18,offset),b=Math.min(18,far-offset),half=TEXT_H*.5f*zoom;
            offset+=start;
            var one=new Quads();
            piece(one,x,cy,half,zoom,offset,offset,offset+a,0,1);
            piece(one,x,cy,half,zoom,offset,offset+a,offset+shown-b,1,1);
            piece(one,x,cy,half,zoom,offset,offset+shown-b,offset+shown,1,0);
            Quads.draw(one.shape(),page.text.setup(),pose,(int)x-1,(int)(cy-half)-1,(int)Math.ceil(shown*zoom)+3,(int)Math.ceil(2*half)+3,opacity);
        }
        private static void piece(Quads out,float x,float cy,float half,float zoom,float offset,float from,float to,int a,int b) {
            if (to-from<.01f) return;
            out.add(x+(from-offset)*zoom,cy-half,x+(to-offset)*zoom,cy+half,from/TEXT_W,0,to/TEXT_W,1,Quads.fade(0xffffff,a),Quads.fade(0xffffff,b));
        }

        /** Five bars dance while the music plays and lie down with it. */
        private void equalizer(float x,float cy,float w,float h,int color) {
            float wide=w/7.4f,step=(w-wide)/4;
            for (int i=0;i<5;i++) {
                double t=beat*Math.PI,a=Math.sin(t*(1.55+.23*i)+i*1.9),b=Math.sin(t*(2.7-.31*i)+i*4.1),c=Math.sin(t*4+i*.7);
                double tall=.24+.76*Math.pow(Math.clamp(.5+.34*a+.24*b+.12*c,0,1),1.25)*(i==0 || i==4?.78:1);
                float half=(float)Math.max(wide,h*tall*energy)*.5f;
                capsule(x+i*step,cy-half,x+i*step+wide,cy+half,Quads.fade(color,1));
            }
        }

        private float seekY() { return height-(lyrics==null?ROW:22); }
        private void controls(double dt,float cy,double opacity,int ink,int dim,int accent) {
            int over=held;
            if (held==NOTHING && chat && this==live) {
                var mouse=Minecraft.getInstance().mouseHandler;
                var window=Minecraft.getInstance().getWindow();
                over=control(mouse.getScaledXPos(window),mouse.getScaledYPos(window));
            }
            for (int i=0;i<grown.length;i++) grown[i]=Math.clamp(grown[i]+(i==over?dt/GROW:-dt/SHRINK),0,1);
            double length=front.track.length();
            // The room follows from the length, so that nothing moves while the time runs.
            float room=time(0,0,Math.max(length,60),false,0),x=16,end=lyrics==null?KEYS[0]-24:215;
            time(x,cy,position,false,Quads.fade(ink,opacity));
            if (length>0) {
                float rest=time(0,0,length,true,0),now=time(0,0,length-position,true,0);
                time(end-now,cy,length-position,true,Quads.fade(dim,opacity));
                end-=rest;
            }
            from=x+room+13;
            to=end-13;
            double big=smooth(grown[LINE]);
            float half=(float)(2+.9*big);
            capsule((float)from-half,cy-half,(float)to+half,cy+half,Quads.fade(ink,.17*opacity));
            if (length>0) {
                float at=(float)(from+(to-from)*Math.clamp(fill.at,0,1)),dot=(float)(4.4+2.2*big);
                capsule((float)from-half,cy-half,at+half,cy+half,Quads.fade(accent,opacity));
                capsule(at-dot,cy-dot,at+dot,cy+dot,Quads.fade(Wings.mix(accent,0xffffff,.82*big),opacity));
            }
            var session=front.track.session();
            double toggle=session.toggle()!=0?1:.32;
            cy=buttonY(cy);
            key(0,PREVIOUS,cy,session.returns()?1:.32,1,ink,opacity);
            // One turns into the other.
            key(1,TOGGLE,cy,toggle*(1-play),1-.35*play,ink,opacity);
            key(2,TOGGLE,cy,toggle*play,.65+.35*play,ink,opacity);
            key(3,NEXT,cy,session.skips()?1:.32,1,ink,opacity);
        }
        private void key(int cell,int button,float cy,double strength,double zoom,int ink,double opacity) {
            float half=(float)(KEY*.43*zoom*(held==button?.9:1)*(1+.22*smooth(grown[button]))),x=keys()[button];
            float u=(parts.keys+cell*(KEY+2))/PARTS_W,v=(PARTS_H-KEY)*.5f/PARTS_H;
            pen.add(x-half,cy-half,x+half,cy+half,u,v,u+(float)KEY/PARTS_W,1-v,Quads.fade(ink,strength*opacity));
        }

        /** Hours only when there are any. Returns where it ends. A color of 0 only measures. */
        private float time(float x,float cy,double seconds,boolean minus,int color) {
            int all=(int)Math.max(0,minus?Math.ceil(seconds-1e-6):Math.floor(seconds)),hours=all/3600;
            if (minus) x=digit(x,cy,MINUS,color);
            if (hours>0) x=digit(number(x,cy,hours,1,color),cy,COLON,color);
            x=digit(number(x,cy,all/60%60,hours>0?2:1,color),cy,COLON,color);
            return number(x,cy,all%60,2,color);
        }
        private float number(float x,float cy,int value,int least,int color) {
            if (value>=10 || least>1) x=number(x,cy,value/10,least-1,color);
            return digit(x,cy,value%10,color);
        }
        private float digit(float x,float cy,int i,int color) {
            float half=11,wide=parts.room[i];
            pen.add(x-1,cy-half,x+wide+1,cy+half,(parts.left[i]-1)/PARTS_W,.5f-half/PARTS_H,(parts.left[i]+wide+1)/PARTS_W,.5f+half/PARTS_H,color);
            return x+wide;
        }
        /** Half a dot at both ends and a straight part between them. */
        private void capsule(float l,float t,float r,float b,int color) {
            float u0=parts.dot/PARTS_W,u1=(parts.dot+DOT)/PARTS_W,um=(u0+u1)*.5f,v0=.5f-DOT*.5f/PARTS_H,v1=1-v0;
            if (r-l>b-t) {
                float half=(b-t)*.5f;
                pen.add(l,t,l+half,b,u0,v0,um,v1,color);
                pen.add(l+half,t,r-half,b,um,v0,um,v1,color);
                pen.add(r-half,t,r,b,um,v0,u1,v1,color);
            } else {
                float half=(r-l)*.5f;
                pen.add(l,t,r,t+half,u0,v0,u1,.5f,color);
                pen.add(l,t+half,r,b-half,u0,.5f,u1,.5f,color);
                pen.add(l,b-half,r,b,u0,.5f,u1,v1,color);
            }
        }

        /** What is under the cursor. */
        int control(double mx,double my) {
            if (!unfolded || front==null) return NOTHING;
            double px=(mx-left)/unit,py=(my-top)/unit;
            var session=front.track.session();
            if (Math.abs(py-buttonY(seekY()))<=15) for (int i=0;i<keys().length;i++) if (Math.abs(px-keys()[i])<=14)
                return (i==PREVIOUS?session.returns():i==NEXT?session.skips():session.toggle()!=0)?i:NOTHING;
            return session.seeks() && px>=from-8 && px<=to+8 && Math.abs(py-seekY())<=12?LINE:NOTHING;
        }
        boolean press(double mx,double my) {
            int over=track==null?NOTHING:control(mx,my);
            if (over==NOTHING) return false;
            held=over;
            drag(mx);
            return true;
        }
        boolean drag(double mx) {
            // The end itself would already be the next track.
            if (held==LINE) moved=Math.min(Math.clamp(((mx-left)/unit-from)/Math.max(1,to-from),0,1)*track.length(),Math.max(0,track.length()-1));
            return true;
        }
        boolean release(double mx,double my) {
            int button=held;
            long now=System.nanoTime();
            boolean same=button==LINE || control(mx,my)==button;
            held=NOTHING;
            if (track==null || !same) return true;
            switch(button) {
                case LINE -> {
                    moved(now);
                    MediaFeed.press(track,MediaSystem.SEEK,moved);
                }
                case TOGGLE -> {
                    moved=position(now);
                    wish=!playing(now);
                    wishUntil=now+ANSWER;
                    moved(now);
                    MediaFeed.press(track,track.session().toggle(),0);
                }
                default -> MediaFeed.press(track,button==NEXT?MediaSystem.NEXT:MediaSystem.PREVIOUS,0);
            }
            return true;
        }

        private void moved(long now) {
            movedAt=now;
            movedTold=track.session().told();
            movedUntil=now+SILENCE;
        }

        void release() {
            for (var page:new Page[]{front,back,spare}) if (page!=null) page.release();
            front=back=spare=null;
            if (strip!=null) strip.release();
            parts.picture.release();
        }

        private static float mix(float a,float b,float t) { return a+(b-a)*t; }
        private static double smooth(double t) {
            t=Math.clamp(t,0,1);
            return t*t*(3-2*t);
        }
    }
}
