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
        x=bounds.x(left,reach());
        y=bounds.y(top,pad.isOpen()?Math.max(height(),CrosshairPad.H):height());
        restX=Double.NaN;
    }
    /** The window beside the settings of the crosshair. It hangs on the right side of this one. */
    final CrosshairPad pad=new CrosshairPad();
    /** Set until that window is painted for the first time. */
    boolean waitingPad;
    // Where the player had this window before it made room.
    private double restX=Double.NaN,restY;
    private int reach() { return width()+(pad.isOpen()?CrosshairPad.GAP+CrosshairPad.W:0); }
    double padZoom() { return .89+.11*pad.amount()*amount(); }
    double padLeft() { return x+width()+CrosshairPad.GAP+CrosshairPad.W*.5*(1-padZoom())-46*(1-pad.amount()); }
    double padTop() { return y+CrosshairPad.H*.5*(1-padZoom())+24*(1-amount()); }
    private int padHit(double mx,double my) { return pad.hit((mx-padLeft())/padZoom(),(my-padTop())/padZoom()); }
    private void makeRoom(double dt) {
        pad.advance(dt,!waitingPad);
        if (!pad.isOpen() && Double.isNaN(restX)) return;
        double toX=pad.isOpen()?bounds.x(x,reach()):restX,toY=pad.isOpen()?bounds.y(y,Math.max(height(),CrosshairPad.H)):bounds.y(restY,height());
        if (pad.isOpen() && Double.isNaN(restX) && (toX!=x || toY!=y)) {
            restX=x;
            restY=y;
        }
        double part=1-Math.exp(-Math.min(dt,.05)*17);
        x+=(toX-x)*part;
        y+=(toY-y)*part;
        if (Math.abs(toX-x)>.3 || Math.abs(toY-y)>.3) return;
        x=toX;
        y=toY;
        if (!pad.isOpen()) restX=Double.NaN;
    }
    private void draw() {
        if (pad.isOpen()) return;
        waitingPad=!pad.visible();
        pad.open();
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
    int sizeY() { return minimap()?ROTATION_Y+114:watermark()?WatermarkHud.SIZE_Y:media()?MediaHud.SIZE_Y:SIZE_Y; }
    int editY() { return sizeY()+EDIT_Y-SIZE_Y; }
    boolean movingSwing() { return swings() && pressed==MOVE; }
    boolean swings() { return widget==Widget.HANDS_3D; }
    int textureWidth() { return swings()?SwingEditor.W:panel()!=null?panel().width():W+columnX(); }
    int textureHeight() { return swings()?SwingEditor.H:widget==Widget.CONFIGS?panel().height:minimap()?MAP_H:MAX_H; }
    enum Widget { ENEMY, ARMOR, INVENTORY, POTIONS, SKY, PARTICLES, TRAILS, AURAS, FOG, HANDS, OUTLINE, ARROWS, JUMP_PULSE, MINIMAP, CONSTELLATIONS, SHATTER, PEARL, WATERMARK, TIME_WEATHER, CROSSHAIR, SMOOTH_UI, NOTIFICATIONS, NAMETAG, UI_SOUNDS, WINGS, CAPES, STUDIO, MEDIA, WIDGETS, FULLBRIGHT, MOTION_BLUR, TARGET_ESP, ZOOM, FREELOOK, FAKE_PLAYER, SPAWNER_ZONE, BEACON_RANGE, MACE_HELPER, ENCHANT_HELPER,
        COOLDOWNS, CHUNK_ANIMATOR, CUSTOM_FOV, HAND_HIGHLIGHT, HANDS_3D, VIEW_MODEL, PREDICTION, CUSTOM_HITBOX, TNT_TIMER,
        AUTO_COMMAND, AUTO_FIX, AUTO_HEAL, AUTO_SELL, AUTO_SETHOME, AUTO_SPRINT, CART_FINDER, COORD_DROPPER, HIT_COUNTER,
        ITEM_RADIUS, KEY_COMMAND, PVP_SAVE, QUICK_REPORT, REGION_HELPER, SCOREBOARD, NAME_PROTECT, CHORUS_PREVIEW, ASPECT_RATIO, HOTBAR, PLAYER_LIST, TITLE_SCREEN,
        NO_RENDER, ATMOSPHERE, EXECUTION, SUKUNA, RASENGAN, CHIDORI, HOLLOW, SLOT_TIMER, AUCTION_SELL, AUCTION_HELPER, AUCTION_FILTER, KIT_COLLECTOR, GLASS_INVENTORY, BOSS_BARS, AUTO_TOOL, LOCK_SLOTS, AUTO_REFILL, EMOTES, FT_EVENTS, ACCOUNT_SWITCHER, WAYPOINTS, SHARED_MARKS, CHAT_ENHANCER, GRAFFITI, CONFIGS, RTX_SOUNDS, SHULKER_PREVIEW }
    static final int COLOR=40, STARS=41, MODE=42, COLOR_Y=246, MODE_Y=348;
    static final int MAX_H=Math.max(AuroraPanel.HEIGHT,TrailPanel.HEIGHT), AURORA_Y=447, AURORA_SPEED=30, SLOWER=31, FASTER=32, STOP=50;
    static final int PREVIEW=33, EYE_X=626;
    int worldRevision, colorStop=-1, auroraTab;
    int fogTab, handsTab, auraPage, targetEspPage;
    /** What the drawing of the window depends on besides the settings. */
    int tab() { return auras()?auraPage:targetEsp()?targetEspPage:handsTab; }
    static final int ACCENT=43;
    boolean arrows() { return widget==Widget.ARROWS; }
    boolean watermark() { return widget==Widget.WATERMARK; }
    boolean media() { return widget==Widget.MEDIA; }
    boolean timeWeather() { return widget==Widget.TIME_WEATHER; }
    boolean crosshair() { return widget==Widget.CROSSHAIR; }
    boolean smoothUi() { return widget==Widget.SMOOTH_UI; }
    boolean notifications() { return widget==Widget.NOTIFICATIONS; }
    boolean nametag() { return widget==Widget.NAMETAG; }
    boolean uiSounds() { return widget==Widget.UI_SOUNDS; }
    boolean widgets() { return widget==Widget.WIDGETS; }
    boolean fullbright() { return widget==Widget.FULLBRIGHT; }
    boolean motionBlur() { return widget==Widget.MOTION_BLUR; }
    boolean targetEsp() { return widget==Widget.TARGET_ESP; }
    boolean zoomWidget() { return widget==Widget.ZOOM; }
    boolean freelook() { return widget==Widget.FREELOOK; }
    boolean fakePlayer() { return widget==Widget.FAKE_PLAYER; }
    boolean spawnerZone() { return widget==Widget.SPAWNER_ZONE; }
    boolean beaconRange() { return widget==Widget.BEACON_RANGE; }
    boolean maceHelper() { return widget==Widget.MACE_HELPER; }
    boolean enchantHelper() { return widget==Widget.ENCHANT_HELPER; }
    /** The parts of this window. Null when it draws itself. */
    Panel panel() { return Panels.of(widget); }
    /** The small world on the stage of this window. Null without one. */
    MiniWorld.Scene scene() {
        return switch(widget) {
            case FULLBRIGHT -> MiniWorld.Scene.LIGHT;
            case MOTION_BLUR -> MiniWorld.Scene.BLUR;
            case ZOOM -> MiniWorld.Scene.ZOOM;
            case FREELOOK -> MiniWorld.Scene.FREELOOK;
            case FAKE_PLAYER -> MiniWorld.Scene.PLAYER;
            case SPAWNER_ZONE -> MiniWorld.Scene.SPAWNER;
            case BEACON_RANGE -> MiniWorld.Scene.BEACON;
            case MACE_HELPER -> MiniWorld.Scene.FALL;
            case FOG -> MiniWorld.Scene.FOG;
            default -> panel()==null?null:panel().scene();
        };
    }
    private Panel.Tint tint() { return panel()==null?null:panel().tint(); }
    int customColor() { return tint()!=null?tint().custom:enchantHelper()?EnchantHelper.custom:beaconRange()?BeaconRange.custom:targetEsp()?TargetEsp.custom:crosshair()?CrosshairHud.custom:arrows()?ArrowPanel.custom:pearl()?PearlHelper.custom:BlockOutline.custom; }
    void customColor(int value) {
        if (tint()!=null) tint().custom=value;
        else if (enchantHelper()) EnchantHelper.custom=value;
        else if (beaconRange()) BeaconRange.custom=value;
        else if (targetEsp()) TargetEsp.custom=value;
        else if (crosshair()) CrosshairHud.custom=value;
        else if (arrows()) ArrowPanel.custom=value;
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
    final Toggle[] smooth={new Toggle(SmoothUi.hotbar),new Toggle(SmoothUi.chat)};
    final Toggle sounds=new Toggle(UiSounds.enabled);
    final Toggle fullbrightDarkness=new Toggle(Fullbright.noDarkness);
    final Toggle targetHit=new Toggle(TargetEsp.hitAnimation);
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
    boolean wings() { return widget==Widget.WINGS; }
    boolean capes() { return widget==Widget.CAPES; }
    boolean studio() { return widget==Widget.STUDIO; }
    /** Panels with a style gallery, colors and a list of sliders. */
    boolean playerEffect() { return trails() || auras() || jumpPulse() || constellations() || shatter() || pearl() || wings() || capes() || studio(); }
    private Widget widget=Widget.ENEMY;
    private boolean open;
    Widget widget() { return widget; }
    int width() { return potions()?PotionPreview.W:textureWidth(); }
    int closeX() { return width()-49; }
    int minus() { return potions()?252:328; }
    int plus() { return potions()?436:598; }
    int start() { return minus()+45; }
    int end() { return plus()-45; }
    /** In the studio the player shows it all, so the stage of these windows is left out. This is how much of them it takes. */
    int fold() {
        return !fitted?0:hands() && handsTab==0?416:0;
    }
    int foldTop() { return hands()?190:100; }
    int height() { return whole()-fold(); }
    int whole() { return swings()?SwingEditor.H:panel()!=null?panel().height:spawnerZone()?SpawnerZone.HEIGHT:beaconRange()?BeaconRange.HEIGHT:maceHelper()?MaceHelper.HEIGHT:enchantHelper()?EnchantHelper.HEIGHT:fakePlayer()?FakePlayer.HEIGHT:targetEsp()?TargetEsp.HEIGHT:zoomWidget()?Zoom.HEIGHT:freelook()?Freelook.HEIGHT:fullbright()?Fullbright.HEIGHT:motionBlur()?MotionBlur.HEIGHT:studio()?StudioPanel.HEIGHT:wings()?Wings.HEIGHT:capes()?Capes.height():widgets()?WidgetsPanel.DIALOG_H:uiSounds()?UiSounds.DIALOG_H:nametag()?NameTagHud.DIALOG_H:notifications()?NotificationsHud.DIALOG_H:smoothUi()?SmoothUi.DIALOG_H:crosshair()?CrosshairHud.height():timeWeather()?TimeWeather.DIALOG_H:watermark()?WatermarkHud.DIALOG_H:media()?MediaHud.DIALOG_H:minimap()?MAP_H:arrows()?ArrowPanel.HEIGHT:outline()?OutlinePanel.HEIGHT:hands()?HandsPanel.height(handsTab):fog()?FogPanel.H:constellations()?Constellations.HEIGHT:shatter()?Shatter.HEIGHT:pearl()?PearlHelper.HEIGHT:jumpPulse()?JumpPulse.HEIGHT:auras()?AuraPanel.HEIGHT:trails()?TrailPanel.HEIGHT:aurora()?AuroraPanel.HEIGHT:effect()!=null?412:potions()?preview.height():widget==Widget.ARMOR?ARMOR_H:H; }
    int scale() {
        return switch(widget) {
            case ARMOR -> HudSettings.armorScale();
            case INVENTORY -> HudSettings.inventoryScale();
            case MINIMAP -> Minimap.size;
            case WATERMARK -> WatermarkHud.size;
            case MEDIA -> MediaHud.size;
            case POTIONS -> PotionHud.group.size;
            case SKY, PARTICLES -> effect().speed;
            default -> 0;
        };
    }
    private void scale(int value) {
        switch(widget) {
            case ARMOR -> HudSettings.armorScale(value);
            case INVENTORY -> HudSettings.inventoryScale(value);
            case MINIMAP -> Minimap.size(value);
            case WATERMARK -> WatermarkHud.size(value);
            case MEDIA -> MediaHud.size(value);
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
    boolean contains(double px,double py) {
        return visible() && (px>=left() && py>=top() && px<=left()+width()*zoom() && py<=top()+height()*zoom() || padHit(px,py)>=0);
    }
    // In the studio even the tallest window stays below the title of the page.
    private static final int ROOM=1236;
    // Placed: the player has dragged this window to another place of the studio.
    private boolean fitted,placed;
    void fit() { fitted=true; }
    private double size() { return fitted?Math.min(1,(double)ROOM/height()):1; }
    /** Puts the window at the right edge of the studio, in the middle of its height. */
    void dock(int right,double center) {
        fit();
        position(right-width()*.5*(1+size()),center-height()*.5);
    }
    /** Leaves the window where the player has moved it. */
    void center(double centerX,double centerY) {
        fit();
        placed=true;
        position(centerX-width()*.5,centerY-height()*.5);
    }
    /** Whether the window was last in the studio, at a place that the player has chosen. */
    boolean placed() { return placed; }
    double centerX() { return x+width()*.5; }
    double centerY() { return y+height()*.5; }
    /** The left (-1) or the right (1) edge of the open window. */
    double edge(int side) { return centerX()+side*width()*.5*size(); }
    double ceiling() { return centerY()-height()*.5*size(); }
    double bottom() { return y+height()*.5*(1+size()); }
    /** Gone at once, together with the page behind it. */
    void dismiss() {
        hide();
        progress=amount=0;
    }
    double amount() { return amount; }
    /** The line that is being written, in the menu: left, top, right and bottom. */
    double[] typing() {
        var line=Panel.focused;
        double x0=line==null?0:line.left(),x1=line==null?W:line.right(),cy=line==null?0:line.cy;
        return new double[]{left()+x0*zoom(),top()+(cy-32)*zoom(),left()+x1*zoom(),top()+(cy+32)*zoom()};
    }
    double zoom() { return (.89+.11*amount())*size(); }
    double left() { return x+width()*.5*(1-zoom())+(widget==Widget.CONFIGS?Panels.CONFIGS.shift():0); }
    double top() { return y+height()*.5*(1-zoom())+24*(1-amount()); }
    void show(Widget widget) {
        if (ServerPolicy.refuses(widget)) return;
        if (Panels.of(widget) instanceof Panel next && next.list!=null) next.list.rest();
        double centerX=x+width()*.5,center=y+height()*.5;
        pad.close();
        this.widget=widget;
        if(swings()) Panels.HANDS_3D.editor.open();
        // The layout editor and the chat change its settings as well.
        if (widget==Widget.ENEMY) Panels.ENEMY.sync();
        fitted=placed=false;
        pickColor=previewSky=false;
        auroraTab=0;
        handsTab=0;
        auraPage=AuraPanel.page(Auras.style);
        targetEspPage=TargetEsp.page(TargetEsp.mode);
        if (widget==Widget.SKY || playerEffect() || fog() || hands() || watermark() || media() || timeWeather() || crosshair() || smoothUi() || notifications() || nametag() || uiSounds() || widgets() || outline() || arrows() || fullbright() || motionBlur() || targetEsp() || zoomWidget() || freelook() || fakePlayer() || spawnerZone() || beaconRange() || maceHelper() || enchantHelper() || panel()!=null) worldRevision++;
        if (potions()) preview.open();
        if (swings()) position((Menu.WIDTH-width())*.5,(Menu.HEIGHT-height())*.5);
        else position(centerX-width()*.5,center-height()*.5);
        open=waiting=true;
        last=System.nanoTime();
        hover=pressed=-1;
        UiSounds.play(UiSounds.Kind.TAB);
    }
    void hide() {
        if(swings()) Panels.HANDS_3D.editor.release();
        finish();
        pad.close();
        Panel.blur();
        Zoom.listening=false;
        Freelook.listening=false;
        if (previewSky) { previewSky=false; worldRevision++; }
        if (open) UiSounds.play(UiSounds.Kind.CLOSE);
        open=false;
        last=System.nanoTime();
    }
    private int typed,drawn;
    void advance(long now,double mx,double my) {
        if (waiting && open) last=now;
        if (widget==Widget.CONFIGS) Panels.CONFIGS.advance(now);
        if (typed!=Panel.revision) {
            typed=Panel.revision;
            if (panel()!=null || zoomWidget() || freelook()) worldRevision++;
        }
        if (visible() && panel()!=null && panel().list!=null && panel().list.due(now,worldRevision) && panel().list.show(panel().view())) {
            panel().layout();
            y=bounds.y(y,height());
            worldRevision++;
        }
        if (capes() && drawn!=Friends.capeNews().ordinal()+100*CapeArt.revision.get()) {
            drawn=Friends.capeNews().ordinal()+100*CapeArt.revision.get();
            worldRevision++;
        }
        // Another way to color it, or a picture that has just come, can add a row.
        if (capes() || panel()==Panels.AUCTION_FILTER || panel()!=null && panel().folds()) y=bounds.y(y,height());
        if (potions()) {
            preview.refresh();
            y=bounds.y(y,height());
        }
        if (widget==Widget.SKY && stars.advance((now-last)*1e-9,hover==STARS)) worldRevision++;
        if (minimap() && rotation.advance((now-last)*1e-9,hover==ROTATION)) worldRevision++;
        if (outline() && smoothFollow.advance((now-last)*1e-9,hover==OutlinePanel.SMOOTH)) worldRevision++;
        if (uiSounds()) {
            if (sounds.isOn()!=UiSounds.enabled) sounds.flip();
            if (sounds.advance((now-last)*1e-9,hover==UiSounds.ENABLE)) worldRevision++;
        }
        if (fullbright()) {
            if (fullbrightDarkness.isOn()!=Fullbright.noDarkness) fullbrightDarkness.flip();
            if (fullbrightDarkness.advance((now-last)*1e-9,hover==Fullbright.OPT)) worldRevision++;
        }
        if (targetEsp()) {
            if (targetHit.isOn()!=TargetEsp.hitAnimation) targetHit.flip();
            if (targetHit.advance((now-last)*1e-9,hover==TargetEsp.HIT)) worldRevision++;
        }
        if (smoothUi()) for (int i=0;i<smooth.length;i++) {
            if (smooth[i].isOn()!=SmoothUi.on(i)) smooth[i].flip();
            if (smooth[i].advance((now-last)*1e-9,hover==SmoothUi.CHIP+i)) worldRevision++;
        }
        if (crosshair()) makeRoom((now-last)*1e-9);
        progress=Math.clamp(progress+(now-last)/(open?195e6:-135e6),0,1);
        amount=ThemeTransition.radiusFraction(progress);
        last=now;
        hover=draggingSlider()?pressed:hit(mx,my);
        pad.hover=hover>=CrosshairPad.ID?hover:-1;
        if (hover>=CrosshairPad.ID) hover=-1;
    }
    private boolean draggingSlider() { return pressed==MediaHud.DELAY || panel()!=null && panel().track(pressed)!=null || pressed==Menu.SIZE_CONTROL || pressed==TILT || pressed==MAP_ZOOM || pressed==AURORA_SPEED || AuroraPanel.isTrack(pressed) || TrailPanel.isTrack(pressed) || FogPanel.track(pressed) || OutlinePanel.track(pressed) || ArrowPanel.track(pressed) || HandsPanel.isTrack(pressed) || TimeWeather.isTrack(pressed) || CrosshairHud.isTrack(pressed) || SmoothUi.isTrack(pressed) || NotificationsHud.isTrack(pressed) || NameTagHud.isTrack(pressed) || UiSounds.isTrack(pressed) || WidgetsPanel.isTrack(pressed) || pressed==Fullbright.TRACK || MotionBlur.isTrack(pressed) || TargetEsp.isTrack(pressed) || Zoom.isTrack(pressed) || pressed==FakePlayer.TRACK || SpawnerZone.isTrack(pressed) || pressed==BeaconRange.TRACK || pressed==MaceHelper.TRACK; }
    int activeSliderY() {
        if (panel()!=null && panel().track(pressed)!=null) return panel().track(pressed).cy;
        if (SpawnerZone.isTrack(pressed)) return SpawnerZone.rowY(pressed-SpawnerZone.TRACK);
        if (pressed==BeaconRange.TRACK) return BeaconRange.OPACITY_Y;
        if (pressed==MaceHelper.TRACK) return MaceHelper.SIZE_Y;
        if (pressed==FakePlayer.TRACK) return FakePlayer.DIST_Y;
        if (pressed==Fullbright.TRACK) return Fullbright.STRENGTH_Y;
        if (MotionBlur.isTrack(pressed)) return MotionBlur.rowY(pressed-MotionBlur.TRACK);
        if (TargetEsp.isTrack(pressed)) return TargetEsp.rowY(pressed-TargetEsp.TRACK);
        if (Zoom.isTrack(pressed)) return Zoom.rowY(pressed-Zoom.TRACK);
        if (UiSounds.isTrack(pressed)) return UiSounds.VOL_Y;
        if (WidgetsPanel.isTrack(pressed)) return WidgetsPanel.SLIDER_Y;
        if (NameTagHud.isTrack(pressed)) return NameTagHud.rowY(pressed-NameTagHud.TRACK);
        if (NotificationsHud.isTrack(pressed)) return NotificationsHud.rowY(pressed-NotificationsHud.TRACK);
        if (SmoothUi.isTrack(pressed)) return SmoothUi.rowY(pressed-SmoothUi.TRACK);
        if (CrosshairHud.isTrack(pressed)) return CrosshairHud.rowY(pressed-CrosshairHud.TRACK);
        if (TimeWeather.isTrack(pressed)) return TimeWeather.SLIDER_Y;
        if (HandsPanel.isTrack(pressed)) return HandsPanel.rowY(pressed-HandsPanel.TRACK);
        if (FogPanel.track(pressed)) return FogPanel.rowY(pressed-FogPanel.TRACK);
        if (TrailPanel.isTrack(pressed)) return constellations()?Constellations.rowY(pressed-TrailPanel.TRACK):shatter()?Shatter.rowY(pressed-TrailPanel.TRACK):pearl()?PearlHelper.rowY(pressed-TrailPanel.TRACK):studio()?StudioPanel.rowY(pressed-TrailPanel.TRACK):wings()?Wings.rowY(pressed-TrailPanel.TRACK):capes()?Capes.rowY(pressed-TrailPanel.TRACK):jumpPulse()?JumpPulse.rowY(pressed-TrailPanel.TRACK):auras()?AuraPanel.rowY(pressed-TrailPanel.TRACK):TrailPanel.rowY(pressed-TrailPanel.TRACK);
        if (AuroraPanel.isTrack(pressed)) return AuroraPanel.rowY(pressed-AuroraPanel.TRACK);
        if (pressed==AURORA_SPEED) return AURORA_Y;
        if (pressed==TILT) return TILT_Y;
        if (pressed==MAP_ZOOM) return ZOOM_Y;
        if (pressed==MediaHud.DELAY) return MediaHud.DELAY_Y;
        if (pressed==Menu.SIZE_CONTROL) return sizeY();
        return -1;
    }
    private int hit(double mx,double my) {
        if (pad.isOpen()) {
            int beside=padHit(mx,my);
            if (beside>=0) return beside;
        }
        return hitLocal((mx-left())/zoom(),(my-top())/zoom());
    }
    /** True when the list of the window has taken the wheel. */
    boolean wheel(double mx,double my,double turn) {
        if (panel()==null || panel().list==null) return false;
        double px=(mx-left())/zoom(),py=(my-top())/zoom();
        if (px<0 || px>width() || !panel().list.over(px,py)) return false;
        if (panel().list.wheel(turn)) worldRevision++;
        return true;
    }
    int hitLocal(double px,double py) {
        if(swings()) return Panels.HANDS_3D.editor.hit(px,py);
        if (px<0 || py<0 || px>width() || py>height()) return -1;
        if (Math.abs(px-closeX())<31 && Math.abs(py-HEADER/2)<31) return CLOSE;
        if (fog() && Math.abs(px-525)<60 && Math.abs(py-HEADER/2)<25) return TrailPanel.RESET;
        if ((aurora() || fog()) && Math.abs(px-EYE_X)<32 && Math.abs(py-HEADER/2)<28) return PREVIEW;
        if ((playerEffect() || hands() || watermark() || media() || timeWeather() || crosshair() || smoothUi() || notifications() || nametag() || uiSounds() || widgets() || fullbright() || motionBlur() || targetEsp() || zoomWidget() || freelook() || fakePlayer() || spawnerZone() || beaconRange() || maceHelper() || enchantHelper() || panel()!=null && panel().resets()) && Math.abs(px-TrailPanel.RESET_X)<60 && Math.abs(py-HEADER/2)<25) return TrailPanel.RESET;
        if (py>=foldTop()) py+=fold();
        px-=columnX();
        if ((arrows() || minimap()) && Math.abs(py-HEADER/2)<=27 && px>=MODE_X && px<MODE_X+2*MODE_W)
            return px<MODE_X+MODE_W?FLAT:VOLUME;
        if (py<HEADER) return MOVE;
        if (panel()!=null) return panel().hit(px,py);
        if (arrows()) return ArrowPanel.hit(px,py);
        if (outline()) return OutlinePanel.hit(px,py);
        if (hands()) return HandsPanel.hit(handsTab,px,py);
        if (watermark()) {
            int chip=WatermarkHud.hit(px,py);
            if (chip>=0) return chip;
        }
        if (media()) {
            if (Math.abs(py-MediaHud.DELAY_Y)<=28) {
                if (Math.abs(px-minus())<=22) return MediaHud.EARLIER;
                if (Math.abs(px-plus())<=22) return MediaHud.LATER;
                if (px>=start()-18 && px<=end()+18) return MediaHud.DELAY;
            }
            int chip=MediaHud.hit(px,py);
            if (chip>=0) return chip;
        }
        if (timeWeather()) return TimeWeather.hit(px,py);
        if (crosshair()) return CrosshairHud.hit(px,py);
        if (smoothUi()) return SmoothUi.hit(px,py);
        if (notifications()) return NotificationsHud.hit(px,py);
        if (nametag()) return NameTagHud.hit(px,py);
        if (uiSounds()) return UiSounds.hit(px,py);
        if (widgets()) return WidgetsPanel.hit(px,py);
        if (fullbright()) return Fullbright.hit(px,py);
        if (motionBlur()) return MotionBlur.hit(px,py);
        if (targetEsp()) return TargetEsp.hit(targetEspPage,px,py);
        if (zoomWidget()) return Zoom.hit(px,py);
        if (freelook()) return Freelook.hit(px,py);
        if (fakePlayer()) return FakePlayer.hitUi(px,py);
        if (spawnerZone()) return SpawnerZone.hit(px,py);
        if (beaconRange()) return BeaconRange.hit(px,py);
        if (maceHelper()) return MaceHelper.hit(px,py);
        if (enchantHelper()) return EnchantHelper.hit(px,py);
        if (fog()) return FogPanel.hit(px,py);
        if (trails()) return TrailPanel.hit(px,py);
        if (jumpPulse()) return JumpPulse.hit(px,py);
        if (constellations()) return Constellations.hit(px,py);
        if (shatter()) return Shatter.hit(px,py);
        if (pearl()) return PearlHelper.hit(px,py);
        if (wings()) return Wings.hit(px,py);
        if (capes()) return Capes.hit(px,py);
        if (studio()) return StudioPanel.hit(px,py);
        if (auras()) return AuraPanel.hit(auraPage,px,py);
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
        if (pressed==CrosshairPad.MOVE) pressed=MOVE;
        if ((Panel.focused!=null || Panel.listening!=null) && (panel()==null || !panel().keeps(pressed))) Panel.blur();
        if (pressed>=CrosshairPad.ID) { pad.press(pressed,(mx-padLeft())/padZoom(),(my-padTop())/padZoom(),false); return; }
        if (hands() && pressed==KnifeGallery.ROTATE) { grabX=mx; grabY=my; return; }
        if (panel()!=null && pressed>=Panel.FIRST) {
            if (draggingSlider()) drag(mx,my);
            else if (panel().part(pressed) instanceof Panel.Slider) adjustPanel(pressed,pressed%Panel.ROOM==Panel.Slider.MORE?1:-1);
        } else if (pressed==MOVE) {
            grabX=mx-x;
            grabY=my-y;
        } else if (pressed==Menu.SMALLER || pressed==Menu.LARGER) {
            UiSounds.play(UiSounds.Kind.CLICK);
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
        } else if (fakePlayer() && (pressed==FakePlayer.TRACK || pressed==FakePlayer.LESS || pressed==FakePlayer.MORE)) {
            if (pressed==FakePlayer.TRACK) drag(mx,my);
            else adjustFakePlayer(pressed==FakePlayer.MORE?1:-1);
        } else if (spawnerZone() && (SpawnerZone.isTrack(pressed) || pressed>=SpawnerZone.LESS)) {
            if (SpawnerZone.isTrack(pressed)) drag(mx,my);
            else adjustSpawnerZone(pressed,pressed>=SpawnerZone.MORE?1:-1);
        } else if (beaconRange() && (pressed==BeaconRange.TRACK || pressed==BeaconRange.LESS || pressed==BeaconRange.MORE)) {
            if (pressed==BeaconRange.TRACK) drag(mx,my);
            else adjustBeaconRange(pressed==BeaconRange.MORE?1:-1);
        } else if (maceHelper() && (pressed==MaceHelper.TRACK || pressed==MaceHelper.LESS || pressed==MaceHelper.MORE)) {
            if (pressed==MaceHelper.TRACK) drag(mx,my);
            else adjustMaceHelper(pressed==MaceHelper.MORE?1:-1);
        } else if (fullbright() && (pressed==Fullbright.TRACK || pressed==Fullbright.LESS || pressed==Fullbright.MORE)) {
            if (pressed==Fullbright.TRACK) drag(mx,my);
            else adjustFullbright(pressed==Fullbright.MORE?1:-1);
        } else if (motionBlur() && (MotionBlur.isTrack(pressed) || pressed>=MotionBlur.LESS)) {
            if (MotionBlur.isTrack(pressed)) drag(mx,my);
            else adjustMotionBlur(pressed,pressed>=MotionBlur.MORE?1:-1);
        } else if (zoomWidget() && (Zoom.isTrack(pressed) || (pressed>=Zoom.LESS && pressed<Zoom.KEY))) {
            if (Zoom.isTrack(pressed)) drag(mx,my);
            else adjustZoomWidget(pressed,pressed>=Zoom.MORE?1:-1);
        } else if (targetEsp() && (TargetEsp.isTrack(pressed) || pressed>=TargetEsp.LESS)) {
            if (TargetEsp.isTrack(pressed)) drag(mx,my);
            else adjustTargetEsp(pressed,pressed>=TargetEsp.MORE?1:-1);
        } else if (uiSounds() && (pressed==UiSounds.TRACK || pressed==UiSounds.LESS || pressed==UiSounds.MORE)) {
            if (UiSounds.isTrack(pressed)) drag(mx,my);
            else adjustUiSounds(pressed==UiSounds.MORE?1:-1);
        } else if (widgets() && pressed>=WidgetsPanel.TRACK && pressed<WidgetsPanel.JOIN) {
            if (WidgetsPanel.isTrack(pressed)) drag(mx,my);
            else adjustWidgets(pressed==WidgetsPanel.MORE?1:-1);
        } else if (nametag() && pressed>=NameTagHud.TRACK) {
            if (NameTagHud.isTrack(pressed)) drag(mx,my);
            else adjustNameTag(pressed,pressed>=NameTagHud.MORE?1:-1);
        } else if (notifications() && pressed>=NotificationsHud.TRACK) {
            if (NotificationsHud.isTrack(pressed)) drag(mx,my);
            else adjustNotifications(pressed,pressed>=NotificationsHud.MORE?1:-1);
        } else if (smoothUi() && pressed>=SmoothUi.TRACK) {
            if (SmoothUi.isTrack(pressed)) drag(mx,my);
            else adjustSmoothUi(pressed,pressed>=SmoothUi.MORE?1:-1);
        } else if (crosshair() && pressed>=CrosshairHud.TRACK) {
            if (CrosshairHud.isTrack(pressed)) drag(mx,my);
            else adjustCrosshair(pressed,pressed>=CrosshairHud.MORE?1:-1);
        } else if (timeWeather() && pressed>=TimeWeather.TRACK) {
            if (TimeWeather.isTrack(pressed)) drag(mx,my);
            else adjustTimeWeather(pressed==TimeWeather.MORE?1:-1);
        } else if (hands() && pressed>=HandsPanel.TRACK) {
            if (HandsPanel.isTrack(pressed)) drag(mx,my);
            else adjustHands(pressed,pressed>=HandsPanel.MORE?1:-1);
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
    boolean erasing() { return pad.erasing(); }
    /** The other button of the mouse erases pixels of the crosshair. */
    boolean erase(double mx,double my) {
        int at=open && pressed==-1?hit(mx,my):-1;
        if (at<CrosshairPad.CELLS) return false;
        pressed=at;
        pad.press(at,0,0,true);
        return true;
    }
    void drag(double mx,double my) {
        if (pressed>=CrosshairPad.ID) { pad.drag((mx-padLeft())/padZoom(),(my-padTop())/padZoom()); return; }
        if (hands() && pressed==KnifeGallery.ROTATE) {
            KnifeGallery.rotate((mx-grabX)/zoom(),(my-grabY)/zoom());
            grabX=mx;
            grabY=my;
            return;
        }
        if (pressed==MOVE) {
            position(mx-grabX,my-grabY);
            placed=fitted;
        } else if (panel()!=null && panel().track(pressed)!=null) {
            if (panel().track(pressed).drag((mx-left())/zoom())) {
                panel().changed();
                worldRevision++;
            }
        } else if (ArrowPanel.track(pressed)) {
            if (ArrowPanel.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (OutlinePanel.track(pressed)) {
            if (OutlinePanel.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (pressed==FakePlayer.TRACK) {
            if (FakePlayer.drag((mx-left())/zoom())) worldRevision++;
        } else if (SpawnerZone.isTrack(pressed)) {
            if (SpawnerZone.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (pressed==BeaconRange.TRACK) {
            if (BeaconRange.drag((mx-left())/zoom())) worldRevision++;
        } else if (pressed==MediaHud.DELAY) {
            double t=Math.clamp(((mx-left())/zoom()-start())/(end()-start()),0.,1.);
            if (MediaHud.setDelay((int)Math.round((2*t-1)*MediaHud.LIMIT))) worldRevision++;
        } else if (pressed==MaceHelper.TRACK) {
            if (MaceHelper.drag((mx-left())/zoom())) worldRevision++;
        } else if (pressed==Fullbright.TRACK) {
            if (Fullbright.drag((mx-left())/zoom())) worldRevision++;
        } else if (MotionBlur.isTrack(pressed)) {
            if (MotionBlur.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (Zoom.isTrack(pressed)) {
            if (Zoom.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (TargetEsp.isTrack(pressed)) {
            if (TargetEsp.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (UiSounds.isTrack(pressed)) {
            if (UiSounds.drag((mx-left())/zoom())) {
                worldRevision++;
                UiSounds.play(UiSounds.Kind.CLICK);
            }
        } else if (WidgetsPanel.isTrack(pressed)) {
            if (WidgetsPanel.drag((mx-left())/zoom())) worldRevision++;
        } else if (NameTagHud.isTrack(pressed)) {
            if (NameTagHud.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (NotificationsHud.isTrack(pressed)) {
            if (NotificationsHud.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (SmoothUi.isTrack(pressed)) {
            if (SmoothUi.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (CrosshairHud.isTrack(pressed)) {
            if (CrosshairHud.drag(pressed,(mx-left())/zoom())) worldRevision++;
        } else if (TimeWeather.isTrack(pressed)) {
            if (TimeWeather.drag((mx-left())/zoom())) worldRevision++;
        } else if (HandsPanel.isTrack(pressed)) {
            if (HandsPanel.drag(handsTab,pressed,(mx-left())/zoom())) worldRevision++;
        } else if (FogPanel.track(pressed)) {
            if (FogPanel.drag(fogTab,pressed,(mx-left())/zoom())) worldRevision++;
        } else if (TrailPanel.isTrack(pressed)) {
            double px=(mx-left())/zoom();
            if (constellations()?Constellations.drag(pressed,px):shatter()?Shatter.drag(pressed,px):pearl()?PearlHelper.drag(pressed,px):studio()?StudioPanel.drag(pressed,px):wings()?Wings.drag(pressed,px):capes()?Capes.drag(pressed,px):jumpPulse()?JumpPulse.drag(pressed,px):auras()?AuraPanel.drag(pressed,px):TrailPanel.drag(pressed,px)) worldRevision++;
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
        if (pressed>=CrosshairPad.ID) {
            pad.release();
            finish();
            return false;
        }
        if (panel()!=null && (pressed>=TrailPanel.RESET || pressed==ACCENT || pressed==COLOR)) {
            boolean layout=false;
            if (draggingSlider()) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) panel().reset();
                else if (pressed==ACCENT) customColor(-1);
                else if (pressed==COLOR) { colorStop=0; pickColor=true; }
                else layout=panel().select(pressed);
                panel().changed();
                if (widget!=Widget.CONFIGS) HudSettings.save();
                worldRevision++;
            }
            finish();
            return layout;
        }
        if (fakePlayer() && pressed>=TrailPanel.RESET) {
            if (pressed==FakePlayer.TRACK) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { FakePlayer.reset(); HudSettings.save(); }
                else if (pressed>=FakePlayer.ARMOR_ID && pressed<FakePlayer.ARMOR_ID+FakePlayer.ARMOR.length) {
                    FakePlayer.armorMode=pressed-FakePlayer.ARMOR_ID;
                    HudSettings.save();
                } else if (pressed>=FakePlayer.OPT && pressed<FakePlayer.OPT+FakePlayer.OPTIONS.length) {
                    FakePlayer.options[pressed-FakePlayer.OPT]=!FakePlayer.options[pressed-FakePlayer.OPT];
                    HudSettings.save();
                } else if (pressed==FakePlayer.MOVE) {
                    FakePlayer.moveHere();
                    UiSounds.play(UiSounds.Kind.CLICK);
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (fullbright() && pressed>=TrailPanel.RESET) {
            if (pressed==Fullbright.TRACK) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) Fullbright.reset();
                else if (pressed>=Fullbright.MODE && pressed<Fullbright.MODE+Fullbright.MODES.length) Fullbright.mode=pressed-Fullbright.MODE;
                else if (pressed==Fullbright.OPT && !ServerPolicy.limited(TrackerDialog.Widget.FULLBRIGHT)) Fullbright.noDarkness=!Fullbright.noDarkness;
                HudSettings.save();
                worldRevision++;
            }
            finish();
            return false;
        }
        if (motionBlur() && pressed>=TrailPanel.RESET) {
            if (MotionBlur.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) MotionBlur.reset();
                else if (pressed>=MotionBlur.MODE && pressed<MotionBlur.MODE+MotionBlur.MODES.length) MotionBlur.mode=pressed-MotionBlur.MODE;
                else if (pressed>=MotionBlur.OPT && pressed<MotionBlur.OPT+MotionBlur.OPTIONS.length) MotionBlur.options[pressed-MotionBlur.OPT]=!MotionBlur.options[pressed-MotionBlur.OPT];
                HudSettings.save();
                worldRevision++;
            }
            finish();
            return false;
        }
        if (zoomWidget() && pressed>=TrailPanel.RESET) {
            if (Zoom.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { Zoom.reset(); HudSettings.save(); }
                else if (pressed>=Zoom.OPT && pressed<Zoom.OPT+Zoom.OPTIONS.length) {
                    Zoom.options[pressed-Zoom.OPT]=!Zoom.options[pressed-Zoom.OPT];
                    HudSettings.save();
                } else if (pressed==Zoom.KEY) {
                    Zoom.listening=!Zoom.listening;
                    Freelook.listening=false;
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (freelook() && pressed>=TrailPanel.RESET) {
            if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { Freelook.reset(); HudSettings.save(); }
                else if (pressed>=Freelook.OPT && pressed<Freelook.OPT+Freelook.OPTIONS.length) {
                    Freelook.options[pressed-Freelook.OPT]=!Freelook.options[pressed-Freelook.OPT];
                    HudSettings.save();
                } else if (pressed==Freelook.KEY) {
                    Freelook.listening=!Freelook.listening;
                    Zoom.listening=false;
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (targetEsp() && (pressed>=TrailPanel.RESET || pressed==ACCENT || pressed==COLOR || pressed==STOP)) {
            if (TargetEsp.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { TargetEsp.reset(); targetEspPage=TargetEsp.page(TargetEsp.mode); HudSettings.save(); }
                else if (pressed>=TargetEsp.MODE && pressed<TargetEsp.MODE+TargetEsp.MODES.length) { TargetEsp.mode=pressed-TargetEsp.MODE; HudSettings.save(); }
                else if (pressed>=TargetEsp.PAGE && pressed<TargetEsp.PAGE+TargetEsp.PAGES.length) { targetEspPage=pressed-TargetEsp.PAGE; }
                else if (pressed>=TargetEsp.TARGET && pressed<TargetEsp.TARGET+TargetEsp.TARGETS.length) { TargetEsp.targetMode=pressed-TargetEsp.TARGET; HudSettings.save(); }
                else if (pressed==TargetEsp.HIT) { TargetEsp.hitAnimation=!TargetEsp.hitAnimation; HudSettings.save(); }
                else if (pressed==ACCENT) { TargetEsp.custom=-1; HudSettings.save(); }
                else if (pressed==STOP) { TargetEsp.custom=-2; HudSettings.save(); }
                else if (pressed==COLOR) { colorStop=0; pickColor=true; }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (spawnerZone() && pressed>=TrailPanel.RESET) {
            if (SpawnerZone.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { SpawnerZone.reset(); HudSettings.save(); }
                else if (pressed>=SpawnerZone.OPT && pressed<SpawnerZone.OPT+SpawnerZone.OPTIONS.length) { SpawnerZone.options[pressed-SpawnerZone.OPT]=!SpawnerZone.options[pressed-SpawnerZone.OPT]; HudSettings.save(); }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (beaconRange() && (pressed>=TrailPanel.RESET || pressed==ACCENT || pressed==COLOR)) {
            if (pressed==BeaconRange.TRACK) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { BeaconRange.reset(); HudSettings.save(); }
                else if (pressed>=BeaconRange.OPT && pressed<BeaconRange.OPT+BeaconRange.OPTIONS.length) { BeaconRange.options[pressed-BeaconRange.OPT]=!BeaconRange.options[pressed-BeaconRange.OPT]; HudSettings.save(); }
                else if (pressed==ACCENT) { BeaconRange.custom=-1; HudSettings.save(); }
                else if (pressed==COLOR) { colorStop=0; pickColor=true; }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (maceHelper() && pressed>=TrailPanel.RESET) {
            if (pressed==MaceHelper.TRACK) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { MaceHelper.reset(); HudSettings.save(); }
                else if (pressed>=MaceHelper.OPT && pressed<MaceHelper.OPT+MaceHelper.OPTIONS.length) { MaceHelper.options[pressed-MaceHelper.OPT]=!MaceHelper.options[pressed-MaceHelper.OPT]; HudSettings.save(); }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (enchantHelper() && (pressed>=TrailPanel.RESET || pressed==ACCENT || pressed==COLOR)) {
            if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { EnchantHelper.reset(); HudSettings.save(); }
                else if (pressed>=EnchantHelper.OPT && pressed<EnchantHelper.OPT+EnchantHelper.OPTIONS.length) { EnchantHelper.options[pressed-EnchantHelper.OPT]=!EnchantHelper.options[pressed-EnchantHelper.OPT]; HudSettings.save(); }
                else if (pressed>=EnchantHelper.CHIP && pressed<EnchantHelper.CHIP+EnchantHelper.ENCHANTS.length) { EnchantHelper.selected[pressed-EnchantHelper.CHIP]=!EnchantHelper.selected[pressed-EnchantHelper.CHIP]; HudSettings.save(); }
                else if (pressed==ACCENT) { EnchantHelper.custom=-1; HudSettings.save(); }
                else if (pressed==COLOR) { colorStop=0; pickColor=true; }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (uiSounds() && pressed>=TrailPanel.RESET) {
            if (UiSounds.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) {
                    UiSounds.reset();
                    HudSettings.save();
                    UiSounds.play(UiSounds.Kind.TOGGLE_ON,true);
                } else if (pressed==UiSounds.ENABLE) {
                    UiSounds.enabled=!UiSounds.enabled;
                    HudSettings.save();
                    UiSounds.play(UiSounds.enabled?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF,true);
                } else if (pressed>=UiSounds.PACK && pressed<UiSounds.PACK+UiSounds.PACKS.length) {
                    UiSounds.packIndex=pressed-UiSounds.PACK;
                    HudSettings.save();
                    UiSounds.play(UiSounds.Kind.TOGGLE_ON,true);
                } else if (pressed>=UiSounds.PREVIEW && pressed<UiSounds.PREVIEW+UiSounds.KINDS.length) {
                    UiSounds.play(UiSounds.KINDS[pressed-UiSounds.PREVIEW],true);
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (widgets() && pressed>=TrailPanel.RESET) {
            if (WidgetsPanel.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) WidgetsPanel.reset();
                else if (pressed>=WidgetsPanel.JOIN) HudSettings.merge(pressed==WidgetsPanel.JOIN);
                HudSettings.save();
                worldRevision++;
            }
            finish();
            return false;
        }
        if (nametag() && pressed>=TrailPanel.RESET) {
            if (NameTagHud.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { NameTagHud.reset(); HudSettings.save(); }
                else if (pressed>=NameTagHud.CHIP && pressed<NameTagHud.CHIP+NameTagHud.CHIPS.length) {
                    NameTagHud.chips[pressed-NameTagHud.CHIP]=!NameTagHud.chips[pressed-NameTagHud.CHIP];
                    HudSettings.save();
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (notifications() && pressed>=TrailPanel.RESET) {
            if (NotificationsHud.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { NotificationsHud.reset(); HudSettings.save(); }
                else if (pressed==NotificationsHud.TEST) NotificationsHud.testToast();
                else if (pressed==NotificationsHud.CHIP+NotificationsHud.POSITION) {
                    finish();
                    return true;
                }
                else if (pressed>=NotificationsHud.CHIP && pressed<NotificationsHud.CHIP+NotificationsHud.CHIPS.length) {
                    NotificationsHud.chips[pressed-NotificationsHud.CHIP]=!NotificationsHud.chips[pressed-NotificationsHud.CHIP];
                    HudSettings.save();
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (smoothUi() && pressed>=TrailPanel.RESET) {
            if (SmoothUi.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { SmoothUi.reset(); HudSettings.save(); }
                else if (pressed>=SmoothUi.CHIP && pressed<SmoothUi.CHIP+SmoothUi.CHIPS.length) {
                    SmoothUi.toggle(pressed-SmoothUi.CHIP);
                    HudSettings.save();
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (timeWeather() && pressed>=TrailPanel.RESET) {
            if (TimeWeather.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) TimeWeather.reset();
                else if (pressed>=TimeWeather.TIME && pressed<TimeWeather.TIME+TimeWeather.TIME_MODES.length)
                    TimeWeather.timeMode=pressed-TimeWeather.TIME;
                else if (pressed>=TimeWeather.WEATHER && pressed<TimeWeather.WEATHER+TimeWeather.WEATHER_MODES.length)
                    TimeWeather.weatherMode=pressed-TimeWeather.WEATHER;
                HudSettings.save();
                worldRevision++;
            }
            finish();
            return false;
        }
        if (crosshair() && hit(mx,my)==pressed) {
            if (pressed==TrailPanel.RESET) { CrosshairHud.reset(); pad.close(); worldRevision++; HudSettings.save(); }
            else if (pressed>=CrosshairHud.STYLE && pressed<CrosshairHud.STYLE+CrosshairHud.STYLES.length) {
                CrosshairHud.style=pressed-CrosshairHud.STYLE; worldRevision++; HudSettings.save();
                if (CrosshairHud.drawn()) draw();
                else pad.close();
            } else if (pressed==CrosshairHud.CHIP && CrosshairHud.drawn()) {
                if (pad.isOpen()) pad.close();
                else draw();
            } else if (pressed>=CrosshairHud.CHIP && pressed<CrosshairHud.CHIP+CrosshairHud.CHIPS.length) {
                CrosshairHud.chips[pressed-CrosshairHud.CHIP]=!CrosshairHud.chips[pressed-CrosshairHud.CHIP]; worldRevision++; HudSettings.save();
            } else if (pressed==ACCENT && CrosshairHud.custom>=0) {
                CrosshairHud.custom=-1; worldRevision++; HudSettings.save();
            } else if (pressed==COLOR) { colorStop=0; pickColor=true; }
        }
        if (watermark() && pressed>=TrailPanel.RESET) {
            if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { WatermarkHud.reset(); HudSettings.save(); }
                else if (pressed>=WatermarkHud.CHIP && pressed<WatermarkHud.CHIP+WatermarkHud.CHIPS.length) {
                    WatermarkHud.toggleChip(pressed-WatermarkHud.CHIP);
                    HudSettings.save();
                }
                worldRevision++;
            }
            finish();
            return false;
        }
        if (media() && pressed==MediaHud.DELAY) {
            drag(mx,my);
            HudSettings.save();
            finish();
            return false;
        }
        if (media() && pressed>=TrailPanel.RESET) {
            if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) MediaHud.reset();
                else if (pressed==MediaHud.EARLIER || pressed==MediaHud.LATER)
                    MediaHud.setDelay(MediaHud.delay+(pressed==MediaHud.LATER?1:-1));
                else if (pressed>=MediaHud.CHIP && pressed<MediaHud.CHIP+MediaHud.CHIPS.length) MediaHud.toggle(pressed-MediaHud.CHIP);
                HudSettings.save();
                worldRevision++;
            }
            finish();
            return false;
        }
        if (hands() && pressed>=TrailPanel.RESET) {
            if (pressed==KnifeGallery.ROTATE || HandsPanel.isTrack(pressed)) drag(mx,my);
            else if (hit(mx,my)==pressed) {
                if (pressed==TrailPanel.RESET) { HandsPanel.reset(); HudSettings.save(); }
                else if (pressed>=HandsPanel.TAB && pressed<HandsPanel.TAB+HandsPanel.TABS.length) handsTab=pressed-HandsPanel.TAB;
                else if (pressed>=HandsPanel.HAND && pressed<HandsPanel.HAND+HandsPanel.HANDS.length) HandsPanel.handTab=pressed-HandsPanel.HAND;
                else if (pressed>=HandsPanel.AFFECT && pressed<HandsPanel.AFFECT+HandsPanel.AFFECTS.length) { HandsPanel.affect=pressed-HandsPanel.AFFECT; HudSettings.save(); }
                else if (pressed>=HandsPanel.SWING_STYLE && pressed<HandsPanel.SWING_STYLE+HandsPanel.SWING_STYLES.length) { HandsPanel.swingStyle=pressed-HandsPanel.SWING_STYLE; HudSettings.save(); }
                else if (pressed>=KnifeGallery.ROTATE && pressed<HandsPanel.TAB) KnifeGallery.select(pressed);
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
            } else if (auras() && pressed>=TrailPanel.MODE && pressed<TrailPanel.MODE+AuraPanel.PAGES.length) {
                auraPage=pressed-TrailPanel.MODE;
            } else if (constellations()?Constellations.select(pressed):shatter()?Shatter.select(pressed):pearl()?PearlHelper.select(pressed):studio()?StudioPanel.select(pressed):wings()?Wings.select(pressed):capes()?Capes.select(pressed):jumpPulse()?JumpPulse.select(pressed):auras()?AuraPanel.select(pressed):TrailPanel.select(pressed)) {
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
        if (constellations()?Constellations.adjust(id,direction):shatter()?Shatter.adjust(id,direction):pearl()?PearlHelper.adjust(id,direction):studio()?StudioPanel.adjust(id,direction):wings()?Wings.adjust(id,direction):capes()?Capes.adjust(id,direction):jumpPulse()?JumpPulse.adjust(id,direction):auras()?AuraPanel.adjust(id,direction):TrailPanel.adjust(id,direction)) {
            worldRevision++;
            HudSettings.save();
        }
    }
    private void adjustPanel(int id,int direction) {
        if (!panel().adjust(id,direction)) return;
        panel().changed();
        worldRevision++;
        HudSettings.save();
    }
    private void adjustFakePlayer(int direction) { if (FakePlayer.adjust(direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustFullbright(int direction) { if (Fullbright.adjust(direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustMotionBlur(int id,int direction) { if (MotionBlur.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustZoomWidget(int id,int direction) { if (Zoom.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustTargetEsp(int id,int direction) { if (TargetEsp.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustSpawnerZone(int id,int direction) { if (SpawnerZone.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustBeaconRange(int direction) { if (BeaconRange.adjust(direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustMaceHelper(int direction) { if (MaceHelper.adjust(direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustUiSounds(int direction) {
        if (UiSounds.adjust(direction)) { worldRevision++; HudSettings.save(); UiSounds.play(UiSounds.Kind.CLICK); }
    }
    private void adjustWidgets(int direction) { if (WidgetsPanel.set(HudSettings.outline()+direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustNameTag(int id,int direction) { if (NameTagHud.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustNotifications(int id,int direction) { if (NotificationsHud.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustSmoothUi(int id,int direction) { if (SmoothUi.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustCrosshair(int id,int direction) { if (CrosshairHud.adjust(id,direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustTimeWeather(int direction) { if (TimeWeather.adjust(direction)) { worldRevision++; HudSettings.save(); } }
    private void adjustHands(int id,int direction) { if (HandsPanel.adjust(handsTab,id,direction)) { worldRevision++; HudSettings.save(); } }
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
        if (media() && hover>=MediaHud.DELAY && hover<=MediaHud.LATER) {
            if (MediaHud.setDelay(MediaHud.delay+direction)) { worldRevision++; HudSettings.save(); }
            return true;
        }
        if (panel()!=null) { adjustPanel(hover,direction); return true; }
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
        if (fakePlayer()) { if (hover==FakePlayer.TRACK || hover==FakePlayer.LESS || hover==FakePlayer.MORE) adjustFakePlayer(direction); return true; }
        if (fullbright()) { if (hover==Fullbright.TRACK || hover==Fullbright.LESS || hover==Fullbright.MORE) adjustFullbright(direction); return true; }
        if (motionBlur()) { if (MotionBlur.isTrack(hover) || hover>=MotionBlur.LESS) adjustMotionBlur(hover,direction); return true; }
        if (zoomWidget()) { if (Zoom.isTrack(hover) || (hover>=Zoom.LESS && hover<Zoom.KEY)) adjustZoomWidget(hover,direction); return true; }
        if (targetEsp()) { if (TargetEsp.isTrack(hover) || hover>=TargetEsp.LESS) adjustTargetEsp(hover,direction); return true; }
        if (spawnerZone()) { if (SpawnerZone.isTrack(hover) || hover>=SpawnerZone.LESS) adjustSpawnerZone(hover,direction); return true; }
        if (beaconRange()) { if (hover==BeaconRange.TRACK || hover==BeaconRange.LESS || hover==BeaconRange.MORE) adjustBeaconRange(direction); return true; }
        if (maceHelper()) { if (hover==MaceHelper.TRACK || hover==MaceHelper.LESS || hover==MaceHelper.MORE) adjustMaceHelper(direction); return true; }
        if (uiSounds()) { if (hover==UiSounds.TRACK || hover==UiSounds.LESS || hover==UiSounds.MORE) adjustUiSounds(direction); return true; }
        if (widgets()) { if (hover>=WidgetsPanel.TRACK && hover<WidgetsPanel.JOIN) adjustWidgets(direction); return true; }
        if (nametag()) { if (hover>=NameTagHud.TRACK) adjustNameTag(hover,direction); return true; }
        if (notifications()) { if (hover>=NotificationsHud.TRACK) adjustNotifications(hover,direction); return true; }
        if (smoothUi()) { if (hover>=SmoothUi.TRACK) adjustSmoothUi(hover,direction); return true; }
        if (crosshair()) { if (hover>=CrosshairHud.TRACK) adjustCrosshair(hover,direction); return true; }
        if (timeWeather()) { if (hover>=TimeWeather.TRACK) adjustTimeWeather(direction); return true; }
        if (hands()) { if (handsTab>0 && hover>=HandsPanel.TRACK) adjustHands(hover,direction); return handsTab>0; }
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
            if (handsTab==0) {
                KnifeGallery.select(KnifeGallery.MODEL+Math.floorMod(Hands.style+direction,Hands.NAMES.length));
                worldRevision++;
            } else {
                fineStep(direction);
            }
            return;
        }
        if (!open || fineStep(direction) || playerEffect() || outline() || arrows()) return;
        int previous=scale();
        scale(previous+direction*HudSettings.STEP);
        if (previous!=scale()) HudSettings.save();
    }
}
