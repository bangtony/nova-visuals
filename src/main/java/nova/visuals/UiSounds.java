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

/** Low-latency OpenAL UI sounds with 6 hot-switchable, RMS-normalized sound packs. */
final class UiSounds {
    enum Kind {
        OPEN("open",0.68f),
        CLOSE("close",0.64f),
        TOGGLE_ON("on",0.66f),
        TOGGLE_OFF("off",0.62f),
        TAB("tab",0.58f),
        CLICK("click",0.52f),
        NOTIFY("notify",0.68f);

        final String file;
        final float gain;
        Kind(String file,float gain) { this.file=file; this.gain=gain; }
    }

    enum Pack {
        POP_CLICK("Pop + Click","crisp_pop","crisp_pop","crisp_pop","crisp_pop","kenney_crisp","kenney_crisp","crisp_pop"),
        CRISP_POP("Crisp Pop","crisp_pop"),
        VELVET("Velvet Click","velvet_click"),
        KENNEY("Kenney Crisp","kenney_crisp"),
        SOFT_GLASS("Soft Glass","soft_glass"),
        ORIGINAL("Original","original");

        final String label;
        final String[] folders;

        Pack(String label,String folder) {
            this(label,folder,folder,folder,folder,folder,folder,folder);
        }
        Pack(String label,String open,String close,String on,String off,String tab,String click,String notify) {
            this.label=label;
            this.folders=new String[]{open,close,on,off,tab,click,notify};
        }
        String resource(Kind kind) {
            return "/assets/nova_visuals/sounds/"+folders[kind.ordinal()]+"/"+kind.file+".wav";
        }
    }

    static final Pack[] PACKS=Pack.values();
    static final Kind[] KINDS=Kind.values();
    static final String[] PREVIEW_LABELS={"Open","Close","On","Off","Tab","Click","Notify"};

    static final MenuIcon[] PREVIEW_ICONS={MenuIcon.OPEN,MenuIcon.CLOSE,MenuIcon.SWITCH,MenuIcon.SWITCH_OFF,MenuIcon.TAB,MenuIcon.CURSOR,MenuIcon.BELL};

    static final int PACK_H=112, ENABLE_Y=138, PACK_Y0=258, PACK_Y1=382, VOL_Y=482, PREVIEW_Y=634, DIALOG_H=708;
    static final int BARS=26;
    static final int ENABLE=7600, PACK=7610, TRACK=7620, LESS=7630, MORE=7640, PREVIEW=7650;

    private static final int POOL=4;
    private static final long CLICK_COOLDOWN_NS=45_000_000L;

    static volatile boolean enabled=true;
    static volatile int volume=75;
    static volatile int packIndex=0; // Default: Pop + Click (Crisp Pop + Kenney click_002/003)

    private static final byte[][][] pcm=new byte[PACKS.length][KINDS.length][];
    private static final int[][] sampleRates=new int[PACKS.length][KINDS.length];
    private static final float[][] peaks=new float[PACKS.length][BARS];
    private static volatile boolean loading, loaded;

    // Main-thread OpenAL state
    private static int[][] buffers;
    private static int[] sources;
    private static int nextSource;
    /** The sound system that the numbers above belong to. In another one they stand for sounds of the game. */
    private static long context;
    private static long lastClickNs;

    private UiSounds() {}

    static Pack currentPack() {
        return PACKS[Math.clamp(packIndex,0,PACKS.length-1)];
    }

    /** Loudness along the sound of a switch, from 0 to 1. Zero until the sounds are decoded. */
    static double peak(int pack,int bar) {
        return loaded?peaks[pack][bar]:0;
    }
    private static void measure(int pack) {
        byte[] data=pcm[pack][Kind.TOGGLE_ON.ordinal()];
        if (data==null) return;
        int samples=data.length/2,top=1;
        var loud=new int[BARS];
        for (int i=0;i<samples;i++) {
            int value=Math.abs((short)(data[2*i]&255|data[2*i+1]<<8)),bar=(int)((long)i*BARS/samples);
            loud[bar]=Math.max(loud[bar],value);
            top=Math.max(top,value);
        }
        // The square root keeps the quiet tail visible.
        for (int i=0;i<BARS;i++) peaks[pack][i]=(float)Math.sqrt(loud[i]/(double)top);
    }

    static int packX(int i) { return Menu.optionX(i%3,3); }
    static int packY(int i) { return i<3?PACK_Y0:PACK_Y1; }
    static int previewX(int i) { return Menu.optionX(i,KINDS.length); }
    static boolean isTrack(int id) { return id==TRACK; }

    static int hit(double x,double y) {
        if (Math.abs(y-ENABLE_Y)<=26 && x>=32 && x<=728) return ENABLE;
        for (int i=0;i<PACKS.length;i++) {
            if (Math.abs(y-packY(i))<=PACK_H/2 && Math.abs(x-packX(i))<=112) return PACK+i;
        }
        if (Math.abs(y-VOL_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        int preview=Menu.optionAt(x,y,PREVIEW_Y,KINDS.length);
        return preview<0?-1:PREVIEW+preview;
    }

    static boolean setVolume(int next) {
        next=Math.clamp(next,0,100);
        if (volume==next) return false;
        volume=next;
        return true;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setVolume((int)Math.round(t*100));
    }

    static boolean adjust(int delta) {
        return setVolume(volume+delta*5);
    }

    static void reset() {
        enabled=true;
        volume=75;
        packIndex=0;
    }

    static void warmUp() {
        if (loaded || loading) return;
        loading=true;
        Workers.FILES.execute(UiSounds::decodeAll);
    }

    private static void decodeAll() {
        try {
            for (int p=0;p<PACKS.length;p++) {
                for (int k=0;k<KINDS.length;k++) {
                    String path=PACKS[p].resource(KINDS[k]);
                    try (var in=UiSounds.class.getResourceAsStream(path)) {
                        if (in==null) continue;
                        parseWav(p,k,in.readAllBytes());
                    } catch (IOException ignored) {}
                }
                measure(p);
            }
            loaded=true;
        } finally {
            loading=false;
        }
    }

    private static void parseWav(int pack,int kind,byte[] raw) {
        if (raw.length<44) return;
        ByteBuffer bb=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int rate=bb.getInt(24);
        int pos=12;
        while (pos+8<=raw.length) {
            int chunkId=bb.getInt(pos);
            int chunkSize=bb.getInt(pos+4);
            pos+=8;
            if (chunkId==0x61746164 && chunkSize>0 && pos+chunkSize<=raw.length) {
                byte[] data=new byte[chunkSize];
                System.arraycopy(raw,pos,data,0,chunkSize);
                pcm[pack][kind]=data;
                sampleRates[pack][kind]=rate>0?rate:44100;
                return;
            }
            pos+=chunkSize+(chunkSize&1);
        }
    }

    static void play(Kind kind) {
        play(kind,false);
    }

    static void play(Kind kind,boolean force) {
        if (!force && !enabled) return;
        if (volume<=0) return;
        if (!loaded) { warmUp(); return; }
        long now=System.nanoTime();
        if (!force && kind==Kind.CLICK) {
            if (now-lastClickNs<CLICK_COOLDOWN_NS) return;
            lastClickNs=now;
        }
        try {
            if (ALC10.alcGetCurrentContext()==0L) return;
            if (!ensureAl()) return;
            int p=Math.clamp(packIndex,0,PACKS.length-1);
            int buf=buffers[p][kind.ordinal()];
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
        long now=ALC10.alcGetCurrentContext();
        if (now!=context) {
            buffers=null;
            sources=null;
            nextSource=0;
            context=now;
        }
        if (buffers!=null) return true;
        int[][] bufs=new int[PACKS.length][KINDS.length];
        for (int p=0;p<PACKS.length;p++) {
            for (int k=0;k<KINDS.length;k++) {
                byte[] data=pcm[p][k];
                if (data==null || data.length==0) continue;
                int id=AL10.alGenBuffers();
                ByteBuffer nativeBuf=MemoryUtil.memAlloc(data.length);
                try {
                    nativeBuf.put(data).flip();
                    AL10.alBufferData(id,AL10.AL_FORMAT_MONO16,nativeBuf,sampleRates[p][k]);
                } finally {
                    MemoryUtil.memFree(nativeBuf);
                }
                bufs[p][k]=id;
            }
        }
        int[] srcs=new int[POOL];
        for (int i=0;i<POOL;i++) srcs[i]=AL10.alGenSources();
        buffers=bufs;
        sources=srcs;
        return true;
    }

    /** Also when the game closes its sound system: with every resource pack and another pair of headphones it makes a new one. */
    static void release() {
        if (buffers==null && sources==null) return;
        try {
            if (ALC10.alcGetCurrentContext()==context && context!=0L) {
                if (sources!=null) {
                    for (int s:sources) {
                        if (s!=0) { AL10.alSourceStop(s); AL10.alDeleteSources(s); }
                    }
                }
                if (buffers!=null) {
                    for (int[] row:buffers) {
                        for (int b:row) if (b!=0) AL10.alDeleteBuffers(b);
                    }
                }
            }
        } catch (Throwable ignored) {}
        buffers=null;
        sources=null;
        nextSource=0;
    }

    static boolean isLoaded() { return loaded; }
    static int sampleCount(Pack pack,Kind kind) {
        byte[] d=pcm[pack.ordinal()][kind.ordinal()];
        return d==null?0:d.length/2;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("uiSounds","true"));
        String v=p.getProperty("uiSounds.volume");
        if (v!=null) {
            try { volume=Math.clamp(Integer.parseInt(v),0,100); }
            catch (NumberFormatException ignored) { volume=75; }
        }
        String packName=p.getProperty("uiSounds.pack");
        if (packName!=null) {
            for (int i=0;i<PACKS.length;i++) {
                if (PACKS[i].name().equals(packName)) { packIndex=i; break; }
            }
        }
    }

    static void save(Properties p) {
        p.setProperty("uiSounds",Boolean.toString(enabled));
        p.setProperty("uiSounds.volume",Integer.toString(volume));
        p.setProperty("uiSounds.pack",currentPack().name());
    }
}
