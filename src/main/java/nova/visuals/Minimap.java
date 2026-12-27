package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.data.AtlasIds;
import static org.lwjgl.sdl.SDLScancode.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Player-oriented terrain, rendered separately from the main camera and its depth buffer. */
public final class Minimap {
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }

    public static final RenderPipeline TERRAIN=RenderPipeline.builder()
            .withLocation(id("pipeline/map_terrain"))
            .withVertexShader(id("core/map_terrain")).withFragmentShader(id("core/map_terrain"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("MapView",UniformType.UNIFORM_BUFFER)
                    .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("WorldLight",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGBA32_FLOAT)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                    .addAttribute("Light",GpuFormat.RGBA8_UNORM).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL))
            .withCull(true).build();
    public static final RenderPipeline MARKER=RenderPipeline.builder()
            .withLocation(id("pipeline/map_marker"))
            .withVertexShader(id("core/map_marker")).withFragmentShader(id("core/map_marker"))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("MapView",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    static final int INSET=6,W=256+2*INSET,H=W+36;
    static final int MIN_TILT=1,MAX_TILT=60;
    static final int MIN_ZOOM=50,MAX_ZOOM=200,ZOOM_STEP=10;
    static boolean enabled,volume=true,smoothRotation=true;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.MINIMAP); }
    static int zoom=100;
    static boolean zoom(int percent) {
        int next=Math.clamp(percent,MIN_ZOOM,MAX_ZOOM);
        if(next==zoom) return false;
        zoom=next;
        return true;
    }

    public static boolean key(long window,int action,KeyEvent event) {
        if(!effective() || action==InputConstants.RELEASE) return false;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.gui.screen()!=null || mc.gui.overlay()!=null
                || window!=0 && window!=mc.getWindow().handle()
                || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden) return false;
        return zoomKey(event);
    }

    static boolean zoomKey(KeyEvent event) {
        int direction=switch(event.key()) {
            case SDL_SCANCODE_MINUS,SDL_SCANCODE_KP_MINUS -> -1;
            case SDL_SCANCODE_EQUALS,SDL_SCANCODE_KP_PLUS -> 1;
            default -> 0;
        };
        if(direction==0 || event.hasControlDown() || event.hasAltDown() || InputConstants.isKeyDown(SDL_SCANCODE_F3)) return false;
        if(zoom(zoom+direction*ZOOM_STEP)) HudSettings.save();
        return true;
    }

    static int tilt=25;
    static boolean tilt(int value) {
        int next=Math.clamp(value,MIN_TILT,MAX_TILT);
        if(tilt==next) return false;
        tilt=next;
        return true;
    }
    static int size=100;
    // The origin is clamped to the nearest safe corner even on resize.
    private static double x,y;
    static void size(int percent) { size=Math.clamp(percent,HudSettings.MIN,HudSettings.MAX); }
    static void position(double cx,double cy) {
        if(Double.isFinite(cx) && Double.isFinite(cy)) {
            x=Math.clamp(cx,0,1);
            y=Math.clamp(cy,0,1);
        }
    }
    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("minimap","false"));
        volume=Boolean.parseBoolean(values.getProperty("minimap.3d","true"));
        smoothRotation=Boolean.parseBoolean(values.getProperty("minimap.smoothRotation","true"));
        try { zoom(Integer.parseInt(values.getProperty("minimap.zoom","100"))); }
        catch(NumberFormatException ignored) { zoom=100; }
        try { tilt(Integer.parseInt(values.getProperty("minimap.tilt","25"))); }
        catch(NumberFormatException ignored) { tilt=25; }
        try {
            size(Integer.parseInt(values.getProperty("minimap.size","100")));
            position(Double.parseDouble(values.getProperty("minimap.x","0")),
                     Double.parseDouble(values.getProperty("minimap.y","0")));
        } catch(NumberFormatException ignored) { size=100; x=y=0; }
    }
    static void save(Properties values) {
        values.setProperty("minimap",Boolean.toString(enabled));
        values.setProperty("minimap.3d",Boolean.toString(volume));
        values.setProperty("minimap.tilt",Integer.toString(tilt));
        values.setProperty("minimap.zoom",Integer.toString(zoom));
        values.setProperty("minimap.smoothRotation",Boolean.toString(smoothRotation));
        values.setProperty("minimap.size",Integer.toString(size));
        values.setProperty("minimap.x",Double.toString(x));
        values.setProperty("minimap.y",Double.toString(y));
    }

    static float unit(int width,int height) {
        return Math.min(EnemyHud.unit(width,height),Math.min(width/(2f*W+34),height/(2f*H+34)));
    }
    static float centerX(int width,int height) {
        float margin=(W*.005f*size+HudLinks.margin(HudPiece.MAP,17))*unit(width,height);
        return (float)Math.clamp(x*width,margin,Math.max(margin,width-margin));
    }
    static float centerY(int width,int height) {
        float margin=(H*.005f*size+HudLinks.margin(HudPiece.MAP,17))*unit(width,height);
        return (float)Math.clamp(y*height,margin,Math.max(margin,height-margin));
    }

    // Drawing to a supersampled target keeps the compass needle and distant
    // block edges smooth even at non-integral GUI scales.
    private static final int RESOLUTION=640;
    private static Minimap map;
    private final TextureTarget target=new TextureTarget("Nova minimap",RESOLUTION,RESOLUTION,
            GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    private final TextureSetup texture=TextureSetup.singleTexture(target.getColorTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    private final MapTerrain terrain=new MapTerrain();
    private boolean pending;
    private long lastUse;
    private final MapLabels labels=new MapLabels();
    private float markerAngle;
    private Vec3 player;

    private Minimap() {}

    public static void render(GuiGraphicsExtractor g) {
        if(!effective()) return;
        var mc=Minecraft.getInstance();
        var screen=mc.gui.screen();
        if(mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || screen instanceof ChatScreen
                || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        draw(g);
    }

    static void draw(GuiGraphicsExtractor g) {
        int width=g.guiWidth(),height=g.guiHeight();
        drawAt(g,centerX(width,height),centerY(width,height),unit(width,height)*size*.01f,1);
    }

    static void preview(GuiGraphicsExtractor g,float alpha) {
        drawAt(g,TrackerDialog.MAP_COLUMN*.5f,(TrackerDialog.HEADER+TrackerDialog.MAP_H)*.5f,
                (TrackerDialog.MAP_COLUMN-76f)/W,alpha);
    }

    private static void drawAt(GuiGraphicsExtractor g,float x,float y,float scale,float alpha) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null) return;
        if(map==null) map=new Minimap();
        float delta=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float yaw=(float)Math.toRadians((smoothRotation?mc.player.getViewYRot(delta):mc.player.getYRot())%360);
        map.player=mc.player.getPosition(delta);
        map.markerAngle=map.terrain.update(mc.level,PearlMap.focus(map.player),map.player.y,PearlMap.zoom(),yaw);
        map.pending=true;
        int tint=(Math.round(alpha*255)<<24)|0xffffff;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(scale,scale).translate(-W*.5f,-H*.5f);
        g.nextStratum();
        TrackerGlass.minimap(pose,alpha);
        g.nextStratum();
        // Two steps of room on each side, so that the soft edge is not cut off.
        float room=2f/(W-2*INSET);
        mc.gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new BlitRenderState(TrackerPipelines.minimap,map.texture,new Matrix3x2f(pose),
                        INSET-2,INSET-2,W-INSET+2,W-INSET+2,-room,1+room,1+room,-room,tint,null));
        g.nextStratum();
        map.labels.draw(g,map.terrain,map.texture,delta,tint);
        pose.popMatrix();
    }

    public static void renderPending() {
        if(map==null) return;
        if(!map.pending) {
            // The menu hides the map. Keep it, so that closing the menu does not build it again.
            if(Minecraft.getInstance().level==null || System.nanoTime()-map.lastUse>(effective()?60_000_000_000L:1_500_000_000L)) release();
            return;
        }
        map.lastUse=System.nanoTime();
        map.pending=false;
        map.terrain.upload();
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var device=RenderSystem.getDevice();
        try(var pass=device.createCommandEncoder().createRenderPass(()->"Nova minimap",
                map.target.getColorTextureView(),Optional.of(new Vector4f(.088f,.14f,.19f,1)),
                map.target.getDepthTextureView(),OptionalDouble.of(0))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(TERRAIN));
            pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
            pass.setUniform("WorldLight",Minecraft.getInstance().gameRenderer.levelLightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            map.terrain.draw(pass);
            PearlMap.draw(pass,map.terrain);
            pass.setPipeline(RenderSystem.getCompiledPipeline(MARKER));
            int accent=HudSettings.style().accent();
            var view=new Matrix4f().rotationY(map.markerAngle).setTranslation(
                    ((accent>>16)&255)/255f,((accent>>8)&255)/255f,(accent&255)/255f)
                    // Away from the middle only while the map follows a pearl.
                    .m03(map.terrain.mapX(map.player)).m13(map.terrain.mapY(map.player));
            pass.setUniform("MapView",RenderSystem.getDynamicUniforms().writeTransform(view).slice(0,64));
            // One shadow and two shallow faces of the folded needle.
            pass.draw(12,1,0,0);
        }
    }

    public static void release() {
        if(map==null) return;
        map.terrain.close();
        map.labels.close();
        map.target.destroyBuffers();
        map=null;
        PearlMap.reset();
    }
}
