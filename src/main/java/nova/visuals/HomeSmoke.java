package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import org.lwjgl.system.MemoryUtil;

/** The smoke around the black hole on Home, unrolled. It is read in the background and copied to the graphics card in parts. */
final class HomeSmoke {
    private static final String FILE="/assets/nova_visuals/home/smoke.png";
    private static final int PART=1_500_000,LEVELS=7;
    private static final long KEEP=60_000_000_000L;

    private static CompletableFuture<NativeImage[]> loading;
    private static NativeImage[] images;
    private static GpuTexture texture;
    private static GpuTextureView view;
    private static GpuSampler sampler;
    private static int level,row;
    private static long lastUse,ready;

    private HomeSmoke() {}

    /** The picture and its smaller copies, without which the far side of the disc would flicker. */
    private static NativeImage[] read() {
        var all=new NativeImage[LEVELS];
        try (var in=HomeSmoke.class.getResourceAsStream(FILE)) {
            if (in==null) throw new FileNotFoundException(FILE);
            all[0]=NativeImage.read(in);
            for (int i=1;i<LEVELS;i++) all[i]=half(all[i-1]);
            return all;
        } catch (IOException e) {
            close(all);
            throw new UncheckedIOException(e);
        }
    }
    private static NativeImage half(NativeImage large) {
        int w=large.getWidth()/2,h=large.getHeight()/2,line=w*8;
        var small=new NativeImage(w,h,false);
        var from=large.getPixelBytes();
        var to=small.getPixelBytes();
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) for (int c=0;c<4;c++) {
            int i=2*y*line+8*x+c;
            to.put((y*w+x)*4+c,(byte)((from.get(i)&255)+(from.get(i+4)&255)+(from.get(i+line)&255)+(from.get(i+line+4)&255)+2>>2));
        }
        return small;
    }
    private static void close(NativeImage[] all) { for (var one:all) if (one!=null) one.close(); }
    /** When the menu opens, so that Home never waits for it. */
    static void warmUp() {
        lastUse=System.nanoTime();
        if (loading==null && images==null && view==null) loading=CompletableFuture.supplyAsync(HomeSmoke::read,Workers.POOL);
    }
    /** The picture, or nothing while it is not complete. */
    static GpuTextureView view() {
        warmUp();
        return ready==0?null:view;
    }
    static GpuSampler sampler() { return sampler; }
    /** How long it has been there, in milliseconds. The black hole grows out of this moment. */
    static double age(long now) { return ready==0?0:Math.max(0,(now-ready)*1e-6); }

    /** Once per frame, before the GUI is drawn. */
    static void advance() {
        if (loading==null && images==null && view==null) return;
        if (System.nanoTime()-lastUse>KEEP) {
            release();
            return;
        }
        if (loading!=null && loading.isDone()) {
            if (loading.isCompletedExceptionally()) return;
            images=loading.join();
            loading=null;
            level=row=0;
            var device=RenderSystem.getDevice();
            texture=device.createTexture("Nova smoke",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM,images[0].getWidth(),images[0].getHeight(),1,LEVELS);
            view=device.createTextureView(texture);
            // The disc is seen almost from its edge.
            sampler=device.createSampler(AddressMode.REPEAT,AddressMode.CLAMP_TO_EDGE,FilterMode.LINEAR,FilterMode.LINEAR,
                    Math.min(8,device.getDeviceInfo().limits().maxAnisotropy()),OptionalDouble.empty());
        }
        if (images==null) return;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        for (int left=PART;left>0 && level<LEVELS;) {
            var image=images[level];
            int line=image.getWidth()*4,rows=Math.min(image.getHeight()-row,Math.max(1,left/line));
            encoder.writeToTexture(texture,MemoryUtil.memSlice(image.getPixelBytes(),row*line,rows*line),level,0,0,row,image.getWidth(),rows);
            left-=rows*line;
            row+=rows;
            if (row==image.getHeight()) {
                level++;
                row=0;
            }
        }
        if (level<LEVELS) return;
        close(images);
        images=null;
        ready=System.nanoTime();
    }
    static void release() {
        if (loading!=null) loading.thenAcceptAsync(HomeSmoke::close,Workers.POOL);
        loading=null;
        if (images!=null) close(images);
        images=null;
        ready=0;
        if (view==null) return;
        view.close();
        texture.close();
        sampler.close();
        sampler=null;
        view=null;
        texture=null;
    }
}
