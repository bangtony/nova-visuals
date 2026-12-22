package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import org.lwjgl.system.MemoryUtil;

/** The changed rectangle of an image painted in the background. No bytes when nothing changed. */
record PixelPatch(ByteBuffer rgba,int x,int y,int w,int h) {
    private static final PixelPatch NONE=new PixelPatch(null,0,0,0,0);

    static int[] argb(BufferedImage image) {
        return ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    }

    /** RGBA bytes of one rectangle, in native memory. */
    static ByteBuffer pack(int[] argb,int stride,int x,int y,int w,int h) {
        var bytes=MemoryUtil.memAlloc(w*h*4).order(ByteOrder.BIG_ENDIAN);
        var out=bytes.asIntBuffer();
        var row=new int[w];
        for (int j=0;j<h;j++) {
            int from=(y+j)*stride+x;
            for (int i=0;i<w;i++) row[i]=Integer.rotateLeft(argb[from+i],8);
            out.put(row);
        }
        return bytes;
    }

    /** Render thread. Copies the rectangle to the texture and frees it. */
    void upload(GpuTexture texture) {
        if (rgba==null) return;
        try { RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture,rgba,0,0,x,y,w,h); }
        finally { MemoryUtil.memFree(rgba); }
    }

    /** Remembers what the texture holds. Used by the painting thread only. */
    static final class Tracker {
        private int[] uploaded;

        PixelPatch changes(BufferedImage image) {
            int[] now=argb(image);
            int width=image.getWidth(),height=image.getHeight();
            if (uploaded==null) {
                uploaded=now.clone();
                return new PixelPatch(pack(now,width,0,0,width,height),0,0,width,height);
            }
            int first=Arrays.mismatch(now,uploaded);
            if (first<0) return NONE;
            int top=first/width,bottom=top+1,left=width,right=0;
            for (int y=top;y<height;y++) {
                int row=y*width;
                int change=Arrays.mismatch(now,row,row+width,uploaded,row,row+width);
                if (change<0) continue;
                bottom=y+1;
                left=Math.min(left,change);
                int end=width;
                while (end>right && now[row+end-1]==uploaded[row+end-1]) end--;
                right=Math.max(right,end);
                System.arraycopy(now,row+change,uploaded,row+change,width-change);
            }
            return new PixelPatch(pack(now,width,left,top,right-left,bottom-top),left,top,right-left,bottom-top);
        }
    }

    /** Frees a painting that finished after its owner had closed. */
    static void discard(Callable<ByteBuffer> pixels) {
        try { MemoryUtil.memFree(pixels.call()); }
        catch (Exception ignored) {}
    }

    static <T> T result(Future<T> job) {
        boolean interrupted=false;
        try {
            while (true) {
                try { return job.get(); }
                catch (InterruptedException e) { interrupted=true; }
                catch (ExecutionException e) { throw new IllegalStateException("Cannot paint the Nova interface",e.getCause()); }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
