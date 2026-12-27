package nova.visuals;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;

/**
 * The test room of the kill effects: a wide floor of grey fields below a bright sky, large plain blocks around it, and blue cubes that stand
 * still. The lines of the floor light up with the hits, see TEST in arena.glsl.
 */
final class KillRoom extends KillArena {
    static final int GRID=15;
    /** How wide a field is. */
    private static final float FIELD=1.2f;
    private static final int FLOOR=0xa8a19a,LIGHT=0x9d968f,DARK=0x77716d,BLUE=0x0a5cd0;

    KillRoom(TextureAtlasSprite[] sprites) { super(sprites); }

    @Override void lights() {}
    @Override void casters() {
        glow=0;
        // The great block behind them on the left, and what stands around.
        block(-13.6f,0,-13.2f,-6.0f,1.9f,-6.2f,DARK);
        block(-13.6f,1.9f,-13.2f,-10.2f,3.3f,-9.4f,LIGHT);
        pose=new Matrix4f().translate(2.6f,0,-11.2f).rotateY(-.16f);
        prism(capsule(4.3f,1.45f),0,1.75f,DARK);
        pose=new Matrix4f().translate(9.3f,0,-4.4f);
        prism(capsule(0,1.75f),0,2.5f,DARK);
        pose=new Matrix4f().translate(9.3f,0,-4.4f);
        prism(capsule(0,.95f),2.5f,3.0f,LIGHT);
        pose=null;
        // A way up behind the camera.
        for (int i=0;i<7;i++) block(-3.6f+0,.0f,9.6f+i*.42f,3.6f,.26f*(i+1),10.02f+i*.42f+(i==6?2.6f:0),i%2==0?LIGHT:DARK);
        block(-11.8f,0,3.4f,-9.0f,1.2f,8.2f,LIGHT);
        block(9.4f,0,4.2f,11.8f,2.9f,6.6f,DARK);
        cubes();
    }
    private void cubes() {
        cube(-2.75f,.56f,-3.15f,1.12f,.32f);
        cube(4.55f,.40f,-2.55f,.80f,-.38f);
        cube(5.25f,.31f,-3.55f,.62f,.62f);
        cube(-10.1f,.36f,.55f,.72f,.95f);
        cube(-7.6f,2.40f,-7.5f,1.0f,.20f);
        cube(3.5f,2.25f,-11.4f,1.0f,.55f);
        cube(.6f,.45f,-7.6f,.90f,-.18f);
        cube(7.2f,.42f,6.8f,.84f,.40f);
        cube(-6.6f,.52f,8.2f,1.04f,-.30f);
        cube(-10.4f,1.70f,5.6f,1.0f,.12f);
        cube(1.4f,2.32f,13.2f,1.0f,.24f);
    }
    @Override void rest() {
        glow=0;
        move(STILL,0,0,0);
        pose=null;
        grid(new float[][]{{-120,0,-120},{-120,0,120},{120,0,120},{120,0,-120}},0,1,0,FLOOR,1,1);
        // The walls of the place, with openings, and towers behind them.
        block(-31,0,-27,-7,4.8f,-25,LIGHT);
        block(-3,0,-27,14,3.6f,-25,DARK);
        block(18,0,-27,31,6.0f,-24,LIGHT);
        block(-31,0,-25,-29,4.8f,9,DARK);
        block(29,0,-24,31,4.8f,16,LIGHT);
        block(-31,0,14,-28,6.2f,28,LIGHT);
        block(-24,0,26,10,4.2f,28,DARK);
        block(15,0,25,31,5.4f,28,LIGHT);
        block(-19,0,-22,-14.6f,7.2f,-17.6f,LIGHT);
        block(13.5f,0,-20,18.5f,3.4f,-13.2f,DARK);
        block(13.5f,3.4f,-20,16.0f,6.6f,-16.6f,LIGHT);
        block(17,0,3,22,2.2f,12,LIGHT);
        block(-23,0,-4,-18,2.6f,4,DARK);
        block(-20,0,13,-14,3.4f,19,LIGHT);
        float[][] far={{-62,-70,13,17},{-24,-84,16,11},{9,-74,12,22},{40,-66,15,14},{74,-30,14,19},{-80,-20,18,12},{70,30,17,13},{-70,38,15,21},{-22,80,18,14},{30,76,14,18}};
        for (var f:far) block(f[0]-f[2]*.5f,0,f[1]-f[2]*.5f,f[0]+f[2]*.5f,f[3],f[1]+f[2]*.5f,f[3]>15?DARK:LIGHT);
        pose=new Matrix4f().translate(-6.5f,0,-20.5f);
        prism(capsule(0,1.6f),0,6.2f,LIGHT);
        pose=null;
        heaven();
    }
    @Override void glows() {}

    /** The fields are counted from the middle, or from wherever the thing stands. */
    private void grid(float[][] p,float nx,float ny,float nz,int rgb,float below,float above) {
        for (var c:p) {
            float u=ny>.5f?c[0]:c[0]*nz-c[2]*nx,v=ny>.5f?c[2]:-c[1];
            vertex(c[0],c[1],c[2],nx,ny,nz,u/FIELD,v/FIELD,rgb,c==p[1] || c==p[2]?below:above,GRID);
        }
    }
    private void block(float x0,float y0,float z0,float x1,float y1,float z1,int rgb) {
        grid(new float[][]{{x0,y1,z0},{x0,y1,z1},{x1,y1,z1},{x1,y1,z0}},0,1,0,rgb,1,1);
        grid(new float[][]{{x0,y1,z1},{x0,y0,z1},{x1,y0,z1},{x1,y1,z1}},0,0,1,rgb,.62f,.95f);
        grid(new float[][]{{x1,y1,z0},{x1,y0,z0},{x0,y0,z0},{x0,y1,z0}},0,0,-1,rgb,.62f,.95f);
        grid(new float[][]{{x1,y1,z1},{x1,y0,z1},{x1,y0,z0},{x1,y1,z0}},1,0,0,rgb,.62f,.95f);
        grid(new float[][]{{x0,y1,z0},{x0,y0,z0},{x0,y0,z1},{x0,y1,z1}},-1,0,0,rgb,.62f,.95f);
    }
    /** The outline of something long with round ends. */
    private static float[][] capsule(float half,float r) {
        int n=28;
        var out=new float[2*n+2][];
        for (int side=0;side<2;side++) for (int i=0;i<=n;i++) {
            double a=Math.PI*(side+i/(double)n)-Math.PI/2;
            out[side*(n+1)+i]=new float[]{(float)(Math.cos(a)*r)+(side==0?half:-half),(float)(Math.sin(a)*r)};
        }
        return out;
    }
    private void prism(float[][] line,float y0,float y1,int rgb) {
        float way=0;
        for (int i=0;i<line.length;i++) {
            float[] a=line[i],b=line[(i+1)%line.length];
            float dx=b[0]-a[0],dz=b[1]-a[1],l=(float)Math.hypot(dx,dz);
            if (l<1e-4f) continue;
            float nx=dz/l,nz=-dx/l,u=way/FIELD,w=(way+l)/FIELD;
            vertex(a[0],y1,a[1],nx,0,nz,u,-y1/FIELD,rgb,.95f,GRID);
            vertex(a[0],y0,a[1],nx,0,nz,u,-y0/FIELD,rgb,.62f,GRID);
            vertex(b[0],y0,b[1],nx,0,nz,w,-y0/FIELD,rgb,.62f,GRID);
            vertex(b[0],y1,b[1],nx,0,nz,w,-y1/FIELD,rgb,.95f,GRID);
            way+=l;
            for (float[] c:new float[][]{{0,0},a,b,b}) vertex(c[0],y1,c[1],0,1,0,c[0]/FIELD,c[1]/FIELD,rgb,1,GRID);
        }
    }

    // ---- The blue cubes ----
    private static float[] corner(int axis,int[] s,float half,float inner) {
        var p=new float[3];
        for (int i=0;i<3;i++) p[i]=s[i]*(i==axis?half:inner);
        return p;
    }
    private void cube(float x,float y,float z,float size,float turned) {
        pose=new Matrix4f().translate(x,y,z).rotateY(turned);
        float h=size*.5f,k=h-Math.min(.055f,size*.07f);
        int[][] ring={{-1,-1},{-1,1},{1,1},{1,-1}};
        for (int a=0;a<3;a++) for (int s=-1;s<=1;s+=2) {
            int b=(a+1)%3,c=(a+2)%3;
            var p=new float[4][];
            for (int i=0;i<4;i++) {
                var t=new int[3];
                t[a]=s;
                t[b]=ring[i][0];
                t[c]=ring[i][1];
                p[i]=corner(a,t,h,k);
            }
            plain(p);
            // The edge between this side and the next one, along the third way.
            for (int o=-1;o<=1;o+=2) {
                int[] from=new int[3],to=new int[3];
                from[a]=to[a]=s;
                from[b]=to[b]=o;
                from[c]=-1;
                to[c]=1;
                plain(new float[][]{corner(a,from,h,k),corner(a,to,h,k),corner(b,to,h,k),corner(b,from,h,k)});
            }
        }
        for (int i=0;i<8;i++) {
            int[] s={(i&1)*2-1,(i&2)-1,(i&4)/2-1};
            plain(new float[][]{corner(0,s,h,k),corner(1,s,h,k),corner(2,s,h,k),corner(2,s,h,k)});
        }
        pose=null;
    }
    private void plain(float[][] p) { for (var c:p) vertex(c[0],c[1],c[2],0,1,0,0,0,BLUE,c[1]<0?.8f:1,METAL); }
}
