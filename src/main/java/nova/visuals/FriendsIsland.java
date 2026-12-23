package nova.visuals;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Small voxel diorama in front of Home's living landscape. Built once, on the page painter. */
final class FriendsIsland {
    private static final int R=13, LOW=-10, HIGH=17;
    private final int[][][] voxels=new int[HIGH-LOW+1][2*R+1][2*R+1];
    private final Random dice=new Random(314159);
    private static BufferedImage island;

    static void draw(Graphics2D canvas,int center,int ground) {
        if (island==null) island=new FriendsIsland().build();
        canvas.drawImage(island,center-264,ground-250,528,436,null);
    }
    private void set(int x,int y,int z,int color) {
        voxels[y-LOW][x+R][z+R]=color;
    }
    private int get(int x,int y,int z) {
        return Math.max(Math.abs(x),Math.abs(z))>R || y>HIGH || y<LOW?0:voxels[y-LOW][x+R][z+R];
    }
    private static int shade(int color,double f) {
        int r=(int)Math.min(255,(color>>16&255)*f),g=(int)Math.min(255,(color>>8&255)*f),b=(int)Math.min(255,(color&255)*f);
        return r<<16|g<<8|b;
    }
    private int vary(int color) { return shade(color,.88+.21*dice.nextDouble()); }
    private void tree(int x,int z,int h,boolean blossom) {
        for (int i=0;i<h;i++) set(x,i,z,0x694034);
        for (int i=-3;i<=1;i++) {
            int r=blossom?(i==-3 || i==1?1:2):i==1?0:i>=-1?1:2;
            for (int a=-r;a<=r;a++) for (int b=-r;b<=r;b++) {
                if (r>0 && Math.abs(a)+Math.abs(b)==2*r && dice.nextBoolean()) continue;
                int c=blossom?i<0?0xe58192:0xffaabb:i<0?0x317052:0x529459;
                set(x+a,h+i,z,vary(c));
            }
        }
    }
    private void house() {
        for (int y=0;y<=8;y++) for (int x=-3;x<=3;x++) for (int z=-5;z<=0;z++) {
            if (y>8-Math.abs(x)) continue;
            int c=(y==0?0x93847c:y==5 || Math.abs(x)==3 || (x==0 && y>=6)?0x7d4430:0xffd494);
            if (y>=2 && y<=3 && (z==0 && Math.abs(x)==2 || x==3 && (z==-4 || z==-2))) c=0xffcf55;
            if (z==0 && x==0 && y>=1 && y<=3) c=y==3?0x65392c:0x955032;
            if (x==3 && (z==-5 || z==0)) c=0x5b352b;
            set(x,y,z,vary(c));
        }
        for (int x=-4;x<=4;x++) for (int z=-6;z<=1;z++) {
            int y=9-Math.abs(x);
            set(x,y,z,vary(z==1 || Math.abs(x)==4?0x8e3f2d:0xd95832));
            set(x,y+1,z,vary(x==0?0xff9653:0xef7142));
        }
        for (int y=8;y<=11;y++) set(1,y,-4,vary(0x866762));
        set(1,12,-4,0xb0937c);
        set(0,0,1,0xe7c399);
    }
    private BufferedImage build() {
        for (int x=-10;x<=10;x++) for (int z=-10;z<=10;z++) {
            double r=Math.hypot(x,z);
            if (r>8.6+dice.nextDouble()*1.4) continue;
            int depth=(int)Math.max(2,Math.min(10,11-r*.93+dice.nextDouble()*2.4));
            for (int y=-depth;y<0;y++) {
                int c=y==-1?0x80bf49:y>=-3?0x946042:y>=-5?0x745044:0x625165;
                if (y==-1 && z>0 && Math.abs(x-Math.floor(z*.34))<=1) c=0xe3b970;
                set(x,y,z,vary(c));
            }
        }
        house();
        tree(-6,1,7,false);
        tree(-5,5,5,false);
        tree(5,-4,7,true);
        tree(7,0,4,false);
        tree(4,-7,5,false);
        for (int x=-4;x<=5;x+=3) if (x!=2) set(x,0,6,0xa16939);
        for (int x:new int[]{-4,4}) {
            set(x,0,4,0x683f32);
            set(x,1,4,0xffb340);
            set(x,2,4,0x804332);
        }
        // Small fragments detached from the underside.
        set(-7,-5,6,0x795648);
        set(6,-6,-6,0x714d46);
        set(7,-4,-7,0x98bb54);
        set(7,-5,-7,0x89614a);
        var image=new BufferedImage(1056,872,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        g.scale(2,2);
        g.translate(264,236);
        g.scale(.87,.87);
        // Looking down the positive diagonal. Adjacent blocks share the same integer vertices.
        for (int y=LOW;y<=HIGH;y++) for (int x=-R;x<=R;x++) for (int z=-R;z<=R;z++) {
            int c=get(x,y,z);
            if (c==0) continue;
            int u=16*(x-z),v=7*(x+z)-16*y;
            boolean light=(c>>16)>201 && (c>>8&255)>145 && (c&255)<110 && y>0;
            if (get(x,y,z+1)==0) {
                face(g,shade(c,light?1:.80),u,v,16,16);
                if (y==-1) face(g,shade(c,.64),u,v+6,16,10);
            }
            if (get(x+1,y,z)==0) {
                face(g,shade(c,light?.95:.57),u,v,-16,16);
                if (y==-1) face(g,shade(c,.45),u,v+6,-16,10);
            }
            if (get(x,y+1,z)==0) {
                boolean shadow=get(x-1,y+1,z)!=0 || get(x,y+1,z-1)!=0;
                diamond(g,u,v,c,shadow?.76:1);
                if (y==-1 && z>=1 && (c>>16)<180 && dice.nextDouble()<.19) {
                    g.setColor(new Color(0x336136)); g.fillRect(u-1,v-13,3,8);
                    g.setColor(new Color(dice.nextBoolean()?0xffcd44:0xffeeec)); g.fillRect(u-3,v-16,7,6);
                }
            }
        }
        g.dispose();
        return image;
    }
    private static void face(Graphics2D g,int rgb,int x,int y,int dx,int h) {
        g.setColor(new Color(rgb));
        g.fillPolygon(new int[]{x-dx,x,x,x-dx},new int[]{y-7,y,y+h,y+h-7},4);
    }
    private static void diamond(Graphics2D g,int x,int y,int c,double brightness) {
        g.setColor(new Color(shade(c,brightness)));
        g.fillPolygon(new int[]{x-16,x,x+16,x},new int[]{y-7,y-14,y-7,y},4);
    }

    /** Stable, nickname-based block portraits, independent of any Minecraft account. */
    static void portrait(Graphics2D g,String name,int cx,int cy,int size) {
        int id=name.toLowerCase(java.util.Locale.ROOT).hashCode()&0x7fffffff;
        int hair=HAIR[id%HAIR.length],skin=SKIN[(id/13)%SKIN.length],eye=EYES[(id/41)%EYES.length];
        var before=g.getTransform();
        g.translate(cx,cy);
        double scale=size/11.;
        g.scale(scale,scale);
        g.translate(-5.5,-3.6);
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
        var hints=g.getRenderingHints();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(pixels,0,0,null);
        g.setRenderingHints(hints);
        g.setTransform(tilt);
        g.translate(8,1.12);
        g.shear(0,-.55);
        g.setColor(new Color(shade(hair,.6))); g.fillRect(0,0,3,8);
        g.setColor(new Color(shade(skin,.7))); g.fillRect(0,4,2,4);
        g.setTransform(tilt);
        g.transform(new AffineTransform(1,.14,-.75,.4125,3,-1.65));
        g.setColor(new Color(shade(hair,1.24))); g.fillRect(0,0,8,4);
        g.setColor(new Color(shade(hair,1.36))); g.fillRect(2,1,4,1);
        g.setTransform(before);
    }
    private static final int[] HAIR={0x573d33,0xc97c37,0x432c48,0x43558a,0x8a4b36,0xd69a9c,0xc2a966,0x3d3234};
    private static final int[] SKIN={0xefba91,0xf3cdae,0xbf7950,0xd79371,0xffd8bc};
    private static final int[] EYES={0x245089,0x327456,0x664098,0x493043};
}
