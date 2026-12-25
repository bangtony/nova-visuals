package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.gui.render.TextureSetup;
import org.lwjgl.system.MemoryUtil;

/**
 * The words and the pictures of the Friends page, each on a small place of its own in one texture. A piece is painted once in the
 * background and stays while somebody shows it. Words are white, the page gives them their color, so another theme needs no new ones.
 * Render thread only, except for the painting.
 */
final class FriendsAtlas {
    static final int REGULAR=0,MEDIUM=1,SEMIBOLD=2;
    private static final Font[] FACES={Menu.REGULAR,Menu.MEDIUM,Menu.SEMIBOLD};
    static final int UNITS=1536,PAD=3;
    private static final int EDGE=1;
    /** A piece that nobody has shown for so long makes room for another one. */
    private static final long IDLE=400_000_000L;
    private static final int BYTES=1<<21;

    /** What is painted. The text of a picture is a name, its size is the width in units. */
    private record Key(String text,int face,float size,int room) {}
    static final int FACE=10,GOOGLE=11,MICROSOFT=12,WORLD=13;

    /** A piece and its place. The page keeps it as long as its layout and touches it in every frame. */
    static final class Tile {
        private final Key key;
        private int x=-1,y,w,h;
        private Shelf shelf;
        private long used,since;
        private boolean ready,asked;
        /** In units of the menu: the size of the piece and the width of the words. */
        float width,height,wide;
        private Tile(Key key) { this.key=key; }
        /** Whether its pixels are on the graphics card. */
        boolean ready() { return ready; }
        /** It comes softly, from 0 to 1. */
        float shown(long now) { return Math.clamp((now-since)*1.1e-8f,0f,1f); }
        float left,top,right,bottom;
    }
    private record Painted(Tile tile,ByteBuffer pixels,int w,int h,float width,float height) {}
    private static final Painted END=new Painted(null,null,0,0,0,0);
    /** A row of pieces of about the same height. */
    private static final class Shelf {
        final int y,h;
        /** The free parts, from and to, from the left to the right. */
        final ArrayList<int[]> free=new ArrayList<>();
        Shelf(int y,int h,int width) {
            this.y=y;
            this.h=h;
            free.add(new int[]{0,width});
        }
        int take(int w) {
            for (int i=0;i<free.size();i++) {
                var part=free.get(i);
                if (part[1]-part[0]<w) continue;
                int at=part[0];
                part[0]+=w;
                if (part[0]==part[1]) free.remove(i);
                return at;
            }
            return -1;
        }
        void give(int from,int to) {
            int i=0;
            while (i<free.size() && free.get(i)[0]<from) i++;
            free.add(i,new int[]{from,to});
            if (i+1<free.size() && free.get(i+1)[0]==to) {
                free.get(i)[1]=free.get(i+1)[1];
                free.remove(i+1);
            }
            if (i>0 && free.get(i-1)[1]==from) {
                free.get(i-1)[1]=free.get(i)[1];
                free.remove(i);
            }
        }
        boolean empty(int width) { return free.size()==1 && free.getFirst()[0]==0 && free.getFirst()[1]==width; }
    }

    private final double density;
    private final int size;
    private final GpuTexture texture;
    private final GpuTextureView view;
    private final TextureSetup setup;
    private final HashMap<Key,Tile> tiles=new HashMap<>();
    private final ArrayList<Shelf> shelves=new ArrayList<>();
    private final ConcurrentLinkedQueue<Painted> finished=new ConcurrentLinkedQueue<>();
    private final ArrayList<Tile> wishes=new ArrayList<>();
    private volatile boolean closed;
    private int bottom,painting;
    private long now=System.nanoTime();

    /** So many pixels for one unit of the menu. */
    FriendsAtlas(double density) {
        this.density=density;
        size=Math.max(256,(int)Math.ceil(UNITS*density));
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova friends",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,size,size,1,1);
        view=device.createTextureView(texture);
        setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }
    TextureSetup setup() { return setup; }

    /** Words in one line. With a room they end in dots instead of getting wider, 0 leaves them as they are. */
    Tile text(String text,int face,float size,int room) { return tile(new Key(text,face,size,room)); }
    Tile picture(int kind,String name,float size) { return tile(new Key(name,kind,size,0)); }
    private Tile tile(Key key) {
        var tile=tiles.get(key);
        if (tile==null) {
            tiles.put(key,tile=new Tile(key));
            measure(tile);
        }
        ask(tile);
        return tile;
    }
    /** The page needs the size at once, for its layout. Only the pixels take longer. */
    private static void measure(Tile tile) {
        var key=tile.key;
        if (key.face>=FACE) {
            tile.width=tile.height=tile.wide=key.size;
            return;
        }
        tile.wide=width(shorten(key),key.face,key.size);
        tile.width=tile.wide+2*PAD;
        tile.height=Math.round(key.size*1.5f)+2;
    }

    private static final FontRenderContext CONTEXT=new FontRenderContext(null,true,true);
    /**
     * How wide every letter of a font is, for the size 1. The fonts have no pairs of letters that move together, so words are as
     * wide as the sum of their letters, and a long conversation can be laid out within one frame.
     */
    private static final class Letters {
        private static final int COUNT=0x2c00;
        final Font font;
        private final float[] wide=new float[COUNT];
        private final byte[] known=new byte[COUNT];
        Letters(Font font) { this.font=font.deriveFont(100f); }
        float of(char c) {
            if (c<COUNT && wide[c]>0) return wide[c];
            float w=(float)font.getStringBounds(String.valueOf(c),CONTEXT).getWidth()/100;
            if (c<COUNT) wide[c]=w;
            return w;
        }
        boolean has(char c) {
            if (c>=COUNT) return font.canDisplay(c);
            if (known[c]==0) known[c]=(byte)(font.canDisplay(c)?1:2);
            return known[c]==1;
        }
    }
    /** The three faces of the menu, and what stands in for them when they do not have a letter. */
    private static final Letters[] LETTERS={new Letters(FACES[0]),new Letters(FACES[1]),new Letters(FACES[2]),
            new Letters(new Font(Font.DIALOG,Font.PLAIN,100)),new Letters(new Font(Font.DIALOG,Font.BOLD,100))};
    private static Letters letters(String text,int face) {
        var own=LETTERS[face];
        for (int i=0;i<text.length();i++) if (!own.has(text.charAt(i))) return LETTERS[face==SEMIBOLD?4:3];
        return own;
    }
    /** Any background thread: so that the page does not have to load the fonts in the middle of a frame. */
    static void warmUp() {
        for (var letters:LETTERS) for (char c=' ';c<0x460;c++) if (letters.has(c)) letters.of(c);
    }
    /** Letters that join or stand above each other have no width of their own. */
    private static boolean plain(String text) {
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if (c>=0x300 && c<0x370 || c>=0x590 && c<0x1e00 || c>=Letters.COUNT) return false;
        }
        return true;
    }
    /** How wide the words are, in units of the menu. */
    static float width(String text,int face,float size) { return width(text,letters(text,face),size); }
    private static float width(String text,Letters letters,float size) {
        if (!plain(text)) return (float)letters.font.deriveFont(size).getStringBounds(text,CONTEXT).getWidth();
        float sum=0;
        for (int i=0;i<text.length();i++) sum+=letters.of(text.charAt(i));
        return sum*size;
    }
    private static String shorten(Key key) {
        String s=key.text;
        var letters=letters(s,key.face);
        if (key.room<=0 || width(s,letters,key.size)<=key.room) return s;
        int low=0,high=s.length();
        while (low<high) {
            int middle=(low+high+1)/2;
            if (width(s.substring(0,middle).stripTrailing()+"…",letters,key.size)<=key.room) low=middle;
            else high=middle-1;
        }
        if (low>0 && Character.isHighSurrogate(s.charAt(low-1))) low--;
        return s.substring(0,low).stripTrailing()+"…";
    }
    /** Breaks a message into lines of this width. */
    static ArrayList<String> lines(String text,int face,float size,float room) {
        var letters=letters(text,face);
        var lines=new ArrayList<String>();
        var line=new StringBuilder();
        float space=width(" ",letters,size),wide=0;
        for (String word:text.split(" ")) {
            float w=width(word,letters,size);
            if (!line.isEmpty() && wide+space+w>room) {
                lines.add(line.toString());
                line.setLength(0);
                wide=0;
            }
            if (!line.isEmpty()) {
                line.append(' ');
                wide+=space;
            }
            if (wide+w<=room) {
                line.append(word);
                wide+=w;
                continue;
            }
            // A word without an end.
            for (int i=0;i<word.length();) {
                int n=Character.charCount(word.codePointAt(i));
                float step=width(word.substring(i,i+n),letters,size);
                if (!line.isEmpty() && wide+step>room) {
                    lines.add(line.toString());
                    line.setLength(0);
                    wide=0;
                }
                line.append(word,i,i+n);
                wide+=step;
                i+=n;
            }
        }
        lines.add(line.toString());
        return lines;
    }

    private void ask(Tile tile) {
        tile.used=now;
        if (tile.ready || tile.asked || tile.w<0) return;
        // Its place was taken while nobody has shown it.
        tiles.putIfAbsent(tile.key,tile);
        tile.asked=true;
        wishes.add(tile);
    }
    /** Still shown. A piece that has lost its place comes back. */
    void touch(Tile tile) { ask(tile); }

    /** Nothing is on its way any more. */
    boolean settled() { return wishes.isEmpty() && painting==0; }

    /** Once per frame, before the page is drawn: starts the painting and copies what is finished. */
    void frame(long time) {
        now=time;
        // One job for everything that is new. It waits until the last one is done, so nothing piles up.
        if (!wishes.isEmpty() && painting<2) {
            var work=wishes.toArray(Tile[]::new);
            wishes.clear();
            painting++;
            Workers.ART.execute(()->{
                try {
                    for (var tile:work) if (!closed) finished.add(paint(tile));
                } finally { finished.add(END); }
            });
        }
        int allowance=BYTES;
        while (allowance>0) {
            var painted=finished.poll();
            if (painted==null) return;
            if (painted.tile==null) {
                painting--;
                continue;
            }
            try {
                var tile=painted.tile;
                tile.asked=false;
                if (tiles.get(tile.key)!=tile) continue;
                if (!place(tile,painted.w,painted.h)) {
                    // Too large for the picture. It stays empty instead of being painted in every frame.
                    if (painted.w>size || painted.h>size) tile.w=-1;
                    continue;
                }
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture,painted.pixels,0,0,tile.x,tile.y,painted.w,painted.h);
                allowance-=painted.w*painted.h*4;
                tile.left=(float)(tile.x+EDGE)/size;
                tile.top=(float)(tile.y+EDGE)/size;
                tile.right=(float)(tile.x+painted.w-EDGE)/size;
                tile.bottom=(float)(tile.y+painted.h-EDGE)/size;
                tile.width=painted.width;
                tile.height=painted.height;
                tile.ready=true;
                tile.since=now;
            } finally { MemoryUtil.memFree(painted.pixels); }
        }
    }

    private boolean place(Tile tile,int w,int h) {
        if (w>size || h>size) return false;
        for (int tries=0;tries<2;tries++) {
            Shelf best=null;
            int at=-1;
            for (var shelf:shelves) {
                if (shelf.h<h || shelf.h>h*3/2+8 && !shelf.empty(size) || best!=null && best.h<=shelf.h) continue;
                int free=shelf.take(w);
                if (free<0) continue;
                if (best!=null) best.give(at,at+w);
                best=shelf;
                at=free;
            }
            int height=(h+7)/8*8;
            if (best==null && bottom+height<=size) {
                best=new Shelf(bottom,height,size);
                bottom+=height;
                shelves.add(best);
                at=best.take(w);
            }
            if (best!=null) {
                tile.shelf=best;
                tile.x=at;
                tile.y=best.y;
                tile.w=w;
                tile.h=h;
                return true;
            }
            sweep();
        }
        return false;
    }
    /** Takes the place of everything that is not on the screen any more. */
    private void sweep() {
        tiles.values().removeIf(tile->{
            if (now-tile.used<IDLE) return false;
            if (tile.shelf!=null) tile.shelf.give(tile.x,tile.x+tile.w);
            tile.shelf=null;
            tile.ready=false;
            return true;
        });
        // Empty rows at the end can get another height.
        while (!shelves.isEmpty() && shelves.getLast().empty(size)) bottom=shelves.removeLast().y;
    }

    /** Artwork thread. */
    private Painted paint(Tile tile) {
        var key=tile.key;
        float width=tile.width,height=tile.height;
        int w=(int)Math.ceil(width*density),h=(int)Math.ceil(height*density);
        // The edge of a picture stays clean when its colors already contain the opacity.
        var image=new BufferedImage(w+2*EDGE,h+2*EDGE,key.face<FACE?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_ARGB_PRE);
        var g=image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            g.translate(EDGE,EDGE);
            g.scale(density,density);
            if (key.face>=FACE) FriendsArt.picture(g,key.face,key.text,key.size);
            else words(g,key,height);
        } finally { g.dispose(); }
        int[] argb=PixelPatch.argb(image);
        // The empty pixels take the color of the words, or their edges would get a dark line.
        if (key.face<FACE) for (int i=0;i<argb.length;i++) argb[i]|=0xffffff;
        return new Painted(tile,PixelPatch.pack(argb,image.getWidth(),0,0,image.getWidth(),image.getHeight()),image.getWidth(),image.getHeight(),
                (float)(w/density),(float)(h/density));
    }
    private static void words(Graphics2D g,Key key,float height) {
        String shown=shorten(key);
        g.setComposite(AlphaComposite.Src);
        g.setFont(letters(key.text,key.face).font.deriveFont(key.size));
        g.setColor(Color.WHITE);
        // The same height as the words of the other pages: the middle between the ascent and the descent.
        var metrics=FACES[key.face].deriveFont(key.size).getLineMetrics("H",g.getFontRenderContext());
        g.drawString(shown,PAD,height*.5f+(metrics.getAscent()-metrics.getDescent())*.5f);
    }
    void close() {
        closed=true;
        // The thread may still be painting. Its last pieces are freed after it.
        Workers.ART.execute(()->{
            for (Painted p;(p=finished.poll())!=null;) if (p.pixels!=null) MemoryUtil.memFree(p.pixels);
        });
        view.close();
        texture.close();
    }
}
