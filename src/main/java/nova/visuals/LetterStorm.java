package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Future;
import java.util.function.ObjIntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * The page of the settings changes its language: every letter leaves its place and flies into the chosen language, and the letters of the
 * new texts come out of it and land where they belong. Meanwhile the page itself is shown without texts. The letters are one draw call,
 * and letters.vsh moves them.
 */
final class LetterStorm {
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/letters"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/letters"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/letters"))
            .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGBA32_FLOAT)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT).addAttribute("Flight",GpuFormat.RGBA32_FLOAT).build())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Sheet",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();

    /** In seconds. The first ones are repeated in letters.vsh. */
    private static final double COME=.50,FADE=.12,END=1.95;
    /** The capsule needs this long to reach the language. */
    private static final double GLIDE=.22;
    /** Four megabytes for each frame. */
    private static final int PART=1<<22;
    private static final int FLOATS=10,TRAIL=4,SPARKS=420;
    private static final int LEAVES=0,COMES=1,SPARK=2,CLOTH=3;
    /** The colors of the letters on their way: those of the flag, bright on the dark theme and deep on the light one. */
    private static final int[][] DARK={{0x5b8def,0xffffff,0xff4560},{0x3b9bff,0xffd92e,0x7cbcff},{0xffffff,0x4e86ff,0xff4b40},
            {0xff4a45,0xffc93a,0xffdf86},{0x2fcb74,0xff4a3d,0xffe14a},{0xffffff,0xff4560,0xff8fa0}},
            LIGHT={{0x1d4fb8,0xc8102e,0x5e6b8c},{0x0057b7,0xd9a400,0x2f7fd6},{0x0039a6,0xd52b1e,0x6e7a99},
            {0xc21b22,0xd99f00,0xe0573a},{0x07803f,0xda291c,0xd9a400},{0xdc143c,0x7d86a0,0xe85a74}};

    /** A text of a surface: this much is added to its place there. */
    private record Text(Letters.Line line,double density,double x,double y) {}
    private record Built(ByteBuffer pixels,int width,int height,ByteBuffer vertices,int quads) {
        void free() {
            MemoryUtil.memFree(pixels);
            MemoryUtil.memFree(vertices);
        }
    }

    final int language;
    private final float centerX,centerY,far;
    private final MenuTextures textures;
    private final boolean light;
    private final int page;
    private final long asked=System.nanoTime();
    private Future<Map<String,String>> words;
    private MenuTextures.Palette old,silent;
    private List<Text> before;
    private Future<Built> job;
    private Built built;
    private GpuTexture sheet;
    private GpuTextureView sheetView;
    private GpuBuffer buffer;
    private int quads,sent;
    private long started;
    private boolean closed;

    LetterStorm(int language,int page,MenuTextures textures,boolean light,double centerX,double centerY) {
        this.language=language;
        this.page=page;
        this.textures=textures;
        this.light=light;
        this.centerX=(float)centerX;
        this.centerY=(float)centerY;
        far=(float)reach(centerX,centerY);
        words=Workers.FILES.submit(()->Lang.read(language));
    }

    /** From the flag to the farthest corner of the menu. */
    private static double reach(double x,double y) { return Math.hypot(Math.max(x,Menu.WIDTH-x),Math.max(y,Menu.HEIGHT-y))+1; }

    /** What the menu shows now. */
    MenuTextures.Palette shown() { return started!=0?silent:textures.palette(light); }
    private double elapsed,pace=1;
    private long last;
    /** Another language has been chosen already. */
    void rush() { pace=2.6; }
    /** How strongly the chosen language draws the letters in, from 0 to 1. */
    double pull(long now) {
        if (started==0) return Math.clamp((now-asked)*1e-9/GLIDE,0,1);
        return Math.clamp(1-(elapsed-COME-.1)/.55,0,1);
    }
    /** The moment when the letters turn into the new ones: 1 and then fading. */
    double flash() { return started==0 || elapsed<COME-.06?0:Math.exp(-(elapsed-COME+.06)*3.4); }

    /**
     * One step before each frame. The updater brings a palette up to date with the menu, the number is the control under the cursor.
     * True as soon as the page with the new texts is ready to be shown.
     */
    boolean advance(long now,boolean resting,Navigation navigation,int control,ObjIntConsumer<MenuTextures.Palette> updater) {
        if (words!=null) {
            if (!resting || !words.isDone()) return false;
            old=textures.palette(light);
            before=texts(old,navigation);
            old.frozen=true;
            Lang.use(language,PixelPatch.result(words));
            words=null;
            Friends.changedWords();
            silent=textures.silent(light);
            return false;
        }
        if (before!=null) {
            textures.hurry();
            updater.accept(silent,-1);
            if (!silent.ready(page)) return false;
            var after=texts(silent,navigation);
            var first=before;
            before=null;
            job=Workers.POOL.submit(()->build(first,after,centerX,centerY));
            return false;
        }
        if (job!=null) {
            if (!job.isDone()) return false;
            built=PixelPatch.result(job);
            job=null;
            quads=built.quads;
            var device=RenderSystem.getDevice();
            sheet=device.createTexture("Nova letters",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,built.width,built.height,1,1);
            sheetView=device.createTextureView(sheet);
            buffer=device.createBuffer(()->"Nova letters",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,built.vertices.remaining());
            device.createCommandEncoder().writeToBuffer(buffer.slice(),built.vertices);
            EffectQuads.prepare(6*quads);
            return false;
        }
        if (built!=null) {
            int stride=4*built.width,rows=Math.min(built.height-sent,PART/stride);
            if (rows>0) RenderSystem.getDevice().createCommandEncoder().writeToTexture(sheet,MemoryUtil.memSlice(built.pixels,sent*stride,rows*stride),0,0,0,sent,built.width,rows);
            sent+=rows;
            if (sent<built.height) return false;
            built.free();
            built=null;
        }
        if (started==0) {
            if ((now-asked)*1e-9<GLIDE) return false;
            started=last=now;
        }
        elapsed+=Math.min((now-last)*1e-9,.05)*pace;
        last=now;
        if (elapsed<FADE+.04) return false;
        // Nobody sees the old pictures any more. They get the new texts.
        old.frozen=false;
        updater.accept(old,control);
        return elapsed>=END && old.fresh(page);
    }
    /** The rest of the pictures with the old texts, above the page without them. */
    void fade(GuiGraphicsExtractor g,Navigation navigation) {
        double opacity=started==0?0:1-elapsed/FADE;
        if (opacity<=0) return;
        int color=(int)Math.round(255*opacity)<<24|0xffffff;
        PageMotion.draw((surface,top,height,x,y,zoom,alpha)->{
            if (surface==PageMotion.Surface.SHELL || surface==PageMotion.Surface.STATS) return;
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate((float)x,(float)y);
            g.blit(RenderPipelines.GUI_TEXTURED,old.get(surface).id,0,0,0,top,surface.width,height,surface.width,height,surface.width,surface.height,color);
            pose.popMatrix();
        },page,PageMotion.duration(page,false)+1,1,false,navigation);
    }

    /** All texts that can be seen on the page at rest. */
    private List<Text> texts(MenuTextures.Palette palette,Navigation navigation) {
        var all=new ArrayList<Text>();
        PageMotion.draw((surface,top,height,x,y,zoom,alpha)->{
            var lines=palette.lines(surface);
            if (lines.length==0) return;
            double density=palette.density(surface);
            for (var line:lines) {
                double at=line.y()/density-line.font().getSize2D()*.35;
                if (at>=top && at<top+height) all.add(new Text(line,density,x,y-top));
            }
        },page,PageMotion.duration(page,false)+1,1,false,navigation);
        return all;
    }

    // ---- On a worker ----
    private static final class Vertices {
        private float[] data=new float[1<<16];
        private int at;
        void quad(double l,double t,double r,double b,double cx,double cy,double u0,double v0,double u1,double v1,double delay,double seed,int kind,int ghost) {
            if (at+4*FLOATS>data.length) data=java.util.Arrays.copyOf(data,2*data.length);
            for (int i=0;i<4;i++) {
                boolean right=i>1,low=i==1 || i==2;
                data[at++]=(float)(right?r:l);
                data[at++]=(float)(low?b:t);
                data[at++]=(float)cx;
                data[at++]=(float)cy;
                data[at++]=(float)(right?u1:u0);
                data[at++]=(float)(low?v1:v0);
                data[at++]=(float)delay;
                data[at++]=(float)seed;
                data[at++]=kind;
                data[at++]=ghost;
            }
        }
    }
    private static Built build(List<Text> before,List<Text> after,double x,double y) {
        var texts=new ArrayList<Text>();
        var kinds=new ArrayList<Integer>();
        var letters=new Letters();
        // Words that are the same in both languages fly as well: nothing may stay behind on the flag.
        for (var text:after) {
            letters.add(text.line,texts.size());
            texts.add(text);
            kinds.add(COMES);
        }
        for (var text:before) {
            letters.add(text.line,texts.size());
            texts.add(text);
            kinds.add(LEAVES);
        }
        var image=letters.paint();
        var out=new Vertices();
        var random=new Random(7);
        double w=image.getWidth(),h=image.getHeight(),far=reach(x,y);
        out.quad(0,0,Menu.WIDTH,Menu.HEIGHT,x,y,-1,-1,1,1,0,0,CLOTH,0);
        for (int i=0;i<SPARKS;i++) {
            // The first ones go with the old letters, the others come out with the new ones.
            double angle=random.nextDouble()*2*Math.PI,away=140+1000*Math.sqrt(random.nextDouble()),size=3+7*Math.pow(random.nextDouble(),2),seed=random.nextDouble();
            double cx=x+away*Math.cos(angle),cy=y+away*.72*Math.sin(angle);
            out.quad(cx-size,cy-size,cx+size,cy+size,cx,cy,-1,-1,1,1,(i%3==0?0:10)+ThemeTransition.time(away/far)+.12*random.nextDouble(),seed,SPARK,0);
        }
        // The trails lie below all letters.
        for (int ghost=TRAIL;ghost>=0;ghost--) {
            random.setSeed(11);
            for (var letter:letters.letters) {
                var text=texts.get(letter.line());
                int kind=kinds.get(letter.line());
                double seed=random.nextDouble(),d=text.density;
                double l=text.x+letter.x()/d,t=text.y+letter.y()/d,r=l+letter.w()/d,b=t+letter.h()/d,cx=(l+r)*.5,cy=(t+b)*.5;
                // It leaves when the edge of the circle reaches it.
                double delay=ThemeTransition.time(Math.hypot(cx-x,cy-y)/far)+.045*seed;
                out.quad(l,t,r,b,cx,cy,letter.u()/w,letter.v()/h,(letter.u()+letter.w())/w,(letter.v()+letter.h())/h,delay,seed,kind,ghost);
            }
        }
        var vertices=MemoryUtil.memAlloc(4*out.at);
        vertices.asFloatBuffer().put(out.data,0,out.at);
        return new Built(PixelPatch.pack(PixelPatch.argb(image),image.getWidth(),0,0,image.getWidth(),image.getHeight()),image.getWidth(),image.getHeight(),vertices,out.at/(4*FLOATS));
    }

    // ---- Above the finished GUI ----
    private static LetterStorm next;
    private final Matrix3x2f pose=new Matrix3x2f();
    /** Draws the letters at the end of this frame, with the pose of the menu. */
    void show(Matrix3x2f menu) {
        if (started==0) return;
        pose.set(menu);
        next=this;
    }
    static void draw() {
        var storm=next;
        next=null;
        if (storm!=null && !storm.closed) storm.paint();
    }
    private void paint() {
        var game=Minecraft.getInstance();
        var target=game.gameRenderer.mainRenderTarget();
        var view=target.getColorTextureView();
        var pipeline=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (view==null || pipeline==null) return;
        float unit=game.getWindow().getGuiScale(),sx=2*unit/target.getColorTexture().getWidth(0),sy=2*unit/target.getColorTexture().getHeight(0);
        // From the units of the menu straight to the screen.
        var matrix=new Matrix4f(pose.m00*sx,-pose.m01*sy,0,0, pose.m10*sx,-pose.m11*sy,0,0, 0,0,1,0, pose.m20*sx-1,1-pose.m21*sy,0,1);
        int accent=HudSettings.style().visibleAccent();
        var flag=(light?LIGHT:DARK)[language];
        var colors=new Matrix4f();
        for (int i=0;i<3;i++) colors.setColumn(i,new Vector4f((flag[i]>>16&255)/255f,(flag[i]>>8&255)/255f,(flag[i]&255)/255f,i==0?far:i==1?language:0));
        var color=new Vector4f((accent>>16&255)/255f,(accent>>8&255)/255f,(accent&255)/255f,(float)elapsed);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova letters",view,Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(matrix,color,new Vector3f(centerX,centerY,light?1:0),colors));
            pass.setUniform("Sheet",sheetView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setVertexBuffer(0,buffer.slice());
            EffectQuads.draw(pass,6*quads);
        }
    }

    /** The language is used in any case, also when nobody sees the letters any more. */
    void close() {
        if (closed) return;
        closed=true;
        if (words!=null) {
            var last=words;
            var game=Minecraft.getInstance();
            Workers.FILES.execute(()->{
                var book=PixelPatch.result(last);
                game.execute(()->{
                    if (HudSettings.language()!=language) return;
                    Lang.use(language,book);
                    Friends.changedWords();
                });
            });
        }
        if (old!=null) old.frozen=false;
        if (silent!=null) silent.release();
        if (job!=null) {
            var last=job;
            Workers.POOL.execute(()->PixelPatch.result(last).free());
        }
        if (built!=null) built.free();
        if (sheetView!=null) sheetView.close();
        if (sheet!=null) sheet.close();
        if (buffer!=null) buffer.close();
    }
}
