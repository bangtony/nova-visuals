package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;

/**
 * The galaxy of the lobby: a dark mirror without an end, in which everything is seen once more. A huge spiral of blocks stands behind the
 * players, in front of it hangs an old broken gate with runes. Flowers of light float on the mirror, and jellyfish rise above it. The
 * materials are the ones of SpaceScene. The numbers are repeated in space.glsl and title_space.vsh below MIRAGE.
 */
final class LobbyMirage extends SpaceScene.Builder {
    private static final int FLOOR=9,JELLY=10;
    private static final int JELLIES=13,FLOATS=14,GATE=15,SHARD=16;
    private static final float GATE_Y=3.15f,GATE_Z=-10,GATE_R=3.05f;
    private static final int VIOLET=0xb06bff,ROSE=0xff86d8,ICE=0x8fd8ff;
    /** Flowers on the mirror: where, how large, and which color. */
    private static final float[][] FLOWERS={{-2.55f,-2.6f,1.0f,0},{3.05f,-3.1f,1.15f,1},{-4.4f,-4.6f,1.2f,2},{5.1f,-1.3f,.9f,0},{-5.3f,-.8f,1.0f,1},{1.2f,-5.6f,1.0f,2},{-1.6f,-7.6f,1.1f,1},{6.6f,-5.4f,1.3f,2},{-7.6f,-7.0f,1.3f,0},{4.0f,-9.0f,1.2f,0},{8.8f,-2.6f,1.1f,1},{-9.2f,-3.4f,1.2f,2},{10.6f,-8.6f,1.4f,0},{2.35f,2.6f,.75f,2},{-3.3f,3.2f,.8f,0},{12.8f,-4.6f,1.2f,2},{-12.6f,-9.6f,1.4f,1},{-5.8f,6.2f,.8f,2},{5.6f,6.6f,.8f,1}};

    LobbyMirage(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override float height(float x,float z) { return 0; }
    @Override void stand(float x,float z,float turned) { pose=new Matrix4f().translate(x,0,z).rotateY(turned); }

    @Override SpaceScene.Builder build() {
        for (var f:FLOWERS) shine(f[0],.22f*f[2],f[1],color((int)f[3]),.85f,.75f*f[2]);
        flowers();
        shards();
        pebbles();
        gate();
        near=at/(4*VERTEX);
        floor();
        sky();
        Layers.part(data,at/(4*VERTEX),VERTEX);
        solid=at/(4*VERTEX);
        for (int i=0;i<7;i++) jelly(i);
        for (var h:halos) halo(h);
        for (int i=0;i<PARTS;i++) if (rune(i)) light(GATE,Math.round(i*255f/PARTS),0,(GATE_R)*(float)Math.cos(angle(i)),GATE_Y+GATE_R*(float)Math.sin(angle(i)),GATE_Z+.35f,1.5f,i%6<3?VIOLET:ROSE,.42f);
        return this;
    }
    private static int color(int i) { return i==0?VIOLET:i==1?ROSE:ICE; }

    /** A halo that moves with the thing it belongs to. */
    private void light(int how,int own,int k,float x,float y,float z,float size,int rgb,float strength) {
        pose=null;
        glow=0;
        move(how,own,k,0);
        for (var p:PICTURE) vertex(x,y,z,0,1,0,(p[0]*2-1)*size*.5f,(1-2*p[1])*size*.5f,shaded(rgb,strength),chance(own,k,7),HALO);
        move(STILL,0,0,0);
    }
    /** One large plane. Everything on it is done by the shader. */
    private void floor() {
        pose=null;
        glow=0;
        move(STILL,0,0,0);
        float[][] c={{-1,-1},{-1,1},{1,1},{1,-1}};
        // Close to the players in small parts, because the light of the flowers is kept in the corners.
        for (float z=18;z>-24;z-=.5f) for (float x=-26;x<26;x+=.5f) {
            float mx=x+.25f,mz=z-.25f;
            if (Math.abs(mx)>(18-mz)*.75f+3) continue;
            for (var p:c) vertex(mx+p[0]*.25f,0,mz+p[1]*.25f,0,1,0,0,0,0xffffff,1,FLOOR);
        }
        float[][] far={{-2600,-2400,2600,-24},{-2600,-24,-26,18},{26,-24,2600,18}};
        for (var o:far) for (var p:c) vertex(p[0]<0?o[0]:o[2],0,p[1]<0?o[1]:o[3],0,1,0,0,0,0xffffff,1,FLOOR);
    }
    /** Petals of blocks in three rings around a heart of light. */
    private void flowers() {
        for (int n=0;n<FLOWERS.length;n++) {
            var o=FLOWERS[n];
            float s=o[2];
            int rgb=color((int)o[3]);
            stand(o[0],o[1],n*.9f);
            pose.scale(s);
            var middle=new Matrix4f(pose);
            // Two leaves lie on the mirror beside it.
            for (int k=0;k<2;k++) {
                pose=new Matrix4f(middle).rotateY(1.1f+k*2.5f).translate(.46f,0,0);
                move(FLOATS,n*9,0,0);
                glow=.06f;
                for (int i=-3;i<=3;i++) {
                    float w=.20f*(float)Math.sqrt(1-i*i/12.5f);
                    if (i==0) box(-.20f,.012f,-.032f,.02f,.030f,.032f,SpaceScene.Sprite.WHITE_WOOL,0x3c6a8c,PLAIN);
                    else box(-w,.012f,i*.058f-.030f,w,.030f,i*.058f+.030f,SpaceScene.Sprite.WHITE_WOOL,i%2==0?0x35608a:0x416f98,PLAIN);
                }
            }
            for (int ring=0;ring<3;ring++) {
                int petals=9-2*ring;
                for (int k=0;k<petals;k++) {
                    pose=new Matrix4f(middle).rotateY((float)(k*Math.TAU/petals+ring*.4)).translate(.07f,.03f+.035f*ring,0).rotateZ(.30f+.44f*ring);
                    move(FLOATS,n*9,0,0);
                    int steps=5;
                    float length=.33f-.055f*ring;
                    for (int i=0;i<steps;i++) {
                        float u=i/(float)steps,w=(.030f+.052f*(float)Math.sin(Math.PI*(.22+.70*u)))*(1-.12f*ring);
                        glow=.22f+.10f*ring+.42f*u*u;
                        box(length*u,.030f*u*u,-w,length*(u+1f/steps)+.004f,.030f*u*u+.024f,w,SpaceScene.Sprite.WHITE_CONCRETE,blend(shaded(rgb,.80),0xfff2ff,.12+.62*u),PLAIN);
                    }
                }
            }
            pose=middle;
            move(FLOATS,n*9,0,0);
            glow=1;
            cube(0,.115f,0,.090f,.080f,.090f,SpaceScene.Sprite.WHITE_CONCRETE,0xfff0c4,PLAIN);
            cube(0,.150f,0,.052f,.060f,.052f,SpaceScene.Sprite.WHITE_CONCRETE,0xffffff,PLAIN);
            glow=0;
            halos.add(new Halo(o[0],.17f*s,o[1]+.05f,1.55f*s,rgb,.52f));
        }
        pose=null;
        move(STILL,0,0,0);
    }
    /** Crystals that hang in the air and turn. */
    private void shards() {
        float[][] all={{-4.9f,2.1f,-5.4f,1.15f,0},{5.6f,2.5f,-6.2f,1.3f,1},{-6.9f,3.6f,-8.6f,1.5f,2},{7.9f,4.3f,-9.6f,1.7f,0},{-3.4f,1.15f,-6.6f,.62f,1},{3.4f,1.05f,-6.2f,.55f,2},{-9.8f,2.4f,-6.4f,1.2f,1},{10.4f,2.0f,-5.0f,1.1f,2},{-11.2f,5.6f,-12.6f,2.0f,0},{12.6f,5.8f,-13.6f,2.1f,1},{-5.9f,5.4f,-12.4f,1.1f,2},{14.2f,3.2f,-9.4f,1.5f,0}};
        for (int n=0;n<all.length;n++) {
            var o=all[n];
            // The shader turns it around the same place, which is kept in steps.
            int a=Math.round(o[0]/.125f)+128,b=Math.round(-o[2]/.125f),h=Math.round(o[1]/.03125f);
            float x=(a-128)*.125f,z=-b*.125f,y=h*.03125f,s=o[3]*.34f;
            int low=o[4]==0?0x7a3cff:o[4]==1?0xd84cc0:0x3c8cff,high=o[4]==0?0xd8b4ff:o[4]==1?0xffc4ee:0xc0ecff;
            pose=new Matrix4f().translate(x,y,z).rotateZ(.22f*(chance(n,3,5)-.5f));
            move(SHARD,a,b,h);
            for (int i=-6;i<6;i++) {
                // A long body with a point at both ends.
                float u=(i+.5f)/6,w=s*.40f*(Math.abs(u)<.45f?1-.25f*Math.abs(u):Math.max(.10f,1.62f*(1-Math.abs(u))));
                glow=.26f+.30f*(.5f+.5f*u);
                float y0=i*s*.29f,y1=(i+1)*s*.29f;
                box(-w,y0,-w*.62f,w,y1,w*.62f,SpaceScene.Sprite.AMETHYST_BLOCK,blend(low,high,.5+.5*u),PLAIN);
                box(-w*.62f,y0+.002f,-w,w*.62f,y1-.002f,w,SpaceScene.Sprite.AMETHYST_BLOCK,blend(low,high,.45+.5*u),PLAIN);
            }
            for (int i=0;i<5;i++) {
                // Splinters go with it.
                double w=i*1.257+n,r=s*(1.0+.5*chance(n,i,9));
                float c=s*(.10f+.12f*chance(n,i,11));
                glow=.55f;
                cube((float)(r*Math.cos(w)),s*1.9f*(chance(n,i,13)-.5f),(float)(r*Math.sin(w)),c,c*1.6f,c,SpaceScene.Sprite.AMETHYST_BLOCK,high,PLAIN);
            }
            glow=0;
            halos.add(new Halo(x,y,z+.3f,3.2f*s*1.9f,low,.26f));
        }
        pose=null;
        move(STILL,0,0,0);
    }
    /** Low black stones that come out of the mirror, some with a vein of light. */
    private void pebbles() {
        for (int i=0;i<30;i++) {
            double a=i*2.39996;
            float r=5.4f+1.75f*(float)Math.sqrt(i)*1.15f,x=r*(float)Math.cos(a)*1.15f,z=r*(float)Math.sin(a)*.95f-2.4f,s=.16f+.42f*(float)Math.pow(chance(i,3,1),2);
            if (z>1.5f && Math.abs(x)<4.5f) continue;
            stand(x,z,chance(i,5,1)*3);
            move(STILL,0,0,0);
            int rgb=shaded(0x9a8cc0,.75+.35*chance(i,7,1));
            cube(0,s*.18f,0,s*1.5f,s*.72f,s*1.15f,SpaceScene.Sprite.OBSIDIAN,rgb,PLAIN);
            cube(s*.30f,s*.34f,-s*.10f,s*.85f,s*.86f,s*.80f,SpaceScene.Sprite.OBSIDIAN,shaded(rgb,1.08),PLAIN);
            cube(-s*.35f,s*.28f,s*.22f,s*.60f,s*.52f,s*.62f,SpaceScene.Sprite.OBSIDIAN,shaded(rgb,.92),PLAIN);
            if (i%3==0) {
                glow=.75f;
                cube(s*.30f,s*.80f,-s*.10f,s*.42f,s*.13f,s*.36f,SpaceScene.Sprite.AMETHYST_BLOCK,VIOLET,PLAIN);
                glow=0;
            }
        }
        pose=null;
    }
    private static final int PARTS=48;
    private static double angle(int i) { return i*Math.TAU/PARTS+1.35; }
    /** Below and at one side parts of the gate are gone. */
    private static boolean gone(int i) { return i>=2 && i<=4 || i==17 || i>=29 && i<=30; }
    private static boolean rune(int i) { return i%3==0 && !gone(i); }
    private void gate() {
        for (int i=0;i<PARTS;i++) {
            if (gone(i)) continue;
            double a=angle(i);
            boolean edge=gone((i+1)%PARTS) || gone((i+PARTS-1)%PARTS);
            float drift=edge?.10f:0;
            pose=new Matrix4f().translate((GATE_R+drift)*(float)Math.cos(a),GATE_Y+(GATE_R+drift)*(float)Math.sin(a),GATE_Z).rotateZ((float)a+(edge?.12f:0));
            // The own number is the same for a whole part.
            move(GATE,Math.round(i*255f/PARTS),0,0);
            float k=.90f+.16f*chance(i,3,9),half=(float)(GATE_R*Math.PI/PARTS)*1.0f;
            int rgb=shaded(0xb0a0d8,.80+.30*chance(i,5,9));
            box(-.30f*k,-half,-.24f,.26f*k,half,.24f,SpaceScene.Sprite.OBSIDIAN,rgb,PLAIN);
            box(.22f*k,-half*.92f,-.30f,.36f*k,half*.92f,.30f,SpaceScene.Sprite.OBSIDIAN,shaded(rgb,1.12),PLAIN);
            box(-.37f*k,-half*.92f,-.28f,-.27f*k,half*.92f,.28f,SpaceScene.Sprite.OBSIDIAN,shaded(rgb,1.05),PLAIN);
            glow=.42f;
            box(-.055f,-half*1.01f,.235f,-.020f,half*1.01f,.252f,SpaceScene.Sprite.WHITE_CONCRETE,0x8a4cff,PLAIN);
            if (rune(i)) {
                // Each has its own sign: some of nine places shine.
                int sign=0x1ba^(int)(chance(i,11,9)*511);
                glow=.95f;
                for (int n=0;n<9;n++) if ((sign>>n&1)==1 || n==4) cube(.115f+(n%3-1)*.062f,(n/3-1)*.062f,.247f,.052f,.052f,.030f,SpaceScene.Sprite.WHITE_CONCRETE,i%6<3?0xd9b0ff:0xffb4ec,PLAIN);
            }
            glow=0;
        }
        for (int i=0;i<34;i++) {
            // What has broken off still hangs around the gaps.
            int[] gaps={3,17,29};
            double a=angle(gaps[i%3])+.34*(chance(i,3,21)-.5);
            float r=GATE_R+1.5f*(chance(i,5,21)-.38f),s=.05f+.17f*(float)Math.pow(chance(i,7,21),2);
            pose=new Matrix4f().translate(r*(float)Math.cos(a),GATE_Y+r*(float)Math.sin(a),GATE_Z+.8f*(chance(i,9,21)-.5f)).rotateXYZ(chance(i,1,2)*3,chance(i,2,2)*3,0);
            move(GATE,(int)(255*chance(i,13,21)),0,0);
            cube(0,0,0,s*1.3f,s,s*.9f,SpaceScene.Sprite.OBSIDIAN,shaded(0xb0a0d8,.8+.3*chance(i,15,21)),PLAIN);
        }
        pose=null;
        move(STILL,0,0,0);
    }
    /** A bell of light with threads. Around its own middle, the shader brings it to its place. */
    private void jelly(int n) {
        pose=null;
        glow=1;
        int rgb=color(n%3),pale=blend(rgb,0xffffff,.45);
        int sides=16,rows=7;
        // Two bells in each other.
        for (int in=0;in<2;in++) for (int k=0;k<rows;k++) for (int i=0;i<sides;i++) {
            float[][] c={{k,i},{k+1,i},{k+1,i+1},{k,i+1}};
            for (var p:c) {
                double u=p[0]/rows*1.75,w=p[1]*Math.TAU/sides;
                float r=(in==0?.50f:.30f)*(float)Math.sin(Math.min(u,1.62)),y=(in==0?.44f:.30f)*(float)Math.cos(u);
                move(JELLIES,n,Math.round(255*p[0]/rows),0);
                glow=in==0?.42f:.62f;
                vertex(r*(float)Math.cos(w),y,r*(float)Math.sin(w),0,1,0,0,0,in==0?rgb:pale,1,JELLY);
            }
        }
        for (int s=0;s<10;s++) {
            // Long thin threads outside, four broad ones in the middle.
            boolean wide=s>5;
            double w=wide?s*1.5708+.4:s*Math.TAU/6;
            float r=wide?.12f:.42f,half=wide?.045f:.011f,length=wide?1.0f:1.75f;
            int parts=14;
            for (int i=0;i<parts;i++) for (int k=0;k<4;k++) {
                float u=(i+(k==1 || k==2?1:0))/(float)parts,side=k<2?-1:1;
                move(JELLIES,n,Math.round(255*u),1+s);
                glow=(wide?.50f:.75f)*(1-u*.92f);
                float o=half*(wide?1+.5f*(float)Math.sin(u*17+s):1)*side;
                vertex(r*(float)Math.cos(w)*(1-.4f*u)+o,-.04f-length*u,r*(float)Math.sin(w)*(1-.4f*u)+o*.4f,0,1,0,0,0,wide?pale:rgb,1,JELLY);
            }
        }
        glow=0;
        light(JELLIES,n,0,0,.12f,.1f,2.1f,rgb,.42f);
    }
}
