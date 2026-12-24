package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;

/** Use the same clock and echo as Minecraft's network chart, even when F3 is closed. */
final class WatermarkPing {
    private static final long INTERVAL=500,STALE=2500;
    private static volatile WatermarkPing current;
    private final ClientPacketListener connection;
    private final long started;
    private long next;
    private volatile long window;
    private volatile Sample sample;
    private record Sample(long sent,long received) {}

    private WatermarkPing(ClientPacketListener connection,long now) {
        this.connection=connection;
        started=next=now;
    }

    static boolean active() { return current!=null; }
    static void reset() { current=null; }

    static void tick(Minecraft mc) {
        if(!WatermarkHud.enabled || !WatermarkHud.chips[2]) {
            if(current!=null) reset();
            return;
        }
        var connection=mc.getConnection();
        if(connection==null || mc.level==null || mc.player==null || connection.getConnection().isMemoryConnection()) {
            if(current!=null) reset();
            return;
        }
        poll(connection,Util.getMillis(),mc.getDebugOverlay().showNetworkCharts());
    }

    static void poll(ClientPacketListener connection,long now,boolean charts) {
        var ping=current;
        if(ping==null || ping.connection!=connection) current=ping=new WatermarkPing(connection,now);
        if(now<ping.next) return;
        // Keep the cadence across small tick delays, never send a backlog after a stall.
        ping.next=now-ping.next<INTERVAL/2?ping.next+INTERVAL:now+INTERVAL;
        ping.window=now;
        if(!charts) connection.send(new ServerboundPingRequestPacket(now));
    }

    // Pong callbacks can run on the network thread. Only publish to the matching session.
    static void pong(ClientPacketListener connection,long sent,long now) {
        var ping=current;
        if(ping==null || ping.connection!=connection || sent<ping.started || now<sent || now-sent>STALE) return;
        var old=ping.sample;
        // The vanilla chart requests a sample every tick. Take one per HUD interval.
        if(old!=null && (sent<=old.sent || old.sent>=ping.window)) return;
        ping.sample=new Sample(sent,now);
    }

    static int value(ClientPacketListener connection,long now,int fallback) {
        var ping=current;
        if(ping==null || ping.connection!=connection) return fallback;
        var last=ping.sample;
        return last==null || now-last.received>STALE?fallback:(int)(last.received-last.sent);
    }
}
