package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** First-person item motion. Minecraft owns the player's arm and sleeve. */
final class Hands3d extends Panel {
    static final int SWING_VANILLA=0,SWING_COMBO=1;
    final Choice swingStyle=add(new Choice("swing",
            names("Vanilla","Combo","Block Hit","Bonk","360°","Slash","Swipe","Sweep","Wide","Stab"),
            icons(MenuIcon.SMOOTH,MenuIcon.COMBO,MenuIcon.BLOCK,MenuIcon.HAMMER,MenuIcon.TURN,MenuIcon.SWORDS,MenuIcon.ARC,MenuIcon.RISE,MenuIcon.EXPAND,MenuIcon.ARROWS),
            SWING_VANILLA));

    final SwingEditor editor=new SwingEditor(this);

    record Keyframe(float ax,float ay,float az,float mx,float my,float mz,float rx,float ry,float rz) {}
    record SwingPreset(float x1,float y1,float x2,float y2,boolean back,Keyframe from,Keyframe to,float speed) {}
    /** All 8 built-in presets verbatim from systemdlc.offline.dll table 0x69e640 (shifted by Combo at index 1). */
    static final SwingPreset[] PRESETS={
            null,
            null, // SWING_COMBO (handled by applyCombo)
            // 0 (0x6c4f40) block_hit / default
            new SwingPreset(.5f,0f,.5f,1f,true,
                    new Keyframe(0f,-.05f,-.7f,1.05f,-.7f,-1.1f,-120f,-135f,-60f),
                    new Keyframe(0f,-.05f,-.7f,1.05f,-.7f,-1.1f,-120f,-180f,-60f),2f),
            // 1 (0x6d4870) bonk
            new SwingPreset(.4013f,.4646f,0f,1.244f,true,
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,-45f,0f,0f),2f),
            // 2 (0x6d4810) rotate_360
            new SwingPreset(.4342f,.3858f,.04605f,1.268f,false,
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(0f,-.4f,-.65f,0f,0f,0f,-360f,0f,0f),2f),
            // 3 (0x6d46c0)
            new SwingPreset(.4211f,.126f,.3882f,1.457f,true,
                    new Keyframe(0f,0f,-1.1f,.2f,0f,-.1f,-135f,45f,60f),
                    new Keyframe(0f,0f,-1.1f,.2f,0f,-.3f,-180f,45f,60f),2f),
            // 4 (0x6d4660)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.4f,-.05f,-.15f,-75f,-5f,35f),2f),
            // 5 (0x6d4780)
            new SwingPreset(.2f,0f,.4f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.35f,.3f,-.15f,-90f,0f,15f),1.5f),
            // 6 (0x6d4720)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.8f,.25f,-.2f,-75f,-15f,90f),2f),
            // 7 (0x6d45d0)
            new SwingPreset(.42f,0f,.58f,1f,true,
                    new Keyframe(.56f,-.52f,-.72f,0f,0f,0f,0f,0f,0f),
                    new Keyframe(.56f,-.52f,-.72f,-.1f,-.1f,-.1f,-45f,30f,15f),1f)
    };
    private final Combo[] combos={new Combo(),new Combo()};
    private HumanoidArm submitted;

    Hands3d() {
        super("hands_3d","Swing Animation",MenuIcon.SWORDS,
                "Customize the movement of held items and save your own swings.",
                "hands arms 3d swing slash block bonk combo взмах удар рука анимация");
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ARMS; }

    @Override void loaded(java.util.Properties p) { editor.load(p); }
    @Override void saved(java.util.Properties p) { editor.save(p); }
    @Override void restored() { editor.open(); editor.active=PRESETS[6]; }
    boolean hasSwing() { return enabled && swingStyle.value!=SWING_VANILLA; }

    /** Solves cubic-bezier(x1,y1,x2,y2) for progress x in [0,1]. Allows Y overshoot in [-0.5, 1.5]. */
    static float bezier(float x,float x1,float y1,float x2,float y2) {
        if (x<=0f) return 0f;
        if (x>=1f) return 1f;
        x1=Math.clamp(x1,0f,1f);
        x2=Math.clamp(x2,0f,1f);
        y1=Math.clamp(y1,-.5f,1.5f);
        y2=Math.clamp(y2,-.5f,1.5f);
        float u=x;
        for (int i=0;i<6;i++) {
            float o=1f-u;
            float bx=3f*o*o*u*x1+3f*o*u*u*x2+u*u*u;
            float dbx=3f*o*o*x1+6f*o*u*(x2-x1)+3f*u*u*(1f-x2);
            if (Math.abs(dbx)<1e-5f) break;
            u=Math.clamp(u-(bx-x)/dbx,0f,1f);
        }
        float o=1f-u;
        return 3f*o*o*u*y1+3f*o*u*u*y2+u*u*u;
    }

    // Time, wrist displacement in camera space, pitch, yaw, roll. Positive roll cuts left.
    private static final float[][][] CUTS={
        {{0,0,0,0,0,0,0},{.12f,.03f,.055f,.025f,9,-12,-12},
         {.32f,-.35f,.48f,-.095f,-18,57,88},{.53f,-.53f,.012f,-.16f,-48,32,27},
         {.68f,-.47f,-.012f,-.15f,-44,27,24},{1,0,0,0,0,0,0}},
        {{0,0,0,0,0,0,0},{.17f,-.09f,.18f,.035f,14,-16,-24},
         {.37f,-.40f,.20f,.02f,-22,13,56},{.57f,-.72f,-.032f,-.16f,-55,24,18},
         {.74f,-.67f,-.02f,-.16f,-53,18,14},{1,0,0,0,0,0,0}},
        {{0,0,0,0,0,0,0},{.22f,-.78f,.035f,-.13f,-47,22,18},
         {.42f,-.49f,.225f,.018f,-15,-22,-48},{.63f,-.15f,.12f,-.05f,-5,-24,-39},
         {.76f,-.09f,.04f,-.06f,-12,-10,-15},{1,0,0,0,0,0,0}}
    };

    private static final class Combo {
        long start;
        int step,styleId;
        float last;
        net.minecraft.world.entity.LivingEntity.SwingDescription swing;
        final Quaternionf from=new Quaternionf(),to=new Quaternionf();
        final Vector3f position=new Vector3f(),target=new Vector3f();
        final Matrix4f previous=new Matrix4f(),motion=new Matrix4f();

        void trigger(float raw,int side,float speed,int style) {
            var player=Minecraft.getInstance().player;
            var current=player==null?null:player.getCurrentSwing();
            if (current!=null ? current!=swing : raw>0 && (last==0 || raw<last-.1f)) {
                long now=System.nanoTime();
                sample(now,side,speed);
                previous.set(motion);
                styleId=style;
                step=start!=0 && now-start<1_400_000_000L?(step+1)%3:0;
                start=now;
            }
            last=raw;
            swing=current;
        }

        void sample(long now,int side,float speed) {
            float phase=(now-start)*1e-9f*speed/.52f;
            motion.identity();
            if(start==0 || phase>=1) return;
            applyCombo(step,phase,motion,side);
            // Blend from the actual pose if a second hit interrupted recovery.
            if(phase<.12f) {
                float u=phase/.12f;
                float blend=u*u*(3-2*u);
                previous.getNormalizedRotation(from).slerp(motion.getNormalizedRotation(to),blend);
                previous.getTranslation(position).lerp(motion.getTranslation(target),blend);
                motion.translation(position).rotate(from);
            }
        }
    }

    private static void applyCombo(int step,float s,Matrix4f pose,int side) {
        if(s<=0 || s>=1) return;
        var keys=CUTS[step];
        int i=1;
        while(i<keys.length-1 && s>keys[i][0]) i++;
        var a=keys[i-1];
        var b=keys[i];
        float u=(s-a[0])/(b[0]-a[0]);
        float e=u*u*(3-2*u);
        float x=a[1]+(b[1]-a[1])*e,y=a[2]+(b[2]-a[2])*e,z=a[3]+(b[3]-a[3])*e;
        float r=(float)Math.PI/180;
        float pitch=(a[4]+(b[4]-a[4])*e)*r,yaw=(a[5]+(b[5]-a[5])*e)*r*side,roll=(a[6]+(b[6]-a[6])*e)*r*side;
        pose.translate((x+.07f)*side,y-.075f,z-.02f).rotateZYX(roll,yaw,pitch)
                .translate(-.07f*side,.075f,.02f);
    }

    void swing(float raw,HumanoidArm arm) {
        combos[arm==HumanoidArm.RIGHT?0:1].trigger(raw,arm==HumanoidArm.RIGHT?1:-1,editor.comboSpeed(),swingStyle.value);
    }

    void begin(HumanoidArm arm) { submitted=arm; }

    void apply(PoseStack stack) {
        var arm=submitted;
        submitted=null;
        if (arm==null || !hasSwing()) return;
        int direction=arm==HumanoidArm.RIGHT?1:-1;
        var hit=combos[direction==1?0:1];
        if (hit.start==0 || hit.styleId!=swingStyle.value) return;
        long now=System.nanoTime();
        float s=(now-hit.start)*1e-9f/editor.seconds();
        if (s>=1) return;
        if (hit.styleId==SWING_COMBO) hit.sample(now,direction,editor.comboSpeed());
        else transform(hit.motion.identity(),editor.active,s,direction);
        stack.mulPose(hit.motion);
    }

    void swingPreview(Matrix4f pose,float phase) {
        if (swingStyle.value==SWING_COMBO) applyCombo(editor.step,phase,pose,1);
        else if (swingStyle.value>1) transform(pose,editor.active,phase,1);
    }

    private static void transform(Matrix4f pose,SwingPreset p,float s,int side) {
        float raw=p.back?1-Math.abs(2*s-1):s;
        float e=bezier(raw,p.x1,p.y1,p.x2,p.y2);
        var a=p.from;
        var b=p.to;
        float ax=a.ax+(b.ax-a.ax)*e, ay=a.ay+(b.ay-a.ay)*e, az=a.az+(b.az-a.az)*e;
        float mx=a.mx+(b.mx-a.mx)*e, my=a.my+(b.my-a.my)*e, mz=a.mz+(b.mz-a.mz)*e;
        float rx=a.rx+(b.rx-a.rx)*e, ry=a.ry+(b.ry-a.ry)*e, rz=a.rz+(b.rz-a.rz)*e;
        float r=(float)Math.PI/180;
        pose.translate((ax+mx-.56f)*side,ay+my+.52f,az+mz+.72f)
            .rotateXYZ(rx*r,ry*r*side,rz*r*side).translate((.56f-ax)*side,-.52f-ay,-.72f-az);
    }
}
