package nova.visuals;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Collection;
import java.util.List;
import static nova.visuals.ShortcutDialog.*;
import static org.lwjgl.sdl.SDLScancode.*;

/** The board is rasterized on changes only. Its movement and hover use cached textures. */
final class ShortcutArt {
    private final Graphics2D g;
    private final boolean light;
    private final Color ink,muted,accent,visibleAccent,contrast,panel,border;
    private final Color letterFace,modifierFace,navFace,arrowFace,legend,keyEdge;
    private static final BasicStroke KEY_STROKE=new BasicStroke(1.6f);

    private ShortcutArt(Graphics2D g,Appearance style) {
        this.g=g;
        light=style.light();
        ink=color(0xededf0,0x202129);
        muted=color(0xa7a7ae,0x626677);
        panel=color(0x101011,0xfbfbfe);
        border=color(0x303033,0xcfd3df);
        letterFace=color(0x313134,0xf9fcfd);
        modifierFace=color(0x222225,0xcbdce9);
        navFace=color(0x2a2a2e,0xd6eaf5);
        arrowFace=color(0x424248,0x99c2d9);
        legend=color(0xf1f1f4,0x1b2b3c);
        keyEdge=new Color(light?0x1a000000:0x1affffff,true);
        accent=new Color(style.accent());
        visibleAccent=new Color(style.visibleAccent());
        contrast=(accent.getRed()*3+accent.getGreen()*6+accent.getBlue()>1490)
                ?new Color(0x131117):Color.WHITE;
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
    }

    private Color color(int dark,int bright) { return new Color(light?bright:dark); }
    private Color tint(int opacity) { return new Color((opacity<<24)|(accent.getRGB()&0xffffff),true); }
    private void box(int x,int y,int w,int h,int r,Paint fill,Color line) {
        var shape=new RoundRectangle2D.Float(x,y,w,h,2*r,2*r);
        g.setPaint(fill);
        g.fill(shape);
        if (line!=null) {
            g.setColor(line);
            g.setStroke(new BasicStroke(1.8f));
            g.draw(shape);
        }
    }
    private void stroke(Color color,float thickness) {
        g.setColor(color);
        g.setStroke(new BasicStroke(thickness,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    private void text(String value,int x,int cy,Font face,int size,Color color,boolean centered) {
        value=Lang.of(value);
        g.setColor(color);
        g.setFont(face.deriveFont((float)size));
        FontMetrics fm=g.getFontMetrics();
        float left=centered?x-fm.stringWidth(value)/2f:x;
        var metrics=g.getFont().getLineMetrics(value,g.getFontRenderContext());
        float base=cy+(metrics.getAscent()-metrics.getDescent())/2;
        if (!IconLayer.text(g,value,left,base)) g.drawString(value,left,base);
    }

    private void icon(int cx,int cy,Color c) {
        MenuIcon.BOARD.draw(g,cx,cy,38.92,c.getRGB());
    }

    static void binding(Graphics2D g,Appearance style,List<Integer> keys,boolean hot,RoundRectangle2D bounds,
                        boolean detached) {
        var a=new ShortcutArt(g,style);
        int w=a.chips(keys,0,0,576,false)+166;
        int left=2020-w;
        int top=290,height=100,radius=26;
        bounds.setRoundRect(left,top-Menu.SHORTCUT_OFFSET,w,height,2*radius,2*radius);
        if (detached) return;
        a.button(left,top,w,height,radius,hot);
        IconLayer.zone(g,left,top,w,height);
        a.icon(left+52,340,a.visibleAccent);
        a.bindingLabel(keys,left+94,340);
    }

    /** The button with the name of the player. */
    static void account(Graphics2D g,Appearance style,String name,boolean hot,int cy) {
        var a=new ShortcutArt(g,style);
        int left=Menu.ACCOUNT_X,w=Menu.ACCOUNT_W;
        a.button(left,cy-50,w,100,26,hot);
        IconLayer.zone(g,left,cy-50,w,100);
        MenuIcon.PERSON.draw(g,left+52,cy,38,a.visibleAccent.getRGB());
        var font=HudPaint.font(Menu.SEMIBOLD,28,name);
        float wide=HudPaint.width(g,font,name),room=w-94-72;
        if (wide>room) font=font.deriveFont(28*room/wide);
        HudPaint.text(g,font,name,a.ink.getRGB(),left+94,cy);
        a.stroke(a.muted,4);
        g.drawPolyline(new int[]{left+w-47,left+w-36,left+w-47},new int[]{cy-13,cy,cy+13},3);
    }

    private void button(int x,int y,int w,int h,int r,boolean hot) {
        box(x,y,w,h,r,hot?color(0x292929,0xe5e9f4):color(0x202020,0xf1f3f9),
                hot?color(0x484848,0x9ca8c0):color(0x323232,0xc3cadb));
    }

    private void bindingLabel(List<Integer> keys,int x,int y) {
        int end=x+chips(keys,x,y,576,true);
        stroke(muted,4);
        g.drawPolyline(new int[]{end+26,end+37,end+26},new int[]{y-13,y,y+13},3);
    }

    // Two stretchable backgrounds, a shared icon and the original key chips.
    static final int MORPH_W=1024,MORPH_H=128;
    static void paintMorph(BufferedImage image,Appearance style,List<Integer> keys,boolean hot) {
        Menu.render(image,MORPH_W,MORPH_H,style,m->{
            var a=new ShortcutArt(m.g,style);
            a.button(2,2,124,124,46,hot);
            a.box(130,2,124,124,46,a.panel,Menu.dialogBorder(a.light));
            a.icon(288,64,a.visibleAccent);
            a.bindingLabel(keys,328,64);
        });
    }

    // Keep the combination readable without pushing actions off the edge.
    private int chips(Collection<Integer> keys,int x,int cy,int limit,boolean draw) {
        FontMetrics fm=g.getFontMetrics(Menu.SEMIBOLD.deriveFont(27f));
        int used=0,remaining=keys.size();
        for (int code:keys) {
            String label=Lang.of(name(code));
            int gap=used==0?0:48;
            int w=Math.max(62,fm.stringWidth(label)+36);
            boolean fold=remaining>1 && used+gap+w+48+fm.stringWidth("+"+(remaining-1))+36>limit;
            if (fold || used+gap+w>limit) {
                label="+"+remaining;
                w=fm.stringWidth(label)+36;
                fold=true;
            }
            if (draw) {
                if (gap!=0) text("+",x+used+24,cy,Menu.MEDIUM,30,muted,true);
                int left=x+used+gap;
                box(left,cy-29,w,58,14,color(0x303033,0xffffff),color(0x47474b,0xc8ccda));
                text(label,left+w/2,cy,Menu.SEMIBOLD,27,ink,true);
            }
            used+=w+gap;
            if (fold) break;
            remaining--;
        }
        return used;
    }

    static void paint(BufferedImage image,Appearance style,ShortcutDialog dialog) {
        Menu.render(image,W,H,style,m->new ShortcutArt(m.g,style).draw(dialog));
    }

    private void draw(ShortcutDialog dialog) {
        g.setPaint(panel);
        g.fillRect(0,0,W,H);
        box(56,46,90,90,25,tint(light?36:44),tint(65));
        IconLayer.zone(g,56,46,90,90);
        icon(101,91,visibleAccent);
        text("Menu shortcut",172,65,Menu.SEMIBOLD,41,ink,false);
        text("Click keys to combine them, or press a shortcut on your keyboard.",173,118,Menu.REGULAR,26,muted,false);
        deck(dialog);
        text(dialog.saveError?"Could not save. Try again.":"Selected keys",58,924,Menu.MEDIUM,25,
                dialog.saveError?color(0xff9999,0xb82631):muted,false);
        if (dialog.selected.isEmpty()) text("Choose at least one key",58,987,Menu.MEDIUM,29,muted,false);
        else chips(dialog.selected,58,988,1190,true);
        for (Cap button:ACTIONS) action(button,dialog);
    }

    private void action(Cap b,ShortcutDialog dialog) {
        int x=b.x(),y=b.y(),cx=x+b.w()/2,cy=y+b.h()/2;
        switch (b.code()) {
            case CLOSE -> {
                IconLayer.zone(g,x,y,b.w(),b.h());
                MenuIcon.CROSS.draw(g,cx,cy,50,muted.getRGB());
            }
            case EXTRA -> {
                box(x,y,b.w(),b.h(),16,color(0x1c1c1e,0xf2f3f9),border);
                text(dialog.extra?"Compact":"More keys",cx-16,cy,Menu.MEDIUM,27,ink,true);
                stroke(muted,3);
                int d=dialog.extra?-7:7;
                g.drawPolyline(new int[]{x+253-d,x+253,x+253-d},new int[]{cy-10,cy,cy+10},3);
            }
            case RESET -> {
                box(x,y,b.w(),b.h(),21,color(0x222224,0xf1f2f7),border);
                IconLayer.zone(g,x,y,b.w(),b.h());
                MenuIcon.RESET.draw(g,cx-55,cy,35,muted.getRGB());
                text(b.text(),cx+21,cy,Menu.MEDIUM,28,ink,true);
            }
            case SAVE -> {
                boolean enabled=!dialog.selected.isEmpty();
                box(x,y,b.w(),b.h(),21,enabled?accent:border,null);
                Color c=enabled?contrast:muted;
                stroke(c,4);
                g.drawPolyline(new int[]{cx-63,cx-53,cx-35},new int[]{cy,cy+10,cy-10},3);
                text(b.text(),cx+21,cy,Menu.SEMIBOLD,29,c,true);
            }
            default -> text(b.text(),cx,cy,Menu.MEDIUM,28,muted,true);
        }
    }

    private void deck(ShortcutDialog dialog) {
        box(DECK_X,DECK_Y,DECK_W,DECK_H,30,new GradientPaint(0,DECK_Y,
                color(0x19191b,0xeaf5fa),0,DECK_Y+DECK_H,color(0x161618,0xe0f0f8)),keyEdge);
        for (Cap key:dialog.keys()) key(key,dialog.selected.contains(key.code()),dialog.extra);
    }

    static boolean modifier(int code) {
        return switch(code) {
            case SDL_SCANCODE_ESCAPE,SDL_SCANCODE_GRAVE,SDL_SCANCODE_TAB,SDL_SCANCODE_CAPSLOCK,
                    SDL_SCANCODE_RETURN,SDL_SCANCODE_BACKSPACE,SDL_SCANCODE_APPLICATION,
                    SDL_SCANCODE_KP_ENTER -> true;
            default -> code>=SDL_SCANCODE_LCTRL && code<=SDL_SCANCODE_RGUI;
        };
    }

    private static String shifted(int key) {
        if (key>=SDL_SCANCODE_1 && key<=SDL_SCANCODE_0)
            return String.valueOf("!@#$%^&*()".charAt(key-SDL_SCANCODE_1));
        return switch (key) {
            case SDL_SCANCODE_MINUS -> "_";
            case SDL_SCANCODE_EQUALS -> "+";
            case SDL_SCANCODE_LEFTBRACKET -> "{";
            case SDL_SCANCODE_RIGHTBRACKET -> "}";
            case SDL_SCANCODE_BACKSLASH -> "|";
            case SDL_SCANCODE_SEMICOLON -> ":";
            case SDL_SCANCODE_APOSTROPHE -> "\"";
            case SDL_SCANCODE_GRAVE -> "~";
            case SDL_SCANCODE_COMMA -> "<";
            case SDL_SCANCODE_PERIOD -> ">";
            case SDL_SCANCODE_SLASH -> "?";
            default -> null;
        };
    }

    private void key(Cap k,boolean on,boolean full) {
        int code=k.code(),x=k.x(),y=k.y(),w=k.w(),h=k.h(),cx=x+w/2,cy=y+h/2;
        boolean special=modifier(code), arrow=code>=SDL_SCANCODE_RIGHT && code<=SDL_SCANCODE_UP;
        boolean nav=code>=SDL_SCANCODE_INSERT && code<=SDL_SCANCODE_PAGEDOWN;
        Color face=on?accent:special?modifierFace:arrow?arrowFace:nav?navFace:letterFace;
        Color label=on?contrast:(arrow || (special && !light))?Color.WHITE:legend;
        int radius=full?8:10;
        // All states share the same silhouette. The 10% stroke stays inside it.
        box(x,y,w,h,radius,face,null);
        float inset=KEY_STROKE.getLineWidth()/2;
        g.setStroke(KEY_STROKE);
        g.setColor(keyEdge);
        g.draw(new RoundRectangle2D.Float(x+inset,y+inset,w-2*inset,h-2*inset,
                2*(radius-inset),2*(radius-inset)));
        int size=full?26:32;
        String upper=shifted(code);
        if (arrow) {
            arrow(code,cx,cy,label);
        } else if (upper!=null) {
            int column=x+(full?22:27);
            text(upper,column,y+Math.round(h*.27f),Menu.SEMIBOLD,full?21:26,label,true);
            text(k.text(),column,y+Math.round(h*.71f),Menu.SEMIBOLD,full?23:28,label,true);
        } else if (code>=SDL_SCANCODE_A && code<=SDL_SCANCODE_Z) {
            text(k.text(),x+(full?13:16),y+Math.round(h*.27f),Menu.SEMIBOLD,size,label,false);
        } else if (code==SDL_SCANCODE_SCROLLLOCK) {
            text("Scroll",cx,cy-h/7,Menu.SEMIBOLD,full?17:21,label,true);
            text("Lock",cx,cy+h/7,Menu.SEMIBOLD,full?17:21,label,true);
        } else if (code==SDL_SCANCODE_LGUI || code==SDL_SCANCODE_RGUI) {
            int d=full?12:15;
            g.setColor(label);
            for (int i=0;i<2;i++) for (int j=0;j<2;j++)
                g.fillRect(cx-d-2+i*(d+3),cy-d-2+j*(d+3),d,d);
        } else if (code==SDL_SCANCODE_RETURN || code==SDL_SCANCODE_BACKSPACE ||
                code==SDL_SCANCODE_LSHIFT || code==SDL_SCANCODE_RSHIFT) {
            command(k,full,label);
        } else if (code!=SDL_SCANCODE_SPACE) {
            int font=k.text().length()==1?size:full?20:24;
            while (font>15 && g.getFontMetrics(Menu.SEMIBOLD.deriveFont((float)font)).stringWidth(k.text())>w-12) font--;
            text(k.text(),cx,cy-1,Menu.SEMIBOLD,font,label,true);
        }
    }

    private void arrow(int code,int x,int y,Color label) {
        double angle=switch (code) {
            case SDL_SCANCODE_RIGHT -> Math.PI/2;
            case SDL_SCANCODE_LEFT -> -Math.PI/2;
            case SDL_SCANCODE_DOWN -> Math.PI;
            default -> 0;
        };
        var old=g.getTransform();
        g.rotate(angle,x,y);
        stroke(label,3.7f);
        g.drawLine(x,y-17,x,y+17);
        g.drawPolyline(new int[]{x-10,x,x+10},new int[]{y-7,y-17,y-7},3);
        g.setTransform(old);
    }

    private void command(Cap k,boolean full,Color label) {
        int font=k.code()==SDL_SCANCODE_BACKSPACE?(full?16:20):(full?20:25);
        int len=g.getFontMetrics(Menu.MEDIUM.deriveFont((float)font)).stringWidth(k.text());
        int mid=k.y()+k.h()/2-1;
        int x=k.x()+(k.w()-len)/2;
        var old=g.getTransform();
        g.translate(x-6,mid);
        if (full) g.scale(.81,.81);
        stroke(label,2.6f);
        if (k.code()==SDL_SCANCODE_BACKSPACE || k.code()==SDL_SCANCODE_RETURN) {
            int y=k.code()==SDL_SCANCODE_RETURN?4:0;
            g.drawLine(-14,y,14,y);
            if (y!=0) g.drawLine(14,y,14,-11);
            g.drawPolyline(new int[]{-6,-14,-6},new int[]{y-8,y,y+8},3);
        } else {
            g.drawPolygon(new int[]{0,13,6,6,-6,-6,-13},new int[]{-14,0,0,13,13,0,0},7);
        }
        g.setTransform(old);
        text(k.text(),x+(full?16:19),mid,Menu.MEDIUM,font,label,false);
    }
}
