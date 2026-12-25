package nova.visuals;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.util.Util;

/**
 * One connection of the game between two friends. Both games call the service, so nobody has to open a port, and the service
 * hands the bytes from one to the other. On this computer the game talks to a port that only this computer can reach.
 * Some networks drop a long connection without a word. Then the tunnel calls again with the same ticket, and both ends send what
 * the other one has not got, so the game notices nothing but a pause. See worlds.py for the messages.
 * Nothing here waits, and an open tunnel goes on through an update of the mod.
 */
final class Tunnel {
    private static final String LASTING="nova.2";
    private static final int DATA=0,DONE=1,HELLO=2;
    private static final int PIECE=1<<16,WINDOW=1<<20;
    private static final long SECOND=1_000_000_000L;
    /** All calls before the game knows of the tunnel, a connection without a sign of life, and how long one may be away. */
    private static final long FIRST=28*SECOND,SILENCE=3500_000_000L,AWAY=40*SECOND;

    private final URI service;
    private final String ticket;
    private final HttpClient http=HttpClient.newBuilder().executor(Util.ioPool()).build();
    /** For the owner of the world: the port of the game, and who hears from which port the guest arrives. */
    private final int target;
    private final IntConsumer arrival;
    private final EventLoop clock=EventLoopGroupHolder.remote(false).eventLoopGroup().next();
    private final CompletableFuture<Tunnel> ready=new CompletableFuture<>();

    // Everything below belongs to whoever holds the lock of this object. Nothing waits while holding it.
    private boolean closed,lasting,joining,stalled;
    private Wire wire;
    private Channel door,game;
    private long lostAt=System.nanoTime();
    private int calls,misses;
    /** Bytes of the own game that the other one has not confirmed: from which count they begin, and up to which they go. */
    private final ArrayDeque<byte[]> line=new ArrayDeque<>();
    private long done,end;
    /** Bytes of the other game: how many are here, and how many the own game has taken. */
    private long got,taken;
    /** What has come before the own game was there. */
    private final ArrayDeque<ByteBuf> early=new ArrayDeque<>();

    private Tunnel(URI service,String ticket,int target,IntConsumer arrival) {
        this.service=service;
        this.ticket=ticket;
        this.target=target;
        this.arrival=arrival;
    }

    /** The owner. The port is told right before the first byte of the guest reaches the game. */
    static CompletableFuture<Tunnel> host(URI service,String ticket,int port,IntConsumer arrival) {
        var tunnel=new Tunnel(service,ticket,port,arrival);
        tunnel.call();
        return tunnel.ready;
    }
    /** The guest. The answer holds the port on this computer to which the game connects. */
    static CompletableFuture<Tunnel> guest(URI service,String ticket) {
        var tunnel=new Tunnel(service,ticket,0,null);
        tunnel.call();
        return tunnel.ready.thenCompose(t->t.listen());
    }

    // ---- The connection to the service ----
    private void call() {
        var fresh=new Wire();
        // A swallowed call is given up soon. In a slow network every next one gets more time.
        Duration patience;
        synchronized(this) { patience=Duration.ofSeconds(Math.min(10,4+2*misses)); }
        http.newWebSocketBuilder().header("Authorization","Bearer "+ticket).subprotocols(LASTING).connectTimeout(patience).buildAsync(service,fresh)
                .whenComplete((socket,problem)->{
                    if (problem==null) begin(fresh,socket);
                    else missed(problem);
                });
    }
    private synchronized void begin(Wire fresh,WebSocket socket) {
        if (closed) {
            socket.abort();
            return;
        }
        fresh.socket=socket;
        fresh.heard=System.nanoTime();
        wire=fresh;
        misses=0;
        boolean first=calls++==0;
        if (first) lasting=LASTING.equals(socket.getSubprotocol());
        else say("connected again after "+(System.nanoTime()-lostAt)/1_000_000+" ms");
        if (lasting) {
            fresh.send(HELLO,count(got));
            fresh.send(DONE,count(taken));
            watch(fresh);
            socket.request(1);
        } else if (target!=0 || game!=null) socket.request(1);
        if (first) Util.ioPool().execute(()->ready.complete(this));
    }
    private void missed(Throwable problem) {
        var cause=problem instanceof CompletionException && problem.getCause()!=null?problem.getCause():problem;
        boolean refused=cause instanceof WebSocketHandshakeException;
        synchronized(this) {
            if (closed) return;
            if (!refused && System.nanoTime()-lostAt<(calls==0?FIRST:AWAY)) {
                misses++;
                clock.schedule(this::call,300,TimeUnit.MILLISECONDS);
                return;
            }
        }
        say("no connection to the service: "+(refused?"refused, "+((WebSocketHandshakeException)cause).getResponse().statusCode():cause.toString()));
        close();
        ready.completeExceptionally(cause);
    }
    /** The service sends a sign of life every second. */
    private void watch(Wire mine) {
        clock.schedule(()->{
            synchronized(this) {
                if (wire!=mine) return;
                if (System.nanoTime()-mine.heard<SILENCE) {
                    watch(mine);
                    return;
                }
            }
            lost(mine,"silence");
        },500,TimeUnit.MILLISECONDS);
    }
    private void lost(Wire mine,String reason) {
        synchronized(this) {
            if (wire!=mine) return;
            if (lasting && !closed) {
                wire=null;
                lostAt=System.nanoTime();
            }
        }
        mine.socket.abort();
        if (!lasting) {
            close();
            return;
        }
        if (open()) {
            say("connection lost: "+reason);
            call();
        }
    }
    private static void say(String text) { System.err.println("[Nova Visuals] World of a friend: "+text); }
    private static byte[] count(long bytes) { return ByteBuffer.allocate(8).putLong(bytes).array(); }

    /** One connection. The game may see several of them during a visit. */
    private final class Wire implements WebSocket.Listener {
        private WebSocket socket;
        private volatile long heard=System.nanoTime();
        /** The order of the messages on their way to the service. */
        private CompletableFuture<?> sending=CompletableFuture.completedFuture(null);
        private boolean greeted;
        private int kind=-1;
        private final ByteBuffer number=ByteBuffer.allocate(8);

        /** With the lock. */
        CompletableFuture<?> send(int what,byte[] data) { return send(what,data,0); }
        CompletableFuture<?> send(int what,byte[] data,int from) {
            var message=ByteBuffer.allocate(data.length-from+(lasting?1:0));
            if (lasting) message.put((byte)what);
            message.put(data,from,data.length-from).flip();
            return sending=sending.thenCompose(before->socket.sendBinary(message,true));
        }
        @Override public void onOpen(WebSocket socket) { heard=System.nanoTime(); }
        @Override public CompletionStage<?> onBinary(WebSocket socket,ByteBuffer data,boolean last) {
            heard=System.nanoTime();
            synchronized(Tunnel.this) {
                if (wire!=this) return null;
                if (!lasting) {
                    arrive(Unpooled.copiedBuffer(data));
                    return null;
                }
                if (kind<0 && data.hasRemaining()) {
                    kind=data.get();
                    number.clear();
                }
                if (kind==DATA) {
                    if (data.hasRemaining()) arrive(Unpooled.copiedBuffer(data));
                } else {
                    while (data.hasRemaining() && number.hasRemaining()) number.put(data.get());
                    if (last && !number.hasRemaining()) {
                        long value=number.flip().getLong();
                        if (kind==DONE) confirm(value);
                        else if (kind==HELLO) greet(value);
                    }
                }
                if (last) kind=-1;
            }
            socket.request(1);
            return null;
        }
        /** The service has this much of the own game. The rest goes out again. */
        private void greet(long there) {
            greeted=true;
            long at=done;
            for (var piece:line) {
                if (at+piece.length>there) send(DATA,piece,(int)Math.max(0,there-at));
                at+=piece.length;
            }
        }
        @Override public CompletionStage<?> onPing(WebSocket socket,ByteBuffer message) {
            heard=System.nanoTime();
            socket.request(1);
            return null;
        }
        @Override public CompletionStage<?> onText(WebSocket socket,CharSequence data,boolean last) {
            close();
            return null;
        }
        @Override public CompletionStage<?> onClose(WebSocket socket,int code,String reason) {
            // 1006 is an end without a goodbye.
            if (code==1006) lost(this,"broken");
            else {
                synchronized(Tunnel.this) { if (wire==this) wire=null; }
                socket.abort();
                close();
            }
            return null;
        }
        @Override public void onError(WebSocket socket,Throwable error) { lost(this,error.toString()); }
    }

    // ---- The own game ----
    private static InetAddress home() { return InetAddress.getLoopbackAddress(); }

    /** Waits for the one connection of the own game. */
    private CompletableFuture<Tunnel> listen() {
        var listening=new CompletableFuture<Tunnel>();
        var holder=EventLoopGroupHolder.remote(false);
        new ServerBootstrap().group(holder.eventLoopGroup()).channel(holder.serverChannelCls())
                .childOption(ChannelOption.TCP_NODELAY,true).childOption(ChannelOption.AUTO_READ,false)
                .childHandler(new ChannelInitializer<>() {
                    @Override protected void initChannel(Channel channel) {
                        synchronized(Tunnel.this) {
                            if (game!=null || closed) {
                                channel.close();
                                return;
                            }
                            game=channel;
                        }
                        channel.pipeline().addLast(new Bytes());
                        channel.parent().close();
                    }
                }).bind(home(),0).addListener((ChannelFutureListener)bound->{
                    if (!bound.isSuccess()) {
                        close();
                        listening.completeExceptionally(bound.cause());
                        return;
                    }
                    synchronized(this) {
                        door=bound.channel();
                        if (closed) door.close();
                    }
                    // The game comes at once. A port without a visitor does not stay open.
                    clock.schedule(()->{
                        boolean alone;
                        synchronized(this) { alone=game==null; }
                        if (alone) close();
                    },60,TimeUnit.SECONDS);
                    listening.complete(this);
                });
        return listening;
    }
    synchronized int port() { return ((InetSocketAddress)door.localAddress()).getPort(); }

    /** With the lock. Bytes of the other game, for the own one. */
    private void arrive(ByteBuf data) {
        got+=data.readableBytes();
        if (closed) data.release();
        else if (game!=null && early.isEmpty()) write(data);
        else {
            early.add(data);
            // The first bytes of the guest are here, so the game of the owner gets its visitor.
            if (target!=0 && !joining) {
                joining=true;
                connect();
            }
        }
    }
    private void connect() {
        var holder=EventLoopGroupHolder.remote(false);
        new Bootstrap().group(holder.eventLoopGroup()).channel(holder.channelCls())
                .option(ChannelOption.TCP_NODELAY,true).option(ChannelOption.AUTO_READ,false)
                .handler(new ChannelInitializer<>() {
                    @Override protected void initChannel(Channel channel) { channel.pipeline().addLast(new Bytes()); }
                }).connect(new InetSocketAddress(home(),target),new InetSocketAddress(home(),0)).addListener((ChannelFutureListener)joined->{
                    if (!joined.isSuccess() || !open()) {
                        joined.channel().close();
                        close();
                        return;
                    }
                    arrival.accept(((InetSocketAddress)joined.channel().localAddress()).getPort());
                    synchronized(this) {
                        if (closed) {
                            joined.channel().close();
                            return;
                        }
                        game=joined.channel();
                        flush();
                    }
                    joined.channel().read();
                });
    }
    /** With the lock. */
    private void flush() {
        ByteBuf data;
        while ((data=early.poll())!=null) write(data);
    }
    private void write(ByteBuf data) {
        int size=data.readableBytes();
        game.writeAndFlush(data).addListener(written->{
            if (!written.isSuccess()) {
                close();
                return;
            }
            synchronized(this) {
                taken+=size;
                if (wire==null) return;
                // The other game goes on only when this one has taken its bytes, so a slow one does not fill the memory.
                if (lasting) wire.send(DONE,count(taken));
                else wire.socket.request(1);
            }
        });
    }
    /** With the lock. The other game has everything up to here. */
    private void confirm(long there) {
        while (!line.isEmpty() && done+line.peek().length<=there) done+=line.poll().length;
        if (stalled && end-done<WINDOW && game!=null) {
            stalled=false;
            game.read();
        }
    }

    private final class Bytes extends ChannelInboundHandlerAdapter {
        @Override public void channelActive(ChannelHandlerContext context) {
            if (target!=0) return;
            synchronized(Tunnel.this) {
                flush();
                if (!lasting && wire!=null) wire.socket.request(1);
            }
            context.channel().read();
        }
        @Override public void channelRead(ChannelHandlerContext context,Object message) {
            var bytes=(ByteBuf)message;
            try {
                synchronized(Tunnel.this) {
                    while (bytes.isReadable()) {
                        var piece=new byte[Math.min(PIECE,bytes.readableBytes())];
                        bytes.readBytes(piece);
                        if (lasting) {
                            line.add(piece);
                            end+=piece.length;
                            if (wire!=null && wire.greeted) wire.send(DATA,piece);
                        } else if (wire!=null) wire.send(DATA,piece);
                    }
                }
            } finally { bytes.release(); }
        }
        @Override public void channelReadComplete(ChannelHandlerContext context) {
            CompletableFuture<?> sent;
            synchronized(Tunnel.this) {
                if (lasting) {
                    stalled=end-done>=WINDOW;
                    if (!stalled) context.channel().read();
                    return;
                }
                if (wire==null) return;
                sent=wire.sending;
            }
            sent.whenComplete((before,problem)->{
                if (problem==null) context.channel().read();
                else close();
            });
        }
        // What the game has said last still goes out, its reason for leaving for example.
        @Override public void channelInactive(ChannelHandlerContext context) { close(); }
        @Override public void exceptionCaught(ChannelHandlerContext context,Throwable error) { close(); }
    }

    synchronized boolean open() { return !closed; }
    /** Any thread. Both ends go with it. */
    void close() {
        Channel own,other;
        synchronized(this) {
            if (closed) return;
            closed=true;
            own=door;
            other=game;
            for (var data:early) data.release();
            early.clear();
        }
        if (own!=null) own.close();
        // Bytes that are already on their way arrive before the end.
        if (other!=null) other.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
        goodbye(System.nanoTime()+2*SECOND);
    }
    /** The connection ends when the other game has everything, or when that takes too long. */
    private void goodbye(long until) {
        Wire last;
        synchronized(this) {
            last=wire;
            if (last!=null && lasting && !line.isEmpty() && System.nanoTime()<until) {
                clock.schedule(()->goodbye(until),50,TimeUnit.MILLISECONDS);
                return;
            }
            wire=null;
        }
        if (last==null) http.shutdownNow();
        else last.sending.handle((sent,problem)->last.socket.sendClose(WebSocket.NORMAL_CLOSURE,"").orTimeout(2,TimeUnit.SECONDS))
                .thenCompose(bye->bye).whenComplete((bye,problem)->Util.ioPool().execute(()->{
                    last.socket.abort();
                    http.shutdownNow();
                }));
    }
}
