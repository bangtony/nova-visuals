package nova.visuals;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import static nova.visuals.TargetCard.*;

/** Controls of the tracker only. Screen mode keeps the shared snapping and attachment editor. */
final class TargetEditor {
    private static final String[] SCENES={"Idle","Combat","Healing","Low HP","Danger"};
    private static final MenuIcon[] SYMBOLS={MenuIcon.TARGET,MenuIcon.SWORDS,MenuIcon.HEAL,MenuIcon.HEART,MenuIcon.REPORT};
    private static final MenuIcon[] FACES={MenuIcon.PERSON,MenuIcon.NAMETAG,MenuIcon.HEART,MenuIcon.ARMOR,
            MenuIcon.RADIUS,MenuIcon.PING,MenuIcon.PULSE};
    private static final MenuIcon[] SLIDERS={MenuIcon.MOVE,MenuIcon.RISE,MenuIcon.CUBE,MenuIcon.TURN,MenuIcon.ANGLE,MenuIcon.EXPAND};
    private static final int PANEL=434,ROW=51,RAIL=144,END=312;
    private static final int MODE=10,FIELD=20,PARAM=30,RESET=40,DONE=41,SWAP=42,MOVE=43,LEFT=44,RIGHT=45,BEHIND=46;
    private final TrackerLayout layout;
    private final EnemyEditor editor;
    private final Quads pen=new Quads();
    private final ArrayList<IconLayer.Icon> symbols=new ArrayList<>();
    private IconLayer.Icon[] icons;
    private Quads.Shape letters;
    private int w,h,left,top,controlsHeight,sceneX,hot=-1,drag=-1;
    private boolean dirty=true,flip;
    private int ink,dim,accent;
    private float unit;
    private double startX,startY;
    private int side,up,depth;
    private float dragBlock,dragAcross,dragX;

    TargetEditor(EnemyEditor editor,TrackerLayout layout) {
        this.editor=editor;
        this.layout=layout;
        EnemyHud.endPreview();
        EnemyHud.scenario=1;
    }

    private int row(int i) { return top+185+(anchored?i:0)*ROW; }
    private int links() { return row(SIZE)+32; }
    private int fields() { return row(SIZE)+(anchored?136:80); }
    private int footer() { return fields()+4*ROW+14; }
    private int center() { return flip?(w+PANEL+24)/2:(w-PANEL-24)/2; }
    private boolean over(double x,double y,int px,int py,int width,int height) {
        return x>=px && x<px+width && y>=py && y<py+height;
    }
    private int hit(double x,double y) {
        x/=unit;
        y/=unit;
        for (int i=0;i<5;i++) if (over(x,y,sceneX+i*157,34,149,50)) return i;
        if (over(x,y,left,top,PANEL,controlsHeight)) {
            int local=(int)x-left;
            if (over(local,y,362,top+14,52,48)) return SWAP;
            for (int i=0;i<2;i++) if (over(local,y,20+i*201,top+80,193,54)) return MODE+i;
            for (int i=anchored?(dock==0?0:1):SIZE;i<=SIZE;i++)
                if (over(local,y,RAIL-12,row(i)-23,END-RAIL+24,46)) return PARAM+i;
            if (anchored) {
                if (over(local,y,20,links(),114,46)) return LEFT;
                if (over(local,y,141,links(),114,46)) return RIGHT;
                if (over(local,y,262,links(),152,46)) return BEHIND;
            }
            for (int i=0;i<FIELDS.length;i++)
                if (over(local,y,20+i%2*201,fields()+i/2*ROW,193,48)) return FIELD+i;
            if (over(local,y,20,footer(),193,54)) return RESET;
            if (over(local,y,221,footer(),193,54)) return DONE;
            return -2;
        }
        if (anchored) {
            double dx=(x*unit-TargetCard.x)/zoom,dy=(y*unit-TargetCard.y)/zoom;
            double local=dx*Math.cos(angle)+dy*Math.sin(angle);
            double v=(dy*Math.cos(angle)-dx*Math.sin(angle))/tilt;
            if (Math.abs(local)<=180 && v>=-92 && v<=56) return MOVE;
        }
        return -1;
    }

    void draw(GuiGraphicsExtractor g,int mx,int my) {
        int width=g.guiWidth(),height=g.guiHeight();
        unit=Math.min(width/1610f,height/1080f);
        int nextW=Math.round(width/unit),nextH=Math.round(height/unit);
        if (w!=nextW || h!=nextH) dirty=true;
        w=nextW;
        h=nextH;
        left=flip?24:w-PANEL-24;
        top=112;
        controlsHeight=footer()+76-top;
        sceneX=(w-777)/2;
        if (anchored) {
            int x=Math.round(center()*unit),y=Math.round(h*.52f*unit);
            int size=Math.round(285*unit);
            var mc=Minecraft.getInstance();
            var tracked=EnemyTracker.pinned(mc);
            if (tracked==null && mc.crosshairPickEntity instanceof net.minecraft.world.entity.player.Player other && other!=mc.player)
                tracked=other;
            boolean sample=mc.player==null || tracked==null || !TargetCard.project(mc,tracked,width,height);
            if (sample) {
                TargetCard.place(width,height,x,y,size,3,1.8f,EnemyHud.unit(width,height));
                if (!behind) avatar(g,x,y,size,mx,my);
            }
            EnemyHud.layout(g,false);
            if (behind) {
                if (sample) avatar(g,x,y,size,mx,my);
                else TargetCover.queue(g);
            }
        } else {
            HudGuides.update(width,height);
            layout.draw(g,mx,my);
            HudGuides.draw(g,mx,my,HudPiece.ENEMY);
        }
        if (!HudText.ready()) return;
        int aimed=drag>=0?drag:hit(mx,my);
        if (hot!=aimed) { hot=aimed; dirty=true; }
        if (hot>=0) g.requestCursor(hot==MOVE?CursorTypes.RESIZE_ALL:CursorTypes.POINTING_HAND);
        var style=HudSettings.style();
        ink=HudPaint.ink(style.light());
        dim=HudPaint.dim(style.light());
        accent=HudTag.accent(style);
        g.nextStratum();
        var pose=g.pose();
        pose.pushMatrix();
        pose.scale(unit,unit);
        sheet(g,left,top,PANEL,controlsHeight);
        sheet(g,sceneX-12,22,801,74);
        sheet(g,center()-295,h-94,590,60);
        g.nextStratum();
        if (dirty) { pen.clear(); symbols.clear(); }
        for (int i=0;i<5;i++) button(g,i,sceneX+157*i,34,149,50,SCENES[i],SYMBOLS[i],EnemyHud.scenario==i);
        text("Enemy tracker",left+24,top+40,26,ink);
        button(g,SWAP,left+362,top+14,52,48,"",MenuIcon.SWAP,false);
        button(g,MODE,left+20,top+80,193,54,"Screen",MenuIcon.HUD,!anchored);
        button(g,MODE+1,left+221,top+80,193,54,"On target",MenuIcon.TARGET,anchored);
        for (int i=anchored?0:SIZE;i<=SIZE;i++) slider(i);
        if (anchored) {
            button(g,LEFT,left+20,links(),114,46,"Left",dock<0?MenuIcon.UNLINK:MenuIcon.LINK,dock<0);
            button(g,RIGHT,left+141,links(),114,46,"Right",dock>0?MenuIcon.UNLINK:MenuIcon.LINK,dock>0);
            button(g,BEHIND,left+262,links(),152,46,"Behind",MenuIcon.PERSON,behind);
        }
        text("Show on card",left+22,fields()-26,20,dim);
        for (int i=0;i<FIELDS.length;i++)
            button(g,FIELD+i,left+20+i%2*201,fields()+i/2*ROW,193,48,FIELDS[i],FACES[i],show[i]);
        button(g,RESET,left+20,footer(),193,54,"Reset",MenuIcon.RESET,false);
        button(g,DONE,left+221,footer(),193,54,"Done",MenuIcon.CHECK,true);
        if (dirty) {
            String hint=anchored?"Drag to move   /   Shift + drag for depth   /   Scroll to resize":"Drag to move   /   Shift to snap   /   Scroll to resize";
            text(hint,center()-HudText.width(hint,18)/2,h-64,18,ink);
            letters=pen.shape();
            icons=symbols.toArray(IconLayer.Icon[]::new);
            dirty=false;
        }
        g.nextStratum();
        HudText.draw(g,letters,0,0,w,h,1);
        HudText.icons(g,icons,0,0,w,h,1);
        pose.popMatrix();
    }

    private static void avatar(GuiGraphicsExtractor g,int x,int y,int size,int mx,int my) {
        var player=Minecraft.getInstance().player;
        if (player==null) return;
        g.nextStratum();
        InventoryScreen.extractEntityInInventoryFollowsMouse(g,x-size,y-size-16,x+size,y+size+16,size,0,
                x+(mx-x)*.12f,y+(my-y)*.08f,player);
    }

    private void sheet(GuiGraphicsExtractor g,int x,int y,int width,int height) {
        var p=g.pose();
        p.pushMatrix();
        p.translate(x,y);
        TrackerGlass.sheet(p,width,height,22,1,HudSettings.style().light());
        p.popMatrix();
    }
    private void text(String label,float x,float y,float size,int color) {
        if (dirty) HudText.put(pen,label,x,y,size,0xff000000|color);
    }
    private void button(GuiGraphicsExtractor g,int id,int x,int y,int width,int height,String label,MenuIcon icon,boolean selected) {
        int fill=selected?0xff000000|accent:Quads.fade(ink,hot==id?.17:.065);
        TrackerGlass.tile(g.pose(),x,y,width,height,selected,fill);
        if (!dirty) return;
        float start=x+(width-HudText.width(label,20)-(label.isEmpty()?22:32))/2;
        symbols.add(HudText.icon(icon,start+11,y+height/2,23,selected || hot==id?accent:dim));
        text(label,start+32,y+height/2,20,ink);
    }
    private void slider(int i) {
        if (!dirty) return;
        int y=row(i),v=i==SIZE?TargetCard.scale():values[i];
        symbols.add(HudText.icon(SLIDERS[i],left+32,y,21,hot==PARAM+i?accent:dim));
        text(PARAMS[i],left+52,y,18,ink);
        if (i==SIDE && dock!=0) {
            String label=dock<0?"Linked left":"Linked right";
            text(label,left+414-HudText.width(label,17),y,17,accent);
            return;
        }
        float at=left+RAIL+(END-RAIL)*(v-MIN[i])/(float)(MAX[i]-MIN[i]);
        HudText.bar(pen,left+RAIL,left+END,y,7,Quads.fade(ink,.18));
        HudText.bar(pen,left+RAIL,at,y,7,0xff000000|accent);
        float r=hot==PARAM+i?9:7;
        HudText.bar(pen,at-r,at+r,y,2*r,0xff000000|ink);
        String label=i==SIZE?v+"%":i>=TURN?v+" deg":String.format(Locale.ROOT,"%.2f m",v*.01);
        text(label,left+414-HudText.width(label,17),y,17,ink);
    }

    boolean click(MouseButtonEvent e) {
        int id=hit(e.x(),e.y());
        if (id==-1) return !anchored && (HudGuides.click(e.x(),e.y()) || layout.click(e));
        dirty=true;
        if (id>=0 && id<SCENES.length) EnemyHud.scenario=id;
        else if (id==MODE || id==MODE+1) {
            layout.finish();
            anchored=id==MODE+1;
        } else if (id==LEFT || id==RIGHT) {
            int side=id==LEFT?-1:1;
            dock=dock==side?0:side;
        } else if (id==BEHIND) {
            behind=!behind;
        } else if (id>=PARAM && id<=PARAM+SIZE) {
            drag=id;
            drag(e);
        } else if (id>=FIELD && id<FIELD+FIELDS.length) toggle(id-FIELD);
        else if (id==MOVE) {
            drag=MOVE;
            startX=e.x();
            startY=e.y();
            dragX=TargetCard.x;
            side=dock==0?values[SIDE]:Math.round((dragX-playerX)*100/across);
            up=values[HEIGHT];
            depth=values[DEPTH];
            dragBlock=block;
            dragAcross=across;
        } else if (id==SWAP) flip=!flip;
        else if (id==RESET) reset();
        else if (id==DONE) editor.onClose();
        return true;
    }
    boolean drag(MouseButtonEvent e) {
        if (drag<0) {
            dirty=true;
            return !anchored && layout.drag(e);
        }
        dirty=true;
        if (drag==MOVE) {
            int dx=(int)Math.round(100*(e.x()-startX)/dragAcross),dy=(int)Math.round(100*(e.y()-startY)/dragBlock);
            if (e.hasShiftDown()) set(DEPTH,depth-dy);
            else {
                if (Math.abs(e.x()-startX)>3*unit) {
                    dock=snap(dragX+(float)(e.x()-startX));
                    if (dock==0) set(SIDE,side+dx);
                }
                set(HEIGHT,up-dy);
            }
        } else {
            int i=drag-PARAM;
            double t=Math.clamp((e.x()/unit-left-RAIL)/(END-RAIL),0.,1.);
            int v=MIN[i]+(int)Math.round((MAX[i]-MIN[i])*t);
            if (i==SIZE) TargetCard.scale(v); else set(i,v);
        }
        return true;
    }
    boolean release(MouseButtonEvent e) {
        dirty=true;
        if (drag<0) return !anchored && layout.release(e);
        drag=-1;
        return true;
    }
    boolean scroll(double x,double y,double delta) {
        if (delta==0 || drag>=0) return false;
        int id=hit(x,y),i=id>=PARAM && id<=PARAM+SIZE?id-PARAM:SIZE;
        int step=(int)Math.signum(delta);
        if (i==SIZE) TargetCard.scale(TargetCard.scale()+5*step);
        else set(i,values[i]+(i>=TURN?1:5)*step);
        dirty=true;
        return true;
    }
    void reset() {
        drag=-1;
        if (!anchored) layout.reset();
        TargetCard.reset();
        dirty=true;
    }
    void finish() {
        EnemyHud.endPreview();
        HudSettings.save();
    }
}
