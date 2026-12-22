package nova.visuals;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * The flight of an ender pearl. The game moves it once per tick: gravity, drag, then a straight step.
 * The sum of those steps has a closed form, so any point of the path costs a few multiplications.
 */
final class PearlPath {
    static final double THROW=1.5,GRAVITY=.03,AIR=.99,WATER=.8;
    /** Stretches of air and water that one path can have. Repeated in pearl.glsl. */
    static final int LEGS=4;
    private static final int LIMIT=400;
    static final double NEVER=1e6;

    /** Where a path ends and where it enters or leaves water. It never changes once it is made. */
    record Hit(boolean wet,int[] turns,double ticks,boolean surface,double x,double y,double z,float nx,float ny,float nz) {}

    // Place and speed at the start of each leg, its drag and its first tick.
    final double[] place=new double[3*LEGS],speed=new double[3*LEGS],drag=new double[LEGS],from=new double[LEGS];
    final double[] point=new double[3],pace=new double[3];

    private static double sum(double d,double n) { return d*(1-Math.pow(d,n))/(1-d); }

    void launch(double x,double y,double z,double vx,double vy,double vz,Hit hit) {
        place[0]=x; place[1]=y; place[2]=z;
        speed[0]=vx; speed[1]=vy; speed[2]=vz;
        drag[0]=hit!=null && hit.wet?WATER:AIR;
        for(int i=1;i<LEGS;i++) from[i]=NEVER;
        if(hit==null) return;
        for(int i=0;i<hit.turns.length;i++) {
            // The last point of one leg is the first one of the next.
            double n=hit.turns[i]-from[i],d=drag[i],k=Math.pow(d,n);
            at(hit.turns[i]);
            for(int axis=0;axis<3;axis++) {
                place[3*i+3+axis]=point[axis];
                speed[3*i+3+axis]=speed[3*i+axis]*k;
            }
            speed[3*i+4]-=GRAVITY*sum(d,n);
            drag[i+1]=d==AIR?WATER:AIR;
            from[i+1]=hit.turns[i];
        }
    }
    private int leg(double tick) {
        int leg=0;
        while(leg<LEGS-1 && tick>from[leg+1]) leg++;
        return leg;
    }
    /** Writes the place at this tick into {@link #point}. Ticks may have a fraction. */
    double[] at(double tick) {
        int leg=leg(tick);
        double d=drag[leg],n=tick-from[leg],s=sum(d,n);
        for(int axis=0;axis<3;axis++) point[axis]=place[3*leg+axis]+speed[3*leg+axis]*s;
        point[1]-=GRAVITY*d/(1-d)*(n-s);
        return point;
    }
    /** How fast the place changes at this tick. */
    double[] pace(double tick) {
        int leg=leg(tick);
        double d=drag[leg],k=-Math.log(d)*Math.pow(d,tick-from[leg]+1)/(1-d);
        for(int axis=0;axis<3;axis++) pace[axis]=speed[3*leg+axis]*k;
        pace[1]-=GRAVITY*d/(1-d)*(1-k);
        return pace;
    }
    /** The aim moves on while the blocks are being read. Meets the surface that was found with the path of this very frame. */
    double meet(Hit hit) {
        double n=hit.ticks;
        if(!hit.surface) return n;
        for(int i=0;i<3;i++) {
            at(n);
            pace(n);
            double way=(point[0]-hit.x)*hit.nx+(point[1]-hit.y)*hit.ny+(point[2]-hit.z)*hit.nz;
            double rate=pace[0]*hit.nx+pace[1]*hit.ny+pace[2]*hit.nz;
            if(Math.abs(rate)<1e-3) return hit.ticks;
            n-=way/rate;
        }
        return Math.abs(n-hit.ticks)<1.5 && n>0?n:hit.ticks;
    }

    private static boolean wet(Level level,BlockPos.MutableBlockPos pos,double x,double y,double z) {
        pos.set(x,y,z);
        var fluid=level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && y<pos.getY()+fluid.getHeight(level,pos);
    }

    /**
     * Follows the pearl step by step. Runs on a worker thread and reads only blocks.
     * @param bodies boxes of everything that can be hit, six numbers each
     * @param own box of the player. The pearl passes through it until it has left.
     */
    static Hit trace(Level level,double x,double y,double z,double vx,double vy,double vz,double[] bodies,double[] own) {
        var pos=new BlockPos.MutableBlockPos();
        boolean start=wet(level,pos,x,y,z),wet=start,left=false;
        int[] turns=new int[LEGS-1];
        int count=0;
        double[] face=new double[4];
        for(int tick=0;tick<LIMIT;tick++) {
            double d=wet?WATER:AIR;
            vx*=d;
            vy=(vy-GRAVITY)*d;
            vz*=d;
            var from=new Vec3(x,y,z);
            var hit=level.clip(new ClipContext(from,new Vec3(x+vx,y+vy,z+vz),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
            face[0]=2;
            if(hit.getType()!=HitResult.Type.MISS) {
                var side=hit.getDirection();
                face[0]=Math.sqrt(hit.getLocation().distanceToSqr(from)/(vx*vx+vy*vy+vz*vz));
                face[1]=side.getStepX();
                face[2]=side.getStepY();
                face[3]=side.getStepZ();
            }
            double margin=Math.clamp((tick-2)/20.,0,.3);
            for(int i=0;i<bodies.length;i+=6) meet(bodies,i,margin,x,y,z,vx,vy,vz,face);
            if(own!=null) {
                if(left) meet(own,0,margin,x,y,z,vx,vy,vz,face);
                else left=x<own[0]-1 || x>own[3]+1 || y<own[1]-1 || y>own[4]+1 || z<own[2]-1 || z>own[5]+1;
            }
            if(face[0]<=1) {
                double t=face[0];
                return new Hit(start,java.util.Arrays.copyOf(turns,count),Math.max(tick+t,.02),true,
                        x+vx*t,y+vy*t,z+vz*t,(float)face[1],(float)face[2],(float)face[3]);
            }
            x+=vx;
            y+=vy;
            z+=vz;
            if(y<level.getMinY()-24) return new Hit(start,java.util.Arrays.copyOf(turns,count),tick+1,false,x,y,z,0,1,0);
            boolean next=wet(level,pos,x,y,z);
            if(next!=wet && count<turns.length) {
                wet=next;
                turns[count++]=tick+1;
            }
        }
        return new Hit(start,java.util.Arrays.copyOf(turns,count),LIMIT,false,x,y,z,0,1,0);
    }
    /** Keeps the closest side of a box that the step crosses: its share of the step and its direction. */
    private static void meet(double[] boxes,int at,double margin,double x,double y,double z,double vx,double vy,double vz,double[] face) {
        double in=-1e9,out=1e9;
        int side=0;
        for(int axis=0;axis<3;axis++) {
            double p=axis==0?x:axis==1?y:z,v=axis==0?vx:axis==1?vy:vz;
            double low=boxes[at+axis]-margin,high=boxes[at+3+axis]+margin;
            if(Math.abs(v)<1e-9) {
                if(p<low || p>high) return;
                continue;
            }
            double a=((v>0?low:high)-p)/v,b=((v>0?high:low)-p)/v;
            if(a>in) { in=a; side=axis; }
            out=Math.min(out,b);
        }
        if(in>out || in<0 || in>=face[0] || in>1) return;
        face[0]=in;
        for(int axis=0;axis<3;axis++) face[1+axis]=0;
        face[1+side]=-Math.signum(side==0?vx:side==1?vy:vz);
    }
}
