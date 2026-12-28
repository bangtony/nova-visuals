package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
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
    private static final ColorTargetState PLAIN=new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL),
            SOFT=new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL),
            OVER=new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE));
    static final RenderPipeline FAR=screen("far","far",new ColorTargetState(Optional.empty(),GpuFormat.R32_FLOAT,ColorTargetState.WRITE_ALL),"Depth"),
            BOUNCE=screen("bounce","bounce",SOFT,"Far","Scene"),
            RAYS=screen("rays","rays",PLAIN,"Far","Shadow"),
            CALM=calm("calm",1,SOFT),STILL=calm("still",1,PLAIN),WIDE=calm("wide",4,SOFT),WIDER=calm("wider",8,SOFT),WIDEST=calm("widest",16,SOFT),
            MIST=screen("mist","mist",new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE)),"Depth","Far","Bounce","Rays"),
            FLARE=screen("flare","flare",OVER,"Depth","Scene"),
            LESS=screen("glow_less","glow",SOFT,"Scene"),
            MORE=screen("glow_more","glow",new ColorTargetState(Optional.of(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL),"Scene"),
            POUR=screen("glow_pour","glow",OVER,"Scene");
    private static final Optional<Vector4fc> CLEAR=Optional.of(new Vector4f(0,0,0,0));
    /** So many points the shadows have in each direction. */
    private static final int SIZE=4096;
    private static final int GLOWS=7;

    /** All scenes share it, one after the other. */
    private static TextureTarget shadow;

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

    private final Matrix4f sun=new Matrix4f(),more=new Matrix4f(),numbers=new Matrix4f(),plain=new Matrix4f();
    private final Vector3f way=new Vector3f(),right=new Vector3f(),up=new Vector3f(),none=new Vector3f(),offset=new Vector3f();
    private final Vector4f lens=new Vector4f();
    private final Vector4f[] steps=new Vector4f[2*GLOWS+1];
    private TextureTarget bounced,rayed,calm,still,far;
    private final TextureTarget[] glows=new TextureTarget[GLOWS];

    SceneLight() { for (int i=0;i<steps.length;i++) steps[i]=new Vector4f(); }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    /** Light from other things is smooth: it never has the pattern of the boards that it comes from. So many points lie between two that are asked. */
    private static RenderPipeline calm(String name,int wide,ColorTargetState color) { return build(name,"calm",color,"Far","Scene").withShaderDefine("WIDE",wide).build(); }
    private static RenderPipeline screen(String name,String shader,ColorTargetState color,String... pictures) { return build(name,shader,color,pictures).build(); }
    private static RenderPipeline.Builder build(String name,String shader,ColorTargetState color,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER);
        for (var p:pictures) layout.withUniform(p,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/scene_"+name)).withVertexShader("core/screenquad").withFragmentShader(id("core/scene_"+shader))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withColorTargetState(color).withCull(false);
    }
    private static GpuSampler near() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private static GpuSampler soft() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR); }
    /** The shadows, for the shaders of a scene and of the player. */
    static void bind(RenderPass pass) { pass.setUniform("Shadow",shadow().getDepthTextureView(),near()); }
    /** The shadows and where they are, for shaders that have a block with the name Sun. */
    void tell(RenderPass pass) {
        bind(pass);
        pass.setUniform("Sun",RenderSystem.getDynamicUniforms().writeTransform(more,lens,offset,numbers));
    }
    private static TextureTarget shadow() {
        if (shadow==null) shadow=new TextureTarget("Nova shadows",SIZE,SIZE,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        return shadow;
    }
    /** Nobody shows a scene any more. */
    static void drop() {
        if (shadow!=null) shadow.destroyBuffers();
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
        if (bounced==null || bounced.width!=w || bounced.height!=h) {
            free();
            bounced=new TextureTarget("Nova bounced light",w,h,GpuFormat.RGBA16_FLOAT,null);
            rayed=new TextureTarget("Nova rays",w,h,GpuFormat.RGBA8_UNORM,null);
            far=new TextureTarget("Nova distances",w,h,GpuFormat.R32_FLOAT,null);
            calm=new TextureTarget("Nova bounced light",w,h,GpuFormat.RGBA16_FLOAT,null);
            still=new TextureTarget("Nova rays",w,h,GpuFormat.RGBA8_UNORM,null);
            for (int i=0;i<GLOWS;i++) glows[i]=new TextureTarget("Nova glow",Math.max(2,w>>i+1),Math.max(2,h>>i+1),GpuFormat.RGBA16_FLOAT,null);
        }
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
    }
    /** The bounced light, the corners and the haze, over everything that is solid. */
    void breathe(TextureTarget picture) {
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        var written=RenderSystem.getDynamicUniforms().writeTransform(more,lens,offset,numbers);
        try (var pass=encoder.createRenderPass(()->"Nova distances",far.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(FAR));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
            pass.draw(3,1,0,0);
        }
        try (var pass=encoder.createRenderPass(()->"Nova bounced light",bounced.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BOUNCE));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Scene",picture.getColorTextureView(),soft());
            pass.draw(3,1,0,0);
        }
        try (var pass=encoder.createRenderPass(()->"Nova rays",rayed.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(RAYS));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Far",far.getColorTextureView(),near());
            bind(pass);
            pass.draw(3,1,0,0);
        }
        calm(encoder,written,STILL,rayed,still);
        // There and back between two pictures, and further apart every time.
        calm(encoder,written,CALM,bounced,calm);
        calm(encoder,written,WIDE,calm,bounced);
        calm(encoder,written,WIDER,bounced,calm);
        calm(encoder,written,WIDEST,calm,bounced);
        try (var pass=encoder.createRenderPass(()->"Nova haze",picture.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(MIST));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Bounce",bounced.getColorTextureView(),near());
            pass.setUniform("Rays",still.getColorTextureView(),near());
            pass.draw(3,1,0,0);
        }
    }
    private void calm(CommandEncoder encoder,GpuBufferSlice written,RenderPipeline how,TextureTarget from,TextureTarget to) {
        try (var pass=encoder.createRenderPass(()->"Nova calm light",to.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(how));
            pass.setUniform("DynamicTransforms",written);
            pass.setUniform("Far",far.getColorTextureView(),near());
            pass.setUniform("Scene",from.getColorTextureView(),near());
            pass.draw(3,1,0,0);
        }
    }
    /** The glow of everything bright, and the sun in the glass of the camera. The last step. */
    void shine(TextureTarget picture) {
        for (int i=0;i<GLOWS;i++) step(LESS,glows[i].getColorTextureView(),(i==0?picture:glows[i-1]).getColorTextureView(),steps[i].set(i==0?0:1,from,1,0));
        for (int i=GLOWS-1;i>0;i--) step(MORE,glows[i-1].getColorTextureView(),glows[i].getColorTextureView(),steps[GLOWS+i].set(2,0,.94f,0));
        if (flare>0) try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova flares",picture.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(FLARE));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(more,lens,offset,numbers));
            pass.setUniform("Depth",picture.getDepthTextureView(),near());
            pass.setUniform("Scene",glows[1].getColorTextureView(),soft());
            pass.draw(3,1,0,0);
        }
        step(POUR,picture.getColorTextureView(),glows[0].getColorTextureView(),steps[2*GLOWS].set(3,0,glow,0));
    }
    private void step(RenderPipeline how,GpuTextureView to,GpuTextureView from,Vector4f numbers) {
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova glow",to,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(how));
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(plain,numbers,none,plain));
            pass.setUniform("Scene",from,soft());
            pass.draw(3,1,0,0);
        }
    }
    /** Gives the pictures back. The next turn makes new ones. */
    void free() {
        if (bounced==null) return;
        bounced.destroyBuffers();
        rayed.destroyBuffers();
        calm.destroyBuffers();
        still.destroyBuffers();
        far.destroyBuffers();
        bounced=rayed=calm=still=far=null;
        for (int i=0;i<GLOWS;i++) {
            glows[i].destroyBuffers();
            glows[i]=null;
        }
    }
}