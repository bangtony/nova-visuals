package nova.visuals;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * The driver finishes a program only when something is drawn with it for the first time. Many new ones in one frame stop the game for a moment,
 * so they are shown to the driver one after the other while the game loads. After an update of a running game that happens when their effect is switched on.
 */
final class FirstPicture {
    /** Null until the game has read its resources. Whoever asks for a program of the mod before that gets an error. */
    private static final VarHandle CACHE;
    static {
        try { CACHE=MethodHandles.privateLookupIn(RenderSystem.class,MethodHandles.lookup()).findStaticVarHandle(RenderSystem.class,"currentPipelineCache",PipelineCache.class); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot see the programs of the game",e); }
    }
    private final List<RenderPipeline> all;
    private int done;

    FirstPicture(List<RenderPipeline> all) { this.all=all; }

    /** Every frame. Behind the loading screen nobody sees it. */
    static void frame() { if (Minecraft.getInstance().gui.overlay()!=null && WeatherStage.FIRST.next() && Execution.FIRST.next() && Sukuna.FIRST.next() && Rasengan.FIRST.next() && Chidori.FIRST.next() && Hollow.FIRST.next()) Joining.paint(); }
    /** Render thread, outside of a render pass. One program in a frame. True when the driver knows all of them. */
    boolean next() {
        if (done==all.size()) return true;
        if ((PipelineCache)CACHE.get()==null) return false;
        // Another graphics backend makes the whole program in advance.
        if (!show(RenderSystem.getCompiledPipeline(all.get(done)))) done=all.size()-1;
        return ++done==all.size();
    }
    static boolean show(CompiledRenderPipeline ready) {
        if (!(ready instanceof FrontendRenderPipeline made) || !(made.backendRenderPipeline() instanceof GlRenderPipeline gl)) return false;
        GlHands.draw(gl.program().getProgramId());
        return true;
    }
}
