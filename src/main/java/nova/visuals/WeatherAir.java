package nova.visuals;

import java.util.Random;

/** The air of one place: its wind, what falls through it and what has already settled. The world has one, the settings window its own. */
final class WeatherAir {
    static final int SNOW=0,BLIZZARD=1,DRIZZLE=2,AUTUMN=3;
    /** The way of the air begins again after this many blocks. The shader has boxes and speeds that fit into it. */
    private static final double REPEAT=256;
    private final Random random=new Random();

    /** Blocks in a second. */
    double windX,windZ,fall;
    double wayX,wayY,wayZ;
    /** The two layers of the drifting fog, in parts of their picture. */
    double aX,aZ,bX,bZ;
    /** How much there is of everything, from 0 to 1. */
    double shown,storm,snow,leaves,wet,rain;
    /** Autumn: 1 when leaves fall instead of flakes, how far trees and grass have turned, the leaves that one sees, seconds since the first one. */
    double leaf,trees,grass,litter,season;
    /** A wind for leaves, without its gusts. */
    double leanX,leanZ;
    double seconds;
    private double angle=random.nextDouble()*Math.PI*2,goal=angle,next=20,gust=1,strong,gustGoal=1,gustNext=3;
    private double phase=random.nextDouble()*100;

    /** What the settings ask for. All from 0 to 1, but the speeds are blocks in a second and the times seconds. */
    record Wish(int mode,boolean on,double wind,double restless,double fall,double settle,boolean ground,boolean leaves,boolean wet,boolean trees,boolean grass) {}

    private static double toward(double now,double goal,double seconds,double dt) { return goal+(now-goal)*Math.exp(-dt/seconds); }
    /** A straight way, so that something is really finished. */
    private static double walk(double now,double goal,double seconds,double dt) {
        double step=dt/seconds;
        return now<goal?Math.min(goal,now+step):Math.max(goal,now-step);
    }

    void step(double dt,Wish w) {
        seconds=(seconds+dt)%4096;
        phase+=dt;
        boolean rains=w.mode==DRIZZLE,autumn=w.mode==AUTUMN;
        shown=walk(shown,w.on?1:0,w.on?2.2:1.6,dt);
        // One kind has to end before the other begins, a drop never turns into a flake.
        rain=shown<=0?rains?1:0:walk(rain,rains?1:0,2.4,dt);
        leaf=shown<=0 && litter<=0?autumn?1:0:walk(leaf,autumn?1:0,2.4,dt);
        litter=walk(litter,w.on && autumn?1:0,1.1,dt);
        season=litter<=0?0:season+dt;
        double turn=w.on && autumn?w.settle:w.on?6:1.6;
        trees=walk(trees,w.on && autumn && w.trees?1:0,turn,dt);
        grass=walk(grass,w.on && autumn && w.grass?1:0,turn,dt);
        storm=toward(storm,w.mode==BLIZZARD?1:0,1.8,dt);
        // Snow comes slowly and melts quicker. Leaves carry it a little later than the ground.
        double melt=w.on?9:1.4;
        boolean lies=w.on && !rains && !autumn;
        snow=walk(snow,lies && w.ground?1:0,lies && w.ground?w.settle:melt,dt);
        leaves=walk(leaves,lies && w.leaves?1:0,lies && w.leaves?w.settle*1.25:melt,dt);
        wet=walk(wet,w.on && rains && w.wet?1:0,w.on && rains?Math.min(14,w.settle*.2):w.on?20:1.4,dt);

        // Now and then the wind turns to another side and stays there for a while. In between it only wanders a little.
        next-=dt;
        if (next<=0) {
            next=18+random.nextDouble()*45;
            goal+=(random.nextBoolean()?1:-1)*(.6+1.9*random.nextDouble())*w.restless;
        }
        angle=toward(angle,goal,3.4,dt);
        double wander=w.restless*(.34*Math.sin(phase*.113)+.22*Math.sin(phase*.271+1.7)+.10*Math.sin(phase*.83+.4));
        gustNext-=dt;
        if (gustNext<=0) {
            // Mostly calm, sometimes a gust, and after it often a moment without any wind.
            double luck=random.nextDouble();
            gustGoal=luck<.22?1.7+.7*random.nextDouble():luck<.45?.25+.25*random.nextDouble():.7+.6*random.nextDouble();
            gustNext=gustGoal>1.6?1.2+1.6*random.nextDouble():2.5+5*random.nextDouble();
        }
        gust=toward(gust,1+(gustGoal-1)*Math.min(1,.35+w.restless),gustGoal>gust?.7:1.6,dt);
        strong=toward(strong,w.wind,1.2,dt);
        double speed=strong*gust*(1+.12*Math.sin(phase*1.9)*w.restless),way=angle+wander;
        windX=Math.cos(way)*speed;
        windZ=Math.sin(way)*speed;
        leanX=toward(leanX,windX,3,dt);
        leanZ=toward(leanZ,windZ,3,dt);
        fall=toward(fall==0?w.fall:fall,w.fall*(1-.10*Math.min(1,(gust-1)*w.restless)),.8,dt);
        wayX=(wayX+windX*dt)%REPEAT;
        wayZ=(wayZ+windZ*dt)%REPEAT;
        wayY=(wayY-fall*dt)%REPEAT;
        // The picture of the fog moves against its own place. Its two layers have different speeds, so the clumps change their shape.
        aX=(aX-(windX*.80+.10)*dt/64)%1;
        aZ=(aZ-(windZ*.80+.06)*dt/64)%1;
        bX=(bX-(windZ*1.15-.12)*dt/32)%1;
        bZ=(bZ-(windX*1.15+.16)*dt/32)%1;
    }
    boolean gone() { return shown<=0 && snow<=0 && leaves<=0 && wet<=0 && trees<=0 && grass<=0 && litter<=0; }
}
