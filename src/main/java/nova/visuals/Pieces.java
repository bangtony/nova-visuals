package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Long work that only the render thread may do and that nobody has written in steps. It stops in the middle, the game draws its frames,
 * and the next piece goes on from there. Java stops its virtual threads in the same way. Render thread only.
 */
final class Pieces {
    interface Work { void run() throws Exception; }
    private static MethodHandle create,run,done,yield;
    private static Object scope;
    /** False with a Java that is built in another way. Then the work is one piece. */
    private static final boolean able=able();
    private static boolean able() {
        try {
            Retransform.export(Object.class.getModule(),"jdk.internal.vm",Pieces.class.getModule());
            var type=Class.forName("jdk.internal.vm.Continuation");
            var kind=Class.forName("jdk.internal.vm.ContinuationScope");
            var look=MethodHandles.lookup();
            scope=look.findConstructor(kind,MethodType.methodType(void.class,String.class)).invoke("nova");
            create=look.findConstructor(type,MethodType.methodType(void.class,kind,Runnable.class)).asType(MethodType.methodType(Object.class,Object.class,Runnable.class));
            run=look.findVirtual(type,"run",MethodType.methodType(void.class)).asType(MethodType.methodType(void.class,Object.class));
            done=look.findVirtual(type,"isDone",MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class,Object.class));
            yield=look.findStatic(type,"yield",MethodType.methodType(boolean.class,kind)).asType(MethodType.methodType(boolean.class,Object.class));
            return true;
        } catch (Throwable e) {
            System.err.println("Nova Visuals does long work in one piece with this Java: "+e);
            return false;
        }
    }

    /** The one that goes on right now. */
    private static Pieces now;
    private final Runnable body;
    private Object whole;
    private Throwable problem;
    private boolean over;
    private long until;

    Pieces(Work work) {
        body=()->{
            try { work.run(); }
            catch (Throwable e) { problem=e; }
        };
    }
    /** The next piece, about so long. True when the work is done. What went wrong in it is thrown here. */
    boolean go(long nanos) throws Exception {
        if (over) return true;
        var before=now;
        now=this;
        until=System.nanoTime()+nanos;
        try {
            if (!able) {
                body.run();
                over=true;
            } else {
                if (whole==null) whole=(Object)create.invokeExact(scope,body);
                run.invokeExact(whole);
                over=(boolean)done.invokeExact(whole);
            }
        } catch (Exception | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException(e); }
        finally { now=before; }
        if (problem instanceof Exception e) throw e;
        if (problem instanceof Error e) throw e;
        return over;
    }

    /** Any thread. What the first one needs is there after this. */
    static void warm() {}
    /** Whether this very code is part of such a work. */
    static boolean here() { return now!=null && RenderSystem.isOnRenderThread(); }
    /** A place where the work may stop. */
    static void rest() { if (here() && System.nanoTime()>now.until) now.stop(); }
    private boolean stop() {
        if (!able) return false;
        try { return (boolean)yield.invokeExact(scope); }
        catch (IllegalStateException e) { return false; } // Java itself stands in between, so it cannot stop here.
        catch (Throwable e) { throw new IllegalStateException(e); }
    }
    /** Something that any thread may do goes to the background, and the work stops until it is there. */
    static <T> T aside(Supplier<T> what) {
        var me=now;
        var f=CompletableFuture.supplyAsync(what,Workers.POOL);
        while (!f.isDone()) {
            long left=me.until-System.nanoTime();
            // Mostly it is there before the time of this frame is over.
            if (left>0) try { f.get(left,TimeUnit.NANOSECONDS); }
            catch (TimeoutException e) { /* The next frame looks again. */ }
            catch (ExecutionException e) { break; }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            else if (!me.stop()) break;
        }
        try { return f.join(); }
        catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException x) throw x;
            if (e.getCause() instanceof Error x) throw x;
            throw e;
        }
    }
}
