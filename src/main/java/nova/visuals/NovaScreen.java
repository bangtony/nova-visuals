package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;


public final class NovaScreen extends Screen {
    private MenuTextures textures;
    private SettledPage settled;
    private CloseFade closing;
    // The World switches share their animation state across menu sessions.
    private static final Toggle[] toggles = Menu.toggles();
    private final Toggle[] combatToggles=Menu.toggles(Menu.COMBAT,new Toggle(HudSettings.enabled()),new Toggle(PearlHelper.enabled),new Toggle(TargetEsp.enabled),new Toggle(FakePlayer.enabled),new Toggle(MaceHelper.enabled));
    private final Toggle[] playerToggles=Menu.toggles(Menu.PLAYERS,new Toggle(NameTagHud.enabled));
    private final Toggle[] helperToggles=Menu.toggles(Menu.HELPER),auctionToggles=Menu.toggles(Menu.AUCTION),pointToggles=Menu.toggles(Menu.POINTS);
    private final Toggle[] firstToggles=Menu.toggles(Menu.FIRST_PERSON,new Toggle(BlockOutline.enabled),new Toggle(ArrowPanel.enabled),new Toggle(CrosshairHud.enabled),new Toggle(Zoom.enabled),new Toggle(Freelook.enabled));
    private final Toggle[] hudToggles=Menu.toggles(Menu.HUD,new Toggle(HudSettings.inventory()),new Toggle(HudSettings.armor()),new Toggle(PotionHud.enabled),new Toggle(Minimap.enabled),new Toggle(WatermarkHud.enabled),new Toggle(SmoothUi.enabled),new Toggle(NotificationsHud.enabled),new Toggle(MediaHud.enabled),new Toggle(EnchantHelper.enabled));
    private final TrackerDialog tracker=new TrackerDialog();
    /** In the order of Studio.NAMES. */
    private final Toggle[] studioToggles={new Toggle(Trails.enabled),new Toggle(Auras.enabled),new Toggle(JumpPulse.enabled),new Toggle(Wings.enabled),new Toggle(Hands.enabled),new Toggle(Capes.enabled)};
    private Studio studio;
    /** The other pages of the Studio, the page that is still or already on the screen, and how much of it is there. */
    private KillStudio kills;
    private EmoteStudio emotes;
    private TotemStudio totems;
    private final Toggle[] totemToggles={new Toggle(Totems.enabled),new Toggle(Totems.glint),new Toggle(Totems.particles),new Toggle(Totems.special)};
    private StudioHub hub;
    /** The page of the Studio one comes from. Its last picture stays until the next one covers it. */
    private int behind=-1;
    private int studioPage=KillStudio.page,overPages=-1;
    private double turned=1;
    private long lastTurn;
    /** In the order of KillStudio.NAMES, and the one of the emotes. */
    private final Toggle[] killToggles=java.util.stream.IntStream.range(0,KillStudio.CARDS).mapToObj(i->new Toggle(KillStudio.enabled(i))).toArray(Toggle[]::new),
            emoteToggles={new Toggle(Panels.EMOTES.enabled),new Toggle(Panels.GRAFFITI.enabled)};
    private HomePage home;
    /** The settings that open in the studio as soon as the previous ones have closed. */
    private TrackerDialog.Widget following;
    /** What grows into the Studio: its frame, and where it is in the picture of the search results. The card of Home is not there. */
    private record Entrance(double left,double top,int width,double height,double radius,int source) {
        boolean home() { return source<0; }
    }
    private Entrance entrance;
    private static final double GROWTH=350,CONTROLS_AT=240;

    private long lastFrame;
    private int pressed = -1;
    private final FeatureHint hint=new FeatureHint();
    private final Screen parent;
    private int page = HudSettings.menu.page();
    private final Navigation navigation=new Navigation(page);
    private final PageMotion motion=new PageMotion();
    private double x, y, w, h, fit;
    private double trackerTop=Double.NaN;

    private long openedAt;
    private int direction = 1;
    private boolean opening = true;
    private boolean restored;
    private final Path preferences;
    private Appearance style;
    private ThemeTransition transition;
    /** What is open over the page, as it was in the old theme. */
    private ThemeShot shot;
    private final ThemeShot.Circle circle=new ThemeShot.Circle();
    private final Matrix3x2f menuPose=new Matrix3x2f();
    /** The pictures over the Studio are wanted in both themes. */
    private boolean twoThemes;
    private final ColorPicker picker=new ColorPicker();
    private final ShortcutDialog keyboard=new ShortcutDialog();
    private final MenuSearch search=new MenuSearch();
    private FriendsPage friendsPage;
    private ShaderPage shaderPage;
    private HomePage.Place friendsInput;
    private boolean panelInput;
    private final IconStage icons=new IconStage();
    private final org.joml.Vector2f cursor=new org.joml.Vector2f();
    private final Matrix3x2f back=new Matrix3x2f();
    private float mouseX,mouseY;
    private MenuSearch.Hit highlighted;
    private long highlightStart;
    private boolean openingSlash;
    private final MenuScale scale;
    final MenuWalk walk=new MenuWalk(minecraft);
    private boolean draggingGlass,editingOpacity;

    private void dragGlass(double px) {
        if (editingOpacity) HudSettings.menuOpacity(Menu.percentAt(px,3));
        else HudSettings.blur(Menu.percentAt(px,2));
    }
    private final FrameStats stats=new FrameStats();

    public void gpuSample(long nanos) { stats.gpuSample(nanos); }

    public NovaScreen(Screen parent) {
        super(Component.literal("Nova Visuals"));
        this.parent = parent;
        preferences = minecraft.gameDirectory.toPath().resolve("config/nova-visuals.properties");
        style = Appearance.load(preferences);
        scale = new MenuScale(style.size());
    }

    /** Shows a page of the menu, also when the menu is not open yet. */
    static void open(int page,net.minecraft.client.Minecraft game) {
        if (!(game.gui.screen() instanceof NovaScreen menu) || menu.closing!=null) game.gui.setScreen(new NovaScreen(game.gui.screen() instanceof NovaScreen?null:game.gui.screen()));
        if (game.gui.screen() instanceof NovaScreen menu) menu.go(page);
    }
    /** Opens the menu with these settings in front of their page. */
    static void open(TrackerDialog.Widget widget,net.minecraft.client.Minecraft game) {
        open(Panels.page(widget),game);
        if (game.gui.screen() instanceof NovaScreen menu) {
            if (widget==TrackerDialog.Widget.GRAFFITI) {
                menu.showStudioPage(KillStudio.Pages.EMOTES);
                menu.openInStudio(widget);
            } else menu.tracker.show(widget);
        }
    }
    void configs(String friend) {
        finishPicker();
        picker.progress=0;
        following=null;
        if (tracker.isOpen()) tracker.hide();
        Panels.CONFIGS.open(friend);
        tracker.show(TrackerDialog.Widget.CONFIGS);
        tracker.center(Menu.WIDTH*.5,Menu.HEIGHT*.5);
    }
    boolean configsOpen() { return tracker.isOpen() && tracker.widget()==TrackerDialog.Widget.CONFIGS; }
    void closeConfigs() { if (configsOpen()) tracker.hide(); }

    // Home holds references to these switches. Keep them and their animation clocks.
    private static void syncToggles(Toggle[] switches,boolean... values) {
        for (int i=0;i<values.length;i++) if (switches[i].isOn()!=values[i]) switches[i].flip();
    }
    void configApplied() {
        if (!style.equals(HudSettings.style())) {
            style=HudSettings.style();
            style.save(preferences);
        }
        syncToggles(totemToggles,Totems.enabled,Totems.glint,Totems.particles,Totems.special);
        syncToggles(toggles,HudSettings.active(WorldEffect.PARTICLES),HudSettings.active(WorldEffect.SKY),
                HudSettings.fog(),TimeWeather.enabled,Fullbright.enabled,MotionBlur.enabled,SpawnerZone.enabled,BeaconRange.enabled);
        syncToggles(hudToggles,HudSettings.inventory(),HudSettings.armor(),PotionHud.enabled,Minimap.enabled,
                WatermarkHud.enabled,SmoothUi.enabled,NotificationsHud.enabled,MediaHud.enabled,EnchantHelper.enabled);
        syncToggles(combatToggles,HudSettings.enabled(),PearlHelper.enabled,TargetEsp.enabled);
        syncToggles(firstToggles,BlockOutline.enabled,ArrowPanel.enabled,CrosshairHud.enabled,Zoom.enabled,Freelook.enabled);
        syncToggles(playerToggles,NameTagHud.enabled);
        syncToggles(studioToggles,Trails.enabled,Auras.enabled,JumpPulse.enabled,Wings.enabled,Hands.enabled,Capes.enabled);
        for (int i=0;i<killToggles.length;i++) if (killToggles[i].isOn()!=KillStudio.enabled(i)) killToggles[i].flip();
        for (int id:new int[]{Menu.VISUALS,Menu.HUD,Menu.COMBAT,Menu.FIRST_PERSON}) {
            var array=switches(id);
            var panels=Panels.on(id);
            for (int i=0;i<panels.length;i++) {
                var toggle=array[array.length-panels.length+i];
                if (toggle.isOn()!=panels[i].enabled) toggle.flip();
            }
        }
        textures.invalidateSwitches();
    }

    private void go(int next) {
        if (keyboard.visible()) keyboard.hide();
        tracker.dismiss();
        select(next);
    }

    /** A picture that somebody drops on the menu becomes the cape. */
    @Override public void onFilesDrop(java.util.List<Path> files) {
        if (closing==null && !files.isEmpty() && tracker.visible() && tracker.capes()) CapeArt.choose(files.getFirst());
        else if (closing==null && page==Menu.SHADERS && !tracker.visible() && !keyboard.visible()) ShaderLab.drop(files);
        else if (closing==null && page==Menu.TOTEMS && !files.isEmpty() && !tracker.visible() && !keyboard.visible()) Totems.use(files.getFirst());
        else super.onFilesDrop(files);
    }
    @Override protected void init() {
        finishResize();
        tracker.inWorld=minecraft.level!=null;
        fit = Math.min((double)width/Menu.WIDTH,(double)height/Menu.HEIGHT);
        layoutMenu();
        if (!restored) {
            HudSettings.menu.restore(tracker,picker,keyboard,style);
            if (page==Menu.STUDIO) {
                tracker.fit();
                if (picker.open) picker.over(tracker);
            }
            restored=true;
            UiSounds.play(UiSounds.Kind.OPEN);
        }
        // Keep a single set of textures for the entire 70–100% range.
        var size=MenuTextures.Size.forWindow(width,height,minecraft.getWindow().getGuiScale());
        if (textures!=null && textures.matches(size)) return;
        releaseTexture();
        textures=new MenuTextures(minecraft.getTextureManager(),size);
        HomeSmoke.warmUp();
    }

    private void layoutMenu() {
        double factor=fit*scale.value()/100;
        w=Menu.WIDTH*factor;
        h=Menu.HEIGHT*factor;
        // Whole pixels, or the edges of the window and the text would blur.
        double pixel=minecraft.getWindow().getGuiScale();
        w=Math.max(1,Math.round(w*pixel))/pixel;
        h=Math.max(1,Math.round(h*pixel))/pixel;
        x=Math.round((width-w)*.5*pixel)/pixel;
        y=Math.round((height-h)*.5*pixel)/pixel;
        var bounds=DialogBounds.forMenu(x,y,factor);
        tracker.bounds(bounds);
        picker.bounds(bounds);
        keyboard.bounds(bounds);
        if (search.focused) updateSearchArea();
        else if (friendsInput!=null) updateFriendsArea();
    }

    private int link(double mx, double my) {
        double px=(mx-x)*Menu.WIDTH/w,py=(my-y)*Menu.HEIGHT/h;
        return navigation.overBar(px,py) || navigation.grabbed()?-1:navigation.linkAt(px,py);
    }
    /** The lower right corner for the cards above the menu, in units of the GUI. In a lobby they stand above its card. */
    double cardsRight() { return x+w-24*w/Menu.WIDTH; }
    double cardsBottom() { return y+(page==Menu.FRIENDS && friendsPage!=null && friendsPage.deck()?Studio.Y+997-20:Menu.HEIGHT-24)*h/Menu.HEIGHT; }

    private void refreshSwitches(Toggle[] switches,int hovered,long now) {
        double dt = lastFrame==0 ? 1.0/60 : (now-lastFrame)*1e-9;
        lastFrame = now;
        for (int i=0;i<switches.length;i++)
            if (switches[i].advance(dt,i==hovered)) textures.invalidateSwitches();
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics,int mx,int my,float delta) {
        if (tracker.previewing()) return;
        if (closing==null || parent instanceof net.minecraft.client.gui.screens.PauseScreen)
            super.extractBackground(graphics,mx,my,delta);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics,int mx,int my,float delta) {
        if (closing!=null) {
            if (parent!=null) parent.extractRenderState(graphics,mx,my,delta);
            graphics.nextStratum();
            closing.draw(minecraft,graphics);
            return;
        }
        super.extractRenderState(graphics,mx,my,delta);
        // The previews and the notifications above the menu use its current colors.
        if (!style.equals(HudSettings.style())) HudSettings.style(style);
        if (!tracker.visible() && page!=Menu.STUDIO) releasePreviews();
        syncPanelInput();
        long frame=System.nanoTime();
        stats.frame(frame,minecraft.getFps());
        stats.show(page!=Menu.HOME,frame);
        textures.beginFrame(openedAt==0);
        double previousSize=scale.value();
        scale.advance(frame);
        if (previousSize!=scale.value()) layoutMenu();
        if (keyboard.visible()) keyboard.advance(frame,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
        if (tracker.visible()) {
            tracker.advance(frame,picker.open?Double.NEGATIVE_INFINITY:(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
            if (!tracker.visible()) highlighted=null;
        }
        search.advance(frame,(int)((mx-x)*Menu.WIDTH/w),(int)((my-y)*Menu.HEIGHT/h));
        // The settings of the studio stand beside the scene, the rest of the page can still be used.
        boolean covered=tracker.visible() && overPanel((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
        int hover=keyboard.visible() || covered || picker.open?-1:link(mx,my);
        if (search.coversLinks() && hover!=Menu.SETTINGS && hover!=Menu.STUDIO) hover=-1;
        if (Menu.activeLink(hover,page) || transition!=null) hover=-1;
        int control=controlAt((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
        if (covered || keyboard.visible() || (picker.open && control==Menu.SHORTCUT)) control=-1;
        boolean prepareTheme=control==Menu.THEME_BUTTON && !scale.dragging();
        if (scale.dragging()) control=Menu.SIZE_CONTROL;
        if (draggingGlass) control=editingOpacity?Menu.OPACITY:Menu.BLUR;
        if (picker.open) control=Menu.PALETTE_OPEN;
        if (transition!=null || control<Menu.SIZE_CONTROL) control=-1;
        // The Equip button switches the knife on as well.
        if (page==Menu.STUDIO && studioToggles[Studio.HANDS].isOn()!=Hands.enabled) studioToggles[Studio.HANDS].flip();
        if (page==Menu.HUB || hub!=null) advanceHub(frame,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,covered || picker.open || keyboard.visible());
        if (page==Menu.STUDIO) advanceStudio(frame,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,covered || picker.open || keyboard.visible());
        if (page==Menu.TOTEMS) advanceTotems(frame,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,covered || picker.open || keyboard.visible());
        Toggle[] switches=Menu.widgetPage(page)?switches(page):toggles;
        double percent=page==Menu.COMBAT?HudSettings.scale():scale.preview();
        if (Menu.widgetPage(page)) refreshSwitches(switches,Menu.switchIndex(control),frame);

        if (page==Menu.SETTINGS) advanceLanguage(control,switches,percent);
        var selected=storm!=null?storm.shown():textures.palette(style.light());
        if (keyboard.visible()) {
            boolean hot=keyboard.open || motion.overShortcut(selected.shortcutBounds,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
            if (textures.keyboard(keyboard,style,hot) && textures.keyboardCurrent()) keyboard.waiting=false;
        }
        boolean board=keyboard.visible() && !keyboard.waiting;
        long now=System.nanoTime();
        navigation.scroll(now,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
        navigation.updateHover(hover,now);
        navigation.advance(now);
        selected.update(page,control,style,switches,percent,board);
        selected.updateSidebar(navigation);
        // Prepare the alternate palette on hover, then reuse it throughout the reveal.
        twoThemes=prepareTheme || transition!=null;
        MenuTextures.Palette other=null;
        if (twoThemes) {
            other=textures.palette(!style.light());
            other.update(page,-1,style.withLight(!style.light()),switches,percent,false);
            other.updateSidebar(navigation);
        }
        // Artwork arrives from the background threads. Animations start once it is there.
        boolean ready=selected.ready(page);
        // Another page was chosen while the theme changes. It has to be there in both of them.
        if (transition!=null) ready&=other.ready(page);
        if (transition!=null && ready) {
            if (transition.waits(now) && !(overlaysIn(style) && (page!=Menu.STUDIO || textures.studioIn(studioPage,transition.born()))
                    && (page!=Menu.TOTEMS || totems==null || textures.totemsIn(totems,transition.born()))
                    && (page!=Menu.HUB || textures.hubIn(transition.born())))) transition.hold(now);
            else if (!transition.advance(style.light(),now) && (transition.begun() || overlaysIn(style))) transition=null;
        }
        if (transition==null && shot!=null) {
            shot.close();
            shot=null;
        }
        textures.updateIcon(transition!=null ? transition.icon() : style.light()?1:0);
        if (openedAt==0 && ready) openedAt=now;
        for (int i=0;i<4 && openedAt!=0 && transition==null && !ready;i++) {
            // The window was resized under an open menu. Do not show a frame without it.
            selected.finish();
            selected.update(page,control,style,switches,percent,board);
            selected.updateSidebar(navigation);
            textures.updateIcon(style.light()?1:0);
            ready=selected.ready(page);
        }
        if (ready && transition==null && !picker.open) selected.prefetch();
        if (tracker.visible()) {
            var look=overlayStyle();
            boolean painted=textures.tracker(tracker,look);
            // Another panel was opened while the previous one was still closing.
            for (int i=0;i<4 && tracker.amount()>0 && !(painted && textures.trackerCurrent()) && (!painted || tracker.waiting);i++) {
                textures.finishTracker();
                painted=textures.tracker(tracker,look);
            }
            if (painted && textures.trackerCurrent()) tracker.waiting=false;
        }
        icons.frame(now,style);
        mouseX=mx;
        mouseY=my;
        boolean free=!covered && !keyboard.visible() && !picker.open && transition==null;
        motion.aim(free && !scale.moving() && !scale.dragging() && Menu.overBack(page,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h),now);
        var pose=graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate((float)x,(float)y).scale((float)w/Menu.WIDTH,(float)h/Menu.HEIGHT);
            menuPose.set(pose);
            double pageMs=openedAt==0?0:(now-openedAt)*1e-6;
            if (page==Menu.HOME) advanceHome(now,free,pageMs);
            if (page==Menu.FRIENDS) advanceFriends(now,free,pageMs);
            if (page==Menu.SHADERS) advanceShaders(now,free,pageMs);
            if (transition==null) {
                if (!tracker.previewing()) {
                    aim(pose,free);
                    drawPage(graphics,selected,pageMs);
                    if (page==Menu.SETTINGS) drawLanguage(graphics,style,pageMs,0);
                    if (page==Menu.HOME) drawHome(graphics,selected,style,pageMs,0,1);
                    if (page==Menu.FRIENDS) drawFriends(graphics,style,free,0);
                    else drawFriendsDot(graphics,pageMs);
                    if (page==Menu.SHADERS) drawShaders(graphics,style,free,0);
                    if (Navigation.range()>0) drawNavigation(graphics,pageMs);
                    if (highlighted!=null && !tracker.visible()) drawResultHighlight(graphics,now);
                    if (search.visible()) drawSearch(graphics,now);
                    if (scale.opacity()>0) {
                        dimWindow(graphics,selected,108*scale.opacity());
                        graphics.nextStratum();
                        drawScaleFrame(graphics);
                    }
                    drawHint(graphics,now);
                }
                if (page==Menu.STUDIO) drawStudio(graphics,pageMs);
                if (page==Menu.TOTEMS) drawTotems(graphics,pageMs);
                if (page==Menu.HUB) drawHub(graphics,pageMs);
                if (tracker.visible()) drawTracker(graphics,selected,now);
                if ((page==Menu.SETTINGS || tracker.visible() && !picker.accent()) && (picker.open || picker.progress>0)) {
                    graphics.nextStratum();
                    picker.advance(now,picker.hit((mx-x)*(double)Menu.WIDTH/w,(my-y)*(double)Menu.HEIGHT/h));
                    if (textures.picker(picker,style)) picker.waiting=false;
                    int alpha=(int)Math.round(picker.opacity()*255);
                    if (alpha>0) {
                        pose.pushMatrix();
                        pose.translate((float)picker.left(),(float)picker.top()).scale((float)picker.scale(),(float)picker.scale());
                        WindowFrame.draw(textures.picker(),pose,2,ColorPicker.W,ColorPicker.H,ColorPicker.W,ColorPicker.H,32,alpha);
                        aim(pose,picker.open);
                        drawIcons(pose,icons.picker,textures.pickerIcons(),ColorPicker.W,ColorPicker.H,alpha);
                        pose.popMatrix();
                    }
                }
                // The closed board stands in for its button until the card is painted with it again.
                if (board || !keyboard.visible() && page==Menu.SETTINGS && selected.detached()) drawKeyboard(graphics,selected);
            } else {
                hint.clear();
                aim(pose,false);
                drawPage(graphics,textures.palette(transition.startedLight),pageMs);
                if (page==Menu.SETTINGS) drawLanguage(graphics,style.withLight(transition.startedLight),pageMs,0);
                if (page==Menu.HOME) drawHome(graphics,textures.palette(transition.startedLight),style.withLight(transition.startedLight),pageMs,0,1);
                if (page==Menu.FRIENDS) drawFriends(graphics,style.withLight(transition.startedLight),false,0);
                if (page==Menu.SHADERS) drawShaders(graphics,style.withLight(transition.startedLight),false,0);
                var target=textures.palette(!transition.startedLight);
                var bounds=new ScreenRectangle((int)x,(int)y,(int)Math.ceil(x+w)-(int)x,(int)Math.ceil(y+h)-(int)y);
                var transform=new Matrix3x2f(pose);
                double radius=transition.radius();
                icons.circle(radius);
                motion.paint((surface,srcY,height,left,top,zoom,opacity) -> {
                    icons.add(surface,target,srcY,height,left,top,zoom,opacity);
                    var setup=target.get(surface).setup();
                    if (surface==PageMotion.Surface.SHELL) setup=TrackerGlass.menuSetup(setup);
                    var slice=new RevealSlice(setup,bounds,transform,surface,
                            srcY,height,(float)left,(float)top,(float)zoom,radius,((int)Math.round(255*opacity)<<24)|0xffffff);
                    minecraft.gameRenderer.gameRenderState().guiRenderState.addGuiElement(slice);
                    if (surface==PageMotion.Surface.SHELL) TitleMark.draw(transform,textures.title(),
                            style.withLight(!transition.startedLight),opacity,Menu.THEME_X-radius);
                },page,pageMs,direction,opening,navigation,stats);
                icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
                if (page==Menu.SETTINGS) drawLanguage(graphics,style.withLight(!transition.startedLight),pageMs,Math.max(1e-3,radius));
                if (page==Menu.HOME) drawHome(graphics,target,style.withLight(!transition.startedLight),pageMs,Math.max(1e-3,radius),1);
                if (page==Menu.FRIENDS) drawFriends(graphics,style.withLight(!transition.startedLight),false,Math.max(1e-3,radius));
                if (page==Menu.SHADERS) drawShaders(graphics,style.withLight(!transition.startedLight),false,Math.max(1e-3,radius));
                drawIcon(graphics,0xffffffff);
                if (page!=Menu.FRIENDS) drawFriendsDot(graphics,pageMs);
                var chosen=style;
                style=overlayStyle();
                try {
                    if (Navigation.range()>0) drawNavigation(graphics,pageMs);
                    if (highlighted!=null && !tracker.visible()) drawResultHighlight(graphics,now);
                    if (search.visible()) drawSearch(graphics,now);
                    if (shot!=null) {
                        graphics.nextStratum();
                        shot.side(minecraft,pose,10,132,Menu.SIDE-2,Math.max(Menu.STUDIO_Y-2,Navigation.listBottom()),circle.on(menuPose,pose,radius));
                    }
                } finally { style=chosen; }
                if (page==Menu.STUDIO) drawStudio(graphics,pageMs);
                if (page==Menu.TOTEMS) drawTotems(graphics,pageMs);
                if (page==Menu.HUB) drawHub(graphics,pageMs);
                style=overlayStyle();
                try {
                    if (tracker.visible()) drawTracker(graphics,textures.palette(style.light()),now);
                } finally { style=chosen; }
            }
        } finally {
            pose.popMatrix();
        }
    }

    /** The theme of what is alive over the page, see ThemeShot. */
    private Appearance overlayStyle() { return transition==null || !transition.begun()?style:style.withLight(!transition.startedLight); }
    private boolean overlaysIn(Appearance look) {
        return (!tracker.visible() || textures.trackerIn(look)) && (!search.visible() || textures.searchIn(look,search.listAmount()>0));
    }
    /** Something in the old theme and, while the theme changes, in the new one. */
    private record Both<T>(T now,T next) {}
    private <T> Both<T> both(java.util.function.Function<Appearance,T> paint) {
        if (!twoThemes) return new Both<>(paint.apply(style),null);
        boolean first=transition==null?style.light():transition.startedLight;
        T now=paint.apply(style.withLight(first)),next=paint.apply(style.withLight(!first));
        return transition==null?new Both<>(now,null):now==null?new Both<>(next,null):new Both<>(now,next);
    }
    /** A painting over the page. While the theme changes, the old one is outside of the circle and the new one inside. */
    private void drawBoth(GuiGraphicsExtractor g,MenuTextures.Canvas now,MenuTextures.Canvas next,int left,int top,int wide,int high,int alpha) {
        if (next==null) {
            g.blit(RenderPipelines.GUI_TEXTURED,now.slot.id,left,top,0f,0f,wide,high,wide,high,wide,high,alpha<<24|0xffffff);
            return;
        }
        var pose=g.pose();
        circle.on(menuPose,pose,transition.radius());
        Reveal.draw(now.slot.setup(),pose,left,top,wide,high,0,0,1,1,circle.x,circle.y,circle.radius,true,alpha<<24|0xffffff);
        Reveal.draw(next.slot.setup(),pose,left,top,wide,high,0,0,1,1,circle.x,circle.y,circle.radius,false,alpha<<24|0xffffff);
    }
    private void drawBothIcons(Matrix3x2f pose,IconStage.Clock clock,MenuTextures.Canvas now,MenuTextures.Canvas next,int wide,int high,int alpha) {
        if (next!=null) {
            circle.on(menuPose,pose,transition.radius());
            icons.outside(circle.radius,circle.x,circle.y);
        }
        drawIcons(pose,clock,now.icons,wide,high,alpha);
        if (next==null) return;
        icons.circle(circle.radius,circle.x,circle.y);
        drawIcons(pose,clock,next.icons,wide,high,alpha);
    }

    /** The next icons are drawn with this pose. Only what is open answers to the cursor. */
    private void aim(Matrix3x2f pose,boolean open) {
        if (!open) {
            icons.still();
            return;
        }
        pose.invert(back).transformPosition(cursor.set(mouseX,mouseY));
        icons.cursor(cursor.x,cursor.y);
    }
    /** All icons of a window, above its picture. */
    private void drawIcons(Matrix3x2f pose,IconStage.Clock clock,IconLayer.Icon[] all,int width,int height,int alpha) {
        icons.add(clock,all,0,0,width,height,0,0,1,alpha/255.);
        icons.submit(pose,width,height);
    }

    // ---- The language ----
    private LanguageCard languages;
    private LetterStorm storm;
    /** Chosen while the letters of another language are still in the air. */
    private int wantedLanguage=-1;

    private void advanceLanguage(int control,Toggle[] switches,double percent) {
        long now=System.nanoTime();
        if (languages==null) languages=new LanguageCard();
        if (storm!=null) {
            boolean resting=openedAt!=0 && (now-openedAt)*1e-6>=PageMotion.duration(page,opening) && !navigation.moving() && !scale.moving();
            var look=style;
            if (storm.advance(now,resting,navigation,control,(palette,hover)->{
                palette.update(Menu.SETTINGS,hover,look,switches,percent,false);
                palette.updateSidebar(navigation);
            })) dropStorm();
        }
        if (storm==null && wantedLanguage>=0) {
            if (wantedLanguage!=Lang.now()) startStorm(wantedLanguage);
            wantedLanguage=-1;
        }
        boolean free=!keyboard.visible() && !tracker.visible() && !picker.open && transition==null && !scale.dragging() && !draggingGlass;
        languages.advance(now,free?(mouseX-x)*Menu.WIDTH/w:HomePage.AWAY,free?(mouseY-y)*Menu.HEIGHT/h:HomePage.AWAY,
                storm==null?0:storm.pull(now),storm==null?0:storm.flash());
    }
    private void dropStorm() {
        if (storm!=null) storm.close();
        storm=null;
    }
    private void chooseLanguage(int language) {
        if (language==HudSettings.language()) return;
        HudSettings.language(language);
        HudSettings.save();
        UiSounds.play(UiSounds.Kind.TAB);
        highlighted=null;
        if (storm!=null) {
            wantedLanguage=language;
            storm.rush();
        } else startStorm(language);
    }
    private void startStorm(int language) {
        storm=new LetterStorm(language,page,textures,style.light(),LanguageCard.centerX(language),LanguageCard.centerY());
    }
    /** The old texts lie on the pictures of the page, but below its icons and everything that is alive. */
    private void fadeOldTexts(GuiGraphicsExtractor g) {
        if (storm==null) return;
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        storm.fade(g,navigation);
        pose.popMatrix();
    }
    private void drawLanguage(GuiGraphicsExtractor g,Appearance look,double ms,double circle) {
        if (languages==null) return;
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        languages.draw(pose,look,PageMotion.rowDrop(page,Menu.LANGUAGE_CELL,ms,opening),PageMotion.rowOpacity(page,Menu.LANGUAGE_CELL,ms,opening)*shell.opacity(),circle);
        if (storm!=null) storm.show(pose);
        pose.popMatrix();
    }

    private void drawHint(GuiGraphicsExtractor g,long now) {
        if (storm!=null || keyboard.visible() || picker.open || picker.progress>0 || draggingGlass || scale.moving() || scale.dragging()
                || tracker.visible() || search.focused || !PageMotion.list(page)) {
            hint.clear();
            return;
        }
        var window=minecraft.getWindow();
        double px=(minecraft.mouseHandler.getScaledXPos(window)-x)*Menu.WIDTH/w;
        double py=(minecraft.mouseHandler.getScaledYPos(window)-y)*Menu.HEIGHT/h;
        hint.advance(Menu.featureAt(page,px,py),px,py,now);
        int alpha=(int)Math.round(hint.opacity()*255);
        if (alpha==0) {
            var next=hint.next(now);
            if (next!=null) textures.hint(next,style);
            return;
        }
        var texture=textures.hint(hint.row(),style);
        if (texture==null) return;
        int width=FeatureHint.WIDTH,height=textures.hintHeight();
        g.nextStratum();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)hint.left(),(float)hint.top(height));
        WindowFrame.draw(texture,pose,2,width,height,width,FeatureHint.MAX_HEIGHT,22,alpha);
        aim(pose,true);
        drawIcons(pose,icons.hint,textures.hintIcons(),width,height,alpha);
        pose.popMatrix();
    }

    private void dimWindow(GuiGraphicsExtractor g,MenuTextures.Palette palette,double strength) {
        var shell=motion.shell();
        int alpha=(int)Math.round(strength*shell.opacity());
        if (alpha==0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        g.blit(RenderPipelines.GUI_TEXTURED,palette.background.slot.id,0,0,0f,0f,
                Menu.WIDTH,Menu.HEIGHT,Menu.WIDTH,Menu.HEIGHT,Menu.WIDTH,Menu.HEIGHT,alpha<<24);
        pose.popMatrix();
    }

    private void drawTracker(GuiGraphicsExtractor g,MenuTextures.Palette palette,long now) {
        double t=tracker.amount();
        if (t<=0) return;
        g.nextStratum();
        if (!tracker.previewing() && (page!=Menu.STUDIO || tracker.widget()==TrackerDialog.Widget.CONFIGS)) {
            dimWindow(g,palette,(style.light()?125:175)*t);
            g.nextStratum();
        }
        var pose=g.pose();
        pose.pushMatrix();
        int width=tracker.width(),height=textures.trackerHeight();
        // A new height takes effect together with its painting.
        if (height==tracker.height() || Double.isNaN(trackerTop)) trackerTop=tracker.top();
        pose.translate((float)tracker.left(),(float)trackerTop).scale((float)tracker.zoom());
        var scene=tracker.scene();
        // The window of the configs has a hole for its valley.
        boolean below=scene==MiniWorld.Scene.CONFIG;
        if (below) {
            g.fill(ConfigPreview.X+2,Menu.STAGE_Y+2,ConfigPreview.X+ConfigPreview.W-2,Menu.STAGE_Y+ConfigPreview.H-2,(int)Math.round(255*t)<<24|(style.light()?0x8d9bb1:0x1b1b1e));
            MiniWorld.preview(g,scene,t,style);
        }
        WindowFrame.draw(textures.tracker(),pose,0,width,height,tracker.textureWidth(),tracker.textureHeight(),30,(int)Math.round(255*t));
        aim(pose,!picker.open && tracker.isOpen());
        drawIcons(pose,icons.window,textures.trackerIcons(),width,height,(int)Math.round(255*t));
        if (tracker.columnX()>0) Minimap.preview(g,(float)t);
        if (tracker.potions()) tracker.preview.draw(g,style,(int)Math.round(255*t));
        if (tracker.arrows()) PlayerArrows.previews(g,(int)Math.round(255*t),style.accent());
        if (tracker.hands()) KnifeGallery.submit(g,(int)Math.round(255*t),textures.trackerTab(),textures.trackerFold());
        if (tracker.watermark()) WatermarkHud.preview(g,t);
        if (tracker.media()) MediaHud.preview(g,t);
        if (tracker.notifications()) NotificationsHud.preview(g,t);
        if (tracker.smoothUi()) SmoothUi.preview(g,t);
        if (tracker.crosshair()) CrosshairHud.preview(g,t,tracker.zoom());
        if (tracker.widgets()) {
            pose.pushMatrix();
            pose.translate(WidgetsPanel.LEFT,WidgetsPanel.TOP).scale(WidgetsPanel.ZOOM,WidgetsPanel.ZOOM);
            drawWidgets(g,t,style.light());
            pose.popMatrix();
        } else merged=-1;
        if (tracker.timeWeather()) SkyTile.draw(g,tracker.hover,t,style);
        if (tracker.nametag()) {
            EffectPreviews.person(g,380,Menu.STAGE_Y+NameTagHud.STAGE_H,(int)Math.round(255*t));
            NameTagHud.preview(g,t);
        }
        if (tracker.fog()) FogStage.point(tracker,picker.open);
        if (tracker.swings()) {
            SwingArt.live(g,t,style,tracker.hover);
        }
        if (scene!=null && !below) MiniWorld.preview(g,scene,t,style);
        if (tracker.panel()!=null) tracker.panel().preview(g,t,style);
        if (tracker.maceHelper()) MaceHelper.preview(g,t,style);
        if (tracker.enchantHelper()) EnchantHelper.preview(g,tracker.hover,t);
        if (tracker.outline()) OutlinePanel.previews(g,(int)Math.round(255*t),BlockOutline.custom<0?style.accent():BlockOutline.custom);
        if (tracker.wings()) EffectPreviews.wings(g,tracker.hover-TrailPanel.STYLE,(int)Math.round(255*t),style.light());
        else if (tracker.capes()) EffectPreviews.capes(g,tracker.hover-TrailPanel.STYLE,(int)Math.round(255*t),style.light());
        else if ((tracker.playerEffect() && !tracker.studio()) || tracker.targetEsp()) EffectPreviews.submit(g,tracker,textures.trackerTab(),(int)Math.round(255*t),style.light());
        if (highlighted!=null && t==1) drawResultHighlight(g,now);
        if (shot!=null && transition!=null) {
            g.nextStratum();
            shot.window(minecraft,pose,tracker,width,height,circle.on(menuPose,pose,transition.radius()));
        }
        pose.popMatrix();
        if (tracker.pad.visible()) drawPad(g,t);
    }
    /** The window for drawing a crosshair, beside its settings. */
    private void drawPad(GuiGraphicsExtractor g,double opacity) {
        if (!textures.pad(tracker.pad,style)) return;
        tracker.waitingPad=false;
        opacity*=tracker.pad.amount();
        int alpha=(int)Math.round(255*opacity);
        if (alpha==0) return;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)tracker.padLeft(),(float)tracker.padTop()).scale((float)tracker.padZoom());
        g.nextStratum();
        WindowFrame.draw(textures.pad(),pose,0,CrosshairPad.W,CrosshairPad.H,CrosshairPad.W,CrosshairPad.H,30,alpha);
        aim(pose,!picker.open && tracker.pad.isOpen());
        drawIcons(pose,icons.pad,textures.padIcons(),CrosshairPad.W,CrosshairPad.H,alpha);
        tracker.pad.draw(g,opacity);
        if (shot!=null && transition!=null) {
            g.nextStratum();
            shot.pad(minecraft,pose,tracker,opacity,circle.on(menuPose,pose,transition.radius()));
        }
        pose.popMatrix();
    }

    // ---- Home ----
    private HomePage home() {
        if (home!=null) return home;
        var pages=new Toggle[HomePage.PAGES.length][];
        for (int i=0;i<pages.length;i++) pages[i]=switches(HomePage.PAGES[i]);
        // All pages of the Studio count.
        pages[pages.length-1]=java.util.stream.Stream.of(studioToggles,killToggles,emoteToggles).flatMap(java.util.Arrays::stream).toArray(Toggle[]::new);
        var tiles=new Toggle[HomePage.FAVORITES.length];
        for (int i=0;i<tiles.length;i++) tiles[i]=switches(HomePage.FAVORITES[i][0])[HomePage.FAVORITES[i][1]];
        return home=new HomePage(tiles,pages);
    }
    private Toggle[] switches(int page) {
        return switch(page) {
            case Menu.FIRST_PERSON -> firstToggles;
            case Menu.PLAYERS -> playerToggles;
            case Menu.HUD -> hudToggles;
            case Menu.HELPER -> helperToggles;
            case Menu.AUCTION -> auctionToggles;
            case Menu.POINTS -> pointToggles;
            case Menu.COMBAT -> combatToggles;
            case Menu.STUDIO -> studioToggles;
            default -> toggles;
        };
    }
    private void advanceHome(long now,boolean free,double ms) {
        double px=free?(mouseX-x)*Menu.WIDTH/w:HomePage.AWAY,py=free?(mouseY-y)*Menu.HEIGHT/h:HomePage.AWAY;
        home().advance(now,px,py,pressed,HomePage.World.now(minecraft),stats,PageMotion.clock(ms,opening));
    }
    /** The cards of one theme, all of them or only inside the circle around the button of the theme. */
    private void drawHome(GuiGraphicsExtractor g,MenuTextures.Palette palette,Appearance look,double ms,double circle,double opacity) {
        ms=PageMotion.clock(ms,opening);
        if (ms<=0 || opacity<=0 || home==null) return;
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        var words=palette.page(Menu.HOME);
        // On the way into the Studio the last picture of the player is enough.
        var pictures=page==Menu.HOME?HomeStage.submit(home.figure,words,style,pose.m00()*minecraft.getWindow().getGuiScale()):HomeStage.setup(words);
        minecraft.gameRenderer.gameRenderState().guiRenderState.addGuiElement(home.draw(pose,pictures,look,ms,circle,opacity));
        aim(pose,page==Menu.HOME && transition==null);
        if (circle>0) icons.circle(circle);
        home.icons(icons,look,ms,opacity);
        icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
        pose.popMatrix();
    }
    /** A finished click on Home. */
    private void homeAction(int action) {
        if (action>=HomePage.CARD) {
            if (action==HomePage.CARD+HomePage.PLAYER) {
                var card=HomePage.CARDS[HomePage.PLAYER];
                // The player on this card is the one of the cosmetics.
                KillStudio.page=studioPage=0;
                select(Menu.STUDIO);
                entrance=new Entrance(card.x(),card.y(),card.w(),card.h(),HomePage.RADIUS,-1);
            } else {
                select(Menu.VISUALS);
                highlighted=new MenuSearch.Hit(Menu.VISUALS,Menu.TIME_ROW,"","");
                highlightStart=0;
            }
        } else if (action>=HomePage.ROW) select(linked(HomePage.PAGES[action-HomePage.ROW]));
        else if (action>=HomePage.DISCS) {
            switchCosmetic(action-HomePage.DISCS);
            home().switched(action-HomePage.DISCS,studioToggles[action-HomePage.DISCS].isOn());
        } else switchFeature(HomePage.FAVORITES[action-HomePage.TILE][0],HomePage.FAVORITES[action-HomePage.TILE][1]);
    }

    private void advanceStudio(long now,double px,double py,boolean covered) {
        turnPage(now);
        overPages=covered?-1:KillStudio.Pages.hit(px,py);
        if (studioPage==0 && studio==null) studio=new Studio();
        if (studioPage==KillStudio.Pages.KILLS && (kills==null || kills.duel.closed())) kills=new KillStudio(new KillDuel());
        if (studioPage==KillStudio.Pages.EMOTES && emotes==null) emotes=new EmoteStudio();
        // The settings come after the stage has grown out of the search.
        boolean grown=entrance==null || openedAt!=0 && (now-openedAt)*1e-6>=CONTROLS_AT;
        if (following!=null && !tracker.visible() && grown) {
            // The next settings open where the player has put the previous ones.
            boolean placed=tracker.placed();
            double centerX=tracker.centerX(),centerY=tracker.centerY();
            tracker.show(following);
            if (placed) tracker.center(centerX,centerY);
            else tracker.dock(Studio.RIGHT,Studio.Y+Studio.H*.5);
            following=null;
        }
        if (studioPage!=0) walk.forget();
        else {
        studio.open(following!=null?Studio.of(following):tracker.isOpen()?Studio.of(tracker.widget()):-1);
        boolean model=leading() && !typing() && closing==null;
        if (!model) walk.forget();
        studio.steer(model?axis(MenuWalk.RIGHT,MenuWalk.LEFT):0,model?axis(MenuWalk.BACKWARDS,MenuWalk.FORWARDS):0,
                model && walk.runs(),model && walk.down(MenuWalk.JUMP));
        }
        double left=Studio.PANEL_X,top=Studio.Y,right=Studio.RIGHT,bottom=Studio.Y+Studio.H;
        if (following==null && !tracker.isOpen()) left=right=Studio.X;
        else if (tracker.visible()) {
            left=tracker.edge(-1);
            top=tracker.ceiling();
            right=tracker.edge(1);
            bottom=tracker.bottom();
        }
        if (studioPage==KillStudio.Pages.KILLS) {
            kills.open(following!=null?KillStudio.of(following):tracker.isOpen()?KillStudio.of(tracker.widget()):-1);
            kills.advance(now,px,py,left,top,right,bottom,covered);
            if (!tracker.visible()) Panels.previewClosed();
            refreshSwitches(killToggles,kills.hover>=KillStudio.SWITCH && kills.hover<KillStudio.SETUP?kills.hover-KillStudio.SWITCH:-1,now);
            return;
        }
        if (studioPage==KillStudio.Pages.EMOTES) {
            emotes.advance(now,px,py,left,top,right,bottom,covered);
            if (!tracker.visible()) Panels.previewClosed();
            refreshSwitches(emoteToggles,emotes.hover==EmoteStudio.SWITCH?0:emotes.hover==EmoteStudio.SPRAY_SWITCH?1:-1,now);
            return;
        }
        studio.advance(now,px,py,left,top,right,bottom,style.light(),covered);
        refreshSwitches(studioToggles,studio.hover>=Studio.SWITCH && studio.hover<Studio.POSE?studio.hover-Studio.SWITCH:-1,now);
    }

    /** The old page of the Studio goes before the new one comes. */
    private void turnPage(long now) {
        double dt=lastTurn==0?0:Math.clamp((now-lastTurn)*1e-9,0.,.05);
        lastTurn=now;
        if (studioPage==KillStudio.page) turned=Math.min(1,turned+dt/.26);
        else {
            turned-=dt/.16;
            if (turned<=0) {
                turned=0;
                studioPage=KillStudio.page;
                studio=null;
                emotes=null;
                leaveKills();
            }
        }
    }
    private void leaveKills() {
        if (kills!=null) KillStage.leave(kills);
        kills=null;
    }
    private void showStudioPage(int next) {
        if (KillStudio.page==next) return;
        openInStudio(null);
        KillStudio.page=next;
        if (studio!=null) studio.letGo();
        if (kills!=null) kills.letGo();
        if (emotes!=null) emotes.letGo();
        UiSounds.play(UiSounds.Kind.TAB);
        HudSettings.save();
    }
    /** The switch in the title also leads to the totems, which are a page of their own. */
    private void showStudioTab(int next) {
        if (page==Menu.STUDIO && next!=KillStudio.Pages.TOTEMS) showStudioPage(next);
        else if ((next==KillStudio.Pages.TOTEMS)!=(page==Menu.TOTEMS)) {
            if (next!=KillStudio.Pages.TOTEMS) {
                KillStudio.page=studioPage=next;
                HudSettings.save();
            }
            select(next==KillStudio.Pages.TOTEMS?Menu.TOTEMS:Menu.STUDIO);
        }
    }
    /** The scene of the shown page in this frame. */
    private void drawScene(GuiGraphicsExtractor g,int alpha,double left,double top,double width,double height,double radius,double over) {
        if (studioPage==0) StudioRenderer.submit(g,studio,alpha,motion.shell(),left,top,width,height,radius,over);
        else if (studioPage==KillStudio.Pages.EMOTES) EmoteStage.submit(g,emotes,alpha,motion.shell(),left,top,width,height,radius,over);
        else KillStage.submit(g,kills,alpha,motion.shell(),left,top,width,height,radius,over);
    }
    /** The pages, in the line of the title. */
    private void drawPages(GuiGraphicsExtractor g,int alpha,boolean free) {
        var looks=both(look->textures.pages(new Menu.PagesLook(page==Menu.TOTEMS?KillStudio.Pages.TOTEMS:KillStudio.page,overPages,look)));
        if (looks.now==null) return;
        var pose=g.pose();
        var shell=motion.shell();
        int wide=KillStudio.Pages.ART_W,high=KillStudio.Pages.ART_H;
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        pose.translate(KillStudio.Pages.X-KillStudio.Pages.PAD,KillStudio.Pages.Y-KillStudio.Pages.PAD);
        drawBoth(g,looks.now,looks.next,0,0,wide,high,alpha);
        aim(pose,free);
        drawBothIcons(pose,icons.pages,looks.now,looks.next,wide,high,alpha);
        pose.popMatrix();
    }
    private void killAction(int action) {
        if (action<0 || action>=KillStudio.STAGE) return;
        if (action>=KillStudio.SLOW) {
            if (action==KillStudio.SLOW || action==KillStudio.SPIN) {
                boolean on=action==KillStudio.SLOW?(kills.slow=!kills.slow):(kills.spin=!kills.spin);
                UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
                return;
            }
            if (action==KillStudio.PLACE) {
                kills.nextPlace();
                UiSounds.play(UiSounds.Kind.TAB);
                HudSettings.save();
                return;
            }
            UiSounds.play(UiSounds.Kind.CLICK);
            if (action==KillStudio.AGAIN) kills.again();
            else kills.front();
        } else if (action>=KillStudio.CHOICE) {
            if (KillStudio.choice()==action-KillStudio.CHOICE) return;
            KillStudio.choose(action-KillStudio.CHOICE);
            // The open window shows the same choice.
            tracker.worldRevision++;
            kills.again();
            UiSounds.play(UiSounds.Kind.TAB);
            HudSettings.save();
        } else if (action>=KillStudio.SWITCH && action<KillStudio.SETUP) switchKill(action-KillStudio.SWITCH);
        else {
            int effect=action>=KillStudio.SETUP?action-KillStudio.SETUP:action;
            var widget=KillStudio.WIDGETS[effect];
            // The first click on a card shows the effect, the next one opens its settings.
            boolean settings=action>=KillStudio.SETUP || KillStudio.chosen==effect || following!=null || tracker.isOpen();
            if (KillStudio.chosen!=effect) {
                kills.show(effect);
                UiSounds.play(UiSounds.Kind.TAB);
                HudSettings.save();
            }
            if (settings) openInStudio(inStudio(widget)?null:widget);
        }
    }

    private void switchKill(int effect) {
        killToggles[effect].flip();
        boolean on=killToggles[effect].isOn();
        if (on) KillDuel.only(effect);
        switch(effect) {
            case 0 -> Constellations.enabled=on;
            case 1 -> Shatter.enabled=on;
            default -> {
                var panel=Panels.of(KillStudio.WIDGETS[effect]);
                panel.enabled=on;
                panel.switched();
            }
        }
        // Another effect may have been switched off by this one.
        for (int i=0;i<killToggles.length;i++) if (killToggles[i].isOn()!=KillStudio.enabled(i)) killToggles[i].flip();
        switched(KillStudio.NAMES[effect],on);
    }
    private static void switched(String name,boolean on) {
        NotificationsHud.module(name,on);
        UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
        HudSettings.save();
    }
    /** A finished click on the page of the emotes. What it does to the player and the wheel has already happened there. */
    private void emoteAction(int action) {
        if (action<0 || action>=EmoteStudio.STAGE) return;
        if (action==EmoteStudio.SWITCH) {
            emoteToggles[0].flip();
            Panels.EMOTES.enabled=emoteToggles[0].isOn();
            Panels.EMOTES.switched();
            switched(Panels.EMOTES.title,Panels.EMOTES.enabled);
        } else if (action==EmoteStudio.SPRAY_SWITCH) {
            emoteToggles[1].flip();
            Panels.GRAFFITI.enabled=emoteToggles[1].isOn();
            Panels.GRAFFITI.switched();
            switched(Panels.GRAFFITI.title,Panels.GRAFFITI.enabled);
        } else if (action==EmoteStudio.SPRAY) {
            UiSounds.play(UiSounds.Kind.CLICK);
            openInStudio(inStudio(TrackerDialog.Widget.GRAFFITI)?null:TrackerDialog.Widget.GRAFFITI);
        } else if (action==EmoteStudio.SETUP) {
            UiSounds.play(UiSounds.Kind.CLICK);
            openInStudio(inStudio(TrackerDialog.Widget.EMOTES)?null:TrackerDialog.Widget.EMOTES);
        } else if (action==EmoteStudio.GAME) {
            if (!emotes.playable()) return;
            Emotes.playAfterMenu(EmoteStudio.chosen);
            onClose();
        } else {
            // The open window shows the same wheel.
            tracker.worldRevision++;
            UiSounds.play(action==EmoteStudio.PLAY || action==EmoteStudio.VIEW || action==EmoteStudio.CLEAR?UiSounds.Kind.CLICK:UiSounds.Kind.TAB);
            HudSettings.save();
        }
    }

    private int axis(int more,int less) { return (walk.down(more)?1:0)-(walk.down(less)?1:0); }

    private void drawStudio(GuiGraphicsExtractor g,double ms) {
        if (openedAt==0) {
            if (entrance!=null) drawEntrance(g,0,0);
            else drawBehind(g,0);
            return;
        }
        boolean opens=opens() && entrance==null;
        double opacity=opens?hub.controls():PageMotion.stageOpacity(ms-(entrance==null?0:CONTROLS_AT),opening);
        int whole=(int)Math.round(255*opacity);
        if (entrance==null) drawBehind(g,opens?0:whole);
        opacity*=turned*turned*(3-2*turned);
        int alpha=(int)Math.round(255*opacity);
        if (entrance!=null) {
            double p=ThemeTransition.radiusFraction(ms/GROWTH);
            drawEntrance(g,ms,p);
            if (p>=1 && alpha==255) entrance=null;
        } else if (opens) {
            // Its blocks are built as soon as it is asked for, so it begins before one sees it.
            var f=hub.frame();
            g.nextStratum();
            drawScene(g,Math.max(1,(int)Math.round(255*hub.page())),f[0],f[1],f[2],f[3],f[4],f[5]);
        } else {
            g.nextStratum();
            if (alpha>0) drawScene(g,alpha,Studio.X,Studio.Y,Studio.W,Studio.H,Studio.RADIUS,Studio.OVER);
        }
        boolean open=!picker.open && !keyboard.visible() && transition==null;
        if (whole>0) {
            g.nextStratum();
            drawPages(g,whole,open && !tracker.contains((mouseX-x)*Menu.WIDTH/w,(mouseY-y)*Menu.HEIGHT/h));
        }
        if (alpha==0) return;
        if (studioPage==KillStudio.Pages.KILLS) {
            drawKills(g,opacity,alpha,open);
            return;
        }
        if (studioPage==KillStudio.Pages.EMOTES) {
            drawEmotes(g,opacity,open);
            return;
        }
        var controls=both(look->textures.studio(new Menu.StudioLook(studio.hover,studio.open(),
                following==TrackerDialog.Widget.STUDIO || following==null && tracker.isOpen() && tracker.studio(),Studio.pose,Studio.spin,look),studioToggles));
        if (controls.now==null) return;
        boolean free=!picker.open && !keyboard.visible() && transition==null
                && !tracker.contains((mouseX-x)*Menu.WIDTH/w,(mouseY-y)*Menu.HEIGHT/h);
        g.nextStratum();
        var pose=g.pose();
        pose.pushMatrix();
        var shell=motion.shell();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        pose.translate((float)studio.dockX(),(float)(studio.dockY()+16*(1-opacity))).scale((float)studio.dockSize());
        pose.translate(-Studio.PAD,-Studio.PAD);
        drawBoth(g,controls.now,controls.next,0,0,Studio.ART_W,Studio.ART_H,alpha);
        aim(pose,free);
        drawBothIcons(pose,icons.dock,controls.now,controls.next,Studio.ART_W,Studio.ART_H,alpha);
        pose.popMatrix();
    }

    private void drawKills(GuiGraphicsExtractor g,double opacity,int alpha,boolean open) {
        var controls=both(look->textures.kills(new Menu.KillLook(kills.hover,kills.open(),KillStudio.chosen,KillStudio.choice(),KillStudio.scene,kills.slow,kills.spin,look),killToggles));
        if (controls.now==null) return;
        g.nextStratum();
        var pose=g.pose();
        var shell=motion.shell();
        int wide=KillStudio.ART_W,high=KillStudio.ART_H;
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        pose.translate((float)kills.dockX(),(float)(kills.dockY()+16*(1-opacity))).scale((float)kills.dockSize());
        pose.translate(-KillStudio.PAD,-KillStudio.PAD);
        drawBoth(g,controls.now,controls.next,0,0,wide,high,alpha);
        aim(pose,open && !tracker.contains((mouseX-x)*Menu.WIDTH/w,(mouseY-y)*Menu.HEIGHT/h));
        drawBothIcons(pose,icons.dock,controls.now,controls.next,wide,high,alpha);
        pose.popMatrix();
    }

    /** The emotes on the left, the wheel on the right and the time below the stage. Each gives way to a window that lies over it. */
    private final IconStage.Clock[] emoteClocks={new IconStage.Clock(.3),new IconStage.Clock(.3),new IconStage.Clock(.2),new IconStage.Clock(.1)};
    private void drawEmotes(GuiGraphicsExtractor g,double opacity,boolean open) {
        boolean setup=inStudio(TrackerDialog.Widget.EMOTES);
        var looks=both(look->textures.emotes(emotes.look(look,setup),emoteToggles));
        MenuTextures.Canvas[] first=looks.now,second=looks.next;
        if (first==null) return;
        g.nextStratum();
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        boolean free=open && !tracker.contains((mouseX-x)*Menu.WIDTH/w,(mouseY-y)*Menu.HEIGHT/h);
        for (int part=0;part<EmoteStudio.PARTS;part++) {
            double there=emotes.shown(part)*opacity;
            if (there<=.004) continue;
            int alpha=(int)Math.round(255*there),wide=EmoteStudio.artW(part),high=EmoteStudio.artH(part);
            var next=second==null?null:second[part];
            pose.pushMatrix();
            pose.translate((float)(emotes.left(part)+(part==EmoteStudio.LIST?-26:part==EmoteStudio.WHEEL?26:0)*(1-there)-EmoteStudio.PAD),
                    (float)(emotes.top(part)+(part==EmoteStudio.BAR?16:0)*(1-there)-EmoteStudio.PAD));
            drawBoth(g,first[part],next,0,0,wide,high,alpha);
            if (part==EmoteStudio.BAR) {
                // The time that has passed, and its knob.
                int from=EmoteStudio.PAD+EmoteStudio.TRACK_X,at=from+(int)Math.round(emotes.part()*EmoteStudio.TRACK_W),middle=EmoteStudio.PAD+EmoteStudio.BAR_H/2;
                if (at>from+4) {
                    g.fill(from+3,middle-3,at,middle+3,alpha<<24|(second==null?style:style.withLight(transition.startedLight)).visibleAccent()&0xffffff);
                    if (second!=null) {
                        double half=circle.on(menuPose,pose,transition.radius()).half(middle);
                        int left=Math.max(from+3,(int)Math.round(circle.x-half)),right=Math.min(at,(int)Math.round(circle.x+half));
                        if (left<right) g.fill(left,middle-3,right,middle+3,alpha<<24|style.withLight(!transition.startedLight).visibleAccent()&0xffffff);
                    }
                }
                int side=EmoteStudio.KNOB_SIZE;
                pose.pushMatrix();
                pose.translate((float)(from+emotes.part()*EmoteStudio.TRACK_W),middle).scale((float)emotes.knob());
                drawBoth(g,first[EmoteStudio.KNOB],second==null?null:second[EmoteStudio.KNOB],-side/2,-side/2,side,side,alpha);
                pose.popMatrix();
            }
            aim(pose,free && !emotes.carrying());
            drawBothIcons(pose,emoteClocks[part],first[part],next,wide,high,alpha);
            pose.popMatrix();
        }
        if (emotes.carrying()) {
            // What is carried to the wheel hangs at the cursor.
            var ghost=first[EmoteStudio.GHOST];
            var next=second==null?null:second[EmoteStudio.GHOST];
            int side=EmoteStudio.GHOST_SIZE,alpha=(int)Math.round(255*opacity);
            g.nextStratum();
            pose.pushMatrix();
            pose.translate((float)emotes.carriedX(),(float)emotes.carriedY()).scale((float)emotes.lifted());
            drawBoth(g,ghost,next,-side/2,-side/2,side,side,alpha);
            pose.translate(-side/2f,-side/2f);
            aim(pose,false);
            drawBothIcons(pose,emoteClocks[EmoteStudio.PARTS],ghost,next,side,side,alpha);
            pose.popMatrix();
        }
        pose.popMatrix();
    }

    // ---- The totems ----
    private void advanceTotems(long now,double px,double py,boolean covered) {
        if (totems==null) totems=new TotemStudio();
        totems.advance(now,px,py,covered);
        overPages=covered?-1:KillStudio.Pages.hit(px,py);
        boolean[] on={Totems.enabled,Totems.glint,Totems.particles,Totems.special};
        for (int i=0;i<on.length;i++) if (totemToggles[i].isOn()!=on[i]) totemToggles[i].flip();
        refreshSwitches(totemToggles,totems.hover>=TotemStudio.SWITCH && totems.hover<TotemStudio.GROUP?totems.hover-TotemStudio.SWITCH:-1,now);
    }
    private final IconStage.Clock[] totemClocks=java.util.stream.IntStream.range(0,TotemStudio.PARTS).mapToObj(i->new IconStage.Clock(.2)).toArray(IconStage.Clock[]::new);
    private void drawTotems(GuiGraphicsExtractor g,double ms) {
        boolean opens=opens() && openedAt!=0 && totems!=null;
        double opacity=openedAt==0 || totems==null?0:opens?hub.controls():PageMotion.stageOpacity(ms,opening);
        int whole=(int)Math.round(255*opacity);
        drawBehind(g,opens?0:whole);
        if (whole<=0 && !opens) return;
        double[] f=opens?hub.frame():new double[]{Studio.X,Studio.Y,Studio.W,Studio.H,Studio.RADIUS,Studio.OVER};
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        boolean first=transition==null?style.light():transition.startedLight;
        if (transition!=null) circle.on(menuPose,pose,transition.radius());
        double cx=circle.x,cy=circle.y,radius=transition==null?0:Math.max(1e-3,circle.radius);
        pose.popMatrix();
        g.nextStratum();
        TotemStage.submit(g,totems,opens?Math.max(1,(int)Math.round(255*hub.page())):whole,shell,f[0],f[1],f[2],f[3],f[4],f[5],first,!first,cx,cy,radius);
        if (whole<=0) return;
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        boolean free=!picker.open && !keyboard.visible() && transition==null && !tracker.visible();
        for (int part=0;part<TotemStudio.PARTS;part++) {
            double there=totems.shown(part);
            if (part==TotemStudio.NAME) there*=totems.named();
            if (there<=.004) continue;
            int at=part;
            var looks=both(look->textures.totems(at,totems.face(at,look),totemToggles));
            if (looks.now==null) continue;
            int alpha=(int)Math.round(whole*there),wide=TotemStudio.artW(part),high=TotemStudio.artH(part);
            double gone=1-there;
            pose.pushMatrix();
            pose.translate((float)(totems.left(part)+(part==TotemStudio.OPTIONS || part==TotemStudio.TOOLS?-40:part==TotemStudio.TINT || part==TotemStudio.COLORS?40:0)*gone-TotemStudio.PAD),
                    (float)(totems.top(part)+(part==TotemStudio.GROUPS?-30:part==TotemStudio.BAR || part==TotemStudio.EDIT?30:part==TotemStudio.NAME?12:0)*gone-TotemStudio.PAD));
            drawBoth(g,looks.now,looks.next,0,0,wide,high,alpha);
            aim(pose,free);
            drawBothIcons(pose,totemClocks[part],looks.now,looks.next,wide,high,alpha);
            pose.popMatrix();
        }
        pose.popMatrix();
        drawPages(g,whole,free);
    }
    /** A finished click on the page of the totems. What it does to the scene has already happened there. */
    private void totemAction(int action) {
        if (action<0 || action==TotemStudio.CANVAS || action==TotemStudio.STAGE) return;
        if (action<TotemStudio.GROUP) {
            boolean on;
            switch(action) {
                case 0 -> on=Totems.enabled=!Totems.enabled;
                case 1 -> on=Totems.glint=!Totems.glint;
                case 2 -> on=Totems.particles=!Totems.particles;
                default -> on=Totems.special=!Totems.special;
            }
            if (action==0) switched("Totems",on);
            else {
                UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
                HudSettings.save();
            }
            return;
        }
        UiSounds.play(action==TotemStudio.USE?UiSounds.Kind.TOGGLE_ON:action==TotemStudio.GROUP || action==TotemStudio.WALL || action==TotemStudio.PREV || action==TotemStudio.NEXT?UiSounds.Kind.TAB:UiSounds.Kind.CLICK);
        HudSettings.save();
    }
    // ---- The first page of the Studio ----
    /** The link of the Studio leads to its cards. */
    private static int linked(int link) { return link==Menu.STUDIO?Menu.HUB:link; }
    private final IconStage.Clock[] hubClocks=java.util.stream.IntStream.range(0,StudioHub.CARDS).mapToObj(i->new IconStage.Clock(.2)).toArray(IconStage.Clock[]::new);
    private void advanceHub(long now,double px,double py,boolean covered) {
        if (hub==null) hub=new StudioHub(-1);
        hub.advance(now,px,py,covered || page!=Menu.HUB,hub.entered()?this::pageLit:HubStage::ready);
        // The page begins at once, and it lies in the card until that is open.
        if (page==Menu.HUB && hub.entered() && transition==null && closing==null) openCard(hub.into);
        if (hub.opened() && page!=Menu.HUB) {
            hub=null;
            behind=-1;
        }
    }
    private boolean pageLit() {
        return openedAt!=0 && (page==Menu.TOTEMS?TotemStage.lit():page==Menu.STUDIO && (studioPage==KillStudio.Pages.COSMETICS?StudioRenderer.picture()!=null
                :studioPage==KillStudio.Pages.KILLS?KillStage.lit():EmoteStage.lit()));
    }
    /** The page grows out of its card. */
    private boolean opens() { return hub!=null && page!=Menu.HUB && hub.entered(); }
    private void openCard(int card) {
        if (card!=StudioHub.TOTEMS) {
            KillStudio.page=studioPage=card;
            HudSettings.save();
        }
        select(card==StudioHub.TOTEMS?Menu.TOTEMS:Menu.STUDIO);
    }
    /** What was there before lies below a page that is not all there yet. */
    private void drawBehind(GuiGraphicsExtractor g,int alpha) {
        if (alpha>=255) {
            behind=-1;
            if (page!=Menu.HUB) hub=null;
        }
        if (behind<0) return;
        if (behind==Menu.HUB && hub!=null) drawCards(g,255);
        else {
            var picture=pictureBehind();
            if (picture==null) return;
            g.nextStratum();
            StudioRenderer.show(g,picture,255,motion.shell(),Studio.X,Studio.Y,Studio.W,Studio.H,Studio.RADIUS,Studio.OVER);
        }
        g.nextStratum();
    }
    private net.minecraft.client.gui.render.TextureSetup pictureBehind() {
        return behind==Menu.TOTEMS?TotemStage.picture():behind!=Menu.STUDIO?null:studioPage==KillStudio.Pages.COSMETICS?StudioRenderer.picture()
                :studioPage==KillStudio.Pages.KILLS?KillStage.picture():EmoteStage.picture();
    }
    private void submitHub(GuiGraphicsExtractor g,int alpha) {
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        boolean first=transition==null?style.light():transition.startedLight;
        if (transition!=null) circle.on(menuPose,pose,transition.radius());
        double cx=circle.x,cy=circle.y,radius=transition==null?0:Math.max(1e-3,circle.radius);
        pose.popMatrix();
        g.nextStratum();
        HubStage.submit(g,hub,alpha,shell,Studio.X,Studio.Y,Studio.W,Studio.H,Studio.RADIUS,Studio.OVER,first,!first,cx,cy,radius);
    }
    private void drawHub(GuiGraphicsExtractor g,double ms) {
        if (hub==null) return;
        double opacity=openedAt==0?0:PageMotion.stageOpacity(ms,opening);
        int whole=(int)Math.round(255*opacity);
        if (hub.between()) {
            drawCards(g,255);
            return;
        }
        drawBehind(g,whole);
        if (whole>0) drawCards(g,whole);
    }
    /** The scene, the page that closes into its card, and the words. */
    private void drawCards(GuiGraphicsExtractor g,int whole) {
        submitHub(g,whole);
        g.nextStratum();
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        boolean free=!picker.open && !keyboard.visible() && transition==null && !tracker.visible();
        for (int i=0;i<StudioHub.CARDS;i++) {
            var card=hub.cards[i];
            int at=i,alpha=(int)Math.round(whole*hub.words(card)*StudioHub.smooth(card.there*2.2-.9));
            var looks=both(look->textures.hub(hub.face(at,look)));
            if (looks.now==null || alpha<=0) continue;
            pose.pushMatrix();
            pose.mul(card.words).translate(-StudioHub.CARD_W*.5f,-StudioHub.CARD_H*.5f);
            drawBoth(g,looks.now,looks.next,0,0,StudioHub.CARD_W,StudioHub.CARD_H,alpha);
            aim(pose,free);
            drawBothIcons(pose,hubClocks[i],looks.now,looks.next,StudioHub.CARD_W,StudioHub.CARD_H,alpha);
            pose.popMatrix();
        }
        pose.popMatrix();
        var closes=page==Menu.HUB && hub.between()?pictureBehind():null;
        int there=closes==null?0:(int)Math.round(255*hub.page());
        if (there<=0) return;
        var f=hub.frame();
        g.nextStratum();
        StudioRenderer.show(g,closes,there,motion.shell(),f[0],f[1],f[2],f[3],f[4],f[5]);
    }
    private void leaveTotems() {
        if (totems!=null) totems.finish();
        totems=null;
    }

    /** The card of the result becomes the stage: it grows into its place, and the scene comes through its picture. */
    private void drawEntrance(GuiGraphicsExtractor g,double ms,double p) {
        double x=entrance.left,y=entrance.top,width=entrance.width,height=entrance.height;
        x+=(Studio.X-x)*p;
        y+=(Studio.Y-y)*p;
        width+=(Studio.W-width)*p;
        height+=(Studio.H-height)*p;
        int scene=(int)Math.round(255*Math.clamp(ms/110,0.0,1.0)),card=(int)Math.round(255*Math.clamp(1-(ms-10)/100,0.0,1.0));
        if (entrance.home()) drawHome(g,textures.palette(style.light()),style,Double.MAX_VALUE,0,1-Math.clamp(ms/170,0.0,1.0));
        g.nextStratum();
        if (scene>0) drawScene(g,scene,x,y,width,height,
                entrance.radius+(Studio.RADIUS-entrance.radius)*p,Studio.OVER*p);
        var results=card==0 || entrance.home()?null:textures.results(search,style);
        if (results==null) return;
        g.nextStratum();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)x,(float)(y+(height-entrance.height)*.5));
        int h=(int)entrance.height;
        g.blit(RenderPipelines.GUI_TEXTURED,results,0,0,MenuSearch.ROW_X,entrance.source,
                entrance.width,h,entrance.width,h,MenuSearch.WIDTH,MenuSearch.PICTURE,card<<24|0xffffff);
        aim(pose,false);
        icons.add(icons.results,textures.resultIcons(),MenuSearch.ROW_X,entrance.source,entrance.width,h,0,0,1,card/255.);
        icons.submit(pose,entrance.width,h);
        pose.popMatrix();
    }

    /** A finished click on the stage or on one of its controls. */
    private void studioAction(int action) {
        if (action>=Studio.TILE && action<Studio.TILE+Studio.NAMES.length || action==Studio.SETUP) {
            var widget=action==Studio.SETUP?TrackerDialog.Widget.STUDIO:Studio.WIDGETS[action-Studio.TILE];
            openInStudio(inStudio(widget)?null:widget);
        } else if (action>=Studio.SWITCH && action<Studio.SWITCH+Studio.NAMES.length) switchCosmetic(action-Studio.SWITCH);
        else if (action>=Studio.POSE && action<Studio.POSE+Studio.POSES.length) {
            if (Studio.pose!=action-Studio.POSE) UiSounds.play(UiSounds.Kind.TAB);
            Studio.pose=action-Studio.POSE;
            HudSettings.save();
        } else if (action==Studio.SPIN) {
            Studio.spin=!Studio.spin;
            UiSounds.play(Studio.spin?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
            HudSettings.save();
        } else if (action==Studio.FLIP || action==Studio.RESET) {
            UiSounds.play(UiSounds.Kind.CLICK);
            if (action==Studio.FLIP) studio.flip();
            else studio.front();
        }
    }
    private boolean inStudio(TrackerDialog.Widget widget) {
        return following==widget || following==null && tracker.isOpen() && tracker.widget()==widget;
    }
    /** Closes the open settings and then opens these, if there are any. */
    private void openInStudio(TrackerDialog.Widget widget) {
        finishPicker();
        picker.progress=0;
        if (tracker.isOpen()) tracker.hide();
        following=widget;
    }
    private void switchCosmetic(int i) {
        studioToggles[i].flip();
        boolean on=studioToggles[i].isOn();
        switch(i) {
            case Studio.TRAILS -> Trails.enabled=on;
            case Studio.AURAS -> Auras.enabled=on;
            case Studio.JUMP_PULSE -> JumpPulse.enabled=on;
            case Studio.WINGS -> Wings.enabled=on;
            case Studio.CAPES -> Capes.enabled=on;
            default -> Hands.enabled=on;
        }
        NotificationsHud.module(Studio.NAMES[i],on);
        UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
        HudSettings.save();
    }
    private boolean overPanel(double px,double py) { return page!=Menu.STUDIO || tracker.widget()==TrackerDialog.Widget.CONFIGS || tracker.contains(px,py); }

    private static void releasePreviews() {
        NotificationsHud.releasePreview();
        NameTagHud.releasePreview();
        MediaHud.releasePreview();
        MaceHelper.releasePreview();
        Panels.previewClosed();
        if (!WatermarkHud.enabled) WatermarkHud.resetRender();
    }

    private void drawKeyboard(GuiGraphicsExtractor g,MenuTextures.Palette palette) {
        if (!keyboard.open || keyboard.amount()<1) keyboard.anchor(palette.shortcutBounds,motion.shortcutTop());
        var board=textures.keyboard();
        double amount=keyboard.amount();
        g.nextStratum();
        dimWindow(g,palette,(style.light()?128:178)*amount);
        g.nextStratum();
        var pose=g.pose();
        aim(pose,false);
        if (amount<1) KeyboardMorph.draw(g,keyboard,board,textures.keyboardMorph(),icons,textures.keyboardIcons());
        pose.pushMatrix();
        pose.translate((float)keyboard.left(),(float)keyboard.top()).scale((float)keyboard.scale(),(float)keyboard.scale());
        int width=ShortcutDialog.W,height=ShortcutDialog.H;
        if (amount==1) {
            WindowFrame.draw(textures.keyboardSetup(),pose,2,width,height,width,height,46,255);
            aim(pose,true);
            drawIcons(pose,icons.board,textures.keyboardIcons(),width,height,255);
        }
        for (var cap:keyboard.keys()) drawKeyHover(g,cap,amount);
        for (var cap:ShortcutDialog.ACTIONS) drawKeyHover(g,cap,amount);
        pose.popMatrix();
    }

    private void drawKeyHover(GuiGraphicsExtractor g,ShortcutDialog.Cap cap,double opacity) {
        double t=keyboard.hover(cap);
        if (t<=0 || cap.code()==ShortcutDialog.SAVE && keyboard.selected.isEmpty()) return;
        boolean key=cap.code()>0;
        int alpha=(int)Math.round(opacity*t*t*(3-2*t)*(key && !style.light()?24:36));
        int tint=!style.light()?0xffffff:key?0x286797:0;
        g.blit(RenderPipelines.GUI_TEXTURED,textures.keyHighlight(),cap.x(),cap.y(),0f,0f,
                cap.w(),cap.h(),96,96,96,96,alpha<<24|tint);
    }

    private void drawScaleFrame(GuiGraphicsExtractor g) {
        int alpha=(int)Math.round(255*scale.opacity());
        if (alpha==0) return;
        int accent=scale.frameColor(style.visibleAccent());
        int tint=(alpha<<24)|accent;
        int percent=(int)Math.round(scale.preview());
        double pixels=fit*minecraft.getWindow().getGuiScale()*percent/100;
        if (!textures.scaleFrame(style,accent,percent,(int)Math.round(Menu.WIDTH*pixels),
                (int)Math.round(Menu.HEIGHT*pixels))) return;
        var texture=textures.scaleFrame();
        var pose=g.pose();
        float factor=(float)(scale.preview()/scale.value());
        pose.pushMatrix();
        pose.translate(Menu.WIDTH*(1-factor)/2,Menu.HEIGHT*(1-factor)/2).scale(factor,factor);
        // Nine-slice outline. Stretch the straight edges, preserving all four corners.
        int tile=Menu.FRAME_TILE, edge=Menu.FRAME_CORNER;
        for (int j=0;j<3;j++) for (int i=0;i<3;i++) {
            int left=i==0?0:i==1?edge:Menu.WIDTH-edge;
            int top=j==0?0:j==1?edge:Menu.HEIGHT-edge;
            int u=i==2?tile-edge:left, v=j==2?tile-edge:top;
            g.blit(RenderPipelines.GUI_TEXTURED,texture,left,top,(float)u,(float)v,
                    i==1?Menu.WIDTH-2*edge:edge,j==1?Menu.HEIGHT-2*edge:edge,
                    i==1?tile-2*edge:edge,j==1?tile-2*edge:edge,tile,tile,tint);
        }
        // Two opposite glints travel along the rim and dissolve near the corners.
        double phase=(scale.elapsed()%2.2)/2.2;
        double sweep=phase*phase*(3-2*phase);
        int gleam=(int)Math.round(alpha*Math.sin(Math.PI*phase));
        int sw=Menu.GLINT_W, sh=Menu.GLINT_H;
        for (int i=0;i<2;i++) {
            pose.pushMatrix();
            float left=(float)(28+(i==0?sweep:1-sweep)*(Menu.WIDTH-sw-56));
            pose.translate(left,(i==0?1.5f:Menu.HEIGHT-1.5f)-sh/2f);
            g.blit(RenderPipelines.GUI_TEXTURED,textures.scaleGlint(),0,0,0f,0f,
                    sw,sh,sw,sh,sw,sh,(gleam<<24)|0xffffff);
            pose.popMatrix();
        }
        pose.popMatrix();

        // Keep the readout at a fixed screen size even as the frame contracts.
        var badge=textures.scaleBadge();
        double t=scale.elapsed();
        double enter=1-Math.exp(-13*t)*Math.cos(15*t);
        double exit=scale.dragging()?0:1-scale.opacity();
        double unit=100/scale.value();
        float zoom=(float)(unit*(.86+.14*enter-.06*exit));
        float badgeY=(float)(Menu.HEIGHT*(1+factor)/2-unit*(82-32*(1-enter+exit)));
        int bw=Menu.BADGE_W, bh=Menu.BADGE_H;
        pose.pushMatrix();
        pose.translate((Menu.WIDTH-bw*zoom)/2,badgeY-bh*zoom/2).scale(zoom,zoom);
        g.blit(RenderPipelines.GUI_TEXTURED,badge,0,0,0f,0f,bw,bh,bw,bh,bw,bh,(alpha<<24)|0xffffff);
        pose.popMatrix();
    }

    private void drawResultHighlight(GuiGraphicsExtractor g,long now) {
        int width=Menu.HIGHLIGHT_W, height=highlighted.height();
        int left=Menu.HIGHLIGHT_X,top=highlighted.top();
        if (highlighted.cell()>=0) {
            left=Menu.cellX(highlighted.cell());
            width=highlighted.wide()?2*Menu.CELL_W:Menu.CELL_W;
        }
        if (tracker.visible()) {
            left=12;
            width=tracker.width()-24;
            height=112;
            top=(highlighted.index()==Menu.rowCount(Menu.COMBAT)?TrackerDialog.SIZE_Y:TrackerDialog.EDIT_Y)-height/2;
        }
        var mask=textures.resultHighlight(width,height);
        if (mask==null || openedAt==0) return;
        // Start after the target has settled, or immediately on the current page.
        if (highlightStart==0) {
            long ready=openedAt+(long)(PageMotion.rowReadyMs(highlighted,opening)*1_000_000);
            highlightStart=Math.max(now,ready);
        }
        double pulses=(now-highlightStart)/520_000_000.0;
        if (pulses>=2) { highlighted=null; return; }
        if (pulses<=0) return;
        double wave=Math.sin(Math.PI*pulses);
        int alpha=(int)Math.round(255*wave*wave);
        if (alpha==0) return;
        int accent=style.visibleAccent();
        g.blit(RenderPipelines.GUI_TEXTURED,mask,left,top,
                0f,0f,width,height,width,height,width,height,(alpha<<24)|accent);
    }

    private void drawSearch(GuiGraphicsExtractor g,long now) {
        int blink=(int)Math.round(search.cursor(now)*255);
        var field=textures.input(search,style,blink);
        if (field!=null) g.blit(RenderPipelines.GUI_TEXTURED,field,37,140,
                0f,0f,Menu.FIELD_W,56,Menu.FIELD_W,56,Menu.FIELD_W,56,0xffffffff);
        if (field!=null && blink>0 && blink<255 && textures.blinkingInput()!=null)
            g.blit(RenderPipelines.GUI_TEXTURED,textures.blinkingInput(),37,140,
                    0f,0f,Menu.FIELD_W,56,Menu.FIELD_W,56,Menu.FIELD_W,56,(blink<<24)|0xffffff);
        aim(g.pose(),!keyboard.visible() && !picker.open && !tracker.visible());
        if (field!=null) {
            icons.add(icons.field,textures.inputIcons(),0,0,Menu.FIELD_W,56,37,140,1,1);
            icons.submit(g.pose(),37,140,Menu.FIELD_W,56);
        }
        double fade=search.listAmount();
        if (fade<=0) return;
        int background=(int)Math.round(255*Math.min(1,fade*1.8));
        int alpha=(int)Math.round(255*Math.max(0,(fade-.55)/.45));
        int ground=style.light()?0xfafafd:0x0e0e0e;
        g.fill(10,220,Menu.SIDE-2,Menu.STUDIO_Y-2,background<<24|ground);
        var results=textures.results(search,style);
        if (results==null) return;
        int width=MenuSearch.WIDTH, header=MenuSearch.HEADER, row=search.rowHeight(), shown=Math.max(row,search.shownHeight());
        double scroll=search.scroll();
        for (int i=-1;i<Math.max(1,search.results.size());i++) {
            // A row at the edge of the list is cut there.
            double at=i<0?0:i*row-scroll;
            int above=(int)Math.max(0,-at), below=i<0?0:(int)Math.max(0,at+row-shown);
            int source=(i<0?0:header+i*row)+above;
            int height=(i<0?header:row)-above-below;
            double p=i<0?1:search.itemAmount(i,now);
            int opacity=(int)Math.round(alpha*p);
            if (opacity==0 || height<=0) continue;
            var pose=g.pose();
            pose.pushMatrix();
            double left=10+18*(1-p),top=MenuSearch.TOP+(i<0?0:header+at)+above+10*(1-p);
            icons.add(icons.results,textures.resultIcons(),0,source,width,height,left,top,1,opacity/255.);
            pose.translate((float)left,(float)top);
            g.blit(RenderPipelines.GUI_TEXTURED,results,0,0,0f,(float)source,
                    width,height,width,height,width,MenuSearch.PICTURE,(opacity<<24)|0xffffff);
            if (i>=0 && i<search.results.size() && search.results.get(i).studio()) drawStars(g,i,above,above+height,opacity,now);
            pose.popMatrix();
        }
        icons.submit(g.pose(),10,MenuSearch.TOP,width+20,MenuSearch.HEIGHT);
        if (search.range()>0) drawScrollbar(g,ground,shown,alpha);
    }

    /** The rows fade out where the list goes on, and a rounded bar shows how far it is scrolled. */
    private void drawScrollbar(GuiGraphicsExtractor g,int ground,int shown,int alpha) {
        int top=MenuSearch.TOP+MenuSearch.HEADER,bottom=top+shown,soft=MenuSearch.SOFT;
        int before=(int)Math.round(alpha*Math.min(1,search.scroll()/soft)),after=(int)Math.round(alpha*Math.min(1,(search.range()-search.scroll())/soft));
        int left=MenuSearch.LEFT,right=left+MenuSearch.ROW_X+search.rowWidth()+2;
        if (before>0) g.fillGradient(left,top,right,top+soft,before<<24|ground,ground);
        if (after>0) g.fillGradient(left,bottom-soft,right,bottom,ground,after<<24|ground);
        var dot=textures.dot();
        if (dot==null) return;
        double heat=search.barHeat(),wide=search.barWidth();
        capsule(g,dot,MenuSearch.BAR_END,wide,search.barTop(),search.barHeight(),alpha<<24|(style.light()?0xe4e7ef:0x1b1b1b));
        capsule(g,dot,MenuSearch.BAR_END,wide,search.thumbTop(),search.thumbHeight(),
                alpha<<24|Wings.mix(style.light()?0xaeb6c9:0x4a4a4f,style.visibleAccent(),heat));
    }
    private static void capsule(GuiGraphicsExtractor g,net.minecraft.resources.Identifier dot,double end,double width,double y,double height,int color) {
        int d=Menu.DOT,edge=Menu.DOT_EDGE,half=d/2;
        float scale=(float)width/(d-2*edge);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)(end-width),(float)y).scale(scale,scale).translate(-edge,-edge);
        g.blit(RenderPipelines.GUI_TEXTURED,dot,0,0,0f,0f,d,half,d,half,d,d,color);
        float middle=(float)(height/scale)-(d-2*edge);
        pose.translate(0,half);
        pose.pushMatrix();
        pose.scale(1,middle);
        g.blit(RenderPipelines.GUI_TEXTURED,dot,0,0,0f,half-.5f,d,1,d,1,d,d,color);
        pose.popMatrix();
        pose.translate(0,middle);
        g.blit(RenderPipelines.GUI_TEXTURED,dot,0,0,0f,half,d,half,d,half,d,d,color);
        pose.popMatrix();
    }

    /** The stars around the drawing on a card. They drift and twinkle like the ones in the Studio. */
    private void drawStars(GuiGraphicsExtractor g,int row,int from,int to,int opacity,long now) {
        var star=textures.studioStar();
        if (star==null) return;
        double seconds=now*1e-9%10000,room=search.stageHeight(),span=140,start=MenuSearch.ROW_X+search.rowWidth()-StudioCard.ART-span*.5;
        int rgb=style.light()?0xffffff:StudioPanel.card(1);
        for (int k=0;k<8;k++) {
            double seed=(row*9+k)*.6180339887%1,other=(row*9+k)*.7548776662%1;
            double along=(seed+seconds*(.010+.012*other))%1;
            double shine=.5+.5*Math.sin(seconds*(1.1+1.7*other)+seed*40),ends=Math.min(1,Math.min(along,1-along)*7);
            int alpha=(int)Math.round(opacity*ends*(.18+.82*shine*shine));
            if (alpha<=2) continue;
            int size=(int)Math.round(6+11*other*other);
            int color=k%3==0?0xffffff:rgb;
            double x=start+span*along-size*.5,y=MenuSearch.STAGE_INSET+room*(.12+.76*((seed*5.3+other)%1))-size*.5;
            if (y<from || y+size>to) continue;
            g.pose().pushMatrix();
            g.pose().translate((float)x,(float)(y-from));
            g.blit(RenderPipelines.GUI_TEXTURED,star,0,0,0f,0f,size,size,size,size,size,size,alpha<<24|color);
            g.pose().popMatrix();
        }
    }

    private void drawIcon(GuiGraphicsExtractor graphics,int color) {
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.rotateAbout((float)icons.theme(transition!=null?transition.icon():style.light()?1:0),Menu.THEME_X,Menu.THEME_Y);
        graphics.blit(RenderPipelines.GUI_TEXTURED,textures.icon.id,Menu.THEME_X-40,Menu.THEME_Y-40,
                0f,0f,80,80,80,80,80,80,color);
        pose.popMatrix();
    }

    private void advanceFriends(long now,boolean free,double ms) {
        var atlas=textures.friendsAtlas();
        if (friendsPage==null || friendsPage.atlas!=atlas) friendsPage=new FriendsPage(atlas);
        if (PageMotion.clock(ms,opening)<=0) return;
        friendsPage.advance(now,free?(mouseX-x)*Menu.WIDTH/w:HomePage.AWAY,free?(mouseY-y)*Menu.HEIGHT/h:HomePage.AWAY);
        // A sign-in can open the line for the nickname without a click.
        syncFriendsInput();
    }
    /** The cards of one theme, all of them or only inside the circle around the button of the theme. */
    private void drawFriends(GuiGraphicsExtractor g,Appearance look,boolean free,double circle) {
        if (friendsPage==null || !friendsPage.ready()) return;
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        double unit=pose.m00()*minecraft.getWindow().getGuiScale();
        minecraft.gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                friendsPage.draw(pose,friendsPage.pictures(style,unit),look,circle,shell.opacity(),unit));
        aim(pose,free);
        if (circle>0) icons.circle(circle);
        friendsPage.icons(icons);
        icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
        pose.popMatrix();
    }
    private void advanceShaders(long now,boolean free,double ms) {
        var atlas=textures.friendsAtlas();
        if (shaderPage==null || shaderPage.atlas!=atlas) shaderPage=new ShaderPage(atlas);
        if (PageMotion.clock(ms,opening)<=0) return;
        var window=minecraft.getWindow();
        var held=ShaderLab.hovering;
        if (held!=null) shaderPage.aim((held[0]*width/window.getScreenWidth()-x)*Menu.WIDTH/w,(held[1]*height/window.getScreenHeight()-y)*Menu.HEIGHT/h);
        shaderPage.advance(now,free?(mouseX-x)*Menu.WIDTH/w:HomePage.AWAY,free?(mouseY-y)*Menu.HEIGHT/h:HomePage.AWAY,
                (double)w/Menu.WIDTH*window.getGuiScale(),(double)window.getWidth()/window.getHeight());
    }
    private void drawShaders(GuiGraphicsExtractor g,Appearance look,boolean free,double circle) {
        if (shaderPage==null || !shaderPage.ready()) return;
        var pose=g.pose();
        var shell=motion.shell();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        double unit=pose.m00()*minecraft.getWindow().getGuiScale();
        minecraft.gameRenderer.gameRenderState().guiRenderState.addGuiElement(shaderPage.draw(pose,shaderPage.pictures(),look,circle,shell.opacity(),unit));
        aim(pose,free);
        if (circle>0) icons.circle(circle);
        shaderPage.icons(icons);
        icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
        pose.popMatrix();
    }
    /** The links fade out where the list goes on, and a bar shows how far it is scrolled. */
    private void drawNavigation(GuiGraphicsExtractor g,double ms) {
        int alpha=(int)Math.round(255*motion.shell().opacity()*Math.clamp(opening?ms/200:1,0.,1.)),ground=style.light()?0xfafafd:0x0e0e0e;
        int top=Navigation.listTop(),bottom=Navigation.listBottom(),soft=Navigation.SOFT;
        int before=(int)Math.round(alpha*Math.clamp(navigation.between()*4,0.,1.)),after=(int)Math.round(alpha*Math.min(1,(Navigation.range()-navigation.scrolled())/(double)soft));
        if (before>0) g.fillGradient(9,top,Menu.SIDE-22,top+soft,before<<24|ground,ground);
        if (after>0) g.fillGradient(9,bottom-soft,Menu.SIDE-22,bottom,ground,after<<24|ground);
        var dot=textures.dot();
        if (dot==null) return;
        double wide=navigation.barWidth();
        capsule(g,dot,Navigation.BAR_END,wide,navigation.barTop(),navigation.barHeight(),alpha<<24|(style.light()?0xe4e7ef:0x1b1b1b));
        capsule(g,dot,Navigation.BAR_END,wide,navigation.thumbTop(),navigation.thumbHeight(),
                alpha<<24|Wings.mix(style.light()?0xaeb6c9:0x4a4a4f,style.visibleAccent(),navigation.barHeat()));
    }
    /** Small things turn when the circle reaches them. */
    private Appearance dotStyle(int left,int top) {
        if (transition==null) return style;
        return style.withLight(Math.hypot(left-Menu.THEME_X,top-Menu.THEME_Y)<transition.radius()?!transition.startedLight:transition.startedLight);
    }
    /** A dot beside Friends in the sidebar while a message or a request waits there. */
    private void drawFriendsDot(GuiGraphicsExtractor g,double ms) {
        if (Friends.waitingFor()==0) return;
        var dot=textures.dot();
        if (dot==null) return;
        var shell=motion.shell();
        int alpha=(int)Math.round(255*shell.opacity()*Math.clamp((PageMotion.clock(ms,opening)-120)/200,0.,1.));
        if (alpha<=0) return;
        var link=Menu.linkBounds(Menu.FRIENDS);
        link.y=navigation.top(Menu.FRIENDS);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(shell.x(),shell.y()).scale(shell.zoom(),shell.zoom());
        g.blit(RenderPipelines.GUI_TEXTURED,dot,link.x+link.width-40,link.y+link.height/2-7,0f,0f,14,14,14,14,alpha<<24|dotStyle(link.x+link.width-33,link.y+link.height/2).visibleAccent());
        pose.popMatrix();
    }

    private void drawPage(GuiGraphicsExtractor graphics,MenuTextures.Palette palette,double ms) {
        var pose=graphics.pose();
        if (ms>=PageMotion.duration(page,opening) && PageMotion.list(page)
                && !scale.moving() && transition==null && stats.settled()) {
            motion.settled(page);
            var backdrop=TrackerGlass.menu(pose,palette.background.slot.setup());
            if (settled==null || !settled.matches(page,palette,pose,backdrop,navigation))
                settled=new SettledPage(page,palette,pose,navigation,backdrop);
            var gui=minecraft.gameRenderer.gameRenderState().guiRenderState;
            gui.addGuiElement(settled.shell);
            drawHover(graphics,255);
            settled.draw(gui,stats);
            if (Menu.hasBack(page)) motion.back((surface,srcY,height,left,top,zoom,opacity) ->
                    drawSlice(graphics,palette,surface,srcY,height,left,top,zoom,opacity),page,0,1);
            TitleMark.draw(pose,textures.title(),style,1,0);
            drawIcon(graphics,-1);
            settled.icons(icons);
            fadeOldTexts(graphics);
            icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
            return;
        }
        motion.paint((surface,srcY,height,left,top,zoom,opacity) -> {
            if (surface!=PageMotion.Surface.SHELL) {
                drawSlice(graphics,palette,surface,srcY,height,left,top,zoom,opacity);
                return;
            }
            int alpha=(int)Math.round(opacity*255);
            if (alpha==0) return;
            int color=(alpha<<24)|0xffffff;
            icons.add(surface,palette,srcY,height,left,top,zoom,opacity);
            pose.pushMatrix();
            pose.translate((float)left,(float)top).scale((float)zoom,(float)zoom);
            {
                var setup=TrackerGlass.menu(pose,palette.background.slot.setup());
                minecraft.gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                        TrackerGlass.menuPipeline(setup),setup,new Matrix3x2f(pose),
                        0,0,Menu.WIDTH,Menu.HEIGHT,0,1,0,1,TrackerGlass.menuColor(setup,color),null));
                TitleMark.draw(pose,textures.title(),transition==null?style:style.withLight(transition.startedLight),opacity,0);
                if (transition==null) drawIcon(graphics,color);
                drawHover(graphics,alpha);
            }
            pose.popMatrix();
        },page,ms,direction,opening,navigation,stats);
        fadeOldTexts(graphics);
        icons.submit(pose,Menu.WIDTH,Menu.HEIGHT);
    }
    // Three small widgets in the window for all widgets.
    private double merged=-1;
    private long mergedAt;
    private IconLayer.Icon[][] examples;
    private boolean examplesLight;
    private final IconStage.Clock[] exampleClocks={new IconStage.Clock(.3),new IconStage.Clock(.45),new IconStage.Clock(.6)};
    private static IconLayer.Icon example(MenuIcon icon,float x,float y,float size,int ink) {
        return new IconLayer.Icon(icon,x,y,size/24,size/24,ink,1,null,x-size,y-size,x+size,y+size);
    }

    /** They flow together or part when their setting changes. */
    private void advanceWidgets() {
        long now=System.nanoTime();
        double dt=Math.clamp((now-mergedAt)*1e-9,0,.05);
        mergedAt=now;
        int target=HudSettings.merge()?1:0;
        merged=merged<0?target:merged<target?Math.min(target,merged+dt/.55):Math.max(target,merged-dt/.5);
    }
    private void drawWidgets(GuiGraphicsExtractor g,double opacity,boolean light) {
        advanceWidgets();
        if (examples==null || examplesLight!=light) {
            examplesLight=light;
            int ink=light?0x555764:0xd2d2d8;
            examples=new IconLayer.Icon[][]{{example(MenuIcon.MINIMAP,62,62,62,ink)},
                    {example(MenuIcon.MUSIC,42,36,36,ink),example(MenuIcon.HEART,112,36,31,ink),example(MenuIcon.CLOCK,182,36,31,ink),example(MenuIcon.BARS,254,36,35,ink)},
                    {example(MenuIcon.ARMOR,38,26,29,ink),example(MenuIcon.SWORDS,88,26,29,ink),example(MenuIcon.POTION,138,26,29,ink)}};
        }
        g.nextStratum();
        HudMerge.demo(g.pose(),merged,opacity,light);
        g.nextStratum();
        double close=HudLinks.closes(merged);
        for (int i=0;i<examples.length;i++) icons.add(exampleClocks[i],examples[i],0,0,(int)HudMerge.demoW(i),(int)HudMerge.demoH(i),
                HudMerge.demoX(i,close),HudMerge.demoY(i,close),1,opacity);
        icons.submit(g.pose(),HudMerge.DEMO_W,HudMerge.DEMO_H);
    }

    /** A part of a surface with its icons, which come with the next submit. */
    private void drawSlice(GuiGraphicsExtractor graphics,MenuTextures.Palette palette,PageMotion.Surface surface,int srcY,int height,
                           double left,double top,double zoom,double opacity) {
        int alpha=(int)Math.round(opacity*255);
        if (alpha==0) return;
        icons.add(surface,palette,srcY,height,left,top,zoom,opacity);
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.translate((float)left,(float)top).scale((float)zoom,(float)zoom);
        graphics.blit(RenderPipelines.GUI_TEXTURED,palette.get(surface).id,0,0,0f,(float)srcY,
                surface.width,height,surface.width,height,surface.width,surface.height,alpha<<24|0xffffff);
        pose.popMatrix();
    }

    private void drawHover(GuiGraphicsExtractor graphics,int alpha) {
        boolean light=transition==null?style.light():transition.startedLight;
        int tint=light?0xe8ebf3:0x181818;
        for (int i=0;i<Menu.LINK_COUNT;i++) {
            int fade=(int)Math.round(alpha*navigation.hoverOpacity(i));
            if (fade==0) continue;
            var r=Menu.linkBounds(i);
            // A link at the edge of the list is cut there.
            int top=navigation.top(i),above=0,height=r.height;
            if (!Menu.pinned(i)) {
                above=Math.max(0,Navigation.listTop()-top);
                height-=above+Math.max(0,top+r.height-Navigation.listBottom());
                if (height<=0) continue;
            }
            graphics.blit(RenderPipelines.GUI_TEXTURED,textures.hover(i),r.x,top+above,
                    0f,(float)above,r.width,height,r.width,height,r.width,r.height,(fade<<24)|tint);
        }
    }

    private boolean swingWindow() { return tracker.isOpen() && tracker.swings(); }
    private double swingX(MouseButtonEvent e) { return ((e.x()-x)*Menu.WIDTH/w-tracker.left())/tracker.zoom(); }
    private double swingY(MouseButtonEvent e) { return ((e.y()-y)*Menu.HEIGHT/h-tracker.top())/tracker.zoom(); }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        if(swingWindow()) { Panels.HANDS_3D.editor.scroll(vertical,tracker.hover);return true; }
        if (closing==null && tracker.isOpen() && tracker.wheel((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,vertical)) return true;
        if (configsOpen()) return true;
        if (closing==null && search.coversLinks() && overResults((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h)) {
            search.wheel(vertical);
            return true;
        }
        if (storm!=null) return true;
        if (closing==null && !search.coversLinks() && !keyboard.visible() && !picker.open && Navigation.over((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h)) {
            navigation.wheel(vertical);
            return true;
        }
        if (page==Menu.FRIENDS && closing==null && friendsPage!=null) {
            friendsPage.wheel((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,vertical);
            return true;
        }
        if (page==Menu.SHADERS && closing==null && shaderPage!=null) {
            shaderPage.wheel((mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h,vertical);
            return true;
        }
        if (page==Menu.TOTEMS && totems!=null && closing==null && !keyboard.visible()) {
            totems.wheel(vertical,(mx-x)*Menu.WIDTH/w,(my-y)*Menu.HEIGHT/h);
            return true;
        }
        if (page==Menu.STUDIO && (studio!=null || kills!=null || emotes!=null) && closing==null && !keyboard.visible()) {
            double px=(mx-x)*Menu.WIDTH/w,py=(my-y)*Menu.HEIGHT/h;
            if (kills!=null) {
                if (tracker.contains(px,py) || picker.hit(px,py)!=-1 || kills.hit(px,py)<0) return super.mouseScrolled(mx,my,horizontal,vertical);
                kills.zoom(vertical,px,py);
                return true;
            }
            if (emotes!=null) {
                if (tracker.contains(px,py) || picker.hit(px,py)!=-1 || emotes.hit(px,py)!=EmoteStudio.STAGE) return super.mouseScrolled(mx,my,horizontal,vertical);
                emotes.zoom(vertical);
                return true;
            }
            if (!tracker.contains(px,py) && picker.hit(px,py)==-1 && studio.hit(px,py)>=0) {
                studio.zoom(vertical,px,py);
                return true;
            }
        }
        if (tracker.visible() && (tracker.minimap() || tracker.aurora() || tracker.playerEffect() || tracker.fog() || tracker.outline() || tracker.arrows() || tracker.uiSounds() || tracker.widgets() || tracker.nametag() || tracker.targetEsp() || tracker.zoomWidget() || tracker.fullbright() || tracker.motionBlur() || tracker.fakePlayer() || tracker.spawnerZone() || tracker.beaconRange() || tracker.maceHelper() || tracker.panel()!=null)) {
            if (!picker.open && vertical!=0) tracker.fineStep(vertical>0?1:-1);
            return true;
        }
        if (tracker.visible() && tracker.potions()) {
            if (vertical!=0) tracker.preview.turn(vertical<0?1:-1);
            return true;
        }
        return super.mouseScrolled(mx,my,horizontal,vertical);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
        if(swingWindow()) {
            if(event.button()!=InputConstants.MOUSE_BUTTON_LEFT) return true;
            double px=swingX(event),py=swingY(event);
            var editor=Panels.HANDS_3D.editor;
            int id=editor.hit(px,py);
            if(id==SwingEditor.CLOSE || px<0 || py<0 || px>SwingEditor.W || py>SwingEditor.H) tracker.hide();
            else if(id==TrackerDialog.MOVE) tracker.click((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            else editor.press(id,px,py,event.hasShiftDown());
            return true;
        }
        if (closing!=null) return true;
        if (event.button()==InputConstants.MOUSE_BUTTON_RIGHT && !picker.open && tracker.isOpen() && tracker.erase((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h)) return true;
        if (event.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        highlighted=null;
        double px=(event.x()-x)*Menu.WIDTH/w, py=(event.y()-y)*Menu.HEIGHT/h;
        if (page==Menu.SETTINGS && transition==null && !picker.open && !tracker.visible() && !keyboard.visible() && LanguageCard.hit(px,py)>=0) {
            blurSearch();
            chooseLanguage(LanguageCard.hit(px,py));
            return true;
        }
        // The letters land first.
        if (storm!=null) return true;
        // The model can be turned while a color is being chosen.
        if (picker.open && !(page==Menu.STUDIO && picker.hit(px,py)==-1 && !tracker.contains(px,py))) {
            settingsClick(event.x(),event.y());
            return true;
        }
        if (tracker.visible() && overPanel(px,py)) {
            tracker.click(px,py);
            return true;
        }
        if (keyboard.visible()) {
            keyboard.click(px,py);
            return true;
        }
        if (MenuSearch.field(px,py)) {
            long now=System.nanoTime();
            if (search.focused && px>=Menu.SLASH_X-4 && !search.query.isEmpty()) {
                search.anchor=0;
                search.caret=search.query.length();
                search.insert("",now);
            } else {
                focusSearch(now);
                if (doubleClick) { search.anchor=0; search.caret=search.query.length(); }
            }
            return true;
        }
        if (search.overBar(px,py)) {
            search.grab(py);
            return true;
        }
        if (search.coversLinks() && overResults(px,py)) {
            int i=search.hit(px,py);
            if (i>=0) openResult(i);
            else blurSearch();
            return true;
        }
        blurSearch();
        if (!search.coversLinks() && navigation.overBar(px,py)) {
            navigation.grab(py);
            return true;
        }
        if (page==Menu.FRIENDS && px>=Studio.X && py>=Studio.Y) {
            if (friendsPage!=null && transition==null) friendsPage.press(px,py,doubleClick);
            syncFriendsInput();
            return true;
        }
        if (page==Menu.SHADERS && px>=Studio.X && py>=Studio.Y) {
            if (shaderPage!=null && transition==null) shaderPage.press(px,py,doubleClick);
            return true;
        }
        if (page==Menu.HUB && hub!=null && transition==null && hub.press(px,py)) return true;
        if ((page==Menu.STUDIO || page==Menu.TOTEMS) && KillStudio.Pages.hit(px,py)>=0) {
            showStudioTab(KillStudio.Pages.hit(px,py));
            return true;
        }
        if (page==Menu.TOTEMS && totems!=null && transition==null && totems.press(px,py)) return true;
        if (page==Menu.STUDIO && kills!=null && studioPage==KillStudio.page && kills.press(px,py)) {
            // Two quick blows are no wish for another camera.
            if (doubleClick && kills.hover==KillStudio.STAGE && !kills.onTarget()) kills.front();
            return true;
        }
        if (page==Menu.STUDIO && emotes!=null && studioPage==KillStudio.page && emotes.press(px,py)) {
            if (doubleClick && emotes.hit(px,py)==EmoteStudio.STAGE) emotes.front();
            return true;
        }
        if (page==Menu.STUDIO && studio!=null && studioPage==KillStudio.page && studio.press(px,py)) {
            if (doubleClick && studio.hit(px,py)==Studio.STAGE) studio.front();
            return true;
        }
        if (picker.open) finishPicker();
        if (settingsClick(event.x(),event.y())) return true;
        if (Menu.overBack(page,px,py)) {
            back();
            return true;
        }
        pressed = page==Menu.HOME?HomePage.hit(px,py):-1;
        if (pressed>=0) return true;
        int target = link(event.x(),event.y());
        if (target < 0) return false;
        select(linked(target));
        return true;
    }

    private int controlAt(double px,double py) {
        if (page==Menu.SETTINGS && motion.overShortcut(textures.palette(style.light()).shortcutBounds,px,py))
            return Menu.SHORTCUT;
        return Menu.controlAt(page,px,py);
    }

    private boolean settingsClick(double mx,double my) {
        double px = (mx-x)*Menu.WIDTH/w;
        double py = (my-y)*Menu.HEIGHT/h;
        int control = controlAt(px,py);
        if (picker.open) {
            int point=picker.hit(px,py);
            if (point!=-1) {
                if (point>=0 && point<=3) focusPicker(point);
                else {
                    focusPicker(-1);
                    switch(point) {
                        case ColorPicker.MOVE -> picker.beginMove(px,py);
                        case ColorPicker.ORIGINAL -> picker.setRgb(picker.original);
                        case ColorPicker.SV, ColorPicker.HUE -> {
                            picker.drag=point;
                            picker.dragTo(px,py);
                        }
                        case ColorPicker.RESET -> picker.setRgb(picker.defaultColor(tracker));
                        case ColorPicker.COPY -> minecraft.keyboardHandler.setClipboard("#%06X".formatted(picker.rgb));
                        case ColorPicker.CLOSE -> finishPicker();
                    }
                    if (picker.open) applyPickedColor();
                }
                return true;
            }
            finishPicker();
            return true;
        }
        if (control<0) return false;
        if (control==Menu.THEME_BUTTON) {
            UiSounds.play(UiSounds.Kind.OPEN);
            picker.progress=0;
            if (transition==null) {
                transition = new ThemeTransition(style.light());
                if (shot!=null) shot.close();
                shot=ThemeShot.capture(minecraft,new Matrix3x2f().translate((float)x,(float)y).scale((float)w/Menu.WIDTH,(float)h/Menu.HEIGHT),
                        tracker,trackerTop,search.visible() || Navigation.range()>0);
            }
            style = style.withLight(!style.light());
            style.save(preferences);
            return true;
        }
        if (control==Menu.CONFIGS) {
            configs("");
            return true;
        }
        if (Menu.widgetPage(page)) {
            pressed=control;
            return true;
        }
        if (page!=Menu.SETTINGS) return false;
        if (control==Menu.BLUR || control==Menu.BLUR_LESS || control==Menu.BLUR_MORE
                || control==Menu.OPACITY || control==Menu.OPACITY_LESS || control==Menu.OPACITY_MORE) {
            editingOpacity=control==Menu.OPACITY || control==Menu.OPACITY_LESS || control==Menu.OPACITY_MORE;
            transition=null;
            if (control==Menu.BLUR || control==Menu.OPACITY) {
                draggingGlass=true;
                dragGlass(px);
            } else {
                int delta=control==Menu.BLUR_MORE || control==Menu.OPACITY_MORE?1:-1;
                if (editingOpacity) HudSettings.menuOpacity(HudSettings.menuOpacity()+delta);
                else HudSettings.blur(HudSettings.blur()+delta);
                HudSettings.save();
            }
            return true;
        }
        if (control==Menu.SHORTCUT) {
            transition=null;
            picker.progress=0;
            pressed=-1;
            keyboard.show(MenuKey.current());
            keyboard.anchor(textures.palette(style.light()).shortcutBounds,motion.shortcutTop());
            return true;
        } else if (control==Menu.PALETTE) {
            transition = null;
            picker.show(style.accent());
            return true;
        } else if (control==Menu.TITLE_VIOLET || control==Menu.TITLE_ACCENT) {
            transition = null;
            boolean accent=control==Menu.TITLE_ACCENT;
            if (HudSettings.titleAccent()!=accent) {
                TitleMark.accent(accent);
                HudSettings.save();
                UiSounds.play(UiSounds.Kind.TAB);
            }
            return true;
        } else if (control==Menu.ACCOUNT) {
            tracker.show(TrackerDialog.Widget.ACCOUNT_SWITCHER);
            return true;
        } else if (control==Menu.WIDGETS) {
            tracker.show(TrackerDialog.Widget.WIDGETS);
            return true;
        } else if (control==Menu.UI_SOUNDS) {
            transition = null;
            tracker.show(TrackerDialog.Widget.UI_SOUNDS);
            return true;
        } else if (control==Menu.SMALLER || control==Menu.LARGER) {
            stepScale(control==Menu.LARGER?1:-1);
            return true;
        } else if (control==Menu.SIZE_CONTROL) {
            transition = null;
            scale.begin(px,System.nanoTime());
            return true;
        }
        return false;
    }

    private void stepScale(int delta) {
        var next=style.withSize(style.size()+delta);
        if (next.size()==style.size()) return;
        transition=null;
        style=next;
        scale.aim(next.size(),System.nanoTime());
        style.save(preferences);
    }

    private void applyPickedColor() {
        if (picker.panelColor() && (tracker.outline() || tracker.arrows() || tracker.pearl() || tracker.crosshair() || tracker.targetEsp() || tracker.beaconRange() || tracker.enchantHelper() || tracker.panel()!=null)) {
            int value=picker.rgb==picker.original?picker.originalCustom:picker.rgb;
            if (tracker.customColor()!=value) {
                tracker.customColor(value);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.fog()) {
            if (FogPanel.colors[picker.stop]!=picker.rgb) {
                FogPanel.colors[picker.stop]=picker.rgb;
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.jumpPulse()) {
            if (JumpPulse.color(picker.stop)!=picker.rgb) {
                JumpPulse.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.constellations()) {
            if (Constellations.color(picker.stop)!=picker.rgb) {
                Constellations.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.shatter()) {
            if (Shatter.color(picker.stop)!=picker.rgb) {
                Shatter.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.capes()) {
            if (Capes.color(picker.stop)!=picker.rgb) {
                Capes.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
                HudSettings.save();
            }
        } else if (picker.panelColor() && tracker.wings()) {
            if (Wings.color(picker.stop)!=picker.rgb) {
                Wings.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.studio()) {
            if (StudioPanel.color(picker.stop)!=picker.rgb) {
                StudioPanel.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor() && tracker.auras()) {
            if (Auras.color(picker.stop)!=picker.rgb) {
                Auras.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.panelColor()) {
            if (Trails.color(picker.stop)!=picker.rgb) {
                Trails.color(picker.stop,picker.rgb);
                tracker.worldRevision++;
            }
        } else if (picker.accent()) style=style.withAccent(picker.rgb);
        else if (picker.stop>=0) {
            if (Aurora.colors[picker.stop]!=picker.rgb) {
                Aurora.colors[picker.stop]=picker.rgb;
                tracker.worldRevision++;
            }
        } else if (picker.target.color!=picker.rgb) {
            picker.target.color=picker.rgb;
            tracker.worldRevision++;
        }
        if (picker.drag<0) savePickedColor();
    }

    private void savePickedColor() {
        if (picker.rgb==picker.savedRgb) return;
        if (picker.accent()) style.save(preferences);
        else HudSettings.save();
        picker.savedRgb=picker.rgb;
    }

    private void focusPicker(int field) {
        if ((picker.field>=0)!=(field>=0)) minecraft.onTextInputFocusChange(this,field>=0);
        picker.focus(field);
    }

    private void finishPicker() {
        if (!picker.open) return;
        if (picker.field>=0) focusPicker(-1);
        savePickedColor();
        picker.hide();
    }

    private void finishResize() {
        tracker.finish();
        if (draggingGlass) {
            draggingGlass=false;
            HudSettings.save();
        }
        if (!scale.dragging()) return;
        int size=scale.release(System.nanoTime());
        if (size==style.size()) return;
        style=style.withSize(size);
        style.save(preferences);
    }

    private static boolean overResults(double px,double py) {
        return px>=0 && px<=Menu.SIDE && py>=MenuSearch.TOP && py<Menu.STUDIO_Y;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy) {
        if(swingWindow()) {
            if(tracker.movingSwing()) tracker.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            else Panels.HANDS_3D.editor.move(swingX(event),swingY(event),event.hasShiftDown());
            return true;
        }
        if (closing!=null) return true;
        if (search.grabbed()) {
            search.drag((event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (navigation.grabbed()) {
            navigation.drag((event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (keyboard.visible()) {
            if (event.button()==InputConstants.MOUSE_BUTTON_LEFT)
                keyboard.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (picker.drag>=0 && event.button()==InputConstants.MOUSE_BUTTON_LEFT) {
            picker.dragTo((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            applyPickedColor();
            return true;
        }
        if (event.button()!=InputConstants.MOUSE_BUTTON_LEFT && !tracker.erasing()) return false;
        if (totems!=null && totems.dragging()) {
            totems.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (studio!=null && studio.dragging()) {
            studio.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (kills!=null && kills.dragging()) {
            kills.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (emotes!=null && emotes.dragging()) {
            emotes.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (tracker.visible()) {
            tracker.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (draggingGlass) {
            dragGlass((event.x()-x)*Menu.WIDTH/w);
            return true;
        }
        if (page==Menu.FRIENDS && friendsPage!=null) friendsPage.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
        if (page==Menu.SHADERS && shaderPage!=null) shaderPage.drag((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h,event.hasShiftDown());
        if (!scale.dragging()) return false;
        scale.drag((event.x()-x)*Menu.WIDTH/w,System.nanoTime());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if(swingWindow()) { tracker.finish();Panels.HANDS_3D.editor.release();return true; }
        if (closing!=null) return true;
        if (search.grabbed()) {
            search.letGo();
            return true;
        }
        if (navigation.grabbed()) {
            navigation.letGo();
            return true;
        }
        if (keyboard.visible()) {
            if (event.button()==InputConstants.MOUSE_BUTTON_LEFT)
                keyboard.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            return true;
        }
        if (event.button()!=InputConstants.MOUSE_BUTTON_LEFT && !tracker.erasing()) return false;
        if (picker.drag>=0) {
            if (picker.drag==ColorPicker.MOVE)
                picker.dragTo((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            picker.drag=-1;
            savePickedColor();
            return true;
        }
        if (page==Menu.HUB && hub!=null) {
            int card=hub.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
            if (card>=0) {
                hub.enter(card);
                UiSounds.play(UiSounds.Kind.OPEN);
                return true;
            }
        }
        if (totems!=null && totems.dragging()) {
            totemAction(totems.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h));
            return true;
        }
        if (studio!=null && studio.dragging()) {
            double px=(event.x()-x)*Menu.WIDTH/w,py=(event.y()-y)*Menu.HEIGHT/h;
            studioAction(studio.release(px,py));
            return true;
        }
        if (kills!=null && kills.dragging()) {
            killAction(kills.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h));
            return true;
        }
        if (emotes!=null && emotes.dragging()) {
            emoteAction(emotes.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h));
            return true;
        }
        if (tracker.visible()) {
            if (picker.open) return true;
            if (tracker.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h)) {
                HudSettings.style(style);
                minecraft.gui.setScreen(new EnemyEditor(this,tracker.widget()));
            } else if (tracker.pickColor) {
                tracker.pickColor=false;
                if (tracker.outline() || tracker.arrows() || tracker.crosshair() || tracker.targetEsp() || tracker.beaconRange() || tracker.enchantHelper() || tracker.panel()!=null) HudSettings.style(style);
                picker.showFor(tracker,tracker.colorStop);
                if (page==Menu.STUDIO) picker.over(tracker);
            }
            return true;
        }
        if (draggingGlass) {
            dragGlass((event.x()-x)*Menu.WIDTH/w);
            finishResize();
            return true;
        }
        if (scale.dragging()) {
            double px=(event.x()-x)*Menu.WIDTH/w;
            scale.drag(px,System.nanoTime());
            finishResize();
            return true;
        }
        if (page==Menu.FRIENDS && friendsPage!=null) {
            friendsPage.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h,minecraft);
            syncFriendsInput();
        }
        if (page==Menu.SHADERS && shaderPage!=null) shaderPage.release((event.x()-x)*Menu.WIDTH/w,(event.y()-y)*Menu.HEIGHT/h);
        if (pressed<0) return false;
        int action=pressed;
        pressed=-1;
        double px=(event.x()-x)*Menu.WIDTH/w,py=(event.y()-y)*Menu.HEIGHT/h;
        if (page==Menu.HOME) {
            if (action==HomePage.hit(px,py)) homeAction(action);
        } else if (Menu.widgetPage(page) && action==controlAt(px,py)) {
            int index=Menu.switchIndex(action);
            if (index>=0) switchFeature(page,index);
            else {
                var widget=Menu.gearTarget(page,action);
                if (widget!=null) tracker.show(widget);
            }
        }
        return true;
    }

    /** Turns the feature of a card on or off. */
    private void switchFeature(int page,int index) {
        if (ServerPolicy.refuses(Menu.featureWidget(page,index))) return;
        var toggle=switches(page)[index];
        toggle.flip();
        boolean on=toggle.isOn();
        var panels=Panels.on(page);
        int own=index-(Menu.rowCount(page)-panels.length);
        if (own>=0) {
            panels[own].enabled=on;
            panels[own].switched();
        } else switch(page) {
            case Menu.FIRST_PERSON -> {
                switch(index) {
                    case 1 -> ArrowPanel.enabled=on;
                    case 2 -> CrosshairHud.enabled=on;
                    case 3 -> Zoom.enabled=on;
                    case 4 -> Freelook.enabled=on;
                    default -> BlockOutline.enabled=on;
                }
            }
            case Menu.PLAYERS -> NameTagHud.enabled=on;
            case Menu.COMBAT -> {
                switch(index) {
                    case 1 -> PearlHelper.enabled=on;
                    case 2 -> TargetEsp.enabled=on;
                    case 3 -> FakePlayer.enabled=on;
                    case 4 -> MaceHelper.enabled=on;
                    default -> HudSettings.enabled(on);
                }
            }
            case Menu.HUD -> {
                switch(index) {
                    case 1 -> HudSettings.armor(on);
                    case 2 -> PotionHud.enabled=on;
                    case 3 -> Minimap.enabled=on;
                    case 4 -> WatermarkHud.enabled=on;
                    case 5 -> SmoothUi.enabled=on;
                    case 6 -> NotificationsHud.enabled=on;
                    case 7 -> MediaHud.enabled=on;
                    case 8 -> EnchantHelper.enabled=on;
                    default -> HudSettings.inventory(on);
                }
            }
            default -> Menu.worldSwitch(index,on);
        }
        NotificationsHud.module(Menu.featureName(page,index),on);
        UiSounds.play(on?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
        HudSettings.save();
    }

    private void select(int next) {
        dropStorm();
        next=Menu.pageFor(next);
        if (page==next) return;
        UiSounds.play(UiSounds.Kind.TAB);
        motion.retarget(page,next);
        highlighted=null;
        finishPicker();
        picker.progress=0;
        if (page==Menu.STUDIO) {
            tracker.dismiss();
            following=null;
            studio=null;
            emotes=null;
            leaveKills();
        }
        entrance=null;
        boolean within=Menu.studioPage(next) && Menu.studioPage(page);
        direction=within?next==Menu.HUB?-1:1:Menu.linkBounds(Menu.pageLink(next)).y>Menu.linkBounds(Menu.pageLink(page)).y?1:-1;
        behind=within?page:-1;
        if (next==Menu.HUB) {
            // A card that was still opening closes from where it is.
            if (hub!=null && within) hub.leave();
            else hub=new StudioHub(page==Menu.TOTEMS?StudioHub.TOTEMS:page==Menu.STUDIO?studioPage:-1);
        } else if (page!=Menu.HUB) hub=null;
        opening=false;
        openedAt=0;
        pressed = -1;
        page = next;
        if (page!=Menu.FRIENDS) Friends.get().blur();
        friendsPage=null;
        shaderPage=null;
        leaveTotems();
        syncFriendsInput();
        // Its cards come in anew every time.
        if (page==Menu.HOME) home=null;
        navigation.select(page);
        hint.clear();
        lastFrame = 0;
        textures.invalidateSwitches();
        for (Toggle widget:combatToggles) widget.settle();
        for(var toggle:playerToggles) toggle.settle();
        for(var toggle:helperToggles) toggle.settle();
        for(var toggle:firstToggles) toggle.settle();
        for(var toggle:studioToggles) toggle.settle();
        for (var toggle:killToggles) toggle.settle();
        for (var toggle:emoteToggles) toggle.settle();
        for (Toggle widget:hudToggles) widget.settle();
        for (Toggle toggle : toggles) toggle.settle();
    }

    /** The way back in the title. Visuals begins with World, so there the page only comes in anew. */
    private void back() {
        if (page==Menu.STUDIO || page==Menu.TOTEMS) {
            select(Menu.HUB);
            return;
        }
        if (page!=Menu.VISUALS) {
            select(Menu.VISUALS);
            return;
        }
        UiSounds.play(UiSounds.Kind.TAB);
        motion.retarget(page,page);
        direction=-1;
        opening=false;
        openedAt=0;
        hint.clear();
    }

    private void focusSearch(long now) {
        highlighted=null;
        finishPicker();
        picker.progress=0;
        pressed=-1;
        if (!search.focused) {
            Friends.get().blur();
            syncFriendsInput();
            updateSearchArea();
            minecraft.onTextInputFocusChange(this,true);
        }
        search.focus(now);
    }

    /** The game sends letters only while somebody has asked for them. A line in a settings window asks here. */
    private void syncPanelInput() {
        boolean writes=Panel.focused!=null;
        if (panelInput==writes) return;
        panelInput=writes;
        if (writes) {
            var place=tracker.typing();
            minecraft.textInputManager().setTextInputArea((int)(x+place[0]*w/Menu.WIDTH),(int)(y+place[1]*h/Menu.HEIGHT),
                    (int)Math.ceil(x+place[2]*w/Menu.WIDTH),(int)Math.ceil(y+place[3]*h/Menu.HEIGHT));
        }
        // The same click may have opened another line.
        minecraft.onTextInputFocusChange(this,writes || search.focused || friendsInput!=null || picker.open && picker.field>=0);
    }

    /** Somebody looks for a setting of a shader. */
    private boolean writesShader() { return page==Menu.SHADERS && shaderPage!=null && closing==null && !search.focused && !picker.open && !keyboard.visible() && !tracker.visible() && shaderPage.typing()!=null; }
    private void syncFriendsInput() {
        var field=friendsPage!=null && page==Menu.FRIENDS && closing==null && !search.focused && !picker.open && !keyboard.visible() && !tracker.visible()
                ?friendsPage.typing():writesShader()?shaderPage.typing():null;
        if (java.util.Objects.equals(friendsInput,field)) return;
        boolean before=friendsInput!=null;
        friendsInput=field;
        if (field!=null) updateFriendsArea();
        if (before!=(field!=null)) minecraft.onTextInputFocusChange(this,field!=null);
    }

    private void updateFriendsArea() {
        minecraft.textInputManager().setTextInputArea((int)(x+friendsInput.x()*w/Menu.WIDTH),(int)(y+friendsInput.y()*h/Menu.HEIGHT),
                (int)Math.ceil(x+(friendsInput.x()+friendsInput.w())*w/Menu.WIDTH),
                (int)Math.ceil(y+(friendsInput.y()+friendsInput.h())*h/Menu.HEIGHT));
    }

    private void updateSearchArea() {
        minecraft.textInputManager().setTextInputArea((int)(x+25*w/Menu.WIDTH),(int)(y+130*h/Menu.HEIGHT),
                (int)Math.ceil(x+(Menu.SIDE-25)*w/Menu.WIDTH),(int)Math.ceil(y+205*h/Menu.HEIGHT));
    }

    private void blurSearch() {
        if (!search.focused) return;
        search.blur();
        openingSlash=false;
        minecraft.onTextInputFocusChange(this,false);
    }

    @Override public boolean isInputCaptured() {
        return tracker.visible() || keyboard.visible() || picker.open || search.focused || friendsInput!=null || super.isInputCaptured();
    }

    boolean blocksShortcut(int key) {
        return page==Menu.FRIENDS && Friends.get().typing() || writesShader() || Panel.focused!=null || Panel.listening!=null || closing!=null || search.focused || picker.open && picker.field>=0 && MenuKey.isColorInput(key);
    }

    boolean captureShortcut(int key,int action) {
        if (!keyboard.visible()) return false;
        if (action==InputConstants.PRESS || action==InputConstants.RELEASE)
            keyboard.physical(key,action==InputConstants.PRESS);
        return action!=InputConstants.RELEASE;
    }

    private void openResult(int row) {
        var result=search.results.get(row);
        blurSearch();
        if (result.configs()) {
            hint.clear();
            highlighted=null;
            configs("");
            return;
        }
        boolean grows=result.studio() && page!=Menu.STUDIO;
        select(result.page());
        if (result.studio()) {
            int next=result.studioPage(),kill=result.index()-MenuSearch.KILL;
            if (kill>=0 && kill<KillStudio.CARDS) {
                if (kills!=null) kills.show(kill);
                else KillStudio.chosen=kill;
            }
            if (grows) KillStudio.page=studioPage=next;
            else showStudioPage(next);
        }
        if (grows) entrance=new Entrance(MenuSearch.LEFT+MenuSearch.ROW_X,MenuSearch.TOP+search.rowTop(row)-search.scroll()+MenuSearch.STAGE_INSET,
                search.rowWidth(),search.stageHeight(),MenuSearch.STAGE_RADIUS,search.rowTop(row)+MenuSearch.STAGE_INSET);
        hint.clear();
        if (result.page()==Menu.COMBAT && result.index()>=Menu.rowCount(Menu.COMBAT)) tracker.show(TrackerDialog.Widget.ENEMY);
        if (result.studio()) {
            var widget=result.window();
            if (widget!=null && !inStudio(widget)) openInStudio(widget);
        }
        highlighted=result.page()==Menu.STUDIO || result.page()==Menu.FRIENDS || result.page()==Menu.SHADERS || result.page()==Menu.TOTEMS || result.page()==Menu.HUB?null:result;
        highlightStart=0;
    }

    @Override public boolean charTyped(CharacterEvent event) {
        if(swingWindow()) { if(event.isAllowedChatCharacter()) Panels.HANDS_3D.editor.type(event.codepointAsString());return true; }
        if (closing!=null || keyboard.visible()) return true;
        if (typing() && walk.held()) return true;
        if (Panel.focused!=null) {
            if (event.isAllowedChatCharacter()) Panel.type(event.codepointAsString());
            return true;
        }
        if (search.focused) {
            String value=event.codepointAsString();
            boolean skip=openingSlash && value.equals("/");
            openingSlash=false;
            if (!skip && event.isAllowedChatCharacter()) search.insert(value,System.nanoTime());
            return true;
        }
        if (page==Menu.FRIENDS && !tracker.visible() && Friends.get().typing()) {
            if (event.isAllowedChatCharacter()) Friends.get().insert(event.codepointAsString());
            return true;
        }
        if (writesShader()) {
            if (event.isAllowedChatCharacter()) shaderPage.type(event.codepointAsString());
            return true;
        }
        if (!picker.open || picker.field<0) return super.charTyped(event);
        picker.type(event.codepointAsString(),false);
        applyPickedColor();
        return true;
    }

    /** Whether the keys lead the model of the studio and not the player. */
    private boolean leading() { return page==Menu.STUDIO && KillStudio.page==0 && Studio.pose==Studio.CONTROL; }
    /** Whether the letters go into the menu and not to the player. */
    /** A line or a dialog takes the keys. */
    boolean writes() { return typing(); }
    private boolean typing() { return swingWindow() && Panels.HANDS_3D.editor.typing || page==Menu.FRIENDS && Friends.get().typing() || writesShader() || Panel.focused!=null || Panel.listening!=null || search.focused || keyboard.visible() || picker.open && picker.field>=0; }

    @Override public boolean keyPressed(KeyEvent key) {
        if(swingWindow()) {
            if(!Panels.HANDS_3D.editor.key(key) && key.key()==InputConstants.KEY_ESCAPE) tracker.hide();
            return true;
        }
        if (closing!=null) return true;
        if (storm!=null && key.key()!=InputConstants.KEY_ESCAPE) return true;
        if (!typing() && walk.takes(minecraft,key,leading())) return true;
        if (Panel.focused!=null) {
            Panel.key(key);
            return true;
        }
        if (tracker.visible() && !picker.open && !search.focused) {
            if (Panel.listening!=null) {
                Panels.key(0,InputConstants.PRESS,key);
                return true;
            }
            if (Zoom.listening) {
                Zoom.key(minecraft.getWindow().handle(),InputConstants.PRESS,key);
                tracker.worldRevision++;
                return true;
            }
            if (Freelook.listening) {
                Freelook.key(minecraft.getWindow().handle(),InputConstants.PRESS,key);
                tracker.worldRevision++;
                return true;
            }
            if (tracker.minimap() && Minimap.zoomKey(key)) {
                tracker.worldRevision++;
                return true;
            }
            if (tracker.pad.isOpen()) {
                if (key.key()==InputConstants.KEY_ESCAPE) { tracker.pad.close(); return true; }
                if (key.hasControlDownWithQuirk() && (key.key()==InputConstants.KEY_Z || key.key()==InputConstants.KEY_Y)) {
                    if (key.key()==InputConstants.KEY_Y || key.hasShiftDown()) tracker.pad.redo();
                    else tracker.pad.undo();
                    return true;
                }
            }
            switch (key.key()) {
                case InputConstants.KEY_ESCAPE -> {
                    if (!configsOpen() || !Panels.CONFIGS.back()) tracker.hide();
                }
                case org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_F -> { if (tracker.hands() && tracker.handsTab==0) KnifeGallery.spin(); }
                case InputConstants.KEY_LEFT -> tracker.step(-1);
                case InputConstants.KEY_RIGHT -> tracker.step(1);
            }
            return true;
        }
        if (keyboard.visible()) return captureShortcut(key.key(),InputConstants.PRESS);
        openingSlash=false;
        if (search.focused) {
            long now=System.nanoTime();
            if (key.isConfirmation()) {
                if (search.current()>=0) openResult(search.current());
            } else if (key.isSelectAll()) {
                search.anchor=0;
                search.move(search.query.length(),true,now);
            } else if (key.isCopy() || key.isCut()) {
                if (!search.selection().isEmpty()) {
                    minecraft.keyboardHandler.setClipboard(search.selection());
                    if (key.isCut()) search.insert("",now);
                }
            } else if (key.isPaste()) search.insert(minecraft.keyboardHandler.getClipboard(),now);
            else switch(key.key()) {
                case InputConstants.KEY_ESCAPE -> blurSearch();
                case InputConstants.KEY_BACKSPACE -> search.erase(-1,now);
                case InputConstants.KEY_DELETE -> search.erase(1,now);
                case InputConstants.KEY_HOME -> search.move(0,key.hasShiftDown(),now);
                case InputConstants.KEY_END -> search.move(search.query.length(),key.hasShiftDown(),now);
                case InputConstants.KEY_LEFT,InputConstants.KEY_RIGHT -> {
                    boolean left=key.key()==InputConstants.KEY_LEFT;
                    int pos=search.adjacent(left?-1:1);
                    if (!key.hasShiftDown() && search.caret!=search.anchor)
                        pos=left?Math.min(search.caret,search.anchor):Math.max(search.caret,search.anchor);
                    search.move(pos,key.hasShiftDown(),now);
                }
                case InputConstants.KEY_UP -> search.step(-1);
                case InputConstants.KEY_DOWN,InputConstants.KEY_TAB -> search.step(1);
            }
            return true;
        }
        if (page==Menu.FRIENDS && Friends.get().typing()) {
            Friends.get().key(key,minecraft);
            syncFriendsInput();
            return true;
        }
        if (writesShader()) {
            shaderPage.key(key,minecraft);
            syncFriendsInput();
            return true;
        }
        if (!picker.open && !draggingGlass && !scale.dragging() && key.key()==InputConstants.KEY_SLASH) {
            focusSearch(System.nanoTime());
            openingSlash=true;
            return true;
        }
        if (picker.open) {
            int k=key.key();

            if (k==InputConstants.KEY_ESCAPE) finishPicker();
            else if (key.isConfirmation()) finishPicker();
            else if (k==InputConstants.KEY_TAB) focusPicker((picker.field+1)%4);
            else if (key.isCopy())
                minecraft.keyboardHandler.setClipboard(picker.field>0?picker.display(picker.field):"#%06X".formatted(picker.rgb));
            else if (key.isPaste()) {
                if (picker.field<0) focusPicker(0);
                picker.type(minecraft.keyboardHandler.getClipboard(),true);
            } else if (key.isSelectAll()) picker.focus(picker.field);
            else if (k==InputConstants.KEY_BACKSPACE || k==InputConstants.KEY_DELETE) picker.backspace();
            if (picker.open) applyPickedColor();
            return true;
        }
        if (page==Menu.SETTINGS && (key.key()==InputConstants.KEY_LEFT || key.key()==InputConstants.KEY_RIGHT)) {
            int delta=key.key()==InputConstants.KEY_RIGHT?1:-1;
            if (!scale.dragging() && !draggingGlass) stepScale(delta);
            return true;
        }
        if ((draggingGlass || scale.dragging()) && (key.key()==InputConstants.KEY_UP || key.key()==InputConstants.KEY_DOWN)) return true;
        if (page==Menu.FRIENDS && key.key()==InputConstants.KEY_ESCAPE && friendsPage!=null && transition==null && friendsPage.close(minecraft)) return true;
        if (page==Menu.SHADERS && key.key()==InputConstants.KEY_ESCAPE && shaderPage!=null && transition==null && shaderPage.close()) return true;
        if (page==Menu.TOTEMS && totems!=null && transition==null && totems.key(key)) return true;
        switch (key.key()) {
            case InputConstants.KEY_UP -> select(Menu.adjacentPage(page,-1));
            case InputConstants.KEY_DOWN -> select(Menu.adjacentPage(page,1));
            default -> { return super.keyPressed(key); }
        }
        return true;
    }

    @Override public void onClose() {
        if (closing!=null) return;
        UiSounds.play(UiSounds.Kind.CLOSE);
        Friends.get().blur();
        syncFriendsInput();
        blurSearch();
        finishResize();
        if (openedAt!=0) closing=CloseFade.capture(minecraft);
        if (closing==null) minecraft.gui.setScreen(parent);
    }

    /** Closes the menu at once, because another version of the mod takes over. */
    void leave() { minecraft.gui.setScreen(parent); }

    @Override public void tick() {
        super.tick();
        walk.tick(minecraft,typing() || leading());
        if (closing!=null && closing.finished() && minecraft.gui.screen()==this)
            minecraft.gui.setScreen(parent);
    }

    @Override public boolean isPauseScreen() { return parent!=null && parent.isPauseScreen(); }

    private void releaseTexture() {
        dropStorm();
        wantedLanguage=-1;
        hint.clear();
        settled=null;
        transition = null;
        if (shot!=null) shot.close();
        shot=null;
        if (textures!=null) textures.close();
        textures=null;
    }

    public void saveSession() {
        finishResize();
        HudSettings.menu.remember(page,tracker,picker,keyboard);
        if (picker.open && picker.accent()) style.save(preferences);
        HudSettings.style(style);
        HudSettings.save();
    }

    @Override public void removed() {
        Friends.get().blur();
        syncFriendsInput();
        if (closing!=null) {
            closing.close();
            closing=null;
        }
        saveSession();
        blurSearch();
        if (picker.field>=0) focusPicker(-1);
        Panel.blur();
        syncPanelInput();
        for (Toggle widget:combatToggles) widget.settle();
        for(var toggle:playerToggles) toggle.settle();
        for(var toggle:helperToggles) toggle.settle();
        for(var toggle:firstToggles) toggle.settle();
        for(var toggle:studioToggles) toggle.settle();
        for (var toggle:killToggles) toggle.settle();
        for (var toggle:emoteToggles) toggle.settle();
        for (Toggle widget:hudToggles) widget.settle();
        for (Toggle toggle : toggles) toggle.settle();
        leaveTotems();
        leaveKills();
        releaseTexture();
        if (languages!=null) languages.close();
        languages=null;
        releasePreviews();
        super.removed();
    }
}


