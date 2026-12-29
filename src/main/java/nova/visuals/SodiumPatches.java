package nova.visuals;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import java.util.ArrayList;
import java.util.List;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.oit.OitStage;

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

    /** What the first picture of a world needs from the graphics card. Sodium asks for it only then, and the picture has to wait. */
    static List<RenderPipeline> ahead() {
        if (IrisBridge.runs()) return List.of();
        var ground=new Ground();
        var all=new ArrayList<RenderPipeline>();
        for (var pass:DefaultTerrainRenderPasses.ALL) {
            var own=ground.of(pass);
            if (Panels.CHUNK_ANIMATOR.enabled) all.add(ChunkAnimator.sodium(own));
            all.add(own);
        }
        return all;
    }
    /** Where the regions are, for all passes of the frame at once. */
    @Patch(in=AT+"DefaultChunkRenderer",method="render")
    static void places(Object self,ChunkRenderMatrices matrices,ChunkRenderListIterable lists,TerrainRenderPass kind,CameraTransform camera,FogParameters fog,boolean sorted,RenderPass pass,GpuSampler sampler,
            GpuBufferSlice slice,GpuBuffer buffer,OitStage stage) {
        if (!Lean.placing(pass)) return;
        long now=System.currentTimeMillis();
        for (var all=lists.iterator(false);all.hasNext();) {
            var region=all.next().getRegion();
            if (region.getResources()!=null)
                Lean.place(region.getId(),region.getOriginX()-camera.intX,region.getOriginY()-camera.intY,region.getOriginZ()-camera.intZ,Math.toIntExact(now-region.getCreationTime()));
        }
        Lean.placed(pass);
    }
    @Patch(in=AT+"DefaultChunkRenderer",method="render",at=Patch.At.REPLACE,call="com.mojang.renderpearl.api.commands.RenderPass.pushConstants")
    static void place(Object self,RenderPass pass,java.nio.ByteBuffer own) { if (!Lean.place(pass,own)) pass.pushConstants(own); }

    /** Only for its programs, it draws nothing. */
    private static final class Ground extends ShaderChunkRenderer {
        Ground() { super(ChunkMeshFormats.getCurrent()); }
        RenderPipeline of(TerrainRenderPass pass) {
            begin(pass,null);
            var made=activeProgram;
            end();
            return made;
        }
        @Override public void prepare(ChunkRenderListIterable lists,CameraTransform camera,boolean sorted) {}
        @Override public void render(ChunkRenderMatrices matrices,ChunkRenderListIterable lists,TerrainRenderPass pass,CameraTransform camera,FogParameters fog,boolean sorted,
                RenderPass to,GpuSampler sampler,GpuBufferSlice slice,GpuBuffer buffer,OitStage stage) {}
        @Override public void rotate() {}
    }
}
