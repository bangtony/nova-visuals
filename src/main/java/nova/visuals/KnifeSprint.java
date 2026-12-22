package nova.visuals;

import java.util.Arrays;

/** Ring-grip changes on the two edges of a sprint. No allocations while rendering. */
final class KnifeSprint {
    private static final float TAU=2*(float)Math.PI;
    // Deltas from the idle hand at 30 poses/sec. Wrist XYZ (metres), roll, pitch,
    // yaw, then blade yaw, pitch, unwrapped spin around the knuckle and handle twist (radians).
    private static final float[][] LIFT={
        {      0,      0,      0,      0,      0,      0,      0,      0,      0,      0},
        { -.018f,  .048f,      0, -.245f,  -.04f,   .29f,   .68f, -.006f,  .145f,      0},
        {  .107f,  .214f,   .09f, -.545f,    .2f,    .8f,  1.35f, -.066f,  .295f,      0},
        {  .171f,  .295f,  .116f, -.655f,   .36f,   .95f,  2.21f, -.101f,  1.21f,      0},
        {   .26f,  .322f,  .088f, -.595f,   .38f,   .95f,  2.72f,  .137f, 2.245f,      0},
        {  .282f,  .337f,  .044f, -.535f,   .38f,   .94f, 2.815f,  .437f,   3.5f,   .07f},
        {  .266f,  .345f,  .026f, -.495f,   .38f,   .92f,  2.97f,  .664f, 4.775f,   .24f},
        {  .247f,  .352f,   .02f, -.525f,   .38f,   .89f,  3.03f,  .702f, 5.163f,   .72f},
        {  .226f,  .351f,  .032f, -.555f,   .39f,   .87f,  3.09f,  .704f, 5.485f, 1.045f},
        {  .191f,  .349f,  .069f, -.585f,   .39f,   .86f,  2.18f,  .324f, 5.935f,  1.64f},
        {  .168f,  .346f,  .103f, -.605f,   .41f,   .84f,  1.75f, -.086f, 6.945f,    .9f},
        {  .164f,  .341f,  .111f, -.615f,   .41f,   .81f,  2.28f, -.046f, 8.185f,   .32f},
        {  .162f,  .319f,  .115f, -.565f,   .27f,   .71f,  2.86f,  .384f, 9.755f,   .04f},
        {  .193f,  .289f,  .111f, -.515f,   .12f,   .62f,  2.97f,  .884f,11.295f,   .08f},
        {  .189f,  .238f,  .168f, -.425f,   .02f,  .555f,  2.11f,  .424f,11.615f,   .29f},
        {  .176f,  .206f,  .211f, -.465f, -.013f,   .58f,   1.8f,  .154f,11.777f,  .115f},
        {  .167f,   .22f,   .22f, -.485f,   .01f,   .61f,  1.66f,  .064f,2*TAU-.805f,      0}
    };
    private static final float[][] RETURN={
        {  .167f,   .22f,   .22f, -.485f,   .01f,   .61f,  1.66f,  .064f, -.805f,      0},
        {  .087f,  .167f,  .208f, -.545f,  .013f,   .57f,  1.47f,  .034f, -.845f,      0},
        { -.018f,  .069f,  .134f, -.425f,  .004f,    .4f,   .67f,  .019f, -.986f,      0},
        { -.126f,  .032f,  .051f,  .005f,  -.07f,   .02f,  .462f,  .289f,-1.339f,  -.01f},
        { -.125f,   .06f,  .009f,  .336f,  -.15f,  -.05f,   .36f,  .784f,-2.065f,      0},
        { -.121f,  .065f, -.011f,  .374f, -.114f,  -.08f, -.664f,  .256f,-3.545f,   .11f},
        { -.101f,  .018f, -.014f,  .396f, -.114f, -.082f,  .415f, -.708f,-5.347f,   .14f},
        { -.069f,  .046f,  -.02f,  .378f, -.132f, -.135f,  .286f, -.122f,-6.078f,  .055f},
        {  -.03f,      0, -.023f,   .31f,  -.11f, -.144f,  .204f,  .115f,-6.133f,      0},
        {  .005f, -.006f, -.008f,  .232f, -.096f, -.071f,   .14f,  .088f, -6.22f,      0},
        {  .019f, -.012f, -.002f,  .146f, -.063f,  -.04f,  .042f,  .029f,-6.326f,      0},
        {  .017f, -.011f,      0,   .07f, -.028f, -.009f, -.029f,  .006f,-6.312f,      0},
        {  .007f, -.007f,      0,  .023f,  -.01f,      0,  -.05f,  .002f,-6.316f,      0},
        {  .001f, -.001f,      0,  .004f,      0,      0, -.005f,      0,-6.284f,      0},
        {      0,      0,      0,      0,      0,      0,      0,      0,   -TAU,      0}
    };

    private final float[] pose=new float[LIFT[0].length], previous=new float[pose.length];
    private boolean running;
    private long started;
    private float[][] clip;
    private float blendTime;
    private float pump, lastPump, reach, lastReach;

    void reset() {
        running=false;
        started=0;
        clip=null;
        pump=reach=0;
        Arrays.fill(pose,0);
    }

    void update(boolean sprinting,boolean busy,long now) {
        if (!sprinting && started==0) return;
        if (sprinting!=running || busy && clip!=null) {
            // Sample at the event timestamp even if the last rendered frame was much earlier.
            if (started!=0) evaluate(now);
            // A tap or an interrupted turn settles directly from the last visible pose.
            // Don't start a second full rotation mid-throw or underneath another action.
            boolean interrupted=clip!=null || started!=0 && now-started<blendTime*1e9f;
            System.arraycopy(pose,0,previous,0,pose.length);
            lastPump=pump;
            lastReach=reach;
            running=sprinting;
            started=now;
            clip=busy || interrupted?null:(running?LIFT:RETURN);
            blendTime=clip==null?.165f:.068f;
        }
        evaluate(now);
    }

    private void evaluate(long now) {
        float t=(now-started)*1e-9f;
        float blend=clip==LIFT?1:KnifeMotion.ease(0,blendTime,t);
        if (clip!=null && t*30>=clip.length-1) clip=null;
        if (clip!=null) sample(t*30);
        else if (running) System.arraycopy(RETURN[0],0,pose,0,pose.length);
        else if (blend<1) Arrays.fill(pose,0);
        else { reset(); return; }

        // A full stride lasts about 0.55 s. Two small vertical impulses for
        // the knife hand, one longer swing of the empty opposite arm.
        float cycle=(float)((t-.59)*TAU/.55);
        float step=(float)Math.cos(cycle);
        float bob=(float)Math.sin(2*cycle-.7f);
        float walk=running?KnifeMotion.ease(.40f,.56f,t):0;
        pose[0]+=.012f*walk*step;
        pose[1]+=.019f*walk*bob;
        pose[2]+=.008f*walk*step;
        pose[3]+=.029f*walk*step;
        pose[6]+=.041f*walk*bob;
        pose[8]+=.037f*walk*step;
        pose[8]=(float)Math.IEEEremainder(pose[8],TAU);
        reach=walk*KnifeMotion.ease(-.45f,1,step);
        pump=running?KnifeMotion.ease(0,.105f,t)-reach:clip==RETURN?1-KnifeMotion.ease(.245f,.455f,t):0;
        if (blend<1) {
            for (int i=0;i<pose.length;i++) pose[i]=previous[i]+(pose[i]-previous[i])*blend;
            pump=lastPump+(pump-lastPump)*blend;
            reach=lastReach+(reach-lastReach)*blend;
        }
    }

    // Cubic Hermite with shared tangents between poses. Interpolate the spin
    // before wrapping so the two passes around the finger keep their direction.
    private void sample(float frame) {
        int n=(int)frame;
        float u=frame-n, s=u*u*(3-2*u);
        float[] a=clip[Math.max(0,n-1)], b=clip[n], c=clip[n+1], d=clip[Math.min(clip.length-1,n+2)];
        for (int i=0;i<pose.length;i++) {
            float incoming=n==0?0:.5f*(c[i]-a[i]);
            float outgoing=n+2==clip.length?0:.5f*(d[i]-b[i]);
            pose[i]=b[i]+(c[i]-b[i])*s+u*(1-u)*((1-u)*incoming-u*outgoing);
        }
    }

    float x() { return pose[0]; }
    float y() { return pose[1]; }
    float z() { return pose[2]; }
    float roll() { return pose[3]; }
    float pitch() { return pose[4]; }
    float yaw() { return pose[5]; }
    float bladeYaw() { return pose[6]; }
    float bladePitch() { return pose[7]; }
    float spin() { return pose[8]; }
    float twist() { return pose[9]; }
    float pump() { return pump; }
    float reach() { return reach; }
}
