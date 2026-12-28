package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** Render the vanilla arms and the knife against the same supersampled depth buffer. */
public final class HandLayer {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/hand_resolve");
    public static final RenderPipeline RESOLVE=RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/hand_resolve"))
        .withVertexShader(SHADER).withFragmentShader(SHADER)
        .withBindGroupLayout(BindGroupLayout.builder()
                .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                .withUniform("HandsLayer",UniformType.COMBINED_IMAGE_SAMPLER).build())
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)).build();

    private static final Vector4f pixel=new Vector4f();
    private static final Matrix4f identity=new Matrix4f();
    private static final Vector3f zero=new Vector3f();
    private static final Optional<Vector4fc> CLEAR=Optional.of(new Vector4f(0f));
    private static TextureTarget layer;
    private static GpuTextureView output;
    private static long lastUse;
    /** Hand Highlight draws the finished layer, or View Model has light around a hand. */
    private static boolean light,hot;
    /** A pack has drawn the hands, and only the light comes from here. */
    private static boolean over;
    private static boolean hands;
    private HandLayer() {}

    /** The hands of the game are about to be put together, see Patches. */
    static void hands(boolean now) { hands=now; }
    static boolean shape() { return hands && (Panels.HAND_HIGHLIGHT.enabled || Panels.VIEW_MODEL.glows()); }

    public static RenderPass begin(CommandEncoder encoder,Supplier<String> name,GpuTextureView color,
            Optional<Vector4fc> clear,GpuTextureView depth,OptionalDouble depthClear) {
        output=null;
        light=Panels.HAND_HIGHLIGHT.enabled;
        hot=Panels.VIEW_MODEL.glows();
        over=(light || hot) && WorldShader.paints() && !Hands.pending();
        if (!Hands.pending() && !light && !hot) return encoder.createRenderPass(name,color,clear,depth,depthClear);
        int w=color.getWidth(0), h=color.getHeight(0);
        // Limit the combined temporary color/depth surfaces to 128 MiB on large displays.
        int limit=RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSize();
        double scale=Math.min(2.0,Math.min((double)limit/Math.max(w,h),Math.sqrt(16777216.0/w/h)));
        // For the light alone the hands stay as the game draws them.
        if (!light && !Hands.pending()) scale=1;
        else if (light || hot) scale=Math.max(1,scale);
        else if (scale<=1) return encoder.createRenderPass(name,color,clear,depth,depthClear);
        int sw=(int)(w*scale),sh=(int)(h*scale);
        if (layer==null || layer.getColorTextureView().getWidth(0)!=sw || layer.getColorTextureView().getHeight(0)!=sh) {
            release();
            layer=new TextureTarget("Nova first-person hands",sw,sh,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        }
        lastUse=System.nanoTime();
        output=color;
        pixel.set(1f/w,1f/h,1f/sw,1f/sh);
        return encoder.createRenderPass(name,layer.getColorTextureView(),CLEAR,layer.getDepthTextureView(),OptionalDouble.of(0));
    }

    public static void resolve() {
        hands=false;
        if (output==null) return;
        var destination=output;
        output=null;
        if (light) Panels.HAND_HIGHLIGHT.finish(layer.getColorTextureView(),destination,over);
        else if (!over) smooth(destination);
        if (hot) Panels.VIEW_MODEL.finish(layer.getColorTextureView(),destination);
    }
    private static void smooth(GpuTextureView destination) {
        var transform=RenderSystem.getDynamicUniforms().writeTransform(identity,pixel,zero,identity);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova hand antialiasing",destination,Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(RESOLVE));
            pass.setUniform("DynamicTransforms",transform);
            pass.setUniform("HandsLayer",layer.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    static void trim() {
        if (layer!=null && System.nanoTime()-lastUse>3_000_000_000L) release();
    }
    static void release() {
        if (layer!=null) layer.destroyBuffers();
        layer=null;
        output=null;
    }
}
