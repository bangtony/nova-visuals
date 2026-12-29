package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The fog over the valley in its settings window. It is the one of the world, with a day of its own: a long evening, a night
 * and a quick morning. Whoever points at a setting sees the hour at which it matters.
 */
final class FogStage {
    private static final int DAY=0,EVENING=1,NIGHT=2,RAIN=3;
    /** The seconds of a round, and how far the sun has turned then. Noon is 0, the sun goes down at a quarter of a turn. */
    private static final double[] SECONDS={0,8,11,15,19.5},TURNS={1.26,1.48,4.41,4.57,2*Math.PI+1.26};
    private static final double ROUND=SECONDS[SECONDS.length-1],AT_EVENING=5.2,AT_NIGHT=13;
    /** Above, at the horizon, and on the blocks. */
    private static final float[][] DARK={{.010f,.014f,.036f},{.034f,.046f,.092f},{.170f,.200f,.330f}},
            BRIGHT={{.400f,.590f,.960f},{.720f,.840f,.985f},{.960f,.960f,.940f}},
            LOW={{.225f,.310f,.560f},{.560f,.520f,.590f},{.720f,.620f,.580f}},
            NEBULA={{.300f,.150f,.560f},{.640f,.400f,.820f}},
            GREY={{.300f,.330f,.390f},{.420f,.450f,.500f},{.600f,.620f,.660f}};

    /** What the pointer is at. */
    private static int wanted;

    final float[][] sky=new float[3][3];
    float stars,wet;
    private final AtmosphericFog.Look look=new AtmosphericFog.Look();
    private final FogTerrain terrain=new FogTerrain();
    private final Matrix4f turned=new Matrix4f();
    private double clock,angle;
    private boolean first=true,seen;
    /** The valley of a config stands still at its own hour. Null for the window of the fog. */
    private ConfigScene held;
    private float violet;

    /** The night color shows at night, the weather in the rain, everything else in the evening. */
    static void point(TrackerDialog dialog,boolean picking) {
        int hover=dialog.hover,row=hover>=FogPanel.MORE?hover-FogPanel.MORE:hover>=FogPanel.LESS?hover-FogPanel.LESS:hover-FogPanel.TRACK;
        if (picking || hover>=FogPanel.COLOR && hover<FogPanel.COLOR+FogPanel.STOPS.length)
            wanted=(picking?dialog.colorStop:hover-FogPanel.COLOR)==FogPanel.NIGHT?NIGHT:EVENING;
        else if (hover>=FogPanel.TRACK && row<6) wanted=FogPanel.PARAMS[dialog.fogTab*6+row]==FogPanel.Param.WEATHER?RAIN:EVENING;
        else wanted=DAY;
    }

    void begin() {
        first=true;
        clock=0;
        wet=0;
        angle=turn(0);
    }
    void hold(ConfigScene next) {
        held=next;
        if (next==null) look.own=null;
        else if (next.fog()!=null) look.own=next.fog();
    }
    private static double turn(double t) {
        int i=1;
        while (i<SECONDS.length-1 && t>=SECONDS[i]) i++;
        return TURNS[i-1]+(TURNS[i]-TURNS[i-1])*MiniWorld.smooth((t-SECONDS[i-1])/(SECONDS[i]-SECONDS[i-1]));
    }
    void step(double dt) {
        if (held==null) clock=wanted==DAY?(clock+dt)%ROUND:wanted==NIGHT?AT_NIGHT:AT_EVENING;
        double goal=held==null?turn(clock):held.sun();
        boolean rains=held==null?wanted==RAIN:held.rain();
        double way=Math.IEEEremainder(goal-angle,2*Math.PI);
        angle=first?goal:angle+way*-Math.expm1((held==null?-6:-3.5)*dt);
        angle-=2*Math.PI*Math.floor(angle/(2*Math.PI));
        wet+=((rains?1:0)-wet)*(float)-Math.expm1(-3*dt);
        float high=(float)Math.cos(angle),day=(float)MiniWorld.smooth((high+.22)/.5),dusk=(float)(1-MiniWorld.smooth(Math.abs(high-.04)/.34));
        for (int i=0;i<3;i++) for (int k=0;k<3;k++) {
            float c=DARK[i][k]+(BRIGHT[i][k]-DARK[i][k])*day;
            c+=(LOW[i][k]*(.25f+.75f*day)-c)*dusk*.8f;
            sky[i][k]=c+(GREY[i][k]*(.12f+.88f*day)-c)*wet*.85f;
        }
        violet+=((held!=null && held.nebula()?1:0)-violet)*(first?1:(float)-Math.expm1(-3*dt));
        for (int k=0;k<3;k++) {
            sky[0][k]+=(NEBULA[0][k]*(.35f+.65f*day)-sky[0][k])*.62f*violet;
            sky[1][k]+=(NEBULA[1][k]*(.30f+.70f*day)-sky[1][k])*.30f*violet;
        }
        stars=(float)(1-MiniWorld.smooth((high+.21)/.22))*(1-wet);
        stars=Math.max(stars,.7f*violet*(1-wet));
        seen=look.step((float)dt,first,1,(float)angle,wet,FogValley.X,FogValley.Y,FogValley.Z,1);
        first=false;
    }
    /** The turn of the sun and the clouds in front of it in one number, see mini_world.fsh. */
    float code() { return 10+(float)angle+8*Math.round(20*wet); }

    double angle() { return angle; }
    /** The same shader as in the world, over the finished valley. */
    void fog(TextureTarget target,GpuBufferSlice projection,Matrix4f view,Vector3f eye,short[] surface) {
        if (!seen || surface==null || held!=null && held.fog()==null) return;
        terrain.land(surface);
        turned.set(view);
        var relief=terrain.prepare(turned,eye.x,eye.y,eye.z,look.sunX,look.sunY);
        look.draw(target.getColorTextureView(),target.getDepthTextureView(),projection,turned,relief);
    }
    void close() { terrain.close(); }
}
