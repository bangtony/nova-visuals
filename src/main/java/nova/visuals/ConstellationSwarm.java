package nova.visuals;

import java.nio.ByteBuffer;

/**
 * The flight of the single stars. Every star is tied to its own place around the enemy by its own
 * spring: some are quick, some fall behind, some overshoot a little. A running enemy pulls the figure
 * apart into a swarm, and it falls back into the constellation when the enemy slows down.
 */
final class ConstellationSwarm {
    private static final int MAX=ConstellationFigure.MAX_STARS;
    static final int BYTES=2*MAX*4*Float.BYTES;
    // Part of the enemy's speed that every star knows. The rest shows as distance.
    private static final float AWARE=.5f;

    // Offsets from the body along the world axes, and speeds in the world.
    final float[] x=new float[MAX],y=new float[MAX],z=new float[MAX];
    private final float[] vx=new float[MAX],vy=new float[MAX],vz=new float[MAX];
    private final float[] pull=new float[MAX],calm=new float[MAX];
    private int known;

    ConstellationSwarm(long seed) {
        var random=new java.util.Random(seed);
        // Spread the characters evenly, so that every figure has quick and slow stars.
        float shift=random.nextFloat();
        for(int i=0;i<MAX;i++) {
            pull[i]=6.2f+8.8f*((i*.618034f+shift)%1f);
            calm[i]=.62f+.25f*random.nextFloat();
        }
    }

    void reset() { known=0; }

    /** The body moved by (dx,dy,dz) in this frame. Its smooth speed is (speedX,speedZ). */
    void step(ConstellationFigure shape,float scale,double yaw,double dx,double dy,double dz,
              double speedX,double speedZ,float dt) {
        float c=(float)Math.cos(yaw),s=(float)Math.sin(yaw);
        int steps=Math.max(1,(int)Math.ceil(dt*200));
        float h=dt/steps,bx=(float)speedX,bz=(float)speedZ;
        // The body travels in the same small steps, so the swarm looks alike at any frame rate.
        float mx=(float)dx/steps,my=(float)dy/steps,mz=(float)dz/steps;
        if(known>shape.stars) known=shape.stars;
        for(int i=0;i<shape.stars;i++) {
            float hx=shape.x[i],hz=shape.z[i];
            float tx=scale*(c*hx+s*hz),ty=scale*shape.y[i],tz=scale*(c*hz-s*hx);
            if(i>=known) {
                x[i]=tx; y[i]=ty; z[i]=tz;
                vx[i]=bx; vy[i]=0; vz[i]=bz;
                continue;
            }
            float w=pull[i],k=w*w,b=2*calm[i]*w;
            for(int n=0;n<steps;n++) {
                x[i]-=mx;
                y[i]-=my;
                z[i]-=mz;
                vx[i]+=h*(k*(tx-x[i])+b*(AWARE*bx-vx[i]));
                vy[i]+=h*(k*(ty-y[i])-b*vy[i]);
                vz[i]+=h*(k*(tz-z[i])+b*(AWARE*bz-vz[i]));
                x[i]+=h*vx[i];
                y[i]+=h*vy[i];
                z[i]+=h*vz[i];
            }
        }
        known=shape.stars;
    }

    /** Offsets and speeds in the turned and scaled space of the figure. (ox,oy,oz) leads from its middle to the body. */
    void write(ByteBuffer out,ConstellationFigure shape,float scale,double yaw,double ox,double oy,double oz) {
        float c=(float)Math.cos(yaw)/scale,s=(float)Math.sin(yaw)/scale;
        for(int i=0;i<MAX;i++) {
            if(i>=known) { out.putFloat(0).putFloat(0).putFloat(0).putFloat(0); continue; }
            float qx=(float)ox+x[i],qz=(float)oz+z[i];
            out.putFloat(c*qx-s*qz-shape.x[i]).putFloat(((float)oy+y[i])/scale-shape.y[i])
               .putFloat(s*qx+c*qz-shape.z[i]).putFloat(0);
        }
        for(int i=0;i<MAX;i++) {
            if(i>=known) { out.putFloat(0).putFloat(0).putFloat(0).putFloat(0); continue; }
            out.putFloat(c*vx[i]-s*vz[i]).putFloat(vy[i]/scale).putFloat(s*vx[i]+c*vz[i]).putFloat(0);
        }
    }
}
