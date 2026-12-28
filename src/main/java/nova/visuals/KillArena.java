package nova.visuals;

import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

/**
 * The arena of the kill effects: a round floor of blackstone on a pillar of basalt, with a ring of pointed arches, some of them broken.
 * Below it is a sea of lava, around it stand black rocks, and behind the largest arch the sun is covered. The way to the sun is negative
 * z, and an angle of 0 is positive z. See arena.glsl and KillStage. Everything is built once, on a worker. KillRoom and KillDojo are the
 * other two places.
 */
class KillArena extends SpaceScene.Builder {
    static final int LAVA=9,FIRE=10,SIGN=11,ROCK=12,FALL=13,METAL=14;
    private static final int CHAINED=2,FLOATS=3,FLAME=4;
    /** The arches, and how far the floor goes. */
    private static final int PILLARS=10;
    private static final float RING=10.2f,FLOOR=9.3f,SEA=-6.6f;
    /** The bowls, repeated in arena.glsl. */
    private static final float BOWL_R=8.30f;
    private static final int SOUL=0x38b8ff,EMBER=0xff7a28;
    private static final String[] BLADES={"iron","diamond","netherite","golden"};

    /** The sword in the hand of the player comes after everything else. */
    int held;
    private final int[][] blades=new int[BLADES.length][];

    KillArena(TextureAtlasSprite[] sprites) { super(sprites); }

    /** Main thread. The places in the atlas are read here, the work is done elsewhere. */
    static SceneMesh mesh(int place,int[] held) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var sprites=new TextureAtlasSprite[SpaceScene.Sprite.values().length];
        for (var sprite:SpaceScene.Sprite.values()) sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(Locale.ROOT)));
        var files=Minecraft.getInstance().getResourceManager();
        return new SceneMesh("Nova arena",()->{
            var arena=place==1?new KillRoom(sprites):place==2?new KillDojo(sprites):place==EmoteTheater.PLACE?new EmoteTheater(sprites):
                    place==TotemGrove.PLACE?new TotemGrove(sprites):place==StudioLake.PLACE?new StudioLake(sprites):new KillArena(sprites);
            for (int i=0;i<BLADES.length;i++) {
                var file=files.getResource(Identifier.withDefaultNamespace("textures/item/"+BLADES[i]+"_sword.png"));
                if (file.isEmpty()) continue;
                try (var in=file.get().open()) {
                    var image=ImageIO.read(in);
                    int n=image.getWidth();
                    // A pack with larger pictures gets a few of their pixels only.
                    var pixels=new int[256];
                    for (int k=0;k<256;k++) pixels[k]=image.getRGB((k%16*2+1)*n/32,(k/16*2+1)*n/32);
                    arena.blades[i]=pixels;
                }
            }
            arena.build();
            arena.marks(held);
            return SceneMesh.Built.of(arena.data,arena.at,arena.solid,arena.near,place==EmoteTheater.PLACE?held[1]:0,1<<SKY,1<<CHAINED|1<<FLOATS|1<<Garden.SWAY,.36f);
        });
    }

    /** Where the parts of the mesh begin that are drawn on their own. */
    void marks(int[] to) { to[0]=held; }
    @Override float height(float x,float z) { return 0; }

    @Override SpaceScene.Builder build() {
        lights();
        casters();
        near=quads();
        rest();
        Layers.part(data,quads(),VERTEX);
        solid=quads();
        glows();
        for (var h:halos) halo(h);
        held=quads();
        pose=new Matrix4f();
        blade(2,1);
        pose=null;
        return this;
    }
    /** Lamps first: everything after them is lit by them. */
    void lights() {
        for (int i=0;i<4;i++) {
            double a=(i*.25+.125)*Math.TAU;
            shine((float)Math.sin(a)*BOWL_R,1.55f,(float)Math.cos(a)*BOWL_R,SOUL,.95f,1.55f);
        }
        for (int k=0;k<PILLARS;k++) if (!broken(k) && k%2==0) {
            double a=span(k);
            shine((float)Math.sin(a)*9.7f,4.35f,(float)Math.cos(a)*9.7f,EMBER,.75f,1.5f);
        }
    }
    /** What throws shadows. */
    void casters() {
        for (int k=0;k<PILLARS;k++) {
            pillar(k);
            arch(k);
            wall(k);
        }
        bowls();
        graves();
    }
    /** The rest of the solid things. */
    void rest() {
        floor();
        body();
        chains();
        crags();
        citadel();
        sea();
        heaven();
    }
    /** What only gives light. The halos follow. */
    void glows() { fires(); }
    int quads() { return at/(4*VERTEX); }

    // ---- Parts ----
    /** Everything around the middle is counted by its angle. */
    private static double post(int k) { return Math.PI+(k+.5)*Math.TAU/PILLARS; }
    private static double span(int k) { return Math.PI+k*Math.TAU/PILLARS; }
    private static boolean broken(int k) { k=Math.floorMod(k,PILLARS); return k==3 || k==6 || k==8; }
    private static boolean fallen(int k) { return Math.floorMod(k,PILLARS)==6; }
    void around(double a,double r,double y) { pose=new Matrix4f().translate((float)(Math.sin(a)*r),(float)y,(float)(Math.cos(a)*r)).rotateY((float)a); }
    private SpaceScene.Sprite brick(int a,int b,int c) {
        float k=chance(a,b,c);
        return k<.60f?SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS:k<.80f?SpaceScene.Sprite.CRACKED_POLISHED_BLACKSTONE_BRICKS:k<.93f?SpaceScene.Sprite.POLISHED_BLACKSTONE:SpaceScene.Sprite.BLACKSTONE;
    }
    int tone(int a,int b,int c) {
        double k=.78+.22*chance(a,b,c+40);
        return shaded(chance(b,c,a)<.5f?0xfff4ee:0xf2eeff,k);
    }
    /** Large bodies out of parts of this size, so that the pictures keep their size. The lower side is left out. */
    void tiles(float x0,float y0,float z0,float x1,float y1,float z1,float size,SpaceScene.Sprite sprite,int rgb,int kind) {
        int nx=Math.max(1,Math.round((x1-x0)/size)),ny=Math.max(1,Math.round((y1-y0)/size)),nz=Math.max(1,Math.round((z1-z0)/size));
        float dx=(x1-x0)/nx,dy=(y1-y0)/ny,dz=(z1-z0)/nz,grain=1/Math.max(1,size);
        for (int j=0;j<ny;j++) {
            float a=y0+j*dy,b=a+dy;
            for (int i=0;i<nx;i++) {
                face(2,x0+i*dx,a,z0,x0+(i+1)*dx,b,z1,sprite,rgb,kind,1,grain);
                face(5,x0+i*dx,a,z0,x0+(i+1)*dx,b,z1,sprite,rgb,kind,1,grain);
            }
            for (int i=0;i<nz;i++) {
                face(3,x0,a,z0+i*dz,x1,b,z0+(i+1)*dz,sprite,rgb,kind,1,grain);
                face(4,x0,a,z0+i*dz,x1,b,z0+(i+1)*dz,sprite,rgb,kind,1,grain);
            }
        }
        for (int i=0;i<nx;i++) for (int k=0;k<nz;k++) face(0,x0+i*dx,y0,z0+k*dz,x0+(i+1)*dx,y1,z0+(k+1)*dz,sprite,rgb,kind,1,grain);
    }
    /** A stone of a round floor: between two circles and two angles. */
    private void slab(double r0,double r1,double a0,double a1,float y0,float y1,SpaceScene.Sprite sprite,int rgb,int kind,float open) {
        float[] s={(float)Math.sin(a0),(float)Math.sin(a1)},c={(float)Math.cos(a0),(float)Math.cos(a1)},r={(float)r0,(float)r1};
        var picture=sprites[sprite.ordinal()];
        float wide=(float)Math.min(1,(a1-a0)*(r0+r1)*.5),high=(float)Math.min(1,r1-r0),deep=Math.min(1,y1-y0);
        int own=(int)Math.round(a0*911+r0*57);
        float u=(1-wide)*chance(own,1,3),v=(1-high)*chance(own,2,3);
        // The way around, the way out: the upper side, then the four others.
        int[][] top={{0,0},{1,0},{1,1},{0,1}};
        for (var p:top) vertex(s[p[1]]*r[p[0]],y1,c[p[1]]*r[p[0]],0,1,0,picture.getU(u+p[1]*wide),picture.getV(v+p[0]*high),rgb,open,kind);
        if (deep<.02f) return;
        double middle=(a0+a1)*.5;
        for (int side=0;side<4;side++) {
            int a=side==0?0:side==1?1:0,b=side<2?a:1;
            // Two along the circles, two along the way out.
            int ra=side==0?1:side==1?0:side==2?0:1,rb=side==0?1:side==1?0:side==2?1:0,ka=side==0?0:side==1?1:side==2?0:1,kb=side==0?1:side==1?0:side==2?0:1;
            float nx,nz;
            if (side<2) {
                nx=(float)Math.sin(middle)*(side==0?1:-1);
                nz=(float)Math.cos(middle)*(side==0?1:-1);
            } else {
                nx=side==2?-c[0]:c[1];
                nz=side==2?s[0]:-s[1];
            }
            float w=side<2?wide:high;
            float[][] k={{ra,ka,1},{ra,ka,0},{rb,kb,0},{rb,kb,1}};
            for (int i=0;i<4;i++) vertex(s[(int)k[i][1]]*r[(int)k[i][0]],k[i][2]==1?y1:y0,c[(int)k[i][1]]*r[(int)k[i][0]],nx,0,nz,
                    picture.getU(i<2?0:w),picture.getV(k[i][2]==1?0:deep),rgb,open*(k[i][2]==1?.9f:.35f),kind);
        }
    }

    // ---- The floor ----
    private void floor() {
        pose=null;
        glow=0;
        move(STILL,0,0,0);
        // Below the gaps it is dark.
        for (int i=0;i<40;i++) for (int k=0;k<5;k++) slab(k*2.1,k*2.1+2.1,i*Math.TAU/40,(i+1)*Math.TAU/40,-.09f,-.085f,SpaceScene.Sprite.BLACKSTONE,0x5a5050,PLAIN,.35f);
        double[] rings={.62,1.30,1.44,2.30,3.16,3.30,4.20,5.20,6.25,7.30,8.35,FLOOR};
        for (int i=0;i<8;i++) slab(0,.60,i*Math.TAU/8,(i+1)*Math.TAU/8,-.08f,.02f,SpaceScene.Sprite.CHISELED_POLISHED_BLACKSTONE,0xfff0e6,PLAIN,1);
        for (int n=0;n+1<rings.length;n++) {
            double r0=rings[n],r1=rings[n+1];
            boolean sign=n==1 || n==4;
            if (sign) {
                // A ring of light that every hit fills further. Now and then a sign stands in it.
                int parts=n==1?36:72;
                for (int i=0;i<parts;i++) {
                    double a=i*Math.TAU/parts,b=(i+1)*Math.TAU/parts;
                    if (n==4 && i%9==8) {
                        slab(r0-.06,r1+.06,a+.006,b-.006,-.08f,.022f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN,1);
                        continue;
                    }
                    slab(r0+.012,r1-.012,a,b,-.055f,-.030f,SpaceScene.Sprite.WHITE_CONCRETE,0xffffff,SIGN,n==1?.5f:0);
                }
                continue;
            }
            int count=(int)Math.round(Math.PI*(r0+r1)/(n<4?.78:1.02));
            double shift=chance(n,3,7)*.7;
            for (int i=0;i<count;i++) {
                double a=shift+i*Math.TAU/count,b=shift+(i+1)*Math.TAU/count,gap=.012/(r0+.3);
                float up=.020f*(chance(n,i,11)-.5f);
                float luck=chance(n,i,5);
                // Towards the edge the stones are older.
                var sprite=n==0?SpaceScene.Sprite.POLISHED_BLACKSTONE:luck<.035f?SpaceScene.Sprite.GILDED_BLACKSTONE:n<7?(luck<.5f?SpaceScene.Sprite.POLISHED_BLACKSTONE:luck<.86f?SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS:SpaceScene.Sprite.CRACKED_POLISHED_BLACKSTONE_BRICKS)
                        :luck<.34f?SpaceScene.Sprite.CRACKED_POLISHED_BLACKSTONE_BRICKS:luck<.66f?SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS:luck<.88f?SpaceScene.Sprite.POLISHED_BLACKSTONE:SpaceScene.Sprite.BLACKSTONE_TOP;
                if (n>8 && luck>.975f) continue;
                slab(r0+.012,r1-.012,a+gap,b-gap,-.10f,up,sprite,tone(n,i,2),PLAIN,1);
            }
        }
        // Eight narrow lines of light run outwards between the two rings.
        for (int i=0;i<8;i++) {
            pose=new Matrix4f().rotateY((float)((i+.5)*Math.TAU/8));
            for (float z=1.5f;z<3.1f;z+=.28f) face(0,-.030f,0,z,.030f,.024f,z+.20f,SpaceScene.Sprite.WHITE_CONCRETE,0xffffff,SIGN,.25f,1);
        }
        pose=null;
    }
    /** The rim below the arches, and the columns of basalt under all of it. */
    private void body() {
        glow=0;
        move(STILL,0,0,0);
        pose=null;
        for (int i=0;i<60;i++) {
            double a=i*Math.TAU/60,b=(i+1)*Math.TAU/60;
            slab(FLOOR,11.1,a+.001,b-.001,-1.2f,.10f+.02f*chance(i,3,3),brick(i,2,2),tone(i,4,2),PLAIN,1);
        }
        for (int row=0;row<2;row++) for (int i=0;i<46;i++) {
            double a=(i+.5*row)*Math.TAU/46;
            float w=.62f+.20f*chance(i,row,8),top=row==0?-.35f-1.3f*chance(i,5,8):-1.6f-2.6f*chance(i,6,8);
            around(a,row==0?10.95:11.75,0);
            tiles(-w,SEA-.8f,-w,w,top,w,1,SpaceScene.Sprite.BASALT_SIDE,tone(i,row,9),PLAIN);
        }
        pose=null;
    }

    // ---- The ring of arches ----
    private void pillar(int k) {
        around(post(k),RING,.1);
        move(STILL,0,0,0);
        glow=0;
        boolean stump=fallen(k);
        var base=pose;
        box(-.86f,0,-.86f,.86f,.34f,.86f,SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,tone(k,1,1),PLAIN);
        box(-.72f,.34f,-.72f,.72f,.62f,.72f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(k,2,1),PLAIN);
        float top=stump?1.5f+.4f*chance(k,3,1):2.86f;
        // A strong core with four thin shafts at its sides.
        tiles(-.42f,.62f,-.42f,.42f,top,.42f,.84f,SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,tone(k,3,1),PLAIN);
        for (int i=0;i<4;i++) {
            float x=(i&1)==0?-.44f:.44f,z=(i&2)==0?-.44f:.44f;
            tiles(x-.15f,.62f,z-.15f,x+.15f,top-(stump?.5f*chance(k,i,4):0),z+.15f,.9f,SpaceScene.Sprite.POLISHED_BASALT_SIDE,tone(k,i,5),PLAIN);
        }
        if (stump) {
            // The rest of it lies on the floor.
            for (int i=0;i<4;i++) {
                pose=new Matrix4f(base).translate(-.9f+.75f*i,.22f+.05f*i%2,-1.75f-.35f*chance(k,i,8)).rotateY(.4f*chance(k,i,9)).rotateX(.25f*chance(k,i,12));
                box(-.36f,-.36f,-.36f,.36f,.36f,.36f,brick(k,i,14),tone(k,i,15),PLAIN);
            }
            pose=null;
            return;
        }
        box(-.60f,1.62f,-.60f,.60f,1.80f,.60f,SpaceScene.Sprite.GILDED_BLACKSTONE,tone(k,6,1),PLAIN);
        box(-.66f,2.80f,-.66f,.66f,3.00f,.66f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(k,7,1),PLAIN);
        box(-.80f,3.00f,-.80f,.80f,3.28f,.80f,SpaceScene.Sprite.CHISELED_POLISHED_BLACKSTONE,tone(k,8,1),PLAIN);
        // Above the arches a slender point.
        tiles(-.50f,3.28f,-.42f,.50f,5.7f,.42f,.9f,SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,tone(k,9,1),PLAIN);
        box(-.64f,5.7f,-.58f,.64f,5.92f,.58f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(k,10,1),PLAIN);
        float w=.46f,y=5.92f,high=broken(k) || broken(k+1)?.55f:1;
        for (int i=0;i<6 && i/6f<high;i++) {
            box(-w,y,-w,w,y+.42f,w,SpaceScene.Sprite.SMOOTH_BASALT,tone(k,i,17),PLAIN);
            y+=.42f;
            w*=.74f;
        }
        for (int i=0;i<4;i++) {
            float x=(i&1)==0?-.50f:.50f,z=(i&2)==0?-.44f:.44f;
            box(x-.09f,5.92f,z-.09f,x+.09f,6.5f,z+.09f,SpaceScene.Sprite.POLISHED_BASALT_SIDE,tone(k,i,18),PLAIN);
        }
        pose=null;
    }
    private static final int STONES=9;
    private void arch(int k) {
        double a=span(k);
        float half=2.60f,off=half*.30f,inner=half+off,y=3.30f;
        double most=Math.acos(off/inner);
        around(a,RING*Math.cos(Math.PI/PILLARS),0);
        var base=pose;
        boolean gone=broken(k);
        for (int side=-1;side<=1;side+=2) {
            if (gone && (fallen(k) && side<0 || fallen(k-1) && side>0)) continue;
            int stays=gone?side<0?5:3:STONES;
            for (int i=0;i<STONES;i++) {
                double from=most*i/STONES,to=most*(i+1)/STONES,middle=(from+to)*.5;
                float long_=(float)((to-from)*inner*.5)+.045f;
                if (i>=stays) {
                    // What is missing still hangs in the air, or it is gone.
                    if (chance(k,i,side+20)<.42f) continue;
                    move(FLOATS,(int)(chance(k,i,side+3)*255),0,0);
                }
                float drift=i>=stays?.14f+.34f*chance(k,i,side+6):0;
                float turned=i>=stays?(chance(k,i,side+9)-.5f)*1.1f:0;
                pose=new Matrix4f(base).translate((float)(side*(Math.cos(middle)*(inner+drift)-off)),(float)(y+Math.sin(middle)*(inner+drift)),turned*.5f)
                        .rotateZ((float)(side>0?middle:Math.PI-middle)).rotateY(turned*.6f).rotateZ(turned*.35f);
                box(0,-long_,-.40f,.50f,long_,.40f,brick(k,i,side+30),tone(k,i,side+31),PLAIN);
                box(.46f,-long_*.98f,-.27f,.74f,long_*.98f,.27f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(k,i,side+33),PLAIN);
                box(-.09f,-long_*.96f,-.20f,.03f,long_*.96f,.20f,SpaceScene.Sprite.POLISHED_BASALT_SIDE,tone(k,i,side+35),PLAIN);
                move(STILL,0,0,0);
            }
        }
        if (!gone) {
            // The last stone, and below every second one a lamp on a short chain.
            float top=(float)(y+Math.sin(most)*inner);
            pose=new Matrix4f(base).translate(0,top+.24f,0);
            box(-.30f,-.40f,-.47f,.30f,.70f,.47f,SpaceScene.Sprite.CHISELED_POLISHED_BLACKSTONE,0xfff0e0,PLAIN);
            pose.translate(0,.70f,0).rotateZ((float)Math.PI/4);
            box(-.20f,-.20f,-.20f,.20f,.20f,.20f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
            if (k%2==0 && k!=0) {
                for (float h=top-.25f;h>4.75f;h-=.20f) link(new Matrix4f(base).translate(0,h,0).rotateY(Math.round(h*5)%2*1.5708f),.09f,.15f,.026f);
                pose=new Matrix4f(base).translate(0,4.45f,0);
                box(-.20f,.20f,-.20f,.20f,.26f,.20f,SpaceScene.Sprite.NETHERITE_BLOCK,0xd8d0d0,PLAIN);
                box(-.20f,-.24f,-.20f,.20f,-.18f,.20f,SpaceScene.Sprite.NETHERITE_BLOCK,0xd8d0d0,PLAIN);
                for (int i=0;i<4;i++) box((i&1)==0?-.19f:.15f,-.18f,(i&2)==0?-.19f:.15f,(i&1)==0?-.15f:.19f,.20f,(i&2)==0?-.15f:.19f,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c0c0,PLAIN);
                glow=1;
                cube(0,0,0,.20f,.26f,.20f,SpaceScene.Sprite.MAGMA,0xffc070,PLAIN);
                glow=0;
                float r=(float)(RING*Math.cos(Math.PI/PILLARS));
                halos.add(new Halo((float)Math.sin(a)*r,4.45f,(float)Math.cos(a)*r,1.9f,EMBER,.62f));
            }
        }
        pose=null;
    }
    /** The low wall between the pillars, with gaps. */
    private void wall(int k) {
        around(span(k),RING*Math.cos(Math.PI/PILLARS),.1);
        move(STILL,0,0,0);
        glow=0;
        for (int i=0;i<7;i++) {
            float x=-2.31f+.66f*i,h=.40f+.10f*chance(k,i,51);
            if (broken(k) && chance(k,i,52)<.45f || chance(k,i,53)<.05f) {
                if (chance(k,i,54)<.6f) box(x,0,-.2f,x+.36f,.20f,.25f,brick(k,i,55),tone(k,i,56),PLAIN);
                continue;
            }
            box(x,0,-.27f,x+.645f,h,.27f,brick(k,i,57),tone(k,i,58),PLAIN);
            if (i%2==1) box(x+.10f,h,-.21f,x+.54f,h+.17f,.21f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(k,i,59),PLAIN);
        }
        pose=null;
    }

    // ---- What stands on it ----
    private void bowls() {
        for (int i=0;i<4;i++) {
            double a=(i*.25+.125)*Math.TAU;
            around(a,BOWL_R,0);
            move(STILL,0,0,0);
            box(-.42f,0,-.42f,.42f,.16f,.42f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xf0e8e8,PLAIN);
            box(-.17f,.16f,-.17f,.17f,.86f,.17f,SpaceScene.Sprite.POLISHED_BASALT_SIDE,0xf0e8e8,PLAIN);
            box(-.25f,.42f,-.25f,.25f,.52f,.25f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
            box(-.34f,.86f,-.34f,.34f,.98f,.34f,SpaceScene.Sprite.NETHERITE_BLOCK,0xe0d8d8,PLAIN);
            for (int s=0;s<4;s++) {
                var keep=pose;
                pose=new Matrix4f(pose).rotateY(s*1.5708f);
                box(-.46f,.96f,.36f,.46f,1.24f,.46f,SpaceScene.Sprite.NETHERITE_BLOCK,0xe8e0e0,PLAIN);
                box(-.06f,1.0f,.45f,.06f,1.36f,.52f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
                pose=keep;
            }
            glow=.75f;
            box(-.36f,.97f,-.36f,.36f,1.12f,.36f,SpaceScene.Sprite.SMOOTH_BASALT,SOUL,PLAIN);
            glow=0;
        }
        pose=null;
    }
    private void fires() {
        for (int i=0;i<4;i++) {
            double a=(i*.25+.125)*Math.TAU;
            for (int layer=0;layer<3;layer++) {
                var picture=sprites[(layer==1?SpaceScene.Sprite.SOUL_FIRE_1:SpaceScene.Sprite.SOUL_FIRE_0).ordinal()];
                float x=(float)(Math.sin(a)*BOWL_R)+(layer-1)*.17f,z=(float)(Math.cos(a)*BOWL_R)+(layer==1?.10f:-.06f);
                pose=null;
                glow=1;
                for (var c:PICTURE) {
                    move(FLAME,c[0]*255,(1-c[1])*255,Math.round(255*(layer==1?.27f:.20f)));
                    vertex(x,1.08f,z,0,1,0,picture.getU(c[0]),picture.getV(c[1]),0xffffff,1,FIRE);
                }
            }
            glow=0;
            move(STILL,0,0,0);
            halos.add(new Halo((float)Math.sin(a)*BOWL_R,1.45f,(float)Math.cos(a)*BOWL_R,3.3f,SOUL,.50f));
        }
    }
    /** The swords of those who have lost here. */
    private void graves() {
        float[][] all={{-6.1f,-3.7f,0},{-5.2f,-5.6f,2},{5.0f,-5.3f,0},{6.6f,-2.6f,1},{7.2f,1.7f,2},{-7.4f,.9f,3},{-6.3f,4.1f,0},{5.4f,5.3f,0},{2.7f,-7.2f,2},{-2.6f,-7.3f,1},{.6f,7.6f,0},{-3.6f,6.7f,2}};
        for (int i=0;i<all.length;i++) {
            var g=all[i];
            if (blades[(int)g[2]]==null) continue;
            move(STILL,0,0,0);
            pose=new Matrix4f().translate(g[0],.80f+.12f*chance(i,3,70),g[1]).rotateY(chance(i,1,70)*6.28f).rotateX(.42f*(chance(i,2,70)-.5f)).rotateZ((float)Math.PI+.34f*(chance(i,4,70)-.5f));
            blade((int)g[2],1.15f);
        }
        pose=null;
    }
    /** A sword out of the pixels of its picture. It stands on the middle of its grip, and the blade shows upwards. */
    void blade(int kind,float large) {
        var p=blades[kind];
        if (p==null) return;
        float u=.066f*large,d=.55f*u;
        glow=0;
        pose.rotateZ((float)Math.PI/4).translate(-3.3f*u,-3.3f*u,0);
        for (int j=0;j<16;j++) for (int i=0;i<16;i++) {
            int c=p[j*16+i];
            if (c>>>24<128) continue;
            float x0=i*u,y0=(15-j)*u;
            for (int f=0;f<6;f++) {
                var n=FACES[f];
                int x=i+n[0],y=j-n[1];
                // Between two pixels there is nothing to see.
                if (n[2]==0 && x>=0 && x<16 && y>=0 && y<16 && p[y*16+x]>>>24>=128) continue;
                face(f,x0,y0,-d,x0+u,y0+u,d,SpaceScene.Sprite.WHITE_CONCRETE,c&0xffffff,METAL,1,1);
            }
        }
    }

    // ---- Around it ----
    private void link(Matrix4f at,float w,float h,float thick) {
        pose=at;
        for (int s=-1;s<=1;s+=2) {
            cube(s*w,0,0,2*thick,2*h,2*thick,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c0c8,PLAIN);
            cube(0,s*h,0,2*w+2*thick,2*thick,2*thick,SpaceScene.Sprite.NETHERITE_BLOCK,0xc8c0c8,PLAIN);
        }
    }
    /** Great chains hold the arena between the rocks. */
    private static final double[] HOLD={2.0,4.2,5.35,.72};
    private static final float HOLD_R=33;
    private void chains() {
        for (int n=0;n<HOLD.length;n++) {
            double a=HOLD[n];
            float x0=(float)Math.sin(a)*11.2f,z0=(float)Math.cos(a)*11.2f,y0=-.5f,x1=(float)Math.sin(a)*HOLD_R,z1=(float)Math.cos(a)*HOLD_R,y1=8.5f+2*chance(n,3,80);
            int count=44;
            for (int i=0;i<count;i++) {
                float t=(i+.5f)/count,sag=4*t*(1-t);
                float y=y0+(y1-y0)*t-1.9f*sag,slope=(float)Math.atan2((y1-y0)-1.9f*4*(1-2*t),HOLD_R-11.2f);
                move(CHAINED,n*40,Math.round(255*(float)Math.sqrt(sag)),0);
                link(new Matrix4f().translate(x0+(x1-x0)*t,y,z0+(z1-z0)*t).rotateY((float)a).rotateX((float)Math.PI/2-slope).rotateY(i%2*1.5708f),.20f,.36f,.060f);
            }
        }
        move(STILL,0,0,0);
        pose=null;
    }
    private void rock(double a,double r,float top,float wide,int own) {
        around(a+.0,r,0);
        float size=r>62?4:2;
        int parts=3+(int)(3*chance(own,1,90));
        for (int i=0;i<parts;i++) {
            // A bundle of columns, the ones in the middle are the highest.
            double w=i*2.39996+own;
            float out_=wide*.62f*(float)Math.sqrt(i/(float)parts),h=SEA+(top-SEA)*(1-.62f*(float)Math.pow(i/(float)parts,.8)*(.6f+.8f*chance(own,i,91))),k=wide*(.34f+.22f*chance(own,i,92));
            float x=(float)Math.cos(w)*out_,z=(float)Math.sin(w)*out_;
            var sprite=chance(own,i,93)<.7f?SpaceScene.Sprite.BASALT_SIDE:SpaceScene.Sprite.BLACKSTONE;
            int rgb=tone(own,i,94);
            tiles(x-k,SEA-1,z-k,x+k,h,z+k,size,sprite,rgb,ROCK);
            // Every column ends in a smaller stone.
            tiles(x-k*.62f,h,z-k*.7f,x+k*.5f,h+k*.8f*chance(own,i,95),z+k*.55f,size,sprite,rgb,ROCK);
        }
    }
    private void crags() {
        glow=0;
        move(STILL,0,0,0);
        for (int n=0;n<HOLD.length;n++) rock(HOLD[n],HOLD_R+2.2,12.5f+3*chance(n,1,99),4.2f,300+n);
        for (int i=0;i<86;i++) {
            double a=i*2.39996+.5*chance(i,1,100),r=24+100*Math.pow(chance(i,2,100),.75);
            float top=(float)(r*(.02+.30*Math.pow(chance(i,3,100),2.2)))-1.5f;
            // The way to the sun stays free.
            double side=Math.abs(Math.IEEEremainder(a-Math.PI,Math.TAU));
            if (side<.34) top=(float)Math.min(top,r*(.015+.06*side/.34));
            // Not through a chain.
            boolean held_=false;
            for (double h:HOLD) held_|=Math.abs(Math.IEEEremainder(a-h,Math.TAU))<.20 && r<46;
            if (!held_) rock(a,r,top,(float)(1.6+r*.055*(.6+.8*chance(i,4,100))),i);
        }
        // Lava runs out of some of them.
        double[][] falls={{Math.PI-.62,52,7,3.0},{Math.PI+.66,44,6,2.6},{Math.PI+1.35,58,10,3.6},{1.45,48,8,3.0},{-.30,55,8,3.4},{.36,68,11,4.2}};
        for (int i=0;i<falls.length;i++) {
            var f=falls[i];
            rock(f[0],f[1]+4.5,(float)f[2]+1.5f,6.2f,500+i);
            around(f[0],f[1],0);
            float w=(float)f[3]*.5f,h=(float)f[2];
            float[][] c={{-w,h,0,0},{-w,SEA,0,1},{w,SEA,1,1},{w,h,1,0}};
            for (int layer=0;layer<2;layer++) for (var p:c) vertex(p[0]*(1-.3f*layer),p[1],-.0f-.4f*layer,0,0,-1,p[2],p[3]*(h-SEA)/7f+layer*.37f,0xffffff,1,FALL);
            pose=null;
            halos.add(new Halo((float)(Math.sin(f[0])*(f[1]-1)),SEA+1.5f,(float)(Math.cos(f[0])*(f[1]-1)),15,0xff6a1c,.40f));
        }
        pose=null;
    }
    /** Far away beside the eclipse stands a dark citadel. */
    private void citadel() {
        double a=Math.PI+.30;
        float[][] towers={{0,0,7,14},{-9,2,5,9},{8.5f,1,4.6f,11.5f},{15,4,5.5f,6.5f},{-16,5,5,5.5f},{3.8f,-3,3,17.5f},{-4.2f,-2,2.6f,16},{20,6,3,9.5f},{-21,7,3,7.5f}};
        for (int i=0;i<towers.length;i++) {
            var t=towers[i];
            around(a,112,0);
            pose.translate(t[0],0,t[1]);
            float w=t[2]*.5f;
            tiles(-w,SEA-1,-w,w,t[3],w,4,SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,tone(i,1,110),ROCK);
            box(-w*1.15f,t[3],-w*1.15f,w*1.15f,t[3]+.8f,w*1.15f,SpaceScene.Sprite.POLISHED_BLACKSTONE,tone(i,2,110),ROCK);
            float k=w*.86f,y=t[3]+.8f;
            for (int s=0;s<6;s++) {
                box(-k,y,-k,k,y+t[2]*.22f,k,SpaceScene.Sprite.SMOOTH_BASALT,tone(i,s,111),ROCK);
                y+=t[2]*.22f;
                k*=.72f;
            }
            glow=1;
            for (int s=0;s<7;s++) {
                if (chance(i,s,112)<.45f) continue;
                float x=(chance(i,s,113)-.5f)*w*1.4f,h=t[3]-1.2f-s*1.7f;
                if (h>0) box(x-.16f,h,-w-.05f,x+.16f,h+.62f,-w+.1f,SpaceScene.Sprite.WHITE_CONCRETE,0xffa040,ROCK);
            }
            glow=0;
        }
        pose=null;
    }
    private void sea() {
        glow=0;
        move(STILL,0,0,0);
        float[][] c={{-1,-1},{-1,1},{1,1},{1,-1}};
        for (var p:c) vertex(p[0]*1600,SEA,p[1]*1600,0,1,0,0,0,0xffffff,1,LAVA);
    }
    /** Last of all, so that nothing of it is painted where something stands. */
    void heaven() {
        glow=0;
        move(STILL,0,0,0);
        float[][] c={{-1,-1},{-1,1},{1,1},{1,-1}};
        for (var p:c) vertex(p[0],p[1],0,0,0,1,0,0,0xffffff,1,SKY);
    }
}
