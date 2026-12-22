package nova.visuals;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

/** CPU reference for headless preview checks. The game uses RevealSlice. */
final class ThemePreview {
    private final BufferedImage original;
    private final TexturePaint reveal;
    private final boolean startedLight;
    ThemePreview(BufferedImage canvas, Appearance before, int page, Toggle[] toggles) {
        int w=canvas.getWidth(), h=canvas.getHeight();
        startedLight = before.light();
        original = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var target = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        snapshot(original,page,before,toggles);
        snapshot(target,page,before.withLight(!startedLight),toggles);
        reveal = new TexturePaint(target,new Rectangle(0,0,w,h));
    }

    private static void snapshot(BufferedImage image,int page,Appearance style,Toggle[] toggles) {
        Menu.paintBase(image,page,-1,style);
        if (page!=Menu.VISUALS) return;
        var g=image.createGraphics();
        g.scale((double)image.getWidth()/Menu.WIDTH,(double)image.getHeight()/Menu.HEIGHT);
        for (int i=0;i<toggles.length;i++)
            toggles[i].draw(g,Menu.switchX(i),Menu.cellY(i)+Menu.SWITCH_Y,1,style);
        g.dispose();
    }

    void paint(BufferedImage canvas,double t) {
        Graphics2D g = canvas.createGraphics();
        try {
            g.setComposite(AlphaComposite.Src);
            g.drawImage(original,0,0,null);
            double scale = (double)canvas.getWidth()/Menu.WIDTH;
            double x = Menu.THEME_X*scale, y = Menu.THEME_Y*(double)canvas.getHeight()/Menu.HEIGHT;
            double r = (Math.hypot(x,canvas.getHeight()-y)+1)*ThemeTransition.radiusFraction(t);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(reveal);
            g.fill(new Ellipse2D.Double(x-r,y-r,2*r,2*r));
        } finally {
            g.dispose();
        }
        Menu.paintIcon(canvas,startedLight?1-t:t);
    }
}


