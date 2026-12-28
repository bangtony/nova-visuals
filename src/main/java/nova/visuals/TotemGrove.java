package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The place of the totems: an open pavilion of dark wood in a grove of bamboo at night. The moon shines in from behind, paper lanterns hang
 * from the beams, and a painter works here: an easel, colors, a camera, a drum. See SHRINE in arena.glsl and TotemStage. The totem in the
 * middle hangs at 0, over a stone.
 */
final class TotemGrove extends Garden {
    static final int PLACE=EmoteTheater.PLACE+1;
    private static final int RISES=9,SINKS=10;
    /** The floor, and what lies around the pavilion. */
    static final float FLOOR=-2,GROUND=-2.75f;
    private static final float BACK=-6.6f,FRONT=7,WIDE=7,ROOF=3.55f;
    private static final int WOOD=0xc8a898,DARK=0xa88878,RED=0xff4a30;
    /** The easel beside the totems: where, how it is turned, and the middle of its canvas over the floor. TotemStage puts the chosen totem on it. */
    static final float EASEL_X=3.75f,EASEL_Z=-2.35f,EASEL_TURN=-.46f,EASEL_Y=1.72f,EASEL_HALF=.74f,EASEL_LEAN=-.13f;
    /** The lanterns under the roof. */
    private static final float[][] LANTERNS={{-2.15f,2.02f,-3.6f},{2.15f,2.02f,-3.6f},{-4.9f,1.75f,-3.6f},{4.9f,1.75f,-3.6f},{-5.6f,1.9f,-.6f},{5.6f,1.9f,-.6f},{-3.5f,1.85f,BACK},{3.5f,1.85f,BACK}};
    private static final float[][] STONES={{-1.75f,-9.6f},{1.75f,-9.6f},{-1.95f,-13.4f},{1.95f,-13.4f},{-2.2f,-18f},{2.2f,-18f}};
    private static final int[] PAINTS={0xe8443c,0xf2b630,0x3f8ee8,0x4fc06a,0xb060e0};

    TotemGrove(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override void lights() {
        for (var l:LANTERNS) shine(l[0],l[1]-.05f,l[2],WARM,.80f,1.75f);
        for (var l:STONES) shine(l[0],GROUND+.9f,l[1],WARM,.70f,1.4f);
        shine(-5.7f,FLOOR+1.25f,-5.2f,WARM,.55f,1.0f);
        shine(5.05f,FLOOR+.62f,-1.35f,WARM,.55f,1.0f);
        shine(-4.75f,FLOOR+.35f,-1.0f,WARM,.55f,.9f);
    }
    @Override void casters() {
        glow=0;
        move(STILL,0,0,0);
        frame();
        rail();
        lanterns();
        altar();
        easel();
        paints();
        camera();
        drum();
        swords();
        shelf();
        near();
        rises();
    }
    @Override void rest() {
        floor();
        garden();
        grove();
        heaven();
    }
    @Override void glows() {}

    // ---- The house ----
    private void post(float x,float z,float w) {
        pose=null;
        box(x-w-.09f,FLOOR,z-w-.09f,x+w+.09f,FLOOR+.24f,z+w+.09f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xe8e4f0,PLAIN);
        tiles(x-w,FLOOR+.24f,z-w,x+w,ROOF,z+w,1,SpaceScene.Sprite.DARK_OAK_LOG,0xe0c4b4,PLAIN);
        box(x-w-.03f,1.35f,z-w-.03f,x+w+.03f,1.47f,z+w+.03f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
    }
    private void frame() {
        for (int s=-1;s<=1;s+=2) {
            post(s*3.5f,BACK,.21f);
            for (float z=BACK;z<6;z+=4.4f) post(s*WIDE,z,.24f);
        }
        // The beams, one above the other, with ends that stand out.
        pose=null;
        for (float z:new float[]{BACK,-3.6f,-.6f,2.4f}) {
            tiles(-WIDE-.7f,2.62f,z-.14f,WIDE+.7f,2.94f,z+.14f,1,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            for (int s=-1;s<=1;s+=2) box(s*(WIDE+.72f)-.06f,2.59f,z-.17f,s*(WIDE+.72f)+.06f,2.97f,z+.17f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
        }
        for (float x:new float[]{-WIDE,-3.5f,0,3.5f,WIDE}) tiles(x-.12f,2.94f,BACK-.8f,x+.12f,3.22f,FRONT,1,SpaceScene.Sprite.DARK_OAK_PLANKS,DARK,PLAIN);
        for (float x=-WIDE-.5f;x<=WIDE+.5f;x+=.62f) tiles(x-.05f,3.22f,BACK-1.2f,x+.05f,3.36f,FRONT,1,SpaceScene.Sprite.STRIPPED_SPRUCE_LOG,0xb89484,PLAIN);
        tiles(-WIDE-1.4f,ROOF-.19f,BACK-1.5f,WIDE+1.4f,ROOF+.1f,FRONT,1,SpaceScene.Sprite.DARK_OAK_PLANKS,0x9a8074,PLAIN);
        // A fine grid under the beam at the back, and slanted braces at the posts.
        for (float x=-3.25f;x<3.3f;x+=.325f) box(x-.022f,2.24f,BACK-.03f,x+.022f,2.62f,BACK+.03f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        for (int i=0;i<2;i++) for (float x=-3.29f;x<3;x+=1.0967f) box(x,2.24f+i*.17f,BACK-.035f,x+1.0967f,2.275f+i*.17f,BACK+.035f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        for (int s=-1;s<=1;s+=2) for (int k=-1;k<=1;k+=2) {
            pose=new Matrix4f().translate(s*3.5f+k*.42f,2.30f,BACK).rotateZ(-k*.78f);
            box(-.07f,-.50f,-.08f,.07f,.50f,.08f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        }
        // Paper walls between the posts of the sides and beside the opening.
        for (int s=-1;s<=1;s+=2) {
            screen(new Matrix4f().translate(s*5.25f,FLOOR,BACK),3.0f);
            for (int i=0;i<2;i++) screen(new Matrix4f().translate(s*WIDE,FLOOR,BACK+2.2f+4.4f*i).rotateY(-s*(float)Math.PI/2),3.85f);
        }
        pose=null;
    }
    /** Paper with thin bars, wood below it. The light of the garden comes through. */
    private void screen(Matrix4f at,float wide) {
        pose=at;
        float w=wide*.5f;
        for (float x=-w;x<w-.01f;x+=wide/3) {
            float e=x+wide/3;
            glow=0;
            box(x,0,-.04f,e,.85f,.04f,SpaceScene.Sprite.SPRUCE_PLANKS,0xc4a494,PLAIN);
            glow=.20f+.05f*chance(Math.round(x*9),1,410);
            box(x,.85f,-.015f,e,3.95f,.015f,SpaceScene.Sprite.WHITE_CONCRETE,0xd8a070,PLAIN);
            glow=0;
            box(x-.045f,0,-.06f,x+.045f,4.3f,.06f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            for (int k=1;k<4;k++) box(x+k*wide/12-.014f,.85f,-.035f,x+k*wide/12+.014f,3.95f,.035f,SpaceScene.Sprite.DARK_OAK_PLANKS,DARK,PLAIN);
            for (int k=0;k<=7;k++) box(x,.85f+3.1f*k/7-.014f,-.034f,e,.85f+3.1f*k/7+.014f,.034f,SpaceScene.Sprite.DARK_OAK_PLANKS,DARK,PLAIN);
            box(x,3.95f,-.05f,e,4.62f,.05f,SpaceScene.Sprite.SPRUCE_PLANKS,0xb89888,PLAIN);
        }
        box(w-.045f,0,-.06f,w+.045f,4.3f,.06f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        pose=null;
    }
    /** A low red rail at the back. In the middle the steps go down into the garden. */
    private void rail() {
        for (int s=-1;s<=1;s+=2) {
            pose=null;
            float a=s<0?-3.3f:1.45f,b=a+1.85f;
            for (int i=0;i<3;i++) tiles(a,FLOOR+.24f+i*.27f,BACK-.05f,b,FLOOR+.33f+i*.27f,BACK+.05f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            for (int i=0;i<2;i++) {
                float x=s<0?i==0?-2.35f:-1.45f:i==0?1.45f:2.35f;
                box(x-.08f,FLOOR,BACK-.08f,x+.08f,FLOOR+1.02f,BACK+.08f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
                box(x-.10f,FLOOR+1.02f,BACK-.10f,x+.10f,FLOOR+1.12f,BACK+.10f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
            }
        }
    }
    private void floor() {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        int rows=34;
        float w=2*(WIDE+.6f)/rows,back=BACK-1.1f;
        box(-WIDE-.5f,GROUND,back+.05f,WIDE+.5f,FLOOR-.06f,FRONT,SpaceScene.Sprite.DARK_OAK_PLANKS,0x3a3030,PLAIN);
        for (int i=0;i<rows;i++) {
            float x=-WIDE-.6f+i*w,z=back-1.9f*chance(i,1,420);
            for (int k=0;z<FRONT;k++) {
                float a=Math.max(z,back),b=Math.min(z+2.0f+1.4f*chance(i,k,421),FRONT);
                if (b-a>.05f) {
                    int rgb=shaded(blend(0xd8b498,0xb08c78,chance(i,k,422)),.60+.24*chance(k,i,423));
                    for (float q=a;q<b;q+=1) box(x+.006f,FLOOR-.06f,q+(q==a?.006f:0),x+w-.006f,FLOOR-.010f+.006f*chance(i,k,424),Math.min(q+1,b)-(q+1>=b?.006f:0),SpaceScene.Sprite.STRIPPED_SPRUCE_LOG,rgb,PLAIN);
                }
                z=b;
            }
        }
        // Mats with dark borders around the middle, laid as in every house of tea.
        float[][] mats={{-3,-1.5f,0,0},{0,-1.5f,3,0},{-3,0,-1.5f,3},{1.5f,0,3,3},{-1.5f,0,1.5f,1.5f},{-1.5f,1.5f,1.5f,3},{-3,-3,-1.5f,-1.5f},{1.5f,-3,3,-1.5f},{-1.5f,-3,1.5f,-1.5f}};
        for (int i=0;i<mats.length;i++) {
            var m=mats[i];
            boolean along=m[2]-m[0]>m[3]-m[1];
            float x0=m[0]+.012f,z0=m[1]+.012f,x1=m[2]-.012f,z1=m[3]-.012f;
            tiles(x0,FLOOR-.02f,z0,x1,FLOOR+.045f,z1,.75f,SpaceScene.Sprite.STRIPPED_BAMBOO_BLOCK,shaded(0xb8b890,.70+.10*chance(i,1,425)),PLAIN);
            for (int s=0;s<2;s++) {
                if (along) tiles(x0,FLOOR,s==0?z0:z1-.10f,x1,FLOOR+.052f,s==0?z0+.10f:z1,1,SpaceScene.Sprite.RED_WOOL,0x6a5a62,PLAIN);
                else tiles(s==0?x0:x1-.10f,FLOOR,z0,s==0?x0+.10f:x1,FLOOR+.052f,z1,1,SpaceScene.Sprite.RED_WOOL,0x6a5a62,PLAIN);
            }
        }
        // Steps down to the path.
        for (int i=0;i<3;i++) box(-1.35f,GROUND,back-.42f*(i+1),1.35f,FLOOR-.18f*(i+1),back-.42f*i,SpaceScene.Sprite.STONE,tone(i,1,426),PLAIN);
    }

    // ---- What stands in it ----
    private void lanterns() {
        for (int i=0;i<LANTERNS.length;i++) {
            var l=LANTERNS[i];
            float up=2.62f-l[1];
            move(SWAY,i*47,22,0);
            pose=null;
            glow=0;
            box(l[0]-.010f,l[1]+.38f,l[2]-.010f,l[0]+.010f,2.64f,l[2]+.010f,SpaceScene.Sprite.NETHERITE_BLOCK,0x908890,PLAIN);
            pose=new Matrix4f().translate(l[0],l[1],l[2]).rotateY(i*1.3f).scale(up>.8f?1.25f:1.15f);
            paper(l[0],l[1],l[2]);
            // A tassel below it.
            box(-.025f,-.52f,-.025f,.025f,-.27f,.025f,SpaceScene.Sprite.RED_WOOL,0xffffff,PLAIN);
        }
        move(STILL,0,0,0);
        pose=null;
    }
    /** The stone below the totem in the middle. It goes down while the canvas is open. */
    private void altar() {
        glow=0;
        pose=null;
        move(SINKS,0,0,26);
        box(-.80f,FLOOR,-.80f,.80f,FLOOR+.13f,.80f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xf0ecf4,PLAIN);
        box(-.62f,FLOOR+.13f,-.62f,.62f,FLOOR+.24f,.62f,SpaceScene.Sprite.POLISHED_BLACKSTONE_BRICKS,0xf4f0f8,PLAIN);
        move(SINKS,0,0,60);
        box(-.42f,FLOOR+.24f,-.42f,.42f,FLOOR+.55f,.42f,SpaceScene.Sprite.CHISELED_POLISHED_BLACKSTONE,0xf4f0f8,PLAIN);
        for (int i=0;i<4;i++) {
            float x=(i&1)==0?-.46f:.36f,z=(i&2)==0?-.46f:.36f;
            box(x,FLOOR+.24f,z,x+.10f,FLOOR+.55f,z+.10f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
        }
        move(SINKS,0,0,110);
        box(-.56f,FLOOR+.55f,-.56f,.56f,FLOOR+.66f,.56f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xf4f0f8,PLAIN);
        box(-.585f,FLOOR+.585f,-.585f,.585f,FLOOR+.625f,.585f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        // Four small candles at its corners.
        for (int i=0;i<4;i++) {
            float x=(i&1)==0?-.70f:.70f,z=(i&2)==0?-.70f:.70f;
            candle(x,FLOOR+.13f,z,.14f+.05f*(i%3),i,SINKS);
        }
        move(STILL,0,0,0);
    }
    private void candle(float x,float y,float z,float high,int own,int how) {
        pose=null;
        glow=.10f;
        if (how==SINKS) move(SINKS,0,0,60);
        box(x-.045f,y,z-.045f,x+.045f,y+high,z+.045f,SpaceScene.Sprite.WHITE_CONCRETE,0xe8d8b8,PLAIN);
        glow=1;
        box(x-.018f,y+high+.01f,z-.018f,x+.018f,y+high+.075f,z+.018f,SpaceScene.Sprite.WHITE_CONCRETE,0xffc060,PLAIN);
        glow=0;
        if (how==STILL) halos.add(new Halo(x,y+high+.05f,z,.75f,WARM,.50f));
    }
    /** A leg of wood from one place to another. */
    private void bar(Matrix4f base,Vector3f a,Vector3f b,float w,SpaceScene.Sprite sprite,int rgb) {
        between(a,b);
        pose=new Matrix4f(base).mul(pose);
        float l=a.distance(b)*.5f;
        tiles(-w,-l,-w,w,l,w,1,sprite,rgb,PLAIN);
        pose=base;
    }
    private void easel() {
        var base=new Matrix4f().translate(EASEL_X,FLOOR,EASEL_Z).rotateY(EASEL_TURN);
        easel(base,EASEL_Y,EASEL_HALF,EASEL_LEAN,-.06f);
        pose=null;
    }
    /** The front of the canvas lies in the plane 0 around its middle. */
    private void easel(Matrix4f base,float middle,float half,float lean,float foot) {
        var wood=SpaceScene.Sprite.STRIPPED_SPRUCE_LOG;
        glow=0;
        float top=middle+half+.34f*half;
        for (int s=-1;s<=1;s+=2) bar(base,new Vector3f(s*half*.95f,0,foot),new Vector3f(s*half*.16f,top,-.30f*half),.045f*(half+.35f),wood,0xd8b498);
        bar(base,new Vector3f(0,0,-1.25f*half),new Vector3f(0,top-.1f,-.36f*half),.042f*(half+.35f),wood,0xb89480);
        bar(base,new Vector3f(-half*.72f,middle*.34f,foot>0?.24f*half:foot-.05f),new Vector3f(half*.72f,middle*.34f,foot>0?.24f*half:foot-.05f),.034f*(half+.35f),wood,0xc8a48c);
        pose=new Matrix4f(base).translate(0,middle,0).rotateX(lean);
        float d=.055f;
        box(-half,-half,-d,half,half,-.012f,SpaceScene.Sprite.WHITE_CONCRETE,0xf0e8dc,PLAIN);
        // The frame, the board for the brushes, and what holds the canvas above.
        for (int s=-1;s<=1;s+=2) {
            box(s<0?-half-.05f:half,-half-.05f,-d-.02f,s<0?-half:half+.05f,half+.05f,.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            box(-half,s<0?-half-.05f:half,-d-.02f,half,s<0?-half:half+.05f,.02f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        }
        box(-half*1.12f,-half-.14f,-.10f,half*1.12f,-half-.05f,.20f,wood,0xd8b498,PLAIN);
        box(-.10f,half+.05f,-.10f,.10f,half+.19f,.06f,wood,0xd8b498,PLAIN);
        for (int i=0;i<PAINTS.length;i++) box(-half*.82f+i*half*.26f,-half-.05f,.05f,-half*.82f+i*half*.26f+.09f,-half+.03f,.14f,SpaceScene.Sprite.WHITE_CONCRETE,PAINTS[i],PLAIN);
        pose=null;
    }
    private void bucket(float x,float z,float turn,int rgb,float size) {
        pose=new Matrix4f().translate(x,FLOOR,z).rotateY(turn).scale(size);
        glow=0;
        box(-.17f,0,-.17f,.17f,.30f,.17f,SpaceScene.Sprite.IRON_BLOCK,0xb0b0bc,PLAIN);
        box(-.19f,.27f,-.19f,.19f,.33f,.19f,SpaceScene.Sprite.IRON_BLOCK,0xd8d8e4,PLAIN);
        box(-.15f,.29f,-.15f,.15f,.335f,.15f,SpaceScene.Sprite.WHITE_CONCRETE,rgb,PLAIN);
        // One drop has run down.
        box(-.05f,.10f,.17f,.05f,.33f,.196f,SpaceScene.Sprite.WHITE_CONCRETE,rgb,PLAIN);
    }
    private void brush(Matrix4f at,int rgb) {
        pose=at;
        box(-.022f,0,-.022f,.022f,.42f,.022f,SpaceScene.Sprite.STRIPPED_BIRCH_LOG,0xe8cf90,PLAIN);
        box(-.030f,.42f,-.030f,.030f,.49f,.030f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        box(-.034f,.49f,-.034f,.034f,.60f,.034f,SpaceScene.Sprite.WHITE_CONCRETE,rgb,PLAIN);
        pose=null;
    }
    private void paints() {
        float[][] at={{2.55f,-1.75f,.3f},{2.95f,-1.45f,1.1f},{4.42f,-1.55f,.5f},{4.62f,-2.02f,.9f}};
        for (int i=0;i<at.length;i++) bucket(at[i][0],at[i][1],at[i][2],PAINTS[i],i==1?.85f:1);
        brush(new Matrix4f().translate(2.98f,FLOOR+.22f,-1.42f).rotateZ(-.35f).rotateX(.2f),PAINTS[1]);
        brush(new Matrix4f().translate(4.45f,FLOOR+.22f,-1.58f).rotateZ(.30f).rotateX(-.25f),PAINTS[2]);
        // Splashes on the floor.
        for (int i=0;i<16;i++) {
            float x=2.4f+2.6f*chance(i,1,430),z=-2.0f+1.1f*chance(i,2,430),s=.02f+.045f*chance(i,3,430);
            pose=new Matrix4f().translate(x,FLOOR+.002f,z).rotateY(i);
            face(0,-s,0,-s*.8f,s,.004f,s*.8f,SpaceScene.Sprite.WHITE_CONCRETE,PAINTS[i%5],PLAIN,1,1);
        }
        // A stool with ink and a light.
        pose=new Matrix4f().translate(5.05f,FLOOR,-1.35f).rotateY(.35f);
        box(-.30f,.38f,-.30f,.30f,.46f,.30f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xffffff,PLAIN);
        for (int i=0;i<4;i++) {
            float x=(i&1)==0?-.27f:.19f,z=(i&2)==0?-.27f:.19f;
            box(x,0,z,x+.08f,.38f,z+.08f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        }
        candle(5.05f,FLOOR+.46f,-1.35f,.16f,3,STILL);
        pose=null;
    }
    /** The camera on its three legs looks at the totem in the middle. */
    private void camera() {
        float x=-3.35f,z=-1.95f,y=1.62f;
        var base=new Matrix4f().translate(x,FLOOR,z).rotateY((float)Math.atan2(-x,-z+.4f));
        var metal=SpaceScene.Sprite.NETHERITE_BLOCK;
        glow=0;
        for (int i=0;i<3;i++) {
            double a=i*Math.TAU/3+Math.PI;
            float fx=(float)Math.sin(a),fz=(float)Math.cos(a);
            bar(base,new Vector3f(fx*.56f,0,fz*.56f),new Vector3f(fx*.07f,y-.24f,fz*.07f),.036f,SpaceScene.Sprite.STRIPPED_SPRUCE_LOG,0xb89480);
            bar(base,new Vector3f(fx*.33f,.62f,fz*.33f),new Vector3f(0,.72f,0),.018f,metal,0xc8c4cc);
        }
        pose=new Matrix4f(base);
        box(-.09f,y-.28f,-.09f,.09f,y-.16f,.09f,metal,0xd0ccd4,PLAIN);
        pose.translate(0,y,0).rotateX(-.10f);
        box(-.30f,-.19f,-.30f,.30f,.19f,.20f,metal,0xe4e0ec,PLAIN);
        box(-.31f,-.10f,-.31f,.31f,-.05f,.21f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
        box(-.12f,.19f,-.12f,.12f,.30f,.10f,metal,0xc8c4d0,PLAIN);
        // The lens: rings that become wider, glass at the end.
        for (int k=0;k<3;k++) for (int q=0;q<4;q++) {
            var keep=new Matrix4f(pose);
            pose.rotateZ(q*(float)Math.PI/4);
            float w=.135f+.022f*k,s=w*.4142f,a=.20f+.10f*k;
            box(-w,-s,a,w,s,a+.092f,metal,k==1?0xa8a4b0:0xd8d4e0,PLAIN);
            if (k==2) {
                glow=.30f;
                float in=w-.035f;
                box(-in,-in*.4142f,a+.06f,in,in*.4142f,a+.097f,SpaceScene.Sprite.WHITE_CONCRETE,0x1c3a52,PLAIN);
                glow=.80f;
                if (q==0) box(.02f,.03f,a+.09f,.075f,.08f,a+.100f,SpaceScene.Sprite.WHITE_CONCRETE,0xb0e0ff,PLAIN);
                glow=0;
            }
            pose=keep;
        }
        // Two reels on top, and the small red light.
        for (int s=0;s<2;s++) for (int q=0;q<2;q++) {
            var keep=new Matrix4f(pose);
            pose.translate(0,.40f,-.20f+s*.29f).rotateX(q*(float)Math.PI/4);
            box(-.05f,-.12f,-.12f,.05f,.12f,.12f,metal,0xf0ecf4,PLAIN);
            box(-.058f,-.04f,-.04f,.058f,.04f,.04f,SpaceScene.Sprite.GOLD_BLOCK,0xf0d8a8,PLAIN);
            pose=keep;
        }
        glow=1;
        box(.20f,.09f,.20f,.25f,.14f,.215f,SpaceScene.Sprite.WHITE_CONCRETE,0xff3028,PLAIN);
        glow=0;
        pose=null;
    }
    private void drum() {
        float y=1.02f,r=.62f;
        var base=new Matrix4f().translate(-5.55f,FLOOR,-5.05f).rotateY(.55f);
        glow=0;
        for (int s=-1;s<=1;s+=2) for (int k=-1;k<=1;k+=2) bar(base,new Vector3f(s*.62f,0,k*.40f),new Vector3f(-s*.40f,y-.08f,k*.40f),.055f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD);
        for (int k=-1;k<=1;k+=2) bar(base,new Vector3f(-.70f,.10f,k*.40f),new Vector3f(.70f,.10f,k*.40f),.06f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD);
        for (int q=0;q<4;q++) {
            pose=new Matrix4f(base).translate(0,y,0).rotateZ(q*(float)Math.PI/8);
            float in=r*(float)Math.tan(Math.PI/16)*1.02f;
            // Eight flat sides twice, wider in the middle.
            box(-r,-in*2,-.44f,r,in*2,.44f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(-r-.05f,-in*2.1f,-.26f,r+.05f,in*2.1f,.26f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,0xe04028,PLAIN);
            box(-r-.012f,-in*2.05f,.38f,r+.012f,in*2.05f,.45f,SpaceScene.Sprite.GILDED_BLACKSTONE,0xffffff,PLAIN);
            box(-r+.05f,-in*1.9f,.44f,r-.05f,in*1.9f,.470f+.0012f*q,SpaceScene.Sprite.WHITE_WOOL,0xe8d4b0,PLAIN);
            pose.rotateZ((float)Math.PI/2);
        }
        pose=new Matrix4f(base).translate(0,y,.478f);
        for (int i=0;i<3;i++) {
            // Three commas around the middle.
            var keep=new Matrix4f(pose);
            pose.rotateZ(i*(float)Math.TAU/3);
            box(-.05f,.06f,0,.13f,.23f,.004f,SpaceScene.Sprite.WHITE_CONCRETE,0x241c20,PLAIN);
            box(.08f,.02f,0,.17f,.17f,.003f,SpaceScene.Sprite.WHITE_CONCRETE,0x241c20,PLAIN);
            pose=keep;
        }
        pose=null;
        candle(-5.05f,FLOOR,-4.1f,.24f,5,STILL);
        candle(-4.86f,FLOOR,-4.28f,.14f,6,STILL);
    }
    private void swords() {
        pose=new Matrix4f().translate(5.7f,FLOOR,-5.35f).rotateY(-.45f);
        var base=pose;
        for (int s=-1;s<=1;s+=2) {
            box(s*.62f-.07f,0,-.24f,s*.62f+.07f,.10f,.24f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            box(s*.62f-.05f,.10f,-.05f,s*.62f+.05f,1.42f,.05f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
            for (int i=0;i<3;i++) box(s*.62f-.05f,.42f+i*.36f,.05f,s*.62f+.05f,.48f+i*.36f,.21f,SpaceScene.Sprite.DARK_OAK_PLANKS,0xd0a090,PLAIN);
        }
        box(-.74f,1.38f,-.05f,.74f,1.47f,.05f,SpaceScene.Sprite.DARK_OAK_PLANKS,WOOD,PLAIN);
        for (int i=0;i<3;i++) {
            pose=new Matrix4f(base).translate(.42f,.53f+i*.36f,.13f).rotateZ((float)Math.PI/2);
            blade(i==0?2:i==1?1:3,1);
        }
        pose=null;
    }
    private void crate(float x,float y,float z,float half,float turn,SpaceScene.Sprite side,SpaceScene.Sprite top) {
        pose=new Matrix4f().translate(x,y,z).rotateY(turn);
        for (int f=0;f<6;f++) face(f,-half,0,-half,half,2*half,half,f<2?top:side,0xffffff,PLAIN,1,.5f/half);
        pose=null;
    }
    private void shelf() {
        glow=0;
        move(STILL,0,0,0);
        crate(-6.1f,FLOOR,-1.9f,.45f,.12f,SpaceScene.Sprite.BARREL_SIDE,SpaceScene.Sprite.BARREL_TOP);
        crate(-6.2f,FLOOR,-.85f,.45f,-.2f,SpaceScene.Sprite.BARREL_SIDE,SpaceScene.Sprite.BARREL_TOP);
        crate(-6.15f,FLOOR+.9f,-1.45f,.40f,.4f,SpaceScene.Sprite.BOOKSHELF,SpaceScene.Sprite.OAK_PLANKS);
        crate(6.15f,FLOOR,-3.2f,.45f,.15f,SpaceScene.Sprite.BOOKSHELF,SpaceScene.Sprite.OAK_PLANKS);
        crate(6.15f,FLOOR+.9f,-3.15f,.45f,-.1f,SpaceScene.Sprite.BOOKSHELF,SpaceScene.Sprite.OAK_PLANKS);
        for (int i=0;i<3;i++) candle(-4.85f+.17f*i,FLOOR,-1.0f+.12f*(i%2),.12f+.09f*((i+1)%3),i+8,STILL);
        // Rolls of paper lie on the barrel.
        for (int i=0;i<3;i++) {
            pose=new Matrix4f().translate(-6.05f+.14f*(i-1),FLOOR+.97f+(i==1?.12f:0),-.80f).rotateY(.25f);
            box(-.06f,-.06f,-.34f,.06f,.06f,.34f,SpaceScene.Sprite.WHITE_WOOL,0xf0e4cc,PLAIN);
            box(-.066f,-.066f,-.06f,.066f,.066f,.06f,SpaceScene.Sprite.RED_WOOL,0xffffff,PLAIN);
        }
        pose=null;
    }
    /** The large easel of the canvas. The front of the canvas lies a little behind 0. */
    private void rises() {
        move(RISES,0,0,0);
        float half=(float)TotemStudio.board();
        easel(new Matrix4f().translate(0,FLOOR,-.22f),-FLOOR,half+.05f,0,-.22f);
        move(STILL,0,0,0);
    }

    // ---- The garden ----
    private void garden() {
        glow=0;
        pose=null;
        move(STILL,0,0,0);
        for (int i=0;i<26;i++) for (int k=0;k<14;k++) {
            float x=-26+2*i,z=BACK-1.2f-2*(k+1);
            face(0,x,GROUND-1,z,x+2,GROUND-.02f,z+2,SpaceScene.Sprite.MOSS_BLOCK,shaded(0x7f9a78,.62+.22*chance(i,k,440)),PLAIN,1,.5f);
        }
        float[][] c={{-1,-1},{-1,1},{1,1},{1,-1}};
        for (var p:c) vertex(p[0]*420,GROUND-.14f,p[1]*420,0,1,0,.5f,.5f,0x1c302c,1,ROCK);
        // Flat stones up to the gate.
        for (int i=0;i<22;i++) {
            float z=BACK-2.9f-i*.86f,x=.30f*(i%2==0?1:-1)+.25f*(chance(i,1,441)-.5f),r=.38f+.10f*chance(i,3,441);
            pose=new Matrix4f().translate(x,GROUND-.02f,z).rotateY(chance(i,2,441)*3);
            box(-r,0,-r*.72f,r,.07f,r*.72f,SpaceScene.Sprite.STONE,tone(i,3,442),PLAIN);
            box(-r*.7f,0,-r,r*.7f,.069f,r,SpaceScene.Sprite.STONE,tone(i,3,442),PLAIN);
        }
        for (int i=0;i<STONES.length;i++) lantern(STONES[i][0],GROUND-.02f,STONES[i][1],i);
        // Boulders with moss.
        float[][] rocks={{-4.4f,-10.2f,1.0f},{4.9f,-11.2f,1.25f},{-6.8f,-14,1.5f},{3.6f,-15.6f,.9f},{8.5f,-9.6f,1.1f},{-9.2f,-9.4f,1.2f}};
        for (int n=0;n<rocks.length;n++) for (int layer=0;layer<4;layer++) {
            var s=rocks[n];
            float w=s[2]*.62f*(1.02f-.19f*layer),h=s[2]*.26f;
            pose=new Matrix4f().translate(s[0]+.08f*layer*(chance(n,1,443)-.5f),GROUND-.05f+h*layer,s[1]).rotateY(n+.25f*layer);
            box(-w,0,-w*.85f,w,h+.02f,w*.85f,layer>1?SpaceScene.Sprite.MOSS_BLOCK:SpaceScene.Sprite.MOSSY_COBBLESTONE,layer>1?0x8fae88:tone(n,layer,444),PLAIN);
        }
        // A small gate at the end of the way, before the moon.
        float z=-23.5f;
        for (int s=-1;s<=1;s+=2) {
            pose=null;
            tiles(s*2.1f-.22f,GROUND-.1f,z-.22f,s*2.1f+.22f,GROUND+4.6f,z+.22f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(s*2.1f-.36f,GROUND-.1f,z-.36f,s*2.1f+.36f,GROUND+.3f,z+.36f,SpaceScene.Sprite.POLISHED_BLACKSTONE,0xe8e4f0,PLAIN);
        }
        tiles(-2.75f,GROUND+3.55f,z-.11f,2.75f,GROUND+3.88f,z+.11f,1,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
        for (int i=0;i<14;i++) {
            float m=-1+(2*i+1)/14f,up=.30f*Math.abs(m*m*m);
            pose=new Matrix4f().translate(m*3.35f,GROUND+4.6f+up,z).rotateZ((float)Math.atan(.27f*m*m*Math.signum(m)));
            box(-.25f,0,-.20f,.25f,.26f,.20f,SpaceScene.Sprite.STRIPPED_MANGROVE_LOG,RED,PLAIN);
            box(-.25f,.26f,-.30f,.25f,.44f,.30f,SpaceScene.Sprite.DEEPSLATE_TILES,0x9aa0b8,PLAIN);
        }
        pose=null;
    }
    /** One stem with its rings and its leaves. */
    private void bamboo(float x,float z,float high,float thick,int own,int kind) {
        float leanX=(chance(own,1,450)-.5f)*.16f,leanZ=(chance(own,2,450)-.5f)*.10f;
        int rgb=shaded(blend(0xb8e08c,0x88b878,chance(own,3,450)),.62+.36*chance(own,4,450));
        var base=new Matrix4f().translate(x,GROUND-.1f,z).rotateZ(leanX).rotateX(leanZ).rotateY(own);
        int parts=Math.max(3,Math.round(high/1.05f));
        float step=high/parts;
        glow=0;
        for (int i=0;i<parts;i++) {
            float w=thick*(1-.45f*i/parts);
            move(STILL,0,0,0);
            pose=base;
            box(-w,i*step,-w,w,(i+1)*step-.03f,w,SpaceScene.Sprite.BAMBOO_BLOCK,rgb,kind);
            box(-w*1.22f,(i+1)*step-.05f,-w*1.22f,w*1.22f,(i+1)*step+.01f,w*1.22f,SpaceScene.Sprite.BAMBOO_BLOCK,shaded(rgb,1.25),kind);
            if (i<parts*.38f) continue;
            for (int k=0;k<(i==parts-1?4:2);k++) {
                float a=own+i*2.4f+k*2.1f,r=.38f+.30f*chance(own+i,k,451),s=.62f+.40f*chance(own+k,i,452);
                if (kind==PLAIN) move(SWAY,(int)(chance(own,i,453)*255),90,0);
                pose=new Matrix4f(base).translate((float)Math.sin(a)*r,(i+.55f+.5f*chance(i,k+own,454))*step,(float)Math.cos(a)*r).rotateY(a).rotateX(.35f+.4f*chance(own,k+i,455));
                leaf(s,shaded(blend(0xa8d484,0x74a86c,chance(own+k,i,456)),.55+.5*chance(own,i+k,457)),kind);
            }
        }
        move(STILL,0,0,0);
        pose=null;
    }
    private void leaf(float s,int rgb,int kind) {
        var picture=sprites[SpaceScene.Sprite.BAMBOO_LARGE_LEAVES.ordinal()];
        for (int q=0;q<2;q++) for (var p:PICTURE) {
            float a=(p[0]*2-1)*s*.5f,b=(1-p[1]*2)*s*.5f;
            vertex(q==0?a:0,b,q==0?0:a,0,.8f,.6f,picture.getU(p[0]),picture.getV(p[1]),rgb,1,kind);
        }
    }
    /** A few stems stand so close that their shadows come in. */
    private void near() {
        float[][] at={{-2.7f,-8.9f},{3.1f,-9.1f},{-4.3f,-8.7f},{4.8f,-8.8f},{-6.2f,-9.3f},{6.9f,-9.0f},{2.3f,-10.6f},{-3.4f,-10.9f}};
        for (int i=0;i<at.length;i++) bamboo(at[i][0],at[i][1],6.2f+1.6f*chance(i,1,460),.085f,i+3,PLAIN);
    }
    private void grove() {
        for (int i=0;i<230;i++) {
            double a=(chance(i,1,470)-.5)*2.5,r=10+26*Math.sqrt(chance(i,2,470));
            float x=(float)(Math.sin(a)*r),z=(float)(-Math.cos(a)*r)+1;
            // The way and the moon above it stay free.
            if (z>-9.6f || Math.abs(x-.10f*(-z))<1.9f+.105f*-z && z<-9 || Math.abs(x)<2.9f) continue;
            bamboo(x,z,7+4.5f*chance(i,3,470),.075f+.045f*chance(i,4,470),i+40,r>25?ROCK:PLAIN);
        }
    }
}
