package nova.visuals;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLSystem;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_WindowsMessageHook;
import org.lwjgl.system.MemoryUtil;

/**
 * Some launchers start the game as administrator. Windows then does not let the Explorer, which has fewer rights, drag a file onto it, and
 * shows a sign that it is forbidden. The older way of handing over files still works when the window asks for it, so it asks as long as the
 * menu of the mod is open. Everywhere else the game takes the files itself. Render thread only.
 */
final class FileDoor {
    private static final ValueLayout.OfInt INT=ValueLayout.JAVA_INT;
    private static final ValueLayout.OfLong LONG=ValueLayout.JAVA_LONG;
    /** The files, the text of another program, and the memory in which Windows carries the names. */
    private static final int FILES=0x233,TEXT=0x4a,CARRIED=0x49,ALLOW=1,REFUSE=2;

    /** What of Windows is needed. Made in the background. */
    private record Windows(MethodHandle allow,MethodHandle accept,MethodHandle query,MethodHandle finish,MethodHandle front,MethodHandle key,MethodHandle cursor,
                           MethodHandle under,MethodHandle inside,MemorySegment point) {}
    private static CompletableFuture<Windows> asked;
    private static Windows windows;
    private static long window;
    private static SDL_WindowsMessageHook hook;
    private static boolean open,shown;

    private static MethodHandle of(SymbolLookup from,String name,MemoryLayout result,MemoryLayout... given) {
        return Linker.nativeLinker().downcallHandle(from.findOrThrow(name),result==null?FunctionDescriptor.ofVoid(given):FunctionDescriptor.of(result,given));
    }
    /** Null when the game has no more rights than the Explorer. */
    private static Windows look() {
        if (!System.getProperty("os.name","").toLowerCase(Locale.ROOT).startsWith("windows")) return null;
        try (var arena=Arena.ofConfined()) {
            var kernel=SymbolLookup.libraryLookup("kernel32",Arena.global());
            var rights=SymbolLookup.libraryLookup("advapi32",Arena.global());
            var token=arena.allocate(LONG);
            var answer=arena.allocate(INT);
            long self=(long)of(kernel,"GetCurrentProcess",LONG).invokeExact();
            if ((int)of(rights,"OpenProcessToken",INT,LONG,INT,ValueLayout.ADDRESS).invokeExact(self,8,token)==0) return null;
            long mine=token.get(LONG,0);
            // 20 asks whether it runs as administrator.
            int known=(int)of(rights,"GetTokenInformation",INT,LONG,INT,ValueLayout.ADDRESS,INT,ValueLayout.ADDRESS).invokeExact(mine,20,answer,4,arena.allocate(INT));
            int closed=(int)of(kernel,"CloseHandle",INT,LONG).invokeExact(mine);
            return known==0 || answer.get(INT,0)==0?null:windows();
        } catch (Throwable e) {
            System.err.println("Nova Visuals could not ask Windows about its rights: "+e);
            return null;
        }
    }
    private static Windows windows() {
        var user=SymbolLookup.libraryLookup("user32",Arena.global());
        var shell=SymbolLookup.libraryLookup("shell32",Arena.global());
        return new Windows(of(user,"ChangeWindowMessageFilterEx",INT,LONG,INT,INT,LONG),of(shell,"DragAcceptFiles",null,LONG,INT),
                of(shell,"DragQueryFileW",INT,LONG,INT,ValueLayout.ADDRESS,INT),of(shell,"DragFinish",null,LONG),of(user,"GetForegroundWindow",LONG),
                of(user,"GetAsyncKeyState",ValueLayout.JAVA_SHORT,INT),of(user,"GetCursorPos",INT,ValueLayout.ADDRESS),of(user,"WindowFromPoint",LONG,LONG),
                of(user,"ScreenToClient",INT,LONG,ValueLayout.ADDRESS),Arena.ofAuto().allocate(LONG));
    }

    /** Every frame. */
    static void frame() {
        var game=Minecraft.getInstance();
        boolean menu=game.gui.screen() instanceof NovaScreen;
        if (!menu && !open) return;
        if (asked==null) asked=CompletableFuture.supplyAsync(FileDoor::look,Workers.POOL);
        if (!asked.isDone()) return;
        windows=asked.join();
        if (windows==null) return;
        try {
            if (menu!=open) {
                if (menu) open(game);
                else close();
            }
            if (open) over();
        } catch (Throwable e) {
            System.err.println("Nova Visuals could not take files from the Explorer: "+e);
            // Nobody tries it again in this game.
            close();
            asked=CompletableFuture.completedFuture(null);
        }
    }
    private static void allow(int how) throws Throwable {
        for (int message:new int[]{FILES,TEXT,CARRIED}) { int done=(int)windows.allow.invokeExact(window,message,how,0L); }
    }
    private static void open(Minecraft game) throws Throwable {
        window=SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(game.getWindow().handle()),SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER,0L);
        if (window==0) throw new IllegalStateException("no window");
        open=true;
        // As long as the game itself listens in the new way, Windows does not even try the older one.
        SDLEvents.SDL_SetEventEnabled(SDLEvents.SDL_EVENT_DROP_FILE,false);
        SDLEvents.SDL_SetEventEnabled(SDLEvents.SDL_EVENT_DROP_TEXT,false);
        hook=SDL_WindowsMessageHook.create((user,message)->{
            // The window, then the kind, then what comes with it.
            if (MemoryUtil.memGetAddress(message)!=window || MemoryUtil.memGetInt(message+8)!=FILES) return true;
            take(MemoryUtil.memGetAddress(message+16));
            return false;
        });
        SDLSystem.SDL_SetWindowsMessageHook(hook,0L);
        allow(ALLOW);
        windows.accept.invokeExact(window,1);
    }
    private static void take(long files) {
        var all=new ArrayList<Path>();
        try (var arena=Arena.ofConfined()) {
            int count=(int)windows.query.invokeExact(files,-1,MemorySegment.NULL,0);
            for (int i=0;i<count;i++) {
                int length=(int)windows.query.invokeExact(files,i,MemorySegment.NULL,0);
                var name=arena.allocate(2L*length+2,2);
                int read=(int)windows.query.invokeExact(files,i,name,length+1);
                try { all.add(Path.of(new String(name.toArray(ValueLayout.JAVA_CHAR),0,read))); }
                catch (InvalidPathException e) { /* The others can still be read. */ }
            }
            windows.finish.invokeExact(files);
        } catch (Throwable e) { System.err.println("Nova Visuals could not take the files: "+e); }
        var game=Minecraft.getInstance();
        if (!all.isEmpty()) game.schedule(()->{ if (game.gui.screen()!=null) game.gui.screen().onFilesDrop(List.copyOf(all)); });
    }
    /** The older way says nothing before the files fall. A held button that did not begin in this window is the best sign for them. */
    private static void over() throws Throwable {
        double[] at=null;
        if ((long)windows.front.invokeExact()!=window && ((short)windows.key.invokeExact(1)&0x8000)!=0 && (int)windows.cursor.invokeExact(windows.point)!=0
                && (long)windows.under.invokeExact(windows.point.get(LONG,0))==window && (int)windows.inside.invokeExact(window,windows.point)!=0)
            at=new double[]{windows.point.get(INT,0),windows.point.get(INT,4)};
        if (at!=null || shown) ShaderLab.hovering=at;
        shown=at!=null;
    }

    /** The game takes files in its own way again. */
    static void close() {
        if (!open) return;
        open=false;
        if (shown) ShaderLab.hovering=null;
        shown=false;
        SDLSystem.SDL_SetWindowsMessageHook(null,0L);
        if (hook!=null) hook.free();
        hook=null;
        try {
            windows.accept.invokeExact(window,0);
            allow(REFUSE);
        } catch (Throwable e) { System.err.println("Nova Visuals could not give the files back to the game: "+e); }
        SDLEvents.SDL_SetEventEnabled(SDLEvents.SDL_EVENT_DROP_FILE,true);
        SDLEvents.SDL_SetEventEnabled(SDLEvents.SDL_EVENT_DROP_TEXT,true);
    }
}
