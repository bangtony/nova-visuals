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
            double push=1.6+2.2*random.nextDouble(),open=1.5+2.1*random.nextDouble(),blast=2.6*Math.exp(-far*1.7);
            double vx=b.push.x*push+ox/out1*open+hx/far*blast+random.nextGaussian()*.45;
            double vy=b.push.y*push+oy/out1*open+hy/far*blast+1.2+2.5*random.nextDouble();
            double vz=b.push.z*push+oz/out1*open+hz/far*blast+random.nextGaussian()*.45;
            if(b.style==Shatter.QUANTUM) {
                // Fan out around the full circle even for pieces along the centre of a limb.
                // Keep low shards clear of the floor until the burst has spread out.
                double angle=i*2.399963229728653+random.nextDouble()*.85;
                double up=(y-b.floor<.45?.18:-.14)+random.nextDouble()*.80;
                double kick=8.5+random.nextDouble()*5.0;
                double horizontal=kick*Math.sqrt(1-up*up);
                vx=Math.cos(angle)*horizontal;
                vy=up*kick;
                vz=Math.sin(angle)*horizontal;
            } else if(b.style==Shatter.DISPERSION) {
                // A short upward spiral before gravity takes over. Keep the impact direction.
                double turn=1.6*random.nextDouble();
                vx=vx*.40-oz/out1*turn;
                vz=vz*.40+ox/out1*turn;
                vy=2.1+random.nextDouble()*2.9+vy*.16;
            }
            fly(out,i,x,y,z,vx*b.force+b.speed.x*.6,vy*b.force+b.speed.y*.3,vz*b.force+b.speed.z*.6,far,random);
        }
        return out;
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
        double delay=switch(b.style) {
            case Shatter.QUANTUM -> .012*random.nextDouble();
            case Shatter.DISPERSION -> Math.min(.31,far*.13)+.12*random.nextDouble();
            default -> far*.075+.03*random.nextDouble();
        };
        put(out,at+16*LEGS,ax*angle,0,az*angle,delay);
    }
    /** The same way that shatter.vsh takes. Returns the seconds since this shard came loose. */
    static float at(ByteBuffer path,float[] places,int id,float since,org.joml.Vector3f out) {
        int at=id*(LEGS+1)*16;
        out.set(places[3*id],places[3*id+1],places[3*id+2]);
        // The enemy is still frozen, and its flight is being worked out.
        if(path==null) return 0;
        float t=since-path.getFloat(at+16*LEGS+12),past=0;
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
