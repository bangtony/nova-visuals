package nova.visuals;

/**
 * One box of the model of a player: a part of the body, its outer layer or a piece of armor on it. The pictures of its sides are laid out as in
 * every skin. Places are sixteenths of a block, counted from the feet. The model looks along +z, and its right side is -x.
 */
record BodyBox(float x,float y,float z,float hx,float hy,float hz,float u,float v,float w,float h,float d,float tall,boolean mirror) {
    static final int FACES=6;
    /** What a corner is written as: the place, the place in the picture, the normal. */
    static final int NUMBERS=8;
    /** The parts that each piece of armor covers, in the order of ExecutionScene. */
    private static final int[] MASK={1,2|4|8,2|16|32,16|32};
    static boolean covers(int slot,int part) { return (MASK[slot]>>part&1)!=0; }

    /** The slot is the piece of armor, below 0 for the body itself. */
    static BodyBox limb(int part,boolean outer,boolean slim,int slot) {
        boolean armor=slot>=0;
        float w=part==0 || part==1?8:part<4 && slim?3:4,h=part==0?8:12,d=part==0?8:4,grow=armor?slot==2?.5f:1:outer?part==0?.5f:.25f:0;
        float cx=part<2?0:part==2?-(4+w*.5f):part==3?4+w*.5f:part==4?-2:2,cy=part==0?28:part<4?18:6;
        int u,v;
        if (part==0) { u=outer?32:0; v=0; }
        else if (part==1) { u=16; v=outer?32:16; }
        else if (part==2 || armor && part==3) { u=40; v=outer?32:16; }
        else if (part==3) { u=outer?48:32; v=48; }
        else if (part==4 || armor) { u=0; v=outer?32:16; }
        else { u=outer?0:16; v=48; }
        return new BodyBox(cx,cy,0,w*.5f+grow,h*.5f+grow,d*.5f+grow,u,v,w,h,d,armor?32:64,armor && (part==3 || part==5));
    }
    /** Where an arm or a leg is cut across, in sixteenths below its joint: close together where it bends, see bend.glsl. */
    private static final float[] CUTS={-2,-4.4f,-4.8f,-5.2f,-5.6f,-6,-6.4f,-6.8f,-7.2f,-7.6f,-10};
    /** This box as an arm or a leg in one piece from here to there, with that part of its picture. Every corner is written, then put. The number of its sides. */
    int tube(float top,float bottom,float part,float joint,float[] out,Runnable put) {
        float high=top;
        int sides=0;
        for (int i=0;i<=CUTS.length && high>bottom;i++) {
            float low=i==CUTS.length?bottom:Math.max(CUTS[i],bottom);
            for (int face=0;face<4;face++,sides++) for (int c=0;c<4;c++) {
                corner(face,c,part*(top-high)/(top-bottom),part*(top-low)/(top-bottom),out);
                out[0]-=joint;
                out[1]=c<2?high:low;
                put.run();
            }
            high=low;
        }
        for (int face=4;face<FACES;face++,sides++) for (int c=0;c<4;c++) {
            corner(face,c,0,1,out);
            out[0]-=joint;
            out[1]=face==4?top:bottom;
            put.run();
        }
        return sides;
    }
    /** A box without a picture. Its u is the stuff. */
    static BodyBox plain(float x,float y,float z,float hx,float hy,float hz) { return new BodyBox(x,y,z,hx,hy,hz,0,0,0,0,0,0,false); }

    /** The four corners of a side go around it. From and to cut a slice out of the height, 0 is the top. */
    void corner(int face,int c,float from,float to,float[] out) {
        float s=c==1 || c==2?1:0,t=c>=2?1:0,x=2*s-1,y=2*t-1,px,py,pz,nx=0,ny=0,nz=0,au,av,su,sv,down=t;
        if (face<4) {
            down=from+(to-from)*t;
            y=2*down-1;
        }
        if (face==0) { px=x; py=-y; pz=1; nz=1; au=d; av=d; su=w; sv=h; }
        else if (face==1) { px=-1; py=-y; pz=x; nx=-1; au=0; av=d; su=d; sv=h; }
        else if (face==2) { px=1; py=-y; pz=-x; nx=1; au=w+d; av=d; su=d; sv=h; }
        else if (face==3) { px=-x; py=-y; pz=-1; nz=-1; au=w+2*d; av=d; su=w; sv=h; }
        else {
            px=x;
            py=face==4?1-2*from:1-2*to;
            pz=y;
            ny=face==4?1:-1;
            au=face==4?d:w+d;
            av=0;
            su=w;
            sv=d;
        }
        if (mirror) { px=-px; nx=-nx; }
        out[0]=this.x+px*hx;
        out[1]=this.y+py*hy;
        out[2]=this.z+pz*hz;
        out[3]=tall>0?(u+au+.015f+(su-.03f)*s)/64:u;
        out[4]=tall>0?(v+av+.015f+(sv-.03f)*down)/tall:0;
        out[5]=nx;
        out[6]=ny;
        out[7]=nz;
    }
}
