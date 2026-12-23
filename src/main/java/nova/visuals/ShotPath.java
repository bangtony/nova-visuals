package nova.visuals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** The flight of arrows, tridents and everything that can be thrown, tick by tick as the game moves them. */
final class ShotPath {
    /** Gravity, what is left of the speed after a tick in air and in water, and whether the step comes before both. */
    enum Kind {
        ARROW(.05,.99,.6,true,MenuIcon.BOW), TRIDENT(.05,.99,.99,true,MenuIcon.TRIDENT), THROWN(.03,.99,.8,false,MenuIcon.THROW),
        POTION(.05,.99,.8,false,MenuIcon.POTION), BOTTLE(.07,.99,.8,false,MenuIcon.POTION), WIND(0,1,1,false,MenuIcon.SPIRAL);

        final double gravity,air,water;
        final boolean arrow;
        final MenuIcon icon;
        Kind(double gravity,double air,double water,boolean arrow,MenuIcon icon) {
            this.gravity=gravity;
            this.air=air;
            this.water=water;
            this.arrow=arrow;
            this.icon=icon;
        }
    }
    /** Long enough for an arrow that is shot straight up. */
    static final int LIMIT=240;

    /**
     * Where a flight ends. The turns are the ticks after which it enters or leaves water. The body is the number of the box that
     * stops it, below 0 for a block. It never changes once it is made.
     */
    record Hit(boolean wet,int[] turns,double ticks,boolean surface,double x,double y,double z,double nx,double ny,double nz,int body) {}
    /** What a step can meet. Writes the share of the step and the direction of the side when that is closer than what is known. */
    interface Solid { void meet(double x,double y,double z,double vx,double vy,double vz,double[] face); }

    // The place after every tick of the last flight.
    final double[] places=new double[3*(LIMIT+1)];
    private double x,y,z,vx,vy,vz;
    private void step(Kind kind,boolean wet) {
        if (kind.arrow) {
            if (wet) slow(kind.water);
        } else {
            vy-=kind.gravity;
            slow(wet?kind.water:kind.air);
        }
    }
    private void after(Kind kind,boolean wet) {
        if (!kind.arrow) return;
        if (!wet) slow(kind.air);
        vy-=kind.gravity;
    }
    private void slow(double part) {
        vx*=part;
        vy*=part;
        vz*=part;
    }
    private void start(double x,double y,double z,double vx,double vy,double vz) {
        this.x=x; this.y=y; this.z=z;
        this.vx=vx; this.vy=vy; this.vz=vz;
    }

    /** Runs on a worker thread and reads only blocks. */
    static Hit trace(Level level,Kind kind,double x,double y,double z,double vx,double vy,double vz,double[] bodies) {
        var pos=new BlockPos.MutableBlockPos();
        return new ShotPath().trace(kind,x,y,z,vx,vy,vz,bodies,level.getMinY()-24,(px,py,pz)->PearlPath.wet(level,pos,px,py,pz),(fx,fy,fz,sx,sy,sz,face)->{
            var from=new Vec3(fx,fy,fz);
            var hit=level.clip(new ClipContext(from,new Vec3(fx+sx,fy+sy,fz+sz),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
            if (hit.getType()==HitResult.Type.MISS) return;
            var side=hit.getDirection();
            face[0]=Math.sqrt(hit.getLocation().distanceToSqr(from)/Math.max(1e-12,sx*sx+sy*sy+sz*sz));
            face[1]=side.getStepX();
            face[2]=side.getStepY();
            face[3]=side.getStepZ();
        });
    }
    interface Water { boolean at(double x,double y,double z); }
    Hit trace(Kind kind,double x,double y,double z,double vx,double vy,double vz,double[] bodies,double floor,Water water,Solid solid) {
        start(x,y,z,vx,vy,vz);
        boolean first=water.at(x,y,z),wet=first;
        var turns=new int[8];
        int count=0;
        var face=new double[4];
        for (int tick=0;tick<LIMIT;tick++) {
            step(kind,wet);
            face[0]=2;
            solid.meet(this.x,this.y,this.z,this.vx,this.vy,this.vz,face);
            double margin=Math.clamp((tick-2)/20.,0,.3);
            int body=-1;
            for (int i=0;i<bodies.length;i+=6) {
                double before=face[0];
                PearlPath.meet(bodies,i,margin,this.x,this.y,this.z,this.vx,this.vy,this.vz,face);
                if (face[0]<before) body=i/6;
            }
            if (face[0]<=1) {
                double t=face[0];
                return new Hit(first,java.util.Arrays.copyOf(turns,count),Math.max(tick+t,.02),true,
                        this.x+this.vx*t,this.y+this.vy*t,this.z+this.vz*t,face[1],face[2],face[3],body);
            }
            move();
            if (this.y<floor) return new Hit(first,java.util.Arrays.copyOf(turns,count),tick+1,false,this.x,this.y,this.z,0,1,0,-1);
            after(kind,wet);
            boolean next=water.at(this.x,this.y,this.z);
            if (next!=wet && count<turns.length) {
                wet=next;
                turns[count++]=tick+1;
            }
        }
        return new Hit(first,java.util.Arrays.copyOf(turns,count),LIMIT,false,this.x,this.y,this.z,0,1,0,-1);
    }
    private void move() {
        x+=vx;
        y+=vy;
        z+=vz;
    }

    /**
     * The flight of this very frame, up to the surface that the last search has found. The aim has moved on since then, so the
     * end is where the new flight meets the same surface. Returns its tick.
     */
    double fly(Kind kind,double x,double y,double z,double vx,double vy,double vz,Hit hit) {
        start(x,y,z,vx,vy,vz);
        boolean wet=hit.wet;
        int turn=0,last=Math.min(LIMIT,(int)Math.ceil(hit.ticks)+2);
        double end=hit.ticks,best=2,before=0;
        for (int tick=0;;tick++) {
            places[3*tick]=this.x;
            places[3*tick+1]=this.y;
            places[3*tick+2]=this.z;
            if (hit.surface) {
                double way=(this.x-hit.x)*hit.nx+(this.y-hit.y)*hit.ny+(this.z-hit.z)*hit.nz;
                if (tick>0 && before>0 && way<=0) {
                    double at=tick-1+before/(before-way);
                    if (Math.abs(at-hit.ticks)<best) {
                        best=Math.abs(at-hit.ticks);
                        end=at;
                    }
                }
                before=way;
            }
            if (tick==last) return Math.min(end,last);
            step(kind,wet);
            move();
            after(kind,wet);
            if (turn<hit.turns.length && tick+1==hit.turns[turn]) {
                wet=!wet;
                turn++;
            }
        }
    }
    /** A place between two ticks. */
    double at(double tick,int axis) {
        int i=Math.clamp((int)tick,0,LIMIT-1);
        double a=places[3*i+axis];
        return a+(places[3*i+3+axis]-a)*(tick-i);
    }
}
