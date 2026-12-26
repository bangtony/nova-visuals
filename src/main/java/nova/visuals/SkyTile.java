package nova.visuals;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/** The living pictures of Time & Weather: one quad each, drawn by a shader that gets only the time and the choice. */
final class SkyTile {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/sky_tile");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/sky_tile"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withVertexBinding(0,DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    /** The pictures start here inside their tiles. */
    static final int INSET=7;
    private static final int TIMES=TimeWeather.TIME_MODES.length;
    private static final float[] focus=new float[TIMES+TimeWeather.WEATHER_MODES.length];
    private static double shownTime=TimeWeather.customTime;
    private static long last;

    /** Repeated in sky_tile.vsh. */
    private static final int ROOM=4;

    private SkyTile() {}

    static void draw(GuiGraphicsExtractor g,int hover,double opacity,Appearance style) {
        int alpha=(int)Math.round(255*opacity);
        if (alpha<=0) return;
        long now=System.nanoTime();
        double dt=Math.min((now-last)*1e-9,.1);
        boolean opened=now-last>500_000_000L;
        last=now;
        // The sun glides to the time of the slider.
        shownTime=opened?TimeWeather.customTime:shownTime+(TimeWeather.customTime-shownTime)*(1-Math.exp(-dt*9));
        int phase=(int)(now/976_562L&0xffff);
        double turn=phase/65536.*2*Math.PI;
        for (int i=0;i<focus.length;i++) {
            boolean time=i<TIMES;
            int mode=time?i:i-TIMES;
            float over=hover==(time?TimeWeather.TIME:TimeWeather.WEATHER)+mode?1:0;
            focus[i]=opened?over:focus[i]+(over-focus[i])*(float)(1-Math.exp(-dt*10));
            boolean active=mode==(time?TimeWeather.timeMode:TimeWeather.weatherMode);
            int ticks=time?TimeWeather.shownTicks(mode):TimeWeather.WEATHER_TICKS;
            if (time) ticks=switch(mode) {
                case 1 -> ticks+(int)(500*Math.sin(turn*2));
                case 2 -> ticks+(int)(240*(1+Math.sin(turn*4))); // the moon rises at 12340
                case 3 -> ticks+(int)(600*Math.sin(turn*2));
                case 4 -> (int)Math.round(shownTime);
                default -> 0;
            };
            var pose=new Matrix3x2f(g.pose()).translate((time?TimeWeather.timeX(mode):TimeWeather.weatherX(mode))+INSET,
                    (time?TimeWeather.TIME_Y:TimeWeather.WEATHER_Y)+INSET);
            int width=(time?TimeWeather.TIME_W:TimeWeather.WEATHER_W)-2*INSET;
            int ink=active && !style.light()?style.visibleAccent():style.light()?active?0xffffff:0xe6e9f1:active || over>0?0xeeeeee:0xa5a5a5;
            Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                    new Quad(pose,width,i,Math.round(focus[i]*63),alpha<<24|ink,ticks,phase,
                            new ScreenRectangle(-ROOM,-ROOM,width+2*ROOM,TimeWeather.ART_H+2*ROOM).transformMaxBounds(pose)));
        }
    }

    // The coordinates carry the picture and how close it is, in steps larger than the picture. The two shorts are the time
    // of the day and the time of the motion, 64 seconds in 65536 steps.
    private record Quad(Matrix3x2f pose,int width,int scene,int focus,int color,int ticks,int phase,
                        ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            // Room around the picture, so that its soft edge is not cut off.
            vertex(out,-ROOM,-ROOM);
            vertex(out,-ROOM,TimeWeather.ART_H+ROOM);
            vertex(out,width+ROOM,TimeWeather.ART_H+ROOM);
            vertex(out,width+ROOM,-ROOM);
        }
        private void vertex(VertexConsumer out,int x,int y) {
            out.addVertexWith2DPose(pose,x,y).setColor(color).setUv(scene*512+ROOM+x,focus*256+ROOM+y).setUv2(ticks,phase);
        }
    }
}
