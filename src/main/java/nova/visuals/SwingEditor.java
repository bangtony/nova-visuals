package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.input.KeyEvent;
import nova.visuals.Hands3d.Keyframe;
import nova.visuals.Hands3d.SwingPreset;

/** The editor and the item renderer share immutable settings. A drag is one undo action. */
final class SwingEditor {
    // Three columns: the swings, the preview with its two frames, the curve.
    static final int W=1512,H=924,PX=372,PY=Menu.STAGE_Y,PW=740,PH=389,LX=32,LW=300,RX=1140,RW=340,LINE=352;
    static final int PLAY=22,TIME=23,BACK=24,DURATION=25,START=26,END=27,
            NAME=28,ADD=29,POINT=30,SLIDER=40,ZERO=50,LOAD=60,DELETE=70,UNDO=80,REDO=81,CURVE=82,
            RESET=TrailPanel.RESET,CLOSE=TrackerDialog.CLOSE;
    static final int STYLES=10,ROW=48,ROW_H=44,SAVED=3,FIELD_Y=864,FIELD_W=236,ADD_X=276,ADD_W=56;
    static final int BAR=541,LEFT=462,RIGHT=1000,FRAMES_Y=624,FRAMES_W=360,HEADINGS=690;
    static final int BACK_Y=448,DURATION_Y=500,RESET_X=W-TrackerDialog.W+TrailPanel.RESET_X,UNDO_X=RESET_X-182,REDO_X=RESET_X-116;
    /** The box of the curve and the part of it that is the graph, which reaches from -0.5 to 1.5. */
    static final int CY=PY,CH=300,GX=24,GY=20,GW=RW-2*GX,GH=CH-2*GY;
    final Toggle returning=new Toggle(false);
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }
    private static final String PREFIX="hands_3d.editor.";
    private final Hands3d owner;
    record Entry(String name,int style,SwingPreset preset) {}
    record State(int style,SwingPreset preset,List<Entry> entries,String name) {}
    private final ArrayDeque<State> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private List<Entry> entries=List.of();
    volatile SwingPreset active=Hands3d.PRESETS[6];
    String name="";
    boolean typing,paused;
    int frame,step,offset,drag=-1;
    float phase;
    private long previous;
    private double grabX,grabY;
    SwingEditor(Hands3d owner) { this.owner=owner; }
    int style() { return owner.swingStyle.value; }
    float seconds() { return style()==1?ComboSwing.SECONDS*active.speed():.30f*active.speed(); }
    float comboSpeed() { return 1f/active.speed(); }
    int count() { return entries.size(); }
    Entry entry(int row) { return entries.get(offset+row); }
    private static SwingPreset base(int i) {
        if(i>1) return Hands3d.PRESETS[i];
        var p=Hands3d.PRESETS[6];
        return new SwingPreset(.33f,.33f,.67f,.67f,true,p.from(),p.to(),1);
    }
    void open() {
        step=frame=0; phase=0; previous=System.nanoTime(); paused=typing=false; drag=-1;
    }
    void advance(int hot) {
        long now=System.nanoTime();
        if(returning.isOn()!=active.back()) returning.flip();
        if(returning.advance(Math.min(.06,(now-previous)*1e-9),hot==BACK)) Panel.revision++;
        // The frame that is being changed stays in sight.
        if(drag>=SLIDER && drag<SLIDER+9) phase=framePhase();
        else if(!paused) {
            phase+=Math.min(.06f,(now-previous)*1e-9f)/seconds();
            if(phase>=1) { phase-=1; step=(step+1)%2; }
        }
        previous=now;
    }
    /** Whether the preview shows a frame as it is and not the swing. */
    boolean still() { return paused || drag>=SLIDER && drag<SLIDER+9; }
    private float framePhase() { return frame==0?0:active.back()?.5f:1; }
    /** Vanilla and Combo have no curve and no frames. */
    boolean free() { return style()>1; }
    /** How far the item is on its curve at a moment of the swing. */
    static float way(SwingPreset p,float s) { return p.back()?1-Math.abs(2*s-1):s; }
    /** What the reset of a value gives. */
    float original(int i) { return values(frame==0?base(style()).from():base(style()).to())[i]; }
    static float[] values(Keyframe k) {
        return new float[]{k.ax(),k.ay(),k.az(),k.mx(),k.my(),k.mz(),k.rx(),k.ry(),k.rz()};
    }
    private static Keyframe key(float[] v,int n) {
        return new Keyframe(v[n],v[n+1],v[n+2],v[n+3],v[n+4],v[n+5],v[n+6],v[n+7],v[n+8]);
    }
    private static String encode(SwingPreset p) {
        var b=new StringBuilder();
        for(float x:values(p.from())) b.append(x).append(',');
        for(float x:values(p.to())) b.append(x).append(',');
        return b.append(p.x1()).append(',').append(p.y1()).append(',').append(p.x2()).append(',').append(p.y2())
                .append(',').append(p.back()?1:0).append(',').append(p.speed()).toString();
    }
    private static SwingPreset decode(String text,int style) {
        if(text==null) return base(style);
        try {
            String[] parts=text.split(",");
            if(parts.length!=24) return base(style);
            float[] a=new float[24];
            for(int i=0;i<24;i++) {
                a[i]=Float.parseFloat(parts[i]);
                if(!Float.isFinite(a[i]) || Math.abs(a[i])>360) return base(style);
                if(i<18) a[i]=Math.clamp(a[i],-limit(i%9),limit(i%9));
            }
            return new SwingPreset(clamp(a[18]),Math.clamp(a[19],-.5f,1.5f),clamp(a[20]),Math.clamp(a[21],-.5f,1.5f),
                    a[22]!=0,key(a,0),key(a,9),Math.clamp(a[23],.5f,4f));
        } catch(NumberFormatException e) { return base(style); }
    }
    void load(Properties p) {
        active=decode(p.getProperty(PREFIX+"current"),style());
        if (p.getProperty(PREFIX+"current")==null && style()!=0) {
            float rate=Panel.number(p,"hands_3d.speed",100,50,200)*.01f;
            float duration=Math.clamp(active.speed()/rate,.5f,4f);
            active=new SwingPreset(active.x1(),active.y1(),active.x2(),active.y2(),active.back(),active.from(),active.to(),duration);
        }
        var list=new ArrayList<Entry>();
        for(int i=0;i<64;i++) {
            String k=PREFIX+i+".",label=p.getProperty(k+"name");
            if(label==null) break;
            int mode=Panel.number(p,k+"style",2,0,9);
            list.add(new Entry(label,mode,decode(p.getProperty(k+"data"),mode)));
        }
        entries=List.copyOf(list); offset=0; undo.clear(); redo.clear();
    }
    void save(Properties p) {
        p.setProperty(PREFIX+"current",encode(active));
        for(int i=0;i<entries.size();i++) {
            Entry item=entries.get(i);
            String k=PREFIX+i+".";
            p.setProperty(k+"name",item.name);
            p.setProperty(k+"style",Integer.toString(item.style));
            p.setProperty(k+"data",encode(item.preset));
        }
        p.remove(PREFIX+entries.size()+".name");
    }
    private State state() { return new State(style(),active,entries,name); }
    private void checkpoint() {
        if(undo.size()==64) undo.removeFirst();
        undo.addLast(state()); redo.clear();
    }
    private void restore(boolean forward) {
        var src=forward?redo:undo;
        if(src.isEmpty()) return;
        (forward?undo:redo).addLast(state());
        var s=src.removeLast();
        entries=s.entries; name=s.name; offset=0;
        select(s.style,s.preset);
    }
    private void select(int style,SwingPreset p) {
        owner.swingStyle.value=style;
        active=p; step=0; phase=0; paused=false;
        changed();
    }
    private void changed() { Panel.revision++; HudSettings.save(); }
    /** The wheel moves the list of the own swings, and a slider by its smallest step. */
    void scroll(double dy,int hot) {
        int sign=(int)Math.signum(dy);
        if(sign==0 || drag>=0) return;
        if(hot==DURATION && style()!=0 || free() && hot>=SLIDER && hot<SLIDER+9) {
            var before=active;
            int i=hot-SLIDER;
            if(hot==DURATION) duration(active.speed()+sign*.05f);
            else set(i,values(frame==0?active.from():active.to())[i]+sign*(i>=6?1:.01f),false);
            if(!before.equals(active)) {
                var after=active;
                active=before; checkpoint(); active=after;
                changed();
            }
            return;
        }
        offset=Math.clamp(offset-sign,0,Math.max(0,count()-SAVED));
        Panel.revision++;
    }
    static float limit(int i) { return i>=6?360:2; }
    private static float clamp(double x) { return (float)Math.clamp(x,0.,1.); }
    static int cx(float x) { return GX+Math.round(x*GW); }
    static int cy(float y) { return GY+Math.round((1.5f-y)*GH/2); }
    static int styleY(int i) { return 166+ROW*i; }
    static int savedY(int i) { return 690+ROW*i; }
    /** The columns of the pivot, the offset and the rotation. */
    static int groupX(int group) { return group==0?PX:group==1?PX+380:RX; }
    static int groupW(int group) { return group==2?RW:360; }
    /** The names of the axes, their sliders are below. */
    static int axisY(int i) { return 734+64*(i%3); }
    static final int TRACK=27;
    private static boolean in(double x,double y,int cx,int cy,int w,int h) { return Math.abs(x-cx)<=w*.5 && Math.abs(y-cy)<=h*.5; }
    int hit(double x,double y) {
        if(x<0 || x>W || y<0 || y>H) return -1;
        if(y<TrackerDialog.HEADER) {
            if(in(x,y,W-49,46,60,60)) return CLOSE;
            if(in(x,y,RESET_X,46,120,50)) return RESET;
            if(in(x,y,UNDO_X,46,56,50)) return canUndo()?UNDO:-1;
            if(in(x,y,REDO_X,46,56,50)) return canRedo()?REDO:-1;
            return TrackerDialog.MOVE;
        }
        if(x>=LX && x<LX+LW) {
            for(int i=0;i<STYLES;i++) if(Math.abs(y-styleY(i))<=ROW_H/2) return i;
            for(int i=0;i<SAVED && i+offset<count();i++) if(Math.abs(y-savedY(i))<=ROW_H/2) return x>=LX+LW-48?DELETE+i:LOAD+i;
            if(Math.abs(y-FIELD_Y)<=28) return x<LX+FIELD_W?NAME:x>=ADD_X?ADD:-1;
            return -1;
        }
        if(in(x,y,PX+30,BAR,60,60)) return PLAY;
        if(x>=LEFT-14 && x<=RIGHT+14 && Math.abs(y-BAR)<=24) return TIME;
        if(x>=RX && x<=RX+RW && Math.abs(y-DURATION_Y-TRACK/2)<=32) return style()==0?-1:DURATION;
        if(!free()) return -1;
        if(x>=PX && x<PX+FRAMES_W && Math.abs(y-FRAMES_Y)<=34) return START+Menu.segmentAt(x,PX,FRAMES_W,2);
        if(x>=RX && x<=RX+RW) {
            if(y>=CY && y<=CY+CH) {
                double a=Math.hypot(x-RX-cx(active.x1()),y-CY-cy(active.y1()));
                double b=Math.hypot(x-RX-cx(active.x2()),y-CY-cy(active.y2()));
                return Math.min(a,b)>36?CURVE:a<b?POINT:POINT+1;
            }
            if(Math.abs(y-BACK_Y)<=26) return BACK;
        }
        for(int i=0;i<9;i++) {
            int left=groupX(i/3),top=axisY(i);
            if(x<left-12 || x>left+groupW(i/3)+12) continue;
            if(Math.abs(y-top-TRACK)<=15) return SLIDER+i;
            if(Math.abs(y-top)<=17 && x<left+80) return ZERO+i;
        }
        return -1;
    }
    void press(int id,double x,double y,boolean shift) {
        typing=id==NAME;
        Panel.revision++;
        if(id<0 || typing || id==CURVE) return;
        if(id==UNDO || id==REDO) { restore(id==REDO); return; }
        if(id==PLAY) { paused=!paused; return; }
        if(id==START || id==END) { frame=id-START; phase=framePhase(); paused=true; return; }
        if(id==ADD) { store(); return; }
        if(id!=TIME) checkpoint();
        if(id<10 || id==RESET) {
            int n=id==RESET?style():id;
            name="";select(n,base(n));return;
        }
        if(id>=LOAD && id<DELETE) {
            var v=entry(id-LOAD);name=v.name;select(v.style,v.preset);return;
        }
        if(id>=ZERO && id<ZERO+9) { set(id-ZERO,original(id-ZERO),shift);changed();return; }
        if(id>=DELETE && id<DELETE+3) {
            var list=new ArrayList<>(entries);
            list.remove(offset+id-DELETE); entries=List.copyOf(list);
            offset=Math.clamp(offset,0,Math.max(0,count()-SAVED));
            changed();return;
        }
        var p=active;
        if(id==BACK) {
            active=new SwingPreset(p.x1(),p.y1(),p.x2(),p.y2(),!p.back(),p.from(),p.to(),p.speed());
            changed(); return;
        }
        drag=id;
        // A point is moved from where it was taken, it does not jump under the cursor.
        if(id==POINT || id==POINT+1) {
            grabX=x-RX-cx(id==POINT?p.x1():p.x2()); grabY=y-CY-cy(id==POINT?p.y1():p.y2());
            return;
        }
        move(x,y,shift);
    }
    void move(double x,double y,boolean shift) {
        if(drag<0) return;
        if(drag==TIME) { paused=true;phase=clamp((x-LEFT)/(RIGHT-LEFT));return; }
        if(drag==DURATION) duration(.5f+3.5f*clamp((x-RX)/RW));
        else if(drag==POINT || drag==POINT+1) {
            var p=active;
            float u=clamp((x-RX-grabX-GX)/GW),v=1.5f-2*clamp((y-CY-grabY-GY)/GH);
            // The two lines where a curve usually rests are easy to meet.
            if(!shift && Math.abs(v)<.04f) v=0;
            if(!shift && Math.abs(v-1)<.04f) v=1;
            boolean one=drag==POINT;
            active=new SwingPreset(one?u:p.x1(),one?v:p.y1(),one?p.x2():u,one?p.y2():v,p.back(),p.from(),p.to(),p.speed());
        } else if(drag>=SLIDER && drag<SLIDER+9) {
            int i=drag-SLIDER;
            set(i,(clamp((x-groupX(i/3))/groupW(i/3))*2-1)*limit(i),shift);
        }
    }
    private void duration(float seconds) {
        var p=active;
        active=new SwingPreset(p.x1(),p.y1(),p.x2(),p.y2(),p.back(),p.from(),p.to(),Math.clamp(Math.round(seconds*20)/20f,.5f,4f));
        Panel.revision++;
    }
    /** One number of the frame that is shown, or of both. */
    private void set(int i,float v,boolean both) {
        var p=active;
        v=Math.clamp(i>=6?Math.round(v):Math.round(v*100)*.01f,-limit(i),limit(i));
        float[] f=values(p.from()),t=values(p.to());
        if(frame==0 || both) f[i]=v;
        if(frame==1 || both) t[i]=v;
        active=new SwingPreset(p.x1(),p.y1(),p.x2(),p.y2(),p.back(),key(f,0),key(t,0),p.speed());
        Panel.revision++;
    }
    void release() {
        if(drag>=0 && drag!=TIME) changed();
        drag=-1;
    }
    private void store() {
        String label=name.strip();
        if(label.isEmpty()) { typing=true; return; }
        var list=new ArrayList<>(entries);
        list.removeIf(v->v.name.equalsIgnoreCase(label));
        if(list.size()>=64) return;
        checkpoint(); list.add(0,new Entry(label,style(),active));
        entries=List.copyOf(list);offset=0;name="";typing=false;changed();
    }
    void type(String s) {
        if(typing && name.codePointCount(0,name.length())<19) { name+=s;Panel.revision++; }
    }
    boolean key(KeyEvent k) {
        int code=k.key();
        if(k.hasControlDownWithQuirk() && (code==InputConstants.KEY_Z || code==InputConstants.KEY_Y)) {
            restore(code==InputConstants.KEY_Y || k.hasShiftDown());return true;
        }
        if(!typing) return false;
        if(code==InputConstants.KEY_ESCAPE) typing=false;
        if(code==InputConstants.KEY_BACKSPACE && !name.isEmpty()) name=name.substring(0,name.offsetByCodePoints(name.length(),-1));
        if(code==InputConstants.KEY_RETURN) store();
        Panel.revision++;return true;
    }
}
