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
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.util.Util;

/**
 * One connection of the game between two friends. Both games call the service, so nobody has to open a port, and the service
 * hands the bytes from one to the other. On this computer the game talks to a port that only this computer can reach.
 * Nothing here waits, and an open tunnel goes on through an update of the mod.
 */
final class Tunnel implements WebSocket.Listener {
    private static final Duration PATIENCE=Duration.ofSeconds(9);
    private static final int PIECE=1<<16;

    private final HttpClient http=HttpClient.newBuilder().executor(Util.ioPool()).connectTimeout(PATIENCE).build();
    private final AtomicBoolean closed=new AtomicBoolean();
    /** For the owner of the world: the port of the game, and who hears from which port the guest arrives. */
    private final int target;
    private final IntConsumer arrival;
    private volatile WebSocket wire;
    private volatile Channel door,game;
    /** The order of the bytes on their way to the service. */
    private CompletableFuture<?> sending=CompletableFuture.completedFuture(null);

    private Tunnel(int target,IntConsumer arrival) {
        this.target=target;
        this.arrival=arrival;
    }

    /** The owner. The port is told right before the first byte of the guest reaches the game. */
    static CompletableFuture<Tunnel> host(URI service,String ticket,int port,IntConsumer arrival) {
        var tunnel=new Tunnel(port,arrival);
        return tunnel.dial(service,ticket).thenApply(w->tunnel);
    }
    /** The guest. The answer holds the port on this computer to which the game connects. */
    static CompletableFuture<Tunnel> guest(URI service,String ticket) {
        var tunnel=new Tunnel(0,null);
        return tunnel.dial(service,ticket).thenCompose(w->tunnel.listen());
    }

    private CompletableFuture<WebSocket> dial(URI service,String ticket) {
        return http.newWebSocketBuilder().header("Authorization","Bearer "+ticket).connectTimeout(PATIENCE).buildAsync(service,this)
                .whenComplete((w,problem)->{
                    if (problem!=null) close();
                    // Somebody has given up in the meantime.
                    else if (closed.get()) w.abort();
                });
    }
    private static InetAddress home() { return InetAddress.getLoopbackAddress(); }

    /** Waits for the one connection of the own game. */
    private CompletableFuture<Tunnel> listen() {
        var ready=new CompletableFuture<Tunnel>();
        var holder=EventLoopGroupHolder.remote(false);
        new ServerBootstrap().group(holder.eventLoopGroup()).channel(holder.serverChannelCls())
                .childOption(ChannelOption.TCP_NODELAY,true).childOption(ChannelOption.AUTO_READ,false)
                .childHandler(new ChannelInitializer<>() {
                    @Override protected void initChannel(Channel channel) {
                        synchronized(Tunnel.this) {
                            if (game!=null || closed.get()) {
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
                        ready.completeExceptionally(bound.cause());
                        return;
                    }
                    door=bound.channel();
                    if (closed.get()) door.close();
                    // The game comes at once. A port without a visitor does not stay open.
                    door.eventLoop().schedule(()->{ if (game==null) close(); },60,java.util.concurrent.TimeUnit.SECONDS);
                    ready.complete(this);
                });
        return ready;
    }
    int port() { return ((InetSocketAddress)door.localAddress()).getPort(); }

    /** The first bytes of the guest are here, so the game of the owner gets its visitor. */
    private void connect(ByteBuf first) {
        var holder=EventLoopGroupHolder.remote(false);
        new Bootstrap().group(holder.eventLoopGroup()).channel(holder.channelCls())
                .option(ChannelOption.TCP_NODELAY,true).option(ChannelOption.AUTO_READ,false)
                .handler(new ChannelInitializer<>() {
                    @Override protected void initChannel(Channel channel) { channel.pipeline().addLast(new Bytes()); }
                }).connect(new InetSocketAddress(home(),target),new InetSocketAddress(home(),0)).addListener((ChannelFutureListener)done->{
                    if (!done.isSuccess() || closed.get()) {
                        first.release();
                        done.channel().close();
                        close();
                        return;
                    }
                    game=done.channel();
                    arrival.accept(((InetSocketAddress)game.localAddress()).getPort());
                    write(first);
                    game.read();
                });
    }
    private void write(ByteBuf data) {
        game.writeAndFlush(data).addListener(done->{
            // The next piece comes only when this one has gone, so a slow game does not fill the memory.
            if (done.isSuccess()) wire.request(1);
            else close();
        });
    }

    // ---- From the service ----
    @Override public void onOpen(WebSocket socket) {
        wire=socket;
        // The game of the guest is not here yet, see channelActive.
        if (target!=0) socket.request(1);
    }
    @Override public CompletionStage<?> onBinary(WebSocket socket,ByteBuffer data,boolean last) {
        var bytes=Unpooled.copiedBuffer(data);
        if (game==null) connect(bytes);
        else write(bytes);
        return null;
    }
    @Override public CompletionStage<?> onPing(WebSocket socket,ByteBuffer message) {
        socket.request(1);
        return null;
    }
    @Override public CompletionStage<?> onText(WebSocket socket,CharSequence data,boolean last) {
        close();
        return null;
    }
    @Override public CompletionStage<?> onClose(WebSocket socket,int code,String reason) {
        close();
        return null;
    }
    @Override public void onError(WebSocket socket,Throwable error) { close(); }

    // ---- From the game ----
    private final class Bytes extends ChannelInboundHandlerAdapter {
        @Override public void channelActive(ChannelHandlerContext context) {
            if (target!=0) return;
            context.channel().read();
            wire.request(1);
        }
        @Override public void channelRead(ChannelHandlerContext context,Object message) {
            var bytes=(ByteBuf)message;
            try {
                while (bytes.isReadable()) {
                    var piece=ByteBuffer.allocate(Math.min(PIECE,bytes.readableBytes()));
                    bytes.readBytes(piece);
                    piece.flip();
                    sending=sending.thenCompose(done->wire.sendBinary(piece,true));
                }
            } finally { bytes.release(); }
        }
        @Override public void channelReadComplete(ChannelHandlerContext context) {
            sending.whenComplete((done,problem)->{
                if (problem==null) context.channel().read();
                else close();
            });
        }
        @Override public void channelInactive(ChannelHandlerContext context) {
            // What the game has said last still goes out, its reason for leaving for example.
            sending.whenComplete((done,problem)->close());
        }
        @Override public void exceptionCaught(ChannelHandlerContext context,Throwable error) { close(); }
    }

    boolean open() { return !closed.get(); }
    /** Any thread. Both ends go with it. */
    void close() {
        if (!closed.compareAndSet(false,true)) return;
        var socket=wire;
        var own=door;
        var other=game;
        if (own!=null) own.close();
        // Bytes that are already on their way arrive before the end.
        if (other!=null) other.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
        if (socket==null) http.shutdownNow();
        else socket.sendClose(WebSocket.NORMAL_CLOSURE,"").whenComplete((done,problem)->Util.ioPool().execute(()->{
            socket.abort();
            http.shutdownNow();
        }));
    }
}
