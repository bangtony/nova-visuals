package nova.visuals;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import java.nio.charset.StandardCharsets;

/**
 * A small program of its own. GlHands starts it beside the game, sends it the code of programs for the graphics card and gets them back
 * finished. The driver stops the pictures of a whole process while it makes a program, so the game does not make them itself.
 * It uses nothing of the mod or of the game, and it ends when the game does. One file, because GlHands copies only this one.
 */
public final class GlMaker {
    private static final Arena ALL=Arena.global();
    private static final Linker LINKER=Linker.nativeLinker();
    private static MemorySegment find;

    private GlMaker() {}

    public static void main(String[] given) throws Throwable {
        var in=new DataInputStream(new BufferedInputStream(new FileInputStream(FileDescriptor.in),1<<16));
        var out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out),1<<16));
        out.writeUTF(connect(Integer.parseInt(given[0]),Integer.parseInt(given[1]),Integer.parseInt(given[2])));
        out.flush();
        try { while (make(in,out)) out.flush(); }
        catch (EOFException e) { /* The game has ended. */ }
        Runtime.getRuntime().halt(0);
    }

    /** Windows gives a connection to the graphics card only to a window. This one is never seen. The flags are those of the game, so that both are of one kind. */
    private static String connect(int major,int minor,int flags) throws Throwable {
        var kernel=SymbolLookup.libraryLookup("kernel32",ALL);
        // The game comes first.
        var self=(MemorySegment)call(kernel,"GetCurrentProcess",ADDRESS);
        call(kernel,"SetPriorityClass",JAVA_INT,self,0x4000);
        var user=SymbolLookup.libraryLookup("user32",ALL);
        var gdi=SymbolLookup.libraryLookup("gdi32",ALL);
        var gl=SymbolLookup.libraryLookup("opengl32",ALL);
        var none=MemorySegment.NULL;
        var window=(MemorySegment)call(user,"CreateWindowExW",ADDRESS,0,wide("STATIC"),wide("Nova"),0,0,0,1,1,MemorySegment.ofAddress(-3),none,none,none);
        var paper=(MemorySegment)call(user,"GetDC",ADDRESS,window);
        var pixels=ALL.allocate(40);
        pixels.set(JAVA_SHORT,0,(short)40);
        pixels.set(JAVA_SHORT,2,(short)1);
        pixels.set(JAVA_INT,4,0x25); // a window, OpenGL, two pictures
        pixels.set(JAVA_BYTE,9,(byte)32);
        pixels.set(JAVA_BYTE,23,(byte)24);
        int kind=(int)call(gdi,"ChoosePixelFormat",JAVA_INT,paper,pixels);
        call(gdi,"SetPixelFormat",JAVA_INT,paper,kind,pixels);
        call(gl,"wglMakeCurrent",JAVA_INT,paper,call(gl,"wglCreateContext",ADDRESS,paper));
        find=gl.find("wglGetProcAddress").orElseThrow();
        var wanted=ALL.allocateFrom(JAVA_INT,0x2091,major,0x2092,minor,0x9126,1,0x2094,(flags&1)*2+(flags>>1&1)+(flags&4),0x31B3,flags>>3&1,0);
        var own=(MemorySegment)gl("wglCreateContextAttribsARB",ADDRESS,paper,none,wanted);
        if (own.address()==0 || (int)call(gl,"wglMakeCurrent",JAVA_INT,paper,own)==0) throw new IllegalStateException("no connection");
        var name=new StringBuilder();
        for (int what=0x1F00;what<=0x1F02;what++) name.append(((MemorySegment)call(gl,"glGetString",ADDRESS,what)).reinterpret(1<<12).getString(0)).append('\n');
        return name.toString();
    }
    private static boolean make(DataInputStream in,DataOutputStream out) throws Throwable {
        int parts=in.readInt();
        if (parts==0) return false;
        int program=(int)gl("glCreateProgram",JAVA_INT);
        gl("glProgramParameteri",null,program,0x8257,1); // It will be asked for.
        var shaders=new int[parts];
        try (var arena=Arena.ofConfined()) {
            var number=arena.allocate(JAVA_INT);
            for (int i=0;i<parts;i++) {
                shaders[i]=(int)gl("glCreateShader",JAVA_INT,in.readInt());
                var code=in.readNBytes(in.readInt());
                var text=arena.allocateFrom(JAVA_BYTE,code);
                number.set(JAVA_INT,0,code.length);
                gl("glShaderSource",null,shaders[i],1,arena.allocateFrom(ADDRESS,text),number);
                gl("glCompileShader",null,shaders[i]);
                gl("glAttachShader",null,program,shaders[i]);
            }
            gl("glLinkProgram",null,program);
            gl("glGetProgramiv",null,program,0x8B82,number);
            boolean good=number.get(JAVA_INT,0)!=0;
            int length=0;
            if (good) {
                gl("glGetProgramiv",null,program,0x8741,number);
                length=number.get(JAVA_INT,0);
            }
            var done=arena.allocate(Math.max(1,length));
            var format=arena.allocate(JAVA_INT);
            if (length>0) {
                gl("glGetProgramBinary",null,program,length,number,format,done);
                length=number.get(JAVA_INT,0);
            }
            out.writeInt(length);
            if (length>0) {
                out.writeInt(format.get(JAVA_INT,0));
                out.write(done.asSlice(0,length).toArray(JAVA_BYTE));
            }
        }
        for (int s:shaders) gl("glDeleteShader",null,s);
        gl("glDeleteProgram",null,program);
        return true;
    }

    private static MemorySegment wide(String s) { return ALL.allocateFrom(s,StandardCharsets.UTF_16LE); }
    /** A function of the driver, which only the connection knows. */
    private static Object gl(String name,MemoryLayout answer,Object... given) throws Throwable {
        var at=(MemorySegment)call(find,ADDRESS,ALL_NAMES.computeIfAbsent(name,ALL::allocateFrom));
        if (at.address()==0) throw new IllegalStateException("no "+name);
        return call(at,answer,given);
    }
    private static final java.util.HashMap<String,MemorySegment> ALL_NAMES=new java.util.HashMap<>();
    private static Object call(SymbolLookup library,String name,MemoryLayout answer,Object... given) throws Throwable {
        return call(library.find(name).orElseThrow(),answer,given);
    }
    private static Object call(MemorySegment at,MemoryLayout answer,Object... given) throws Throwable {
        var kinds=new MemoryLayout[given.length];
        for (int i=0;i<given.length;i++) kinds[i]=given[i] instanceof Integer?JAVA_INT:ADDRESS;
        return LINKER.downcallHandle(at,answer==null?FunctionDescriptor.ofVoid(kinds):FunctionDescriptor.of(answer,kinds)).invokeWithArguments(given);
    }
}
