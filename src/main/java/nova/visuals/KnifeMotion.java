package nova.visuals;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** First-person animation. Positions are in metres in view space, angles in radians. */
final class KnifeMotion {
    private static final float PI=(float)Math.PI, TAU=2*PI;
    private static final float RING_X=.053f,RING_Y=.005f;
    private final Matrix4f wrist=new Matrix4f();
    final Matrix4f support=new Matrix4f();
    private final Vector3f pivot=new Vector3f();
    private float x,y,z,roll,pitch,yaw,bladeYaw,bladePitch,spin,release;
    final KnifeSprint ringSprint=new KnifeSprint();
    private float sprint,stride,drawTime=1;
    private int strike;

    static float duration(int style) { return style==0?2.02f:1.67f; }
    static float seconds(long start,int style) {
        return seconds(start,style,1f);
    }
    static float seconds(long start,int style,float speed) {
        float duration=duration(style);
        return start==0?duration:Math.clamp((System.nanoTime()-start)*1e-9f*speed,0f,duration);
    }
    static float ease(float a,float b,float t) {
        float u=Math.clamp((t-a)/(b-a),0f,1f);
        return u*u*(3-2*u);
    }
    private static float beat(float a,float b,float c,float t) {
        return ease(a,b,t)-ease(b,c,t);
    }
    private static float sin(float a) { return (float)Math.sin(a); }

    // Integrate a trapezoidal velocity profile so the knife coasts between
    // release and catch. Positive/negative turns stay continuous across 2 pi.
    private static float turn(float from,float to,float t) {
        float u=Math.clamp((t-from)/(to-from),0f,1f);
        float r=.21f;
        if (u<r) return u*u/(2*r*(1-r));
        if (u>1-r) return 1-(1-u)*(1-u)/(2*r*(1-r));
        return (u-.5f*r)/(1-r);
    }
    static float angle(int style,float t) {
        if (style==0) return TAU*(turn(.075f,.362f,t)-turn(.72f,1.102f,t))
                -.30f*beat(0,.095f,.18f,t)+.18f*beat(.316f,.374f,.506f,t)
                -.23f*beat(1.04f,1.12f,1.28f,t);
        return -TAU*turn(.115f,.50f,t)+.27f*beat(0,.12f,.23f,t)-.16f*beat(.46f,.53f,.66f,t);
    }
    static float closeUp(float t) { return ease(.88f,1.17f,t)-ease(1.55f,1.905f,t); }

    void movement(float run,float step,float draw,int attack) {
        sprint=run;
        stride=step;
        drawTime=draw;
        strike=attack;
    }

    private void move(float amount,float dx,float dy,float dz,float bank,float bend,float twist) {
        x+=amount*dx; y+=amount*dy; z+=amount*dz;
        roll+=amount*bank; pitch+=amount*bend; yaw+=amount*twist;
    }

    // Two distinct catches: first sweep across the palm, then lift the
    // knuckles, roll the ring back over the index finger and show the bevel.
    private void inspectRing(float t,float weight) {
        float wind=weight*beat(0,.085f,.215f,t);
        float toss=weight*beat(.085f,.216f,.415f,t);
        float catchLow=weight*beat(.25f,.371f,.593f,t);
        float high=weight*beat(.649f,.884f,1.166f,t);
        float show=weight*closeUp(t);
        float settle=weight*beat(1.076f,1.185f,1.363f,t);
        float shine=weight*beat(1.173f,1.475f,1.81f,t);
        float tuck=weight*beat(1.536f,1.78f,2.02f,t);
        move(wind,.063f,-.043f,.012f,-.19f,0,-.25f);
        move(toss,-.108f,.09f,-.031f,.21f,-.20f,.29f);
        move(catchLow,-.100f,-.038f,-.012f,.32f,-.07f,.13f);
        move(high,.101f,.278f,.055f,-.57f,.21f,.82f);
        move(show,.099f,.226f,.207f,-.29f,.20f,1.93f);
        move(settle,-.016f,-.036f,-.009f,.13f,-.035f,.08f);
        move(shine,.004f,.017f,.021f,-.065f,.03f,-.20f);
        move(tuck,.028f,-.148f,-.024f,.20f,-.12f,-.19f);
        bladeYaw+=-.42f*toss-.13f*catchLow+.27f*high+2.76f*show+.35f*shine;
        bladePitch+=.21f*toss-.34f*high+.13f*show-.21f*shine;
        spin+=.12f*toss+.20f*catchLow-.61f*high-.753f*show+.115f*shine+.32f*tuck;
        release+=.004f*toss+.009f*high;
    }

    private void inspectStraight(float t,float weight) {
        float flick=weight*beat(.035f,.273f,.537f,t);
        float show=weight*(ease(.36f,.664f,t)-ease(1.21f,1.637f,t));
        float tilt=weight*beat(.578f,1.047f,1.383f,t);
        move(flick,-.115f,.043f,-.03f,.27f,-.21f,.46f);
        move(show,-.073f,.134f,.095f,-.246f,-.02f,.54f);
        move(tilt,.045f,.034f,.038f,.066f,.06f,-.42f);
        bladeYaw+=.55f*flick+.98f*show-.99f*tilt;
        bladePitch-=.28f*tilt;
        spin+=.22f*flick-.96f*show-.17f*tilt;
        release=.11f*flick;
    }

    // Use the game's attack phase. Only the view model moves, so attack
    // duration, hit registration and item use remain vanilla.
    private float attack(float s,boolean ring) {
        float wind=beat(0,.166f,.364f,s);
        float drive=ease(.099f,.437f,s)-ease(.52f,.925f,s);
        float follow=beat(.35f,.676f,1,s);
        float rotate=ease(0,.30f,s)-ease(.617f,.97f,s);
        if (strike==1) {
            move(wind,.085f,.025f,.049f,.17f,0,-.31f);
            move(drive,-.232f,.184f,-.125f,-.09f,-.22f,.94f);
            move(follow,.058f,-.133f,.003f,.27f,.05f,-.26f);
            bladeYaw+=(ring?1.90f:-.71f)*rotate;
            spin+=(ring?-.36f:.26f)*drive;
        } else if (strike==2) {
            move(wind,-.08f,-.128f,.004f,.24f,-.11f,.16f);
            move(drive,-.135f,.25f,.036f,-.46f,.066f,1.92f);
            move(follow,.159f,.082f,.055f,-.24f,-.08f,.21f);
            bladeYaw+=(ring?2.35f:.76f)*rotate;
            spin+=(ring?-.16f:-.93f)*drive+.41f*follow;
        } else {
            move(wind,.12f,.065f,.036f,.05f,-.085f,-.16f);
            move(drive,-.524f,.082f,-.06f,.081f,-.153f,0);
            move(follow,.06f,-.329f,.009f,.13f,-.05f,0);
            yaw+=(ring?1.93f:.35f)*rotate;
            bladeYaw+=(ring?2.56f:.38f)*rotate;
            spin+=(ring?-.51f:.67f)*rotate+.31f*follow;
        }
        return rotate;
    }

    Matrix4f pose(Matrix4f blade,int style,float side,boolean slim,float t,float equip,float swing,float time) {
        boolean ring=style==0;
        float weight=1-ease(0,.24f,swing);
        float inspect=weight*(ease(0,.12f,t)-ease(duration(style)-.2f,duration(style),t));
        float draw=(1-inspect)*weight*(1-ease(.24f,.49f,drawTime));
        float carry=(1-inspect)*(1-draw)*(1-ease(0,.20f,swing)+ease(.76f,1,swing));
        float run=ring?carry*ringSprint.pump():sprint*carry;
        float sway=sin(stride), bounce=sin(2*stride-.54f);
        float breath=.005f*sin(time*2f);
        float drop=.56f*equip;

        x=(ring?.314f:.351f)+.004f*sin(time*1.4f);
        y=-.31f+breath-drop;
        z=-.79f;
        roll=(ring?.735f:.60f)+.016f*sin(time*1.1f);
        pitch=-.83f;
        yaw=.29f;
        bladeYaw=(ring?.15f:-.48f)+.046f*sin(time*1.2f);
        bladePitch=(ring?-.064f:.16f)+.037f*sin(time*1.6f);
        spin=ring?-.025f:-.43f;
        release=0;

        if (ring) {
            move(carry,ringSprint.x(),ringSprint.y(),ringSprint.z(),
                    ringSprint.roll(),ringSprint.pitch(),ringSprint.yaw());
            bladeYaw+=carry*ringSprint.bladeYaw();
            bladePitch+=carry*ringSprint.bladePitch();
            spin+=carry*ringSprint.spin();
        } else {
            move(run,-.19f+.038f*sway,.076f+.022f*bounce,.087f,.298f+.068f*sway,.124f,.13f);
            bladeYaw-=run*.11f;
            spin+=run*.37f;
        }
        move(draw,.052f,-.34f*(1-ease(0,.177f,drawTime)),0,-.25f,0,.20f);
        if (ring) spin+=TAU*(turn(.015f,.318f,drawTime)-1)*weight*(1-inspect);
        else spin-=.73f*draw;
        float rotation=angle(style,t);
        // Cancel an inspection along the shortest path on an actual hit.
        spin+=swing>0?(float)Math.IEEEremainder(rotation,TAU)*weight:rotation;
        if (ring) inspectRing(t,weight); else inspectStraight(t,weight);
        float cut=attack(swing,ring);

        float raise=beat(0,.18f,.416f,swing);
        float reach=ring?carry*ringSprint.reach():0;
        support.translation(-side*(.18f-.105f*raise+run*(ring?.064f:.033f*sway)-.045f*reach),
                -.434f+breath-drop-.16f*inspect-.22f*run-.18f*draw+.155f*raise-.34f*cut+.071f*reach,
                -.80f-.082f*raise-.068f*reach)
            .rotateZ(-side*(.87f+.1f*raise-.2f*reach)).rotateX(-.72f+.12f*reach).rotateY(-side*.08f);
        arm(support,-side,slim);
        wrist.translation(side*x,y,z).rotateZ(side*roll).rotateX(pitch).rotateY(side*yaw);

        // Pivot in wrist coordinates so the hole follows the same knuckle on
        // both the slim and standard skins, including while the hand rolls.
        if (ring) pivot.set(-side*(slim?.072f:.09f),.044f,.065f+release);
        else pivot.set(0,.008f,.012f+release);
        wrist.transformPosition(pivot);
        blade.translate(pivot).scale(side,1,1).rotateY(bladeYaw).rotateX(bladePitch).rotateZ(spin);
        if (ring) blade.rotateX(carry*ringSprint.twist()).rotateY(PI).scale(2.78f).translate(-RING_X,-RING_Y,0);
        else blade.scale(2.72f);
        return arm(wrist,side,slim);
    }

    private static Matrix4f arm(Matrix4f pose,float side,boolean slim) {
        return pose.scale(.72f,.87f,.72f).translate(side*(slim?.03125f:.0625f),-.54f,0)
                .rotateZ(-side*.1f).translate(side*.3125f,-.125f,0);
    }
}
