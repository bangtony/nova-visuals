package nova.visuals;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;

/**
 * The theatre of the emotes, built as a player would build it: whole blocks with their own pictures, wool as a curtain, lanterns and a
 * ring of redstone lamps on the wall. The stage is at height 0 and looks towards positive z. In front of it sit villagers, who are only
 * drawn when somebody looks at them from the stage. See STAGE in arena.glsl and EmoteStage.
 */
final class EmoteTheater extends KillArena {
    /** After the places of the kill effects. */
    static final int PLACE=KillStage.COUNT;
    private static final int CLOTH=18,LAMP=19,CURTAIN=7,CROWD=8;
    /** The wall behind the stage, its edge, and the ceiling. */
    private static final int BACK=-13,FRONT=3,TOP=8;
    /** How high the floor of the hall lies. */
    private static final float PIT=-1.5f;
    private static final int WARM=0xffa850,FLAME_=0xffc070;

    private record Cell(SpaceScene.Sprite side,SpaceScene.Sprite top,int rgb,int kind) {}
    private final Map<Long,Cell> cells=new HashMap<>();
    private int stage,stageHalos;
    /** Out here the shadows of the stage are not known, and its lamp does not reach. */
    private boolean away;

    EmoteTheater(TextureAtlasSprite[] sprites) { super(sprites); }
    /** The end of everything, of the solid things of the stage, and of its halos. */
    @Override void marks(int[] to) {
        to[0]=held;
        to[1]=stage;
        to[2]=stageHalos;
    }

    @Override SpaceScene.Builder build() {
        for (int s=-1;s<=1;s+=2) for (int i=0;i<3;i++) shine(s*(2.4f+2*i),.35f,FRONT-.35f,WARM,.62f,1.15f);
        for (int s=-1;s<=1;s+=2) for (int i=0;i<3;i++) shine(s*3.5f,3.3f,-3.5f-4*i,WARM,.80f,1.7f);
        for (int s=-1;s<=1;s+=2) for (int i=0;i<4;i++) shine(s*9.4f,3.3f,6+4*i,WARM,.85f,2.0f);
        for (int i=0;i<4;i++) shine(-4.5f+3*i,3.2f,17.4f,WARM,.7f,1.6f);
        shine(0,6.0f,11,WARM,1.0f,3.2f);
        ceiling();
        house();
        emit();
        curtain();
        legs();
        lamps();
        near=quads();
        valance();
        pit();
        stage=quads();
        int own=halos.size();
        away=true;
        hall();
        emit();
        seats();
        candles();
        Layers.part(data,quads(),VERTEX);
        solid=quads();
        for (int i=0;i<own;i++) halo(halos.get(i));
        stageHalos=quads();
        for (int i=own;i<halos.size();i++) halo(halos.get(i));
        held=quads();
        return this;
    }
    @Override void vertex(float x,float y,float z,float nx,float ny,float nz,float u,float v,int rgb,float free,int kind) {
        super.vertex(x,y,z,nx,ny,nz,u,v,rgb,free,kind);
        if (away) data[at-2]&=~0xff00;
    }

    // ---- Whole blocks ----
    private static long key(int x,int y,int z) { return (x+512L)<<40|(y+512L)<<20|z+512L; }
    private void put(int x,int y,int z,SpaceScene.Sprite side,SpaceScene.Sprite top,int rgb,int kind) { cells.put(key(x,y,z),new Cell(side,top,rgb,kind)); }
    private void put(int x,int y,int z,SpaceScene.Sprite sprite,int rgb) { put(x,y,z,sprite,sprite,rgb,PLAIN); }
    private boolean full(int x,int y,int z) { return cells.containsKey(key(x,y,z)); }
    /** Only the sides that can be seen. Their corners are as dark as the game makes them, by the blocks around. */
    private void emit() {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        for (var e:cells.entrySet()) {
            int x=(int)(e.getKey()>>40)-512,y=(int)(e.getKey()>>20&0xfffff)-512,z=(int)(e.getKey()&0xfffff)-512;
            var cell=e.getValue();
            for (int f=0;f<6;f++) {
                var n=FACES[f];
                if (full(x+n[0],y+n[1],z+n[2])) continue;
                var picture=sprites[(f<2?cell.top:cell.side).ordinal()];
                for (int i=0;i<4;i++) {
                    var c=CORNERS[f][i];
                    int[] d={c[0]*2-1,c[1]*2-1,c[2]*2-1};
                    int a=n[0]!=0?1:0,b=n[2]!=0?1:2;
                    int[] one={n[0],n[1],n[2]},two=one.clone();
                    one[a]+=d[a];
                    two[b]+=d[b];
                    var both=one.clone();
                    both[b]+=d[b];
                    boolean p=full(x+one[0],y+one[1],z+one[2]),q=full(x+two[0],y+two[1],z+two[2]),r=full(x+both[0],y+both[1],z+both[2]);
                    float open=p && q?.40f:1-.20f*((p?1:0)+(q?1:0)+(r?1:0));
                    vertex(x+c[0],y+c[1],z+c[2],n[0],n[1],n[2],picture.getU(PICTURE[i][0]),picture.getV(PICTURE[i][1]),cell.rgb,open*(f==1?.7f:1),cell.kind);
                }
            }
        }
        cells.clear();
    }
    private int worn(int x,int y,int z,int rgb) { return shaded(rgb,.86+.14*chance(x,y,z+90)); }

    // ---- The stage ----
    /** It is dark above the stage. One opening lets the light of a lamp in, as a square on the floor. */
    private void ceiling() {
        for (int x=-12;x<12;x++) for (int z=BACK-1;z<14;z++) {
            // Its middle lies where the way to the light goes from the player, see EmoteStage.LIGHT.
            if (x>=-5 && x<-1 && z>=3 && z<8) continue;
            put(x,TOP,z,SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,TOP,z,0x9a8a88));
        }
    }
    private void house() {
        for (int x=-8;x<8;x++) for (int z=BACK;z<FRONT;z++) {
            // A star of oak in the middle of the spruce, and a dark rim.
            int a=Math.min(Math.abs(x),Math.abs(x+1)),b=Math.min(Math.abs(z),Math.abs(z+1));
            boolean rim=z==FRONT-1,star=a+b==3 && a<3 && b<3,middle=a+b<2;
            var sprite=rim?SpaceScene.Sprite.DARK_OAK_PLANKS:star?SpaceScene.Sprite.DARK_OAK_PLANKS:middle?SpaceScene.Sprite.OAK_PLANKS:SpaceScene.Sprite.SPRUCE_PLANKS;
            put(x,-1,z,sprite,worn(x,-1,z,0xffffff));
        }
        for (int x=-8;x<8;x++) for (int y=0;y<TOP;y++) {
            boolean post=x==-5 || x==4;
            if (x>=-4 && x<4) continue;
            put(x,y,BACK,post?SpaceScene.Sprite.DARK_OAK_LOG:SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,y,BACK,0xffffff));
        }
        for (int s=0;s<2;s++) for (int z=BACK;z<FRONT;z++) for (int y=0;y<TOP;y++) {
            boolean post=Math.floorMod(z-BACK,4)==0;
            put(s==0?-9:8,y,z,post?SpaceScene.Sprite.DARK_OAK_LOG:SpaceScene.Sprite.SPRUCE_PLANKS,worn(s,y,z,0xf0e8e4));
        }
        // Loudspeakers on both sides.
        for (int s=0;s<2;s++) {
            int x=s==0?-5:4,z=BACK+1;
            put(x,0,z,SpaceScene.Sprite.NOTE_BLOCK,0xffffff);
            put(x,1,z,SpaceScene.Sprite.NOTE_BLOCK,0xffffff);
            put(x,2,z,SpaceScene.Sprite.JUKEBOX_SIDE,SpaceScene.Sprite.JUKEBOX_TOP,0xffffff,PLAIN);
            put(s==0?-6:5,0,z,SpaceScene.Sprite.BOOKSHELF,SpaceScene.Sprite.OAK_PLANKS,0xffffff,PLAIN);
        }
    }
    /** The wall in the middle with the ring of lamps. It has an odd number of blocks, so it stands half a block aside. */
    private void ring() {
        pose=null;
        glow=0;
        move(STILL,0,0,0);
        for (int x=-4;x<=4;x++) for (int y=0;y<TOP;y++) {
            int a=Math.abs(x),b=Math.abs(y-2);
            boolean lamp=a==2 && b<2 || b==2 && a<2,inside=a<2 && b<2;
            float z=BACK+1,from=Math.max(x-.5f,-4),to=Math.min(x+.5f,4);
            if (inside) z-=.5f;
            else if (lamp) z+=.0f;
            box(from,y,z-1,to,y+1,z,lamp?SpaceScene.Sprite.REDSTONE_LAMP_ON:inside?SpaceScene.Sprite.DEEPSLATE_TILES:SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,lamp?0xffffff:worn(x,y,3,inside?0xc8c4d8:0xe4dce4),lamp?LAMP:PLAIN);
        }
    }
    private void wool(float x0,float y0,float z0,float x1,float y1,float z1,double k) {
        for (float y=y0;y<y1-.01f;y+=1) box(x0,y,z0,x1,Math.min(y+1,y1),z1,SpaceScene.Sprite.WHITE_WOOL,shaded(0xffffff,k*(.90+.10*chance(Math.round(x0*3),Math.round(y),Math.round(z0*3)))),CLOTH);
    }
    /** The curtain opens with the page: first the columns in the middle. */
    private void curtain() {
        ring();
        glow=0;
        for (int s=0;s<2;s++) for (int i=0;i<8;i++) {
            float x=s==0?-i-1:i,deep=1.95f+(i%2==0?0:.38f)+.012f*i;
            // Closed they stand side by side, open they are pushed together at the wall.
            move(CURTAIN,Math.round((1.55f-i*.42f+.42f)*20*.7f+10),s,i*30);
            float low=0;
            box(x,low,deep,x+1,low+.25f,deep+.52f,SpaceScene.Sprite.GOLD_BLOCK,0xffe8c0,PLAIN);
            wool(x,low+.25f,deep,x+1,TOP,deep+.5f,i%2==0?1:.84);
        }
        move(STILL,0,0,0);
    }
    /** The cloth above the curtain, with steps instead of a curve. The light of the lamp goes through it. */
    private void valance() {
        for (int x=-8;x<8;x++) {
            int step=Math.min(Math.floorMod(x,4),3-Math.floorMod(x,4));
            float low=5.0f+step*.5f;
            wool(x,low+.25f,2.62f,x+1,TOP,2.95f,.92);
            box(x,low,2.60f,x+1,low+.25f,2.97f,SpaceScene.Sprite.GOLD_BLOCK,0xffe8c0,PLAIN);
        }
    }
    /** Narrow cloths at both sides, one behind the other. */
    private void legs() {
        for (int s=-1;s<=1;s+=2) for (int i=0;i<4;i++) {
            float z=-1.5f-3*i,in=4.4f-.1f*i;
            for (int k=0;k<4;k++) {
                float a=s*(in+k),b=s*(in+k+1),d=k%2==0?0:.25f;
                wool(Math.min(a,b),0,z+d,Math.max(a,b),TOP,z+d+.5f,.80-.10*i);
            }
        }
    }
    /** A lantern as in the game: an iron foot, the light, and a lid. It stands, or it hangs on a chain up to this height. */
    private void lantern(float x,float y,float z,float chain,float strength) {
        pose=new Matrix4f().translate(x,y,z);
        move(STILL,0,0,0);
        glow=0;
        float p=1/16f;
        box(-3*p,0,-3*p,3*p,p,3*p,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c4cc,PLAIN);
        box(-3*p,6*p,-3*p,3*p,7*p,3*p,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c4cc,PLAIN);
        box(-2*p,7*p,-2*p,2*p,9*p,2*p,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c4cc,PLAIN);
        for (int i=0;i<4;i++) {
            float a=(i&1)==0?-3*p:2*p,b=(i&2)==0?-3*p:2*p;
            box(a,p,b,a+p,6*p,b+p,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c4cc,PLAIN);
        }
        glow=.95f;
        box(-2.4f*p,p,-2.4f*p,2.4f*p,6*p,2.4f*p,SpaceScene.Sprite.MAGMA,FLAME_,PLAIN);
        box(-1.4f*p,1.5f*p,-2.5f*p,1.4f*p,5*p,2.5f*p,SpaceScene.Sprite.WHITE_CONCRETE,0xffd890,PLAIN);
        box(-2.5f*p,1.5f*p,-1.4f*p,2.5f*p,5*p,1.4f*p,SpaceScene.Sprite.WHITE_CONCRETE,0xffd890,PLAIN);
        glow=0;
        for (float h=9*p;y+h<chain;h+=4*p) {
            boolean turned=Math.round(h*4)%2==0;
            box(turned?-p:-.3f*p,h,turned?-.3f*p:-p,turned?p:.3f*p,h+3.4f*p,turned?.3f*p:p,SpaceScene.Sprite.NETHERITE_BLOCK,0xb8b4bc,PLAIN);
        }
        halos.add(new Halo(x,y+3.5f*p,z,1.5f,WARM,strength));
        pose=null;
    }
    private void lamps() {
        // None of them stands in front of the player.
        for (int s=-1;s<=1;s+=2) for (int i=0;i<3;i++) lantern(s*(2.4f+2*i),0,FRONT-.35f,0,.34f);
        for (int s=-1;s<=1;s+=2) for (int i=0;i<3;i++) lantern(s*3.5f,3.1f,-3.5f-4*i,TOP,.42f);
    }
    /** What lies in front of the stage, as far as the camera sees it. */
    private void pit() {
        glow=0;
        pose=null;
        away=true;
        for (int x=-10;x<10;x++) {
            for (int z=FRONT;z<22;z++) {
                boolean carpet=x==-1 || x==0;
                face(0,x,PIT-1,z,x+1,PIT,z+1,carpet?SpaceScene.Sprite.WHITE_WOOL:SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,5,z,0xe8e0e0),carpet?CLOTH:PLAIN,z==FRONT?.55f:.9f,1);
            }
            box(x,PIT,FRONT-.1f,x+1,-1,FRONT-.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,6,1,0xd8ccc8),PLAIN);
            box(x,-1,FRONT-.1f,x+1,-.94f,FRONT+.05f,SpaceScene.Sprite.GOLD_BLOCK,0xffe8c0,PLAIN);
        }
        away=false;
    }

    // ---- The hall ----
    private void hall() {
        for (int z=FRONT;z<22;z++) for (int y=-2;y<TOP+3;y++) for (int s=0;s<2;s++) {
            boolean post=Math.floorMod(z,4)==0;
            put(s==0?-11:10,y,z,post?SpaceScene.Sprite.DARK_OAK_LOG:y<1?SpaceScene.Sprite.DARK_OAK_PLANKS:SpaceScene.Sprite.SPRUCE_PLANKS,worn(s,y,z,0xffffff));
        }
        for (int x=-11;x<11;x++) for (int y=-2;y<TOP+3;y++) {
            boolean door=(x==-1 || x==0) && y>1 && y<4;
            if (!door) put(x,y,22,Math.floorMod(x,4)==1?SpaceScene.Sprite.DARK_OAK_LOG:SpaceScene.Sprite.SPRUCE_PLANKS,worn(x,y,22,0xffffff));
        }
        for (int x=-11;x<11;x++) for (int z=7;z<23;z++) if (z>12 || full(x,TOP,z)) put(x,TOP+2-(Math.floorMod(z,4)==0?1:0),z,SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,9,z,0xc8b8b4));
        for (int x=-11;x<11;x++) for (int z=13;z<17;z++) put(x,TOP+2-(Math.floorMod(z,4)==0?1:0),z,SpaceScene.Sprite.DARK_OAK_PLANKS,worn(x,9,z,0xc8b8b4));
        // The balcony.
        for (int x=-10;x<10;x++) for (int z=18;z<22;z++) put(x,3,z,z==18?SpaceScene.Sprite.DARK_OAK_PLANKS:SpaceScene.Sprite.SPRUCE_PLANKS,worn(x,3,z,0xffffff));
    }
    private void seats() {
        glow=0;
        for (int row=0;row<8;row++) {
            float z=5.2f+1.55f*row,floor=PIT+.42f*row;
            for (int s=-1;s<=1;s+=2) {
                for (int i=0;i<8;i++) {
                    float x=s*(1.65f+1.05f*i);
                    pose=null;
                    move(STILL,0,0,0);
                    // A step for the row, a stair as the seat.
                    if (row>0) box(x-.53f,PIT,z-.75f,x+.53f,floor,z+.80f,SpaceScene.Sprite.DARK_OAK_PLANKS,worn(i,row,s+7,0xc8bcb8),PLAIN);
                    box(x-.44f,floor,z-.40f,x+.44f,floor+.42f,z+.42f,SpaceScene.Sprite.SPRUCE_PLANKS,worn(i,row,s+8,0xf0e4dc),PLAIN);
                    box(x-.44f,floor+.42f,z+.22f,x+.44f,floor+.95f,z+.42f,SpaceScene.Sprite.WHITE_WOOL,0xd8d8d8,CLOTH);
                    if (chance(i,row,s+300)<.90f) villager(x,floor+.42f,z-.02f,row*31+i*7+(s>0?500:0));
                }
            }
        }
        for (int i=0;i<13;i++) if (chance(i,9,310)<.85f) villager(-8.4f+1.4f*i,4,19.0f,900+i);
        // The rail of the balcony.
        pose=null;
        move(STILL,0,0,0);
        for (int x=-10;x<10;x++) {
            box(x+.375f,4,18.1f,x+.625f,4.9f,18.35f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xffffff,PLAIN);
            box(x,4.8f,18.08f,x+1,5.0f,18.37f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xffffff,PLAIN);
            wool(x,3.0f,17.86f,x+1,4.0f,17.99f,x%2==0?.9:.75);
        }
    }
    private static final int[] ROBES={0x8a5a3c,0x6a4a34,0xe8e4dc,0x4a5a78,0x7a3a34,0x3c5a3c,0xb89a50,0x5a4668};
    /** Somebody from the village, in the sizes of the game. They look at the stage. */
    private void villager(float x,float y,float z,int own) {
        pose=new Matrix4f().translate(x,y,z).rotateY((float)Math.PI+(x*.035f)+.25f*(chance(own,1,320)-.5f));
        float p=1/16f*.94f;
        boolean green=chance(own,2,320)<.09f;
        int skin=green?0x6f9a52:shaded(0xc89478,.92+.12*chance(own,3,320)),robe=shaded(ROBES[(int)(chance(own,4,320)*ROBES.length)],.9+.2*chance(own,5,320));
        move(CROWD,own*37,(int)(chance(own,6,320)*255),0);
        glow=0;
        var cloth=SpaceScene.Sprite.WHITE_WOOL;
        var plain=SpaceScene.Sprite.WHITE_CONCRETE_POWDER;
        // The robe over the knees, the body, and the folded arms.
        box(-4*p,0,-3*p,4*p,3*p,7*p,cloth,shaded(robe,.86),PLAIN);
        box(-4*p,0,-3*p,4*p,12*p,3*p,cloth,robe,PLAIN);
        for (int s=-1;s<=1;s+=2) box(s>0?4*p:-8*p,5*p,-1*p,s>0?8*p:-4*p,11.5f*p,4*p,cloth,shaded(robe,.92),PLAIN);
        box(-4*p,5*p,2.5f*p,4*p,8.5f*p,6*p,cloth,shaded(robe,1.05),PLAIN);
        move(CROWD,own*37,(int)(chance(own,6,320)*255),255);
        float n=12*p;
        box(-4*p,n,-4*p,4*p,n+10*p,4*p,plain,skin,PLAIN);
        box(-1*p,n+1*p,4*p,1*p,n+5*p,6*p,plain,shaded(skin,.90),PLAIN);
        for (int s=-1;s<=1;s+=2) {
            float a=s>0?1*p:-3*p;
            box(a,n+5*p,4*p,a+2*p,n+6*p,4.12f*p,SpaceScene.Sprite.WHITE_CONCRETE,green?0xc02828:0xf4f4f4,PLAIN);
            if (!green) box(s>0?1*p:-2*p,n+5*p,4.1f*p,s>0?2*p:-1*p,n+6*p,4.2f*p,SpaceScene.Sprite.WHITE_CONCRETE,0x2e8a48,PLAIN);
        }
        box(-3*p,n+6*p,4*p,3*p,n+7*p,4.2f*p,plain,shaded(skin,.36),PLAIN);
        float hat=chance(own,7,320);
        if (hat<.14f) {
            // Straw, as the farmers have it.
            box(-8*p,n+8*p,-8*p,8*p,n+8.7f*p,8*p,SpaceScene.Sprite.STRIPPED_BIRCH_LOG,0xe8c868,PLAIN);
            box(-4.5f*p,n+8.7f*p,-4.5f*p,4.5f*p,n+11*p,4.5f*p,SpaceScene.Sprite.STRIPPED_BIRCH_LOG,0xe8c868,PLAIN);
        } else if (hat<.26f) box(-4.5f*p,n+6.8f*p,-4.5f*p,4.5f*p,n+10.6f*p,4.5f*p,cloth,shaded(robe,.7),PLAIN);
        move(STILL,0,0,0);
        pose=null;
    }
    private void candles() {
        glow=0;
        for (int s=-1;s<=1;s+=2) for (int i=0;i<4;i++) {
            float x=s*9.4f,z=6+4*i;
            pose=null;
            box(Math.min(x,s*10f),3.75f,z-.06f,Math.max(x,s*10f),3.87f,z+.06f,SpaceScene.Sprite.NETHERITE_BLOCK,0xb8b4bc,PLAIN);
            lantern(x,3.15f,z,0,.42f);
        }
        for (int i=0;i<4;i++) lantern(-4.5f+3*i,2.4f,17.4f,3,.36f);
        // A chandelier out of beams.
        pose=null;
        float y=6.2f;
        box(-2.2f,y,10.88f,2.2f,y+.24f,11.12f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xffffff,PLAIN);
        box(-.12f,y,8.8f,.12f,y+.24f,13.2f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xffffff,PLAIN);
        for (float h=y+.24f;h<TOP+2;h+=.25f) box(-.03f,h,10.97f,.03f,h+.2f,11.03f,SpaceScene.Sprite.NETHERITE_BLOCK,0xb8b4bc,PLAIN);
        float[][] ends={{-2.05f,11},{2.05f,11},{0,8.95f},{0,13.05f},{-1.05f,11},{1.05f,11}};
        for (var e:ends) lantern(e[0],y-.60f,e[1],0,.46f);
        pose=null;
    }
}
