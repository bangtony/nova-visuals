package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;

/** The pictures of the Friends page. FriendsAtlas paints each of them once, on the artwork thread. */
final class FriendsArt {
    private FriendsArt() {}

    /** Fills a square of this size. */
    static void picture(Graphics2D g,int kind,String name,float size) {
        switch(kind) {
            case FriendsAtlas.FACE -> portrait(g,name,size);
            case FriendsAtlas.GOOGLE -> google(g,size);
            case FriendsAtlas.WORLD -> world(g,name,size);
            default -> microsoft(g,size);
        }
    }
    /** The picture of a world or a server that a friend has sent, in Base64. Its own pixels stay as they are. */
    private static void world(Graphics2D g,String data,float size) {
        BufferedImage image;
        try { image=Lobby.decode(Base64.getDecoder().decode(data),2*Lobby.ICON); }
        catch (IOException | IllegalArgumentException e) { return; }
        if (image==null) return;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setPaint(new TexturePaint(large(image),new Rectangle2D.Float(0,0,size,size)));
        g.fill(new RoundRectangle2D.Float(0,0,size,size,.3f*size,.3f*size));
    }
    /** Soft between the pixels instead of large squares. */
    private static BufferedImage large(BufferedImage image) {
        var out=new BufferedImage(256,256,BufferedImage.TYPE_INT_RGB);
        var g=out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(image,0,0,256,256,null);
        g.dispose();
        return out;
    }
    private static int shade(int color,double f) {
        int r=(int)Math.min(255,(color>>16&255)*f),g=(int)Math.min(255,(color>>8&255)*f),b=(int)Math.min(255,(color&255)*f);
        return r<<16|g<<8|b;
    }
    /** A block head that always belongs to the same nickname. It does not come from a Minecraft account. */
    private static void portrait(Graphics2D g,String name,float size) {
        int id=name.toLowerCase(Locale.ROOT).hashCode()&0x7fffffff;
        int hair=HAIR[id%HAIR.length],skin=SKIN[(id/13)%SKIN.length],eye=EYES[(id/41)%EYES.length];
        g.translate(size*.5,size*.5);
        double scale=size/11.3;
        g.scale(scale,scale);
        g.translate(-5.5,-3.7);
        var tilt=g.getTransform();
        g.shear(0,.14);
        // Paint the skin as one face to keep seams out of the sheared pixel grid.
        var pixels=new BufferedImage(8,8,BufferedImage.TYPE_INT_RGB);
        for (int i=0;i<8;i++) for (int j=0;j<8;j++) {
            int c=skin;
            if (j<2 || j==2 && ((id>>i)&1)!=0 || (i==0 || i==7) && j==3) c=hair;
            else if (j==4 && (i==1 || i==6)) c=0xfff6ed;
            else if (j==4 && (i==2 || i==5)) c=eye;
            else if (j==6 && (i==3 || i==4)) c=shade(skin,.68);
            else if (j==5 && (i==1 || i==6)) c=shade(skin,.88);
            pixels.setRGB(i,j,shade(c,1-.025*((i*29+j*17+id)&3)));
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(pixels,0,0,null);
        g.setTransform(tilt);
        g.translate(8,1.12);
        g.shear(0,-.55);
        box(g,shade(hair,.6),0,0,3,8);
        box(g,shade(skin,.7),0,4,2,4);
        g.setTransform(tilt);
        g.transform(new AffineTransform(1,.14,-.75,.4125,3,-1.65));
        box(g,shade(hair,1.24),0,0,8,4);
        box(g,shade(hair,1.36),2,1,4,1);
    }
    private static void box(Graphics2D g,int rgb,double x,double y,double w,double h) {
        g.setColor(new Color(rgb));
        g.fill(new Rectangle2D.Double(x,y,w,h));
    }
    private static final int[] HAIR={0x573d33,0xc97c37,0x432c48,0x43558a,0x8a4b36,0xd69a9c,0xc2a966,0x3d3234};
    private static final int[] SKIN={0xefba91,0xf3cdae,0xbf7950,0xd79371,0xffd8bc};
    private static final int[] EYES={0x245089,0x327456,0x664098,0x493043};

    // Both marks have the colors and the proportions of their owners.
    private static void google(Graphics2D g,float size) {
        g.scale(size/54,size/54);
        g.setStroke(new BasicStroke(10.6f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
        int[] colors={0xea4335,0xfbbc05,0x34a853,0x4285f4};
        double[][] arcs={{43,117},{159,46},{204,105},{308,52}};
        for (int i=0;i<4;i++) {
            g.setColor(new Color(colors[i]));
            g.draw(new Arc2D.Double(5.3,5.3,43.4,43.4,arcs[i][0],arcs[i][1],Arc2D.OPEN));
        }
        box(g,0x4285f4,27,21.7,27,10.6);
    }
    private static void microsoft(Graphics2D g,float size) {
        int[] colors={0xf35325,0x81bc06,0x05a6f0,0xffba08};
        g.scale(size/54,size/54);
        for (int i=0;i<4;i++) box(g,colors[i],i%2*28.5,i/2*28.5,25.5,25.5);
    }
}
