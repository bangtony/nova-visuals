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
    static final int W=TrackerDialog.W,H=1008,PX=32,PY=Menu.STAGE_Y,PW=696,PH=304;
    static final int GX=62,GY=634,GW=636,GH=218;
    static final int PLAY=22,TIME=23,BACK=24,DURATION=25,START=26,END=27,
            NAME=28,ADD=29,POINT=30,SLIDER=40,ZERO=50,LOAD=60,DELETE=70,UNDO=80,REDO=81,
            TAB=90,GROUP=100,LESS=110,MORE=120,RESET=TrailPanel.RESET,CLOSE=TrackerDialog.CLOSE;
    static final int BAR=461,LEFT=118,RIGHT=466,TABS=550,FIRST=650,ROW=96,DURATION_Y=955;
    final Toggle returning=new Toggle(false);
    int tab,group;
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
    SwingEditor(Hands3d owner) { this.owner=owner; }
    int style() { return owner.swingStyle.value; }
    float seconds() { return style()==1?.52f*active.speed():.30f*active.speed(); }
    float comboSpeed() { return 1f/active.speed(); }
    int count() { return entries.size(); }
    Entry entry(int row) { return entries.get(offset+row); }
    private static SwingPreset base(int i) {
        if(i>1) return Hands3d.PRESETS[i];
        var p=Hands3d.PRESETS[6];
        return new SwingPreset(.33f,.33f,.67f,.67f,true,p.from(),p.to(),1);
    }
    void open() {
        step=frame=tab=group=0; phase=0; previous=System.nanoTime(); paused=typing=false; drag=-1;
    }
    void advance(int hot) {
        long now=System.nanoTime();
        if(tab==1 && style()>1) {
            if(returning.isOn()!=active.back()) returning.flip();
            if(returning.advance(Math.min(.06,(now-previous)*1e-9),hot==BACK)) Panel.revision++;
        }
        if(!paused) {
            phase+=Math.min(.06f,(now-previous)*1e-9f)/seconds();
            if(phase>=1) { phase-=1; step=(step+1)%3; }
        }
        previous=now;
    }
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
    void scroll(double dy) {
        if(tab!=3) return;
        offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,count()-3));
        Panel.revision++;
    }
    static float limit(int i) { return i>=6?360:2; }
    private static float clamp(double x) { return (float)Math.clamp(x,0.,1.); }
    static int sy(int i) { return 822+64*(i%3); }
    static int cx(float x) { return GX+Math.round(x*GW); }
    static int cy(float y) { return GY+Math.round((1.5f-y)*GH/2); }
    static int row(int i) { return FIRST+i*ROW; }
    static int rowSize(int row) { return row==0?2:4; }
    static int rowBase(int row) { return row==0?0:row*4-2; }
    private int sliderHit(double x,int index) {
        if(Math.abs(x-AuroraPanel.MINUS)<=22) return LESS+index;
        if(Math.abs(x-AuroraPanel.PLUS)<=22) return MORE+index;
        if(x>=AuroraPanel.START-14 && x<=AuroraPanel.END+14) return index==9?DURATION:SLIDER+index;
        if(index<9 && x>=32 && x<212) return ZERO+index;
        return -1;
    }
    int hit(double x,double y) {
        if(x<0 || x>W || y<0 || y>H) return -1;
        if(y<TrackerDialog.HEADER) {
            if(Math.abs(x-(W-49))<=30 && Math.abs(y-46)<30) return CLOSE;
            if(Math.abs(x-TrailPanel.RESET_X)<=60 && Math.abs(y-46)<=25) return RESET;
            return TrackerDialog.MOVE;
        }
        if(x<32 || x>728) return -1;
        if(Math.abs(y-BAR)<=30) {
            if(x<=92) return PLAY;
            if(x>=LEFT-12 && x<=RIGHT+12) return TIME;
            if(Math.abs(x-626)<30 && canUndo()) return UNDO;
            if(Math.abs(x-698)<30 && canRedo()) return REDO;
        }
        if(Math.abs(y-TABS)<=34 && x<728) return TAB+Menu.segmentAt(x,32,696,4);
        if(tab==3) {
            for(int i=0;i<3 && i+offset<count();i++) if(Math.abs(y-row(i))<=41)
                return x<633?LOAD+i:x>=646?DELETE+i:-1;
            if(Math.abs(y-948)<=36) return x<521?NAME:x>=533?ADD:-1;
        } else if(tab==0 || style()<2) {
            for(int r=tab==0?0:1;r<3;r++) {
                int col=Menu.optionAt(x,y,row(r),rowSize(r));
                if(col>=0) return rowBase(r)+col;
            }
            if(tab==0 && style()!=0 && Math.abs(y-DURATION_Y)<=26) return sliderHit(x,9);
        } else if(tab==1) {
            if(Math.abs(y-945)<=32) return BACK;
            if(y>=606 && y<=880) {
                double a=Math.hypot(x-cx(active.x1()),y-cy(active.y1()));
                double b=Math.hypot(x-cx(active.x2()),y-cy(active.y2()));
                return a<=b?POINT:POINT+1;
            }
        } else {
            if(Math.abs(y-646)<=34 && x<728) return START+Menu.segmentAt(x,32,696,2);
            if(Math.abs(y-735)<=34 && x<728) return GROUP+Menu.segmentAt(x,32,696,3);
            for(int i=group*3;i<group*3+3;i++) if(Math.abs(y-sy(i))<=26) return sliderHit(x,i);
        }
        return -1;
    }
    void press(int id,double x,double y,boolean shift) {
        typing=id==NAME;
        Panel.revision++;
        if(id<0 || typing) return;
        if(id>=TAB && id<TAB+4) { tab=id-TAB;return; }
        if(id>=GROUP && id<GROUP+3) { group=id-GROUP;return; }
        if(id==UNDO || id==REDO) { restore(id==REDO); return; }
        if(id==PLAY) { paused=!paused; return; }
        if(id==START || id==END) { frame=id-START; phase=frame==0?0:active.back()?.5f:1; paused=true; return; }
        if(id==ADD) { store(); return; }
        if(id!=TIME) checkpoint();
        if(id<10 || id==RESET) {
            int n=id==RESET?style():id;
            name="";select(n,base(n));return;
        }
        if(id>=LOAD && id<DELETE) {
            var v=entry(id-LOAD);name=v.name;select(v.style,v.preset);return;
        }
        if(id>=LESS && id<MORE+10) {
            int index=id%10,sign=id>=MORE?1:-1;
            float fraction;
            if(index==9) {
                drag=DURATION;
                fraction=(active.speed()+sign*.05f-.5f)/3.5f;
            } else {
                drag=SLIDER+index;
                float value=values(frame==0?active.from():active.to())[index]+sign*(index<6?.01f:1f);
                fraction=.5f+value/(2*limit(index));
            }
            move(AuroraPanel.START+fraction*(AuroraPanel.END-AuroraPanel.START),y,shift);
            release();return;
        }
        if(id>=DELETE && id<DELETE+3) {
            var list=new ArrayList<>(entries);
            list.remove(offset+id-DELETE); entries=List.copyOf(list); scroll(0); changed();return;
        }
        var p=active;
        if(id==BACK) {
            active=new SwingPreset(p.x1(),p.y1(),p.x2(),p.y2(),!p.back(),p.from(),p.to(),p.speed());
            changed(); return;
        }
        drag=id;
        move(x,y,shift);
    }
    void move(double x,double y,boolean shift) {
        if(drag<0) return;
        if(drag==TIME) { paused=true;phase=clamp((x-LEFT)/(RIGHT-LEFT));return; }
        var p=active;
        float a=p.x1(),b=p.y1(),c=p.x2(),d=p.y2(),speed=p.speed();
        var from=p.from(); var to=p.to();
        if(drag==DURATION) speed=.5f+Math.round(clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START))*70)*.05f;
        else if(drag==POINT || drag==POINT+1) {
            float u=clamp((x-GX)/GW),v=1.5f-2*clamp((y-GY)/GH);
            if(drag==POINT) { a=u;b=v; } else { c=u;d=v; }
        } else {
            int i=drag>=ZERO?drag-ZERO:drag-SLIDER;
            float v=drag>=ZERO?0:(clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START))*2-1)*limit(i);
            v=i>=6?Math.round(v):Math.round(v*100)*.01f;
            float[] f=values(from),t=values(to);
            if(frame==0 || shift) f[i]=v;
            if(frame==1 || shift) t[i]=v;
            from=key(f,0);to=key(t,0);
        }
        active=new SwingPreset(a,b,c,d,p.back(),from,to,speed);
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
