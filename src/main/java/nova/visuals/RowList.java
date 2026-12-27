package nova.visuals;

import java.util.List;

/**
 * The list of a window that is put together from parts, in the place of the stage: a heading with a button, then rows with
 * an icon, two lines, a value and small buttons at the end. It scrolls by whole rows. All texts are translated already,
 * because most of them are names.
 */
final class RowList {
    /** One small button at the end of a row. */
    record Tool(MenuIcon icon,boolean on,boolean warning) {
        Tool(MenuIcon icon) { this(icon,false,false); }
    }
    /** Without a color the icon is quiet, and has the accent on a chosen row. Null leaves the value or the button away. */
    record Row(MenuIcon icon,int color,String title,String note,String value,String button,boolean chosen,boolean pale,List<Tool> tools) {}
    record View(String title,MenuIcon buttonIcon,String button,boolean on,List<Row> rows,MenuIcon emptyIcon,String empty,String hint) {}

    static final int HEAD=62,ROW=60,STEP=66,X=32,W=696;
    private static final int TOOL=46,BUTTON=112,TOP=Menu.STAGE_Y+HEAD,CHOICE=236,PARTS=6;
    /** The place of the button above the list. The rows follow, each with its own buttons. */
    private static final int CHANGE=0,ROWS=1;
    private static final long PAUSE=100_000_000L;

    /** The window has room for the rows that are there, within these limits. */
    private final int least,limit;
    private int most;
    private int from;
    private View shown;
    private long looked;
    private int seen=-1;

    RowList(int least,int limit) {
        this.least=most=least;
        this.limit=limit;
    }

    int height() { return HEAD+most*STEP-(STEP-ROW); }
    private int count() { return shown==null?0:shown.rows.size(); }
    private int left() { return Math.max(0,count()-most); }
    void rest() {
        shown=null;
        from=0;
        seen=-1;
    }

    /** Ten times a second, and at once after a click. */
    boolean due(long now,int revision) {
        if (shown!=null && seen==revision && now-looked<PAUSE) return false;
        looked=now;
        seen=revision;
        return true;
    }
    /** True when the window has to be painted again. */
    boolean show(View next) {
        if (next.equals(shown)) return false;
        shown=next;
        most=Math.clamp(next.rows.size(),least,limit);
        from=Math.clamp(from,0,left());
        return true;
    }
    void reveal(int row) {
        if (row>=0) from=Math.clamp(from,Math.max(0,row-most+1),row);
    }
    boolean wheel(double turn) {
        int next=Math.clamp(from-(int)Math.signum(turn),0,left());
        if (next==from) return false;
        from=next;
        return true;
    }

    // ---- The mouse, in the coordinates of the window ----
    static boolean over(double y,int height) { return y>=Menu.STAGE_Y && y<=Menu.STAGE_Y+height; }
    private int right() { return X+W-(left()>0?18:0); }
    int hit(double x,double y) {
        if (shown==null || x<X || x>right()) return -1;
        if (shown.button!=null && Math.abs(y-(Menu.STAGE_Y+24))<=24 && x>=X+W-CHOICE) return CHANGE;
        int i=(int)Math.floor((y-TOP)/STEP);
        if (i<0 || i>=most || from+i>=count() || y-TOP-i*STEP>ROW) return -1;
        int tools=shown.rows.get(from+i).tools.size(),tool=(int)Math.floor((x-(right()-10-tools*TOOL))/TOOL);
        return ROWS+i*PARTS+(tool>=0 && tool<tools?1+tool:0);
    }
    /** The row in the whole list, or -1 for the button above it. */
    int row(int place) { return place==CHANGE?-1:from+(place-ROWS)/PARTS; }
    /** 0 for the row itself, then its buttons from 1. */
    int tool(int place) { return place==CHANGE?0:(place-ROWS)%PARTS; }

    // ---- The picture ----
    void paint(Menu m,int hover) {
        if (shown==null) return;
        int line=Menu.STAGE_Y+24,wide=right()-X;
        boolean choice=shown.button!=null;
        write(m,shown.title,X+4,line,23,Menu.SEMIBOLD,m.secondary,W-8-(choice?CHOICE+20:0));
        if (choice) {
            int x=X+W-CHOICE;
            boolean over=hover==CHANGE;
            m.box(x,line-24,CHOICE,48,16,over?m.hotTile():m.tile());
            if (shown.on) m.chosen(x,line-24,CHOICE,48,16);
            m.zone(x,line-24,CHOICE,48);
            shown.buttonIcon.draw(m.g,x+28,line,26,shown.on?m.gearColor(over):over?m.text:m.secondary);
            write(m,shown.button,x+52,line,21,Menu.SEMIBOLD,over || shown.on?m.text:m.secondary,CHOICE-66);
        }
        if (count()==0) {
            int h=most*STEP-(STEP-ROW),cy=TOP+h/2;
            m.box(X,TOP,W,h,22,m.tile());
            m.zone(X,TOP,W,h);
            shown.emptyIcon.draw(m.g,X+W/2,cy-46,46,m.muted);
            m.centeredControl(shown.empty,X+W/2,cy+8,25,m.text,W-60);
            m.centeredControl(shown.hint,X+W/2,cy+46,20,m.secondary,W-60);
            return;
        }
        for (int i=0;i<most && from+i<count();i++) row(m,shown.rows.get(from+i),TOP+i*STEP,wide,hover-ROWS-i*PARTS);
        if (left()>0) {
            int h=most*STEP-(STEP-ROW),bar=Math.max(44,h*most/count());
            m.box(X+W-7,TOP,7,h,3,m.tile());
            m.box(X+W-7,TOP+(h-bar)*from/left(),7,bar,3,m.style.visibleAccent());
        }
    }
    private void row(Menu m,Row r,int y,int wide,int part) {
        boolean over=part>=0 && part<PARTS;
        int cy=y+ROW/2,end=X+wide-10;
        m.box(X,y,wide,ROW,18,over?m.hotTile():m.tile());
        if (r.chosen) m.chosen(X,y,wide,ROW,18);
        m.zone(X,y,wide,ROW);
        for (int i=r.tools.size()-1;i>=0;i--) {
            var tool=r.tools.get(i);
            end-=TOOL;
            boolean aimed=part==i+1;
            if (aimed) m.box(end+2,cy-21,42,42,14,m.light?0xcfd5e6:0x414149);
            m.zone(end,cy-23,TOOL,46);
            tool.icon.draw(m.g,end+TOOL/2,cy,25,tool.warning?HudPaint.warning(m.light):tool.on?m.gearColor(aimed):aimed?m.text:m.secondary);
        }
        if (r.button!=null) {
            end-=BUTTON;
            m.chosen(end,cy-19,BUTTON-4,38,14);
            m.centeredControl(r.button,end+BUTTON/2-2,cy,20,m.gearColor(over),BUTTON-20);
            end-=8;
        }
        int quiet=r.pale?m.muted:m.secondary;
        if (r.value!=null) {
            var font=HudPaint.font(Menu.SEMIBOLD,21,r.value);
            end-=(int)Math.ceil(HudPaint.width(m.g,font,r.value))+10;
            HudPaint.text(m.g,font,r.value,r.color!=0 && !r.pale?r.color:r.pale?m.muted:m.text,end,cy);
        }
        r.icon.draw(m.g,X+34,cy,30,r.pale?m.muted:r.color!=0?r.color:r.chosen?m.gearColor(over):m.secondary);
        int left=X+66,room=end-left-12;
        write(m,r.title,left,cy-(r.note==null?0:12),23,Menu.SEMIBOLD,r.pale?m.secondary:m.text,room);
        if (r.note!=null) write(m,r.note,left,cy+15,17,Menu.MEDIUM,quiet,room);
    }
    /** A little smaller when it is too long, and only then with dots at its end. */
    private static void write(Menu m,String words,int x,int cy,int size,java.awt.Font face,int ink,int room) {
        var font=HudPaint.font(face,size,words);
        float wide=width(m,font,words);
        if (wide>room) {
            font=font.deriveFont(size*Math.max(.84f,room/wide));
            int n=words.length();
            while (n>1 && width(m,font,n<words.length()?words.substring(0,n)+"…":words)>room) n=words.offsetByCodePoints(n,-1);
            if (n<words.length()) words=words.substring(0,n).stripTrailing()+"…";
        }
        m.plain(words,x,cy,(int)font.getSize2D(),font,ink);
    }
    /** Unlike the numbers that run, these words do not need digits of one width. */
    private static float width(Menu m,java.awt.Font font,String words) { return (float)font.getStringBounds(words,m.g.getFontRenderContext()).getWidth(); }
}
