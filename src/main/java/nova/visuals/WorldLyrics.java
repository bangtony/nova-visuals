package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * Floating 3D lyric phrases anchored directly in the Minecraft world (fixed world position
 * and orientation computed at spawn), alternating around the player's look direction with
 * crisp Poppins typography and a soft Gaussian ambient shadow.
 */
final class WorldLyrics {
    static final int MAX_SLOTS = 6;
    private static final int ACTIVE_LIMIT = 4;
    static final int TEX_W = 1024, ROW_H = 96;
    private static final float FONT_SIZE = 44f, PAD = 32f;
    private static final int BYTES = 512; // 6 * 4 vec4 (384 bytes), aligned to 256 bytes

    private static final long SECOND = 1_000_000_000L;
    private static final double FADE_IN = 0.50, FADE_OUT = 0.72, FAST_OUT = 0.28;
    private static final double SEEK_JUMP = 1.5, PAUSE_HOLD = 10.0;
    private static final float LEAD_SECONDS = 0.55f, MAX_LEAD = 10.0f, MAX_WORLD_DIST = 45.0f;

    // Asymmetric placement around the look direction in NDC (x, y) and distance (blocks).
    // Keeps the crosshair open and spreads phrases across varied real 3D depths.
    static final float[][] SIDES = {
        {-0.33f,  0.17f, 6.2f},
        { 0.35f, -0.10f, 5.4f},
        {-0.29f, -0.14f, 7.2f},
        { 0.32f,  0.20f, 6.0f},
        {-0.15f,  0.25f, 7.8f},
        { 0.37f,  0.05f, 6.6f}
    };

    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("nova_visuals", "core/world_lyrics");
    static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals", "pipeline/world_lyrics"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Text", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Lyrics", UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();

    record Chunk(double start, double holdEnd, String text) {}
    private record RowPaint(int token, float width, ByteBuffer rgba) {}

    private static final class Slot {
        final int index;
        String text = "";
        int token, spawnSeq;
        boolean painted, spawned;
        Future<RowPaint> job;
        float paintedW, halfU = 0.5f;
        // True world-space anchor and orientation locked once at spawn.
        double wx, wy, wz;
        float rx, ry, rz;
        float ux, uy, uz;
        float nx, ny, nz;
        float scale = 0.01f;
        float dim = 1f;
        long readyAt, retireAt;
        double fadeOut = FADE_OUT;
        int sideIndex, seed;

        Slot(int index) { this.index = index; }

        boolean busy() { return !text.isEmpty(); }

        void reset() {
            if (job != null) {
                var stale = job;
                job = null;
                Workers.ART.execute(() -> {
                    try {
                        var res = stale.get();
                        if (res != null && res.rgba != null) MemoryUtil.memFree(res.rgba);
                    } catch (Exception ignored) {}
                });
            }
            text = "";
            token++;
            painted = spawned = false;
            paintedW = 0;
            halfU = 0.5f;
            readyAt = retireAt = 0;
            fadeOut = FADE_OUT;
            dim = 1f;
        }
    }

    private static final Slot[] slots = new Slot[MAX_SLOTS];
    private static final Slot[] ranked = new Slot[MAX_SLOTS];
    static {
        for (int i = 0; i < MAX_SLOTS; i++) slots[i] = new Slot(i);
    }

    private static GpuTexture atlasTex;
    private static GpuTextureView atlasView;
    private static MappableRingBuffer buffer;

    // Owned exclusively by Workers.ART for zero-allocation row painting and blurring.
    private static BufferedImage artMask;
    private static float[] artAlpha, artTmp, artWide, artTight;
    private static int[] artRow;

    private static TimedLyrics.Song activeSong;
    private static ClientLevel lastLevel;
    private static Chunk[] chunks = new Chunk[0];
    private static int lastChunk = -2;
    private static double lastPos = Double.NaN;
    private static long pausedAt, lastFrame;
    private static int sideCursor, spawnCounter, tokenCounter = 1;
    private static boolean live, stopping;

    private static final Vector3f forward = new Vector3f(), camRight = new Vector3f(), camUp = new Vector3f();
    private static final Matrix4f viewRot = new Matrix4f();

    private WorldLyrics() {}

    /** Called on the main thread from MediaHud.advance. Zero cost when disabled. */
    static void sync(TimedLyrics.Song song, double position, boolean playing) {
        if (!MediaHud.enabled || !MediaHud.chips[MediaHud.WORLD]) {
            if (live) close();
            return;
        }
        long now = System.nanoTime();
        if (song == null) {
            if (live) {
                stopping = true;
                retireAll(now, FAST_OUT);
            }
            return;
        }
        live = true;
        stopping = false;
        if (song != activeSong) {
            activeSong = song;
            chunks = split(song);
            lastChunk = -2;
            lastPos = Double.NaN;
            pausedAt = 0;
            retireAll(now, FAST_OUT);
        }
        if (chunks.length == 0) return;

        if (!playing) {
            if (pausedAt == 0) pausedAt = now;
            else if (now - pausedAt > (long)(PAUSE_HOLD * SECOND)) retireAll(now, FADE_OUT);
            lastPos = position;
            return;
        }
        pausedAt = 0;

        boolean jumped = !Double.isNaN(lastPos) && Math.abs(position - lastPos) > SEEK_JUMP;
        int current = findChunk(chunks, position);
        if (jumped) {
            retireAll(now, FAST_OUT);
            lastChunk = current - 1;
        }
        lastPos = position;

        if (current >= 0 && current != lastChunk) {
            if (lastChunk < -1) lastChunk = current - 1;
            if (current > lastChunk) {
                spawn(chunks[current], current, now);
                lastChunk = current;
            } else if (current < lastChunk) {
                lastChunk = current - 1;
            }
        }
    }

    private static void spawn(Chunk chunk, int chunkIndex, long now) {
        int aliveCount = 0;
        Slot oldestAlive = null;
        for (var s : slots) {
            if (!s.busy()) continue;
            if (s.fadeOut > FAST_OUT && (s.retireAt == 0 || now < s.retireAt)) {
                aliveCount++;
                if (oldestAlive == null || s.spawnSeq < oldestAlive.spawnSeq)
                    oldestAlive = s;
            }
        }
        if (aliveCount >= ACTIVE_LIMIT && oldestAlive != null) {
            oldestAlive.retireAt = oldestAlive.readyAt == 0 ? now : Math.min(oldestAlive.retireAt, now);
            oldestAlive.fadeOut = FAST_OUT;
        }

        Slot target = null;
        for (var s : slots) {
            if (!s.busy()) { target = s; break; }
        }
        if (target == null) {
            for (var s : slots) {
                if (target == null || s.retireAt < target.retireAt) target = s;
            }
        }

        target.reset();
        target.text = chunk.text;
        target.spawnSeq = ++spawnCounter;
        final int token = ++tokenCounter;
        target.token = token;
        long life = (long)(Math.clamp(chunk.holdEnd - chunk.start, 2.8, 5.6) * SECOND);
        target.retireAt = now + life;
        target.fadeOut = FADE_OUT;
        target.sideIndex = sideCursor++ % SIDES.length;
        target.seed = chunkIndex * 0x9e3779b9;
        final String text = target.text;
        target.job = Workers.ART.submit(() -> paintRow(token, text));
    }

    private static void retireAll(long now, double fadeSeconds) {
        for (var s : slots) {
            if (!s.busy()) continue;
            if (s.readyAt == 0) {
                s.reset();
            } else if (s.fadeOut > fadeSeconds || s.retireAt > now) {
                s.retireAt = Math.min(s.retireAt, now);
                s.fadeOut = fadeSeconds;
            }
        }
    }

    /** Called from Core.effects (after opaque terrain/clouds/fog and after shader packs). */
    static void draw(LevelRenderState state, RenderTarget target) {
        if (!MediaHud.enabled || !MediaHud.chips[MediaHud.WORLD]) {
            if (live) close();
            return;
        }
        if (!live || target.getColorTextureView() == null || target.getDepthTextureView() == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.screen() instanceof NovaScreen
                || mc.gui.screen() instanceof EnemyEditor) return;
        if (mc.level != lastLevel) {
            clearSlots();
            lastLevel = mc.level;
        }

        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : (float)Math.clamp((now - lastFrame) * 1e-9, 0.0, 0.1);
        lastFrame = now;

        boolean anyBusy = false;
        for (var s : slots) {
            if (!s.busy()) continue;
            if (s.readyAt > 0 && now >= s.retireAt + (long)(s.fadeOut * SECOND)) {
                s.reset();
            } else {
                anyBusy = true;
            }
        }
        if (!anyBusy) {
            if (stopping) close();
            return;
        }

        if (atlasTex == null) {
            var device = RenderSystem.getDevice();
            atlasTex = device.createTexture("Nova world lyrics",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM, TEX_W, ROW_H * MAX_SLOTS, 1, 1);
            atlasView = device.createTextureView(atlasTex);
        }

        var camera = state.cameraRenderState;
        float m00 = camera.projectionMatrix.m00();
        float m11 = camera.projectionMatrix.m11();
        if (m00 <= 0.01f || m11 <= 0.01f) return;

        var eye = camera.pos;
        camera.orientation.transform(forward.set(0, 0, -1));
        camera.orientation.transform(camRight.set(1, 0, 0));
        camera.orientation.transform(camUp.set(0, 1, 0));

        // Upload finished single-row paintings and anchor them into fixed world space once.
        for (var s : slots) {
            if (!s.busy() || s.job == null || !s.job.isDone()) continue;
            RowPaint done;
            try { done = s.job.get(); }
            catch (Exception ignored) { done = null; }
            s.job = null;
            if (done == null || done.rgba == null) { s.reset(); continue; }
            if (done.token != s.token || done.width <= 0) {
                MemoryUtil.memFree(done.rgba);
                if (done.width <= 0) s.reset();
                continue;
            }
            try {
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(
                        atlasTex, done.rgba, 0, 0, 0, s.index * ROW_H, TEX_W, ROW_H);
            } finally {
                MemoryUtil.memFree(done.rgba);
            }
            s.painted = true;
            s.paintedW = done.width;
            s.halfU = Math.clamp((done.width * 0.5f + PAD) / TEX_W, 0.04f, 0.5f);
            anchorWorldSlot(mc, mc.level, s, eye, m00, m11, now);
            s.spawned = true;
            s.readyAt = now;
            s.dim = 1f;
            long remaining = s.retireAt - now;
            if (s.fadeOut > FAST_OUT && remaining < (long)(2.0 * SECOND))
                s.retireAt = now + (long)(3.0 * SECOND);
        }

        // Depth hierarchy: newest phrase stays brightest, older phrases gently step back.
        int rankCount = 0;
        for (var s : slots) {
            if (s.busy() && s.painted && s.spawned && s.retireAt > now && s.fadeOut > FAST_OUT)
                ranked[rankCount++] = s;
        }
        for (int i = 1; i < rankCount; i++) {
            var cur = ranked[i];
            int j = i - 1;
            while (j >= 0 && ranked[j].spawnSeq < cur.spawnSeq) {
                ranked[j + 1] = ranked[j];
                j--;
            }
            ranked[j + 1] = cur;
        }
        float blend = dt == 0f ? 1f : (float)(1.0 - Math.exp(-dt * 5.0));
        for (int i = 0; i < rankCount; i++) {
            float goal = i == 0 ? 1f : i == 1 ? 0.78f : 0.60f;
            ranked[i].dim += (goal - ranked[i].dim) * blend;
        }

        if (buffer == null)
            buffer = new MappableRingBuffer(() -> "Nova world lyrics",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, BYTES);
        else
            buffer.rotate();

        int count = 0;
        try (var mapped = buffer.currentBuffer().map(false, true)) {
            var out = mapped.data();
            for (var s : slots) {
                if (!s.busy() || !s.painted || !s.spawned || s.paintedW <= 0) continue;
                float age = (now - s.readyAt) * 1e-9f;
                float enter = Math.clamp(age / (float)FADE_IN, 0f, 1f);
                float enterEase = easeOutCubic(enter);
                float leave = now <= s.retireAt ? 1f
                        : 1f - Math.clamp((now - s.retireAt) * 1e-9f / (float)s.fadeOut, 0f, 1f);
                float leaveEase = smooth(leave);
                float alpha = smooth(enter) * leaveEase * s.dim;
                if (alpha <= 0.004f) continue;

                // Subtle upward world-space float during entrance, lifetime, and exit.
                float drift = (enterEase - 1f) * 0.16f + Math.min(age * 0.032f, 0.18f) + (1f - leaveEase) * 0.14f;
                float rx = (float)(s.wx - eye.x) + s.ux * drift;
                float ry = (float)(s.wy - eye.y) + s.uy * drift;
                float rz = (float)(s.wz - eye.z) + s.uz * drift;

                float dist = (float)Math.sqrt(rx * rx + ry * ry + rz * rz);
                // Immediately free slots left far behind (teleport, warp, pearl) so they never occupy ACTIVE_LIMIT.
                if (dist > MAX_WORLD_DIST) {
                    s.reset();
                    continue;
                }
                if (dist < 0.45f || dist > 38f) continue;
                if (dist < 1.15f) alpha *= smooth((dist - 0.45f) / 0.70f);
                else if (dist > 24f) alpha *= smooth((38f - dist) / 14f);

                // Fixed physical plane in world space. Flip right vector when viewed from behind
                // across the edge-on zero crossing so text stays un-mirrored from every angle.
                float side = -(rx * s.nx + ry * s.ny + rz * s.nz) / dist;
                float edgeFade = smooth(Math.abs(side) / 0.16f);
                alpha *= edgeFade;
                if (alpha <= 0.004f) continue;
                float rSign = side < 0f ? -1f : 1f;

                float size = s.scale * (0.95f + 0.05f * enterEase);
                float halfH = ROW_H * 0.5f * size;
                float halfW = (TEX_W * s.halfU) * size;
                float soft = (1f - enterEase) * (1f - enterEase * 0.35f);

                out.putFloat(rx).putFloat(ry).putFloat(rz).putFloat(s.index);
                out.putFloat(s.rx * rSign).putFloat(s.ry * rSign).putFloat(s.rz * rSign).putFloat(halfW);
                out.putFloat(s.ux).putFloat(s.uy).putFloat(s.uz).putFloat(halfH);
                out.putFloat(alpha).putFloat(s.halfU).putFloat(soft).putFloat(0f);
                count++;
            }
        }
        if (count == 0) return;

        EffectQuads.prepare(6 * count);
        var projection = RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0, 64);
        viewRot.set(camera.viewRotationMatrix);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Nova world lyrics", target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("Projection", projection);
            pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(viewRot));
            pass.setUniform("Lyrics", buffer.currentBuffer().slice(0, BYTES));
            pass.setUniform("Text", atlasView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            EffectQuads.draw(pass, 6 * count);
        }
    }

    private static void anchorWorldSlot(Minecraft mc, ClientLevel level, Slot s, Vec3 eye, float m00, float m11, long now) {
        float jitterX = (((s.seed >>> 8) & 0xff) / 255f - 0.5f) * 0.08f;
        float jitterY = (((s.seed >>> 16) & 0xff) / 255f - 0.5f) * 0.06f;
        float jitterD = (((s.seed >>> 24) & 0xff) / 255f - 0.5f) * 0.6f;

        // Lead spawn slightly along movement velocity so lyrics stay ahead while sprinting or flying.
        var vel = mc.player.getDeltaMovement();
        float leadX = (float)(vel.x * 20.0 * LEAD_SECONDS);
        boolean verticalMove = mc.player.isFallFlying() || mc.player.getAbilities().flying || Math.abs(vel.y) > 0.25;
        float leadY = verticalMove ? (float)(vel.y * 20.0 * LEAD_SECONDS) : 0f;
        float leadZ = (float)(vel.z * 20.0 * LEAD_SECONDS);
        float leadLen = (float)Math.sqrt(leadX * leadX + leadY * leadY + leadZ * leadZ);
        if (leadLen > MAX_LEAD) {
            float k = MAX_LEAD / leadLen;
            leadX *= k; leadY *= k; leadZ *= k;
        }

        // Pick the side preset that avoids overlapping active phrases already hanging in front of the player.
        float bestNdcX = 0f, bestNdcY = 0f, bestDist = 6.0f, bestPenalty = Float.MAX_VALUE;
        for (int attempt = 0; attempt < SIDES.length; attempt++) {
            float[] base = SIDES[(s.sideIndex + attempt) % SIDES.length];
            float d = Math.clamp(base[2] + jitterD, 4.8f, 8.4f);
            float scale = Math.clamp(d, 2.8f, 9.0f) * 0.00185f;
            float halfFracW = Math.min(0.40f, (s.halfU * TEX_W * scale / d) * m00);
            float halfFracH = Math.min(0.18f, (ROW_H * 0.5f * scale / d) * m11);
            float maxNdcX = Math.max(0.18f, 0.88f - halfFracW);
            float cx = Math.clamp(base[0] + jitterX, -0.50f, 0.50f);
            float cy = Math.clamp(base[1] + jitterY, -0.30f, 0.36f);
            if (Math.abs(cx) < 0.16f && Math.abs(cy) < 0.14f) cx = cx < 0 ? -0.24f : 0.24f;
            cx = Math.clamp(cx, -maxNdcX, maxNdcX);

            float penalty = overlapPenalty(s, eye, leadX, leadY, leadZ, cx, cy, halfFracW, halfFracH, m00, m11, now);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestNdcX = cx;
                bestNdcY = cy;
                bestDist = d;
                if (penalty <= 0.0001f) break;
            }
        }

        float targetDist = bestDist;
        float worldScale = Math.clamp(targetDist, 2.8f, 9.0f) * 0.00185f;
        float offR = bestNdcX * targetDist / m00;
        float offU = bestNdcY * targetDist / m11;
        double tx = eye.x + leadX + forward.x * targetDist + camRight.x * offR + camUp.x * offU;
        double ty = eye.y + leadY + forward.y * targetDist + camRight.y * offR + camUp.y * offU;
        double tz = eye.z + leadZ + forward.z * targetDist + camRight.z * offR + camUp.z * offU;

        // Check center ray plus both horizontal edges so wide phrases never clip into wall corners.
        double dx = tx - eye.x, dy = ty - eye.y, dz = tz - eye.z;
        double rayLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double actualDist = targetDist;
        if (rayLen > 0.01) {
            var hit = level.clip(new ClipContext(eye, new Vec3(tx, ty, tz), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                double hitDist = eye.distanceTo(hit.getLocation());
                double safe = Math.clamp(hitDist - 0.70, 2.0, rayLen);
                double frac = safe / rayLen;
                tx = eye.x + dx * frac;
                ty = eye.y + dy * frac;
                tz = eye.z + dz * frac;
                actualDist = Math.min(targetDist, safe);
            }

            orientToward(s, eye.x - tx, eye.y - ty, eye.z - tz, camRight.x, camRight.y, camRight.z,
                    camUp.x, camUp.y, camUp.z);
            float halfW = (s.halfU * TEX_W * Math.clamp((float)actualDist, 2.6f, 9.0f) * 0.00185f) * 0.85f;
            var hitL = level.clip(new ClipContext(eye, new Vec3(tx - s.rx * halfW, ty - s.ry * halfW, tz - s.rz * halfW),
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            var hitR = level.clip(new ClipContext(eye, new Vec3(tx + s.rx * halfW, ty + s.ry * halfW, tz + s.rz * halfW),
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            boolean blockedL = hitL.getType() == HitResult.Type.BLOCK;
            boolean blockedR = hitR.getType() == HitResult.Type.BLOCK;
            if (blockedL && !blockedR) {
                double shift = Math.min(1.4, halfW * 0.65);
                tx += s.rx * shift; ty += s.ry * shift; tz += s.rz * shift;
            } else if (blockedR && !blockedL) {
                double shift = Math.min(1.4, halfW * 0.65);
                tx -= s.rx * shift; ty -= s.ry * shift; tz -= s.rz * shift;
            } else if (blockedL && blockedR) {
                double dl = eye.distanceTo(hitL.getLocation());
                double dr = eye.distanceTo(hitR.getLocation());
                double curLen = Math.sqrt((tx - eye.x) * (tx - eye.x) + (ty - eye.y) * (ty - eye.y) + (tz - eye.z) * (tz - eye.z));
                double safe = Math.clamp(Math.min(dl, dr) - 0.70, 2.0, curLen);
                double frac = curLen > 0.01 ? safe / curLen : 1.0;
                tx = eye.x + (tx - eye.x) * frac;
                ty = eye.y + (ty - eye.y) * frac;
                tz = eye.z + (tz - eye.z) * frac;
                actualDist = Math.min(targetDist, safe);
            }
        }

        s.wx = tx;
        s.wy = ty;
        s.wz = tz;
        s.scale = Math.clamp((float)actualDist, 2.6f, 9.0f) * 0.00185f;
        orientToward(s, eye.x - tx, eye.y - ty, eye.z - tz, camRight.x, camRight.y, camRight.z,
                camUp.x, camUp.y, camUp.z);
    }

    private static float overlapPenalty(Slot self, Vec3 eye, float leadX, float leadY, float leadZ,
                                        float cx, float cy, float halfW, float halfH, float m00, float m11, long now) {
        float penalty = 0f;
        double refX = eye.x + leadX, refY = eye.y + leadY, refZ = eye.z + leadZ;
        for (var o : slots) {
            if (o == self || !o.busy() || !o.spawned || o.fadeOut <= FAST_OUT || now >= o.retireAt) continue;
            float rx = (float)(o.wx - refX), ry = (float)(o.wy - refY), rz = (float)(o.wz - refZ);
            float depth = rx * forward.x + ry * forward.y + rz * forward.z;
            if (depth <= 0.5f) continue;
            float ox = (rx * camRight.x + ry * camRight.y + rz * camRight.z) * m00 / depth;
            float oy = (rx * camUp.x + ry * camUp.y + rz * camUp.z) * m11 / depth;
            float ohw = (o.halfU * TEX_W * o.scale) * m00 / depth;
            float ohh = (ROW_H * 0.5f * o.scale) * m11 / depth;
            penalty += rectOverlap(cx, cy, halfW, halfH, ox, oy, ohw, ohh);
        }
        return penalty;
    }

    /** Positive area-like score when two NDC rectangles intersect or sit uncomfortably close. */
    static float rectOverlap(float ax, float ay, float ahw, float ahh,
                             float bx, float by, float bhw, float bhh) {
        float ox = (ahw + bhw + 0.06f) - Math.abs(ax - bx);
        float oy = (ahh + bhh + 0.07f) - Math.abs(ay - by);
        return ox > 0f && oy > 0f ? ox * oy : 0f;
    }

    /** Computes a roll-free fixed world basis facing the spawn eye position. */
    static void orientToward(float[] out, double toEyeX, double toEyeY, double toEyeZ,
                             float fallbackRx, float fallbackRy, float fallbackRz,
                             float fallbackUx, float fallbackUy, float fallbackUz) {
        double len = Math.sqrt(toEyeX * toEyeX + toEyeY * toEyeY + toEyeZ * toEyeZ);
        if (len < 1e-4) {
            out[0] = fallbackRx; out[1] = fallbackRy; out[2] = fallbackRz;
            out[3] = fallbackUx; out[4] = fallbackUy; out[5] = fallbackUz;
            out[6] = 0; out[7] = 0; out[8] = 1;
            return;
        }
        float nx = (float)(toEyeX / len), ny = (float)(toEyeY / len), nz = (float)(toEyeZ / len);
        // right = normalize(worldUp × n) = normalize(nz, 0, -nx)
        float rx = nz, ry = 0f, rz = -nx;
        float rLen = (float)Math.sqrt(rx * rx + rz * rz);
        float ux, uy, uz;
        if (rLen < 0.06f) {
            rx = fallbackRx; ry = fallbackRy; rz = fallbackRz;
            ux = fallbackUx; uy = fallbackUy; uz = fallbackUz;
        } else {
            rx /= rLen; rz /= rLen;
            // up = n × right
            ux = ny * rz - nz * ry;
            uy = nz * rx - nx * rz;
            uz = nx * ry - ny * rx;
            float uLen = (float)Math.sqrt(ux * ux + uy * uy + uz * uz);
            ux /= uLen; uy /= uLen; uz /= uLen;
        }
        out[0] = rx; out[1] = ry; out[2] = rz;
        out[3] = ux; out[4] = uy; out[5] = uz;
        out[6] = nx; out[7] = ny; out[8] = nz;
    }

    private static final float[] basisScratch = new float[9];
    private static void orientToward(Slot s, double toEyeX, double toEyeY, double toEyeZ,
                                     float frx, float fry, float frz, float fux, float fuy, float fuz) {
        orientToward(basisScratch, toEyeX, toEyeY, toEyeZ, frx, fry, frz, fux, fuy, fuz);
        s.rx = basisScratch[0]; s.ry = basisScratch[1]; s.rz = basisScratch[2];
        s.ux = basisScratch[3]; s.uy = basisScratch[4]; s.uz = basisScratch[5];
        s.nx = basisScratch[6]; s.ny = basisScratch[7]; s.nz = basisScratch[8];
    }

    private static void clearSlots() {
        for (var s : slots) s.reset();
    }

    static void close() {
        live = false;
        stopping = false;
        activeSong = null;
        lastLevel = null;
        chunks = new Chunk[0];
        lastChunk = -2;
        lastPos = Double.NaN;
        pausedAt = lastFrame = 0;
        sideCursor = 0;
        clearSlots();
        if (atlasView != null) { atlasView.close(); atlasView = null; }
        if (atlasTex != null) { atlasTex.close(); atlasTex = null; }
        if (buffer != null) { buffer.close(); buffer = null; }
    }

    // ---- Artwork thread: crisp Poppins glyphs + soft Gaussian ambient shadow ----

    private static RowPaint paintRow(int token, String raw) {
        String text = clean(raw);
        if (text.isEmpty()) return new RowPaint(token, 0f, null);

        if (artMask == null) {
            artMask = new BufferedImage(TEX_W, ROW_H, BufferedImage.TYPE_INT_ARGB_PRE);
            int n = TEX_W * ROW_H;
            artAlpha = new float[n];
            artTmp = new float[n];
            artWide = new float[n];
            artTight = new float[n];
            artRow = new int[TEX_W];
        }

        var g = artMask.createGraphics();
        float textW;
        try {
            g.setBackground(new Color(0, true));
            g.clearRect(0, 0, TEX_W, ROW_H);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

            float maxW = TEX_W - PAD * 2f;
            Font font = pickFont(text, FONT_SIZE);
            var frc = g.getFontRenderContext();
            textW = (float)font.getStringBounds(text, frc).getWidth();
            if (textW > maxW) {
                font = font.deriveFont(Math.max(28f, FONT_SIZE * maxW / textW));
                textW = (float)font.getStringBounds(text, frc).getWidth();
            }
            if (textW > maxW) {
                int cut = text.length();
                while (cut > 1 && (Character.isHighSurrogate(text.charAt(cut - 1))
                        || font.getStringBounds(text.substring(0, cut).stripTrailing() + "…", frc).getWidth() > maxW))
                    cut--;
                text = text.substring(0, cut).stripTrailing() + "…";
                textW = (float)font.getStringBounds(text, frc).getWidth();
            }

            float x = (TEX_W - textW) * 0.5f;
            float baseline = (float)(ROW_H * 0.5 - font.createGlyphVector(frc, "H").getVisualBounds().getCenterY());
            g.setFont(font);
            g.setColor(Color.WHITE);
            g.drawString(text, x, baseline);
        } finally {
            g.dispose();
        }

        int[] pixels = ((DataBufferInt)artMask.getRaster().getDataBuffer()).getData();
        int x0 = Math.max(0, (int)Math.floor((TEX_W - textW) * 0.5f - PAD));
        int x1 = Math.min(TEX_W - 1, (int)Math.ceil((TEX_W + textW) * 0.5f + PAD));
        Arrays.fill(artAlpha, 0f);
        for (int y = 0; y < ROW_H; y++) {
            int row = y * TEX_W;
            for (int x = x0; x <= x1; x++) artAlpha[row + x] = ((pixels[row + x] >>> 24) & 255) / 255f;
        }

        // Two clean Gaussian approximations (no hard stroke border): wide soft lift + tight stem contrast.
        blurRegion(artAlpha, artWide, x0, x1, 7);
        blurRegion(artAlpha, artTight, x0, x1, 2);

        ByteBuffer out = MemoryUtil.memAlloc(TEX_W * ROW_H * 4).order(ByteOrder.BIG_ENDIAN);
        var ints = out.asIntBuffer();
        for (int y = 0; y < ROW_H; y++) {
            int row = y * TEX_W;
            int prevRow = Math.max(0, y - 1) * TEX_W;
            Arrays.fill(artRow, 0);
            for (int x = x0; x <= x1; x++) {
                float tA = artAlpha[row + x];
                float shW = artWide[prevRow + x] * 0.42f;
                float shT = artTight[prevRow + x] * 0.36f;
                float shA = 1f - (1f - shW) * (1f - shT);
                float outA = tA + shA * (1f - tA);
                int c = Math.clamp(Math.round(tA * 255f), 0, 255);
                int a = Math.clamp(Math.round(outA * 255f), 0, 255);
                // Big-endian RGBA8 premultiplied: pure white text over pure black soft shadow.
                artRow[x] = (c << 24) | (c << 16) | (c << 8) | a;
            }
            ints.put(artRow);
        }
        return new RowPaint(token, textW, out);
    }

    private static void blurRegion(float[] src, float[] dst, int x0, int x1, int r) {
        System.arraycopy(src, 0, dst, 0, TEX_W * ROW_H);
        float inv = 1f / (2 * r + 1);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < ROW_H; y++) {
                int row = y * TEX_W;
                float sum = 0f;
                for (int x = x0 - r; x <= x0 + r; x++) sum += dst[row + Math.clamp(x, x0, x1)];
                for (int x = x0; x <= x1; x++) {
                    artTmp[row + x] = sum * inv;
                    sum += dst[row + Math.min(x1, x + r + 1)] - dst[row + Math.max(x0, x - r)];
                }
            }
            for (int x = x0; x <= x1; x++) {
                float sum = 0f;
                for (int y = -r; y <= r; y++) sum += artTmp[Math.clamp(y, 0, ROW_H - 1) * TEX_W + x];
                for (int y = 0; y < ROW_H; y++) {
                    dst[y * TEX_W + x] = sum * inv;
                    sum += artTmp[Math.min(ROW_H - 1, y + r + 1) * TEX_W + x] - artTmp[Math.max(0, y - r) * TEX_W + x];
                }
            }
        }
    }

    private static Font pickFont(String text, float size) {
        Font poppins = Menu.SEMIBOLD.deriveFont(size);
        if (poppins.canDisplayUpTo(text) < 0) return poppins;
        Font segoe = new Font("Segoe UI Semibold", Font.PLAIN, Math.round(size)).deriveFont(size);
        if (segoe.canDisplayUpTo(text) < 0) return segoe;
        return new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size)).deriveFont(size);
    }

    private static String clean(String raw) {
        Font any = new Font(Font.SANS_SERIF, Font.BOLD, 28);
        var out = new StringBuilder(raw.length());
        raw.codePoints().filter(c -> Menu.SEMIBOLD.canDisplay(c) || any.canDisplay(c)).forEach(out::appendCodePoint);
        return out.toString().strip();
    }

    // ---- Splitting lyrics into short floating pieces ----

    static Chunk[] split(TimedLyrics.Song song) {
        var out = new ArrayList<Chunk>();
        var lines = song.lines();
        for (int i = 0; i < lines.length; i++) {
            var line = lines[i];
            String text = line.words().strip();
            if (text.isEmpty()) continue;
            double start = line.time();
            double next = i + 1 < lines.length ? lines[i + 1].time() : start + 4.0;
            double dur = Math.clamp(next - start, 0.4, 8.0);
            if (!splitMarked(line, start, dur, out))
                splitPlain(text, start, dur, out);
        }
        return out.toArray(Chunk[]::new);
    }

    private static boolean splitMarked(TimedLyrics.Line line, double lineStart, double dur, ArrayList<Chunk> out) {
        var marks = line.marks();
        if (marks.length < 2) return false;
        String words = line.words();
        int len = words.length();
        var pieces = new ArrayList<String>();
        var starts = new ArrayList<Double>();

        StringBuilder buf = new StringBuilder();
        double bufStart = Double.NaN;
        double prevTime = lineStart;
        int bufWords = 0;

        int firstOff = Math.clamp(marks[0].offset(), 0, len);
        if (firstOff > 0) {
            String lead = words.substring(0, firstOff);
            if (!lead.isBlank()) {
                buf.append(lead);
                bufStart = lineStart;
                if (lead.indexOf(' ') >= 0) bufWords = 1;
            }
        }

        for (int i = 0; i < marks.length; i++) {
            int from = Math.clamp(marks[i].offset(), 0, len);
            int to = i + 1 < marks.length ? Math.clamp(marks[i + 1].offset(), from, len) : len;
            String seg = words.substring(from, to);
            if (seg.isBlank()) continue;
            double t = Math.clamp(marks[i].time(), lineStart, lineStart + dur);
            boolean gapBreak = buf.length() > 0 && t - prevTime >= 0.55;
            if (gapBreak) {
                pieces.add(buf.toString().strip());
                starts.add(bufStart);
                buf.setLength(0);
                bufWords = 0;
                bufStart = Double.NaN;
            }
            if (buf.length() == 0) bufStart = t;
            buf.append(seg);
            if (seg.indexOf(' ') >= 0 || i == marks.length - 1) bufWords++;
            prevTime = t;

            String trimmed = buf.toString().strip();
            char last = trimmed.isEmpty() ? 0 : trimmed.charAt(trimmed.length() - 1);
            boolean punct = last == ',' || last == ';' || last == '.' || last == '!' || last == '?' || last == '—' || last == '–';
            if ((punct && trimmed.length() >= 6) || (trimmed.length() >= 18 && bufWords >= 2) || bufWords >= 3) {
                pieces.add(trimmed);
                starts.add(bufStart);
                buf.setLength(0);
                bufWords = 0;
                bufStart = Double.NaN;
            }
        }
        if (buf.length() > 0 && !buf.toString().isBlank()) {
            pieces.add(buf.toString().strip());
            starts.add(Double.isNaN(bufStart) ? lineStart : bufStart);
        }
        if (pieces.isEmpty()) return false;
        double lineEnd = lineStart + dur;
        for (int i = 0; i < pieces.size(); i++) {
            double s = starts.get(i);
            double hold = Math.max(s + 2.8, Math.min(s + 4.8, lineEnd + 1.5));
            out.add(new Chunk(s, hold, pieces.get(i)));
        }
        return true;
    }

    private static void splitPlain(String text, double start, double dur, ArrayList<Chunk> out) {
        double lineEnd = start + dur;
        int spaceCount = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == ' ') spaceCount++;
        if (text.length() <= 19 || spaceCount <= 1) {
            out.add(new Chunk(start, Math.max(start + 2.8, Math.min(start + 4.8, lineEnd + 1.5)), text));
            return;
        }
        int parts = text.length() > 42 && spaceCount >= 4 ? 3 : 2;
        if (parts == 2) {
            int cut = findBreak(text, text.length() / 2);
            String a = text.substring(0, cut).strip();
            String b = text.substring(cut).strip();
            if (a.isEmpty() || b.isEmpty()) {
                out.add(new Chunk(start, Math.max(start + 2.8, Math.min(start + 4.8, lineEnd + 1.5)), text));
                return;
            }
            double wA = speechWeight(a), wB = speechWeight(b);
            double frac = wA / Math.max(0.1, wA + wB);
            double minGap = Math.min(0.35, dur * 0.35);
            double t1 = start + Math.clamp(dur * frac, minGap, Math.max(minGap, dur * 0.72));
            double holdA = Math.max(start + 2.8, Math.min(start + 4.8, lineEnd + 1.5));
            double holdB = Math.max(t1 + 2.8, Math.min(t1 + 4.8, lineEnd + 1.6));
            out.add(new Chunk(start, holdA, a));
            out.add(new Chunk(t1, holdB, b));
            return;
        }
        int cut1 = findBreak(text, text.length() / 3);
        int cut2 = findBreak(text, text.length() * 2 / 3);
        if (cut2 <= cut1) {
            int cut = findBreak(text, text.length() / 2);
            String a = text.substring(0, cut).strip(), b = text.substring(cut).strip();
            double wA = speechWeight(a), wB = speechWeight(b);
            double minGap = Math.min(0.35, dur * 0.35);
            double t1 = start + Math.clamp(dur * (wA / Math.max(0.1, wA + wB)), minGap, Math.max(minGap, dur * 0.72));
            out.add(new Chunk(start, Math.max(start + 2.8, Math.min(start + 4.8, lineEnd + 1.5)), a));
            out.add(new Chunk(t1, Math.max(t1 + 2.8, Math.min(t1 + 4.8, lineEnd + 1.6)), b));
            return;
        }
        String a = text.substring(0, cut1).strip();
        String b = text.substring(cut1, cut2).strip();
        String c = text.substring(cut2).strip();
        double wA = speechWeight(a), wB = speechWeight(b), wC = speechWeight(c);
        double total = Math.max(0.1, wA + wB + wC);
        double minStep = Math.min(0.32, dur * 0.25);
        double t1 = start + Math.clamp(dur * (wA / total), minStep, Math.max(minStep, dur * 0.55));
        double t2 = Math.max(t1 + minStep, start + Math.clamp(dur * ((wA + wB) / total), minStep * 2.0, Math.max(minStep * 2.0, dur * 0.85)));
        out.add(new Chunk(start, Math.max(start + 2.6, Math.min(start + 4.4, lineEnd + 1.4)), a));
        out.add(new Chunk(t1, Math.max(t1 + 2.6, Math.min(t1 + 4.5, lineEnd + 1.5)), b));
        out.add(new Chunk(t2, Math.max(t2 + 2.8, Math.min(t2 + 4.8, lineEnd + 1.6)), c));
    }

    /** Approximates spoken duration using vowel groups (Latin + Cyrillic) and trailing punctuation pauses. */
    static double speechWeight(String piece) {
        int syllables = 0, letters = 0;
        boolean inVowel = false;
        for (int i = 0; i < piece.length(); i++) {
            char ch = Character.toLowerCase(piece.charAt(i));
            if (Character.isLetterOrDigit(ch)) letters++;
            boolean vowel = isVowel(ch);
            if (vowel && !inVowel) syllables++;
            inVowel = vowel;
        }
        double w = Math.max(syllables, letters * 0.35);
        if (!piece.isEmpty()) {
            char last = piece.charAt(piece.length() - 1);
            if (last == '.' || last == '!' || last == '?' || last == '…') w += 2.2;
            else if (last == ',' || last == ';' || last == ':' || last == '—' || last == '–') w += 1.4;
        }
        return Math.max(1.0, w);
    }

    private static boolean isVowel(char c) {
        return "aeiouyаеёиоуыэюяіїє".indexOf(c) >= 0;
    }

    private static int findBreak(String text, int target) {
        int bestPunct = -1, bestPunctDist = Integer.MAX_VALUE;
        int bestSpace = -1, bestSpaceDist = Integer.MAX_VALUE;
        int min = Math.max(1, target - 12);
        int max = Math.min(text.length() - 1, target + 12);
        for (int i = min; i <= max; i++) {
            char c = text.charAt(i);
            int d = Math.abs(i - target);
            if ((c == ',' || c == ';' || c == ':' || c == '—' || c == '–') && i + 1 < text.length()) {
                int after = i + 1;
                if (after < text.length() && d < bestPunctDist) {
                    bestPunct = after;
                    bestPunctDist = d;
                }
            } else if (c == ' ' && d < bestSpaceDist) {
                bestSpace = i;
                bestSpaceDist = d;
            }
        }
        if (bestPunct > 0) return bestPunct;
        if (bestSpace > 0) return bestSpace;
        int left = text.lastIndexOf(' ', target);
        int right = text.indexOf(' ', target);
        if (left <= 0) return right > 0 ? right : target;
        if (right <= 0) return left;
        return target - left <= right - target ? left : right;
    }

    static int findChunk(Chunk[] chunks, double seconds) {
        int lo = 0, hi = chunks.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (chunks[mid].start <= seconds) lo = mid + 1;
            else hi = mid;
        }
        return lo - 1;
    }

    static float easeOutCubic(float t) {
        t = Math.clamp(t, 0f, 1f);
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
