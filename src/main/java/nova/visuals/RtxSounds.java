package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Ray-traced spatial acoustics (occlusion, material absorption, multi-bounce EFX reverb,
 * doorway diffraction/redirection, air absorption, fluid muffling, optional HRTF, and 3D ray overlay).
 */
final class RtxSounds extends Panel {
    private static final int REVERB = 0, OCCLUSION = 1, REDIRECT = 2, HRTF = 3;
    private static final int AIR = 0, FLUIDS = 1, MATERIALS = 2, RAYS = 3;

    private static final int COL_CLEAR = 0x4ADE80;
    private static final int COL_OCCLUDED = 0xFB923C;
    private static final int COL_REDIRECT = 0x38BDF8;
    private static final int VERTEX_INTS = 9; // ZoneOverlay.PIPELINE format
    private static final Vector4f WHITE = new Vector4f(1, 1, 1, 1);
    private static final Matrix4f IDENTITY = new Matrix4f();

    private final Choice quality = add(new Choice("quality", names("Low", "Medium", "High", "Ultra"), null, 2));
    private final Options core = add(new Options("core", names("Reverb", "Occlusion", "Redirect", "HRTF"),
            icons(MenuIcon.PULSE, MenuIcon.BLOCK, MenuIcon.ARC, MenuIcon.SPEAKER), true, true, true, true));
    private final Options extras = add(new Options("extras", names("Air filter", "Fluids", "Materials", "Show rays"),
            icons(MenuIcon.WIND, MenuIcon.BUBBLES, MenuIcon.CUBE, MenuIcon.EYE), true, true, true, false));
    private final Slider reverb = only(() -> core.on(REVERB),
            add(new Slider("reverb", "Reverb", "%", 0, 200, 100, 5)));
    private final Slider occlusion = only(() -> core.on(OCCLUSION),
            add(new Slider("occlusion", "Occlusion", "%", 0, 200, 100, 5)));
    private final Slider reflectivity = only(() -> core.on(REVERB) || core.on(REDIRECT),
            add(new Slider("reflectivity", "Reflectivity", "%", 0, 150, 100, 5)));
    private final Slider redirect = only(() -> core.on(REDIRECT),
            add(new Slider("redirect", "Redirect", "%", 0, 100, 80, 5)));
    private final Slider distance = add(new Slider("distance", "Distance", " m", 16, 96, 48, 4));
    private final Action test = add(new Action("Test sound", MenuIcon.ACOUSTICS, MenuIcon.SPEAKER, () -> "Play test", this::playTest));

    private int testIndex;
    private GpuBuffer rayBuffer;
    private int rayQuads;
    private int lastRayVersion = -1;
    private double lastCamX, lastCamY, lastCamZ;

    RtxSounds() {
        super("rtx_sounds", "RTX Sounds", MenuIcon.ACOUSTICS,
                "Ray-traced occlusion, room reflections, cave reverb and diffraction for every world sound.",
                "rtx sounds audio physics reverb echo occlusion ray tracing hrtf acoustics звук реверб эхо окклюзия акустика трассировка");
    }

    boolean hrtf() { return core.on(HRTF); }

    private RtxTracer.Config snapshotConfig() {
        return new RtxTracer.Config(
                quality.value,
                core.on(REVERB),
                core.on(OCCLUSION),
                core.on(REDIRECT),
                extras.on(AIR),
                extras.on(FLUIDS),
                extras.on(MATERIALS),
                extras.on(RAYS),
                reverb.value * 0.01f,
                occlusion.value * 0.01f,
                reflectivity.value * 0.01f,
                redirect.value * 0.01f,
                distance.value);
    }

    private void sync() {
        RtxAudio.syncConfig(effective(), snapshotConfig());
        if (!extras.on(RAYS)) releaseRays();
    }

    @Override void switched() {
        sync();
        if (!effective()) releaseRays();
    }

    @Override void changed() { sync(); }

    @Override void restored() { sync(); }

    @Override void loaded(java.util.Properties p) { sync(); }

    @Override void tick(Minecraft game) {
        // Keep config synchronized in case ServerPolicy toggles restriction dynamically.
        sync();
    }

    @Override void closed() {
        RtxAudio.worldClosed();
        releaseRays();
    }

    @Override void previewClosed() {
        // Live preview holds no GPU resources outside the open window.
    }

    private void playTest() {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) return;
        float yaw = (float) Math.toRadians(player.getYRot());
        double angle = yaw + switch (testIndex++ & 3) {
            case 0 -> 0.55;
            case 1 -> -0.95;
            case 2 -> Math.PI;
            default -> 1.55;
        };
        double dist = 7.5;
        double x = player.getX() - Math.sin(angle) * dist;
        double y = player.getEyeY() + ((testIndex & 1) == 0 ? 0.5 : -0.3);
        double z = player.getZ() + Math.cos(angle) * dist;
        mc.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.NOTE_BLOCK_BELL.value(),
                SoundSource.BLOCKS,
                1.6f,
                0.92f + (testIndex & 3) * 0.08f,
                RandomSource.create(),
                x, y, z));
    }

    // ---- 3D world ray debug overlay (uses ZoneOverlay.PIPELINE, zero cost when Show rays is off) ----

    @Override void draw(LevelRenderState state, RenderTarget target) {
        if (!extras.on(RAYS)) {
            releaseRays();
            return;
        }
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null) return;
        var eye = state.cameraRenderState.pos;
        int ver = RtxAudio.rayVersion();
        double movedSq = (eye.x - lastCamX) * (eye.x - lastCamX)
                + (eye.y - lastCamY) * (eye.y - lastCamY)
                + (eye.z - lastCamZ) * (eye.z - lastCamZ);
        if (ver != lastRayVersion || movedSq > 4.0) {
            lastRayVersion = ver;
            lastCamX = eye.x; lastCamY = eye.y; lastCamZ = eye.z;
            rebuildRays(eye.x, eye.y, eye.z);
        }
        if (rayBuffer == null || rayQuads == 0) return;
        EffectQuads.prepare(rayQuads * 6);
        var projSlice = RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0, 64);
        var offset = new Vector3f(0, 0, 0);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Nova RTX sound rays",
                target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(ZoneOverlay.PIPELINE));
            pass.setUniform("Projection", projSlice);
            pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms()
                    .writeTransform(RenderSystem.getModelViewMatrixCopy(), WHITE, offset, IDENTITY));
            pass.setVertexBuffer(0, rayBuffer.slice());
            EffectQuads.draw(pass, rayQuads * 6);
        }
    }

    private void rebuildRays(double camX, double camY, double camZ) {
        var env = RtxAudio.envRays();
        var src = RtxAudio.sourceRays();
        int total = env.length + src.length;
        if (total == 0) {
            rayQuads = 0;
            return;
        }
        int accent = HudSettings.style().visibleAccent() & 0xffffff;
        int[] data = new int[total * 4 * VERTEX_INTS];
        int at = 0;
        for (int pass = 0; pass < 2; pass++) {
            var list = pass == 0 ? env : src;
            for (var seg : list) {
                float x0 = (float) (seg.x0() - camX), y0 = (float) (seg.y0() - camY), z0 = (float) (seg.z0() - camZ);
                float x1 = (float) (seg.x1() - camX), y1 = (float) (seg.y1() - camY), z1 = (float) (seg.z1() - camZ);
                float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
                float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 0.04f) continue;
                // Ribbon perpendicular to both ray direction and camera view vector.
                float mx = (x0 + x1) * 0.5f, my = (y0 + y1) * 0.5f, mz = (z0 + z1) * 0.5f;
                float sx = dy * mz - dz * my;
                float sy = dz * mx - dx * mz;
                float sz = dx * my - dy * mx;
                float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
                if (sLen < 1e-4f) { sx = 0f; sy = 1f; sz = 0f; sLen = 1f; }
                float halfW = (seg.kind() == RtxTracer.RAY_BOUNCE ? 0.018f : 0.032f) / sLen;
                sx *= halfW; sy *= halfW; sz *= halfW;

                int rgb = switch (seg.kind()) {
                    case RtxTracer.RAY_DIRECT_CLEAR -> COL_CLEAR;
                    case RtxTracer.RAY_DIRECT_OCCLUDED -> COL_OCCLUDED;
                    case RtxTracer.RAY_REDIRECT -> COL_REDIRECT;
                    default -> accent;
                };
                float alpha = Math.clamp(seg.weight() * (seg.kind() == RtxTracer.RAY_BOUNCE ? 0.45f : 0.85f), 0.08f, 0.90f);
                int packedColor = ((rgb >>> 16) & 255) | (rgb & 0xff00) | ((rgb & 255) << 16) | (Math.round(alpha * 255f) << 24);
                int look = 255 | (255 << 8) | (16 << 16) | (140 << 24);

                at = putRayVertex(data, at, x0 - sx, y0 - sy, z0 - sz, packedColor, 0f, 0f, look);
                at = putRayVertex(data, at, x0 + sx, y0 + sy, z0 + sz, packedColor, 0f, 10f, look);
                at = putRayVertex(data, at, x1 + sx, y1 + sy, z1 + sz, packedColor, 10f, 10f, look);
                at = putRayVertex(data, at, x1 - sx, y1 - sy, z1 - sz, packedColor, 10f, 0f, look);
            }
        }
        int quads = at / (4 * VERTEX_INTS);
        if (quads == 0) {
            rayQuads = 0;
            return;
        }
        long bytesSize = (long) at * 4L;
        var device = RenderSystem.getDevice();
        if (rayBuffer == null || rayBuffer.size() < bytesSize) {
            if (rayBuffer != null) rayBuffer.close();
            rayBuffer = device.createBuffer(() -> "Nova RTX sound rays",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                    Math.max(bytesSize * 3 / 2 / 36 * 36, 4 * 36 * 64));
        }
        ByteBuffer buf = MemoryUtil.memAlloc((int) bytesSize);
        try {
            buf.asIntBuffer().put(data, 0, at);
            device.createCommandEncoder().writeToBuffer(rayBuffer.slice(0, bytesSize), buf);
        } finally {
            MemoryUtil.memFree(buf);
        }
        rayQuads = quads;
    }

    private static int putRayVertex(int[] d, int at, float x, float y, float z, int color, float u, float v, int look) {
        d[at++] = Float.floatToRawIntBits(x);
        d[at++] = Float.floatToRawIntBits(y);
        d[at++] = Float.floatToRawIntBits(z);
        d[at++] = color;
        d[at++] = Float.floatToRawIntBits(u);
        d[at++] = Float.floatToRawIntBits(v);
        d[at++] = Float.floatToRawIntBits(10f);
        d[at++] = Float.floatToRawIntBits(10f);
        d[at++] = look;
        return at;
    }

    private void releaseRays() {
        if (rayBuffer != null) {
            rayBuffer.close();
            rayBuffer = null;
        }
        rayQuads = 0;
        lastRayVersion = -1;
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ACOUSTICS; }

    private final HudSpace.Spot ear=new HudSpace.Spot(),note=new HudSpace.Spot(),wall=new HudSpace.Spot(),
            nearEdge=new HudSpace.Spot(),farEdge=new HudSpace.Spot();

    /** Project only the useful paths into the same camera as the player and the note block. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (opacity<=.01 || !MiniWorld.place(17.88,8.52,20.5,1,ear)
                || !MiniWorld.place(25.5,7.86,20.5,1,note)
                || !MiniWorld.place(22,8.16,20.5,1,wall)
                || !MiniWorld.place(22,8.14,21.8,1,nearEdge)
                || !MiniWorld.place(21,8.22,21.8,1,farEdge)) return;
        int y=Menu.STAGE_Y,accent=style.visibleAccent()&0xffffff;
        var pose=new Matrix3x2f(g.pose());
        var geom=new LineBatch(pose,new ScreenRectangle(32,y,MiniWorld.W,STAGE_H).transformMaxBounds(pose),opacity);
        float phase=(float)((System.nanoTime()*1e-9*.64)%1);
        boolean blocked=core.on(OCCLUSION) && occlusion.value>0;
        float reach=blocked?Math.clamp(1-occlusion.value*.007f,.08f,1f):1;
        float wet=core.on(REVERB)?Math.min(1,reverb.value*.008f*reflectivity.value*.01f):0;
        int color=blocked?COL_OCCLUDED:COL_CLEAR;
        // Wave fronts fade out towards the listener. The return at the stone face stays on the source side.
        for (int i=0;i<3;i++) {
            float u=(phase+i/3f)%1;
            geom.ring(note.x,note.y,9+u*51,3.8f-u*2,accent,(1-u)*.95f,40,36,y+4,724,y+STAGE_H-4);
        }
        if (blocked) {
            geom.beam(note.x,note.y,wall.x,wall.y,color,.85f);
            geom.beam(wall.x,wall.y,ear.x,ear.y,color,reach*.65f);
            if (wet>.01f) {
                float u=(phase+.52f)%1;
                geom.arc(wall.x,wall.y,8+u*56,accent,wet*(1-u));
            }
            if (core.on(REDIRECT) && redirect.value>0 && reflectivity.value>0) {
                float mix=redirect.value*.01f;
                geom.beam(note.x,note.y,nearEdge.x,nearEdge.y,COL_REDIRECT,mix);
                geom.beam(nearEdge.x,nearEdge.y,farEdge.x,farEdge.y,COL_REDIRECT,mix);
                geom.beam(farEdge.x,farEdge.y,ear.x,ear.y,COL_REDIRECT,mix);
                if (phase<.45f) geom.pulse(note,nearEdge,phase/.45f,COL_REDIRECT,mix);
                else if (phase<.58f) geom.pulse(nearEdge,farEdge,(phase-.45f)/.13f,COL_REDIRECT,mix);
                else geom.pulse(farEdge,ear,(phase-.58f)/.42f,COL_REDIRECT,mix);
            }
        } else geom.beam(note.x,note.y,ear.x,ear.y,color,.88f);
        geom.pulse(note,ear,phase,color,phase<.46f?1:reach);
        if (core.on(HRTF)) geom.arc(ear.x-9,ear.y,15,COL_REDIRECT,.9f);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(geom);
    }

    /** Lightweight untextured 2D quad batch using RenderPipelines.GUI for crisp diagonal rays in the preview stage. */
    private static final class LineBatch implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final ScreenRectangle bounds;
        private final double opacity;
        private float[] pts = new float[256 * 8];
        private int[] cols = new int[256];
        private int count;

        LineBatch(Matrix3x2f pose, ScreenRectangle bounds, double opacity) {
            this.pose = pose;
            this.bounds = bounds;
            this.opacity = opacity;
        }

        private void push(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int rgb, float alpha) {
            int a = Math.round(255f * (float) Math.clamp(alpha * opacity, 0, 1));
            if (a <= 1) return;
            if (count == cols.length) {
                pts = java.util.Arrays.copyOf(pts, pts.length * 2);
                cols = java.util.Arrays.copyOf(cols, cols.length * 2);
            }
            int at = count * 8;
            pts[at] = x0; pts[at + 1] = y0;
            pts[at + 2] = x1; pts[at + 3] = y1;
            pts[at + 4] = x2; pts[at + 5] = y2;
            pts[at + 6] = x3; pts[at + 7] = y3;
            cols[count++] = (a << 24) | (rgb & 0xffffff);
        }

        void rect(float x0, float y0, float x1, float y1, int rgb, float alpha) {
            push(x0, y0, x0, y1, x1, y1, x1, y0, rgb, alpha);
        }

        void line(float x0, float y0, float x1, float y1, float width, int rgb, float alpha) {
            float dx = x1 - x0, dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 0.01f) return;
            float h = width * 0.5f / len;
            float nx = -dy * h, ny = dx * h;
            push(x0 - nx, y0 - ny, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, rgb, alpha);
        }

        void beam(float ax,float ay,float bx,float by,int color,float alpha) {
            line(ax,ay,bx,by,7,0x10121b,alpha*.44f);
            line(ax,ay,bx,by,3.4f,color,alpha);
        }

        void pulse(HudSpace.Spot a,HudSpace.Spot b,float t,int color,float alpha) {
            float x=a.x+(b.x-a.x)*t,y=a.y+(b.y-a.y)*t;
            ring(x,y,5,5,color,alpha,16,32,Menu.STAGE_Y,728,Menu.STAGE_Y+STAGE_H);
            rect(x-3,y-3,x+3,y+3,0xffffff,alpha);
        }

        void arc(float x,float y,float radius,int color,float alpha) {
            float px=x+radius*(float)Math.cos(-.85),py=y+radius*(float)Math.sin(-.85);
            for (int i=1;i<=16;i++) {
                double angle=-.85+i*1.7/16;
                float nx=x+radius*(float)Math.cos(angle),ny=y+radius*(float)Math.sin(angle);
                line(px,py,nx,ny,3.6f,color,alpha);
                px=nx; py=ny;
            }
        }

        void ring(float cx, float cy, float r, float w, int rgb, float alpha, int segs,
                  float minX, float minY, float maxX, float maxY) {
            float px = cx + r, py = cy;
            for (int i = 1; i <= segs; i++) {
                double ang = (Math.TAU * i) / segs;
                float nx = cx + (float) Math.cos(ang) * r;
                float ny = cy + (float) Math.sin(ang) * r;
                if (px >= minX && px <= maxX && py >= minY && py <= maxY
                        && nx >= minX && nx <= maxX && ny >= minY && ny <= maxY) {
                    line(px, py, nx, ny, w, rgb, alpha);
                }
                px = nx; py = ny;
            }
        }

        @Override public com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public ScreenRectangle bounds() { return bounds; }

        @Override public void buildVertices(VertexConsumer out) {
            for (int i = 0; i < count; i++) {
                int at = i * 8, c = cols[i];
                out.addVertexWith2DPose(pose, pts[at], pts[at + 1]).setColor(c);
                out.addVertexWith2DPose(pose, pts[at + 2], pts[at + 3]).setColor(c);
                out.addVertexWith2DPose(pose, pts[at + 4], pts[at + 5]).setColor(c);
                out.addVertexWith2DPose(pose, pts[at + 6], pts[at + 7]).setColor(c);
            }
        }
    }
}
