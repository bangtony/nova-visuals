package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * An icon on a grid of 24 by 24, taken apart into the parts that move on their own.
 * Java2D draws the same shapes for a still icon as icon.fsh does for a moving one.
 */
final class Sketch {
    static final float LINE=1.85f;
    /** Two texels for each piece: its ends, then its place along the part from 0 to 1, half of its width and its kind. */
    static final int STRIDE=8;
    static final int STROKE=0,BOX=1,DOT=2;
    private static final double FLATNESS=.03;
    private record Mark(Shape shape,boolean solid) {}
    /** The pieces of a part inside the pieces of the whole icon, and the room they take without the width of the line. */
    record Part(int first,int count,float left,float top,float right,float bottom) {}

    private final List<List<Mark>> marks=new ArrayList<>();
    private List<Mark> open=new ArrayList<>();
    private Path2D.Double path=new Path2D.Double();
    private final AffineTransform turn=new AffineTransform(),lean=new AffineTransform();
    private final ArrayList<float[]> pieces=new ArrayList<>();
    Part[] parts;
    /** All parts together, for an icon at rest. */
    Part whole;

    // The names of Graphics2D and Path2D, so that a symbol reads like any other drawing.
    void moveTo(double x,double y) { var p=lean(x,y); path.moveTo(p[0],p[1]); }
    void lineTo(double x,double y) { var p=lean(x,y); path.lineTo(p[0],p[1]); }
    void quadTo(double x1,double y1,double x,double y) { var p=lean(x1,y1,x,y); path.quadTo(p[0],p[1],p[2],p[3]); }
    void curveTo(double x1,double y1,double x2,double y2,double x,double y) { var p=lean(x1,y1,x2,y2,x,y); path.curveTo(p[0],p[1],p[2],p[3],p[4],p[5]); }
    /**
     * Everything after it, paths as well, is drawn upright and stands at this angle around the middle. So a sword or a hammer
     * is the same on both sides of its handle.
     */
    void tilt(double degrees) {
        lean.setToRotation(Math.toRadians(degrees),12,12);
        turn.setTransform(lean);
    }
    private double[] lean(double... points) {
        lean.transform(points,0,points,0,points.length/2);
        return points;
    }
    void closePath() { path.closePath(); }
    /** Angles in degrees, against the clock, like Arc2D. */
    void arc(double cx,double cy,double r,double start,double extent) {
        add(new Arc2D.Double(cx-r,cy-r,2*r,2*r,start,extent,Arc2D.OPEN),false);
    }
    void drawLine(double x1,double y1,double x2,double y2) { add(new Line2D.Double(x1,y1,x2,y2),false); }
    void drawOval(double x,double y,double w,double h) { add(new Ellipse2D.Double(x,y,w,h),false); }
    void fillOval(double x,double y,double d) { add(new Ellipse2D.Double(x,y,d,d),true); }
    void drawRoundRect(double x,double y,double w,double h,double arc) { add(new RoundRectangle2D.Double(x,y,w,h,arc,arc),false); }
    void fillRoundRect(double x,double y,double w,double h,double arc) { add(new RoundRectangle2D.Double(x,y,w,h,arc,arc),true); }
    /** Turns everything drawn after it. */
    void rotate(double angle,double x,double y) { turn.rotate(angle,x,y); }

    private void add(Shape shape,boolean solid) {
        open.add(new Mark(turn.isIdentity()?shape:turned(shape,solid),solid));
    }
    private Shape turned(Shape shape,boolean solid) {
        if (!solid) return turn.createTransformedShape(shape);
        // A dot stays a dot.
        var dot=(Ellipse2D)shape;
        var at=turn.transform(new java.awt.geom.Point2D.Double(dot.getCenterX(),dot.getCenterY()),null);
        double r=dot.getWidth()/2;
        return new Ellipse2D.Double(at.getX()-r,at.getY()-r,2*r,2*r);
    }

    /** Everything drawn since the last call moves together. */
    void part() {
        if (path.getCurrentPoint()!=null) open.add(new Mark(path,false));
        path=new Path2D.Double();
        if (open.isEmpty()) return;
        marks.add(open);
        open=new ArrayList<>();
    }

    Sketch finish() {
        part();
        parts=new Part[marks.size()];
        for (int i=0;i<parts.length;i++) parts[i]=measure(marks.get(i));
        float left=99,top=99,right=-99,bottom=-99;
        for (var p:parts) {
            left=Math.min(left,p.left);
            top=Math.min(top,p.top);
            right=Math.max(right,p.right);
            bottom=Math.max(bottom,p.bottom);
        }
        whole=new Part(0,pieces.size(),left,top,right,bottom);
        return this;
    }

    private Part measure(List<Mark> part) {
        int first=pieces.size();
        double length=0;
        for (var mark:part) {
            if (mark.solid) {
                var b=mark.shape.getBounds2D();
                float s=(float)length;
                if (mark.shape instanceof RoundRectangle2D box)
                    pieces.add(new float[]{(float)b.getCenterX(),(float)b.getCenterY(),(float)b.getWidth()/2,(float)b.getHeight()/2,
                            s,s,(float)box.getArcWidth()/2,BOX});
                else {
                    float x=(float)b.getCenterX(),y=(float)b.getCenterY();
                    pieces.add(new float[]{x,y,x,y,s,s,(float)b.getWidth()/2,DOT});
                }
                continue;
            }
            var points=new FlatteningPathIterator(mark.shape.getPathIterator(null),FLATNESS,6);
            double[] at=new double[6];
            double startX=0,startY=0,x=0,y=0;
            for (;!points.isDone();points.next()) {
                int kind=points.currentSegment(at);
                if (kind==PathIterator.SEG_MOVETO) {
                    x=startX=at[0];
                    y=startY=at[1];
                    continue;
                }
                double nx=kind==PathIterator.SEG_CLOSE?startX:at[0],ny=kind==PathIterator.SEG_CLOSE?startY:at[1];
                double step=Math.hypot(nx-x,ny-y);
                if (step>1e-6) pieces.add(new float[]{(float)x,(float)y,(float)nx,(float)ny,(float)length,(float)(length+=step),LINE/2,STROKE});
                x=nx;
                y=ny;
            }
        }
        float left=99,top=99,right=-99,bottom=-99;
        for (int i=first;i<pieces.size();i++) {
            var p=pieces.get(i);
            if (length>0) {
                p[4]/=(float)length;
                p[5]/=(float)length;
            }
            boolean box=p[7]==BOX;
            float r=box?0:p[6],l=box?p[0]-p[2]:Math.min(p[0],p[2])-r,t=box?p[1]-p[3]:Math.min(p[1],p[3])-r;
            left=Math.min(left,l);
            top=Math.min(top,t);
            right=Math.max(right,box?p[0]+p[2]:Math.max(p[0],p[2])+r);
            bottom=Math.max(bottom,box?p[1]+p[3]:Math.max(p[1],p[3])+r);
        }
        return new Part(first,pieces.size()-first,left,top,right,bottom);
    }

    int size() { return pieces.size(); }
    float[] piece(int i) { return pieces.get(i); }

    /** A still icon. The caller has set the color, the hints and the place. */
    void draw(Graphics2D g) {
        g.setStroke(new BasicStroke(LINE,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for (var part:marks) for (var mark:part) {
            if (mark.solid) g.fill(mark.shape);
            else g.draw(mark.shape);
        }
    }
}
