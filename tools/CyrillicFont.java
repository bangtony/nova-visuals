import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Poppins has no Cyrillic letters. This draws them from its own shapes, so that both alphabets have the same strokes, curves and widths, and
 * writes them into a copy of the font. Usage: java tools/CyrillicFont.java Poppins-Medium.ttf out.ttf. The input has to be the original.
 */
public class CyrillicFont {
    record Glyph(Area shape,double advance) {}
    static Font font;
    static final FontRenderContext EXACT=new FontRenderContext(null,true,true);
    static final double EM=1000;
    static final Map<Character,Glyph> drawn=new TreeMap<>();
    static final Map<Character,Character> same=new TreeMap<>();

    // ---- Shapes, y goes up and the baseline is 0 ----
    static Area glyph(char c) {
        var area=new Area(font.createGlyphVector(EXACT,String.valueOf(c)).getOutline());
        area.transform(AffineTransform.getScaleInstance(1,-1));
        return area;
    }
    static double advance(char c) { return font.createGlyphVector(EXACT,String.valueOf(c)).getGlyphMetrics(0).getAdvance(); }
    static Rectangle2D box(Area a) { return a.getBounds2D(); }
    static Area rect(double x0,double y0,double x1,double y1) { return new Area(new Rectangle2D.Double(Math.min(x0,x1),Math.min(y0,y1),Math.abs(x1-x0),Math.abs(y1-y0))); }
    static Area poly(double... p) {
        var path=new Path2D.Double();
        path.moveTo(p[0],p[1]);
        for (int i=2;i<p.length;i+=2) path.lineTo(p[i],p[i+1]);
        path.closePath();
        return new Area(path);
    }
    static Area join(Area... all) {
        var sum=new Area();
        for (var a:all) sum.add(a);
        return sum;
    }
    static Area cut(Area a,Area b) {
        var both=new Area(a);
        both.intersect(b);
        return both;
    }
    static Area moved(Area a,double x,double y) { return a.createTransformedArea(AffineTransform.getTranslateInstance(x,y)); }
    static Area scaled(Area a,double x,double y) { return a.createTransformedArea(AffineTransform.getScaleInstance(x,y)); }
    static Area mirror(Area a) {
        var b=box(a);
        return a.createTransformedArea(new AffineTransform(-1,0,0,1,b.getMinX()+b.getMaxX(),0));
    }
    static Area upsideDown(Area a,double height) { return a.createTransformedArea(new AffineTransform(1,0,0,-1,0,height)); }
    static Area left(Area a) { return moved(a,-box(a).getMinX(),0); }
    static Area grow(Area a,double by) {
        if (by<=.5) return a;
        var all=new Area(new BasicStroke((float)by,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,12).createStrokedShape(a));
        all.add(a);
        return all;
    }

    // ---- The two sizes ----
    /** Height, upright and lying strokes, the width of an H, the depth of a foot, and the room beside straight and round sides. */
    record Size(double h,double s,double b,double w,double foot,double straight,double round) {}
    static Size cap,low;
    static double thin(Area a,double x) { return box(cut(a,rect(x-4,-2000,x+4,2000))).getHeight(); }

    /** A small capital with the strokes of the small letters. */
    static Area small(Area a) {
        double d=(low.s-cap.s*low.h/cap.h)/(1-cap.s/cap.h),k=(low.h-d)/cap.h;
        return moved(grow(scaled(a,k,k),d),0,d*.5);
    }
    /** The letter o in another size with the same strokes. */
    static Area ring(char from,double cx,double cy,double w,double h) {
        var parts=new ArrayList<Path2D.Double>();
        for (var i=glyph(from).getPathIterator(null);!i.isDone();i.next()) {
            double[] p=new double[6];
            int kind=i.currentSegment(p);
            if (kind==PathIterator.SEG_MOVETO) {
                parts.add(new Path2D.Double());
                parts.getLast().moveTo(p[0],p[1]);
            } else if (kind==PathIterator.SEG_LINETO) parts.getLast().lineTo(p[0],p[1]);
            else if (kind==PathIterator.SEG_QUADTO) parts.getLast().quadTo(p[0],p[1],p[2],p[3]);
            else if (kind==PathIterator.SEG_CUBICTO) parts.getLast().curveTo(p[0],p[1],p[2],p[3],p[4],p[5]);
            else parts.getLast().closePath();
        }
        parts.sort((a,b)->Double.compare(b.getBounds2D().getWidth(),a.getBounds2D().getWidth()));
        Rectangle2D o=parts.get(0).getBounds2D(),n=parts.get(1).getBounds2D();
        double sx=o.getWidth()-n.getWidth(),sy=o.getHeight()-n.getHeight();
        var all=new Area(fit(parts.get(0),cx,cy,w,h));
        all.subtract(new Area(fit(parts.get(1),cx,cy,w-sx,h-sy)));
        return all;
    }
    static Shape fit(Path2D path,double cx,double cy,double w,double h) {
        var b=path.getBounds2D();
        var t=AffineTransform.getTranslateInstance(cx,cy);
        t.scale(w/b.getWidth(),h/b.getHeight());
        t.translate(-b.getCenterX(),-b.getCenterY());
        return t.createTransformedShape(path);
    }

    static Area pe(Size z) { return join(rect(0,0,z.s,z.h),rect(z.w-z.s,0,z.w,z.h),rect(0,z.h-z.b,z.w,z.h)); }
    static Area tse(Size z) { return join(rect(0,0,z.s,z.h),rect(z.w-z.s,0,z.w,z.h),rect(0,0,z.w+z.s*.72,z.b),rect(z.w-z.s*.16,-z.foot,z.w+z.s*.72,z.b)); }
    static Area sha(Size z,boolean tail) {
        double w=z.w*1.36+z.s*.25;
        var a=join(rect(0,0,z.s,z.h),rect((w-z.s)*.5,0,(w+z.s)*.5,z.h),rect(w-z.s,0,w,z.h),rect(0,0,w,z.b));
        return tail?join(a,rect(w-z.s,0,w+z.s*.72,z.b),rect(w-z.s*.16,-z.foot,w+z.s*.72,z.b)):a;
    }
    static Area el(Size z) {
        double w=z.w*1.02,top=w*.23,t=z.s*1.03;
        return join(rect(w-z.s,0,w,z.h),rect(top,z.h-z.b,w,z.h),poly(0,0,t,0,top+t,z.h,top,z.h));
    }
    static Area de(Size z) {
        double w=z.w*(z==low?1.17+.10*Math.clamp((z.s-90)/70,0,1):1.17),foot=z.s*.94,right=w-foot*.62,top=w*.29,from=foot*.62,t=z.s*1.03;
        return join(rect(right-z.s,0,right,z.h),rect(top,z.h-z.b,right,z.h),poly(from,0,from+t,0,top+t,z.h,top,z.h),
                rect(0,0,w,z.b),rect(0,-z.foot,foot,z.b),rect(w-foot,-z.foot,w,z.b));
    }
    static Area u(Size z) {
        double w=box(glyph('Y')).getWidth()*.97,t=z.s*1.10,end=w*.14,j=z.h*.27,at=end+(w-t-end)*j/z.h;
        return join(poly(end,0,end+t,0,w,z.h,w-t,z.h),poly(0,z.h,t,z.h,at+t,j,at,j));
    }
    static Area che(Size z,double depth) {
        var h=glyph('h');
        h=left(h.createTransformedArea(new AffineTransform(-1,0,0,-1,0,0)));
        // The baseline of the h is the top now. The arch comes up to the wanted depth, and the stem goes down to the line.
        double bow=box(glyph('n')).getMaxY();
        h=grow(moved(h,0,z.h+bow-depth*z.h),z.s-low.s);
        var b=box(h);
        return left(join(cut(h,rect(-500,0,2000,z.h)),rect(b.getMaxX()-z.s,0,b.getMaxX(),z.h)));
    }
    static Area zhe() {
        var k=left(glyph('K'));
        var arms=moved(cut(k,rect(cap.s,-10,2000,2000)),-cap.s,0);
        arms=scaled(arms,.90,1);
        var other=arms.createTransformedArea(AffineTransform.getScaleInstance(-1,1));
        double half=cap.s*.5;
        // The arms of a K begin at a branch. Here both branches begin at the stem.
        return left(join(rect(-half,0,half,cap.h),moved(arms,half-2,0),moved(other,2-half,0)));
    }
    static Area yu(Size z,char o) {
        var b=box(glyph(o));
        double w=b.getWidth()*.86,gap=z.h*.19;
        return join(rect(0,0,z.s,z.h),rect(0,(z.h-z.b)*.5,z.s+gap+z.s*.5,(z.h+z.b)*.5),ring(o,z.s+gap+w*.5,b.getCenterY(),w,b.getHeight()));
    }
    static Area soft() { return left(upsideDown(glyph('P'),cap.h)); }
    static Area hard() {
        double arm=cap.h*.24;
        return join(moved(soft(),arm,0),rect(0,cap.h-cap.b,arm+cap.s,cap.h));
    }
    static Area yeru() {
        var a=soft();
        double x=box(a).getWidth()+cap.h*.20;
        return join(a,rect(x,0,x+cap.s,cap.h));
    }
    static Area be() {
        var a=soft();
        return join(a,rect(0,cap.h-cap.b,box(a).getWidth()*.90,cap.h));
    }
    /** An o whose left side goes on up and ends in a flag, so that nobody reads it as a 6. */
    static Area littleBe() {
        var b=box(glyph('o'));
        double w=b.getWidth(),top=box(glyph('b')).getMaxY()*.985,middle=w*.5,low0=b.getMinY(),tall=top-low0;
        var o=ring('o',middle,b.getCenterY(),w,b.getHeight());
        var arc=cut(ring('o',w*.56,low0+tall*.5,w*1.12,tall),rect(-50,b.getCenterY(),w*.56,top+50));
        var whole=cut(ring('o',w*.56,low0+tall*.5,w*1.12,tall),rect(w*.56-4,low0+tall*.5,w*.56+4,top+50));
        double line=box(whole).getHeight();
        return join(o,arc,rect(w*.56-2,top-line,w*.93,top));
    }
    static Area ye() {
        var c=left(glyph('C'));
        double w=box(c).getWidth(),middle=box(c).getCenterY();
        return join(c,rect(cap.s*.5,middle-cap.b*.5,w*.74,middle+cap.b*.5));
    }
    static Area ze() {
        var three=left(glyph('3'));
        var o=box(glyph('O'));
        var b=box(three);
        double k=o.getHeight()/b.getHeight();
        return moved(scaled(three,k,k),0,o.getMinY()-b.getMinY()*k);
    }

    // ---- Everything together ----
    static void put(char c,Area shape,double before,double after) {
        shape=left(shape);
        drawn.put(c,new Glyph(moved(shape,before,0),before+box(shape).getWidth()+after));
    }
    static void both(char big,char little,Area shape,boolean roundLeft,boolean roundRight) {
        put(big,shape,roundLeft?cap.round:cap.straight,roundRight?cap.round:cap.straight);
        put(little,small(shape),roundLeft?low.round:low.straight,roundRight?low.round:low.straight);
    }
    /** The same mark that a Latin letter wears. */
    static void marked(char to,char base,char from,char bare) {
        var g=drawn.get(base);
        var mark=glyph(from);
        double top=box(glyph(bare)).getMaxY();
        mark=cut(mark,rect(-2000,top+8,4000,4000));
        double at=box(g.shape).getCenterX()-box(mark).getCenterX();
        drawn.put(to,new Glyph(join(g.shape,moved(mark,at,0)),g.advance));
    }

    static void draw() {
        var H=box(glyph('H'));
        var i=box(glyph('l'));
        double foot=H.getHeight()*.155,xh=box(glyph('x')).getHeight();
        var L=glyph('L');
        var t=glyph('z');
        cap=new Size(H.getHeight(),box(glyph('I')).getWidth(),thin(L,box(L).getMaxX()-20),H.getWidth(),foot,H.getMinX(),box(glyph('O')).getMinX());
        low=new Size(xh,i.getWidth(),0,0,0,box(glyph('n')).getMinX(),box(glyph('o')).getMinX());
        double lying=box(cut(cut(t,rect(box(t).getMinX(),xh*.5,box(t).getMinX()+12,xh+5)),rect(-1000,0,2000,2000))).getHeight();
        // Straight letters look heavier than round ones, and most small Cyrillic letters are straight.
        double lighter=1-.075*Math.clamp((low.s-80)/60,0,1);
        low=new Size(xh,low.s*lighter,lying*lighter,box(small(glyph('H'))).getWidth(),foot*.92,low.straight,low.round);
        System.out.printf("capitals %s%nsmall %s%n",cap,low);

        String latin="ABEKMHOPCTXI",cyrillic="АВЕКМНОРСТХІ";
        for (int k=0;k<latin.length();k++) same.put(cyrillic.charAt(k),latin.charAt(k));
        latin="aeopcyxi";
        cyrillic="аеорсухі";
        for (int k=0;k<latin.length();k++) same.put(cyrillic.charAt(k),latin.charAt(k));
        same.put('Ё','Ë');
        same.put('ё','ë');
        same.put('Ї','Ï');
        same.put('ї','ï');

        put('в',small(glyph('B')),low.straight,low.round);
        put('к',small(glyph('K')),low.straight,low.straight*.25);
        put('м',small(glyph('M')),low.straight,low.straight);
        put('н',small(glyph('H')),low.straight,low.straight);
        double open=cap.h*.035;
        put('т',small(glyph('T')),open*.8,open*.8);

        both('Б','\u0001',be(),false,true);
        put('б',littleBe(),low.round,low.round);
        var ge=upsideDown(L,cap.h);
        put('Г',ge,cap.straight,open*.6);
        put('г',small(ge),low.straight,open*.5);
        for (char c:new char[]{'Г','г'}) {
            var g=drawn.get(c);
            var z=c=='Г'?cap:low;
            double end=box(g.shape).getMaxX();
            drawn.put(c=='Г'?'Ґ':'ґ',new Glyph(join(g.shape,rect(end-z.s*.94,z.h-1,end,z.h*1.17)),g.advance+open*.6));
        }
        put('Д',de(cap),open*.8,open*.8);
        put('д',de(low),open*.7,open*.7);
        put('Ж',zhe(),open*.5,open*.5);
        put('ж',small(zhe()),open*.4,open*.4);
        both('З','з',ze(),true,true);
        both('И','и',mirror(glyph('N')),false,false);
        marked('Й','И','Ğ','G');
        marked('й','и','ğ','g');
        put('Л',el(cap),open*.6,cap.straight);
        put('л',el(low),open*.5,low.straight);
        put('П',pe(cap),cap.straight,cap.straight);
        put('п',pe(low),low.straight,low.straight);
        put('У',u(cap),open*.5,open*.5);
        var o=box(glyph('O'));
        double wide=o.getWidth()*1.08;
        put('Ф',join(ring('O',0,cap.h*.5,wide,cap.h*.78),rect(-cap.s*.5,0,cap.s*.5,cap.h)),cap.round,cap.round);
        o=box(glyph('o'));
        put('ф',join(ring('o',0,o.getCenterY(),o.getWidth()*1.24,o.getHeight()),rect(-low.s*.5,box(glyph('p')).getMinY(),low.s*.5,box(glyph('b')).getMaxY())),low.round*1.25,low.round*1.25);
        put('Ц',tse(cap),cap.straight,open*.8);
        put('ц',tse(low),low.straight,open*.7);
        put('Ч',che(cap,.60),cap.straight*.9,cap.straight);
        put('ч',che(low,.64),low.straight*.9,low.straight);
        put('Ш',sha(cap,false),cap.straight,cap.straight);
        put('ш',sha(low,false),low.straight,low.straight);
        put('Щ',sha(cap,true),cap.straight,open*.8);
        put('щ',sha(low,true),low.straight,open*.7);
        put('Ъ',hard(),open*.6,cap.round);
        put('ъ',small(hard()),open*.5,low.round);
        both('Ы','ы',yeru(),false,false);
        both('Ь','ь',soft(),false,true);
        both('Є','є',ye(),true,true);
        both('Э','э',mirror(ye()),true,true);
        put('Ю',yu(cap,'O'),cap.straight,cap.round);
        put('ю',yu(low,'o'),low.straight,low.round);
        var r=box(glyph('R'));
        double after=advance('R')-r.getMaxX();
        put('Я',mirror(glyph('R')),after,cap.straight);
        put('я',small(mirror(glyph('R'))),after*.8,low.straight);
        drawn.remove('\u0001');
    }

    // ---- The file ----
    static final class Outline {
        final List<List<int[]>> parts=new ArrayList<>();
        Outline(Area a) {
            double x=0,y=0;
            for (var i=a.getPathIterator(null);!i.isDone();i.next()) {
                double[] p=new double[6];
                switch (i.currentSegment(p)) {
                    case PathIterator.SEG_MOVETO -> {
                        parts.add(new ArrayList<>());
                        add(p[0],p[1],1);
                        x=p[0];
                        y=p[1];
                    }
                    case PathIterator.SEG_LINETO -> {
                        add(p[0],p[1],1);
                        x=p[0];
                        y=p[1];
                    }
                    case PathIterator.SEG_QUADTO -> {
                        add(p[0],p[1],0);
                        add(p[2],p[3],1);
                        x=p[2];
                        y=p[3];
                    }
                    case PathIterator.SEG_CUBICTO -> {
                        // Three parabolas are closer to it than a unit of the font.
                        double[] q={x,y,p[0],p[1],p[2],p[3],p[4],p[5]};
                        for (int n=0;n<3;n++) {
                            double t0=n/3.,t1=(n+1)/3.;
                            double[] a0=at(q,t0),a1=at(q,t1);
                            add((a0[0]+a0[2]*(t1-t0)*.5+a1[0]-a1[2]*(t1-t0)*.5)*.5,(a0[1]+a0[3]*(t1-t0)*.5+a1[1]-a1[3]*(t1-t0)*.5)*.5,0);
                            add(a1[0],a1[1],1);
                        }
                        x=p[4];
                        y=p[5];
                    }
                    default -> {}
                }
            }
            for (var part:parts) {
                var f=part.getFirst();
                var l=part.getLast();
                if (part.size()>1 && f[0]==l[0] && f[1]==l[1] && l[2]==1) part.removeLast();
            }
            parts.removeIf(part->part.size()<3);
        }
        private static double[] at(double[] q,double t) {
            double u=1-t,a=u*u*u,b=3*u*u*t,c=3*u*t*t,d=t*t*t,e=3*u*u,f=6*u*t,g=3*t*t;
            return new double[]{a*q[0]+b*q[2]+c*q[4]+d*q[6],a*q[1]+b*q[3]+c*q[5]+d*q[7],
                    e*(q[2]-q[0])+f*(q[4]-q[2])+g*(q[6]-q[4]),e*(q[3]-q[1])+f*(q[5]-q[3])+g*(q[7]-q[5])};
        }
        private void add(double x,double y,int on) {
            var part=parts.getLast();
            int[] p={(int)Math.round(x),(int)Math.round(y),on};
            if (!part.isEmpty() && on==1 && part.getLast()[2]==1 && part.getLast()[0]==p[0] && part.getLast()[1]==p[1]) return;
            part.add(p);
        }
        int points() { return parts.stream().mapToInt(List::size).sum(); }
        byte[] bytes() throws Exception {
            var bytes=new ByteArrayOutputStream();
            var out=new DataOutputStream(bytes);
            int x0=Integer.MAX_VALUE,y0=x0,x1=Integer.MIN_VALUE,y1=x1;
            for (var part:parts) for (int[] p:part) {
                x0=Math.min(x0,p[0]);
                y0=Math.min(y0,p[1]);
                x1=Math.max(x1,p[0]);
                y1=Math.max(y1,p[1]);
            }
            out.writeShort(parts.size());
            for (int v:new int[]{x0,y0,x1,y1}) out.writeShort(v);
            int end=-1;
            for (var part:parts) out.writeShort(end+=part.size());
            out.writeShort(0);
            for (var part:parts) for (int[] p:part) out.writeByte(p[2]);
            for (int axis=0;axis<2;axis++) {
                int last=0;
                for (var part:parts) for (int[] p:part) {
                    out.writeShort(p[axis]-last);
                    last=p[axis];
                }
            }
            while (bytes.size()%4!=0) out.writeByte(0);
            return bytes.toByteArray();
        }
    }
    static int u16(ByteBuffer b,int at) { return b.getShort(at)&0xffff; }

    public static void main(String[] args) throws Exception {
        byte[] file=Files.readAllBytes(Path.of(args[0]));
        var in=ByteBuffer.wrap(file);
        var tables=new TreeMap<String,byte[]>();
        for (int i=0,n=u16(in,4);i<n;i++) {
            int at=12+16*i;
            String tag=new String(file,at,4,"ISO-8859-1");
            int from=in.getInt(at+8);
            tables.put(tag,Arrays.copyOfRange(file,from,from+in.getInt(at+12)));
        }
        for (String gone:List.of("DSIG","hdmx","VDMX","LTSH")) tables.remove(gone);
        var head=ByteBuffer.wrap(tables.get("head"));
        if (u16(head,18)!=EM) throw new IllegalStateException("Not 1000 units");
        font=Font.createFont(Font.TRUETYPE_FONT,new File(args[0])).deriveFont((float)EM);
        if (font.canDisplay('Ж')) throw new IllegalStateException("This one has Cyrillic letters already");
        draw();

        // The map of the letters.
        var map=new TreeMap<Integer,Integer>();
        var cmap=ByteBuffer.wrap(tables.get("cmap"));
        for (int i=0;i<u16(cmap,2);i++) {
            int sub=cmap.getInt(4+8*i+4);
            if (u16(cmap,sub)!=4) continue;
            int n=u16(cmap,sub+6)/2,ends=sub+14,starts=ends+2*n+2,deltas=starts+2*n,ranges=deltas+2*n;
            for (int k=0;k<n;k++) for (int c=u16(cmap,starts+2*k);c<=u16(cmap,ends+2*k) && c<0xffff;c++) {
                int range=u16(cmap,ranges+2*k),id=range==0?c:u16(cmap,ranges+2*k+range+2*(c-u16(cmap,starts+2*k)));
                if (id!=0) id=id+u16(cmap,deltas+2*k)&0xffff;
                if (id!=0) map.put(c,id);
            }
        }
        var maxp=ByteBuffer.wrap(tables.get("maxp"));
        int old=u16(maxp,4),count=old+drawn.size();
        var glyf=new ByteArrayOutputStream();
        glyf.write(tables.get("glyf"));
        while (glyf.size()%4!=0) glyf.write(0);
        var loca=new ByteArrayOutputStream();
        var where=new DataOutputStream(loca);
        var before=ByteBuffer.wrap(tables.get("loca"));
        boolean wide=u16(head,50)==1;
        for (int i=0;i<old;i++) where.writeInt(wide?before.getInt(4*i):2*u16(before,2*i));
        var hhea=ByteBuffer.wrap(tables.get("hhea"));
        var hmtx=ByteBuffer.wrap(tables.get("hmtx"));
        int full=u16(hhea,34);
        var sides=new ByteArrayOutputStream();
        var side=new DataOutputStream(sides);
        for (int i=0;i<old;i++) {
            side.writeShort(u16(hmtx,4*Math.min(i,full-1)));
            side.writeShort(i<full?u16(hmtx,4*i+2):u16(hmtx,4*full+2*(i-full)));
        }
        // An empty last glyph leaves its end behind it.
        int next=old,most=u16(maxp,6),parts=u16(maxp,8);
        for (var e:drawn.entrySet()) {
            var outline=new Outline(e.getValue().shape);
            where.writeInt(glyf.size());
            glyf.write(outline.bytes());
            side.writeShort((int)Math.round(e.getValue().advance));
            side.writeShort((int)Math.round(box(e.getValue().shape).getMinX()));
            most=Math.max(most,outline.points());
            parts=Math.max(parts,outline.parts.size());
            map.put((int)e.getKey(),next++);
        }
        where.writeInt(glyf.size());
        for (var e:same.entrySet()) map.put((int)e.getKey(),map.get((int)e.getValue()));
        maxp.putShort(4,(short)count).putShort(6,(short)most).putShort(8,(short)parts);
        head.putShort(50,(short)1).putInt(8,0);
        hhea.putShort(34,(short)count);
        tables.put("glyf",glyf.toByteArray());
        tables.put("loca",loca.toByteArray());
        tables.put("hmtx",sides.toByteArray());
        tables.put("cmap",cmap(map));
        // The names of the glyphs are not needed.
        var post=Arrays.copyOf(tables.get("post"),32);
        ByteBuffer.wrap(post).putInt(0,0x00030000);
        tables.put("post",post);
        var os2=ByteBuffer.wrap(tables.get("OS/2"));
        os2.putInt(42,os2.getInt(42)|1<<9);

        int offset=12+16*tables.size();
        var all=new ByteArrayOutputStream();
        var out=new DataOutputStream(all);
        int n=tables.size(),power=Integer.highestOneBit(n);
        out.writeInt(0x00010000);
        out.writeShort(n);
        out.writeShort(16*power);
        out.writeShort(Integer.numberOfTrailingZeros(power));
        out.writeShort(16*(n-power));
        for (var e:tables.entrySet()) {
            out.writeBytes(e.getKey());
            out.writeInt(sum(e.getValue()));
            out.writeInt(offset);
            out.writeInt(e.getValue().length);
            offset+=e.getValue().length+3&~3;
        }
        int headAt=0;
        for (var e:tables.entrySet()) {
            if (e.getKey().equals("head")) headAt=all.size();
            out.write(e.getValue());
            while (all.size()%4!=0) out.writeByte(0);
        }
        byte[] done=all.toByteArray();
        ByteBuffer.wrap(done).putInt(headAt+8,0xB1B0AFBA-sum(done));
        Files.write(Path.of(args[1]),done);
        System.out.println(args[1]+": "+drawn.size()+" new letters, "+same.size()+" shared, "+done.length+" bytes");
    }
    static int sum(byte[] data) {
        int sum=0;
        for (int i=0;i<data.length;i++) sum+=(data[i]&255)<<24-8*(i%4);
        return sum;
    }
    static byte[] cmap(TreeMap<Integer,Integer> map) throws Exception {
        var runs=new ArrayList<int[]>();
        for (var e:map.entrySet()) {
            int c=e.getKey(),id=e.getValue();
            if (!runs.isEmpty() && runs.getLast()[1]==c-1 && runs.getLast()[2]==(id-c&0xffff)) runs.getLast()[1]=c;
            else runs.add(new int[]{c,c,id-c&0xffff});
        }
        runs.add(new int[]{0xffff,0xffff,1});
        int n=runs.size(),power=Integer.highestOneBit(n);
        var bytes=new ByteArrayOutputStream();
        var out=new DataOutputStream(bytes);
        out.writeShort(0);
        out.writeShort(2);
        for (int platform:new int[]{0,3}) {
            out.writeShort(platform);
            out.writeShort(platform==0?3:1);
            out.writeInt(20);
        }
        out.writeShort(4);
        out.writeShort(16+8*n);
        out.writeShort(0);
        out.writeShort(2*n);
        out.writeShort(2*power);
        out.writeShort(Integer.numberOfTrailingZeros(power));
        out.writeShort(2*(n-power));
        for (int[] r:runs) out.writeShort(r[1]);
        out.writeShort(0);
        for (int[] r:runs) out.writeShort(r[0]);
        for (int[] r:runs) out.writeShort(r[2]);
        for (int[] r:runs) out.writeShort(0);
        return bytes.toByteArray();
    }
}
