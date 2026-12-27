package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * Where everything flies after the shot: the cubes of the head, the drops of blood, the helmet and the case of the cartridge. Worked out
 * once on a background thread, bounce by bounce, so that the graphics card only has to look up the way of each piece.
 * All places are blocks from the feet of the victim, all times are seconds since the shot.
 */
final class ExecutionFlight {
    /** Repeated in the shaders. */
    static final int VOXELS=296+27,DROPS=1500,WIDE=16,TALL=VOXELS+DROPS;
    static final float GRAVITY=17,PIXEL=.9375f/16;
    private static final int LEAPS=6;

    /** The blocks around the scene. */
    interface Room { boolean solid(double x,double y,double z); }
    /** Nothing but a flat floor, for the preview. */
    static final Room FLOOR=(x,y,z)->y<0;

    /** What is solid around this place. A background thread may read blocks, but a chunk can be replaced meanwhile. */
    static Room room(Level level,double x,double y,double z) {
        for (int tries=0;tries<4;tries++) {
            try { return read(level,x,y,z); }
            catch (RuntimeException changed) { Thread.onSpinWait(); }
        }
        return FLOOR;
    }
    private static final int SIDE=17,HIGH=13;
    private static Room read(Level level,double x,double y,double z) {
        int left=(int)Math.floor(x)-SIDE/2,low=(int)Math.floor(y)-6,back=(int)Math.floor(z)-SIDE/2;
        var cells=new float[SIDE*SIDE*HIGH][];
        var spot=new BlockPos.MutableBlockPos();
        for (int j=0;j<HIGH;j++) for (int k=0;k<SIDE;k++) for (int i=0;i<SIDE;i++) {
            var shape=level.getBlockState(spot.set(left+i,low+j,back+k)).getCollisionShape(level,spot,CollisionContext.empty());
            if (shape.isEmpty()) continue;
            var boxes=shape.toAabbs();
            var flat=new float[6*boxes.size()];
            int n=0;
            for (var box:boxes) {
                flat[n++]=(float)box.minX; flat[n++]=(float)box.minY; flat[n++]=(float)box.minZ;
                flat[n++]=(float)box.maxX; flat[n++]=(float)box.maxY; flat[n++]=(float)box.maxZ;
            }
            cells[(j*SIDE+k)*SIDE+i]=flat;
        }
        double ox=x-left,oy=y-low,oz=z-back;
        return (px,py,pz)->{
            px+=ox; py+=oy; pz+=oz;
            int i=(int)Math.floor(px),j=(int)Math.floor(py),k=(int)Math.floor(pz);
            if (j<0) return true;
            if (i<0 || k<0 || i>=SIDE || k>=SIDE || j>=HIGH) return false;
            var boxes=cells[(j*SIDE+k)*SIDE+i];
            if (boxes==null) return false;
            double u=px-i,v=py-j,w=pz-k;
            for (int n=0;n<boxes.length;n+=6)
                if (u>=boxes[n] && v>=boxes[n+1] && w>=boxes[n+2] && u<=boxes[n+3] && v<=boxes[n+4] && w<=boxes[n+5]) return true;
            return false;
        };
    }

    /** Places and turns of one large piece, sixty in a second. */
    static final class Track {
        static final int RATE=60;
        final float[] all;
        final int count;
        /** When it touches something for the first time. */
        final float touch;
        Track(float[] all,int count,float touch) {
            this.all=all;
            this.count=count;
            this.touch=touch;
        }
        void at(float t,Vector3f place,Quaternionf turn) {
            float f=Math.clamp(t*RATE,0,count-1.001f);
            int i=(int)f,a=7*i,b=a+7;
            f-=i;
            place.set(all[a]+(all[b]-all[a])*f,all[a+1]+(all[b+1]-all[a+1])*f,all[a+2]+(all[b+2]-all[a+2])*f);
            turn.set(all[a+3],all[a+4],all[a+5],all[a+6]).slerp(new Quaternionf(all[b+3],all[b+4],all[b+5],all[b+6]),f);
        }
    }

    /** RGBA32F, WIDE by TALL. The one who uploads it frees it. */
    ByteBuffer pixels;
    Track helmet,brass;
    /** The floor under the neck of the body, and how far a puddle can spread there. 0 when there is none. */
    float poolY,pool;

    /** What the scene knows of the moment of the shot. */
    record Start(Vector3f head,float turn,float roll,Vector3f aim,Quaternionf hat,Vector3f port,Vector3f eject,Quaternionf gun,ExecutionScene poses,long seed) {}

    private final Room room;
    private final Random dice;
    private final Start from;

    ExecutionFlight(Room room,Start from) {
        this.room=room;
        this.from=from;
        dice=new Random(from.seed);
    }
    ExecutionFlight fly() {
        pixels=MemoryUtil.memCalloc(WIDE*TALL*16).order(ByteOrder.nativeOrder());
        voxels();
        blood();
        float nx=from.poses.fall.x*from.poses.neckAt,nz=from.poses.fall.z*from.poses.neckAt;
        poolY=.6f;
        while (poolY>-1.2f && !room.solid(nx,poolY,nz)) poolY-=.02f;
        if (poolY>-1.2f && poolY<.5f) {
            poolY=(float)ground(nx,poolY+.03,nz,0);
            pool=puddle(nx,poolY,nz,.74f);
        }
        helmet=body(new Vector3f(from.head),new Quaternionf(from.hat),
                new Vector3f(from.aim).mul(1.5f+dice.nextFloat()).add(side(.8f),5.6f+1.1f*dice.nextFloat(),side(.8f)),
                new Vector3f(from.aim.z*9+side(3),side(5),-from.aim.x*9+side(3)),4.5f*PIXEL,.42f);
        brass=body(new Vector3f(from.port),new Quaternionf(from.gun),new Vector3f(from.eject).add(side(.3f),side(.3f),side(.3f)),
                new Vector3f(side(30),side(16),24+side(10)),.022f,.46f);
        return this;
    }
    private float side(float most) { return (dice.nextFloat()*2-1)*most; }
    private void put(int column,int row,double a,double b,double c,double d) {
        int at=(row*WIDE+column)*16;
        pixels.putFloat(at,(float)a).putFloat(at+4,(float)b).putFloat(at+8,(float)c).putFloat(at+12,(float)d);
    }

    // ---- The head ----
    private void voxels() {
        int row=0;
        for (int y=0;y<8;y++) for (int z=0;z<8;z++) for (int x=0;x<8;x++)
            if (x==0 || y==0 || z==0 || x==7 || y==7 || z==7) voxel(row++,x,y,z,1);
        for (int y=1;y<7;y+=2) for (int z=1;z<7;z+=2) for (int x=1;x<7;x+=2) voxel(row++,x,y,z,2);
    }
    private void voxel(int row,int x,int y,int z,int size) {
        float s=(float)Math.sin(from.turn),c=(float)Math.cos(from.turn);
        float lx=(x+size*.5f-4)*PIXEL,ly=(y+size*.5f-4)*PIXEL,lz=(z+size*.5f-4)*PIXEL;
        float rs=(float)Math.sin(from.roll),rc=(float)Math.cos(from.roll),ox=lx;
        lx=rc*ox-rs*ly;
        ly=rs*ox+rc*ly;
        var p=new Vector3f(c*lx+s*lz,ly,c*lz-s*lx);
        float along=p.dot(from.aim)/(4*PIXEL),fast=.35f+.65f*dice.nextFloat();
        // Where the bullet leaves the head everything goes along with it. A little comes back on its side.
        float push=along>-.55f?(1.2f+3.9f*(along+1)*.5f)*fast*(dice.nextFloat()<.18f?1.7f:1):-1.1f*fast;
        var v=new Vector3f(p).normalize().mul(1.1f+2.6f*dice.nextFloat()).add(from.aim.x*push,1.3f+2.9f*dice.nextFloat()+.6f*ly/PIXEL/4,from.aim.z*push)
                .add(side(.7f),side(.5f),side(.7f));
        p.add(from.head);
        float half=size*.5f*PIXEL;
        put(0,row,x,y,z,size);
        double t=0;
        int leap=0;
        for (;leap<LEAPS;leap++) {
            boolean last=leap==LEAPS-1,still=last || leap>0 && v.lengthSquared()<.20f;
            put(2+2*leap,row,p.x,p.y,p.z,t);
            put(3+2*leap,row,still?0:v.x,still?0:v.y,still?0:v.z,still?0:1);
            if (still) break;
            t+=leap(p,v,half,.34f,.62f,4.5-t);
        }
        for (int k=leap+1;k<LEAPS;k++) put(2+2*k,row,0,0,0,1e9);
        // It ends on one of its sides.
        double rest=Math.max(t,.05),rate=(3+dice.nextFloat()*11)*(dice.nextBoolean()?1:-1);
        long quarters=Math.round(rate*rest/(Math.PI/2));
        put(1,row,quarters*Math.PI/2/rest,rest,dice.nextInt(2),0);
    }
    /** Moves a piece up to its next bounce and gives it the speed after that. Returns the seconds. */
    private double leap(Vector3f p,Vector3f v,float half,float spring,float grip,double most) {
        final double step=1/150.;
        double x=p.x,y=p.y,z=p.z,vy=v.y,t=0;
        while (t<most) {
            double nt=t+step,nx=p.x+v.x*nt,ny=p.y+v.y*nt-.5*GRAVITY*nt*nt,nz=p.z+v.z*nt;
            vy=v.y-GRAVITY*nt;
            boolean down=room.solid(x,ny+(vy<0?-half:half),z),across=room.solid(nx+Math.copySign(half,v.x),y,z),deep=room.solid(x,y,nz+Math.copySign(half,v.z));
            if (down || across || deep) {
                p.set((float)x,(float)y,(float)z);
                if (down && vy<0) p.y=(float)(ground(x,y,z,half)+half);
                float ox=across?-v.x*spring:v.x,oz=deep?-v.z*spring:v.z,oy=(float)(down?-vy*spring:vy);
                if (down) {
                    ox*=grip;
                    oz*=grip;
                    // Too slow for another jump.
                    if (Math.abs(oy)<.55f) {
                        oy=0;
                        ox=oz=0;
                    }
                }
                v.set(ox,oy,oz);
                return Math.max(t,1e-3);
            }
            t=nt;
            x=nx; y=ny; z=nz;
        }
        p.set((float)x,(float)y,(float)z);
        v.zero();
        return t;
    }
    /** The top of what is below this place, up to a hand's breadth away. */
    private double ground(double x,double y,double z,double half) {
        double high=y-half,low=high-.16;
        if (room.solid(x,high,z)) return high;
        for (int i=0;i<9;i++) {
            double middle=(high+low)*.5;
            if (room.solid(x,middle,z)) low=middle;
            else high=middle;
        }
        return high;
    }

    // ---- The blood ----
    private void blood() {
        var p=new Vector3f();
        var v=new Vector3f();
        Vector3f way=new Vector3f(),origin=new Vector3f();
        float reach=0;
        for (int i=0;i<DROPS;i++) {
            int row=VOXELS+i;
            double begin=0;
            // Mist is nearly everything, a large drop is rare.
            float luck=dice.nextFloat(),size=.0034f+.0062f*luck+.026f*(float)Math.pow(luck,9);
            if (i<900) {
                // It leaves in threads that tear on the way, so a dozen drops fly behind each other.
                if (i%12==0) {
                    float fast=dice.nextFloat();
                    reach=(1.3f+8.5f*fast*fast)*(i%108==0?-.35f:1);
                    float wide=.55f+.30f*Math.abs(reach);
                    way.set(from.aim).mul(reach).add(side(wide)*.66f,1.0f+side(wide)*.62f+1.7f*dice.nextFloat(),side(wide)*.66f);
                    origin.set(from.head).add(side(3.2f*PIXEL),side(3.2f*PIXEL),side(3.2f*PIXEL));
                }
                float along=.62f+.045f*(i%12)+side(.03f),loose=.05f+.16f*dice.nextFloat()*dice.nextFloat();
                v.set(way).mul(along).add(side(loose),side(loose),side(loose));
                p.set(origin).add(side(.4f*PIXEL),side(.4f*PIXEL),side(.4f*PIXEL));
                if (i%12==11) size=size*1.6f+.006f*dice.nextFloat();
            } else if (i<1060) {
                // All around, heavy.
                double turn=dice.nextFloat()*Math.TAU;
                float out=.2f+2.0f*luck;
                v.set((float)Math.cos(turn)*out,.9f+3.4f*dice.nextFloat(),(float)Math.sin(turn)*out);
                p.set(from.head).add(side(2*PIXEL),-2*PIXEL,side(2*PIXEL));
                size*=1.35f;
            } else {
                // The heart goes on beating for a moment while the body falls.
                float beat=(i-1060)/440f;
                begin=.06+1.35*beat+.02*dice.nextFloat();
                float strong=(float)(.30+.70*Math.pow(Math.abs(Math.sin(begin*7.2)),3))*(1-.75f*beat);
                if (i%7==0) way.set(side(.55f),side(.35f),side(.55f));
                var neck=from.poses.neck((float)begin,p);
                v.set(neck).mul(2.9f*strong*(.75f+.35f*dice.nextFloat())).add(way).add(side(.10f),.5f*strong+side(.10f),side(.10f));
                size*=1.15f;
            }
            drop(row,p,v,begin,size);
        }
    }
    private void drop(int row,Vector3f p,Vector3f v,double begin,float size) {
        final double step=1/120.;
        put(0,row,p.x,p.y,p.z,begin);
        put(1,row,v.x,v.y,v.z,size);
        double x=p.x,y=p.y,z=p.z,t=0;
        while (t<2.6) {
            double nt=t+step,nx=p.x+v.x*nt,ny=p.y+v.y*nt-.5*GRAVITY*nt*nt,nz=p.z+v.z*nt;
            if (room.solid(nx,ny,nz)) {
                boolean fast=Math.hypot(v.x,v.z)>.05;
                // Which side of the block it was.
                int side=room.solid(x,ny,z)?1:fast && room.solid(nx,y,z)?0:2;
                double way=side==0?v.x:side==1?v.y-GRAVITY*nt:v.z,a=0,b=1;
                for (int i=0;i<8;i++) {
                    double m=(a+b)*.5;
                    if (room.solid(side==0?x+(nx-x)*m:x,side==1?y+(ny-y)*m:y,side==2?z+(nz-z)*m:z)) b=m;
                    else a=m;
                }
                if (side==0) x+=(nx-x)*a;
                else if (side==1) y+=(ny-y)*a;
                else z+=(nz-z)*a;
                float hard=(float)Math.min(1,Math.abs(way)/7),stain=size*(3.6f+5.5f*hard+7*(float)Math.pow(dice.nextFloat(),3))+(row%31==0?.05f+.10f*dice.nextFloat():0);
                stain=fit(x,y,z,side,way>0?1:-1,stain);
                put(2,row,x,y,z,begin+t);
                put(3,row,side==0?-Math.signum(way):0,side==1?-Math.signum(way):0,side==2?-Math.signum(way):0,stain);
                return;
            }
            t=nt;
            x=nx; y=ny; z=nz;
        }
        put(2,row,x,y,z,begin+t);
    }
    /** A stain does not reach over the edge of its block. */
    private float fit(double x,double y,double z,int side,int way,float size) {
        for (int tries=0;tries<5;tries++) {
            boolean whole=true;
            for (int i=0;i<4 && whole;i++) {
                double a=(i&1)==0?-size:size,b=(i&2)==0?-size:size,in=way*.03;
                double px=side==0?x+in:x+a,py=side==1?y+in:side==0?y+a:y+b,pz=side==2?z+in:z+b;
                double ox=side==0?x-in:px,oy=side==1?y-in:py,oz=side==2?z-in:pz;
                whole=room.solid(px,py,pz) && !room.solid(ox,oy,oz);
            }
            if (whole) return size;
            size*=.62f;
        }
        return size;
    }
    /** How far a puddle can spread here. */
    float puddle(float x,float y,float z,float most) {
        while (most>.12f && fit(x,y+.005,z,1,-1,most)<most) most*=.85f;
        return most;
    }

    // ---- The helmet and the case ----
    private Track body(Vector3f p,Quaternionf turn,Vector3f v,Vector3f spin,float half,float spring) {
        final int inner=3,most=5*Track.RATE;
        final float step=1f/(Track.RATE*inner);
        var all=new float[7*(most+1)];
        float touch=-1;
        boolean still=false;
        var rest=new Quaternionf();
        for (int n=0;n<=most;n++) {
            int at=7*n;
            all[at]=p.x; all[at+1]=p.y; all[at+2]=p.z;
            all[at+3]=turn.x; all[at+4]=turn.y; all[at+5]=turn.z; all[at+6]=turn.w;
            for (int k=0;k<inner;k++) {
                if (!still) {
                    v.y-=GRAVITY*step;
                    boolean hit=false;
                    if (room.solid(p.x+v.x*step+Math.copySign(half,v.x),p.y,p.z)) { v.x*=-spring; hit=true; }
                    if (room.solid(p.x,p.y,p.z+v.z*step+Math.copySign(half,v.z))) { v.z*=-spring; hit=true; }
                    if (room.solid(p.x,p.y+v.y*step+Math.copySign(half,v.y),p.z)) {
                        if (v.y<0) p.y=(float)ground(p.x,p.y,p.z,half)+half;
                        hit=true;
                        v.y*=-spring;
                        v.x*=.72f;
                        v.z*=.72f;
                        if (Math.abs(v.y)<.8f) {
                            still=true;
                            v.y=0;
                            rest.set(flat(turn));
                        }
                    }
                    if (hit) {
                        if (touch<0) touch=(n*inner+k)*step;
                        // The ground lets it roll another way.
                        spin.mul(.55f).add(v.z*2.2f+side(1.2f),side(1.5f),-v.x*2.2f+side(1.2f));
                    }
                    p.add(v.x*step,still?0:v.y*step,v.z*step);
                    float w=spin.length();
                    if (w>1e-3f) turn.premul(new Quaternionf().rotationAxis(w*step,spin.x/w,spin.y/w,spin.z/w)).normalize();
                } else {
                    // It slides on a little and comes to lie on a side.
                    v.x*=.965f;
                    v.z*=.965f;
                    if (!room.solid(p.x+v.x*step+Math.copySign(half,v.x),p.y,p.z) && room.solid(p.x+v.x*step,p.y-half-.05,p.z)) p.x+=v.x*step;
                    if (!room.solid(p.x,p.y,p.z+v.z*step+Math.copySign(half,v.z)) && room.solid(p.x,p.y-half-.05,p.z+v.z*step)) p.z+=v.z*step;
                    turn.slerp(rest,.055f);
                }
            }
        }
        return new Track(all,most+1,touch);
    }
    /** The closest turn in which one of the axes stands upright. */
    private static Quaternionf flat(Quaternionf turn) {
        var best=new Vector3f();
        float most=0;
        for (int i=0;i<3;i++) {
            var axis=turn.transform(new Vector3f(i==0?1:0,i==1?1:0,i==2?1:0));
            if (Math.abs(axis.y)>most) {
                most=Math.abs(axis.y);
                best.set(axis);
            }
        }
        return new Quaternionf().rotationTo(best,new Vector3f(0,Math.signum(best.y),0)).mul(turn);
    }
}
