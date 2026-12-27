package nova.visuals;

import java.util.HashSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A courtyard in the mountains at night for the kill effects: a floor of wood with a circle painted by one stroke, raked sand around it, a red
 * gate with the moon in it, cherry trees and paper lanterns, and the hall behind the camera. See DOJO in arena.glsl.
 */
final class KillDojo extends KillArena {
    static final int SAND=16,BRUSH=17;
    private static final int SWAY=6;
    private static final float DECK=7.2f,SAND_Y=-.35f,YARD=14f,LANTERN=6.2f,GATE_Z=-10.4f,GATE=3.2f;
    private static final int WARM=0xff9a40,PAPER=0xffa850,RED=0xff4a30;
    /** The stones in the sand, repeated in arena.fsh: where, and how wide. */
    private static final float[][] STONES={{-9.6f,-3.2f,1.5f},{9.9f,-1.0f,1.2f},{-9.2f,6.4f,1.1f},{8.8f,8.6f,1.4f}};
    /** Two lines of lanterns, from the gate to the trees. */
    private static final float[][][] LINES={{{-3.3f,4.55f,GATE_Z+.1f},{-10.2f,4.0f,-5.4f}},{{3.3f,4.55f,GATE_Z+.1f},{10.4f,4.0f,-5.8f}}};
    private static final int HANGING=5;

    KillDojo(TextureAtlasSprite[] sprites) { super(sprites); }

    private static Vector3f hanging(int line,float t) {
        var l=LINES[line];
        return new Vector3f(l[0][0]+(l[1][0]-l[0][0])*t,l[0][1]+(l[1][1]-l[0][1])*t-.75f*4*t*(1-t),l[0][2]+(l[1][2]-l[0][2])*t);
    }
    @Override void lights() {
        for (int i=0;i<4;i++) shine((i&1)==0?-LANTERN:LANTERN,.86f,(i&2)==0?-LANTERN:LANTERN,WARM,.75f,1.3f);
        for (int line=0;line<2;line++) for (int i=0;i<HANGING;i++) {
            var p=hanging(line,(i+.7f)/(HANGING+.4f));
            shine(p.x,p.y-.36f,p.z,WARM,.62f,1.35f);
        }
        for (int i=-1;i<=1;i++) shine(i*4.2f,1.6f,11.3f,WARM,.85f,2.0f);
    }
    @Override void casters() {
        glow=0;
        move(STILL,0,0,0);
        gate();
        for (int i=0;i<4;i++) lantern((i&1)==0?-LANTERN:LANTERN,(i&2)==0?-LANTERN:LANTERN,i);
        tree(-10.6f,-6.6f,1.12f,1);
        tree(10.9f,-7.2f,1.05f,2);
        tree(11.8f,4.2f,.92f,3);
        tree(-12.0f,2.0f,.88f,4);
        stones();
        rack();
        lines();
    }
    @Override void rest() {
        deck();
        yard();
        fence();
        hall();
        woods();
        glow=0;
        move(STILL,0,0,0);
        pose=null;
        flat(DECK,.014f,BRUSH,0xffffff);
        heaven();
    }
    @Override void glows() {}
    private void flat(float half,float y,int kind,int rgb) {
        float[][] c={{-1,-1},{-1,1},{1,1},{1,-1}};
        for (var p:c) vertex(p[0]*half,y,p[1]*half,0,1,0,.5f,.5f,rgb,1,kind);
    }

    // ---- The ground ----
    private void deck() {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        int rows=44;
        float w=2*DECK/rows;
        // Below the gaps between the boards it is dark.
        box(-DECK+.05f,SAND_Y-.1f,-DECK+.05f,DECK-.05f,-.05f,DECK-.05f,SpaceScene.Sprite.DARK_OAK_PLANKS,0x3a3030,PLAIN);
        for (int i=0;i<rows;i++) {
            float x=-DECK+i*w,z=-DECK-1.9f*chance(i,1,120);
            for (int k=0;z<DECK;k++) {
                float long_=2.0f+1.4f*chance(i,k,121),a=Math.max(z,-DECK),b=Math.min(z+long_,DECK);
                if (b-a>.05f) {
                    int rgb=shaded(blend(0xe0c4a8,0xb89a86,chance(i,k,122)),.66+.26*chance(k,i,123));
                    // Boards of a full block, so that the grain keeps its size.
                    for (float q=a;q<b;q+=1) box(x+.006f,-.06f,q+(q==a?.006f:0),x+w-.006f,.007f*chance(i,k,124),Math.min(q+1,b)-(q+1>=b?.006f:0),SpaceScene.Sprite.STRIPPED_SPRUCE_LOG,rgb,PLAIN);
                }
                z+=long_;
            }
        }
        for (int s=0;s<4;s++) {
            pose=new Matrix4f().rotateY((float)(s*Math.PI/2));
            for (int i=0;i<8;i++) {
                float x=-DECK-.22f+i*(2*DECK+.44f)/8;
                box(x,-.20f,DECK,x+(2*DECK+.44f)/8-.012f,.055f,DECK+.22f,SpaceScene.Sprite.DARK_OAK_PLANKS,shaded(0xc0a498,.8+.2*chance(i,s,125)),PLAIN);
                box(x+.7f,SAND_Y-.05f,DECK-.05f,x+.95f,-.20f,DECK+.16f,SpaceScene.Sprite.DARK_OAK_PLANKS,0x907870,PLAIN);
            }
            // A step down on every side.
            box(-1.1f,SAND_Y,DECK+.24f,1.1f,-.17f,DECK+.80f,SpaceScene.Sprite.STONE,0xc8c4c8,PLAIN);
        }
        pose=null;
    }
    private void yard() {
        glow=0;
        move(STILL,0,0,0);
        pose=null;
        flat(YARD,SAND_Y,SAND,0xb4afa8);
        // Flat stones lead to the gate and through it.
        for (int i=0;i<7;i++) {
            float z=-DECK-1.25f-i*.95f,x=.34f*(i%2==0?1:-1)+.2f*(chance(i,1,130)-.5f);
            pose=new Matrix4f().translate(x,SAND_Y,z).rotateY(chance(i,2,130)*3);
            float r=.36f+.08f*chance(i,3,130);
            box(-r,0,-r*.7f,r,.075f,r*.7f,SpaceScene.Sprite.STONE,tone(i,3,131),PLAIN);
            box(-r*.7f,0,-r,r*.7f,.074f,r,SpaceScene.Sprite.STONE,tone(i,3,131),PLAIN);
        }
        pose=null;
        // Grass behind the fence.
        flat(420,SAND_Y-.12f,ROCK,0x2c3a34);
    }
    private void stones() {
        glow=0;
        move(STILL,0,0,0);
        for (int n=0;n<STONES.length;n++) {
            var s=STONES[n];
            for (int i=0;i<3;i++) {
                float k=s[2]*(i==0?.62f:.34f),a=n*1.7f+i*2.1f,r=i==0?0:s[2]*.52f,h=s[2]*(i==0?.95f:.42f+.2f*chance(n,i,140));
                for (int layer=0;layer<4;layer++) {
                    float w=k*(1.02f-.17f*layer);
                    pose=new Matrix4f().translate(s[0]+r*(float)Math.cos(a)+.05f*layer*(chance(n,i,141)-.5f),SAND_Y+h*layer/4,s[1]+r*(float)Math.sin(a)).rotateY(a+.23f*layer);
                    box(-w,-.03f,-w*.82f,w,h/4+.02f,w*.82f,layer==3 || layer==2 && i>0?SpaceScene.Sprite.MOSS_BLOCK:SpaceScene.Sprite.STONE,
                            layer==3?0x9fb59a:tone(n,i,142+layer),PLAIN);
                }
            }
        }
        pose=null;
    }

    // ---- The gate ----
    private void gate() {
        for (int s=-1;s<=1;s+=2) {
            pose=new Matrix4f().translate(s*GATE,SAND_Y,GATE_Z).rotateZ(s*.035f);
            box(-.52f,0,-.52f,.52f,.42f,.52f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xe8e4f0,PLAIN);
            // Round posts out of two turned parts.
            for (int i=0;i<2;i++) {
                pose.rotateY((float)(i*Math.PI/4));
                tiles(-.30f,.42f,-.30f,.30f,5.35f,.30f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            }
        }
        pose=new Matrix4f().translate(0,SAND_Y,GATE_Z);
        for (int i=0;i<8;i++) box(-3.9f+i*.975f,4.30f,-.15f,-3.9f+(i+1)*.975f,4.72f,.15f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
        for (int s=-1;s<=1;s+=2) box(s*GATE-.40f,4.36f,-.36f,s*GATE+.40f,4.52f,.36f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xd8d0d8,PLAIN);
        box(-.42f,4.72f,-.13f,.42f,5.36f,.13f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xf0e8f0,PLAIN);
        box(-.34f,4.78f,-.16f,.34f,5.30f,.16f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
        // The two beams on top bend up at their ends.
        int parts=22;
        var base=pose;
        for (int i=0;i<parts;i++) {
            float a=-1+2f*i/parts,b=-1+2f*(i+1)/parts,m=(a+b)*.5f,wide=4.75f,up=.52f*Math.abs(m*m*m),slope=(float)Math.atan(.52f*3*m*m*Math.signum(m)/wide);
            pose=new Matrix4f(base).translate(m*wide,5.36f+up,0).rotateZ(slope);
            float l=wide/parts+.012f;
            box(-l,0,-.26f,l,.34f,.26f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(-l,.34f,-.38f,l,.62f,.38f,SpaceScene.Sprite.DEEPSLATE_TILES,0x9aa0b8,PLAIN);
            box(-l,.62f,-.26f,l,.72f,.26f,SpaceScene.Sprite.DEEPSLATE_TILES,0x868ca6,PLAIN);
        }
        // A rope out of straw with folded paper.
        for (int i=0;i<18;i++) {
            float t=(i+.5f)/18,x=-GATE+.25f+t*(2*GATE-.5f),y=4.28f-.42f*4*t*(1-t),thick=.055f+.055f*4*t*(1-t);
            pose=new Matrix4f(base).translate(x,y,.02f).rotateZ((float)Math.atan(-.42f*4*(1-2*t)/(2*GATE))).rotateX(i*.6f);
            box(-.18f,-thick,-thick,.18f,thick,thick,SpaceScene.Sprite.STRIPPED_BIRCH_LOG,0xe8cf90,PLAIN);
            if (i%4!=1) continue;
            for (int k=0;k<4;k++) {
                move(SWAY,i*17,Math.round(255*(.05f+.06f*k)),60);
                pose=new Matrix4f(base).translate(x+(k%2==0?.05f:-.05f),y-.16f-.17f*k,.05f);
                box(-.09f,-.09f,-.006f,.09f,.09f,.006f,SpaceScene.Sprite.WHITE_CONCRETE,0xe8e8f0,PLAIN);
            }
            move(STILL,0,0,0);
        }
        pose=null;
    }

    // ---- Lights ----
    private void lantern(float x,float z,int own) {
        move(STILL,0,0,0);
        glow=0;
        pose=new Matrix4f().translate(x,0,z);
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
        halos.add(new Halo(x,.86f,z,2.5f,WARM,.46f));
        pose=null;
    }
    private void lines() {
        for (int line=0;line<2;line++) {
            glow=0;
            int parts=26;
            for (int i=0;i<parts;i++) {
                Vector3f a=hanging(line,i/(float)parts),b=hanging(line,(i+1)/(float)parts);
                move(SWAY,line*90,Math.round(255*.25f*(float)Math.sin(Math.PI*(i+.5)/parts)),0);
                between(a,b);
                float l=a.distance(b)*.5f;
                box(-.012f,-l,-.012f,.012f,l,.012f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
            }
            for (int i=0;i<HANGING;i++) {
                float t=(i+.7f)/(HANGING+.4f);
                var p=hanging(line,t);
                move(SWAY,line*90,Math.round(255*.25f*(float)Math.sin(Math.PI*t)),0);
                pose=new Matrix4f().translate(p.x,p.y-.40f,p.z).rotateY(line*1.2f+i);
                glow=0;
                box(-.012f,.26f,-.012f,.012f,.40f,.012f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
                box(-.10f,.22f,-.10f,.10f,.27f,.10f,SpaceScene.Sprite.NETHERITE_BLOCK,0xa09090,PLAIN);
                box(-.10f,-.27f,-.10f,.10f,-.22f,.10f,SpaceScene.Sprite.NETHERITE_BLOCK,0xa09090,PLAIN);
                // Rings of paper, the widest in the middle.
                for (int k=0;k<6;k++) {
                    float y=-.22f+k*.0733f,u=(k-2.5f)/3,w=.19f*(float)Math.sqrt(1-.55f*u*u);
                    glow=k%2==0?.95f:.80f;
                    for (int q=0;q<2;q++) {
                        var keep=new Matrix4f(pose);
                        pose.rotateY((float)(q*Math.PI/4));
                        box(-w,y,-w,w,y+.070f,w,SpaceScene.Sprite.WHITE_CONCRETE,k%2==0?PAPER:0xff8c38,PLAIN);
                        pose=keep;
                    }
                }
                glow=0;
                halos.add(new Halo(p.x,p.y-.40f,p.z,1.7f,WARM,.44f));
            }
        }
        move(STILL,0,0,0);
        pose=null;
    }
    private void between(Vector3f a,Vector3f b) {
        pose=new Matrix4f().translate((a.x+b.x)*.5f,(a.y+b.y)*.5f,(a.z+b.z)*.5f).rotate(new Quaternionf().rotationTo(new Vector3f(0,1,0),new Vector3f(b).sub(a).normalize()));
    }

    // ---- The trees ----
    private void limb(Vector3f a,Vector3f b,float from,float to,float bend,int own) {
        int parts=Math.max(4,Math.round(a.distance(b)/.24f));
        double way=chance(own,1,160)*Math.TAU;
        var last=new Vector3f(a);
        for (int i=1;i<=parts;i++) {
            float t=i/(float)parts,w=from+(to-from)*t,k=bend*(float)Math.sin(t*Math.PI);
            var next=new Vector3f(a).lerp(b,t).add((float)Math.cos(way)*k,0,(float)Math.sin(way)*k);
            between(last,next);
            float l=last.distance(next)*.5f+w*.35f;
            pose.rotateY(own+i*.1f);
            box(-w,-l,-w,w,l,w,SpaceScene.Sprite.CHERRY_LOG,shaded(0xd0b8c0,.85+.15*chance(own,i,161)),PLAIN);
            last=next;
        }
        pose=null;
    }
    private void tree(float x,float z,float size,int own) {
        move(STILL,0,0,0);
        glow=0;
        var fork=new Vector3f(x+.35f*size*(x<0?1:-1),SAND_Y+2.0f*size,z+.15f);
        limb(new Vector3f(x,SAND_Y-.1f,z),fork,.27f*size,.19f*size,.20f,own);
        for (int i=0;i<5;i++) {
            double a=i*Math.TAU/5+own;
            limb(new Vector3f(x,SAND_Y+.10f,z),new Vector3f(x+.55f*size*(float)Math.cos(a),SAND_Y-.08f,z+.55f*size*(float)Math.sin(a)),.13f*size,.06f*size,.03f,own*7+i);
        }
        int arms=6;
        var heaps=new float[arms+1][];
        heaps[arms]=new float[]{fork.x,SAND_Y+4.75f*size,fork.z,1.35f*size};
        limb(fork,new Vector3f(fork.x,SAND_Y+4.5f*size,fork.z),.15f*size,.06f*size,.2f,own*11);
        for (int i=0;i<arms;i++) {
            double a=i*Math.TAU/arms+own*.7;
            float r=(1.35f+.55f*chance(own,i,162))*size,y=SAND_Y+(3.35f+.85f*chance(own,i,163))*size;
            var end=new Vector3f(fork.x+r*(float)Math.cos(a),y,fork.z+r*(float)Math.sin(a));
            limb(fork,end,.13f*size,.05f*size,.16f,own*13+i);
            heaps[i]=new float[]{end.x,end.y+.15f,end.z,(1.0f+.35f*chance(own,i,164))*size};
        }
        // Blossoms: cubes in round heaps, only the outer ones.
        final float c=.30f;
        int n=13;
        var cells=new HashSet<Integer>();
        for (int j=-n;j<=n;j++) for (int k=-n;k<=n;k++) for (int i=-n;i<=n;i++) {
            float px=fork.x+i*c,py=SAND_Y+4*size+j*c,pz=fork.z+k*c;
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
            float px=fork.x+i*c,py=SAND_Y+4*size+j*c,pz=fork.z+k*c,o=.05f;
            int rgb=shaded(blend(0xffd2e4,0xff9cc4,chance(i,j,k+own)),.80+.20*chance(k,i,j));
            move(SWAY,(int)(chance(i/3,j/3,k/3+own)*90),70,(int)(255*.35f*(float)smooth(1.2,-1.2,j*c)));
            float open=(float)(.55+.45*smooth(-1.4,1.0,j*c));
            for (int f=0;f<6;f++) {
                var way=FACES[f];
                if (cells.contains(key(i+way[0],j+way[1],k+way[2]))) continue;
                face(f,px-c*.5f-o,py-c*.5f-o,pz-c*.5f-o,px+c*.5f+o,py+c*.5f+o,pz+c*.5f+o,SpaceScene.Sprite.CHERRY_LEAVES,rgb,PLAIN,open,1);
            }
        }
        move(STILL,0,0,0);
        // What has fallen already.
        for (int i=0;i<90;i++) {
            double a=chance(i,own,165)*Math.TAU,r=2.7*Math.sqrt(chance(i,own,166))*size;
            float px=fork.x+(float)(Math.cos(a)*r),pz=fork.z+(float)(Math.sin(a)*r),y=Math.abs(px)<DECK && Math.abs(pz)<DECK?.012f:SAND_Y+.004f,s=.022f+.02f*chance(i,own,167);
            pose=new Matrix4f().translate(px,y,pz).rotateY(i);
            face(0,-s,0,-s*.7f,s,.004f,s*.7f,SpaceScene.Sprite.WHITE_CONCRETE,0xffa8cc,PLAIN,1,1);
        }
        pose=null;
    }
    private static int key(int i,int j,int k) { return (i+64)<<16|(j+64)<<8|k+64; }

    // ---- Around it ----
    /** Three swords rest beside the floor. */
    private void rack() {
        pose=new Matrix4f().translate(-6.75f,0,-.4f).rotateY((float)Math.PI/2);
        var base=pose;
        for (int s=-1;s<=1;s+=2) {
            box(s*.62f-.06f,0,-.22f,s*.62f+.06f,.10f,.22f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xc09080,PLAIN);
            box(s*.62f-.045f,.10f,-.05f,s*.62f+.045f,1.20f,.05f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xc09080,PLAIN);
            for (int i=0;i<3;i++) box(s*.62f-.045f,.36f+i*.33f,.05f,s*.62f+.045f,.42f+i*.33f,.20f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xd0a090,PLAIN);
        }
        box(-.70f,1.16f,-.05f,.70f,1.24f,.05f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xc09080,PLAIN);
        for (int i=0;i<3;i++) {
            pose=new Matrix4f(base).translate(.42f,.47f+i*.33f,.13f).rotateZ((float)Math.PI/2);
            blade(i==0?2:i==1?1:0,1);
        }
        pose=null;
    }
    private void fence() {
        glow=0;
        move(STILL,0,0,0);
        for (int side=0;side<4;side++) {
            pose=new Matrix4f().rotateY((float)(side*Math.PI/2));
            // Side 0 lies at the hall, side 2 has the gate in it.
            for (float x=-YARD;x<YARD;x+=.19f) {
                if (side==2 && Math.abs(x)<4.4f || side==0 && Math.abs(x)<8.2f) continue;
                int i=Math.round(x*50)+side*999;
                float h=1.45f+.10f*chance(i,1,170);
                box(x,SAND_Y-.1f,YARD-.07f,x+.165f,SAND_Y+h,YARD+.07f,SpaceScene.Sprite.STRIPPED_BAMBOO_BLOCK,shaded(blend(0xb8b070,0x9a9c60,chance(i,2,170)),.62+.25*chance(i,3,170)),PLAIN);
            }
            for (int r=0;r<2;r++) for (float x=-YARD;x<YARD;x+=1) {
                if (side==2 && Math.abs(x+.5f)<4.5f || side==0 && Math.abs(x+.5f)<8.2f) continue;
                box(x,SAND_Y+.42f+r*.62f,YARD-.13f,x+1,SAND_Y+.50f+r*.62f,YARD+.13f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xa88878,PLAIN);
            }
        }
        pose=null;
    }
    /** The hall with its paper walls, behind the camera. */
    private void hall() {
        glow=0;
        move(STILL,0,0,0);
        float front=11.6f,back=17,half=7.6f;
        pose=null;
        tiles(-half-.6f,SAND_Y,front-1.5f,half+.6f,.10f,back,1,SpaceScene.Sprite.DARK_OAK_PLANKS,0xc4a494,PLAIN);
        for (int i=0;i<=8;i++) {
            float x=-half+i*2*half/8;
            tiles(x-.13f,.10f,front-.13f,x+.13f,3.5f,front+.13f,1,SpaceScene.Sprite.DARK_OAK_PLANKS,0xb89484,PLAIN);
            if (i==8) break;
            float w=2*half/8-.26f,l=x+.13f;
            // A field of the wall: wood below, paper with thin bars above.
            box(l,.10f,front-.03f,l+w,.75f,front+.05f,SpaceScene.Sprite.SPRUCE_PLANKS,0xc8a894,PLAIN);
            boolean dark=i==2 || i==7;
            glow=dark?.10f:.58f+.10f*chance(i,1,180);
            box(l,.75f,front+.01f,l+w,2.9f,front+.04f,SpaceScene.Sprite.WHITE_CONCRETE,dark?0x806858:0xf0a45c,PLAIN);
            glow=0;
            for (int k=0;k<=3;k++) box(l+w*k/3-.02f,.75f,front-.04f,l+w*k/3+.02f,2.9f,front+.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xa08070,PLAIN);
            for (int k=0;k<=4;k++) box(l,.75f+2.15f*k/4-.02f,front-.035f,l+w,.75f+2.15f*k/4+.02f,front+.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xa08070,PLAIN);
            box(l,2.92f,front-.05f,l+w,3.5f,front+.05f,SpaceScene.Sprite.WHITE_CONCRETE,0x9a9088,PLAIN);
        }
        for (int s=-1;s<=1;s+=2) tiles(s*half-.1f,.10f,front,s*half+.1f,3.5f,back,1,SpaceScene.Sprite.SPRUCE_PLANKS,0xb89888,PLAIN);
        // The roof: rows of tiles that become steeper upwards.
        float y=3.45f,z0=front-1.9f,z1=back+1.9f,w=half+1.6f;
        for (int i=0;i<13;i++) {
            float up=.16f+.018f*i;
            for (float x=-w;x<w;x+=1) box(x,y,z0,Math.min(x+1,w),y+up,z1,SpaceScene.Sprite.DEEPSLATE_TILES,shaded(0xa4acc8,.72+.25*chance(i,Math.round(x),181)),PLAIN);
            y+=up;
            z0+=.36f-.006f*i;
            z1-=.36f-.006f*i;
            w-=.13f;
        }
        tiles(-w-.3f,y,(z0+z1)*.5f-.22f,w+.3f,y+.42f,(z0+z1)*.5f+.22f,1,SpaceScene.Sprite.DEEPSLATE_TILES,0x9098b0,PLAIN);
        for (int i=-1;i<=1;i++) {
            glow=.92f;
            box(i*4.2f-.17f,1.75f+.75f,front-1.25f,i*4.2f+.17f,2.95f,front-.91f,SpaceScene.Sprite.WHITE_CONCRETE,PAPER,PLAIN);
            glow=0;
            box(i*4.2f-.01f,2.95f,front-1.09f,i*4.2f+.01f,3.45f,front-1.07f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
            halos.add(new Halo(i*4.2f,2.72f,front-1.08f,2.1f,WARM,.44f));
        }
    }
    /** Dark firs on the slopes around the yard. The way to the moon stays free. */
    private void woods() {
        glow=0;
        move(STILL,0,0,0);
        for (int i=0;i<120;i++) {
            double a=i*2.39996+.4*chance(i,1,190),r=20+62*Math.pow(chance(i,2,190),1.2),side=Math.abs(Math.IEEEremainder(a-Math.PI,Math.TAU));
            float tall=(float)(3.6+3.6*chance(i,3,190)+r*.028);
            if (side<.30) tall*=.34f+.45f*(float)(side/.30);
            if (r<27 && side>2.4) continue;
            around(a,r,SAND_Y-.2);
            pose.rotateY(i);
            box(-.16f,0,-.16f,.16f,tall*.3f,.16f,SpaceScene.Sprite.SPRUCE_LOG,0x8a8088,ROCK);
            int parts=6;
            for (int k=0;k<parts;k++) {
                float t=k/(float)parts,w=tall*.23f*(1-t*.86f),y=tall*(.16f+.84f*t);
                var keep=new Matrix4f(pose);
                pose.rotateY(k*.5f);
                tiles(-w,y,-w,w,y+tall*.15f,w,1.5f,SpaceScene.Sprite.SPRUCE_LEAVES,shaded(0x5f8a7c,.65+.35*chance(i,k,191)),ROCK);
                pose=keep;
            }
        }
        pose=null;
    }
}
