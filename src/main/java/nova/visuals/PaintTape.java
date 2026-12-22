package nova.visuals;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RectangularShape;
import java.awt.image.BufferedImage;
import java.awt.image.BufferedImageOp;
import java.awt.image.ImageObserver;
import java.awt.image.RenderedImage;
import java.awt.image.renderable.RenderableImage;
import java.text.AttributedCharacterIterator;
import java.util.ArrayList;
import java.util.Map;

/**
 * The Java2D calls of one painter. Recording reads the live menu state on the
 * render thread, replaying does the slow rasterization on the artwork thread.
 * The same calls reach the same Graphics2D, so every pixel stays the same.
 */
final class PaintTape implements Runnable {
    private interface Op { void run(Graphics2D[] pens); }

    private static final ThreadLocal<PaintTape> RECORDING=new ThreadLocal<>();
    // Answers questions about fonts, transforms and clips while recording.
    private static final BufferedImage SCRATCH=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
    private final ArrayList<Op> ops=new ArrayList<>(256);
    private int pens;

    private PaintTape() {}

    static PaintTape record(Runnable painter) {
        var tape=new PaintTape();
        RECORDING.set(tape);
        try { painter.run(); }
        finally { RECORDING.remove(); }
        return tape;
    }

    /** Graphics for an image: recorded inside record(), direct everywhere else. */
    static Graphics2D open(BufferedImage image) {
        var tape=RECORDING.get();
        if (tape==null) return image.createGraphics();
        int id=tape.pens++;
        tape.ops.add(g->g[id]=image.createGraphics());
        return tape.new Pen(id,SCRATCH.createGraphics());
    }

    /** Direct work on the pixels, in order with the drawing around it. */
    static void pixels(Runnable work) {
        var tape=RECORDING.get();
        if (tape==null) work.run();
        else tape.ops.add(g->work.run());
    }

    @Override public void run() {
        var graphics=new Graphics2D[pens];
        try {
            for (int i=0;i<ops.size();i++) ops.get(i).run(graphics);
        } finally {
            for (var g:graphics) if (g!=null) g.dispose();
        }
    }

    // Callers may reuse a path after drawing it.
    private static Shape copy(Shape shape) {
        if (shape instanceof RectangularShape s) return (Shape)s.clone();
        if (shape instanceof Path2D s) return (Shape)s.clone();
        if (shape instanceof Line2D s) return (Shape)s.clone();
        return shape;
    }

    private final class Pen extends Graphics2D {
        private final int id;
        private final Graphics2D state;

        Pen(int id,Graphics2D state) {
            this.id=id;
            this.state=state;
        }

        private void add(java.util.function.Consumer<Graphics2D> call) { ops.add(g->call.accept(g[id])); }

        @Override public Graphics create() {
            int child=pens++;
            ops.add(g->g[child]=(Graphics2D)g[id].create());
            return new Pen(child,(Graphics2D)state.create());
        }
        @Override public void dispose() {
            state.dispose();
            add(Graphics2D::dispose);
        }

        // State
        @Override public void translate(int x,int y) { state.translate(x,y); add(g->g.translate(x,y)); }
        @Override public void translate(double x,double y) { state.translate(x,y); add(g->g.translate(x,y)); }
        @Override public void rotate(double a) { state.rotate(a); add(g->g.rotate(a)); }
        @Override public void rotate(double a,double x,double y) { state.rotate(a,x,y); add(g->g.rotate(a,x,y)); }
        @Override public void scale(double x,double y) { state.scale(x,y); add(g->g.scale(x,y)); }
        @Override public void shear(double x,double y) { state.shear(x,y); add(g->g.shear(x,y)); }
        @Override public void transform(AffineTransform t) {
            var fixed=new AffineTransform(t);
            state.transform(fixed); add(g->g.transform(fixed));
        }
        @Override public void setTransform(AffineTransform t) {
            // The 1x1 stand-in has the same identity device transform as any image.
            var fixed=new AffineTransform(t);
            state.setTransform(fixed); add(g->g.setTransform(fixed));
        }
        @Override public AffineTransform getTransform() { return state.getTransform(); }
        @Override public void setComposite(Composite c) { state.setComposite(c); add(g->g.setComposite(c)); }
        @Override public Composite getComposite() { return state.getComposite(); }
        @Override public void setPaint(Paint p) { state.setPaint(p); add(g->g.setPaint(p)); }
        @Override public Paint getPaint() { return state.getPaint(); }
        @Override public void setColor(Color c) { state.setColor(c); add(g->g.setColor(c)); }
        @Override public Color getColor() { return state.getColor(); }
        @Override public void setBackground(Color c) { state.setBackground(c); add(g->g.setBackground(c)); }
        @Override public Color getBackground() { return state.getBackground(); }
        @Override public void setStroke(Stroke s) { state.setStroke(s); add(g->g.setStroke(s)); }
        @Override public Stroke getStroke() { return state.getStroke(); }
        @Override public void setFont(Font f) { state.setFont(f); add(g->g.setFont(f)); }
        @Override public Font getFont() { return state.getFont(); }
        @Override public FontMetrics getFontMetrics(Font f) { return state.getFontMetrics(f); }
        @Override public FontRenderContext getFontRenderContext() { return state.getFontRenderContext(); }
        @Override public void setRenderingHint(RenderingHints.Key k,Object v) {
            state.setRenderingHint(k,v); add(g->g.setRenderingHint(k,v));
        }
        @Override public Object getRenderingHint(RenderingHints.Key k) { return state.getRenderingHint(k); }
        @Override public void setRenderingHints(Map<?,?> hints) {
            var fixed=Map.copyOf(hints);
            state.setRenderingHints(fixed); add(g->g.setRenderingHints(fixed));
        }
        @Override public void addRenderingHints(Map<?,?> hints) {
            var fixed=Map.copyOf(hints);
            state.addRenderingHints(fixed); add(g->g.addRenderingHints(fixed));
        }
        @Override public RenderingHints getRenderingHints() { return state.getRenderingHints(); }
        @Override public void setPaintMode() { state.setPaintMode(); add(Graphics2D::setPaintMode); }
        @Override public void setXORMode(Color c) { state.setXORMode(c); add(g->g.setXORMode(c)); }
        @Override public GraphicsConfiguration getDeviceConfiguration() { return state.getDeviceConfiguration(); }

        // Clip
        @Override public Shape getClip() { return state.getClip(); }
        @Override public Rectangle getClipBounds() { return state.getClipBounds(); }
        @Override public void setClip(Shape s) {
            var fixed=s==null?null:copy(s);
            state.setClip(fixed); add(g->g.setClip(fixed));
        }
        @Override public void setClip(int x,int y,int w,int h) { state.setClip(x,y,w,h); add(g->g.setClip(x,y,w,h)); }
        @Override public void clip(Shape s) {
            var fixed=copy(s);
            state.clip(fixed); add(g->g.clip(fixed));
        }
        @Override public void clipRect(int x,int y,int w,int h) { state.clipRect(x,y,w,h); add(g->g.clipRect(x,y,w,h)); }
        @Override public boolean hit(Rectangle r,Shape s,boolean onStroke) { return state.hit(r,s,onStroke); }

        // Drawing
        @Override public void draw(Shape s) { var fixed=copy(s); add(g->g.draw(fixed)); }
        @Override public void fill(Shape s) { var fixed=copy(s); add(g->g.fill(fixed)); }
        @Override public void drawLine(int x1,int y1,int x2,int y2) { add(g->g.drawLine(x1,y1,x2,y2)); }
        @Override public void drawRect(int x,int y,int w,int h) { add(g->g.drawRect(x,y,w,h)); }
        @Override public void fillRect(int x,int y,int w,int h) { add(g->g.fillRect(x,y,w,h)); }
        @Override public void clearRect(int x,int y,int w,int h) { add(g->g.clearRect(x,y,w,h)); }
        @Override public void drawRoundRect(int x,int y,int w,int h,int aw,int ah) { add(g->g.drawRoundRect(x,y,w,h,aw,ah)); }
        @Override public void fillRoundRect(int x,int y,int w,int h,int aw,int ah) { add(g->g.fillRoundRect(x,y,w,h,aw,ah)); }
        @Override public void drawOval(int x,int y,int w,int h) { add(g->g.drawOval(x,y,w,h)); }
        @Override public void fillOval(int x,int y,int w,int h) { add(g->g.fillOval(x,y,w,h)); }
        @Override public void drawArc(int x,int y,int w,int h,int a,int b) { add(g->g.drawArc(x,y,w,h,a,b)); }
        @Override public void fillArc(int x,int y,int w,int h,int a,int b) { add(g->g.fillArc(x,y,w,h,a,b)); }
        @Override public void drawPolyline(int[] x,int[] y,int n) {
            int[] px=x.clone(),py=y.clone();
            add(g->g.drawPolyline(px,py,n));
        }
        @Override public void drawPolygon(int[] x,int[] y,int n) {
            int[] px=x.clone(),py=y.clone();
            add(g->g.drawPolygon(px,py,n));
        }
        @Override public void fillPolygon(int[] x,int[] y,int n) {
            int[] px=x.clone(),py=y.clone();
            add(g->g.fillPolygon(px,py,n));
        }
        @Override public void copyArea(int x,int y,int w,int h,int dx,int dy) { add(g->g.copyArea(x,y,w,h,dx,dy)); }
        @Override public void drawString(String s,int x,int y) { add(g->g.drawString(s,x,y)); }
        @Override public void drawString(String s,float x,float y) { add(g->g.drawString(s,x,y)); }
        @Override public void drawString(AttributedCharacterIterator s,int x,int y) {
            var fixed=(AttributedCharacterIterator)s.clone();
            add(g->g.drawString(fixed,x,y));
        }
        @Override public void drawString(AttributedCharacterIterator s,float x,float y) {
            var fixed=(AttributedCharacterIterator)s.clone();
            add(g->g.drawString(fixed,x,y));
        }
        @Override public void drawGlyphVector(GlyphVector v,float x,float y) { add(g->g.drawGlyphVector(v,x,y)); }

        // Images are owned by the artwork thread, so they are read when replaying.
        @Override public boolean drawImage(Image i,int x,int y,ImageObserver o) { add(g->g.drawImage(i,x,y,o)); return true; }
        @Override public boolean drawImage(Image i,int x,int y,int w,int h,ImageObserver o) {
            add(g->g.drawImage(i,x,y,w,h,o)); return true;
        }
        @Override public boolean drawImage(Image i,int x,int y,Color c,ImageObserver o) { add(g->g.drawImage(i,x,y,c,o)); return true; }
        @Override public boolean drawImage(Image i,int x,int y,int w,int h,Color c,ImageObserver o) {
            add(g->g.drawImage(i,x,y,w,h,c,o)); return true;
        }
        @Override public boolean drawImage(Image i,int a,int b,int c,int d,int e,int f,int m,int n,ImageObserver o) {
            add(g->g.drawImage(i,a,b,c,d,e,f,m,n,o)); return true;
        }
        @Override public boolean drawImage(Image i,int a,int b,int c,int d,int e,int f,int m,int n,Color k,ImageObserver o) {
            add(g->g.drawImage(i,a,b,c,d,e,f,m,n,k,o)); return true;
        }
        @Override public boolean drawImage(Image i,AffineTransform t,ImageObserver o) {
            var fixed=new AffineTransform(t);
            add(g->g.drawImage(i,fixed,o)); return true;
        }
        @Override public void drawImage(BufferedImage i,BufferedImageOp op,int x,int y) { add(g->g.drawImage(i,op,x,y)); }
        @Override public void drawRenderedImage(RenderedImage i,AffineTransform t) {
            var fixed=new AffineTransform(t);
            add(g->g.drawRenderedImage(i,fixed));
        }
        @Override public void drawRenderableImage(RenderableImage i,AffineTransform t) {
            var fixed=new AffineTransform(t);
            add(g->g.drawRenderableImage(i,fixed));
        }
    }
}
