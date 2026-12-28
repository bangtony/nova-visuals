package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * What light does in every scene made of blocks, on the title screen and in the lobby: the shadows of the sun or the moon, light that
 * bounces from one thing to another, dark corners, a breath of haze with rays in it, the glow around everything bright and the sun in
 * the glass of the camera. The order of a frame is turn, cast, the solid things, breathe, the lights, shine. See sunlight.glsl and
 * the shaders whose names begin with scene_.
 */
final class SceneLight {
    private static final ColorTargetState FULL=new ColorTargetState(Optional.empty(),GpuFormat.RGBA32_FLOAT,ColorTargetState.WRITE_ALL),
            SOFT=new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL),
            OVER=new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE));
    static final RenderPipeline FAR=screen("far","far",new ColorTargetState(Optional.empty(),GpuFormat.R32_FLOAT,ColorTargetState.WRITE_ALL),"Depth"),
            TILES=tiles(0),BESIDE=tiles(1),ABOVE=tiles(2),
            CORNERS=screen("corners","corners",new ColorTargetState(Optional.empty(),GpuFormat.R16_FLOAT,ColorTargetState.WRITE_ALL),"Far","Depth"),
            BOUNCE=bounce("bounce",ColorTargetState.WRITE_ALL).build(),
            BOUNCE_LIGHT=bounce("bounce_light",ColorTargetState.WRITE_COLOR).withShaderDefine("LIGHT").build(),BOUNCE_AIR=bounce("bounce_air",ColorTargetState.WRITE_ALPHA).withShaderDefine("AIR").build(),
            CALM=calm("calm",1),WIDE=calm("wide",2),WIDER=calm("wider",4),WIDEST=calm("widest",8),
            JOIN=screen("join","join",SOFT,"Far","Scene","Coarse","Light"),
            MIST=screen("mist","mist",new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE)),"Depth","Far","Bounce","Rays","Coarse"),
            FLARE=build("flare","flare",SOFT,"Depth","Scene").withVertexShader(id("core/scene_flare")).build(),
            FROST=build("frost","frost",SOFT,"Scene","Depth").withShaderDefine("BEHIND").build(),FROST_SIDE=screen("frost_side","frost",SOFT,"Scene"),
            LESS=screen("glow_less","glow",SOFT,"Scene"),
            MORE=screen("glow_more","glow",new ColorTargetState(Optional.of(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL),"Scene"),
            POUR=build("glow_pour","glow",OVER,"Scene","Flares").withShaderDefine("POUR").build();
    private static final Optional<Vector4fc> CLEAR=Optional.of(new Vector4f(0,0,0,0));
    /** So many points the shadows have in each direction. */
    private static final int SIZE=4096,TILE=8,TILES_=SIZE/TILE;
    private static final int GLOWS=7;

    /** All scenes share them, one after the other: the shadows, and what is known about every tile of them. */
    private static TextureTarget shadow;
    private static final TextureTarget[] most=new TextureTarget[3],least=new TextureTarget[3];

    // ---- What a scene decides for itself ----
    /** The haze, and what is left where no light comes. */
    final Vector3f haze=new Vector3f(),shade=new Vector3f();
    /** Where the sun or the moon is in the picture: its place, one block in front of the camera. */
    float sunX,sunY;
    /** The color of its light. */
    int rgb=0xffffff;
    /** How strong the haze, its rays, the bounced light, the flares and the glow are, and how bright something is that glows. Flares above 1 are the large ones of a dark sky, as strong as the rest. */
    float mist,rays,bounce,flare,glow,from=.6f;
    /** From here on it is the sky. */
    float sky=500;
    float seconds,pullX,pullY;
    /** The cosine and the sine by which the scene is turned around its height. The sides of its blocks face that way. */
    float turnX=1,turnY;

    private final Matrix4f sun=new Matrix4f(),more=new Matrix4f(),numbers=new Matrix4f(),plain=new Matrix4f();
    private final Vector3f way=new Vector3f(),right=new Vector3f(),up=new Vector3f(),none=new Vector3f(),offset=new Vector3f();
    private final Matrix4f less=new Matrix4f(),leans=new Matrix4f();
    private final Vector4f lens=new Vector4f(),reach=new Vector4f();
    private final Vector4f[] steps=new Vector4f[2*GLOWS+1];
    private TextureTarget fresh,bounced,calm,corners,joined,far,coarse,flares;
    private final TextureTarget[] glows=new TextureTarget[GLOWS];
    /**
     * With more than so many pictures in a second, and while the camera hardly moves, one picture gets new bounced light and the next one new rays
     * in the air. Each of them is then still newer than on most screens.
     */
    private static final double FAST=1/110.;
    private final Vector3f lastWay=new Vector3f(),lastEye=new Vector3f();
    private final Vector4f lastLens=new Vector4f();
    private long before;
    private boolean calmly,second;

    SceneLight() { for (int i=0;i<steps.length;i++) steps[i]=new Vector4f(); }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static RenderPipeline.Builder bounce(String name,int parts) {
        return build(name,"bounce",new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,parts),"Far","Scene","Fine","Shadow");
    }
    /** Light from other things is smooth: it never has the pattern of the boards that it comes from. So many points lie between two that are asked. */
    private static RenderPipeline calm(String name,int wide) { return build(name,"calm",SOFT,"Far","Scene").withShaderDefine("WIDE",wide).build(); }
    private static RenderPipeline screen(String name,String shader,ColorTargetState color,String... pictures) { return build(name,shader,color,pictures).build(); }
    private static RenderPipeline.Builder build(String name,String shader,ColorTargetState color,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER);
        for (var p:pictures) layout.withUniform(p,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/scene_"+name)).withVertexShader("core/screenquad").withFragmentShader(id("core/scene_"+shader))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withColorTargetState(color).withCull(false);
    }
    /** The most and the least of every tile of the shadows, then the same with the tiles beside and above it, see scene_tiles.fsh. */
    private static RenderPipeline tiles(int step) {
        var pipeline=step==0?build("tiles","tiles",FULL,"Shadow"):build("tiles_"+step,"tiles",FULL,"Shadow","Most","Least").withShaderDefine("AROUND",step);
        var color=step==2?new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_UNORM,ColorTargetState.WRITE_ALL):FULL;
        return pipeline.withColorTargetState(0,color).withColorTargetState(1,color).build();
    }
    private static GpuSampler near() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private static GpuSampler soft() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR); }
    /** The shadows, for the shaders of a scene and of the player. */
    static void bind(RenderPass pass) {
        pass.setUniform("Shadow",shadow().getDepthTextureView(),near());
        pass.setUniform("Most",most[2].getColorTextureView(),near());
        pass.setUniform("Least",least[2].getColorTextureView(),near());
    }
    /** The shadows and where they are, for shaders that have a block with the name Sun. */
    void tell(RenderPass pass) {
        bind(pass);
        pass.setUniform("Sun",RenderSystem.getDynamicUniforms().writeTransform(more,lens,offset,numbers));
    }
    static TextureTarget shadow() {
        if (shadow==null) {
            shadow=new TextureTarget("Nova shadows",SIZE,SIZE,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
            for (int i=0;i<3;i++) {
                var format=i<2?GpuFormat.RGBA32_FLOAT:GpuFormat.RGBA16_UNORM;
                most[i]=new TextureTarget("Nova shadow tiles",TILES_,TILES_,format,null);
                least[i]=new TextureTarget("Nova shadow tiles",TILES_,TILES_,format,null);
            }
        }
        return shadow;
    }
    /** Nobody shows a scene any more. */
    static void drop() {
        if (shadow!=null) {
            shadow.destroyBuffers();
            for (int i=0;i<3;i++) {
                most[i].destroyBuffers();
                least[i].destroyBuffers();
                most[i]=least[i]=null;
            }
        }
        shadow=null;
    }

    /** Turns the light. Everything between the two corners has shadows. The picture has so many points and is shown with so many. */
    void turn(Vector3fc from,float x0,float y0,float z0,float x1,float y1,float z1,Vector3f eye,Matrix4f view,int w,int h) {
        way.set(from).normalize();
        right.set(0,1,0).cross(way).normalize();
        up.set(way).cross(right);
        float r0=1e9f,r1=-1e9f,u0=1e9f,u1=-1e9f,d0=1e9f,d1=-1e9f;
        for (int i=0;i<8;i++) {
            float x=(i&1)==0?x0:x1,y=(i&2)==0?y0:y1,z=(i&4)==0?z0:z1;
            float a=x*right.x+y*right.y+z*right.z,b=x*up.x+y*up.y+z*up.z,c=x*way.x+y*way.y+z*way.z;
            r0=Math.min(r0,a);
            r1=Math.max(r1,a);
            u0=Math.min(u0,b);
            u1=Math.max(u1,b);
            d0=Math.min(d0,c);
            d1=Math.max(d1,c);
        }
        d0-=2;
        d1+=12;
        float a=1/(r1-r0),b=1/(u1-u0),d=1/(d1-d0);
        more.zero().m00(seconds).m01(mist).m02(rays).m03(flare)
                .m10(right.x*a).m11(right.y*a).m12(right.z*a).m13(-r0*a).m20(up.x*b).m21(up.y*b).m22(up.z*b).m23(-u0*b).m30(way.x*d).m31(way.y*d).m32(way.z*d).m33(-d0*d);
        // The same as a lens. Everything is drawn from the place of the camera.
        sun.set(2*right.x*a,2*up.x*b,way.x*d,0,2*right.y*a,2*up.y*b,way.y*d,0,2*right.z*a,2*up.z*b,way.z*d,0,-2*r0*a-1,-2*u0*b-1,-d0*d,1).translate(eye.x,eye.y,eye.z);
        offset.set(-eye.x,-eye.y,-eye.z);
        lens.set(1/view.m00(),1/view.m11(),view.m20(),view.m21());
        numbers.zero().m00(w).m01(h).m02(bounce).m03(sky).m10(haze.x).m11(haze.y).m12(haze.z).m13(pullX).m20(shade.x).m21(shade.y).m22(shade.z).m23(pullY)
                .m30(sunX).m31(sunY).m32(rgb&0xffffff).m33(glow);
        // Light that comes from other things and the rays in the air are soft, a quarter of the points is enough for them.
        int cw=Math.max(8,(w+1)/2),ch=Math.max(8,(h+1)/2);
        less.set(numbers).m00(cw).m01(ch);
        // So many tiles around a place sunlight.glsl may ask.
        leans.zero();
        lean(0,turnX,0,turnY,a,b,d);
        lean(1,0,1,0,a,b,d);
        lean(2,-turnY,0,turnX,a,b,d);
        reach.set(turnX,turnY,(float)Math.ceil((.11*a*SIZE+2)/TILE),(float)Math.ceil((.11*b*SIZE+2)/TILE));
        long now=System.nanoTime();
        calmly=(now-before)*1e-9<FAST && far!=null && far.width==w && far.height==h && lastWay.distanceSquared(way)<2e-6f && lastEye.distanceSquared(eye)<6e-5f && lastLens.distanceSquared(lens)<2e-6f;
        before=now;
        second=!second;
        lastWay.set(way);
        lastEye.set(eye);
        lastLens.set(lens);
        if (far==null || far.width!=w || far.height!=h) {
            free();
            far=new TextureTarget("Nova distances",w,h,GpuFormat.R32_FLOAT,null);
            corners=new TextureTarget("Nova dark corners",w,h,GpuFormat.R16_FLOAT,null);
            joined=new TextureTarget("Nova light and corners",w,h,GpuFormat.RGBA16_FLOAT,null);
            coarse=new TextureTarget("Nova coarse distances",cw,ch,GpuFormat.R32_FLOAT,null);
            fresh=new TextureTarget("Nova new light",cw,ch,GpuFormat.RGBA16_FLOAT,null);
            bounced=new TextureTarget("Nova bounced light",cw,ch,GpuFormat.RGBA16_FLOAT,null);
            calm=new TextureTarget("Nova bounced light",cw,ch,GpuFormat.RGBA16_FLOAT,null);
            flares=new TextureTarget("Nova flares",w,h,GpuFormat.RGBA16_FLOAT,null);
            for (int i=0;i<GLOWS;i++) glows[i]=new TextureTarget("Nova glow",Math.max(2,w>>i+1),Math.max(2,h>>i+1),GpuFormat.RGBA16_FLOAT,null);
        }
    }
    /** How much a side of the blocks leans to the sun from one point of the shadows to the next, as leaning in sunlight.glsl. */
    private void lean(int side,float x,float y,float z,float a,float b,float d) {
        float facing=x*way.x+y*way.y+z*way.z,sign=facing<0?-1:1;
        facing*=sign;
        if (facing<=.02f) return;
        float k=-sign*d/Math.max(facing,.08f);
        leans.set(0,side,(x*right.x+y*right.y+z*right.z)*k/(a*SIZE));
        leans.set(1,side,(x*up.x+y*up.y+z*up.z)*k/(b*SIZE));
    }
    /** From a place, seen from the camera, into the picture of the shadows. For things that carry their own lens. */
    Matrix4f lens(Matrix4f to) { return to.set(sun); }
    /** The three rows of the shadows, for a scene that has room for them among its own numbers. */
    void rows(Matrix4f to) {
        to.m10(more.m10()).m11(more.m11()).m12(more.m12()).m13(more.m13()).m20(more.m20()).m21(more.m21()).m22(more.m22()).m23(more.m23())
                .m30(more.m30()).m31(more.m31()).m32(more.m32()).m33(more.m33());
    }
    /** Paints how close everything is to the sun. */
    void cast(Consumer<RenderPass> things) {
        var to=shadow();
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova shadows",to.getColorTextureView(),CLEAR,to.getDepthTextureView(),OptionalDouble.of(0.))) {
            pass.setUniform("Projection",RenderSystem.getDynamicUniforms().writeTransform(sun).slice(0,64));
            things.accept(pass);
        }
        var written=RenderSystem.getDynamicUniforms().writeTransform(more,reach,offset,leans);
        tiles(TILES,written,-1,0);
        tiles(BESIDE,written,0,1);
        tiles(ABOVE,written,1,2);
    }
    private static void tiles(RenderPipeline how,GpuBufferSlice written,int from,int to) {
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(RenderPassDescriptor.builder(()->"Nova shadow tiles")
                .withColorAttachment(most[to].getColorTextureView()).withColorAttachment(least[to].getColorTextureView()).build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(how));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Shadow",shadow.getDepthTextureView(),near());
            if (from>=0) {
                pass.setUniform("Most",most[from].getColorTextureView(),near());
                pass.setUniform("Least",least[from].getColorTextureView(),near());
            }
            pass.draw(3,1,0,0);
        }
    }
    /** The bounced light, the corners and the haze, over everything that is solid. */
    void breathe(TextureTarget picture) {
        var uniforms=RenderSystem.getDynamicUniforms();
        GpuBufferSlice written=uniforms.writeTransform(more,lens,offset,numbers),small=uniforms.writeTransform(more,lens,offset,less);
        draw("Nova distances",FAR,far,written,pass->pass.setUniform("Depth",picture.getDepthTextureView(),near()));
        draw("Nova coarse distances",FAR,coarse,small,pass->pass.setUniform("Depth",picture.getDepthTextureView(),near()));
        draw("Nova dark corners",CORNERS,corners,written,pass->{
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
        });
        draw("Nova bounced light",!calmly?BOUNCE:second?BOUNCE_LIGHT:BOUNCE_AIR,fresh,small,pass->{
            pass.setUniform("Far",coarse.getColorTextureView(),near());
            pass.setUniform("Fine",far.getColorTextureView(),near());
            pass.setUniform("Scene",picture.getColorTextureView(),soft());
            pass.setUniform("Shadow",shadow().getDepthTextureView(),near());
        });
        // There and back between two pictures, and further apart every time.
        calm(small,CALM,fresh,calm);
        calm(small,WIDE,calm,bounced);
        calm(small,WIDER,bounced,calm);
        calm(small,WIDEST,calm,bounced);
        draw("Nova light and corners",JOIN,joined,written,pass->{
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Scene",corners.getColorTextureView(),near());
            pass.setUniform("Coarse",coarse.getColorTextureView(),near());
            pass.setUniform("Light",bounced.getColorTextureView(),near());
        });
        draw("Nova haze",MIST,picture,written,pass->{
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Bounce",joined.getColorTextureView(),near());
            pass.setUniform("Rays",bounced.getColorTextureView(),near());
            pass.setUniform("Coarse",coarse.getColorTextureView(),near());
        });
    }
    private void calm(GpuBufferSlice written,RenderPipeline how,TextureTarget from,TextureTarget to) {
        draw("Nova calm light",how,to,written,pass->{
            pass.setUniform("Far",coarse.getColorTextureView(),near());
            pass.setUniform("Scene",from.getColorTextureView(),near());
        });
    }
    private TextureTarget frost,frostSide;
    private final Vector4f behind=new Vector4f(),across=new Vector4f(),down=new Vector4f();
    /** Everything that is further away than this, as it looks through frosted glass. The width of the blur is in points of the picture. */
    GpuTextureView frost(TextureTarget picture,float from,double wide) {
        int w=Math.max(4,picture.width/4),h=Math.max(4,picture.height/4);
        if (frost==null || frost.width!=w || frost.height!=h) {
            thaw();
            frost=new TextureTarget("Nova frost",w,h,GpuFormat.RGBA16_FLOAT,null);
            frostSide=new TextureTarget("Nova frost",w,h,GpuFormat.RGBA16_FLOAT,null);
        }
        float points=(float)Math.max(.35,wide/4);
        draw("Nova frost",FROST,frost,numbers(behind.set(from,0,0,0)),pass->{
            pass.setUniform("Scene",picture.getColorTextureView(),soft());
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
        });
        draw("Nova frost",FROST_SIDE,frostSide,numbers(across.set(1,0,points,0)),pass->pass.setUniform("Scene",frost.getColorTextureView(),soft()));
        draw("Nova frost",FROST_SIDE,frost,numbers(down.set(0,1,points,0)),pass->pass.setUniform("Scene",frostSide.getColorTextureView(),soft()));
        return frost.getColorTextureView();
    }
    private GpuBufferSlice numbers(Vector4f all) { return RenderSystem.getDynamicUniforms().writeTransform(plain,all,none,plain); }
    private void thaw() {
        if (frost==null) return;
        frost.destroyBuffers();
        frostSide.destroyBuffers();
        frost=frostSide=null;
    }
    /** The glow of everything bright, and the sun in the glass of the camera. The last step. */
    void shine(TextureTarget picture) {
        for (int i=0;i<GLOWS;i++) step(LESS,glows[i].getColorTextureView(),(i==0?picture:glows[i-1]).getColorTextureView(),steps[i].set(i==0?0:1,from,1,0));
        for (int i=GLOWS-1;i>0;i--) step(MORE,glows[i-1].getColorTextureView(),glows[i].getColorTextureView(),steps[GLOWS+i].set(2,0,.94f,0));
        if (flare>0) try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova flares",flares.getColorTextureView(),CLEAR)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(FLARE));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(more,lens,offset,numbers));
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
            pass.setUniform("Scene",glows[1].getColorTextureView(),soft());
            pass.draw(3,1,0,0);
        }
        step(POUR,picture.getColorTextureView(),glows[0].getColorTextureView(),steps[2*GLOWS].set(3,0,glow,flare>0?1:0));
    }
    private void step(RenderPipeline how,GpuTextureView to,GpuTextureView from,Vector4f numbers) {
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova glow",to,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(how));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(plain,numbers,none,plain));
            pass.setUniform("Scene",from,soft());
            if (how==POUR) pass.setUniform("Flares",flares.getColorTextureView(),near());
            pass.draw(3,1,0,0);
        }
    }
    /** One step that covers its whole picture. */
    private static void draw(String name,RenderPipeline how,TextureTarget to,GpuBufferSlice written,Consumer<RenderPass> pictures) {
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->name,to.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(how));
            pass.setUniform("DynamicTransforms",written);
            pictures.accept(pass);
            pass.draw(3,1,0,0);
        }
    }
    /** Gives the pictures back. The next turn makes new ones. */
    void free() {
        thaw();
        if (far==null) return;
        far.destroyBuffers();
        corners.destroyBuffers();
        joined.destroyBuffers();
        coarse.destroyBuffers();
        fresh.destroyBuffers();
        bounced.destroyBuffers();
        calm.destroyBuffers();
        flares.destroyBuffers();
        far=corners=joined=coarse=fresh=bounced=calm=flares=null;
        for (int i=0;i<GLOWS;i++) {
            glows[i].destroyBuffers();
            glows[i]=null;
        }
    }
}