package nova.visuals;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.sdl.SDL_Event;
import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

/** Standalone, with the 26.3 client and its libraries. No Minecraft instance or window. */
public final class FrameWarpTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void rotations() {
        var r=new WarpRotation();
        var p=new Matrix4f().perspective((float)Math.toRadians(70),16f/9,.05f,1024f);
        check(!r.update(p,0,0,0,.5,false,false),"idle");
        check(!r.update(p,90,0,1,.5,false,false),"pitch stop");
        check(!r.update(p,0,Double.NaN,0,.5,false,false),"bad motion");
        check(!r.update(new Matrix4f().zero(),0,1,1,.5,false,false),"singular lens");
        for (int pitch:new int[]{-83,-25,0,46,87}) {
            for (int sign:new int[]{1,-1}) {
                var lens=new Matrix4f(p).rotateZ(.03f);
                check(r.update(lens,pitch,4,2,.5,sign<0,sign<0),"motion");
                // Compare with two independent world camera orientations and a projected ray.
                var oldCamera=new Matrix4f().rotateY(1.7f).rotateX((float)Math.toRadians(-pitch));
                var newCamera=new Matrix4f().rotateY(1.7f-(float)Math.toRadians(sign*.6))
                        .rotateX((float)Math.toRadians(-pitch-sign*.3));
                var fromWorld=lens.mul(oldCamera.invert(),new Matrix4f()).mul(newCamera);
                for (float x:new float[]{-.6f,0,.45f}) {
                    var ray=new Vector3f(x,.28f,-1);
                    var before=lens.transformProject(new Vector3f(ray));
                    var expected=fromWorld.transformProject(ray);
                    var actual=r.transform.transformDirection(before.x,before.y,1,new Vector3f());
                    check(Math.abs(actual.x/actual.z-expected.x)<2e-6
                            && Math.abs(actual.y/actual.z-expected.y)<2e-6,"rotation or inversion");
                }
            }
        }
        check(r.update(p,0,10000,0,1,false,false),"flick");
        check(Math.abs(r.transform.m20()/r.transform.m22()-p.m00()*Math.tan(Math.toRadians(1.5)))<1e-6,"cap");
    }

    private static void input() {
        check(!FrameWarp.enabled,"must default to off");
        check(SDL_Init(SDL_INIT_EVENTS),"SDL events");
        try (var event=SDL_Event.calloc(); var received=SDL_Event.malloc(65)) {
            FrameWarp.projection(new Matrix4f().perspective(1f,1.5f,.05f,1024f));
            check(!FrameWarp.peek(7,false,.5,false,false),"empty queue");
            event.motion().type(SDL_EVENT_MOUSE_MOTION).windowID(7).xrel(3);
            check(SDL_PushEvent(event),"first motion");
            event.motion().windowID(8).xrel(-3);
            check(SDL_PushEvent(event),"second window");
            check(FrameWarp.peek(7,false,.5,false,false),"filter by window");
            check(!FrameWarp.peek(7,true,.5,false,false),"ignore first motion after grab");
            check(!FrameWarp.peek(8,true,.5,false,false),"other windows cannot use up the first motion");
            check(FrameWarp.peek(7,false,.5,false,false),"peek must not consume input");
            event.motion().windowID(7);
            check(SDL_PushEvent(event) && !FrameWarp.peek(7,false,.5,false,false),"cancel opposite turns");
            check(FrameWarp.peek(7,true,.5,false,false),"keep subsequent motion after grab");
            check(SDL_PeepEvents(received,SDL_GETEVENT,SDL_EVENT_MOUSE_MOTION,SDL_EVENT_MOUSE_MOTION)==3,
                    "all three events still queued");
            check(received.get(0).motion().xrel()==3 && received.get(1).motion().windowID()==8
                    && received.get(2).motion().xrel()==-3,"input order");
            for (int i=0;i<65;i++) check(SDL_PushEvent(event),"queue fill");
            check(!FrameWarp.peek(7,false,.5,false,false),"skip truncated samples");
            FrameWarp.release();
            check(SDL_PeepEvents(received,SDL_GETEVENT,SDL_EVENT_MOUSE_MOTION,SDL_EVENT_MOUSE_MOTION)==65,
                    "release leaves input alone");
        } finally {
            FrameWarp.release();
            SDL_Quit();
        }
    }

    private static void shaders() {
        long compiler=shaderc_compiler_initialize(),options=shaderc_compile_options_initialize();
        try {
            shaderc_compile_options_set_auto_bind_uniforms(options,true);
            var id=Identifier.fromNamespaceAndPath("nova_visuals","core/frame_warp");
            for (var stage:new ShaderType[]{ShaderType.VERTEX,ShaderType.FRAGMENT}) {
                String source=ShaderFiles.source(id,stage);
                int kind=stage==ShaderType.VERTEX?shaderc_vertex_shader:shaderc_fragment_shader;
                long result=shaderc_compile_into_spv(compiler,source,kind,"frame_warp","main",options);
                try {
                    check(shaderc_result_get_compilation_status(result)==shaderc_compilation_status_success,
                            shaderc_result_get_error_message(result));
                } finally { shaderc_result_release(result); }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    private static void menu() {
        int i=Menu.WARP_ROW,page=Menu.FIRST_PERSON,y=Menu.cellY(i);
        check(Menu.switchIndex(Menu.controlAt(page,Menu.switchX(i),y+Menu.SWITCH_Y))==i,"switch");
        check(Menu.controlAt(page,Menu.actionX(i)+100,y+Menu.ACTION_Y)==-1,"no unrelated dialog");
        var search=new MenuSearch();
        search.insert("репроекция",1);
        check(search.results.getFirst().page()==page && search.results.getFirst().cell()==i,"search");
    }

    public static void main(String[] args) {
        rotations();
        input();
        shaders();
        menu();
        System.out.println("Frame Warp PASS: projection, SDL queue, shaderc, menu");
    }
}
