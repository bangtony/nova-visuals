package nova.visuals;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.jni.JNINativeInterface;

/**
 * Changes the bodies of methods in loaded classes through the tool interface of Java (JVMTI), as debuggers do.
 * It gives the class as it runs now, with the changes of every mod in it.
 */
final class Retransform {
    // Numbers from the JVMTI specification.
    private static final int VERSION=0x30010000,CLASS_FILE=54,ENABLE=1,DISABLE=0,CAN_RETRANSFORM=37;
    private static final int SET_EVENT=2,ALLOCATE=46,EXPORT=95,SET_CALLBACKS=122,DISPOSE=127,ADD_CAPABILITIES=142,RETRANSFORM=152;

    private final MemorySegment env,functions;
    private final Map<String,UnaryOperator<byte[]>> changes;
    private Throwable problem;

    private Retransform(MemorySegment env,Map<String,UnaryOperator<byte[]>> changes) {
        this.env=env;
        this.changes=changes;
        functions=env.reinterpret(8).get(ADDRESS,0).reinterpret(8*160);
    }

    /** Any thread. Each function gets the bytes of its class and returns new ones, or null to leave it as it is. */
    static void run(Class<?>[] types,Map<String,UnaryOperator<byte[]>> changes) throws Throwable { with(changes,(tool,arena)->tool.apply(arena,types)); }
    /** Any thread. Lets one module use a package that another one keeps for itself. */
    static void export(Module from,String pack,Module to) throws Throwable {
        with(Map.of(),(tool,arena)->{
            long a=JNINativeInterface.NewGlobalRef(from),b=JNINativeInterface.NewGlobalRef(to);
            try { tool.need(EXPORT,MemorySegment.ofAddress(a),arena.allocateFrom(pack),MemorySegment.ofAddress(b)); }
            finally {
                JNINativeInterface.DeleteGlobalRef(a);
                JNINativeInterface.DeleteGlobalRef(b);
            }
        });
    }
    private interface Use { void use(Retransform tool,Arena arena) throws Throwable; }
    private static void with(Map<String,UnaryOperator<byte[]>> changes,Use use) throws Throwable {
        long vm;
        try(var stack=MemoryStack.stackPush()) {
            var out=stack.mallocPointer(1);
            if(JNINativeInterface.GetJavaVM(out)!=0) throw new IllegalStateException("no Java VM");
            vm=out.get(0);
        }
        try(var arena=Arena.ofConfined()) {
            var pointer=MemorySegment.ofAddress(vm);
            var out=arena.allocate(ADDRESS);
            var getEnv=pointer.reinterpret(8).get(ADDRESS,0).reinterpret(64).getAtIndex(ADDRESS,6);
            int error=(int)Linker.nativeLinker().downcallHandle(getEnv,FunctionDescriptor.of(JAVA_INT,ADDRESS,ADDRESS,JAVA_INT))
                    .invokeWithArguments(pointer,out,VERSION);
            if(error!=0) throw new IllegalStateException("no tool interface, error "+error);
            var tool=new Retransform(out.get(ADDRESS,0),changes);
            try { use.use(tool,arena); }
            finally { tool.call(DISPOSE); }
            if(tool.problem!=null) throw tool.problem;
        }
    }

    private void apply(Arena arena,Class<?>[] types) throws Throwable {
        var wanted=arena.allocate(16,8);
        wanted.set(JAVA_LONG,0,1L<<CAN_RETRANSFORM);
        need(ADD_CAPABILITIES,wanted);
        var layout=new MemoryLayout[]{ADDRESS,ADDRESS,ADDRESS,ADDRESS,ADDRESS,ADDRESS,JAVA_INT,ADDRESS,ADDRESS,ADDRESS};
        // Classes that the game loads meanwhile on other threads pass through here too. One of them can still be on its way
        // when this is over, so the entry point stays.
        var stub=Linker.nativeLinker().upcallStub(MethodHandles.lookup().bind(this,"loaded",MethodType.methodType(void.class,
                MemorySegment.class,MemorySegment.class,MemorySegment.class,MemorySegment.class,MemorySegment.class,MemorySegment.class,
                int.class,MemorySegment.class,MemorySegment.class,MemorySegment.class)),FunctionDescriptor.ofVoid(layout),Arena.global());
        // Once in advance: nothing may have to be loaded for the first real call.
        var none=MemorySegment.NULL;
        Linker.nativeLinker().downcallHandle(stub,FunctionDescriptor.ofVoid(layout))
                .invokeWithArguments(none,none,none,none,none,none,0,none,none,none);
        var callbacks=arena.allocate(8*40,8);
        callbacks.setAtIndex(ADDRESS,CLASS_FILE-50,stub);
        need(SET_CALLBACKS,callbacks,(int)callbacks.byteSize());

        var list=arena.allocate(ADDRESS,types.length);
        try {
            for(int i=0;i<types.length;i++) list.setAtIndex(ADDRESS,i,MemorySegment.ofAddress(JNINativeInterface.NewGlobalRef(types[i])));
            need(SET_EVENT,ENABLE,CLASS_FILE,none);
            try { need(RETRANSFORM,types.length,list); }
            finally { call(SET_EVENT,DISABLE,CLASS_FILE,none); }
        } finally {
            for(int i=0;i<types.length;i++) {
                long reference=list.getAtIndex(ADDRESS,i).address();
                if(reference!=0) JNINativeInterface.DeleteGlobalRef(reference);
            }
        }
    }

    /** Called by Java itself. An exception must not leave this method. */
    @SuppressWarnings("unused")
    private void loaded(MemorySegment env,MemorySegment jni,MemorySegment type,MemorySegment loader,MemorySegment name,
                        MemorySegment domain,int length,MemorySegment data,MemorySegment newLength,MemorySegment newData) {
        try {
            if(type.address()==0 || name.address()==0) return;
            var change=changes.get(name.reinterpret(1<<16).getString(0));
            if(change==null) return;
            var bytes=change.apply(data.reinterpret(length).toArray(JAVA_BYTE));
            if(bytes==null) return;
            var place=newData.reinterpret(8);
            need(ALLOCATE,(long)bytes.length,place);
            MemorySegment.copy(bytes,0,place.get(ADDRESS,0).reinterpret(bytes.length),JAVA_BYTE,0,bytes.length);
            newLength.reinterpret(4).set(JAVA_INT,0,bytes.length);
        } catch(Throwable e) { problem=e; }
    }

    private int call(int number,Object... arguments) throws Throwable {
        var layout=new MemoryLayout[arguments.length+1];
        var all=new Object[arguments.length+1];
        layout[0]=ADDRESS;
        all[0]=env;
        for(int i=0;i<arguments.length;i++) {
            all[i+1]=arguments[i];
            layout[i+1]=arguments[i] instanceof Integer?JAVA_INT:arguments[i] instanceof Long?JAVA_LONG:ADDRESS;
        }
        // One of the functions, SetEventNotificationMode, has a variable tail that stays empty.
        return (int)Linker.nativeLinker().downcallHandle(functions.getAtIndex(ADDRESS,number-1),FunctionDescriptor.of(JAVA_INT,layout))
                .invokeWithArguments(all);
    }
    private void need(int number,Object... arguments) throws Throwable {
        int error=call(number,arguments);
        if(error!=0) throw new IllegalStateException("JVMTI function "+number+" answers "+error);
    }
}
