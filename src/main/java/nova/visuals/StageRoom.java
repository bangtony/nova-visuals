package nova.visuals;

/**
 * Where a scene of the Studio and its controls stand on the page: in the middle, or in the free part beside the window of the settings.
 * The cosmetics and the kill effects have one, the emotes place their parts themselves. Every value glides to its place.
 */
final class StageRoom {
    static final int BELOW=26;
    private static final int X=Studio.X,Y=Studio.Y,W=Studio.W,H=Studio.H;
    /** A value that runs after its target, gets going softly and stops softly. */
    private static final class Glide {
        private double value=Double.NaN,speed;
        void to(double target,double dt) {
            if(Double.isNaN(value)) { value=target; return; }
            double e=Math.exp(-RATE*dt),d=value-target,t=(speed+RATE*d)*dt;
            speed=(speed-RATE*t)*e;
            value=target+(d+t)*e;
        }
        private static final double RATE=10.5;
    }
    /** The controls at their full size. */
    private final int wide,high,dock;
    private final Glide centerX=new Glide(),centerY=new Glide(),block=new Glide(),dockCenter=new Glide(),dockTop=new Glide(),dockSize=new Glide();
    StageRoom(int wide,int high) {
        this.wide=wide;
        this.high=high;
        dock=Y+H-BELOW-high;
    }
    /** The middle of the scene on the page, and how many design pixels one block has there. */
    double centerX() { return centerX.value; }
    double centerY() { return centerY.value; }
    double unit() { return block.value; }
    /** The controls: left, top and size. In a narrow place they get smaller. */
    double dockX() { return dockCenter.value-wide*.5*dockSize.value; }
    double dockY() { return dockTop.value; }
    double dockSize() { return dockSize.value; }

    /** A free part of the stage beside the window of the settings: the middle of the player, the size of a block and the controls. */
    private final class Place {
        double x,y,unit,dockX,dockY,size,score;
        /** The window is above or below the free part when it is "wide", otherwise beside it. */
        void set(double left,double top,double right,double bottom,boolean flat,boolean under) {
            left=Math.max(left,X);
            top=Math.max(top,Y);
            right=Math.min(right,X+W);
            bottom=Math.min(bottom,Y+H);
            x=dockX=(left+right)*.5;
            double across=right-left,free=dock-Y;
            size=flat || under?1:Math.clamp((across-24)/wide,.5,1.);
            // Where the window ends above them, the controls keep their size and go under it.
            if(under) dockX=Math.clamp(x,X+12+wide*.5,X+W-12-wide*.5);
            dockY=bottom-BELOW-high*size;
            double tall=Math.min(free,dockY-top);
            y=(top+dockY)*.5+38*tall/free;
            unit=across<240 || tall<170?0:288*Math.pow(Math.min(1,across/960),.8)*Math.pow(tall/free,.8);
            // Between equal places the one nearer to the middle wins.
            score=unit*size*(1.3-.6*Math.abs(x-X-W*.5)/W);
        }
    }
    private final Place[] places={new Place(),new Place(),new Place(),new Place()};
    private int place=-1;
    /** The scene and its controls move to the free place beside a window with these edges. */
    void arrange(double left,double top,double right,double bottom,double dt) {
        boolean under=bottom+12<=dock;
        places[0].set(X,Y,left,Y+H,false,under);
        places[1].set(right,Y,X+W,Y+H,false,under);
        places[2].set(X,Y,X+W,top,true,false);
        places[3].set(X,bottom,X+W,Y+H,true,false);
        int best=0;
        for(int i=1;i<places.length;i++) if(places[i].score>places[best].score) best=i;
        // A slightly better place is no reason to run there.
        if(place<0 || places[place].score*1.1<places[best].score) place=best;
        var p=places[place];
        centerX.to(p.x,dt);
        centerY.to(p.y,dt);
        block.to(Math.max(90,p.unit),dt);
        dockCenter.to(p.dockX,dt);
        dockTop.to(p.dockY,dt);
        dockSize.to(p.size,dt);
    }
}
