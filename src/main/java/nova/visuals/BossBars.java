package nova.visuals;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.BossEvent;

/**
 * The bars of bosses, which most servers use for their news. The widgets of the mod stand at the same place and would cover
 * them, so the bars move below whatever is there. The words keep the font and the colors of the server.
 */
final class BossBars extends Panel {
    private static final int GLASS=0,TEXT=0,BAR=1;
    private static final int W=182,SPRITE=5,THICK=3,PAD=8,EDGE=4,LINE=9,TOP=3,STEP=19;
    private static final int[] COLORS={0xf06ab8,0x3fb8f0,0xf0484c,0x52d668,0xf5cf45,0xa56cf5,0xf0f0f0},PARTS={1,6,10,12,20};
    private static final Identifier[] BACK=new Identifier[COLORS.length],FRONT=new Identifier[COLORS.length],
            BACK_CUTS=new Identifier[PARTS.length],FRONT_CUTS=new Identifier[PARTS.length];
    private static final VarHandle EVENTS;
    static {
        try { EVENTS=MethodHandles.privateLookupIn(BossHealthOverlay.class,MethodHandles.lookup()).findVarHandle(BossHealthOverlay.class,"events",Map.class); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot read the boss bars",e); }
        for (var color:BossEvent.BossBarColor.values()) {
            BACK[color.ordinal()]=Identifier.withDefaultNamespace("boss_bar/"+color.getName()+"_background");
            FRONT[color.ordinal()]=Identifier.withDefaultNamespace("boss_bar/"+color.getName()+"_progress");
        }
        for (int i=1;i<PARTS.length;i++) {
            BACK_CUTS[i]=Identifier.withDefaultNamespace("boss_bar/notched_"+PARTS[i]+"_background");
            FRONT_CUTS[i]=Identifier.withDefaultNamespace("boss_bar/notched_"+PARTS[i]+"_progress");
        }
    }

    /** Without both there are no boss bars at all, neither ours nor those of the game. */
    private final Options what=add(new Options("show",names("Text","Bar"),icons(MenuIcon.TITLE,MenuIcon.BOSS_BAR),true,true));
    private final Choice look=add(only(this::any,new Choice("look",names("Glass","Original"),icons(MenuIcon.COVER,MenuIcon.CUBE),GLASS)));
    private final Slider gap=add(only(this::any,new Slider("gap","Gap"," px",1,12,3,1)));
    private final Slider radius=add(only(()->any() && look.value==GLASS,new Slider("radius","Corner radius"," px",2,11,8,1)));

    BossBars() {
        super("boss_bars","Boss Bars",MenuIcon.BOSS_BAR,
                "Keep the boss bars of the server in sight: they move below your widgets and stand on glass.",
                "bossbar boss bar dragon wither event text server top бос бар боссбар босбар смуга полоса текст сервера дракон візер визер");
        // Without it our own widgets hide what the server says.
        enabled=true;
    }
    private boolean any() { return what.on(TEXT) || what.on(BAR); }
    @Override void loaded(Properties p) { if (p.getProperty(id)==null) enabled=true; }

    /** One bar, also for a moment after the server has taken it away. */
    private static final class Row {
        final UUID id;
        LerpingBossEvent boss;
        boolean live;
        float shown,width;
        private Component raw,name;
        private List<FormattedCharSequence> lines=List.of();
        private int room=-1,wide;
        private BossEvent.BossBarColor color;
        /** Letters that are pictures, or a bar painted by the pack of the server. Both stay as the server made them. */
        boolean picture,painted;

        Row(LerpingBossEvent boss) {
            id=boss.getId();
            this.boss=boss;
        }
        void read(int most,boolean words) {
            var now=boss.getName();
            var mask=Panels.NAME_PROTECT;
            var next=mask.enabled?mask.mask(NameProtect.HUD,now):now;
            if (now!=raw || next!=name) {
                raw=now;
                name=next;
                room=-1;
                picture=next.visit((Style style,String text)->text.codePoints().anyMatch(Row::own)?Optional.of(true):Optional.empty(),Style.EMPTY).isPresent();
            }
            if (color!=boss.getColor()) {
                color=boss.getColor();
                var file=BACK[color.ordinal()].withPath(path->"textures/gui/sprites/"+path+".png");
                painted=Minecraft.getInstance().getResourceManager().getResource(file).map(one->one.sourcePackId().startsWith("server/")).orElse(false);
            }
            if (!words) {
                lines=List.of();
                wide=0;
                room=-1;
                return;
            }
            if (room==most) return;
            room=most;
            var font=Minecraft.getInstance().font;
            int whole=font.width(next);
            lines=whole==0?List.of():whole<=most || picture?List.of(next.getVisualOrderText()):font.split(next,most);
            wide=0;
            for (int i=0;i<lines.size();i++) wide=Math.max(wide,font.width(lines.get(i)));
        }
        private static boolean own(int sign) { return sign>=0xe000 && sign<=0xf8ff || sign>=0xf0000; }
        /** The room it takes, and how much of it is seen. It is gone before the next bar moves into its place. */
        float space() { return HudText.smooth(shown); }
        float seen() { return HudText.smooth(Math.max(0,2*shown-1)); }
        /** 0 when nothing of it is shown. */
        float high(boolean glass,boolean words,boolean bar) {
            if (!glass || picture) return (words?LINE*Math.max(1,lines.size()):0)+(bar?SPRITE+2:0);
            if (lines.isEmpty() && !bar) return 0;
            return 2*EDGE+(bar?painted?SPRITE:THICK:0)+(lines.isEmpty()?0:LINE*lines.size()+(bar?1:-1));
        }
    }

    /** All bars of the game, or the example in the window. */
    private final class Stack {
        private final ArrayList<Row> rows=new ArrayList<>();
        private final Quads pen=new Quads();
        private long last;
        private float top=Float.NaN;

        void clear() {
            rows.clear();
            last=0;
            top=Float.NaN;
        }
        void show(LerpingBossEvent boss) {
            for (int i=0;i<rows.size();i++) {
                var row=rows.get(i);
                if (!row.id.equals(boss.getId())) continue;
                row.boss=boss;
                row.live=true;
                return;
            }
            var row=new Row(boss);
            row.live=true;
            rows.add(row);
        }
        /** Everything before was marked with show. The words may be this wide. */
        void advance(int most) {
            long now=System.nanoTime();
            double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
            last=now;
            for (int i=0;i<rows.size();i++) {
                var row=rows.get(i);
                row.shown=HudText.toward(row.shown,row.live,dt,.25,.25);
                if (row.shown==0 && !row.live) {
                    rows.remove(i--);
                    continue;
                }
                row.read(most,what.on(TEXT));
                // The glass is never smaller than the words, and does not twitch behind a text that moves.
                float need=Math.max(row.wide,what.on(BAR)?W:0)+2*PAD;
                row.width=need>=row.width?need:Math.max(need,row.width+(need-row.width)*(float)-Math.expm1(-4*dt));
                row.live=false;
            }
        }
        float high() {
            float sum=0;
            for (int i=0;i<rows.size();i++) sum+=takes(rows.get(i));
            return sum;
        }
        private float high(Row row) { return row.high(look.value==GLASS,what.on(TEXT),what.on(BAR)); }
        /** With the gap below it. */
        private float takes(Row row) {
            float high=high(row);
            return high==0?0:(high+gap.value)*row.space();
        }
        /** Glides to its new place when a widget comes, grows or goes. */
        void glide(float to) {
            if (Float.isNaN(top)) top=to;
            else top+=(to-top)*(float)-Math.expm1(-14*step);
            if (Math.abs(to-top)<.1f) top=to;
        }
        private double step;
        void clock() {
            // A pause, such as a hidden HUD, is not a way to glide.
            long now=System.nanoTime();
            step=last==0?0:(now-last)*1e-9;
            if (step>.5) top=Float.NaN;
            step=Math.min(step,.1);
        }

        void draw(GuiGraphicsExtractor g,int middle,float limit,double opacity,float unit) {
            boolean glass=look.value==GLASS,ready=HudText.ready();
            // The first frames wait for the picture with the round ends of the bars.
            if (glass && !ready) return;
            var pose=g.pose();
            g.nextStratum();
            if (glass) {
                float y=top;
                for (int i=0;i<rows.size();i++) {
                    var row=rows.get(i);
                    if (y-top>=limit) break;
                    float seen=row.seen(),high=high(row);
                    if (!row.picture && seen>0 && high>0) {
                        // Even, so that the middle stays the one of the screen.
                        int w=2*(int)Math.ceil(row.width*.5f);
                        pose.pushMatrix();
                        pose.translate(middle-w*.5f,even(y-4*(1-seen),unit));
                        TrackerGlass.sheet(pose,w,(int)high,radius.value,opacity*seen,false);
                        pose.popMatrix();
                    }
                    y+=takes(row);
                }
                g.nextStratum();
            }
            pen.clear();
            float y=top;
            for (int i=0;i<rows.size();i++) {
                var row=rows.get(i);
                if (y-top>=limit) break;
                float seen=row.seen(),at=even(y-4*(1-seen),unit);
                boolean card=glass && !row.picture;
                int alpha=(int)Math.round(255*opacity*seen);
                pose.pushMatrix();
                pose.translate(middle,at+(card?EDGE:0));
                int line=0;
                if (alpha>10) for (int k=0;k<row.lines.size();k++,line+=LINE) {
                    var words=row.lines.get(k);
                    g.text(Minecraft.getInstance().font,words,-Minecraft.getInstance().font.width(words)/2,line,alpha<<24|0xffffff);
                }
                if (card && !row.lines.isEmpty()) line++;
                if (what.on(BAR)) {
                    if (!card || row.painted) sprites(g,row.boss,card || !what.on(TEXT)?line:Math.max(line,LINE),alpha);
                    else bar(row.boss,middle-W*.5f,at+EDGE+line+THICK*.5f,seen);
                }
                pose.popMatrix();
                y+=takes(row);
            }
            var shape=pen.shape();
            if (shape!=Quads.NONE) HudText.draw(g,shape,middle-W/2-2,(int)top-6,W+4,(int)(y-top)+12,opacity);
        }
        private void bar(BossEvent boss,float x,float cy,float seen) {
            int parts=PARTS[boss.getOverlay().ordinal()],color=COLORS[boss.getColor().ordinal()];
            float space=parts==1?0:parts>12?1.5f:2,step=(W+space)/parts,end=W*Math.clamp(boss.getProgress(),0f,1f);
            for (int i=0;i<parts;i++) {
                float from=i*step,to=from+step-space;
                HudText.bar(pen,x+from,x+to,cy,THICK,Quads.fade(0xffffff,.17*seen));
                if (end>from+.3f) HudText.bar(pen,x+from,x+Math.min(to,end),cy,THICK,Quads.fade(color,seen));
            }
        }
        private void sprites(GuiGraphicsExtractor g,BossEvent boss,int y,int alpha) {
            int color=boss.getColor().ordinal(),cuts=boss.getOverlay().ordinal(),tint=alpha<<24|0xffffff;
            sprite(g,BACK[color],y,W,tint);
            if (cuts>0) sprite(g,BACK_CUTS[cuts],y,W,tint);
            int w=net.minecraft.util.Mth.lerpDiscrete(boss.getProgress(),0,W);
            if (w<=0) return;
            sprite(g,FRONT[color],y,w,tint);
            if (cuts>0) sprite(g,FRONT_CUTS[cuts],y,w,tint);
        }
        private void sprite(GuiGraphicsExtractor g,Identifier picture,int y,int w,int tint) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED,picture,W,SPRITE,0,0,-W/2,y,w,SPRITE,tint);
        }
    }
    /** On whole pixels of the screen, or the letters would shimmer. */
    private static float even(float y,float unit) { return Math.round(y*unit)/unit; }

    // ---- The game ----
    private final Stack stack=new Stack();
    /** In place of the game. */
    boolean show(BossHealthOverlay bars,GuiGraphicsExtractor g) {
        if (!any()) {
            stack.clear();
            return true;
        }
        var events=(Map<?,?>)EVENTS.get(bars);
        if (events.isEmpty() && stack.rows.isEmpty()) return true;
        for (var one:events.values()) stack.show((LerpingBossEvent)one);
        int w=g.guiWidth(),h=g.guiHeight();
        stack.clock();
        float high=Math.max(STEP,stack.high()),to=below(w,h,high);
        stack.advance(room(w,h,to,high));
        stack.glide(to);
        stack.draw(g,w/2,h/3f,1,Minecraft.getInstance().getWindow().getGuiScale());
        return true;
    }

    // The widgets are drawn after the bars, so these are their places of the last frame.
    private static final int FIXED=HudPiece.FIXED.size();
    private static HudPiece piece(int i) {
        if (i>=FIXED) return PotionHud.panels().get(i-FIXED).piece;
        var piece=HudPiece.FIXED.get(i);
        // These two are only sometimes there. Their place is kept, but nobody sees it.
        if (piece==HudPiece.ENEMY && EnemyTracker.opacity()<=0 || piece==HudPiece.TOASTS && !NotificationsHud.visible()) return null;
        return piece;
    }
    private static int pieces() { return FIXED+PotionHud.panels().size(); }
    /** The first free place from the top for something of this height in the middle. */
    private float below(int w,int h,float high) {
        float top=TOP,left=w*.5f-W*.5f-PAD,right=w-left;
        for (int round=0,count=pieces();round<count;round++) {
            boolean moved=false;
            for (int i=0;i<count;i++) {
                var piece=piece(i);
                if (piece==null || !piece.shown()) continue;
                float x=piece.x(w,h),half=piece.wide(w,h)*.5f;
                if (x+half<=left || x-half>=right) continue;
                float y=piece.y(w,h),tall=piece.high(w,h)*.5f;
                if (y+tall+gap.value<=top || y-tall>=top+high) continue;
                top=y+tall+gap.value;
                moved=true;
            }
            if (!moved) break;
        }
        // With widgets down to the middle of the screen there is no good place. Then it is better not to stand before the crosshair.
        return top+STEP>h*.45f?TOP:top;
    }
    /** How wide the words may be between the widgets on the left and on the right of them. */
    private int room(int w,int h,float top,float high) {
        float middle=w*.5f,half=middle-6,least=W*.5f+PAD;
        for (int i=0,count=pieces();i<count;i++) {
            var piece=piece(i);
            if (piece==null || !piece.shown()) continue;
            float y=piece.y(w,h),tall=piece.high(w,h)*.5f;
            if (y+tall<=top || y-tall>=top+high) continue;
            float free=Math.abs(piece.x(w,h)-middle)-piece.wide(w,h)*.5f-6;
            if (free>=least) half=Math.min(half,free);
        }
        return 2*(int)(half-PAD);
    }
    @Override void switched() { if (!enabled) stack.clear(); }
    @Override void closed() {
        stack.clear();
        example=null;
        sample.clear();
    }

    // ---- The window ----
    private final Stack sample=new Stack();
    private LerpingBossEvent[] example;
    private static LerpingBossEvent boss(int id,Component name,BossEvent.BossBarColor color,BossEvent.BossBarOverlay cuts) {
        return new LerpingBossEvent(new UUID(0,id),name,1,color,cuts,false,false,false);
    }
    /** A widget comes and goes, and the bars make room for it. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!HudText.ready()) return;
        if (example==null) example=new LerpingBossEvent[]{
                boss(1,Component.literal("Ender Dragon"),BossEvent.BossBarColor.PURPLE,BossEvent.BossBarOverlay.PROGRESS),
                boss(2,Component.literal("SEASON 1").withColor(0xffaa33).append(Component.literal(" is live now").withColor(0xffffff)),BossEvent.BossBarColor.YELLOW,BossEvent.BossBarOverlay.NOTCHED_10)};
        double time=System.nanoTime()*1e-9;
        for (int i=0;i<2;i++) {
            example[i].setProgress((float)(.62+.26*Math.sin(time*.7+i*2)));
            sample.show(example[i]);
        }
        sample.clock();
        sample.advance(300);
        float s=2,tall=STAGE_H/s,card=22,high=Math.max(0,sample.high()-gap.value),free=tall-high-card-gap.value;
        float seen=HudText.smooth((float)Math.clamp(1.6*Math.sin(time*TURN/6)+.5,0,1)),at=free*.5f;
        sample.glide(time%6<3?at+card+gap.value:(tall-high)*.5f);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(TrackerDialog.W*.5f,Menu.STAGE_Y).scale(s,s);
        if (seen>0) {
            boolean light=style.light();
            pose.pushMatrix();
            pose.translate(-52,at-5*(1-seen));
            g.nextStratum();
            TrackerGlass.sheet(pose,104,(int)card,7,opacity*seen,light);
            g.nextStratum();
            widget.clear();
            HudText.bar(widget,10,17,card*.5f,7,Quads.fade(style.visibleAccent(),1));
            HudText.put(widget,"Nova Visuals",24,card*.5f+.3f,11,Quads.fade(HudPaint.ink(light),1));
            HudText.draw(g,widget.shape(),0,0,104,(int)card,opacity*seen);
            pose.popMatrix();
        }
        sample.draw(g,0,1000,opacity,1000);
        pose.popMatrix();
    }
    private static final double TURN=2*Math.PI;
    private final Quads widget=new Quads();
    @Override void previewClosed() {
        example=null;
        sample.clear();
    }
}
