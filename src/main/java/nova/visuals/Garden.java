package nova.visuals;

import java.util.HashSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** What the gardens of the block scenes share: lanterns out of stone and paper, trunks and branches. */
abstract class Garden extends KillArena {
    static final int SWAY=6,WARM=0xff9a40,PAPER=0xffa850;
    /** What the next trunk is made of. */
    SpaceScene.Sprite wood=SpaceScene.Sprite.CHERRY_LOG;
    int bark=0xd0b8c0;
    /** The leaves of the next tree, and the two colors they lie between. */
    SpaceScene.Sprite leaves=SpaceScene.Sprite.CHERRY_LEAVES;
    int leavesA=0xffd2e4,leavesB=0xff9cc4;

    Garden(TextureAtlasSprite[] sprites) { super(sprites); }

    void between(Vector3f a,Vector3f b) {
        pose=new Matrix4f().translate((a.x+b.x)*.5f,(a.y+b.y)*.5f,(a.z+b.z)*.5f).rotate(new Quaternionf().rotationTo(new Vector3f(0,1,0),new Vector3f(b).sub(a).normalize()));
    }
    void limb(Vector3f a,Vector3f b,float from,float to,float bend,int own) {
        int parts=Math.max(4,Math.round(a.distance(b)/.24f));
        double way=chance(own,1,160)*Math.TAU;
        var last=new Vector3f(a);
        for (int i=1;i<=parts;i++) {
            float t=i/(float)parts,w=from+(to-from)*t,k=bend*(float)Math.sin(t*Math.PI);
            var next=new Vector3f(a).lerp(b,t).add((float)Math.cos(way)*k,0,(float)Math.sin(way)*k);
            between(last,next);
            float l=last.distance(next)*.5f+w*.35f;
            pose.rotateY(own+i*.1f);
            box(-w,-l,-w,w,l,w,wood,shaded(bark,.85+.15*chance(own,i,161)),PLAIN);
            last=next;
        }
        pose=null;
    }
    /** A tree with round heaps of leaves. Returns where its trunk parts. */
    Vector3f tree(float x,float ground,float z,float size,int own) {
        move(STILL,0,0,0);
        glow=0;
        var fork=new Vector3f(x+.35f*size*(x<0?1:-1),ground+2.0f*size,z+.15f);
        limb(new Vector3f(x,ground-.1f,z),fork,.27f*size,.19f*size,.20f,own);
        for (int i=0;i<5;i++) {
            double a=i*Math.TAU/5+own;
            limb(new Vector3f(x,ground+.10f,z),new Vector3f(x+.55f*size*(float)Math.cos(a),ground-.08f,z+.55f*size*(float)Math.sin(a)),.13f*size,.06f*size,.03f,own*7+i);
        }
        int arms=6;
        var heaps=new float[arms+1][];
        heaps[arms]=new float[]{fork.x,ground+4.75f*size,fork.z,1.35f*size};
        limb(fork,new Vector3f(fork.x,ground+4.5f*size,fork.z),.15f*size,.06f*size,.2f,own*11);
        for (int i=0;i<arms;i++) {
            double a=i*Math.TAU/arms+own*.7;
            float r=(1.35f+.55f*chance(own,i,162))*size,y=ground+(3.35f+.85f*chance(own,i,163))*size;
            var end=new Vector3f(fork.x+r*(float)Math.cos(a),y,fork.z+r*(float)Math.sin(a));
            limb(fork,end,.13f*size,.05f*size,.16f,own*13+i);
            heaps[i]=new float[]{end.x,end.y+.15f,end.z,(1.0f+.35f*chance(own,i,164))*size};
        }
        // Leaves: cubes in round heaps, only the outer ones.
        final float c=.30f;
        int n=13;
        var cells=new HashSet<Integer>();
        for (int j=-n;j<=n;j++) for (int k=-n;k<=n;k++) for (int i=-n;i<=n;i++) {
            float px=fork.x+i*c,py=ground+4*size+j*c,pz=fork.z+k*c;
            for (var h:heaps) {
                double q=Math.sqrt(Math.pow(px-h[0],2)+Math.pow((py-h[1])*1.45,2)+Math.pow(pz-h[2],2))/h[3];
                if (q+.42*(chance(i+own*50,j,k)-.5)<.90) {
                    cells.add(key(i,j,k));
                    break;
                }
            }
        }
        pose=null;
        for (int j=-n;j<=n;j++) for (int k=-n;k<=n;k++) for (int i=-n;i<=n;i++) {
            if (!cells.contains(key(i,j,k))) continue;
            float px=fork.x+i*c,py=ground+4*size+j*c,pz=fork.z+k*c,o=.05f;
            int rgb=shaded(blend(leavesA,leavesB,chance(i,j,k+own)),.80+.20*chance(k,i,j));
            move(SWAY,(int)(chance(i/3,j/3,k/3+own)*90),70,(int)(255*.35f*(float)smooth(1.2,-1.2,j*c)));
            float open=(float)(.55+.45*smooth(-1.4,1.0,j*c));
            for (int f=0;f<6;f++) {
                var way=FACES[f];
                if (cells.contains(key(i+way[0],j+way[1],k+way[2]))) continue;
                face(f,px-c*.5f-o,py-c*.5f-o,pz-c*.5f-o,px+c*.5f+o,py+c*.5f+o,pz+c*.5f+o,leaves,rgb,PLAIN,open,1);
            }
        }
        move(STILL,0,0,0);
        return fork;
    }
    private static int key(int i,int j,int k) { return (i+64)<<16|(j+64)<<8|k+64; }
    /** A lantern out of stone. */
    void lantern(float x,float y0,float z,int own) {
        move(STILL,0,0,0);
        glow=0;
        pose=new Matrix4f().translate(x,y0,z);
        box(-.34f,0,-.34f,.34f,.12f,.34f,SpaceScene.Sprite.STONE,tone(own,1,150),PLAIN);
        box(-.16f,.12f,-.16f,.16f,.56f,.16f,SpaceScene.Sprite.STONE,tone(own,2,150),PLAIN);
        box(-.31f,.56f,-.31f,.31f,.66f,.31f,SpaceScene.Sprite.STONE,tone(own,3,150),PLAIN);
        for (int i=0;i<4;i++) {
            float a=(i&1)==0?-.25f:.18f,b=(i&2)==0?-.25f:.18f;
            box(a,.66f,b,a+.07f,1.04f,b+.07f,SpaceScene.Sprite.STONE,tone(own,4,150),PLAIN);
        }
        glow=1;
        box(-.17f,.67f,-.17f,.17f,1.02f,.17f,SpaceScene.Sprite.WHITE_CONCRETE,PAPER,PLAIN);
        glow=0;
        float w=.46f,y=1.04f;
        for (int i=0;i<4;i++) {
            box(-w,y,-w,w,y+.075f,w,SpaceScene.Sprite.STONE,tone(own,5+i,150),PLAIN);
            y+=.075f;
            w*=.70f;
        }
        box(-.075f,y,-.075f,.075f,y+.13f,.075f,SpaceScene.Sprite.STONE,tone(own,9,150),PLAIN);
        halos.add(new Halo(x,y0+.86f,z,2.5f,WARM,.46f));
        pose=null;
    }
    /** A lantern out of paper around its middle. The pose is there already, and so is its movement. */
    void paper(float x,float y,float z) {
        glow=0;
        box(-.012f,.26f,-.012f,.012f,.40f,.012f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
        box(-.10f,.22f,-.10f,.10f,.27f,.10f,SpaceScene.Sprite.NETHERITE_BLOCK,0xa09090,PLAIN);
        box(-.10f,-.27f,-.10f,.10f,-.22f,.10f,SpaceScene.Sprite.NETHERITE_BLOCK,0xa09090,PLAIN);
        // Rings of paper, the widest in the middle.
        for (int k=0;k<6;k++) {
            float low=-.22f+k*.0733f,u=(k-2.5f)/3,w=.19f*(float)Math.sqrt(1-.55f*u*u);
            glow=k%2==0?.95f:.80f;
            for (int q=0;q<2;q++) {
                var keep=new Matrix4f(pose);
                pose.rotateY((float)(q*Math.PI/4));
                box(-w,low,-w,w,low+.070f,w,SpaceScene.Sprite.WHITE_CONCRETE,k%2==0?PAPER:0xff8c38,PLAIN);
                pose=keep;
            }
        }
        glow=0;
        halos.add(new Halo(x,y,z,1.7f,WARM,.44f));
    }
}
