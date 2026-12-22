package nova.visuals;

/** Local coordinates are shared by the scaled drawing, dragging and input. */
final class TrackerDialog {
    static final int W=760,H=332,HEADER=92,SIZE_Y=150,EDIT_Y=264;
    static final int CLOSE=20, MOVE=21, EDIT_X=495, EDIT_W=233;
    private double x=(Menu.WIDTH-W)/2.,y=(Menu.HEIGHT-H)/2.,grabX,grabY,progress,amount;
    private long last;
    /** Set while the first painting is on its way. The opening animation starts after it. */
    boolean waiting;
    private DialogBounds bounds=DialogBounds.DEFAULT;
    void bounds(DialogBounds bounds) {
        this.bounds=bounds;
        position(x,y);
    }
    private void position(double left,double top) {
        x=bounds.x(left,width());
        y=bounds.y(top,height());
    }
    static final int ARMOR_H=210;
    static final int FLAT=4998, VOLUME=4999, MODE_X=476, MODE_W=90;
    static final int TILT=5100, TILT_LESS=5101, TILT_MORE=5102;
    static final int MAP_ZOOM=5103, ZOOM_LESS=5104, ZOOM_MORE=5105, ROTATION=5106;
    static final int MAP_COLUMN=540, MAP_H=HEADER+5*114;
    static final int ZOOM_Y=SIZE_Y, TILT_Y=ZOOM_Y+114, ROTATION_Y=TILT_Y+114;
    final Toggle rotation=new Toggle(Minimap.smoothRotation);
    boolean minimap() { return widget==Widget.MINIMAP; }
    int columnX() { return minimap() && inWorld?MAP_COLUMN:0; }
    int sizeY() { return minimap()?ROTATION_Y+114:SIZE_Y; }
    int editY() { return sizeY()+EDIT_Y-SIZE_Y; }
    int textureWidth() { return W+columnX(); }
    int textureHeight() { return minimap()?MAP_H:MAX_H; }
    enum Widget { ENEMY, ARMOR, INVENTORY, POTIONS, SKY, PARTICLES, TRAILS, AURAS, FOG, HANDS, OUTLINE, ARROWS, JUMP_PULSE, MINIMAP, CONSTELLATIONS, SHATTER, PEARL }
    static final int COLOR=40, STARS=41, MODE=42, COLOR_Y=246, MODE_Y=348;
    static final int MAX_H=Math.max(AuroraPanel.HEIGHT,TrailPanel.HEIGHT), AURORA_Y=447, AURORA_SPEED=30, SLOWER=31, FASTER=32, STOP=50;
    static final int PREVIEW=33, EYE_X=626;
    int worldRevision, colorStop=-1, auroraTab;
    int fogTab;
    static final int ACCENT=43;
    boolean arrows() { return widget==Widget.ARROWS; }
    int customColor() { return arrows()?ArrowPanel.custom:pearl()?PearlHelper.custom:BlockOutline.custom; }
    void customColor(int value) {
        if (arrows()) ArrowPanel.custom=value;
        else if (pearl()) PearlHelper.custom=value;
        else BlockOutline.custom=value;
    }
    boolean outline() { return widget==Widget.OUTLINE; }
    boolean hands() { return widget==Widget.HANDS; }
    boolean fog() { return widget==Widget.FOG; }
    boolean aurora() { return widget==Widget.SKY && WorldEffect.SKY.mode==1; }
    boolean pickColor, inWorld;
    private boolean previewSky;
    boolean canPreview() { return inWorld && (fog()?FogPanel.enabled:aurora() && WorldEffect.SKY.enabled); }
    boolean previewing() { return previewSky && canPreview(); }
    final Toggle stars=new Toggle(WorldEffect.SKY.stars);
    final Toggle smoothFollow=new Toggle(OutlinePanel.smooth);
    WorldEffect effect() {
        return widget==Widget.SKY?WorldEffect.SKY:widget==Widget.PARTICLES?WorldEffect.PARTICLES:null;
    }
    final PotionPreview preview=new PotionPreview();
    private String pressId;
    boolean potions() { return widget==Widget.POTIONS; }
    boolean trails() { return widget==Widget.TRAILS; }
    boolean auras() { return widget==Widget.AURAS; }
    boolean jumpPulse() { return widget==Widget.JUMP_PULSE; }
    boolean constellations() { return widget==Widget.CONSTELLATIONS; }
    boolean shatter() { return widget==Widget.SHATTER; }
    boolean pearl() { return widget==Widget.PEARL; }
    /** Panels with a style gallery, colors and a list of sliders. */
    boolean playerEffect() { return trails() || auras() || jumpPulse() || constellations() || shatter() || pearl(); }
    private Widget widget=Widget.ENEMY;
    private boolean open;
    Widget widget() { return widget; }
    int width() { return potions()?PotionPreview.W:textureWidth(); }
    int closeX() { return width()-49; }
    int minus() { return potions()?252:328; }
    int plus() { return potions()?436:598; }
    int start() { return minus()+45; }
    int end() { return plus()-45; }
    int height() { return minimap()?MAP_H:arrows()?ArrowPanel.HEIGHT:outline()?OutlinePanel.HEIGHT:hands()?KnifeGallery.HEIGHT:fog()?FogPanel.H:constellations()?Constellations.HEIGHT:shatter()?Shatter.HEIGHT:pearl()?PearlHelper.HEIGHT:jumpPulse()?JumpPulse.HEIGHT:auras()?AuraPanel.HEIGHT:trails()?TrailPanel.HEIGHT:aurora()?AuroraPanel.HEIGHT:effect()!=null?412:potions()?preview.height():widget==Widget.ARMOR?ARMOR_H:H; }
    int scale() {
        return switch(widget) {
            case ENEMY -> HudSettings.scale();
            case ARMOR -> HudSettings.armorScale();
            case INVENTORY -> HudSettings.inventoryScale();
            case MINIMAP -> Minimap.size;
            case POTIONS -> PotionHud.group.size;
            case SKY, PARTICLES -> effect().speed;
            case TRAILS, AURAS, JUMP_PULSE, CONSTELLATIONS, SHATTER, PEARL, FOG, HANDS, OUTLINE, ARROWS -> 0;
        };
    }
    private void scale(int value) {
        switch(widget) {
            case ENEMY -> HudSettings.scale(value);
            case ARMOR -> HudSettings.armorScale(value);
            case INVENTORY -> HudSettings.inventoryScale(value);
            case MINIMAP -> Minimap.size(value);
            case POTIONS -> PotionHud.scaleAll(value);
            case SKY, PARTICLES -> effect().speed=Math.clamp(value,0,WorldEffect.MAX_SPEED);
        }
    }
    private int pressed=-1;
    int hover=-1;

    boolean visible() { return open || progress>0; }
    boolean isOpen() { return open; }
    int savedX() { return (int)Math.round(x); }
    int savedY() { return (int)Math.round(y); }
    void restore(Widget widget,int left,int top,int tab) {
        show(widget);
        position(left,top);
        if (aurora()) auroraTab=Math.clamp(tab,0,AuroraPanel.TABS.length-1);
    }
    double amount() { return amount; }
    double zoom() { return .89+.11*amount(); }
    double left() { return x+width()*.5*(1-zoom()); }
    double top() { return y+height()*.5*(1-zoom())+24*(1-amount()); }
    void show(Widget widget) {
        double centerX=x+width()*.5,center=y+height()*.5;
        this.widget=widget;
        pickColor=previewSky=false;
        auroraTab=0;
        if (widget==Widget.SKY || playerEffect() || fog() || hands() || outline() || arrows()) worldRevision++;
        if (potions()) preview.open();
        position(centerX-width()*.5,center-height()*.5);
        open=waiting=true;
        last=System.nanoTime();
        hover=pressed=-1;
    }
    void hide() {
        finish();
        if (previewSky) { previewSky=false; worldRevision++; }
        open=false;
        last=System.nanoTime();
    }
    void advance(long now,double mx,double my) {
        if (waiting && open) last=now;
        if (potions()) {
            preview.refresh();
            y=bounds.y(y,height());
        }
        if (widget==Widget.SKY && stars.advance((now-last)*1e-9,hover==STARS)) worldRevision++;
        if (minimap() && rotation.advance((now-last)*1e-9,hover==ROTATION)) worldRevision++;
        if (outline() && smoothFollow.advance((now-last)*1e-9,hover==OutlinePanel.SMOOTH)) worldRevision++;
        progress=Math.clamp(progress+(now-last)/(open?195e6:-135e6),0,1);
        amount=ThemeTransition.radiusFraction(progress);
        last=now;
        hover=draggingSlider()?pressed:hit(mx,my);
    }
    private boolean draggingSlider() { return pressed==Menu.SIZE_CONTROL || pressed==TILT || pressed==MAP_ZOOM || pressed==AURORA_SPEED || AuroraPanel.isTrack(pressed) || TrailPanel.isTrack(pressed) || FogPanel.track(pressed) || OutlinePanel.track(pressed) || ArrowPanel.track(pressed); }
    int activeSliderY() {
        if (FogPanel.track(pressed)) return FogPanel.rowY(pressed-FogPanel.TRACK);
        if (TrailPanel.isTrack(pressed)) return constellations()?Constellations.rowY(pressed-TrailPanel.TRACK):shatter()?Shatter.rowY(pressed-TrailPanel.TRACK):pearl()?PearlHelper.rowY(pressed-TrailPanel.TRACK):jumpPulse()?JumpPulse.rowY(pressed-TrailPanel.TRACK):auras()?AuraPanel.rowY(pressed-TrailPanel.TRACK):TrailPanel.rowY(pressed-TrailPanel.TRACK);
        if (AuroraPanel.isTrack(pressed)) return AuroraPanel.rowY(pressed-AuroraPanel.TRACK);
        if (pressed==AURORA_SPEED) return AURORA_Y;
        if (pressed==TILT) return TILT_Y;
        if (pressed==MAP_ZOOM) return ZOOM_Y;
        if (pressed==Menu.SIZE_CONTROL) return sizeY();
        return -1;
    }
    private int hit(double mx,double my) {
        double px=(mx-left())/zoom(),py=(my-top())/zoom();
        if (px<0 || py<0 || px>width() || py>height()) return -1;
        if (Math.abs(px-closeX())<31 && Math.abs(py-HEADER/2)<31) return CLOSE;
        if (fog() && Math.abs(px-525)<60 && Math.abs(py-HEADER/2)<25) return TrailPanel.RESET;
        if ((aurora() || fog()) && Math.abs(px-EYE_X)<32 && Math.abs(py-HEADER/2)<28) return PREVIEW;
        if (playerEffect() && Math.abs(px-TrailPanel.RESET_X)<60 && Math.abs(py-HEADER/2)<25) return TrailPanel.RESET;
        px-=columnX();
        if ((arrows() || minimap()) && Math.abs(py-HEADER/2)<=27 && px>=MODE_X && px<MODE_X+2*MODE_W)
            return px<MODE_X+MODE_W?FLAT:VOLUME;
        if (py<HEADER) return MOVE;
        if (arrows()) return ArrowPanel.hit(px,py);
        if (outline()) return OutlinePanel.hit(px,py);
        if (hands()) return KnifeGallery.hit(px,py);
        if (fog()) return FogPanel.hit(px,py);
        if (trails()) return TrailPanel.hit(px,py);
        if (jumpPulse()) return JumpPulse.hit(px,py);
        if (constellations()) return Constellations.hit(px,py);
        if (shatter()) return Shatter.hit(px,py);
        if (pearl()) return PearlHelper.hit(px,py);
        if (auras()) return AuraPanel.hit(px,py);
        if (potions() && py>=198) return preview.hit(px,py);
        if (minimap() && Math.abs(py-ROTATION_Y)<=32 && Math.abs(px-687)<=50) return ROTATION;
        if (minimap() && Math.abs(py-ZOOM_Y)<=29) {
            if (Math.abs(px-minus())<=24) return ZOOM_LESS;
            if (Math.abs(px-plus())<=24) return ZOOM_MORE;
            if (px>=start()-18 && px<=end()+18) return MAP_ZOOM;
        }
        if (minimap() && Minimap.volume && Math.abs(py-TILT_Y)<=29) {
            if (Math.abs(px-minus())<=24) return TILT_LESS;
            if (Math.abs(px-plus())<=24) return TILT_MORE;
            if (px>=start()-18 && px<=end()+18) return TILT;
        }
        if (effect()!=null) {
            if (aurora() && Math.abs(py-AURORA_Y)<=29) {
                if (Math.abs(px-minus())<=24) return SLOWER;
                if (Math.abs(px-plus())<=24) return FASTER;
                if (px>=start()-18 && px<=end()+18) return AURORA_SPEED;
            }
            if (aurora() && py>=496) return AuroraPanel.hit(auroraTab,px,py);
            if (Math.abs(py-COLOR_Y)<=32) {
                if (px>=505 && px<=728) return COLOR;
                if (widget==Widget.SKY && px>=314 && px<=420) return STARS;
            }
            if (Math.abs(py-MODE_Y)<=33 && px>=236 && px<728) return MODE+(int)((px-236)/164);
        } else if (widget!=Widget.ARMOR && !potions() && Math.abs(py-editY())<=35 && px>=EDIT_X && px<=EDIT_X+EDIT_W) return Menu.EDIT_LAYOUT;
        if (Math.abs(py-sizeY())<=29) {
            if (Math.abs(px-minus())<=24) return Menu.SMALLER;
            if (Math.abs(px-plus())<=24) return Menu.LARGER;
            if (px>=start()-18 && px<=end()+18) return Menu.SIZE_CONTROL;
        }
        return -1;
    }
    void click(double mx,double my) {
        if (!open) return;
        pressed=hit(mx,my);
        pressId=potions()?preview.key(pressed):null;
        if (hands() && pressed==KnifeGallery.ROTATE) { grabX=mx; grabY=my; return; }
        if (pressed==MOVE) {
            grabX=mx-x;
            grabY=my-y;
        } else if (pressed==Menu.SMALLER || pressed==Menu.LARGER) {
            step(pressed==Menu.LARGER?1:-1);
        } else if (pressed==ZOOM_LESS || pressed==ZOOM_MORE) {
            adjustZoom(pressed==ZOOM_MORE?1:-1);
        } else if (pressed==TILT_LESS || pressed==TILT_MORE) {
            adjustTilt(pressed==TILT_MORE?1:-1);
        } else if (pressed==SLOWER || pressed==FASTER) {
            setAuroraSpeed(Aurora.speed+(pressed==FASTER?5:-5));
            HudSettings.save();
        } else if (arrows() && pressed>=ArrowPanel.LESS) {
            adjustArrow(pressed,pressed>=ArrowPanel.MORE?1:-1);
        } else if (outline() && pressed>=OutlinePanel.LESS && pressed<OutlinePanel.SMOOTH) {
            adjustOutline(pressed,pressed>=OutlinePanel.MORE?1:-1);
        } else if (fog() && pressed>=FogPanel.TRACK) {
            if (FogPanel.track(pressed)) drag(mx,my);
            else adjustFog(pressed,pressed>=FogPanel.MORE?1:-1);
        } else if (playerEffect() && pressed>=TrailPanel.STYLE) {
            if (TrailPanel.isTrack(pressed)) drag(mx,my);
            else if (pressed>=TrailPanel.LESS) adjustTrail(pressed,pressed>=TrailPanel.MORE?1:-1);
        } else if (aurora() && pressed>=AuroraPanel.LESS) {
            if (AuroraPanel.adjust(auroraTab,pressed,pressed>=AuroraPanel.MORE?1:-1)) worldRevision++;
        } else if (draggingSlider()) {
            drag(mx,my);
        } else if (pressed==CLOSE || mx<left() || mx>left()+width()*zoom() || my<top() || my>top()+height()*zoom()) {
            hide();
        }
    }
    private void setAuroraSpeed(int value) {
        int next=Math.clamp(value,0,WorldEffect.MAX_SPEED);
        if (next!=Aurora.speed) { Aurora.speed=next; worldRevision++; }
    }
    void drag(double mx,double my) {
        if (hands() && pressed==KnifeGallery.ROTATE) {
            KnifeGallery.rotate((mx-grabX)/zoom(),(my-grabY)/zoom());
            grabX=mx;
            grabY=my;
            return;
        }
        if (pressed==MOVE) {
            position(mx-grabX,my-grabY);
        } else if (ArrowPanel.track(pressed)) {
            if (ArrowPanel.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (OutlinePanel.track(pressed)) {
            if (OutlinePanel.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (FogPanel.track(pressed)) {
            if (FogPanel.drag(fogTab,pressed,(mx-left())/zoom())) worldRevision++;
        } else if (TrailPanel.isTrack(pressed)) {
            double px=(mx-left())/zoom();
            if (constellations()?Constellations.drag(pressed,px):shatter()?Shatter.drag(pressed,px):pearl()?PearlHelper.drag(pressed,px):jumpPulse()?JumpPulse.drag(pressed,px):auras()?AuraPanel.drag(pressed,px):TrailPanel.drag(pressed,px)) worldRevision++;
        } else if (AuroraPanel.isTrack(pressed)) {
            if (AuroraPanel.drag(auroraTab,pressed,(mx-left())/zoom())) worldRevision++;
        } else if (draggingSlider()) {
            double progress=((mx-left())/zoom()-columnX()-start())/(end()-start());
            if (pressed==MAP_ZOOM) {
                int value=Minimap.MIN_ZOOM+(int)Math.round(progress*(Minimap.MAX_ZOOM-Minimap.MIN_ZOOM));
                if (Minimap.zoom(value)) worldRevision++;
            } else if (pressed==TILT) {
                if (Minimap.tilt(Minimap.MIN_TILT+(int)Math.round(progress*(Minimap.MAX_TILT-Minimap.MIN_TILT))))
                    worldRevision++;
            } else if (pressed==AURORA_SPEED) setAuroraSpeed((int)Math.round(progress*WorldEffect.MAX_SPEED));
            else if (effect()!=null) scale((int)Math.round(progress*WorldEffect.MAX_SPEED));
            else scale(HudSettings.MIN+(int)Math.round(progress*(HudSettings.MAX-HudSettings.MIN)));
        }
    }
    boolean release(double mx,double my) {
        if (hands() && pressed>=KnifeGallery.ROTATE) {
            if (pressed==KnifeGallery.ROTATE) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                KnifeGallery.select(pressed);
                worldRevision++;
            }
            finish();
            return false;
        }
        if (draggingSlider() || pressed==MOVE) drag(mx,my);
        if (minimap() && pressed==ROTATION && hit(mx,my)==ROTATION) {
            rotation.flip();
            Minimap.smoothRotation=rotation.isOn();
            worldRevision++;
            HudSettings.save();
        } else if ((minimap() || arrows()) && (pressed==FLAT || pressed==VOLUME) && hit(mx,my)==pressed) {
            if (minimap()) Minimap.volume=pressed==VOLUME;
            else ArrowPanel.volume=pressed==VOLUME;
            worldRevision++;
            HudSettings.save();
        } else if ((outline() || arrows() || pearl()) && hit(mx,my)==pressed) {
            if (arrows() && pressed>=ArrowPanel.STYLE && pressed<ArrowPanel.STYLE+ArrowPanel.SHAPES.length) {
                ArrowPanel.shape=ArrowPanel.SHAPES[pressed-ArrowPanel.STYLE];
                worldRevision++;
                HudSettings.save();
            } else if (pressed==OutlinePanel.SMOOTH) {
                smoothFollow.flip();
                OutlinePanel.smooth=smoothFollow.isOn();
                worldRevision++;
                HudSettings.save();
            } else if (pressed>=OutlinePanel.STYLE && pressed<OutlinePanel.STYLE+OutlinePanel.MODES.length) {
                OutlinePanel.mode=OutlinePanel.MODES[pressed-OutlinePanel.STYLE];
                worldRevision++;
                HudSettings.save();
            } else if (pressed==ACCENT && customColor()!=-1) {
                customColor(-1);
                worldRevision++;
                HudSettings.save();
            } else if (pressed==COLOR) {
                colorStop=0;
                pickColor=true;
            }
        }
        if (pressed==PREVIEW && hit(mx,my)==PREVIEW && canPreview()) {
            previewSky=!previewSky;
            worldRevision++;
        }
        if (fog() && pressed>=TrailPanel.RESET && pressed<FogPanel.TRACK && hit(mx,my)==pressed) {
            if (pressed>=FogPanel.TAB) fogTab=pressed-FogPanel.TAB;
            else if (pressed>=FogPanel.COLOR) {
                colorStop=pressed-FogPanel.COLOR;
                pickColor=true;
            } else {
                if (pressed==TrailPanel.RESET) FogPanel.reset();
                else FogPanel.mode=pressed-FogPanel.MODE;
                HudSettings.save();
            }
            worldRevision++;
        }
        if (potions() && pressed>=PotionPreview.PREV && hit(mx,my)==pressed) preview.select(pressed,pressId);
        if (playerEffect() && pressed>=TrailPanel.STYLE && pressed<TrailPanel.TRACK && hit(mx,my)==pressed) {
            if (pressed==TrailPanel.COLOR || pressed==TrailPanel.COLOR+1) {
                colorStop=pressed-TrailPanel.COLOR;
                pickColor=true;
            } else if (constellations()?Constellations.select(pressed):shatter()?Shatter.select(pressed):pearl()?PearlHelper.select(pressed):jumpPulse()?JumpPulse.select(pressed):auras()?AuraPanel.select(pressed):TrailPanel.select(pressed)) {
                worldRevision++;
                HudSettings.save();
            }
        }
        if (effect()!=null && pressed>=COLOR && hit(mx,my)==pressed) {
            if (pressed>=AuroraPanel.TAB) {
                if (pressed<AuroraPanel.PRESET) {
                    auroraTab=pressed-AuroraPanel.TAB;
                    worldRevision++;
                } else if (pressed<=AuroraPanel.RESET) {
                    if (pressed==AuroraPanel.RESET) Aurora.applyPreset(Aurora.preset);
                    else Aurora.selectStyle(pressed-AuroraPanel.PRESET);
                    worldRevision++;
                    HudSettings.save();
                }
            } else if (pressed==COLOR || pressed>=STOP) {
                colorStop=pressed==COLOR?-1:pressed-STOP;
                pickColor=true;
            }
            else {
                if (pressed==STARS) { stars.flip(); effect().stars=stars.isOn(); }
                else {
                    double center=y+height()*.5;
                    effect().mode=pressed-MODE;
                    if (!aurora()) previewSky=false;
                    y=bounds.y(center-height()*.5,height());
                }
                worldRevision++;
                HudSettings.save();
            }
        }
        boolean edit=pressed==Menu.EDIT_LAYOUT && hit(mx,my)==pressed;
        finish();
        return edit;
    }
    void finish() {
        if (draggingSlider()) HudSettings.save();
        pressed=-1;
    }
    private void adjustTrail(int id,int direction) {
        if (constellations()?Constellations.adjust(id,direction):shatter()?Shatter.adjust(id,direction):pearl()?PearlHelper.adjust(id,direction):jumpPulse()?JumpPulse.adjust(id,direction):auras()?AuraPanel.adjust(id,direction):TrailPanel.adjust(id,direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustFog(int id,int direction) {
        if (FogPanel.adjust(fogTab,id,direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustArrow(int id,int direction) {
        if (ArrowPanel.adjust(id,direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustOutline(int id,int direction) {
        if (OutlinePanel.adjust(id,direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustZoom(int direction) {
        if (Minimap.zoom(Minimap.zoom+direction*Minimap.ZOOM_STEP)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustTilt(int direction) {
        if (Minimap.tilt(Minimap.tilt+direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    boolean fineStep(int direction) {
        if (!open || pressed!=-1) return false;
        if (minimap() && (hover==MAP_ZOOM || hover==ZOOM_LESS || hover==ZOOM_MORE)) {
            adjustZoom(direction);
            return true;
        }
        if (minimap() && Minimap.volume && (hover==TILT || hover==TILT_LESS || hover==TILT_MORE)) {
            adjustTilt(direction);
            return true;
        }
        if (arrows()) {
            adjustArrow(hover,direction);
            return true;
        }
        if (outline()) {
            adjustOutline(hover,direction);
            return true;
        }
        if (fog()) {
            adjustFog(hover,direction);
            return true;
        }
        if (playerEffect()) {
            if (hover>=TrailPanel.TRACK) adjustTrail(hover,direction);
            return true;
        }
        if (!aurora()) return false;
        if (hover==AURORA_SPEED || hover==SLOWER || hover==FASTER) {
            setAuroraSpeed(Aurora.speed+direction);
            HudSettings.save();
            return true;
        }
        if (hover<AuroraPanel.TRACK) return false;
        if (AuroraPanel.adjust(auroraTab,hover,direction)) worldRevision++;
        return true;
    }
    void step(int direction) {
        if (hands() && open) {
            KnifeGallery.select(KnifeGallery.MODEL+Math.floorMod(Hands.style+direction,Hands.NAMES.length));
            worldRevision++;
            return;
        }
        if (!open || fineStep(direction) || playerEffect() || outline() || arrows()) return;
        int previous=scale();
        scale(previous+direction*HudSettings.STEP);
        if (previous!=scale()) HudSettings.save();
    }
}
