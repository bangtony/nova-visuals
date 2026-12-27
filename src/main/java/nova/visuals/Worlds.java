package nova.visuals;

import io.netty.channel.Channel;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.server.LanServerPinger;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.util.HttpUtil;
import net.minecraft.util.Util;

/**
 * The own world for friends. It opens for this computer only, so nobody in the network sees it: a friend comes through a Tunnel,
 * and every visit has been approved by the player. The world closes again when the last guest has left.
 */
final class Worlds {
    private static final long SECOND=1_000_000_000L,EMPTY=40*SECOND,ARRIVAL=60*SECOND,LICENCE=90*SECOND;
    private static final VarHandle PORT,PINGER,CONNECTION,TICK,CHANNEL,CALLING;
    private static final MethodHandle SCOPE;
    static {
        try {
            var world=MethodHandles.privateLookupIn(IntegratedServer.class,MethodHandles.lookup());
            PORT=world.findVarHandle(IntegratedServer.class,"publishedPort",int.class);
            PINGER=world.findVarHandle(IntegratedServer.class,"lanPinger",LanServerPinger.class);
            SCOPE=world.findVirtual(IntegratedServer.class,"setMultiplayerScope",MethodType.methodType(void.class,MinecraftServer.MultiplayerScope.class));
            var login=MethodHandles.privateLookupIn(ServerLoginPacketListenerImpl.class,MethodHandles.lookup());
            CONNECTION=login.findVarHandle(ServerLoginPacketListenerImpl.class,"connection",Connection.class);
            TICK=login.findVarHandle(ServerLoginPacketListenerImpl.class,"tick",int.class);
            CHANNEL=MethodHandles.privateLookupIn(Connection.class,MethodHandles.lookup()).findVarHandle(Connection.class,"channel",Channel.class);
            CALLING=MethodHandles.privateLookupIn(ConnectScreen.class,MethodHandles.lookup()).findVarHandle(ConnectScreen.class,"connection",Connection.class);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot bind the world of the player",e); }
    }

    /** Who comes, and whether their game has no licence that the servers of Minecraft could confirm. */
    record Guest(String player,boolean offline) {}
    private record Arrival(Guest guest,long until) {}
    /** By the port from which a tunnel talks to the world. Its login is the only one that may use this approval. */
    private static final ConcurrentHashMap<Integer,Arrival> arriving=new ConcurrentHashMap<>();
    private static final ArrayList<Tunnel> tunnels=new ArrayList<>();
    private static long busyAt,checked;
    /** Approved guests in the middle of their login, and until when they may take their time. */
    private static final ConcurrentHashMap<ServerLoginPacketListenerImpl,Long> logins=new ConcurrentHashMap<>();
    /** The port of the tunnel through which this player goes to a friend, until the game has called it. */
    private static int leaving;
    private static long leavingUntil;

    private Worlds() {}

    /** Main thread. The port of the world for guests. A world that is already open to the network stays as it is. */
    static CompletableFuture<Integer> open(Minecraft game) {
        var server=game.getSingleplayerServer();
        if (server==null) return CompletableFuture.failedFuture(new IllegalStateException("No world"));
        busyAt=System.nanoTime();
        if (server.isPublished()) return CompletableFuture.completedFuture(server.getPort());
        return CompletableFuture.supplyAsync(()->{
            int port=HttpUtil.getAvailablePort();
            try { server.getConnection().startTcpServerListener(InetAddress.getLoopbackAddress(),port); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            return port;
        },Util.ioPool()).thenApplyAsync(port->{
            if (game.getSingleplayerServer()!=server || game.getConnection()==null) throw new IllegalStateException("The world is closed");
            if (server.isPublished()) return server.getPort();
            // The same as Open to LAN, without telling the network about it.
            game.prepareForMultiplayer();
            game.getConnection().prepareKeyPair();
            PORT.set(server,(int)port);
            try { SCOPE.invokeExact(server,MinecraftServer.MultiplayerScope.LAN); }
            catch (Throwable e) { throw new IllegalStateException(e); }
            return port;
        },game);
    }
    /** Main thread, after the player has pressed Approve. */
    static CompletableFuture<Tunnel> admit(int port,String ticket,Guest guest) {
        return Tunnel.host(FriendsApi.worlds(),ticket,port,from->arriving.put(from,new Arrival(guest,System.nanoTime()+ARRIVAL)));
    }
    static void keep(Tunnel tunnel) {
        busyAt=System.nanoTime();
        tunnels.add(tunnel);
    }

    static void tick(Minecraft game) {
        long now=System.nanoTime();
        if (now-checked<SECOND) return;
        checked=now;
        if (!arriving.isEmpty()) arriving.values().removeIf(a->a.until<now);
        tunnels.removeIf(t->!t.open());
        patience(game,now);
        var server=game.getSingleplayerServer();
        if (server==null || !server.isPublished()) return;
        // After an update of the mod nothing here knows the old guests any more, but the world still counts its players.
        if (server.getPlayerCount()>1 || !tunnels.isEmpty() || !arriving.isEmpty() || busyAt==0) busyAt=now;
        // Only a world that was opened here has a port without a voice in the network.
        else if (now-busyAt>EMPTY && PINGER.get(server)==null) server.unpublishServer();
    }

    // ---- The servers of Minecraft may need long to confirm a licence. The game gives up after 30 seconds without a byte. ----
    /** Main thread. The game is about to call this tunnel. */
    static void leave(Tunnel tunnel) {
        leaving=tunnel.port();
        leavingUntil=System.nanoTime()+ARRIVAL;
    }
    private static void patience(Minecraft game,long now) {
        if (!logins.isEmpty()) {
            logins.values().removeIf(until->until<now);
            // The world counts to 30 seconds and refuses the guest then.
            for (var login:logins.keySet()) TICK.set(login,0);
        }
        if (leaving==0) return;
        if (now>leavingUntil) leaving=0;
        else if (game.gui.screen() instanceof ConnectScreen screen && (Connection)CALLING.getVolatile(screen) instanceof Connection connection
                && connection.getRemoteAddress() instanceof InetSocketAddress to && to.getPort()==leaving) {
            leaving=0;
            patient(connection);
        }
    }
    private static void patient(Connection connection) {
        var channel=(Channel)CHANNEL.get(connection);
        if (channel==null) return;
        channel.eventLoop().execute(()->{
            if (channel.isActive() && channel.pipeline().get("timeout") instanceof ReadTimeoutHandler)
                channel.pipeline().replace("timeout","timeout",new ReadTimeoutHandler((int)(LICENCE/SECOND)));
        });
    }

    /** Whether this player is in the world on this computer. */
    static boolean here(Minecraft game,String player) {
        if (game.getSingleplayerServer()==null || game.getConnection()==null || player==null) return false;
        return game.getConnection().getPlayerInfoIgnoreCase(player)!=null;
    }

    // ---- The login of a guest, on a network thread of the world. See Patches. ----
    private static Guest guest(ServerLoginPacketListenerImpl login) {
        if (arriving.isEmpty()) return null;
        var from=((Connection)CONNECTION.get(login)).getRemoteAddress();
        var found=from instanceof InetSocketAddress a && a.getAddress().isLoopbackAddress()?arriving.get(a.getPort()):null;
        return found==null?null:found.guest;
    }
    /** An approval is good for the player whose name was on the card. True when this one may not come in. */
    static boolean refuses(ServerLoginPacketListenerImpl login,ServerboundHelloPacket hello) {
        var guest=guest(login);
        if (guest==null) return false;
        var server=Minecraft.getInstance().getSingleplayerServer();
        var owner=server==null?null:server.getSingleplayerProfile();
        // The game trusts the name of the owner without any proof.
        boolean twin=owner!=null && owner.name().equalsIgnoreCase(hello.name());
        if (!twin && guest.player.equals(hello.name())) {
            logins.put(login,System.nanoTime()+LICENCE);
            patient((Connection)CONNECTION.get(login));
            return false;
        }
        login.disconnect(Component.literal(Lang.of(twin?"You have the same name as the owner of this world":"This invitation belongs to another player")));
        return true;
    }
    static boolean authenticates(ServerLoginPacketListenerImpl login,MinecraftServer server) {
        var guest=guest(login);
        return (guest==null || !guest.offline) && server.usesAuthentication();
    }
}
