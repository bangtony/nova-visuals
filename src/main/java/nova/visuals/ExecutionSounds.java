package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;

/** The recorded sounds of the kill effect. They come from the own files, so that they also work after an update of a running game. */
final class ExecutionSounds {
    /** The files in sounds/execution and how many of each there are. One of them is chosen at random. */
    enum Kind {
        DRAW(1),COCK(1),SHOT(1),GORE(3),CASING(1),BODY(1),SHEATH(1);
        final int count;
        Kind(int count) { this.count=count; }
    }
    private record Wave(ByteBuffer pcm,int rate) {}

    private static final Kind[] KINDS=Kind.values();
    private static final int EACH=3,SOURCES=10;
    /** How far away the last bit of a sound is heard. */
    private static final double FAR=48;

    private static Future<Wave[]> reading;
    private static Wave[] waves;
    private static final int[] buffers=new int[KINDS.length*EACH];
    private static int[] sources;
    private static int next,loaded;
    /** How high each of them was asked for, and how slowly time runs for all of them. */
    private static final float[] highs=new float[SOURCES];
    private static float tempo=1;
    /** The sound system that the numbers above belong to. */
    private static long context;

    private ExecutionSounds() {}

    /** Every frame while the effect is on. Copies at most one sound, so that the first shot has nothing left to wait for. */
    static void frame() {
        if (waves==null) {
            if (reading==null) reading=Workers.FILES.submit(ExecutionSounds::read);
            else if (reading.isDone()) waves=PixelPatch.result(reading);
            return;
        }
        long now=ALC10.alcGetCurrentContext();
        if (now==0) return;
        if (now!=context) {
            // The numbers of a sound system that is gone mean nothing in this one.
            java.util.Arrays.fill(buffers,0);
            sources=null;
            loaded=next=0;
            context=now;
        }
        if (sources==null) {
            sources=new int[SOURCES];
            for (int i=0;i<SOURCES;i++) sources[i]=AL10.alGenSources();
            return;
        }
        while (loaded<waves.length && waves[loaded]==null) loaded++;
        if (loaded==waves.length) return;
        int id=AL10.alGenBuffers();
        AL10.alBufferData(id,AL10.AL_FORMAT_MONO16,waves[loaded].pcm,waves[loaded].rate);
        buffers[loaded++]=id;
    }
    private static Wave[] read() {
        var all=new Wave[KINDS.length*EACH];
        for (var kind:KINDS) for (int i=0;i<kind.count;i++) {
            String name="/assets/nova_visuals/sounds/execution/"+kind.name().toLowerCase(java.util.Locale.ROOT)+(kind.count>1?"_"+(i+1):"")+".wav";
            try (var in=ExecutionSounds.class.getResourceAsStream(name)) {
                if (in!=null) all[kind.ordinal()*EACH+i]=wave(in.readAllBytes());
            } catch (java.io.IOException missing) {
                // The scene goes on without this sound.
            }
        }
        return all;
    }
    private static Wave wave(byte[] raw) {
        var in=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for (int at=12;at+8<=raw.length;) {
            int size=in.getInt(at+4);
            if (in.getInt(at)==0x61746164) {
                size=Math.min(size,raw.length-at-8)&~1;
                // Memory of Java itself: it goes away with the class.
                var pcm=ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
                pcm.put(raw,at+8,size).flip();
                return new Wave(pcm,in.getInt(24));
            }
            at+=8+size+(size&1);
        }
        return null;
    }

    /** Slow motion: everything that sounds is drawn out and becomes deeper together with the picture. 1 is the usual time. */
    static void tempo(double pace) {
        // A quarter of the speed would leave only a hum, so the sound goes a little less far.
        float to=(float)Math.pow(Math.clamp(pace,.1,1.),.72);
        if (sources==null || Math.abs(to-tempo)<.001f) return;
        tempo=to;
        if (context!=ALC10.alcGetCurrentContext()) return;
        for (int i=0;i<SOURCES;i++) if (highs[i]>0) AL10.alSourcef(sources[i],AL10.AL_PITCH,highs[i]*tempo);
    }

    static void play(Kind kind,double x,double y,double z,float loud,float high) {
        if (sources==null || context!=ALC10.alcGetCurrentContext()) return;
        int id=buffers[kind.ordinal()*EACH+java.util.concurrent.ThreadLocalRandom.current().nextInt(kind.count)];
        if (id==0) return;
        var mc=Minecraft.getInstance();
        double far=mc.gameRenderer.mainCamera().position().distanceTo(new net.minecraft.world.phys.Vec3(x,y,z));
        float gain=loud*mc.options.getFinalSoundSourceVolume(SoundSource.PLAYERS)*(float)Math.pow(Math.max(0,1-far/FAR),1.5);
        if (gain<.002f) return;
        int source=sources[next];
        highs[next]=high;
        next=(next+1)%SOURCES;
        AL10.alSourceStop(source);
        AL10.alSourcei(source,AL10.AL_BUFFER,id);
        AL10.alSourcef(source,AL10.AL_GAIN,Math.min(gain,1));
        AL10.alSourcef(source,AL10.AL_PITCH,high*tempo);
        // Only the direction comes from the sound system, the distance is counted above.
        AL10.alSourcei(source,AL10.AL_SOURCE_RELATIVE,AL10.AL_FALSE);
        AL10.alSourcef(source,AL10.AL_ROLLOFF_FACTOR,0);
        AL10.alSource3f(source,AL10.AL_POSITION,(float)x,(float)y,(float)z);
        AL10.alSourcePlay(source);
    }

    /** When the effect is switched off, the mod leaves or the game closes its sound system. */
    static void release() {
        if (sources!=null && context!=0 && ALC10.alcGetCurrentContext()==context) {
            for (int source:sources) {
                AL10.alSourceStop(source);
                AL10.alDeleteSources(source);
            }
            for (int id:buffers) if (id!=0) AL10.alDeleteBuffers(id);
        }
        java.util.Arrays.fill(buffers,0);
        sources=null;
        java.util.Arrays.fill(highs,0);
        tempo=1;
        loaded=next=0;
        context=0;
    }
    /** Also forgets what was read. */
    static void close() {
        release();
        waves=null;
        reading=null;
    }
}
