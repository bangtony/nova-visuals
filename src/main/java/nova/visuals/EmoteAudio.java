package nova.visuals;

import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.ALC10;
import static org.lwjgl.openal.AL10.*;

/** Stereo signed 16-bit PCM from the supplied clip. Separate source so cancellation never cuts a UI sound. */
final class EmoteAudio {
    private static volatile ByteBuffer pcm;
    private static long context;
    private static int buffer,source;

    static void warmUp() {
        Workers.FILES.execute(()->{
            try (var in=EmoteAudio.class.getResourceAsStream("/assets/nova_visuals/cigar.pcm")) {
                if (in==null) return;
                byte[] data=in.readAllBytes();
                pcm=ByteBuffer.allocateDirect(data.length).put(data).flip();
            } catch (IOException e) {
                System.err.println("[Nova Visuals] Emote audio unavailable: "+e);
            }
        });
    }

    static synchronized void play(Minecraft game) {
        long current=ALC10.alcGetCurrentContext();
        if (current==0 || pcm==null) return;
        if (context!=current) {
            context=current;
            source=buffer=0;
        }
        if (buffer==0) {
            buffer=alGenBuffers();
            if (buffer==0) return;
            alBufferData(buffer,AL_FORMAT_STEREO16,pcm.duplicate().position(0),24000);
        }
        if (source==0) source=alGenSources();
        if (source==0) return;
        alSourceStop(source);
        alSourcei(source,AL_BUFFER,buffer);
        alSourcei(source,AL_SOURCE_RELATIVE,AL_TRUE);
        alSource3f(source,AL_POSITION,0f,0f,0f);
        alSourcef(source,AL_ROLLOFF_FACTOR,0f);
        alSourcei(source,AL_LOOPING,AL_FALSE);
        if (!Panels.EMOTES.enabled || !Panels.EMOTES.audio()) return;
        float vol=Panels.EMOTES.volume()*game.options.getSoundSourceVolume(SoundSource.MASTER)*game.options.getSoundSourceVolume(SoundSource.PLAYERS);
        if (vol<=.002f) return;
        alSourcef(source,AL_GAIN,vol);
        alSourceRewind(source);
        alSourcePlay(source);
    }

    static synchronized void stop() {
        if (source!=0 && context==ALC10.alcGetCurrentContext()) alSourceStop(source);
    }

    static synchronized void release() {
        if (context!=0 && context==ALC10.alcGetCurrentContext()) {
            if (source!=0) { alSourceStop(source); alDeleteSources(source); }
            if (buffer!=0) alDeleteBuffers(buffer);
        }
        context=0;
        source=buffer=0;
    }
}
