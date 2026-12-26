package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/** The players of the server on one sheet of glass. Names, colors, order, header and footer are those of the server. */
final class PlayerListHud extends Panel {
    private static final int HEADS=0,NUMBER=1,OWN=2;
    private static final int PAD=6,ROW=12,BETWEEN=3,ROWS=20,LINE=9,APART=5,HEARTS=90,TOP=10;
    private static final long TICK=50_000_000L;
    private static final MethodHandle PLAYERS,LIVES;
    private static final VarHandle HEADER,FOOTER;
    private static final Identifier[] BARS=new Identifier[6];
    static {
        try {
            var lookup=MethodHandles.privateLookupIn(PlayerTabOverlay.class,MethodHandles.lookup());
            PLAYERS=lookup.findVirtual(PlayerTabOverlay.class,"getPlayerInfos",MethodType.methodType(List.class));
            LIVES=lookup.findVirtual(PlayerTabOverlay.class,"extractTablistHearts",
                    MethodType.methodType(void.class,int.class,int.class,int.class,UUID.class,GuiGraphicsExtractor.class,int.class));
            HEADER=lookup.findVarHandle(PlayerTabOverlay.class,"header",Component.class);
            FOOTER=lookup.findVarHandle(PlayerTabOverlay.class,"footer",Component.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read the list of players",e);
        }
        for (int i=0;i<BARS.length;i++) BARS[i]=Identifier.withDefaultNamespace("icon/ping_"+(i==0?"unknown":Integer.toString(i)));
    }

    private final Options show=add(new Options("show",names("Heads","Ping number","Your row"),icons(MenuIcon.PERSON,MenuIcon.PING,MenuIcon.HIGHLIGHT),true,true,true));
    private final Slider gap=add(new Slider("gap","Row spacing"," px",0,4,1,1));
    private final Slider radius=add(new Slider("radius","Corner radius"," px",2,14,8,1));

    PlayerListHud() {
        super("player_list","Player list",MenuIcon.PLAYER_LIST,
                "Show the list of players on widget glass while you hold its key. Names, colors and texts of the server stay the same.",
                "tab list players ping online header footer таб список гравців гравці пінг онлайн сервер игроки");
    }

    /** One player, measured. */
    private static final class Entry {
        UUID id;
        PlayerSkin skin;
        boolean hat,own,watching;
        FormattedCharSequence name,score;
        int nameW,scoreW,points,ping;
        String number;
        int numberW;
    }
    /** Everything of one tick. A frame only draws it. */
    private static final class Sheet {
        final ArrayList<Entry> entries=new ArrayList<>();
        List<FormattedCharSequence> header=List.of(),footer=List.of();
        boolean heads,number,hearts;
        int gap,nameW,scoreW,pingW,column,columns,rows,w,h;
        PlayerTabOverlay list;

        /** The sizes of the columns and of the whole sheet. */
        void measure() {
            var font=Minecraft.getInstance().font;
            pingW=number?font.width("000"):10;
            for (var e:entries) {
                nameW=Math.max(nameW,e.nameW);
                scoreW=Math.max(scoreW,e.scoreW);
                if (number) pingW=Math.max(pingW,e.numberW);
            }
            if (hearts) scoreW=HEARTS;
            int n=Math.max(1,entries.size());
            columns=(n+ROWS-1)/ROWS;
            rows=(n+columns-1)/columns;
            column=Math.max(96,3+(heads?11:0)+nameW+(scoreW>0?7+scoreW:0)+9+pingW+4);
            w=columns*column+(columns-1)*BETWEEN;
            for (var line:header) w=Math.max(w,font.width(line)+4);
            for (var line:footer) w=Math.max(w,font.width(line)+4);
            w+=2*PAD;
            h=2*PAD+rows*(ROW+gap)-gap+high(header)+high(footer);
        }
        static int high(List<FormattedCharSequence> lines) { return lines.isEmpty()?0:lines.size()*LINE+APART; }
    }

    // ---- The game ----
    private Sheet sheet;
    private long measured,drawn;
    private int revision=-1;
    private float seen;

    /** The key is held, and the game wants to draw its own list. */
    boolean show(PlayerTabOverlay list,GuiGraphicsExtractor g,Scoreboard scoreboard,Objective objective) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.getConnection()==null) return false;
        long now=System.nanoTime();
        int settings=settings();
        if (sheet==null || sheet.list!=list || revision!=settings || now-measured>=TICK) {
            sheet=read(mc,list,scoreboard,objective,g.guiWidth());
            measured=now;
            revision=settings;
        }
        advance(true);
        place(g,sheet);
        return true;
    }
    /** After the key the list fades out. */
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        if (seen==0 || Minecraft.getInstance().options.keyPlayerList.isDown()) return;
        advance(false);
        if (seen>0 && sheet!=null) place(g,sheet);
        else forget();
    }
    private void advance(boolean on) {
        long now=System.nanoTime();
        double dt=(now-drawn)*1e-9;
        drawn=now;
        // A list that has not been drawn for a while begins anew.
        if (dt>.25) {
            seen=0;
            dt=0;
        }
        seen=HudText.toward(seen,on,dt,.15,.15);
    }
    private void forget() {
        sheet=null;
        seen=0;
    }
    private int settings() { return (show.on(HEADS)?1:0)|(show.on(NUMBER)?2:0)|(show.on(OWN)?4:0)|gap.value<<3; }

    private Sheet read(Minecraft mc,PlayerTabOverlay list,Scoreboard scoreboard,Objective objective,int width) {
        var s=new Sheet();
        s.list=list;
        s.heads=show.on(HEADS);
        s.number=show.on(NUMBER);
        s.gap=gap.value;
        s.hearts=objective!=null && objective.getRenderType()==ObjectiveCriteria.RenderType.HEARTS;
        var font=mc.font;
        for (var one:players(list)) {
            var player=(PlayerInfo)one;
            var profile=player.getProfile();
            var e=new Entry();
            e.id=profile.id();
            e.skin=player.getSkin();
            e.hat=player.showHat();
            e.own=show.on(OWN) && e.id.equals(mc.player.getUUID());
            e.watching=player.getGameMode()==GameType.SPECTATOR;
            e.name=list.getNameForDisplay(player).getVisualOrderText();
            e.nameW=font.width(e.name);
            if (objective!=null && !e.watching) {
                var score=scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(profile),objective);
                if (score!=null) e.points=score.value();
                if (score!=null && !s.hearts) {
                    e.score=score.formatValue(objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT)).getVisualOrderText();
                    e.scoreW=font.width(e.score);
                }
            }
            ping(e,player.getLatency());
            s.entries.add(e);
        }
        s.header=lines((Component)HEADER.get(list),width);
        s.footer=lines((Component)FOOTER.get(list),width);
        s.measure();
        return s;
    }
    private static List<?> players(PlayerTabOverlay list) {
        try { return (List<?>)PLAYERS.invokeExact(list); }
        catch (Throwable e) { throw new IllegalStateException("Cannot read the players",e); }
    }
    private static List<FormattedCharSequence> lines(Component text,int width) {
        return text==null?List.of():Minecraft.getInstance().font.split(Panels.NAME_PROTECT.mask(NameProtect.TAB,text),Math.max(100,width-50));
    }
    private static void ping(Entry e,int ping) {
        e.ping=ping;
        e.number=ping<0?"-":Integer.toString(Math.min(ping,9999));
        e.numberW=Minecraft.getInstance().font.width(e.number);
    }

    /** At the place of the list of the game. What does not fit on the screen becomes smaller. */
    private void place(GuiGraphicsExtractor g,Sheet s) {
        float top=top(g.guiWidth(),g.guiHeight(),s.w*.5f);
        float shown=HudText.smooth(seen),scale=Math.min(1,Math.min((g.guiWidth()-12f)/s.w,(g.guiHeight()-top-TOP)/s.h));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(Math.round((g.guiWidth()-s.w*scale)*.5f),top-4*(1-shown)).scale(scale,scale);
        draw(g,s,shown);
        pose.popMatrix();
    }

    /** Below the widgets that hang in the middle of the upper edge, such as the watermark. */
    private static float top(int w,int h,float half) {
        float top=TOP;
        // The second round finds what stands right below the first one.
        for (int turn=0;turn<2;turn++) for (int i=0;i<HudPiece.FIXED.size();i++) {
            var piece=HudPiece.FIXED.get(i);
            if (piece!=HudPiece.WATERMARK && piece!=HudPiece.MEDIA && piece!=HudPiece.COOLDOWNS || !piece.shown()) continue;
            float high=piece.high(w,h)*.5f,y=piece.y(w,h);
            if (y-high<top+4 && y+high<h*.3f && Math.abs(piece.x(w,h)-w*.5f)<half+piece.wide(w,h)*.5f) top=Math.max(top,y+high+5);
        }
        return Math.round(top);
    }

    private void draw(GuiGraphicsExtractor g,Sheet s,double opacity) {
        int alpha=(int)Math.round(255*opacity);
        // The font takes an almost invisible color for a solid one.
        if (alpha<8) return;
        var font=Minecraft.getInstance().font;
        var pose=g.pose();
        int white=alpha<<24|0xffffff,tile=(int)Math.round(15*opacity)<<24|0xffffff,own=(int)Math.round(46*opacity)<<24|accent();
        g.nextStratum();
        // The colors of a server are made for a dark ground.
        TrackerGlass.sheet(pose,s.w,s.h,radius.value,opacity,false);
        g.nextStratum();
        int left=(s.w-s.columns*s.column-(s.columns-1)*BETWEEN)/2,top=PAD+Sheet.high(s.header);
        for (int i=0;i<s.entries.size();i++)
            TrackerGlass.tile(pose,left+i/s.rows*(s.column+BETWEEN),top+i%s.rows*(ROW+s.gap),s.column,ROW,false,s.entries.get(i).own?own:tile);
        g.nextStratum();
        write(g,s.header,s.w,PAD,white);
        for (int i=0;i<s.entries.size();i++) {
            var e=s.entries.get(i);
            int x=left+i/s.rows*(s.column+BETWEEN),y=top+i%s.rows*(ROW+s.gap),end=x+s.column-4,at=x+3;
            if (s.heads) {
                PlayerFaceExtractor.extractRenderState(g,e.skin.body().texturePath(),at,y+2,8,e.hat,false,white);
                at+=11;
            }
            g.text(font,e.name,at,y+2,e.watching?alpha*9/16<<24|0xffffff:white);
            if (s.number) g.text(font,e.number,end-e.numberW,y+2,alpha<<24|(e.ping>=300?HudPaint.warning(false):HudPaint.dim(false)));
            else g.blitSprite(RenderPipelines.GUI_TEXTURED,BARS[bars(e.ping)],end-10,y+2,10,8,white);
            int right=end-s.pingW-7;
            if (e.score!=null) g.text(font,e.score,right-e.scoreW,y+2,white);
            // The hearts of the game know no opacity.
            else if (s.hearts && !e.watching && opacity>.9) hearts(s.list,y+1,right-HEARTS,right,e,g);
        }
        write(g,s.footer,s.w,s.h-PAD-s.footer.size()*LINE,white);
    }
    private static void write(GuiGraphicsExtractor g,List<FormattedCharSequence> lines,int width,int y,int color) {
        var font=Minecraft.getInstance().font;
        for (int i=0;i<lines.size();i++) {
            var line=lines.get(i);
            g.text(font,line,(width-font.width(line))/2,y+i*LINE,color);
        }
    }
    private static void hearts(PlayerTabOverlay list,int y,int left,int right,Entry e,GuiGraphicsExtractor g) {
        try { LIVES.invokeExact(list,y,left,right,e.id,g,e.points); }
        catch (Throwable t) { throw new IllegalStateException("Cannot draw the hearts",t); }
    }
    private static int bars(int ping) { return ping<0?0:ping<150?5:ping<300?4:ping<600?3:ping<1000?2:1; }
    /** The glass is dark in both themes, and so the accent is the one for dark. */
    private static int accent() {
        var style=HudSettings.style();
        return (style.light()?style.accent():style.visibleAccent())&0xffffff;
    }

    // ---- The window ----
    private static final String[] NAMES={"Steve","Alex","Nova","Kai","Zuri","Makena"};
    private static final int[] PINGS={24,48,12,87,336,61};
    private Sheet sample;
    private int sampled=-1;
    private long second;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime()/1_500_000_000L;
        int settings=settings();
        if (sample==null || sampled!=settings || second!=now) {
            sampled=settings;
            second=now;
            sample=sample(now);
        }
        float s=Math.min(3,Math.min(650f/sample.w,(STAGE_H-16f)/sample.h));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((TrackerDialog.W-sample.w*s)*.5f,Menu.STAGE_Y+(STAGE_H-sample.h*s)*.5f).scale(s,s);
        draw(g,sample,opacity);
        pose.popMatrix();
    }
    /** Six players whose connection changes a little. */
    private Sheet sample(long turn) {
        var s=new Sheet();
        s.heads=show.on(HEADS);
        s.number=show.on(NUMBER);
        s.gap=gap.value;
        var font=Minecraft.getInstance().font;
        for (int i=0;i<NAMES.length;i++) {
            var e=new Entry();
            e.id=new UUID(0,i);
            e.skin=DefaultPlayerSkin.get(e.id);
            e.hat=true;
            e.own=show.on(OWN) && i==2;
            e.name=Component.literal(NAMES[i]).getVisualOrderText();
            e.nameW=font.width(e.name);
            ping(e,PINGS[i]+(int)Math.floorMod(turn*7+i*5,9L));
            s.entries.add(e);
        }
        s.measure();
        // Two short columns fill the wide stage better than one.
        s.columns=2;
        s.rows=3;
        s.w=2*s.column+BETWEEN+2*PAD;
        s.h=2*PAD+3*(ROW+s.gap)-s.gap;
        return s;
    }
    @Override void previewClosed() { sample=null; }
    @Override void switched() { if (!enabled) forget(); }
    @Override void closed() {
        forget();
        sample=null;
    }
}
