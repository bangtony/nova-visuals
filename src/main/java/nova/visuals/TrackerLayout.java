package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import nova.visuals.TrackerDialog.Widget;

/** One set of coordinates and hit areas for the dedicated editor and chat. */
public final class TrackerLayout {
    private final boolean chat;
    private final Widget widget;
    private final int panelW,tag;
    static final double ENEMY_X=.5,ENEMY_Y=.68;
    private int width,height;
    private boolean changed;
    private long showSizeUntil;
    private boolean moving,resizing;
    private double dx,dy,startX,startY;
    private int startSize;

    public static TrackerLayout watermark() { return new TrackerLayout(true,Widget.WATERMARK); }
    static TrackerLayout media() { return new TrackerLayout(true,Widget.MEDIA); }
    static TrackerLayout cooldowns() { return new TrackerLayout(true,Widget.COOLDOWNS); }
    public static TrackerLayout minimap() { return new TrackerLayout(true,Widget.MINIMAP); }
    public TrackerLayout(boolean chat) { this(chat,Widget.ENEMY); }
    public TrackerLayout(boolean chat,boolean inventory) { this(chat,inventory?Widget.INVENTORY:Widget.ENEMY); }
    TrackerLayout(boolean chat,Widget widget) {
        this.chat=chat;
        this.widget=widget;
        panelW=widget==Widget.NOTIFICATIONS?NotificationsHud.CARD_W:widget==Widget.WATERMARK?WatermarkHud.panelWidth():widget==Widget.MINIMAP?Minimap.W:widget==Widget.INVENTORY?InventoryHud.W:EnemyHud.WIDTH;
        tag=widget==Widget.ENEMY?EnemyHud.TAG:0;
    }
    private int panelWidth() { return widget==Widget.COOLDOWNS?Panels.COOLDOWNS.panelWidth():widget==Widget.WATERMARK?WatermarkHud.panelWidth():widget==Widget.MEDIA?MediaHud.panelWidth():panelW; }
    private int panelHeight() {
        return switch(widget) {
            case WATERMARK,COOLDOWNS -> WatermarkHud.H;
            case MEDIA -> MediaHud.panelHeight();
            case NOTIFICATIONS -> NotificationsHud.CARD_H;
            case MINIMAP -> Minimap.H;
            case INVENTORY -> InventoryHud.H;
            default -> EnemyHud.HEIGHT;
        };
    }
    static String title(Widget widget) {
        return widget==Widget.COOLDOWNS?Panels.COOLDOWNS.title:widget==Widget.NOTIFICATIONS?"Notifications":widget==Widget.WATERMARK?"Watermark":widget==Widget.MEDIA?"Media Player":widget==Widget.MINIMAP?"Minimap":widget==Widget.INVENTORY?"Inventory":"Enemy tracker";
    }
    private boolean active() {
        return !chat || switch(widget) {
            case WATERMARK -> WatermarkHud.enabled;
            case MEDIA -> MediaHud.present();
            case COOLDOWNS -> Panels.COOLDOWNS.present();
            case NOTIFICATIONS -> NotificationsHud.enabled;
            case MINIMAP -> Minimap.effective();
            case INVENTORY -> HudSettings.inventory() && InventoryHud.hasItems();
            default -> HudSettings.enabled() && !TargetCard.anchored;
        };
    }
    private int percent() {
        return widget==Widget.COOLDOWNS?Panels.COOLDOWNS.size.value:widget==Widget.NOTIFICATIONS?NotificationsHud.values[2]:widget==Widget.WATERMARK?WatermarkHud.size:widget==Widget.MEDIA?MediaHud.size:widget==Widget.MINIMAP?Minimap.size:widget==Widget.INVENTORY?HudSettings.inventoryScale():HudSettings.scale();
    }
    private void percent(int value) {
        if (widget==Widget.COOLDOWNS) Panels.COOLDOWNS.size.set(value);
        else if (widget==Widget.NOTIFICATIONS) NotificationsHud.set(2,value);
        else if (widget==Widget.WATERMARK) WatermarkHud.size(value);
        else if (widget==Widget.MEDIA) MediaHud.size(value);
        else if (widget==Widget.MINIMAP) Minimap.size(value);
        else if (widget==Widget.INVENTORY) HudSettings.inventoryScale(value);
        else HudSettings.scale(value);
    }
    /** Where the reset of the editor puts it. */
    private void position(double x,double y) {
        if (widget==Widget.COOLDOWNS) Panels.COOLDOWNS.position(x,y);
        else if (widget==Widget.WATERMARK) WatermarkHud.position(x,y);
        else if (widget==Widget.MEDIA) MediaHud.position(x,y,width,height);
        else if (widget==Widget.MINIMAP) Minimap.position(x,y);
        else if (widget==Widget.INVENTORY) HudSettings.inventoryPosition(x,y);
        else HudSettings.position(x,y);
    }
    private float chatOffset() {
        // Keep the chat input row clear without rewriting the saved HUD position.
        return chat?Math.min(0,height-16-panelHeight()*.5f*scale()-17*unit()-centerY()):0;
    }
    private float scale() { return unit()*percent()/100; }
    private float cx() { return widget==Widget.COOLDOWNS?Panels.COOLDOWNS.centerX(width,height):widget==Widget.NOTIFICATIONS?NotificationsHud.centerX(width,height):widget==Widget.WATERMARK?WatermarkHud.centerX(width,height):widget==Widget.MEDIA?MediaHud.centerX(width,height):widget==Widget.MINIMAP?Minimap.centerX(width,height):widget==Widget.INVENTORY?InventoryHud.centerX(width,height):EnemyHud.centerX(width,height); }
    private float centerY() { return widget==Widget.COOLDOWNS?Panels.COOLDOWNS.centerY(width,height):widget==Widget.NOTIFICATIONS?NotificationsHud.centerY(width,height):widget==Widget.WATERMARK?WatermarkHud.centerY(width,height):widget==Widget.MEDIA?MediaHud.centerY(width,height):widget==Widget.MINIMAP?Minimap.centerY(width,height):widget==Widget.INVENTORY?InventoryHud.centerY(width,height):EnemyHud.centerY(width,height); }
    private float cy() { return centerY()+chatOffset(); }
    private float unit() { return widget==Widget.MINIMAP?Minimap.unit(width,height):EnemyHud.unit(width,height); }
    // The frame encloses both the body and the extended Target tab.
    private float frameY() { return cy()-tag*.5f*scale(); }
    private int halfWidth() { return Math.round(panelWidth()*.5f*scale()/unit())+9; }
    private int halfHeight() { return Math.round((panelHeight()+tag)*.5f*scale()/unit())+9; }

    private float hintX(boolean top) {
        if (beside()) return width*.5f;
        float u=unit();
        boolean near=top?frameY()-halfHeight()*u<116*u:frameY()+halfHeight()*u>height-84*u;
        if (near && Math.abs(cx()-width*.5f)<(halfWidth()+204)*u)
            return width*.5f+(cx()>=width*.5f?-1:1)*(halfWidth()+210)*u;
        return width*.5f;
    }

    public void draw(GuiGraphicsExtractor g,int mx,int my) {
        if (!active()) {
            if (busy()) finish();
            width=0;
            return;
        }
        width=g.guiWidth();
        height=g.guiHeight();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(0,chatOffset());
        if (widget!=Widget.ENEMY) {
            EnemyHud.prepareWidgetEditor(chat);
            if (widget==Widget.NOTIFICATIONS) NotificationsHud.layout(g);
            else if (widget==Widget.COOLDOWNS) Panels.COOLDOWNS.draw(g);
            else if (widget==Widget.WATERMARK) WatermarkHud.draw(g);
            else if (widget==Widget.MEDIA) MediaHud.draw(g);
            else if (widget==Widget.MINIMAP) Minimap.draw(g);
            else InventoryHud.draw(g);
        } else EnemyHud.layout(g,chat);
        pose.popMatrix();
        g.nextStratum();
        boolean hot=busy() || inside(mx,my) && !HudGuides.aimed();
        if (chat && widget==Widget.MEDIA) {
            // Its buttons have the cursor for themselves, and the frame is there only for moving it.
            if (!busy() && MediaHud.overControls(mx,my)) {
                g.requestCursor(CursorTypes.POINTING_HAND);
                return;
            }
            if (!hot && System.nanoTime()>=showSizeUntil) return;
        }
        if (hot && moving) g.requestCursor(CursorTypes.RESIZE_ALL);
        // The guides show the exact edges instead of the frames.
        if (HudGuides.guiding()) return;
        if (widget!=Widget.ENEMY && hot) {
            boolean corner=Math.abs(Math.abs(mx-cx())/unit()-halfWidth())<=18 &&
                    Math.abs(Math.abs(my-frameY())/unit()-halfHeight())<=18;
            g.requestCursor(resizing || (!moving && corner)?CursorTypes.RESIZE_NS:CursorTypes.RESIZE_ALL);
        }
        // On a common piece of glass only the widget under the cursor has a frame.
        boolean joined=chat && HudPiece.of(widget).glass.joined(),sized=resizing || System.nanoTime()<showSizeUntil;
        if (joined && !hot && !sized) return;
        pose.pushMatrix();
        pose.translate(cx(),frameY()).scale(unit(),unit());
        int w=halfWidth(),h=halfHeight();
        frame(g,w,h,hot);
        pose.popMatrix();
        if (chat) {
            if (hot && !joined || sized) {
                pose.pushMatrix();
                int labelY=frameY()>(h+44)*unit()?-h-40:h+12;
                pose.translate(cx(),frameY()).scale(unit(),unit());
                EnemyHud.slice(g,-42,labelY,36,160,84,28,-1);
                drawPercent(g,0,labelY+14);
                pose.popMatrix();
            }
            return;
        }
        labels(g);
    }
    /** The name with the size at the top and the keys at the bottom. The place beside the target has them as well. */
    void labels(GuiGraphicsExtractor g) {
        width=g.guiWidth();
        height=g.guiHeight();
        if (!HudText.ready()) return;
        var style=HudSettings.style();
        boolean deep=beside();
        int ink=0xff000000|HudPaint.ink(style.light()),dim=0xff000000|HudPaint.dim(style.light()),accent=HudTag.accent(style);
        String name=Lang.of(title(widget)),size=(deep?TargetCard.scale():percent())+"%";
        // The name keeps its place while the number changes.
        float head=HudText.width(name,20)+12+HudText.width("100%",20),hints=0;
        var signs=deep?DEEP:FLAT;
        for (var sign:signs) hints+=sign.width();
        hints+=(signs.length-1)*GAP;
        int w=(int)Math.ceil(Math.max(head,hints))+2*PAD;
        begin(g,hintX(true),22*unit(),w,TOP_H,style);
        float at=HudText.put(pen,name,(w-head)*.5f,26,20,ink)+12;
        HudText.put(pen,size,at,26,20,0xff000000|accent);
        at=(w-hints)*.5f;
        var icons=new IconLayer.Icon[signs.length];
        for (int i=0;i<signs.length;i++) {
            icons[i]=signs[i].put(at,57,dim,accent);
            at+=signs[i].width()+GAP;
        }
        end(g,icons,w,TOP_H);

        // Two buttons.
        resetWidth=(int)Math.ceil(RESET.width())+2*GAP;
        saveWidth=(int)Math.ceil(SAVE.width())+2*GAP;
        float left=hintX(false)-(resetWidth+BETWEEN+saveWidth)*.5f*unit();
        button(g,RESET,left,resetWidth,style,ink,accent);
        button(g,SAVE,left+(resetWidth+BETWEEN)*unit(),saveWidth,style,ink,accent);
    }
    private void button(GuiGraphicsExtractor g,Sign sign,float left,int w,Appearance style,int ink,int accent) {
        begin(g,left+w*.5f*unit(),height-(FOOT_H+30)*unit(),w,FOOT_H,style);
        end(g,new IconLayer.Icon[]{sign.put(GAP,FOOT_H*.5f,ink,accent)},w,FOOT_H);
    }

    /** An icon with a few words. */
    private record Sign(MenuIcon icon,String text) {
        float width() { return 25+HudText.width(Lang.of(text),15.5f); }
        IconLayer.Icon put(float x,float cy,int ink,int accent) {
            HudText.put(pen,Lang.of(text),x+25,cy,15.5f,ink);
            return HudText.icon(icon,x+9,cy,19,accent);
        }
    }
    private static final int PAD=24,GAP=20,TOP_H=82,FOOT_H=46,BETWEEN=10;
    private static final Sign MOVE=new Sign(MenuIcon.MOVE,"Drag to move"),SCROLL=new Sign(MenuIcon.EXPAND,"Scroll to resize"),
            RESET=new Sign(MenuIcon.RESET,"R  Reset"),SAVE=new Sign(MenuIcon.CHECK,"Esc  Save and return");
    private static final Sign[] FLAT={MOVE,SCROLL},DEEP={MOVE,new Sign(MenuIcon.CUBE,"Shift for depth"),SCROLL};
    private static final Quads pen=new Quads();
    private int resetWidth,saveWidth;
    /** The card that stands beside the target is moved by TargetEditor. */
    private boolean beside() { return !chat && widget==Widget.ENEMY && TargetCard.anchored; }
    private void begin(GuiGraphicsExtractor g,float cx,float top,int w,int h,Appearance style) {
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(cx,top).scale(unit(),unit()).translate(-w*.5f,0);
        TrackerGlass.sheet(pose,w,h,19,1,style.light());
        g.nextStratum();
        pen.clear();
    }
    private static void end(GuiGraphicsExtractor g,IconLayer.Icon[] icons,int w,int h) {
        HudText.draw(g,pen.shape(),0,0,w,h,1);
        HudText.icons(g,icons,0,0,w,h,1);
        g.pose().popMatrix();
    }

    /** A dashed line with a handle at every corner. */
    static void frame(GuiGraphicsExtractor g,int w,int h,boolean hot) {
        outline(g,w,h,hot);
        corners(g,w,h);
    }
    static void outline(GuiGraphicsExtractor g,int w,int h,boolean hot) {
        int color=hot?0xffffffff:0xd8ffffff;
        for (int side=-1;side<=1;side+=2) {
            for (int i=-w+12;i<w-9;i+=20) {
                g.fill(i,side*h-2,Math.min(w-9,i+12),side*h+2,0x70212332);
                g.fill(i,side*h-1,Math.min(w-9,i+12),side*h+1,color);
            }
            for (int i=-h+12;i<h-9;i+=20) {
                g.fill(side*w-2,i,side*w+2,Math.min(h-9,i+12),0x70212332);
                g.fill(side*w-1,i,side*w+1,Math.min(h-9,i+12),color);
            }
        }
    }

    private static void corners(GuiGraphicsExtractor g,int w,int h) {
        for (int side=-1;side<=1;side+=2) {
            for (int corner=-1;corner<=1;corner+=2) {
                g.fill(side*w-7,corner*h-7,side*w+7,corner*h+7,0x80212332);
                EnemyHud.slice(g,side*w-6,corner*h-6,100,192,12,12,0xffffffff);
            }
        }
    }

    private void drawPercent(GuiGraphicsExtractor g,int center,int cy) {
        int percent=percent();
        int accent=HudSettings.style().accent();
        int ink=HudSettings.style().light()?0x201f34+((accent&0xfefefe)>>1):0x808080+((accent&0xfefefe)>>1);
        int textColor=0xff000000|ink;
        int x=center-(percent>=100?30:24);
        for (int divisor=percent>=100?100:10;divisor>0;divisor/=10) {
            EnemyHud.slice(g,x,cy-15,120+(percent/divisor%10)*16,120,16,30,textColor);
            x+=13;
        }
        EnemyHud.slice(g,x,cy-15,300,120,24,30,textColor);
    }

    private boolean inside(double x,double y) {
        if (width==0 || (chat && y>=height-14)) return false;
        double ax=Math.abs(x-cx())/unit()-halfWidth(),ay=Math.abs(y-frameY())/unit()-halfHeight();
        return (ax<=1 && ay<=1) || (Math.abs(ax)<=18 && Math.abs(ay)<=18);
    }
    public boolean busy() { return moving || resizing; }

    public boolean click(MouseButtonEvent e) {
        if (!active() || e.button()!=InputConstants.MOUSE_BUTTON_LEFT || !inside(e.x(),e.y())) return false;
        startX=e.x();
        startY=e.y();
        dx=startX-cx();
        dy=startY-cy();
        double horizontal=Math.abs(dx)/unit()-halfWidth();
        double vertical=Math.abs(startY-frameY())/unit()-halfHeight();
        if (Math.abs(horizontal)<=18 && Math.abs(vertical)<=18) {
            resizing=true;
            startSize=percent();
        } else {
            moving=true;
            HudGuides.grab(HudPiece.of(widget),startX,startY,width,height);
        }
        return true;
    }

    boolean footer(double x,double y) {
        if (width<=0 || y<height-(FOOT_H+30)*unit() || y>height-30*unit()) return false;
        double at=(x-hintX(false))/unit()+(resetWidth+BETWEEN+saveWidth)*.5;
        return at>=0 && at<=resetWidth || at>=resetWidth+BETWEEN && at<=resetWidth+BETWEEN+saveWidth;
    }
    boolean resetButton(double x) { return (x-hintX(false))/unit()+(resetWidth+BETWEEN+saveWidth)*.5<=resetWidth; }

    public boolean drag(MouseButtonEvent e) {
        if (!busy() || e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        changed=true;
        if (moving) {
            HudGuides.drag(e.x(),e.y());
        } else if (resizing) {
            // Project onto the original corner direction so screen-edge clamping
            // never feeds back into the size while the mouse is held.
            double vx=Math.copySign(panelWidth()*.5,dx);
            double vy=panelHeight()*.5+(dy<0?tag:0);
            vy=Math.copySign(vy,dy);
            double change=((e.x()-startX)*vx+(e.y()-startY)*vy)/(vx*vx+vy*vy);
            percent(startSize+(int)Math.round(100*change/unit()));
        }
        return true;
    }

    public boolean release(MouseButtonEvent e) {
        if (!busy() || e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (moving) HudGuides.drop();
        moving=resizing=false;
        return true;
    }
    public boolean scroll(double x,double y,double vertical) {
        if (!active() || vertical==0 || (chat && !inside(x,y))) return false;
        if (!busy()) {
            percent(percent()+HudSettings.STEP*(int)Math.signum(vertical));
            showSizeUntil=System.nanoTime()+850_000_000L;
            changed=true;
        }
        return true;
    }
    public void finish() {
        if (moving) HudGuides.cancel();
        if (changed) HudSettings.save();
        changed=moving=resizing=false;
    }
    void reset() {
        if (moving) HudGuides.cancel();
        HudLinks.free(HudPiece.of(widget).id);
        if (widget==Widget.NOTIFICATIONS) NotificationsHud.home();
        else if (widget==Widget.COOLDOWNS) position(CooldownHud.DEFAULT_X,CooldownHud.DEFAULT_Y);
        else if (widget==Widget.WATERMARK) position(WatermarkHud.DEFAULT_X,WatermarkHud.DEFAULT_Y);
        else if (widget==Widget.MEDIA) MediaHud.home();
        else if (widget==Widget.MINIMAP) position(0,0);
        else if (widget==Widget.INVENTORY) position(HudSettings.INVENTORY_X,HudSettings.INVENTORY_Y);
        else position(ENEMY_X,ENEMY_Y);
        percent(100);
        moving=resizing=false;
        changed=true;
    }
}
