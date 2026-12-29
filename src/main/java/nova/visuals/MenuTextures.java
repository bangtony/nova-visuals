package nova.visuals;

import java.awt.image.BufferedImage;
import java.lang.ref.SoftReference;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * Menu artwork. Java2D runs on two background threads: one repaints the small
 * live surfaces, the other prepares whole pages ahead of time. The render
 * thread only records what to paint and copies finished pixels to the GPU.
 */
public final class MenuTextures implements AutoCloseable {
    private final TextureManager manager;
    private final Size size;
    private Palette dark,light;
    private final Canvas iconCanvas;
    final Slot icon;
    private final Slot hover,subHover;
    private int switchRevision;

    record Size(int pw,int ph) {
        static Size forWindow(int width,int height,double guiScale) {
            double fit=Math.min((double)width/Menu.WIDTH,(double)height/Menu.HEIGHT);
            double density=Math.min(1.5,fit*guiScale);
            return new Size(Math.max(1,(int)Math.round(Menu.WIDTH*density)),
                    Math.max(1,(int)Math.round(Menu.HEIGHT*density)));
        }

        int width(int w) { return Math.max(1,Math.round((float)pw*w/Menu.WIDTH)); }
        int height(int h) { return Math.max(1,Math.round((float)ph*h/Menu.HEIGHT)); }
        BufferedImage image(int w,int h) {
            return new BufferedImage(width(w),height(h),BufferedImage.TYPE_INT_ARGB);
        }
    }

    // Only the static artwork is shared. The game's texture manager stays on the render thread.
    private record Opening(Size size,int words,boolean light,int[] shell,IconLayer.Icon[] shellIcons,PageKey key,int[] page,IconLayer.Icon[] pageIcons,
                           Menu.NavigationArt labels,Letters.Line[] shellLines,Letters.Line[] pageLines) {}
    private static volatile SoftReference<Opening> prepared=new SoftReference<>(null);

    public static void warmUp(Minecraft client) {
        var window=client.getWindow();
        var size=Size.forWindow(window.getGuiScaledWidth(),window.getGuiScaledHeight(),window.getGuiScale());
        var config=client.gameDirectory.toPath().resolve("config/nova-visuals.properties");
        var words=words(client);
        Workers.PAGES.execute(() -> {
            // The language comes with the settings, so they are read before anything is painted.
            HudSettings.style();
            int language=Lang.revision();
            var style=Appearance.load(config);
            IconLayer.geometry();
            var shell=size.image(Menu.WIDTH,Menu.HEIGHT);
            var shellIcons=new IconLayer.Places(shell).listen(false);
            shellIcons.run(()->Menu.paintShell(shell,style));
            HomePage.warmUp();
            // The menu opens on the page where it was closed.
            var key=key(HudSettings.menu.page(),style,words);
            var page=size.image(Menu.LAYER_W,Menu.LAYER_H);
            var pageIcons=new IconLayer.Places(page).listen(false);
            pageIcons.run(()->paint(page,key,style));
            var labels=new Menu.NavigationArt(size.image(Navigation.MASK_W,Navigation.MASK_H),style);
            Menu.paintThemeButton(size.image(80,80),style.light()?1:0);
            prepared=new SoftReference<>(new Opening(size,language,style.light(),PixelPatch.argb(shell),shellIcons.icons(),
                    key,PixelPatch.argb(page),pageIcons.icons(),labels,shellIcons.lines(),pageIcons.lines()));
            FriendsAtlas.warmUp();
            MapLabels.warmUp();
            ShatterRenderer.warmUp();
            PearlRenderer.warmUp();
            Cloth.warmUp();
            // The first search does not have to load the code of its drawings in the middle of a frame.
            var search=new MenuSearch();
            search.insert("a",0);
            PaintTape.record(()->Menu.paintInput(size.image(Menu.FIELD_W,56),style,search,1,1));
            PaintTape.record(()->Menu.paintResults(size.image(Menu.FIELD_W,56),style,search));
            // The window of the swings has more words than any other, their letters are measured ahead.
            PaintTape.record(()->Menu.render(size.image(SwingEditor.W,SwingEditor.H),SwingEditor.W,SwingEditor.H,style,m->new SwingArt(m,-1).paint()));
        });
    }

    private static final class MenuTexture extends AbstractTexture {
        MenuTexture(String name,int width,int height) {
            var device=RenderSystem.getDevice();
            texture=device.createTexture(name,GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM,width,height,1,1);
            textureView=device.createTextureView(texture);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    final class Slot {
        final Identifier id;
        final MenuTexture texture;
        final TextureSetup setup;

        Slot(String name,int width,int height) {
            id=Identifier.fromNamespaceAndPath("nova_visuals",name);
            texture=new MenuTexture("Nova "+name,width,height);
            setup=TextureSetup.singleTexture(texture.getTextureView(),texture.getSampler());
            manager.register(id,texture);
        }

        void upload(ByteBuffer rgba,int x,int y,int w,int h) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(),rgba,0,0,x,y,w,h);
        }

        TextureSetup setup() { return setup; }
        void release() { manager.release(id); }
    }

    // Faster repaints than this cannot reach the display.
    private static final long REPAINT=4_000_000L;

    /** A live surface. Its last finished painting stays visible while the next one is drawn. */
    final class Canvas {
        final Slot slot;
        // Both belong to the artwork thread.
        private final BufferedImage image;
        private final PixelPatch.Tracker pixels=new PixelPatch.Tracker();
        private Future<PixelPatch> job;
        private Object next,shown,wanted;
        private int nextWords,shownWords;
        private long started,shownAt;
        private IconLayer.Places places;
        /** The icons that belong on the last finished painting, and what it says about them. */
        IconLayer.Icon[] icons=IconLayer.NONE;
        Object extra;
        /** The texts on the last finished painting, only on the pages of the menu. */
        Letters.Line[] lines=Letters.NONE;
        private boolean listens,mute;
        Canvas listen(boolean silent) {
            listens=true;
            mute=silent;
            return this;
        }

        Canvas(String name,int width,int height) {
            slot=new Slot(name,width,height);
            image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        }

        /** Starts a repaint when the key is new. True once the texture holds a painting. */
        boolean update(Object key,Supplier<Runnable> painter) {
            poll(false);
            wanted=key;
            int words=Lang.revision();
            if (job==null && (!key.equals(shown) || words!=shownWords)) {
                long now=System.nanoTime();
                if (shown==null || now-started>=REPAINT) {
                    // The painter meets its icons either while it is recorded here or later, on the artwork thread.
                    var found=places=new IconLayer.Places(image);
                    if (listens) found.listen(mute);
                    var work=new Runnable[1];
                    found.run(()->work[0]=painter.get());
                    started=now;
                    next=key;
                    nextWords=words;
                    job=Workers.ART.submit(()->{
                        IconLayer.geometry();
                        found.run(work[0]);
                        return pixels.changes(image);
                    });
                }
            }
            return shown!=null;
        }

        private void poll(boolean wait) {
            if (job==null || !wait && !job.isDone()) return;
            var patch=PixelPatch.result(job);
            job=null;
            shown=next;
            shownAt=started;
            shownWords=nextWords;
            icons=places.icons();
            lines=places.lines();
            extra=places.extra;
            places=null;
            patch.upload(slot.texture.getTexture());
        }

        /** The painting is the one that was asked for last, or was at least begun after this moment. */
        boolean since(long moment) { return shown!=null && (shown.equals(wanted) || shownAt>=moment); }
        /** False while a newer painting is on its way. */
        boolean fresh() { return job==null && shown!=null && shownWords==Lang.revision(); }
        void finish() {
            poll(true);
            started=System.nanoTime()-REPAINT;
        }

        void release() {
            var last=job;
            job=null;
            if (last!=null) Workers.ART.execute(()->PixelPatch.discard(()->last.get().rgba()));
            slot.release();
        }
    }

    // Bytes copied to static layers per frame: ahead of time, and when the page waits for them.
    private static final int QUIET=1<<19, URGENT=1<<22;
    private int allowance;

    private record Painted(ByteBuffer pixels,IconLayer.Icon[] icons,Letters.Line[] lines) {}

    /** A large layer that never changes while visible. Copied to the GPU over several frames. */
    final class Sheet {
        final Slot slot;
        private final int width,height;
        private Future<Painted> job;
        /** The icons that belong on the finished layer. */
        IconLayer.Icon[] icons=IconLayer.NONE;
        Letters.Line[] lines=Letters.NONE;
        private IconLayer.Icon[] nextIcons;
        private Letters.Line[] nextLines;
        private ByteBuffer pixels;
        private int row;
        private Object next,shown;
        private int nextWords,shownWords;

        Sheet(String name,int w,int h) {
            width=size.width(w);
            height=size.height(h);
            slot=new Slot(name,width,height);
        }

        boolean holds(Object key) { return key.equals(shown) && shownWords==Lang.revision(); }

        void request(Object key,Callable<Painted> painter) {
            if (job!=null || pixels!=null || holds(key)) return;
            next=key;
            nextWords=Lang.revision();
            job=Workers.PAGES.submit(painter);
        }

        void advance(boolean wait) {
            if (job!=null && (wait || job.isDone())) {
                var painted=PixelPatch.result(job);
                pixels=painted.pixels;
                nextIcons=painted.icons;
                nextLines=painted.lines;
                job=null;
                row=0;
                shown=null;
            }
            if (pixels==null) return;
            int stride=width*4;
            int rows=Math.min(height-row,wait?height:allowance/stride);
            if (rows<=0) return;
            allowance-=rows*stride;
            slot.upload(MemoryUtil.memSlice(pixels,row*stride,rows*stride),0,row,width,rows);
            row+=rows;
            if (row<height) return;
            MemoryUtil.memFree(pixels);
            pixels=null;
            shown=next;
            shownWords=nextWords;
            icons=nextIcons;
            lines=nextLines;
        }

        void release() {
            var last=job;
            job=null;
            if (last!=null) Workers.PAGES.execute(()->PixelPatch.discard(()->last.get().pixels()));
            if (pixels!=null) MemoryUtil.memFree(pixels);
            pixels=null;
            slot.release();
        }
    }

    // Reused by the page thread only.
    private BufferedImage layers;

    // Everything that affects the pixels of each surface.
    private record PageKey(int page,int accent,HomePage.Words words) {}
    // Only the empty pages show the accent color, and only Home has words that change.
    private static PageKey key(int page,Appearance style,HomePage.Words words) {
        return new PageKey(page,PageMotion.list(page) || page==Menu.HOME?0:style.accent(),page==Menu.HOME?words:null);
    }
    private static void paint(BufferedImage image,PageKey key,Appearance style) {
        if (key.page==Menu.HOME) Menu.paintHome(image,key.words,style);
        else Menu.paintLayers(image,key.page,-1,style);
    }
    private static HomePage.Words words(Minecraft client) { return HomePage.Words.now(client.getGameProfile().name()); }
    /** The same while the menu is open. */
    private final HomePage.Words words=words(Minecraft.getInstance());
    private record GearKey(int page,int hover,Appearance style,ServerPolicy policy) {}
    private record SwitchKey(int page,int revision,Appearance style,ServerPolicy policy) {}
    private record ControlKey(int hover,Appearance style,double scale) {}
    private record GlassKey(int hover,int blur,int opacityHover,int opacity,boolean sounds,int titleHover,boolean titleAccent,boolean widgets,Appearance style) {}
    private record ShortcutKey(List<Integer> keys,boolean hot,boolean detached,String account,boolean accountHot,boolean configsHot,Appearance style) {}

    final class Palette {
        final Sheet background;
        private final Sheet[] pages=new Sheet[Menu.PAGE_COUNT];
        private final Canvas switches,nav,stats;
        private Canvas gears,settings,shortcut,blur,back;
        final java.awt.geom.RoundRectangle2D shortcutBounds=new java.awt.geom.RoundRectangle2D.Double();
        private final String prefix;
        // Artwork thread only.
        private Menu.NavigationArt labels;
        private BufferedImage controlBase;
        private int controlHover,controlWords,labelWords;
        private Letters.Line[] controlLines=Letters.NONE;
        private int current=-1,displayed=-1;
        private Appearance style;

        /** Its pictures have no texts, they only say where the texts belong. */
        private final boolean mute;
        /** Keeps what it shows, whatever happens. */
        boolean frozen;

        Palette(String prefix) { this(prefix,false); }
        Palette(String prefix,boolean silent) {
            this.prefix=prefix;
            mute=silent;
            background=new Sheet(prefix+"_shell",Menu.WIDTH,Menu.HEIGHT);
            nav=surface("navigation",Navigation.MASK_W,Navigation.MASK_H).listen(mute);
            switches=surface("switches",Menu.STRIP_W,Menu.STRIP_H);
            stats=surface("stats",FrameStats.WIDTH,FrameStats.HEIGHT);
        }

        private Canvas surface(String name,int w,int h) { return canvas(prefix+"_"+name,w,h); }

        Slot get(PageMotion.Surface surface) {
            return switch(surface) {
                case SHELL -> background.slot;
                case NAV -> nav.slot;
                case STATS -> stats.slot;
                case PAGE -> sheet(displayed<0?current:displayed).slot;
                case SWITCHES -> switches.slot;
                case GEARS -> gears().slot;
                case CONTROLS -> settings().slot;
                case SHORTCUT -> shortcut().slot;
                case BLUR -> blur().slot;
                case BACK -> back().slot;
            };
        }

        /** The icons that belong on a surface. Empty while it has not been painted yet. */
        IconLayer.Icon[] icons(PageMotion.Surface surface) {
            var canvas=switch(surface) {
                case NAV -> nav;
                case GEARS -> gears;
                case SHORTCUT -> shortcut;
                case BLUR -> blur;
                case BACK -> back;
                default -> null;
            };
            if (canvas!=null) return canvas.icons;
            return switch(surface) {
                case SHELL -> background.icons;
                case PAGE -> sheet(displayed<0?current:displayed).icons;
                default -> IconLayer.NONE;
            };
        }
        /** The texts on a surface, with their places in its pixels. */
        Letters.Line[] lines(PageMotion.Surface surface) {
            return switch(surface) {
                case SHELL -> background.lines;
                case NAV -> nav.lines;
                case PAGE -> sheet(displayed<0?current:displayed).lines;
                case CONTROLS -> settings==null?Letters.NONE:settings.lines;
                case SHORTCUT -> shortcut==null?Letters.NONE:shortcut.lines;
                case BLUR -> blur==null?Letters.NONE:blur.lines;
                default -> Letters.NONE;
            };
        }
        /** How many pixels of a surface make one unit of the menu. */
        double density(PageMotion.Surface surface) { return (double)get(surface).texture.getTexture().getHeight(0)/surface.height; }
        IconLayer.Selection selection() { return (IconLayer.Selection)nav.extra; }

        private Canvas gears() {
            if (gears==null) gears=surface("gears",Menu.GEARS_W,Menu.GEARS_H);
            return gears;
        }
        private Canvas settings() {
            if (settings==null) settings=surface("controls",Menu.CONTROLS_W,Menu.CONTROLS_H).listen(mute);
            return settings;
        }
        private Canvas shortcut() {
            if (shortcut==null) shortcut=surface("shortcut",Menu.LAYER_W,Menu.SHORTCUT_H).listen(mute);
            return shortcut;
        }
        private Canvas blur() {
            if (blur==null) blur=surface("blur",Menu.CONTROLS_W,Menu.GLASS_H).listen(mute);
            return blur;
        }
        private Canvas back() {
            if (back==null) back=surface("back",Menu.BACK_W,Menu.BACK_H);
            return back;
        }
        private Sheet sheet(int page) {
            if (pages[page]==null) pages[page]=new Sheet(prefix+"_page_"+page,Menu.LAYER_W,Menu.LAYER_H);
            return pages[page];
        }

        private PageKey key(int page) { return MenuTextures.key(page,style,words); }
        /** The picture of a page, also after another one has been opened. */
        TextureSetup page(int page) { return sheet(page).slot.setup(); }

        private void request(int page) {
            var look=style;
            var key=key(page);
            sheet(page).request(key,()->{
                var art=prepared.get();
                int w=size.width(Menu.LAYER_W),h=size.height(Menu.LAYER_H);
                if (!mute && art!=null && art.words==Lang.revision() && art.key.equals(key) && art.size.equals(size) && art.light==look.light())
                    return new Painted(PixelPatch.pack(art.page,w,0,0,w,h),art.pageIcons,art.pageLines);
                if (layers==null) layers=image(Menu.LAYER_W,Menu.LAYER_H);
                var places=new IconLayer.Places(layers).listen(mute);
                places.run(()->paint(layers,key,look));
                return new Painted(PixelPatch.pack(PixelPatch.argb(layers),w,0,0,w,h),places.icons(),places.lines());
            });
        }

        /** The shell, the page and its controls all show their own pixels. Until then the previous page stays. */
        boolean ready(int page) {
            if (frozen) return true;
            boolean ready=page==current && background.holds(prefix) && sheet(page).holds(key(page))
                    && nav.shown!=null && stats.shown!=null && iconCanvas.shown!=null && controlsReady(page);
            if (ready) displayed=page;
            return ready;
        }

        /** Everything on the page of the settings is painted in the language of now. */
        boolean fresh(int page) {
            return !frozen && ready(page) && nav.fresh() && stats.fresh() && settings().fresh() && shortcut().fresh() && blur().fresh();
        }
        private String backKey(int page) { return Menu.studioPage(page)?prefix+"_studio":prefix; }
        private boolean controlsReady(int page) {
            if (Menu.hasBack(page) && !backKey(page).equals(back().shown)) return false;
            if (page==Menu.SETTINGS) return settings().shown!=null && shortcut().shown!=null && blur().shown!=null;
            if (!PageMotion.list(page)) return true;
            return gears().shown instanceof GearKey g && g.page==page && switches.shown instanceof SwitchKey s && s.page==page;
        }

        /** The shortcut card is painted without its button while the keyboard replaces it. */
        boolean detached() { return shortcut!=null && shortcut.shown instanceof ShortcutKey s && s.detached; }

        void update(int page,int control,Appearance look,Toggle[] toggles,double scale,boolean detach) {
            if (frozen) return;
            style=look;
            current=page;
            background.request(prefix,()->{
                var art=prepared.get();
                if (!mute && art!=null && art.words==Lang.revision() && art.size.equals(size) && art.light==look.light())
                    return new Painted(PixelPatch.pack(art.shell,size.pw(),0,0,size.pw(),size.ph()),art.shellIcons,art.shellLines);
                var shell=image(Menu.WIDTH,Menu.HEIGHT);
                var places=new IconLayer.Places(shell).listen(mute);
                places.run(()->Menu.paintShell(shell,look));
                return new Painted(PixelPatch.pack(PixelPatch.argb(shell),size.pw(),0,0,size.pw(),size.ph()),places.icons(),places.lines());
            });
            request(page);
            background.advance(false);
            sheet(page).advance(false);
            stats.update(prefix,()->()->Menu.paintStats(stats.image,look));
            if (Menu.hasBack(page)) {
                boolean studio=Menu.studioPage(page);
                back().update(backKey(page),()->()->Menu.paintBack(back.image,look,studio));
            }
            if (page==Menu.SETTINGS) {
                int hover=switch(control) {
                    case Menu.BLUR -> Menu.SIZE_CONTROL;
                    case Menu.BLUR_LESS -> Menu.SMALLER;
                    case Menu.BLUR_MORE -> Menu.LARGER;
                    default -> -1;
                };
                int opacityHover=switch(control) {
                    case Menu.OPACITY -> Menu.SIZE_CONTROL;
                    case Menu.OPACITY_LESS -> Menu.SMALLER;
                    case Menu.OPACITY_MORE -> Menu.LARGER;
                    default -> -1;
                };
                var glass=new GlassKey(hover,HudSettings.blur(),opacityHover,HudSettings.menuOpacity(),control==Menu.UI_SOUNDS,
                        control==Menu.TITLE_VIOLET || control==Menu.TITLE_ACCENT?control:-1,
                        HudSettings.titleAccent(),control==Menu.WIDGETS,look);
                blur().update(glass,()->()->Menu.paintGlassControls(blur.image,look,glass.hover,glass.blur,
                        glass.opacityHover,glass.opacity,glass.sounds,glass.titleHover,glass.titleAccent,glass.widgets));
                var binding=new ShortcutKey(MenuKey.current(),control==Menu.SHORTCUT,detach,
                        Panels.NAME_PROTECT.mask(NameProtect.HUD,AccountSwitcher.currentName()),control==Menu.ACCOUNT,control==Menu.CONFIGS,look);
                shortcut().update(binding,()->PaintTape.record(()->Menu.paintShortcut(shortcut.image,look,
                        binding.keys,binding.hot,shortcutBounds,binding.detached,binding.account,binding.accountHot,binding.configsHot)));
                boolean own=control==Menu.SMALLER || control==Menu.LARGER || control==Menu.SIZE_CONTROL
                        || control==Menu.PALETTE || control==Menu.PALETTE_OPEN;
                var controls=new ControlKey(own?control:-1,look,scale);
                settings().update(controls,()->()->{
                    if (controlBase==null || controlHover!=controls.hover || controlWords!=Lang.revision()) {
                        if (controlBase==null) controlBase=image(Menu.CONTROLS_W,Menu.CONTROLS_H);
                        controlLines=IconLayer.below(controlBase,()->Menu.paintControlBackground(controlBase,controls.hover,look));
                        controlHover=controls.hover;
                        controlWords=Lang.revision();
                    }
                    IconLayer.add(controlLines);
                    Menu.paintControls(settings.image,controlBase,controls.hover,look,controls.scale,false);
                });
            } else if (PageMotion.list(page)) {
                var policy=ServerPolicy.current();
                var gear=new GearKey(page,Menu.isGear(page,control)?control:-1,look,policy);
                gears().update(gear,()->()->Menu.paintGear(gears.image,page,gear.hover,look,policy));
                // The springs keep moving, so their positions are read here.
                switches.update(new SwitchKey(page,switchRevision,look,policy),
                        ()->PaintTape.record(()->Menu.paintSwitches(switches.image,toggles,look,page,policy)));
            }
        }

        void updateSidebar(Navigation motion) {
            if (frozen) return;
            nav.update(motion.revision(),()->{
                var look=style;
                double sub=motion.sub;
                var child=motion.subOutline();
                var outline=motion.outline();
                return ()->{
                    int words=Lang.revision();
                    if (labels==null || labelWords!=words) {
                        var art=prepared.get();
                        labels=!mute && art!=null && art.words==words && art.size.equals(size) && art.light==look.light()?art.labels:
                                new Menu.NavigationArt(nav.image,look);
                        labelWords=words;
                    }
                    labels.paint(nav.image,sub,child,outline);
                    IconLayer.give(labels.icons,Menu.selection(look,sub,child,outline));
                    IconLayer.give(labels.lines());
                };
            });
        }

        /** Loads the other pages, one at a time, so that switching tabs needs no painting. */
        void prefetch() {
            if (frozen || mute) return;
            for (int page=0;page<pages.length;page++) {
                if (page==current || Menu.pageFor(page)!=page) continue;
                if (pages[page]!=null && pages[page].holds(key(page))) continue;
                request(page);
                pages[page].advance(false);
                return;
            }
        }

        /** Catch up at once. Needed only when the window changes under a visible menu. */
        void finish() {
            if (frozen) return;
            background.advance(true);
            sheet(current).advance(true);
            for (var canvas:new Canvas[]{nav,stats,switches,gears,settings,shortcut,blur,back,iconCanvas})
                if (canvas!=null) canvas.finish();
        }

        void release() {
            background.release();
            for (var page:pages) if (page!=null) page.release();
            for (var canvas:new Canvas[]{nav,stats,switches,gears,settings,shortcut,blur,back})
                if (canvas!=null) canvas.release();
        }
    }

    MenuTextures(TextureManager manager,Size size) {
        this.manager=manager;
        this.size=size;
        iconCanvas=canvas("icon",80,80);
        icon=iconCanvas.slot;
        hover=hoverMask(Menu.HOME);
        subHover=hoverMask(Menu.WORLD);
        // The first thing on the artwork thread, so that the window never appears without its logo.
        title();
    }

    private BufferedImage image(int w,int h) { return size.image(w,h); }
    private Canvas canvas(String name,int w,int h) { return new Canvas(name,size.width(w),size.height(h)); }

    boolean matches(Size other) { return size.equals(other); }
    /** Call once per frame, before the updates. */
    void beginFrame(boolean waiting) { allowance=waiting?URGENT:QUIET; }
    Palette palette(boolean isLight) {
        if (isLight && light==null) light=new Palette("light");
        if (!isLight && dark==null) dark=new Palette("dark");
        return isLight?light:dark;
    }
    /** The same page without its texts. It belongs to the caller. */
    Palette silent(boolean isLight) { return new Palette(isLight?"light_silent":"dark_silent",true); }
    /** Everything that waits for the pixels of this frame may take more of them. */
    void hurry() { allowance=URGENT; }
    /** How many pixels make one unit of the menu. */
    double density() { return (double)size.ph()/Menu.HEIGHT; }
    void invalidateSwitches() { switchRevision++; }

    void updateIcon(double progress) {
        iconCanvas.update(progress,()->()->Menu.paintThemeButton(iconCanvas.image,progress));
    }

    // Small flat masks, painted once.
    private Slot hoverMask(int link) {
        var r=Menu.linkBounds(link);
        var mask=image(r.width,r.height);
        Menu.paintHover(mask,link);
        return mask("hover_"+link,mask);
    }

    private Slot mask(String name,BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight();
        var slot=new Slot(name,w,h);
        var bytes=PixelPatch.pack(PixelPatch.argb(image),w,0,0,w,h);
        try { slot.upload(bytes,0,0,w,h); }
        finally { MemoryUtil.memFree(bytes); }
        return slot;
    }

    Identifier hover(int link) {
        return (Menu.subLink(link)?subHover:hover).id;
    }

    private static final class Hint {
        final Menu.Row row;
        final Appearance style;
        volatile int height;
        Hint(Menu.Row row,Appearance style) { this.row=row; this.style=style; }
    }
    private Canvas hintCanvas;
    private Hint hint;
    /** Painted during the dwell time. Null until this description is ready. */
    TextureSetup hint(Menu.Row row,Appearance style) {
        if (hintCanvas==null) hintCanvas=new Canvas("feature_hint",FeatureHint.WIDTH*3/2,FeatureHint.MAX_HEIGHT*3/2);
        if (hint==null || hint.row!=row || !hint.style.equals(style)) hint=new Hint(row,style);
        var card=hint;
        hintCanvas.update(card,()->()->card.height=FeatureHint.paint(hintCanvas.image,row,style));
        return card==hintCanvas.shown?hintCanvas.slot.setup():null;
    }
    int hintHeight() { return hint.height; }
    IconLayer.Icon[] hintIcons() { return hintCanvas.icons; }

    private record DialogKey(TrackerDialog.Widget widget,int width,int height,int world,int preview,int hover,int scale,
                             int tab,int fold,Appearance style) {}
    private Canvas dialogCanvas;
    private DialogKey dialogKey;
    /** True when the texture shows this widget. */
    boolean tracker(TrackerDialog dialog,Appearance style) {
        int w=size.width(dialog.textureWidth()),h=size.height(dialog.textureHeight());
        if (dialogCanvas==null || dialogCanvas.image.getWidth()!=w || dialogCanvas.image.getHeight()!=h) {
            if (dialogCanvas!=null) dialogCanvas.release();
            dialogCanvas=new Canvas("tracker_settings",w,h);
        }
        dialogKey=new DialogKey(dialog.widget(),dialog.width(),dialog.height(),dialog.worldRevision,dialog.preview.revision,
                dialog.hover==TrackerDialog.MOVE?-1:dialog.hover,dialog.scale(),dialog.tab(),dialog.fold(),style);
        dialogCanvas.update(dialogKey,()->PaintTape.record(()->Menu.paintTrackerDialog(dialogCanvas.image,dialog,style)));
        return dialogCanvas.shown instanceof DialogKey k && k.widget==dialog.widget();
    }
    /** The window and the search are painted in this theme. */
    boolean trackerIn(Appearance style) { return dialogCanvas!=null && dialogCanvas.shown instanceof DialogKey k && k.style.light()==style.light(); }
    boolean searchIn(Appearance style,boolean list) {
        return inputCanvas!=null && inputCanvas.shown instanceof InputKey i && i.style.light()==style.light()
                && (!list || resultCanvas!=null && resultCanvas.shown instanceof ResultKey r && r.light==style.light());
    }
    /** What lies over this page of the Studio is painted in both themes. */
    boolean studioIn(int page,long moment) {
        return since(pagesCanvas,moment) && (page==KillStudio.Pages.KILLS?since(killCanvas,moment)
                :page==KillStudio.Pages.EMOTES?since(emoteCanvases[0],moment) && since(emoteCanvases[1],moment):since(studioCanvas,moment));
    }
    private static boolean since(Canvas[] all,long moment) {
        if (all==null) return false;
        for (var canvas:all) if (canvas==null || !canvas.since(moment)) return false;
        return true;
    }
    boolean trackerCurrent() { return dialogKey.equals(dialogCanvas.shown); }
    int trackerHeight() { return ((DialogKey)dialogCanvas.shown).height; }
    /** The tab on the texture. The live parts change together with it. */
    int trackerTab() { return ((DialogKey)dialogCanvas.shown).tab; }
    int trackerFold() { return ((DialogKey)dialogCanvas.shown).fold; }
    void finishTracker() { dialogCanvas.finish(); }
    TextureSetup tracker() { return dialogCanvas.slot.setup(); }
    IconLayer.Icon[] trackerIcons() { return dialogCanvas.icons; }

    private record StudioKey(Menu.StudioLook look,int revision) {}
    private FriendsAtlas friendsAtlas;
    /** The words and pictures of Friends. It stays as long as the menu is open. */
    FriendsAtlas friendsAtlas() {
        if (friendsAtlas==null) friendsAtlas=new FriendsAtlas((double)size.pw()/Menu.WIDTH);
        return friendsAtlas;
    }
    /** What lies over the Studio has a picture for each theme, so that both are there while the circle grows. */
    private final Canvas[] studioCanvas=new Canvas[2],killCanvas=new Canvas[2],pagesCanvas=new Canvas[2];
    private Canvas themed(Canvas[] both,Appearance style,String name,int w,int h) {
        int i=style.light()?1:0;
        if (both[i]==null) both[i]=canvas(i==1?name+"_light":name,w,h);
        return both[i];
    }
    /** The controls of the studio. Null until painted. */
    Canvas studio(Menu.StudioLook look,Toggle[] switches) {
        var canvas=themed(studioCanvas,look.style(),"studio_controls",Studio.ART_W,Studio.ART_H);
        // The springs keep moving, so their positions are read here.
        return canvas.update(new StudioKey(look,switchRevision),()->PaintTape.record(()->Menu.paintStudio(canvas.image,switches,look)))?canvas:null;
    }
    private record KillKey(Menu.KillLook look,int revision) {}
    /** The controls of the kill effects, and the pages of the Studio. Null until painted. */
    Canvas kills(Menu.KillLook look,Toggle[] switches) {
        var canvas=themed(killCanvas,look.style(),"studio_kills",KillStudio.ART_W,KillStudio.ART_H);
        return canvas.update(new KillKey(look,switchRevision),()->PaintTape.record(()->Menu.paintKills(canvas.image,switches,look)))?canvas:null;
    }
    private record EmoteKey(EmoteStudio.Look look,int part,int revision) {}
    /** The parts of the controls of EmoteStudio. */
    private final Canvas[][] emoteCanvases=new Canvas[2][];
    /** Null until all of them are painted. */
    Canvas[] emotes(EmoteStudio.Look look,Toggle[] power) {
        int theme=look.style().light()?1:0;
        if (emoteCanvases[theme]==null) {
            int knob=EmoteStudio.KNOB_SIZE,ghost=EmoteStudio.GHOST_SIZE;
            var end=theme==1?"_light":"";
            emoteCanvases[theme]=new Canvas[]{canvas("studio_emotes"+end,EmoteStudio.artW(0),EmoteStudio.artH(0)),canvas("studio_wheel"+end,EmoteStudio.artW(1),EmoteStudio.artH(1)),
                    canvas("studio_time"+end,EmoteStudio.artW(2),EmoteStudio.artH(2)),canvas("studio_knob"+end,knob,knob),canvas("studio_ghost"+end,ghost,ghost)};
        }
        boolean ready=true;
        var all=emoteCanvases[theme];
        for (int i=0;i<all.length;i++) {
            int part=i;
            var canvas=all[i];
            ready&=canvas.update(new EmoteKey(look.only(part),part,part==EmoteStudio.LIST?switchRevision:0),
                    ()->PaintTape.record(()->Menu.paintEmotes(canvas.image,part,power,look)));
        }
        return ready?all:null;
    }
    private record TotemKey(TotemStudio.Face face,int revision) {}
    private final Canvas[][] totemCanvases=new Canvas[2][TotemStudio.PARTS];
    /** One part of the controls of TotemStudio. Null until it is painted. */
    Canvas totems(int part,TotemStudio.Face face,Toggle[] switches) {
        int theme=face.style().light()?1:0;
        if (totemCanvases[theme][part]==null) totemCanvases[theme][part]=canvas("totems_"+part+(theme==1?"_light":""),TotemStudio.artW(part),TotemStudio.artH(part));
        var canvas=totemCanvases[theme][part];
        return canvas.update(new TotemKey(face,part==TotemStudio.OPTIONS?switchRevision:0),()->PaintTape.record(()->TotemPaint.paint(canvas.image,part,face,switches)))?canvas:null;
    }
    /** Whether all that is seen of it is there in both themes. */
    boolean totemsIn(TotemStudio studio,long moment) {
        for (int part=0;part<TotemStudio.PARTS;part++) if (studio.shown(part)>.004) for (var all:totemCanvases) if (all[part]==null || !all[part].since(moment)) return false;
        return true;
    }
    private final Canvas[][] hubCanvases=new Canvas[2][StudioHub.CARDS];
    /** The words of one card of StudioHub. Null until they are painted. */
    Canvas hub(StudioHub.Face face) {
        int theme=face.style().light()?1:0,card=face.card();
        if (hubCanvases[theme][card]==null) hubCanvases[theme][card]=canvas("hub_"+card+(theme==1?"_light":""),StudioHub.CARD_W,StudioHub.CARD_H);
        var canvas=hubCanvases[theme][card];
        return canvas.update(face,()->PaintTape.record(()->HubPaint.paint(canvas.image,face)))?canvas:null;
    }
    boolean hubIn(long moment) {
        for (var all:hubCanvases) if (!since(all,moment)) return false;
        return true;
    }
    Canvas pages(Menu.PagesLook look) {
        var canvas=themed(pagesCanvas,look.style(),"studio_pages",KillStudio.Pages.ART_W,KillStudio.Pages.ART_H);
        return canvas.update(look,()->PaintTape.record(()->Menu.paintPages(canvas.image,look)))?canvas:null;
    }

    private record BoardKey(int revision,Appearance style) {}
    private record MorphKey(List<Integer> keys,boolean hot,Appearance style) {}
    private Canvas keyboardCanvas,morphCanvas;
    private Slot keyHighlight;
    private boolean boardCurrent;
    /** Paints the board and the pieces of its opening animation. True when both exist. */
    boolean keyboard(ShortcutDialog dialog,Appearance style,boolean hot) {
        if (keyboardCanvas==null) {
            keyboardCanvas=canvas("shortcut_dialog",ShortcutDialog.W,ShortcutDialog.H);
            morphCanvas=new Canvas("shortcut_morph",ShortcutArt.MORPH_W*2,ShortcutArt.MORPH_H*2);
            var mask=new BufferedImage(96,96,BufferedImage.TYPE_INT_ARGB);
            Menu.render(mask,96,96,style,m->{
                m.g.setColor(java.awt.Color.WHITE);
                m.g.fillRoundRect(0,0,96,96,20,20);
            });
            keyHighlight=mask("shortcut_hover",mask);
        }
        var key=new BoardKey(dialog.revision,style);
        keyboardCanvas.update(key,()->PaintTape.record(()->ShortcutArt.paint(keyboardCanvas.image,style,dialog)));
        boardCurrent=key.equals(keyboardCanvas.shown);
        var morph=new MorphKey(MenuKey.current(),hot,style);
        morphCanvas.update(morph,()->()->ShortcutArt.paintMorph(morphCanvas.image,style,morph.keys,hot));
        return keyboardCanvas.shown!=null && morphCanvas.shown!=null;
    }
    boolean keyboardCurrent() { return boardCurrent; }
    Identifier keyboard() { return keyboardCanvas.slot.id; }
    TextureSetup keyboardSetup() { return keyboardCanvas.slot.setup(); }
    IconLayer.Icon[] keyboardIcons() { return keyboardCanvas.icons; }
    Identifier keyHighlight() { return keyHighlight.id; }
    Identifier keyboardMorph() { return morphCanvas.slot.id; }

    private record PickerKey(int revision,boolean light) {}
    private Canvas pickerCanvas;
    // Render thread: the state recorded into the cached background.
    private BufferedImage pickerBase;
    private double pickerHue=-1;
    private boolean pickerLight;
    private int pickerHeader;
    /** True when the texture shows the latest state of the picker. */
    boolean picker(ColorPicker picker,Appearance style) {
        if (pickerCanvas==null) {
            pickerCanvas=canvas("picker",ColorPicker.W,ColorPicker.H);
            pickerBase=image(ColorPicker.W,ColorPicker.H);
        }
        var key=new PickerKey(picker.revision,style.light());
        pickerCanvas.update(key,()->PaintTape.record(()->{
            int header=picker.hover==ColorPicker.CLOSE || picker.hover==ColorPicker.RESET || picker.hover==ColorPicker.MOVE ? picker.hover : -1;
            if (pickerHue!=picker.hue || pickerLight!=style.light() || header!=pickerHeader) {
                Menu.paintPickerBackground(pickerBase,picker,style);
                pickerHue=picker.hue;
                pickerLight=style.light();
                pickerHeader=header;
            }
            Menu.paintPickerFields(pickerCanvas.image,pickerBase,picker,style);
        }));
        return key.equals(pickerCanvas.shown);
    }
    TextureSetup picker() { return pickerCanvas.slot.setup(); }
    IconLayer.Icon[] pickerIcons() { return pickerCanvas.icons; }

    private record PadKey(int look,int hover,int accent,Appearance style) {}
    private Canvas padCanvas;
    /** The window for drawing a crosshair. True once it is painted. */
    boolean pad(CrosshairPad pad,Appearance style) {
        if (padCanvas==null) padCanvas=canvas("crosshair_pad",CrosshairPad.W,CrosshairPad.H);
        // The pixel under the cursor is live.
        int hover=pad.hover>=CrosshairPad.CELLS || pad.hover==CrosshairPad.MOVE || pad.hover==CrosshairPad.NOTHING?-1:pad.hover;
        return padCanvas.update(new PadKey(pad.look,hover,CrosshairPad.swatch(CrosshairPad.SWATCHES_COUNT-1),style),
                ()->PaintTape.record(()->Menu.paintPad(padCanvas.image,pad,style)));
    }
    TextureSetup pad() { return padCanvas.slot.setup(); }
    IconLayer.Icon[] padIcons() { return padCanvas.icons; }

    private Canvas titleCanvas;
    /** The shapes of the logo and of the version. Null until painted. */
    TextureSetup title() {
        if (titleCanvas==null) titleCanvas=canvas("title",TitleMark.OWN_W,TitleMark.OWN_H);
        return titleCanvas.update(nova.boot.Boot.version(),()->()->TitleMark.paint(titleCanvas.image))?titleCanvas.slot.setup():null;
    }

    private record InputKey(String text,int caret,int anchor,double focus,Appearance style) {}
    private Canvas inputCanvas,cursorCanvas;
    /** Null until the field has been painted once. */
    Identifier input(MenuSearch search,Appearance style,int blink) {
        if (inputCanvas==null) inputCanvas=canvas("input",Menu.FIELD_W,56);
        double focus=search.focusAmount();
        var key=new InputKey(search.query,search.caret,search.anchor,focus,style);
        inputCanvas.update(key,()->PaintTape.record(()->Menu.paintInput(inputCanvas.image,style,search,focus,
                focus==1?0:blink/255.0)));
        if (focus==1) {
            if (cursorCanvas==null) cursorCanvas=canvas("input_cursor",Menu.FIELD_W,56);
            cursorCanvas.update(key,()->PaintTape.record(()->Menu.paintInput(cursorCanvas.image,style,search,1,1)));
        }
        if (inputCanvas.shown==null) return null;
        var withCursor=blinkingInput();
        return blink==255 && withCursor!=null?withCursor:inputCanvas.slot.id;
    }
    IconLayer.Icon[] inputIcons() { return inputCanvas.icons; }

    /** The same field with its caret. Null while the focus animation draws the caret itself. */
    Identifier blinkingInput() {
        return inputCanvas.shown instanceof InputKey field && field.focus==1 && cursorCanvas!=null
                && cursorCanvas.shown!=null?cursorCanvas.slot.id:null;
    }

    private Canvas frameCanvas,glintCanvas,badgeCanvas;
    // Artwork thread only.
    private BufferedImage badgeBase;
    private BadgeKey badgeShown;
    private record BadgeKey(int accent,int percent,int width,int height,Appearance style) {
        boolean sameBase(BadgeKey other) { return other!=null && accent==other.accent && style.light()==other.style.light(); }
    }

    /** True when the frame, its glint and the readout are painted. */
    boolean scaleFrame(Appearance style,int accent,int percent,int width,int height) {
        if (frameCanvas==null) {
            frameCanvas=new Canvas("scale_frame",Menu.FRAME_TILE,Menu.FRAME_TILE);
            glintCanvas=new Canvas("scale_glint",Menu.GLINT_W,Menu.GLINT_H);
            badgeCanvas=canvas("scale_badge",Menu.BADGE_W,Menu.BADGE_H);
        }
        boolean ready=frameCanvas.update("frame",()->()->Menu.paintScaleFrame(frameCanvas.image));
        ready&=glintCanvas.update("glint",()->()->Menu.paintScaleGlint(glintCanvas.image));
        var key=new BadgeKey(accent,percent,width,height,style);
        ready&=badgeCanvas.update(key,()->()->{
            if (badgeBase==null) badgeBase=image(Menu.BADGE_W,Menu.BADGE_H);
            if (!key.sameBase(badgeShown)) Menu.paintBadgeBackground(badgeBase,style,accent);
            badgeShown=key;
            Menu.paintScaleBadge(badgeCanvas.image,badgeBase,style,percent,width,height);
        });
        return ready;
    }
    Identifier scaleFrame() { return frameCanvas.slot.id; }
    Identifier scaleGlint() { return glintCanvas.slot.id; }
    Identifier scaleBadge() { return badgeCanvas.slot.id; }

    private final java.util.Map<Integer,Canvas> highlights=new java.util.HashMap<>();
    /** Null until painted. */
    Identifier resultHighlight(int width,int height) {
        int key=(width<<16)|height;
        var canvas=highlights.computeIfAbsent(key,k->canvas("search_highlight_"+width+"x"+height,width,height));
        boolean ready=canvas.update(key,()->()->Menu.paintResultHighlight(canvas.image,width,height));
        return ready?canvas.slot.id:null;
    }

    private record ResultKey(int revision,boolean light,int accent,int tone,int glow) {}
    private Canvas resultCanvas,starCanvas,dotCanvas;
    /** Null until painted. */
    Identifier dot() {
        if (dotCanvas==null) dotCanvas=canvas("scroll_dot",Menu.DOT,Menu.DOT);
        return dotCanvas.update("dot",()->()->Menu.paintDot(dotCanvas.image))?dotCanvas.slot.id:null;
    }
    /** A white star for the small rooms in the search. Null until painted. */
    Identifier studioStar() {
        if (starCanvas==null) starCanvas=canvas("search_star",Menu.STUDIO_STAR,Menu.STUDIO_STAR);
        return starCanvas.update("star",()->()->Menu.paintStudioStar(starCanvas.image))?starCanvas.slot.id:null;
    }
    /** Null until painted. */
    Identifier results(MenuSearch search,Appearance style) {
        if (resultCanvas==null) resultCanvas=canvas("results",MenuSearch.WIDTH,MenuSearch.PICTURE);
        boolean ready=resultCanvas.update(new ResultKey(search.revision,style.light(),style.visibleAccent(),StudioPanel.card(0),StudioPanel.card(1)),
                ()->PaintTape.record(()->Menu.paintResults(resultCanvas.image,style,search)));
        return ready?resultCanvas.slot.id:null;
    }
    IconLayer.Icon[] resultIcons() { return resultCanvas.icons; }

    @Override public void close() {
        for (var canvas:new Canvas[]{titleCanvas,badgeCanvas,glintCanvas,frameCanvas,inputCanvas,cursorCanvas,resultCanvas,starCanvas,dotCanvas,hintCanvas,
                padCanvas,pickerCanvas,keyboardCanvas,dialogCanvas,morphCanvas,iconCanvas}) if (canvas!=null) canvas.release();
        for (var both:new Canvas[][]{studioCanvas,killCanvas,pagesCanvas,emoteCanvases[0],emoteCanvases[1]}) if (both!=null) for (var canvas:both) if (canvas!=null) canvas.release();
        if (friendsAtlas!=null) friendsAtlas.close();
        highlights.values().forEach(Canvas::release);
        if (keyHighlight!=null) keyHighlight.release();
        if (dark!=null) dark.release();
        if (light!=null) light.release();
        hover.release();
        subHover.release();
    }
}
