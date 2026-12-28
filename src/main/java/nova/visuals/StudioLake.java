package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The place of the first page of the Studio: a landing of wood on a mountain lake while the sun sets. Maples stand at the shore, a red bridge
 * leads to an island with a pagoda, and paper lanterns swim on the water. See LAKE in arena.glsl, lake.fsh for the water and HubStage for the
 * three cards, which hang over the landing around 0.
 */
final class StudioLake extends Garden {
    static final int PLACE=TotemGrove.PLACE+1;
    /** The lake, as in arena.glsl, and the landing. */
    static final float WATER=-3,DECK=-2.66f;
    private static final int FLOATS=3;
    private static final float WIDE=6.7f,BACK=-1.9f,FRONT=4.4f;
    private static final int WOOD=0xd0b0a0,DARK=0xa88878,RED=0xff4a30;
    /** The line of lanterns over the cards: from post to post. */
    private static final float POLE=5.75f,POLE_Z=-1.45f,LINE=3.95f,SAG=.62f,RAIL=4.15f;
    private static final int HANGING=9;
    /** Lanterns on the water. */
    private static final int SWIMMING=34;
    private static float[] swims(int i) {
        float z=-3.2f-30*(float)Math.pow(chance(i,1,500),1.25),x=(chance(i,2,500)-.5f)*(9+(-z)*1.05f);
        return new float[]{x,WATER,z,.8f+.5f*chance(i,3,500)};
    }
    private static Vector3f hanging(float t) { return new Vector3f(-POLE+2*POLE*t,LINE-SAG*4*t*(1-t),POLE_Z); }

    StudioLake(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override void lights() {
        for (int s=-1;s<=1;s+=2) shine(s*5.35f,DECK+.86f,-.75f,WARM,.85f,1.5f);
        for (int i=0;i<HANGING;i++) {
            var p=hanging((i+.5f)/HANGING);
            shine(p.x,p.y-.42f,p.z,WARM,.62f,1.5f);
        }
        for (int i=0;i<SWIMMING;i++) {
            var p=swims(i);
            shine(p[0],p[1]+.35f,p[2],WARM,.55f,1.0f);
        }
        shine(-7.4f,WATER+1.25f,-6.4f,WARM,.7f,1.5f);
        shine(9.4f,WATER+1.5f,-15.4f,WARM,.8f,1.8f);
    }
    @Override void casters() {
        glow=0;
        move(STILL,0,0,0);
        posts();
        line();
        for (int s=-1;s<=1;s+=2) lantern(s*5.35f,DECK,-.75f,s+4);
        wood=SpaceScene.Sprite.DARK_OAK_LOG;
        bark=0xe0c0b0;
        leaves=SpaceScene.Sprite.OAK_LEAVES;
        leavesA=0xe8702c;
        leavesB=0xc02c20;
        tree(-8.4f,WATER+.42f,-5.6f,1.32f,1);
        fallen(-8.1f,WATER+.46f,-5.4f,1.9f,1);
    }
    @Override void rest() {
        deck();
        shore();
        bridge();
        pagoda();
        swimming();
        boat();
        lilies();
        far();
        heaven();
    }
    @Override void glows() {}

    // ---- The landing ----
    private void posts() {
        for (int s=-1;s<=1;s+=2) {
            pose=null;
            tiles(s*POLE-.11f,WATER-.5f,POLE_Z-.11f,s*POLE+.11f,LINE+.1f,POLE_Z+.11f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(s*POLE-.15f,LINE+.1f,POLE_Z-.15f,s*POLE+.15f,LINE+.22f,POLE_Z+.15f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
            box(s*POLE-.18f,DECK,POLE_Z-.18f,s*POLE+.18f,DECK+.32f,POLE_Z+.18f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xe8e4f0,PLAIN);
        }
        // A rail along the back, open in the middle.
        for (int s=-1;s<=1;s+=2) {
            float a=s<0?-POLE:RAIL,b=a+POLE-RAIL;
            for (int i=0;i<2;i++) tiles(a,DECK+.42f+i*.34f,POLE_Z-.05f,b,DECK+.51f+i*.34f,POLE_Z+.05f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            float x=s*RAIL;
            box(x-.08f,DECK,POLE_Z-.08f,x+.08f,DECK+.96f,POLE_Z+.08f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(x-.10f,DECK+.96f,POLE_Z-.10f,x+.10f,DECK+1.05f,POLE_Z+.10f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        }
        pose=null;
    }
    private void line() {
        glow=0;
        int parts=44;
        for (int i=0;i<parts;i++) {
            Vector3f a=hanging(i/(float)parts),b=hanging((i+1)/(float)parts);
            move(SWAY,30,Math.round(255*.22f*(float)Math.sin(Math.PI*(i+.5)/parts)),0);
            between(a,b);
            float l=a.distance(b)*.5f;
            box(-.013f,-l,-.013f,.013f,l,.013f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
        }
        for (int i=0;i<HANGING;i++) {
            float t=(i+.5f)/HANGING;
            var p=hanging(t);
            move(SWAY,30,Math.round(255*.22f*(float)Math.sin(Math.PI*t)),0);
            pose=new Matrix4f().translate(p.x,p.y-.42f,p.z).rotateY(i*1.1f).scale(1.05f);
            paper(p.x,p.y-.42f,p.z);
        }
        move(STILL,0,0,0);
        pose=null;
    }
    private void deck() {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        int rows=30;
        float w=2*WIDE/rows;
        box(-WIDE+.05f,DECK-.12f,BACK+.05f,WIDE-.05f,DECK-.05f,FRONT,SpaceScene.Sprite.DARK_OAK_PLANKS,0x3a3030,PLAIN);
        for (int i=0;i<rows;i++) {
            float x=-WIDE+i*w,end=BACK-.10f*chance(i,4,510),z=end-1.9f*chance(i,1,510);
            for (int k=0;z<FRONT;k++) {
                float a=Math.max(z,end),b=Math.min(z+2.0f+1.4f*chance(i,k,511),FRONT);
                if (b-a>.05f) {
                    int rgb=shaded(blend(0xe4c0a4,0xb89084,chance(i,k,512)),.62+.26*chance(k,i,513));
                    for (float q=a;q<b;q+=1) box(x+.008f,DECK-.07f,q+(q==a?.008f:0),x+w-.008f,DECK-.008f+.008f*chance(i,k,514),Math.min(q+1,b)-(q+1>=b?.008f:0),SpaceScene.Sprite.STRIPPED_SPRUCE_LOG,rgb,PLAIN);
                }
                z=b;
            }
        }
        for (float x=-WIDE+.3f;x<WIDE;x+=1.22f) tiles(x-.10f,WATER-.8f,BACK+.12f,x+.10f,DECK-.07f,BACK+.32f,1,SpaceScene.Sprite.DARK_OAK_LOG,DARK,PLAIN);
        tiles(-WIDE,DECK-.24f,BACK+.08f,WIDE,DECK-.07f,BACK+.20f,1,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        fallen(-4.6f,DECK+.004f,.6f,2.6f,7);
        fallen(5.2f,DECK+.004f,1.0f,2.0f,8);
        pose=null;
    }
    private void fallen(float x,float y,float z,float wide,int own) {
        for (int i=0;i<60;i++) {
            double a=chance(i,own,520)*Math.TAU,r=wide*Math.sqrt(chance(i,own,521));
            float s=.030f+.03f*chance(i,own,522);
            pose=new Matrix4f().translate(x+(float)(Math.cos(a)*r),y,z+(float)(Math.sin(a)*r*.8)).rotateY(i);
            face(0,-s,0,-s*.7f,s,.004f,s*.7f,SpaceScene.Sprite.WHITE_CONCRETE,blend(0xf07028,0xb02818,chance(i,own,523)),PLAIN,1,1);
        }
        pose=null;
    }

    // ---- The shore ----
    private void rock(float x,float z,float size,int own) {
        for (int layer=0;layer<4;layer++) {
            float w=size*.62f*(1.04f-.19f*layer),h=size*.27f;
            pose=new Matrix4f().translate(x+.09f*layer*(chance(own,1,530)-.5f),WATER-.25f*size+h*layer,z).rotateY(own+.25f*layer);
            box(-w,0,-w*.82f,w,h+.02f,w*.82f,layer==3?SpaceScene.Sprite.MOSS_BLOCK:layer==2?SpaceScene.Sprite.MOSSY_COBBLESTONE:SpaceScene.Sprite.STONE,layer==3?0xa8b088:tone(own,layer,531),PLAIN);
        }
        pose=null;
    }
    /** Land out of whole blocks in steps, as round as blocks can be. */
    private void island(float x,float z,float rx,float rz,float high,int own,int kind) {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        int nx=(int)Math.ceil(rx)+1,nz=(int)Math.ceil(rz)+1;
        for (int i=-nx;i<nx;i++) for (int k=-nz;k<nz;k++) {
            double d=Math.hypot((i+.5)/rx,(k+.5)/rz)+.22*(chance(i,k,540+own)-.5);
            if (d>1) continue;
            float top=(float)(WATER+.20+high*Math.pow(1-d,.75));
            top=WATER+Math.round((top-WATER)*4)/4f;
            boolean edge=d>.80;
            tiles(x+i,WATER-.8f,z+k,x+i+1,top,z+k+1,1,edge?SpaceScene.Sprite.MOSSY_COBBLESTONE:SpaceScene.Sprite.MOSS_BLOCK,shaded(edge?0xd8ccc8:0x9ca070,.66+.26*chance(i,k,541+own)),kind);
        }
    }
    private void shore() {
        island(-9.2f,-6.2f,4.2f,3.0f,.35f,1,PLAIN);
        lantern(-7.4f,WATER+.42f,-6.4f,9);
        rock(-6.2f,-4.2f,.9f,2);
        rock(-5.5f,-5.0f,.55f,3);
        rock(6.9f,-4.0f,1.0f,4);
        rock(7.7f,-3.3f,.7f,5);
        rock(6.2f,-5.0f,.5f,6);
        rock(2.4f,-11.5f,.9f,7);
        // The island of the pagoda.
        island(10.2f,-20f,8.2f,5.6f,1.1f,2,PLAIN);
        lantern(9.4f,WATER+.62f,-15.4f,10);
        tree(4.8f,WATER+.5f,-18.4f,1.05f,3);
        tree(15.4f,WATER+.5f,-16.4f,1.25f,4);
        island(-17f,-17f,7.5f,4.6f,.9f,3,PLAIN);
        tree(-13.4f,WATER+.6f,-15.6f,1.35f,5);
        leavesA=0xe8a838;
        leavesB=0xd86a24;
        tree(-19f,WATER+.8f,-17.5f,1.5f,6);
        for (int s=0;s<2;s++) tree(s==0?17.5f:-15.6f,WATER+.7f,-21,1.3f,7+s);
    }
    /** The round red bridge between both shores. */
    private void bridge() {
        glow=0;
        float x0=-12.2f,x1=3.6f,z=-16.2f,high=2.5f,half=.85f;
        int parts=34;
        for (int i=0;i<parts;i++) {
            float t=(i+.5f)/parts,m=2*t-1,x=x0+(x1-x0)*t,y=WATER+.55f+high*(1-m*m),slope=(float)Math.atan(-high*4*m/(x1-x0));
            float l=(x1-x0)/parts*.5f/(float)Math.cos(slope)+.02f;
            pose=new Matrix4f().translate(x,y,z).rotateZ(slope);
            box(-l,-.10f,-half,l,0,half,SpaceScene.Sprite.SPRUCE_PLANKS,shaded(0xe0b8a4,.8+.2*chance(i,1,550)),PLAIN);
            for (int s=-1;s<=1;s+=2) {
                box(-l,-.34f,s*half-.09f,l,-.06f,s*half+.09f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                box(-l,.74f,s*half-.06f,l,.86f,s*half+.06f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                box(-l,.40f,s*half-.035f,l,.47f,s*half+.035f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            }
            if (i%3!=1) continue;
            for (int s=-1;s<=1;s+=2) {
                pose=new Matrix4f().translate(x,y,z+s*half);
                box(-.08f,-.1f,-.08f,.08f,.96f,.08f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                box(-.105f,.96f,-.105f,.105f,1.08f,.105f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
                if (i%9==4) tiles(-.13f,WATER-.8f-y,-.13f,.13f,-.1f,.13f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,0xd04030,PLAIN);
            }
        }
        pose=null;
    }
    /** Five floors, each smaller than the one below, with bent roofs and warm windows. */
    private void pagoda() {
        glow=0;
        float x=10.6f,z=-21,y=WATER+1.1f,w=2.35f;
        pose=new Matrix4f().translate(x,y,z).rotateY(-.42f);
        var base=pose;
        box(-w-.7f,-.6f,-w-.7f,w+.7f,.15f,w+.7f,SpaceScene.Sprite.STONE,0xd8d0d4,PLAIN);
        float up=.15f;
        for (int floor=0;floor<5;floor++) {
            float high=floor==0?1.9f:1.45f;
            for (int side=0;side<4;side++) {
                pose=new Matrix4f(base).rotateY(side*(float)Math.PI/2);
                int fields=3;
                for (int i=0;i<fields;i++) {
                    float a=-w+2*w*i/fields,b=a+2*w/fields;
                    boolean door=i==1;
                    glow=door?.85f:.42f+.2f*chance(floor,side*3+i,560);
                    box(a,up,w-.10f,b,up+high,w-.05f,SpaceScene.Sprite.WHITE_CONCRETE,door?0xffb058:0xd88850,PLAIN);
                    glow=0;
                    box(a,up,w-.06f,b,up+.38f,w+.02f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                    for (int k=1;k<4;k++) box(a+(b-a)*k/4-.02f,up,w-.06f,a+(b-a)*k/4+.02f,up+high,w,SpaceScene.Sprite.DARK_OAK_PLANKS,DARK,PLAIN);
                    box(a,up+high*.62f,w-.06f,b,up+high*.62f+.05f,w,SpaceScene.Sprite.DARK_OAK_PLANKS,DARK,PLAIN);
                }
                for (int i=0;i<=fields;i++) box(-w+2*w*i/fields-.09f,up,w-.10f,-w+2*w*i/fields+.09f,up+high,w+.06f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                if (floor>0) box(-w-.24f,up+.30f,w+.18f,w+.24f,up+.38f,w+.24f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            }
            up+=high;
            // The roof: layers that become steeper, with raised corners.
            float out=w+1.25f;
            pose=base;
            for (int k=0;k<6;k++) {
                float r=out-k*(out-w*.72f)/6,h=.10f+.035f*k;
                for (float a=-r;a<r-.01f;a+=r/2) for (float b=-r;b<r-.01f;b+=r/2) if (k==5 || Math.abs(a+r/4)>r*.45f || Math.abs(b+r/4)>r*.45f)
                    box(a,up,b,a+r/2,up+h,b+r/2,SpaceScene.Sprite.DEEPSLATE_TILES,shaded(0xa8a8c4,.72+.24*chance(k,Math.round(a*7+b*3),561)),PLAIN);
                up+=h;
            }
            for (int c=0;c<4;c++) {
                pose=new Matrix4f(base).rotateY((c+.5f)*(float)Math.PI/2).translate(0,up-.86f,out*1.36f).rotateX(-.45f);
                box(-.10f,0,-.55f,.10f,.13f,.24f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
                glow=.95f;
                box(-.07f,-.42f,.02f,.07f,-.20f,.16f,SpaceScene.Sprite.WHITE_CONCRETE,PAPER,PLAIN);
                glow=0;
            }
            w*=.84f;
        }
        pose=base;
        for (int k=0;k<7;k++) box(-.24f+.024f*k,up+k*.24f,-.24f+.024f*k,.24f-.024f*k,up+k*.24f+.10f,.24f-.024f*k,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        box(-.045f,up,-.045f,.045f,up+2.2f,.045f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        halos.add(new Halo(x-1.2f,WATER+2.4f,z+3.0f,5.5f,WARM,.34f));
        halos.add(new Halo(x-1.0f,WATER+6.0f,z+2.4f,4.5f,WARM,.24f));
        pose=null;
    }

    // ---- On the water ----
    private void swimming() {
        for (int i=0;i<SWIMMING;i++) {
            var p=swims(i);
            float s=p[3];
            if (Math.hypot((p[0]+9.2)/4.4,(p[2]+6.2)/3.2)<1.1 || Math.hypot((p[0]-10.2)/8.4,(p[2]+20)/5.8)<1.1 || Math.hypot((p[0]+17)/7.7,(p[2]+17)/4.8)<1.1) continue;
            move(FLOATS,i*29,0,0);
            pose=new Matrix4f().translate(p[0],p[1]+.05f,p[2]).rotateY(i*1.7f).scale(s);
            glow=0;
            box(-.24f,-.08f,-.24f,.24f,.03f,.24f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            glow=.92f;
            box(-.17f,.03f,-.17f,.17f,.42f,.17f,SpaceScene.Sprite.WHITE_CONCRETE,i%4==1?0xff7c48:PAPER,PLAIN);
            glow=0;
            for (int k=0;k<4;k++) {
                float a=(k&1)==0?-.19f:.15f,b=(k&2)==0?-.19f:.15f;
                box(a,.03f,b,a+.04f,.46f,b+.04f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            }
            halos.add(new Halo(p[0],p[1]+.32f,p[2],1.7f*s,WARM,.42f));
        }
        move(STILL,0,0,0);
        pose=null;
    }
    private void boat() {
        move(FLOATS,77,0,0);
        pose=new Matrix4f().translate(4.5f,WATER+.02f,-7.4f).rotateY(.55f);
        var base=pose;
        glow=0;
        box(-1.3f,-.10f,-.42f,1.3f,.04f,.42f,SpaceScene.Sprite.SPRUCE_PLANKS,WOOD,PLAIN);
        for (int s=-1;s<=1;s+=2) {
            tiles(-1.3f,0,s<0?-.50f:.40f,1.3f,.34f,s<0?-.40f:.50f,1,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            pose=new Matrix4f(base).translate(s*1.25f,.04f,0).rotateZ(s*.55f);
            box(-.10f,-.06f,-.40f,.62f*(s>0?1:.2f),.10f,.40f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            pose=base;
        }
        box(-.55f,.20f,-.42f,-.30f,.27f,.42f,SpaceScene.Sprite.SPRUCE_PLANKS,WOOD,PLAIN);
        box(1.02f,.1f,-.03f,1.08f,1.35f,.03f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        box(.72f,1.28f,-.02f,1.08f,1.33f,.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        pose.translate(.76f,.88f,0);
        var spot=pose.getTranslation(new Vector3f());
        paper(spot.x,spot.y,spot.z);
        move(STILL,0,0,0);
        pose=null;
    }
    private void lilies() {
        var picture=sprites[SpaceScene.Sprite.LILY_PAD.ordinal()];
        glow=0;
        for (int i=0;i<64;i++) {
            int group=i%5;
            float cx=new float[]{-4.6f,5.4f,1.2f,-2.4f,8.6f}[group],cz=new float[]{-3.6f,-6.2f,-4.6f,-9.5f,-9.8f}[group];
            float x=cx+2.6f*(chance(i,1,570)-.5f),z=cz+2.0f*(chance(i,2,570)-.5f),s=.24f+.16f*chance(i,3,570);
            pose=new Matrix4f().translate(x,WATER+.02f+.001f*(i%7),z).rotateY(i*1.9f);
            for (var p:PICTURE) vertex((p[0]*2-1)*s,0,(p[1]*2-1)*s,0,1,0,picture.getU(p[0]),picture.getV(p[1]),shaded(0x5f8a4c,.8+.4*chance(i,4,570)),1,PLAIN);
            if (i%7!=2) continue;
            for (int k=0;k<8;k++) {
                pose=new Matrix4f().translate(x,WATER+.05f,z).rotateY(k*.785f).rotateX(k%2==0?.55f:1.0f);
                box(-.035f,0,-.012f,.035f,.17f,.012f,SpaceScene.Sprite.WHITE_CONCRETE,k%2==0?0xffb8d0:0xffe0ea,PLAIN);
            }
        }
        pose=null;
    }
    /** Dark firs on the far shore. */
    private void far() {
        glow=0;
        move(STILL,0,0,0);
        for (int i=0;i<150;i++) {
            double a=(chance(i,1,580)-.5)*2.3,r=44+34*chance(i,2,580);
            if (Math.abs(a+.12)<.10) continue;
            float x=(float)(Math.sin(a)*r),z=(float)(-Math.cos(a)*r),tall=3.6f+3.6f*chance(i,3,580);
            pose=new Matrix4f().translate(x,WATER+.1f,z).rotateY(i);
            int parts=6;
            for (int k=0;k<parts;k++) {
                float t=k/(float)parts,w=tall*.23f*(1-t*.86f),y=tall*(.10f+.90f*t);
                var keep=new Matrix4f(pose);
                pose.rotateY(k*.5f);
                tiles(-w,y,-w,w,y+tall*.17f,w,1.5f,SpaceScene.Sprite.SPRUCE_LEAVES,shaded(blend(0x6a5a6c,0x9a5a48,chance(i,4,580)),.65+.35*chance(i,k,581)),ROCK);
                pose=keep;
            }
        }
        for (int i=0;i<40;i++) {
            double a=(i/40.-.5)*2.6;
            float r=62+8*chance(i,5,580),x=(float)(Math.sin(a)*r),z=(float)(-Math.cos(a)*r),w=4.2f;
            pose=new Matrix4f().translate(x,WATER-.6f,z).rotateY((float)a+chance(i,6,580));
            tiles(-w,0,-w,w,.9f+.9f*chance(i,7,580),w,2,SpaceScene.Sprite.MOSS_BLOCK,0x74605c,ROCK);
        }
        pose=null;
    }
}
