package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.irisshaders.iris.backend.GraphicsPipeline;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.opengl.GlRenderBackend;
import net.irisshaders.iris.opengl.GlShaderBindings;
import net.irisshaders.iris.opengl.GlWorldCommands;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.samplers.ProgramSamplers;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import net.irisshaders.iris.targets.ColorAttachmentPlan;
import net.irisshaders.iris.uniforms.buffer.DrawUniforms;
import nova.boot.Boot;
import nova.visuals.ShaderCode.Question;
import org.lwjgl.PointerBuffer;

/** Places in Iris, only for a game that has it. While a pack is made beside the game, its long parts leave the render thread here. */
final class IrisPatches {
    private IrisPatches() {}

    /** Iris asks the graphics card for the words that describe this computer. In the background it gets the answer from before. */
    @Patch(in="net.irisshaders.iris.gl.shader.StandardMacros",method="createStandardEnvironmentDefines")
    static Object words() { return RenderSystem.isOnRenderThread()?null:IrisBridge.words; }

    /** The world is finished, and what the mod draws in it comes on top. */
    @Patch(in="net.irisshaders.iris.pipeline.IrisRenderingPipeline",method="finalizeLevelRendering",at=Patch.At.RETURN)
    static void painted(IrisRenderingPipeline self) { if (Boot.mod instanceof Core core) core.painted(); }
    /** Iris has already drawn the hands in the world. Hand Highlight needs their shape once more. */
    @Patch(in="net.irisshaders.iris.Iris",method="isPackInUseQuick")
    static Object quick() { return HandLayer.shape()?(Object)false:null; }
    /** With a pack Iris draws the hands by itself. In a scene of Execution the camera is somewhere else. */
    @Patch(in="net.irisshaders.iris.pathways.HandRenderer",method="canRender")
    static Object hands(net.irisshaders.iris.pathways.HandRenderer self,net.minecraft.client.Camera camera,net.minecraft.client.renderer.GameRenderer renderer) {
        return Panels.EXECUTION.films()?(Object)false:null;
    }
    /** The players of an Execution cast shadows like any others. */
    @Patch(in="net.irisshaders.iris.shadows.ShadowRenderer",method="renderEntities")
    static Object shadows(net.irisshaders.iris.shadows.ShadowRenderer self,Object level,Object dispatcher,com.mojang.blaze3d.vertex.PoseStack at,float part,Object frustum,double x,double y,double z) {
        if (Panels.EXECUTION.alive()) Panels.EXECUTION.give(at,new net.minecraft.world.phys.Vec3(x,y,z),IrisBridge.nodes(self),true);
        return null;
    }
    /** A pack can switch off the dark edges of the screen. While the game behind the menu is another one, that one decides. */
    @Patch(in="net.irisshaders.iris.pipeline.IrisRenderingPipeline",method="shouldRenderVignette")
    static Object edges(IrisRenderingPipeline self) { return WorldShader.edges(self); }
    @Patch(in="net.irisshaders.iris.pipeline.VanillaRenderingPipeline",method="shouldRenderVignette")
    static Object edges(VanillaRenderingPipeline self) { return WorldShader.edges(self); }

    // The code of the programs. The same words get the same answer, also after the next start of the game.
    private static final String WRITER="net.irisshaders.iris.pipeline.transform.TransformPatcher",WORLD="net.irisshaders.iris.pipeline.transform.WorldShaderTransformer";
    private static final String READER="net.irisshaders.iris.pipeline.transform.vulkan.VulkanShaderPatcher";
    @Patch(in=WRITER,method="patchVanilla")
    static Object vanilla(String name,String v,String g,String c,String e,String f,AlphaTest alpha,boolean lines,boolean clouds,boolean light,ShaderAttributeInputs inputs,
            Object2ObjectMap<Tri<String,TextureType,TextureStage>,String> map,Set<String> own) {
        return IrisBridge.code(Question.VANILLA,name,v,g,c,e,f,alpha,lines,clouds,light,inputs,map,own);
    }
    @Patch(in=WRITER,method="patchSodium")
    static Object sodium(String name,String v,String g,String c,String e,String f,AlphaTest alpha,
            Object2ObjectMap<Tri<String,TextureType,TextureStage>,String> map,Set<String> own,boolean shadow) {
        return IrisBridge.code(Question.SODIUM,name,v,g,c,e,f,alpha,map,own,shadow);
    }
    @Patch(in=WRITER,method="patchComposite")
    static Object composite(String name,String v,String g,String f,TextureStage stage,Object2ObjectMap<Tri<String,TextureType,TextureStage>,String> map,Set<String> own) {
        return IrisBridge.code(Question.COMPOSITE,name,v,g,f,stage,map,own);
    }
    @Patch(in=WRITER,method="patchCompute")
    static Object compute(String name,String c,TextureStage stage,Object2ObjectMap<Tri<String,TextureType,TextureStage>,String> map,Set<String> own) {
        return IrisBridge.code(Question.COMPUTE,name,c,stage,map,own);
    }
    @Patch(in=WORLD,method="patchMatrices")
    static Object matrices(Map<PatchShaderType,String> code,boolean some) { return IrisBridge.code(Question.MATRICES,code,some); }
    @Patch(in=WORLD,method="vertexInputs")
    static Object inputs(Map<PatchShaderType,String> code,Map<String,GpuFormat> formats) { return IrisBridge.code(Question.INPUTS,code,formats); }
    @Patch(in=WORLD,method="attributes")
    static Object attributes(String code,List<VertexFormat> formats) { return IrisBridge.code(Question.ATTRIBUTES,code,formats); }
    @Patch(in=READER,method="discover")
    static Object discover(Map<PatchShaderType,String> code) { return IrisBridge.code(Question.DISCOVER,code); }
    @Patch(in=WRITER,method="patchProgram")
    static Object program(String name,Map<PatchShaderType,String> code,ProgramSamplers samplers,DrawUniforms uniforms,ColorAttachmentPlan.Program targets) {
        return IrisBridge.program(name,code,samplers,uniforms,targets);
    }
    /** From here on every program gets its last words, one after another. */
    @Patch(in="net.irisshaders.iris.pipeline.IrisRenderingPipeline",method="<init>",at=Patch.At.BEFORE,call="java.util.Set.forEach")
    static void prepare(IrisRenderingPipeline self) { if (Pieces.here()) IrisBridge.prepare(self); }

    // The programs themselves. In a pack that is made beside the game GlHands does these steps, and the game waits for none of them.
    private static final String GL="com.mojang.renderpearl.backend.opengl.GlStateManager.",PROGRAM="net.irisshaders.iris.opengl.GlShaderBindings";
    @Patch(in=PROGRAM,method="<init>",at=Patch.At.REPLACE,call=GL+"glShaderSource")
    static void source(GlShaderBindings self,int shader,String text) { GlHands.part(shader,IrisBridge.text(self,text)); }
    @Patch(in=PROGRAM,method="<init>",at=Patch.At.REPLACE,call=GL+"glCompileShader")
    static void compile(GlShaderBindings self,int shader) {}
    @Patch(in=PROGRAM,method="<init>",at=Patch.At.REPLACE,call=GL+"glLinkProgram")
    static void link(GlShaderBindings self,int program) {
        if (IrisBridge.dresses()) GlHands.link(program,true);
        else if (Pieces.here()) IrisBridge.link(self,program);
        else GlHands.now(program);
    }
    /** The blocks of a season have a second program. */
    @Patch(in=PROGRAM,method="bind")
    static boolean dress(GlShaderBindings self,ProgramSamplers samplers,DrawUniforms uniforms) {
        if (!Seasons.wanted) return false;
        var twin=IrisBridge.twin(self);
        if (twin==null) return false;
        twin.bind(samplers,uniforms);
        return true;
    }
    @Patch(in=PROGRAM,method="bindPushConstants")
    static boolean dress(GlShaderBindings self,GpuBufferSlice constants) {
        if (!Seasons.ready) return false;
        var twin=IrisBridge.twin(self);
        if (twin==null) return false;
        twin.bindPushConstants(constants);
        return true;
    }
    /** Every other way to a program that is still being made. */
    @Patch(in=PROGRAM,method="finishCompilation")
    static void need(GlShaderBindings self) { GlHands.wait(self.program); }
    /** At the end Iris waits for all programs. The game looks after them itself, a few in every frame. */
    @Patch(in="net.irisshaders.iris.opengl.GlRenderBackend",method="finishCompilation")
    static boolean finish(GlRenderBackend self) {
        if (Pieces.here()) return true;
        ShaderCode.forget();
        return false;
    }

    // A pack runs as soon as it has what every picture needs. What is drawn with the others waits for them, and nobody else does.
    private static final String DRAW="net.irisshaders.iris.opengl.GlWorldCommands";
    @Patch(in=DRAW,method="bindPipeline")
    static boolean bind(GlWorldCommands self,GraphicsPipeline pipeline) { return IrisBridge.bind(self,pipeline); }
    @Patch(in=DRAW,method="setPipeline")
    static void plain(GlWorldCommands self,BackendRenderPipeline pipeline) { IrisBridge.awake(); }
    @Patch(in=DRAW,method="pushConstants")
    static boolean constants(GlWorldCommands self,ByteBuffer some) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="draw")
    static boolean draw(GlWorldCommands self,int a,int b,int c,int d) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="drawIndexed")
    static boolean draw(GlWorldCommands self,int a,int b,int c,int d,int e) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="drawIndirect")
    static boolean drawIndirect(GlWorldCommands self,GpuBufferSlice from,int n) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="drawIndexedIndirect")
    static boolean drawIndexedIndirect(GlWorldCommands self,GpuBufferSlice from,int n) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="multiDraw(Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;I)V")
    static boolean many(GlWorldCommands self,IntBuffer a,IntBuffer b,int n) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="multiDraw(Ljava/nio/IntBuffer;III)V")
    static boolean many(GlWorldCommands self,IntBuffer a,int b,int c,int n) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="multiDrawIndexed(Lorg/lwjgl/PointerBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;I)V")
    static boolean manyIndexed(GlWorldCommands self,PointerBuffer a,IntBuffer b,IntBuffer c,int n) { return IrisBridge.idle(self); }
    @Patch(in=DRAW,method="multiDrawIndexed(Ljava/nio/IntBuffer;III)V")
    static boolean manyIndexed(GlWorldCommands self,IntBuffer a,int b,int c,int n) { return IrisBridge.idle(self); }
}
