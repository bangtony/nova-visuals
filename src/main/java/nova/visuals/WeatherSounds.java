package nova.visuals;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.FogType;

/** The four layers share the weather simulation. Only the game world drives sound, never the menu preview. */
final class WeatherSounds {
    private static final int WIND=0, HOWL=1, RAIN=2, LEAVES=3;
    // Duration in ticks at normal pitch. Match the three wind takes by their measured RMS.
    private record Take(String path,int ticks,float gain) {}
    private static final Take[][] TAKES={
        {new Take("block/dry_grass/wind1",140,.34f),new Take("block/dry_grass/wind8",186,.54f),
                new Take("block/dry_grass/wind3",370,1f)},
        series("ambient/nether/soulsand_valley/wind",228,187,225,151),
        series("ambient/weather/rain",40,39,41,43,40,39,41,43),
        series("block/leaf_litter/place",13,10,10,13,11)
    };
    private static Take[] series(String path,int... lengths) {
        Take[] takes=new Take[lengths.length];
        for (int i=0;i<takes.length;i++) takes[i]=new Take(path+(i+1),lengths[i],1);
        return takes;
    }

    private final float[] gain=new float[4];
    private final int[] next=new int[4],previous={-1,-1,-1,-1};
    private final ArrayList<Voice> voices=new ArrayList<>(8);
    private float shelter;
    private boolean spatial;

    static void mix(float[] out,WeatherAir air,float density,float volume,float shelter) {
        float speed=(float)Math.hypot(air.windX,air.windZ);
        float breeze=Math.min(1,speed/5),gust=Math.min(1,speed/13);
        float rain=(float)air.rain,leaves=(float)air.leaf;
        float storm=(float)air.storm*(1-rain)*(1-leaves);
        float master=volume*(float)air.shown;
        float outside=master*(1-shelter);
        float intensity=blizzard(air,density);
        out[WIND]=outside*(.17f+.47f*breeze+(.08f+.25f*intensity)*storm+.13f*leaves)*(1-.65f*rain);
        out[HOWL]=master*(1-.82f*shelter)*storm*(.12f+.55f*gust+.33f*intensity);
        out[RAIN]=master*(1-.76f*shelter)*rain*(.07f+.21f*density);
        out[LEAVES]=outside*leaves*(.20f+.39f*breeze)*(.5f+.5f*density);
    }

    // WeatherAir already includes the wind slider, changing gusts and the smoothed fall speed.
    static float blizzard(WeatherAir air,float density) {
        return .40f*density+.25f*Math.clamp((float)air.fall/4.2f,0f,1f)
                +.35f*Math.min(1,(float)Math.hypot(air.windX,air.windZ)/16);
    }

    void tick(Minecraft game,WeatherAir air,int density,int volume,float indoors) {
        var camera=game.gameRenderer.mainCamera();
        var fluid=camera.getFluidInCamera();
        if (volume==0 || !camera.isInitialized() || game.options.getSoundSourceVolume(SoundSource.WEATHER)<=0
                || game.options.getSoundSourceVolume(SoundSource.MASTER)<=0) {
            close();
            return;
        }
        boolean useRtx=Panels.RTX_SOUNDS.effective();
        if (spatial!=useRtx) {
            close();
            spatial=useRtx;
        }
        var eye=camera.position();
        float intensity=blizzard(air,density*.01f);
        float howlRate=.76f+.36f*intensity;
        int roof=game.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,(int)Math.floor(eye.x),(int)Math.floor(eye.z));
        boolean submerged=fluid==FogType.WATER || fluid==FogType.LAVA || fluid==FogType.POWDER_SNOW;
        float depth=Math.clamp((float)(roof-eye.y-4)/12,0f,1f);
        shelter+=(indoors-shelter)*.25f;
        mix(gain,air,density*.01f,volume*.01f*(submerged?0:1-depth),spatial?shelter*.45f:shelter);
        var manager=game.getSoundManager();
        for (int i=voices.size()-1;i>=0;i--) {
            Voice v=voices.get(i);
            if (v.isStopped() || !manager.isActive(v)) {
                if (!v.isStopped()) next[v.layer]=Math.min(next[v.layer],10);
                voices.remove(i);
            } else {
                if (spatial) v.position(eye,air);
                if (v.layer==HOWL) {
                    v.rate(howlRate);
                    if (!v.fading && v.remaining()<=v.fade) {
                        v.fading=true;
                        next[HOWL]=1;
                    }
                }
            }
        }
        var rng=ThreadLocalRandom.current();
        for (int k=0;k<gain.length;k++) {
            if (gain[k]<.003f) { next[k]=0; continue; }
            if (--next[k]>0) continue;
            Take[] choices=TAKES[k];
            int pick=previous[k]<0?rng.nextInt(choices.length):(previous[k]+1+rng.nextInt(choices.length-1))%choices.length;
            previous[k]=pick;
            float pitch=switch(k) {
                case HOWL -> howlRate;
                case RAIN -> .95f+.12f*rng.nextFloat()-.29f*shelter;
                case LEAVES -> .68f+.28f*rng.nextFloat();
                default -> .84f+.17f*rng.nextFloat()+.10f*(float)air.leaf;
            };
            Voice voice=new Voice(k,choices[pick],pitch,gain,spatial);
            if (spatial) voice.position(eye,air);
            next[k]=k==LEAVES?rng.nextInt(38,110):k==HOWL?360:voice.remaining()-voice.fade;
            if (game.getResourceManager().getResource(voice.getSound().getPath()).isEmpty()) continue;
            if (manager.play(voice)==net.minecraft.client.sounds.SoundEngine.PlayResult.STARTED) voices.add(voice);
            else next[k]=10;
        }
    }

    void close() {
        for (Voice v:voices) v.finish();
        voices.clear();
        java.util.Arrays.fill(next,0);
        shelter=0;
    }

    /** Place weather upwind in the world for RTX. Keep the ordinary stereo mix when RTX is off. */
    private static final class Voice extends AbstractTickableSoundInstance {
        final int layer,fade;
        float left;
        boolean fading;
        final float[] mix;
        final float trim;
        int age;
        Voice(int layer,Take take,float rate,float[] mix,boolean spatial) {
            super(SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("nova_visuals","weather/"+layer)),
                    SoundSource.WEATHER,RandomSource.create());
            this.layer=layer;
            this.mix=mix;
            trim=take.gain;
            pitch=rate;
            left=take.ticks;
            fade=layer==LEAVES?2:layer==RAIN?10:32;
            relative=!spatial;
            attenuation=spatial?Attenuation.LINEAR:Attenuation.NONE;
            var one=ConstantFloat.of(1);
            sound=new Sound(Identifier.withDefaultNamespace(take.path),one,one,1,Sound.Type.FILE,false,false,16);
            soundEvent=new WeighedSoundEvents(identifier,null);
            soundEvent.addSound(sound);
            volume=mix[layer]*trim/fade;
        }
        int remaining() { return (int)(left/pitch); }
        void rate(float target) { pitch+=(target-pitch)*.15f; }
        void position(Vec3 eye,WeatherAir air) {
            double speed=Math.max(.5,Math.hypot(air.windX,air.windZ));
            double dx=air.windX/speed,dz=air.windZ/speed;
            double upwind=switch(layer) { case HOWL -> 4.5; case RAIN -> .8; case LEAVES -> -2.7; default -> 2.2; };
            double side=layer==WIND?1.7:layer==HOWL?-1.3:0;
            x=eye.x-dx*upwind-dz*side;
            z=eye.z-dz*upwind+dx*side;
            y=eye.y+(layer==RAIN?3.5:layer==LEAVES?-.8:layer==HOWL?2.1:1);
        }
        @Override public WeighedSoundEvents getOrResolve(SoundManager manager) { return soundEvent; }
        @Override public void tick() {
            left-=pitch;
            if (left<=0) { stop(); return; }
            float envelope=Math.min(1f,Math.min(++age,left/pitch)/fade);
            float target=mix[layer]*trim*(float)Math.sqrt(envelope);
            volume=target>0?target:volume*.60f;
            if (target==0 && volume<.001f) stop();
        }
        void finish() { stop(); }
    }
}
