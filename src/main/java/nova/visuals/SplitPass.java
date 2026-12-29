package nova.visuals;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Collection;
import java.util.function.Supplier;
import org.lwjgl.PointerBuffer;

/**
 * The pass in which the game draws the whole world. It can stop for a moment after the ground, so that somebody can read
 * the depth of the ground alone, and goes on afterwards. The game notices nothing of it.
 */
final class SplitPass implements RenderPass {
    private final Supplier<RenderPass> next;
    private RenderPass own;

    /** The second one begins with what the first one has drawn. */
    SplitPass(RenderPass first,Supplier<RenderPass> next) {
        own=first;
        this.next=next;
    }
    /** The frontend pass changes after the ground overlay. Never cache it across between(). */
    RenderPass current() { return own; }

    /** Nothing may be set in the pass that the game still needs afterwards. */
    void between(Runnable work) {
        own.close();
        try { work.run(); }
        finally { own=next.get(); }
    }

    @Override public void pushDebugGroup(Supplier<String> name) { own.pushDebugGroup(name); }
    @Override public void popDebugGroup() { own.popDebugGroup(); }
    @Override public void writeTimestamp(GpuQueryPool pool,int index) { own.writeTimestamp(pool,index); }
    @Override public void setPipeline(CompiledRenderPipeline pipeline) { own.setPipeline(pipeline); }
    @Override public void setUniform(String name,GpuTextureView view,GpuSampler sampler) { own.setUniform(name,view,sampler); }
    @Override public void setUniform(String name,GpuBuffer buffer) { own.setUniform(name,buffer); }
    @Override public void setUniform(String name,GpuBufferSlice buffer) { own.setUniform(name,buffer); }
    @Override public void pushConstants(ByteBuffer bytes) { own.pushConstants(bytes); }
    @Override public void enableScissor(int x,int y,int width,int height) { own.enableScissor(x,y,width,height); }
    @Override public void disableScissor() { own.disableScissor(); }
    @Override public void setVertexBuffer(int slot,GpuBufferSlice buffer) { own.setVertexBuffer(slot,buffer); }
    @Override public void setIndexBuffer(GpuBuffer buffer,IndexType type) { own.setIndexBuffer(buffer,type); }
    @Override public void drawIndexed(int a,int b,int c,int d,int e) { own.drawIndexed(a,b,c,d,e); }
    @Override public void multiDrawIndexed(IntBuffer draws,int a,int b,int c) { own.multiDrawIndexed(draws,a,b,c); }
    @Override public void multiDrawIndexed(PointerBuffer offsets,IntBuffer counts,IntBuffer vertices,int draws) { own.multiDrawIndexed(offsets,counts,vertices,draws); }
    @Override public void drawIndexedIndirect(GpuBufferSlice buffer,int draws) { own.drawIndexedIndirect(buffer,draws); }
    @Override public <T> void drawMultipleIndexed(Collection<Draw<T>> draws,GpuBuffer indices,IndexType type,Collection<String> uniforms,T value) {
        own.drawMultipleIndexed(draws,indices,type,uniforms,value);
    }
    @Override public void draw(int a,int b,int c,int d) { own.draw(a,b,c,d); }
    @Override public void multiDraw(IntBuffer draws,int a,int b,int c) { own.multiDraw(draws,a,b,c); }
    @Override public void multiDraw(IntBuffer first,IntBuffer counts,int draws) { own.multiDraw(first,counts,draws); }
    @Override public void drawIndirect(GpuBufferSlice buffer,int draws) { own.drawIndirect(buffer,draws); }
    @Override public void close() { own.close(); }
}
