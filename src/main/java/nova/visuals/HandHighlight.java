package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** An outline, light around and a veil over the hands and what they hold. Works on the picture of HandLayer. */
final class HandHighlight extends Panel {
    static final int OUTLINE=0,GLOW=1,FILL=2;
    final Options what=add(new Options("what",names("Outline","Glow","Fill"),icons(MenuIcon.BLOCK,MenuIcon.SUN,MenuIcon.BUCKET),true,true,false));
    final Slider width=add(only(()->what.on(OUTLINE),new Slider("width","Outline width"," px",1,6,2,1)));
    final Slider size=add(only(()->what.on(GLOW),new Slider("size","Glow size","%",10,100,50,5)));
    final Slider strength=add(new Slider("strength","Strength","%",20,100,80,5));
    final Tint tint=add(new Tint("color"));

    HandHighlight() {
        super("hand_highlight","Hand Highlight",MenuIcon.HIGHLIGHT,
                "Light around your hands and the item you hold.",
                "hand item outline glow chams shader підсвітка рук підсвічування контур подсветка рук");
    }

    private static final Identifier SCREEN=Identifier.fromNamespaceAndPath("nova_visuals","core/hand_resolve"),
            SOFT=Identifier.fromNamespaceAndPath("nova_visuals","core/hand_glow"),MIX=Identifier.fromNamespaceAndPath("nova_visuals","core/hand_highlight");
    static final RenderPipeline BLUR=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/hand_glow"))
            .withVertexShader(SCREEN).withFragmentShader(SOFT)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Mask",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.R8_UNORM,ColorTargetState.WRITE_ALL)).build();
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/hand_highlight"))
            .withVertexShader(SCREEN).withFragmentShader(MIX)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("HandsLayer",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Mask",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)).build();

    /** The outline in pixels of a screen that is 1080 high, the size of the glow in percent, the color with its strength, and the box of the picture that gets light, see ViewModel.Shape. Null for all of it. */
    record Look(float outline,float glow,boolean fill,int rgb,float power,float[] room) {}
    private static final float[] EVERYWHERE={0,0,1,0,99,99};

    /** The small pictures of the light. The game and the preview have their own. */
    static final class Passes {
        private final GpuTexture[] textures=new GpuTexture[2];
        private final GpuTextureView[] views=new GpuTextureView[2];
        private int width,height;

        /** Puts the hands of the layer and their light onto a picture. The unit is one pixel of a screen that is 1080 high. */
        void draw(HandHighlight on,GpuTextureView layer,GpuTextureView out,int w,int h,float unit,boolean over) {
            draw(new Look(on.what.on(OUTLINE)?on.width.value:0,on.what.on(GLOW)?on.size.value:0,on.what.on(FILL),on.tint.rgb(),on.strength.value*.01f,null),layer,out,w,h,unit,over);
        }
        void draw(Look on,GpuTextureView layer,GpuTextureView out,int w,int h,float unit,boolean over) {
            // One pixel of the light covers about four units.
            int sw=Math.max(16,Math.round(w/(4*unit))),sh=Math.max(16,Math.round(h/(4*unit)));
            var device=RenderSystem.getDevice();
            if (textures[0]==null || width!=sw || height!=sh) {
                close();
                for (int i=0;i<2;i++) {
                    textures[i]=device.createTexture("Nova hand glow "+i,GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.R8_UNORM,sw,sh,1,1);
                    views[i]=device.createTextureView(textures[i]);
                }
                width=sw;
                height=sh;
            }
            int lw=layer.getWidth(0),lh=layer.getHeight(0);
            // The outline needs a little light around the hands, too: it shows where to look for them.
            float wide=on.glow>0?1.1f+on.glow*.044f:1.6f;
            var encoder=device.createCommandEncoder();
            blur(encoder,layer,views[0],1f/sw,1f/sh,0,0,0);
            blur(encoder,views[0],views[1],1f/sw,1f/sh,1f/sw,0,wide);
            blur(encoder,views[1],views[0],1f/sw,1f/sh,0,1f/sh,wide);
            int rgb=on.rgb;
            var room=on.room==null?EVERYWHERE:on.room;
            var transform=RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(),new Vector4f(1f/w,1f/h,1f/lw,1f/lh),new Vector3f(),
                    new Matrix4f().zero().m00((rgb>>16&255)/255f).m01((rgb>>8&255)/255f).m02((rgb&255)/255f).m03(on.power)
                            .m10(on.outline*unit*lw/w).m11(on.glow>0?1:0).m12(on.fill?1:0).m13(over?1:0)
                            .m20(room[0]).m21(room[1]).m22(room[2]).m23(room[3]).m30(room[4]).m31(room[5]).m32(w/(float)h));
            var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            try (var pass=encoder.createRenderPass(()->"Nova hand highlight",out,Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
                pass.setUniform("DynamicTransforms",transform);
                pass.setUniform("HandsLayer",layer,linear);
                pass.setUniform("Mask",views[0],linear);
                pass.draw(3,1,0,0);
            }
        }
        private static void blur(CommandEncoder encoder,GpuTextureView from,GpuTextureView to,float px,float py,float dx,float dy,float wide) {
            var transform=RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(),new Vector4f(px,py,dx,dy),new Vector3f(),new Matrix4f().zero().m00(wide));
            try (var pass=encoder.createRenderPass(()->"Nova hand glow",to,Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(BLUR));
                pass.setUniform("DynamicTransforms",transform);
                pass.setUniform("Mask",from,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(3,1,0,0);
            }
        }
        void close() {
            for (int i=0;i<2;i++) {
                if (textures[i]==null) continue;
                views[i].close();
                textures[i].close();
                textures[i]=null;
            }
        }
    }

    private final Passes passes=new Passes();
    /** The hands of the game are finished. Over means that they are already in the picture, and only their light is missing. */
    void finish(GpuTextureView layer,GpuTextureView out,boolean over) {
        int h=out.getHeight(0);
        passes.draw(this,layer,out,out.getWidth(0),h,Math.max(.5f,h/1080f),over);
    }
    @Override void switched() { closed(); }
    @Override void closed() { passes.close(); }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.GLOW; }
}
