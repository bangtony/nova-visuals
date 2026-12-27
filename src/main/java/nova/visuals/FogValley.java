package nova.visuals;

import java.util.Random;
import nova.visuals.MiniWorld.Builder;
import nova.visuals.MiniWorld.Sprite;

/**
 * The land behind the live preview of the fog: a valley with a lake between wooded hills, as large as in the game and at the
 * height of its sea. The fog is measured in blocks, so on a smaller piece of land it would look different from the real one.
 * Only what the camera can see gets faces. Worker thread.
 */
final class FogValley {
    /** The camera stands in the middle of the relief, like the player in the world, and looks to the west. */
    static final float X=160.5f,Y=73.6f,Z=160.5f;
    static final double FAR=156;
    private static final int SIZE=320,WEST=172,LOW=54,HIGH=132,LAKE=62;
    private static final byte AIR=0,GRASS=1,DIRT=2,STONE=3,SAND=4,WATER=5,LOG=6,LEAVES=7,PLANKS=8,ROOF=9,LAMP=10,PLANT=11,POPPY=12,DANDELION=13;
    private static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{0,0,-1},{1,0,0},{-1,0,0}};
    private static final float[] SHADE={1,.5f,.8f,.8f,.66f,.66f},CORNER={1,.80f,.64f,.50f};

    private final Builder out;
    private final byte[] cells=new byte[WEST*SIZE*(HIGH-LOW)];
    private final short[] tops=new short[SIZE*SIZE];
    private final Random random=new Random(41);

    FogValley(Builder out) { this.out=out; }

    void build() {
        for (int z=0;z<SIZE;z++) for (int x=0;x<SIZE;x++) {
            int top=ground(x,z);
            tops[z*SIZE+x]=(short)Math.max(top,LAKE);
            if (x>=WEST) continue;
            boolean steep=Math.abs(ground(x+1,z)-ground(x-1,z))+Math.abs(ground(x,z+1)-ground(x,z-1))>5;
            for (int y=LOW;y<=top;y++) set(x,y,z,y<top-3 || steep || top>92+4*noise(x*.2,z*.2)?STONE:top<=LAKE+1 && shore(x,z)<1.55?SAND:y==top?GRASS:DIRT);
            for (int y=top+1;y<=LAKE;y++) set(x,y,z,WATER);
        }
        house(118,143);
        // A few trees frame the view, the others stand in the woods on the hills.
        for (int[] place:new int[][]{{148,142},{141,181},{133,137},{150,184},{126,186},{104,133}}) tree(place[0],place[1],5+random.nextInt(2));
        for (int z=14;z<SIZE-14;z+=6) for (int x=8;x<150;x+=6) {
            int tx=x+random.nextInt(5),tz=z+random.nextInt(5);
            double wood=noise(tx*.045+40,tz*.045)*.5+.5,side=Math.abs(tz-Z);
            if (seen(tx,tz) && side>13 && shore(tx,tz)>1.5 && random.nextDouble()<.34+1.25*(wood-.36)) tree(tx,tz,4+random.nextInt(3));
        }
        sky();
        for (int pass=0;pass<2;pass++) for (int z=1;z<SIZE-1;z++) for (int x=1;x<WEST-1;x++) {
            if (!seen(x,z)) continue;
            for (int y=LOW+1;y<HIGH-1;y++) {
                byte what=get(x,y,z);
                if (what==AIR || (what==WATER)!=(pass==1)) continue;
                if (what>=PLANT) plant(x,y,z,what);
                else cube(x,y,z,what);
            }
        }
        out.surface=surface();
        rain();
    }

    // ---- The land ----
    private static double smooth(double t) {
        t=Math.clamp(t,0.,1.);
        return t*t*(3-2*t);
    }
    private static double hash(int x,int z) {
        int h=x*374761393+z*668265263;
        h=(h^h>>>13)*1274126177;
        return ((h^h>>>16)&0xffff)/32767.5-1;
    }
    private static double noise(double x,double z) {
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z);
        double u=smooth(x-ix),v=smooth(z-iz);
        double a=hash(ix,iz),b=hash(ix+1,iz),c=hash(ix,iz+1),d=hash(ix+1,iz+1);
        return a+(b-a)*u+(c-a)*v+(a-b-c+d)*u*v;
    }
    /** 1 is the edge of the lake. */
    private static double shore(double x,double z) {
        double turn=Math.atan2(z-154,x-107);
        return Math.hypot((x-107)/27,(z-154)/21)*(1+.11*Math.sin(3*turn+.8)+.06*Math.sin(5*turn));
    }
    private static int ground(int x,int z) {
        double ahead=X-x,side=Math.abs(z-Z-7*Math.sin(ahead*.031)),lake=shore(x,z);
        double hills=smooth((side-15)/70)*24+smooth((ahead-84)/62)*(9+15*smooth((side-9)/44));
        double rough=(noise(x/36.,z/36.)*9+noise(x/13.,z/13.)*3)*smooth((side-10)/40+smooth((ahead-90)/40)*.35);
        double h=64.7+hills+rough+.8*noise(x/8.,z/8.)+5.6*Math.exp(-(ahead*ahead+(z-Z)*(z-Z))/170);
        // The land goes down softly to the water.
        h=LAKE+.8+(h-LAKE-.8)*smooth((lake-1)/.9);
        if (lake<1) h=LAKE-3.4*smooth((1-lake)*2.4)-.2;
        return Math.clamp((int)Math.round(h),LOW+4,HIGH-14);
    }
    private static boolean seen(int x,int z) {
        double ahead=X-x-.5,side=z+.5-Z,far=Math.hypot(ahead,side);
        return far<FAR && (far<5 || ahead>0 && Math.abs(side)<ahead*1.72+5);
    }

    private static int index(int x,int y,int z) { return ((y-LOW)*SIZE+z)*WEST+x; }
    private byte get(int x,int y,int z) { return y<LOW?STONE:y>=HIGH?AIR:cells[index(x,y,z)]; }
    private void set(int x,int y,int z,byte what) { if (x>=0 && z>=0 && x<WEST && z<SIZE && y>=LOW && y<HIGH) cells[index(x,y,z)]=what; }
    private static boolean solid(byte what) { return what!=AIR && what!=WATER && what!=LEAVES && what<PLANT; }
    private void cover(int x,int y,int z) { if (x>=0 && z>=0 && x<SIZE && z<SIZE) tops[z*SIZE+x]=(short)Math.max(tops[z*SIZE+x],y); }

    private void tree(int x,int z,int tall) {
        int ground=ground(x,z),top=ground+tall;
        if (ground<=LAKE || top+2>=HIGH) return;
        for (int y=top-2;y<=top+1;y++) {
            int wide=y<top?2:1;
            for (int dz=-wide;dz<=wide;dz++) for (int dx=-wide;dx<=wide;dx++) {
                if (Math.abs(dx)==wide && Math.abs(dz)==wide && (y>top || random.nextInt(2)==0)) continue;
                int cx=x+dx,cz=z+dz;
                if (cx<0 || cz<0 || cx>=WEST || cz>=SIZE || get(cx,y,cz)!=AIR) continue;
                set(cx,y,cz,LEAVES);
                cover(cx,y,cz);
            }
        }
        for (int y=ground+1;y<=top;y++) set(x,y,z,LOG);
    }
    /** A hut at the shore. Its windows are lit, so one sees how the fog takes the light. */
    private void house(int x0,int z0) {
        int floor=LAKE+1;
        z0=z0-14;
        for (int z=z0-1;z<=z0+6;z++) for (int x=x0-1;x<=x0+7;x++) {
            for (int y=floor+1;y<HIGH;y++) set(x,y,z,AIR);
            for (int y=LOW;y<=floor;y++) if (get(x,y,z)==AIR || get(x,y,z)==WATER) set(x,y,z,DIRT);
            set(x,floor,z,GRASS);
            tops[z*SIZE+x]=(short)floor;
        }
        for (int z=z0;z<z0+6;z++) for (int x=x0;x<x0+7;x++) {
            boolean wall=x==x0 || x==x0+6 || z==z0 || z==z0+5,corner=(x==x0 || x==x0+6) && (z==z0 || z==z0+5);
            for (int y=1;y<=3;y++) if (wall) set(x,floor+y,z,corner?LOG:y==2 && (x+z)%2==0?LAMP:PLANKS);
        }
        for (int k=0;k<4;k++) for (int x=x0-1;x<=x0+7;x++) for (int z=z0-1+k;z<=z0+6-k;z++) {
            if (z>z0-1+k && z<z0+6-k && (x==x0-1 || x==x0+7)) continue;
            set(x,floor+4+k,z,z==z0-1+k || z==z0+6-k?ROOF:PLANKS);
            cover(x,floor+4+k,z);
        }
    }
    private void plants(int x,int y,int z) {
        double far=Math.hypot(x-X,z-Z);
        double c=hash(x*3+y,z*5)*.5+.5;
        if (far<46 && far>1.6 && c<.24) set(x,y,z,c<.20?PLANT:c<.22?POPPY:DANDELION);
    }

    /** What the fog knows about the land, see FogTerrain. */
    private short[] surface() {
        int step=SIZE/FogTerrain.SIZE;
        var all=new short[FogTerrain.SIZE*FogTerrain.SIZE];
        for (int z=0;z<FogTerrain.SIZE;z++) for (int x=0;x<FogTerrain.SIZE;x++) {
            int wx=x*step+1,wz=z*step+1,top=tops[wz*SIZE+wx];
            all[z*FogTerrain.SIZE+x]=(short)(top+1<<1|(top==LAKE && ground(wx,wz)<LAKE?1:0));
        }
        return all;
    }

    // ---- Faces ----
    private void sky() {
        // The fog reaches to the horizon there too.
        out.sky(3000);
        for (int z=1;z<SIZE-1;z++) for (int x=1;x<WEST-1;x++) {
            int y=ground(x,z);
            if (seen(x,z) && get(x,y,z)==GRASS && get(x,y+1,z)==AIR) plants(x,y+1,z);
        }
    }
    /** How open the cell is to the sky. */
    private float open(int x,int y,int z) { return y>tops[z*SIZE+x]?1:.62f; }

    private void cube(int x,int y,int z,byte what) {
        for (int face=0;face<6;face++) {
            var n=FACES[face];
            // The camera never moves, so what looks away from it stays hidden.
            if (n[0]*(X-x-(n[0]>0?1:0))+n[1]*(Y-y-(n[1]>0?1:0))+n[2]*(Z-z-(n[2]>0?1:0))<=0) continue;
            byte next=get(x+n[0],y+n[1],z+n[2]);
            if (solid(next) || next==what && (what==WATER || what==LEAVES)) continue;
            var sprite=sprite(what,face);
            int tint=what==LEAVES?shade(0x5fa03c,x,z,.10):what==WATER?0x3f6fc4:sprite==Sprite.GRASS_BLOCK_TOP?shade(0x86c25a,x,z,.07):what==LAMP?0xffcf78:0xffffff;
            var picture=out.sprites[sprite.ordinal()];
            float[] light=new float[4],sky=new float[4];
            for (int i=0;i<4;i++) corner(x,y,z,n,Builder.CORNERS[face][i],i,light,sky);
            int first=light[0]+light[2]>=light[1]+light[3]?0:1;
            float cut=what==WATER?.12f:0;
            for (int k=0;k<4;k++) {
                int i=(k+first)%4;
                var c=Builder.CORNERS[face][i];
                out.vertex(x+c[0],y+c[1]-(c[1]==1?cut:0),z+c[2],picture.getU(Builder.PICTURE[i][0]),picture.getV(Builder.PICTURE[i][1]),tint,what==WATER?.86f:1,
                        0,sky[i],light[i]*SHADE[face],what==LAMP?128:0);
            }
        }
    }
    private void corner(int x,int y,int z,int[] n,int[] corner,int i,float[] light,float[] sky) {
        int a=n[0]!=0?1:0,b=n[2]!=0?1:2,closed=0,free=0;
        float sum=0;
        for (int k=0;k<4;k++) {
            int px=x+n[0],py=y+n[1],pz=z+n[2],da=(k&1)!=0?corner[a]*2-1:0,db=(k&2)!=0?corner[b]*2-1:0;
            if (a==0) px+=da; else py+=da;
            if (b==1) py+=db; else pz+=db;
            if (solid(get(px,py,pz))) { closed++; continue; }
            free++;
            sum+=open(px,py,pz);
        }
        light[i]=CORNER[Math.min(3,closed)];
        sky[i]=sum/Math.max(1,free);
    }
    /** Grass and leaves are not the same green everywhere. */
    private static int shade(int rgb,int x,int z,double by) {
        double f=1+by*noise(x/11.,z/11.)+by*.5*hash(x,z);
        return Math.min(255,(int)((rgb>>16)*f))<<16|Math.min(255,(int)((rgb>>8&255)*(1+(f-1)*.7)))<<8|Math.min(255,(int)((rgb&255)*f));
    }
    private static Sprite sprite(byte what,int face) {
        return switch(what) {
            case GRASS -> face==0?Sprite.GRASS_BLOCK_TOP:Sprite.GRASS_BLOCK_SIDE;
            case DIRT -> Sprite.DIRT;
            case SAND -> Sprite.SAND;
            case WATER -> Sprite.WATER_STILL;
            case LOG -> face<2?Sprite.OAK_LOG_TOP:Sprite.OAK_LOG;
            case LEAVES -> Sprite.OAK_LEAVES;
            case PLANKS -> Sprite.OAK_PLANKS;
            case ROOF -> Sprite.SPRUCE_PLANKS;
            case LAMP -> Sprite.WHITE_CONCRETE;
            default -> Sprite.STONE;
        };
    }
    private void plant(int x,int y,int z,byte what) {
        var picture=out.sprites[(what==PLANT?Sprite.SHORT_GRASS:what==POPPY?Sprite.POPPY:Sprite.DANDELION).ordinal()];
        float dx=(float)hash(x,z*7)*.2f,dz=(float)hash(x*7,z)*.2f;
        for (int i=0;i<2;i++) for (int k=0;k<4;k++) {
            int across=Builder.PICTURE[k][0],down=Builder.PICTURE[k][1];
            out.vertex(x+dx+(across==0?.12f:.88f),y+1-down,z+dz+((across==0)==(i==0)?.12f:.88f),picture.getU(across),picture.getV(down),
                    what==PLANT?shade(0x86c25a,x,z,.07):0xffffff,1,0,open(x,y,z),.95f,0);
        }
    }
    /** Threads of water around the camera. They fall by moving all of them, and RAIN is the height after which they repeat. */
    static final float RAIN=14;
    private void rain() {
        out.rain=out.at/(4*Builder.VERTEX);
        var picture=out.sprites[Sprite.WHITE_CONCRETE.ordinal()];
        float u=picture.getU(.5f),v=picture.getV(.5f);
        for (int i=0;i<420;i++) {
            double turn=Math.PI+(random.nextDouble()-.5)*2.1,far=2.5+13*Math.sqrt(random.nextDouble());
            float x=X+(float)(Math.cos(turn)*far),z=Z+(float)(Math.sin(turn)*far),y=Y-RAIN*.5f+RAIN*random.nextFloat();
            float wide=.010f+.0011f*(float)far,ax=(float)-Math.sin(turn)*wide,az=(float)Math.cos(turn)*wide,tall=.55f+.5f*random.nextFloat();
            for (int k=0;k<4;k++) {
                int side=k<2?-1:1,down=k==0 || k==3?0:1;
                out.vertex(x+side*ax,y+tall*(1-down),z+side*az,u,v,0xa9bedd,.34f,1,1,1,128);
            }
        }
    }
}
