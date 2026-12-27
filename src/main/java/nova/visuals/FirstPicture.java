package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * The driver finishes a program only when something is drawn with it for the first time. Many new ones in one frame stop the game for a moment,
 * so they are shown to the driver one after the other while the game loads. After an update of a running game that happens when their effect is switched on.
 */
final class FirstPicture {
    private final List<RenderPipeline> all;
    private int done;

    FirstPicture(List<RenderPipeline> all) { this.all=all; }

    /** Every frame. Behind the loading screen nobody sees it. */
    static void frame() { if (Minecraft.getInstance().gui.overlay()!=null && WeatherStage.FIRST.next()) Execution.FIRST.next(); }
    /** Render thread, outside of a render pass. One program in a frame. True when the driver knows all of them. */
    boolean next() {
        if (done==all.size()) return true;
        var compiled=RenderSystem.getCompiledPipelineNullable(all.get(done));
        // The game is not that far yet.
        if (compiled==null) return false;
        // Another graphics backend makes the whole program in advance.
        if (compiled instanceof FrontendRenderPipeline made && made.backendRenderPipeline() instanceof GlRenderPipeline gl) GlHands.draw(gl.program().getProgramId());
        else done=all.size()-1;
        return ++done==all.size();
    }
}
