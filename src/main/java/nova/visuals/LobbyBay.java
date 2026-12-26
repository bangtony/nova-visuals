package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * The summer evening of the lobby: a bay between two wooded capes, with the sea behind the players. A fire burns between logs, a pier
 * with lamps goes out to the water, and a chain of paper lanterns hangs above the beach. The materials and the animals are the ones of
 * BeachScene, the place is another one. Its numbers are repeated in beach.glsl below BAY. The camera can go back to z=14 and look far to
 * the right, when something is open beside the players.
 */
final class LobbyBay extends BeachScene.Builder {
    /** The furthest place of the camera. */
    private static final float FAR=14;
    private static final int CORAL=0xff5b55,CREAM=0xfff4e0,SEA_GREEN=0x35c3c1,SUNNY=0xffc940,WOOD=0xd8b48a;

    LobbyBay(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override BeachScene.Builder build() {
        lights();
        fire();
        pier();
        lanterns();
        totem(-5.35f,-5.05f);
        hammock();
        toys();
        animals();
        palms();
        boats();
        rocks();
        forest();
        islands();
        Layers.part(data,at/(4*VERTEX),VERTEX);
        coast();
        sky();
        solid=at/(4*VERTEX);
        for (var h:halos) halo(h);
        return this;
    }

    // ---- The land, as in beach.glsl ----
    private static double join(double s,double r,double wide) {
        double k=Math.clamp(.5+.5*(r-s)/wide,0.,1.);
        return r*(1-k)+s*k-wide*k*(1-k);
    }
    /** Here it goes along x. */
    @Override double coast(double x) { return -6+.55*Math.sin(x*.23+.6)+.25*Math.sin(x*.61); }
    @Override double shore(double x,double z) {
        double s=join(coast(x)-z,(Math.hypot((x+25)/13.5,(z+24)/16)-1)*13.5,5);
        return join(s,(Math.hypot((x-27)/13,(z+35)/12)-1)*12,4);
    }
    @Override float sand(double x,double z) {
        double s=shore(x,z);
        if (s>0) return (float)(-.088-.075*s-.0035*s*s);
        double side=Math.max(0,Math.abs(x)-6.5),up=Math.max(0,-s-2);
        return (float)(-.088+.088*smooth(-s/2.4)+1.3*(1-Math.exp(-side*.14))*smooth(-s/4)+1.5*(1-Math.exp(-up*.2))*smooth((-z-9)/4)+.05*Math.sin(x*1.1+z*.7)*smooth((z-1.5)/2.5));
    }
    @Override boolean beside(float x,float z) { return Math.abs(x)>(FAR-z)*.88f+2.5f; }

    // ---- Light ----
    private static final float FIRE_X=-3.70f,FIRE_Z=-3.35f,PIER_X=4.45f,PIER_W=.80f,PIER_FROM=-2.70f,PIER_TO=-17.5f;
    /** The torches, repeated in title_breeze.vsh. */
    private static final float[][] TORCHES={{-6.4f,-1.9f},{3.05f,-2.75f}};
    /** Where the lamps of the pier stand. */
    private static final float[] POSTS={-3.6f,-7.2f,-10.8f,-14.4f,-17.2f};
    private static final float DECK=.34f;
    @Override void lights() {
        lamps.add(new Lamp(FIRE_X,.55f,FIRE_Z,1.9f,1.75f));
        for (var t:TORCHES) lamps.add(new Lamp(t[0],sand(t[0],t[1])+1.55f,t[1],1.0f,1.9f));
        for (int i=0;i<POSTS.length;i++) lamps.add(new Lamp(post(i),DECK+1.05f,POSTS[i],.85f,1.25f));
        for (int i=0;i<LANTERNS;i+=3) {
            var p=hang(i/(LANTERNS-1f));
            lamps.add(new Lamp(p[0],p[1]-.2f,p[2],.38f,1.5f));
        }
    }
    /** On both sides in turn. */
    private static float post(int i) { return PIER_X+(i%2==0?-1:1)*(PIER_W-.08f); }

    // ---- The fire ----
    private void fire() {
        still();
        float y=sand(FIRE_X,FIRE_Z);
        for (int i=0;i<11;i++) {
            // A ring of stones, none like the other.
            double a=i*Math.TAU/11+.2;
            float r=.52f+.04f*chance(i,1,5),s=.15f+.06f*chance(i,2,5),x=FIRE_X+r*(float)Math.cos(a),z=FIRE_Z+r*.86f*(float)Math.sin(a);
            int rgb=shaded(0xb9aba0,.75+.35*chance(i,3,5));
            cube(x,y+s*.32f,z,s*1.25f,s*.9f,s,BeachScene.Sprite.STONE,rgb,PLAIN);
            cube(x+.02f,y+s*.62f,z,s*.8f,s*.5f,s*.75f,BeachScene.Sprite.STONE,shaded(rgb,1.1),PLAIN);
        }
        // Wood that lies crosswise, black where it has burned, and embers below.
        for (int layer=0;layer<3;layer++) for (int k=-1;k<=1;k+=2) {
            float w=.36f-.05f*layer,h=y+.05f+layer*.085f,o=k*(.15f-.025f*layer);
            int rgb=blend(0x8a5e3e,0x35241e,.35+.25*layer);
            if (layer%2==0) box(FIRE_X-w,h,FIRE_Z+o-.045f,FIRE_X+w,h+.085f,FIRE_Z+o+.045f,BeachScene.Sprite.OAK_LOG,rgb,PLAIN,1,1);
            else box(FIRE_X+o-.045f,h,FIRE_Z-w,FIRE_X+o+.045f,h+.085f,FIRE_Z+w,BeachScene.Sprite.OAK_LOG,rgb,PLAIN,1,1);
        }
        for (int i=0;i<14;i++) {
            double a=chance(i,7,3)*Math.TAU;
            float r=.24f*(float)Math.sqrt(chance(i,8,3)),s=.05f+.05f*chance(i,9,3);
            cube(FIRE_X+r*(float)Math.cos(a),y+.05f+.02f*(i%4),FIRE_Z+r*(float)Math.sin(a),s,s*.7f,s,BeachScene.Sprite.GLOWSTONE,i%3==0?0xffb04a:0xff6a2a,LAMP);
        }
        glow(FIRE_X,y+.42f,FIRE_Z+.2f,4.4f,0xff8c36,.80f);
        glow(FIRE_X,y+.30f,FIRE_Z+.25f,1.7f,0xffb45a,.75f);
        // Two logs to sit on.
        log(FIRE_X-.10f,-4.62f,1.05f,true,1);
        log(-5.05f,-3.10f,.80f,false,2);
        guitar(-2.92f,-4.40f);
        // A blanket over the log, and a basket.
        box(-4.55f,y+.36f,-4.86f,-3.95f,y+.40f,-4.36f,BeachScene.Sprite.WHITE_WOOL,SEA_GREEN,PLAIN,1,1);
        for (int i=0;i<4;i++) box(-4.53f+i*.15f,y+.375f,-4.865f,-4.47f+i*.15f,y+.405f,-4.355f,BeachScene.Sprite.WHITE_WOOL,CREAM,PLAIN,1,1);
        box(-4.55f,y+.05f,-4.37f,-3.95f,y+.38f,-4.33f,BeachScene.Sprite.WHITE_WOOL,shaded(SEA_GREEN,.95),PLAIN,1,1);
        // Torches of bamboo. Their flames are in title_breeze.vsh.
        for (var t:TORCHES) {
            float g=sand(t[0],t[1]);
            box(t[0]-.035f,g-.1f,t[1]-.035f,t[0]+.035f,g+1.25f,t[1]+.035f,BeachScene.Sprite.BAMBOO_PLANKS,0xffe2a0,PLAIN,1,1);
            for (int i=0;i<3;i++) cube(t[0],g+.35f+i*.33f,t[1],.085f,.03f,.085f,BeachScene.Sprite.BAMBOO_PLANKS,0xb98d4c,PLAIN);
            cube(t[0],g+1.30f,t[1],.15f,.17f,.15f,BeachScene.Sprite.SPRUCE_PLANKS,0xb98552,PLAIN);
            cube(t[0],g+1.43f,t[1],.11f,.05f,.11f,BeachScene.Sprite.GLOWSTONE,0xffa050,LAMP);
            glow(t[0],g+1.60f,t[1]+.1f,2.5f,0xff9a40,.75f);
        }
    }
    /** A trunk that lies on the ground: three boxes in each other make it round. */
    private void log(float x,float z,float half,boolean across,int seed) {
        float y=sand(x,z)-.03f,r=.20f;
        int bark=shaded(0xc6a486,.85+.1*seed);
        for (int k=0;k<3;k++) {
            float h=k==0?r:k==1?r*.92f:r*.70f,w=k==0?r*.70f:k==1?r*.92f:r,l=half-.012f*k;
            if (across) box(x-l,y+r-h,z-w,x+l,y+r+h,z+w,BeachScene.Sprite.OAK_LOG,bark,PLAIN,1,1);
            else box(x-w,y+r-h,z-l,x+w,y+r+h,z+l,BeachScene.Sprite.OAK_LOG,bark,PLAIN,1,1);
        }
        // The pale wood at its ends.
        for (int side=-1;side<=1;side+=2) {
            if (across) cube(x+side*half,y+r,z,.02f,r*1.35f,r*1.35f,BeachScene.Sprite.STRIPPED_OAK_LOG,0xf0d6a8,PLAIN);
            else cube(x,y+r,z+side*half,r*1.35f,r*1.35f,.02f,BeachScene.Sprite.STRIPPED_OAK_LOG,0xf0d6a8,PLAIN);
        }
    }
    /** It leans against the log. */
    private void guitar(float x,float z) {
        float y=sand(x,z),c=.034f;
        for (int j=0;j<16;j++) {
            // Two round parts, the upper one is smaller.
            float t=j/15f,w=.02f+Math.max(.185f*(float)Math.sqrt(Math.max(0,1-Math.pow((t-.30)/.32,2))),.140f*(float)Math.sqrt(Math.max(0,1-Math.pow((t-.76)/.26,2))));
            float back=z-j*c*.22f;
            box(x-w,y+j*c,back-.05f,x+w,y+(j+1)*c+.002f,back+.05f,BeachScene.Sprite.SPRUCE_PLANKS,0xb5703a,PLAIN,1,1);
            box(x-w*.90f,y+j*c,back+.04f,x+w*.90f,y+(j+1)*c+.002f,back+.056f,BeachScene.Sprite.OAK_PLANKS,0xffc67c,PLAIN,1,1);
            if (t>.42f && t<.62f) box(x-.045f,y+j*c,back+.05f,x+.045f,y+(j+1)*c,back+.062f,BeachScene.Sprite.WHITE_CONCRETE,0x2a1c18,PLAIN,1,1);
        }
        for (int j=16;j<34;j++) {
            float back=z-j*c*.22f,w=j>30?.050f:.028f;
            box(x-w,y+j*c,back,x+w,y+(j+1)*c+.002f,back+.058f,BeachScene.Sprite.SPRUCE_PLANKS,j>30?0x6a4028:j%3==0?0xd8b98a:0x7c4c2e,PLAIN,1,1);
        }
    }

    // ---- The pier ----
    private void pier() {
        still();
        int n=0;
        for (float z=PIER_FROM;z>PIER_TO;z-=.30f,n++) {
            // Each board is a little different.
            float out=.05f*(chance(n,1,9)-.5f),y=DECK+.012f*(chance(n,2,9)-.5f);
            box(PIER_X-PIER_W+out,y-.07f,z-.285f,PIER_X+PIER_W+out,y,z,BeachScene.Sprite.OAK_PLANKS,shaded(blend(WOOD,0xb79a80,chance(n,3,9)),.86+.24*chance(n,4,9)),PLAIN,1,1);
        }
        // A step, and a wider place at the end.
        box(PIER_X-.55f,sand(PIER_X,-2.4f)-.05f,-2.68f,PIER_X+.55f,.16f,-2.36f,BeachScene.Sprite.SPRUCE_PLANKS,WOOD,PLAIN,1,1);
        for (int i=0;i<9;i++) box(PIER_X-1.55f,DECK-.07f,PIER_TO-.285f-i*.30f,PIER_X+1.55f,DECK+.010f*(i%3),PIER_TO-i*.30f,BeachScene.Sprite.OAK_PLANKS,shaded(WOOD,.86+.22*chance(i,5,9)),PLAIN,1,1);
        for (int side=-1;side<=1;side+=2) {
            box(PIER_X+side*(PIER_W-.10f)-.05f,DECK-.20f,PIER_TO,PIER_X+side*(PIER_W-.10f)+.05f,DECK-.07f,PIER_FROM,BeachScene.Sprite.SPRUCE_PLANKS,0xa07b58,PLAIN,.8f,1);
            for (float z=-3.6f;z>PIER_TO;z-=1.8f) pile(PIER_X+side*(PIER_W-.08f),z,DECK+.16f);
        }
        for (int i=0;i<POSTS.length;i++) {
            // A lamp on a high post: a cage with light in it.
            float x=post(i),z=POSTS[i];
            pile(x,z,DECK+.92f);
            box(x-.10f,DECK+.92f,z-.10f,x+.10f,DECK+.95f,z+.10f,BeachScene.Sprite.SPRUCE_PLANKS,0x5b4030,PLAIN,1,1);
            box(x-.10f,DECK+1.17f,z-.10f,x+.10f,DECK+1.21f,z+.10f,BeachScene.Sprite.SPRUCE_PLANKS,0x5b4030,PLAIN,1,1);
            for (int k=0;k<4;k++) cube(x+(k%2==0?-.082f:.082f),DECK+1.06f,z+(k<2?-.082f:.082f),.024f,.24f,.024f,BeachScene.Sprite.SPRUCE_PLANKS,0x5b4030,PLAIN);
            cube(x,DECK+1.06f,z,.13f,.20f,.13f,BeachScene.Sprite.GLOWSTONE,0xffb85c,LAMP);
            glow(x,DECK+1.06f,z+.12f,1.9f,0xffa148,.72f);
        }
        // A rope between the posts on the right, and the one that holds the boat.
        for (int i=1;i+2<POSTS.length;i+=2) rope(post(i),DECK+.75f,POSTS[i],post(i+2),DECK+.75f,POSTS[i+2],.34f,30);
        rope(PIER_X-PIER_W+.08f,DECK+.10f,-9.0f,2.75f,.25f,-9.7f,.18f,12);
        for (int i=0;i<3;i++) {
            // Somebody has left a bucket, and two fish hang over it.
            float r=.115f-.010f*i;
            box(PIER_X+.42f-r,DECK+.075f*i,-5.9f-r,PIER_X+.42f+r,DECK+.075f*(i+1),-5.9f+r,BeachScene.Sprite.WHITE_CONCRETE,i==1?0x7fa7bf:0x6a93ad,PLAIN,1,1);
        }
    }
    private void pile(float x,float z,float top) {
        float foot=Math.min(-.2f,sand(x,z)-.1f),w=.075f;
        box(x-w,foot,z-w*.7f,x+w,top,z+w*.7f,BeachScene.Sprite.STRIPPED_OAK_LOG,0xa98a6c,PLAIN,1,1);
        box(x-w*.7f,foot,z-w,x+w*.7f,top-.004f,z+w,BeachScene.Sprite.STRIPPED_OAK_LOG,0xa08266,PLAIN,1,1);
    }
    /** It hangs lower in the middle. */
    private void rope(float ax,float ay,float az,float bx,float by,float bz,float sag,int parts) {
        for (int i=0;i<parts;i++) {
            float t=(i+.5f)/parts,x=ax+(bx-ax)*t,y=ay+(by-ay)*t-sag*4*t*(1-t),z=az+(bz-az)*t;
            float w=Math.abs(bx-ax)/parts,d=Math.abs(bz-az)/parts,h=Math.abs((by-ay)/parts-sag*4*(1-2*t)/parts);
            cube(x,y,z,w+.026f,h+.026f,d+.026f,BeachScene.Sprite.WHITE_WOOL,i%2==0?0xc9a978:0xb39468,PLAIN);
        }
    }

    // ---- The lanterns ----
    private static final int LANTERNS=22;
    private static final float[][] HOLD={{-4.95f,3.55f,-5.0f},{-1.1f,3.55f,-5.6f},{3.70f,3.45f,-5.4f},{6.65f,3.85f,-5.7f}};
    /** Where the chain is, from its left end at 0 to the right one at 1. */
    private static float[] hang(float t) {
        float u=Math.min(t*(HOLD.length-1),HOLD.length-1.001f);
        int i=(int)u;
        float f=u-i;
        var a=HOLD[i];
        var b=HOLD[i+1];
        return new float[]{a[0]+(b[0]-a[0])*f,a[1]+(b[1]-a[1])*f-.55f*4*f*(1-f),a[2]+(b[2]-a[2])*f};
    }
    /** Paper in many colors above the beach. The chain swings a little, most of all in the middle between two posts. */
    private void lanterns() {
        for (int i=1;i<3;i++) {
            var p=HOLD[i];
            still();
            float y=Math.min(-.1f,sand(p[0],p[2]));
            box(p[0]-.045f,y,p[2]-.045f,p[0]+.045f,p[1]+.10f,p[2]+.045f,BeachScene.Sprite.BAMBOO_PLANKS,0xffe2a0,PLAIN,1,1);
            for (int k=0;k<6;k++) cube(p[0],.45f+k*.55f,p[2],.105f,.030f,.105f,BeachScene.Sprite.BAMBOO_PLANKS,0xb98d4c,PLAIN);
            // A streamer at the top.
            for (int k=0;k<6;k++) {
                move(CLOTH,i*60,20+k*30,0);
                box(p[0]+.045f+k*.075f,p[1]-.10f+.012f*k,p[2]-.006f,p[0]+.122f+k*.075f,p[1]+.09f-.016f*k,p[2]+.006f,BeachScene.Sprite.WHITE_WOOL,k%2==0?i==1?CORAL:SUNNY:CREAM,PLAIN,1,1);
            }
        }
        int parts=132;
        for (int i=0;i<parts;i++) {
            float[] a=hang(i/(float)parts),b=hang((i+1f)/parts);
            sway(i/(float)parts);
            cube((a[0]+b[0])*.5f,(a[1]+b[1])*.5f,(a[2]+b[2])*.5f,Math.abs(b[0]-a[0])+.012f,Math.abs(b[1]-a[1])+.016f,.016f,BeachScene.Sprite.SPRUCE_PLANKS,0x5a4636,PLAIN);
        }
        int[] colors={CORAL,0xffb347,SEA_GREEN,0xff7fa5,SUNNY,0x8f7bff};
        for (int i=0;i<LANTERNS;i++) {
            float t=(i+.5f)/LANTERNS;
            var p=hang(t);
            int rgb=colors[i%colors.length];
            sway(t);
            float x=p[0],y=p[1]-.17f,z=p[2],s=i%3==1?.105f:.135f;
            cube(x,p[1]-.03f,z,.014f,.07f,.014f,BeachScene.Sprite.SPRUCE_PLANKS,0x5a4636,PLAIN);
            // Round: narrow above and below.
            cube(x,y,z,s*1.55f,s*1.10f,s*1.55f,BeachScene.Sprite.WHITE_WOOL,rgb,LAMP);
            cube(x,y,z,s*1.80f,s*.66f,s*1.25f,BeachScene.Sprite.WHITE_WOOL,shaded(rgb,1.04),LAMP);
            cube(x,y,z,s*1.25f,s*.66f,s*1.80f,BeachScene.Sprite.WHITE_WOOL,shaded(rgb,1.04),LAMP);
            cube(x,y,z,s*1.05f,s*1.55f,s*1.05f,BeachScene.Sprite.WHITE_WOOL,shaded(rgb,.92),LAMP);
            cube(x,y+s*.84f,z,s*.7f,.022f,s*.7f,BeachScene.Sprite.SPRUCE_PLANKS,0x6a4a34,PLAIN);
            glow(x,y,z+.12f,1.15f,rgb,.62f);
        }
        still();
    }
    private void sway(float t) {
        float u=t*(HOLD.length-1),f=u-(int)u;
        move(HANG,(int)u*70,Math.round(255*.36f*(float)Math.sin(Math.PI*f)),0);
    }

    // ---- What stands around ----
    /** Three faces on each other, cut out of one trunk. */
    private void totem(float x,float z) {
        still();
        float y=sand(x,z)-.05f;
        int[] tones={0xb98a5c,0xa87546,0xc79a68};
        for (int k=0;k<3;k++) {
            float b=y+k*.56f,w=.27f-.022f*k;
            int rgb=tones[k];
            box(x-w,b,z-w*.8f,x+w,b+.52f,z+w*.8f,BeachScene.Sprite.STRIPPED_OAK_LOG,rgb,PLAIN,1,1);
            box(x-w*1.07f,b+.50f,z-w*.88f,x+w*1.07f,b+.56f,z+w*.88f,BeachScene.Sprite.SPRUCE_PLANKS,shaded(rgb,.72),PLAIN,1,1);
            float f=z+w*.8f;
            box(x-w*.88f,b+.385f,f,x+w*.88f,b+.445f,f+.055f,BeachScene.Sprite.SPRUCE_PLANKS,shaded(rgb,.62),PLAIN,1,1);
            for (int side=-1;side<=1;side+=2) {
                cube(x+side*w*.46f,b+.320f,f+.012f,.135f,.095f,.03f,CREAM);
                cube(x+side*w*.46f,b+.315f,f+.026f,.060f,.060f,.02f,k==1?0x2a9c98:0x2a1c18);
                if (k==1) for (int i=0;i<4;i++) box(x+side*(w+.02f+i*.11f)-.06f,b+.13f+i*.055f,z-.04f,x+side*(w+.02f+i*.11f)+.06f,b+.40f+i*.045f,z+.04f,BeachScene.Sprite.OAK_PLANKS,i%2==0?CORAL:SUNNY,PLAIN,1,1);
            }
            cube(x,b+.235f,f+.03f,.085f,.15f,.07f,BeachScene.Sprite.STRIPPED_OAK_LOG,shaded(rgb,1.12),PLAIN);
            box(x-w*.66f,b+.050f,f,x+w*.66f,b+.150f,f+.018f,BeachScene.Sprite.WHITE_CONCRETE,0x35201a,PLAIN,1,1);
            for (int i=0;i<6;i++) if (k!=2 || i%2==0) cube(x-w*.52f+i*w*.208f,b+(i%2==0?.122f:.078f),f+.018f,.040f,.045f,.022f,CREAM);
        }
        // Feathers on its head.
        for (int i=-2;i<=2;i++) for (int k=0;k<4;k++) cube(x+i*.085f*(1+k*.22f),y+1.72f+k*.085f-Math.abs(i)*.035f,z,.062f,.088f,.03f,BeachScene.Sprite.WHITE_WOOL,k==3?CREAM:i%2==0?SEA_GREEN:CORAL,PLAIN);
    }
    /** Between two palms on the right. */
    private void hammock() {
        still();
        float ax=7.05f,az=-4.55f,bx=9.55f,bz=-5.25f,y=sand(8.3,-4.9)+1.45f;
        int parts=20;
        for (int i=0;i<parts;i++) {
            float t=(i+.5f)/parts,x=ax+(bx-ax)*t,z=az+(bz-az)*t,h=y-.75f*4*t*(1-t),w=t<.12f || t>.88f?.03f:.36f*(float)Math.pow(Math.sin(Math.PI*Math.clamp((t-.08)/.84,0.,1.)),.5);
            move(HANG,40,Math.round(255*.40f*(float)Math.sin(Math.PI*t)),0);
            float d=(bx-ax)/parts,slope=Math.abs(.75f*4*(1-2*t)/parts);
            if (w<.05f) {
                cube(x,h,z,d+.02f,slope+.02f,.03f,BeachScene.Sprite.WHITE_WOOL,0xd9bd8a,PLAIN);
                continue;
            }
            int rgb=i%4==0?CREAM:i%4==2?SUNNY:CORAL;
            // The cloth is lower in its middle.
            for (int k=-2;k<=2;k++) cube(x,h-.10f+.035f*k*k,z+k*w*.44f,d+.012f,slope+.022f,w*.46f,BeachScene.Sprite.WHITE_WOOL,rgb,SAIL);
        }
        still();
    }
    private void toys() {
        still();
        // Boards for the waves, stuck into the sand at the water.
        board(1.92f,-4.55f,1.90f,.035f,0xff7a4a,CREAM,0x2fc4c8);
        board(2.42f,-4.75f,1.72f,-.025f,0x8f7bff,SUNNY,CREAM);
        board(6.35f,-3.55f,1.80f,.05f,0x2fc4c8,CREAM,CORAL);
        // The ball of the wind.
        move(BALL,0,0,0);
        final float r=.21f,p=.042f;
        for (int k=-5;k<=5;k++) for (int j=-5;j<=5;j++) for (int i=-5;i<=5;i++) {
            double d=Math.sqrt(i*i+j*j+k*k)*p;
            if (d>r || d<r-.062f) continue;
            int part=(int)Math.floor((Math.atan2(j,i)/Math.TAU+1)*6)%6;
            cube(i*p,j*p,k*p,p,p,p,Math.abs(k)>4?0xffffff:new int[]{SUNNY,0xffffff,0xff7fa5,0xffffff,SEA_GREEN,0xffffff}[part]);
        }
        still();
        star(-2.35f,-1.95f,.14f,0xff8a3c,.3f);
        star(2.15f,1.15f,.12f,0xff6a5a,1.1f);
        star(-3.05f,2.05f,.13f,0xffa552,2.0f);
        for (int i=0;i<46;i++) {
            float x=-9+18*chance(i,1,31),z=-4.6f+11*chance(i,2,31),y=sand(x,z);
            if (Math.hypot(x-FIRE_X,z-FIRE_Z)<1.5) continue;
            int rgb=new int[]{0xfff1e2,0xffc9b0,0xf6a6a0,0xe9dcc8}[i%4];
            float s=.030f+.022f*chance(i,3,31);
            cube(x,y+s*.35f,z,s*1.6f,s*.8f,s*1.2f,rgb);
            cube(x,y+s*.75f,z,s,s*.6f,s*.8f,shaded(rgb,.92));
        }
        for (float[] q:new float[][]{{-6.1f,-3.7f},{-5.75f,-3.45f},{7.4f,-3.3f},{8.9f,-3.9f}}) {
            // Coconuts below the palms.
            float y=sand(q[0],q[1])+.09f;
            cube(q[0],y,q[1],.22f,.17f,.17f,BeachScene.Sprite.WHITE_WOOL,0x7a5432,PLAIN);
            cube(q[0],y,q[1],.17f,.22f,.17f,BeachScene.Sprite.WHITE_WOOL,0x7a5432,PLAIN);
            cube(q[0],y,q[1],.17f,.17f,.22f,BeachScene.Sprite.WHITE_WOOL,0x7a5432,PLAIN);
        }
    }

    // ---- Plants ----
    @Override void palms() {
        // They frame the picture: two on the left at the fire, two on the right that hold the hammock.
        palm(-6.7f,-4.6f,-5.0f,4.05f,-5.1f,2.7f,.5f,0,2);
        palm(-8.3f,-2.9f,-7.2f,5.3f,-3.7f,2.9f,2.1f,50,2);
        palm(7.0f,-4.6f,6.35f,4.75f,-5.6f,2.8f,3.2f,100,2);
        palm(9.7f,-5.3f,10.7f,5.7f,-5.8f,2.9f,4.6f,150,2);
        // Further away, for the times when the camera goes back or looks to the right.
        palm(-11.2f,-.8f,-9.9f,5.6f,-1.6f,2.9f,1.3f,33,1);
        palm(12.6f,-1.9f,11.6f,5.2f,-2.8f,2.8f,5.2f,66,1);
        palm(14.8f,-6.6f,13.2f,6.1f,-7.0f,2.9f,.2f,99,1);
        for (int i=0;i<16;i++) {
            // Along the water of both capes they lean over it.
            boolean left=i<10;
            double a=left?.55-.17*i:Math.PI-.40+.26*(i-10);
            float x=(float)(left?-25+11.6*Math.cos(a):27+11.2*Math.cos(a)),z=(float)(left?-24+13.8*Math.sin(a):-35+10.4*Math.sin(a));
            if (shore(x,z)>-.6) continue;
            palm(x,z,x+(left?1:-1)*(1.0f+1.8f*chance(i,3,1)),sand(x,z)+3.6f+2.4f*chance(i,4,1),z+1.2f*(chance(i,5,1)-.3f),2.6f+.5f*chance(i,6,1),i*1.7f,i*31,z>-24?1:0);
        }
        for (int i=0;i<16;i++) {
            // And they stand above the forest.
            boolean left=i<10;
            float x=left?-17-20*chance(i,8,1):21+16*chance(i,8,1),z=left?-18-14*chance(i,7,1):-29-12*chance(i,7,1);
            float y=canopy(x,z);
            if (y<0) continue;
            palm(x,z,x+1.4f*(chance(i,9,1)-.35f),y+1.8f+1.6f*chance(i,10,1),z,2.5f,i*2.3f,i*43,0);
        }
    }
    @Override float canopy(float x,float z) {
        double s=shore(x,z);
        if (s>-1.4) return -9;
        // On the capes everywhere, on the beach only at its sides.
        double in=Math.min(-s-1.8,z<-10.5?99:x<0?-x-10.2+.25*z:x-13.2)+.8*Math.sin(x*.9+z*.4)+.5*Math.sin(z*1.7);
        if (in<=0) return -9;
        double best=0;
        int cx=(int)Math.floor(x/2.5),cz=(int)Math.floor(z/2.5);
        for (int j=-1;j<=1;j++) for (int i=-1;i<=1;i++) {
            double px=(cx+i+.2+.6*chance(cx+i,cz+j,1))*2.5,pz=(cz+j+.2+.6*chance(cx+i,cz+j,2))*2.5,r=1.25+.7*chance(cx+i,cz+j,3),d=1-(Math.pow(x-px,2)+Math.pow(z-pz,2))/(r*r);
            if (d>0) best=Math.max(best,Math.sqrt(d)*r*.95+.9*chance(cx+i,cz+j,4));
        }
        double hill=8.5*Math.exp(-Math.pow((x+27)/8.5,2)-Math.pow((z+27)/8.5,2))+5*Math.exp(-Math.pow((x-29)/8,2)-Math.pow((z+37)/7,2));
        return (float)(sand(x,z)+Math.min(1,.35+in/2.6)*(.9+best)+hill*smooth(in/7));
    }
    @Override void forest() {
        field(-32,-8,-26,5,.25f);
        field(12,30,-22,5,.25f);
        near=at/(4*VERTEX);
        field(-44,-8,-42,-26,.5f);
        field(12,46,-50,-22,.5f);
    }

    // ---- Stones and islands ----
    @Override void rocks() {
        still();
        rock(-5.9f,-5.95f,.62f,.44f,.50f,.125f,3);
        rock(-6.9f,-6.5f,.80f,.66f,.62f,.125f,4);
        rock(6.1f,-6.6f,.60f,.42f,.50f,.125f,5);
        rock(2.95f,-5.55f,.30f,.20f,.24f,.0625f,2);
        rock(-9.6f,1.0f,.60f,.44f,.50f,.125f,6);
        rock(10.2f,.6f,.52f,.36f,.44f,.125f,7);
        for (int i=0;i<34;i++) {
            // Where the capes meet the open sea.
            boolean left=i<20;
            double a=left?.50-.115*i:Math.PI-.55+.16*(i-20);
            float o=.3f+1.6f*chance(i,1,21),r=.6f+1.2f*chance(i,2,21),x=(float)(left?-25+(13.0+o)*Math.cos(a):27+(12.6+o)*Math.cos(a)),z=(float)(left?-24+(15.5+o)*Math.sin(a):-35+(11.6+o)*Math.sin(a));
            rock(x,z,r*1.25f,r*.85f,r,.25f,10+i);
        }
    }
    private static final float[][] ISLES={{-16,-122,15,7,13},{-31,-128,11,5,6},{20,-126,9,4,5},{49,-112,20,8,10},{76,-124,14,6,7}};
    @Override float[][] isles() { return ISLES; }

    // ---- Sand and sea ----
    /** Rows close together from the camera to the place where the waves break, then further and further apart up to the horizon. */
    @Override void coast() {
        final int close=164,away=126,rows=close+away,across=240;
        float[] deep=new float[rows+1];
        for (int j=0;j<=rows;j++) deep[j]=j<=close?9-.11f*j:deep[j-1]-(float)(.11*Math.pow(1.045,j-close));
        float[][] lamp=new float[rows+1][across+1];
        for (int j=0;j<=rows;j++) for (int i=0;i<=across;i++) {
            float x=spread(i,across,deep[j]),z=deep[j];
            lamp[j][i]=z>-30?lamp(x,sand(x,z),z,0,1,0):0;
        }
        for (int j=0;j<rows;j++) for (int i=0;i<across;i++) for (int k=0;k<4;k++) {
            int r=j+(k==1 || k==2?0:1),c=i+(k>1?1:0);
            vertex(spread(c,across,deep[r]),0,deep[r],0,0,PURE,1,1,lamp[r][c],SHORE,0);
        }
    }
    private static float spread(int i,int across,float z) { return (i/(float)across*2-1)*(.88f*(FAR+2.4f-z)+2); }
}
