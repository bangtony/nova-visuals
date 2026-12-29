package nova.visuals;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.IntBuffer;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTEfx;
import org.lwjgl.openal.SOFTDeferredUpdates;
import org.lwjgl.openal.SOFTHRTF;
import org.lwjgl.system.MemoryStack;

/**
 * OpenAL EFX runtime backend for RTX Sounds.
 * Client thread snapshots listener/world state and schedules Workers.POOL ray traces.
 * SoundEngineExecutor owns all OpenAL EFX objects, smoothing, filters, and aux sends.
 */
final class RtxAudio {
    private static final int SLOTS = RtxTracer.SLOTS;
    private static final int MAX_PENDING_TRACES = 6;
    private static final long ENV_INTERVAL_NS = 180_000_000L;
    private static final long SRC_INTERVAL_NS = 120_000_000L;
    private static final long CLEAN_INTERVAL_NS = 500_000_000L;

    private static final VarHandle CHANNEL_SOURCE, ENGINE_EXECUTOR, ENGINE_LIBRARY, LIBRARY_DEVICE;
    static {
        try {
            var lookup = MethodHandles.lookup();
            CHANNEL_SOURCE = MethodHandles.privateLookupIn(Channel.class, lookup)
                    .findVarHandle(Channel.class, "source", int.class);
            ENGINE_EXECUTOR = MethodHandles.privateLookupIn(SoundEngine.class, lookup)
                    .findVarHandle(SoundEngine.class, "executor", SoundEngineExecutor.class);
            ENGINE_LIBRARY = MethodHandles.privateLookupIn(SoundEngine.class, lookup)
                    .findVarHandle(SoundEngine.class, "library", Library.class);
            LIBRARY_DEVICE = MethodHandles.privateLookupIn(Library.class, lookup)
                    .findVarHandle(Library.class, "currentDevice", long.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind OpenAL audio handles", e);
        }
    }

    /** Per-OpenAL-source state (owned strictly by SoundEngineExecutor). */
    private static final class SourceState {
        final int alSource;
        final int generation;
        final SoundSource category;
        final int kind;
        int directFilter;
        final int[] sendFilters = new int[SLOTS];
        double trueX, trueY, trueZ;
        float targetX, targetY, targetZ;
        float curX, curY, curZ;
        float curDirectGain = 1f, curDirectHf = 1f;
        float tgtDirectGain = 1f, tgtDirectHf = 1f;
        final float[] curSend = new float[SLOTS];
        final float[] tgtSend = new float[SLOTS];
        final float[] curSendHf = {1f, 1f, 1f, 1f};
        final float[] tgtSendHf = {1f, 1f, 1f, 1f};
        float airFactor;
        boolean hasResult;
        boolean redirected;

        SourceState(int alSource, int gen, SoundSource category, int kind, double x, double y, double z) {
            this.alSource = alSource;
            this.generation = gen;
            this.category = category;
            this.kind = kind;
            this.trueX = x; this.trueY = y; this.trueZ = z;
            // Smooth only the diffraction offset. Vanilla movement stays instantaneous.
        }
    }

    /** Lightweight coordinate snapshot sent to the client thread for ray-trace scheduling. */
    private record SourceSnap(int alSource, int gen, SoundSource category, int kind, double x, double y, double z, long lastTraceNs) {}

    // ---- Shared cross-thread state ----
    private static volatile boolean enabled;
    private static volatile boolean efxSupported;
    private static volatile boolean hrtfSupported;
    private static volatile boolean deferredUpdates;
    private static volatile int maxSends;
    private static volatile RtxTracer.Config activeCfg;
    private static volatile RtxTracer.EnvResult latestEnv;
    private static volatile RtxTracer.RaySegment[] envRays = RtxTracer.EMPTY_RAYS;
    private static volatile RtxTracer.RaySegment[] lastSourceRays = RtxTracer.EMPTY_RAYS;
    private static volatile int rayVersion;
    private static volatile boolean pendingResetDevice;
    private static volatile boolean lastHrtfState;
    private static volatile boolean disabledDirty;
    private static volatile long lastDeviceHandle;

    private static volatile double listenerX, listenerY, listenerZ;
    private static volatile int listenerFluid;
    private static volatile long listenerRevision;
    private static volatile boolean listenerValid;
    private static volatile double lastEnvX, lastEnvY, lastEnvZ;
    private static volatile long lastEnvTimeNs, lastEnvRev, lastCleanNs;
    private static volatile Future<?> envJob;
    private static final AtomicInteger inflightSources = new AtomicInteger();
    private static final AtomicInteger generationSeq = new AtomicInteger(1);

    private static final ConcurrentHashMap<Integer, SourceSnap> snapshots = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<RtxTracer.EnvResult> envQueue = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<RtxTracer.SourceResult> sourceQueue = new ConcurrentLinkedQueue<>();
    // Short-lived cache of direct occlusion quantized to 1-block cells so repeated footsteps don't pop on frame 0.
    private static final ConcurrentHashMap<Long, Float> quickCache = new ConcurrentHashMap<>();
    private static volatile long quickCacheRev;
    private static volatile long quickCacheClearedNs;
    private static volatile int quickLx = Integer.MIN_VALUE, quickLy, quickLz;
    private static volatile float listenerSky = 0.5f;
    private static volatile boolean elytraActive;

    // ---- SoundEngineExecutor-owned OpenAL state ----
    private static long context;
    private static final int[] auxSlots = new int[SLOTS];
    private static final int[] reverbEffects = new int[SLOTS];
    private static final boolean[] effectIsEax = new boolean[SLOTS];
    private static final Map<Integer, SourceState> alSources = new java.util.HashMap<>();
    private static long lastApplyNs;
    private static RtxTracer.EnvResult appliedEnv;
    private static boolean efxReady;
    private static boolean efxFailedForContext;
    private static final float[] lastEffDecay = new float[SLOTS];
    private static final float[] lastEffHf = new float[SLOTS];
    private static final float[] lastEffDensity = new float[SLOTS];
    private static final float[] lastEffDiff = new float[SLOTS];
    private static final float[] lastEffDelay = new float[SLOTS];

    private static java.lang.ref.WeakReference<SoundEngineExecutor> cachedExecutor = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<ClientLevel> cachedLevel = new java.lang.ref.WeakReference<>(null);

    private RtxAudio() {}

    static boolean isEfxSupported() { return efxSupported; }
    static boolean isHrtfSupported() { return hrtfSupported; }
    static int activeAuxSends() { return maxSends; }
    static RtxTracer.EnvResult latestEnv() { return latestEnv; }
    static RtxTracer.RaySegment[] envRays() { return envRays; }
    static RtxTracer.RaySegment[] sourceRays() { return lastSourceRays; }
    static int rayVersion() { return rayVersion; }

    /** Called by Library.createAttributes RETURN patch so OpenAL reserves 4 auxiliary sends per source (zero runtime cost when disabled). */
    static IntBuffer ensureAuxSends(IntBuffer attrs) {
        if (attrs == null) return null;
        int start = attrs.position();
        int limit = attrs.limit();
        // Find trailing 0 terminator and check if ALC_MAX_AUXILIARY_SENDS is already set.
        int end = limit;
        for (int i = start; i < limit; i += 2) {
            int key = attrs.get(i);
            if (key == 0) { end = i; break; }
            if (key == EXTEfx.ALC_MAX_AUXILIARY_SENDS) return attrs;
        }
        if (end + 3 <= attrs.capacity()) {
            attrs.limit(end + 3);
            attrs.put(end, EXTEfx.ALC_MAX_AUXILIARY_SENDS);
            attrs.put(end + 1, SLOTS);
            attrs.put(end + 2, 0);
            attrs.position(start);
        }
        return attrs;
    }

    /** Called by SoundEngine.loadLibrary REPLACE patch on Library.init. */
    static void initLibrary(Library library, String device, com.mojang.blaze3d.audio.DeviceList devices, boolean vanillaHrtf) {
        boolean wantHrtf = vanillaHrtf || (Panels.RTX_SOUNDS.effective() && Panels.RTX_SOUNDS.hrtf());
        lastHrtfState = Panels.RTX_SOUNDS.effective() && Panels.RTX_SOUNDS.hrtf();
        library.init(device, devices, wantHrtf);
        try {
            long dev = (long) LIBRARY_DEVICE.get(library);
            lastDeviceHandle = dev;
            var caps = ALC.getCapabilities();
            if (caps != null) {
                hrtfSupported = caps.ALC_SOFT_HRTF;
                efxSupported = caps.ALC_EXT_EFX;
            }
        } catch (Throwable ignored) {
            lastDeviceHandle = 0;
        }
    }

    /** Called when settings change or the panel is toggled. */
    static void syncConfig(boolean on, RtxTracer.Config cfg) {
        boolean wasEnabled = enabled;
        enabled = on;
        activeCfg = cfg;
        if (!on) {
            if (wasEnabled) {
                disabledDirty = true;
                clearClientState();
                // Restore vanilla HRTF setting if we had forced it on.
                if (lastHrtfState) {
                    lastHrtfState = false;
                    pendingResetDevice = true;
                }
            }
            return;
        }
        if (!wasEnabled) {
            disabledDirty = false;
            lastEnvTimeNs = 0;
        }
        if (!cfg.rays() && (envRays.length != 0 || lastSourceRays.length != 0)) {
            envRays = RtxTracer.EMPTY_RAYS;
            lastSourceRays = RtxTracer.EMPTY_RAYS;
            rayVersion++;
        }
        boolean wantHrtf = Panels.RTX_SOUNDS.hrtf();
        if (wantHrtf != lastHrtfState) {
            lastHrtfState = wantHrtf;
            pendingResetDevice = true;
        }
    }

    static void requestHrtfReset() {
        if (!enabled) return;
        lastHrtfState = Panels.RTX_SOUNDS.hrtf();
        pendingResetDevice = true;
    }

    /** Called from SoundEngine.destroy (OpenAL thread or shutdown) to discard context-bound EFX handles. */
    static void destroy() {
        releaseOnAudioThread();
        clearClientState();
        latestEnv = null;
        lastDeviceHandle = 0;
    }

    /** Called from Core.leave on hot-update or shutdown. */
    static void shutdown() {
        enabled = false;
        disabledDirty = true;
        var exec = cachedExecutor.get();
        if (exec != null) {
            try { exec.execute(RtxAudio::releaseOnAudioThread); }
            catch (RuntimeException ignored) {}
        }
        clearClientState();
        latestEnv = null;
        cachedExecutor.clear();
        cachedLevel.clear();
    }

    /** Called when player leaves world / disconnects. */
    static void worldClosed() {
        clearClientState();
        latestEnv = null;
        listenerValid = false;
        cachedLevel.clear();
    }

    private static void clearClientState() {
        if (envJob != null) {
            envJob.cancel(false);
            envJob = null;
        }
        snapshots.clear();
        envQueue.clear();
        sourceQueue.clear();
        quickCache.clear();
        envRays = RtxTracer.EMPTY_RAYS;
        lastSourceRays = RtxTracer.EMPTY_RAYS;
        rayVersion++;
        lastEnvTimeNs = 0;
        lastEnvRev = -1;
        elytraActive = false;
        latestEnv = null;
        listenerSky = 0.5f;
        listenerValid = false;
    }

    // ---- Client thread hooks ----

    /** Called from SoundEngine.updateSource RETURN (client thread). */
    static void listenerUpdated(SoundEngine engine, Camera camera) {
        if (!enabled && !disabledDirty && !pendingResetDevice) return;
        try {
            var exec = (SoundEngineExecutor) ENGINE_EXECUTOR.get(engine);
            if (exec != null && cachedExecutor.get() != exec) cachedExecutor = new java.lang.ref.WeakReference<>(exec);
            var lib = (Library) ENGINE_LIBRARY.get(engine);
            if (lib != null) lastDeviceHandle = (long) LIBRARY_DEVICE.get(lib);
        } catch (Throwable ignored) {}
        if (camera == null || !camera.isInitialized()) return;
        Vec3 pos = camera.position();
        listenerX = pos.x;
        listenerY = pos.y;
        listenerZ = pos.z;
        listenerFluid = RtxTracer.fluidCode(camera.getFluidInCamera());
        listenerValid = true;
        var mc = Minecraft.getInstance();
        if (mc.level != null && cachedLevel.get() != mc.level) {
            cachedLevel = new java.lang.ref.WeakReference<>(mc.level);
            quickCache.clear();
            lastEnvTimeNs = 0;
        }
        if (pendingResetDevice) {
            pendingResetDevice = false;
            applyHrtfChange(mc);
        }
    }

    private static void applyHrtfChange(Minecraft mc) {
        long device = lastDeviceHandle;
        boolean want = mc.options.directionalAudio().get() || (enabled && Panels.RTX_SOUNDS.hrtf());
        if (device != 0 && hrtfSupported) {
            var exec = cachedExecutor.get();
            if (exec != null) {
                exec.execute(() -> {
                    try (MemoryStack stack = MemoryStack.stackPush()) {
                        IntBuffer attrs = stack.mallocInt(5);
                        attrs.put(SOFTHRTF.ALC_HRTF_SOFT).put(want ? ALC10.ALC_TRUE : ALC10.ALC_FALSE);
                        attrs.put(SOFTHRTF.ALC_HRTF_ID_SOFT).put(0);
                        attrs.put(0).flip();
                        SOFTHRTF.alcResetDeviceSOFT(device, attrs);
                    } catch (Throwable ignored) {
                        // Fall back cleanly if the driver rejects live device reset.
                    }
                });
                return;
            }
        }
        try { mc.getSoundManager().reload(); }
        catch (Throwable ignored) {}
    }

    /** Called from SoundEngine.tick RETURN (client thread). Coordinates async ray tracing on Workers.POOL. */
    static void tick(SoundEngine engine, boolean paused) {
        if (!enabled || paused || !listenerValid) return;
        var cfg = activeCfg;
        if (cfg == null) return;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        long now = System.nanoTime();
        double lx = listenerX, ly = listenerY, lz = listenerZ;
        int fluid = listenerFluid;
        int bx = (int) Math.floor(lx), bz = (int) Math.floor(lz);
        int by = (int) Math.floor(ly);
        long rev = TerrainChanges.neighborhood(bx >> 4, bz >> 4);
        listenerRevision = rev;

        // Invalidate occlusion cache when chunks change OR when listener moves to a new block.
        if (rev != quickCacheRev || bx != quickLx || by != quickLy || bz != quickLz || now - quickCacheClearedNs > 2_000_000_000L) {
            quickCache.clear();
            quickCacheRev = rev;
            quickLx = bx; quickLy = by; quickLz = bz;
            quickCacheClearedNs = now;
        }

        // 1. Periodic environment probe around the listener's ears (faster while gliding on elytra in caves).
        if (envJob != null && envJob.isDone()) envJob = null;
        double moveSq = (lx - lastEnvX) * (lx - lastEnvX) + (ly - lastEnvY) * (ly - lastEnvY) + (lz - lastEnvZ) * (lz - lastEnvZ);
        long envInterval = elytraActive ? 75_000_000L : ENV_INTERVAL_NS;
        double moveLimit = elytraActive ? 1.0 : 2.25;
        boolean envDue = envJob == null && (lastEnvTimeNs == 0 || rev != lastEnvRev || moveSq > moveLimit || now - lastEnvTimeNs >= envInterval);
        if (envDue) {
            lastEnvX = lx; lastEnvY = ly; lastEnvZ = lz;
            lastEnvTimeNs = now; lastEnvRev = rev;
            envJob = Workers.POOL.submit(() -> {
                for (int attempt = 0; attempt < 2; attempt++) {
                    try {
                        var res = RtxTracer.probeEnvironment(level, lx, ly, lz, fluid, cfg);
                        if (!validTrace(level, rev, cfg)) return;
                        envQueue.add(res);
                        latestEnv = res;
                        listenerSky = res.skyFraction();
                        if (cfg.rays()) {
                            envRays = res.debugRays();
                            rayVersion++;
                        }
                        return;
                    } catch (RuntimeException retry) {}
                }
            });
        }

        // 2. Clean stale snapshots periodically.
        if (now - lastCleanNs >= CLEAN_INTERVAL_NS) {
            lastCleanNs = now;
            Iterator<Map.Entry<Integer, SourceSnap>> it = snapshots.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next().getValue();
                if (now - e.lastTraceNs > 30_000_000_000L) it.remove();
            }
        }

        // 3. Schedule bounded source ray traces (always include WEATHER & ELYTRA).
        int budget = MAX_PENDING_TRACES - inflightSources.get();
        if (budget <= 0) return;
        float maxDistSq = cfg.maxDistance() * cfg.maxDistance() * 1.4f;
        float sky = listenerSky;
        var envNow = latestEnv;
        boolean sawElytra = false;
        for (var snap : snapshots.values()) {
            boolean isWeather = snap.kind == RtxTracer.KIND_WEATHER;
            boolean isElytra = snap.kind == RtxTracer.KIND_ELYTRA;
            if (isElytra) sawElytra = true;
            if (budget <= 0) continue;
            long minInterval = isElytra ? 65_000_000L : SRC_INTERVAL_NS;
            if (now - snap.lastTraceNs < minInterval) continue;
            double dSq = (snap.x - lx) * (snap.x - lx) + (snap.y - ly) * (snap.y - ly) + (snap.z - lz) * (snap.z - lz);
            if (!isWeather && !isElytra && (dSq > maxDistSq || dSq < 0.04)) continue;
            if (isWeather && dSq > RtxTracer.MAX_WEATHER_TRACE * RtxTracer.MAX_WEATHER_TRACE) continue;
            if (!snapshots.replace(snap.alSource, snap, new SourceSnap(snap.alSource, snap.gen, snap.category,
                    snap.kind, snap.x, snap.y, snap.z, now))) continue;
            budget--;
            inflightSources.incrementAndGet();
            float catScale = categoryOcclusionScale(snap.category);
            Workers.POOL.submit(() -> {
                try {
                    for (int attempt = 0; attempt < 2; attempt++) {
                        try {
                            var res = RtxTracer.traceSource(level, snap.alSource, snap.gen, snap.x, snap.y, snap.z,
                                    lx, ly, lz, fluid, sky, catScale, snap.kind, envNow, cfg);
                            if (!validTrace(level, rev, cfg)) return;
                            sourceQueue.add(res);
                            if (cfg.rays() && res.debugRays().length > 0) {
                                lastSourceRays = res.debugRays();
                                rayVersion++;
                            }
                            return;
                        } catch (RuntimeException retry) {}
                    }
                } finally {
                    inflightSources.decrementAndGet();
                }
            });
        }
        elytraActive = sawElytra;
    }

    /** Fast cached direct-ray occlusion lookup for frame-0 attenuation. */
    static float cachedQuickOcclusion(double sx, double sy, double sz, int kind) {
        if (!enabled || !listenerValid || kind == RtxTracer.KIND_ELYTRA) return 0f;
        long key = (((long) Math.floor(sx) & 0x1FFFFFL) << 42)
                | (((long) Math.floor(sy) & 0xFFFFFL) << 21)
                | ((long) Math.floor(sz) & 0x1FFFFFL);
        if (kind == RtxTracer.KIND_EXPLOSION) key ^= 0x5A5A5A5A5A5A5AL;
        Float hit = quickCache.get(key);
        if (hit != null) return hit;
        ClientLevel level = cachedLevel.get();
        if (level == null) return 0f;
        try {
            var cfg = activeCfg;
            float occ = RtxTracer.quickOcclusion(level, sx, sy, sz, listenerX, listenerY, listenerZ,
                    cfg == null || cfg.materials(), kind);
            if (quickCache.size() < 512) quickCache.put(key, occ);
            return occ;
        } catch (RuntimeException ignored) {
            return 0f;
        }
    }

    private static int classifySound(SoundInstance sound) {
        SoundSource cat = sound.getSource();
        if (cat == SoundSource.WEATHER) return RtxTracer.KIND_WEATHER;
        var id = sound.getIdentifier();
        String path = id != null ? id.getPath() : "";
        if (path.contains("explode") || path.contains("explosion") || path.contains("wind_charge.burst")
                || path.contains("firework_rocket.blast") || path.contains("firework_rocket.large_blast")) {
            return RtxTracer.KIND_EXPLOSION;
        }
        if (path.contains("elytra")) return RtxTracer.KIND_ELYTRA;
        if (path.contains("bow") || path.contains("crossbow")) return RtxTracer.KIND_BOW;
        if (path.contains("anvil") || path.contains("note_block") || path.contains("bell")
                || path.contains("amethyst") || path.contains("chime") || path.contains("trident.thunder")) {
            return RtxTracer.KIND_RESONANT;
        }
        if (cat == SoundSource.BLOCKS && (path.endsWith(".hit") || path.endsWith(".break")
                || path.endsWith(".place") || path.contains(".dig"))) {
            return RtxTracer.KIND_MINING;
        }
        return RtxTracer.KIND_DEFAULT;
    }

    private static boolean shouldProcess(SoundInstance sound) {
        if (sound == null || sound.isRelative()) return false;
        if (sound.getAttenuation() == SoundInstance.Attenuation.NONE) return false;
        SoundSource cat = sound.getSource();
        return cat != SoundSource.MUSIC && cat != SoundSource.UI;
    }

    private static float categoryOcclusionScale(SoundSource cat) {
        if (cat == SoundSource.WEATHER) return 0.90f;
        if (cat == SoundSource.AMBIENT) return 0.90f;
        if (cat == SoundSource.RECORDS) return 1.10f;
        return 1.0f;
    }

    // ---- SoundEngineExecutor (OpenAL thread) hooks ----

    /** Called from SoundEngine.lambda$play$0 HEAD (runs on SoundEngineExecutor with OpenAL context current). */
    static void sourceStarted(SoundInstance sound, Vec3 pos, Channel channel) {
        if (!enabled && !disabledDirty) return;
        int al = sourceId(channel);
        if (al == 0) return;
        if (!enabled || !shouldProcess(sound)) {
            SourceState previous = alSources.remove(al);
            if (previous != null && efxReady && ALC10.alcGetCurrentContext() == context) {
                detachSource(al);
                freeSourceFilters(previous);
            }
            snapshots.remove(al);
            return;
        }
        if (!ensureEfx()) return;
        int gen = generationSeq.incrementAndGet();
        SourceState st = alSources.get(al);
        if (st != null) {
            freeSourceFilters(st);
        }
        SoundSource cat = sound.getSource();
        int kind = classifySound(sound);
        if (kind == RtxTracer.KIND_ELYTRA) elytraActive = true;
        st = new SourceState(al, gen, cat, kind, pos.x, pos.y, pos.z);
        alSources.put(al, st);
        snapshots.put(al, new SourceSnap(al, gen, cat, kind, pos.x, pos.y, pos.z, System.nanoTime()));

        // Apply calibrated frame-0 direct occlusion + environment-scaled reverb (explosions boom, mining stays crisp, elytra reflects).
        var cfg = activeCfg;
        if (cfg != null) {
            boolean isWeather = kind == RtxTracer.KIND_WEATHER;
            boolean isMining = kind == RtxTracer.KIND_MINING;
            boolean isExplosion = kind == RtxTracer.KIND_EXPLOSION;
            boolean isElytra = kind == RtxTracer.KIND_ELYTRA;
            boolean isBow = kind == RtxTracer.KIND_BOW;
            boolean isResonant = kind == RtxTracer.KIND_RESONANT;
            float catScale = categoryOcclusionScale(cat) * (isExplosion ? 0.55f : 1.0f);
            float quickOcc = (cfg.occlusion() && !isElytra) ? cachedQuickOcclusion(pos.x, pos.y, pos.z, kind) * cfg.occlusionScale() * catScale : 0f;
            float g = isExplosion ? (float) Math.exp(-quickOcc * 0.40) : (float) Math.exp(-quickOcc * RtxTracer.OCC_GAIN_EXP);
            float hf = isExplosion ? (float) Math.exp(-quickOcc * 1.35) : (float) Math.exp(-quickOcc * RtxTracer.OCC_HF_EXP);
            if (isExplosion) {
                double dx = pos.x - listenerX, dy = pos.y - listenerY, dz = pos.z - listenerZ;
                if (dx * dx + dy * dy + dz * dz < 576.0) g = Math.max(g, 0.22f);
            }
            float sky = listenerSky;
            if (isWeather && cfg.occlusion()) {
                float cover = Math.clamp(1f - (sky - 0.02f) / 0.20f, 0f, 1f);
                if (cover > 0f) {
                    g = Math.min(g, 1f - cover * 0.86f);
                    hf = Math.min(hf, 1f - cover * 0.92f);
                }
            }
            if (cfg.fluids()) {
                if (listenerFluid == 1) { g *= 0.82f; hf = Math.min(hf, 0.15f); }
                else if (listenerFluid == 2) { g *= 0.55f; hf = Math.min(hf, 0.05f); }
                else if (listenerFluid == 3) { g *= 0.78f; hf = Math.min(hf, 0.40f); }
            }
            st.curDirectGain = st.tgtDirectGain = Math.clamp(g, 0.015f, 1f);
            st.curDirectHf = st.tgtDirectHf = Math.clamp(hf, 0.015f, 1f);
            float occSendDamp = (float) Math.exp(-quickOcc * (isExplosion ? 0.32f : RtxTracer.OCC_SEND_EXP));
            float catReverb = isMining ? 0.50f : isBow ? 0.65f : isResonant ? 1.35f : isExplosion ? 1.65f : isElytra ? 1.45f : isWeather ? (0.35f + 0.65f * sky) : 1.0f;
            float maxSend = isExplosion ? 0.92f : isElytra ? 0.85f : isResonant ? 0.78f : 0.55f;
            var env = latestEnv;
            for (int k = 0; k < maxSends; k++) {
                float envWet = (cfg.reverb() && env != null) ? env.slotGain()[k] : 0f;
                float sInit = envWet * occSendDamp * catReverb * (isExplosion ? 1.05f : 0.85f);
                st.curSend[k] = st.tgtSend[k] = Math.clamp(sInit, 0f, maxSend);
                st.curSendHf[k] = st.tgtSendHf[k] = (cfg.fluids() && listenerFluid == 1) ? 0.22f
                        : Math.clamp((isExplosion ? 0.62f : 0.72f) - quickOcc * 0.16f, 0.10f, isExplosion ? 0.62f : 0.72f);
            }
            st.airFactor = cfg.air() ? (isExplosion ? 0.45f : isElytra ? 0.3f : 1.4f) : 0f;
            applySourceOpenAL(st);
        }
        // Kick off an immediate high-priority full multi-bounce trace for this brand-new source.
        scheduleImmediateTrace(al, gen, cat, kind, pos.x, pos.y, pos.z);
    }

    private static boolean validTrace(ClientLevel level, long revision, RtxTracer.Config cfg) {
        return enabled && listenerValid && cachedLevel.get() == level && cfg.equals(activeCfg)
                && revision == TerrainChanges.neighborhood((int) Math.floor(listenerX) >> 4, (int) Math.floor(listenerZ) >> 4);
    }

    private static void scheduleImmediateTrace(int al, int gen, SoundSource cat, int kind, double x, double y, double z) {
        var cfg = activeCfg;
        var level = cachedLevel.get();
        if (cfg == null || level == null || !listenerValid) return;
        if (inflightSources.get() >= MAX_PENDING_TRACES + 2) return;
        double lx = listenerX, ly = listenerY, lz = listenerZ;
        int fluid = listenerFluid;
        float sky = listenerSky;
        boolean isWeather = kind == RtxTracer.KIND_WEATHER;
        boolean isElytra = kind == RtxTracer.KIND_ELYTRA;
        double dSq = (x - lx) * (x - lx) + (y - ly) * (y - ly) + (z - lz) * (z - lz);
        if (!isWeather && !isElytra && (dSq > cfg.maxDistance() * cfg.maxDistance() * 1.4f || dSq < 0.04)) return;
        if (isWeather && dSq > RtxTracer.MAX_WEATHER_TRACE * RtxTracer.MAX_WEATHER_TRACE) return;
        var envNow = latestEnv;
        long rev = listenerRevision;
        inflightSources.incrementAndGet();
        float catScale = categoryOcclusionScale(cat);
        Workers.POOL.submit(() -> {
            try {
                for (int attempt = 0; attempt < 2; attempt++) {
                    try {
                        var res = RtxTracer.traceSource(level, al, gen, x, y, z, lx, ly, lz, fluid, sky, catScale,
                                kind, envNow, cfg);
                        if (!validTrace(level, rev, cfg)) return;
                        sourceQueue.add(res);
                        if (cfg.rays() && res.debugRays().length > 0) {
                            lastSourceRays = res.debugRays();
                            rayVersion++;
                        }
                        return;
                    } catch (RuntimeException retry) {}
                }
            } finally {
                inflightSources.decrementAndGet();
            }
        });
    }

    /** Called from Channel.setSelfPosition HEAD (OpenAL thread). Keeps true position separate from redirected position. */
    static boolean sourceMoved(Channel channel, Vec3 pos) {
        if (!enabled) return false;
        int al = sourceId(channel);
        SourceState st = alSources.get(al);
        if (st == null) return false;
        st.trueX = pos.x; st.trueY = pos.y; st.trueZ = pos.z;
        snapshots.computeIfPresent(al, (id, prev) -> new SourceSnap(al, st.generation, st.category, st.kind,
                pos.x, pos.y, pos.z, prev.lastTraceNs));
        if (st.redirected && activeCfg != null && activeCfg.redirect()) {
            applyPosition(st);
            return true;
        }
        return false;
    }

    /** Called from Channel.stop / Channel.destroy HEAD (OpenAL thread). */
    static void sourceStopped(Channel channel, boolean destroying) {
        int al = sourceId(channel);
        if (al == 0) return;
        snapshots.remove(al);
        if (!efxReady || context == 0 || ALC10.alcGetCurrentContext() != context) {
            if (destroying) alSources.remove(al);
            return;
        }
        SourceState st = alSources.remove(al);
        if (st != null) {
            detachSource(al);
            freeSourceFilters(st);
        } else if (disabledDirty) {
            detachSource(al);
        }
    }

    /** Called from SoundEngine.lambda$updateSource$0 RETURN (runs every frame on SoundEngineExecutor). */
    static void audioFrame() {
        if (!enabled) {
            if (disabledDirty) {
                releaseOnAudioThread();
                disabledDirty = false;
            }
            return;
        }
        if (!ensureEfx()) return;
        long now = System.nanoTime();
        float dt = lastApplyNs == 0 ? 0.016f : (float) Math.clamp((now - lastApplyNs) * 1e-9, 0.001, 0.1);
        lastApplyNs = now;

        // 1. Drain completed async trace results.
        RtxTracer.EnvResult env;
        while ((env = envQueue.poll()) != null) appliedEnv = env;
        RtxTracer.SourceResult sr;
        while ((sr = sourceQueue.poll()) != null) {
            SourceState st = alSources.get(sr.sourceId());
            if (st == null || st.generation != sr.generation()) continue;
            double dx = sr.trueX() - st.trueX, dy = sr.trueY() - st.trueY, dz = sr.trueZ() - st.trueZ;
            if (dx * dx + dy * dy + dz * dz > 4.0) continue;
            st.tgtDirectGain = sr.directGain();
            st.tgtDirectHf = sr.directGainHf();
            st.tgtSend[0] = sr.s0(); st.tgtSend[1] = sr.s1(); st.tgtSend[2] = sr.s2(); st.tgtSend[3] = sr.s3();
            st.tgtSendHf[0] = sr.h0(); st.tgtSendHf[1] = sr.h1(); st.tgtSendHf[2] = sr.h2(); st.tgtSendHf[3] = sr.h3();
            st.targetX = sr.redirectX() - (float) sr.trueX();
            st.targetY = sr.redirectY() - (float) sr.trueY();
            st.targetZ = sr.redirectZ() - (float) sr.trueZ();
            st.airFactor = sr.airFactor();
            st.hasResult = true;
        }

        // 2. Smoothly commit OpenAL EFX updates atomically when SOFTDeferredUpdates is available.
        boolean defer = deferredUpdates;
        if (defer) SOFTDeferredUpdates.alDeferUpdatesSOFT();
        try {
            float envSmooth = 1f - (float) Math.exp(-dt / 0.18f);
            if (appliedEnv != null) updateReverbSlots(appliedEnv, envSmooth);

            float srcSmooth = 1f - (float) Math.exp(-dt / 0.040f);
            float posSmooth = 1f - (float) Math.exp(-dt / 0.09f);
            Iterator<Map.Entry<Integer, SourceState>> it = alSources.entrySet().iterator();
            while (it.hasNext()) {
                var st = it.next().getValue();
                int state = AL10.alGetSourcei(st.alSource, AL10.AL_SOURCE_STATE);
                if (state == AL10.AL_STOPPED) {
                    detachSource(st.alSource);
                    freeSourceFilters(st);
                    snapshots.remove(st.alSource);
                    it.remove();
                    continue;
                }
                st.curDirectGain += (st.tgtDirectGain - st.curDirectGain) * srcSmooth;
                st.curDirectHf += (st.tgtDirectHf - st.curDirectHf) * srcSmooth;
                for (int k = 0; k < maxSends; k++) {
                    st.curSend[k] += (st.tgtSend[k] - st.curSend[k]) * srcSmooth;
                    st.curSendHf[k] += (st.tgtSendHf[k] - st.curSendHf[k]) * srcSmooth;
                }
                if (st.hasResult && activeCfg != null && activeCfg.redirect()) {
                    st.curX += (st.targetX - st.curX) * posSmooth;
                    st.curY += (st.targetY - st.curY) * posSmooth;
                    st.curZ += (st.targetZ - st.curZ) * posSmooth;
                    if (st.redirected || st.curX != 0 || st.curY != 0 || st.curZ != 0) applyPosition(st);
                } else if (st.redirected) {
                    st.curX = st.curY = st.curZ = 0f;
                    st.targetX = st.targetY = st.targetZ = 0f;
                    applyPosition(st);
                }
                applySourceOpenAL(st);
            }
        } finally {
            if (defer) SOFTDeferredUpdates.alProcessUpdatesSOFT();
        }
    }

    private static void applyPosition(SourceState st) {
        st.redirected = true;
        if (Math.abs(st.curX) + Math.abs(st.curY) + Math.abs(st.curZ) < 0.001f) {
            st.curX = st.curY = st.curZ = 0f;
            st.redirected = false;
        }
        AL10.alSource3f(st.alSource, AL10.AL_POSITION, (float) st.trueX + st.curX,
                (float) st.trueY + st.curY, (float) st.trueZ + st.curZ);
    }

    private static void applySourceOpenAL(SourceState st) {
        if (st.directFilter == 0) {
            st.directFilter = EXTEfx.alGenFilters();
            EXTEfx.alFilteri(st.directFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        }
        EXTEfx.alFilterf(st.directFilter, EXTEfx.AL_LOWPASS_GAIN, Math.clamp(st.curDirectGain, 0.01f, 1f));
        EXTEfx.alFilterf(st.directFilter, EXTEfx.AL_LOWPASS_GAINHF, Math.clamp(st.curDirectHf, 0.02f, 1f));
        AL10.alSourcei(st.alSource, EXTEfx.AL_DIRECT_FILTER, st.directFilter);
        AL10.alSourcef(st.alSource, EXTEfx.AL_AIR_ABSORPTION_FACTOR, Math.clamp(st.airFactor, 0f, 10f));
        AL10.alSourcef(st.alSource, EXTEfx.AL_ROOM_ROLLOFF_FACTOR, 0.55f);
        AL10.alSourcei(st.alSource, EXTEfx.AL_DIRECT_FILTER_GAINHF_AUTO, AL10.AL_TRUE);
        AL10.alSourcei(st.alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER_GAIN_AUTO, AL10.AL_TRUE);
        AL10.alSourcei(st.alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER_GAINHF_AUTO, AL10.AL_TRUE);

        for (int k = 0; k < maxSends; k++) {
            if (auxSlots[k] == 0) continue;
            if (st.sendFilters[k] == 0) {
                st.sendFilters[k] = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(st.sendFilters[k], EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
            EXTEfx.alFilterf(st.sendFilters[k], EXTEfx.AL_LOWPASS_GAIN, Math.clamp(st.curSend[k], 0f, 1f));
            EXTEfx.alFilterf(st.sendFilters[k], EXTEfx.AL_LOWPASS_GAINHF, Math.clamp(st.curSendHf[k], 0.05f, 1f));
            org.lwjgl.openal.AL11.alSource3i(st.alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER, auxSlots[k], k, st.sendFilters[k]);
        }
    }

    private static void updateReverbSlots(RtxTracer.EnvResult env, float alpha) {
        // Keep aux slot gain fixed at 1.0 (single clean wet gain stage on per-source send filters).
        // Only recommit AL_EFFECTSLOT_EFFECT when parameters shift meaningfully — avoids per-frame phase warble on bow shots!
        for (int k = 0; k < maxSends; k++) {
            if (auxSlots[k] == 0 || reverbEffects[k] == 0) continue;
            float decay = Math.clamp(env.slotDecay()[k], 0.15f, 3.85f);
            float hf = Math.clamp(env.slotDecayHf()[k], 0.22f, 0.86f);
            float dens = Math.clamp(env.slotDensity()[k], 0.65f, 1f);
            float diff = Math.clamp(env.slotDiffusion()[k], 0.72f, 1f);
            float delay = Math.clamp(env.slotLateDelay()[k], 0.003f, 0.075f);
            float delta = Math.abs(decay - lastEffDecay[k]) + Math.abs(hf - lastEffHf[k])
                    + Math.abs(dens - lastEffDensity[k]) + Math.abs(diff - lastEffDiff[k])
                    + Math.abs(delay - lastEffDelay[k]) * 10f;
            if (delta < 0.04f) continue;
            lastEffDecay[k] = lastEffDecay[k] == 0f ? decay : lastEffDecay[k] + (decay - lastEffDecay[k]) * alpha;
            lastEffHf[k] = lastEffHf[k] == 0f ? hf : lastEffHf[k] + (hf - lastEffHf[k]) * alpha;
            lastEffDensity[k] = lastEffDensity[k] == 0f ? dens : lastEffDensity[k] + (dens - lastEffDensity[k]) * alpha;
            lastEffDiff[k] = lastEffDiff[k] == 0f ? diff : lastEffDiff[k] + (diff - lastEffDiff[k]) * alpha;
            lastEffDelay[k] = lastEffDelay[k] == 0f ? delay : lastEffDelay[k] + (delay - lastEffDelay[k]) * alpha;

            int eff = reverbEffects[k];
            // Approximate the extra travel time of each band at 343 blocks per second.
            float earlyDelay = switch (k) {
                case 0 -> 0.006f;
                case 1 -> 0.030f;
                case 2 -> 0.056f;
                default -> 0.088f;
            };
            if (effectIsEax[k]) {
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DECAY_TIME, lastEffDecay[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DECAY_HFRATIO, lastEffHf[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DENSITY, lastEffDensity[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DIFFUSION, lastEffDiff[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_LATE_REVERB_DELAY, lastEffDelay[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_REFLECTIONS_DELAY, earlyDelay);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_ECHO_DEPTH, 0f);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_HFREFERENCE, 5000f);
                EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_AIR_ABSORPTION_GAINHF, 0.994f);
            } else {
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DECAY_TIME, lastEffDecay[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DECAY_HFRATIO, lastEffHf[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DENSITY, lastEffDensity[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DIFFUSION, lastEffDiff[k]);
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, earlyDelay);
                EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_LATE_REVERB_DELAY, lastEffDelay[k]);
            }
            EXTEfx.alAuxiliaryEffectSloti(auxSlots[k], EXTEfx.AL_EFFECTSLOT_EFFECT, eff);
        }
    }

    private static boolean ensureEfx() {
        long nowCtx = ALC10.alcGetCurrentContext();
        if (nowCtx == 0) return false;
        if (nowCtx != context) {
            // SoundEngine rebuilt the OpenAL context (device switch or reload). Old IDs are invalid.
            resetIdsOnly();
            context = nowCtx;
            efxReady = false;
            efxFailedForContext = false;
        }
        if (efxReady) return true;
        if (efxFailedForContext) return false;

        try {
            long dev = ALC10.alcGetContextsDevice(nowCtx);
            lastDeviceHandle = dev;
            ALCCapabilities alcCaps = ALC.getCapabilities();
            if (alcCaps == null && dev != 0) alcCaps = ALC.createCapabilities(dev);
            ALCapabilities alCaps = AL.getCapabilities();
            boolean hasEfx = (dev != 0 && ALC10.alcIsExtensionPresent(dev, "ALC_EXT_EFX"))
                    || (alcCaps != null && alcCaps.ALC_EXT_EFX) || (alCaps != null && alCaps.ALC_EXT_EFX);
            hrtfSupported = (dev != 0 && ALC10.alcIsExtensionPresent(dev, "ALC_SOFT_HRTF"))
                    || (alcCaps != null && alcCaps.ALC_SOFT_HRTF);
            deferredUpdates = alCaps != null && alCaps.AL_SOFT_deferred_updates;
            efxSupported = hasEfx;
            if (!hasEfx) {
                efxFailedForContext = true;
                return false;
            }
            int sends = dev != 0 ? ALC10.alcGetInteger(dev, EXTEfx.ALC_MAX_AUXILIARY_SENDS) : 2;
            maxSends = Math.clamp(sends, 0, SLOTS);
            if (maxSends == 0) {
                efxFailedForContext = true;
                return false;
            }
            // Clear any pre-existing error flag.
            AL10.alGetError();

            for (int k = 0; k < maxSends; k++) {
                int slot = EXTEfx.alGenAuxiliaryEffectSlots();
                int eff = EXTEfx.alGenEffects();
                auxSlots[k] = slot;
                reverbEffects[k] = eff;
                checkEfx("allocate", k);
                EXTEfx.alEffecti(eff, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EAXREVERB);
                boolean eax = AL10.alGetError() == AL10.AL_NO_ERROR;
                if (!eax) {
                    EXTEfx.alEffecti(eff, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
                    checkEfx("select reverb", k);
                }
                effectIsEax[k] = eax;
                float decay = RtxTracer.BAND_DECAY[k];
                if (eax) {
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DENSITY, 0.85f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DIFFUSION, 0.88f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_GAIN, 0.36f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_GAINHF, 0.72f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_GAINLF, 1.0f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DECAY_TIME, decay);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_DECAY_HFRATIO, 0.62f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_REFLECTIONS_GAIN, k == 0 ? 0.38f : 0.24f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_REFLECTIONS_DELAY, 0.005f + k * 0.005f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_LATE_REVERB_GAIN, 0.52f + k * 0.11f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_LATE_REVERB_DELAY, 0.006f + k * 0.012f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_ECHO_DEPTH, 0f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_EAXREVERB_HFREFERENCE, 5000f);
                } else {
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DENSITY, 0.85f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DIFFUSION, 0.88f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_GAIN, 0.36f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_GAINHF, 0.72f);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DECAY_TIME, decay);
                    EXTEfx.alEffectf(eff, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.62f);
                }
                EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_AUXILIARY_SEND_AUTO, AL10.AL_TRUE);
                EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, eff);
                EXTEfx.alAuxiliaryEffectSlotf(slot, EXTEfx.AL_EFFECTSLOT_GAIN, 1.0f);
                checkEfx("configure reverb", k);
                lastEffDecay[k] = decay;
                lastEffHf[k] = 0.62f;
                lastEffDensity[k] = 0.85f;
                lastEffDiff[k] = 0.88f;
                lastEffDelay[k] = 0.006f + k * 0.012f;
            }
            efxReady = true;
            return true;
        } catch (Throwable err) {
            System.err.println("[Nova Visuals] RTX Sounds EFX init failed: " + err);
            releaseOnAudioThread();
            context = nowCtx;
            efxFailedForContext = true;
            return false;
        }
    }

    private static void checkEfx(String operation, int slot) {
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR)
            throw new IllegalStateException(operation + " slot " + slot + " OpenAL error 0x" + Integer.toHexString(error));
    }

    private static void detachSource(int alSource) {
        if (alSource == 0) return;
        AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
        AL10.alSourcef(alSource, EXTEfx.AL_AIR_ABSORPTION_FACTOR, 0f);
        AL10.alSourcef(alSource, EXTEfx.AL_ROOM_ROLLOFF_FACTOR, 0f);
        for (int k = 0; k < maxSends; k++) {
            org.lwjgl.openal.AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER,
                    EXTEfx.AL_EFFECTSLOT_NULL, k, EXTEfx.AL_FILTER_NULL);
        }
    }

    private static void freeSourceFilters(SourceState st) {
        if (st.directFilter != 0) {
            EXTEfx.alDeleteFilters(st.directFilter);
            st.directFilter = 0;
        }
        for (int k = 0; k < SLOTS; k++) {
            if (st.sendFilters[k] != 0) {
                EXTEfx.alDeleteFilters(st.sendFilters[k]);
                st.sendFilters[k] = 0;
            }
        }
    }

    private static void releaseOnAudioThread() {
        long nowCtx = ALC10.alcGetCurrentContext();
        if (context != 0 && nowCtx == context) {
            for (var st : alSources.values()) {
                detachSource(st.alSource);
                AL10.alSource3f(st.alSource, AL10.AL_POSITION, (float) st.trueX, (float) st.trueY, (float) st.trueZ);
                freeSourceFilters(st);
            }
            for (int k = 0; k < SLOTS; k++) {
                if (auxSlots[k] != 0) {
                    EXTEfx.alAuxiliaryEffectSloti(auxSlots[k], EXTEfx.AL_EFFECTSLOT_EFFECT, EXTEfx.AL_EFFECT_NULL);
                    EXTEfx.alDeleteAuxiliaryEffectSlots(auxSlots[k]);
                }
                if (reverbEffects[k] != 0) EXTEfx.alDeleteEffects(reverbEffects[k]);
            }
        }
        resetIdsOnly();
    }

    private static void resetIdsOnly() {
        alSources.clear();
        for (int k = 0; k < SLOTS; k++) {
            auxSlots[k] = 0;
            reverbEffects[k] = 0;
            effectIsEax[k] = false;
            lastEffDecay[k] = 0f;
            lastEffHf[k] = 0f;
            lastEffDensity[k] = 0f;
            lastEffDiff[k] = 0f;
            lastEffDelay[k] = 0f;
        }
        maxSends = 0;
        context = 0;
        efxReady = false;
        efxFailedForContext = false;
        appliedEnv = null;
        lastApplyNs = 0;
    }

    private static int sourceId(Channel channel) {
        if (channel == null) return 0;
        try { return (int) CHANNEL_SOURCE.get(channel); }
        catch (Throwable ignored) { return 0; }
    }
}
