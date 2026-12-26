package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

/**
 * Pictures and animations that players put on their capes. A picture becomes a sheet of frames in one small file, whose name comes from
 * its content, and this name travels with the look of a player, see Outfit. Everybody else gets the file from the service of Friends once
 * and keeps it on the disk. All methods without another note belong to the main thread.
 */
final class CapeArt {
    /** The largest file. The service has the same limit. */
    static final int MOST=480*1024;
    static final int FILL=0, FIT=1, STRETCH=2;
    /** A frame of a still picture and one of an animation. Both have the shape of the cloth. */
    private static final int STILL_W=320,STILL_H=512,MOVING_W=160,MOVING_H=256,FRAMES=48,LEVELS=4;
    private static final int HEAD=12,STEP=1<<20,KEEP=80;
    private static final long SECOND=1_000_000_000L,IDLE=30*SECOND;

    private static Path folder() { return HudSettings.CONFIG.resolve("nova-visuals-capes"); }
    private static Path file(long id) { return folder().resolve(Long.toHexString(id)+".cape"); }
    private static Path original() { return folder().resolve("picture"); }

    /** 62 bits, never zero. */
    static long id(byte[] bytes) {
        try {
            long all=ByteBuffer.wrap(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)).getLong()>>>2;
            return all==0?1:all;
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    static long id(String hex) {
        try { return hex==null?0:Long.parseLong(hex,16); }
        catch (NumberFormatException e) { return 0; }
    }

    // ---- What is on the graphics card ----
    /** The frames with their smaller copies, off the graphics card. */
    private record Sheet(int frames,int delay,int cols,int rows,NativeImage[] levels) {
        void close() { for (var level:levels) level.close(); }
    }
    static final class Art {
        final long id;
        private CompletableFuture<Sheet> loading;
        private GpuTexture texture;
        private int level,row,failures;
        private long used,again;
        GpuTextureView view;
        int cols,rows,frames;
        private int delay;
        private Art(long id) { this.id=id; }
        /** All capes with the same picture show the same frame. */
        int frame() { return frames<2?0:(int)(System.nanoTime()/1_000_000/delay%frames); }
        private void close() {
            if (loading!=null) loading.thenAcceptAsync(Sheet::close,Workers.POOL);
            loading=null;
            if (view!=null) view.close();
            if (texture!=null) texture.close();
            view=null;
            texture=null;
        }
    }
    private static final ArrayList<Art> arts=new ArrayList<>();

    /** The picture for the next draw, or null while it is on its way. Outside of a pass. */
    static Art of(long id) {
        if (id==0) return null;
        Art art=null;
        for (int i=0;i<arts.size();i++) if (arts.get(i).id==id) art=arts.get(i);
        long now=System.nanoTime();
        if (art==null) arts.add(art=new Art(id));
        art.used=now;
        if (art.view!=null) return art;
        if (art.loading==null && now-art.again>=0) {
            var folder=folder();
            var source=Friends.capeSource(id);
            art.loading=CompletableFuture.supplyAsync(()->stored(folder,id),Workers.POOL)
                    .thenCompose(bytes->bytes!=null?CompletableFuture.completedFuture(bytes):source.get().thenApplyAsync(got->keep(folder,id,got),Workers.FILES))
                    .thenApplyAsync(CapeArt::unpack,Workers.POOL);
        }
        return null;
    }
    private static byte[] stored(Path folder,long id) {
        try {
            var file=folder.resolve(Long.toHexString(id)+".cape");
            if (!Files.isRegularFile(file) || Files.size(file)>MOST) return null;
            byte[] bytes=Files.readAllBytes(file);
            return id(bytes)==id?bytes:null;
        } catch (IOException e) { return null; }
    }
    private static byte[] keep(Path folder,long id,byte[] bytes) {
        if (bytes==null || bytes.length>MOST || id(bytes)!=id) throw new CompletionException(new IOException("Not this picture"));
        write(folder,Long.toHexString(id)+".cape",bytes);
        try (var all=Files.list(folder)) {
            var old=all.filter(f->f.toString().endsWith(".cape")).sorted(Comparator.comparingLong(CapeArt::age)).toList();
            for (int i=0;i<old.size()-KEEP;i++) Files.deleteIfExists(old.get(i));
        } catch (IOException ignored) { /* Then there are a few more. */ }
        return bytes;
    }
    private static long age(Path file) {
        try { return Files.getLastModifiedTime(file).toMillis(); }
        catch (IOException e) { return 0; }
    }
    private static void write(Path folder,String name,byte[] bytes) {
        try {
            Files.createDirectories(folder);
            var part=folder.resolve(name+".part");
            Files.write(part,bytes);
            Files.move(part,folder.resolve(name),StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { throw new CompletionException(e); }
    }

    /** Once per frame, before anything is drawn. A large sheet arrives in parts. */
    static void frame() {
        if (making!=null || picked!=null) settle();
        if (arts.isEmpty()) return;
        long now=System.nanoTime();
        int budget=STEP;
        for (int i=0;i<arts.size();i++) {
            var art=arts.get(i);
            if (now-art.used>IDLE) {
                art.close();
                arts.remove(i);
                return;
            }
            if (budget<=0 || art.loading==null || !art.loading.isDone()) continue;
            try { budget=upload(art,art.loading.join(),budget); }
            catch (RuntimeException e) {
                art.close();
                // Somebody's picture may still be on its way to the service.
                art.again=now+Math.min(300,8L<<Math.min(art.failures++,6))*SECOND;
            }
        }
    }
    private static int upload(Art art,Sheet sheet,int budget) {
        var device=RenderSystem.getDevice();
        var first=sheet.levels[0];
        if (art.texture==null) {
            art.texture=device.createTexture("Nova cape picture",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,GpuFormat.RGBA8_UNORM,
                    first.getWidth(),first.getHeight(),1,LEVELS);
            art.level=art.row=0;
        }
        var encoder=device.createCommandEncoder();
        while (budget>0 && art.level<LEVELS) {
            var image=sheet.levels[art.level];
            int line=image.getWidth()*4,rows=Math.min(image.getHeight()-art.row,Math.max(1,budget/line));
            encoder.writeToTexture(art.texture,MemoryUtil.memSlice(image.getPixelBytes(),art.row*line,rows*line),art.level,0,0,art.row,image.getWidth(),rows);
            budget-=rows*line;
            art.row+=rows;
            if (art.row==image.getHeight()) {
                art.level++;
                art.row=0;
            }
        }
        if (art.level<LEVELS) return budget;
        art.cols=sheet.cols;
        art.rows=sheet.rows;
        art.frames=sheet.frames;
        art.delay=sheet.delay;
        art.view=device.createTextureView(art.texture);
        art.loading=null;
        Workers.POOL.execute(sheet::close);
        return budget;
    }
    static void close() {
        for (var art:arts) art.close();
        arts.clear();
    }

    // ---- The file ----
    /** The mark, the number of frames, how long each one lasts in milliseconds, the columns, and the size of a frame. Then a PNG or a JPEG. */
    private static byte[] pack(int frames,int delay,int cols,int w,int h,byte[] image) {
        return ByteBuffer.allocate(HEAD+image.length).put((byte)'N').put((byte)'V').put((byte)'C').put((byte)'1').put((byte)frames).putShort((short)delay)
                .put((byte)cols).putShort((short)w).putShort((short)h).put(image).array();
    }
    /** A worker. Somebody else may have written this, so every number is checked before the picture is unpacked. */
    private static Sheet unpack(byte[] bytes) {
        try {
            var in=ByteBuffer.wrap(bytes);
            if (bytes.length<=HEAD || in.getInt()!=0x4e564331) throw new IOException("Not a cape");
            int frames=in.get()&255,delay=in.getShort()&0xffff,cols=in.get()&255,w=in.getShort()&0xffff,h=in.getShort()&0xffff;
            boolean moving=frames>1;
            if (frames<1 || frames>FRAMES || cols<1 || cols>frames || delay<20 || w!=(moving?MOVING_W:STILL_W) || h!=(moving?MOVING_H:STILL_H)) throw new IOException("Not a cape");
            int rows=(frames+cols-1)/cols;
            if (w*cols>2048 || h*rows>2048) throw new IOException("Too large");
            var image=Lobby.decode(Arrays.copyOfRange(bytes,HEAD,bytes.length),2048);
            if (image==null || image.getWidth()!=w*cols || image.getHeight()!=h*rows) throw new IOException("Not a cape");
            return new Sheet(frames,delay,cols,rows,levels(image));
        } catch (IOException e) { throw new CompletionException(e); }
    }
    /** Every level is half of the one before. The frames can be divided so often, so none of them takes colors of its neighbour. */
    private static NativeImage[] levels(BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight();
        int[] now=image.getRGB(0,0,w,h,null,0,w);
        var all=new NativeImage[LEVELS];
        for (int level=0;level<LEVELS;level++) {
            var out=all[level]=new NativeImage(NativeImage.Format.RGBA,w,h,false);
            for (int y=0,i=0;y<h;y++) for (int x=0;x<w;x++,i++) {
                int c=now[i];
                out.setPixelABGR(x,y,0xff000000|(c&255)<<16|c&0xff00|c>>16&255);
            }
            int half=w/2,rows=h/2;
            int[] next=new int[half*rows];
            for (int y=0;y<rows;y++) for (int x=0;x<half;x++) {
                int a=now[2*y*w+2*x],b=now[2*y*w+2*x+1],c=now[(2*y+1)*w+2*x],d=now[(2*y+1)*w+2*x+1];
                int even=(a&0xff00ff)+(b&0xff00ff)+(c&0xff00ff)+(d&0xff00ff)+0x20002,green=(a&0xff00)+(b&0xff00)+(c&0xff00)+(d&0xff00)+0x200;
                next[y*half+x]=even>>>2&0xff00ff|green>>>2&0xff00;
            }
            now=next;
            w=half;
            h=rows;
        }
        return all;
    }

    // ---- The own picture ----
    private record Made(long id,int[] tones) {}
    private record Wish(int fit,int turn) {}
    private static CompletableFuture<Made> making;
    private static Wish wish;
    private static volatile Path picked;
    /** The window of the system, while it is open. */
    private static volatile boolean asking;
    private static SDL_DialogFileCallback answer;
    private static SDL_DialogFileFilter.Buffer filters;
    private static ByteBuffer words,endings;
    /** Changes with everything that the window of the capes says about the picture. */
    static final AtomicInteger revision=new AtomicInteger();

    static boolean busy() { return making!=null; }

    /** Opens the file window of the system. Its answer comes later, and maybe on another thread. */
    static void ask() {
        if (asking) return;
        if (answer!=null) free();
        asking=true;
        words=MemoryUtil.memUTF8("Pictures");
        endings=MemoryUtil.memUTF8("png;jpg;jpeg;gif;bmp");
        filters=SDL_DialogFileFilter.malloc(1);
        filters.get(0).name(words).pattern(endings);
        answer=SDL_DialogFileCallback.create((user,list,filter)->{
            try {
                long first=list==0?0:MemoryUtil.memGetAddress(list);
                if (first!=0) picked=Path.of(MemoryUtil.memUTF8(first));
            } catch (RuntimeException ignored) { /* A name that Java cannot open. */
            } finally { asking=false; }
        });
        SDLDialog.SDL_ShowOpenFileDialog(answer,0,Minecraft.getInstance().getWindow().handle(),filters,(CharSequence)null,false);
    }
    private static void free() {
        answer.free();
        filters.free();
        MemoryUtil.memFree(words);
        MemoryUtil.memFree(endings);
        answer=null;
    }
    /** At the end of this version of the mod. A window that is still open keeps what it needs. */
    static void leave() {
        close();
        if (answer!=null && !asking) free();
    }

    /** The player wants this file on the cape. */
    static void choose(Path file) { picked=file; }
    /** The picture is there, but it should lie in another way. */
    static void again() {
        if (making==null) make(null);
        else revision.incrementAndGet();
    }
    private static void make(Path file) {
        var now=wish=new Wish(Capes.fit,Capes.turn);
        var folder=folder();
        making=CompletableFuture.supplyAsync(()->{
            try {
                byte[] bytes;
                if (file==null) bytes=Files.readAllBytes(folder.resolve("picture"));
                else {
                    if (!Files.isRegularFile(file)) throw new IOException("This is not a file");
                    if (Files.size(file)>40L<<20) throw new IOException("This file is too large");
                    bytes=Files.readAllBytes(file);
                }
                var made=make(folder,bytes,now);
                // Only a picture that works takes the place of the old one.
                if (file!=null) write(folder,"picture",bytes);
                return made;
            } catch (IOException e) { throw new CompletionException(e); }
        },Workers.POOL);
        revision.incrementAndGet();
    }
    private static void settle() {
        if (making!=null) {
            if (!making.isDone()) return;
            var done=making;
            making=null;
            revision.incrementAndGet();
            try {
                var made=done.join();
                Capes.wear(made.id,made.tones);
                HudSettings.save();
            } catch (CompletionException e) {
                boolean known=e.getCause() instanceof IOException && e.getCause().getMessage()!=null && !(e.getCause() instanceof java.nio.file.FileSystemException);
                NotificationsHud.friend(MenuIcon.CAPE,"Your cape",known?e.getCause().getMessage():"This picture cannot be opened");
            }
            if (picked==null) {
                if (!new Wish(Capes.fit,Capes.turn).equals(wish) && Capes.art!=0) make(null);
                return;
            }
        }
        var file=picked;
        picked=null;
        if (file!=null) make(file);
    }

    /** A worker. */
    private static Made make(Path folder,byte[] bytes,Wish wish) throws IOException {
        try (var in=ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("Use a PNG, JPG or GIF");
            var reader=readers.next();
            try {
                reader.setInput(in);
                if (reader.getFormatName().equalsIgnoreCase("gif")) {
                    int count=reader.getNumImages(true);
                    if (count>1) return moving(folder,reader,Math.min(count,2000),wish);
                }
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if (w<1 || h<1 || (long)w*h>200_000_000L) throw new IOException("This picture is too large");
                var how=reader.getDefaultReadParam();
                // More than twice the size of the cape is never seen.
                int skip=Math.max(1,Math.min(w,h)/1100);
                how.setSourceSubsampling(skip,skip,0,0);
                var picture=reader.read(0,how);
                return store(folder,new BufferedImage[]{cell(picture,STILL_W,STILL_H,wish,back(picture))},100);
            } catch (IndexOutOfBoundsException | IllegalArgumentException | NegativeArraySizeException e) { throw new IOException("This picture is damaged");
            } finally { reader.dispose(); }
        }
    }
    /** What one image of a GIF says about itself: its place, how it leaves the screen, and its time in milliseconds. */
    private record Shot(int x,int y,int dispose,int time) {}
    private static int number(IIOMetadataNode root,String node,String name,int fallback) {
        var found=root.getElementsByTagName(node);
        try { return found.getLength()==0?fallback:Integer.parseInt(((IIOMetadataNode)found.item(0)).getAttribute(name)); }
        catch (NumberFormatException e) { return fallback; }
    }
    private static Made moving(Path folder,ImageReader reader,int count,Wish wish) throws IOException {
        var shots=new Shot[count];
        long all=0;
        int shortest=Integer.MAX_VALUE;
        for (int i=0;i<count;i++) {
            var root=(IIOMetadataNode)reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
            int time=number(root,"GraphicControlExtension","delayTime",10)*10;
            // As in every browser: a picture without a time stays for a tenth of a second.
            if (time<20) time=100;
            var gone=root.getElementsByTagName("GraphicControlExtension");
            String how=gone.getLength()==0?"":((IIOMetadataNode)gone.item(0)).getAttribute("disposalMethod");
            shots[i]=new Shot(number(root,"ImageDescriptor","imageLeftPosition",0),number(root,"ImageDescriptor","imageTopPosition",0),
                    how.equals("restoreToBackgroundColor")?1:how.equals("restoreToPrevious")?2:0,time);
            all+=time;
            shortest=Math.min(shortest,time);
        }
        int w=reader.getWidth(0),h=reader.getHeight(0);
        var stream=(IIOMetadataNode)reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0");
        w=Math.max(w,number(stream,"LogicalScreenDescriptor","logicalScreenWidth",w));
        h=Math.max(h,number(stream,"LogicalScreenDescriptor","logicalScreenHeight",h));
        if (w>4096 || h>4096) throw new IOException("This picture is too large");
        int frames=(int)Math.clamp(Math.round(all/(double)Math.max(shortest,33)),2,FRAMES);
        int delay=(int)Math.clamp(Math.round(all/(double)frames),20,60000);
        var cells=new BufferedImage[frames];
        var canvas=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        Color back=null;
        long end=0;
        for (int i=0,next=0;i<count && next<frames;i++) {
            var shot=shots[i];
            var part=reader.read(i);
            var before=shot.dispose==2?copy(canvas):null;
            var g=canvas.createGraphics();
            g.drawImage(part,shot.x,shot.y,null);
            end+=shot.time;
            BufferedImage cell=null;
            // The frames of the cape are equally long. Each one shows what was there in its middle.
            for (;next<frames && ((next+.5)*all/frames<end || i==count-1);next++) {
                if (back==null) back=back(canvas);
                if (cell==null) cell=cell(canvas,MOVING_W,MOVING_H,wish,back);
                cells[next]=cell;
            }
            if (shot.dispose==1) {
                g.setComposite(java.awt.AlphaComposite.Clear);
                g.fillRect(shot.x,shot.y,part.getWidth(),part.getHeight());
            }
            g.dispose();
            if (before!=null) canvas=before;
        }
        return store(folder,cells,delay);
    }
    private static BufferedImage copy(BufferedImage image) {
        var out=new BufferedImage(image.getWidth(),image.getHeight(),BufferedImage.TYPE_INT_ARGB);
        var g=out.createGraphics();
        g.drawImage(image,0,0,null);
        g.dispose();
        return out;
    }
    /** The color behind the picture: the one of its edges, or a dark one where they can be looked through. */
    private static Color back(BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight(),clear=0,count=0;
        long r=0,g=0,b=0;
        for (int i=0;i<256;i++) {
            int side=i&3,at=i>>2;
            int rgb=image.getRGB(side<2?at*(w-1)/63:side==2?0:w-1,side>1?at*(h-1)/63:side==0?0:h-1);
            if (rgb>>>24<128) { clear++; continue; }
            r+=rgb>>16&255;
            g+=rgb>>8&255;
            b+=rgb&255;
            count++;
        }
        return clear>128 || count==0?new Color(0x17171d):new Color((int)(r/count),(int)(g/count),(int)(b/count));
    }
    /** The picture on a piece of cloth of this size. */
    private static BufferedImage cell(BufferedImage image,int w,int h,Wish wish,Color back) {
        // Half and half again, so that no pixel of a large picture is lost.
        boolean lying=(wish.turn&1)==1;
        double iw=lying?image.getHeight():image.getWidth(),ih=lying?image.getWidth():image.getHeight();
        double sx=w/iw,sy=h/ih;
        if (wish.fit==FILL) sx=sy=Math.max(sx,sy);
        else if (wish.fit==FIT) sx=sy=Math.min(sx,sy);
        double ax=lying?sy:sx,ay=lying?sx:sy;
        var small=image;
        while (ax<.5 && small.getWidth()>1 || ay<.5 && small.getHeight()>1) {
            int nw=ax<.5?Math.max(1,small.getWidth()/2):small.getWidth(),nh=ay<.5?Math.max(1,small.getHeight()/2):small.getHeight();
            var next=new BufferedImage(nw,nh,BufferedImage.TYPE_INT_ARGB);
            var g=next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(small,0,0,nw,nh,null);
            g.dispose();
            ax*=(double)small.getWidth()/nw;
            ay*=(double)small.getHeight()/nh;
            small=next;
        }
        var out=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var g=out.createGraphics();
        g.setColor(back);
        g.fillRect(0,0,w,h);
        // A tiny picture keeps its pixels.
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,Math.min(ax,ay)>=4?RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR:RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        var at=AffineTransform.getTranslateInstance(w*.5,h*.5);
        at.quadrantRotate(wish.turn);
        at.scale(ax,ay);
        at.translate(-small.getWidth()*.5,-small.getHeight()*.5);
        g.drawImage(small,at,null);
        g.dispose();
        if (wish.fit==FIT) {
            int high=(int)Math.ceil((h-ih*sy)/2),wide=(int)Math.ceil((w-iw*sx)/2);
            if (high>0) for (int side=0;side<2;side++) band(out,0,side==0?0:h-high,w,high,0,side==0?high+1:h-high-2);
            if (wide>0) for (int side=0;side<2;side++) band(out,side==0?0:w-wide,0,wide,h,side==0?wide+1:w-wide-2,0);
        }
        return out;
    }
    /** An empty band beside the picture goes on in the color of the edge that it touches: a row across it, or a column. */
    private static void band(BufferedImage out,int x,int y,int w,int h,int column,int row) {
        long r=0,g=0,b=0;
        int count=column==0?w:h;
        for (int i=0;i<count;i++) {
            int c=out.getRGB(column==0?i:Math.clamp(column,0,out.getWidth()-1),column==0?Math.clamp(row,0,out.getHeight()-1):i);
            r+=c>>16&255;
            g+=c>>8&255;
            b+=c&255;
        }
        var paint=out.createGraphics();
        paint.setColor(new Color((int)(r/count),(int)(g/count),(int)(b/count)));
        paint.fillRect(x,y,w,h);
        paint.dispose();
    }
    private static Made store(Path folder,BufferedImage[] cells,int delay) throws IOException {
        for (;;) {
            int frames=cells.length,w=cells[0].getWidth(),h=cells[0].getHeight(),cols=Math.min(frames,8),rows=(frames+cols-1)/cols;
            var sheet=new BufferedImage(w*cols,h*rows,BufferedImage.TYPE_INT_RGB);
            var g=sheet.createGraphics();
            for (int i=0;i<frames;i++) g.drawImage(cells[i],i%cols*w,i/cols*h,null);
            g.dispose();
            var out=new ByteArrayOutputStream();
            ImageIO.write(sheet,"png",out);
            byte[] image=out.size()<=MOST-HEAD?out.toByteArray():Lobby.jpeg(sheet,MOST-HEAD);
            if (image==null) {
                if (frames<4) throw new IOException("This picture is too large");
                // Every second frame, twice as long.
                var fewer=new BufferedImage[(frames+1)/2];
                for (int i=0;i<fewer.length;i++) fewer[i]=cells[i*2];
                delay=Math.min(60000,delay*frames/fewer.length);
                cells=fewer;
                continue;
            }
            byte[] bytes=pack(frames,delay,cols,w,h,image);
            long id=id(bytes);
            write(folder,Long.toHexString(id)+".cape",bytes);
            return new Made(id,tones(cells[0]));
        }
    }
    /** The lining, the light and the seam have the colors of the picture. */
    private static int[] tones(BufferedImage image) {
        long r=0,g=0,b=0,count=0;
        for (int y=4;y<image.getHeight();y+=8) for (int x=4;x<image.getWidth();x+=8,count++) {
            int c=image.getRGB(x,y);
            r+=c>>16&255;
            g+=c>>8&255;
            b+=c&255;
        }
        int middle=(int)(r/count)<<16|(int)(g/count)<<8|(int)(b/count);
        return new int[]{Wings.mix(middle,0x09090e,.68f),middle,Wings.mix(middle,0xffffff,.55f)};
    }
    /** A worker of Friends: the own file for the service. */
    static byte[] own(long id) throws IOException { return Files.readAllBytes(file(id)); }
}
