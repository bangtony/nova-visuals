package nova.visuals;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * The media controls of Windows: what every player and browser on this computer reports about its sound, the same that
 * Windows shows next to its volume. Reading and the buttons go through its own interface (GlobalSystemMediaTransportControls),
 * nothing leaves the computer. Only the thread Workers.MEDIA may use it.
 */
final class MediaSystem {
    static final boolean WINDOWS=System.getProperty("os.name","").startsWith("Windows");
    /** As Windows numbers them. */
    static final int MUSIC=1,VIDEO=2;
    static final int PREVIOUS=17,NEXT=16,SEEK=24;
    private static final int PLAYING=4,PAUSED=5,PLAY=10,PAUSE=11,TOGGLE=20;

    /**
     * The position is the one at the moment of reading, in seconds. The length is 0 when it is unknown, as for a live stream.
     * "Told" is the moment when the player itself reported its position, on the clock of Windows.
     * The toggle is the button that stops or continues, or 0.
     */
    record Session(String app,String title,String artist,String album,int type,boolean playing,boolean paused,
                   double position,long told,long sampledAt,double length,double rate,int toggle,boolean skips,boolean returns,boolean seeks) {
        boolean sameTrack(Session other) {
            return other!=null && app.equals(other.app) && title.equals(other.title) && artist.equals(other.artist);
        }
    }

    // Everything of Windows that is needed, loaded with the first use.
    private static final class Native {
        private static final Linker LINKER=Linker.nativeLinker();
        private static final SymbolLookup BASE=SymbolLookup.libraryLookup("combase.dll",Arena.global()),
                SHELL=SymbolLookup.libraryLookup("shcore.dll",Arena.global());
        static final MethodHandle KEEP=function(BASE,"CoIncrementMTAUsage",ADDRESS),FREE=function(BASE,"CoDecrementMTAUsage",ADDRESS),
                FACTORY=function(BASE,"RoGetActivationFactory",ADDRESS,ADDRESS,ADDRESS),
                STRING=function(BASE,"WindowsCreateString",ADDRESS,JAVA_INT,ADDRESS),DELETE=function(BASE,"WindowsDeleteString",ADDRESS),
                STREAM=function(SHELL,"CreateStreamOverRandomAccessStream",ADDRESS,ADDRESS,ADDRESS),
                CHARACTERS=LINKER.downcallHandle(BASE.findOrThrow("WindowsGetStringRawBuffer"),FunctionDescriptor.of(ADDRESS,ADDRESS,ADDRESS));
        // Methods of objects. The address of the function comes first.
        static final MethodHandle CALL=method(),GET=method(ADDRESS),GET_AT=method(JAVA_INT,ADDRESS),MOVE=method(JAVA_LONG,ADDRESS),
                ASK=method(ADDRESS,ADDRESS),READ=method(ADDRESS,JAVA_INT,ADDRESS);

        private static MethodHandle function(SymbolLookup library,String name,java.lang.foreign.MemoryLayout... arguments) {
            return LINKER.downcallHandle(library.findOrThrow(name),FunctionDescriptor.of(JAVA_INT,arguments));
        }
        private static MethodHandle method(java.lang.foreign.MemoryLayout... arguments) {
            return LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT,arguments).insertArgumentLayouts(0,ADDRESS));
        }
    }

    static final class Failure extends Exception {
        Failure(String what,int code) { super(what+" "+Integer.toHexString(code)); }
    }

    // The interfaces, from the metadata of Windows. The numbers of their methods below are from there as well.
    private static final String MANAGER="Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager";
    private final Arena arena=Arena.ofShared();
    private final MemorySegment statics=id("2050c4ee-11a0-57de-aed7-c97c70338245"),async=id("00000036-0000-0000-c000-000000000046"),
            random=id("905a0fe1-bc53-11df-8c49-001e4fc686da"),stream=id("0000000c-0000-0000-c000-000000000046");
    private final MemorySegment out=arena.allocate(8,8),count=arena.allocate(8,8);
    private final ArrayList<MemorySegment> held=new ArrayList<>();
    private MemorySegment manager,apartment;

    private MemorySegment id(String text) {
        var uuid=UUID.fromString(text);
        long high=uuid.getMostSignificantBits(),low=uuid.getLeastSignificantBits();
        var all=arena.allocate(16,8);
        all.set(JAVA_INT,0,(int)(high>>>32));
        all.set(java.lang.foreign.ValueLayout.JAVA_SHORT,4,(short)(high>>>16));
        all.set(java.lang.foreign.ValueLayout.JAVA_SHORT,6,(short)high);
        all.set(JAVA_LONG,8,Long.reverseBytes(low));
        return all;
    }

    /** Everything that plays or waits right now. */
    List<Session> read() throws Failure {
        try {
            var sessions=new ArrayList<Session>();
            for (var session:sessions()) {
                var read=read(session);
                if (read!=null) sessions.add(read);
            }
            return sessions;
        } finally { letGo(); }
    }

    /** Presses a button of a player. The value is the new position in seconds. */
    void press(Session wanted,int button,double seconds) throws Failure {
        try {
            var session=find(wanted);
            if (session==null) return;
            var operation=button==SEEK?keep(moved(session,button,(long)(seconds*1e7))):object(session,button);
            finish(operation,1500);
        } finally { letGo(); }
    }

    /** The picture of a track as the player gives it, a PNG or a JPEG. Null without one. */
    byte[] cover(Session wanted) throws Failure {
        try {
            var session=find(wanted);
            var properties=session==null?null:result(object(session,7),1000);
            var reference=properties==null?null:object(properties,15);
            var opened=reference==null?null:result(object(reference,6),1500);
            if (opened==null) return null;
            long size=number(ask(opened,random),6);
            if (size<=0 || size>16<<20) return null;
            int error=call(Native.STREAM,opened,stream,out);
            if (error<0) throw new Failure("stream",error);
            var file=keep(out.get(ADDRESS,0));
            var all=new byte[(int)size];
            int done=0;
            try (var part=Arena.ofConfined()) {
                var bytes=part.allocate(1<<16);
                while (done<all.length) {
                    count.set(JAVA_INT,0,0);
                    error=call(Native.READ,function(file,3),file,bytes,(int)Math.min(bytes.byteSize(),all.length-done),count);
                    int got=count.get(JAVA_INT,0);
                    if (error<0 || got<=0) break;
                    MemorySegment.copy(bytes,JAVA_BYTE,0,all,done,got);
                    done+=got;
                }
            }
            return done==all.length?all:Arrays.copyOf(all,done);
        } finally { letGo(); }
    }

    /** Gives back everything. It can be used again afterwards. */
    void close() {
        letGo();
        if (manager!=null) release(manager);
        manager=null;
        if (apartment!=null) call(Native.FREE,apartment);
        apartment=null;
    }

    private Session read(MemorySegment session) throws Failure {
        String app=text(session,6);
        var info=object(session,9);
        var properties=result(object(session,7),1000);
        if (info==null || properties==null) return null;
        String title=text(properties,6).strip(),artist=text(properties,9).strip();
        if (artist.isEmpty()) artist=text(properties,8).strip();
        int status=(int)number(info,7);
        var controls=object(info,6);
        var kind=object(properties,14);
        if (kind==null) kind=object(info,8);
        var speed=object(info,10);
        double rate=1;
        if (speed!=null) {
            check(call(Native.GET,function(speed,6),speed,out),"rate");
            rate=out.get(JAVA_DOUBLE,0);
            if (!(rate>0 && rate<=16)) rate=1;
        }
        var timeline=object(session,8);
        long sampledAt=System.nanoTime();
        double position=0,length=0;
        long told=0;
        boolean playing=status==PLAYING;
        if (timeline!=null) {
            long start=number(timeline,6);
            told=number(timeline,11);
            length=Math.max(0,(number(timeline,7)-start)*1e-7);
            position=Math.max(0,(number(timeline,10)-start)*1e-7);
            // A player tells its position only now and then. Its clock counts from the year 1601.
            double since=(System.currentTimeMillis()+11_644_473_600_000L)*1e-3-told*1e-7;
            if (playing && told>0 && since>0 && since<86_400) position+=since*rate;
            if (length>0) position=Math.min(position,length);
        }
        return new Session(app,title,artist,text(properties,10).strip(),kind==null?0:(int)number(kind,6),playing,status==PAUSED,position,told,sampledAt,length,rate,
                controls==null?0:flag(controls,playing?7:6)?playing?PAUSE:PLAY:flag(controls,16)?TOGGLE:0,controls!=null && flag(controls,12),controls!=null && flag(controls,13),
                controls!=null && length>0 && flag(controls,20));
    }

    private MemorySegment find(Session wanted) throws Failure {
        MemorySegment close=null;
        for (var session:sessions()) {
            if (!text(session,6).equals(wanted.app)) continue;
            var properties=result(object(session,7),1000);
            if (properties!=null && text(properties,6).strip().equals(wanted.title)) return session;
            if (close==null) close=session;
        }
        return close;
    }

    private List<MemorySegment> sessions() throws Failure {
        if (manager==null) open();
        var all=object(manager,7);
        var sessions=new ArrayList<MemorySegment>();
        int size=all==null?0:(int)number(all,7);
        for (int i=0;i<size;i++) {
            out.set(JAVA_LONG,0,0);
            // One can end while the list is read.
            if (call(Native.GET_AT,function(all,6),all,i,out)<0) continue;
            var session=out.get(ADDRESS,0);
            if (session.address()!=0) sessions.add(keep(session));
        }
        return sessions;
    }

    private void open() throws Failure {
        if (apartment==null) {
            // The threads of the pool need nothing of their own then, and the window of the game keeps its settings.
            check(call(Native.KEEP,out),"apartment");
            apartment=out.get(ADDRESS,0);
        }
        try (var part=Arena.ofConfined()) {
            check(call(Native.STRING,part.allocateFrom(MANAGER,java.nio.charset.StandardCharsets.UTF_16LE),MANAGER.length(),out),"name");
            var name=out.get(ADDRESS,0);
            int error=call(Native.FACTORY,name,statics,out);
            var factory=error<0?null:keep(out.get(ADDRESS,0));
            call(Native.DELETE,name);
            check(error,"manager");
            var found=result(object(factory,6),3000);
            if (found==null) throw new Failure("no manager",0);
            held.remove(found);
            manager=found;
        }
    }

    // Objects. Everything that Windows hands over is kept until the end of the job and then given back.

    private MemorySegment keep(MemorySegment object) {
        held.add(object);
        return object;
    }
    private void letGo() {
        for (int i=held.size()-1;i>=0;i--) release(held.get(i));
        held.clear();
    }
    private static void release(MemorySegment object) { call(Native.CALL,function(object,2),object); }

    /** The function with this number in the table of an object. */
    private static MemorySegment function(MemorySegment object,int number) {
        return object.reinterpret(8).get(ADDRESS,0).reinterpret(8L*number+8).getAtIndex(ADDRESS,number);
    }
    private MemorySegment ask(MemorySegment object,MemorySegment type) throws Failure {
        check(call(Native.ASK,function(object,0),object,type,out),"interface");
        return keep(out.get(ADDRESS,0));
    }
    private MemorySegment object(MemorySegment object,int number) throws Failure {
        out.set(JAVA_LONG,0,0);
        check(call(Native.GET,function(object,number),object,out),"object "+number);
        var found=out.get(ADDRESS,0);
        return found.address()==0?null:keep(found);
    }
    private MemorySegment moved(MemorySegment object,int number,long value) throws Failure {
        check(call(Native.MOVE,function(object,number),object,value,out),"move");
        return out.get(ADDRESS,0);
    }
    /** Numbers, enumerations, moments and lengths of time. */
    private long number(MemorySegment object,int number) throws Failure {
        out.set(JAVA_LONG,0,0);
        check(call(Native.GET,function(object,number),object,out),"number "+number);
        return out.get(JAVA_LONG,0);
    }
    private boolean flag(MemorySegment object,int number) throws Failure { return (number(object,number)&255)!=0; }
    private String text(MemorySegment object,int number) throws Failure {
        out.set(JAVA_LONG,0,0);
        check(call(Native.GET,function(object,number),object,out),"text "+number);
        var text=out.get(ADDRESS,0);
        if (text.address()==0) return "";
        try {
            var characters=(MemorySegment)Native.CHARACTERS.invokeExact(text,count);
            int length=count.get(JAVA_INT,0);
            return new String(characters.reinterpret(2L*length).toArray(JAVA_CHAR));
        } catch(Throwable e) { throw new IllegalStateException(e); }
        finally { call(Native.DELETE,text); }
    }

    /** Waits for the end of an operation. False when it failed or took too long. */
    private boolean finish(MemorySegment operation,int milliseconds) throws Failure {
        if (operation==null) return false;
        var info=ask(operation,async);
        for (long end=System.nanoTime()+milliseconds*1_000_000L;;) {
            int status=(int)number(info,7);
            if (status!=0) return status==1;
            if (System.nanoTime()>end || Thread.interrupted()) {
                call(Native.CALL,function(info,9),info);
                return false;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(500_000);
        }
    }
    private MemorySegment result(MemorySegment operation,int milliseconds) throws Failure {
        return finish(operation,milliseconds)?object(operation,8):null;
    }

    private static void check(int error,String what) throws Failure { if (error<0) throw new Failure(what,error); }
    private static int call(MethodHandle handle,Object... arguments) {
        try { return (int)handle.invokeWithArguments(arguments); }
        catch(RuntimeException | Error e) { throw e; }
        catch(Throwable e) { throw new IllegalStateException(e); }
    }
}
