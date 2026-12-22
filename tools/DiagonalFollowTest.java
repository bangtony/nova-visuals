package nova.visuals;

import net.minecraft.world.phys.AABB;

/** Corner crossings must not visit the side block, even during a second diagonal step. */
public final class DiagonalFollowTest {
    private static final AABB START=new AABB(-100,64,30,-99,65,31);

    private static void crossing(int fps,int speed,int x,int y,int z) {
        OutlineMotion motion=new OutlineMotion();
        motion.advance(START,0,speed);
        AABB side=START.move(x,0,0);
        AABB end=START.move(x,y,z);
        double previous=0;
        for (int i=1;i<=fps*2;i++) {
            long time=i*1_000_000_000L/fps;
            AABB pos=motion.advance(time<=42_000_000?side:end,time,speed);
            double progress=(pos.minX-START.minX)/x;
            assert progress>=previous-1e-9 && progress<=1.0000001;
            assert Math.abs(pos.minY-START.minY-progress*y)<1e-8 : "Y drift at "+time;
            assert Math.abs(pos.minZ-START.minZ-progress*z)<1e-8 : "Z drift at "+time;
            previous=progress;
        }
        assert previous==1.;
    }

    public static void main(String[] args) {
        for (int fps:new int[]{30,60,144,240}) for(int speed:new int[]{25,100,300}) {
            crossing(fps,speed,1,1,0);
            crossing(fps,speed,-1,0,1);
            crossing(fps,speed,2,-1,-2);
        }
        var motion=new OutlineMotion();
        motion.advance(START,0,100);
        for(int i=1;i<=45;i++) {
            int step=(i-1)/9;
            boolean side=(i-1)%9<3;
            var pos=motion.advance(START.move(step+1,side?step:step+1,0),i*10_000_000L,100);
            assert Math.abs((pos.minX-START.minX)-(pos.minY-START.minY))<1e-8;
        }
        motion.reset();
        motion.advance(START,0,100);
        motion.advance(START.move(1,0,0),35_000_000,100);
        assert motion.advance(START,60_000_000,100).equals(START);
        System.out.println("Diagonal Follow OK");
    }
}
