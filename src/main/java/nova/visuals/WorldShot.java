package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.awt.image.BufferedImage;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.Minecraft;

/**
 * The picture of the own world for the lobby. The one of the game has only 64 pixels, so this one is taken once for every visit, without
 * the HUD. The graphics card makes it small, and everything else happens in the background.
 */
final class WorldShot {
    private static final int HEIGHT=384,BYTES=16500;
    /** So long after one has come in, the chunks around are there. */
    private static final long CALM=12_000_000_000L;

    private static volatile Object world;
    private static boolean wanted,taken;
    private static volatile byte[] picture;
    private static TextureTarget small;

    private WorldShot() {}

    /** Null until it is ready. The same bytes stay for the whole visit. */
    static byte[] of(Minecraft game,long inside) {
        if (world!=game.level) {
            world=game.level;
            taken=wanted=false;
            picture=null;
        }
        wanted=!taken && inside>CALM && game.gui.screen()==null && game.gui.overlay()==null && game.player!=null && game.player.isAlive();
        return picture;
    }
    /** The world is drawn, the GUI is not. */
    static void frame() {
        if (small!=null && taken) {
            small.destroyBuffers();
            small=null;
        }
        if (!wanted) return;
        wanted=false;
        var game=Minecraft.getInstance();
        if (game.level==null || game.level!=world || game.gui.screen()!=null) return;
        var target=game.gameRenderer.mainRenderTarget();
        var view=target.getColorTextureView();
        var pipeline=RenderSystem.getCompiledPipelineNullable(MotionBlur.CAPTURE);
        if (view==null || pipeline==null || (target.getColorTexture().usage()&GpuTexture.USAGE_TEXTURE_BINDING)==0) return;
        int width=(int)Math.round((double)HEIGHT*target.getColorTexture().getWidth(0)/target.getColorTexture().getHeight(0));
        if (width<HEIGHT || width>4*HEIGHT) return;
        if (small==null) {
            // Its memory first, the picture in the next frame.
            small=new TextureTarget("Nova world picture",width,HEIGHT,GpuFormat.RGBA8_UNORM,null);
            wanted=true;
            return;
        }
        if (small.getColorTexture().getWidth(0)!=width) {
            small.destroyBuffers();
            small=null;
            return;
        }
        taken=true;
        var device=RenderSystem.getDevice();
        var encoder=device.createCommandEncoder();
        try (var pass=encoder.createRenderPass(()->"Nova world picture",small.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("InSampler",view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
        var buffer=device.createBuffer(()->"Nova world picture",GpuBuffer.USAGE_MAP_READ|GpuBuffer.USAGE_COPY_DST,4L*HEIGHT*HEIGHT);
        var here=world;
        encoder.copyTextureToBuffer(small.getColorTexture(),buffer,0,()->{
            var pixels=new int[HEIGHT*HEIGHT];
            try (var map=buffer.map(true,false)) { map.data().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels); }
            finally { buffer.close(); }
            Workers.POOL.execute(()->pack(pixels,here));
        },0,(width-HEIGHT)/2,0,HEIGHT,HEIGHT);
    }
    /** A worker. The first row of the graphics card is the lowest one. */
    private static void pack(int[] pixels,Object here) {
        try {
            var image=new BufferedImage(HEIGHT,HEIGHT,BufferedImage.TYPE_INT_RGB);
            var row=new int[HEIGHT];
            for (int y=0;y<HEIGHT;y++) {
                for (int x=0;x<HEIGHT;x++) {
                    int c=pixels[y*HEIGHT+x];
                    row[x]=(c&255)<<16|c&0xff00|c>>16&255;
                }
                image.setRGB(0,HEIGHT-1-y,HEIGHT,1,row,0,HEIGHT);
            }
            var bytes=Lobby.jpeg(Lobby.square(image,Lobby.ICON),BYTES);
            if (here==world) picture=bytes;
        } catch (java.io.IOException | RuntimeException ignored) { /* The one of the game stays. */ }
    }
    static void release() {
        if (small!=null) small.destroyBuffers();
        small=null;
        world=null;
        picture=null;
        wanted=taken=false;
    }
}