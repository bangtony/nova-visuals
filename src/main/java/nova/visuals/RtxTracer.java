package nova.visuals;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.FogType;

/**
 * Voxel ray-traced acoustics solver (direct occlusion, multi-bounce reflections, energy-weighted reverb bands,
 * diffraction/portal redirection, and room environment probing). Pure math + read-only chunk sampling.
 */
final class RtxTracer {
    static final int SLOTS = 4;
    // Tighter, natural decay bands (seconds): tight room, medium chamber, large hall, cavern.
    static final float[] BAND_DECAY = {0.34f, 0.82f, 1.55f, 2.75f};
    static final int RAY_DIRECT_CLEAR = 0, RAY_DIRECT_OCCLUDED = 1, RAY_BOUNCE = 2, RAY_REDIRECT = 3;
    static final int KIND_DEFAULT = 0, KIND_WEATHER = 1, KIND_MINING = 2, KIND_EXPLOSION = 3, KIND_ELYTRA = 4, KIND_BOW = 5, KIND_RESONANT = 6;
    static final float MAX_WEATHER_TRACE = 192f;
    static final float EXPLOSION_SKIP_DIST = 1.25f;
    static final float OCC_GAIN_EXP = 0.82f;
    static final float OCC_HF_EXP = 1.85f;
    static final float OCC_SEND_EXP = 0.65f;
    static final float OCC_VOXEL_SCALE = 1.15f;

    /** Immutable settings snapshot passed to worker threads. */
    record Config(int quality, boolean reverb, boolean occlusion, boolean redirect, boolean air, boolean fluids,
                  boolean materials, boolean rays, float reverbScale, float occlusionScale, float reflectivity,
                  float redirectWeight, float maxDistance) {
        int probeRays() {
            return switch (quality) {
                case 0 -> 20;
                case 1 -> 36;
                case 2 -> 56;
                default -> 80;
            };
        }
        int sourceRays() {
            return switch (quality) {
                case 0 -> 14;
                case 1 -> 24;
                case 2 -> 36;
                default -> 52;
            };
        }
        int bounces() {
            return switch (quality) {
                case 0 -> 2;
                case 1 -> 3;
                case 2 -> 4;
                default -> 4;
            };
        }
        int occSamples() {
            return switch (quality) {
                case 0 -> 1;
                case 1 -> 3;
                default -> 5;
            };
        }
    }

    /** Measured acoustics of the listener's surrounding space (drives the 4 shared EFX reverb effects). */
    record EnvResult(float meanFreePath, float skyFraction, float meanAbsorption, float meanScattering,
                     float[] slotGain, float[] slotDecay, float[] slotDecayHf, float[] slotDensity,
                     float[] slotDiffusion, float[] slotLateDelay, float echoTime, float echoDepth,
                     int fluidCode, RaySegment[] debugRays) {}

    /** Computed acoustics for one sound source. */
    record SourceResult(int sourceId, int generation, double trueX, double trueY, double trueZ,
                        float directGain, float directGainHf,
                        float s0, float s1, float s2, float s3,
                        float h0, float h1, float h2, float h3,
                        float redirectX, float redirectY, float redirectZ,
                        float airFactor, RaySegment[] debugRays) {}

    /** Single ray segment for world debug visualization. */
    record RaySegment(float x0, float y0, float z0, float x1, float y1, float z1, int kind, float weight) {}

    /** Reusable per-worker scratch buffers (no allocations inside ray loops). */
    private static final class Scratch {
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final RtxMaterials.ChunkCache cache = new RtxMaterials.ChunkCache();
        final float[] hit = new float[8]; // [hx, hy, hz, nx, ny, nz, dist, matBits]
        final float[] sendEnergy = new float[SLOTS];
        final float[] sendBright = new float[SLOTS];
        final float[] occOut = new float[2]; // [occlusionDepth, fluidDepth]
        final RaySegment[] segs = new RaySegment[256];
        int segCount;

        void begin(boolean keepRays) {
            cache.reset();
            segCount = 0;
            for (int i = 0; i < SLOTS; i++) {
                sendEnergy[i] = 0f;
                sendBright[i] = 0f;
            }
            if (!keepRays) segCount = -1;
        }

        void addSeg(double x0, double y0, double z0, double x1, double y1, double z1, int kind, float weight) {
            if (segCount < 0 || segCount >= segs.length) return;
            segs[segCount++] = new RaySegment((float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, kind, weight);
        }

        RaySegment[] exportSegs() {
            if (segCount <= 0) return EMPTY_RAYS;
            RaySegment[] copy = new RaySegment[segCount];
            System.arraycopy(segs, 0, copy, 0, segCount);
            return copy;
        }
    }

    static final RaySegment[] EMPTY_RAYS = new RaySegment[0];
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);
    private static final float GOLDEN_ANGLE = (float) (Math.PI * (3.0 - Math.sqrt(5.0)));
    // Precomputed golden-spiral directions for each quality tier.
    private static final float[][][] SPHERES = {
        sphere(14), sphere(20), sphere(24), sphere(36), sphere(52), sphere(56), sphere(80)
    };

    private RtxTracer() {}

    private static float[][] sphere(int count) {
        float[][] dirs = new float[count][3];
        for (int i = 0; i < count; i++) {
            float y = 1f - (2f * (i + 0.5f)) / count;
            float r = (float) Math.sqrt(Math.max(0f, 1f - y * y));
            float theta = GOLDEN_ANGLE * i;
            dirs[i][0] = (float) Math.cos(theta) * r;
            dirs[i][1] = y;
            dirs[i][2] = (float) Math.sin(theta) * r;
        }
        return dirs;
    }

    private static float[][] directions(int count) {
        for (var s : SPHERES) if (s.length == count) return s;
        return sphere(count);
    }

    static int fluidCode(FogType fog) {
        if (fog == FogType.WATER) return 1;
        if (fog == FogType.LAVA) return 2;
        if (fog == FogType.POWDER_SNOW) return 3;
        return 0;
    }

    /** Multi-bounce room probe around the listener's ears. Safe to run on Workers.POOL with retry. */
    static EnvResult probeEnvironment(ClientLevel level, double lx, double ly, double lz, int fluid, Config cfg) {
        Scratch s = SCRATCH.get();
        s.begin(cfg.rays);
        float[][] dirs = directions(cfg.probeRays());
        int maxBounces = cfg.bounces();
        float maxDist = Math.max(20f, cfg.maxDistance());
        float reflScale = Math.clamp(cfg.reflectivity, 0f, 1.5f);

        float distSum = 0f, absSum = 0f, scatSum = 0f;
        int hitCount = 0, skyCount = 0, upward = 0;

        for (int i = 0; i < dirs.length; i++) {
            double ox = lx, oy = ly, oz = lz;
            float dx = dirs[i][0], dy = dirs[i][1], dz = dirs[i][2];
            if (dy > 0.12f) upward++;
            float totalDist = 0f;
            float energy = 1f;
            float hf = 1f;
            for (int b = 0; b < maxBounces; b++) {
                float rem = maxDist - totalDist;
                if (rem < 0.75f || energy < 0.02f) break;
                int mat = castRay(level, s, ox, oy, oz, dx, dy, dz, rem, cfg.materials, s.hit);
                float d = s.hit[6];
                totalDist += d;
                if (mat == RtxMaterials.AIR) {
                    if (b == 0) {
                        if (dy > 0.12f) skyCount++;
                    }
                    // Keep upward escapes visually sparse so the debug view stays legible.
                    if (cfg.rays && b == 0 && (i & 3) == 0) {
                        s.addSeg(ox, oy, oz, ox + dx * Math.min(rem, 12f), oy + dy * Math.min(rem, 12f), oz + dz * Math.min(rem, 12f), RAY_BOUNCE, 0.2f);
                    }
                    break;
                }
                float hx = s.hit[0], hy = s.hit[1], hz = s.hit[2];
                float nx = s.hit[3], ny = s.hit[4], nz = s.hit[5];
                float abs = RtxMaterials.absorption(mat);
                float scat = RtxMaterials.scattering(mat);
                if (b == 0) {
                    distSum += d;
                    absSum += abs;
                    scatSum += scat;
                    hitCount++;
                }
                float reflect = Math.clamp((1f - abs) * reflScale, 0f, 0.96f);
                energy *= reflect;
                hf *= Math.clamp(1f - abs * 0.85f, 0.25f, 1f);
                if (cfg.rays && (i & 1) == 0) {
                    s.addSeg(ox, oy, oz, hx, hy, hz, RAY_BOUNCE, Math.clamp(energy, 0.15f, 1f));
                }
                int slot = bandForDistance(totalDist);
                float share = energy / dirs.length;
                s.sendEnergy[slot] += share;
                s.sendBright[slot] += share * hf;

                // Blend specular reflection with cosine-like rough scattering determined by material roughness.
                float dot = dx * nx + dy * ny + dz * nz;
                float rx = dx - 2f * dot * nx;
                float ry = dy - 2f * dot * ny;
                float rz = dz - 2f * dot * nz;
                float jitter = scat * 0.65f;
                int seed = (i * 31 + b * 17) & 1023;
                float jx = hash(seed) * jitter;
                float jy = hash(seed + 113) * jitter;
                float jz = hash(seed + 257) * jitter;
                dx = rx + nx * (scat * 0.25f) + jx;
                dy = ry + ny * (scat * 0.25f) + jy;
                dz = rz + nz * (scat * 0.25f) + jz;
                float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 1e-4f) break;
                dx /= len; dy /= len; dz /= len;
                if (dx * nx + dy * ny + dz * nz < 0f) {
                    dx = -dx; dy = -dy; dz = -dz;
                }
                ox = hx + nx * 0.06f;
                oy = hy + ny * 0.06f;
                oz = hz + nz * 0.06f;
            }
        }

        float mfp = hitCount == 0 ? maxDist : distSum / hitCount;
        float sky = skyCount / (float) Math.max(1, upward);
        float meanAbs = hitCount > 0 ? absSum / hitCount : 0.45f;
        float meanScat = hitCount > 0 ? scatSum / hitCount : 0.40f;
        float enclosure = Math.clamp(1f - sky, 0f, 1f);
        float roomFactor = Math.clamp(mfp / 14f, 0.1f, 2.2f);
        float rev = cfg.reverb ? Math.clamp(cfg.reverbScale, 0f, 2f) : 0f;

        float[] slotGain = new float[SLOTS];
        float[] slotDecay = new float[SLOTS];
        float[] slotDecayHf = new float[SLOTS];
        float[] slotDensity = new float[SLOTS];
        float[] slotDiffusion = new float[SLOTS];
        float[] slotLateDelay = new float[SLOTS];

        float wetMaster = rev * (0.14f + 0.86f * enclosure);
        for (int k = 0; k < SLOTS; k++) {
            float bright = s.sendEnergy[k] > 1e-4f ? s.sendBright[k] / s.sendEnergy[k] : (1f - meanAbs * 0.65f);
            // Escaping rays reduce the tail instead of inflating the room size.
            float baseDecay = BAND_DECAY[k] * Math.clamp(0.65f + 0.42f * roomFactor - 0.55f * meanAbs, 0.35f, 1.38f)
                    * (0.42f + 0.58f * enclosure);
            slotDecay[k] = Math.clamp(baseDecay, 0.18f, 3.85f);
            // Stone/earth always absorbs highs faster than lows; >0.88 creates metallic ringing on bow shots.
            slotDecayHf[k] = Math.clamp(0.24f + bright * 0.62f - meanAbs * 0.22f, 0.22f, 0.86f);
            slotDensity[k] = Math.clamp(0.68f + 0.32f * enclosure, 0.65f, 1f);
            slotDiffusion[k] = Math.clamp(0.72f + 0.28f * meanScat, 0.72f, 1f);
            slotLateDelay[k] = Math.clamp(0.005f + k * 0.014f * Math.min(roomFactor, 1.25f), 0.003f, 0.075f);
            float bandShare = s.sendEnergy[k] * 1.15f;
            float g = Math.clamp(bandShare * wetMaster, 0f, 0.72f);
            if (cfg.fluids && fluid == 1) g = Math.max(g, 0.42f * rev);
            else if (cfg.fluids && fluid == 2) g = Math.max(g, 0.26f * rev);
            slotGain[k] = g;
        }
        // Disable synthetic ping-pong echo line — smooth diffused EAX bands avoid robotic bow slapback.
        float echoTime = 0.12f;
        float echoDepth = 0f;

        return new EnvResult(mfp, sky, meanAbs, meanScat, slotGain, slotDecay, slotDecayHf, slotDensity,
                slotDiffusion, slotLateDelay, echoTime, echoDepth, fluid, s.exportSegs());
    }

    /** Full source-to-listener ray-traced acoustics: occlusion cross, multi-bounce sends, and diffraction redirection. */
    static SourceResult traceSource(ClientLevel level, int sourceId, int gen,
                                    double sx, double sy, double sz,
                                    double lx, double ly, double lz,
                                    int listenerFluid, float listenerSky, float categoryOccScale,
                                    int kind, EnvResult env, Config cfg) {
        boolean isWeather = kind == KIND_WEATHER;
        boolean isMining = kind == KIND_MINING;
        boolean isExplosion = kind == KIND_EXPLOSION;
        boolean isElytra = kind == KIND_ELYTRA;
        boolean isBow = kind == KIND_BOW;
        boolean isResonant = kind == KIND_RESONANT;
        float skipStart = isExplosion ? EXPLOSION_SKIP_DIST : 0f;

        Scratch s = SCRATCH.get();
        s.begin(cfg.rays);
        double vx = lx - sx, vy = ly - sy, vz = lz - sz;
        double distSq = vx * vx + vy * vy + vz * vz;
        double dist = Math.sqrt(distSq);
        float maxDist = Math.max(16f, cfg.maxDistance);

        // 1. Direct path + tight perpendicular cross (prevents thin walls from leaking around wide offsets).
        float directOcc = 0f;
        float fluidDepth = 0f;
        if (dist > 0.15 && !isElytra) {
            int samples = cfg.occlusion ? cfg.occSamples() : 1;
            double inv = 1.0 / dist;
            double fx = vx * inv, fy = vy * inv, fz = vz * inv;
            double ux = Math.abs(fy) < 0.9 ? -fz : 0.0;
            double uy = Math.abs(fy) < 0.9 ? 0.0 : fz;
            double uz = Math.abs(fy) < 0.9 ? fx : -fy;
            double uLen = Math.sqrt(ux * ux + uy * uy + uz * uz);
            ux /= uLen; uy /= uLen; uz /= uLen;
            double rx = fy * uz - fz * uy;
            double ry = fz * ux - fx * uz;
            double rz = fx * uy - fy * ux;

            float occTotal = 0f, fluidTotal = 0f, wTotal = 0f;
            float traceLen = (float) Math.min(dist, isWeather ? MAX_WEATHER_TRACE : maxDist * 1.2f);
            for (int k = 0; k < samples; k++) {
                float ox = 0f, oy = 0f, oz = 0f, w = k == 0 ? 2.4f : 0.45f;
                if (k == 1) { ox = (float) (ux * 0.20); oy = (float) (uy * 0.20); oz = (float) (uz * 0.20); }
                else if (k == 2) { ox = (float) (-ux * 0.20); oy = (float) (-uy * 0.20); oz = (float) (-uz * 0.20); }
                else if (k == 3) { ox = (float) (rx * 0.20); oy = (float) (ry * 0.20); oz = (float) (rz * 0.20); }
                else if (k == 4) { ox = (float) (-rx * 0.20); oy = (float) (-ry * 0.20); oz = (float) (-rz * 0.20); }
                measureOcclusion(level, s, sx + ox, sy + oy, sz + oz, fx, fy, fz, traceLen, skipStart, cfg.materials, s.occOut);
                occTotal += s.occOut[0] * w;
                fluidTotal += s.occOut[1] * w;
                wTotal += w;
                if (cfg.rays && k == 0) {
                    int rayKind = s.occOut[0] > 0.2f ? RAY_DIRECT_OCCLUDED : RAY_DIRECT_CLEAR;
                    s.addSeg(sx, sy, sz, lx, ly, lz, rayKind, Math.clamp(1f - s.occOut[0] * 0.14f, 0.16f, 1f));
                }
            }
            directOcc = occTotal / wTotal;
            fluidDepth = fluidTotal / wTotal;
        }

        // Convert optical occlusion depth into physically calibrated direct gain and HF low-pass cutoff.
        // Explosions carry strong low-frequency shockwave energy through rock while highs still muffle.
        float occScale = Math.clamp(cfg.occlusionScale, 0f, 2f) * categoryOccScale * (isExplosion ? 0.55f : 1.0f);
        float effOcc = cfg.occlusion ? directOcc * occScale : 0f;
        float directGain = isExplosion
                ? (float) Math.exp(-effOcc * 0.40)
                : (float) Math.exp(-effOcc * OCC_GAIN_EXP);
        float directGainHf = isExplosion
                ? (float) Math.exp(-effOcc * 1.35)
                : (float) Math.exp(-effOcc * OCC_HF_EXP);
        if (isExplosion && dist < 24.0) {
            directGain = Math.max(directGain, 0.22f);
        }

        // Underground/covered weather clamp: deep underground thunder stays a quiet distant subterranean rumble.
        if (isWeather && cfg.occlusion) {
            float cover = Math.clamp(1f - (listenerSky - 0.02f) / 0.20f, 0f, 1f);
            if (cover > 0f) {
                float maxGain = 1f - cover * 0.86f; // deep underground: <= 0.14 (-17 dB)
                float maxHf = 1f - cover * 0.92f;   // deep underground: <= 0.08
                directGain = Math.min(directGain, maxGain);
                directGainHf = Math.min(directGainHf, maxHf);
            }
        }

        // Fluid crossing muffling (even when listener is outside water/lava).
        if (cfg.fluids) {
            if (fluidDepth > 0.1f) {
                directGain *= (float) Math.exp(-fluidDepth * (isExplosion ? 0.08 : 0.14));
                directGainHf *= (float) Math.exp(-fluidDepth * (isExplosion ? 0.28 : 0.42));
            }
            if (listenerFluid == 1) {
                directGain *= 0.82f;
                directGainHf = Math.min(directGainHf, 0.15f);
            } else if (listenerFluid == 2) {
                directGain *= 0.55f;
                directGainHf = Math.min(directGainHf, 0.05f);
            } else if (listenerFluid == 3) {
                directGain *= 0.78f;
                directGainHf = Math.min(directGainHf, 0.40f);
            }
        }

        // 2. Multi-bounce source rays for shared-space reverb energy and conservative portal diffraction.
        float redirX = 0f, redirY = 0f, redirZ = 0f, redirW = 0f;
        float sharedEnergy = 0f;
        float[][] dirs = directions(cfg.sourceRays());
        int maxBounces = cfg.bounces();
        float reflScale = Math.clamp(cfg.reflectivity, 0f, 1.5f);
        float srcDistScale = Math.max(20f, maxDist * 0.85f);
        // Unit direction from listener toward the true source (keeps portal redirection from flipping behind listener).
        double toSx = dist > 0.1 ? (sx - lx) / dist : 0.0;
        double toSy = dist > 0.1 ? (sy - ly) / dist : 0.0;
        double toSz = dist > 0.1 ? (sz - lz) / dist : 0.0;
        boolean allowRedirect = cfg.redirect && !isWeather && !isMining && !isElytra && !isExplosion && !isBow && !isResonant && effOcc > 0.35f && dist > 1.2;

        for (int i = 0; i < dirs.length; i++) {
            double ox = sx, oy = sy, oz = sz;
            float dx = dirs[i][0], dy = dirs[i][1], dz = dirs[i][2];
            float totalDist = 0f;
            float energy = 1f;
            float hf = 1f;
            // Split each ray across audible returns, preserving energy for later bounces.
            float remaining = 1f;

            for (int b = 0; b < maxBounces; b++) {
                float rem = srcDistScale - totalDist;
                if (rem < 0.75f || energy < 0.03f) break;
                int mat = castRay(level, s, ox, oy, oz, dx, dy, dz, rem, cfg.materials, s.hit);
                float d = s.hit[6];
                totalDist += d;
                if (mat == RtxMaterials.AIR) break;
                float hx = s.hit[0], hy = s.hit[1], hz = s.hit[2];
                float nx = s.hit[3], ny = s.hit[4], nz = s.hit[5];
                float abs = RtxMaterials.absorption(mat);
                float scat = RtxMaterials.scattering(mat);
                float reflect = Math.clamp((1f - abs) * reflScale, 0f, 0.94f);
                energy *= reflect;
                hf *= Math.clamp(1f - abs * 0.85f, 0.25f, 1f);

                if (cfg.rays && b < 2 && (i & 3) == 0) {
                    s.addSeg(ox, oy, oz, hx, hy, hz, RAY_BOUNCE, Math.clamp(energy, 0.12f, 1f));
                }

                // Only rays with a clean air sightline from bounce point to listener contribute to shared reverb / portals.
                double toLx = lx - (hx + nx * 0.08);
                double toLy = ly - (hy + ny * 0.08);
                double toLz = lz - (hz + nz * 0.08);
                double toLDist = Math.sqrt(toLx * toLx + toLy * toLy + toLz * toLz);
                float pathWeight = 0f;
                if (toLDist > 0.2 && toLDist < maxDist * 0.75f && remaining > 0.01f) {
                    measureOcclusion(level, s, hx + nx * 0.08, hy + ny * 0.08, hz + nz * 0.08,
                            toLx / toLDist, toLy / toLDist, toLz / toLDist, (float) toLDist, 0f, cfg.materials, s.occOut);
                    if (s.occOut[0] < 0.35f) {

                        float transmit = (float) Math.exp(-s.occOut[0] * 1.1);
                        float share = b + 1 == maxBounces ? remaining : remaining * 0.62f;
                        remaining -= share;
                        pathWeight = (energy / dirs.length) * transmit * share;
                        sharedEnergy += pathWeight;
                        if (allowRedirect && toLDist < 14.0) {
                            double pdx = (hx - lx) / toLDist, pdy = (hy - ly) / toLDist, pdz = (hz - lz) / toLDist;
                            double align = pdx * toSx + pdy * toSy + pdz * toSz;
                            // Reject portals behind the listener so direction never flips across the room.
                            if (align > 0.05) {
                                float portalW = (float) (energy * transmit * share * align / Math.max(2.0, toLDist * 0.5));
                                redirX += (float) ((hx - lx) * portalW);
                                redirY += (float) ((hy - ly) * portalW);
                                redirZ += (float) ((hz - lz) * portalW);
                                redirW += portalW;
                            }
                        }
                    } else if (s.occOut[0] < 1.2f) {
                        float share = remaining * 0.35f;
                        remaining -= share;
                        pathWeight = (energy / dirs.length) * (float) Math.exp(-s.occOut[0] * 1.35) * share;
                    }
                }

                if (pathWeight > 1e-5f) {
                    // Delay depends on the extra path relative to the direct arrival (343 m/s).
                    float excess = (float) Math.max(0.0, totalDist + toLDist - dist);
                    int slot = bandForDistance(excess);
                    pathWeight *= 1f / (1f + excess * 0.018f);
                    s.sendEnergy[slot] += pathWeight;
                    s.sendBright[slot] += pathWeight * hf;
                }

                // Specular + material-roughness bounce direction.
                float dot = dx * nx + dy * ny + dz * nz;
                float rx = dx - 2f * dot * nx;
                float ry = dy - 2f * dot * ny;
                float rz = dz - 2f * dot * nz;
                float jitter = scat * 0.55f;
                int seed = (i * 29 + b * 43) & 1023;
                dx = rx + nx * (scat * 0.2f) + hash(seed) * jitter;
                dy = ry + ny * (scat * 0.2f) + hash(seed + 131) * jitter;
                dz = rz + nz * (scat * 0.2f) + hash(seed + 263) * jitter;
                float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 1e-4f) break;
                dx /= len; dy /= len; dz /= len;
                if (dx * nx + dy * ny + dz * nz < 0f) {
                    dx = -dx; dy = -dy; dz = -dz;
                }
                ox = hx + nx * 0.06f;
                oy = hy + ny * 0.06f;
                oz = hz + nz * 0.06f;
            }
        }

        // 3. Conservative portal redirection (never overrides direction for mining/weather/elytra/explosions/bow).
        double finalX = sx, finalY = sy, finalZ = sz;
        if (allowRedirect && redirW > 0.08f) {
            double px = lx + redirX / redirW;
            double py = ly + redirY / redirW;
            double pz = lz + redirZ / redirW;
            double pDx = px - lx, pDy = py - ly, pDz = pz - lz;
            double pLen = Math.sqrt(pDx * pDx + pDy * pDy + pDz * pDz);
            if (pLen > 0.4) {
                double effDist = dist * 1.15;
                double targetX = lx + pDx * (effDist / pLen);
                double targetY = ly + pDy * (effDist / pLen);
                double targetZ = lz + pDz * (effDist / pLen);
                float portalStrength = Math.min(redirW * 0.6f, 1f);
                float blend = Math.clamp(cfg.redirectWeight * 0.52f * portalStrength * (1f - (float) Math.exp(-effOcc * 0.5)), 0f, 0.52f);
                finalX = sx + (targetX - sx) * blend;
                finalY = sy + (targetY - sy) * blend;
                finalZ = sz + (targetZ - sz) * blend;
                directGain = Math.max(directGain, Math.min(directGain + 0.14f * blend * portalStrength, 0.52f));
                directGainHf = Math.max(directGainHf, Math.min(directGainHf + 0.08f * blend * portalStrength, 0.36f));
                if (cfg.rays) {
                    s.addSeg(lx, ly, lz, px, py, pz, RAY_REDIRECT, Math.clamp(blend, 0.2f, 0.9f));
                }
            }
        }

        // 4. Energy-normalized per-band reverb sends (NO base floor — sealed rooms do not bleed wet reverb!).
        float[] sg = new float[SLOTS], sh = new float[SLOTS];
        float rev = cfg.reverb ? Math.clamp(cfg.reverbScale, 0f, 2f) : 0f;
        float catReverb = isMining ? 0.50f
                : isBow ? 0.68f
                : isResonant ? 1.35f
                : isExplosion ? 1.75f
                : isElytra ? 1.85f
                : isWeather ? (0.35f + 0.65f * listenerSky)
                : 1.0f;
        float nearDamp = isElytra || isExplosion ? 1.0f
                : isBow ? (dist < 1.8 ? 0.45f + (float) (dist / 1.8) * 0.45f : 0.9f)
                : (dist < 1.8 ? 0.48f + (float) (dist / 1.8) * 0.52f : 1.0f);
        float distReverb = Math.clamp(1f - (float) (dist / Math.max(16.0, maxDist * 1.15)) * 0.40f, 0.35f, 1f);
        float occSendDamp = (float) Math.exp(-effOcc * (isExplosion ? 0.32f : OCC_SEND_EXP));
        float openBoost = Math.clamp(sharedEnergy * 1.8f, 0f, 1f);
        float maxSend = isExplosion ? 0.92f : isElytra ? 0.85f : isResonant ? 0.78f : 0.62f;
        for (int k = 0; k < SLOTS; k++) {
            float e = s.sendEnergy[k];
            float bright = e > 1e-4f ? s.sendBright[k] / e : 0.45f;
            float bandScale = isExplosion
                    ? (k == 0 ? 0.72f : k == 1 ? 0.95f : k == 2 ? 1.05f : 0.95f)
                    : (k == 0 ? 0.85f : k == 1 ? 0.68f : k == 2 ? 0.50f : 0.34f);
            float room = 1f - 0.86f * listenerSky;
            float raySend = (float) Math.sqrt(e) * room * bandScale * rev * catReverb * nearDamp * distReverb
                    * (occSendDamp + 0.20f * openBoost * (1f - occSendDamp));
            if ((isElytra || isExplosion) && env != null && cfg.reverb) {
                // env.slotGain() already includes cfg.reverbScale — do not square it.
                float envWet = env.slotGain()[k] * (isExplosion ? 1.35f * occSendDamp : 1.20f);
                raySend = Math.max(raySend, envWet);
            }
            sg[k] = Math.clamp(raySend, 0f, maxSend);
            float hf = Math.clamp(0.20f + bright * 0.55f - effOcc * 0.16f, 0.08f, isExplosion ? 0.62f : 0.78f);
            if (cfg.fluids && listenerFluid == 1) hf = Math.min(hf, 0.22f);
            else if (cfg.fluids && listenerFluid == 2) hf = Math.min(hf, 0.10f);
            sh[k] = hf;
        }

        float air = cfg.air ? (isExplosion ? 0.45f : isElytra ? 0.3f : Math.clamp(1.2f + (float) (dist / 20.0) * 1.6f, 1.0f, 5.0f)) : 0f;
        if (cfg.fluids && listenerFluid == 1) air = Math.max(air, 5.0f);

        return new SourceResult(sourceId, gen, sx, sy, sz,
                Math.clamp(directGain, 0.015f, 1f), Math.clamp(directGainHf, 0.015f, 1f),
                sg[0], sg[1], sg[2], sg[3],
                sh[0], sh[1], sh[2], sh[3],
                (float) finalX, (float) finalY, (float) finalZ,
                air, s.exportSegs());
    }

    /** Fast single-ray occlusion check for immediate first-frame gain (supports long weather rays & explosion crater skip). */
    static float quickOcclusion(ClientLevel level, double sx, double sy, double sz, double lx, double ly, double lz,
                                boolean materials, int kind) {
        if (kind == KIND_ELYTRA) return 0f;
        double vx = lx - sx, vy = ly - sy, vz = lz - sz;
        double dist = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (dist < 0.4) return 0f;
        boolean isWeather = kind == KIND_WEATHER;
        float skipStart = kind == KIND_EXPLOSION ? EXPLOSION_SKIP_DIST : 0f;
        float traceLen = (float) Math.min(dist, isWeather ? MAX_WEATHER_TRACE : 96.0);
        Scratch s = SCRATCH.get();
        s.begin(false);
        measureOcclusion(level, s, sx, sy, sz, vx / dist, vy / dist, vz / dist, traceLen, skipStart, materials, s.occOut);
        return s.occOut[0];
    }

    private static int bandForDistance(float dist) {
        if (dist < 7f) return 0;
        if (dist < 15f) return 1;
        if (dist < 26f) return 2;
        return 3;
    }

    /** Exact 3D Amanatides & Woo DDA ray cast returning the first solid material hit (ignores fluids). */
    private static int castRay(ClientLevel level, Scratch s, double ox, double oy, double oz,
                               float dx, float dy, float dz, float maxDist, boolean materials, float[] out) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int stepX = dx > 0f ? 1 : dx < 0f ? -1 : 0;
        int stepY = dy > 0f ? 1 : dy < 0f ? -1 : 0;
        int stepZ = dz > 0f ? 1 : dz < 0f ? -1 : 0;
        float tDeltaX = stepX != 0 ? Math.abs(1f / dx) : 1e9f;
        float tDeltaY = stepY != 0 ? Math.abs(1f / dy) : 1e9f;
        float tDeltaZ = stepZ != 0 ? Math.abs(1f / dz) : 1e9f;
        float tMaxX = stepX > 0 ? (float) ((x + 1.0 - ox) / dx) : stepX < 0 ? (float) ((x - ox) / dx) : 1e9f;
        float tMaxY = stepY > 0 ? (float) ((y + 1.0 - oy) / dy) : stepY < 0 ? (float) ((y - oy) / dy) : 1e9f;
        float tMaxZ = stepZ > 0 ? (float) ((z + 1.0 - oz) / dz) : stepZ < 0 ? (float) ((z - oz) / dz) : 1e9f;

        float t = 0f;
        int lastAxis = -1;
        int maxSteps = (int) Math.ceil(maxDist * 1.9f) + 2;
        for (int i = 0; i < maxSteps; i++) {
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) { t = tMaxX; tMaxX += tDeltaX; x += stepX; lastAxis = 0; }
                else { t = tMaxZ; tMaxZ += tDeltaZ; z += stepZ; lastAxis = 2; }
            } else {
                if (tMaxY < tMaxZ) { t = tMaxY; tMaxY += tDeltaY; y += stepY; lastAxis = 1; }
                else { t = tMaxZ; tMaxZ += tDeltaZ; z += stepZ; lastAxis = 2; }
            }
            if (t > maxDist) break;
            int mat = RtxMaterials.sample(level, s.pos, x, y, z, materials, s.cache);
            if (RtxMaterials.solid(mat)) {
                out[0] = (float) (ox + dx * t);
                out[1] = (float) (oy + dy * t);
                out[2] = (float) (oz + dz * t);
                out[3] = lastAxis == 0 ? -stepX : 0f;
                out[4] = lastAxis == 1 ? -stepY : 0f;
                out[5] = lastAxis == 2 ? -stepZ : 0f;
                out[6] = Math.max(t, 0.05f);
                return mat;
            }
        }
        out[6] = maxDist;
        return RtxMaterials.AIR;
    }

    /** Exact 3D DDA traversal accumulating material occlusion and water/lava thickness along the direct ray. */
    private static void measureOcclusion(ClientLevel level, Scratch s, double ox, double oy, double oz,
                                         double dx, double dy, double dz, float maxDist, float skipStart, boolean materials, float[] out) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tDeltaX = stepX != 0 ? Math.abs(1.0 / dx) : 1e9;
        double tDeltaY = stepY != 0 ? Math.abs(1.0 / dy) : 1e9;
        double tDeltaZ = stepZ != 0 ? Math.abs(1.0 / dz) : 1e9;
        double tMaxX = stepX > 0 ? (x + 1.0 - ox) / dx : stepX < 0 ? (x - ox) / dx : 1e9;
        double tMaxY = stepY > 0 ? (y + 1.0 - oy) / dy : stepY < 0 ? (y - oy) / dy : 1e9;
        double tMaxZ = stepZ > 0 ? (z + 1.0 - oz) / dz : stepZ < 0 ? (z - oz) / dz : 1e9;

        float occ = 0f, fluid = 0f;
        double tPrev = 0.0;
        int maxSteps = (int) Math.ceil(maxDist * 1.9f) + 2;
        for (int i = 0; i < maxSteps && occ < 18f; i++) {
            double tNext;
            int nx = x, ny = y, nz = z;
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) { tNext = tMaxX; tMaxX += tDeltaX; nx += stepX; }
                else { tNext = tMaxZ; tMaxZ += tDeltaZ; nz += stepZ; }
            } else {
                if (tMaxY < tMaxZ) { tNext = tMaxY; tMaxY += tDeltaY; ny += stepY; }
                else { tNext = tMaxZ; tMaxZ += tDeltaZ; nz += stepZ; }
            }
            double seg = Math.min(tNext, maxDist) - Math.max(tPrev, skipStart);
            if (i > 0 && seg > 0.001 && tNext > skipStart) {
                int mat = RtxMaterials.sample(level, s.pos, x, y, z, materials, s.cache);
                if (RtxMaterials.solid(mat)) {
                    occ += (float) seg * RtxMaterials.occlusion(mat) * OCC_VOXEL_SCALE;
                } else if (RtxMaterials.fluid(mat)) {
                    fluid += (float) seg * (RtxMaterials.lava(mat) ? 2.6f : 1.0f);
                }
            }
            if (tNext >= maxDist) break;
            tPrev = tNext;
            x = nx; y = ny; z = nz;
        }
        out[0] = occ;
        out[1] = fluid;
    }

    /** Deterministic pseudo-random value in [-1, 1] so reflected directions stay temporally stable (no shimmer). */
    private static float hash(int n) {
        n = (n ^ 61) ^ (n >>> 16);
        n += (n << 3);
        n ^= (n >>> 4);
        n *= 0x27d4eb2d;
        n ^= (n >>> 15);
        return (n & 0xFFFF) * (2f / 65535f) - 1f;
    }
}
