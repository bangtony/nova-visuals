package nova.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;

/** The recorded sounds of the kill effect. They come from the own files, so that they also work after an update of a running game. */
final class ExecutionSounds {
    /** Who needs a sound: Execution, the Domain Expansion, the Rasengan, the Chidori, or Hollow Purple. */
    static final int GUN=1,DOMAIN=2,CHAKRA=4,BIRDS=8,VOID=16,ALL=GUN|DOMAIN|CHAKRA|BIRDS|VOID;
    /** The files and how many of each there are. One of them is chosen at random. */
    enum Kind {
        DRAW(1,GUN),COCK(1,GUN),SHOT(1,GUN),GORE(3,GUN),CASING(1,GUN),BODY(1,GUN),SHEATH(1,GUN),VOICE(1,DOMAIN),WORDS(1,DOMAIN),BELL(1,DOMAIN),STORM(1,DOMAIN),ECHO(1,DOMAIN),
        TEAR(1,DOMAIN),SPRAY(1,DOMAIN),SLAP(3,DOMAIN),DRIPS(1,DOMAIN),POOF(1,CHAKRA),BALL(1,CHAKRA),GONE(1,CHAKRA),BLOW(1,CHAKRA),BLAST(1,CHAKRA),FLY(1,CHAKRA),
        EYE(1,BIRDS),CHIRP(1,BIRDS),PIERCE(1,BIRDS),STRIKE(1,BIRDS),
        ORBS(1,VOID),DROP(1,VOID),PHRASE(1,VOID),CHARGE(1,VOID),BOOM(1,VOID);
        final int count,users;
        Kind(int count,int users) {
            this.count=count;
            this.users=users;
        }
        /** An echo dies away evenly, and the tearing is recorded as slow as the picture is then. */
        private boolean steady() { return this==ECHO || this==TEAR; }
        /** It sounds in the head of the player, in both ears alike, and not from a place in the world. */
        private boolean near() { return this==EYE || this==DROP || this==PHRASE; }
        private String folder() { return users==DOMAIN?"sukuna":users==CHAKRA?"rasengan":users==BIRDS?"chidori":users==VOID?"hollow":"execution"; }
    }
    private record Wave(ByteBuffer pcm,int rate) {}

    private static final Kind[] KINDS=Kind.values();
    private static final int EACH=3,SOURCES=10;
    /** How far away the last bit of a sound is heard. */
    private static final double FAR=48;

    private static Future<Wave[]> reading;
    private static final Wave[] waves=new Wave[KINDS.length*EACH];
    /** For whom the files are read by now, and for whom they are being read. */
    private static int known,asked;
    private static final int[] buffers=new int[KINDS.length*EACH];
    private static int[] sources;
    private static int next;
    /** What each source plays, and how loud. */
    private static final Kind[] plays=new Kind[SOURCES];
    private static final float[] gains=new float[SOURCES];
    /** How high each of them was asked for, and how slowly time runs for all of them. */
    private static final float[] highs=new float[SOURCES];
    private static float tempo=1;
    /** The sound system that the numbers above belong to. */
    private static long context;

    private ExecutionSounds() {}

    /** Every frame while an effect is on. Copies at most one sound, so that the first scene has nothing left to wait for. */
    static void frame(int user) {
        if (reading!=null) {
            if (!reading.isDone()) return;
            var read=PixelPatch.result(reading);
            for (int i=0;i<read.length;i++) if (waves[i]==null) waves[i]=read[i];
            known|=asked;
            reading=null;
        }
        if ((known&user)==0) {
            asked=user;
            reading=Workers.FILES.submit(()->read(user));
            return;
        }
        long now=ALC10.alcGetCurrentContext();
        if (now==0) return;
        if (now!=context) {
            // The numbers of a sound system that is gone mean nothing in this one.
            java.util.Arrays.fill(buffers,0);
            sources=null;
            next=0;
            context=now;
        }
        if (sources==null) {
            sources=new int[SOURCES];
            for (int i=0;i<SOURCES;i++) sources[i]=AL10.alGenSources();
            return;
        }
        for (int i=0;i<waves.length;i++) {
            if (waves[i]==null || buffers[i]!=0) continue;
            int id=AL10.alGenBuffers();
            AL10.alBufferData(id,AL10.AL_FORMAT_MONO16,waves[i].pcm,waves[i].rate);
            buffers[i]=id;
            return;
        }
    }
    private static Wave[] read(int user) {
        var all=new Wave[KINDS.length*EACH];
        for (var kind:KINDS) if ((kind.users&user)!=0) for (int i=0;i<kind.count;i++) {
            String name="/assets/nova_visuals/sounds/"+kind.folder()+"/"+kind.name().toLowerCase(java.util.Locale.ROOT)+(kind.count>1?"_"+(i+1):"")+".wav";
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
        for (int i=0;i<SOURCES;i++) if (highs[i]>0 && plays[i]!=null && !plays[i].steady()) AL10.alSourcef(sources[i],AL10.AL_PITCH,highs[i]*tempo);
    }

    static void play(Kind kind,double x,double y,double z,float loud,float high) { play(kind,x,y,z,loud,high,0); }
    /** The first seconds of it may be left out. */
    static void play(Kind kind,double x,double y,double z,float loud,float high,double from) {
        if (sources==null || context!=ALC10.alcGetCurrentContext()) return;
        int id=buffers[kind.ordinal()*EACH+java.util.concurrent.ThreadLocalRandom.current().nextInt(kind.count)];
        if (id==0) return;
        if (kind.near()) {
            var eye=Minecraft.getInstance().gameRenderer.mainCamera().position();
            x=eye.x;
            y=eye.y;
            z=eye.z;
        }
        float gain=heard(x,y,z,loud);
        if (gain<.002f) return;
        int source=sources[next];
        highs[next]=high;
        plays[next]=kind;
        gains[next]=Math.min(gain,1);
        next=(next+1)%SOURCES;
        AL10.alSourceStop(source);
        AL10.alSourcei(source,AL10.AL_BUFFER,id);
        AL10.alSourcef(source,AL10.AL_GAIN,Math.min(gain,1));
        AL10.alSourcef(source,AL10.AL_PITCH,kind.steady()?high:high*tempo);
        // Only the direction comes from the sound system, the distance is counted above.
        AL10.alSourcei(source,AL10.AL_SOURCE_RELATIVE,kind.near()?AL10.AL_TRUE:AL10.AL_FALSE);
        AL10.alSourcef(source,AL10.AL_ROLLOFF_FACTOR,0);
        if (kind.near()) AL10.alSource3f(source,AL10.AL_POSITION,0,0,0);
        else AL10.alSource3f(source,AL10.AL_POSITION,(float)x,(float)y,(float)z);
        if (from>0) AL10.alSourcef(source,AL11.AL_SEC_OFFSET,(float)from);
        AL10.alSourcePlay(source);
    }

    private static float heard(double x,double y,double z,float loud) {
        var mc=Minecraft.getInstance();
        double far=mc.gameRenderer.mainCamera().position().distanceTo(new net.minecraft.world.phys.Vec3(x,y,z));
        return loud*mc.options.getFinalSoundSourceVolume(SoundSource.PLAYERS)*(float)Math.pow(Math.max(0,1-far/FAR),1.5);
    }
    /** What makes this sound is somewhere else by now. */
    static void move(Kind kind,double x,double y,double z,float loud,float high) {
        if (sources==null || context!=ALC10.alcGetCurrentContext()) return;
        for (int i=0;i<SOURCES;i++) if (plays[i]==kind) {
            gains[i]=Math.min(heard(x,y,z,loud),1);
            highs[i]=high;
            AL10.alSourcef(sources[i],AL10.AL_GAIN,gains[i]);
            AL10.alSourcef(sources[i],AL10.AL_PITCH,kind.steady()?high:high*tempo);
            AL10.alSource3f(sources[i],AL10.AL_POSITION,(float)x,(float)y,(float)z);
        }
    }

    /** How loud these go on, from 0 to 1. Null means all of them. */
    static void level(Kind kind,float part) {
        if (sources==null || context!=ALC10.alcGetCurrentContext()) return;
        for (int i=0;i<SOURCES;i++) if (plays[i]!=null && (kind==null || plays[i]==kind)) {
            AL10.alSourcef(sources[i],AL10.AL_GAIN,gains[i]*Math.clamp(part,0f,1f));
            if (part>0) continue;
            AL10.alSourceStop(sources[i]);
            plays[i]=null;
        }
    }
    private static boolean held;
    /** While the game stands still, so do they. */
    static void hold(boolean still) {
        if (still==held || sources==null || context!=ALC10.alcGetCurrentContext()) return;
        held=still;
        for (int source:sources) {
            int state=AL10.alGetSourcei(source,AL10.AL_SOURCE_STATE);
            if (still && state==AL10.AL_PLAYING) AL10.alSourcePause(source);
            else if (!still && state==AL10.AL_PAUSED) AL10.alSourcePlay(source);
        }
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
        java.util.Arrays.fill(plays,null);
        tempo=1;
        next=0;
        held=false;
        context=0;
    }
    /** This one does not need its sounds any more. What the others still need is copied once more. */
    static void close(int user) {
        release();
        known&=ALL&~user;
        if (asked==user) reading=null;
        for (int i=0;i<waves.length;i++) if ((KINDS[i/EACH].users&known)==0) waves[i]=null;
    }
}
