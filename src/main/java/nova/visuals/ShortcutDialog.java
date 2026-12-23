package nova.visuals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import static org.lwjgl.sdl.SDLScancode.*;

/** All geometry is local to the keyboard. Input and painting use the same caps. */
final class ShortcutDialog {
    static final int W=2000, H=1060;
    static final int CLOSE=-1, RESET=-2, CLEAR=-3, SAVE=-4, EXTRA=-5;
    static final int DECK_X=56, DECK_Y=176, DECK_W=W-2*DECK_X, DECK_H=704;
    record Cap(int code,String text,int x,int y,int w,int h) {
        boolean contains(double px,double py) {
            return px>=x && px<x+w && py>=y && py<y+h;
        }
    }
    private static final Cap[] STANDARD=new Layout(false).build(), EXTENDED=new Layout(true).build();
    static final Cap[] ACTIONS={
        new Cap(CLOSE,"",1872,52,72,72),
        new Cap(EXTRA,"More keys",1524,52,304,74),
        new Cap(CLEAR,"Clear",1300,924,176,86),
        new Cap(RESET,"Reset",1494,924,216,86),
        new Cap(SAVE,"Save",1738,924,206,86)
    };

    // Key widths follow standard ANSI units. Round shared boundaries once so
    // the ends of staggered rows stay aligned in both layouts.
    private static final class Layout {
        private static final double NAV=15.25, NUM=18.5;
        private final List<Cap> caps=new ArrayList<>();
        private final boolean full;
        private final int pitch,left,top;

        Layout(boolean full) {
            this.full=full;
            pitch=full?81:100;
            left=(W-px(full?NUM+4:NAV+3))/2;
            top=DECK_Y+(DECK_H-px(6.28))/2;
        }

        private int px(double units) { return (int)Math.round(units*pitch); }
        private void add(double x,int row,double width,int key,String name) {
            int start=px(x), y=row<=0?px(row):px(row+.28);
            int gap=full?4:6;
            boolean tall=key==SDL_SCANCODE_KP_PLUS || key==SDL_SCANCODE_KP_ENTER;
            caps.add(new Cap(key,name,left+start+gap/2,top+y+gap/2,
                    px(x+width)-start-gap,pitch*(tall?2:1)-gap));
        }
        private void group(double x,int row,int first,String... labels) {
            for(int i=0;i<labels.length;i++) add(x+i,row,1,first+i,labels[i]);
        }
        private void characters(double x,int row,String labels) {
            for(int i=0;i<labels.length();i++) {
                char c=labels.charAt(i);
                int key=switch(c) {
                    case '0' -> SDL_SCANCODE_0;
                    case '-' -> SDL_SCANCODE_MINUS;
                    case '=' -> SDL_SCANCODE_EQUALS;
                    case '[' -> SDL_SCANCODE_LEFTBRACKET;
                    case ']' -> SDL_SCANCODE_RIGHTBRACKET;
                    case ';' -> SDL_SCANCODE_SEMICOLON;
                    case '\'' -> SDL_SCANCODE_APOSTROPHE;
                    case ',' -> SDL_SCANCODE_COMMA;
                    case '.' -> SDL_SCANCODE_PERIOD;
                    case '/' -> SDL_SCANCODE_SLASH;
                    default -> c<'A'?SDL_SCANCODE_1+c-'1':SDL_SCANCODE_A+c-'A';
                };
                add(x+i,row,1,key,String.valueOf(c));
            }
        }

        Cap[] build() {
            add(0,0,1,SDL_SCANCODE_ESCAPE,"Esc");
            for(int i=0;i<12;i++) add(1+i,0,1,SDL_SCANCODE_F1+i,"F"+(i+1));
            add(13,0,1,SDL_SCANCODE_PRINTSCREEN,"Prt Sc");
            add(14,0,1,SDL_SCANCODE_SCROLLLOCK,"Scroll Lock");
            add(NAV,0,1,SDL_SCANCODE_PAUSE,"Pause");

            add(0,1,1,SDL_SCANCODE_GRAVE,"\u0060");
            characters(1,1,"1234567890-=");
            add(13,1,2,SDL_SCANCODE_BACKSPACE,"Backspace");
            add(0,2,1.5,SDL_SCANCODE_TAB,"Tab");
            characters(1.5,2,"QWERTYUIOP[]");
            add(13.5,2,1.5,SDL_SCANCODE_BACKSLASH,"\\");
            add(0,3,1.75,SDL_SCANCODE_CAPSLOCK,"Caps Lock");
            characters(1.75,3,"ASDFGHJKL;'");
            add(12.75,3,2.25,SDL_SCANCODE_RETURN,"Enter");
            add(0,4,2.25,SDL_SCANCODE_LSHIFT,"Shift");
            characters(2.25,4,"ZXCVBNM,./");
            add(12.25,4,2.75,SDL_SCANCODE_RSHIFT,"Shift");
            add(0,5,1.25,SDL_SCANCODE_LCTRL,"Ctrl");
            add(1.25,5,1.25,SDL_SCANCODE_LGUI,"Win");
            add(2.5,5,1.25,SDL_SCANCODE_LALT,"Alt");
            add(3.75,5,6.25,SDL_SCANCODE_SPACE,"Space");
            add(10,5,1.25,SDL_SCANCODE_RALT,"Alt");
            add(11.25,5,1.25,SDL_SCANCODE_RGUI,"Win");
            add(12.5,5,1.25,SDL_SCANCODE_APPLICATION,"Menu");
            add(13.75,5,1.25,SDL_SCANCODE_RCTRL,"Ctrl");

            group(NAV,1,SDL_SCANCODE_INSERT,"Insert","Home","PgUp");
            group(NAV,2,SDL_SCANCODE_DELETE,"Delete","End","PgDn");
            add(NAV+1,4,1,SDL_SCANCODE_UP,"Up");
            add(NAV,5,1,SDL_SCANCODE_LEFT,"Left");
            add(NAV+1,5,1,SDL_SCANCODE_DOWN,"Down");
            add(NAV+2,5,1,SDL_SCANCODE_RIGHT,"Right");

            if (full) {
                add(NUM,0,1,SDL_SCANCODE_KP_EQUALS,"Num =");
                group(NUM,1,SDL_SCANCODE_NUMLOCKCLEAR,"Num","/","*","-");
                group(NUM,2,SDL_SCANCODE_KP_7,"7","8","9");
                group(NUM,3,SDL_SCANCODE_KP_4,"4","5","6");
                group(NUM,4,SDL_SCANCODE_KP_1,"1","2","3");
                add(NUM+3,2,1,SDL_SCANCODE_KP_PLUS,"+");
                add(NUM+3,4,1,SDL_SCANCODE_KP_ENTER,"Enter");
                add(NUM,5,2,SDL_SCANCODE_KP_0,"0");
                add(NUM+2,5,1,SDL_SCANCODE_KP_PERIOD,".");
            }
            return caps.toArray(Cap[]::new);
        }
    }

    private static Cap find(Cap[] bank,int code) {
        for (Cap cap:bank) if (cap.code==code) return cap;
        return null;
    }

    static String name(int code) {
        // Physical shortcuts saved with the old extended row still have labels.
        if (code>=SDL_SCANCODE_F13 && code<=SDL_SCANCODE_F24) return "F"+(13+code-SDL_SCANCODE_F13);
        if (code==SDL_SCANCODE_NONUSHASH) return "ISO #";
        if (code==SDL_SCANCODE_NONUSBACKSLASH) return "ISO \\";
        Cap key=find(STANDARD,code);
        if (key==null) key=find(EXTENDED,code);
        if (key==null) return "?";
        if (code>=SDL_SCANCODE_LCTRL && code<=SDL_SCANCODE_RGUI)
            return (code<SDL_SCANCODE_RCTRL?"Left ":"Right ")+key.text;
        if (code>SDL_SCANCODE_NUMLOCKCLEAR && code<=SDL_SCANCODE_KP_PERIOD) return "Num "+key.text;
        return code==SDL_SCANCODE_NUMLOCKCLEAR?"Num Lock":key.text;
    }

    /** The name of one key as it is written on it. The game would say the letter of the current keyboard layout, for which the fonts may have no sign. */
    static String key(int code) {
        String name=name(code);
        if (!name.equals("?")) return name;
        name=com.mojang.blaze3d.platform.InputConstants.getKey(new net.minecraft.client.input.KeyEvent(code,0,0)).getDisplayName().getString();
        return name==null || name.isBlank() || Menu.MEDIUM.canDisplayUpTo(name)>=0?"Key "+code:name;
    }

    final LinkedHashSet<Integer> selected=new LinkedHashSet<>();
    private final HashSet<Integer> held=new HashSet<>();
    private boolean replace;
    boolean open,extra,saveError;
    int revision;
    private long last;
    /** Set while the first painting is on its way. The opening animation starts after it. */
    boolean waiting;
    private double progress,amount,closeAmount,closeProgress,closeDuration;
    private double sourceX,sourceY,sourceWidth,sourceHeight;
    private double endX,endY,endWidth,endHeight;
    private DialogBounds bounds=DialogBounds.DEFAULT;
    private boolean moving;
    private double grabX,grabY;
    void bounds(DialogBounds bounds) {
        this.bounds=bounds;
        if (open) position(endX,endY);
    }
    void position(double x,double y) {
        endX=bounds.x(x,W);
        endY=bounds.y(y,H);
    }
    int savedX() { return (int)Math.round(endX); }
    int savedY() { return (int)Math.round(endY); }
    void drag(double x,double y) {
        if (moving) position(x-grabX,y-grabY);
    }
    void release(double x,double y) {
        drag(x,y);
        moving=false;
    }
    private double waveX,waveY;
    private final double[] hover=new double[256];
    Cap[] keys() { return extra?EXTENDED:STANDARD; }
    boolean visible() { return open || progress>0; }
    double amount() { return amount; }
    void anchor(java.awt.geom.RoundRectangle2D button,double cardTop) {
        // Include the two-pixel transparent padding around the dialog texture.
        sourceX=button.getX()-2;
        sourceY=cardTop+button.getY()-2;
        sourceWidth=button.getWidth()+4;
        sourceHeight=button.getHeight()+4;
        if (open) {
            waveX=button.getCenterX()-endX;
            waveY=cardTop+button.getCenterY()-endY;
        }
    }

    private double mix(double a,double b) {
        double t=open?amount:closeAmount>0?amount/closeAmount:0;
        return a+(b-a)*t;
    }
    double frameX() { return mix(sourceX,endX); }
    double frameY() { return mix(sourceY,endY); }
    double frameWidth() { return mix(sourceWidth,endWidth); }
    double frameHeight() { return mix(sourceHeight,endHeight); }
    // The frame changes aspect ratio. The keys and their hitboxes never do.
    double scale() { return Math.min(frameWidth()/W,frameHeight()/H); }
    double left() { return frameX()+(frameWidth()-W*scale())/2; }
    double top() { return frameY()+(frameHeight()-H*scale())/2; }
    double hover(Cap cap) { return hover[cap.code+5]; }

    // Time the ripple in real frame time, independently of the fast part of the frame's easing.
    double waveTime() {
        return open?progress:closeProgress>0?progress*progress/closeProgress:0;
    }
    double arrival(Cap cap) {
        double time=waveTime();
        if (time>=.94) return 1;
        double delay=switch (cap.code) {
            case CLOSE -> .18;
            case EXTRA -> .21;
            case SAVE -> .26;
            case RESET -> .30;
            case CLEAR -> .34;
            default -> {
                double dx=cap.x+cap.w*.5-waveX,dy=(cap.y+cap.h*.5-waveY)*1.25;
                yield .16+.37*Math.min(1,Math.sqrt(dx*dx+dy*dy)/1860);
            }
        };
        return Math.clamp((time-delay)/(cap.code<0?.32:.40),0,1);
    }

    void show(List<Integer> saved) {
        selected.clear();
        selected.addAll(saved);
        extra=saved.stream().anyMatch(k->find(STANDARD,k)==null && find(EXTENDED,k)!=null);
        open=replace=waiting=true;
        saveError=false;
        held.clear();
        java.util.Arrays.fill(hover,0);
        last=0;
        amount=progress=0;
        endX=(Menu.WIDTH-W)/2.0;
        endY=(Menu.HEIGHT-H)/2.0;
        endWidth=W;
        endHeight=H;
        revision++;
    }
    void hide() {
        if (!open) return;
        moving=false;
        // Save can change the width of the destination while still expanding.
        endX=frameX();
        endY=frameY();
        endWidth=frameWidth();
        endHeight=frameHeight();
        open=false;
        closeAmount=amount;
        closeProgress=progress;
        closeDuration=185_000_000.0*Math.sqrt(amount);
        held.clear();
        last=System.nanoTime();
    }

    private Cap hit(double x,double y) {
        for (Cap cap:ACTIONS) if (cap.contains(x,y) && arrival(cap)>=.62) return cap;
        for (Cap cap:keys()) if (cap.contains(x,y) && arrival(cap)>=.62) return cap;
        return null;
    }
    void advance(long now,double px,double py) {
        long elapsed=last==0 || waiting && open?0:Math.max(0,now-last);
        last=now;
        if (open) {
            progress=Math.min(1,progress+elapsed/320_000_000.0);
            amount=ThemeTransition.radiusFraction(progress);
        } else if (progress>0) {
            // Esc can reverse the expansion at any frame without snapping to full size.
            progress=Math.max(0,progress-closeProgress*elapsed/closeDuration);
            amount=closeAmount*(1-ThemeTransition.radiusFraction(1-progress/closeProgress));
        }
        double dt=elapsed*1e-6;
        Cap target=open && amount>.65?hit((px-left())/scale(),(py-top())/scale()):null;
        for(int i=0;i<hover.length;i++)
            hover[i]=Math.clamp(hover[i]+dt/(target!=null && target.code+5==i?100:-150),0.0,1.0);
    }

    void click(double px,double py) {
        if (!open || amount<=.65) return;
        double x=(px-left())/scale(),y=(py-top())/scale();
        if (x<0 || x>W || y<0 || y>H) { hide(); return; }
        if (amount>.95 && y<DECK_Y && x<ACTIONS[1].x()) {
            moving=true;
            grabX=px-endX;
            grabY=py-endY;
            return;
        }
        Cap target=hit(x,y);
        if (target==null) return;
        int k=target.code;
        saveError=false;
        switch(k) {
            case CLOSE -> hide();
            case EXTRA -> extra=!extra;
            case CLEAR -> { selected.clear(); replace=false; }
            case RESET -> {
                selected.clear();
                selected.add(SDL_SCANCODE_RSHIFT);
                extra=false;
                replace=true;
            }
            case SAVE -> {
                if (selected.isEmpty()) return;
                if (MenuKey.save(List.copyOf(selected))) hide();
                else saveError=true;
            }
            default -> {
                if (replace) selected.clear();
                replace=false;
                if (!selected.add(k)) selected.remove(k);
            }
        }
        revision++;
    }

    void physical(int code,boolean down) {
        if (!down) { held.remove(code); return; }
        if (!open || held.contains(code)) return;
        if (code==SDL_SCANCODE_ESCAPE) { hide(); return; }
        boolean extended=find(STANDARD,code)==null;
        if (!MenuShortcut.supported(code)) return;
        if (held.isEmpty()) selected.clear();
        held.add(code);
        selected.add(code);
        if (extended && find(EXTENDED,code)!=null) extra=true;
        replace=saveError=false;
        revision++;
    }
}

