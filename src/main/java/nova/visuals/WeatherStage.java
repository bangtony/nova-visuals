package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryUtil;

/** Draws the weather over a picture of blocks and its depth: the snow, the water or the autumn on them, the fog and what falls. */
final class WeatherStage {
    private static Identifier shader(String name) { return Identifier.fromNamespaceAndPath("nova_visuals","core/"+name); }
    private static final Identifier SCREEN=shader("weather_screen");
    private static BindGroupLayout.Builder layout() {
        return BindGroupLayout.builder().withUniform("Weather",UniformType.UNIFORM_BUFFER)
                .withUniform("Ground",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Noise",UniformType.COMBINED_IMAGE_SAMPLER);
    }
    private static RenderPipeline.Builder pipeline(String name,Identifier vertex,String fragment,BindGroupLayout layout) {
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(vertex).withFragmentShader(shader(fragment)).withBindGroupLayout(layout).withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
    }
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    private static RenderPipeline cover(boolean world,boolean wet) {
        var layout=layout().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Prints",UniformType.COMBINED_IMAGE_SAMPLER);
        if (world) layout.withUniform("Fog",UniformType.UNIFORM_BUFFER).withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER);
        if (wet) layout.withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER);
        var out=pipeline("weather_cover"+(world?"":"_preview")+(wet?"_wet":""),SCREEN,"weather_cover",layout.build()).withColorTargetState(OVER);
        if (world) out.withShaderDefine("WORLD");
        if (wet) out.withShaderDefine("WET");
        return out.build();
    }
    private static RenderPipeline autumn(boolean world) {
        var layout=layout().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER);
        if (world) layout.withUniform("Fog",UniformType.UNIFORM_BUFFER).withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER);
        var out=pipeline("weather_autumn"+(world?"":"_preview"),SCREEN,"weather_autumn",layout.build()).withColorTargetState(OVER);
        if (world) out.withShaderDefine("WORLD");
        return out.build();
    }
    private static RenderPipeline fall(boolean world,String name) {
        var layout=layout();
        if (world) layout.withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER);
        if (world && name.equals("weather_leaves")) layout.withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER);
        var out=pipeline(name+(world?"":"_preview"),shader(name),name,layout.build())
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(false);
        if (world) out.withShaderDefine("WORLD");
        return out.build();
    }
    private static final BindGroupLayout STAMP=BindGroupLayout.builder().withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Noise",UniformType.COMBINED_IMAGE_SAMPLER).build();
    static final RenderPipeline SNOW=cover(true,false),SNOW_PREVIEW=cover(false,false),WET=cover(true,true),WET_PREVIEW=cover(false,true),
            AUTUMN=autumn(true),AUTUMN_PREVIEW=autumn(false),FALL=fall(true,"weather_fall"),FALL_PREVIEW=fall(false,"weather_fall"),
            LEAVES=fall(true,"weather_leaves"),LEAVES_PREVIEW=fall(false,"weather_leaves"),
            MIST=pipeline("weather_mist",SCREEN,"weather_mist",layout().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build()).withColorTargetState(ColorTargetState.DEFAULT).build(),
            AIR=pipeline("weather_air",SCREEN,"weather_air",layout().withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Mist",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Soft",UniformType.COMBINED_IMAGE_SAMPLER).build()).withColorTargetState(OVER).build(),
            SOFT=pipeline("weather_soft",SCREEN,"weather_soft",BindGroupLayout.builder().withUniform("Mist",UniformType.COMBINED_IMAGE_SAMPLER).build()).withColorTargetState(ColorTargetState.DEFAULT).build(),
            MEASURE=pipeline("weather_measure",SCREEN,"weather_measure",layout().withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("WorldDepth",UniformType.COMBINED_IMAGE_SAMPLER).build())
                    .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build(),
            LEVEL=pipeline("weather_level",SCREEN,"weather_level",layout().withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER).build())
                    .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA32_FLOAT,ColorTargetState.WRITE_ALL)).build(),
            PRINT=pipeline("weather_print",shader("weather_print"),"weather_print",STAMP).withCull(false)
                    .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.MAX),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build(),
            ERASE=pipeline("weather_erase",shader("weather_print"),"weather_print",STAMP).withCull(false).withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build();
    static final List<RenderPipeline> ALL=List.of(SNOW,SNOW_PREVIEW,WET,WET_PREVIEW,AUTUMN,AUTUMN_PREVIEW,FALL,FALL_PREVIEW,LEAVES,LEAVES_PREVIEW,MIST,SOFT,AIR,MEASURE,LEVEL,PRINT,ERASE);

    /** What the passes are called. Made here, so that no frame has to. */
    private static final List<Supplier<String>> NAMES=List.of(()->"Nova footprints",()->"Nova weather",()->"Nova light of a pack",()->"Nova weather in the light of a pack",()->"Nova weather on the ground",()->"Nova weather clumps",()->"Nova weather soft clumps",()->"Nova weather air",()->"Nova snowfall");
    /** Those of the world. The previews may take their time. */
    static final FirstPicture FIRST=new FirstPicture(List.of(SNOW,FALL,MIST,SOFT,AIR,PRINT,ERASE,AUTUMN,LEAVES,WET,MEASURE,LEVEL));

    static final int QUADS=12400+400,LEAF_QUADS=110*110+2600+240;
    static final int BYTES=2*64+14*16;
    private static final int MAP=2048;
    /** Blocks on the map of the footprints. */
    private static final int WIDE=64;
    private static final Vector4f ZERO=new Vector4f(0,0,0,0);

    final WeatherGround ground=new WeatherGround();
    final boolean world;
    private MappableRingBuffer buffer;
    private TextureTarget mist,soft;
    private GpuTexture scene,prints;
    private GpuTextureView sceneView,printView;
    /** The time of the footprints. */
    private double clock;
    private int cellX,cellZ;
    private boolean placed;
    private final ArrayDeque<Matrix4f> stamps=new ArrayDeque<>(),erased=new ArrayDeque<>();
    private int width,height;

    WeatherStage(boolean world) { this.world=world; }

    // ---- The picture with the clumps ----
    private static final int NOISE=256,LEVELS=6;
    private static Future<ByteBuffer[]> painting;
    private static GpuTexture noise;
    private static GpuTextureView noiseView;
    private static int users;
    private boolean using;
    static void warmUp() { if (noise==null && painting==null) painting=Workers.POOL.submit(WeatherStage::paint); }
    private boolean noise() {
        if (!using) {
            using=true;
            users++;
        }
        if (noiseView!=null) return true;
        warmUp();
        if (!painting.isDone()) return false;
        var levels=PixelPatch.result(painting);
        painting=null;
        var device=RenderSystem.getDevice();
        noise=device.createTexture("Nova weather clumps",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,GpuFormat.RGBA8_UNORM,NOISE,NOISE,1,LEVELS);
        for (int i=0;i<LEVELS;i++) {
            device.createCommandEncoder().writeToTexture(noise,levels[i],i,0,0,0,NOISE>>i,NOISE>>i);
            MemoryUtil.memFree(levels[i]);
        }
        noiseView=device.createTextureView(noise);
        return true;
    }
    /** Four pictures in one that go on at their edges: broad clumps, middle ones, soft waves and grains. */
    private static ByteBuffer[] paint() {
        float[][] all={field(4,5,.55f,11),field(8,4,.55f,23),field(6,2,.35f,37),field(32,3,.6f,53)};
        var out=new ByteBuffer[LEVELS];
        for (int level=0;level<LEVELS;level++) {
            int side=NOISE>>level;
            var bytes=MemoryUtil.memAlloc(side*side*4).order(ByteOrder.nativeOrder());
            for (int i=0;i<side*side;i++) for (var one:all) bytes.put((byte)Math.clamp(Math.round(255*one[i]),0,255));
            out[level]=bytes.flip();
            for (int k=0;k<all.length;k++) {
                var half=new float[side*side/4];
                for (int y=0;y<side/2;y++) for (int x=0;x<side/2;x++) {
                    int at=2*y*side+2*x;
                    half[y*side/2+x]=.25f*(all[k][at]+all[k][at+1]+all[k][at+side]+all[k][at+side+1]);
                }
                all[k]=half;
            }
        }
        return out;
    }
    private static float[] field(int cells,int octaves,float keep,int seed) {
        var out=new float[NOISE*NOISE];
        float strong=1;
        for (int o=0;o<octaves;o++,strong*=keep,cells*=2) {
            for (int y=0;y<NOISE;y++) for (int x=0;x<NOISE;x++) {
                float u=x*cells/(float)NOISE,v=y*cells/(float)NOISE;
                int ix=(int)u,iy=(int)v;
                float fx=u-ix,fy=v-iy,sx=fx*fx*fx*(fx*(fx*6-15)+10),sy=fy*fy*fy*(fy*(fy*6-15)+10);
                float a=slope(ix,iy,fx,fy,cells,seed+o),b=slope(ix+1,iy,fx-1,fy,cells,seed+o),c=slope(ix,iy+1,fx,fy-1,cells,seed+o),d=slope(ix+1,iy+1,fx-1,fy-1,cells,seed+o);
                out[y*NOISE+x]+=strong*(a+(b-a)*sx+(c-a)*sy+(a-b-c+d)*sx*sy);
            }
        }
        // The same share of dark and light in every one of them.
        double sum=0,square=0;
        for (float f:out) { sum+=f; square+=f*f; }
        double middle=sum/out.length,spread=Math.sqrt(square/out.length-middle*middle);
        for (int i=0;i<out.length;i++) out[i]=(float)Math.clamp(.5+(out[i]-middle)/spread*.17,0,1);
        return out;
    }
    private static float slope(int x,int y,float dx,float dy,int cells,int seed) {
        int h=Math.floorMod(x,cells)*374761393+Math.floorMod(y,cells)*668265263+seed*1274126177;
        h=(h^h>>>13)*1103515245;
        double turn=((h^h>>>16)&0xffff)/65536.*Math.PI*2;
        return (float)(Math.cos(turn)*dx+Math.sin(turn)*dy);
    }

    // ---- Footprints ----
    /** The turn is the way of the foot, from x to z. All sizes are blocks, the depth is from 0 to 1. */
    void print(double x,double z,double turn,float length,float wide,float deep,float rim,float smear) {
        float room=(length*.62f+smear+.10f)/WIDE;
        stamps.add(new Matrix4f().zero().m00(part(x)).m01(part(z)).m02(room).m03(room)
                .m10((float)turn).m11(length).m12(wide).m13((float)Math.random()).m20(deep).m21(rim).m22(smear));
    }
    /** This column is new under the sky, so nothing lies on it yet. */
    void bare(int x,int z) {
        if (!placed || Math.abs(x-cellX)>28 || Math.abs(z-cellZ)>28 || stamps.size()>400) return;
        float room=.62f/WIDE;
        stamps.add(new Matrix4f().zero().m00(part(x+.5)).m01(part(z+.5)).m02(room).m03(room).m13((float)Math.random()).m20(1).m30(1));
    }
    private static float part(double at) { return (float)((at-WIDE*Math.floor(at/WIDE))/WIDE); }
    /** The map goes along with the player. What comes in at its edge is empty. */
    private void follow(double x,double z) {
        int nx=(int)Math.floor(x),nz=(int)Math.floor(z);
        if (placed && nx==cellX && nz==cellZ) return;
        if (!placed || Math.abs(nx-cellX)>=WIDE || Math.abs(nz-cellZ)>=WIDE) erase(0,WIDE,0,WIDE);
        else {
            if (nx!=cellX) erase(nx>cellX?cellX+WIDE/2:nx-WIDE/2,Math.abs(nx-cellX),0,WIDE);
            if (nz!=cellZ) erase(0,WIDE,nz>cellZ?cellZ+WIDE/2:nz-WIDE/2,Math.abs(nz-cellZ));
        }
        cellX=nx;
        cellZ=nz;
        placed=true;
    }
    private void erase(int x,int wide,int z,int tall) {
        erased.add(new Matrix4f().zero().m00(wide==WIDE?.5f:part(x+wide*.5)).m01(tall==WIDE?.5f:part(z+tall*.5)).m02(wide*.5f/WIDE).m03(tall*.5f/WIDE).m30(2));
    }
    private void prints(double dt,double x,double z) {
        var device=RenderSystem.getDevice();
        clock+=dt;
        if (prints==null) {
            prints=device.createTexture("Nova footprints",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_COPY_DST,GpuFormat.RGBA16_FLOAT,MAP,MAP,1,1);
            printView=device.createTextureView(prints);
            placed=false;
            clock=1;
        }
        // Later the times would not be exact enough.
        if (clock>1900) {
            placed=false;
            clock=1;
        }
        follow(x,z);
        if (stamps.isEmpty() && erased.isEmpty()) return;
        try (var pass=device.createCommandEncoder().createRenderPass(NAMES.get(0),printView,Optional.empty())) {
            stamp(pass,ERASE,erased,64);
            stamp(pass,PRINT,stamps,24);
        }
    }
    private void stamp(com.mojang.renderpearl.api.commands.RenderPass pass,RenderPipeline pipeline,ArrayDeque<Matrix4f> all,int most) {
        if (all.isEmpty()) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Noise",noiseView,RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        for (int i=0;i<most && !all.isEmpty();i++) {
            var one=all.poll().m23((float)clock);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(),ZERO,new Vector3f(),one));
            EffectQuads.draw(pass,24);
        }
    }

    // ---- One frame ----
    /** What the shaders need besides the air. */
    static final class View {
        final Matrix4f clip=new Matrix4f();
        /** x and z may be any place of the world, y is counted from its lowest block. */
        double x,y,z;
        int width,height;
        final Vector3f air=new Vector3f(),above=new Vector3f(),lamp=new Vector3f();
        float haze,overcast,density,size,clumps,indoors,refill,pools,stay;
        boolean steps,lies;
    }
    private final Matrix4f back=new Matrix4f();

    /** Main thread, outside of a render pass. False while something is still on its way. */
    boolean prepare(WeatherAir air,View v,double dt) {
        if (!noise() || ground.view()==null || world && !FIRST.next()) return false;
        EffectQuads.prepare(6*LEAF_QUADS);
        boolean steps=v.steps && air.snow>0;
        if (steps) prints(dt,v.x,v.z);
        else {
            stamps.clear();
            if (prints!=null && air.snow<=0) dropPrints();
        }
        width=v.width;
        height=v.height;
        if (buffer==null) buffer=new MappableRingBuffer(NAMES.get(1),GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_COPY_DST,BYTES);
        else buffer.rotate();
        v.clip.invert(back);
        double x=v.x-1024*Math.floor(v.x/1024),z=v.z-1024*Math.floor(v.z/1024);
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            v.clip.get(out.position(),out);
            back.get(out.position()+64,out);
            out.position(out.position()+128);
            put(out,x,v.y,z,air.seconds);
            put(out,air.wayX,air.wayY,air.wayZ,air.rain);
            put(out,air.windX,air.windZ,air.fall,air.storm*(1-air.rain));
            put(out,air.snow,air.leaves,air.wet,v.pools);
            put(out,v.air.x,v.air.y,v.air.z,v.haze*air.shown);
            put(out,v.above.x,v.above.y,v.above.z,v.overcast*air.shown);
            // Between two kinds of weather there is a moment without any.
            double falls=air.shown*Math.min(1,Math.min(Math.abs(2*air.rain-1),Math.abs(2*air.leaf-1))*1.3);
            put(out,v.density*falls,v.size,v.clumps*air.shown,v.indoors);
            put(out,v.width,v.height,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2,world?0:1);
            put(out,steps?1:0,v.refill,clock,v.lies?1:0);
            put(out,air.aX,air.aZ,air.bX,air.bZ);
            put(out,v.lamp.x,v.lamp.y,v.lamp.z,0);
            put(out,air.leanX,air.leanZ,air.leaf,air.season);
            put(out,air.trees,air.grass,air.litter,v.stay);
            put(out,measured==null?1:-Math.expm1(-dt*5),0,0,0);
        }
        return true;
    }
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }

    private void common(com.mojang.renderpearl.api.commands.RenderPass pass,RenderPipeline pipeline) {
        var samplers=RenderSystem.getSamplerCache();
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Weather",buffer.currentBuffer().slice(0,BYTES));
        pass.setUniform("Ground",ground.view(),samplers.getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("Noise",noiseView,samplers.getRepeat(FilterMode.LINEAR,true));
        if (world && pipeline!=MIST && pipeline!=AIR && pipeline!=MEASURE && pipeline!=LEVEL)
            pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),samplers.getClampToEdge(FilterMode.LINEAR));
    }
    // ---- The light of a shader pack ----
    private GpuTexture measured,level;
    private GpuTextureView measuredView,levelView;
    /** Such a pack has its own day and night. What falls, lies and floats takes its light from the finished picture, before anything of ours is in it. */
    void measure(View v,GpuTexture picture,GpuTextureView color,GpuTextureView depth,boolean leaves) {
        var device=RenderSystem.getDevice();
        var encoder=device.createCommandEncoder();
        if (measured==null) {
            int use=GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_COPY_SRC;
            measured=device.createTexture("Nova light of a pack",use,GpuFormat.RGBA16_FLOAT,3,1,1,1);
            level=device.createTexture("Nova weather in the light of a pack",use,GpuFormat.RGBA32_FLOAT,3,1,1,1);
            measuredView=device.createTextureView(measured);
            levelView=device.createTextureView(level);
            // Until the sky was in the picture for the first time.
            encoder.clearColorTexture(measured,new Vector4f(v.air,1));
        }
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass=encoder.createRenderPass(NAMES.get(2),measuredView,Optional.empty())) {
            common(pass,MEASURE);
            pass.setUniform("Scene",color,nearest);
            pass.setUniform("WorldDepth",depth,nearest);
            pass.draw(3,1,0,0);
        }
        try (var pass=encoder.createRenderPass(NAMES.get(3),levelView,Optional.empty())) {
            common(pass,LEVEL);
            pass.setUniform("Scene",measuredView,nearest);
            pass.draw(3,1,0,0);
        }
        // Stays on the graphics card: Air and Above, and Lamp.
        encoder.copyTextureToBuffer(level,buffer.currentBuffer(),2*64+4*16,NOTHING,0,0,0,2,1);
        encoder.copyTextureToBuffer(level,buffer.currentBuffer(),2*64+10*16,NOTHING,0,2,0,1,1);
        if (leaves) copy(picture);
    }
    private static final Runnable NOTHING=()->{};
    private void copy(GpuTexture picture) {
        var device=RenderSystem.getDevice();
        if (scene==null || scene.getWidth(0)!=width || scene.getHeight(0)!=height) {
            dropScene();
            scene=device.createTexture("Nova wet ground",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,picture.getFormat(),width,height,1,1);
            sceneView=device.createTextureView(scene);
        }
        device.createCommandEncoder().copyTextureToTexture(picture,scene,0,0,0,0,0,width,height);
    }
    void dropMeasure() {
        if (measured==null) return;
        measuredView.close();
        levelView.close();
        measured.close();
        level.close();
        measured=level=null;
        measuredView=levelView=null;
    }

    // What a shader pack needs to do the same by itself, see Seasons.
    GpuBuffer block() { return buffer.currentBuffer(); }
    GpuTextureView clumps() { return noiseView; }
    GpuTextureView printed() { return printView==null?noiseView:printView; }

    /** On the ground, before anything else stands on it. What a shader pack has already done is left out. */
    void cover(WeatherAir air,GpuTexture picture,GpuTextureView color,GpuTextureView depth,boolean done) {
        boolean snow=!done && (air.snow>0 || air.leaves>0),wet=air.wet>0,autumn=!done && (air.trees>0 || air.grass>0);
        if (!snow && !wet && !autumn) {
            if (!done) dropScene();
            return;
        }
        var device=RenderSystem.getDevice();
        if (wet || autumn) {
            copy(picture);
        } else if (!done) dropScene();
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (var pass=device.createCommandEncoder().createRenderPass(NAMES.get(4),color,Optional.empty())) {
            if (world) RenderSystem.bindDefaultUniforms(pass);
            if (autumn) {
                common(pass,world?AUTUMN:AUTUMN_PREVIEW);
                pass.setUniform("WorldDepth",depth,nearest);
                pass.setUniform("Scene",sceneView,nearest);
                pass.draw(3,1,0,0);
            }
            for (int i=0;i<2;i++) {
                if (i==0?!wet:!snow) continue;
                common(pass,i==0?world?WET:WET_PREVIEW:world?SNOW:SNOW_PREVIEW);
                pass.setUniform("WorldDepth",depth,nearest);
                pass.setUniform("Prints",printView==null?noiseView:printView,RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
                if (i==0) pass.setUniform("Scene",sceneView,linear);
                pass.draw(3,1,0,0);
            }
        }
    }
    /** The haze, the closed sky and the clumps. After everything solid. */
    void air(WeatherAir air,View v,GpuTextureView color,GpuTextureView depth) {
        if (air.shown<=0 || v.haze<=0 && v.overcast<=0 && v.clumps<=0) return;
        var device=RenderSystem.getDevice();
        var nearest=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        if (v.clumps>0) {
            int w=(width+3)/4,h=(height+3)/4;
            if (mist!=null && (mist.width!=w || mist.height!=h)) dropMist();
            if (mist==null) {
                mist=new TextureTarget("Nova weather mist",w,h,GpuFormat.RGBA8_UNORM,null);
                soft=new TextureTarget("Nova weather soft mist",w,h,GpuFormat.RGBA8_UNORM,null);
            }
            try (var pass=device.createCommandEncoder().createRenderPass(NAMES.get(5),mist.getColorTextureView(),Optional.empty())) {
                common(pass,MIST);
                pass.setUniform("WorldDepth",depth,nearest);
                pass.draw(3,1,0,0);
            }
            try (var pass=device.createCommandEncoder().createRenderPass(NAMES.get(6),soft.getColorTextureView(),Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(SOFT));
                pass.setUniform("Mist",mist.getColorTextureView(),nearest);
                pass.draw(3,1,0,0);
            }
        } else dropMist();
        try (var pass=device.createCommandEncoder().createRenderPass(NAMES.get(7),color,Optional.empty())) {
            common(pass,AIR);
            pass.setUniform("WorldDepth",depth,nearest);
            pass.setUniform("Mist",mist==null?noiseView:mist.getColorTextureView(),nearest);
            pass.setUniform("Soft",soft==null?noiseView:soft.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    void fall(WeatherAir air,GpuTextureView color,GpuTextureView depth) {
        boolean leaves=air.leaf>.5;
        if (leaves?air.litter<=0:air.shown<=0) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(NAMES.get(8),color,Optional.empty(),depth,OptionalDouble.empty())) {
            common(pass,leaves?world?LEAVES:LEAVES_PREVIEW:world?FALL:FALL_PREVIEW);
            if (leaves && world) pass.setUniform("Scene",sceneView==null?noiseView:sceneView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            EffectQuads.draw(pass,6*(leaves?LEAF_QUADS:QUADS));
        }
    }

    private void dropMist() {
        if (mist!=null) {
            mist.destroyBuffers();
            soft.destroyBuffers();
        }
        mist=soft=null;
    }
    private void dropScene() {
        if (sceneView!=null) sceneView.close();
        if (scene!=null) scene.close();
        sceneView=null;
        scene=null;
    }
    private void dropPrints() {
        if (printView!=null) printView.close();
        if (prints!=null) prints.close();
        printView=null;
        prints=null;
        placed=false;
        stamps.clear();
        erased.clear();
    }
    void close() {
        ground.close();
        dropMist();
        dropScene();
        dropMeasure();
        dropPrints();
        if (buffer!=null) buffer.close();
        buffer=null;
        if (!using) return;
        using=false;
        if (--users>0) return;
        if (painting!=null) for (var level:PixelPatch.result(painting)) MemoryUtil.memFree(level);
        painting=null;
        if (noiseView!=null) noiseView.close();
        if (noise!=null) noise.close();
        noiseView=null;
        noise=null;
    }
}
