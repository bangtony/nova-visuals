package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.nio.ByteBuffer;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;

/**
 * The cloth of a cape: a net of points with weight, threads between them, and air or water that pushes against its surface. The upper row
 * is sewn to the shoulders. Everything else follows from that: the cape flies behind whoever runs, swings outwards in a turn, comes up in
 * a fall, floats in the water and never gets into the back or the legs.
 *
 * The points live in the world, in blocks. They leave in the pixels of the skin, as seen from the back: x to the right, y up from the feet,
 * z away from the player. cape.vsh draws a smooth surface through them.
 */
final class Cloth {
    /** Nine points next to each other in eleven rows, also in cape.vsh. */
    static final int NX=9,NY=11,COUNT=NX*NY,BYTES=COUNT*16;
    static final float TOP=24;
    /** A cloak: at the shoulders more cloth than there is room for, so that it falls in folds, and much more of it at the hem. */
    private static final float SEAM=10.4f,NECK=10.7f,WIDE=14f,LONG=20;
    /** So wide it stays by itself at the hem, because real cloth would rather lie in many folds than in one. */
    private static final float SPREAD=13.4f;
    /** The stiff cape of the game. */
    private static final float WIDTH=10,HEIGHT=16;
    private static final double STEP=1/120.,GRAVITY=13.5;
    private static final int MOST=10,ROUNDS=6;
    /** The cosine of the angle by which a body never leans within one frame, except when it takes another pose. */
    private static final double BEND=Math.cos(.12);
    /** So far, in pixels, a leg can throw the cloth within one step. A push that is longer only moves it aside. */
    private static final double THROW=.45;
    /** The distance of the cloth from the back at the shoulders and at the hem. */
    private static final float OFF=2.35f,HEM=2.95f;

    /** What surrounds a player during one frame. */
    static final class Air {
        /** The wind in the world, in blocks per second. In a menu the ground runs under the player, so that is a wind, too. */
        float x,y,z;
        /** A storm makes the gusts stronger: 1 is a calm day. */
        float gusts=1;
        boolean water;
        /** Nothing hangs lower than that. */
        double floor=Double.NEGATIVE_INFINITY;
        /** For each leg, the one at the positive x first: where its back begins, as height and depth, and how far it leads back per pixel. */
        final float[] legY={12,12},legZ={2,2},legSlope=new float[2];
        void calm() {
            x=y=z=0;
            gusts=1;
            water=false;
            floor=Double.NEGATIVE_INFINITY;
        }
        /** A leg from its joint, turned back by an angle, on a body that itself leans by another one. */
        void leg(int side,float jointY,float jointZ,float back) {
            float s=(float)Math.sin(back),c=(float)Math.cos(back);
            legY[side]=jointY+2*s;
            legZ[side]=jointZ+2*c;
            legSlope[side]=c>.25f?Math.clamp(s/c,0f,1.3f):s>0?1.3f:0;
        }
    }
    final Air air=new Air();

    // Now and one step ago, from the origin.
    private final double[] x=new double[COUNT],y=new double[COUNT],z=new double[COUNT];
    private final double[] px=new double[COUNT],py=new double[COUNT],pz=new double[COUNT];
    private double originX,originY,originZ;
    /** The same two moments in the pixels of the skin, and what is shown in between. */
    private final float[] now=new float[COUNT*3],before=new float[COUNT*3],shown=new float[COUNT*3];
    private final Matrix4f last=new Matrix4f(),next=new Matrix4f(),at=new Matrix4f(),inverse=new Matrix4f();
    private final float seed=(float)(Math.random()*100);
    private boolean hung;
    private double left,wave,time;
    private GpuBuffer buffer;
    /** Only the main thread writes to it. */
    private static ByteBuffer bytes;

    /** A cape hangs for a while before it is seen, which is much work in one frame until Java has compiled it. So one hangs here first, unseen. */
    static void warmUp() {
        var look=new Outfit.Cape(0,false,0,0,0,true,100,100,100,100,100,0,0);
        var back=new Matrix4f().scale(1/16f);
        var cloth=new Cloth();
        for (int round=0;round<40;round++) {
            cloth.drop();
            cloth.air.calm();
            for (int i=0;i<40;i++) cloth.move(back.setTranslation(i*.02f,0,0),0,0,0,1/90.,look,0);
        }
    }
    /** The next frame hangs it up anew. */
    void drop() { hung=false; }
    void close() {
        drop();
        if (buffer!=null) buffer.close();
        buffer=null;
    }

    /** From the pixels of the skin to the world, whose zero lies at the given place. */
    void move(Matrix4f back,double zeroX,double zeroY,double zeroZ,double dt,Outfit.Cape look,float shift) {
        float size=look.size()*.01f;
        double wx=zeroX+back.m30(),wy=zeroY+back.m31(),wz=zeroZ+back.m32();
        if (hung && square(wx-originX,wy-originY,wz-originZ)>64*64) {
            double dx=Math.floor(wx)-originX,dy=Math.floor(wy)-originY,dz=Math.floor(wz)-originZ;
            shift(-dx,-dy,-dz);
            last.m30(last.m30()-(float)dx).m31(last.m31()-(float)dy).m32(last.m32()-(float)dz);
            originX+=dx;
            originY+=dy;
            originZ+=dz;
        }
        if (!hung) {
            originX=Math.floor(wx);
            originY=Math.floor(wy);
            originZ=Math.floor(wz);
        }
        next.set(back).m30((float)(wx-originX)).m31((float)(wy-originY)).m32((float)(wz-originZ));
        double scale=Math.sqrt(square(next.m10(),next.m11(),next.m12()));
        if (scale<1e-6) return;
        if (!hung) {
            hang(size,shift,scale);
            // It has hung there for a while already.
            for (int i=0;i<30;i++) step(1,size,shift,scale,look);
            keep();
            System.arraycopy(now,0,before,0,now.length);
            hung=true;
            left=0;
        } else {
            // The body bends at once when somebody crouches. The cloth bends with it, or the back would throw it into the air.
            if (last.m10()*next.m10()+last.m11()*next.m11()+last.m12()*next.m12()<scale*scale*BEND) carry();
            double mx=next.m30()-last.m30(),my=next.m31()-last.m31(),mz=next.m32()-last.m32(),far=square(mx,my,mz);
            // Another place at once: the cloth comes along as it is. With little inertia it comes along a little all the time.
            double along=far>9?1:Math.clamp(1-look.inertia()*.01,0.,1.);
            // A player falls much faster than cloth does. A jump lifts it, and only a long fall turns it over.
            double fall=far>9?1:Math.max(along,air.water?.55:.60);
            shift(mx*along,my*fall,mz*along);
            double start=left;
            left+=Math.clamp(dt,0.,MOST*STEP);
            int steps=(int)(left/STEP);
            for (int i=1;i<=steps;i++) {
                double part=dt<=0?1:Math.clamp((i*STEP-start)/dt,0.,1.);
                between((float)part);
                if (i==steps) System.arraycopy(now,0,before,0,now.length);
                step(part,size,shift,scale,look);
                if (i>=steps-1) keep();
            }
            left-=steps*STEP;
        }
        last.set(next);
        float t=(float)(left/STEP);
        for (int i=0;i<now.length;i++) shown[i]=before[i]+(now[i]-before[i])*t;
        // The seam moves with the body of this frame.
        for (int i=0;i<NX;i++) {
            shown[3*i]=seamX(i,size);
            shown[3*i+1]=seamY(i);
            shown[3*i+2]=OFF+shift+seamZ(i);
        }
    }
    /** Everything moves with the body from the last frame to this one, without getting any faster. */
    private void carry() {
        last.invertAffine(inverse);
        next.mulAffine(inverse,at);
        for (int i=0;i<COUNT;i++) {
            double ax=x[i],ay=y[i],az=z[i],vx=ax-px[i],vy=ay-py[i],vz=az-pz[i];
            x[i]=at.m00()*ax+at.m10()*ay+at.m20()*az+at.m30();
            y[i]=at.m01()*ax+at.m11()*ay+at.m21()*az+at.m31();
            z[i]=at.m02()*ax+at.m12()*ay+at.m22()*az+at.m32();
            px[i]=x[i]-vx;
            py[i]=y[i]-vy;
            pz[i]=z[i]-vz;
        }
        last.set(next);
    }
    /** The stiff cape of the game: a board that turns at the shoulders, as in PlayerCapeModel. */
    void board(float lean,float sway,Outfit.Cape look,float shift) {
        drop();
        float size=look.size()*.01f,cx=(float)Math.cos(lean),sx=(float)Math.sin(lean),cz=(float)Math.cos(sway),sz=(float)Math.sin(sway);
        for (int r=0,i=0;r<NY;r++) for (int c=0;c<NX;c++,i+=3) {
            float lx=(c/(NX-1f)-.5f)*WIDTH*size,ly=-HEIGHT*size*r/(NY-1),y1=ly*cx,z1=-ly*sx,x2=lx*cz-y1*sz,y2=lx*sz+y1*cz;
            shown[i]=x2*cz-z1*sz;
            shown[i+1]=TOP+y2;
            shown[i+2]=2+shift+x2*sz+z1*cz;
        }
    }
    /** For the graphics card, outside of a render pass. */
    void upload() {
        var device=RenderSystem.getDevice();
        if (buffer==null) buffer=device.createBuffer(()->"Nova cape",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,BYTES);
        if (bytes==null) bytes=BufferUtils.createByteBuffer(BYTES);
        put(bytes.clear());
        device.createCommandEncoder().writeToBuffer(buffer.slice(),bytes.clear());
    }
    void put(ByteBuffer data) {
        for (int i=0;i<shown.length;i+=3) data.putFloat(shown[i]).putFloat(shown[i+1]).putFloat(shown[i+2]).putFloat(0);
    }
    GpuBufferSlice slice() { return buffer==null?null:buffer.slice(); }

    private static double square(double a,double b,double c) { return a*a+b*b+c*c; }
    /** The seam is not a ruler: it is gathered unevenly and comes down a little towards the arms. */
    private static float seamX(int column,float size) {
        float a=column/(NX-1f)*2-1;
        return (a+.035f*(float)Math.sin(a*7.1+.8))*SEAM*.5f*Math.min(size,1.25f);
    }
    private static float seamY(int column) {
        float a=column/(NX-1f)*2-1;
        return TOP-.75f*a*a*a*a;
    }
    private static float seamZ(int column) { return .16f+.16f*(float)Math.sin(column*2.35+.4); }
    // The pattern: how the cloth would lie on a table, and from that how long every thread is. Up, to the side, both ways across, two up,
    // two to the side, and to the seam.
    private static final int UP=0,SIDE=1,DOWN_RIGHT=2,DOWN_LEFT=3,UP2=4,SIDE2=5,SEAMED=6;
    private final double[][] rest=new double[7][COUNT];
    private double cut=-1;
    private void cut(double size) {
        if (cut==size) return;
        cut=size;
        for (int r=0,i=0;r<NY;r++) for (int c=0;c<NX;c++,i++) {
            rest[UP][i]=flat(r-1,c,r,c)*size;
            rest[SIDE][i]=flat(r,c-1,r,c)*size;
            rest[DOWN_RIGHT][i]=flat(r-1,c-1,r,c)*size;
            rest[DOWN_LEFT][i]=flat(r-1,c,r,c-1)*size;
            rest[UP2][i]=flat(r-2,c,r,c)*size;
            rest[SIDE2][i]=flat(r,c-2,r,c)*size;
            rest[SEAMED][i]=flat(0,c,r,c)*size*1.01;
        }
    }
    private static double flat(int r1,int c1,int r2,int c2) {
        double dx=flatX(r2,c2)-flatX(r1,c1),dy=tall(c2)*r2-tall(c1)*r1;
        return Math.sqrt(dx*dx+dy*dy);
    }
    private static double flatX(int row,int column) { return (NECK+(WIDE-NECK)*row/(NY-1.))*(column/(NX-1.)-.5); }
    /** No two sides of the hem are equally long. */
    private static double tall(int column) { return LONG/(NY-1)*(1+.022*Math.sin(column*1.7+.5)+.014*Math.sin(column*3.1)); }    private void between(float part) {
        at.set(last).lerp(next,part);
    }
    private void shift(double dx,double dy,double dz) {
        for (int i=0;i<COUNT;i++) {
            x[i]+=dx;
            y[i]+=dy;
            z[i]+=dz;
            px[i]+=dx;
            py[i]+=dy;
            pz[i]+=dz;
        }
    }
    private void place(int i,float sx,float sy,float sz) {
        x[i]=at.m00()*sx+at.m10()*sy+at.m20()*sz+at.m30();
        y[i]=at.m01()*sx+at.m11()*sy+at.m21()*sz+at.m31();
        z[i]=at.m02()*sx+at.m12()*sy+at.m22()*sz+at.m32();
    }
    private void hang(float size,float shift,double scale) {
        at.set(next);
        for (int r=0,i=0;r<NY;r++) for (int c=0;c<NX;c++,i++) {
            place(i,seamX(c,size)*(1+.25f*r/(NY-1)),seamY(c)-(float)tall(c)*size*r,HEM+shift+seamZ(c)*(1+2f*r/(NY-1)));
            px[i]=x[i];
            py[i]=y[i];
            pz[i]=z[i];
        }
    }
    /** Where the points are now, as seen from the back. */
    private void keep() {
        at.invertAffine(inverse);
        for (int i=0,o=0;i<COUNT;i++) {
            float ax=(float)x[i],ay=(float)y[i],az=(float)z[i];
            now[o++]=inverse.m00()*ax+inverse.m10()*ay+inverse.m20()*az+inverse.m30();
            now[o++]=inverse.m01()*ax+inverse.m11()*ay+inverse.m21()*az+inverse.m31();
            now[o++]=inverse.m02()*ax+inverse.m12()*ay+inverse.m22()*az+inverse.m32();
        }
    }

    /** A light breeze that comes now and then, from one side or the other, and is over after a few seconds. */
    private static double puff(double t) {
        double all=0;
        for (int i=0;i<2;i++) {
            double each=i==0?6.3:9.7,k=Math.floor(t/each),h=hash(k+i*57.3),start=.35*hash(k*1.7+3.1+i),length=.38+.26*hash(k*2.3+7.9),at=(t/each-k-start)/length;
            if (at<=0 || at>=1) continue;
            // It comes faster than it goes.
            double rise=Math.sin(Math.PI*Math.pow(at,.7));
            all+=rise*rise*(.50+.50*h)*(hash(k*3.9+11+i)<.5?-1:1)*(i==0?1:.7);
        }
        return Math.clamp(all,-1.2,1.2);
    }
    private static double hash(double k) {
        double s=Math.sin(k*127.1+311.7)*43758.5453;
        return s-Math.floor(s);
    }

    private void step(double part,float size,float shift,double scale,Outfit.Cape look) {
        final double h=STEP;
        time+=h;
        // The wind around the player: mostly from the front, now and then from a side, never the same twice.
        double t=time+seed,strength=look.wind()*.01*air.gusts;
        double puff=puff(t),gust=.42+.16*Math.sin(t*.83)*Math.sin(t*.31+1.3)+.10*Math.sin(t*1.9+.7*Math.sin(t*.47))+1.35*Math.abs(puff);
        double side=.40*Math.sin(t*.57+.4)*Math.sin(t*.23)+.16*Math.sin(t*1.3)+.80*puff;
        double bx=at.m20()/scale,by=at.m21()/scale,bz=at.m22()/scale,rx=at.m00()/scale,ry=at.m01()/scale,rz=at.m02()/scale;
        double wet=air.water?.22:1;
        double wx=air.x+(bx*gust*1.5+rx*side)*strength*wet,wy=air.y+(by*gust*1.5+ry*side)*strength*wet,wz=air.z+(bz*gust*1.5+rz*side)*strength*wet;
        double gravity=air.water?GRAVITY*.18:GRAVITY,press=air.water?1.7:.42,slide=air.water?.35:.03,thick=air.water?4.2:.95;
        double flutter=look.flutter()*.01*(air.water?.10:1);

        // How fast the air passes the middle of the cloth decides how fast it flutters.
        int middle=COUNT/2;
        double passing=Math.min(12,Math.sqrt(square(wx-(x[middle]-px[middle])/h,wy-(y[middle]-py[middle])/h,wz-(z[middle]-pz[middle])/h)));
        wave+=h*(3.2+2.6*passing);
        if (wave>2*Math.PI*1000) wave-=2*Math.PI*1000;
        double beat=flutter*(.5+.42*passing+.16*passing*passing);

        for (int r=1;r<NY;r++) for (int c=0;c<NX;c++) {
            int i=r*NX+c,l=c>0?i-1:i,m=c<NX-1?i+1:i,u=i-NX,d=r<NY-1?i+NX:i;
            double ax=x[m]-x[l],ay=y[m]-y[l],az=z[m]-z[l],dx=x[d]-x[u],dy=y[d]-y[u],dz=z[d]-z[u];
            double nx=ay*dz-az*dy,ny=az*dx-ax*dz,nz=ax*dy-ay*dx,n=Math.sqrt(square(nx,ny,nz));
            if (n>1e-9) {
                nx/=n;
                ny/=n;
                nz/=n;
            }
            double vx=(x[i]-px[i])/h,vy=(y[i]-py[i])/h,vz=(z[i]-pz[i])/h;
            // A gust does not reach the whole cloth at once.
            double v=r/(NY-1.),across=c/(NX-1.)-.5,here=1+.42*Math.sin(t*1.7-v*2.2+across*4.1)*Math.sin(t*.9+across*2.6+1);
            double ex=wx*here-vx,ey=wy*here-vy,ez=wz*here-vz,speed=Math.min(13,Math.sqrt(square(ex,ey,ez)));
            double push=(ex*nx+ey*ny+ez*nz)*press*speed,drag=thick+slide*speed;
            // Waves run down the cloth, a little askew, and grow towards the hem.
            push+=beat*v*(Math.sin(wave-v*5.4+across*1.9)+.55*Math.sin(wave*1.63-v*8.1-across*3.4+1.1));
            double fx=nx*push+ex*drag,fy=ny*push+ey*drag-gravity,fz=nz*push+ez*drag;
            double ox=x[i],oy=y[i],oz=z[i];
            x[i]+=(vx*.998+fx*h)*h;
            y[i]+=(vy*.998+fy*h)*h;
            z[i]+=(vz*.998+fz*h)*h;
            px[i]=ox;
            py[i]=oy;
            pz[i]=oz;
        }
        for (int c=0;c<NX;c++) {
            px[c]=x[c];
            py[c]=y[c];
            pz[c]=z[c];
            place(c,seamX(c,size),seamY(c),OFF+shift+seamZ(c));
        }

        cut(size*scale);
        at.invertAffine(inverse);
        open(size,rx,ry,rz,scale);
        for (int round=0;round<ROUNDS;round++) {
            for (int r=0,i=0;r<NY;r++) for (int c=0;c<NX;c++,i++) {
                if (r>0 && c>0) thread(i-1,i,rest[SIDE][i],1);
                if (r>0) thread(i-NX,i,rest[UP][i],1);
                if (r>0 && c>0) {
                    thread(i-NX-1,i,rest[DOWN_RIGHT][i],.30);
                    thread(i-NX,i-1,rest[DOWN_LEFT][i],.30);
                }
                // Cloth bends softly downwards and hardly across.
                if (r>1) thread(i-2*NX,i,rest[UP2][i],.035);
                if (r>0 && c>1) thread(i-2,i,rest[SIDE2][i],.16);
            }
            // No thread gets longer, however fast the player is.
            for (int r=1,i=NX;r<NY;r++) for (int c=0;c<NX;c++,i++) {
                double dx=x[i]-x[c],dy=y[i]-y[c],dz=z[i]-z[c],far=Math.sqrt(square(dx,dy,dz)),most=rest[SEAMED][i];
                if (far>most) {
                    double k=most/far;
                    x[i]=x[c]+dx*k;
                    y[i]=y[c]+dy*k;
                    z[i]=z[c]+dz*k;
                }
            }
            solid(shift);
        }
    }
    /** Keeps every row open. Only within the row, so that the cloth can still swing to a side as a whole. */
    private void open(float size,double rx,double ry,double rz,double scale) {
        for (int r=1,i=NX;r<NY;r++,i+=NX) {
            double middle=0;
            for (int c=0;c<NX;c++) middle+=x[i+c]*rx+y[i+c]*ry+z[i+c]*rz;
            middle/=NX;
            double v=r/(NY-1.),half=(SEAM+(SPREAD-SEAM)*v)*size*scale*.5;
            for (int c=0;c<NX;c++) {
                int n=i+c;
                double k=((c/(NX-1.)*2-1)*half-(x[n]*rx+y[n]*ry+z[n]*rz-middle))*.09;
                x[n]+=rx*k;
                y[n]+=ry*k;
                z[n]+=rz*k;
                // A quiet pull, not a push.
                px[n]+=rx*k*.8;
                py[n]+=ry*k*.8;
                pz[n]+=rz*k*.8;
            }
        }
    }
    /** Brings two points to their distance. The upper row does not give way. */
    private void thread(int a,int b,double length,double stiff) {
        double dx=x[b]-x[a],dy=y[b]-y[a],dz=z[b]-z[a],far=Math.sqrt(square(dx,dy,dz));
        if (far<1e-9) return;
        double k=stiff*(far-length)/far;
        if (a<NX) {
            x[b]-=dx*k;
            y[b]-=dy*k;
            z[b]-=dz*k;
            return;
        }
        k*=.5;
        x[a]+=dx*k;
        y[a]+=dy*k;
        z[a]+=dz*k;
        x[b]-=dx*k;
        y[b]-=dy*k;
        z[b]-=dz*k;
    }
    /** The back, the legs, which push the cloth when they swing, and the ground. */
    private void solid(float shift) {
        double floor=air.floor-originY;
        for (int i=NX;i<COUNT;i++) {
            float ax=(float)x[i],ay=(float)y[i],az=(float)z[i];
            float sx=inverse.m00()*ax+inverse.m10()*ay+inverse.m20()*az+inverse.m30();
            float sy=inverse.m01()*ax+inverse.m11()*ay+inverse.m21()*az+inverse.m31();
            float sz=inverse.m02()*ax+inverse.m12()*ay+inverse.m22()*az+inverse.m32();
            float row=i/NX/(NY-1f),near=OFF+(HEM-OFF)*Math.min(1,row*2)+shift;
            float right=Math.clamp(.5f+sx*.3f,0f,1f);
            float leg=leg(0,sy)*right+leg(1,sy)*(1-right);
            float most=Math.max(near,leg+HEM-2+shift);
            // The head stands out behind the shoulders.
            if (sy>TOP) most=Math.max(most,OFF+Math.min(1,(sy-TOP)*.4f)*2.6f);
            // Beside the body there is room.
            float beside=Math.abs(sx)-8.5f;
            if (beside>0) most-=beside*1.5f;
            if (sz<most) {
                double push=most-sz;
                double still=Math.max(0,push-THROW);
                x[i]+=at.m20()*push;
                y[i]+=at.m21()*push;
                z[i]+=at.m22()*push;
                px[i]+=at.m20()*still;
                py[i]+=at.m21()*still;
                pz[i]+=at.m22()*still;
                // The clothes hold it a little.
                px[i]+=(x[i]-px[i])*.06;
                py[i]+=(y[i]-py[i])*.06;
                pz[i]+=(z[i]-pz[i])*.06;
            }
            if (y[i]<floor) {
                y[i]=floor;
                px[i]+=(x[i]-px[i])*.4;
                pz[i]+=(z[i]-pz[i])*.4;
            }
        }
    }
    private float leg(int side,float height) {
        float down=air.legY[side]-height;
        return down<=0?0:air.legZ[side]+Math.min(down,12)*air.legSlope[side];
    }
}