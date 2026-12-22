package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import nova.visuals.HudSettings.Dock;

/** Edit only while chat owns the cursor. Positions are centres in the full viewport. */
public final class ArmorLayout {
    private static final int CHAT_ROW=16;
    private int width,height,startScale,count,panelHeight;
    private float unit,s,y,fromY;
    private boolean moving,resizing,changed,atTop,fromTop;
    private double grabX,grabY,startX,startY,stick,fromStick;
    private long transition,showSizeUntil;

    // Armor and potion stacks share the same hit testing, resize handles and docking animation.
    final PotionHud.Panel potions;
    public ArmorLayout() { this(null); }
    ArmorLayout(PotionHud.Panel panel) { potions=panel; }
    private Dock dock() { return potions==null?HudSettings.armorDock():potions.dock; }
    private void dock(Dock value) {
        if (potions==null) HudSettings.armorDock(value);
        else potions.dock=value;
    }
    private void moveX(double x) {
        if (potions==null) HudSettings.armorX(x);
        else potions.x=Math.clamp(x,0,1);
    }
    private int percent() { return potions==null?HudSettings.armorScale():potions.size; }
    private void percent(int size) {
        if (potions==null) HudSettings.armorScale(size);
        else potions.size=Math.clamp(size,HudSettings.MIN,HudSettings.MAX);
    }
    private float currentScale() {
        return potions==null?ArmorHud.scale(width,height):potions.scale(width,height,CHAT_ROW);
    }

    private float bottom() { return Math.max(0,height-CHAT_ROW-s*panelHeight); }
    private float cx() { return potions==null?ArmorHud.center(width,s):ArmorHud.center(width,s,potions.x); }
    private float handleTop() { return Math.max(8*unit,y-9*unit); }
    private float handleBottom() { return Math.min(height-CHAT_ROW-8*unit,y+s*panelHeight+9*unit); }
    private int halfWidth() { return Math.round(ArmorHud.W*.5f*s/unit)+9; }
    private boolean busy() { return moving || resizing; }

    private boolean corner(double mx,double my) {
        double radius=Math.min(16*unit,(handleBottom()-handleTop())*.32);
        return Math.abs(Math.abs(mx-cx())-halfWidth()*unit)<=radius &&
                Math.min(Math.abs(my-handleTop()),Math.abs(my-handleBottom()))<=radius;
    }
    private boolean inside(double mx,double my) {
        if (width==0 || (potions==null?!HudSettings.armor():potions.rows.isEmpty()) || my>=height-14) return false;
        return corner(mx,my) || (Math.abs(mx-cx())<=halfWidth()*unit &&
                my>=y-9*unit && my<=y+s*panelHeight+9*unit);
    }

    private void changeDock(Dock next) {
        if (next==dock()) return;
        fromY=y;
        fromStick=stick;
        fromTop=atTop;
        transition=System.nanoTime();
        dock(next);
    }

    private void advance(long now) {
        boolean free=dock()==Dock.FREE;
        float target=potions==null?ArmorHud.top(height,s,CHAT_ROW,count):
                ArmorHud.top(height,s,CHAT_ROW,count,potions.y,dock());
        if (transition==0) {
            y=target;
            stick=free?0:1;
            atTop=dock()==Dock.TOP;
            return;
        }
        double t=(now-transition)/(free?220e6:315e6);
        // Release the flared foot first. On arrival the panel reaches the edge
        // just before the shoulders open. Retarget from the last rendered frame.
        double slide=ThemeTransition.radiusFraction(free?(t-.05)/.95:t/.80);
        boolean targetTop=dock()==Dock.TOP;
        boolean crossing=!free && targetTop!=fromTop && fromStick>0;
        double shape=ThemeTransition.radiusFraction(free?t/.68:(t-.42)/.58);
        y=(float)(fromY+(target-fromY)*slide);
        if (crossing && t<.42) {
            atTop=fromTop;
            stick=fromStick*(1-ThemeTransition.radiusFraction(t/.42));
        } else {
            atTop=free?fromTop:targetTop;
            stick=crossing?shape:fromStick+((free?0:1)-fromStick)*shape;
        }
        if (t>=1) transition=0;
    }

    public void draw(GuiGraphicsExtractor g,int mx,int my) {
        int equipped=potions!=null?potions.rows.size():HudSettings.armor()?ArmorHud.equipped():0;
        if (equipped!=count) {
            finish();
            transition=0;
            count=equipped;
            panelHeight=ArmorHud.height(count);
        }
        if (count==0) { width=0; return; }
        width=g.guiWidth();
        height=g.guiHeight();
        unit=EnemyHud.unit(width,height);
        s=currentScale();
        long now=System.nanoTime();
        advance(now);
        float center=cx();
        if (potions==null) ArmorHud.draw(g,center,y,s,count,atTop,stick);
        else potions.draw(g,center,y,s,atTop,stick);
        boolean hot=busy() || inside(mx,my);
        if (hot) g.requestCursor(resizing || (!moving && corner(mx,my))?CursorTypes.RESIZE_NS:CursorTypes.RESIZE_ALL);
        g.nextStratum();
        float mid=(handleTop()+handleBottom())*.5f;
        int w=halfWidth(),h=Math.round((handleBottom()-handleTop())*.5f/unit);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(center,mid).scale(unit,unit);
        TrackerLayout.outline(g,w,h,hot);
        int ink=0xff000000|HudSettings.style().visibleAccent();
        for (int ix=-w;ix<=w;ix+=2*w) {
            for (int iy=-h;iy<=h;iy+=2*h) {
                g.fill(ix-7,iy-7,ix+7,iy+7,0x90212332);
                g.fill(ix-6,iy-6,ix+6,iy+6,hot?ink:0xffffffff);
            }
        }
        if (hot || now<showSizeUntil) {
            int side=center>width*.5f?-1:1;
            pose.translate(side*(w+45)-ArmorHud.W*.5f,0);
            ArmorHud.sizeBadge(g,-13,percent());
        }
        pose.popMatrix();
    }

    public boolean click(MouseButtonEvent e) {
        if (e.button()!=InputConstants.MOUSE_BUTTON_LEFT || !inside(e.x(),e.y())) return false;
        startX=e.x();
        startY=e.y();
        grabX=startX-cx();
        grabY=startY-y;
        startScale=percent();
        resizing=corner(startX,startY);
        moving=!resizing;
        return true;
    }

    public boolean drag(MouseButtonEvent e) {
        if (!busy() || e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (resizing) {
            // Project the mouse movement onto the original corner direction.
            double vx=Math.copySign(ArmorHud.W*.5,grabX);
            double base=ArmorHud.baseScale(width,height);
            double vy=Math.copySign(panelHeight*.5,grabY-panelHeight*base*startScale/200);
            if (dock()!=Dock.FREE) vy*=2;
            double delta=((e.x()-startX)*vx+(e.y()-startY)*vy)/(vx*vx+vy*vy);
            percent(startScale+(int)Math.round(100*delta/base));
            s=currentScale();
        } else {
            moveX((e.x()-grabX)/width);
            moveX(cx()/width);
            double raw=e.y()-grabY;
            double top=Math.clamp(raw,0,bottom());
            // A wider release zone avoids rapidly toggling while following an edge.
            Dock previous=dock();
            if (raw<=(previous==Dock.TOP?32:12)*unit) changeDock(Dock.TOP);
            else if (bottom()-raw<=(previous==Dock.BOTTOM?32:12)*unit) changeDock(Dock.BOTTOM);
            else changeDock(Dock.FREE);
            double cy=(top+s*panelHeight*.5)/height;
            if (potions==null) HudSettings.armorY(cy);
            else {
                potions.y=Math.clamp(cy,0,1);
                // Wheel events can follow a drag before the next render.
                if (transition==0 && dock()==Dock.FREE) y=(float)top;
            }
        }
        changed=true;
        return true;
    }

    public boolean release(MouseButtonEvent e) {
        if (!busy() || e.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (e.x()!=startX || e.y()!=startY || changed) drag(e);
        finish();
        return true;
    }
    public boolean scroll(double mx,double my,double delta) {
        if (delta==0 || !inside(mx,my)) return false;
        if (!busy()) {
            percent(percent()+HudSettings.STEP*(int)Math.signum(delta));
            showSizeUntil=System.nanoTime()+850_000_000L;
            changed=true;
        }
        return true;
    }
    public void finish() {
        if (changed) HudSettings.save();
        resizing=moving=changed=false;
    }
}
