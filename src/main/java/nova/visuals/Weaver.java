package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import nova.boot.Boot;
import nova.boot.Live;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Puts the methods of Patches into the running classes of the game. Only bodies change, which Java allows at any time. */
final class Weaver {
    private static final String LIVE="nova/boot/Live";
    private record Place(Patch patch,Method method,String id) {}
    private static Map<String,MethodHandle> handlers=Map.of();

    private Weaver() {}

    /** Background thread. The new places answer like the game itself until connect. */
    static synchronized void weave(Class<?> source,boolean starting) {
        try {
            live();
            var places=new HashMap<Class<?>,List<Place>>();
            var found=new HashMap<String,MethodHandle>();
            var methods=new ArrayList<>(List.of(source.getDeclaredMethods()));
            if(source==Patches.class) Collections.addAll(methods,LoadingSteps.class.getDeclaredMethods());
            // A game that has got this version without a restart has no Iris and no Sodium yet.
            if(source==Patches.class && WorldShader.present()) Collections.addAll(methods,IrisPatches.class.getDeclaredMethods());
            if(source==Patches.class && Guests.sodium()) Collections.addAll(methods,SodiumPatches.class.getDeclaredMethods());
            for(var method:methods) {
                var patch=method.getAnnotation(Patch.class);
                if(patch==null) continue;
                try {
                    method.setAccessible(true);
                    var id=patch.in()+"."+patch.method()+" "+patch.at()+" "+patch.call()+" "+patch.index()+" "
                            +method.getName()+Type.getMethodDescriptor(method);
                    found.put(id,MethodHandles.lookup().unreflect(method));
                    var target=Class.forName(patch.in(),false,Boot.class.getClassLoader());
                    places.computeIfAbsent(target,c->new ArrayList<>()).add(new Place(patch,method,id));
                } catch(ReflectiveOperationException | LinkageError e) { report(method.getName(),e); }
            }
            handlers=Map.copyOf(found);
            // Java compiles everything anew after the very first change of a class. While the game starts nobody notices,
            // and later updates change only what they touch.
            if(places.isEmpty()) {
                if(!starting) return;
                places.put(Live.class,List.of());
            }
            var bytes=new HashMap<String,java.util.function.UnaryOperator<byte[]>>();
            places.forEach((type,list)->bytes.put(Type.getInternalName(type),old->weave(old,list)));
            Retransform.run(places.keySet().toArray(Class[]::new),bytes);
        } catch(Throwable e) { report("the patches",e); }
    }
    /** Main thread. The version that calls this answers from now on. */
    static void connect() {
        try { Live.connect(handlers); }
        catch(LinkageError e) { report("the patches",e); }
    }
    private static void report(String what,Throwable e) { System.err.println("[Nova Visuals] Cannot connect "+what+": "+e); }

    /** A game that started with an older version does not have this class yet. */
    private static void live() throws Exception {
        try { Class.forName("nova.boot.Live",true,Boot.class.getClassLoader()); }
        catch(ClassNotFoundException missing) {
            // Java looks for the inner class while it checks the outer one, so that one goes first.
            for(var part:new String[]{"$End",""})
                try(var in=Weaver.class.getClassLoader().getResourceAsStream(LIVE+part+".class")) { define(in.readAllBytes()); }
        }
    }
    private static void define(byte[] bytes) throws IllegalAccessException {
        MethodHandles.privateLookupIn(Boot.class,MethodHandles.lookup()).defineClass(bytes);
    }

    static byte[] weave(byte[] bytes,List<Place> places) {
        if(places.isEmpty()) return null;
        var reader=new ClassReader(bytes);
        var type=new ClassNode();
        reader.accept(type,0);
        boolean changed=false;
        for(var place:places) {
            int count=0;
            try {
                for(var method:type.methods) if(matches(place.patch.method(),method.name,method.desc)) count+=weave(type,method,place);
                if(count==0 && place.patch.maybe()) continue;
                if(count==0) throw new IllegalStateException("no such place in "+place.patch.in()+"."+place.patch.method());
                changed=true;
            } catch(RuntimeException e) { report(place.method.getName(),e); }
        }
        if(!changed) return null;
        var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return writer.toByteArray();
    }
    private static boolean matches(String wanted,String name,String desc) { return wanted.equals(name) || wanted.equals(name+desc); }

    /** Everything is checked before the first instruction changes. */
    private static int weave(ClassNode type,MethodNode method,Place place) {
        var patch=place.patch;
        boolean fixed=(method.access&Opcodes.ACC_STATIC)!=0;
        if((method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0) return 0;
        var self=fixed?new Type[0]:new Type[]{Type.getObjectType(type.name)};
        var result=Type.getReturnType(method.desc);
        var answer=Type.getReturnType(place.method);
        switch(patch.at()) {
            case HEAD -> {
                if(method.name.equals("<init>")) throw new IllegalStateException("a constructor has no HEAD");
                boolean skips=answer.getSort()==Type.BOOLEAN,replaces=answer.getSort()==Type.OBJECT;
                if(skips && result.getSort()!=Type.VOID || replaces && result.getSort()==Type.VOID || !skips && !replaces && answer.getSort()!=Type.VOID)
                    throw new IllegalStateException("wrong result "+answer.getClassName());
                var given=join(self,Type.getArgumentTypes(method.desc));
                check(place,given);
                var code=new InsnList();
                int slot=0;
                for(var argument:given) {
                    code.add(new VarInsnNode(argument.getOpcode(Opcodes.ILOAD),slot));
                    slot+=argument.getSize();
                }
                code.add(end("point",answer,given,place.id));
                if(skips || replaces) {
                    var go=new LabelNode();
                    if(skips) {
                        code.add(new JumpInsnNode(Opcodes.IFEQ,go));
                        code.add(new InsnNode(Opcodes.RETURN));
                    } else {
                        int spare=method.maxLocals;
                        code.add(new VarInsnNode(Opcodes.ASTORE,spare));
                        code.add(new VarInsnNode(Opcodes.ALOAD,spare));
                        code.add(new JumpInsnNode(Opcodes.IFNULL,go));
                        code.add(new VarInsnNode(Opcodes.ALOAD,spare));
                        unbox(code,result);
                        code.add(new InsnNode(result.getOpcode(Opcodes.IRETURN)));
                        method.maxLocals++;
                    }
                    code.add(go);
                    // The state of the start of the method. Java allows one record for a place.
                    if(!framed(method.instructions.getFirst())) code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
                }
                method.instructions.insert(code);
                return 1;
            }
            case RETURN -> {
                boolean changes=answer.getSort()!=Type.VOID;
                if(changes && !answer.equals(result)) throw new IllegalStateException("wrong result "+answer.getClassName());
                boolean value=result.getSort()!=Type.VOID;
                var given=value?join(self,result):self;
                check(place,given);
                int count=0;
                for(var node:method.instructions.toArray()) {
                    if(node.getOpcode()<Opcodes.IRETURN || node.getOpcode()>Opcodes.RETURN) continue;
                    var code=new InsnList();
                    if(value) {
                        // this goes below the result, through a spare variable.
                        int spare=method.maxLocals;
                        code.add(new VarInsnNode(result.getOpcode(Opcodes.ISTORE),spare));
                        if(!fixed) code.add(new VarInsnNode(Opcodes.ALOAD,0));
                        code.add(new VarInsnNode(result.getOpcode(Opcodes.ILOAD),spare));
                        code.add(end(changes?"result":"point",changes?result:Type.VOID_TYPE,given,place.id));
                        if(!changes) code.add(new VarInsnNode(result.getOpcode(Opcodes.ILOAD),spare));
                    } else {
                        if(!fixed) code.add(new VarInsnNode(Opcodes.ALOAD,0));
                        code.add(end("point",Type.VOID_TYPE,given,place.id));
                    }
                    method.instructions.insertBefore(node,code);
                    count++;
                }
                if(value) method.maxLocals+=2;
                return count;
            }
            default -> {
                int count=0,number=0;
                for(var node:method.instructions.toArray()) {
                    if(!(node instanceof MethodInsnNode call) || !calls(patch.call(),call)) continue;
                    if(patch.index()>=0 && patch.index()!=number++) continue;
                    if(patch.at()!=Patch.At.REPLACE) {
                        if(answer.getSort()!=Type.VOID) throw new IllegalStateException("wrong result "+answer.getClassName());
                        check(place,self);
                        var code=new InsnList();
                        if(!fixed) code.add(new VarInsnNode(Opcodes.ALOAD,0));
                        code.add(end("point",Type.VOID_TYPE,self,place.id));
                        if(patch.at()==Patch.At.BEFORE) method.instructions.insertBefore(call,code);
                        else method.instructions.insert(call,code);
                    } else {
                        replace(method,call,self,fixed,place,answer);
                    }
                    count++;
                }
                return count;
            }
        }
    }
    private static void replace(MethodNode method,MethodInsnNode call,Type[] self,boolean fixed,Place place,Type answer) {
        if(call.getOpcode()==Opcodes.INVOKESPECIAL) throw new IllegalStateException("super and constructors cannot be replaced");
        if(!answer.equals(Type.getReturnType(call.desc))) throw new IllegalStateException("wrong result "+answer.getClassName());
        var taken=call.getOpcode()==Opcodes.INVOKESTATIC?Type.getArgumentTypes(call.desc)
                :join(new Type[]{Type.getObjectType(call.owner)},Type.getArgumentTypes(call.desc));
        var given=join(self,taken);
        check(place,given);
        var code=new InsnList();
        // The arguments are on the stack already. this has to go below them.
        if(!fixed) {
            int spare=method.maxLocals;
            var slots=new int[taken.length];
            for(int i=0;i<taken.length;i++) {
                slots[i]=spare;
                spare+=taken[i].getSize();
            }
            for(int i=taken.length-1;i>=0;i--) code.add(new VarInsnNode(taken[i].getOpcode(Opcodes.ISTORE),slots[i]));
            code.add(new VarInsnNode(Opcodes.ALOAD,0));
            for(int i=0;i<taken.length;i++) code.add(new VarInsnNode(taken[i].getOpcode(Opcodes.ILOAD),slots[i]));
            method.maxLocals=spare;
        }
        int tag=switch(call.getOpcode()) {
            case Opcodes.INVOKESTATIC -> Opcodes.H_INVOKESTATIC;
            case Opcodes.INVOKEINTERFACE -> Opcodes.H_INVOKEINTERFACE;
            default -> Opcodes.H_INVOKEVIRTUAL;
        };
        code.add(new InvokeDynamicInsnNode("nova",Type.getMethodDescriptor(answer,given),bootstrap("call","Ljava/lang/invoke/MethodHandle;"),
                place.id,new Handle(tag,call.owner,call.name,call.desc,call.itf)));
        method.instructions.insertBefore(call,code);
        method.instructions.remove(call);
    }
    private static boolean calls(String wanted,MethodInsnNode call) {
        var owner=call.owner.replace('/','.')+".";
        return wanted.startsWith(owner) && matches(wanted.substring(owner.length()),call.name,call.desc);
    }
    private static boolean framed(AbstractInsnNode node) {
        for(;node!=null && node.getOpcode()<0;node=node.getNext()) if(node instanceof FrameNode) return true;
        return false;
    }
    /** The handler takes the first of the given arguments, or all of them, as exactly these types or a parent of them. */
    private static void check(Place place,Type[] given) {
        var taken=place.method.getParameterTypes();
        if(taken.length>given.length) throw new IllegalStateException("takes "+taken.length+" of "+given.length+" arguments");
        for(int i=0;i<taken.length;i++) {
            boolean plain=given[i].getSort()<Type.ARRAY;
            if(plain!=taken[i].isPrimitive() || plain && !Type.getType(taken[i]).equals(given[i]))
                throw new IllegalStateException("argument "+i+" is "+given[i].getClassName());
        }
    }
    private static Type[] join(Type[] a,Type... b) {
        var all=java.util.Arrays.copyOf(a,a.length+b.length);
        System.arraycopy(b,0,all,a.length,b.length);
        return all;
    }
    private static InvokeDynamicInsnNode end(String kind,Type answer,Type[] given,String id) {
        return new InvokeDynamicInsnNode("nova",Type.getMethodDescriptor(answer,given),bootstrap(kind,""),id);
    }
    private static Handle bootstrap(String kind,String more) {
        return new Handle(Opcodes.H_INVOKESTATIC,LIVE,kind,"(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;"
                +"Ljava/lang/invoke/MethodType;Ljava/lang/String;"+more+")Ljava/lang/invoke/CallSite;",false);
    }
    private static void unbox(InsnList code,Type type) {
        var box=switch(type.getSort()) {
            case Type.BOOLEAN -> "java/lang/Boolean";
            case Type.CHAR -> "java/lang/Character";
            case Type.BYTE,Type.SHORT,Type.INT,Type.FLOAT,Type.LONG,Type.DOUBLE -> "java/lang/Number";
            default -> null;
        };
        code.add(new TypeInsnNode(Opcodes.CHECKCAST,box!=null?box:type.getInternalName()));
        if(box!=null) code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,box,type.getClassName()+"Value","()"+type.getDescriptor(),false));
    }
}
