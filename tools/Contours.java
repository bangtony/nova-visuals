package nova.visuals;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/** Render antialiased graphite contours on a neutral black background. */
public final class Contours {
    private static final int W = 1605, H = 1269;
    private static final int BASE = 0x08, LINE = 0x23;

    private static double elevation(double x, double y) {
        double u = x + 38*sin(y/143+x/204) + 17*cos(y/89-x/118);
        double v = y + 47*cos(x/162-y/205) + 19*sin(x/85+y/111);
        return 2.85*cos(u/104+v/305) + 2.1*sin(v/151-u/316)
             + 0.8*cos(u/91-v/120) + 0.4*sin(v/67+u/115);
    }

    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        double[][] field = new double[H+2][W+2];
        for (int y=0; y<H+2; y++) {
            for (int x=0; x<W+2; x++) field[y][x] = elevation(x,y);
        }
        for (int y=1; y<=H; y++) {
            for (int x=1; x<=W; x++) {
                double h = field[y][x];
                double dx = field[y][x+1]-field[y][x-1];
                double dy = field[y+1][x]-field[y-1][x];
                // Normalize by local slope to keep line widths even on steep flanks.
                double distance = 2*abs(h-rint(h))/max(0.0001,hypot(dx,dy));
                double line = clamp(1.6-distance,0.0,1.0);
                int shade = (int)round(BASE + (LINE-BASE)*line);
                image.setRGB(x-1,y-1,shade*0x010101);
            }
        }
        ImageIO.write(image,"png",new File(args[0]));
    }
}

