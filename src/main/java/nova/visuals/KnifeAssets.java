package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

/** Immutable geometry. Decode each pair of 4K material maps off the render thread,
 * then copy meshes and maps to the GPU in small pieces, a few megabytes per frame. */
final class KnifeAssets implements AutoCloseable {
    private static byte[] resource(String file) {
        try (var in=KnifeAssets.class.getResourceAsStream("/assets/nova_visuals/knives/"+file)) {
            if(in==null) throw new IOException("Missing "+file);
            return in.readAllBytes();
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }

    private static final int STEP=1<<22;
    private static ByteBuffer geometry(String file) {
        byte[] bytes=resource(file);
        return ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.LITTLE_ENDIAN).put(bytes).flip();
    }

    private static final class Mesh implements AutoCloseable {
        final int count;
        final GpuBuffer vertex,index;
        private ByteBuffer source;
        private int copied;
        private final int length;
        Mesh(ByteBuffer src) {
            var device=RenderSystem.getDevice();
            int stride=13*Float.BYTES;
            length=src.getInt()*stride;
            count=src.getInt();
            if (length+count*4!=src.remaining()) throw new IllegalArgumentException("Invalid knife mesh");
            source=src;
            vertex=device.createBuffer(()->"Knife vertices",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,length);
            try {
                index=device.createBuffer(()->"Knife triangles",GpuBuffer.USAGE_INDEX|GpuBuffer.USAGE_COPY_DST,count*4);
            } catch (Throwable failure) { vertex.close(); throw failure; }
        }
        /** Copies the next piece. True once the mesh is complete. */
        boolean load() {
            if (source==null) return true;
            boolean vertices=copied<length;
            int from=vertices?copied:copied-length;
            int size=Math.min(STEP,(vertices?length:count*4)-from);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer((vertices?vertex:index).slice(from,size),
                    source.slice(8+copied,size));
            copied+=size;
            if (copied==length+count*4) source=null;
            return source==null;
        }
        void draw(RenderPass pass) {
            pass.setVertexBuffer(0,vertex.slice());
            pass.setIndexBuffer(index,IndexType.INT);
            pass.drawIndexed(count,1,0,0,0);
        }
        public void close() { vertex.close(); index.close(); }
    }

    private static final class Texture implements AutoCloseable {
        final GpuTexture texture;
        final GpuTextureView view;
        Texture(int size,int levels) {
            var device=RenderSystem.getDevice();
            texture=device.createTexture("Knife material",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM,size,size,1,levels);
            view=device.createTextureView(texture);
        }
        public void close() { view.close(); texture.close(); }
    }

    private static final int SIZE=4096,LEVELS=13;
    private static NativeImage decode(int n) {
        byte[] file=resource("map"+n+(n%3==0?".jpg":".png"));
        var encoded=MemoryUtil.memAlloc(file.length);
        try {
            int[] width={0},height={0},channels={0};
            var decoded=STBImage.stbi_load_from_memory(encoded.put(file).flip(),width,height,channels,4);
            if (decoded==null) throw new IllegalStateException(STBImage.stbi_failure_reason());
            try {
                if (width[0]!=SIZE || height[0]!=SIZE) throw new IllegalArgumentException("Invalid map size");
                var image=new NativeImage(SIZE,SIZE,false);
                MemoryUtil.memCopy(MemoryUtil.memAddress(decoded),image.getPointer(),decoded.remaining());
                return image;
            } finally { STBImage.stbi_image_free(decoded); }
        } finally { MemoryUtil.memFree(encoded); }
    }

    /** RGB + metallic, tangent XY + roughness + occlusion. Reconstruct normal Z in the shader. */
    private static final class Maps implements AutoCloseable {
        final NativeImage[][] mip=new NativeImage[2][LEVELS];
        Maps(int material) {
            int first=material*3;
            try (var orm=decode(first+1)) {
                mip[0][0]=decode(first);
                mip[1][0]=decode(first+2);
                var a=mip[0][0].getPixelBytes();
                var b=mip[1][0].getPixelBytes();
                var map=orm.getPixelBytes();
                for (int i=0;i<SIZE*SIZE*4;i+=4) {
                    a.put(i+3,map.get(i+2));
                    b.put(i+2,map.get(i+1));
                    b.put(i+3,map.get(i));
                }
                for (var chain:mip) for(int i=1;i<LEVELS;i++) {
                    int w=SIZE>>i;
                    chain[i]=new NativeImage(w,w,false);
                    // Box filter data channels independently, including alpha.
                    var input=chain[i-1].getPixelBytes();
                    var out=chain[i].getPixelBytes();
                    for (int y=0;y<w;y++) for(int x=0;x<w;x++) {
                        int start=(y*4*w+2*x)*4, next=start+8*w;
                        for(int c=0;c<4;c++) {
                            int sum=(input.get(start+c)&255)+(input.get(start+c+4)&255)
                                    +(input.get(next+c)&255)+(input.get(next+c+4)&255);
                            out.put((y*w+x)*4+c,(byte)((sum+2)>>2));
                        }
                    }
                }
            } catch (Throwable failure) { close(); throw failure; }
        }
        public void close() {
            for(var chain:mip) for(var level:chain) if(level!=null) level.close();
        }
    }

    private final Mesh[] meshes=new Mesh[3];
    private final Texture[] maps=new Texture[4];
    private final Texture fallback=new Texture(1,1);
    private CompletableFuture<ByteBuffer[]> geometry=CompletableFuture.supplyAsync(()->new ByteBuffer[]{
        geometry("karambit.mesh"), geometry("tanto.mesh"), geometry("stiletto.mesh")});
    private CompletableFuture<Maps> loading;
    private int uploaded,level,row;
    private Texture filling;
    private boolean failed;
    // Freeing a 4K map takes a moment too. One object per frame.
    private static final ArrayDeque<AutoCloseable> retired=new ArrayDeque<>();
    private static final String[] NAMES={"BladeColor","BladeSurface","GripColor","GripSurface"};

    KnifeAssets() {
        try(var white=new NativeImage(1,1,false)) {
            white.setPixelABGR(0,0,-1);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(fallback.texture,white);
        }
    }

    void prepare(boolean needKarambit) {
        if (failed) return;
        try {
            if(geometry!=null) {
                if (!geometry.isDone()) return;
                var files=geometry.join();
                for (int i=0;i<files.length;i++) {
                    if (meshes[i]==null) meshes[i]=new Mesh(files[i]);
                    if (meshes[i].source!=null && (!meshes[i].load() || i<files.length-1)) return;
                }
                geometry=null;
            }
            if (loading==null && needKarambit && uploaded<maps.length) {
                int material=uploaded/2;
                loading=CompletableFuture.supplyAsync(()->new Maps(material));
            }
            if (loading==null || !loading.isDone()) return;
            var decoded=loading.join();
            var chain=decoded.mip[uploaded%2];
            if (filling==null) {
                filling=new Texture(SIZE,LEVELS);
                level=row=0;
            }
            var encoder=RenderSystem.getDevice().createCommandEncoder();
            for (int budget=STEP;budget>0 && level<LEVELS;) {
                int size=SIZE>>level,line=size*4;
                int rows=Math.min(size-row,Math.max(1,budget/line));
                encoder.writeToTexture(filling.texture,MemoryUtil.memSlice(chain[level].getPixelBytes(),row*line,rows*line),
                        level,0,0,row,size,rows);
                budget-=rows*line;
                row+=rows;
                if (row==size) { level++; row=0; }
            }
            if (level<LEVELS) return;
            maps[uploaded]=filling;
            filling=null;
            if (++uploaded%2==0) {
                Workers.POOL.execute(decoded::close);
                loading=null;
            }
        } catch (RuntimeException error) {
            failed=true;
            System.err.println("[Nova Visuals] Cannot prepare knife assets: "+error);
            error.printStackTrace();
        }
    }
    boolean ready() { return geometry==null; }
    int materials() { return uploaded/2; }
    void draw(RenderPass pass,int style) {
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR,true);
        for (int i=0;i<4;i++) pass.setUniform(NAMES[i],(i<uploaded?maps[i]:fallback).view,sampler);
        meshes[style].draw(pass);
    }
    /** Frees the GPU objects over the next frames. */
    @Override public void close() {
        if(loading!=null) loading.thenAcceptAsync(Maps::close,Workers.POOL);
        for(var mesh:meshes) if(mesh!=null) retired.add(mesh);
        for(var map:maps) if(map!=null) retired.add(map);
        if(filling!=null) retired.add(filling);
        retired.add(fallback);
    }

    static void trim(boolean all) {
        while(!retired.isEmpty()) {
            try { retired.poll().close(); }
            catch(Exception e) { throw new IllegalStateException(e); }
            if(!all) return;
        }
    }
}
