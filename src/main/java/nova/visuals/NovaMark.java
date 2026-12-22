package nova.visuals;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/** Pixel grid for the Nova ring. The orbit advances two cells per row. */
final class NovaMark {
    private static final String[] CELLS = {
        "............######..............",
        "..........##########............",
        ".........############........@@@",
        "........#####....#####..##@@@@@.",
        ".......####........#####@@@@@...",
        ".......###..........##@@@@@.....",
        "......####..........@@@@@.......",
        "......###.........@@@@@#........",
        "......###.......@@@@@###........",
        "......###.....@@@@@..###........",
        "......###...@@@@@....###........",
        ".....#####@@@@@.....####........",
        "....####@@@@@.......###.........",
        "...###@@@@@........####.........",
        "..##@@@@@........#####..........",
        ".@@@@@@....##########...........",
        "@@@@......##########............",
        "............######.............."
    };
    private static final Path2D RING = shape(false);
    private static final Path2D ORBIT = shape(true);

    private static Path2D shape(boolean orbit) {
        Path2D path = new Path2D.Double();
        for (int y=0;y<CELLS.length;y++) {
            String row = CELLS[y];
            if (row.length()!=32) throw new IllegalStateException("Invalid Nova logo row");
            for (int x=0;x<32;x++) {
                char cell = row.charAt(x);
                if (orbit ? cell=='@' : cell!='.')
                    path.append(new Rectangle2D.Double(x,y,1,1),false);
            }
        }
        return path;
    }

    static void draw(Graphics2D parent, double cx, double cy, double width, boolean light) {
        Graphics2D g = (Graphics2D)parent.create();
        try {
            g.translate(cx,cy);
            g.scale(width/32,width/32);
            g.translate(-16,-9);
            g.setPaint(new GradientPaint(11,0,new Color(light?0x8444da:0xf3e5ff),
                    19,18,new Color(light?0x5225ad:0x9f51f8)));
            g.fill(RING);
            g.setPaint(new GradientPaint(2,16,new Color(light?0x7431c9:0xdab0ff),
                    28,3,new Color(light?0xad62f2:0xfff7ff)));
            g.fill(ORBIT);
        } finally {
            g.dispose();
        }
    }
}

