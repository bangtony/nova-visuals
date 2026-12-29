package nova.visuals;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Outline symbols. The menu and its windows let them move, see IconLayer and IconMotion. */
enum MenuIcon {
    MINIMAP, MAP_ZOOM, MAP_ROTATE, GLOBE, BRUSH, KEYBOARD, RESET,
    CLOCK, RAIN, FOG, SUN, SPARKLES, LEAF, SLIDERS, NEBULA,
    EXPAND, DROPPER, KEY, HUD, TARGET, MOVE, ARMOR, INVENTORY, PERSON, SWORDS, POTION, PLAYERS, TRAILS, AURAS, HANDS, BLOCK, ARROWS, JUMP_PULSE, CONSTELLATIONS, SHATTER, PEARL, WINGS, DEMON_WINGS, BAT,
    BELL, WATERMARK, SMOOTH, NAMETAG, CROSSHAIR, WEATHER, KNIFE,
    LOGO, TITLE, PING, GAUGE, PIN, SPEED, HEART, SWITCH, CORNER, DOT, RING, PULSE, HOTBAR, CHAT, WALK, SPEAKER, OPEN, CLOSE, TAB, CURSOR, SWITCH_OFF, STUDIO, TURNTABLE, FLIP,
    HOME, EYE, GEAR, WORLD, SEARCH, CROSS, SWAP, COPY, RINGS, SPIRAL, HEXAGRAM, BOARD,
    MUSIC, COVER, BARS, VIDEO, LINK, UNLINK,
    ERASER, BUCKET, UNDO, REDO,
    FULLBRIGHT, MOTION_BLUR, TARGET_ESP, ZOOM, FREELOOK, FAKE_PLAYER,
    SPAWNER, BEACON, MACE, ENCHANT, BLOCKED, GEM, GRAPHICS_CARD,
    HOURGLASS, CHUNKS, ANGLE, HIGHLIGHT, CUBE, ARC, HITBOX, TNT, HELPER,
    COMMAND, HAMMER, HEAL, COIN, CART, COMBO, RADIUS, LOCK, REPORT, REGION,
    RISE, DROP, GLIDE, BOW, TRIDENT, MOB, THROW, SEND, SIGN_IN, SCOREBOARD, PLAYER_LIST, ADD_FRIEND, CHECK, BACK, DOWN, STAR, INVITE, CAPE,
    WIND, MASK, DICE, CHORUS, QUICK_PEARL, JITTER, LOSS, SESSION,
    UPLOAD, FILL, FIT, STRETCH, TURN, TRASH, POWER, COMET, NIGHT, FIR, SNOWFLAKE, GARLAND, PALM, SUNSET, PLANET,
    ALERT, SIDE_LEFT, SIDE_RIGHT, BEHIND, FRONT, DURABILITY,
    FIRE, VIGNETTE, BLIND, BOSS_BAR, SHADOW, BUBBLES, TOTEM, SLOT_TIMER, AUCTION, PRICE_TAG, FILTER, KIT, XP_ORB, AIR_METER, LANGUAGE, SHADER, PISTOL, BLOOD, EMOTE,
    VIEW_MODEL, EVENTS, WAYPOINT, MARKER, ACCOUNTS, ASPECT, PICKAXE, SLOT_LOCK, REFILL, PENCIL, EYE_OFF, SHIELD,
    CHEST, VOLCANO, AIRDROP, SKULL, ALTAR, GEYSER, THUMB, CIGAR, GLASSES, DOMAIN, RASENGAN, CHIDORI, HOLLOW, CONFIGS, ACOUSTICS;

    private volatile Sketch sketch;
    /** The parts of the symbol. IconMotion moves them in this order. */
    Sketch sketch() {
        var ready=sketch;
        if (ready==null) {
            ready=new Sketch();
            symbol(ready);
            sketch=ready.finish();
        }
        return ready;
    }

    void draw(Graphics2D target,int cx,int cy,int size,int ink) { draw(target,cx,cy,(double)size,ink); }
    void draw(Graphics2D target,double cx,double cy,double size,int ink) {
        // On a page or in a window the icon stays out of the painting: the live one stands in its place.
        if (IconLayer.collect(this,target,cx,cy,size,ink)) return;
        Graphics2D g=(Graphics2D)target.create();
        try {
            g.translate(cx,cy);
            g.scale(size/24.0,size/24.0);
            g.translate(-12,-12);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            g.setColor(new Color(ink));
            sketch().draw(g);
        } finally {
            g.dispose();
        }
    }

    /** Two arrows that follow each other around the middle. */
    private static void around(Sketch g) {
        for (int i=0;i<2;i++) {
            g.arc(12,12,10,20,130);
            g.drawLine(21.4,8.6,22.4,5);
            g.drawLine(21.4,8.6,18,7.2);
            g.rotate(Math.PI,12,12);
        }
    }

    private void symbol(Sketch g) {
        switch (this) {
            case HOME -> {
                g.moveTo(15,21.5);
                g.lineTo(18.5,21.5);
                g.quadTo(21,21.5,21,19);
                g.lineTo(21,10.6);
                g.quadTo(21,9.3,20,8.5);
                g.lineTo(13.4,3);
                g.quadTo(12,1.8,10.6,3);
                g.lineTo(4,8.5);
                g.quadTo(3,9.3,3,10.6);
                g.lineTo(3,19);
                g.quadTo(3,21.5,5.5,21.5);
                g.lineTo(9,21.5);
                g.part();
                // The door.
                g.moveTo(15,21.5);
                g.lineTo(15,15);
                g.quadTo(15,14,14,14);
                g.lineTo(10,14);
                g.quadTo(9,14,9,15);
                g.lineTo(9,21.5);
            }
            case EYE -> {
                g.moveTo(1.5,12);
                g.curveTo(6,2.4,18,2.4,22.5,12);
                g.curveTo(18,21.6,6,21.6,1.5,12);
                g.closePath();
                g.part();
                g.drawOval(8.6,8.6,6.8,6.8);
            }
            case GEAR -> {
                for (int i=0;i<8;i++) {
                    for (int k=0;k<4;k++) {
                        double a=Math.PI*(i*4+k-0.5)/16;
                        double radius=k<2?10.5:8.25;
                        double x=12+radius*Math.cos(a),y=12+radius*Math.sin(a);
                        if (i==0 && k==0) g.moveTo(x,y);
                        else g.lineTo(x,y);
                    }
                }
                g.closePath();
                g.part();
                g.drawOval(8.6,8.6,6.8,6.8);
            }
            case WORLD, GLOBE -> {
                g.drawOval(2,2,20,20);
                g.drawLine(2,12,22,12);
                // Meridians every 60 degrees. The third one stands on the outline until the globe turns.
                for (double x:new double[]{-5,5,-10}) {
                    double a=x*.5523,b=5.523;
                    g.part();
                    g.moveTo(12,2);
                    g.curveTo(12+a,2,12+x,12-b,12+x,12);
                    g.curveTo(12+x,12+b,12+a,22,12,22);
                }
            }
            case SEARCH -> {
                g.drawOval(4.732,4.732,13.215,13.215);
                g.drawLine(15.964,15.964,19.268,19.268);
            }
            case CROSS -> {
                g.drawLine(5.64,5.64,18.36,18.36);
                g.drawLine(5.64,18.36,18.36,5.64);
            }
            case SWAP -> {
                for (int i=0;i<2;i++) {
                    g.drawLine(3.2,7.6,20.8,7.6);
                    g.drawLine(20.8,7.6,17,3.8);
                    g.drawLine(20.8,7.6,17,11.4);
                    if (i==0) g.part();
                    g.rotate(Math.PI,12,12);
                }
            }
            case COPY -> {
                g.moveTo(4.8,16.4);
                g.quadTo(2.6,16.4,2.6,14.2);
                g.lineTo(2.6,4.8);
                g.quadTo(2.6,2.6,4.8,2.6);
                g.lineTo(14.2,2.6);
                g.quadTo(16.4,2.6,16.4,4.8);
                g.part();
                g.drawRoundRect(7.6,7.6,13.8,13.8,4.4);
            }
            case RINGS -> {
                g.drawOval(.92,.92,22.16,22.16);
                g.part();
                g.drawOval(6.46,6.46,11.08,11.08);
            }
            case SPIRAL -> {
                for (int arm=0;arm<3;arm++) {
                    g.moveTo(12,12);
                    for (int k=1;k<=12;k++) {
                        double a=arm*Math.PI*2/3+k*.17;
                        g.lineTo(12+k*.97*Math.cos(a),12+k*.97*Math.sin(a));
                    }
                }
            }
            case HEXAGRAM -> {
                for (int flip=-1;flip<2;flip+=2) {
                    for (int k=0;k<3;k++) {
                        double a=k*Math.PI*2/3-flip*Math.PI/2;
                        if (k==0) g.moveTo(12+12*Math.cos(a),12+12*Math.sin(a));
                        else g.lineTo(12+12*Math.cos(a),12+12*Math.sin(a));
                    }
                    g.closePath();
                    if (flip<0) g.part();
                }
            }
            // The wide keyboard on the button of the shortcut and on its window. It is larger than the grid.
            case SCOREBOARD -> {
                g.drawRoundRect(2,3,20,18,4);
                for (int y=8;y<=16;y+=4) {
                    g.part();
                    g.drawLine(6,y,y==12?11:13,y);
                    g.drawLine(17,y,18,y);
                }
            }
            // Three players: a head and a name in every row.
            case PLAYER_LIST -> {
                g.drawRoundRect(2,3,20,18,4);
                for (int y=8;y<=16;y+=4) {
                    g.part();
                    g.fillOval(5.5,y-1.25,2.5);
                    g.drawLine(11,y,y==12?15:18,y);
                }
            }
            case BOARD -> {
                g.drawRoundRect(-2.8,2.13,29.6,19.74,5.55);
                g.part();
                for (int i=-2;i<=2;i++) {
                    for (int j=-1;j<=0;j++) g.fillRoundRect(10.77+4.933*i,10.77+4.317*j,2.46,2.46,1.24);
                    g.part();
                }
                g.drawLine(5.83,16.93,18.17,16.93);
            }
            case BELL -> {
                g.moveTo(3.5,17);
                g.curveTo(6.5,14.5,5.5,12,5.8,9);
                g.curveTo(6.2,1,17.8,1,18.2,9);
                g.curveTo(18.5,12,17.5,14.5,20.5,17);
                g.closePath();
                g.part();
                g.moveTo(9.3,20);
                g.quadTo(12,23.4,14.7,20);
            }
            case STUDIO -> {
                // A hanger and a sparkle.
                g.moveTo(6.9,8.2);
                g.curveTo(6.6,3.7,12.7,3.7,12.5,7.9);
                g.curveTo(12.4,10,9.9,10.2,9.9,12.6);
                g.lineTo(18.1,17.7);
                g.curveTo(20,18.9,19.2,21.4,17,21.4);
                g.lineTo(2.8,21.4);
                g.curveTo(.6,21.4,-.2,18.9,1.7,17.7);
                g.lineTo(9.9,12.6);
                g.part();
                g.moveTo(19,1.8);
                g.quadTo(19.5,5.8,23.5,6.3);
                g.quadTo(19.5,6.8,19,10.8);
                g.quadTo(18.5,6.8,14.5,6.3);
                g.quadTo(18.5,5.8,19,1.8);
                g.closePath();
            }
            case TURNTABLE -> {
                // A disc with an arrow around its edge.
                g.drawOval(8.2,9.2,7.6,3.8);
                g.part();
                g.moveTo(6.2,17.3);
                g.curveTo(-1.6,14.8,1,4.8,12,4.8);
                g.curveTo(23,4.8,25.6,14.8,17.6,17.4);
                g.quadTo(15.6,18,13,18.1);
                g.part();
                g.moveTo(16.2,14.8);
                g.lineTo(12.6,18.1);
                g.lineTo(16.2,21.4);
            }
            case FLIP -> {
                // Two sides of one figure.
                g.drawLine(12,2.4,12,5.2);
                g.drawLine(12,9,12,11.8);
                g.drawLine(12,15.6,12,18.4);
                g.drawLine(12,21.4,12,21.6);
                g.part();
                for (int side=-1;side<2;side+=2) {
                    g.moveTo(12+3.8*side,5.6);
                    g.lineTo(12+3.8*side,18.4);
                    g.lineTo(12+10.2*side,18.4);
                    g.closePath();
                }
            }
            case WINGS -> {
                for (int side=-1;side<2;side+=2) {
                    g.moveTo(12+1.5*side,9.6);
                    g.curveTo(12+2.7*side,5.6,12+6*side,3.4,12+10.6*side,3.2);
                    g.quadTo(12+10.9*side,8,12+7.6*side,10.2);
                    g.quadTo(12+8*side,14,12+4.8*side,14.9);
                    g.quadTo(12+4.6*side,18.6,12+1.5*side,20.4);
                    g.closePath();
                    g.moveTo(12+7.6*side,10.2);
                    g.lineTo(12+4.6*side,10.4);
                }
            }
            case DEMON_WINGS -> {
                for (int side=-1;side<2;side+=2) {
                    g.moveTo(12+1.6*side,19.6);
                    g.lineTo(12+1.6*side,13.4);
                    g.lineTo(12+4.4*side,6.4);
                    g.lineTo(12+4*side,3.4);
                    g.moveTo(12+4.4*side,6.4);
                    g.lineTo(12+10.7*side,5.2);
                    g.quadTo(12+8.6*side,8.6,12+10.2*side,12.2);
                    g.quadTo(12+6.8*side,12.8,12+6.9*side,18);
                    g.quadTo(12+4.6*side,15.4,12+1.6*side,19.6);
                }
            }
            case BAT -> {
                for (int side=-1;side<2;side+=2) {
                    g.moveTo(12,7);
                    g.lineTo(12+1.9*side,3.6);
                    g.lineTo(12+2.7*side,8.8);
                    g.quadTo(12+5.6*side,9.4,12+7.4*side,4.6);
                    g.quadTo(12+11.2*side,8.6,12+11*side,16.8);
                    g.quadTo(12+8.4*side,13.2,12+5.6*side,16.6);
                    g.quadTo(12+3.6*side,14.6,12,21);
                }
            }
            case LINK, UNLINK -> {
                // Two links of a chain and what holds them, or the same two torn apart.
                double end=this==UNLINK?7.4:9.4;
                g.tilt(-45);
                g.drawLine(end,7.5,4.6,7.5);
                g.arc(4.6,12,4.5,90,180);
                g.drawLine(4.6,16.5,end,16.5);
                g.part();
                g.drawLine(24-end,7.5,19.4,7.5);
                g.arc(19.4,12,4.5,90,-180);
                g.drawLine(19.4,16.5,24-end,16.5);
                g.part();
                if (this==LINK) g.drawLine(7.8,12,16.2,12);
                else {
                    g.drawLine(12,3.6,12,6.6);
                    g.drawLine(12,17.4,12,20.4);
                }
            }
            case MUSIC -> {
                // Two notes under one beam.
                g.drawOval(2.6,15.6,5.8,5.4);
                g.moveTo(8.4,18.2);
                g.lineTo(8.4,5.4);
                g.lineTo(20.6,2.8);
                g.lineTo(20.6,15.8);
                g.drawOval(14.8,13.2,5.8,5.4);
            }
            case COVER -> {
                // A record in its sleeve.
                g.drawRoundRect(2.2,2.2,19.6,19.6,7);
                g.part();
                g.drawOval(6.6,6.6,10.8,10.8);
                g.part();
                g.arc(12,12,2.7,20,250);
            }
            case BARS -> {
                double[][] bars={{3.6,9.6,14.4},{7.8,6,18},{12,3,21},{16.2,7.6,16.4},{20.4,10.2,13.8}};
                for (var bar:bars) {
                    g.drawLine(bar[0],bar[1],bar[0],bar[2]);
                    g.part();
                }
            }
            case VIDEO -> {
                g.drawRoundRect(1.8,4.2,20.4,15.6,8);
                g.part();
                g.moveTo(10,8.6);
                g.lineTo(15.4,12);
                g.lineTo(10,15.4);
                g.closePath();
            }
            case WATERMARK -> {
                // A status capsule with a mark and two values.
                g.drawRoundRect(1.2,6,21.6,12,8);
                g.part();
                g.fillOval(4.6,9.8,4.4);
                g.part();
                g.drawLine(12,12,14,12);
                g.part();
                g.drawLine(17,12,19,12);
            }
            case SMOOTH -> {
                // An easing curve between two points.
                g.moveTo(4.5,19);
                g.curveTo(14,19,10,5,19.5,5);
                g.part();
                g.fillOval(1.6,16.4,5.2);
                g.part();
                g.fillOval(17.2,2.4,5.2);
            }
            case NAMETAG -> {
                g.drawRoundRect(1.5,1.8,21,9,6);
                g.part();
                g.drawLine(6,6,18,6);
                g.part();
                g.drawOval(9.2,13,5.6,5);
                g.moveTo(6,22.4);
                g.quadTo(7,20.2,12,20.2);
                g.quadTo(17,20.2,18,22.4);
            }
            case CROSSHAIR -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,8);
                    g.rotate(Math.PI/2,12,12);
                }
                g.part();
                g.fillOval(10.4,10.4,3.2);
            }
            case WEATHER -> {
                g.moveTo(8,20.5);
                g.curveTo(1.5,20.5,1.5,13,7.5,13);
                g.curveTo(9,7.5,17,8.5,17,13.5);
                g.curveTo(22.5,13.3,22.5,20.5,17,20.5);
                g.closePath();
                g.part();
                // The part of the sun that the cloud leaves open.
                g.arc(15.5,7.6,4,-50,190);
                g.part();
                g.drawLine(9.2,3.2,9.5,3.5);
                g.part();
                g.drawLine(15.2,.9,15.2,1.3);
                g.part();
                g.drawLine(21.4,3.2,21.2,3.4);
            }
            case KNIFE -> {
                g.moveTo(9.5,14.5);
                g.lineTo(18,3.5);
                g.quadTo(22.5,1.5,20.5,6);
                g.lineTo(12.5,17.5);
                g.closePath();
                g.moveTo(6.5,12.5);
                g.lineTo(14.5,19.5);
                g.moveTo(8.6,16.6);
                g.lineTo(3.5,21.8);
            }
            case LOGO -> {
                // The ring and the orbit of the Nova mark.
                g.drawOval(5.6,5.6,12.8,12.8);
                g.part();
                g.moveTo(1.4,19.4);
                g.curveTo(3.5,21.5,20.5,9.5,22.6,4.6);
            }
            case TITLE -> {
                g.moveTo(4,7.5);
                g.lineTo(4,4);
                g.lineTo(20,4);
                g.lineTo(20,7.5);
                g.part();
                g.drawLine(12,4,12,20);
                g.drawLine(8.5,20,15.5,20);
            }
            case PING -> {
                double[][] bars={{4,16.5},{9.3,12.5},{14.7,8.5},{20,4}};
                for (var bar:bars) {
                    g.drawLine(bar[0],20,bar[0],bar[1]);
                    g.part();
                }
            }
            case GAUGE -> {
                g.arc(12,14,10,-20,220);
                g.part();
                g.drawLine(12,14,16.4,9.2);
                g.part();
                g.fillOval(10.2,12.2,3.6);
            }
            case PIN -> {
                g.moveTo(12,22);
                g.curveTo(6,15.5,4.4,13,4.4,9.6);
                g.curveTo(4.4,-.6,19.6,-.6,19.6,9.6);
                g.curveTo(19.6,13,18,15.5,12,22);
                g.closePath();
                g.part();
                g.drawOval(9.2,6.6,5.6,5.6);
            }
            case SPEED -> {
                g.moveTo(13.5,1.8);
                g.lineTo(4.5,13.5);
                g.lineTo(11,13.5);
                g.lineTo(10,22.2);
                g.lineTo(19.5,10);
                g.lineTo(12.8,10);
                g.closePath();
            }
            case HEART -> {
                g.moveTo(12,21);
                g.curveTo(4.5,15.2,2,12,2,8.4);
                g.curveTo(2,2.4,9.6,1.6,12,7);
                g.curveTo(14.4,1.6,22,2.4,22,8.4);
                g.curveTo(22,12,19.5,15.2,12,21);
                g.closePath();
            }
            case SWITCH -> {
                g.drawRoundRect(1.4,5.4,21.2,13.2,13.2);
                g.part();
                g.fillOval(12.4,8.4,7.2);
            }
            case SWITCH_OFF -> {
                g.drawRoundRect(2,6,20,12,12);
                g.part();
                g.drawOval(5.2,9.2,5.6,5.6);
            }
            case CORNER -> {
                g.drawRoundRect(2,3,20,18,5);
                g.part();
                g.fillRoundRect(12,5.8,7.4,5.2,2);
            }
            case DOT -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,4);
                    g.rotate(Math.PI/2,12,12);
                }
                g.part();
                g.fillOval(8.4,8.4,7.2);
            }
            case RING -> {
                g.moveTo(9,2.5); g.lineTo(15,2.5); g.lineTo(15,9); g.lineTo(21.5,9);
                g.lineTo(21.5,15); g.lineTo(15,15); g.lineTo(15,21.5); g.lineTo(9,21.5);
                g.lineTo(9,15); g.lineTo(2.5,15); g.lineTo(2.5,9); g.lineTo(9,9);
                g.closePath();
            }
            case PULSE -> {
                g.fillOval(10.2,10.2,3.6);
                g.part();
                for (int i=0;i<4;i++) {
                    g.drawLine(12,7,12,2);
                    g.drawLine(10,4,12,2);
                    g.drawLine(14,4,12,2);
                    g.rotate(Math.PI/2,12,12);
                }
            }
            case SPEAKER -> {
                g.moveTo(11.5,4.5);
                g.lineTo(6.8,8.5);
                g.lineTo(3,8.5);
                g.lineTo(3,15.5);
                g.lineTo(6.8,15.5);
                g.lineTo(11.5,19.5);
                g.closePath();
                g.part();
                g.moveTo(15.2,9);
                g.quadTo(17.6,12,15.2,15);
                g.part();
                g.moveTo(18.2,6);
                g.quadTo(23,12,18.2,18);
            }
            case OPEN, CLOSE -> {
                g.drawRoundRect(3,3,18,18,6);
                g.part();
                g.drawLine(8,12,16,12);
                if (this==OPEN) g.drawLine(12,8,12,16);
            }
            case TAB -> {
                g.moveTo(2.5,17.6);
                g.lineTo(2.5,6.4);
                g.quadTo(2.5,4.2,4.7,4.2);
                g.lineTo(9,4.2);
                g.lineTo(11.6,7.6);
                g.lineTo(19.3,7.6);
                g.quadTo(21.5,7.6,21.5,9.8);
                g.lineTo(21.5,17.6);
                g.quadTo(21.5,19.8,19.3,19.8);
                g.lineTo(4.7,19.8);
                g.quadTo(2.5,19.8,2.5,17.6);
                g.closePath();
            }
            case CURSOR -> {
                g.moveTo(5,3.5);
                g.lineTo(19.5,10.5);
                g.lineTo(13,13);
                g.lineTo(10.2,19.5);
                g.closePath();
            }
            case HOTBAR -> {
                g.drawRoundRect(1.5,7.5,21,9,4);
                g.drawLine(8,8,8,16);
                g.drawLine(16,8,16,16);
                g.part();
                g.fillRoundRect(10,10,4,4,1);
            }
            case SEND -> {
                g.moveTo(2.5,10);
                g.lineTo(21,3);
                g.lineTo(14,21.5);
                g.lineTo(10.5,13.5);
                g.lineTo(2.5,10);
                g.part();
                g.drawLine(10.5,13.5,20.5,3.5);
            }
            case SIGN_IN -> {
                g.moveTo(13,3);
                g.lineTo(18,3);
                g.quadTo(21,3,21,6);
                g.lineTo(21,18);
                g.quadTo(21,21,18,21);
                g.lineTo(13,21);
                g.part();
                g.drawLine(2,12,15,12);
                g.moveTo(10,7);
                g.lineTo(15,12);
                g.lineTo(10,17);
            }
            case CHAT -> {
                g.moveTo(6,3.5);
                g.lineTo(18,3.5);
                g.quadTo(22,3.5,22,7.5);
                g.lineTo(22,13);
                g.quadTo(22,17,18,17);
                g.lineTo(11,17);
                g.lineTo(6,21.5);
                g.lineTo(6,17);
                g.quadTo(2,17,2,13);
                g.lineTo(2,7.5);
                g.quadTo(2,3.5,6,3.5);
                g.closePath();
                g.part();
                g.drawLine(7,8,17,8);
                g.part();
                g.drawLine(7,12,13,12);
            }
            case WALK -> {
                for (int y=9;y<=17;y+=8) {
                    g.moveTo(2,y);
                    g.curveTo(5,y-6,8.5,y-6,12,y);
                    g.curveTo(15.5,y+6,19,y+6,22,y);
                    g.part();
                }
            }
            case ARROWS -> {
                g.moveTo(3,20);
                g.lineTo(12,3);
                g.lineTo(21,20);
                g.lineTo(12,16);
                g.closePath();
            }
            case BLOCK -> {
                g.moveTo(12,1.5);
                g.lineTo(21,6.5);
                g.lineTo(21,17.5);
                g.lineTo(12,22.5);
                g.lineTo(3,17.5);
                g.lineTo(3,6.5);
                g.closePath();
                g.part();
                g.drawLine(12,11.5,3,6.5);
                g.part();
                g.drawLine(12,11.5,21,6.5);
                g.part();
                g.drawLine(12,11.5,12,22.5);
            }
            case RESET -> {
                g.moveTo(3,4);
                g.lineTo(3,10);
                g.lineTo(9,10);
                g.moveTo(3,10);
                g.lineTo(6.7,6.1);
                g.curveTo(9.9,2.7,15.2,2.6,18.6,5.9);
                g.curveTo(22,9.2,22,14.7,18.7,18.1);
                g.curveTo(14.1,22.7,6.3,20.8,4.5,14.8);
            }
            case NEBULA -> {
                g.moveTo(10,2.5);
                g.curveTo(1,4,0,16,7,20);
                g.curveTo(12,23,19,21,21.5,15);
                g.curveTo(13,18,6.5,10,10,2.5);
                g.closePath();
                g.part();
                g.moveTo(17,2);
                g.quadTo(17.5,6.5,22,7);
                g.quadTo(17.5,7.5,17,12);
                g.quadTo(16.5,7.5,12,7);
                g.quadTo(16.5,6.5,17,2);
            }
            case POTION -> {
                g.drawLine(8,2,16,2);
                g.moveTo(9,2);
                g.lineTo(9,8);
                g.lineTo(3.7,17);
                g.quadTo(1,22,6.5,22);
                g.lineTo(17.5,22);
                g.quadTo(23,22,20.3,17);
                g.lineTo(15,8);
                g.lineTo(15,2);
                g.part();
                g.moveTo(6,13);
                g.curveTo(10,11,14,16,18,13);
                g.part();
                g.fillOval(10,16,2);
            }
            case PERSON -> {
                g.drawOval(7.8,2.4,8.4,8.4);
                g.part();
                g.moveTo(3.8,21.4);
                g.curveTo(3.8,16.4,7,14.2,12,14.2);
                g.curveTo(17,14.2,20.2,16.4,20.2,21.4);
            }
            case ADD_FRIEND -> {
                g.drawOval(5,3,8,8);
                g.part();
                g.moveTo(1.8,20.5);
                g.curveTo(1.8,16.2,4.2,14.4,9,14.4);
                g.curveTo(13.8,14.4,16.2,16.2,16.2,20.5);
                g.part();
                g.drawLine(19,5.4,19,11.8);
                g.drawLine(15.8,8.6,22.2,8.6);
            }
            case INVITE -> {
                g.drawRoundRect(2.6,5,18.8,14.6,4.2);
                g.part();
                g.moveTo(3.8,7.6);
                g.lineTo(10.6,13);
                g.quadTo(12,14.1,13.4,13);
                g.lineTo(20.2,7.6);
            }
            case CAPE -> {
                g.moveTo(8.4,3);
                g.lineTo(15.6,3);
                g.quadTo(16,12.4,20.2,19.6);
                g.quadTo(17.4,22.8,14.73,19.6);
                g.quadTo(12,22.8,9.27,19.6);
                g.quadTo(6.6,22.8,3.8,19.6);
                g.quadTo(8,12.4,8.4,3);
                g.closePath();
                g.part();
                g.drawLine(10.4,8,9.3,15.4);
                g.drawLine(13.6,8,14.7,15.4);
            }
            case CHECK -> {
                g.moveTo(4.4,12.8);
                g.lineTo(9.6,18);
                g.lineTo(19.8,6.6);
            }
            case DOWN -> {
                g.drawLine(12,3.6,12,20.2);
                g.moveTo(5.2,13.4);
                g.lineTo(12,20.2);
                g.lineTo(18.8,13.4);
            }
            case STAR -> {
                for (int i=0;i<10;i++) {
                    double r=i%2==0?10:4.6,a=Math.PI*(i*.2-.5),x=12+r*Math.cos(a),y=12.8+r*Math.sin(a);
                    if (i==0) g.moveTo(x,y);
                    else g.lineTo(x,y);
                }
                g.closePath();
            }
            case BACK -> {
                g.drawLine(20.6,12,3.8,12);
                g.moveTo(10.6,5.2);
                g.lineTo(3.8,12);
                g.lineTo(10.6,18.8);
            }
            case PLAYERS -> {
                g.drawOval(5,3,8,8);
                g.part();
                g.moveTo(1.8,20.5);
                g.curveTo(1.8,16.2,4.2,14.4,9,14.4);
                g.curveTo(13.8,14.4,16.2,16.2,16.2,20.5);
                g.part();
                g.moveTo(16,3.4);
                g.curveTo(20.4,4.3,20.4,9.7,16,10.6);
                g.moveTo(18.2,14.7);
                g.curveTo(21,15.4,22.2,17.3,22.2,20.5);
            }
            case HANDS -> {
                g.moveTo(6,12);
                g.lineTo(6,6);
                g.curveTo(6,3.7,9.4,3.7,9.4,6);
                g.lineTo(9.4,10);
                g.lineTo(9.4,3.9);
                g.curveTo(9.4,1.5,13,1.5,13,3.9);
                g.lineTo(13,10);
                g.lineTo(13,5.5);
                g.curveTo(13,3.2,16.5,3.2,16.5,5.5);
                g.lineTo(16.5,11);
                g.lineTo(16.5,8.5);
                g.curveTo(16.5,6.2,20,6.2,20,8.5);
                g.lineTo(20,14);
                g.curveTo(20,23,10.5,24.3,6.8,19.5);
                g.lineTo(2.3,13.3);
                g.curveTo(.9,11.3,3.2,9.3,5,11.1);
                g.lineTo(8.7,14.8);
            }
            case CONSTELLATIONS -> {
                double[][] at={{3.5,16.5},{8.5,7},{14.5,12.5},{20.5,4},{18.5,20}};
                double[] size={2.1,2.6,2.1,2.9,2.3};
                g.moveTo(at[0][0],at[0][1]);
                for (int i=1;i<4;i++) g.lineTo(at[i][0],at[i][1]);
                g.part();
                g.drawLine(at[2][0],at[2][1],at[4][0],at[4][1]);
                g.part();
                for (int i=0;i<at.length;i++) {
                    g.fillOval(at[i][0]-size[i],at[i][1]-size[i],2*size[i]);
                    g.part();
                }
            }
            case SHATTER -> {
                // A pane with cracks around the place of the hit, and the corner that has already left it.
                g.moveTo(13.4,20.4);
                g.lineTo(5.4,20.4);
                g.quadTo(2.8,20.4,2.8,17.8);
                g.lineTo(2.8,5.2);
                g.quadTo(2.8,2.6,5.4,2.6);
                g.lineTo(18,2.6);
                g.quadTo(20.6,2.6,20.6,5.2);
                g.lineTo(20.6,11.4);
                g.lineTo(15.4,13.6);
                g.closePath();
                g.part();
                g.moveTo(15.4,13.6);
                g.lineTo(10.6,10.2);
                g.lineTo(6.8,8.8);
                g.lineTo(2.8,11);
                g.part();
                g.moveTo(10.6,10.2);
                g.lineTo(12.8,6.6);
                g.lineTo(11.6,2.6);
                g.part();
                g.moveTo(10.6,10.2);
                g.lineTo(8,15.4);
                g.lineTo(9,20.4);
                g.part();
                g.moveTo(16.8,17);
                g.lineTo(21.8,14.9);
                g.lineTo(20.6,21.6);
                g.closePath();
            }
            case WIND -> {
                g.moveTo(2,8.6);
                g.lineTo(12.6,8.6);
                g.curveTo(17,8.6,16.6,2.4,12.8,2.6);
                g.quadTo(10.9,2.8,10.6,4.6);
                g.part();
                g.moveTo(2,12.8);
                g.lineTo(18,12.8);
                g.curveTo(23,12.8,22.6,6.2,18.6,6.4);
                g.part();
                g.moveTo(5,17);
                g.lineTo(13.4,17);
                g.curveTo(17.4,17,17,22.2,13.6,22);
                g.quadTo(12,21.8,11.6,20.4);
            }
            // The mask of a ball, with its two eyes.
            case MASK -> {
                g.moveTo(1.8,7.4);
                g.curveTo(5,5.2,9,5.6,12,7.4);
                g.curveTo(15,5.6,19,5.2,22.2,7.4);
                g.curveTo(22.6,13.4,20,18.4,16.2,18.4);
                g.curveTo(13.8,18.4,13.4,15.6,12,15.6);
                g.curveTo(10.6,15.6,10.2,18.4,7.8,18.4);
                g.curveTo(4,18.4,1.4,13.4,1.8,7.4);
                g.closePath();
                g.part();
                g.drawOval(5.4,9.6,4.2,3.2);
                g.drawOval(14.4,9.6,4.2,3.2);
            }
            case DICE -> {
                g.drawRoundRect(3,3,18,18,5);
                g.part();
                g.fillOval(6.9,6.9,2.7);
                g.fillOval(14.4,6.9,2.7);
                g.fillOval(10.65,10.65,2.7);
                g.fillOval(6.9,14.4,2.7);
                g.fillOval(14.4,14.4,2.7);
            }
            // A fruit with four lobes and its stalk.
            case CHORUS -> {
                // Five round lobes that meet each other.
                for (int i=0;i<5;i++) {
                    double a=Math.PI/2+i*Math.PI*.4;
                    g.arc(12+4.7*Math.cos(a),14-4.7*Math.sin(a),3.5,90+72*i-88,176);
                }
                g.part();
                g.moveTo(12,5.8);
                g.quadTo(12,2.6,15,1.6);
                g.part();
                g.fillOval(10.75,9.6,2.5);
                g.fillOval(7.65,14.6,2.5);
                g.fillOval(13.85,14.6,2.5);
            }
            // A key, and the pearl that flies out of it.
            case QUICK_PEARL -> {
                g.drawRoundRect(2,11.6,10.6,10.6,3.4);
                g.drawLine(5.6,18.6,9,18.6);
                g.part();
                g.moveTo(5.2,8.2);
                g.curveTo(5.6,4.2,8,2.4,11,3.2);
                g.part();
                g.drawOval(13.6,3.4,8.4,8.4);
            }
            // A clock whose time runs around it.
            // A picture goes up into the frame that waits for it.
            case UPLOAD -> {
                g.moveTo(2.4,15.4);
                g.lineTo(2.4,18.4);
                g.quadTo(2.4,21.6,5.6,21.6);
                g.lineTo(18.4,21.6);
                g.quadTo(21.6,21.6,21.6,18.4);
                g.lineTo(21.6,15.4);
                g.part();
                g.drawLine(12,16.4,12,2.8);
                g.moveTo(6.8,8);
                g.lineTo(12,2.8);
                g.lineTo(17.2,8);
            }
            // The frame is the cape, the other shape is the picture on it.
            case FILL -> {
                g.drawRoundRect(5.6,2,12.8,20,3.4);
                g.part();
                g.fillRoundRect(8.6,5,6.8,14,1.6);
            }
            case FIT -> {
                g.drawRoundRect(5.6,2,12.8,20,3.4);
                g.part();
                g.fillRoundRect(8.6,9,6.8,6,1.6);
            }
            case STRETCH -> {
                g.drawLine(4,2.4,20,2.4);
                g.part();
                g.drawLine(4,21.6,20,21.6);
                g.part();
                g.drawLine(12,6.4,12,17.6);
                g.moveTo(8.6,9.4);
                g.lineTo(12,6);
                g.lineTo(15.4,9.4);
                g.moveTo(8.6,14.6);
                g.lineTo(12,18);
                g.lineTo(15.4,14.6);
            }
            case TURN -> {
                g.drawRoundRect(2.4,10.4,11.2,11.2,2.8);
                g.part();
                g.moveTo(11.4,3.6);
                g.curveTo(17.2,3.6,20.4,6.8,20.4,12.6);
                g.moveTo(16.8,9.4);
                g.lineTo(20.4,13);
                g.lineTo(23,9.4);
            }
            case POWER -> {
                g.moveTo(7.2,5.9);
                g.curveTo(-.4,10.9,3.0,21.6,12,21.6);
                g.curveTo(21.0,21.6,24.4,10.9,16.8,5.9);
                g.part();
                g.drawLine(12,2.4,12,11.4);
            }
            case NIGHT -> {
                // A screen with a horizon from side to side and a large star above it.
                g.drawRoundRect(1.8,2.6,20.4,18.8,5.4);
                g.drawLine(1.8,16.6,22.2,16.6);
                g.part();
                g.moveTo(12,4.6);
                g.quadTo(13.1,8.5,17,9.6);
                g.quadTo(13.1,10.7,12,14.6);
                g.quadTo(10.9,10.7,7,9.6);
                g.quadTo(10.9,8.5,12,4.6);
                g.closePath();
            }
            case FIR -> {
                // Three rows of branches, and a star that the first part leaves free.
                g.moveTo(12,6.6);
                g.lineTo(7.4,11.6);
                g.lineTo(9.4,11.6);
                g.lineTo(4,18.2);
                g.lineTo(20,18.2);
                g.lineTo(14.6,11.6);
                g.lineTo(16.6,11.6);
                g.closePath();
                g.drawLine(12,18.2,12,22);
                g.part();
                g.drawLine(12,1.4,12,4.4);
                g.drawLine(10.5,2.9,13.5,2.9);
            }
            case FIRE -> {
                g.moveTo(12,2);
                g.curveTo(12.6,6.4,19.4,8.6,19.4,14.6);
                g.curveTo(19.4,19,16.2,22,12,22);
                g.curveTo(7.8,22,4.6,19,4.6,14.8);
                g.curveTo(4.6,12.2,5.8,10.2,7.4,8.6);
                g.quadTo(7.8,11,9.6,11.6);
                g.curveTo(9,7.6,10,4.2,12,2);
                g.closePath();
                g.part();
                g.moveTo(12,13.6);
                g.curveTo(14.6,15.4,15.2,16.6,15.2,18.2);
                g.quadTo(15.2,21.8,12,22);
                g.quadTo(8.8,21.8,8.8,18.2);
                g.curveTo(8.8,16.6,9.4,15.4,12,13.6);
                g.closePath();
            }
            case VIGNETTE -> {
                g.drawRoundRect(2,3.4,20,17.2,5);
                g.part();
                g.drawOval(6.4,7,11.2,10);
            }
            case BLIND -> {
                g.moveTo(2,10);
                g.curveTo(6.4,17.4,17.6,17.4,22,10);
                g.part();
                g.drawLine(12,15.8,12,19.6);
                g.drawLine(6.8,14.2,4.9,17.4);
                g.drawLine(17.2,14.2,19.1,17.4);
            }
            // A held block, and an arrow that leads around it.
            case VIEW_MODEL -> {
                g.moveTo(12,6.6);
                g.lineTo(17,9.3);
                g.lineTo(17,14.7);
                g.lineTo(12,17.4);
                g.lineTo(7,14.7);
                g.lineTo(7,9.3);
                g.closePath();
                g.moveTo(7,9.3);
                g.lineTo(12,12);
                g.lineTo(17,9.3);
                g.moveTo(12,12);
                g.lineTo(12,17.4);
                g.part();
                for (int i=0;i<2;i++) {
                    g.arc(12,12,9.4,90,-125);
                    g.drawLine(19.7,17.39,22.6,16.62);
                    g.drawLine(19.7,17.39,19.44,14.4);
                    g.rotate(Math.PI,12,12);
                }
            }
            // A skull over a bar.
            case BOSS_BAR -> {
                g.moveTo(8.4,12.6);
                g.lineTo(8.4,10.8);
                g.curveTo(4.4,8.8,5.6,2,12,2);
                g.curveTo(18.4,2,19.6,8.8,15.6,10.8);
                g.lineTo(15.6,12.6);
                g.closePath();
                g.fillOval(8.6,5.8,2.4);
                g.fillOval(13,5.8,2.4);
                g.part();
                g.drawRoundRect(2,16.4,20,5.2,5.2);
                g.part();
                g.drawLine(5,19,13.4,19);
            }
            case SHADOW -> {
                g.drawRoundRect(7.6,2.4,8.8,12.6,3.4);
                g.part();
                g.drawOval(3,15.8,18,5.8);
            }
            case BUBBLES -> {
                g.drawOval(3,10.6,10.6,10.6);
                g.part();
                g.drawOval(14.2,8.4,6.4,6.4);
                g.part();
                g.drawOval(8.6,2.4,4.8,4.8);
            }
            case XP_ORB -> {
                g.drawOval(5.2,5.2,13.6,13.6);
                g.part();
                g.moveTo(8.7,11.4);
                g.quadTo(9.2,8.9,11.6,8.6);
                g.part();
                g.drawLine(3.2,2.4,3.2,5.4);
                g.drawLine(1.7,3.9,4.7,3.9);
                g.part();
                g.drawLine(20.6,18.4,20.6,21.8);
                g.drawLine(18.9,20.1,22.3,20.1);
            }
            case LANGUAGE -> {
                // Two letters of two languages.
                g.drawLine(2.6,5.6,13.4,5.6);
                g.drawLine(8,3,8,5.6);
                g.moveTo(11.2,5.6);
                g.quadTo(9.9,11.2,3.4,14.2);
                g.moveTo(5.2,8.8);
                g.quadTo(7,12.4,11.2,14);
                g.part();
                g.moveTo(12,21);
                g.lineTo(16.8,10.6);
                g.lineTo(21.6,21);
                g.drawLine(13.7,17.4,19.9,17.4);
            }
            case SHADER -> {
                // A glass that takes light apart.
                g.moveTo(9.7,5.2);
                g.quadTo(11,3.2,12.3,5.2);
                g.lineTo(18,16);
                g.quadTo(19,18.6,16.6,18.6);
                g.lineTo(5.4,18.6);
                g.quadTo(3,18.6,4,16);
                g.closePath();
                g.part();
                g.drawLine(1.2,13.8,5,12);
                g.part();
                g.drawLine(16.4,8.2,21.8,5.6);
                g.part();
                g.drawLine(18.2,11.8,22.8,11.8);
                g.part();
                g.drawLine(20.2,15.6,22.6,16.7);
            }
            case PISTOL -> {
                // The slide, then the frame with the grip, then the trigger.
                g.moveTo(2.6,5.4);
                g.lineTo(21.4,5.4);
                g.lineTo(21.4,10.2);
                g.lineTo(2.6,10.2);
                g.closePath();
                g.part();
                g.moveTo(3.6,10.2);
                g.quadTo(5.2,12.6,3.4,18.2);
                g.quadTo(3,19.6,4.4,19.6);
                g.lineTo(7.8,19.6);
                g.quadTo(8.8,19.6,9.1,18.6);
                g.lineTo(10.4,14.6);
                g.lineTo(13.4,14.6);
                g.quadTo(15,14.6,15,13);
                g.lineTo(15,10.2);
                g.part();
                g.drawLine(12,10.4,11.4,12.6);
            }
            case RASENGAN -> {
                // A ball of turning threads, and the wind around it.
                g.drawOval(5.4,5.4,13.2,13.2);
                g.part();
                g.moveTo(12,8.6);
                g.curveTo(15.4,8.6,16.2,12.6,13.4,14.2);
                g.part();
                g.moveTo(12,15.4);
                g.curveTo(8.6,15.4,7.8,11.4,10.6,9.8);
                g.part();
                g.moveTo(2.2,13.8);
                g.quadTo(1.4,7.2,6.6,3.6);
                g.moveTo(21.8,10.2);
                g.quadTo(22.6,16.8,17.4,20.4);
            }
            case HOLLOW -> {
                // Two drops that melt into each other, and the waves around them.
                g.drawOval(4.6,7.6,8.8,8.8);
                g.part();
                g.drawOval(10.6,7.6,8.8,8.8);
                g.part();
                g.fillOval(10.7,10.7,2.6);
                g.part();
                g.moveTo(5.6,4.4);
                g.quadTo(12,-.4,18.4,4.4);
                g.moveTo(18.4,19.6);
                g.quadTo(12,24.4,5.6,19.6);
            }
            case CHIDORI -> {
                // The eye with its three commas, and lightning on both sides of it.
                g.drawOval(5.6,5.6,12.8,12.8);
                g.part();
                for (int i=0;i<3;i++) {
                    double a=i*2*Math.PI/3-Math.PI/2,x=12+3.5*Math.cos(a),y=12+3.5*Math.sin(a),b=a+1.05;
                    g.fillOval(x-1.35,y-1.35,2.7);
                    g.moveTo(x+.9*Math.cos(a),y+.9*Math.sin(a));
                    g.quadTo(12+4.9*Math.cos(a+.5),12+4.9*Math.sin(a+.5),12+4.0*Math.cos(b),12+4.0*Math.sin(b));
                }
                g.part();
                g.moveTo(4.6,2.4);
                g.lineTo(1.8,8.4);
                g.lineTo(4.2,9.4);
                g.lineTo(1.6,15.4);
                g.part();
                g.moveTo(19.4,21.6);
                g.lineTo(22.2,15.6);
                g.lineTo(19.8,14.6);
                g.lineTo(22.4,8.6);
            }
            case DOMAIN -> {
                // A dome above still water, and the cuts that go through it.
                g.moveTo(3.4,17.4);
                g.curveTo(3.4,5.6,20.6,5.6,20.6,17.4);
                g.part();
                g.drawLine(1.8,17.4,22.2,17.4);
                g.part();
                g.drawLine(7.6,21.2,16.4,21.2);
                g.part();
                g.drawLine(4.6,11.6,19.8,2.8);
                g.part();
                g.drawLine(8.2,14.2,20.2,9);
            }
            case BLOOD -> {
                g.moveTo(12,2.6);
                g.curveTo(15.2,7.2,18.6,10.6,18.6,14.8);
                g.curveTo(18.6,18.6,15.6,21.4,12,21.4);
                g.curveTo(8.4,21.4,5.4,18.6,5.4,14.8);
                g.curveTo(5.4,10.6,8.8,7.2,12,2.6);
                g.closePath();
                g.part();
                g.moveTo(8.8,15);
                g.quadTo(9.2,17.8,12,18.2);
            }
            case AIR_METER -> {
                // The windpipe between both lungs.
                g.drawLine(12,2.4,12,8.6);
                g.moveTo(9.4,11.4);
                g.lineTo(12,8.6);
                g.lineTo(14.6,11.4);
                g.part();
                g.moveTo(9.4,18.2);
                g.lineTo(9.4,7.6);
                g.quadTo(9.2,5,7.2,6.4);
                g.curveTo(4.2,9,2.2,13.4,2.2,18);
                g.quadTo(2.2,21.4,5.2,20.6);
                g.quadTo(9.2,20,9.4,18.2);
                g.part();
                g.moveTo(14.6,18.2);
                g.lineTo(14.6,7.6);
                g.quadTo(14.8,5,16.8,6.4);
                g.curveTo(19.8,9,21.8,13.4,21.8,18);
                g.quadTo(21.8,21.4,18.8,20.6);
                g.quadTo(14.8,20,14.6,18.2);
            }
            case TOTEM -> {
                g.drawRoundRect(7,1.6,10,8,4.4);
                g.fillOval(8.7,4.5,2.2);
                g.fillOval(13.1,4.5,2.2);
                g.moveTo(8.8,12.4);
                g.lineTo(15.2,12.4);
                g.lineTo(15.2,18.8);
                g.quadTo(15.2,22,12,22);
                g.quadTo(8.8,22,8.8,18.8);
                g.closePath();
                g.part();
                g.moveTo(8.8,12.4);
                g.lineTo(2.8,12.4);
                g.quadTo(3,16.6,8.8,16.6);
                g.part();
                g.moveTo(15.2,12.4);
                g.lineTo(21.2,12.4);
                g.quadTo(21,16.6,15.2,16.6);
            }
            // A slot with a clock in its corner.
            case SLOT_TIMER -> {
                g.moveTo(9.4,21);
                g.lineTo(5.6,21);
                g.quadTo(2.6,21,2.6,18);
                g.lineTo(2.6,5.6);
                g.quadTo(2.6,2.6,5.6,2.6);
                g.lineTo(18,2.6);
                g.quadTo(21,2.6,21,5.6);
                g.lineTo(21,8.4);
                g.part();
                g.drawOval(11,11,11,11);
                g.part();
                g.drawLine(16.5,13.8,16.5,16.5);
                g.drawLine(16.5,16.5,18.6,17.5);
            }
            // The hammer of an auction.
            case AUCTION -> {
                g.rotate(-Math.PI/4,10.2,9.4);
                g.drawRoundRect(5.6,5.4,9.2,8,2);
                g.drawLine(4.2,3.8,4.2,15);
                g.drawLine(16.2,3.8,16.2,15);
                g.rotate(Math.PI/4,10.2,9.4);
                g.drawLine(13.4,12.6,21,20.2);
                g.part();
                g.drawLine(3,21.4,13,21.4);
            }
            case PRICE_TAG -> {
                g.moveTo(3,4.8);
                g.lineTo(3,11);
                g.quadTo(3,12.2,3.8,13);
                g.lineTo(11.6,20.8);
                g.quadTo(13,22,14.4,20.8);
                g.lineTo(20.8,14.4);
                g.quadTo(22,13,20.8,11.6);
                g.lineTo(13,3.8);
                g.quadTo(12.2,3,11,3);
                g.lineTo(4.8,3);
                g.quadTo(3,3,3,4.8);
                g.closePath();
                g.part();
                g.drawOval(6.4,6.4,3.4,3.4);
            }
            case FILTER -> {
                g.moveTo(2.8,3.4);
                g.lineTo(21.2,3.4);
                g.lineTo(14.4,11.8);
                g.lineTo(14.4,17.6);
                g.lineTo(9.6,21);
                g.lineTo(9.6,11.8);
                g.closePath();
            }
            case KIT -> {
                g.moveTo(4.4,11);
                g.curveTo(4.4,3.4,19.6,3.4,19.6,11);
                g.lineTo(19.6,18.6);
                g.quadTo(19.6,21.8,16.4,21.8);
                g.lineTo(7.6,21.8);
                g.quadTo(4.4,21.8,4.4,18.6);
                g.closePath();
                g.part();
                g.moveTo(9.4,5.6);
                g.quadTo(9.4,2.2,12,2.2);
                g.quadTo(14.6,2.2,14.6,5.6);
                g.part();
                g.moveTo(8,21.8);
                g.lineTo(8,15.4);
                g.lineTo(16,15.4);
                g.lineTo(16,21.8);
                g.part();
                g.drawLine(8.6,10.6,15.4,10.6);
            }
            case ALERT -> {
                g.moveTo(10.2,3.9);
                g.quadTo(12,.9,13.8,3.9);
                g.lineTo(22,17.8);
                g.quadTo(23.6,21,20.2,21);
                g.lineTo(3.8,21);
                g.quadTo(.4,21,2,17.8);
                g.closePath();
                g.part();
                g.drawLine(12,8.6,12,13.4);
                g.drawLine(12,17.1,12,17.2);
            }
            // A player with the card at one side.
            case SIDE_LEFT, SIDE_RIGHT -> {
                boolean left=this==SIDE_LEFT;
                double x=left?16.4:7.6;
                g.drawOval(x-3.2,3.4,6.4,6.4);
                g.moveTo(x-5.4,20.6);
                g.curveTo(x-5.4,15.6,x-3.4,13.2,x,13.2);
                g.curveTo(x+3.4,13.2,x+5.4,15.6,x+5.4,20.6);
                g.part();
                g.drawRoundRect(left?1.6:15.2,7.6,7.2,5.2,2.6);
            }
            // Two sheets. The card is the one that is partly covered, or the one that covers.
            case BEHIND -> {
                g.drawRoundRect(2.4,7.4,12.4,14.2,4);
                g.part();
                g.moveTo(8.4,4.4);
                g.quadTo(8.4,2.4,10.4,2.4);
                g.lineTo(19.6,2.4);
                g.quadTo(21.6,2.4,21.6,4.4);
                g.lineTo(21.6,14.4);
                g.quadTo(21.6,16.4,19.6,16.4);
                g.lineTo(18.2,16.4);
            }
            case FRONT -> {
                g.moveTo(5.6,16.4);
                g.lineTo(4.4,16.4);
                g.quadTo(2.4,16.4,2.4,14.4);
                g.lineTo(2.4,4.4);
                g.quadTo(2.4,2.4,4.4,2.4);
                g.lineTo(13.6,2.4);
                g.quadTo(15.6,2.4,15.6,4.4);
                g.part();
                g.drawRoundRect(9.2,7.4,12.4,14.2,4);
            }
            case DURABILITY -> {
                g.moveTo(12,1.8);
                g.quadTo(14.8,3.8,18.4,3.8);
                g.lineTo(18.4,7.6);
                g.curveTo(18.4,11.4,15.8,14.2,12,15.6);
                g.curveTo(8.2,14.2,5.6,11.4,5.6,7.6);
                g.lineTo(5.6,3.8);
                g.quadTo(9.2,3.8,12,1.8);
                g.closePath();
                g.part();
                g.drawLine(3,20.6,14.6,20.6);
                g.part();
                g.drawLine(18.6,20.6,21,20.6);
            }
            case PLANET -> {
                g.drawOval(6.4,6.4,11.2,11.2);
                g.part();
                // The ring goes behind the ball.
                g.moveTo(7.0,9.6);
                g.curveTo(2.6,12.8,.9,16.2,2.4,17.4);
                g.curveTo(4.6,19.0,12.4,15.2,17.6,11.0);
                g.curveTo(21.4,7.9,23.2,5.2,21.8,4.0);
                g.curveTo(20.8,3.2,18.2,4.0,15.2,5.6);
            }
            case PALM -> {
                // The leaves first, so that the wind can move them alone.
                g.moveTo(13,8.2);
                g.quadTo(8.4,3.4,2.6,8.2);
                g.moveTo(13,8.2);
                g.quadTo(6.8,7.6,4.8,14);
                g.moveTo(13,8.2);
                g.quadTo(17.4,3.2,22,8.6);
                g.moveTo(13,8.2);
                g.quadTo(19.2,8.2,20.2,14.4);
                g.moveTo(13,8.2);
                g.quadTo(12.2,3.4,15.6,1.8);
                g.part();
                g.moveTo(13,8.2);
                g.quadTo(12.8,15.6,9.4,21.4);
                g.moveTo(3.4,21.4);
                g.lineTo(20.6,21.4);
            }
            case SUNSET -> {
                g.moveTo(5.8,15.4);
                g.quadTo(5.8,9,12,9);
                g.quadTo(18.2,9,18.2,15.4);
                g.part();
                g.drawLine(12,2.4,12,5);
                g.drawLine(3.6,6.8,5.4,8.6);
                g.drawLine(20.4,6.8,18.6,8.6);
                g.part();
                g.drawLine(1.8,15.4,22.2,15.4);
                g.drawLine(5.6,18.6,18.4,18.6);
                g.drawLine(9,21.6,15,21.6);
            }
            case SNOWFLAKE -> {
                for (int i=0;i<6;i++) {
                    double a=Math.PI/3*i-Math.PI/2,c=Math.cos(a),s=Math.sin(a);
                    g.drawLine(12,12,12+10*c,12+10*s);
                    for (int side=-1;side<=1;side+=2) {
                        double b=a+side*.86,x=12+6*c,y=12+6*s;
                        g.drawLine(x,y,x+3.4*Math.cos(b),y+3.4*Math.sin(b));
                    }
                }
            }
            case GARLAND -> {
                // A wire and three lamps on it.
                g.moveTo(1.8,5);
                g.quadTo(12,13,22.2,5);
                double[][] lamps={{5.6,10.6},{12,12.6},{18.4,10.6}};
                for (var l:lamps) {
                    g.part();
                    g.moveTo(l[0]-1.5,l[1]);
                    g.quadTo(l[0]-3.2,l[1]+4.4,l[0],l[1]+7);
                    g.quadTo(l[0]+3.2,l[1]+4.4,l[0]+1.5,l[1]);
                    g.closePath();
                }
            }
            case COMET -> {
                g.drawOval(2.4,11.6,10,10);
                g.part();
                g.drawLine(8.6,8.4,15.2,1.8);
                g.part();
                g.drawLine(13.2,11.4,21.8,2.8);
                g.part();
                g.drawLine(15.8,15.2,22.2,8.8);
            }
            case TRASH -> {
                g.moveTo(4.8,7.4);
                g.lineTo(5.8,19);
                g.quadTo(6.1,21.8,8.9,21.8);
                g.lineTo(15.1,21.8);
                g.quadTo(17.9,21.8,18.2,19);
                g.lineTo(19.2,7.4);
                g.moveTo(10,11.6);
                g.lineTo(10,17.4);
                g.moveTo(14,11.6);
                g.lineTo(14,17.4);
                g.part();
                g.moveTo(2.6,5.8);
                g.lineTo(21.4,5.8);
                g.moveTo(8.6,5.4);
                g.lineTo(9.6,2.4);
                g.lineTo(14.4,2.4);
                g.lineTo(15.4,5.4);
            }
            case SESSION -> {
                g.moveTo(5.2,5.2);
                g.curveTo(-.8,11.4,3.2,21.8,12,21.8);
                g.curveTo(17.4,21.8,21.8,17.4,21.8,12);
                g.curveTo(21.8,6.6,17.4,2.2,12,2.2);
                g.lineTo(12,5);
                g.part();
                g.drawLine(12,12,7.6,8);
                g.part();
                g.fillOval(10.4,10.4,3.2);
            }
            case JITTER -> {
                g.moveTo(1.8,12);
                g.lineTo(5.2,12);
                g.lineTo(8,5);
                g.lineTo(12,19);
                g.lineTo(15.6,7.6);
                g.lineTo(18,12);
                g.lineTo(22.2,12);
            }
            // A packet that has not arrived.
            case LOSS -> {
                g.moveTo(11,20.6);
                g.lineTo(5.6,20.6);
                g.quadTo(2.6,20.6,2.6,17.6);
                g.lineTo(2.6,6.4);
                g.quadTo(2.6,3.4,5.6,3.4);
                g.lineTo(18.4,3.4);
                g.quadTo(21.4,3.4,21.4,6.4);
                g.lineTo(21.4,11);
                g.moveTo(2.6,8.4);
                g.lineTo(21.4,8.4);
                g.part();
                g.drawLine(15,14.8,21.4,21.2);
                g.drawLine(21.4,14.8,15,21.2);
            }
            case PEARL -> {
                // The path of a throw and the pearl at its end.
                g.moveTo(2.2,20.5);
                g.curveTo(3.6,8.5,9.5,2.2,14.6,8.4);
                g.part();
                g.drawOval(11.6,11.2,10.4,10.4);
                g.part();
                g.arc(16.8,16.4,2.8,95,80);
            }
            case JUMP_PULSE -> {
                g.drawOval(1.5,12,21,9);
                g.part();
                g.drawOval(7,14.5,10,4);
                g.part();
                g.drawLine(12,9,12,2);
                g.moveTo(8,6);
                g.lineTo(12,2);
                g.lineTo(16,6);
            }
            case AURAS -> {
                g.drawOval(6,3,12,18);
                g.part();
                g.drawOval(1,9,22,7);
                g.part();
                g.fillOval(10,10.5,4);
            }
            case TRAILS -> {
                g.moveTo(17.1,1.9);
                g.quadTo(17.7,6.2,22,6.8);
                g.quadTo(17.7,7.4,17.1,11.7);
                g.quadTo(16.5,7.4,12.2,6.8);
                g.quadTo(16.5,6.2,17.1,1.9);
                g.closePath();
                g.part();
                g.moveTo(2,15);
                g.quadTo(4.6,10.7,9.2,8.9);
                g.part();
                g.moveTo(3.7,21);
                g.quadTo(6.3,14.3,12.5,11);
                g.part();
                g.moveTo(9.5,21.5);
                g.quadTo(11.4,17.6,15.4,15.2);
            }
            case SWORDS -> {
                g.tilt(-45);
                g.moveTo(10,18);
                g.lineTo(10,2.4);
                g.lineTo(12,-.8);
                g.lineTo(14,2.4);
                g.lineTo(14,18);
                g.drawLine(8.8,18,15.2,18);
                g.drawLine(12,18,12,24.4);
                g.part();
                // The second blade disappears behind the first at the crossing.
                g.tilt(45);
                g.moveTo(10,8);
                g.lineTo(10,2.4);
                g.lineTo(12,-.8);
                g.lineTo(14,2.4);
                g.lineTo(14,8);
                g.moveTo(10,15.8);
                g.lineTo(10,18);
                g.moveTo(14,15.8);
                g.lineTo(14,18);
                g.drawLine(8.8,18,15.2,18);
                g.drawLine(12,18,12,24.4);
            }
            case MAP_ZOOM -> {
                g.drawOval(2,2,15,15);
                g.drawLine(15,15,21.5,21.5);
                g.part();
                g.drawLine(6.5,9.5,12.5,9.5);
                g.drawLine(9.5,6.5,9.5,12.5);
            }
            case MAP_ROTATE -> {
                g.moveTo(3,9);
                g.curveTo(6,1,16,1,21,9);
                g.moveTo(21,4);
                g.lineTo(21,9);
                g.lineTo(16,9);
                g.moveTo(21,15);
                g.curveTo(18,23,8,23,3,15);
                g.moveTo(3,20);
                g.lineTo(3,15);
                g.lineTo(8,15);
            }
            case MINIMAP -> {
                g.drawOval(2,2,20,20);
                g.part();
                g.moveTo(16.8,7.2);
                g.lineTo(13.8,13.8);
                g.lineTo(7.2,16.8);
                g.lineTo(10.2,10.2);
                g.closePath();
            }
            case HUD -> {
                g.drawRoundRect(2,3,20,18,5);
                g.drawLine(2,9,22,9);
                g.part();
                g.drawLine(9,9,9,21);
            }
            case INVENTORY -> {
                g.drawRoundRect(3,5,18,17,5);
                g.part();
                g.moveTo(9,5);
                g.curveTo(9,.6,15,.6,15,5);
                g.part();
                g.moveTo(7.2,22);
                g.lineTo(7.2,16);
                g.quadTo(7.2,13.6,9.6,13.6);
                g.lineTo(14.4,13.6);
                g.quadTo(16.8,13.6,16.8,16);
                g.lineTo(16.8,22);
                g.part();
                g.drawLine(9,9.4,15,9.4);
            }
            case ARMOR -> {
                g.moveTo(12,2);
                g.quadTo(16,5,21,5);
                g.lineTo(21,11);
                g.curveTo(21,16,17,20,12,22);
                g.curveTo(7,20,3,16,3,11);
                g.lineTo(3,5);
                g.quadTo(8,5,12,2);
                g.closePath();
                g.part();
                g.drawLine(12,7,12,17);
            }
            case TARGET -> {
                g.drawOval(4,4,16,16);
                g.part();
                for (int i=0;i<4;i++) {
                    g.drawLine(12,1,12,6);
                    g.rotate(Math.PI/2,12,12);
                }
                g.part();
                g.fillOval(10,10,4);
            }
            case MOVE -> {
                for (int i=0;i<4;i++) {
                    g.drawLine(12,2,12,12);
                    g.drawLine(9,5,12,2);
                    g.drawLine(15,5,12,2);
                    g.part();
                    g.rotate(Math.PI/2,12,12);
                }
            }
            case BRUSH -> {
                g.moveTo(8,13);
                g.curveTo(11,9,17,3.5,19.5,2.5);
                g.quadTo(22.5,1.5,21.5,4.5);
                g.quadTo(19.5,9,12,16);
                g.closePath();
                g.moveTo(8,13);
                g.curveTo(3,13,6,19,2,20.5);
                g.curveTo(7,22.5,12,21,12,16);
            }
            case KEYBOARD -> {
                g.drawRoundRect(1,5,22,14,5);
                g.part();
                for (int x=6;x<=18;x+=4) {
                    g.fillOval(x-1,8,2);
                    g.fillOval(x-1,11,2);
                    g.part();
                }
                g.drawLine(8,15,16,15);
            }
            case CLOCK -> {
                g.drawOval(2,2,20,20);
                g.part();
                g.drawLine(12,12,12,6);
                g.part();
                g.drawLine(12,12,16,14);
            }
            case RAIN -> {
                g.moveTo(6,15);
                g.curveTo(.5,14,.5,7.5,6,7);
                g.curveTo(8,.5,17,1,18,8);
                g.curveTo(23.5,8,23.5,14.5,18,15);
                g.part();
                g.drawLine(10,14,8,19);
                g.part();
                g.drawLine(15,14,12,22);
                g.part();
                g.drawLine(18,19,17,21);
            }
            case FOG -> {
                g.moveTo(4,9);
                g.curveTo(4,3,12,.5,15,6);
                g.curveTo(18,5,21,7,21,9);
                g.part();
                g.drawLine(2,12,15,12);
                g.drawLine(19,12,22,12);
                g.part();
                g.drawLine(5,16,20,16);
                g.part();
                g.drawLine(2,20,7,20);
                g.drawLine(11,20,17,20);
            }
            case SUN -> {
                g.drawOval(7,7,10,10);
                g.part();
                for (int i=0;i<8;i++) {
                    g.drawLine(12,1,12,3);
                    g.rotate(Math.PI/4,12,12);
                }
            }
            case SPARKLES -> {
                g.moveTo(10,5);
                g.quadTo(11,12,18,13);
                g.quadTo(11,14,10,21);
                g.quadTo(9,14,2,13);
                g.quadTo(9,12,10,5);
                g.closePath();
                g.part();
                g.drawLine(18,2,18,8);
                g.drawLine(15,5,21,5);
                g.part();
                g.fillOval(18,18,3);
            }
            case LEAF -> {
                g.moveTo(20.5,2.5);
                g.curveTo(16,6,8,3,5,10);
                g.curveTo(2,17,9,23,16,19);
                g.curveTo(22,15.5,21,8,20.5,2.5);
                g.closePath();
                g.moveTo(3,21);
                g.quadTo(8,14,15,10);
            }
            case CONFIGS -> {
                g.moveTo(2,7);
                g.lineTo(12,2);
                g.lineTo(22,7);
                g.lineTo(12,12);
                g.closePath();
                for (int y=12;y<=17;y+=5) {
                    g.part();
                    g.moveTo(2,y);
                    g.lineTo(12,y+5);
                    g.lineTo(22,y);
                }
            }
            case SLIDERS -> {
                for (int y=5;y<=19;y+=7) {
                    int x=y==12?16:8;
                    g.drawLine(2,y,x-3,y);
                    g.part();
                    g.drawOval(x-2,y-2,4,4);
                    g.part();
                    g.drawLine(x+3,y,22,y);
                    g.part();
                }
            }
            case EXPAND -> {
                for (int i=0;i<2;i++) {
                    g.drawLine(4,20,10,14);
                    g.drawLine(4,20,4,13);
                    g.drawLine(4,20,11,20);
                    g.part();
                    g.rotate(Math.PI,12,12);
                }
            }
            case ERASER -> {
                g.moveTo(9.4,20.6);
                g.lineTo(3.2,14.4);
                g.quadTo(1.9,13.1,3.2,11.8);
                g.lineTo(11.8,3.2);
                g.quadTo(13.1,1.9,14.4,3.2);
                g.lineTo(20.8,9.6);
                g.quadTo(22.1,10.9,20.8,12.2);
                g.lineTo(12.4,20.6);
                g.closePath();
                g.moveTo(7.4,7.6);
                g.lineTo(16.4,16.6);
                g.part();
                g.drawLine(15.6,20.8,21.6,20.8);
            }
            case BUCKET -> {
                g.moveTo(10.2,2.6);
                g.lineTo(18.4,10.8);
                g.lineTo(10,19.2);
                g.quadTo(8.6,20.6,7.2,19.2);
                g.lineTo(2.2,14.2);
                g.quadTo(.8,12.8,2.2,11.4);
                g.lineTo(10.6,3);
                g.moveTo(1.8,12.8);
                g.lineTo(16.4,12.8);
                g.part();
                g.moveTo(20.6,14.6);
                g.curveTo(18.6,17.4,18.2,18.4,18.2,19.4);
                g.curveTo(18.2,22.6,23,22.6,23,19.4);
                g.curveTo(23,18.4,22.6,17.4,20.6,14.6);
                g.closePath();
            }
            case UNDO, REDO -> {
                double m=this==UNDO?1:-1;
                g.moveTo(12-3.6*m,3.4);
                g.lineTo(12-9*m,8.8);
                g.lineTo(12-3.6*m,14.2);
                g.moveTo(12-9*m,8.8);
                g.lineTo(12+3*m,8.8);
                g.curveTo(12+11.4*m,8.8,12+11.4*m,20.4,12+3*m,20.4);
                g.lineTo(12-3*m,20.4);
            }
            case DROPPER -> {
                g.moveTo(9,9);
                g.lineTo(3.5,14.5);
                g.lineTo(3,21);
                g.lineTo(9.5,20.5);
                g.lineTo(15,15);
                g.moveTo(8,8);
                g.lineTo(16,16);
                g.moveTo(10,10);
                g.lineTo(16,4);
                g.curveTo(20,0,24,5,20,9);
                g.lineTo(14,14);
                g.part();
                g.drawLine(4,16,10,16);
            }
            case KEY -> {
                g.moveTo(9,12);
                g.curveTo(6,4,16,-1,20,5);
                g.curveTo(24,11,18,17,12,15);
                g.lineTo(10,17);
                g.lineTo(7,17);
                g.lineTo(7,20);
                g.lineTo(5,22);
                g.lineTo(2,22);
                g.lineTo(2,19);
                g.closePath();
                g.fillOval(15,6,3);
            }
            case FULLBRIGHT -> {
                // Bulb outline + glowing filaments/rays (part 0 = bulb, part 1 = rays, part 2 = base)
                g.moveTo(9,15.5);
                g.curveTo(6.2,13.6,5.2,10.2,6.4,7.1);
                g.curveTo(7.5,4.2,10.2,3,12,3);
                g.curveTo(13.8,3,16.5,4.2,17.6,7.1);
                g.curveTo(18.8,10.2,17.8,13.6,15,15.5);
                g.lineTo(14.5,17.2);
                g.lineTo(9.5,17.2);
                g.closePath();
                g.part();
                g.drawLine(12,.8,12,1.6);
                g.drawLine(3.2,4.4,4.2,5.4);
                g.drawLine(20.8,4.4,19.8,5.4);
                g.drawLine(1.8,10.5,3,10.5);
                g.drawLine(22.2,10.5,21,10.5);
                g.part();
                g.drawLine(9.5,19.5,14.5,19.5);
                g.drawLine(10.5,21.8,13.5,21.8);
            }
            case MOTION_BLUR -> {
                // Moving circle with trailing speed arcs
                g.drawOval(10.5,6.5,11,11);
                g.part();
                g.drawLine(2.2,8.5,8.2,8.5);
                g.part();
                g.drawLine(4.2,12,7.8,12);
                g.part();
                g.drawLine(2.2,15.5,8.2,15.5);
            }
            case TARGET_ESP -> {
                // Corner brackets around an orbiting diamond reticle
                g.moveTo(3,8); g.lineTo(3,3.5); g.quadTo(3,3,3.5,3); g.lineTo(8,3);
                g.moveTo(16,3); g.lineTo(20.5,3); g.quadTo(21,3,21,3.5); g.lineTo(21,8);
                g.moveTo(21,16); g.lineTo(21,20.5); g.quadTo(21,21,20.5,21); g.lineTo(16,21);
                g.moveTo(8,21); g.lineTo(3.5,21); g.quadTo(3,21,3,20.5); g.lineTo(3,16);
                g.part();
                g.moveTo(12,7.4);
                g.lineTo(16.6,12);
                g.lineTo(12,16.6);
                g.lineTo(7.4,12);
                g.closePath();
                g.part();
                g.fillOval(10.7,10.7,2.6);
            }
            case ZOOM -> {
                // Spyglass lens ring + inner zoom ring + handle
                g.drawOval(3.2,3.2,13.2,13.2);
                g.part();
                g.drawOval(6.4,6.4,6.8,6.8);
                g.part();
                g.drawLine(14.6,14.6,20.8,20.8);
            }
            case FREELOOK -> {
                // An eye, and an arrow that goes around above it.
                g.moveTo(2.8,15);
                g.curveTo(7.2,8.4,16.8,8.4,21.2,15);
                g.curveTo(16.8,21.6,7.2,21.6,2.8,15);
                g.closePath();
                g.part();
                g.drawOval(10,13,4,4);
                g.part();
                g.moveTo(4.2,6.8);
                g.curveTo(7.6,1.4,15.8,1.2,19.6,6.4);
                g.moveTo(19.8,2.2);
                g.lineTo(19.8,6.6);
                g.lineTo(15.4,6.6);
            }
            case FAKE_PLAYER -> {
                // Dashed/ghost silhouette person with subtle plus marker
                g.drawOval(7.2,3.2,7.6,7.6);
                g.part();
                g.moveTo(3.4,20.6);
                g.curveTo(3.8,14.2,18.2,14.2,18.6,20.6);
                g.part();
                g.drawLine(19.6,4.8,19.6,9.8);
                g.drawLine(17.1,7.3,22.1,7.3);
            }
            case SPAWNER -> {
                // The cage, its bars and what turns inside.
                g.drawRoundRect(3,3,18,18,2.6);
                g.part();
                for (double at:new double[]{9,15}) {
                    g.drawLine(at,3,at,5.8);
                    g.drawLine(at,18.2,at,21);
                    g.drawLine(3,at,5.8,at);
                    g.drawLine(18.2,at,21,at);
                }
                g.part();
                g.moveTo(12,8);
                g.lineTo(16,12);
                g.lineTo(12,16);
                g.lineTo(8,12);
                g.closePath();
            }
            case BEACON -> {
                // The block of glass with its core, and the light above it.
                g.drawRoundRect(4.4,9.4,15.2,12.6,2.2);
                g.part();
                g.drawRoundRect(9.2,13.4,5.6,5,1);
                g.part();
                g.drawLine(12,1.6,12,6.4);
                g.part();
                g.drawLine(7.4,4,7.4,6.4);
                g.drawLine(16.6,4,16.6,6.4);
            }
            case MACE -> {
                // The handle with its knob, then the heavy head with a band around it.
                g.tilt(45);
                g.drawRoundRect(6.9,2.4,10.2,10.2,2.6);
                g.drawLine(12,12.6,12,24.2);
                g.drawLine(9.4,24.2,14.6,24.2);
                g.part();
                g.drawLine(6.9,7.5,17.1,7.5);
            }
            case ENCHANT -> {
                // Open book + floating sparkle star
                g.moveTo(12,8.2);
                g.curveTo(9.2,6.4,5.4,6.4,3,7.8);
                g.lineTo(3,19);
                g.curveTo(5.4,17.6,9.2,17.6,12,19.4);
                g.curveTo(14.8,17.6,18.6,17.6,21,19);
                g.lineTo(21,7.8);
                g.curveTo(18.6,6.4,14.8,6.4,12,8.2);
                g.drawLine(12,8.2,12,19.4);
                g.part();
                g.drawLine(12,2.2,12,5.6);
                g.drawLine(10.3,3.9,13.7,3.9);
            }
            case HOURGLASS -> {
                g.drawLine(5,2.5,19,2.5);
                g.drawLine(5,21.5,19,21.5);
                g.moveTo(6.8,2.5);
                g.lineTo(6.8,6);
                g.quadTo(6.8,8,10.6,12);
                g.quadTo(6.8,16,6.8,18);
                g.lineTo(6.8,21.5);
                g.moveTo(17.2,2.5);
                g.lineTo(17.2,6);
                g.quadTo(17.2,8,13.4,12);
                g.quadTo(17.2,16,17.2,18);
                g.lineTo(17.2,21.5);
                g.part();
                // The sand.
                g.drawLine(9.6,18.2,14.4,18.2);
            }
            case CHUNKS -> {
                // Three tiles of land, one above the other.
                for (double y:new double[]{6.8,12,17.2}) {
                    if (y>7) g.part();
                    g.moveTo(y<7?12:3,y<7?1.8:y);
                    if (y<7) {
                        g.lineTo(21,6.8);
                        g.lineTo(12,11.8);
                        g.lineTo(3,6.8);
                        g.closePath();
                    } else {
                        g.lineTo(12,y+5);
                        g.lineTo(21,y);
                    }
                }
            }
            case RISE, DROP -> {
                // A tile of land and the way it takes.
                double y=this==RISE?0:-11.6;
                g.moveTo(12,12.6+y);
                g.lineTo(21,17.2+y);
                g.lineTo(12,21.8+y);
                g.lineTo(3,17.2+y);
                g.closePath();
                g.part();
                if (this==RISE) {
                    g.drawLine(12,9.4,12,2);
                    g.moveTo(8.4,5.4);
                    g.lineTo(12,1.8);
                    g.lineTo(15.6,5.4);
                } else {
                    g.drawLine(12,14.4,12,21.8);
                    g.moveTo(8.4,18.4);
                    g.lineTo(12,22);
                    g.lineTo(15.6,18.4);
                }
            }
            case GLIDE -> {
                g.moveTo(14.4,7.4);
                g.lineTo(22,12);
                g.lineTo(14.4,16.6);
                g.lineTo(6.8,12);
                g.closePath();
                g.part();
                g.drawLine(1.6,8.4,7.4,8.4);
                g.drawLine(1,12,3.6,12);
                g.drawLine(1.6,15.6,7.4,15.6);
            }
            case BOW -> {
                g.tilt(45);
                g.moveTo(2.4,11.6);
                g.curveTo(5,2.2,19,2.2,21.6,11.6);
                g.part();
                g.moveTo(2.4,11.6);
                g.lineTo(12,16.4);
                g.lineTo(21.6,11.6);
                g.part();
                g.drawLine(12,-1.2,12,20.6);
                g.moveTo(8.9,1.9);
                g.lineTo(12,-1.2);
                g.lineTo(15.1,1.9);
            }
            case TRIDENT -> {
                g.tilt(45);
                g.drawLine(12,-.4,12,24.4);
                g.moveTo(9,2.6);
                g.lineTo(12,-.4);
                g.lineTo(15,2.6);
                g.moveTo(5.8,4.2);
                g.lineTo(5.8,6.8);
                g.quadTo(5.8,12.8,12,12.8);
                g.quadTo(18.2,12.8,18.2,6.8);
                g.lineTo(18.2,4.2);
            }
            case MOB -> {
                g.drawRoundRect(3,3.4,18,17.2,3.2);
                g.part();
                g.fillOval(6.8,7.8,3.4);
                g.fillOval(13.8,7.8,3.4);
                g.part();
                g.moveTo(8.2,17.4);
                g.lineTo(8.2,15);
                g.lineTo(12,12.6);
                g.lineTo(15.8,15);
                g.lineTo(15.8,17.4);
            }
            case THROW -> {
                g.drawOval(12.2,2.4,9.4,9.4);
                g.part();
                g.drawLine(9.6,9,3,15.6);
                g.drawLine(11.4,13.4,5.4,19.4);
                g.drawLine(15.6,15,11.4,19.2);
            }
            case ANGLE -> {
                // What the eye takes in.
                g.moveTo(21.4,3.4);
                g.lineTo(3,12);
                g.lineTo(21.4,20.6);
                g.part();
                g.moveTo(14.2,6.8);
                g.quadTo(17.4,12,14.2,17.2);
                g.part();
                g.fillOval(18.6,10.4,3.2);
            }
            case HIGHLIGHT -> {
                // A sword with light around it.
                g.drawLine(6.2,17.8,16.6,7.4);
                g.drawLine(4.2,13.6,10.4,19.8);
                g.drawLine(3.4,20.6,6.2,17.8);
                g.part();
                g.drawLine(12.6,3,11.8,1.4);
                g.drawLine(17.4,2.6,18.2,1);
                g.drawLine(21.4,6.6,23,5.8);
                g.drawLine(21,11.4,22.6,12.2);
            }
            case CUBE -> {
                g.drawRoundRect(2.4,7.6,14,14,2.4);
                g.part();
                g.moveTo(3.4,7.8);
                g.lineTo(8,2.8);
                g.lineTo(19.6,2.8);
                g.quadTo(21.4,2.8,21.4,4.6);
                g.lineTo(21.4,16);
                g.lineTo(16.4,20.8);
                g.part();
                g.drawLine(16,8,21,3.2);
            }
            case ARC -> {
                // The way of an arrow and the place it hits.
                g.moveTo(1.8,14.2);
                g.curveTo(4.4,.2,15.8,-.2,16.4,17);
                g.moveTo(13.6,14.2);
                g.lineTo(16.4,17);
                g.lineTo(19.2,14.2);
                g.part();
                g.moveTo(11.2,16.4);
                g.curveTo(8.6,18.2,10,21.8,16.4,21.8);
                g.curveTo(22.8,21.8,24.2,18.2,21.6,16.4);
            }
            case HITBOX -> {
                g.drawOval(9.4,4.6,5.2,5.2);
                g.moveTo(7.8,19.4);
                g.lineTo(7.8,16);
                g.quadTo(7.8,12.8,11,12.8);
                g.lineTo(13,12.8);
                g.quadTo(16.2,12.8,16.2,16);
                g.lineTo(16.2,19.4);
                g.part();
                for (int i=0;i<4;i++) {
                    double x=i%2==0?2.4:21.6,y=i<2?2.4:21.6,dx=i%2==0?1:-1,dy=i<2?1:-1;
                    g.moveTo(x,y+4.6*dy);
                    g.lineTo(x,y+1.6*dy);
                    g.quadTo(x,y,x+1.6*dx,y);
                    g.lineTo(x+4.6*dx,y);
                }
            }
            case TNT -> {
                g.drawRoundRect(3,8.6,18,13,3.6);
                g.drawLine(3,12.8,21,12.8);
                g.drawLine(3,17.4,21,17.4);
                g.part();
                g.moveTo(12,8.6);
                g.quadTo(12,4.2,15.4,4.2);
                g.part();
                g.drawLine(18.4,4.2,20.8,4.2);
                g.drawLine(17.4,2.4,18.8,1);
                g.drawLine(17.4,6,18.2,6.8);
            }
            case HELPER -> {
                // A magic wand.
                g.drawLine(3,21,13.4,10.6);
                g.drawLine(10.8,8,16,13.2);
                g.part();
                g.moveTo(18,1.8);
                g.quadTo(18.4,5.6,22.2,6);
                g.quadTo(18.4,6.4,18,10.2);
                g.quadTo(17.6,6.4,13.8,6);
                g.quadTo(17.6,5.6,18,1.8);
                g.closePath();
                g.part();
                g.drawLine(6.6,3,6.6,6.6);
                g.drawLine(4.8,4.8,8.4,4.8);
                g.part();
                g.drawLine(19.4,15.8,19.4,19.4);
                g.drawLine(17.6,17.6,21.2,17.6);
            }
            case COMMAND -> {
                g.drawRoundRect(2,3.4,20,17.2,4);
                g.moveTo(6.4,8.6);
                g.lineTo(10,12);
                g.lineTo(6.4,15.4);
                g.part();
                g.drawLine(12.6,15.6,17.4,15.6);
            }
            case HAMMER -> {
                g.tilt(45);
                g.drawRoundRect(5.4,2,13.2,7,2.6);
                g.drawLine(9.2,2,9.2,9);
                g.drawLine(12,9,12,24.4);
            }
            case HEAL -> {
                g.moveTo(12,21);
                g.curveTo(4,15.6,1.8,11.8,2,8.4);
                g.curveTo(2.4,3.2,8.8,1.6,12,6.2);
                g.curveTo(15.2,1.6,21.6,3.2,22,8.4);
                g.curveTo(22.2,11.8,20,15.6,12,21);
                g.closePath();
                g.part();
                g.drawLine(12,9,12,14.6);
                g.drawLine(9.2,11.8,14.8,11.8);
            }
            case COIN -> {
                g.drawOval(2,2,20,20);
                g.part();
                g.moveTo(15.4,8.8);
                g.quadTo(14.4,7.4,12,7.4);
                g.curveTo(7.8,7.4,8,11.6,12,12);
                g.curveTo(16.2,12.4,16.2,16.6,12,16.6);
                g.quadTo(9.6,16.6,8.6,15.2);
                g.drawLine(12,5.4,12,7.4);
                g.drawLine(12,16.6,12,18.6);
            }
            case CART -> {
                g.moveTo(2,6);
                g.lineTo(4.4,15.4);
                g.quadTo(4.8,16.8,6.2,16.8);
                g.lineTo(17.8,16.8);
                g.quadTo(19.2,16.8,19.6,15.4);
                g.lineTo(22,6);
                g.part();
                g.moveTo(6.6,9.6);
                g.lineTo(9.2,5);
                g.lineTo(14.8,5);
                g.lineTo(17.4,9.6);
                g.closePath();
                g.part();
                g.drawOval(5.6,18.2,4,4);
                g.part();
                g.drawOval(14.4,18.2,4,4);
            }
            case COMBO -> {
                // Two blows, one after the other.
                g.moveTo(3.4,12.6);
                g.lineTo(9.4,3);
                g.lineTo(9.4,10);
                g.lineTo(13.4,10);
                g.lineTo(7.4,19.6);
                g.lineTo(7.4,12.6);
                g.closePath();
                g.part();
                for (double y:new double[]{8.4,14.2}) {
                    if (y>9) g.part();
                    g.moveTo(15.4,y+3);
                    g.lineTo(18.6,y);
                    g.lineTo(21.8,y+3);
                }
            }
            case RADIUS -> {
                g.drawOval(2,2,20,20);
                g.part();
                g.fillOval(10.4,10.4,3.2);
                g.part();
                g.drawLine(15.6,10,18.6,7.2);
            }
            case LOCK -> {
                g.drawRoundRect(4,10.4,16,11.2,3.6);
                g.fillOval(10.6,14.4,2.8);
                g.part();
                g.moveTo(7.6,10.4);
                g.lineTo(7.6,7);
                g.curveTo(7.6,.8,16.4,.8,16.4,7);
                g.lineTo(16.4,10.4);
            }
            case REPORT -> {
                g.drawLine(4,2.4,4,21.6);
                g.part();
                g.moveTo(4,3.6);
                g.quadTo(8,1.4,12,3.6);
                g.quadTo(16,5.8,20,3.6);
                g.lineTo(20,13.6);
                g.quadTo(16,15.8,12,13.6);
                g.quadTo(8,11.4,4,13.6);
            }
            case REGION -> {
                g.drawRoundRect(2.6,2.6,18.8,18.8,2.4);
                g.part();
                for (int i=0;i<4;i++) {
                    g.fillOval(1,1,3.2);
                    g.rotate(Math.PI/2,12,12);
                }
                g.part();
                g.moveTo(12,7);
                g.lineTo(16.4,8.6);
                g.quadTo(16.4,14.4,12,16.8);
                g.quadTo(7.6,14.4,7.6,8.6);
                g.closePath();
            }
            case BLOCKED -> {
                g.drawOval(2.6,2.6,18.8,18.8);
                g.part();
                g.drawLine(5.6,5.6,18.4,18.4);
            }
            case EMOTE -> {
                // Somebody who dances.
                g.drawOval(9.4,1.6,5.2,5.2);
                g.part();
                g.moveTo(12,9.8);
                g.lineTo(12,14.8);
                g.lineTo(8,21.8);
                g.moveTo(12,14.8);
                g.lineTo(16,17.2);
                g.lineTo(15,21.8);
                g.part();
                g.moveTo(12,9.8);
                g.lineTo(6.6,9.4);
                g.lineTo(4.2,4.4);
                g.part();
                g.moveTo(12,9.8);
                g.lineTo(17.2,11.4);
                g.lineTo(20,6.8);
            }
            case EVENTS -> {
                // A calendar with a star on its day.
                g.drawRoundRect(3,4.4,18,17.2,4.8);
                g.drawLine(3,9.4,21,9.4);
                g.part();
                g.drawLine(8,2.2,8,6.2);
                g.drawLine(16,2.2,16,6.2);
                g.part();
                g.moveTo(12,11.8);
                g.quadTo(12.5,15,15.7,15.5);
                g.quadTo(12.5,16,12,19.2);
                g.quadTo(11.5,16,8.3,15.5);
                g.quadTo(11.5,15,12,11.8);
                g.closePath();
            }
            case WAYPOINT -> {
                // The pin and the ring where it touches the ground.
                g.moveTo(12,17.6);
                g.curveTo(7.4,12.6,6,10.6,6,7.9);
                g.curveTo(6,0,18,0,18,7.9);
                g.curveTo(18,10.6,16.6,12.6,12,17.6);
                g.closePath();
                g.part();
                g.drawOval(9.8,5.6,4.4,4.4);
                g.part();
                g.moveTo(6.8,17);
                g.curveTo(.4,18.4,1.6,22.2,12,22.2);
                g.curveTo(22.4,22.2,23.6,18.4,17.2,17);
            }
            case MARKER -> {
                // The mark over a place and the call that goes out from it.
                g.moveTo(12,4.6);
                g.lineTo(15.9,10.2);
                g.lineTo(12,19.4);
                g.lineTo(8.1,10.2);
                g.closePath();
                g.part();
                g.arc(12,10.4,7.4,-36,72);
                g.arc(12,10.4,7.4,144,72);
                g.part();
                g.arc(12,10.4,10.8,-36,72);
                g.arc(12,10.4,10.8,144,72);
            }
            case ACCOUNTS -> {
                g.drawOval(9.3,6,5.4,5.4);
                g.moveTo(7.2,17.2);
                g.curveTo(7.4,14.8,9.2,13.8,12,13.8);
                g.curveTo(14.8,13.8,16.6,14.8,16.8,17.2);
                g.part();
                around(g);
            }
            case ASPECT -> {
                g.drawRoundRect(7.3,4.6,9.4,14.8,3.4);
                g.part();
                g.moveTo(4.4,8.8);
                g.lineTo(1.8,12);
                g.lineTo(4.4,15.2);
                g.part();
                g.moveTo(19.6,8.8);
                g.lineTo(22.2,12);
                g.lineTo(19.6,15.2);
            }
            case PICKAXE -> {
                g.tilt(45);
                g.drawLine(12,5,12,24.4);
                g.moveTo(2.6,8.8);
                g.quadTo(12,-7.6,21.4,8.8);
                g.quadTo(12,1.2,2.6,8.8);
                g.closePath();
            }
            case SLOT_LOCK -> {
                g.drawRoundRect(2.2,2.2,19.6,19.6,5.6);
                g.part();
                g.drawRoundRect(7.2,11,9.6,6.8,2.4);
                g.part();
                g.moveTo(9.2,11);
                g.lineTo(9.2,9.2);
                g.curveTo(9.2,5.4,14.8,5.4,14.8,9.2);
                g.lineTo(14.8,11);
            }
            case REFILL -> {
                g.moveTo(12,6.2);
                g.lineTo(17,9.1);
                g.lineTo(17,14.9);
                g.lineTo(12,17.8);
                g.lineTo(7,14.9);
                g.lineTo(7,9.1);
                g.closePath();
                g.moveTo(7,9.1);
                g.lineTo(12,12);
                g.lineTo(17,9.1);
                g.moveTo(12,12);
                g.lineTo(12,17.8);
                g.part();
                around(g);
            }
            case PENCIL -> {
                g.moveTo(3.6,20.4);
                g.lineTo(4.6,15.6);
                g.lineTo(15.4,4.8);
                g.quadTo(17.3,2.9,19.2,4.8);
                g.quadTo(21.1,6.7,19.2,8.6);
                g.lineTo(8.4,19.4);
                g.closePath();
                g.drawLine(13,7.2,16.8,11);
                g.part();
                g.drawLine(13.4,20.8,20.6,20.8);
            }
            case EYE_OFF -> {
                g.moveTo(1.5,12);
                g.curveTo(6,2.4,18,2.4,22.5,12);
                g.curveTo(18,21.6,6,21.6,1.5,12);
                g.closePath();
                g.part();
                g.drawLine(4.4,20.4,19.6,3.6);
            }
            case SHIELD -> {
                g.moveTo(5.6,2.6);
                g.lineTo(18.4,2.6);
                g.quadTo(20,2.6,20,4.2);
                g.lineTo(20,12.4);
                g.quadTo(20,18.4,12,21.8);
                g.quadTo(4,18.4,4,12.4);
                g.lineTo(4,4.2);
                g.quadTo(4,2.6,5.6,2.6);
                g.closePath();
                g.part();
                g.drawRoundRect(9.2,7,5.6,6.8,2);
            }
            case CHEST -> {
                g.moveTo(3,11);
                g.lineTo(3,18.4);
                g.quadTo(3,20.8,5.4,20.8);
                g.lineTo(18.6,20.8);
                g.quadTo(21,20.8,21,18.4);
                g.lineTo(21,11);
                g.closePath();
                g.part();
                g.moveTo(3,11);
                g.lineTo(3,8);
                g.quadTo(3,3.6,7.4,3.6);
                g.lineTo(16.6,3.6);
                g.quadTo(21,3.6,21,8);
                g.lineTo(21,11);
                g.part();
                g.drawLine(12,11,12,14.6);
            }
            case VOLCANO -> {
                g.moveTo(1.8,21.4);
                g.lineTo(8.2,10);
                g.lineTo(15.8,10);
                g.lineTo(22.2,21.4);
                g.closePath();
                g.moveTo(9.8,10);
                g.quadTo(10,14.4,12,14.4);
                g.quadTo(14,14.4,14.2,10);
                double[][] sparks={{12,6.4,12,2.2},{7.8,6.4,5.8,3.2},{16.2,6.4,18.2,3.2}};
                for (var s:sparks) {
                    g.part();
                    g.drawLine(s[0],s[1],s[2],s[3]);
                }
            }
            case AIRDROP -> {
                g.moveTo(2.4,10);
                g.curveTo(2.4,-1,21.6,-1,21.6,10);
                g.quadTo(18.4,7.4,15.2,10);
                g.quadTo(12,7.4,8.8,10);
                g.quadTo(5.6,7.4,2.4,10);
                g.closePath();
                g.drawLine(2.4,10,8.6,15.8);
                g.drawLine(21.6,10,15.4,15.8);
                g.part();
                g.drawRoundRect(8,15.4,8,6.6,2);
            }
            case THUMB -> {
                g.drawRoundRect(2.6,10.4,4.8,11,1.8);
                g.moveTo(7.4,12);
                g.lineTo(11.2,3.8);
                g.quadTo(11.8,2.4,13.2,2.8);
                g.quadTo(15.4,3.6,14.8,6.2);
                g.lineTo(14,9.6);
                g.lineTo(18.8,9.6);
                g.quadTo(21.6,9.6,21.2,12.4);
                g.lineTo(20,18.8);
                g.quadTo(19.5,21.4,17,21.4);
                g.lineTo(11.4,21.4);
                g.quadTo(9.4,21.4,7.4,20);
            }
            case CIGAR -> {
                g.moveTo(2.8,17.6);
                g.lineTo(17.4,13.4);
                g.lineTo(18.7,17.8);
                g.lineTo(4.1,22);
                g.closePath();
                g.drawLine(13.6,14.5,14.9,18.9);
                g.part();
                g.moveTo(18,10.4);
                g.curveTo(15,8,20.4,6,17.4,2);
                g.part();
                g.moveTo(22,10.8);
                g.curveTo(20,8.8,23,7.4,21.6,5);
            }
            case GLASSES -> {
                g.moveTo(1.4,8.4);
                g.lineTo(10.2,8.4);
                g.lineTo(9.6,13);
                g.quadTo(9.2,16.2,6.2,16.2);
                g.quadTo(3.2,16.2,2.6,13);
                g.closePath();
                g.moveTo(22.6,8.4);
                g.lineTo(13.8,8.4);
                g.lineTo(14.4,13);
                g.quadTo(14.8,16.2,17.8,16.2);
                g.quadTo(20.8,16.2,21.4,13);
                g.closePath();
                g.part();
                g.drawLine(10.2,8.4,13.8,8.4);
                g.drawLine(5,12.8,7,10.8);
                g.drawLine(17,12.8,19,10.8);
            }
            case SKULL -> {
                g.moveTo(7.6,16.4);
                g.curveTo(.2,12.8,2.4,2,12,2);
                g.curveTo(21.6,2,23.8,12.8,16.4,16.4);
                g.part();
                g.fillOval(6.9,8.2,3.8);
                g.fillOval(13.3,8.2,3.8);
                g.part();
                g.drawRoundRect(7.6,16.4,8.8,5.4,2);
                g.drawLine(12,18.6,12,21.4);
            }
            case ALTAR -> {
                g.drawLine(2.8,13.4,21.2,13.4);
                g.drawLine(6.8,13.4,8.4,21.2);
                g.drawLine(17.2,13.4,15.6,21.2);
                g.drawLine(5,21.2,19,21.2);
                g.part();
                g.moveTo(12,1.8);
                g.curveTo(16.4,5.6,16,9.8,12,9.8);
                g.curveTo(8,9.8,7.6,5.6,12,1.8);
                g.closePath();
            }
            case GEYSER -> {
                g.moveTo(2.2,21);
                g.quadTo(7.6,20.8,8.8,16.4);
                g.moveTo(21.8,21);
                g.quadTo(16.4,20.8,15.2,16.4);
                g.part();
                g.drawLine(12,20.4,12,8.6);
                g.part();
                g.moveTo(10,5.8);
                g.curveTo(9,1.4,4,2.4,4,9);
                g.part();
                g.moveTo(14,5.8);
                g.curveTo(15,1.4,20,2.4,20,9);
            }
            case GEM -> {
                g.moveTo(6.8,3.4);
                g.lineTo(17.2,3.4);
                g.lineTo(22,9.4);
                g.lineTo(12,21.2);
                g.lineTo(2,9.4);
                g.closePath();
                g.drawLine(2,9.4,22,9.4);
                g.part();
                // The facet in the middle.
                g.moveTo(12,3.4);
                g.lineTo(8,9.4);
                g.lineTo(12,21.2);
                g.lineTo(16,9.4);
                g.closePath();
            }
            case GRAPHICS_CARD -> {
                // The metal plate, the board with its cover and the contacts.
                g.moveTo(.9,2.6);
                g.lineTo(2.4,2.6);
                g.lineTo(2.4,21.6);
                g.moveTo(2.4,4.6);
                g.lineTo(20.9,4.6);
                g.quadTo(23.1,4.6,23.1,6.8);
                g.lineTo(23.1,15.4);
                g.quadTo(23.1,17.6,20.9,17.6);
                g.lineTo(2.4,17.6);
                g.moveTo(6.4,17.6);
                g.lineTo(6.4,20.6);
                g.lineTo(14.4,20.6);
                g.lineTo(14.4,17.6);
                // Two fans with their blades.
                for (double x:new double[]{8,17.5}) {
                    g.part();
                    g.drawOval(x-3.6,7.5,7.2,7.2);
                    g.drawLine(x-1,10.1,x+1,12.1);
                }
            }
            case ACOUSTICS -> {
                // Sound source point, angled room bounce ray, and concentric acoustic wavefront arcs.
                g.fillOval(3.8,10.2,3.6);
                g.part();
                g.drawLine(7.6,12,13.6,5.8);
                g.drawLine(13.6,5.8,20.2,12);
                g.part();
                g.moveTo(11.4,8.6);
                g.quadTo(14.8,12,11.4,15.4);
                g.part();
                g.moveTo(15.2,6.4);
                g.quadTo(20.6,12,15.2,17.6);
            }
        }
    }
}
