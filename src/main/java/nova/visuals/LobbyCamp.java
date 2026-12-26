package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The planet of the lobby: a small camp on a rose-colored world, with a rocket, a garden below glass, a rover and a robot. A world like the
 * earth and a station of blocks are above it. The materials are the ones of SpaceScene, the place is another one. Its numbers are
 * repeated in space.glsl below CAMP. The camera can go back to z=16 and look far to the right.
 */
final class LobbyCamp extends SpaceScene.Builder {
    /** The planet, and how far it is flat around the players. */
    private static final float WORLD_R=26,PLAIN_R=4.5f;
    private static final int STATION=9,DISH=10,CLOTH=11,ROBOT=12;
    private static final float EARTH_R=14;
    private static final int WHITE=0xeef0f6,GRAY=0x9aa0b4,DARK=0x343848,CORAL=0xff6a52,CYAN=0x5fe0ff,AMBER=0xffb45a;
    private static final float ROCKET_X=3.75f,ROCKET_Z=-5.3f,DOME_X=-3.75f,DOME_Z=-4.5f,DOME_R=1.32f,ROVER_X=1.05f,ROVER_Z=-6.6f;
    private static final float[][] HOLLOWS={{5.9f,1.1f,1.2f,.30f},{-6.4f,-1.1f,1.4f,.34f},{-1.1f,-7.2f,1.5f,.36f},{8.6f,-4.4f,1.5f,.36f},{-9.4f,-5.0f,1.7f,.4f},{-6.3f,3.4f,1.1f,.26f},{7.3f,5.2f,1.4f,.3f},{-2.6f,6.4f,1.0f,.22f},{2.4f,8.6f,1.3f,.26f},{12.4f,-1.2f,1.7f,.4f}};
    /** Mushrooms that shine: where, and how large the group is. */
    private static final float[][] MUSHROOMS={{-4.95f,-1.9f,.9f},{2.30f,-4.4f,.7f},{-6.8f,-4.2f,1.1f},{6.9f,-1.6f,1.0f}};

    LobbyCamp(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override SpaceScene.Builder build() {
        shine(DOME_X,.75f,DOME_Z,0xffa8e0,1.35f,1.3f);
        shine(DOME_X+.5f,.35f,DOME_Z+.9f,0x7fe8ff,.6f,.9f);
        shine(ROCKET_X,.45f,ROCKET_Z,AMBER,1.2f,1.3f);
        shine(ROCKET_X-.1f,2.6f,ROCKET_Z+.7f,0xffd08a,.7f,.8f);
        shine(ROVER_X+1.1f,.5f,ROVER_Z+.5f,0xdff2ff,1.0f,1.1f);
        for (int i=0;i<MUSHROOMS.length;i++) shine(MUSHROOMS[i][0],.35f,MUSHROOMS[i][1],i%2==0?0x4fe6d8:0xb48aff,.9f,.9f);
        robot();
        rocket();
        garden();
        rover();
        flag();
        dish();
        panels();
        boxes();
        mushrooms();
        needles();
        ground();
        near=at/(4*VERTEX);
        giant();
        move(MOON,0,0,0);
        ball(3.4f,24,true);
        rocks();
        station();
        sky();
        Layers.part(data,at/(4*VERTEX),VERTEX);
        solid=at/(4*VERTEX);
        glass();
        for (var h:halos) halo(h);
        return this;
    }

    // ---- The ground ----
    @Override float height(float x,float z) {
        double r=Math.hypot(x,z),out=Math.max(0,r-PLAIN_R),y=Math.sqrt(Math.max(1,WORLD_R*WORLD_R-out*out))-WORLD_R,calm=smooth(3.6,6.4,r);
        double bumps=.16*Math.sin(x*.9+z*.5)+.11*Math.sin(z*1.5-x*.5+1)+.05*Math.sin(x*2.7+z*2.3);
        for (var c:HOLLOWS) {
            double q=Math.hypot(x-c[0],z-c[1])/c[2];
            if (q<1.45) y+=q<1?-c[3]*(1-q*q*q*1.35):c[3]*.35*(1-smooth(1,1.45,q));
        }
        return (float)(y+bumps*calm);
    }
    @Override void stand(float x,float z,float turned) {
        float r=(float)Math.hypot(x,z),out=Math.max(0,r-PLAIN_R),k=r<1e-3f?0:out/r;
        var up=new Vector3f(x*k,(float)Math.sqrt(WORLD_R*WORLD_R-out*out),z*k).normalize();
        pose=new Matrix4f().translate(x,height(x,z),z).rotate(new Quaternionf().rotationTo(new Vector3f(0,1,0),up)).rotateY(turned);
    }
    @Override void ground() {
        final float c=.25f;
        pose=null;
        move(STILL,0,0,0);
        for (float z=15.5f;z>-14;z-=c) for (float x=-23;x<25;x+=c) {
            float mx=x+c/2,mz=z+c/2;
            // Nobody sees what is behind the edge of the picture.
            if (mz>4 && Math.abs(mx)>(17-mz)*.8f+3) continue;
            float y=step(mx,mz);
            int i=Math.round(x/c),k=Math.round(z/c);
            double patch=.5+.5*Math.sin(mx*.8+1.3*Math.sin(mz*.6))*Math.cos(mz*.9+.8*Math.sin(mx*.45)),deep=0;
            for (var o:HOLLOWS) deep=Math.max(deep,1-Math.hypot(mx-o[0],mz-o[1])/o[2]);
            int rgb=blend(0xe79a86,0xc07488,patch);
            rgb=blend(rgb,0x7c4a68,smooth(0,.6,deep)*.70);
            rgb=shaded(rgb,.88+.20*chance(i,1,k));
            float around=step(mx+c,mz)+step(mx-c,mz)+step(mx,mz+c)+step(mx,mz-c),open=Math.clamp(1+(y-around/4)*1.4f,.62f,1f);
            boolean pale=chance(i,9,k)<.16;
            face(0,x,y-c,z,x+c,y,z+c,pale?SpaceScene.Sprite.WHITE_CONCRETE_POWDER:SpaceScene.Sprite.CALCITE,pale?shaded(rgb,1.05):rgb,PLAIN,open,1);
            for (int f=2;f<6;f++) {
                var n=FACES[f];
                float low=step(mx+n[0]*c,mz+n[2]*c);
                if (low<y) face(f,x,low,z,x+c,y,z+c,SpaceScene.Sprite.CALCITE,shaded(blend(rgb,0x7a4468,.35),.92),PLAIN,.95f,1);
            }
        }
        for (int i=0;i<90;i++) {
            // Loose stones, and some larger rocks further outside.
            float a=chance(i,31,5)*6.2832f,r=2.6f+11*(float)Math.sqrt(chance(i,37,9)),x=r*(float)Math.cos(a),z=r*(float)Math.sin(a)*.8f,s=.06f+(r>7?.55f:.20f)*(float)Math.pow(chance(i,41,2),3);
            if (Math.abs(x)<4.4f && z<.9f && z>-2.3f || Math.hypot(x-DOME_X,z-DOME_Z)<1.8 || Math.hypot(x-ROCKET_X,z-ROCKET_Z)<1.4 || Math.hypot(x-ROVER_X,z-ROVER_Z)<1.5) continue;
            stand(x,z,chance(i,43,3)*3);
            int rgb=shaded(blend(0xb9788a,0x86567a,chance(i,47,1)),.85+.25*chance(i,53,1));
            cube(0,s*.36f,0,s*1.3f,s*.9f,s,SpaceScene.Sprite.TUFF,rgb,PLAIN);
            if (s>.12f) {
                cube(s*.35f,s*.30f,s*.30f,s*.9f,s*.7f,s*.8f,SpaceScene.Sprite.TUFF,shaded(rgb,.92),PLAIN);
                cube(-s*.20f,s*.80f,-s*.06f,s*.7f,s*.5f,s*.6f,SpaceScene.Sprite.TUFF,shaded(rgb,1.08),PLAIN);
            }
        }
        // The way from the camp to the rocket: flat stones, and the steps of whoever has gone there.
        for (int i=0;i<15;i++) {
            float t=i/14f,x=-2.2f+t*5.3f,z=-3.3f-1.1f*(float)Math.sin(t*3.0f)-.5f*t;
            stand(x,z,.5f*chance(i,61,3));
            box(-.15f,-.02f,-.11f,.15f,.028f,.11f,SpaceScene.Sprite.QUARTZ_BLOCK_TOP,shaded(0xe6c3c4,.85+.2*chance(i,67,3)),PLAIN);
        }
        pose=null;
    }

    // ---- Things of the camp ----
    /** Eight sides made of three boxes. */
    private void round(float x,float y0,float y1,float z,float r,SpaceScene.Sprite sprite,int rgb) {
        float h=.0015f;
        box(x-r,y0,z-r*.42f,x+r,y1,z+r*.42f,sprite,rgb,PLAIN);
        box(x-r*.42f,y0,z-r,x+r*.42f,y1-h,z+r,sprite,rgb,PLAIN);
        box(x-r*.75f,y0,z-r*.75f,x+r*.75f,y1-2*h,z+r*.75f,sprite,rgb,PLAIN);
    }
    private void rocket() {
        stand(ROCKET_X,ROCKET_Z,-.30f);
        pose.scale(.96f);
        move(STILL,0,0,0);
        var iron=SpaceScene.Sprite.IRON_BLOCK;
        var plain=SpaceScene.Sprite.WHITE_CONCRETE;
        // It stands on three wide fins, the nozzle hangs between them.
        for (int i=0;i<4;i++) {
            float r=.20f+.035f*i;
            round(0,.52f-.09f*(i+1),.52f-.09f*i,0,r,iron,i==3?0x5a5e70:0x7c8194);
        }
        var body=new Matrix4f(pose);
        for (int f=0;f<4;f++) {
            pose=new Matrix4f(body).rotateY(f*1.5708f+.7854f);
            for (int k=0;k<9;k++) {
                float y=.02f+k*.135f,in=.36f,out=.98f-.055f*k-(k>5?.05f*(k-5):0);
                box(in,y+(k==0?0:.0f),-.045f,out,y+.137f,.045f,plain,k<2?0xc94a3c:CORAL,PLAIN);
            }
            box(.80f,-.05f,-.10f,1.06f,.03f,.10f,iron,GRAY,PLAIN);
        }
        pose=body;
        int layers=30;
        for (int i=0;i<layers;i++) {
            // The body is widest below its middle, and the nose closes in a point.
            float u=i/(float)layers,y=.52f+i*.112f,r=u<.62f?.50f+.055f*(float)Math.sin(u/.62*Math.PI):.50f*(float)Math.pow(1-(u-.62f)/.40f,.72);
            int rgb=u>.74f?CORAL:i==7 || i==8?CORAL:i==18?0xc9cede:WHITE;
            round(0,y,y+.114f,0,Math.max(.03f,r),plain,shaded(rgb,i%2==0?1:.975));
            if (i==3 || i==14) round(0,y+.04f,y+.075f,0,r+.012f,iron,GRAY);
        }
        // A round window with a rim of gold, and the light of the cabin in it.
        for (int k=0;k<12;k++) {
            double a=k*Math.TAU/12;
            cube(.185f*(float)Math.cos(a),2.12f+.185f*(float)Math.sin(a),.545f,.075f,.075f,.08f,SpaceScene.Sprite.GOLD_BLOCK,0xf6cf86,PLAIN);
        }
        glow=.92f;
        for (int k=-2;k<=2;k++) box(-.165f+.022f*k*k,2.12f+k*.062f-.032f,.50f,.165f-.022f*k*k,2.12f+k*.062f+.032f,.562f,plain,0xffd592,PLAIN);
        glow=0;
        // The door and the ladder.
        box(-.17f,.98f,.50f,.17f,1.56f,.555f,plain,0xc3c9da,PLAIN);
        box(-.13f,1.02f,.55f,.13f,1.52f,.572f,plain,0xdfe3ee,PLAIN);
        cube(.085f,1.25f,.58f,.030f,.075f,.024f,SpaceScene.Sprite.GOLD_BLOCK,0xf2cf86,PLAIN);
        for (int k=0;k<9;k++) cube(0,.10f+k*.105f,.63f,.24f,.022f,.030f,iron,GRAY,PLAIN);
        for (int side=-1;side<=1;side+=2) cube(side*.125f,.50f,.63f,.026f,1.02f,.034f,iron,0x7c8194,PLAIN);
        // A lamp at the top.
        cube(0,3.93f,0,.03f,.26f,.03f,iron,GRAY,PLAIN);
        glow=1;
        cube(0,4.07f,0,.075f,.075f,.075f,plain,0xff7a5a,PLAIN);
        for (int k=0;k<4;k++) cube(.30f*(k%2==0?1:-1),.565f,.30f*(k<2?1:-1),.075f,.05f,.075f,plain,AMBER,PLAIN);
        glow=0;
        glowing(0,4.07f,.05f,1.5f,0xff6a4a,.55f);
        glowing(0,2.12f,.62f,1.6f,0xffb868,.42f);
        glowing(0,.45f,.55f,2.2f,AMBER,.38f);
        pose=null;
    }
    /** Light at a place that is counted from the thing that is built now. */
    private void glowing(float x,float y,float z,float size,int rgb,float strength) {
        var p=pose.transformPosition(new Vector3f(x,y,z));
        halos.add(new Halo(p.x,p.y,p.z,size,rgb,strength));
    }
    private void garden() {
        stand(DOME_X,DOME_Z,.25f);
        move(STILL,0,0,0);
        // A ring of metal with lamps, and earth in it.
        for (int k=0;k<20;k++) {
            double a=k*Math.TAU/20,b=(k+.5)*Math.TAU/20;
            var keep=new Matrix4f(pose);
            pose.rotateY((float)-a).translate(DOME_R,0,0);
            box(-.09f,-.12f,-.215f,.07f,.17f,.215f,SpaceScene.Sprite.IRON_BLOCK,k%2==0?0xd3d8e6:0xbcc3d6,PLAIN);
            if (k%2==0) {
                glow=.95f;
                box(.05f,.045f,-.07f,.082f,.085f,.07f,SpaceScene.Sprite.WHITE_CONCRETE,CYAN,PLAIN);
                glow=0;
            }
            pose=keep;
        }
        for (int k=-5;k<=5;k++) {
            float z=k*.23f,w=(float)Math.sqrt(Math.max(0,1.24*1.24-z*z));
            box(-w,-.1f,z-.115f,w,.10f+.02f*(k&1),z+.115f,SpaceScene.Sprite.TUFF,k%2==0?0x6d4a52:0x62424c,PLAIN);
        }
        // Eight ribs carry the glass.
        var middle=new Matrix4f(pose);
        for (int r=0;r<4;r++) for (int i=0;i<22;i++) {
            // Each piece lies along the curve, so that they close without a gap.
            pose=new Matrix4f(middle).translate(0,.15f,0).rotateY(r*.7854f+.2f).rotateZ((i+.5f)/22*(float)Math.PI);
            cube(DOME_R+.005f-.001f*r,0,0,.045f,.200f,.045f,SpaceScene.Sprite.WHITE_CONCRETE,WHITE,PLAIN);
        }
        pose=middle;
        // A tree with fruits that shine.
        for (int i=0;i<8;i++) cube(.03f*(float)Math.sin(i*.8f),.12f+i*.085f,0,.10f-.006f*i,.09f,.10f-.006f*i,SpaceScene.Sprite.STRIPPED_BIRCH_LOG,0xc8a4a0,PLAIN);
        for (int j=-4;j<=4;j++) for (int k=-5;k<=5;k++) for (int i=-5;i<=5;i++) {
            double q=Math.sqrt(i*i+j*j*1.5+k*k)+1.1*(chance(i,j,k)-.5);
            if (q>4.9 || q<3.2) continue;
            boolean fruit=chance(k,i,j)>.91;
            glow=fruit?.95f:.16f;
            cube(i*.105f,.98f+j*.10f,k*.105f,.105f,.105f,.105f,fruit?SpaceScene.Sprite.WHITE_CONCRETE:SpaceScene.Sprite.OAK_LEAVES,fruit?0xffc46a:blend(0xf07ab8,0xffb2dc,(j+4)/8.+.3*(chance(j,k,i)-.5)),fruit?PLAIN:LEAF);
        }
        glow=0;
        for (int i=0;i<46;i++) {
            // Plants around it.
            double a=i*2.39996,r=.42+.70*Math.sqrt(chance(i,3,7));
            float x=(float)(r*Math.cos(a)),z=(float)(r*Math.sin(a)),tall=.10f+.22f*chance(i,5,7)*(1.35f-(float)r);
            int leaf=blend(0x3fae7c,0x7fe0a4,chance(i,6,7));
            for (int k=0;k<3;k++) cube(x,.11f+tall*(k+.5f)/3,z,.045f-.010f*k,tall/3+.01f,.045f-.010f*k,SpaceScene.Sprite.WHITE_WOOL,shaded(leaf,.78+.14*k),PLAIN);
            if (i%3==0) {
                glow=.80f;
                cube(x,.13f+tall,z,.085f,.036f,.036f,SpaceScene.Sprite.WHITE_CONCRETE,i%2==0?CYAN:0xffe27a,PLAIN);
                cube(x,.13f+tall,z,.036f,.036f,.085f,SpaceScene.Sprite.WHITE_CONCRETE,i%2==0?CYAN:0xffe27a,PLAIN);
                glow=0;
            }
        }
        glowing(0,.95f,.55f,3.0f,0xff8ad0,.30f);
        pose=null;
    }
    @Override void glass() {
        stand(DOME_X,DOME_Z,.25f);
        move(STILL,0,0,0);
        glow=0;
        int sides=32,rows=10;
        for (int k=0;k<rows;k++) for (int i=0;i<sides;i++) {
            float[][] c={{k+1,i},{k,i},{k,i+1},{k+1,i+1}};
            for (var p:c) {
                double u=p[0]/rows*Math.PI/2,w=p[1]*Math.TAU/sides;
                float r=DOME_R*(float)Math.cos(u);
                vertex(r*(float)Math.cos(w),.15f+DOME_R*(float)Math.sin(u),r*(float)Math.sin(w),0,1,0,p[1]/sides,p[0]/rows,0xffffff,1,GLASS);
            }
        }
        pose=null;
    }
    private void rover() {
        stand(ROVER_X,ROVER_Z,.42f);
        move(STILL,0,0,0);
        for (int side=-1;side<=1;side+=2) {
            for (int i=-1;i<=1;i++) {
                // Wheels: three boxes make each of them round.
                float x=i*.46f,z=side*.40f,r=.185f;
                for (int k=0;k<3;k++) {
                    float w=k==0?r:k==1?r*.76f:r*.42f,h=k==0?r*.42f:k==1?r*.76f:r;
                    box(x-w,r-h,z-.075f+.002f*k,x+w,r+h,z+.075f-.002f*k,SpaceScene.Sprite.WHITE_WOOL,0x3a3d4e,PLAIN);
                }
                cube(x,r,z+side*.078f,.13f,.13f,.02f,SpaceScene.Sprite.IRON_BLOCK,0xc9cede,PLAIN);
            }
            box(-.56f,.30f,side*.33f-.03f,.56f,.345f,side*.33f+.03f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        }
        box(-.60f,.33f,-.30f,.62f,.50f,.30f,SpaceScene.Sprite.WHITE_CONCRETE,WHITE,PLAIN);
        box(-.60f,.38f,.300f,.62f,.43f,.312f,SpaceScene.Sprite.WHITE_CONCRETE,CORAL,PLAIN);
        box(.10f,.50f,-.25f,.50f,.60f,.25f,SpaceScene.Sprite.WHITE_CONCRETE,0xd3d8e6,PLAIN);
        // Cells for the sun on its back.
        box(-.72f,.60f,-.40f,.02f,.625f,.40f,SpaceScene.Sprite.IRON_BLOCK,0xb8bfd2,PLAIN);
        for (int i=0;i<4;i++) for (int k=0;k<4;k++) box(-.70f+i*.178f,.625f,-.38f+k*.19f,-.535f+i*.178f,.636f,-.21f+k*.19f,SpaceScene.Sprite.WHITE_CONCRETE,(i+k)%2==0?0x2f55b8:0x3a66cc,PLAIN);
        for (int k=-1;k<=1;k+=2) cube(-.35f,.55f,k*.25f,.03f,.11f,.03f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        // The mast with two eyes.
        cube(.40f,.82f,.12f,.045f,.46f,.045f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        cube(.40f,1.08f,.12f,.15f,.13f,.26f,SpaceScene.Sprite.WHITE_CONCRETE,WHITE,PLAIN);
        for (int k=-1;k<=1;k+=2) cube(.48f,1.08f,.12f+k*.07f,.03f,.085f,.085f,SpaceScene.Sprite.WHITE_CONCRETE,DARK,PLAIN);
        glow=1;
        for (int k=-1;k<=1;k+=2) cube(.63f,.42f,k*.20f,.03f,.075f,.11f,SpaceScene.Sprite.WHITE_CONCRETE,0xe8f6ff,PLAIN);
        glow=0;
        glowing(.68f,.42f,.20f,1.1f,0xbfe6ff,.45f);
        glowing(.68f,.42f,-.20f,.9f,0xbfe6ff,.35f);
        pose=null;
    }
    private void flag() {
        final float x=-1.55f,z=-4.9f;
        stand(x,z,0);
        move(STILL,0,0,0);
        cube(0,.86f,0,.045f,1.80f,.045f,SpaceScene.Sprite.IRON_BLOCK,0xd3d8e6,PLAIN);
        cube(0,1.79f,0,.085f,.06f,.085f,SpaceScene.Sprite.GOLD_BLOCK,0xf6cf86,PLAIN);
        for (int i=0;i<3;i++) cube(.12f*(float)Math.cos(i*2.1),.03f,.12f*(float)Math.sin(i*2.1),.20f,.13f,.18f,SpaceScene.Sprite.TUFF,0x9a6480,PLAIN);
        // A star of eight points on violet cloth.
        String[] star={"....#....","....#....","..#.#.#..","...###...","#########","...###...","..#.#.#..","....#....","....#...."};
        int wide=17,high=11;
        float c=.054f;
        for (int i=0;i<wide;i++) {
            move(CLOTH,0,Math.round(255*(i+.5f)/wide),0);
            for (int j=0;j<high;j++) {
                boolean on=i>3 && i<13 && j>0 && j<10 && star[j-1].charAt(i-4)=='#',edge=j==0 || j==high-1 || i==wide-1;
                glow=on?.30f:0;
                box(.022f+i*c,1.72f-(j+1)*c,-.010f,.022f+(i+1)*c,1.72f-j*c,.010f,SpaceScene.Sprite.WHITE_WOOL,on?0xffe9b8:edge?0xb98cff:0x6a45c8,PLAIN);
            }
        }
        glow=0;
        pose=null;
    }
    private void dish() {
        // It turns around the place that is repeated in title_space.vsh.
        final float x=6.35f,y=1.05f,z=-3.10f;
        stand(x,z,0);
        move(STILL,0,0,0);
        float g=height(x,z);
        for (int i=0;i<3;i++) {
            var keep=new Matrix4f(pose);
            pose.rotateY(i*2.0944f).translate(.30f,-.05f,0).rotateZ(.34f);
            box(-.03f,0,-.03f,.03f,.95f,.03f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
            pose=keep;
        }
        pose=null;
        box(x-.06f,g+.7f,z-.06f,x+.06f,y,z+.06f,SpaceScene.Sprite.IRON_BLOCK,0x7c8194,PLAIN);
        pose=new Matrix4f().translate(x,y+.12f,z).rotateX(-.70f);
        move(DISH,0,0,0);
        cube(0,0,0,.18f,.18f,.18f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        final float c=.10f;
        for (int k=-7;k<=7;k++) for (int i=-7;i<=7;i++) {
            float r=(float)Math.hypot(i,k)*c;
            if (r>.74f) continue;
            cube(i*c,k*c,.10f+.52f*r*r,c,c,.045f+.05f*r,SpaceScene.Sprite.WHITE_CONCRETE,r>.66f?CORAL:(i+k)%2==0?WHITE:0xdfe3ee,PLAIN);
        }
        cube(0,0,.38f,.03f,.03f,.56f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        glow=1;
        cube(0,0,.68f,.085f,.085f,.085f,SpaceScene.Sprite.WHITE_CONCRETE,CYAN,PLAIN);
        glow=0;
        pose=null;
        move(STILL,0,0,0);
    }
    private void panels() {
        move(STILL,0,0,0);
        for (int n=0;n<3;n++) {
            stand(-7.6f-1.5f*n,-3.0f+.9f*n,.35f);
            cube(0,.38f,0,.07f,.80f,.07f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
            pose.translate(0,.80f,0).rotateX(.75f);
            box(-.62f,-.025f,-.44f,.62f,.02f,.44f,SpaceScene.Sprite.IRON_BLOCK,0xc9cede,PLAIN);
            for (int i=0;i<6;i++) for (int k=0;k<4;k++) box(-.59f+i*.199f,.02f,-.41f+k*.208f,-.405f+i*.199f,.032f,-.216f+k*.208f,SpaceScene.Sprite.WHITE_CONCRETE,(i+k)%2==0?0x2f55b8:0x3a66cc,PLAIN);
        }
        pose=null;
    }
    /** What the rocket has brought. */
    private void boxes() {
        float[][] all={{5.15f,-4.1f,.42f,0,.2f},{5.62f,-4.0f,.34f,0,.7f},{5.22f,-4.12f,.30f,.42f,.5f},{-2.15f,-5.7f,.36f,0,.4f}};
        for (int i=0;i<all.length;i++) {
            var o=all[i];
            stand(o[0],o[1],o[4]);
            pose.translate(0,o[3]-.02f,0);
            float s=o[2],e=s*.5f+.012f;
            cube(0,s*.5f,0,s,s,s,SpaceScene.Sprite.WHITE_CONCRETE,i%2==0?0xe2e6f0:0xffc26a,PLAIN);
            for (int k=0;k<4;k++) cube((k%2==0?-1:1)*(s*.5f-.02f),s*.5f,(k<2?-1:1)*(s*.5f-.02f),.065f,s+.02f,.065f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
            box(-e,s*.42f,-e,e,s*.56f,e,SpaceScene.Sprite.WHITE_CONCRETE,CORAL,PLAIN);
            glow=.9f;
            cube(0,s*.74f,e,.10f,.035f,.012f,SpaceScene.Sprite.WHITE_CONCRETE,CYAN,PLAIN);
            glow=0;
        }
        pose=null;
    }
    private void mushrooms() {
        move(STILL,0,0,0);
        for (int g=0;g<MUSHROOMS.length;g++) for (int i=0;i<7;i++) {
            var o=MUSHROOMS[g];
            double a=i*2.39996+g,r=i==0?0:.18+.55*o[2]*Math.sqrt(chance(i,g,3));
            float tall=(i==0?.66f:.16f+.32f*chance(i,g,5))*o[2],w=tall*(i==0?.42f:.50f)+.03f,s=.022f+.045f*tall;
            stand(o[0]+(float)(r*Math.cos(a)),o[1]+(float)(r*Math.sin(a)),i);
            pose.rotateZ(.16f*(chance(i,g,7)-.5f));
            int cap=g%2==0?0x46e0d0:0xa678ff,top=g%2==0?0xa8fff2:0xdcc2ff;
            for (int k=0;k<4;k++) {
                glow=.12f+.10f*k;
                cube(.012f*(float)Math.sin(k+i),tall*(k+.5f)/4-.02f,0,s*2*(1-.12f*k),tall/4+.01f,s*2*(1-.12f*k),SpaceScene.Sprite.WHITE_CONCRETE,0xf0dcea,PLAIN);
            }
            for (int k=0;k<4;k++) {
                glow=.55f+.10f*k;
                round(0,tall+k*w*.17f-.02f,tall+(k+1)*w*.17f-.018f,0,w*(k==0?.92f:k==1?1:k==2?.76f:.42f),SpaceScene.Sprite.WHITE_CONCRETE,blend(cap,top,k/3.));
            }
            glow=.95f;
            for (int k=0;k<5 && w>.10f;k++) {
                double b=k*1.2566+i;
                cube(w*.72f*(float)Math.cos(b),tall+w*.36f,w*.72f*(float)Math.sin(b),w*.18f,w*.10f,w*.18f,SpaceScene.Sprite.WHITE_CONCRETE,0xffffff,PLAIN);
            }
            glow=0;
            if (i<3) glowing(0,tall+.05f,.1f,1.5f*o[2]*(i==0?1:.6f),cap,.34f);
        }
        pose=null;
    }
    /** Sharp stones of glass that stand together. */
    private void needles() {
        float[][] groups={{-5.55f,-3.0f,.95f},{5.2f,-6.3f,1.2f},{9.6f,-2.2f,1.1f},{-10.4f,-1.4f,1.3f},{.1f,-9.0f,1.0f}};
        for (int g=0;g<groups.length;g++) for (int i=0;i<7;i++) {
            var o=groups[g];
            float a=i*2.4f+g,r=i==0?0:(.18f+.26f*chance(i,g,91))*o[2],tall=(i==0?1.35f:.42f+.55f*chance(i,g,97))*o[2],w=(i==0?.12f:.065f+.040f*chance(i,g,101))*o[2];
            stand(o[0],o[1],.4f*g);
            pose.translate(r*(float)Math.cos(a),-.06f,r*(float)Math.sin(a)).rotateZ(-(float)Math.cos(a)*r*1.3f/o[2]).rotateX((float)Math.sin(a)*r*1.3f/o[2]).rotateY(a);
            move(STILL,0,0,0);
            for (int k=0;k<6;k++) {
                float u=k/6f,wide=w*(k<4?1-.05f*k:k==4?.58f:.26f);
                glow=.14f+.32f*u;
                box(-wide,tall*u,-wide*.88f,wide,tall*(k+1)/6f,wide*.88f,SpaceScene.Sprite.AMETHYST_BLOCK,g%2==0?blend(0xff8a5c,0xffd0a0,u):blend(0x54c8f0,0xb0f0ff,u),PLAIN);
            }
            if (i==0) glowing(0,tall*.45f,.1f,1.9f*o[2],g%2==0?0xff9a64:0x64d2ff,.16f);
        }
        glow=0;
        pose=null;
    }
    /** A small helper that hovers above the ground, see ROBOT in title_space.vsh for its places. */
    private void robot() {
        var white=SpaceScene.Sprite.WHITE_CONCRETE;
        pose=new Matrix4f().translate(-2.05f,.02f,.62f);
        move(ROBOT,0,0,0);
        for (int i=0;i<6;i++) {
            float r=i==0?.085f:i==1?.125f:i<4?.145f:i==4?.130f:.095f;
            round(0,.17f+i*.045f,.216f+i*.045f,0,r,white,i==2?CORAL:i%2==0?WHITE:0xdfe3ee);
        }
        cube(0,.445f,0,.075f,.05f,.075f,SpaceScene.Sprite.IRON_BLOCK,0x7c8194,PLAIN);
        glow=1;
        cube(0,.345f,.146f,.075f,.040f,.014f,white,CYAN,PLAIN);
        for (int i=0;i<3;i++) round(0,.125f-.030f*i,.147f-.030f*i,0,.062f-.014f*i,white,i==0?0xb8f4ff:i==1?CYAN:0x3aa8ff);
        glow=0;
        // The arms move for themselves.
        for (int side=-1;side<=1;side+=2) {
            move(ROBOT,0,side>0?1:2,0);
            cube(side*.175f,.335f,0,.050f,.075f,.070f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
            cube(side*.190f,.265f,.030f,.040f,.110f,.045f,white,WHITE,PLAIN);
            cube(side*.190f,.205f,.045f,.058f,.040f,.060f,white,CORAL,PLAIN);
        }
        // The head: a large dark face with two eyes.
        move(ROBOT,1,0,0);
        cube(0,.590f,0,.330f,.200f,.225f,white,WHITE,PLAIN);
        cube(0,.590f,0,.295f,.235f,.200f,white,0xf6f8fc,PLAIN);
        cube(0,.590f,.100f,.285f,.160f,.036f,white,0x1a1f33,PLAIN);
        for (int side=-1;side<=1;side+=2) {
            cube(side*.176f,.590f,0,.030f,.095f,.095f,white,CORAL,PLAIN);
            move(ROBOT,2,0,0);
            glow=1;
            cube(side*.066f,.590f,.121f,.044f,.072f,.010f,white,0x8af0ff,PLAIN);
            glow=0;
            move(ROBOT,1,0,0);
        }
        cube(.06f,.740f,0,.016f,.090f,.016f,SpaceScene.Sprite.IRON_BLOCK,GRAY,PLAIN);
        glow=1;
        cube(.06f,.795f,0,.038f,.038f,.038f,white,AMBER,PLAIN);
        glow=0;
        pose=null;
        move(STILL,0,0,0);
    }

    // ---- What is around it ----
    /** A world with seas, land, ice and clouds. */
    @Override void giant() {
        int cells=54;
        move(BALL,0,0,0);
        shell(EARTH_R,cells,false);
        move(BALL,1,0,0);
        shell(EARTH_R*1.018f,cells,true);
        move(STILL,0,0,0);
    }
    private void shell(float size,int cells,boolean cloud) {
        float c=size/cells;
        for (int j=-cells;j<=cells;j++) for (int k=-cells;k<=cells;k++) for (int i=-cells;i<=cells;i++) {
            if (i*i+j*j+k*k<(cells-3)*(cells-3) || !inside(i,j,k,cells)) continue;
            int rgb=-1;
            for (int f=0;f<6;f++) {
                var n=FACES[f];
                if (inside(i+n[0],j+n[1],k+n[2],cells)) continue;
                if (rgb==-1) rgb=cloud?weather(i/(double)cells,j/(double)cells,k/(double)cells):land(i/(double)cells,j/(double)cells,k/(double)cells,chance(i,j,k));
                if (rgb==-2) break;
                face(f,(i-.5f)*c,(j-.5f)*c,(k-.5f)*c,(i+.5f)*c,(j+.5f)*c,(k+.5f)*c,SpaceScene.Sprite.WHITE_CONCRETE_POWDER,rgb,WORLD,1,1/c);
            }
        }
    }
    /** The shader knows the sea by its blue, and puts lamps on what is more green than blue. */
    private static int land(double x,double y,double z,double grain) {
        double h=clouds(x*1.5+11,y*1.5+4,z*1.5+7)+.10*(clouds(x*6+3,y*6+8,z*6+1)-.5),cold=Math.abs(y)+.12*(clouds(x*5+2,y*5+6,z*5+9)-.5);
        if (cold>.86) return shaded(0xeaf2fa,.95+.08*grain);
        if (h<.505) {
            int rgb=blend(0x123f86,0x2f86c4,smooth(.36,.505,h));
            return shaded(h>.488?blend(rgb,0x5cc4d8,.55):rgb,.96+.07*grain);
        }
        double dry=clouds(x*2.6+31,y*2.6+17,z*2.6+23)-.35*Math.abs(Math.abs(y)-.32)+.05;
        int rgb=blend(0x3f8a44,0x6aa84e,clouds(x*8+5,y*8+5,z*8+5));
        rgb=blend(rgb,0xd8b878,smooth(.50,.60,dry));
        if (h<.517) rgb=0xe2cf9c;
        rgb=blend(rgb,0x8a7a60,smooth(.60,.68,h));
        return shaded(blend(rgb,0xdfe6e0,smooth(.72,.86,cold)*.8),.92+.14*grain);
    }
    private static int weather(double x,double y,double z) {
        // They are drawn out along the way in which the world turns, and wind around some places.
        double a=Math.atan2(z,x),w=1.1*Math.sin(y*7+2*Math.sin(a*2)),r=Math.sqrt(x*x+z*z),px=r*Math.cos(a+w*.25),pz=r*Math.sin(a+w*.25);
        double v=clouds(px*2.7+50,y*5.2+3,pz*2.7+50)+.22*(clouds(px*9+4,y*13+8,pz*9+2)-.5);
        return v<.560?-2:shaded(0xf4f6f8,.90+.12*smooth(.56,.68,v));
    }
    /** Rings, a long body, wings with cells for the sun. Its own middle is at the origin. */
    private void station() {
        pose=null;
        var white=SpaceScene.Sprite.WHITE_CONCRETE;
        var iron=SpaceScene.Sprite.IRON_BLOCK;
        move(STATION,0,0,0);
        for (int i=0;i<40;i++) {
            // The ring where people live.
            double a=i*Math.TAU/40;
            pose=new Matrix4f().rotateY((float)a).translate(2.7f,0,0);
            box(-.26f,-.20f,-.24f,.26f,.20f,.24f,white,i%5==0?0xb8bfd2:i%2==0?WHITE:0xdfe3ee,PLAIN);
            glow=.95f;
            if (i%5!=0) box(.24f,-.05f,-.12f,.275f,.05f,.12f,white,0xffdf9c,PLAIN);
            glow=0;
        }
        for (int i=0;i<4;i++) {
            pose=new Matrix4f().rotateY(i*1.5708f);
            box(.4f,-.09f,-.09f,2.5f,.09f,.09f,iron,GRAY,PLAIN);
        }
        pose=null;
        for (int i=0;i<14;i++) {
            float y=-1.75f+i*.25f,r=i<2?.30f:i>11?.28f:i==6 || i==7?.62f:.46f;
            round(0,y,y+.252f,0,r,white,i==5 || i==8?CORAL:i%2==0?WHITE:0xd3d8e6);
        }
        cube(0,2.15f,0,.07f,.8f,.07f,iron,GRAY,PLAIN);
        for (int side=-1;side<=1;side+=2) {
            box(side>0?.4f:-5.6f,-1.36f,-.05f,side>0?5.6f:-.4f,-1.26f,.05f,iron,0xc9cede,PLAIN);
            for (int p=0;p<2;p++) {
                float from=side*(1.5f+2.15f*p);
                for (int i=0;i<6;i++) for (int k=-1;k<=1;k+=2) for (int q=0;q<3;q++) {
                    float x=from+side*i*.31f,z=k*(.22f+q*.37f);
                    cube(x,-1.31f,z+k*.17f,.285f,.04f,.345f,white,(i+q)%2==0?0x2f55b8:0x4270d8,PLAIN);
                }
            }
        }
        glow=1;
        float[][] lamps={{0,2.6f,0},{5.7f,-1.31f,0},{-5.7f,-1.31f,0},{0,-1.9f,0},{0,.05f,.68f}};
        for (int i=0;i<lamps.length;i++) {
            move(STATION,0,i+1,0);
            cube(lamps[i][0],lamps[i][1],lamps[i][2],.17f,.17f,.17f,white,i==0 || i==3?0xff5a4a:i==4?AMBER:0x7affc8,PLAIN);
        }
        glow=0;
        move(STILL,0,0,0);
    }
}
