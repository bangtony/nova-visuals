package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;

/** Use the same clock and echo as Minecraft's network chart, even when F3 is closed. */
final class WatermarkPing {
    private static final long INTERVAL=500,STALE=2500;
    private static final int WINDOW=20,PENDING=-1,LOST=-2;
    private static volatile WatermarkPing current;
    private final ClientPacketListener connection;
    private final long started;
    private final long[] sent=new long[WINDOW];
    private final int[] rtts=new int[WINDOW];
    private int head=-1;
    private long next;
    private Sample sample;
    private volatile Snapshot stats;
    private record Sample(long sent,long received) {}
    private record Snapshot(int rtt,long received,int jitter,int loss) {}
    record Stats(int rtt,int jitter,int loss,boolean live) {}

    private WatermarkPing(ClientPacketListener connection,long now) {
        this.connection=connection;
        started=next=now;
    }

    static boolean active() { return current!=null; }
    static void reset() { current=null; }

    static void tick(Minecraft mc) {
        if(!WatermarkHud.enabled || !WatermarkHud.network()) {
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
        boolean send=false;
        synchronized(ping) {
            boolean dirty=ping.expire(now);
            if(now>=ping.next) {
                // Keep the cadence across small tick delays, never send a backlog after a stall.
                ping.next=now-ping.next<INTERVAL/2?ping.next+INTERVAL:now+INTERVAL;
                ping.head=(ping.head+1)%WINDOW;
                ping.sent[ping.head]=now;
                ping.rtts[ping.head]=PENDING;
                send=!charts;
            }
            if(dirty) ping.recompute();
        }
        if(send) connection.send(new ServerboundPingRequestPacket(now));
    }

    // Pong callbacks can run on the network thread. Only publish to the matching session.
    static void pong(ClientPacketListener connection,long sentAt,long now) {
        var ping=current;
        if(ping==null || ping.connection!=connection || sentAt<ping.started || now<sentAt || now-sentAt>STALE) return;
        synchronized(ping) {
            boolean dirty=ping.expire(now);
            int slot=ping.findSlot(sentAt);
            if(slot<0) {
                if(dirty) ping.recompute();
                return;
            }
            ping.rtts[slot]=(int)(now-sentAt);
            ping.sample=new Sample(sentAt,now);
            ping.recompute();
        }
    }

    private boolean expire(long now) {
        boolean dirty=false;
        for(int i=0;i<WINDOW;i++) {
            if(sent[i]!=0 && rtts[i]==PENDING && now-sent[i]>STALE) {
                rtts[i]=LOST;
                dirty=true;
            }
        }
        return dirty;
    }

    private int findSlot(long sentAt) {
        for(int i=0;i<WINDOW;i++) {
            if(rtts[i]==PENDING && sent[i]==sentAt) return i;
        }
        // The vanilla F3 chart sends a ping every tick. Accept one pong per HUD interval.
        int best=-1;
        for(int i=0;i<WINDOW;i++) {
            if(rtts[i]==PENDING && sent[i]!=0 && sentAt>=sent[i] && sentAt<sent[i]+INTERVAL) {
                if(best<0 || sent[i]<sent[best]) best=i;
            }
        }
        return best;
    }

    private void recompute() {
        int prev=-1,pairs=0,lost=0,resolved=0;
        long diffSum=0;
        for(int step=1;step<=WINDOW;step++) {
            int i=Math.floorMod(head+step,WINDOW);
            if(sent[i]==0) continue;
            int v=rtts[i];
            if(v==LOST) {
                lost++;
                resolved++;
                prev=-1;
            } else if(v>=0) {
                resolved++;
                if(prev>=0) {
                    diffSum+=Math.abs(v-prev);
                    pairs++;
                }
                prev=v;
            }
        }
        int jitter=pairs>0?(int)Math.round((double)diffSum/pairs):0;
        int loss=resolved>0?(int)Math.round(lost*100.0/resolved):0;
        var last=sample;
        stats=new Snapshot(last==null?-1:(int)(last.received-last.sent),last==null?0:last.received,jitter,loss);
    }

    static int value(ClientPacketListener connection,long now,int fallback) {
        var ping=current;
        if(ping==null || ping.connection!=connection) return fallback;
        var last=ping.stats;
        return last==null || last.rtt<0 || now-last.received>STALE?fallback:last.rtt;
    }

    static Stats stats(ClientPacketListener connection,long now,int fallback) {
        var ping=current;
        if(ping==null || ping.connection!=connection) return new Stats(fallback,0,0,false);
        var last=ping.stats;
        if(last==null) return new Stats(fallback,0,0,false);
        boolean fresh=last.rtt>=0 && now-last.received<=STALE;
        return new Stats(fresh?last.rtt:fallback,last.jitter,last.loss,fresh);
    }
}
