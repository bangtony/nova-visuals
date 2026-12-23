package nova.visuals;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Finds out what music plays. Everything that talks to Windows happens on Workers.MEDIA, the render thread only takes over
 * the finished result.
 */
final class MediaFeed {
    /** A finished square cover. */
    static final int COVER=176;
    record Cover(BufferedImage image,int hash) {}
    /** The position is the one at the moment "at" of System.nanoTime. */
    record Track(MediaSystem.Session session,Cover cover,long at) {
        String title() { return session.title(); }
        String artist() { return session.artist(); }
        double length() { return session.length(); }
        double position(long now,boolean playing) {
            double position=session.position()+(playing?(now-at)*1e-9*session.rate():0);
            return Math.clamp(position,0,length()>0?length():Double.MAX_VALUE);
        }
    }

    private MediaFeed() {}

    // Render thread.
    private static final long OFTEN=200_000_000L,NORMAL=450_000_000L;
    private static Future<Track> job;
    private static Track track;
    private static long next;
    private static boolean running;

    /** The music of this moment, or null. The first call begins to look for it. */
    static Track track(long now,boolean often) {
        if (job!=null && job.isDone()) {
            try { track=job.get(); }
            catch(InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException e) { track=null; }
            job=null;
        }
        if (job==null && MediaSystem.WINDOWS && now-next>=0) {
            next=now+(often?OFTEN:NORMAL);
            running=true;
            boolean any=MediaHud.chips[MediaHud.ANY];
            job=Workers.MEDIA.submit(()->look(any));
        }
        return track;
    }
    static void press(Track track,int button,double seconds) {
        var session=track.session();
        boolean any=MediaHud.chips[MediaHud.ANY];
        // What the running job finds is from before the button.
        job=Workers.MEDIA.submit(()->{
            try { if (system!=null) system.press(session,button,seconds); }
            catch(MediaSystem.Failure e) { system.close(); }
            return look(any);
        });
        next=System.nanoTime()+OFTEN;
    }
    /** Gives everything back. The next call of track begins anew. */
    static void stop() {
        job=null;
        track=null;
        next=System.nanoTime();
        if (!running) return;
        running=false;
        Workers.MEDIA.execute(()->{
            if (system!=null) system.close();
            system=null;
            started.clear();
            chosen=null;
            shown=null;
            cover=null;
        });
    }

    // Only on Workers.MEDIA.
    private static final long PATIENCE=700_000_000L,LATE=5_000_000_000L,GAP=1_200_000_000L,PAUSE=5_000_000_000L;
    private static MediaSystem system;
    private static boolean broken;
    private static int failures;
    private static long blocked;
    private static final HashMap<String,Long> started=new HashMap<>();
    private static MediaSystem.Session chosen;
    private static Track shown;
    private static long changed,seen;
    private static Cover cover;
    private static boolean fresh;

    private static Track look(boolean any) {
        long now=System.nanoTime();
        if (broken || failures>2 && now-blocked<0) return null;
        try {
            if (system==null) system=new MediaSystem();
            var sessions=system.read();
            long at=System.nanoTime();
            var best=choose(sessions,any,at);
            failures=0;
            if (best!=null) seen=at;
            // A page takes its track away for a moment when the next one begins.
            else if (shown!=null && at-seen<GAP) return shown;
            if (best==null) {
                chosen=null;
                return shown=null;
            }
            if (!best.sameTrack(chosen)) {
                // The same album has the same cover.
                fresh=chosen!=null && !best.album().isEmpty() && best.album().equals(chosen.album()) && best.artist().equals(chosen.artist());
                changed=at;
            }
            chosen=best;
            // The players report the new name first and the cover a little later. Until then the old one still arrives.
            if (at-changed<LATE) {
                var bytes=system.cover(best);
                int hash=bytes==null?0:Arrays.hashCode(bytes);
                if (hash!=(cover==null?0:cover.hash)) {
                    var image=bytes==null?null:decode(bytes,best.app());
                    // An empty one usually only means that the next one is on its way.
                    if (image!=null || at-changed>=PATIENCE) {
                        cover=image==null?null:new Cover(image,hash);
                        fresh=true;
                    }
                }
            }
            if (!fresh && at-changed<PATIENCE && !best.sameTrack(shown==null?null:shown.session())) return shown;
            return shown=new Track(best,cover,best.sampledAt());
        } catch(MediaSystem.Failure | RuntimeException e) {
            // A player or the service of Windows has just ended. Begin anew, but not all the time.
            system.close();
            failures++;
            blocked=now+PAUSE;
            return null;
        } catch(LinkageError e) {
            // Windows before version 1809 has no such interface.
            broken=true;
            return null;
        }
    }

    /** What began to play last. When everything waits, the one that was shown before. */
    private static MediaSystem.Session choose(List<MediaSystem.Session> sessions,boolean any,long now) {
        MediaSystem.Session best=null,waiting=null;
        long since=0;
        for (var session:sessions) {
            if (!session.playing()) started.remove(session.app());
            if (!MusicFilter.music(session,any)) continue;
            if (session.playing()) {
                long begin=started.computeIfAbsent(session.app(),app->now);
                if (best==null || begin-since>0) {
                    best=session;
                    since=begin;
                }
            } else if (waiting==null || chosen!=null && session.app().equals(chosen.app())) waiting=session;
        }
        return best!=null?best:waiting;
    }

    private static BufferedImage decode(byte[] bytes,String app) {
        BufferedImage image;
        try { image=ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))); }
        catch(IOException | RuntimeException e) { return null; }
        if (image==null) return null;
        int w=image.getWidth(),h=image.getHeight(),x=0,y=0;
        if (w<8 || h<8) return null;
        if (w==300 && h==300 && app.toLowerCase(java.util.Locale.ROOT).contains("spotify") && even(image,2,20,h) && even(image,w-22,w-4,h)) {
            // Spotify adds a frame with its name. The cover itself is a square in the middle of it.
            x=33;
            w=h=234;
        } else if (w*3==h*4 && dark(image,h/16) && dark(image,h-1-h/16)) {
            // A wide video with bars above and below.
            y=h/8;
            h-=2*y;
        }
        int side=Math.min(w,h);
        x+=(w-side)/2;
        y+=(h-side)/2;
        // Halves first, so that no line of a large picture gets lost.
        var part=image.getSubimage(x,y,side,side);
        while (side>2*COVER) {
            part=scaled(part,side/2);
            side/=2;
        }
        return scaled(part,COVER);
    }
    private static BufferedImage scaled(BufferedImage from,int side) {
        var image=new BufferedImage(side,side,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(from,0,0,side,side,null);
        } finally { g.dispose(); }
        return image;
    }
    /** Whether these columns have one color from top to bottom. */
    private static boolean even(BufferedImage image,int from,int to,int h) {
        int first=image.getRGB(from,h/8);
        for (int x=from;x<to;x+=5) for (int y=h/8;y<h*7/8;y+=11) if (far(first,image.getRGB(x,y),10)) return false;
        return true;
    }
    private static boolean dark(BufferedImage image,int y) {
        for (int x=0;x<image.getWidth();x+=7) if (far(0,image.getRGB(x,y),26)) return false;
        return true;
    }
    private static boolean far(int a,int b,int by) {
        return Math.abs((a>>16&255)-(b>>16&255))>by || Math.abs((a>>8&255)-(b>>8&255))>by || Math.abs((a&255)-(b&255))>by;
    }
}
