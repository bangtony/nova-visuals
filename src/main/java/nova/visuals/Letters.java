package nova.visuals;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;

/**
 * The texts of a painting, letter by letter. Every letter gets a cell on a sheet of its own, painted in exactly the same pixels as in the
 * painting, so that it can take the place of the painted one without being noticed.
 */
final class Letters {
    /** A text with the start of its base line in pixels of its painting. */
    record Line(String text,Font font,double scale,double x,double y,int ink) {}
    static final Line[] NONE={};

    static Line line(Graphics2D g,String text,float x,float y) {
        var t=g.getTransform();
        return new Line(text,g.getFont(),t.getScaleX(),x*t.getScaleX()+t.getTranslateX(),y*t.getScaleY()+t.getTranslateY(),g.getColor().getRGB());
    }

    /** One letter: its cell on the sheet, and where the corner of the cell belongs, in pixels of the painting. */
    record Letter(int u,int v,int w,int h,int x,int y,int line) {}

    /** Free pixels around a letter, for its glow. */
    static final int PAD=8;
    private static final int WIDTH=2048;
    private int at,top,row;
    private final ArrayList<Line> lines=new ArrayList<>();
    final ArrayList<Letter> letters=new ArrayList<>();

    /** Finds the cells for the letters of a text. The number of the text stays with them. */
    void add(Line line,int number) {
        var context=context(line);
        var glyphs=line.font.createGlyphVector(context,line.text);
        for (int i=0;i<glyphs.getNumGlyphs();i++) {
            var place=glyphs.getGlyphPosition(i);
            var bounds=glyphs.getGlyphVisualBounds(i).getBounds2D();
            if (bounds.isEmpty()) continue;
            double x=line.x+bounds.getX()*line.scale,y=line.y+bounds.getY()*line.scale;
            int left=(int)Math.floor(x)-PAD-1,high=(int)Math.floor(y)-PAD-1;
            int w=(int)Math.ceil(x+bounds.getWidth()*line.scale)+PAD+1-left,h=(int)Math.ceil(y+bounds.getHeight()*line.scale)+PAD+1-high;
            if (at+w>WIDTH) {
                at=0;
                top+=row;
                row=0;
            }
            letters.add(new Letter(at,top,w,h,left,high,number));
            glyphsAt.add(new double[]{line.x+place.getX()*line.scale,line.y+place.getY()*line.scale});
            codes.add(line.font.createGlyphVector(context,new int[]{glyphs.getGlyphCode(i)}));
            lines.add(line);
            at+=w;
            row=Math.max(row,h);
        }
    }
    private final ArrayList<double[]> glyphsAt=new ArrayList<>();
    private final ArrayList<java.awt.font.GlyphVector> codes=new ArrayList<>();
    private static FontRenderContext context(Line line) {
        return new FontRenderContext(AffineTransform.getScaleInstance(line.scale,line.scale),RenderingHints.VALUE_TEXT_ANTIALIAS_ON,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    int height() { return top+row; }
    int width() { return WIDTH; }
    /** A cell for a drawing of the caller. */
    int[] cell(int size) {
        if (at+size>WIDTH) {
            at=0;
            top+=row;
            row=0;
        }
        var cell=new int[]{at,top};
        at+=size;
        row=Math.max(row,size);
        return cell;
    }
    BufferedImage paint() {
        var image=new BufferedImage(WIDTH,Math.max(1,height()),BufferedImage.TYPE_INT_ARGB_PRE);
        var g=image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            for (int i=0;i<letters.size();i++) {
                var letter=letters.get(i);
                var line=lines.get(i);
                // Whole pixels between the painting and the sheet, so the letter is cut in the same way.
                g.setTransform(new AffineTransform(line.scale,0,0,line.scale,letter.u-letter.x,letter.v-letter.y));
                g.setColor(new java.awt.Color(line.ink,true));
                var from=glyphsAt.get(i);
                g.drawGlyphVector(codes.get(i),(float)(from[0]/line.scale),(float)(from[1]/line.scale));
            }
        } finally { g.dispose(); }
        return image;
    }

}
