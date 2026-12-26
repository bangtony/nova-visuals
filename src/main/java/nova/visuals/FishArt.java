package nova.visuals;

/**
 * Paints the fish that swim below the ice of WinterScene, seen from the left with the nose at the left edge. Every pixel is a small
 * block: the color says how it looks and the alpha how far it stands out to both sides, in steps of a half block. So the body is round,
 * and fins and tail are thin. fishes.glsl makes the solid fish from it. Any thread.
 */
final class FishArt {
    /** Repeated in fishes.glsl: the size of one fish, and how many kinds there are. */
    static final int W=38,H=26,KINDS=5;
    /** Half a block of thickness in the alpha. */
    private static final int STEP=16;
    private static final float MIDDLE=13;

    /**
     * What one kind looks like. The height above and below the middle, the thickness, the length of the body, the spread of the tail and
     * how deep its fork is, the height of the fin on the back and where it is, and five tones from the back to the belly.
     */
    private record Kind(float up,float low,float thick,float length,float spread,float fork,float tail,float fin,float from,float to,int[] tones,int near,int tip) {}
    private static final Kind[] ALL={
            // Koi: pearl white with red patches.
            new Kind(5.0f,4.8f,3.6f,26,6.0f,.62f,10.5f,3.6f,8,19,new int[]{0xe9e2dc,0xf6f0ea,0xfffaf4,0xfdf1ea,0xe9d3cd},0xf08a5c,0xfff0e2),
            // Rainbow trout: green back with spots, silver, and a rosy band.
            new Kind(4.3f,4.2f,3.1f,28,5.4f,.50f,8.5f,3.4f,11,17,new int[]{0x35624f,0x5f8f74,0xe0788f,0xc9d8d6,0xf4f6ee},0x7d9a6c,0xe39a86),
            // Arctic char: a dark back with pale dots over a burning belly. Its fins have white edges.
            new Kind(4.4f,4.5f,3.2f,28,5.2f,.42f,8.5f,3.6f,11,17,new int[]{0x1f4a5c,0x2f6d78,0x5d8f86,0xf08a35,0xff5a2a},0xe8562a,0xfff6ec),
            // Goldfish: short and high, with a long veil.
            new Kind(5.6f,5.4f,4.0f,21,8.4f,.55f,15.5f,5.0f,6,16,new int[]{0xe8611c,0xff8420,0xffa62e,0xffc552,0xffe59a},0xff9a2c,0xfff0b8),
            // Neon: night blue with a line of light.
            new Kind(4.4f,4.4f,3.2f,26,5.8f,.66f,10.5f,4.2f,9,17,new int[]{0x2b2f8f,0x3a4fd0,0x49f0ff,0x86b8ff,0xe6ecff},0x7a5cf0,0xc9f6ff)
    };

    private FishArt() {}

    /** All kinds side by side, KINDS*W wide and H high, as 0xAARRGGBB. */
    static int[] paint() {
        var out=new int[KINDS*W*H];
        for (int k=0;k<KINDS;k++) for (int y=0;y<H;y++) for (int z=0;z<W;z++) out[y*KINDS*W+k*W+z]=pixel(ALL[k],k,z,y);
        return out;
    }
    private static float chance(int x,int y,int own) {
        int h=x*374761393+y*668265263+own*1274126177;
        h=(h^h>>>13)*1103515245;
        return ((h^h>>>16)&0xffff)/65536f;
    }
    private static float clamp(double v) { return (float)Math.clamp(v,0.,1.); }
    private static int mix(int a,int b,double t) {
        t=clamp(t);
        int c=0;
        for (int s=16;s>=0;s-=8) c|=(int)Math.round((a>>s&255)*(1-t)+(b>>s&255)*t)<<s;
        return c;
    }
    /** How high the body is there, from 0 to 1. */
    private static double shape(double u) { return u<=0 || u>=1?0:Math.pow(Math.sin(Math.PI*Math.pow(u,.64)),.78); }
    private static int solid(int rgb,double thick) { return Math.clamp((int)Math.round(thick*2),1,15)*STEP<<24|rgb; }

    private static int pixel(Kind k,int kind,int z,int y) {
        double u=(z+.5)/k.length,v=y+.5-MIDDLE,h=shape(u);
        double up=Math.max(k.up*h,u>.62 && u<1.02?1.7:0),low=Math.max(k.low*h,u>.62 && u<1.02?1.7:0);
        if (v>-up && v<low) return body(k,kind,z,y,u,v<0?v/up:v/low,Math.max(h,.30));

        // The tail opens behind the body. Its lower half is a little shorter.
        double s=(z+.5-k.length+1.2)/k.tail,wide=1.5+k.spread*Math.pow(clamp(s),.85),high=Math.abs(v);
        double end=v<0?1:.93,notch=Math.max(0,(s-1+k.fork)/k.fork)*k.spread*.74;
        if (s>0 && s<end && high<wide && high>=notch) return fin(k,kind,z,y,s/end,(int)Math.floor(high*1.2+s*2));
        // The fin on the back rises quickly and falls slowly.
        double f=(z+.5-k.from)/(k.to-k.from);
        double sail=k.fin*Math.min(1,f*2.6)*(1-.62*clamp(f));
        if (f>0 && f<1.12 && v<=-up && v>-up-sail) return fin(k,kind,z,y,(-v-up)/k.fin,z);
        // Two below: one pair in the middle, and one before the tail.
        for (int i=0;i<2;i++) {
            double from=k.length*(i==0?.44:.69),d=v-low,g=(z+.5-from-d*.75)/(k.length*.13),deep=k.fin*(i==0?.80:.70);
            if (g>0 && g<1 && d>=0 && d<deep*(1-.35*g)) return fin(k,kind,z,y,d/deep,z-(int)(d*.75));
        }
        return 0;
    }
    /** Fins have rays and a light edge. */
    private static int fin(Kind k,int kind,int z,int y,double out,int ray) {
        int c=mix(k.near,k.tip,Math.pow(clamp(out),1.3));
        if ((ray&1)==0) c=mix(c,kind==4?0x2b2f8f:0x7a3218,.20);
        if (out>.80) c=mix(c,k.tip,.65);
        return solid(mix(c,0xffffff,(chance(z,y,kind)-.5)*.12),.5);
    }
    private static int body(Kind k,int kind,int z,int y,double u,double r,double h) {
        double thick=k.thick*Math.sqrt(h)*Math.sqrt(Math.max(0,1-r*r*.94))*(u>.62?1-.62*clamp((u-.62)/.38):1);
        float dice=chance(z,y,kind+9);
        int tone=Math.clamp((int)Math.floor((r+1)*2.5+(dice-.5)*.55),0,4);
        int c=k.tones[tone];
        switch (kind) {
            case 0 -> {
                // The patches lie on the back and hang down the sides.
                double a=patch(u,r,.10,-.75,.13,.95),b=patch(u,r,.47,-.80,.17,1.15),d=patch(u,r,.84,-.55,.10,1.10),near=Math.min(a,Math.min(b,d))+(dice-.5)*.18;
                if (near<1) c=near<.62?mix(0xf0441f,0xd92c18,-r):0xf9713a;
                else if (r<-.45 && chance(z/2,y/2,77)>.86) c=0x2a2c38;
            }
            case 1 -> {
                if (tone==2) c=mix(c,0xf2a0a4,dice*.6);
                if (r<.02 && u>.14 && chance(z,y,31)>.74) c=0x1d3a30;
            }
            case 2 -> { if (r<.10 && u>.16 && chance(z,y,53)>.80) c=0xf6d7c4; }
            case 3 -> { if ((z+y&1)==0) c=mix(c,0xffe9a8,.22*(1-Math.abs(r))); }
            default -> {
                if (r>-.42 && r<-.02 && u>.12) c=mix(0x35e4ff,0xd8ffff,dice*.55);
                else if (r>=-.02 && r<.30 && u>.50) c=mix(0xff3f7f,0xff7ba4,dice);
            }
        }
        // The head: a darker brow, the gill, the mouth.
        double gill=6.2-1.5*r*r;
        if (kind!=0 && z+.5<gill) c=mix(c,k.tones[0],.28*(1-clamp(r+.3)));
        if (Math.abs(z+.5-gill)<.55 && Math.abs(r)<.78) c=mix(c,0x3a1c1c,kind==0?.22:.34);
        if (z==0 && r>0) c=mix(c,0x3a1c1c,.30);
        // The fin at the side lies on the body and stands out from it.
        double a=z+.5-7.6,b=y+.5-MIDDLE-1.1-a*.34;
        if (a>0 && a<5.6 && Math.abs(b)<.55+a*.27) {
            c=mix(k.near,k.tip,a/6.5);
            if (((int)Math.floor(b*1.4+20)&1)==0) c=mix(c,0x7a3218,.16);
            thick+=1;
        }
        // The eye: two by two, with a light in it.
        int ex=z-2,ey=y-(int)Math.floor(MIDDLE-k.up*.34);
        if (ex>=0 && ex<2 && ey>=0 && ey<2) {
            c=ex==0 && ey==0?0xffffff:0x0b0e16;
            thick=Math.max(thick,1)+.5;
        } else if (ex>=-1 && ex<3 && ey>=-1 && ey<3 && (ex==-1 || ex==2)!=(ey==-1 || ey==2)) c=mix(c,kind==4?0xbdf6ff:0xffd97a,.55);
        return solid(c,Math.max(.5,thick));
    }
    /** How far from the middle of a patch, 1 at its edge. */
    private static double patch(double u,double r,double atU,double atR,double wide,double high) { return Math.hypot((u-atU)/wide,(r-atR)/high); }
}
