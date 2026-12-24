package nova.visuals;

import java.awt.Color;
import java.util.Locale;

/** Pointers use menu design coordinates. Keep hue even while RGB is gray or black. */
final class ColorPicker {
    static final int W=624, H=504, X=2019-W, Y=608;
    static final int PAD=28, SPAN=W-2*PAD, SV_Y=84, SV_H=186, HUE_Y=307;
    static final int SV=4, HUE=5, RESET=6, CLOSE=7, COPY=9, MOVE=10, ORIGINAL=11;
    static final int[] INPUT_X={28,28,222,416}, INPUT_W={248,180,180,180};
    static final int RGB_Y=344, HEX_Y=416, INPUT_H=60, COPY_X=244, SAMPLE_X=290, SAMPLE_W=W-PAD-SAMPLE_X;
    private double x=X,y=Y,grabX,grabY;
    private boolean moved;
    // The place the player has chosen, while the picker stands over a window of the studio.
    private double homeX=X,homeY=Y;
    private boolean lent;
    private DialogBounds bounds=DialogBounds.DEFAULT;
    void bounds(DialogBounds bounds) {
        this.bounds=bounds;
        x=bounds.x(x,W);
        y=bounds.y(y,H);
    }
    boolean open;
    WorldEffect target;
    int stop=-1, originalCustom;
    double hue,sat,value,progress;
    int rgb, original, savedRgb, hover=-1, field=-1, drag=-1;
    String edit="";
    boolean replace;
    private long last;
    /** Set while the first painting is on its way. The opening animation starts after it. */
    boolean waiting;
    int revision;

    void show(int color) { show(color,null,-1); }
    void showFor(TrackerDialog panel,int stop) {
        if (panel.panel()!=null || panel.outline() || panel.arrows() || panel.pearl() || panel.targetEsp() || panel.beaconRange() || panel.enchantHelper()) originalCustom=panel.customColor();
        int color=panel.panel()!=null?panel.panel().tint().rgb():panel.enchantHelper()?EnchantHelper.color():panel.beaconRange()?BeaconRange.color():panel.targetEsp()?(TargetEsp.custom>=0?TargetEsp.custom:HudSettings.style().visibleAccent()):panel.arrows()?ArrowPanel.color(HudSettings.style().accent()):panel.outline()?BlockOutline.color():panel.pearl()?PearlHelper.color():panel.fog()?FogPanel.colors[stop]:
                panel.jumpPulse()?JumpPulse.color(stop):panel.constellations()?Constellations.color(stop):panel.shatter()?Shatter.color(stop):panel.wings()?Wings.color(stop):panel.capes()?Capes.color(stop):panel.studio()?StudioPanel.color(stop):panel.auras()?Auras.color(stop):panel.trails()?Trails.color(stop):
                stop<0?panel.effect().color:Aurora.colors[stop];
        show(color,panel.effect(),stop);
        beside(panel);
    }
    /** Over the lower part of the settings, so that nothing hides the model of the studio. */
    void over(TrackerDialog panel) {
        x=bounds.x(panel.savedX()+(panel.width()-W)*.5,W);
        y=bounds.y(panel.bottom()-H-32,H);
        lent=true;
    }
    boolean panelColor() { return target==null && stop>=0; }
    int defaultColor(TrackerDialog panel) {
        if (accent()) return Appearance.DEFAULT.accent();
        if (panelColor()) {
            if (panel.arrows()) return ArrowPanel.GOLD;
            if (panel.panel()!=null || panel.outline() || panel.pearl() || panel.targetEsp() || panel.beaconRange() || panel.enchantHelper()) return HudSettings.style().accent();
            if (panel.fog()) return FogPanel.defaultColor(stop);
            if (panel.jumpPulse()) return JumpPulse.defaultColor(stop);
            if (panel.constellations()) return Constellations.defaultColor(stop);
            if (panel.shatter()) return Shatter.defaultColor(stop);
            if (panel.wings()) return Wings.defaultColor(stop);
            if (panel.capes()) return Capes.defaultColor(stop);
            if (panel.studio()) return StudioPanel.defaultColor(stop);
            return panel.auras()?Auras.defaultColor(stop):Trails.defaultColor(stop);
        }
        return stop>=0?Aurora.palette(Aurora.preset)[stop]:target.defaultColor;
    }
    boolean accent() { return target==null && stop<0; }

    void show(int color,WorldEffect effect,int stop) {
        if(lent) {
            x=homeX;
            y=homeY;
            lent=false;
        }
        homeX=x;
        homeY=y;
        this.stop=stop;
        target=effect;
        if(!moved) {
            x=accent()?X:(Menu.WIDTH-W)*.5;
            y=accent()?Y:(Menu.HEIGHT-H)*.5;
        }
        open=waiting=true;
        original=savedRgb=color;
        setRgb(color);
        last=System.nanoTime();
    }

    void hide() {
        open=false;
        last=System.nanoTime();
        drag=hover=field=-1;
        revision++;
    }

    void advance(long now,int point) {
        if (hover!=point) { hover=point; revision++; }
        double dt=waiting && open?0:Math.max(0,now-last)*1e-6;
        last=now;
        progress=Math.clamp(progress+(open?dt/180:-dt/115),0.0,1.0);
    }

    double scale() {
        double t=1-progress;
        return 1+0.125*t*t*(1.5-2.5*t);
    }
    double left() { return x+W*.5*(1-scale()); }
    double top() { return y+H*.5*(1-scale()); }
    boolean moved() { return moved; }
    int savedX() { return (int)Math.round(lent?homeX:x); }
    int savedY() { return (int)Math.round(lent?homeY:y); }
    void position(double px,double py) {
        moved=true;
        lent=false;
        x=bounds.x(px,W);
        y=bounds.y(py,H);
    }
    private void beside(TrackerDialog dialog) {
        if(moved) return;
        double right=dialog.savedX()+dialog.width()+22, left=dialog.savedX()-W-22;
        x=right<=Menu.WIDTH-bounds.left()-W ? right : bounds.x(left,W);
        y=bounds.y(dialog.savedY()+(dialog.height()-H)*.5,H);
    }
    void beginMove(double px,double py) {
        drag=MOVE;
        grabX=px-x;
        grabY=py-y;
    }
    double opacity() { return Math.min(1,progress*1.6); }

    void setRgb(int color) {
        rgb=color;
        float[] hsv=Color.RGBtoHSB(rgb>>16,(rgb>>8)&255,rgb&255,null);
        if (hsv[1]>0) hue=hsv[0];
        sat=hsv[1];
        value=hsv[2];
        revision++;
    }

    int hit(double px,double py) {
        if (!open) return -1;
        double x=(px-left())/scale(), y=(py-top())/scale();
        if (x<0 || y<0 || x>W || y>H) return -1;
        if (y<68) return x>=548?CLOSE:x>=398?RESET:MOVE;
        if (x>=PAD-14 && x<=W-PAD+14) {
            if (y>=SV_Y-8 && y<=SV_Y+SV_H+8) return SV;
            if (Math.abs(y-HUE_Y)<34) return HUE;
        }
        if (y>=HEX_Y && y<=HEX_Y+INPUT_H) {
            if (x>=SAMPLE_X && x<SAMPLE_X+SAMPLE_W/2) return ORIGINAL;
            if (x>=COPY_X-30 && x<=INPUT_X[0]+INPUT_W[0]) return COPY;
            if (x>=PAD && x<COPY_X-30) return 0;
        }
        if (y>=RGB_Y && y<=RGB_Y+INPUT_H) {
            for (int i=1;i<4;i++) if (x>=INPUT_X[i] && x<INPUT_X[i]+INPUT_W[i]) return i;
        }
        return -2;
    }

    void dragTo(double px,double py) {
        if (drag==MOVE) { position(px-grabX,py-grabY); return; }
        double x=Math.clamp(((px-left())/scale()-PAD)/SPAN,0.0,1.0);
        if (drag==SV) {
            sat=x;
            value=1-Math.clamp(((py-top())/scale()-SV_Y)/SV_H,0.0,1.0);
        } else if (drag==HUE) hue=x;
        else return;
        rgb=Color.HSBtoRGB((float)hue,(float)sat,(float)value)&0xffffff;
        revision++;
    }

    String display(int i) {
        if (field==i) return edit;
        return i==0 ? "%06X".formatted(rgb) : Integer.toString((rgb>>(24-8*i))&255);
    }

    void focus(int index) {
        field=-1;
        edit=index<0?"":display(index);
        field=index;
        replace=true;
        revision++;
    }

    void type(String input,boolean paste) {
        if (field<0) return;
        String part=input.trim().toUpperCase(Locale.ROOT);
        if (field==0 && part.startsWith("#")) part=part.substring(1);
        if (part.isEmpty()) return;
        String next=(replace || paste ? "" : edit)+part;
        if (field==0) {
            if (!next.matches("[0-9A-F]{1,6}")) return;
            if (next.length()==6) setRgb(Integer.parseInt(next,16));
        } else {
            if (!next.matches("[0-9]{1,3}")) return;
            int channel=Integer.parseInt(next);
            if (channel>255) return;
            int shift=24-8*field;
            setRgb((rgb & ~(255<<shift)) | channel<<shift);
        }
        edit=next;
        replace=false;
        revision++;
    }

    void backspace() {
        if (field<0) return;
        String shortened=replace || edit.isEmpty() ? "" : edit.substring(0,edit.length()-1);
        edit="";
        replace=false;
        type(shortened,false);
        revision++;
    }
}
