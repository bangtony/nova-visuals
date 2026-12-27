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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.Future;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

/** The gun of the kill effect, made by tools/PackDeagle.java. It is read in the background and copied in small pieces. */
final class Deagle {
    private static final int WIDE=2048,TALL=1536,LEVELS=8,STEP=1<<22,CALM=1<<19;

    /** All that is read from the files. The pictures are color with metal, and the normal with roughness. */
    private static final class Files {
        ByteBuffer mesh;
        final NativeImage[][] maps=new NativeImage[2][LEVELS];
        void close() {
            for (var chain:maps) for (int i=0;i<LEVELS;i++) if (chain[i]!=null) {
                chain[i].close();
                chain[i]=null;
            }
        }
    }
    private static Future<Files> reading;
    private static Files files;
    private static GpuBuffer vertices,indices;
    private static int count,map,level,row;
    private static final GpuTexture[] textures=new GpuTexture[2];
    private static final GpuTextureView[] views=new GpuTextureView[2];
    private static boolean ready;

    private Deagle() {}

    static boolean ready() { return ready; }

    /** Main thread, outside of a render pass. Every call copies the next piece until the gun is there, a larger one when somebody waits for it. */
    static void prepare(boolean waited) {
        if (ready) return;
        if (files==null) {
            if (reading==null) reading=Workers.POOL.submit(Deagle::read);
            else if (reading.isDone()) files=PixelPatch.result(reading);
            return;
        }
        if (files.mesh==null) return;
        var device=RenderSystem.getDevice();
        var encoder=device.createCommandEncoder();
        if (vertices==null) {
            var mesh=files.mesh;
            int size=36*mesh.getInt(0);
            count=mesh.getInt(4);
            vertices=device.createBuffer(()->"Nova deagle",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,size);
            indices=device.createBuffer(()->"Nova deagle triangles",GpuBuffer.USAGE_INDEX|GpuBuffer.USAGE_COPY_DST,4*count);
            encoder.writeToBuffer(vertices.slice(),mesh.slice(8,size));
            encoder.writeToBuffer(indices.slice(),mesh.slice(8+size,4*count));
            return;
        }
        if (textures[map]==null) {
            textures[map]=device.createTexture("Nova deagle",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,GpuFormat.RGBA8_UNORM,WIDE,TALL,1,LEVELS);
            views[map]=device.createTextureView(textures[map]);
            level=row=0;
        }
        for (int budget=waited?STEP:CALM;budget>0 && level<LEVELS;) {
            int wide=WIDE>>level,tall=TALL>>level,line=4*wide,rows=Math.min(tall-row,Math.max(1,budget/line));
            encoder.writeToTexture(textures[map],MemoryUtil.memSlice(files.maps[map][level].getPixelBytes(),row*line,rows*line),level,0,0,row,wide,rows);
            budget-=rows*line;
            row+=rows;
            if (row==tall) { level++; row=0; }
        }
        if (level<LEVELS || ++map<2) return;
        ready=true;
        var done=files;
        files=null;
        reading=null;
        Workers.POOL.execute(done::close);
    }
    static void draw(RenderPass pass) {
        var sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR,true);
        pass.setUniform("Color",views[0],sampler);
        pass.setUniform("Detail",views[1],sampler);
        pass.setVertexBuffer(0,vertices.slice());
        pass.setIndexBuffer(indices,IndexType.INT);
        pass.drawIndexed(count,1,0,0,0);
    }
    static void close() {
        // Whoever still reads it finishes first.
        var left=files;
        var job=reading;
        if (left!=null) Workers.POOL.execute(left::close);
        else if (job!=null) Workers.POOL.execute(()->PixelPatch.result(job).close());
        files=null;
        reading=null;
        if (vertices!=null) vertices.close();
        if (indices!=null) indices.close();
        for (int i=0;i<2;i++) {
            if (views[i]!=null) views[i].close();
            if (textures[i]!=null) textures[i].close();
            views[i]=null;
            textures[i]=null;
        }
        vertices=indices=null;
        map=level=row=0;
        ready=false;
    }

    // ---- Reading ----
    private static ByteBuffer file(String name) throws IOException {
        try (var in=Deagle.class.getResourceAsStream("/assets/nova_visuals/deagle/"+name)) {
            if (in==null) throw new IOException("Missing "+name);
            var bytes=in.readAllBytes();
            return ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.LITTLE_ENDIAN).put(bytes).flip();
        }
    }
    private static ByteBuffer picture(String name,int channels,int wide,int tall) throws IOException {
        int[] w={0},h={0},c={0};
        var pixels=STBImage.stbi_load_from_memory(file(name),w,h,c,channels);
        if (pixels==null) throw new IOException(name+": "+STBImage.stbi_failure_reason());
        if (w[0]==wide && h[0]==tall) return pixels;
        STBImage.stbi_image_free(pixels);
        throw new IOException("The size of "+name);
    }
    private static Files read() {
        var out=new Files();
        ByteBuffer color=null,detail=null;
        try {
            color=picture("color.jpg",3,WIDE,TALL);
            // Four grey pictures in one: the normal to the right and up, below them roughness and metal.
            detail=picture("detail.jpg",1,2*WIDE,2*TALL);
            for (var chain:out.maps) for (int i=0;i<LEVELS;i++) chain[i]=new NativeImage(WIDE>>i,TALL>>i,false);
            var a=out.maps[0][0].getPixelBytes();
            var b=out.maps[1][0].getPixelBytes();
            for (int y=0;y<TALL;y++) for (int x=0;x<WIDE;x++) {
                int i=y*WIDE+x,upper=2*y*WIDE+x,lower=2*(y+TALL)*WIDE+x;
                for (int k=0;k<3;k++) a.put(4*i+k,color.get(3*i+k));
                a.put(4*i+3,detail.get(lower+WIDE));
                b.put(4*i,detail.get(upper)).put(4*i+1,detail.get(upper+WIDE)).put(4*i+2,detail.get(lower)).put(4*i+3,(byte)-1);
            }
            for (var chain:out.maps) for (int n=1;n<LEVELS;n++) {
                var from=chain[n-1].getPixelBytes();
                var to=chain[n].getPixelBytes();
                int wide=WIDE>>n,tall=TALL>>n;
                for (int y=0;y<tall;y++) for (int x=0;x<wide;x++) for (int k=0;k<4;k++) {
                    int at=4*(4*y*wide+2*x)+k,next=at+8*wide;
                    to.put(4*(y*wide+x)+k,(byte)((from.get(at)&255)+(from.get(at+4)&255)+(from.get(next)&255)+(from.get(next+4)&255)+2>>2));
                }
            }
            out.mesh=file("deagle.mesh");
        } catch (IOException | RuntimeException error) {
            // The scene goes on without the gun.
            System.err.println("[Nova Visuals] Cannot read the gun: "+error);
            out.close();
        } finally {
            if (color!=null) STBImage.stbi_image_free(color);
            if (detail!=null) STBImage.stbi_image_free(detail);
        }
        return out;
    }
}
