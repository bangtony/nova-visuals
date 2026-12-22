package nova.boot;

import java.lang.invoke.CallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MutableCallSite;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The ends of the patches inside the classes of the game, see nova.visuals.Patches. Java treats an end as a constant,
 * so it costs no more than a direct call. Without a handler the game does what it would do without the patch.
 * This class stays in the game until it closes, also when a newer version of the mod brings another copy of it.
 */
public final class Live {
    private static final class End extends MutableCallSite {
        final String id;
        final MethodHandle game;
        End(String id,MethodHandle game) {
            super(game);
            this.id=id;
            this.game=game;
        }
        void bind() {
            var handler=handlers.get(id);
            setTarget(game);
            if(handler==null) return;
            try {
                var given=type().parameterList();
                int used=handler.type().parameterCount();
                setTarget(MethodHandles.dropArguments(handler,used,given.subList(used,given.size())).asType(type()));
            } catch(RuntimeException e) { System.err.println("[Nova Visuals] Cannot connect "+id+": "+e); }
        }
    }
    private static final List<WeakReference<End>> ends=new ArrayList<>();
    private static Map<String,MethodHandle> handlers=Map.of();

    private Live() {}

    private static synchronized CallSite end(String id,MethodHandle game) {
        var end=new End(id,game);
        end.bind();
        ends.add(new WeakReference<>(end));
        return end;
    }
    /** At the start of a method or next to a call. Without a handler it answers false or null. */
    public static CallSite point(MethodHandles.Lookup caller,String name,MethodType type,String id) {
        return end(id,MethodHandles.empty(type));
    }
    /** Before a method returns. The last argument is the result. */
    public static CallSite result(MethodHandles.Lookup caller,String name,MethodType type,String id) {
        int last=type.parameterCount()-1;
        var same=MethodHandles.identity(type.returnType());
        return end(id,MethodHandles.dropArguments(same,0,type.parameterList().subList(0,last)));
    }
    /** In place of a call. The leading arguments belong to the patch only. */
    public static CallSite call(MethodHandles.Lookup caller,String name,MethodType type,String id,MethodHandle original) {
        int extra=type.parameterCount()-original.type().parameterCount();
        return end(id,MethodHandles.dropArguments(original,0,type.parameterList().subList(0,extra)).asType(type));
    }

    /** Main thread. From now on these handlers answer. */
    public static synchronized void connect(Map<String,MethodHandle> next) {
        handlers=next;
        ends.removeIf(end->end.get()==null);
        var all=new ArrayList<MutableCallSite>();
        for(var end:ends) {
            var site=end.get();
            if(site==null) continue;
            site.bind();
            all.add(site);
        }
        MutableCallSite.syncAll(all.toArray(MutableCallSite[]::new));
    }
}
