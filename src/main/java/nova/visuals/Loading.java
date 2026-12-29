package nova.visuals;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import net.minecraft.util.thread.BlockableEventLoop;
import nova.visuals.mixin.PipelineCacheAccessor;
import nova.visuals.mixin.RenderSystemAccessor;
import org.joml.Matrix3x2f;
import org.lwjgl.sdl.SDLVideo;

/**
 * The loading screen of the mod in place of the red one, and the window of the game, which starts maximized.
 * Two lights draw the outline of the logo, its color rises, the name comes letter by letter, and in the
 * end everything opens from the middle. loading.fsh draws all of it from one picture that is painted in the
 * background. LoadingSteps keeps it moving while the game works.
 */
final class Loading extends LoadingOverlay {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/loading");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/loading"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0,DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    /** Seconds: the way in over a running game, the opening, the way out, and the last bit of the bar before it. */
    private static final double ENTER=.3,OPEN=2,LEAVE=.8,FULL=.3;
    /** Without a picture or in a hidden window nobody waits for the opening longer than this. */
    private static final double PATIENCE=4;
    /** Nanoseconds: what the game may do between two frames of the loading screen. */
    private static final long WORK=6_000_000;
    /** The dark of the shader in the middle, for the frames before the picture is there. */
    private static final int DARK=0xff0b0911;

    // ---- The picture, in units of a window that is 1080 high, from its middle. loading.fsh knows these numbers. ----
    private static final int W=900,H=520,X=-450,Y=-290,LOGO_Y=-84,LOGO=280,SPLIT=34,NAME_Y=100,BAR_Y=176,BAR=150;
    private static Future<PixelPatch> art;
    private static boolean broken;
    /** The loading screen that is shown now. The server thread asks for it too. */
    static volatile Loading active;
    /** The classes for the first tick are still on their way. */
    private static Future<?> classes;

    /** Main thread, once, while the game still builds itself: the window is there and nothing is drawn yet. */
    static void begin() {
        var game=Minecraft.getInstance();
        // An update asks for the pipelines as well, but from the background and in a running game.
        if (game==null || !RenderSystem.isOnRenderThread() || game.gui!=null || game.getWindow()==null) return;
        long window=game.getWindow().handle();
        // The tests need a window of a fixed size.
        if (!"keep".equals(System.getProperty("nova.window"))
                && (SDLVideo.SDL_GetWindowFlags(window)&(SDLVideo.SDL_WINDOW_FULLSCREEN|SDLVideo.SDL_WINDOW_MAXIMIZED))==0) {
            SDLVideo.SDL_MaximizeWindow(window);
            SDLVideo.SDL_SyncWindow(window);
        }
        // In the order of one thread: Core.start connects everything else after it.
        Workers.FILES.execute(()->{
            Weaver.weave(LoadingSteps.class,true);
            Weaver.connect();
        });
        classes=Workers.POOL.submit(Loading::read);
        var size=game.getWindow().queryFramebufferSize();
        paint(size.width(),size.height());
    }
    /** Any thread. The first tick needs so many classes that the game would stand still for half a second. */
    private static void read() {
        // Everything stops for a moment while the patches go in. With their classes at hand that is over before the first frame.
        for (var method:Patches.class.getDeclaredMethods()) {
            var patch=method.getAnnotation(Patch.class);
            if (patch!=null) try { Class.forName(patch.in(),false,nova.boot.Boot.class.getClassLoader()); }
            catch (ClassNotFoundException | LinkageError e) { /* Weaver tells about it. */ }
        }
        for (var type:new Class<?>[]{PracticeArena.class,PvpArena.class,FakePlayer.class,Zoom.class,Freelook.class,EmoteWheel.class,Emotes.class,
                Updater.class,Friends.class,FriendLooks.class,Worlds.class,TimeWeather.class,WatermarkPing.class,HomePage.Speed.class,ServerPolicy.class,
                Panels.class,Panel.class,NotificationsHud.class,UpdateCard.class,KnockHud.class}) {
            // The question about its methods makes Java read the class and what it needs, but nothing of it runs yet.
            try { type.getDeclaredMethods(); }
            catch (LinkageError e) { System.err.println("[Nova Visuals] Cannot read "+type.getName()+": "+e); }
        }
    }
    /** Main thread. The mod has nothing to do before the first loading is over. */
    static boolean holds() {
        var own=active;
        return own!=null && !own.over && (!own.done || classes!=null && !classes.isDone());
    }
    private static void paint(int width,int height) {
        double density=Math.clamp(Math.min(width/1920.,height/1080.),.5,2.5);
        art=Workers.POOL.submit(()->picture(density));
    }
    private static PixelPatch picture(double density) {
        int w=(int)Math.round(W*density),h=(int)Math.round(H*density),split=(int)Math.round((SPLIT-Y)*density);
        var shapes=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var lines=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var outline=NovaMark.outline(0,LOGO_Y,LOGO);
        var letters=new float[w];
        Graphics2D g=pen(shapes,density),line=pen(lines,density);
        try {
            g.fill(outline);
            line.setStroke(new BasicStroke(2.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            line.draw(outline);
            Font font=Menu.BOLD.deriveFont(66f);
            var context=g.getFontRenderContext();
            var metrics=font.getLineMetrics(Menu.NAME,context);
            double wide=font.getStringBounds(Menu.NAME,context).getWidth(),left=-wide/2;
            g.setFont(font);
            g.drawString(Menu.NAME,(float)left,NAME_Y+(metrics.getAscent()-metrics.getDescent())/2);
            // Every column belongs to a letter.
            int n=Menu.NAME.length(),from=0;
            for (int i=0;i<n;i++) {
                double end=left+font.getStringBounds(Menu.NAME.substring(0,i+1),context).getWidth();
                int to=i==n-1?w:Math.clamp((int)Math.round((end-X)*density),from,w);
                Arrays.fill(letters,from,to,i/(n-1f));
                from=to;
            }
        } finally {
            g.dispose();
            line.dispose();
        }
        int[] shape=PixelPatch.argb(shapes),edge=PixelPatch.argb(lines),out=new int[w*h];
        float[] mark=new float[w*h],name=new float[w*h],along=along(outline,density,w,h);
        for (int i=0;i<shape.length;i++) (i/w<split?mark:name)[i]=shape[i]>>>24;
        mark=TitleMark.light(mark,w,h,(float)(16.5*density));
        name=TitleMark.light(name,w,h,(float)(10*density));
        for (int i=0;i<out.length;i++) {
            int x=i%w,y=i/w;
            boolean above=y<split;
            // The light is over before the picture ends, and before the other half begins.
            double rim=Math.min(Math.min(x,w-1-x),Math.min(Math.min(y,h-1-y),Math.abs(y-split)))/(24*density);
            float halo=(above?mark:name)[i]*(float)Math.min(1,rim);
            out[i]=(above?edge[i]>>>24:0)<<24|shape[i]>>>24<<16|Math.round(255*(above?along[i]:letters[x]))<<8|Math.round(255*halo);
        }
        return new PixelPatch(PixelPatch.pack(out,w,0,0,w,h),0,0,w,h);
    }
    private static Graphics2D pen(BufferedImage image,double density) {
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        g.scale(density,density);
        g.translate(-X,-Y);
        return g;
    }
    /** Around every line how far along it a point is: from 0 where it begins over both sides to 1 where they meet. */
    private static float[] along(java.awt.Shape outline,double density,int w,int h) {
        var way=new float[w*h];
        var near=new float[w*h];
        Arrays.fill(near,Float.MAX_VALUE);
        var points=new java.util.ArrayList<double[]>();
        var at=new double[6];
        var place=AffineTransform.getScaleInstance(density,density);
        place.translate(-X,-Y);
        for (var path=outline.getPathIterator(place,.1);!path.isDone();path.next()) {
            int kind=path.currentSegment(at);
            if (kind==PathIterator.SEG_MOVETO) {
                trace(points,way,near,w,h,density);
                points.clear();
            }
            points.add(kind==PathIterator.SEG_CLOSE?points.getFirst():new double[]{at[0],at[1]});
        }
        trace(points,way,near,w,h,density);
        return way;
    }
    private static void trace(java.util.List<double[]> points,float[] way,float[] near,int w,int h,double density) {
        double all=0;
        for (int i=1;i<points.size();i++) all+=Math.hypot(points.get(i)[0]-points.get(i-1)[0],points.get(i)[1]-points.get(i-1)[1]);
        int reach=(int)Math.ceil(3*density)+1;
        double done=0;
        for (int i=1;i<points.size();i++) {
            double[] a=points.get(i-1),b=points.get(i);
            double length=Math.hypot(b[0]-a[0],b[1]-a[1]);
            int steps=Math.max(1,(int)Math.ceil(length));
            for (int s=0;s<steps;s++) {
                double u=s/(double)steps,x=a[0]+(b[0]-a[0])*u,y=a[1]+(b[1]-a[1])*u,part=(done+length*u)/all;
                float value=(float)(1-Math.abs(2*part-1));
                for (int py=Math.max(0,(int)y-reach);py<=Math.min(h-1,(int)y+reach);py++) for (int px=Math.max(0,(int)x-reach);px<=Math.min(w-1,(int)x+reach);px++) {
                    float d=(float)((px+.5-x)*(px+.5-x)+(py+.5-y)*(py+.5-y));
                    if (d>=near[py*w+px]) continue;
                    near[py*w+px]=d;
                    way[py*w+px]=value;
                }
            }
            done+=length;
        }
    }

    // ---- In place of the one of the game ----
    private static final VarHandle RELOAD=field("reload",ReloadInstance.class),FINISH=field("onFinish",Consumer.class),FADE=field("fadeIn",boolean.class);
    private static VarHandle field(String name,Class<?> type) {
        try { return MethodHandles.privateLookupIn(LoadingOverlay.class,MethodHandles.lookup()).findVarHandle(LoadingOverlay.class,name,type); }
        catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }
    /** At the end of every frame. The first frame of a loading screen is drawn anew with this one. */
    static void replace(Minecraft game,GuiRenderState gui) {
        var overlay=game.gui.overlay();
        if (overlay==null || overlay.getClass()!=LoadingOverlay.class || broken) return;
        try {
            compile();
            var own=new Loading(game,(LoadingOverlay)overlay);
            gui.reset();
            own.extractRenderState(new GuiGraphicsExtractor(game,gui,0,0),0,0,0);
            game.gui.setOverlay(own);
            active=own;
        } catch (RuntimeException | LinkageError e) {
            broken=true;
            System.err.println("[Nova Visuals] The loading screen of the game stays: "+e);
        }
    }
    /** The shaders of the mod come with the first loading. Until then the game has only its own few. */
    @SuppressWarnings("unchecked")
    private static void compile() {
        if (RenderSystemAccessor.novaVisuals$cache()!=null) return;
        PipelineCache cache;
        try {
            cache=(PipelineCache)MethodHandles.privateLookupIn(RenderSystem.class,MethodHandles.lookup())
                    .findStaticVarHandle(RenderSystem.class,"fallbackPipelineCache",PipelineCache.class).get();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        var inside=(PipelineCacheAccessor)cache;
        if (inside.novaVisuals$compiled().containsKey(PIPELINE)) return;
        var games=inside.novaVisuals$source();
        var ready=RenderSystem.getDevice().compilePipeline(PIPELINE,new ShaderSource() {
            @Override public String getShader(Identifier id,ShaderType type) {
                var own=ShaderFiles.source(id,type);
                return own!=null?own:games.getShader(id,type);
            }
            @Override public CachedIncludeSource getInclude(Identifier id) { return games.getInclude(id); }
            // It belongs to the game.
            @Override public void close() {}
        },Util.backgroundExecutor()).join().finishCompile();
        if (ready==null) throw new IllegalStateException("loading.fsh");
        cache.insert(PIPELINE,ready);
    }

    // ---- Frames while the game works, see LoadingSteps ----
    private static final MethodHandle POLL;
    static {
        try { POLL=MethodHandles.privateLookupIn(BlockableEventLoop.class,MethodHandles.lookup()).findVirtual(BlockableEventLoop.class,"pollTask",MethodType.methodType(boolean.class)); }
        catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }
    private static long shown;
    private static int calls;
    private static boolean pulsing;

    /** Main thread. True when it has done the work of this frame in place of the game. */
    static boolean work(BlockableEventLoop<?> loop) {
        var own=active;
        if (own==null || loop!=own.game || !loop.isSameThread()) return false;
        if (own.game.gui.overlay()!=own) {
            active=null;
            return false;
        }
        long until=System.nanoTime()+WORK;
        try {
            while ((boolean)POLL.invoke(loop)) if (System.nanoTime()>until) break;
        } catch (RuntimeException | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException(e); }
        return true;
    }
    static void often() { if ((++calls&127)==0) pulse(); }
    /** In the middle of a long part. Only where nothing but this screen is drawn: the rest of the game is half loaded. */
    static void pulse() {
        var own=active;
        if (own==null || pulsing || System.nanoTime()-shown<WORK || !RenderSystem.isOnRenderThread()) return;
        if (own.game.level!=null || own.game.gui.overlay()!=own || own.entered<1 || own.done || own.game.getWindow().isIconified()) return;
        pulsing=true;
        try { own.game.renderFrame(false); }
        finally {
            pulsing=false;
            shown=System.nanoTime();
            forget(own.game);
        }
    }
    /** The game remembers the font it has drawn with last. In such a frame that may be the empty one, and all of its text would stay without letters. */
    private static void forget(Minecraft game) {
        try {
            var fonts=(FontManager)Fonts.MANAGER.get(game);
            Fonts.FORGET.invoke(Fonts.ALL.get(fonts));
            Fonts.FORGET.invoke(Fonts.PLAIN.get(fonts));
        } catch (RuntimeException | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException(e); }
    }
    private static final class Fonts {
        static final VarHandle MANAGER,ALL,PLAIN;
        static final MethodHandle FORGET;
        static {
            try {
                var type=Class.forName("net.minecraft.client.gui.font.FontManager$CachedFontProvider");
                var in=MethodHandles.privateLookupIn(FontManager.class,MethodHandles.lookup());
                MANAGER=MethodHandles.privateLookupIn(Minecraft.class,MethodHandles.lookup()).findVarHandle(Minecraft.class,"fontManager",FontManager.class);
                ALL=in.findVarHandle(FontManager.class,"anyGlyphs",type);
                PLAIN=in.findVarHandle(FontManager.class,"nonFishyGlyphs",type);
                FORGET=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVirtual(type,"invalidate",MethodType.methodType(void.class))
                        .asType(MethodType.methodType(void.class,Object.class));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot reach the fonts of the game",e); }
        }
    }
    /** The fonts can be missing in such a frame. */
    static boolean pulsing() { return pulsing; }

    private final Minecraft game;
    private final ReloadInstance reload;
    private final Consumer<Optional<Throwable>> finish;
    /** A game is running behind it. */
    private final boolean over;
    private final int accent=HudSettings.style().visibleAccent();
    private GpuTexture texture;
    private GpuTextureView view;
    private long last,ready;
    private double entered,opened,left,progress;
    private boolean done;

    @SuppressWarnings("unchecked")
    private Loading(Minecraft game,LoadingOverlay old) {
        this(game,(ReloadInstance)RELOAD.get(old),(Consumer<Optional<Throwable>>)FINISH.get(old),(boolean)FADE.get(old));
    }
    private Loading(Minecraft game,ReloadInstance reload,Consumer<Optional<Throwable>> finish,boolean over) {
        super(game,reload,finish,over);
        this.game=game;
        this.reload=reload;
        this.finish=finish;
        this.over=over;
        if (art==null) paint(game.getWindow().getWidth(),game.getWindow().getHeight());
    }

    @Override public void tick() {
        // The first loading always shows the whole opening. Later it only has to cover the game.
        if (done || !reload.isDone()) return;
        if (ready==0) ready=System.nanoTime();
        if ((over?entered<1:opened<OPEN) && System.nanoTime()-ready<PATIENCE*1e9) return;
        done=true;
        try {
            reload.checkExceptions();
            finish.accept(Optional.empty());
        } catch (Throwable e) { finish.accept(Optional.of(e)); }
        var screen=game.gui.screen();
        if (screen!=null) screen.init(game.getWindow().getGuiScaledWidth(),game.getWindow().getGuiScaledHeight());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float delta) {
        long now=System.nanoTime();
        // The game stands still for moments while it loads. The motion waits then and does not jump.
        double dt=last==0?0:Math.min((now-last)*1e-9,.04);
        last=shown=now;
        collect();
        entered=over?Math.min(1,entered+dt/ENTER):1;
        if (texture!=null) opened+=dt;
        progress+=((done?1:reload.getActualProgress())-progress)*(1-Math.exp(-dt*(done?14:6)));
        if (done) left+=dt;
        double gone=Math.clamp((left-FULL)/LEAVE,0,1);

        if (gone>=1) {
            close();
            game.gui.setOverlay(null);
            active=null;
        }
        var screen=game.gui.screen();
        if ((entered<1 || gone>0) && screen!=null) screen.extractRenderStateWithTooltipAndSubtitles(g,done?0:mouseX,done?0:mouseY,delta);
        else game.gui.hud.extractDeferredSubtitles();
        if (gone>=1) return;

        var gui=game.gameRenderer.gameRenderState().guiRenderState;
        if (entered>=1 && gone<=0) ARGB.setVector4fFromARGB32(gui.clearColorOverride,DARK);
        g.nextStratum();
        int w=g.guiWidth(),h=g.guiHeight(),alpha=(int)Math.round(255*entered);
        if (texture==null) {
            g.fill(0,0,w,h,alpha<<24|DARK&0xffffff);
            return;
        }
        float scale=Math.min(w/1920f,h/1080f);
        var setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        var pose=new Matrix3x2f().translate(w*.5f,h*.5f).scale(scale,scale);
        int time=(int)(opened*1024)&0xffff,color=alpha<<24|accent&0xffffff;
        float x=w*.5f/scale,y=h*.5f/scale;
        var all=new ScreenRectangle(0,0,w,h);
        gui.addGuiElement(new Quad(setup,pose,all,-x,-y,x,y,0,0,color,time,
                gone>0?32768+(int)Math.round(32767*gone):(int)Math.round(32767*Math.min(1,opened/OPEN))));
        double bar=Math.clamp((opened-1.15)/.6,0,1),stays=1-Math.clamp(gone/.3,0,1);
        int seen=(int)Math.round(alpha*Math.min(1,bar*3)*stays);
        if (seen>0) gui.addGuiElement(new Quad(setup,pose,all,-BAR-40,BAR_Y-40,BAR+40,BAR_Y+40,16384,-BAR_Y,seen<<24|accent&0xffffff,time,
                (int)Math.round(1023*Math.clamp(progress,0,1))<<6|(int)Math.round(63*bar)));
    }
    private void collect() {
        if (texture!=null || art==null || !art.isDone()) return;
        var job=art;
        art=null;
        PixelPatch picture;
        try { picture=PixelPatch.result(job); }
        catch (IllegalStateException e) {
            System.err.println("[Nova Visuals] The loading screen stays empty: "+e.getCause());
            return;
        }
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova loading",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,picture.w(),picture.h(),1,1);
        view=device.createTextureView(texture);
        picture.upload(texture);
    }
    private void close() {
        if (texture==null) return;
        view.close();
        texture.close();
        texture=null;
    }

    private record Quad(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float x0,float y0,float x1,float y1,float u,float v,
                        int color,int time,int phase) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            vertex(out,x0,y0);
            vertex(out,x0,y1);
            vertex(out,x1,y1);
            vertex(out,x1,y0);
        }
        private void vertex(VertexConsumer out,float x,float y) {
            out.addVertexWith2DPose(pose,x,y).setColor(color).setUv(x+u,y+v).setUv2(time,phase);
        }
    }
}
