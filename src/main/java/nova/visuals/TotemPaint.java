package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Paints the controls of TotemStudio on the artwork thread. */
final class TotemPaint {
    private static final MenuIcon[] SWITCH_ICONS={MenuIcon.TOTEM,MenuIcon.ENCHANT,MenuIcon.SPARKLES,MenuIcon.LOCK},GROUP_ICONS={MenuIcon.HUD,MenuIcon.EMOTE,MenuIcon.MOB,MenuIcon.PENCIL},
            BAR_ICONS={MenuIcon.DROPPER,MenuIcon.HUD,MenuIcon.UPLOAD,MenuIcon.TRASH},TOOL_ICONS={MenuIcon.PENCIL,MenuIcon.ERASER,MenuIcon.BUCKET,MenuIcon.DROPPER},
            EDIT_ICONS={MenuIcon.UNDO,MenuIcon.REDO,MenuIcon.TRASH,MenuIcon.UPLOAD};
    /** The name stands in front of the scene, which is dark in both themes. */
    private static final int QUIET=0xc4c4cc;
    private final Menu m;
    private final Graphics2D g;
    private final int accent;
    private TotemPaint(Menu m) {
        this.m=m;
        g=m.g;
        accent=m.style.visibleAccent();
    }

    static void paint(BufferedImage image,int part,TotemStudio.Face face,Toggle[] switches) {
        Menu.render(image,TotemStudio.artW(part),TotemStudio.artH(part),face.style(),menu->{
            menu.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            menu.g.translate(TotemStudio.PAD,TotemStudio.PAD);
            var p=new TotemPaint(menu);
            switch(face) {
                case TotemStudio.Options f -> p.options(f,switches);
                case TotemStudio.Groups f -> p.groups(f);
                case TotemStudio.Title f -> p.title(f);
                case TotemStudio.Bar f -> p.bar(f);
                case TotemStudio.Tint f -> p.tint(f);
                case TotemStudio.Tools f -> p.tools(f);
                case TotemStudio.Colors f -> p.colors(f);
                case TotemStudio.Edit f -> p.edit(f);
            }
        });
    }

    private void options(TotemStudio.Options f,Toggle[] switches) {
        int w=TotemStudio.OPTIONS_W,row=TotemStudio.ROW;
        m.box(0,0,w,TotemStudio.OPTIONS_H,26,m.tile());
        for (int i=0;i<4;i++) {
            int y=10+i*row,cy=y+row/2;
            if (f.hover()==TotemStudio.SWITCH+i) m.box(8,y+3,w-16,row-6,20,m.hotTile());
            m.zone(8,y,w-16,row);
            SWITCH_ICONS[i].draw(g,42,cy,30,switches[i].isOn()?m.gearColor(false):m.secondary);
            m.label(TotemStudio.SWITCHES[i],72,cy,23,Menu.SEMIBOLD,m.text,w-72-100);
            switches[i].draw(g,w-52,cy,.70,m.style);
        }
    }
    private void groups(TotemStudio.Groups f) {
        var names=new String[Totems.GROUPS.length+1];
        names[0]="All";
        System.arraycopy(Totems.GROUPS,0,names,1,Totems.GROUPS.length);
        m.segments(0,TotemStudio.GROUPS_H/2,TotemStudio.GROUPS_W,names,GROUP_ICONS,22,f.group(),f.hover());
    }
    private void title(TotemStudio.Title f) {
        int middle=TotemStudio.NAME_W/2;
        m.centeredControl(f.name(),middle,32,46,0xffffff,TotemStudio.NAME_W-40);
        String group=Lang.of(f.group()<0?"Draw it yourself or use a picture":Totems.GROUPS[f.group()]);
        String line=f.group()<0?group:group+"  ·  "+f.number()+" / "+f.count();
        g.setFont(Menu.MEDIUM.deriveFont(22f));
        int wide=g.getFontMetrics().stringWidth(line);
        if (!f.used()) {
            m.plain(line,middle-wide/2.,84,22,Menu.MEDIUM,QUIET);
            return;
        }
        String now=Lang.of("In use");
        g.setFont(Menu.SEMIBOLD.deriveFont(20f));
        int own=g.getFontMetrics().stringWidth(now)+52,left=middle-(wide+18+own)/2;
        m.plain(line,left,84,22,Menu.MEDIUM,QUIET);
        int x=left+wide+18;
        g.setColor(new Color(0x38000000|accent&0xffffff,true));
        g.fillRoundRect(x,64,own,40,40,40);
        MenuIcon.CHECK.draw(g,x+22,84,20,m.gearColor(false));
        m.plain(now,x+38,84,20,Menu.SEMIBOLD,m.text);
    }
    private void bar(TotemStudio.Bar f) {
        int h=TotemStudio.BAR_H,side=TotemStudio.SMALL,y=(h-side)/2,cy=h/2;
        m.box(0,0,TotemStudio.BAR_W,h,h/2,m.tile());
        arrow(10,y,false,f.hover()==TotemStudio.PREV);
        arrow(TotemStudio.nextX(),y,true,f.hover()==TotemStudio.NEXT);
        boolean hot=f.hover()==TotemStudio.USE;
        main(TotemStudio.useX(),y,TotemStudio.USE_W,f.blank()?MenuIcon.PENCIL:f.used()?MenuIcon.RESET:MenuIcon.TOTEM,f.blank()?"Draw a new one":f.used()?"Restore default":"Use this totem",!f.used(),hot);
        g.setColor(new Color(m.light?0xcdd3e2:0x38383f));
        g.fillRoundRect(TotemStudio.nextX()+side+10,cy-15,3,30,3,3);
        main(TotemStudio.drawX(),y,TotemStudio.DRAW_W,f.blank()?MenuIcon.UPLOAD:MenuIcon.PENCIL,f.blank()?"Picture":f.own()?"Edit":"Redraw",false,f.hover()==TotemStudio.DRAW);
        for (int i=0;i<4;i++) m.small(TotemStudio.smallX(i),y,side,BAR_ICONS[i],i==0?f.tint():i==1 && f.wall(),f.hover()==TotemStudio.COLOR+i,i==0?!f.blank():i!=3 || f.own());
    }
    /** A wide button. The one that matters most has the accent color. */
    private void main(int x,int y,int w,MenuIcon icon,String title,boolean strong,boolean hot) {
        int side=TotemStudio.SMALL,cy=y+side/2;
        m.box(x,y,w,side,side/2,strong?hot?m.gearColor(true):accent:hot?m.light?0xd3d9ea:0x3b3b43:m.hotTile());
        m.zone(x,y,w,side);
        int ink=strong?0xffffff:m.text;
        g.setFont(Menu.SEMIBOLD.deriveFont(22f));
        int wide=Math.min(w-78,g.getFontMetrics().stringWidth(Lang.of(title))),left=x+(w-wide-38)/2;
        icon.draw(g,left+13,cy,26,strong?IconLayer.ON_ACCENT:m.gearColor(hot));
        m.label(title,left+38,cy,22,Menu.SEMIBOLD,ink,w-78);
    }
    private void arrow(int x,int y,boolean right,boolean hot) {
        int side=TotemStudio.SMALL;
        if (hot) m.box(x,y,side,side,side/2,m.hotTile());
        double cx=x+side/2.,cy=y+side/2.,s=right?1:-1;
        g.setStroke(new BasicStroke(4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color(hot?m.text:m.secondary));
        var line=new java.awt.geom.Path2D.Double();
        line.moveTo(cx-4*s,cy-9);
        line.lineTo(cx+5*s,cy);
        line.lineTo(cx-4*s,cy+9);
        g.draw(line);
    }

    // ---- The colors ----
    private static final float[] STOPS={0,1/6f,2/6f,3/6f,4/6f,5/6f,1};
    private void rainbow(double x,double y,double w,double h,int turned,float sat,float value) {
        var colors=new Color[7];
        for (int i=0;i<7;i++) colors[i]=Color.getHSBColor((i+turned)/6f,sat,value);
        g.setPaint(new LinearGradientPaint((float)x,0,(float)(x+w),0,STOPS,colors));
        g.fill(new RoundRectangle2D.Double(x,y,w,h,h,h));
    }
    private void knob(double x,double y,double size,int rgb) {
        g.setColor(new Color(0x40000000,true));
        g.fill(new Ellipse2D.Double(x-size/2-1.5,y-size/2,size+3,size+3));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(x-size/2,y-size/2,size,size));
        g.setColor(new Color(rgb));
        g.fill(new Ellipse2D.Double(x-size/2+4,y-size/2+4,size-8,size-8));
    }
    private void tint(TotemStudio.Tint f) {
        int w=TotemStudio.TINT_W,h=TotemStudio.TINT_H;
        m.box(0,0,w,h,26,m.tile());
        MenuIcon.DROPPER.draw(g,42,40,30,m.gearColor(false));
        m.label("Color",72,40,25,Menu.SEMIBOLD,m.text,w-100);
        rainbow(TotemStudio.STRIP_X,TotemStudio.STRIP_Y-8,TotemStudio.STRIP_W,16,0,.78f,.96f);
        int hue=f.hue()<0?f.from():f.hue();
        knob(TotemStudio.STRIP_X+hue/359.*TotemStudio.STRIP_W,TotemStudio.STRIP_Y,32,f.tone());
        boolean own=f.hue()<0,hot=!own && f.hover()==TotemStudio.PLAIN;
        int y=h-56;
        m.box(TotemStudio.STRIP_X-6,y,w-2*TotemStudio.STRIP_X+12,42,21,hot?m.light?0xd3d9ea:0x3b3b43:m.hotTile());
        m.centeredControl("Original color",w/2,y+21,20,own?m.muted:m.text,w-80);
    }
    private void colors(TotemStudio.Colors f) {
        int w=TotemStudio.COLORS_W,x=TotemStudio.FIELD_X,y=TotemStudio.FIELD_Y,fw=TotemStudio.FIELD_W,fh=TotemStudio.FIELD_H;
        m.box(0,0,w,TotemStudio.COLORS_H,26,m.tile());
        var field=new RoundRectangle2D.Double(x,y,fw,fh,28,28);
        g.setPaint(new GradientPaint(x,0,Color.WHITE,x+fw,0,Color.getHSBColor(f.hue(),1,1)));
        g.fill(field);
        g.setPaint(new GradientPaint(0,y,new Color(0,true),0,y+fh,Color.BLACK));
        g.fill(field);
        int rgb=Color.HSBtoRGB(f.hue(),f.sat(),f.value())&0xffffff;
        knob(x+Math.clamp(f.sat()*fw,10.,fw-10.),y+Math.clamp((1-f.value())*fh,10.,fh-10.),28,rgb);
        rainbow(x,TotemStudio.HUE_Y-8,fw,16,0,1,1);
        knob(x+Math.clamp(f.hue()*fw,6.,fw-6.),TotemStudio.HUE_Y,30,Color.HSBtoRGB(f.hue(),1,1)&0xffffff);
        int cy=TotemStudio.CODE_Y+14;
        g.setColor(new Color(rgb));
        g.fill(new RoundRectangle2D.Double(x,cy-17,58,34,20,20));
        g.setColor(new Color(m.light?0x22000000:0x30ffffff,true));
        g.setStroke(new BasicStroke(2f));
        g.draw(new RoundRectangle2D.Double(x+1,cy-16,56,32,18,18));
        m.plain("#%06X".formatted(rgb),x+72,cy,23,Menu.SEMIBOLD,m.text);
        for (int i=0;i<24;i++) {
            boolean own=i>=16,there=!own || i-16<f.used().size();
            int sx=TotemStudio.swatchX(i),sy=TotemStudio.swatchY(i),side=TotemStudio.SWATCH,c=!there?m.hotTile():own?f.used().get(i-16):TotemCanvas.COLORS[i];
            boolean hot=there && f.hover()==TotemStudio.SWATCHES+i;
            int more=hot?2:0;
            g.setColor(new Color(c));
            g.fill(new RoundRectangle2D.Double(sx-more,sy-more,side+2*more,side+2*more,14,14));
            if (there && c==rgb) {
                g.setColor(new Color(m.text));
                g.setStroke(new BasicStroke(2.6f));
                g.draw(new RoundRectangle2D.Double(sx-3.5,sy-3.5,side+7,side+7,18,18));
            }
        }
        m.label("On this totem",x,TotemStudio.swatchY(16)-17,18,Menu.MEDIUM,m.secondary,fw);
    }

    // ---- The canvas ----
    private void tools(TotemStudio.Tools f) {
        int w=TotemStudio.TOOLS_W,side=TotemStudio.TOOL,left=(w-side)/2;
        m.box(0,0,w,TotemStudio.TOOLS_H,30,m.tile());
        for (int i=0;i<4;i++) tool(left,TotemStudio.toolY(i),side,TOOL_ICONS[i],f.tool()==i,f.hover()==TotemStudio.TOOL_+i);
        rule(w,TotemStudio.sizeY(0)-9);
        for (int i=0;i<3;i++) {
            int y=TotemStudio.sizeY(i),cy=y+28;
            boolean on=f.size()==i,hot=f.hover()==TotemStudio.SIZE+i;
            if (on || hot) {
                g.setColor(on?new Color(0x40000000|accent&0xffffff,true):new Color(m.hotTile()));
                g.fillRoundRect((w-56)/2,y,56,56,34,34);
            }
            double dot=i==0?9:i==1?17:28;
            g.setColor(new Color(on?m.gearColor(hot):hot?m.text:m.secondary));
            g.fill(new RoundRectangle2D.Double(w/2.-dot/2,cy-dot/2,dot,dot,4,4));
        }
        rule(w,TotemStudio.mirrorY()-9);
        tool(left,TotemStudio.mirrorY(),side,MenuIcon.FLIP,f.mirror(),f.hover()==TotemStudio.MIRROR);
    }
    private void rule(int w,int y) {
        g.setColor(new Color(m.light?0xcdd3e2:0x38383f));
        g.fillRoundRect(w/2-18,y,36,3,3,3);
    }
    private void tool(int x,int y,int side,MenuIcon icon,boolean on,boolean hot) {
        if (on || hot) {
            g.setColor(on?new Color(0x40000000|accent&0xffffff,true):new Color(m.hotTile()));
            g.fillRoundRect(x,y,side,side,42,42);
        }
        m.zone(x,y,side,side);
        icon.draw(g,x+side/2.,y+side/2.,32,on?m.gearColor(hot):hot?m.text:m.secondary);
    }
    private void edit(TotemStudio.Edit f) {
        int h=TotemStudio.BAR_H,side=TotemStudio.SMALL,y=(h-side)/2;
        m.box(0,0,TotemStudio.EDIT_W,h,h/2,m.tile());
        for (int i=0;i<4;i++) m.small(TotemStudio.editX(i),y,side,EDIT_ICONS[i],false,f.hover()==TotemStudio.UNDO+i,i==0?f.undoes():i==1?f.redoes():i!=2 || !f.empty());
        main(TotemStudio.EDIT_W-10-TotemStudio.DONE_W,y,TotemStudio.DONE_W,MenuIcon.CHECK,"Done",true,f.hover()==TotemStudio.DONE);
    }
}
