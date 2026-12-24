package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * The shape of one constellation, in blocks around the middle of the enemy. X points right and Z
 * towards the viewer. It changes only when a hit lands. All motion happens in the shader.
 */
final class ConstellationFigure {
    static final int MAX_STARS=20, MAX_LINKS=28;
    static final int BYTES=(2*MAX_STARS+MAX_LINKS+MAX_STARS/4)*4*Float.BYTES;
    /** Seconds from the hit until the star reaches its place. Also in constellation.vsh. */
    static final float FLIGHT=.9f;
    private static final float GROW=.8f, RETURN=1.15f, STAYS=1e9f;
    // An ellipse around the body. The lower part ends above the ground.
    private static final float RADIUS_X=1.5f, TOP=1.62f, BOTTOM=.66f;

    private final Random random;
    final float[] x=new float[MAX_STARS],y=new float[MAX_STARS],z=new float[MAX_STARS];
    private final float[] birth=new float[MAX_STARS],magnitude=new float[MAX_STARS];
    private final float[] fromX=new float[MAX_STARS],fromY=new float[MAX_STARS],fromZ=new float[MAX_STARS];
    private final int[] first=new int[MAX_LINKS],second=new int[MAX_LINKS],degree=new int[MAX_STARS];
    private final float[] linkBirth=new float[MAX_LINKS];
    private final float[] leave=new float[MAX_STARS];
    int stars,links;
    /** Stars that are not on their way back. The newest leave first, so these are always the first ones. */
    int alive;

    ConstellationFigure(long seed) { random=new Random(seed); }

    // One strong hit can light several stars. Keep the ripple short even at the largest setting.
    void fill(int count,float now) {
        float gap=Math.min(.045f,.22f/Math.max(1,count-alive));
        for(int i=1;alive<count;i++) {
            if(alive<stars) revive(now);
            else add((stars&1)==0?.22f:-.22f,((stars*.618034f+.2f)%1-.45f)*1.4f,.2f,now+i*gap);
        }
    }

    // Even a one-shot kill needs a complete figure before the lines break into sparks.
    void complete(int count,float now) {
        fill(Math.max(count,stars),now);
        for(int i=0;i<stars;i++) birth[i]=Math.min(birth[i],now-FLIGHT);
        for(int i=0;i<links;i++) linkBirth[i]=Math.min(linkBirth[i],now-GROW);
    }

    /** Adds a star that leaves the body at the given point. Returns its number. */
    int add(float hx,float hy,float hz,float now) {
        int id=stars;
        place(id,hx,hy);
        z[id]=-.34f+(random.nextFloat()-.5f)*.55f;
        fromX[id]=hx;
        fromY[id]=hy;
        fromZ[id]=hz;
        birth[id]=now;
        leave[id]=STAYS;
        // One bright star, then mostly faint ones with an occasional bright companion.
        magnitude[id]=id==0?1.3f:id%4==3?1.12f+.2f*random.nextFloat():.6f+.36f*random.nextFloat();
        stars++;
        alive++;
        if(id>0) connect(id,now+FLIGHT*.8f);
        return id;
    }

    /** The hit decides the direction, the free space around other stars decides the exact place. */
    private void place(int id,float hx,float hy) {
        float dx=hx/.3f,dy=hy/.9f;
        double aim=dx*dx+dy*dy<.03f?random.nextDouble()*Math.PI*2:Math.atan2(dy,dx);
        float best=Float.NEGATIVE_INFINITY;
        for(int i=0;i<40;i++) {
            double turn=(random.nextDouble()-.5)*2*Math.PI*(i/40.);
            double angle=aim+turn,r=.5+.5*Math.sqrt(random.nextDouble());
            float px=(float)(Math.cos(angle)*r*RADIUS_X),up=(float)(Math.sin(angle)*r);
            float py=up*(up>0?TOP:BOTTOM);
            // The body would hide a star here.
            if(Math.abs(px)<.5f && py<1.12f) continue;
            float free=.95f;
            for(int j=0;j<id;j++) free=Math.min(free,(float)Math.hypot(px-x[j],py-y[j]));
            float score=free-.13f*(float)Math.abs(turn);
            if(score>best) {
                best=score;
                x[id]=px;
                y[id]=py;
            }
        }
        if(best==Float.NEGATIVE_INFINITY) { x[id]=hx<0?-1:1; y[id]=.4f; }
    }

    private void connect(int id,float when) {
        int nearest=-1,other=-1;
        float a=Float.MAX_VALUE,b=Float.MAX_VALUE;
        for(int i=0;i<id;i++) {
            float cost=cost(id,i);
            if(cost<a) { other=nearest; b=a; nearest=i; a=cost; }
            else if(cost<b) { other=i; b=cost; }
        }
        link(nearest,id,when);
        // A few closed loops make a figure out of the branches.
        // Keep a line in reserve for every star that can still come.
        boolean spare=links+MAX_STARS-stars<MAX_LINKS;
        if(spare && id>2 && b<1.7f && open(id,nearest,other) && random.nextFloat()<.5f) link(id,other,when+.35f);
    }

    /** Two lines at a sharp angle look like one thick line. */
    private boolean open(int id,int a,int b) {
        float ax=x[a]-x[id],ay=y[a]-y[id],bx=x[b]-x[id],by=y[b]-y[id];
        return ax*bx+ay*by<.72*Math.hypot(ax,ay)*Math.hypot(bx,by);
    }

    private void link(int from,int to,float when) {
        if(links==MAX_LINKS) return;
        first[links]=from;
        second[links]=to;
        linkBirth[links++]=when;
        degree[from]++;
        degree[to]++;
    }

    private float cost(int a,int b) {
        float cost=(float)Math.hypot(x[a]-x[b],y[a]-y[b])+Math.max(0,degree[b]-1)*.3f;
        for(int i=0;i<links;i++) {
            int c=first[i],d=second[i];
            if(c!=b && d!=b && side(a,b,c)!=side(a,b,d) && side(c,d,a)!=side(c,d,b)) cost+=4;
        }
        for(int i=0;i<stars;i++) if(i!=a && i!=b && near(a,b,i)) cost+=1.5f;
        return cost;
    }
    private boolean side(int a,int b,int p) {
        return (x[b]-x[a])*(y[p]-y[a])-(y[b]-y[a])*(x[p]-x[a])>0;
    }
    private boolean near(int a,int b,int p) {
        float dx=x[b]-x[a],dy=y[b]-y[a];
        float t=Math.clamp(((x[p]-x[a])*dx+(y[p]-y[a])*dy)/(dx*dx+dy*dy+1e-6f),0f,1f);
        return Math.hypot(x[a]+t*dx-x[p],y[a]+t*dy-y[p])<.17;
    }

    int nearest(float hx,float hy) {
        int found=0;
        double distance=Double.MAX_VALUE;
        for(int i=0;i<stars;i++) {
            double d=Math.hypot(x[i]-hx*3,y[i]-hy);
            if(d<distance) { distance=d; found=i; }
        }
        return found;
    }

    /** The newest star starts back into the body. */
    void retire(float now) {
        int id=--alive;
        // A star that has not arrived yet turns around where it is.
        leave[id]=now-RETURN*invert(1-flight((now-birth[id])/FLIGHT),false);
        birth[id]=Math.min(birth[id],now-FLIGHT);
    }

    /** A new hit catches a returning star and sends it out again from where it is now. */
    int revive(float now) {
        int id=alive++;
        float back=ease((now-leave[id])/RETURN);
        birth[id]=now-FLIGHT*invert(1-back,true);
        float held=1-ease((now-leave[id])/(RETURN*.6f));
        for(int i=0;i<links;i++) if(Math.max(first[i],second[i])==id) linkBirth[i]=now-GROW*grown(held);
        leave[id]=STAYS;
        return id;
    }

    /** Forgets the stars that have dived in, together with their lines. */
    boolean settle(float now) {
        int before=stars;
        while(stars>alive && now-leave[stars-1]>=RETURN) {
            stars--;
            while(links>0 && Math.max(first[links-1],second[links-1])==stars) {
                links--;
                degree[first[links]]--;
                degree[second[links]]--;
            }
            degree[stars]=0;
        }
        return stars!=before;
    }

    // The curves of constellation.vsh.
    static float ease(float t) {
        t=Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }
    static float flight(float t) {
        t=Math.clamp(t,0f,1f);
        return 1-(float)Math.pow(1-t*t*(1.6f-.6f*t),2.4);
    }
    private static float invert(float value,boolean flight) {
        float low=0,high=1;
        for(int i=0;i<18;i++) {
            float mid=(low+high)*.5f;
            if((flight?flight(mid):ease(mid))<value) low=mid;
            else high=mid;
        }
        return high;
    }
    private static float grown(float value) {
        float low=0,high=1;
        for(int i=0;i<18;i++) {
            float t=(low+high)*.5f;
            if(t*t*t*(t*(t*6-15)+10)<value) low=t;
            else high=t;
        }
        return high;
    }

    void write(ByteBuffer out) {
        out.clear();
        out.order(ByteOrder.nativeOrder());
        for(int i=0;i<MAX_STARS;i++) out.putFloat(x[i]).putFloat(y[i]).putFloat(z[i]).putFloat(birth[i]);
        for(int i=0;i<MAX_STARS;i++) out.putFloat(fromX[i]).putFloat(fromY[i]).putFloat(fromZ[i]).putFloat(magnitude[i]);
        for(int i=0;i<MAX_LINKS;i++) out.putFloat(first[i]).putFloat(second[i]).putFloat(linkBirth[i]).putFloat(0);
        for(int i=0;i<MAX_STARS;i++) out.putFloat(leave[i]);
        out.flip();
    }
}
