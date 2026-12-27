package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.geom.Rectangle2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import static org.lwjgl.sdl.SDLScancode.*;

/**
 * A friend wants to come into the own world, or asks the player into a lobby. The card stands at the top right, above the game and its
 * screens, and in the middle of the menu of the mod, like UpdateCard.
 */
final class KnockHud {
    /** All sizes are pixels of a 1080p window. The margin holds the shadow. */
    private static final int W=392,H=166,MARGIN=30,EDGE=18;
    private static final int FACE=56,FACE_X=22,FACE_Y=22,BUTTON_Y=98,BUTTON_H=36,YES_X=22,YES_W=196,NO_X=228,NO_W=W-22-NO_X,LINE_X=22,LINE_Y=148,LINE_H=4,LINE_W=W-44;
    // The small parts, one below the other.
    private static final int YES_V=LINE_H+6,NO_V=YES_V+BUTTON_H+6,PARTS_H=NO_V+BUTTON_H+2;
    /** A key that was meant for the game does not decide anything. */
    private static final long CAREFUL=700_000_000L,TOTAL=60_000_000_000L;

    private static Lobby.Guest shown;
    private static UpdateCard.Art shell,parts,page;
    private static UpdateCard.Look look;
    private static long last,appeared;
    private static double visible,left,top,scale=1;
    private static float yesOver,noOver;
    private static boolean pressed,middle;

    private KnockHud() {}

    static boolean active() { return shown!=null || Friends.waitingGuest()!=null; }
    static void render(Minecraft game,GuiRenderState gui) {
        var guest=game.gui.overlay()==null?Friends.waitingGuest():null;
        if (guest==null && shown==null) return;
        long now=System.nanoTime();
        double step=Math.clamp((now-last)/1e9,0,.05);
        last=now;
        if (shown==null) {
            shown=guest;
            appeared=0;
            visible=0;
        }
        boolean wanted=guest==shown,center=game.gui.screen() instanceof NovaScreen;
        if (wanted && center!=middle) {
            if (visible<.004) {
                middle=center;
                visible=0;
            } else wanted=false;
        }
        if (guest!=shown && visible<.004) {
            release();
            return;
        }
        if (!prepare(game)) return;
        if (appeared==0) {
            appeared=now;
            UiSounds.play(UiSounds.Kind.NOTIFY);
        }
        visible+=((wanted?1:0)-visible)*(1-Math.exp(-step*(wanted?7:11)));
        var window=game.getWindow();
        int width=px(W);
        left=window.getWidth()-(EDGE*scale+width)*visible+(1-visible)*MARGIN*scale;
        if (visible>.999) left=Math.round(left);
        top=Math.round((EDGE+UpdateCard.room())*scale);
        if (middle) {
            left=Math.round((window.getWidth()-width)*.5);
            top=Math.round((window.getHeight()-H*scale)*.5);
        }
        float gs=window.getGuiScale();
        int alpha=(int)Math.round(255*Math.min(1,visible*1.15));
        var g=new GuiGraphicsExtractor(game,gui,0,0);
        g.nextStratum();
        if (middle) UpdateCard.shade(g,visible);
        var pose=g.pose();
        pose.pushMatrix();
        pose.scale(1/gs,1/gs).translate((float)left,(float)top);
        if (middle) UpdateCard.grow(pose,width,(float)(H*scale),visible);
        shell.draw(g,-px(MARGIN),-px(MARGIN),0,0,shell.width,shell.height,alpha);
        page.draw(g,0,0,0,0,page.width,page.height,alpha);
        int over=game.gui.screen()==null?0:button(game.mouseHandler.getScaledXPos(window)*gs,game.mouseHandler.getScaledYPos(window)*gs);
        yesOver+=((over==1?1:0)-yesOver)*(float)-Math.expm1(-step*16);
        noOver+=((over==2?1:0)-noOver)*(float)-Math.expm1(-step*16);
        parts.draw(g,px(YES_X),px(BUTTON_Y),0,px(YES_V),px(YES_W),px(BUTTON_H),(int)(alpha*yesOver));
        parts.draw(g,px(NO_X),px(BUTTON_Y),0,px(NO_V),px(NO_W),px(BUTTON_H),(int)(alpha*noOver));
        // The time that is left.
        double rest=Math.clamp((shown.until-now)/(double)TOTAL,0,1);
        parts.draw(g,px(LINE_X),px(LINE_Y),0,0,(int)Math.round(px(LINE_W)*rest),px(LINE_H),alpha);
        var face=shown.skin.get().body().texturePath();
        g.blit(TrackerPipelines.face,face,px(FACE_X),px(FACE_Y),40,8,px(FACE),px(FACE),8,8,64,64,alpha<<24|0xffffff);
        pose.popMatrix();
    }
    private static int px(double logical) { return (int)Math.round(logical*scale); }

    // ---- The answer ----
    private static int button(double x,double y) {
        x=(x-left)/scale;
        y=(y-top)/scale;
        if (y<BUTTON_Y || y>=BUTTON_Y+BUTTON_H) return 0;
        return x>=YES_X && x<YES_X+YES_W?1:x>=NO_X && x<NO_X+NO_W?2:0;
    }
    private static boolean waits() { return shown!=null && !shown.answered && visible>.5; }
    private static void answer(int button) {
        if (button==0) return;
        UiSounds.play(button==1?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
        Friends.get().lobby.decide(shown,button==1,Minecraft.getInstance());
    }
    static boolean key(int action,KeyEvent event) {
        if (action!=InputConstants.PRESS || !waits() || System.nanoTime()-appeared<CAREFUL) return false;
        var screen=Minecraft.getInstance().gui.screen();
        if (screen!=null && !(screen instanceof PauseScreen) && !(screen instanceof TitleScreen) && !(middle && screen instanceof NovaScreen menu && !menu.writes())) return false;
        int button=event.key()==SDL_SCANCODE_Y?1:event.key()==SDL_SCANCODE_N?2:0;
        answer(button);
        return button!=0;
    }
    static boolean mouse(MouseButtonInfo button,int action) {
        var game=Minecraft.getInstance();
        // The release belongs to the press that the card has taken.
        if (action!=InputConstants.PRESS) {
            boolean taken=pressed;
            pressed=false;
            return taken;
        }
        if (!waits() || game.gui.screen()==null) return false;
        float gs=game.getWindow().getGuiScale();
        double x=game.mouseHandler.getScaledXPos(game.getWindow())*gs,y=game.mouseHandler.getScaledYPos(game.getWindow())*gs;
        if (x<left || y<top || x>=left+W*scale || y>=top+H*scale) return pressed=middle;
        pressed=true;
        if (button.button()==InputConstants.MOUSE_BUTTON_LEFT) answer(button(x,y));
        return true;
    }

    // ---- Pictures, painted in the background ----
    private static boolean prepare(Minecraft game) {
        var style=HudSettings.style();
        double size=UpdateCard.size(game.getWindow().getHeight())*(middle?UpdateCard.LARGE:1);
        var next=new UpdateCard.Look(style.visibleAccent(),style.light(),size);
        if (!next.equals(look)) {
            free();
            look=next;
            scale=size;
        }
        if (shell==null) {
            var l=look;
            shell=new UpdateCard.Art("knock_shell",px(W+MARGIN*2),px(H+MARGIN*2),scale);
            shell.request("",g->paintShell(g,l));
            parts=new UpdateCard.Art("knock_parts",px(LINE_W),px(PARTS_H),scale);
            parts.request("",g->paintParts(g,l));
            page=new UpdateCard.Art("knock_page",px(W),px(H),scale);
        }
        var l=look;
        var knock=shown.knock;
        boolean server=game.level!=null && !game.isLocalServer();
        int company=shown.company;
        boolean plays=game.level!=null && !(game.gui.screen() instanceof NovaScreen);
        page.request(knock.id()+server+(company>0 && plays),g->paintPage(g,l,knock,company,server,plays));
        return shell.ready() & parts.ready() & page.ready();
    }
    private static void free() {
        for (var art:new UpdateCard.Art[]{shell,parts,page}) if (art!=null) art.release();
        shell=parts=page=null;
    }
    static void release() {
        free();
        shown=null;
        look=null;
        visible=yesOver=noOver=0;
        pressed=false;
    }

    private static void paintShell(Graphics2D g,UpdateCard.Look look) {
        g.translate(MARGIN,MARGIN);
        for (int i=MARGIN-2;i>0;i-=2) {
            double near=1-i/(double)MARGIN;
            g.setColor(new Color(0,0,0,(int)((look.light()?7:16)*near*near)+1));
            g.fill(UpdateCard.round(-i,-i+6,W+i*2,H+i*2-4,22+i));
        }
        var panel=UpdateCard.round(0,0,W,H,22);
        g.setPaint(new GradientPaint(0,0,look.panelTop(),0,H,look.panelBottom()));
        g.fill(panel);
        var clip=g.getClip();
        g.clip(panel);
        g.setPaint(new RadialGradientPaint(FACE_X+FACE/2f,FACE_Y+FACE/2f,220,new float[]{0,1},new Color[]{look.accent(look.light()?46:62),look.accent(0)}));
        g.fill(panel);
        g.setClip(clip);
        g.setStroke(new BasicStroke(1.2f));
        g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.45f,1},new Color[]{look.accent(150),look.faint(22),look.faint(12)}));
        g.draw(UpdateCard.round(.6,.6,W-1.2,H-1.2,21.4));
        // The way of the line that gets shorter.
        g.setColor(look.faint(20));
        g.fill(new Rectangle2D.Double(LINE_X,LINE_Y,LINE_W,LINE_H));
    }
    private static void paintParts(Graphics2D g,UpdateCard.Look look) {
        g.setPaint(new GradientPaint(0,0,look.accent(255),LINE_W,0,look.second()));
        g.fill(new Rectangle2D.Double(0,0,LINE_W,LINE_H));
        g.setColor(new Color(255,255,255,46));
        g.fill(UpdateCard.round(0,YES_V,YES_W,BUTTON_H,12));
        g.setColor(look.faint(26));
        g.fill(UpdateCard.round(0,NO_V,NO_W,BUTTON_H,12));
    }
    private static void paintPage(Graphics2D g,UpdateCard.Look look,FriendsApi.Knock knock,int company,boolean server,boolean plays) {
        int x=FACE_X+FACE+16,room=W-x-20;
        UpdateCard.text(g,UpdateCard.font(Menu.SEMIBOLD,19),look.text(),knock.name(),x,41,room);
        UpdateCard.text(g,UpdateCard.font(Menu.REGULAR,13.5),look.text(),company>0?"Invites you to the lobby":server?"Wants to join your server":"Wants to join your world",x,61,room);
        // Whoever has no licence could have chosen any name, so the owner knows about it.
        String player=company>0?plays?"The lobby opens above your game":company==1?"Waits there for you":Lang.count(company,"1 player is there","{0} players are there"):Lang.with(knock.offline()?"Plays as {0}, unverified":"Plays as {0}",knock.player());
        UpdateCard.text(g,UpdateCard.font(Menu.REGULAR,12.5),look.muted(),player,x,79,room);
        g.setPaint(new GradientPaint(YES_X,0,look.accent(255),YES_X+YES_W,0,look.second()));
        g.fill(UpdateCard.round(YES_X,BUTTON_Y,YES_W,BUTTON_H,12));
        label(g,YES_X,YES_W,company>0?"Accept":"Approve","Y",look.onAccent());
        g.setColor(look.faint(20));
        g.fill(UpdateCard.round(NO_X,BUTTON_Y,NO_W,BUTTON_H,12));
        label(g,NO_X,NO_W,"Decline","N",look.text());
    }
    private static void label(Graphics2D g,int x,int w,String text,String key,Color color) {
        var font=UpdateCard.font(Menu.MEDIUM,14.5);
        var cap=UpdateCard.font(Menu.SEMIBOLD,11);
        double wide=20+9+UpdateCard.width(g,font,text),from=x+(w-wide)/2;
        g.setColor(new Color(color.getRed(),color.getGreen(),color.getBlue(),40));
        g.fill(UpdateCard.round(from,BUTTON_Y+8,20,20,6));
        UpdateCard.text(g,cap,color,key,from+10-UpdateCard.width(g,cap,key)/2,BUTTON_Y+22,20);
        UpdateCard.text(g,font,color,text,from+29,BUTTON_Y+23,w);
    }
}
