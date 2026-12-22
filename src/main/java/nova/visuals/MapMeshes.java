package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.TreeMap;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

/** All map tiles share one vertex buffer, so the whole map is a single draw. */
final class MapMeshes implements AutoCloseable {
    private static final int USAGE=GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_COPY_SRC;
    private static final int INITIAL=4<<20;
    private final int stride;
    private final TreeMap<Integer,Integer> free=new TreeMap<>();
    private GpuBuffer buffer;
    private int capacity;
    // Index offsets stay zero. Every tile uses the start of the shared quad indices.
    private final PointerBuffer starts;
    private final IntBuffer counts,bases;
    private int draws;

    MapMeshes(int stride,int tiles) {
        this.stride=stride;
        starts=MemoryUtil.memCallocPointer(tiles);
        counts=MemoryUtil.memAllocInt(tiles);
        bases=MemoryUtil.memAllocInt(tiles);
    }

    int add(ByteBuffer vertices) {
        int size=vertices.remaining();
        int offset=take(size);
        if(offset<0) {
            grow(size);
            offset=take(size);
        }
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(offset,size),vertices);
        return offset;
    }

    private int take(int size) {
        for(var gap:free.entrySet()) {
            int offset=gap.getKey(),length=gap.getValue();
            if(length<size) continue;
            free.remove(offset);
            if(length>size) free.put(offset+size,length-size);
            return offset;
        }
        return -1;
    }

    private void grow(int size) {
        int next=Math.max(INITIAL,capacity*2);
        while(next-capacity<size) next*=2;
        var device=RenderSystem.getDevice();
        var larger=device.createBuffer(()->"Nova minimap terrain",USAGE,next);
        if(buffer!=null) {
            device.createCommandEncoder().copyToBuffer(buffer.slice(0,capacity),larger.slice(0,capacity));
            buffer.close();
        }
        buffer=larger;
        int old=capacity;
        capacity=next;
        remove(old,next-old);
    }

    void remove(int offset,int size) {
        Map.Entry<Integer,Integer> before=free.lowerEntry(offset),after=free.higherEntry(offset);
        if(after!=null && offset+size==after.getKey()) {
            size+=after.getValue();
            free.remove(after.getKey());
        }
        if(before!=null && before.getKey()+before.getValue()==offset) free.put(before.getKey(),before.getValue()+size);
        else free.put(offset,size);
    }

    void queue(int offset,int indices) {
        counts.put(draws,indices);
        bases.put(draws++,offset/stride);
    }

    void draw(RenderPass pass) {
        int n=draws;
        draws=0;
        if(n==0) return;
        pass.setVertexBuffer(0,buffer.slice());
        if(RenderSystem.getDevice().getDeviceInfo().features().multiDrawDirectSeparate())
            pass.multiDrawIndexed(starts,counts,bases,n);
        else for(int i=0;i<n;i++) pass.drawIndexed(counts.get(i),1,0,bases.get(i),0);
    }

    @Override public void close() {
        if(buffer!=null) buffer.close();
        buffer=null;
        free.clear();
        capacity=draws=0;
        MemoryUtil.memFree(starts);
        MemoryUtil.memFree(counts);
        MemoryUtil.memFree(bases);
    }
}
