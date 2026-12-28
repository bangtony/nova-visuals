package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryUtil;

/**
 * The living icons of the menu. A page or a window is painted once, but without its icons: while it is painted, their
 * places are written down here. Then every icon is a quad, and icon.fsh draws its lines from a small texture with the
 * geometry of all symbols. An icon at rest looks exactly like the one that Java2D draws.
 */
final class IconLayer {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/icon");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/icon"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                    .addAttribute("UV1",GpuFormat.RG16_SINT)
                    .addAttribute("UV2",GpuFormat.RG16_SINT)
                    .addAttribute("UV3",GpuFormat.RG32_FLOAT).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    private IconLayer() {}

    // Where the icons of a painting are.

    /**
     * An icon on a surface: its middle, the size of one step of its grid, and the part of the surface that makes it play
     * when the cursor is there. A negative size turns it upside down.
     */
    record Icon(MenuIcon symbol,float x,float y,float sizeX,float sizeY,int ink,float opacity,float[] clip,
                float left,float top,float right,float bottom) {
        boolean near(double px,double py) { return px>=left && px<right && py>=top && py<bottom; }
        /** The same icon after a repaint. */
        boolean same(Icon other) { return symbol==other.symbol && Math.abs(x-other.x)<3 && Math.abs(y-other.y)<3 && sizeY>0==other.sizeY>0; }
    }
    static final Icon[] NONE={};
    /** White on a ground in the accent color. Below the cursor it stays as it is, because it would vanish in its own color. */
    static final int ON_ACCENT=0xfffffe;
    private static final ThreadLocal<Places> OPEN=new ThreadLocal<>();

    /** Writes down the icons of one painting. */
    static final class Places {
        private final BufferedImage target;
        private final ArrayList<Icon> found=new ArrayList<>();
        // From pixels to the units of the surface. Null while another image is painted.
        private double[] units;
        private float[] zone;
        private Icon[] given;
        Object extra;
        /** The texts of the painting, only when somebody asks for them. */
        ArrayList<Letters.Line> lines;
        private Letters.Line[] givenLines;
        /** The texts are only written down and not painted. */
        boolean mute;
        /** The icons stay in the picture. */
        private boolean words;

        Places(BufferedImage target) { this.target=target; }
        Places listen(boolean silent) {
            lines=new ArrayList<>();
            mute=silent;
            return this;
        }
        Letters.Line[] lines() { return givenLines!=null?givenLines:lines==null?Letters.NONE:lines.toArray(Letters.Line[]::new); }

        void run(Runnable painter) {
            var outer=OPEN.get();
            OPEN.set(this);
            try { painter.run(); }
            finally {
                if (outer==null) OPEN.remove();
                else OPEN.set(outer);
            }
        }
        Icon[] icons() { return given!=null?given:found.isEmpty()?NONE:found.toArray(Icon[]::new); }
    }

    /** A painter starts on an image. Icons are only taken from the image that is asked for. */
    static double[] begin(BufferedImage image,int width,int height) {
        var places=OPEN.get();
        if (places==null) return null;
        var before=places.units;
        places.units=image==places.target?new double[]{(double)width/image.getWidth(),(double)height/image.getHeight()}:null;
        return before;
    }
    static void end(double[] before) {
        var places=OPEN.get();
        if (places!=null) places.units=before;
    }
    /** The next icon plays while the cursor is in this rectangle: usually the whole button or row. */
    static void zone(Graphics2D g,double x,double y,double w,double h) {
        var places=OPEN.get();
        if (places==null || places.units==null) return;
        places.zone=rectangle(g,places.units,x,y,x+w,y+h);
    }
    /** Icons that were written down before, for a surface that is put together from ready pictures. */
    static void give(Icon[] icons,Object extra) {
        var places=OPEN.get();
        if (places==null) return;
        places.given=icons;
        places.extra=extra;
    }
    static void give(Letters.Line[] lines) {
        var places=OPEN.get();
        if (places!=null) places.givenLines=lines;
    }
    /** A text is about to be painted with its base line here. True when it must stay out of the picture. */
    static boolean text(Graphics2D g,String text,float x,float y) {
        var places=OPEN.get();
        if (places==null || places.lines==null || places.units==null) return false;
        places.lines.add(Letters.line(g,text,x,y));
        return places.mute;
    }
    /** Paints a picture that later lies under the one that is open now, and gives its texts. */
    static Letters.Line[] below(BufferedImage image,Runnable painter) {
        var over=OPEN.get();
        if (over==null || over.lines==null) {
            painter.run();
            return Letters.NONE;
        }
        var places=new Places(image).listen(over.mute);
        places.words=true;
        places.run(painter);
        return places.lines();
    }
    static void add(Letters.Line[] lines) {
        var places=OPEN.get();
        if (places!=null && places.lines!=null) places.lines.addAll(java.util.Arrays.asList(lines));
    }
    static boolean silent() {
        var places=OPEN.get();
        return places!=null && places.mute;
    }
    private static float[] rectangle(Graphics2D g,double[] units,double left,double top,double right,double bottom) {
        var t=g.getTransform();
        double x0=(left*t.getScaleX()+t.getTranslateX())*units[0],x1=(right*t.getScaleX()+t.getTranslateX())*units[0];
        double y0=(top*t.getScaleY()+t.getTranslateY())*units[1],y1=(bottom*t.getScaleY()+t.getTranslateY())*units[1];
        return new float[]{(float)Math.min(x0,x1),(float)Math.min(y0,y1),(float)Math.max(x0,x1),(float)Math.max(y0,y1)};
    }

    /** False where icons are still pictures: in the HUD and in its previews. */
    static boolean collect(MenuIcon symbol,Graphics2D g,double cx,double cy,double size,int ink) {
        var places=OPEN.get();
        if (places==null || places.units==null || places.words) return false;
        var units=places.units;
        var at=rectangle(g,units,cx-size*.5,cy-size*.5,cx+size*.5,cy+size*.5);
        var zone=places.zone;
        places.zone=null;
        float[] clip=null;
        if (g.getClip()!=null) {
            var c=g.getClip().getBounds2D();
            clip=rectangle(g,units,c.getMinX(),c.getMinY(),c.getMaxX(),c.getMaxY());
            if (at[2]<=clip[0] || at[0]>=clip[2] || at[3]<=clip[1] || at[1]>=clip[3]) return true;
        }
        if (zone==null) zone=new float[]{at[0]-6,at[1]-6,at[2]+6,at[3]+6};
        float opacity=g.getComposite() instanceof AlphaComposite a?a.getAlpha():1;
        if (opacity<.004f) return true;
        float x=(at[0]+at[2])*.5f,y=(at[1]+at[3])*.5f;
        places.found.add(new Icon(symbol,x,y,(at[2]-at[0])/24,(at[3]-at[1])/24*(g.getTransform().getScaleY()<0?-1:1),ink&0xffffff,opacity,
                clip,zone[0],zone[1],zone[2],zone[3]));
        return true;
    }

    // The geometry of all symbols.

    private static final int WIDTH=256;
    private record Geometry(float[] texels,int rows,int[] first) {}
    private static volatile Geometry geometry;

    /** Any thread. The first call takes a few milliseconds, so it belongs to the threads that paint. */
    static Geometry geometry() {
        var ready=geometry;
        return ready!=null?ready:measure();
    }
    private static synchronized Geometry measure() {
        if (geometry!=null) return geometry;
        var symbols=MenuIcon.values();
        int[] first=new int[symbols.length];
        int count=0;
        for (var symbol:symbols) {
            first[symbol.ordinal()]=count;
            count+=symbol.sketch().size();
        }
        int texels=Sketch.STRIDE/4,rows=(count*texels+WIDTH-1)/WIDTH;
        var data=new float[rows*WIDTH*4];
        for (var symbol:symbols) {
            var sketch=symbol.sketch();
            for (int i=0;i<sketch.size();i++) System.arraycopy(sketch.piece(i),0,data,(first[symbol.ordinal()]+i)*Sketch.STRIDE,Sketch.STRIDE);
        }
        // The code of the gestures is loaded here as well, not in the middle of a frame.
        var pose=new IconMotion.Pose();
        for (var symbol:symbols) for (int i=0;i<symbol.sketch().parts.length;i++) IconMotion.pose(symbol,i,.3,pose);
        return geometry=new Geometry(data,rows,first);
    }

    // Render thread only.
    private static GpuTexture texture;
    private static GpuTextureView view;
    private static TextureSetup setup;

    static TextureSetup setup() {
        if (setup!=null) return setup;
        var shapes=geometry();
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova icons",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA32_FLOAT,WIDTH,shapes.rows,1,1);
        view=device.createTextureView(texture);
        var bytes=MemoryUtil.memAlloc(shapes.texels.length*4);
        try {
            bytes.asFloatBuffer().put(shapes.texels);
            device.createCommandEncoder().writeToTexture(texture,bytes,0,0,0,0,WIDTH,shapes.rows);
        } finally { MemoryUtil.memFree(bytes); }
        setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        return setup;
    }
    static void release() {
        if (view!=null) view.close();
        if (texture!=null) texture.close();
        view=null;
        texture=null;
        setup=null;
    }

    // The quads.

    /** A row of the sidebar that is selected shows its icon in another color, also while the selection moves. */
    record Selection(double sub,float subTop,float subBottom,float top,float bottom,int ink) {}

    /**
     * A piece of a surface and where its corner is on the screen of the menu, with the state of the icons in this frame:
     * the progress of the gesture, below 0 without an icon, and the warmth under the cursor.
     */
    record Run(Icon[] icons,float[] state,int left,int top,int right,int bottom,float x,float y,float scale,float opacity,Selection selection) {}

    /** One element for all icons that are drawn together. Everything in it belongs to this frame only. */
    record Layer(Run[] runs,Matrix3x2f pose,ScreenRectangle bounds,int warm,float circle,float circleX,float circleY,TextureSetup textureSetup) implements GuiElementRenderState {
        Layer(Run[] runs,Matrix3x2f pose,ScreenRectangle bounds,int warm,float circle,TextureSetup textureSetup) {
            this(runs,pose,bounds,warm,circle,Menu.THEME_X,Menu.THEME_Y,textureSetup);
        }
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            var pen=PEN;
            pen.out=out;
            pen.pose=pose;
            pen.circle=circle;
            pen.circleX=circleX;
            pen.circleY=circleY;
            for (var run:runs) {
                pen.run=run;
                for (int i=0;i<run.icons.length;i++) {
                    float progress=run.state[2*i];
                    if (progress>=0) pen.icon(run.icons[i],progress,run.state[2*i+1],warm);
                }
            }
            pen.out=null;
            pen.run=null;
            pen.pose=null;
        }
    }

    private static final Pen PEN=new Pen();
    /** Render thread only. Its fields save a new object for every icon. */
    private static final class Pen {
        private static final float EDGE=2.2f;
        private final IconMotion.Pose motion=new IconMotion.Pose();
        private final float[] polygon=new float[12],cut=new float[12];
        VertexConsumer out;
        Matrix3x2f pose;
        Run run;
        float circle,circleX,circleY;

        void icon(Icon icon,float progress,float warmth,int warm) {
            // An icon in the accent color has it already.
            if (icon.ink==ON_ACCENT || !neutral(icon.ink)) warmth=0;
            var sketch=icon.symbol.sketch();
            int first=geometry().first[icon.symbol.ordinal()];
            if (progress==0) {
                part(icon,sketch.whole,first,motion.rest(),warmth,warm);
                return;
            }
            var parts=sketch.parts;
            for (int i=0;i<parts.length;i++) {
                IconMotion.pose(icon.symbol,i,progress,motion);
                if (motion.opacity>.004) part(icon,parts[i],first,motion,warmth,warm);
            }
        }

        private static boolean neutral(int c) {
            int r=c>>16&255,g=c>>8&255,b=c&255;
            return Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<40;
        }

        private void part(Icon icon,Sketch.Part part,int first,IconMotion.Pose m,float warmth,int warm) {
            // The rectangle that holds the part in this pose.
            double shiftX=m.fromX*(1-m.growX),shiftY=m.fromY*(1-m.growY);
            double l=Math.min(part.left()*m.growX,part.right()*m.growX)+shiftX-EDGE,r=Math.max(part.left()*m.growX,part.right()*m.growX)+shiftX+EDGE;
            double t=Math.min(part.top()*m.growY,part.bottom()*m.growY)+shiftY-EDGE,b=Math.max(part.top()*m.growY,part.bottom()*m.growY)+shiftY+EDGE;
            double cos=1,sin=0;
            if (m.angle!=0) {
                cos=Math.cos(m.angle);
                sin=Math.sin(m.angle);
                double mx=(l+r)*.5-m.turnX,my=(t+b)*.5-m.turnY,hx=(r-l)*.5,hy=(b-t)*.5;
                double x=mx*cos-my*sin+m.turnX,y=mx*sin+my*cos+m.turnY;
                double w=Math.abs(hx*cos)+Math.abs(hy*sin),h=Math.abs(hx*sin)+Math.abs(hy*cos);
                l=x-w; r=x+w; t=y-h; b=y+h;
            }
            float x0=(float)(icon.x+(l+m.dx-12)*icon.sizeX),x1=(float)(icon.x+(r+m.dx-12)*icon.sizeX);
            float y0=(float)(icon.y+(t+m.dy-12)*icon.sizeY),y1=(float)(icon.y+(b+m.dy-12)*icon.sizeY);
            if (y0>y1) { float swap=y0; y0=y1; y1=swap; }
            x0=Math.max(x0,run.left);
            x1=Math.min(x1,run.right);
            y0=Math.max(y0,run.top);
            y1=Math.min(y1,run.bottom);
            if (icon.clip!=null) {
                x0=Math.max(x0,icon.clip[0]);
                y0=Math.max(y0,icon.clip[1]);
                x1=Math.min(x1,icon.clip[2]);
                y1=Math.min(y1,icon.clip[3]);
            }
            if (x0>=x1 || y0>=y1) return;
            this.icon=icon;
            this.cos=cos;
            this.sin=sin;
            backX=m.turnX+m.dx;
            backY=m.turnY+m.dy;
            onX=m.turnX-shiftX;
            onY=m.turnY-shiftY;
            this.first=first+part.first();
            count=part.count();
            from=(int)Math.round(m.start*32767);
            to=(int)Math.round(m.end*32767);
            growX=(float)m.growX;
            growY=(float)m.growY;
            float opacity=(float)(m.opacity*icon.opacity)*run.opacity;
            var s=run.selection;
            if (s==null) {
                quad(x0,y0,x1,y1,tint(icon.ink,opacity,warmth,warm));
                return;
            }
            // The selection moves behind the icons, and each row of pixels has the color of its place.
            int inside=tint(s.ink,opacity,warmth,warm);
            int sub=s.sub<=0?0:tint(Wings.mix(icon.ink,s.ink,s.sub),opacity,warmth,warm),plain=tint(icon.ink,opacity,warmth,warm);
            float a=Math.clamp(s.top,y0,y1),z=Math.clamp(s.bottom,y0,y1);
            quad(x0,a,x1,z,inside);
            plain(x0,y0,x1,a,s,plain,sub);
            plain(x0,z,x1,y1,s,plain,sub);
        }
        private void plain(float x0,float y0,float x1,float y1,Selection s,int plain,int sub) {
            if (y0>=y1) return;
            if (s.sub<=0) {
                quad(x0,y0,x1,y1,plain);
                return;
            }
            float a=Math.clamp(s.subTop,y0,y1),z=Math.clamp(s.subBottom,y0,y1);
            quad(x0,y0,x1,a,plain);
            quad(x0,a,x1,z,sub);
            quad(x0,z,x1,y1,plain);
        }
        private static int tint(int ink,float opacity,float warmth,int warm) {
            return Math.round(Math.min(1,opacity)*255)<<24|(warmth<=0?ink:Wings.mix(ink,warm,warmth)&0xffffff);
        }

        private Icon icon;
        private double cos,sin,backX,backY,onX,onY;
        private int first,count,from,to;
        private float growX,growY;

        /** In the units of the surface. */
        private void quad(float x0,float y0,float x1,float y1,int color) {
            if (y0>=y1 || color>>>24==0) return;
            if (circle==0) {
                vertex(x0,y0,color);
                vertex(x0,y1,color);
                vertex(x1,y1,color);
                vertex(x1,y0,color);
                return;
            }
            // The other theme comes in a growing circle. Its edge is almost straight across one icon.
            double cx=run.x+(icon.x-run.left)*run.scale-circleX,cy=run.y+(icon.y-run.top)*run.scale-circleY,length=Math.max(1e-6,Math.hypot(cx,cy));
            double nx=cx/length,ny=cy/length;
            var p=polygon;
            p[0]=x0; p[1]=y0; p[2]=x0; p[3]=y1; p[4]=x1; p[5]=y1; p[6]=x1; p[7]=y0;
            int n=0;
            for (int i=0;i<4;i++) {
                float ax=p[2*i],ay=p[2*i+1],bx=p[(2*i+2)%8],by=p[(2*i+3)%8];
                double da=distance(ax,ay,nx,ny),db=distance(bx,by,nx,ny);
                if (da<=0) { cut[2*n]=ax; cut[2*n+1]=ay; n++; }
                if (da<0!=db<0 && da!=db) {
                    float f=(float)(da/(da-db));
                    if (f>0 && f<1) { cut[2*n]=ax+(bx-ax)*f; cut[2*n+1]=ay+(by-ay)*f; n++; }
                }
            }
            for (int i=1;i+1<n;i+=2) {
                int last=Math.min(i+2,n-1);
                vertex(cut[0],cut[1],color);
                vertex(cut[2*i],cut[2*i+1],color);
                vertex(cut[2*i+2],cut[2*i+3],color);
                vertex(cut[2*last],cut[2*last+1],color);
            }
        }
        private double distance(float x,float y,double nx,double ny) {
            // A negative circle leaves only what is outside of it.
            double beyond=(run.x+(x-run.left)*run.scale-circleX)*nx+(run.y+(y-run.top)*run.scale-circleY)*ny-Math.abs(circle);
            return circle<0?-beyond:beyond;
        }

        private void vertex(float x,float y,int color) {
            // Back from the pose to the grid, where the lines are.
            double gx=12+(x-icon.x)/icon.sizeX-backX,gy=12+(y-icon.y)/icon.sizeY-backY;
            out.addVertexWith2DPose(pose,run.x+(x-run.left)*run.scale,run.y+(y-run.top)*run.scale).setColor(color)
               .setUv((float)(gx*cos+gy*sin+onX),(float)(gy*cos-gx*sin+onY))
               .setUv1(first,count).setUv2(from,to).setUv3(growX,growY);
        }
    }
}
