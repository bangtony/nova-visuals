package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Arms and items made of the pixels of their pictures, one quad for every side of a pixel. In pixels of the model. */
final class HandMesh {
    /** Four corners, the normal and the place in the picture. */
    static final int QUAD=17;
    float[] data=new float[256*QUAD];
    int quads;

    // ---- Pictures ----
    /** The pixels of a skin or an item, 0xAARRGGBB. Null while they are being read. */
    static final class Picture {
        private final Identifier name;
        private int[] pixels;
        private int size;
        private Future<int[]> job;

        Picture(Identifier name) { this.name=name; }
        boolean of(Identifier other) { return name.equals(other); }
        int size() { return size; }
        /** Main thread. A skin from the network is still in memory, one of the game is read in the background. */
        int[] pixels() {
            if (pixels!=null) return pixels;
            if (job==null) {
                var game=Minecraft.getInstance();
                if (game.getTextureManager().getTexture(name) instanceof DynamicTexture live && live.getPixels()!=null) {
                    keep(copy(live.getPixels()));
                    return pixels;
                }
                var resources=game.getResourceManager();
                job=Workers.FILES.submit(()->{
                    try (var in=resources.open(name);var image=NativeImage.read(in)) { return copy(image); }
                });
            } else if (job.isDone()) {
                try { keep(job.get()); }
                catch (Exception missing) { keep(new int[0]); }
                job=null;
            }
            return pixels;
        }
        private void keep(int[] read) {
            pixels=read;
            size=(int)Math.round(Math.sqrt(read.length));
        }
        /** Only square pictures. Moving ones keep their first frame. */
        private static int[] copy(NativeImage image) {
            int side=Math.min(image.getWidth(),image.getHeight());
            var all=new int[side*side];
            for (int y=0;y<side;y++) for (int x=0;x<side;x++) all[y*side+x]=image.getPixel(x,y);
            return all;
        }
    }

    // ---- The arm of a player ----
    /** One side of the box of an arm: its first corner, the ways along the picture, the normal, the place in the picture. */
    private record Side(float x,float y,float z,float ux,float uz,float vy,float vz,int nx,int ny,int nz,int cols,int rows,int u,int v) {}
    private static Side[] sides(float x0,int w,int u,int v) {
        float y0=-2,y1=10,z0=-2,z1=2,x1=x0+w;
        int d=4,h=12;
        return new Side[]{
                new Side(x0,y0,z1,1,0,0,-1,0,-1,0,w,d,u+d,v),
                new Side(x0,y1,z1,1,0,0,-1,0,1,0,w,d,u+d+w,v),
                new Side(x0,y0,z1,0,-1,1,0,-1,0,0,d,h,u,v+d),
                new Side(x0,y0,z0,1,0,1,0,0,0,-1,w,h,u+d,v+d),
                new Side(x1,y0,z0,0,1,1,0,1,0,0,d,h,u+d+w,v+d),
                new Side(x1,y0,z1,-1,0,1,0,0,0,1,w,h,u+2*d+w,v+d)};
    }
    static float left(boolean left,boolean slim) { return left?-1:slim?-2:-3; }

    /**
     * An arm in the space of its model part. The sleeve lies over it: a depth of 0 gives the flat layer of the game, more
     * gives every pixel of the sleeve a body.
     */
    static HandMesh arm(int[] skin,boolean left,boolean slim,boolean sleeve,float depth) {
        var mesh=new HandMesh();
        if (skin.length<64*64) return mesh;
        float x0=left(left,slim);
        int w=slim?3:4;
        float cx=x0+w*.5f;
        for (var s:sides(x0,w,left?(sleeve?48:32):40,left?48:sleeve?32:16)) for (int j=0;j<s.rows;j++) for (int i=0;i<s.cols;i++) {
            if (sleeve && !seen(skin,s,i,j)) continue;
            float u=(s.u+i+.5f)/64,v=(s.v+j+.5f)/64,out=!sleeve?0:depth>0?depth:.25f;
            mesh.quad(s,cx,w,i,j,i,j+1,i+1,j+1,i+1,j,out,out,s.nx,s.ny,s.nz,u,v);
            if (!sleeve || depth<=0) continue;
            // Walls where the next pixel of this side is empty.
            if (!seen(skin,s,i-1,j)) mesh.quad(s,cx,w,i,j,i,j+1,i,j+1,i,j,0,depth,-s.ux,0,-s.uz,u,v);
            if (!seen(skin,s,i+1,j)) mesh.quad(s,cx,w,i+1,j,i+1,j+1,i+1,j+1,i+1,j,0,depth,s.ux,0,s.uz,u,v);
            if (!seen(skin,s,i,j-1)) mesh.quad(s,cx,w,i,j,i+1,j,i+1,j,i,j,0,depth,0,-s.vy,-s.vz,u,v);
            if (!seen(skin,s,i,j+1)) mesh.quad(s,cx,w,i,j+1,i+1,j+1,i+1,j+1,i,j+1,0,depth,0,s.vy,s.vz,u,v);
        }
        return mesh;
    }
    private static boolean seen(int[] skin,Side s,int i,int j) {
        return i>=0 && j>=0 && i<s.cols && j<s.rows && skin[(s.v+j)*64+s.u+i]>>>24>12;
    }
    /** Two corners of the first height and two of the second. */
    private void quad(Side s,float cx,int w,int i0,int j0,int i1,int j1,int i2,int j2,int i3,int j3,float a,float b,float nx,float ny,float nz,float u,float v) {
        int at=room();
        corner(at,s,cx,w,i0,j0,a);
        corner(at+3,s,cx,w,i1,j1,a);
        corner(at+6,s,cx,w,i2,j2,b);
        corner(at+9,s,cx,w,i3,j3,b);
        rest(at,nx,ny,nz,u,v);
    }
    /** Farther out the box is bigger on all sides, so the corners stay closed. */
    private void corner(int at,Side s,float cx,int w,int i,int j,float out) {
        float x=s.x+s.ux*i,y=s.y+s.vy*j,z=s.z+s.uz*i+s.vz*j;
        data[at]=cx+(x-cx)*(1+2*out/w);
        data[at+1]=4+(y-4)*(1+out/6);
        data[at+2]=z*(1+out/2);
    }

    // ---- An item ----
    /** A flat item in the space of its model, from 0 to 16, one pixel deep. */
    static HandMesh item(int[] picture,int size) {
        var mesh=new HandMesh();
        if (size==0) return mesh;
        float px=16f/size,z0=7.5f,z1=8.5f;
        for (int y=0;y<size;y++) for (int x=0;x<size;x++) {
            if (picture[y*size+x]>>>24<12) continue;
            float x0=x*px,x1=x0+px,y1=16-y*px,y0=y1-px,u=(x+.5f)/size,v=(y+.5f)/size;
            mesh.flat(x0,y0,z1,x1,y0,z1,x1,y1,z1,x0,y1,z1,0,0,1,u,v);
            mesh.flat(x0,y0,z0,x0,y1,z0,x1,y1,z0,x1,y0,z0,0,0,-1,u,v);
            if (x==0 || picture[y*size+x-1]>>>24<12) mesh.flat(x0,y0,z0,x0,y0,z1,x0,y1,z1,x0,y1,z0,-1,0,0,u,v);
            if (x==size-1 || picture[y*size+x+1]>>>24<12) mesh.flat(x1,y0,z0,x1,y1,z0,x1,y1,z1,x1,y0,z1,1,0,0,u,v);
            if (y==0 || picture[(y-1)*size+x]>>>24<12) mesh.flat(x0,y1,z0,x0,y1,z1,x1,y1,z1,x1,y1,z0,0,1,0,u,v);
            if (y==size-1 || picture[(y+1)*size+x]>>>24<12) mesh.flat(x0,y0,z0,x1,y0,z0,x1,y0,z1,x0,y0,z1,0,-1,0,u,v);
        }
        return mesh;
    }
    private void flat(float ax,float ay,float az,float bx,float by,float bz,float cx,float cy,float cz,float dx,float dy,float dz,
            float nx,float ny,float nz,float u,float v) {
        int at=room();
        data[at]=ax; data[at+1]=ay; data[at+2]=az;
        data[at+3]=bx; data[at+4]=by; data[at+5]=bz;
        data[at+6]=cx; data[at+7]=cy; data[at+8]=cz;
        data[at+9]=dx; data[at+10]=dy; data[at+11]=dz;
        rest(at,nx,ny,nz,u,v);
    }

    private int room() {
        int at=quads++*QUAD;
        if (at+QUAD>data.length) data=Arrays.copyOf(data,data.length*2);
        return at;
    }
    private void rest(int at,float nx,float ny,float nz,float u,float v) {
        data[at+12]=nx;
        data[at+13]=ny;
        data[at+14]=nz;
        data[at+15]=u;
        data[at+16]=v;
    }

    /** Hands the quads to the game, which lights and draws them. */
    void emit(PoseStack.Pose pose,VertexConsumer out,int light) {
        for (int q=0;q<quads;q++) {
            int at=q*QUAD;
            for (int i=0;i<4;i++) out.addVertex(pose,data[at+3*i]/16,data[at+3*i+1]/16,data[at+3*i+2]/16).setColor(-1).setUv(data[at+15],data[at+16])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,data[at+12],data[at+13],data[at+14]);
        }
    }
}
