package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_MouseMotionEvent;
import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLInit.SDL_IsMainThread;
import static org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyboardFocus;
import static org.lwjgl.sdl.SDLMouse.SDL_GetWindowRelativeMouseMode;
import static org.lwjgl.sdl.SDLVideo.SDL_GetWindowID;

/** Late rotation only. No changes to the player, input delivery, frame pacing or presentation. */
final class FrameWarp {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/frame_warp");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/frame_warp"))
        .withVertexShader(SHADER).withFragmentShader(SHADER)
        .withBindGroupLayout(BindGroupLayout.builder()
            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
            .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER).build())
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withColorTargetState(ColorTargetState.DEFAULT).build();

    static boolean enabled;
    private static final Matrix4f projection=new Matrix4f();
    private static final WarpRotation rotation=new WarpRotation();
    private static boolean projected,ready,failed;
    private static float pitch;
    private static SDL_Event.Buffer events;
    private static GpuTexture scene;
    private static GpuTextureView view;
    private static long draws;

    private FrameWarp() {}

    // Loaded only on the enabled path. Read the game's flag without clearing it.
    private static final class MouseState {
        static final VarHandle IGNORE_FIRST;
        static {
            try {
                IGNORE_FIRST=MethodHandles.privateLookupIn(MouseHandler.class,MethodHandles.lookup())
                        .findVarHandle(MouseHandler.class,"ignoreFirstMove",boolean.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    static void projection(Matrix4f matrix) {
        projection.set(matrix);
        projected=true;
    }

    static void begin(CameraRenderState camera) {
        ready=projected && camera.initialized && camera.isFirstPerson && !camera.isPanoramicMode
                && !camera.isFrustumCaptured;
        projected=false;
        pitch=camera.xRot;
    }

    static void finish() {
        if (!ready || failed) return;
        ready=false;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.getCameraEntity()!=mc.player
                || mc.gui.screen()!=null || mc.gui.overlay()!=null || mc.isPaused() || !mc.isWindowActive()
                || !mc.mouseHandler.isMouseGrabbed() || mc.options.smoothCamera || mc.player.isScoping()
                || !mc.player.isAlive() || mc.player.isSleeping() || mc.player.isPassenger()) return;
        try {
            if (!SDL_IsMainThread()) return;
            long window=mc.getWindow().handle();
            if (window==0 || !SDL_GetWindowRelativeMouseMode(window)) return;
            // SDL_PollEvent at the beginning of the next frame still receives all these events.
            SDL_PumpEvents();
            if (SDL_GetKeyboardFocus()!=window) return;
            var options=mc.options;
            if (peek(SDL_GetWindowID(window),(boolean)MouseState.IGNORE_FIRST.get(mc.mouseHandler),options.sensitivity().get(),
                    options.invertMouseX().get(),options.invertMouseY().get())) {
                draw(mc.gameRenderer.mainRenderTarget());
            }
        } catch (RuntimeException | LinkageError error) {
            release();
            failed=true;
            System.err.println("[Nova Visuals] Frame Warp suspended until toggled again: "+error);
        }
    }

    static boolean peek(int window,boolean ignoreFirst,double sensitivity,boolean invertX,boolean invertY) {
        if (events==null) events=SDL_Event.malloc(64);
        int count=SDL_PeepEvents(events,SDL_PEEKEVENT,SDL_EVENT_MOUSE_MOTION,SDL_EVENT_MOUSE_MOTION);
        // A truncated queue could predict a turn in the wrong direction.
        if (count<=0 || count==events.capacity() || window==0) return false;
        double dx=0,dy=0;
        for (int i=0;i<count;i++) {
            long motion=events.address(i)+SDL_Event.MOTION;
            if (SDL_MouseMotionEvent.nwindowID(motion)!=window) continue;
            // MouseHandler.onMove discards exactly one matching event after a grab.
            if (ignoreFirst) { ignoreFirst=false; continue; }
            dx+=SDL_MouseMotionEvent.nxrel(motion);
            dy+=SDL_MouseMotionEvent.nyrel(motion);
        }
        return rotation.update(projection,pitch,dx,dy,sensitivity,invertX,invertY);
    }

    private static void draw(RenderTarget target) {
        var source=target.getColorTexture();
        if (source==null || source.getFormat()!=ColorTargetState.DEFAULT.format()
                || (source.usage() & GpuTexture.USAGE_COPY_SRC)==0) return;
        var device=RenderSystem.getDevice();
        int w=source.getWidth(0),h=source.getHeight(0);
        if (w<2 || h<2 || Math.max(w,h)>device.getDeviceInfo().limits().maxTextureSize()) return;
        if (scene==null || scene.getWidth(0)!=w || scene.getHeight(0)!=h) {
            closeScene();
            scene=device.createTexture("Nova Frame Warp",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    source.getFormat(),w,h,1,1);
            view=device.createTextureView(scene);
        }
        var encoder=device.createCommandEncoder();
        encoder.copyTextureToTexture(source,scene,0,0,0,0,0,w,h);
        var transform=RenderSystem.getDynamicUniforms().writeTransform(rotation.transform);
        try (var pass=encoder.createRenderPass(()->"Nova Frame Warp",target.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("DynamicTransforms",transform);
            pass.setUniform("Scene",view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
        draws++;
    }

    private static void closeScene() {
        if (view!=null) view.close();
        if (scene!=null) scene.close();
        view=null;
        scene=null;
    }

    static void release() {
        projected=ready=failed=false;
        if (events!=null) events.free();
        events=null;
        closeScene();
    }
}
