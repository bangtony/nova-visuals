package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** The way of every shard, worked out once in the background when the enemy breaks.
 * Between two bounces a shard only falls, so a few numbers describe its whole flight
 * and the graphics card can draw any moment of it. */
final class ShatterFlight {
    /** Repeated in shatter.vsh. */
    static final int LEGS=4, BYTES=Shatter.MAX_SHARDS*(LEGS+1)*16;
    static final float GRAVITY=17;
    private static final float STEP=1/90f, RADIUS=.045f;
    private static final double LONGEST=9;

    /** Everything a flight needs, copied on the game thread. Places are relative to the anchor. */
    record Break(Level level,Vec3 anchor,float floor,float[] places,float[] normals,
                 float x,float y,float z,Vec3 push,Vec3 speed,float force,long seed,int style) {}

    private final Break b;
    private final BlockPos.MutableBlockPos block=new BlockPos.MutableBlockPos();
    private boolean blocks;
    private ShatterFlight(Break b) {
        this.b=b;
        blocks=b.level!=null;
    }

    static ByteBuffer plan(Break b) {
        var flight=new ShatterFlight(b);
        // The world can change under a background thread. The second try is enough in practice.
        for(int attempt=0;attempt<2;attempt++) {
            try { return flight.plan(); }
            catch(RuntimeException changed) { flight.blocks=attempt==0 && b.level!=null; }
        }
        flight.blocks=false;
        return flight.plan();
    }

    private ByteBuffer plan() {
        var out=ByteBuffer.allocateDirect(BYTES).order(ByteOrder.nativeOrder());
        var random=new Random(b.seed);
        int n=b.places.length/3;
        double cx=0,cy=0,cz=0;
        for(int i=0;i<n;i++) {
            cx+=b.places[3*i]/n;
            cy+=b.places[3*i+1]/n;
            cz+=b.places[3*i+2]/n;
        }
        for(int i=0;i<n;i++) {
            double x=b.places[3*i],y=b.places[3*i+1],z=b.places[3*i+2];
            double hx=x-b.x,hy=y-b.y,hz=z-b.z,far=Math.sqrt(hx*hx+hy*hy+hz*hz)+1e-4;
            double ox=x-cx,oy=(y-cy)*.45,oz=z-cz,out1=Math.sqrt(ox*ox+oy*oy+oz*oz)+1e-4;
            if(b.style==Shatter.QUANTUM || b.style==Shatter.DISPERSION) {
                wander(out,i,x,y,z,cx,cy,cz,random);
                continue;
            }
            double push=1.6+2.2*random.nextDouble(),open=1.5+2.1*random.nextDouble(),blast=2.6*Math.exp(-far*1.7);
            double vx=b.push.x*push+ox/out1*open+hx/far*blast+random.nextGaussian()*.45;
            double vy=b.push.y*push+oy/out1*open+hy/far*blast+1.2+2.5*random.nextDouble();
            double vz=b.push.z*push+oz/out1*open+hz/far*blast+random.nextGaussian()*.45;
            fly(out,i,x,y,z,vx*b.force+b.speed.x*.6,vy*b.force+b.speed.y*.3,vz*b.force+b.speed.z*.6,far,random);
        }
        return out;
    }

    /**
     * The pieces of two styles float. The first leg holds a goal and a turn, the second the way to the middle of the body and
     * the order of the piece. See shatter.vsh.
     */
    private void wander(ByteBuffer out,int i,double x,double y,double z,double cx,double cy,double cz,Random random) {
        int at=i*(LEGS+1)*16;
        double gx,gy,gz,turn,order=0;
        if(b.style==Shatter.QUANTUM) {
            // Even places on a sphere, the larger the force the wider. Low ones stay above the ground.
            int n=b.places.length/3;
            double up=1-2*(i+.5)/n,around=i*2.399963229728653,flat=Math.sqrt(1-up*up),wide=(.80+.45*random.nextDouble())*(.55+.45*b.force);
            gx=Math.cos(around)*flat*wide;
            gy=Math.max(up*wide*.92+.10,b.floor+.12-cy);
            gz=Math.sin(around)*flat*wide;
            // A wall is no place for a piece, so it takes a nearer one.
            for(int k=0;k<4 && b.level!=null && solid(cx+gx,cy+gy,cz+gz);k++) {
                gx*=.7;
                gy*=.7;
                gz*=.7;
            }
            turn=(random.nextInt(4)==0?-1:1)*(.45+.75*random.nextDouble());
        } else {
            double wind=(1.0+1.3*random.nextDouble())*(.35+.65*b.force),l=Math.hypot(b.push.x,b.push.z);
            gx=(l<1e-4?0:b.push.x/l)*wind+random.nextGaussian()*.16;
            gy=(.35+.85*random.nextDouble())*(.35+.65*b.force);
            gz=(l<1e-4?0:b.push.z/l)*wind+random.nextGaussian()*.16;
            turn=random.nextDouble()*Math.PI*2;
            // From the head down, and a little unevenly.
            order=Math.clamp(.82*(1-(y-b.floor)/1.9)+.18*random.nextDouble(),0.,1.);
        }
        put(out,at,gx,gy,gz,turn);
        put(out,at+16,cx-x,cy-y,cz-z,order);
        put(out,at+32,0,0,0,0);
        put(out,at+48,0,0,0,0);
        double tx=random.nextGaussian(),ty=random.nextGaussian(),tz=random.nextGaussian(),l=Math.sqrt(tx*tx+ty*ty+tz*tz)+1e-4,
                angle=Math.PI*(1.2+2.6*random.nextDouble());
        put(out,at+16*LEGS,tx/l*angle,ty/l*angle,tz/l*angle,.012*random.nextDouble());
    }

    private void fly(ByteBuffer out,int i,double x,double y,double z,double vx,double vy,double vz,double far,Random random) {
        int at=i*(LEGS+1)*16,leg=0;
        double time=0,legTime=0,sx=x,sy=y,sz=z;
        // A shard that starts inside a wall is free until it has left it.
        boolean free=solid(x,y,z);
        double rest=LONGEST;
        while(time<LONGEST) {
            time+=STEP;
            legTime+=STEP;
            double nx=sx+vx*legTime,ny=sy+vy*legTime-.5*GRAVITY*legTime*legTime,nz=sz+vz*legTime;
            double fall=vy-GRAVITY*legTime;
            boolean hit=solid(nx+RADIUS*Math.signum(vx),ny+RADIUS*Math.signum(fall),nz+RADIUS*Math.signum(vz));
            if(free) {
                free=hit;
                hit=false;
            }
            if(!hit) {
                x=nx; y=ny; z=nz;
                continue;
            }
            // Which side was hit: move along one axis at a time.
            boolean down=solid(x,ny+RADIUS*Math.signum(fall),z);
            boolean wallX=solid(nx+RADIUS*Math.signum(vx),y,z),wallZ=solid(x,y,nz+RADIUS*Math.signum(vz));
            if(!down && !wallX && !wallZ) wallX=wallZ=true;
            // The shader follows the same path, so the leg ends where this step began.
            double end=time-STEP;
            put(out,at+16*leg++,vx,vy,vz,end);
            double lost=.5+.2*random.nextDouble();
            vx*=wallX?-.45:lost;
            vz*=wallZ?-.45:lost;
            vy=down?-fall*(.26+.2*random.nextDouble()):fall;
            sx=x; sy=y; sz=z;
            legTime=0;
            time=end;
            if(leg==LEGS || down && fall<0 && vy<.75) {
                rest=end;
                break;
            }
        }
        if(rest==LONGEST && leg<LEGS) put(out,at+16*leg++,vx,vy,vz,LONGEST);
        for(;leg<LEGS;leg++) put(out,at+16*leg,0,0,0,rest);

        // Turn end over end, and come to rest lying flat on the ground.
        double nx=b.normals[3*i],ny=b.normals[3*i+1],nz=b.normals[3*i+2];
        double ax=-nz,az=nx,l=Math.hypot(ax,az),tilt=Math.acos(Math.clamp(ny,-1.,1.));
        if(l<.15) {
            double turn=random.nextDouble()*Math.PI*2;
            ax=Math.cos(turn);
            az=Math.sin(turn);
            tilt=0;
        } else { ax/=l; az/=l; }
        double halves=Math.max(1,Math.round((3.5+8*random.nextDouble())*Math.min(rest,3)/Math.PI));
        double angle=(tilt+Math.PI*(random.nextBoolean()?halves:-halves))*(rest==LONGEST?LONGEST/3:1);
        put(out,at+16*LEGS,ax*angle,0,az*angle,far*.075+.03*random.nextDouble());
    }
    /** The same way that shatter.vsh takes. Returns the seconds since this shard came loose. */
    static float at(ByteBuffer path,float[] places,int id,float since,int style,float life,org.joml.Vector3f out) {
        int at=id*(LEGS+1)*16;
        out.set(places[3*id],places[3*id+1],places[3*id+2]);
        // The enemy is still frozen, and its flight is being worked out.
        if(path==null) return 0;
        float t=since-path.getFloat(at+16*LEGS+12),past=0;
        if(style==Shatter.QUANTUM || style==Shatter.DISPERSION) {
            float gx=path.getFloat(at),gy=path.getFloat(at+4),gz=path.getFloat(at+8),turn=path.getFloat(at+12),order=path.getFloat(at+28);
            if(t<=0) return t;
            if(style==Shatter.DISPERSION) {
                t-=order*.52f*life;
                float k=Math.clamp(t/(.48f*life),0f,1f),way=k*(.30f+.70f*k);
                out.add(gx*way,gy*way,gz*way);
                return Math.max(0,t);
            }
            float home=Math.clamp((t/life-.60f)/.37f,0f,1f);
            home*=home*(3-2*home);
            home*=home;
            float burst=1-(1+10*t)*(float)Math.exp(-10*t),a=turn*t+4*home*Math.signum(turn),c=(float)Math.cos(a),s=(float)Math.sin(a);
            float hx=path.getFloat(at+16),hy=path.getFloat(at+20),hz=path.getFloat(at+24);
            float rx=c*gx-s*gz,rz=s*gx+c*gz,left=1-home;
            out.add(hx+(-hx+(rx+hx)*burst)*left,hy+(-hy+(gy+hy)*burst)*left,hz+(-hz+(rz+hz)*burst)*left);
            return t;
        }
        for(int i=0;i<LEGS && t>0;i++) {
            float end=path.getFloat(at+16*i+12),e=Math.min(t,end)-past;
            if(e>0) out.add(path.getFloat(at+16*i)*e,path.getFloat(at+16*i+4)*e-.5f*GRAVITY*e*e,path.getFloat(at+16*i+8)*e);
            if(t<=end) break;
            past=end;
        }
        return t;
    }
    private static void put(ByteBuffer out,int at,double x,double y,double z,double w) {
        out.putFloat(at,(float)x).putFloat(at+4,(float)y).putFloat(at+8,(float)z).putFloat(at+12,(float)w);
    }

    private boolean solid(double x,double y,double z) {
        if(!blocks) return y<b.floor;
        x+=b.anchor.x;
        y+=b.anchor.y;
        z+=b.anchor.z;
        block.set(x,y,z);
        var state=b.level.getBlockState(block);
        if(state.isAir()) return false;
        var shape=state.getCollisionShape(b.level,block);
        if(shape.isEmpty()) return false;
        if(shape==Shapes.block()) return true;
        double lx=x-block.getX(),ly=y-block.getY(),lz=z-block.getZ();
        for(var box:shape.toAabbs())
            if(lx>=box.minX && lx<=box.maxX && ly>=box.minY && ly<=box.maxY && lz>=box.minZ && lz<=box.maxZ) return true;
        return false;
    }
}
