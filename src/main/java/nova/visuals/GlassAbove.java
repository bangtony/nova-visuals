package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Glass cards above a menu. The glass of the HUD shows only the world behind it, so these are drawn when the GUI of the frame is
 * finished: the blur sees the menu itself. Without a card it does nothing.
 */
final class GlassAbove {
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/glass_above"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/glass_above"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("InSampler",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Art",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    /** One card of this frame. The numbers are pixels. */
    private static final class Card {
        final Matrix4f numbers=new Matrix4f();
        final Matrix3x2f place=new Matrix3x2f();
        final Vector4f color=new Vector4f(1);
        final Vector3f offset=new Vector3f();
        final Matrix4f rest=new Matrix4f();
        float x,y,w,h;
        TextureSetup art;
    }
    private static final Card[] cards=new Card[12];
    private static int count;

    private GlassAbove() {}

    /** The place is in units of the GUI. Main thread, before the GUI is drawn. */
    static void add(float x,float y,float w,float h,float radius,double visibility,TextureSetup art) {
        if (count==cards.length || visibility<=0) return;
        var card=cards[count]==null?cards[count]=new Card():cards[count];
        count++;
        var window=Minecraft.getInstance().getWindow();
        float unit=window.getGuiScale();
        // Whole pixels at rest, so that all four sides look the same.
        boolean still=visibility>=1;
        card.x=still?Math.round(x*unit):x*unit;
        card.y=still?Math.round(y*unit):y*unit;
        card.w=still?Math.round(w*unit):w*unit;
        card.h=still?Math.round(h*unit):h*unit;
        card.art=art;
        card.numbers.zero().m00(card.x).m01(card.y).m02(card.w).m03(card.h)
                .m10(radius*unit).m11((float)Math.min(1,visibility)).m12(HudSettings.style().light()?1:0).m13(HudSettings.rim()).m23(Math.max(1,card.h/64));
    }
    /** The GUI is on the screen. */
    static void draw() {
        if (count==0) return;
        int n=count;
        count=0;
        var target=Minecraft.getInstance().gameRenderer.mainRenderTarget();
        var pipeline=RenderSystem.getCompiledPipelineNullable(PIPELINE);
        var view=target.getColorTextureView();
        if (pipeline==null || view==null) return;
        int width=target.getColorTexture().getWidth(0),height=target.getColorTexture().getHeight(0);
        float unit=Minecraft.getInstance().getWindow().getGuiScale();
        for (int i=0;i<n;i++) {
            var c=cards[i];
            TrackerGlass.prepare(c.place.identity().scale(1/unit),(int)c.x-3,(int)c.y-3,(int)Math.ceil(c.x+c.w)+3,(int)Math.ceil(c.y+c.h)+3);
        }
        TrackerGlass.capture();
        var scene=TrackerGlass.scene();
        if (scene==null) return;
        boolean blurs=HudSettings.blur()>0;
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova cards above the menu",view,Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("InSampler",scene,linear);
            for (int i=0;i<n;i++) {
                var c=cards[i];
                c.numbers.m20(width).m21(height).m22(blurs?1:0);
                int left=Math.clamp((int)c.x-1,0,width),right=Math.clamp((int)Math.ceil(c.x+c.w)+1,0,width);
                int low=Math.clamp(height-(int)Math.ceil(c.y+c.h)-1,0,height),high=Math.clamp(height-(int)c.y+1,0,height);
                if (right<=left || high<=low) continue;
                pass.enableScissor(left,low,right-left,high-low);
                pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(c.numbers,c.color,c.offset,c.rest));
                pass.setUniform("Art",c.art.texure0(),c.art.sampler0());
                pass.draw(3,1,0,0);
                c.art=null;
            }
        }
    }
}