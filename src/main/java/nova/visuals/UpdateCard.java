package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import nova.boot.Boot;
import static org.lwjgl.sdl.SDLScancode.*;

/** The window about a new version. Slides in at the top right, above the game and its screens. */
final class UpdateCard {
    /** All sizes are pixels of a 1080p window. The margin holds the shadow. */
    private static final int W=392,H=182,MARGIN=30,EDGE=18;
    private static final int BAR_X=22,BAR_Y=124,BAR_W=W-44,BAR_H=8;
    private static final int BUTTON_Y=132,BUTTON_H=32,YES_X=22,YES_W=214,NO_X=246,NO_W=W-22-NO_X;
    private static final int LOGO=48,LOGO_X=22,LOGO_Y=20;
    // Cells of the texture with the small parts.
    private static final int DOT=36,RING=72,SHEEN=90,CHECK=26;
    // Free space between them, or a smooth texture shows the edge of its neighbour.
    private static final int ROW=BAR_H+6,RING_U=DOT+6,SHEEN_U=RING_U+RING+6,CHECK_V=ROW+BAR_H+6,YES_V=ROW+RING+6,NO_V=YES_V+BUTTON_H+6,
            PARTS_W=BAR_W,PARTS_H=NO_V+BUTTON_H+2;
    private static final double IN_GAME=16,AFTER=7;

    private enum Page { OFFER, WORK, DONE, RESTART, FAILED }
    private static volatile boolean offered;
    private static Page page,before;
    private static long last,turned;
    private static double visible,fill,phase,age;
    private static boolean dismissed,pressed;
    private static String old="",current="";
    // The place of the card in the window, for the mouse.
    private static double left,top,scale=1;
    /** Inside the menu of the mod the window stands in the middle and is a little larger. */
    private static boolean middle;
    static final double LARGE=1.3;
    private static Art shell,parts;
    private static final Art[] pages=new Art[2];

    private UpdateCard() {}

    /** Any thread. */
    static void offer() { offered=true; }
    /** The new version draws its first card while the old one is still at work. */
    static void arrive(String from,String to) {
        old=from;
        current=to;
        var window=Minecraft.getInstance().getWindow();
        scale=size(window.getHeight());
        page=Page.DONE;
        prepare();
    }
    static void updated() {
        page=Page.DONE;
        before=null;
        visible=1;
        fill=1;
        age=0;
        last=turned=System.nanoTime();
    }
    /** So much of the corner belongs to this window, for the card below it. */
    static double room() { return page==null || middle?0:(H+14)*visible; }
    /** The bar on the screen has reached its end. */
    static boolean full() { return page!=Page.WORK || fill>.995; }

    static double size(int height) { return Math.clamp(height/1080.0,.75,3); }

    private static void turn(Page next) {
        before=page;
        page=next;
        age=0;
        turned=System.nanoTime();
        pages[1]=swap(pages[1],pages[0]);
        pages[0]=null;
    }
    private static Art swap(Art old,Art next) {
        if(old!=null) old.release();
        return next;
    }
    private static void follow() {
        if(offered) {
            offered=false;
            dismissed=false;
            if(page!=Page.OFFER) turn(Page.OFFER);
            else {
                age=0;
                pages[0]=swap(pages[0],null);
            }
        }
        if(page!=Page.OFFER && page!=Page.WORK && page!=Page.FAILED) return;
        var now=switch(Updater.step) {
            case IDLE -> Page.OFFER;
            case DOWNLOAD -> Page.WORK;
            case INSTALL -> Updater.restart()?Page.RESTART:Page.WORK;
            case FAILED -> Page.FAILED;
        };
        if(now!=page) {
            if(now==Page.WORK) fill=0;
            turn(now);
        }
    }
    private static boolean wanted(Minecraft game) {
        if(game.gui.overlay()!=null) return false;
        if(page==Page.WORK) return true;
        if(page==Page.DONE || page==Page.RESTART) return age<AFTER;
        var screen=game.gui.screen();
        if(dismissed) return false;
        // It does not stay in the way of a fight. The pause menu and the title screen still show it.
        if(screen==null) return age<IN_GAME;
        return screen instanceof PauseScreen || screen instanceof TitleScreen || screen instanceof NovaScreen;
    }

    static void render(Minecraft game,GuiRenderState gui) {
        if(page==null && !offered) return;
        long now=System.nanoTime();
        double step=Math.clamp((now-last)/1e9,0,.05);
        last=now;
        follow();
        Updater.frame(game);
        boolean wanted=wanted(game),center=game.gui.screen() instanceof NovaScreen && page!=Page.WORK;
        // Only one window at a time stands in the middle.
        if(center && KnockHud.active()) wanted=false;
        if(center!=middle) {
            if(visible<.004) {
                middle=center;
                visible=0;
            } else wanted=false;
        }
        var window=game.getWindow();
        double size=size(window.getHeight())*(middle?LARGE:1);
        if(size!=scale) release();
        scale=size;
        if(!wanted && visible<.004) {
            visible=0;
            if(shell!=null) release();
            if((page==Page.DONE || page==Page.RESTART) && age>=AFTER) page=null;
            return;
        }
        if(!prepare()) return;
        age+=step;
        visible+=((wanted?1:0)-visible)*(1-Math.exp(-step*(wanted?7:11)));
        phase+=step;
        fill+=(Updater.progress()-fill)*(1-Math.exp(-step*7));
        if(page==Page.WORK && Updater.progress()>.9995) fill=Math.min(1,fill+step*.4);

        int width=(int)Math.round(W*scale);
        // Whole pixels at rest keep the text sharp.
        left=window.getWidth()-(EDGE*scale+width)*visible+(1-visible)*MARGIN*scale;
        top=EDGE*scale;
        if(visible>.999) left=Math.round(left);
        float gs=window.getGuiScale();
        int alpha=(int)Math.round(255*Math.min(1,visible*1.15));
        if(middle) {
            left=Math.round((window.getWidth()-width)*.5);
            top=Math.round((window.getHeight()-H*scale)*.5);
        }
        double mx=game.mouseHandler.getScaledXPos(window)*gs,my=game.mouseHandler.getScaledYPos(window)*gs;
        var g=new GuiGraphicsExtractor(game,gui,0,0);
        g.nextStratum();
        if(middle && buttons()) shade(g,visible);
        var pose=g.pose();
        pose.pushMatrix();
        pose.scale(1/gs,1/gs).translate((float)left,(float)Math.round(top));
        if(middle) grow(pose,width,(float)(H*scale),visible);
        shell.draw(g,-px(MARGIN),-px(MARGIN),0,0,shell.width,shell.height,alpha);

        double turn=smooth((now-turned)/1e9/.34);
        if(before!=null && turn<1 && pages[1]!=null && pages[1].ready()) {
            if(before==Page.WORK) bar(g,(int)(alpha*(1-turn)),(float)(-turn*18*scale));
            page(g,pages[1],(float)(-turn*18*scale),(int)(alpha*(1-turn)));
        } else if(turn>=1) before=null;
        if(before==null) turn=1;
        float shift=(float)((1-turn)*18*scale);
        int shown=(int)(alpha*turn);
        page(g,pages[0],shift,shown);
        if(page==Page.WORK) bar(g,shown,shift);
        if(page==Page.WORK || before==Page.WORK) ring(g,page==Page.WORK?shown:(int)(alpha*(1-turn)));
        if(page==Page.DONE || page==Page.RESTART) check(g,alpha);
        if(buttons() && game.gui.screen()!=null) {
            int over=button(mx,my);
            if(over==1) part(g,YES_X,BUTTON_Y,0,YES_V,YES_W,BUTTON_H,shown);
            else if(over==2) part(g,NO_X,BUTTON_Y,0,NO_V,NO_W,BUTTON_H,shown);
        }
        pose.popMatrix();
    }

    /** The menu steps back behind a question in the middle. */
    static void shade(GuiGraphicsExtractor g,double visible) {
        g.fill(0,0,g.guiWidth(),g.guiHeight(),(int)Math.round(140*Math.clamp(visible,0,1))<<24|0x07060a);
    }
    static void grow(org.joml.Matrix3x2f pose,float w,float h,double visible) {
        if(visible>.999) return;
        float by=(float)(.90+.10*visible);
        pose.translate(w*.5f,h*.5f).scale(by,by).translate(-w*.5f,-h*.5f);
    }
    private static void page(GuiGraphicsExtractor g,Art art,float shift,int alpha) {
        if(alpha<=0) return;
        g.pose().pushMatrix();
        g.pose().translate(shift,0);
        art.draw(g,0,0,0,0,art.width,art.height,alpha);
        g.pose().popMatrix();
    }
    private static void part(GuiGraphicsExtractor g,double x,double y,int u,int v,int w,int h,int alpha) {
        parts.draw(g,px(x),px(y),px(u),px(v),px(w),px(h),alpha);
    }
    private static void bar(GuiGraphicsExtractor g,int alpha,float shift) {
        if(alpha<=0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(shift,0);
        int length=Math.max(px(BAR_H),(int)Math.round(px(BAR_W)*Math.min(1,fill)));
        parts.draw(g,px(BAR_X),px(BAR_Y),0,0,length,px(BAR_H),alpha);
        // A band of light runs along the finished part.
        double travel=phase*.55%1;
        int at=(int)(travel*(length+px(SHEEN)))-px(SHEEN);
        int start=Math.max(0,at),end=Math.min(length,at+px(SHEEN));
        if(end>start) parts.draw(g,px(BAR_X)+start,px(BAR_Y),px(SHEEN_U)+start-at,px(ROW),end-start,px(BAR_H),alpha);
        // The glowing head.
        pose.translate(px(BAR_X)+length-px(BAR_H)*.5f,px(BAR_Y)+px(BAR_H)*.5f);
        float pulse=(float)(1+.1*Math.sin(phase*5));
        pose.scale(pulse,pulse);
        parts.draw(g,-px(DOT)/2,-px(DOT)/2,0,px(ROW),px(DOT),px(DOT),alpha);
        pose.popMatrix();
    }
    private static void ring(GuiGraphicsExtractor g,int alpha) {
        if(alpha<=0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(px(LOGO_X+LOGO/2.0),px(LOGO_Y+LOGO/2.0));
        pose.rotate((float)(phase*3.4%(Math.PI*2)));
        parts.draw(g,-px(RING)/2,-px(RING)/2,px(RING_U),px(ROW),px(RING),px(RING),alpha);
        pose.popMatrix();
    }
    private static void check(GuiGraphicsExtractor g,int alpha) {
        double t=Math.clamp((age-.12)/.45,0,1);
        if(t<=0) return;
        // A small overshoot.
        float grow=(float)(1+2.7*Math.pow(t-1,3)+1.7*Math.pow(t-1,2));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(px(LOGO_X+LOGO-4),px(LOGO_Y+LOGO-4));
        pose.scale(grow,grow);
        parts.draw(g,-px(CHECK)/2,-px(CHECK)/2,px(SHEEN_U),px(CHECK_V),px(CHECK),px(CHECK),(int)(alpha*Math.min(1,t*3)));
        pose.popMatrix();
    }
    private static double smooth(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }
    private static int px(double logical) { return (int)Math.round(logical*scale); }

    // Input.
    private static boolean buttons() { return page==Page.OFFER || page==Page.FAILED; }
    private static int button(double x,double y) {
        x=(x-left)/scale;
        y=(y-top)/scale;
        if(y<BUTTON_Y || y>=BUTTON_Y+BUTTON_H) return 0;
        return x>=YES_X && x<YES_X+YES_W?1:x>=NO_X && x<NO_X+NO_W?2:0;
    }
    private static void answer(int button) {
        if(button==1) Updater.begin();
        else if(button==2) dismissed=true;
    }
    static boolean key(long window,int action,KeyEvent event) {
        if(page==null || visible<.5 || !buttons() || action!=InputConstants.PRESS) return false;
        var screen=Minecraft.getInstance().gui.screen();
        if(screen!=null && !(screen instanceof PauseScreen) && !(screen instanceof TitleScreen) && !(middle && screen instanceof NovaScreen menu && !menu.writes())) return false;
        if(middle && event.key()==SDL_SCANCODE_ESCAPE) {
            answer(2);
            return true;
        }
        int button=event.key()==SDL_SCANCODE_U?1:event.key()==SDL_SCANCODE_N?2:0;
        answer(button);
        return button!=0;
    }
    static boolean mouse(long window,MouseButtonInfo button,int action) {
        if(page==null || visible<.5) return false;
        var game=Minecraft.getInstance();
        if(game.gui.screen()==null) return false;
        // The release belongs to the press that the card has taken.
        if(action!=InputConstants.PRESS) {
            boolean taken=pressed;
            pressed=false;
            return taken;
        }
        float gs=game.getWindow().getGuiScale();
        double x=game.mouseHandler.getScaledXPos(game.getWindow())*gs,y=game.mouseHandler.getScaledYPos(game.getWindow())*gs;
        if(x<left || y<top || x>=left+W*scale || y>=top+H*scale) {
            if(!middle || !buttons()) return false;
            // Beside a question in the middle there is nothing else to press.
            pressed=true;
            answer(2);
            return true;
        }
        pressed=true;
        if(middle && (page==Page.DONE || page==Page.RESTART)) age=AFTER;
        if(button.button()==InputConstants.MOUSE_BUTTON_LEFT && buttons()) answer(button(x,y));
        return true;
    }

    // Pictures. All of them are painted in the background.
    record Look(int accent,boolean light,double scale) {
        Color panelTop() { return new Color(light?0xffffff:0x1d1d22); }
        Color panelBottom() { return new Color(light?0xf3f3f8:0x131316); }
        Color text() { return new Color(light?0x1f1f2b:0xfafafa); }
        Color muted() { return new Color(light?0x666678:0x9c9caa); }
        Color faint(int alpha) { return light?new Color(20,20,40,alpha):new Color(255,255,255,alpha); }
        Color accent(int alpha) { return new Color(accent>>16&255,accent>>8&255,accent&255,alpha); }
        /** A neighbour of the accent on the colour wheel. */
        Color second() {
            var hsb=Color.RGBtoHSB(accent>>16&255,accent>>8&255,accent&255,null);
            return Color.getHSBColor(hsb[0]+.09f,Math.min(1,hsb[1]*1.05f),Math.min(1,hsb[2]*1.08f));
        }
        Color onAccent() {
            int brightness=(54*(accent>>16&255)+183*(accent>>8&255)+19*(accent&255))>>8;
            return brightness>150?new Color(0x17171c):Color.WHITE;
        }
    }

    /** True once everything of the current page is on the graphics card. */
    private static boolean prepare() {
        var style=HudSettings.style();
        var look=new Look(style.visibleAccent(),style.light(),scale);
        if(shell==null) {
            shell=new Art("update_shell",px(W+MARGIN*2),px(H+MARGIN*2),scale);
            shell.request("",g->paintShell(g,look));
            parts=new Art("update_parts",px(PARTS_W),px(PARTS_H),scale);
            parts.request("",g->paintParts(g,look));
        }
        if(pages[0]==null) pages[0]=new Art("update_page",px(W),px(H),scale);
        var release=Updater.release;
        String version=page==Page.DONE?current:release==null?Boot.version():release.version(),problem=Updater.problem,previous=page==Page.DONE?old:Boot.version();
        var notes=release==null?List.<String>of():release.notes();
        long size=release==null?0:release.size(),received=Updater.received;
        var now=page;
        int percent=(int)(fill*100+.01);
        boolean loading=Updater.step==Updater.Step.INSTALL;
        // Tenths of a megabyte are the finest thing that the text shows.
        Object key=now==Page.WORK?List.of(percent,loading,received/104858):now;
        pages[0].request(key,g->paintPage(g,look,now,version,previous,notes,problem,percent,loading,received,size));
        return shell.ready() & parts.ready() & pages[0].ready();
    }

    static Font font(Font base,double size) { return base.deriveFont((float)size); }
    static void text(Graphics2D g,Font font,Color color,String text,double x,double y,double width) {
        text=Lang.of(text);
        // A name can have letters that the fonts of the menu do not know.
        if(font.canDisplayUpTo(text)>=0) font=new Font(Font.SANS_SERIF,Font.PLAIN,1).deriveFont(font.getSize2D());
        g.setFont(font);
        g.setColor(color);
        var context=g.getFontRenderContext();
        double wide=font.getStringBounds(text,context).getWidth();
        // A longer language gets a little smaller first.
        if(wide>width) {
            font=font.deriveFont((float)(font.getSize2D()*Math.max(.84,width/wide)));
            g.setFont(font);
        }
        if(font.getStringBounds(text,context).getWidth()>width+.5) {
            int end=text.length();
            while(end>1 && font.getStringBounds(text.substring(0,end)+"…",context).getWidth()>width) end--;
            text=text.substring(0,end).stripTrailing()+"…";
        }
        g.drawString(text,(float)x,(float)y);
    }
    static double width(Graphics2D g,Font font,String text) { return font.getStringBounds(Lang.of(text),g.getFontRenderContext()).getWidth(); }
    static RoundRectangle2D round(double x,double y,double w,double h,double r) { return new RoundRectangle2D.Double(x,y,w,h,r*2,r*2); }

    private static void paintShell(Graphics2D g,Look look) {
        g.translate(MARGIN,MARGIN);
        for(int i=MARGIN-2;i>0;i-=2) {
            double near=1-i/(double)MARGIN;
            g.setColor(new Color(0,0,0,(int)((look.light()?7:16)*near*near)+1));
            g.fill(round(-i,-i+6,W+i*2,H+i*2-4,22+i));
        }
        var panel=round(0,0,W,H,22);
        g.setPaint(new GradientPaint(0,0,look.panelTop(),0,H,look.panelBottom()));
        g.fill(panel);
        var clip=g.getClip();
        g.clip(panel);
        g.setPaint(new RadialGradientPaint(LOGO_X+LOGO/2f,LOGO_Y+LOGO/2f,210,new float[]{0,1},
                new Color[]{look.accent(look.light()?46:58),look.accent(0)}));
        g.fill(panel);
        g.setClip(clip);
        g.setStroke(new BasicStroke(1.2f));
        g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.45f,1},
                new Color[]{look.accent(150),look.faint(22),look.faint(12)}));
        g.draw(round(.6,.6,W-1.2,H-1.2,21.4));
        NovaMark.draw(g,LOGO_X+LOGO/2.0,LOGO_Y+LOGO/2.0,52,look.light());
    }
    private static Path2D star(double x,double y,double r,double waist) {
        var path=new Path2D.Double();
        for(int i=0;i<4;i++) {
            double a=i*Math.PI/2,b=a+Math.PI/4,c=a+Math.PI/2;
            if(i==0) path.moveTo(x+Math.cos(a)*r,y+Math.sin(a)*r);
            path.quadTo(x+Math.cos(b)*waist,y+Math.sin(b)*waist,x+Math.cos(c)*r,y+Math.sin(c)*r);
        }
        path.closePath();
        return path;
    }
    private static void paintParts(Graphics2D g,Look look) {
        // The bar at its full length.
        g.setPaint(new GradientPaint(0,0,look.accent(255),BAR_W,0,look.second()));
        g.fill(round(0,0,BAR_W,BAR_H,BAR_H/2.0));
        // Its head.
        float c=DOT/2f;
        g.setPaint(new RadialGradientPaint(c,ROW+c,c,new float[]{0,.25f,1},
                new Color[]{look.accent(230),look.accent(120),look.accent(0)}));
        g.fill(new Ellipse2D.Double(0,ROW,DOT,DOT));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(c-5,ROW+c-5,10,10));
        // An arc that circles the logo while the update is running.
        for(int i=0;i<60;i++) {
            g.setColor(look.accent(4*i+15));
            g.setStroke(new BasicStroke(2.6f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Double(RING_U+3,ROW+3,RING-6,RING-6,-i*3.4,-3.8,Arc2D.OPEN));
        }
        // The band of light.
        int x=SHEEN_U;
        g.setPaint(new LinearGradientPaint(x,0,x+SHEEN,0,new float[]{0,.5f,1},
                new Color[]{new Color(255,255,255,0),new Color(255,255,255,130),new Color(255,255,255,0)}));
        g.fill(new java.awt.geom.Rectangle2D.Double(x,ROW,SHEEN,BAR_H));
        // The check mark.
        double k=CHECK/2.0,kx=x+k,ky=CHECK_V+k;
        g.setColor(look.panelTop());
        g.fill(new Ellipse2D.Double(kx-k,ky-k,CHECK,CHECK));
        g.setColor(new Color(look.light()?0x12a05c:0x3ddc84));
        g.fill(new Ellipse2D.Double(kx-k+3,ky-k+3,CHECK-6,CHECK-6));
        g.setColor(look.light()?Color.WHITE:new Color(0x0d2a19));
        g.setStroke(new BasicStroke(2.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        var mark=new Path2D.Double();
        mark.moveTo(kx-4.2,ky+.3);
        mark.lineTo(kx-1.2,ky+3.3);
        mark.lineTo(kx+4.4,ky-3);
        g.draw(mark);
        // Light on a button under the cursor.
        g.setColor(new Color(255,255,255,46));
        g.fill(round(0,YES_V,YES_W,BUTTON_H,11));
        g.setColor(look.faint(26));
        g.fill(round(0,NO_V,NO_W,BUTTON_H,11));
    }
    private static void paintPage(Graphics2D g,Look look,Page page,String version,String old,List<String> notes,String problem,
                                  int percent,boolean loading,long received,long size) {
        int x=LOGO_X+LOGO+16,room=W-x-20;
        String title=switch(page) {
            case OFFER -> "Nova Visuals "+version;
            case WORK -> Lang.with("Updating to {0}",version);
            case DONE -> Lang.with("Updated to {0}",version);
            case RESTART -> Lang.with("{0} is downloaded",version);
            case FAILED -> "The update did not work";
        },about=switch(page) {
            case OFFER -> Lang.with("New version available, you have {0}",old);
            case WORK -> "Keep playing, it will not interrupt you";
            case DONE -> "The game did not have to restart";
            case RESTART -> "It turns on when you restart the game";
            case FAILED -> Lang.with("Version {0} keeps working",old);
        };
        text(g,font(Menu.SEMIBOLD,18),look.text(),title,x,41,room);
        text(g,font(Menu.REGULAR,13),look.muted(),about,x,61,room);
        switch(page) {
            case OFFER -> {
                var lines=notes.isEmpty()?List.of("The list of changes is on the release page"):notes;
                for(int i=0;i<Math.min(2,lines.size());i++) {
                    double y=99+i*20;
                    g.setColor(look.accent(255));
                    g.fill(star(28,y-4.5,5.5,1.4));
                    String more=i==1 && lines.size()>2?"  +"+Lang.with("{0} more",lines.size()-2):"";
                    double tail=width(g,font(Menu.REGULAR,13),more);
                    text(g,font(Menu.REGULAR,13),look.text(),lines.get(i),41,y,W-41-22-tail);
                    if(tail>0) text(g,font(Menu.REGULAR,13),look.muted(),more,W-22-tail,y,tail+4);
                }
                buttons(g,look,"Update now","Later");
            }
            case FAILED -> {
                text(g,font(Menu.REGULAR,13),look.text(),problem,22,104,W-44);
                buttons(g,look,"Try again","Close");
            }
            case WORK -> {
                g.setColor(look.faint(24));
                g.fill(round(BAR_X,BAR_Y,BAR_W,BAR_H,BAR_H/2.0));
                var number=font(Menu.SEMIBOLD,20);
                String value=percent+"%";
                text(g,font(Menu.MEDIUM,13.5),look.text(),loading?percent>=99?"Switching":"Preparing effects":"Downloading",BAR_X,111,200);
                text(g,number,look.text(),value,W-22-width(g,number,value),112,90);
                String amount=Lang.with("{0} of {1} MB",String.format(Locale.ROOT,"%.1f",received/1048576.0),String.format(Locale.ROOT,"%.1f",size/1048576.0));
                text(g,font(Menu.REGULAR,12.5),look.muted(),amount,BAR_X,156,W-44);
            }
            case DONE -> {
                var small=font(Menu.MEDIUM,14);
                double a=width(g,small,old),b=width(g,small,version),y=112;
                g.setColor(look.faint(18));
                g.fill(round(22,y,a+28,34,11));
                text(g,small,look.muted(),old,36,y+22,200);
                double arrow=22+a+28+14;
                g.setColor(look.muted());
                g.setStroke(new BasicStroke(2,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                var line=new Path2D.Double();
                line.moveTo(arrow,y+17);
                line.lineTo(arrow+18,y+17);
                line.moveTo(arrow+12,y+11);
                line.lineTo(arrow+18,y+17);
                line.lineTo(arrow+12,y+23);
                g.draw(line);
                double at=arrow+18+14;
                g.setPaint(new GradientPaint((float)at,0,look.accent(255),(float)(at+b+28),0,look.second()));
                g.fill(round(at,y,b+28,34,11));
                text(g,small,look.onAccent(),version,at+14,y+22,200);
            }
            case RESTART -> {
                text(g,font(Menu.REGULAR,13),look.text(),"This version changes the part of the mod that",22,108,W-44);
                text(g,font(Menu.REGULAR,13),look.text(),"the game reads only at its start.",22,128,W-44);
                text(g,font(Menu.REGULAR,12.5),look.muted(),"Nothing else to do, it installs itself.",22,156,W-44);
            }
        }
    }
    private static void buttons(Graphics2D g,Look look,String yes,String no) {
        g.setPaint(new GradientPaint(YES_X,0,look.accent(255),YES_X+YES_W,0,look.second()));
        g.fill(round(YES_X,BUTTON_Y,YES_W,BUTTON_H,11));
        label(g,YES_X,YES_W,yes,"U",look.onAccent());
        g.setColor(look.faint(20));
        g.fill(round(NO_X,BUTTON_Y,NO_W,BUTTON_H,11));
        label(g,NO_X,NO_W,no,"N",look.text());
    }
    private static void label(Graphics2D g,int x,int w,String text,String key,Color color) {
        var font=font(Menu.MEDIUM,14);
        var cap=font(Menu.SEMIBOLD,11);
        double wide=20+9+width(g,font,text),from=x+(w-wide)/2;
        g.setColor(new Color(color.getRed(),color.getGreen(),color.getBlue(),40));
        g.fill(round(from,BUTTON_Y+6,20,20,6));
        text(g,cap,color,key,from+10-width(g,cap,key)/2,BUTTON_Y+20,20);
        text(g,font,color,text,from+29,BUTTON_Y+21,w);
    }

    static void release() {
        shell=swap(shell,null);
        parts=swap(parts,null);
        pages[0]=swap(pages[0],null);
        pages[1]=swap(pages[1],null);
    }

    /** A texture that is painted in the background. Only its changed part is copied. */
    static final class Art extends AbstractTexture {
        private static int count;
        final int width,height;
        private final Identifier id;
        private final double scale;
        // Both belong to the artwork thread.
        private final BufferedImage image;
        private final PixelPatch.Tracker pixels=new PixelPatch.Tracker();
        private Future<PixelPatch> job;
        private Object next,shown;
        private int nextWords,shownWords;

        Art(String name,int width,int height,double scale) {
            this.scale=scale;
            this.width=width;
            this.height=height;
            var device=RenderSystem.getDevice();
            texture=device.createTexture("Nova "+name,GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM,width,height,1,1);
            textureView=device.createTextureView(texture);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
            // The version keeps the names of two running mods apart.
            id=Identifier.fromNamespaceAndPath("nova_visuals",name+"_"+Integer.toHexString(System.identityHashCode(this))+"_"+count++);
            Minecraft.getInstance().getTextureManager().register(id,this);
        }
        void request(Object key,Consumer<Graphics2D> painter) {
            collect();
            int words=Lang.revision();
            if(job!=null || key.equals(shown) && words==shownWords) return;
            next=key;
            nextWords=words;
            double k=scale;
            job=Workers.ART.submit(()->{
                var g=image.createGraphics();
                try {
                    g.setBackground(new Color(0,true));
                    g.clearRect(0,0,width,height);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                    g.scale(k,k);
                    painter.accept(g);
                } finally { g.dispose(); }
                return pixels.changes(image);
            });
        }
        private void collect() {
            if(job==null || !job.isDone()) return;
            PixelPatch.result(job).upload(texture);
            job=null;
            shown=next;
            shownWords=nextWords;
        }
        boolean ready() {
            collect();
            return shown!=null;
        }
        void draw(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int alpha) {
            if(w>0 && h>0 && alpha>0)
                g.blit(RenderPipelines.GUI_TEXTURED,id,x,y,u,v,w,h,w,h,width,height,Math.min(255,alpha)<<24|0xffffff);
        }
        void release() {
            var last=job;
            job=null;
            if(last!=null) Workers.ART.execute(()->PixelPatch.discard(()->last.get().rgba()));
            Minecraft.getInstance().getTextureManager().release(id);
        }
    }
}
