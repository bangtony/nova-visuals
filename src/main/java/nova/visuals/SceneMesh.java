package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import org.lwjgl.system.MemoryUtil;

/** The blocks of a scene: a worker builds them, then they go to the graphics card in parts, so that no frame becomes long. */
final class SceneMesh {
    /** What the worker gives: the vertices, how many numbers of them are used, how many quads are solid, how many of those throw shadows, and the solid ones in parts. */
    record Built(int[] data,int at,int solid,int near,SceneParts parts) {
        /** The solid quads can also be cut at one more place. For the rest see SceneParts. */
        static Built of(int[] data,int at,int solid,int near,int cut,int moving,int swaying,float reach) {
            int more=Math.clamp(cut,near,solid);
            return new Built(data,at,solid,near,new SceneParts(data,new int[]{0,near,more,solid},moving,swaying,reach));
        }
    }
    /** Four megabytes for each frame. */
    private static final int PART=1<<20;
    /** Every vertex has so many numbers. */
    static final int VERTEX=8;

    private final String name;
    private final Future<Built> job;
    private Built built;
    private GpuBuffer buffer;
    private int sent;
    private boolean closed;
    int solid,quads,near;
    SceneParts parts;

    SceneMesh(String name,Callable<Built> work) {
        this.name=name;
        job=Workers.POOL.submit(work);
    }
    /** Main thread, outside of a pass. True as soon as everything is there. */
    boolean next() {
        if (closed) return false;
        if (buffer!=null && built==null) return true;
        if (built==null) {
            if (!job.isDone()) return false;
            try { built=job.get(); }
            catch (Exception failed) {
                System.err.println("[Nova Visuals] Cannot build the scene "+name+": "+failed);
                closed=true;
                return false;
            }
            buffer=RenderSystem.getDevice().createBuffer(()->name,GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,4L*built.at);
            solid=built.solid;
            near=built.near;
            parts=built.parts;
            quads=built.at/(4*VERTEX);
        }
        int count=Math.min(PART,built.at-sent);
        var bytes=MemoryUtil.memAlloc(4*count);
        try {
            bytes.asIntBuffer().put(built.data,sent,count);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(4L*sent,4L*count),bytes);
        } finally { MemoryUtil.memFree(bytes); }
        sent+=count;
        if (sent<built.at) return false;
        built=null;
        return true;
    }
    GpuBuffer buffer() { return buffer; }
    void close() {
        closed=true;
        job.cancel(false);
        if (buffer!=null) buffer.close();
        buffer=null;
        if (parts!=null) parts.close();
        parts=null;
        built=null;
    }
}
