package nova.visuals;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.system.MemoryUtil;

/** Low-latency OpenAL UI sounds decoded in the background and cleaned up on hot-reload. */
final class UiSounds {
    enum Kind {
        OPEN("ui_1.wav",0.72f),
        TOGGLE_ON("ui_2.wav",0.68f),
        CLICK("ui_3.wav",0.58f),
        TOGGLE_OFF("ui_4.wav",0.65f),
        TAB("ui_5.wav",0.64f),
        NOTIFY("ui_6.wav",0.70f);

        final String file;
        final float gain;
        Kind(String file,float gain) { this.file=file; this.gain=gain; }
    }

    private static final Kind[] KINDS=Kind.values();
    private static final int POOL=4;
    private static final long CLICK_COOLDOWN_NS=45_000_000L;

    static volatile boolean enabled=true;
    static volatile int volume=75;

    private static final byte[][] pcm=new byte[KINDS.length][];
    private static final int[] sampleRates=new int[KINDS.length];
    private static volatile boolean loading, loaded;

    // Main-thread OpenAL state
    private static int[] buffers;
    private static int[] sources;
    private static int nextSource;
    private static long lastClickNs;

    private UiSounds() {}

    static void warmUp() {
        if (loaded || loading) return;
        loading=true;
        Workers.FILES.execute(UiSounds::decodeAll);
    }

    private static void decodeAll() {
        try {
            for (int i=0;i<KINDS.length;i++) {
                String path="/assets/nova_visuals/sounds/"+KINDS[i].file;
                try (var in=UiSounds.class.getResourceAsStream(path)) {
                    if (in==null) continue;
                    byte[] raw=in.readAllBytes();
                    parseWav(i,raw);
                } catch (IOException ignored) {}
            }
            loaded=true;
        } finally {
            loading=false;
        }
    }

    private static void parseWav(int index,byte[] raw) {
        if (raw.length<44) return;
        ByteBuffer bb=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int rate=bb.getInt(24);
        int pos=12;
        while (pos+8<=raw.length) {
            int chunkId=bb.getInt(pos);
            int chunkSize=bb.getInt(pos+4);
            pos+=8;
            // "data" in little-endian ASCII = 0x61746164
            if (chunkId==0x61746164 && chunkSize>0 && pos+chunkSize<=raw.length) {
                byte[] data=new byte[chunkSize];
                System.arraycopy(raw,pos,data,0,chunkSize);
                pcm[index]=data;
                sampleRates[index]=rate>0?rate:44100;
                return;
            }
            pos+=chunkSize+(chunkSize&1);
        }
    }

    static void play(Kind kind) {
        if (!enabled || volume<=0) return;
        if (!loaded) { warmUp(); return; }
        long now=System.nanoTime();
        if (kind==Kind.CLICK) {
            if (now-lastClickNs<CLICK_COOLDOWN_NS) return;
            lastClickNs=now;
        }
        try {
            if (ALC10.alcGetCurrentContext()==0L) return;
            if (!ensureAl()) return;
            int buf=buffers[kind.ordinal()];
            if (buf==0) return;
            float master=1f;
            var mc=Minecraft.getInstance();
            if (mc!=null && mc.options!=null) {
                master=mc.options.getSoundSourceVolume(SoundSource.MASTER);
            }
            float gain=kind.gain*(volume*0.01f)*master;
            if (gain<=0.002f) return;

            int src=sources[nextSource];
            nextSource=(nextSource+1)%POOL;
            AL10.alSourceStop(src);
            AL10.alSourcei(src,AL10.AL_BUFFER,buf);
            AL10.alSourcef(src,AL10.AL_GAIN,gain);
            AL10.alSourcef(src,AL10.AL_PITCH,1f);
            AL10.alSourcei(src,AL10.AL_SOURCE_RELATIVE,AL10.AL_TRUE);
            AL10.alSource3f(src,AL10.AL_POSITION,0f,0f,0f);
            AL10.alSourcePlay(src);
        } catch (Throwable ignored) {
            // Safe no-op in headless test environments.
        }
    }

    private static boolean ensureAl() {
        if (buffers!=null) return true;
        int[] bufs=new int[KINDS.length];
        for (int i=0;i<KINDS.length;i++) {
            byte[] data=pcm[i];
            if (data==null || data.length==0) continue;
            int id=AL10.alGenBuffers();
            ByteBuffer nativeBuf=MemoryUtil.memAlloc(data.length);
            try {
                nativeBuf.put(data).flip();
                AL10.alBufferData(id,AL10.AL_FORMAT_MONO16,nativeBuf,sampleRates[i]);
            } finally {
                MemoryUtil.memFree(nativeBuf);
            }
            bufs[i]=id;
        }
        int[] srcs=new int[POOL];
        for (int i=0;i<POOL;i++) srcs[i]=AL10.alGenSources();
        buffers=bufs;
        sources=srcs;
        return true;
    }

    static void release() {
        if (buffers==null && sources==null) return;
        try {
            if (ALC10.alcGetCurrentContext()!=0L) {
                if (sources!=null) {
                    for (int s:sources) {
                        if (s!=0) { AL10.alSourceStop(s); AL10.alDeleteSources(s); }
                    }
                }
                if (buffers!=null) {
                    for (int b:buffers) {
                        if (b!=0) AL10.alDeleteBuffers(b);
                    }
                }
            }
        } catch (Throwable ignored) {}
        buffers=null;
        sources=null;
        nextSource=0;
    }

    static boolean isLoaded() { return loaded; }
    static int sampleCount(Kind kind) {
        byte[] d=pcm[kind.ordinal()];
        return d==null?0:d.length/2;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("uiSounds","true"));
        String v=p.getProperty("uiSounds.volume");
        if (v!=null) {
            try { volume=Math.clamp(Integer.parseInt(v),0,100); }
            catch (NumberFormatException ignored) { volume=75; }
        }
    }

    static void save(Properties p) {
        p.setProperty("uiSounds",Boolean.toString(enabled));
        p.setProperty("uiSounds.volume",Integer.toString(volume));
    }
}
