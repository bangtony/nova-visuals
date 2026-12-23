package nova.visuals;

/** How the light around a target answers a blow. It all moves on springs, so many blows in a row never make it jump. */
final class HitMotion {
    private static final double QUARTER=Math.PI/2;
    /** How much larger the light is, how fast it grows, how fast it turns and how bright it flashes. */
    float swell, swelling, turning, flash;
    /** How old the waves of the last two blows are. 1 is gone. */
    final float[] waves={1,1};
    /** A number for each of them, so that no two blows look the same. */
    final int[] seeds=new int[2];
    /** How much time the rush after the blows has added to the motion. */
    double rush;
    private double turned, goal;
    private float heat, rest;
    private int blows;

    /** The game reports one blow for several ticks. */
    boolean ready() { return rest<=0; }
    /** With the animation off the light only grows a little. */
    void hit(boolean animated) {
        rest=.13f;
        if (!animated) {
            swelling+=3.6f;
            return;
        }
        swelling+=8.2f;
        goal+=QUARTER;
        heat=1;
        waves[blows&1]=0;
        seeds[blows&1]=++blows;
    }
    void step(float dt,boolean animated) {
        rest-=dt;
        int parts=Math.max(1,(int)Math.ceil(dt/.004f));
        float s=dt/parts,brake=animated?10:24;
        for (int i=0;i<parts;i++) {
            swelling-=(swell*144+swelling*brake)*s;
            swell+=swelling*s;
            turning+=(float)((goal-turned)*100-turning*14.4f)*s;
            turned+=turning*s;
        }
        // A square looks the same after a quarter of a turn.
        if (goal>=2*QUARTER) {
            goal-=QUARTER;
            turned-=QUARTER;
        }
        heat*=(float)Math.exp(-dt*5.5f);
        flash+=(heat-flash)*(float)-Math.expm1(-dt*38);
        rush+=dt*flash*2.6;
        for (int i=0;i<waves.length;i++) waves[i]=Math.min(1,waves[i]+dt/.72f);
    }
    /** The square also rocks slowly around its corner. */
    float angle(double time) { return (float)(Math.PI*.25+Math.sin(time*1.9)*.26+turned); }
    boolean waving() { return waves[0]<1 || waves[1]<1; }
    void clear() {
        swell=swelling=turning=flash=heat=rest=0;
        waves[0]=waves[1]=1;
        turned=goal=rush=0;
    }
}
