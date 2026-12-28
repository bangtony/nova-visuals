package nova.visuals;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.Optional;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;

/** Native 26.3 GUI format. Pipelines shared by the HUD widgets. */
public final class TrackerPipelines {
    public static RenderPipeline arrows,face,health,gear,glass,merged,menuGlass,window,capture,blur,grid,tile,text,potion,trailPreview,minimap,studio;
    private TrackerPipelines() {}

    public static void init(RenderPipeline.Snippet gui) {
        capture=CloseFade.CAPTURE;
        blur=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/widget_blur"))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/widget_blur"))
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("InSampler",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("NovaBlur",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,
                        ColorTargetState.WRITE_COLOR))
                .build();
        potion=build(gui,"potion_icon",false);
        minimap=build(gui,"minimap",false);
        grid=build(gui,"inventory_grid",false);
        tile=build(gui,"tile",false);
        text=build(gui,"widget_text",true);
        trailPreview=build(gui,"trail_preview",true);
        glass=twoPictures(gui,"tracker_glass");
        merged=twoPictures(gui,"merged_glass");
        arrows=arrowPipeline();
        menuGlass=RenderPipeline.builder(gui)
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/menu_glass"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/menu_glass"))
                .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.SAMPLER1)
                .build();
        window=build(gui,"window",false);
        studio=build(gui,"studio_view",false);
        face=build(gui,"tracker_face",false);
        health=build(gui,"tracker_health",false);
        gear=build(gui,"tracker_gear",true);
    }

    private static RenderPipeline arrowPipeline() {
        var shader=Identifier.fromNamespaceAndPath("nova_visuals","core/player_arrows");
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/player_arrows"))
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withVertexBinding(0,com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
                .withCull(false).build();
    }

    private static RenderPipeline twoPictures(RenderPipeline.Snippet gui,String name) {
        return RenderPipeline.builder(gui)
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/"+name))
                .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.SAMPLER1)
                .build();
    }
    private static RenderPipeline build(RenderPipeline.Snippet gui,String name,boolean premultiplied) {
        var builder=RenderPipeline.builder(gui)
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/"+name));
        if (premultiplied) builder.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
        return builder.build();
    }

    public static final class Gear extends TrackingItemStackRenderState {
        public final int opacity;
        /** The pixels in a row of a flat picture that is not the one of the sprite, see TotemItem. */
        int pixels;
        Gear(int opacity) { this.opacity=opacity; }
    }
}
