package nova.visuals;

import java.io.IOException;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Small pictures for the cards of StudioHub, in the size of a totem: a ring of light, the arc of a blow, what flies around an emote, and balls of energy. Also the skin of the enemy. On a worker. */
final class HubArt {
    static final int RING=0,ARC=1,NOTE=2,HEART=3,BLUE=4,PURPLE=5,RED=6,BOLTS=7,BLUE_HOOP=8,PURPLE_HOOP=9,COUNT=10;
    private static final int SIDE=Totems.SIDE;
    private HubArt() {}

    static int[][] make() { return new int[][]{ring(),arc(),
            sign(2,0xffd23c,"     ######","     ######","     #    #","     #    #","     #    #","   ###  ###","  #### ####","  ###  ### "),
            sign(2,0xff4f7a," ###   ### ","##w## #####","#ww########","#w#########"," ######### ","  #######  ","   #####   ","    ###    ","     #     "),
            ball(0xc4f2ff,0x3aa4ff,0x1444c8),ball(0xf2ccff,0xa646ff,0x4a12b0),ball(0xffc4b8,0xff3a3a,0x9c0c22),bolts(),hoop(0xe4faff,0x4ab4ff),hoop(0xf6dcff,0xb05cff)}; }

    /** A small sign in the middle, from rows of characters: # is the color, w is a light spot. */
    private static int[] sign(int size,int rgb,String... rows) {
        var all=new int[SIDE*SIDE];
        int wide=0;
        for (var r:rows) wide=Math.max(wide,r.length());
        int left=(SIDE-wide*size)/2,top=(SIDE-rows.length*size)/2;
        for (int y=0;y<rows.length*size;y++) for (int x=0;x<wide*size;x++) {
            var row=rows[y/size];
            char c=x/size<row.length()?row.charAt(x/size):' ';
            if (c!=' ' && left+x>=0 && left+x<SIDE) all[(top+y)*SIDE+left+x]=c=='w'?0xffffffff:mix(rgb,0,y/(double)(rows.length*size)*.35);
        }
        return all;
    }
    private static int mix(int a,int b,double t) { return 0xff000000|SpaceScene.Builder.blend(a,b,t); }
    private static int[] ring() {
        var all=new int[SIDE*SIDE];
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) {
            double r=Math.hypot(x-15.5,y-15.5);
            if (r<10.6 || r>14.6) continue;
            all[y*SIDE+x]=r<11.7 || r>13.6?0xffffb52e:0xfffff0b0;
        }
        return all;
    }
    private static int[] arc() {
        var all=new int[SIDE*SIDE];
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) {
            double r=Math.hypot(x-15.5,y-15.5),in=Math.hypot(x-11.2,y-19.8);
            if (r>15.6 || in<14.3) continue;
            double k=Math.clamp((in-14.3)/6.4,0.,1.);
            all[y*SIDE+x]=k<.28?0xffffffff:k<.62?mix(0xffc2b0,0xff5a48,(k-.28)*3):mix(0xff4a40,0xb01428,(k-.62)*2.6);
        }
        return all;
    }
    /** A ball of energy: a bright heart, and arms that turn around it into its color. */
    private static int[] ball(int light,int rgb,int deep) {
        var all=new int[SIDE*SIDE];
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) {
            double dx=x-15.5,dy=y-15.5,r=Math.hypot(dx,dy);
            if (r>15.4) continue;
            double arm=.5+.5*Math.sin(Math.atan2(dy,dx)*3+r*.62),k=Math.clamp(r/15.4*1.15-.34*arm,0.,1.);
            all[y*SIDE+x]=k<.16?0xffffffff:k<.50?mix(light,rgb,(k-.16)/.34):mix(rgb,deep,(k-.50)/.50);
        }
        return all;
    }
    /** A ring that turns around a ball. It is open at two places. */
    private static int[] hoop(int light,int rgb) {
        var all=new int[SIDE*SIDE];
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) {
            double dx=x-15.5,dy=y-15.5,r=Math.hypot(dx,dy),a=Math.atan2(dy,dx);
            if (r<13.4 || r>15.5 || Math.abs(Math.sin(a+.5))<.30) continue;
            all[y*SIDE+x]=mix(light,rgb,.5+.5*Math.cos(a+.5));
        }
        return all;
    }
    /** Lightning that jumps from the middle to all sides. */
    private static int[] bolts() {
        var all=new int[SIDE*SIDE];
        var random=new java.util.Random(11);
        for (int i=0;i<9;i++) {
            double a=i*Math.PI*2/9+random.nextDouble()*.4,x=15.5,y=15.5;
            int far=9+random.nextInt(7);
            for (int step=0;step<far;step++) {
                if (step%3==0) a+=(random.nextDouble()-.5)*1.7;
                x+=Math.cos(a);
                y+=Math.sin(a);
                int px=(int)Math.round(x),py=(int)Math.round(y);
                if (px<0 || py<0 || px>=SIDE || py>=SIDE) break;
                all[py*SIDE+px]=step<far*.35?0xffffffff:mix(0xb8ecff,0x3a9cff,step/(double)far);
            }
        }
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) if (Math.hypot(x-15.5,y-15.5)<4.2) all[y*SIDE+x]=0xffffffff;
        return all;
    }

    /** The zombie of the game on the sheet of a player. It has only one arm and one leg there, so the others are the same seen in a mirror. */
    static int[] zombie() {
        var all=new int[64*64];
        var file=Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace("textures/entity/zombie/zombie.png"));
        if (file.isEmpty()) return all;
        try (var in=file.get().open()) {
            var image=ImageIO.read(in);
            int n=Math.max(1,image.getWidth()/64),high=image.getHeight()/n;
            for (int y=0;y<64;y++) for (int x=0;x<64;x++) all[y*64+x]=y<high?image.getRGB(x*n,y*n):0;
            mirror(all,40,16,32,48);
            mirror(all,0,16,16,48);
        } catch (IOException e) { System.err.println("Nova Visuals could not read a zombie: "+e); }
        return all;
    }
    private static void mirror(int[] all,int fromX,int fromY,int toX,int toY) {
        // The outer side and the inner side change places, everything else is only turned around.
        int[] side={8,4,0,12};
        for (int face=0;face<4;face++) for (int y=4;y<16;y++) for (int x=0;x<4;x++) copy(all,fromX+side[face]+3-x,fromY+y,toX+4*face+x,toY+y);
        for (int face=0;face<2;face++) for (int y=0;y<4;y++) for (int x=0;x<4;x++) copy(all,fromX+4+4*face+3-x,fromY+y,toX+4+4*face+x,toY+y);
    }
    private static void copy(int[] all,int fromX,int fromY,int toX,int toY) { all[toY*64+toX]=all[fromY*64+fromX]; }
}
