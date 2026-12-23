package nova.visuals;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/** Outline symbols rendered into the same cached layer as their labels. */
enum MenuIcon {
    MINIMAP, MAP_ZOOM, MAP_ROTATE, GLOBE, BRUSH, KEYBOARD, RESET,
    CLOCK, RAIN, FOG, SUN, SPARKLES, LEAF, SLIDERS, NEBULA,
    EXPAND, DROPPER, KEY, HUD, TARGET, MOVE, ARMOR, INVENTORY, PERSON, SWORDS, POTION, PLAYERS, TRAILS, AURAS, HANDS, BLOCK, ARROWS, JUMP_PULSE, CONSTELLATIONS, SHATTER, PEARL, WINGS, DEMON_WINGS, BAT,
    BELL, WATERMARK, SMOOTH, NAMETAG, CROSSHAIR, WEATHER, KNIFE,
    LOGO, TITLE, PING, GAUGE, PIN, SPEED, HEART, SWITCH, CORNER, DOT, RING, PULSE, HOTBAR, CHAT, WALK, SPEAKER, OPEN, CLOSE, TAB, CURSOR, SWITCH_OFF, STUDIO, TURNTABLE, FLIP;

    void draw(Graphics2D target,int cx,int cy,int size,int ink) { draw(target,cx,cy,(double)size,ink); }
    void draw(Graphics2D target,double cx,double cy,double size,int ink) {
        Graphics2D g=(Graphics2D)target.create();
        try {
            g.translate(cx,cy);
            g.scale(size/24.0,size/24.0);
            g.translate(-12,-12);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            g.setStroke(new BasicStroke(1.85f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(new Color(ink));
            symbol(g);
        } finally {
            g.dispose();
        }
    }

    private void symbol(Graphics2D g) {
        var p=new Path2D.Double();
        switch (this) {
            case BELL -> {
                p.moveTo(3.5,17);
                p.curveTo(6.5,14.5,5.5,12,5.8,9);
                p.curveTo(6.2,1,17.8,1,18.2,9);
                p.curveTo(18.5,12,17.5,14.5,20.5,17);
                p.closePath();
                p.moveTo(9.3,20);
                p.quadTo(12,23.4,14.7,20);
            }
            case STUDIO -> {
                // A hanger and a sparkle.
                p.moveTo(6.9,8.2);
                p.curveTo(6.6,3.7,12.7,3.7,12.5,7.9);
                p.curveTo(12.4,10,9.9,10.2,9.9,12.6);
                p.lineTo(18.1,17.7);
                p.curveTo(20,18.9,19.2,21.4,17,21.4);
                p.lineTo(2.8,21.4);
                p.curveTo(.6,21.4,-.2,18.9,1.7,17.7);
                p.lineTo(9.9,12.6);
                p.moveTo(18.8,1.6);
                p.quadTo(19.3,5.8,23.3,6.3);
                p.quadTo(19.3,6.8,18.8,11);
                p.quadTo(18.3,6.8,14.9,6.3);
                p.quadTo(18.3,5.8,18.8,1.6);
                p.closePath();
            }
            case TURNTABLE -> {
                // A disc with an arrow around its edge.
                g.draw(new java.awt.geom.Ellipse2D.Double(8.2,9.2,7.6,3.8));
                p.moveTo(6.2,17.3);
                p.curveTo(-1.6,14.8,1,4.8,12,4.8);
                p.curveTo(23,4.8,25.6,14.8,17.6,17.4);
                p.quadTo(15.6,18,13,18.1);
                p.moveTo(16.2,14.8);
                p.lineTo(12.6,18.1);
                p.lineTo(16.2,21.4);
            }
            case FLIP -> {
                // Two sides of one figure.
                p.moveTo(12,2.4);
                p.lineTo(12,5.2);
                p.moveTo(12,9);
                p.lineTo(12,11.8);
                p.moveTo(12,15.6);
                p.lineTo(12,18.4);
                p.moveTo(12,21.4);
                p.lineTo(12,21.6);
                p.moveTo(8.2,5.6);
                p.lineTo(8.2,18.4);
                p.lineTo(1.8,18.4);
                p.closePath();
                p.moveTo(15.8,5.6);
                p.lineTo(15.8,18.4);
                p.lineTo(22.2,18.4);
                p.closePath();
            }
            case WINGS -> {
                for (int side=-1;side<2;side+=2) {
                    p.moveTo(12+1.5*side,9.6);
                    p.curveTo(12+2.7*side,5.6,12+6*side,3.4,12+10.6*side,3.2);
                    p.quadTo(12+10.9*side,8,12+7.6*side,10.2);
                    p.quadTo(12+8*side,14,12+4.8*side,14.9);
                    p.quadTo(12+4.6*side,18.6,12+1.5*side,20.4);
                    p.closePath();
                    p.moveTo(12+7.6*side,10.2);
                    p.lineTo(12+4.6*side,10.4);
                }
            }
            case DEMON_WINGS -> {
                for (int side=-1;side<2;side+=2) {
                    p.moveTo(12+1.6*side,19.6);
                    p.lineTo(12+1.6*side,13.4);
                    p.lineTo(12+4.4*side,6.4);
                    p.lineTo(12+4*side,3.4);
                    p.moveTo(12+4.4*side,6.4);
                    p.lineTo(12+10.7*side,5.2);
                    p.quadTo(12+8.6*side,8.6,12+10.2*side,12.2);
                    p.quadTo(12+6.8*side,12.8,12+6.9*side,18);
                    p.quadTo(12+4.6*side,15.4,12+1.6*side,19.6);
                }
            }
            case BAT -> {
                for (int side=-1;side<2;side+=2) {
                    p.moveTo(12,7);
                    p.lineTo(12+1.9*side,3.6);
                    p.lineTo(12+2.7*side,8.8);
                    p.quadTo(12+5.6*side,9.4,12+7.4*side,4.6);
                    p.quadTo(12+11.2*side,8.6,12+11*side,16.8);
                    p.quadTo(12+8.4*side,13.2,12+5.6*side,16.6);
                    p.quadTo(12+3.6*side,14.6,12,21);
                }
            }
            case WATERMARK -> {
                // A status capsule with a mark and two values.
                g.draw(new java.awt.geom.RoundRectangle2D.Double(1.2,6,21.6,12,8,8));
                g.fill(new java.awt.geom.Ellipse2D.Double(4.6,9.8,4.4,4.4));
                g.drawLine(12,12,14,12);
                g.drawLine(17,12,19,12);
            }
            case SMOOTH -> {
                // An easing curve between two points.
                p.moveTo(4.5,19);
                p.curveTo(14,19,10,5,19.5,5);
                g.fill(new java.awt.geom.Ellipse2D.Double(1.6,16.4,5.2,5.2));
                g.fill(new java.awt.geom.Ellipse2D.Double(17.2,2.4,5.2,5.2));
            }
            case NAMETAG -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(1.5,1.8,21,9,6,6));
                g.drawLine(6,6,18,6);
                g.draw(new java.awt.geom.Ellipse2D.Double(9.2,13,5.6,5));
                p.moveTo(6,22.4);
                p.quadTo(7,20.2,12,20.2);
                p.quadTo(17,20.2,18,22.4);
            }
            case CROSSHAIR -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,8);
                    g.rotate(Math.PI/2,12,12);
                }
                g.fill(new java.awt.geom.Ellipse2D.Double(10.4,10.4,3.2,3.2));
            }
            case WEATHER -> {
                p.moveTo(8,20.5);
                p.curveTo(1.5,20.5,1.5,13,7.5,13);
                p.curveTo(9,7.5,17,8.5,17,13.5);
                p.curveTo(22.5,13.3,22.5,20.5,17,20.5);
                p.closePath();
                g.draw(new java.awt.geom.Arc2D.Double(11.5,3.6,8,8,-50,190,java.awt.geom.Arc2D.OPEN));
                p.moveTo(15.2,.9); p.lineTo(15.2,1.3);
                p.moveTo(21.4,3.2); p.lineTo(21.2,3.4);
                p.moveTo(9.2,3.2); p.lineTo(9.5,3.5);
            }
            case KNIFE -> {
                p.moveTo(9.5,14.5);
                p.lineTo(18,3.5);
                p.quadTo(22.5,1.5,20.5,6);
                p.lineTo(12.5,17.5);
                p.closePath();
                p.moveTo(6.5,12.5); p.lineTo(14.5,19.5);
                p.moveTo(8.6,16.6); p.lineTo(3.5,21.8);
            }
            case LOGO -> {
                // The ring and the orbit of the Nova mark.
                g.draw(new java.awt.geom.Ellipse2D.Double(5.6,5.6,12.8,12.8));
                p.moveTo(1.4,19.4);
                p.curveTo(3.5,21.5,20.5,9.5,22.6,4.6);
            }
            case TITLE -> {
                p.moveTo(4,7.5); p.lineTo(4,4); p.lineTo(20,4); p.lineTo(20,7.5);
                p.moveTo(12,4); p.lineTo(12,20);
                p.moveTo(8.5,20); p.lineTo(15.5,20);
            }
            case PING -> {
                p.moveTo(4,20); p.lineTo(4,16.5);
                p.moveTo(9.3,20); p.lineTo(9.3,12.5);
                p.moveTo(14.7,20); p.lineTo(14.7,8.5);
                p.moveTo(20,20); p.lineTo(20,4);
            }
            case GAUGE -> {
                g.draw(new java.awt.geom.Arc2D.Double(2,4,20,20,-20,220,java.awt.geom.Arc2D.OPEN));
                p.moveTo(12,14); p.lineTo(16.4,9.2);
                g.fill(new java.awt.geom.Ellipse2D.Double(10.2,12.2,3.6,3.6));
            }
            case PIN -> {
                p.moveTo(12,22);
                p.curveTo(6,15.5,4.4,13,4.4,9.6);
                p.curveTo(4.4,-.6,19.6,-.6,19.6,9.6);
                p.curveTo(19.6,13,18,15.5,12,22);
                p.closePath();
                g.draw(new java.awt.geom.Ellipse2D.Double(9.2,6.6,5.6,5.6));
            }
            case SPEED -> {
                p.moveTo(13.5,1.8); p.lineTo(4.5,13.5); p.lineTo(11,13.5);
                p.lineTo(10,22.2); p.lineTo(19.5,10); p.lineTo(12.8,10); p.closePath();
            }
            case HEART -> {
                p.moveTo(12,21);
                p.curveTo(4.5,15.2,2,12,2,8.4);
                p.curveTo(2,2.4,9.6,1.6,12,7);
                p.curveTo(14.4,1.6,22,2.4,22,8.4);
                p.curveTo(22,12,19.5,15.2,12,21);
                p.closePath();
            }
            case SWITCH -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(1.4,5.4,21.2,13.2,13.2,13.2));
                g.fill(new java.awt.geom.Ellipse2D.Double(12.4,8.4,7.2,7.2));
            }
            case CORNER -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(2,3,20,18,5,5));
                g.fill(new java.awt.geom.RoundRectangle2D.Double(12,5.8,7.4,5.2,2,2));
            }
            case DOT -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,4);
                    g.rotate(Math.PI/2,12,12);
                }
                g.fill(new java.awt.geom.Ellipse2D.Double(8.4,8.4,7.2,7.2));
            }
            case RING -> {
                p.moveTo(9,2.5); p.lineTo(15,2.5); p.lineTo(15,9); p.lineTo(21.5,9);
                p.lineTo(21.5,15); p.lineTo(15,15); p.lineTo(15,21.5); p.lineTo(9,21.5);
                p.lineTo(9,15); p.lineTo(2.5,15); p.lineTo(2.5,9); p.lineTo(9,9); p.closePath();
            }
            case PULSE -> {
                g.fill(new java.awt.geom.Ellipse2D.Double(10.2,10.2,3.6,3.6));
                for (int i=0;i<4;i++) {
                    g.drawLine(12,7,12,2);
                    g.drawLine(10,4,12,2);
                    g.drawLine(14,4,12,2);
                    g.rotate(Math.PI/2,12,12);
                }
            }
            case SWITCH_OFF -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(2,6,20,12,12,12));
                g.draw(new java.awt.geom.Ellipse2D.Double(5.2,9.2,5.6,5.6));
            }
            case SPEAKER -> {
                p.moveTo(11.5,4.5);
                p.lineTo(6.8,8.5);
                p.lineTo(3,8.5);
                p.lineTo(3,15.5);
                p.lineTo(6.8,15.5);
                p.lineTo(11.5,19.5);
                p.closePath();
                p.moveTo(15.2,9);
                p.quadTo(17.6,12,15.2,15);
                p.moveTo(18.2,6);
                p.quadTo(23,12,18.2,18);
            }
            case OPEN, CLOSE -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(3,3,18,18,6,6));
                g.drawLine(8,12,16,12);
                if (this==OPEN) g.drawLine(12,8,12,16);
            }
            case TAB -> {
                p.moveTo(2.5,19.5);
                p.lineTo(2.5,6);
                p.lineTo(11,6);
                p.lineTo(13,10);
                p.lineTo(21.5,10);
                p.lineTo(21.5,19.5);
                p.closePath();
            }
            case CURSOR -> {
                p.moveTo(5,3.5);
                p.lineTo(19.5,10.5);
                p.lineTo(13,13);
                p.lineTo(10.2,19.5);
                p.closePath();
            }
            case HOTBAR -> {
                g.draw(new java.awt.geom.RoundRectangle2D.Double(1.5,7.5,21,9,4,4));
                g.drawLine(8,8,8,16);
                g.drawLine(16,8,16,16);
                g.fill(new java.awt.geom.RoundRectangle2D.Double(10,10,4,4,1,1));
            }
            case CHAT -> {
                p.moveTo(6,3.5);
                p.lineTo(18,3.5);
                p.quadTo(22,3.5,22,7.5);
                p.lineTo(22,13);
                p.quadTo(22,17,18,17);
                p.lineTo(11,17);
                p.lineTo(6,21.5);
                p.lineTo(6,17);
                p.quadTo(2,17,2,13);
                p.lineTo(2,7.5);
                p.quadTo(2,3.5,6,3.5);
                p.closePath();
                g.drawLine(7,8,17,8);
                g.drawLine(7,12,13,12);
            }
            case WALK -> {
                p.moveTo(2,9);
                p.curveTo(5,3,8.5,3,12,9);
                p.curveTo(15.5,15,19,15,22,9);
                p.moveTo(2,17);
                p.curveTo(5,11,8.5,11,12,17);
                p.curveTo(15.5,23,19,23,22,17);
            }
            case ARROWS -> {
                p.moveTo(3,20); p.lineTo(12,3); p.lineTo(21,20);
                p.lineTo(12,16); p.closePath();
            }
            case BLOCK -> {
                p.moveTo(12,1.5); p.lineTo(21,6.5); p.lineTo(21,17.5);
                p.lineTo(12,22.5); p.lineTo(3,17.5); p.lineTo(3,6.5); p.closePath();
                p.moveTo(3,6.5); p.lineTo(12,11.5); p.lineTo(21,6.5);
                p.moveTo(12,11.5); p.lineTo(12,22.5);
            }
            case RESET -> {
                p.moveTo(3,4);
                p.lineTo(3,10);
                p.lineTo(9,10);
                p.moveTo(3,10);
                p.lineTo(6.7,6.1);
                p.curveTo(9.9,2.7,15.2,2.6,18.6,5.9);
                p.curveTo(22,9.2,22,14.7,18.7,18.1);
                p.curveTo(14.1,22.7,6.3,20.8,4.5,14.8);
            }
            case NEBULA -> {
                p.moveTo(10,2.5);
                p.curveTo(1,4,0,16,7,20);
                p.curveTo(12,23,19,21,21.5,15);
                p.curveTo(13,18,6.5,10,10,2.5);
                p.closePath();
                p.moveTo(17,2);
                p.quadTo(17.5,6.5,22,7);
                p.quadTo(17.5,7.5,17,12);
                p.quadTo(16.5,7.5,12,7);
                p.quadTo(16.5,6.5,17,2);
            }
            case POTION -> {
                g.drawLine(8,2,16,2);
                p.moveTo(9,2);
                p.lineTo(9,8);
                p.lineTo(3.7,17);
                p.quadTo(1,22,6.5,22);
                p.lineTo(17.5,22);
                p.quadTo(23,22,20.3,17);
                p.lineTo(15,8);
                p.lineTo(15,2);
                p.moveTo(6,13);
                p.curveTo(10,11,14,16,18,13);
                g.fillOval(10,16,2,2);
            }
            case PERSON -> {
                g.draw(new java.awt.geom.Ellipse2D.Double(7.8,2.4,8.4,8.4));
                p.moveTo(3.8,21.4);
                p.curveTo(3.8,16.4,7,14.2,12,14.2);
                p.curveTo(17,14.2,20.2,16.4,20.2,21.4);
            }
            case PLAYERS -> {
                g.draw(new java.awt.geom.Ellipse2D.Double(5,3,8,8));
                p.moveTo(1.8,20.5);
                p.curveTo(1.8,16.2,4.2,14.4,9,14.4);
                p.curveTo(13.8,14.4,16.2,16.2,16.2,20.5);
                p.moveTo(16,3.4);
                p.curveTo(20.4,4.3,20.4,9.7,16,10.6);
                p.moveTo(18.2,14.7);
                p.curveTo(21,15.4,22.2,17.3,22.2,20.5);
            }
            case HANDS -> {
                p.moveTo(6,12);
                p.lineTo(6,6);
                p.curveTo(6,3.7,9.4,3.7,9.4,6);
                p.lineTo(9.4,10);
                p.lineTo(9.4,3.9);
                p.curveTo(9.4,1.5,13,1.5,13,3.9);
                p.lineTo(13,10);
                p.lineTo(13,5.5);
                p.curveTo(13,3.2,16.5,3.2,16.5,5.5);
                p.lineTo(16.5,11);
                p.lineTo(16.5,8.5);
                p.curveTo(16.5,6.2,20,6.2,20,8.5);
                p.lineTo(20,14);
                p.curveTo(20,23,10.5,24.3,6.8,19.5);
                p.lineTo(2.3,13.3);
                p.curveTo(.9,11.3,3.2,9.3,5,11.1);
                p.lineTo(8.7,14.8);
            }
            case CONSTELLATIONS -> {
                double[][] at={{3.5,16.5},{8.5,7},{14.5,12.5},{20.5,4},{18.5,20}};
                p.moveTo(at[0][0],at[0][1]);
                for(int i=1;i<4;i++) p.lineTo(at[i][0],at[i][1]);
                p.moveTo(at[2][0],at[2][1]);
                p.lineTo(at[4][0],at[4][1]);
                double[] size={2.1,2.6,2.1,2.9,2.3};
                for(int i=0;i<at.length;i++)
                    g.fill(new java.awt.geom.Ellipse2D.Double(at[i][0]-size[i],at[i][1]-size[i],2*size[i],2*size[i]));
            }
            case SHATTER -> {
                // A pane with a hole and cracks, and one shard that has already left it.
                double[][] pane={{3,5},{15.5,2.5},{17,10},{12.5,13},{14.5,20.5},{4.5,21.5}};
                p.moveTo(pane[0][0],pane[0][1]);
                for(int i=1;i<pane.length;i++) p.lineTo(pane[i][0],pane[i][1]);
                p.closePath();
                p.moveTo(12.5,13);
                p.lineTo(7.5,11);
                p.lineTo(3.6,12.5);
                p.moveTo(7.5,11);
                p.lineTo(9,3.8);
                p.moveTo(7.5,11);
                p.lineTo(8.3,21.1);
                p.moveTo(17.5,14);
                p.lineTo(22,12);
                p.lineTo(20.5,18.5);
                p.closePath();
            }
            case PEARL -> {
                // The path of a throw and the pearl at its end.
                p.moveTo(2.2,20.5);
                p.curveTo(3.6,8.5,9.5,2.2,14.6,8.4);
                g.draw(new java.awt.geom.Ellipse2D.Double(11.6,11.2,10.4,10.4));
                g.draw(new java.awt.geom.Arc2D.Double(14,13.6,5.6,5.6,95,80,java.awt.geom.Arc2D.OPEN));
            }
            case JUMP_PULSE -> {
                g.draw(new java.awt.geom.Ellipse2D.Double(1.5,12,21,9));
                g.draw(new java.awt.geom.Ellipse2D.Double(7,14.5,10,4));
                p.moveTo(12,9);
                p.lineTo(12,2);
                p.moveTo(8,6);
                p.lineTo(12,2);
                p.lineTo(16,6);
            }
            case AURAS -> {
                g.draw(new java.awt.geom.Ellipse2D.Double(6,3,12,18));
                g.draw(new java.awt.geom.Ellipse2D.Double(1,9,22,7));
                g.fill(new java.awt.geom.Ellipse2D.Double(10,10.5,4,4));
            }
            case TRAILS -> {
                p.moveTo(17.1,1.9);
                p.quadTo(17.7,6.2,22,6.8);
                p.quadTo(17.7,7.4,17.1,11.7);
                p.quadTo(16.5,7.4,12.2,6.8);
                p.quadTo(16.5,6.2,17.1,1.9);
                p.closePath();
                p.moveTo(2,15);
                p.quadTo(4.6,10.7,9.2,8.9);
                p.moveTo(3.7,21);
                p.quadTo(6.3,14.3,12.5,11);
                p.moveTo(9.5,21.5);
                p.quadTo(11.4,17.6,15.4,15.2);
            }
            case SWORDS -> {
                // The second blade disappears behind the first at the crossing.
                p.moveTo(2.5,2.5);
                p.lineTo(6.5,3.5);
                p.lineTo(18,15);
                p.lineTo(15,18);
                p.lineTo(3.5,6.5);
                p.closePath();
                p.moveTo(14,19);
                p.lineTo(19,14);
                p.moveTo(16.5,16.5);
                p.lineTo(21.5,21.5);
                p.moveTo(13.7,7.3);
                p.lineTo(17.5,3.5);
                p.lineTo(21.5,2.5);
                p.lineTo(20.5,6.5);
                p.lineTo(16.7,10.3);
                p.moveTo(7.3,13.7);
                p.lineTo(6,15);
                p.lineTo(9,18);
                p.lineTo(10.3,16.7);
                p.moveTo(5,14);
                p.lineTo(10,19);
                p.moveTo(7.5,16.5);
                p.lineTo(2.5,21.5);
            }
            case MAP_ZOOM -> {
                g.drawOval(2,2,15,15);
                p.moveTo(15,15); p.lineTo(21.5,21.5);
                p.moveTo(6.5,9.5); p.lineTo(12.5,9.5);
                p.moveTo(9.5,6.5); p.lineTo(9.5,12.5);
            }
            case MAP_ROTATE -> {
                p.moveTo(3,9); p.curveTo(6,1,16,1,21,9);
                p.moveTo(21,4); p.lineTo(21,9); p.lineTo(16,9);
                p.moveTo(21,15); p.curveTo(18,23,8,23,3,15);
                p.moveTo(3,20); p.lineTo(3,15); p.lineTo(8,15);
            }
            case MINIMAP -> {
                g.drawOval(2,2,20,20);
                p.moveTo(16.8,7.2);
                p.lineTo(13.8,13.8);
                p.lineTo(7.2,16.8);
                p.lineTo(10.2,10.2);
                p.closePath();
            }
            case HUD -> {
                g.drawRoundRect(2,3,20,18,5,5);
                g.drawLine(2,9,22,9);
                g.drawLine(9,9,9,21);
            }
            case INVENTORY -> {
                g.drawRoundRect(3,5,18,17,5,5);
                g.drawRoundRect(6,13,12,9,3,3);
                g.drawLine(9,9,15,9);
                p.moveTo(9,5);
                p.curveTo(9,0,15,0,15,5);
            }
            case ARMOR -> {
                p.moveTo(12,2);
                p.quadTo(16,5,21,5);
                p.lineTo(21,11);
                p.curveTo(21,16,17,20,12,22);
                p.curveTo(7,20,3,16,3,11);
                p.lineTo(3,5);
                p.quadTo(8,5,12,2);
                p.closePath();
                p.moveTo(12,7);
                p.lineTo(12,17);
            }
            case TARGET -> {
                g.drawOval(4,4,16,16);
                g.fillOval(10,10,4,4);
                for (int i=0;i<4;i++) {
                    g.drawLine(12,1,12,6);
                    g.rotate(Math.PI/2,12,12);
                }
            }
            case MOVE -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,12);
                    g.drawLine(9,5,12,2);
                    g.drawLine(15,5,12,2);
                    g.rotate(Math.PI/2,12,12);
                }
            }
            case GLOBE -> {
                g.drawOval(2,2,20,20);
                g.drawOval(8,2,8,20);
                g.drawLine(2,12,22,12);
            }
            case BRUSH -> {
                p.moveTo(8,13);
                p.curveTo(11,9,17,3.5,19.5,2.5);
                p.quadTo(22.5,1.5,21.5,4.5);
                p.quadTo(19.5,9,12,16);
                p.closePath();
                p.moveTo(8,13);
                p.curveTo(3,13,6,19,2,20.5);
                p.curveTo(7,22.5,12,21,12,16);
            }
            case KEYBOARD -> {
                g.drawRoundRect(1,5,22,14,5,5);
                for (int x=6;x<=18;x+=4) {
                    g.fillOval(x-1,8,2,2);
                    g.fillOval(x-1,11,2,2);
                }
                g.drawLine(8,15,16,15);
            }
            case CLOCK -> {
                g.drawOval(2,2,20,20);
                p.moveTo(12,6);
                p.lineTo(12,12);
                p.lineTo(16,14);
            }
            case RAIN -> {
                p.moveTo(6,15);
                p.curveTo(.5,14,.5,7.5,6,7);
                p.curveTo(8,.5,17,1,18,8);
                p.curveTo(23.5,8,23.5,14.5,18,15);
                g.drawLine(10,14,8,19);
                g.drawLine(15,14,12,22);
                g.drawLine(18,19,17,21);
            }
            case FOG -> {
                p.moveTo(4,9);
                p.curveTo(4,3,12,.5,15,6);
                p.curveTo(18,5,21,7,21,9);
                g.drawLine(2,12,15,12);
                g.drawLine(19,12,22,12);
                g.drawLine(5,16,20,16);
                g.drawLine(2,20,7,20);
                g.drawLine(11,20,17,20);
            }
            case SUN -> {
                g.drawOval(7,7,10,10);
                for (int i=0;i<8;i++) {
                    g.drawLine(12,1,12,3);
                    g.rotate(Math.PI/4,12,12);
                }
            }
            case SPARKLES -> {
                p.moveTo(10,5);
                p.quadTo(11,12,18,13);
                p.quadTo(11,14,10,21);
                p.quadTo(9,14,2,13);
                p.quadTo(9,12,10,5);
                p.closePath();
                g.drawLine(18,2,18,8);
                g.drawLine(15,5,21,5);
                g.fillOval(18,18,3,3);
            }
            case LEAF -> {
                p.moveTo(20.5,2.5);
                p.curveTo(16,6,8,3,5,10);
                p.curveTo(2,17,9,23,16,19);
                p.curveTo(22,15.5,21,8,20.5,2.5);
                p.closePath();
                p.moveTo(3,21);
                p.quadTo(8,14,15,10);
            }
            case SLIDERS -> {
                for (int y=5;y<=19;y+=7) {
                    int x=y==12?16:8;
                    g.drawLine(2,y,x-3,y);
                    g.drawOval(x-2,y-2,4,4);
                    g.drawLine(x+3,y,22,y);
                }
            }
            case EXPAND -> {
                for (int i=0;i<2;i++) {
                    g.drawLine(4,20,10,14);
                    g.drawLine(4,20,4,13);
                    g.drawLine(4,20,11,20);
                    g.rotate(Math.PI,12,12);
                }
            }
            case DROPPER -> {
                p.moveTo(9,9);
                p.lineTo(3.5,14.5);
                p.lineTo(3,21);
                p.lineTo(9.5,20.5);
                p.lineTo(15,15);
                p.moveTo(8,8);
                p.lineTo(16,16);
                p.moveTo(10,10);
                p.lineTo(16,4);
                p.curveTo(20,0,24,5,20,9);
                p.lineTo(14,14);
                g.drawLine(4,16,10,16);
            }
            case KEY -> {
                p.moveTo(9,12);
                p.curveTo(6,4,16,-1,20,5);
                p.curveTo(24,11,18,17,12,15);
                p.lineTo(10,17);
                p.lineTo(7,17);
                p.lineTo(7,20);
                p.lineTo(5,22);
                p.lineTo(2,22);
                p.lineTo(2,19);
                p.closePath();
                g.fillOval(15,6,3,3);
            }
        }
        g.draw(p);
    }
}
