package nova.visuals;

import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Compare the search pulse to the card silhouette at several raster densities. */
public final class SearchHighlightTest {
    public static void main(String[] args) {
        for (double scale:new double[]{.5,.7,1,1.5}) {
            int w=(int)Math.round(Menu.CELL_W*scale), h=(int)Math.round(Menu.CELL_H*scale);
            var mask=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            Menu.paintResultHighlight(mask,Menu.CELL_W,Menu.CELL_H);
            var card=new RoundRectangle2D.Double(9,12,Menu.CELL_W-18,Menu.CELL_H-24,46,46);
            double dx=(double)Menu.CELL_W/w, dy=(double)Menu.CELL_H/h;
            for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
                int alpha=mask.getRGB(x,y)>>>24;
                if (alpha>0 && !card.intersects(x*dx,y*dy,dx,dy))
                    throw new AssertionError("Outside card at "+x+","+y+" scale "+scale);
                if (alpha==0 && card.contains(x*dx,y*dy,dx,dy))
                    throw new AssertionError("Gap at "+x+","+y+" scale "+scale);
            }
        }
        System.out.println("Search highlight fits all four scales");
    }
}
