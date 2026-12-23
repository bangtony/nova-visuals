package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import static nova.visuals.ShortcutArt.MORPH_H;
import static nova.visuals.ShortcutArt.MORPH_W;

/** Temporary GPU slices of the button and dialog. No per-frame rasterization. */
final class KeyboardMorph {
    private static double fade(double t,double from,double to) {
        double p=Math.clamp((t-from)/(to-from),0,1);
        return p*p*(3-2*p);
    }

    private static int tint(double amount) {
        return (int)Math.round(255*amount)<<24 | 0xffffff;
    }

    static void draw(GuiGraphicsExtractor g,ShortcutDialog d,Identifier board,Identifier atlas,IconStage stage,IconLayer.Icon[] icons) {
        double p=d.amount();
        var pose=g.pose();
        pose.pushMatrix();
        int w=(int)Math.round(d.frameWidth()),h=(int)Math.round(d.frameHeight());
        pose.translate((float)d.frameX(),(float)d.frameY()).scale((float)d.frameWidth()/w,(float)d.frameHeight()/h);
        int edge=(int)Math.round(56*(26+20*p)/46);
        double skin=fade(p,.02,.46);
        if (skin<1) frame(g,atlas,0,w,h,edge,1);
        if (skin>0) frame(g,atlas,128,w,h,edge,skin);
        pose.popMatrix();

        // Hand the same glyph to the header before the title becomes readable.
        double align=fade(p,.06,.34);
        double ix=d.frameX()+54,iy=d.frameY()+52;
        ix+=(d.left()+101*d.scale()-ix)*align;
        iy+=(d.top()+91*d.scale()-iy)*align;
        float size=(float)(1+(Math.max(.76,d.scale())-1)*align);
        pose.pushMatrix();
        pose.translate((float)ix,(float)iy);
        double chips=1-fade(p,.02,.24);
        if (chips>0) g.blit(RenderPipelines.GUI_TEXTURED,atlas,34,-40,320f,24f,
                640,80,640,80,MORPH_W,MORPH_H,tint(chips));
        pose.scale(size,size);
        double badge=fade(p,.40,.72);
        if (badge<1) g.blit(RenderPipelines.GUI_TEXTURED,atlas,-32,-32,256f,32f,
                64,64,64,64,MORPH_W,MORPH_H,-1);
        if (badge>0) g.blit(RenderPipelines.GUI_TEXTURED,board,-48,-48,53f,43f,
                96,96,96,96,ShortcutDialog.W,ShortcutDialog.H,tint(badge));
        // The sign itself is alive all the way.
        stage.add(stage.board,icons,53,43,96,96,-48,-48,1,1);
        stage.submit(pose,-48,-48,96,96);
        pose.popMatrix();

        // The keyboard and text fit uniformly inside the changing aspect ratio.
        pose.pushMatrix();
        pose.translate((float)d.left(),(float)d.top()).scale((float)d.scale(),(float)d.scale());
        double time=d.waveTime();
        part(g,board,160,32,1320,120,fade(p,.23,.53));
        if (time>=.94) {
            part(g,board,48,160,1904,732,1);
        } else {
            deck(g,board,fade(p,.20,.61));
            for (var key:d.keys()) appear(g,board,key,d.arrival(key));
        }
        part(g,board,48,900,1216,132,fade(time,.33,.63));
        for (var action:ShortcutDialog.ACTIONS) {
            double t=d.arrival(action);
            appear(g,board,action,t);
            if (t>0) stage.add(stage.board,icons,action.x(),action.y(),action.w(),action.h(),action.x(),action.y()+lift(action,t),1,fade(t,0,.68));
        }
        stage.submit(pose,0,0,ShortcutDialog.W,ShortcutDialog.H);
        pose.popMatrix();
    }
    private static double lift(ShortcutDialog.Cap cap,double t) {
        double r=1-Math.min(1,t);
        return r*r*(1-2.28*Math.min(1,t))*(cap.code()>0?22:14);
    }

    // Reconstruct the empty deck from the margins of the cached keyboard.
    // Its gradient is vertical, so the unoccupied strip at x=68 spans the middle.
    private static void deck(GuiGraphicsExtractor g,Identifier board,double opacity) {
        if (opacity<=0) return;
        part(g,board,48,160,1904,50,opacity);
        part(g,board,48,842,1904,50,opacity);
        part(g,board,48,210,36,632,opacity);
        part(g,board,1916,210,36,632,opacity);
        g.blit(RenderPipelines.GUI_TEXTURED,board,84,210,68f,210f,1832,632,
                8,632,ShortcutDialog.W,ShortcutDialog.H,tint(opacity));
    }

    private static void appear(GuiGraphicsExtractor g,Identifier board,ShortcutDialog.Cap cap,double t) {
        if (t<=0) return;
        int x=cap.x()-1,y=cap.y()-1,w=cap.w()+2,h=cap.h()+2;
        if (t>=1) {
            part(g,board,x,y,w,h,1);
            return;
        }
        // Ease each key up through a small overshoot. Keep long keys clear of their neighbours.
        double r=1-t,offset=r*r*(1-2.28*t);
        float scale=(float)(1-Math.min(.22,20.0/Math.max(w,h))*offset);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x+w*(1-scale)*.5f,y+h*(1-scale)*.5f+(float)(offset*(cap.code()>0?22:14)));
        pose.scale(scale,scale);
        g.blit(RenderPipelines.GUI_TEXTURED,board,0,0,(float)x,(float)y,w,h,w,h,
                ShortcutDialog.W,ShortcutDialog.H,tint(fade(t,0,.68)));
        pose.popMatrix();
    }

    private static void part(GuiGraphicsExtractor g,Identifier board,int x,int y,int w,int h,double opacity) {
        if (opacity>0) g.blit(RenderPipelines.GUI_TEXTURED,board,x,y,x,y,w,h,w,h,
                ShortcutDialog.W,ShortcutDialog.H,tint(opacity));
    }

    // Only stretch the flat middle. Corners interpolate from radius 26 to 46.
    private static void frame(GuiGraphicsExtractor g,Identifier atlas,int offset,int w,int h,int edge,double alpha) {
        for(int j=0;j<3;j++) for(int i=0;i<3;i++) {
            int x=i==0?0:i==1?edge:w-edge;
            int y=j==0?0:j==1?edge:h-edge;
            int u=offset+(i==0?0:i==1?56:72), v=j==0?0:j==1?56:72;
            g.blit(RenderPipelines.GUI_TEXTURED,atlas,x,y,(float)u,(float)v,
                    i==1?w-edge*2:edge,j==1?h-edge*2:edge,
                    i==1?16:56,j==1?16:56,MORPH_W,MORPH_H,tint(alpha));
        }
    }
}
