package nova.visuals;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.minecraft.client.OptionInstance;

/** Places in Sodium, only for a game that has it. It draws the ground instead of the game, so ChunkAnimator needs its own way there. */
final class SodiumPatches {
    private SodiumPatches() {}

    private static final String AT="net.caffeinemc.mods.sodium.client.render.chunk.";
    /** The first blocks of a section are there. */
    @Patch(in=AT+"RenderSection",method="consumeFade",at=Patch.At.RETURN)
    static boolean comes(RenderSection section,boolean first) {
        if (first && Panels.CHUNK_ANIMATOR.enabled) ChunkAnimator.comes();
        return first;
    }
    /** A section can get other blocks while it is still on its way. That must not end the motion. What is close to the player Sodium shows at once. */
    @Patch(in=AT+"UniformBufferManager",method="writeMeshTimes")
    static boolean time(UniformBufferManager self,int region,int section,int time) { return Panels.CHUNK_ANIMATOR.enabled && ChunkAnimator.keeps(region*256+section,time); }
    /** How long a section fades in. For a picture of the world all of them have to be there at once. Our shader finds the whole motion in this number. */
    @Patch(in=AT+"UniformBufferManager",method="update",at=Patch.At.REPLACE,call="net.minecraft.client.OptionInstance.get",index=0)
    static Object fade(UniformBufferManager self,OptionInstance<?> option) { return WorldShader.fills()?(Object)0.0:ChunkAnimator.moves()?(Object)ChunkAnimator.code():option.get(); }
    @Patch(in=AT+"ShaderChunkRenderer",method="compileProgram",at=Patch.At.RETURN)
    static RenderPipeline ground(ShaderChunkRenderer self,RenderPipeline own) { return own!=null && ChunkAnimator.moves()?ChunkAnimator.sodium(own):own; }
}
