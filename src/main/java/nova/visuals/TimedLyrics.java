package nova.visuals;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import static java.nio.charset.StandardCharsets.UTF_8;

/** One lookup shared by the player, the layout editor and the preview. Only the worker opens files or connections. */
final class TimedLyrics {
    record Mark(int offset,double time) {}
    record Line(double time,String words,Mark[] marks) {
        Line(double time,String words) { this(time,words,new Mark[0]); }
    }
    record Song(Line[] lines,int width) {
        int index(double seconds) {
            int lo=0,hi=lines.length;
            while (lo<hi) {
                int mid=(lo+hi)>>>1;
                if (lines[mid].time<=seconds) lo=mid+1;
                else hi=mid;
            }
            return lo-1;
        }

        // Finish scrolling on the cue. The same playback time always has the same
        // position, regardless of FPS, pause duration, playback rate or seeks.
        double focus(int index,double seconds) {
            if (index+1>=lines.length) return index;
            double next=lines[index+1].time;
            double span=index<0?.29:Math.min(.29,(next-lines[index].time)*.45);
            if (span<=0 || seconds<=next-span) return index;
            double t=Math.clamp(1-(next-seconds)/span,0.,1.);
            return index+t*t*t*(10+t*(6*t-15));
        }
    }
    private record Request(Path folder,String artist,String title,double length,boolean online) {
        boolean matches(MediaFeed.Track t,boolean allow) {
            return online==allow && artist.equals(t.artist()) && title.equals(t.title()) && Math.abs(t.length()-length)<2;
        }
    }
    private static Request pending,loaded;
    private static Future<Song> job;
    private static Song song;
    private static long retry;
    private static final int LIMIT=512*1024;

    private TimedLyrics() {}

    static Song get(MediaFeed.Track track,boolean online) {
        if (job!=null) {
            if (!job.isDone()) return null;
            try { song=job.get(); }
            catch (Exception ignored) { song=null; }
            loaded=pending;
            job=null;
            retry=System.nanoTime()+60_000_000_000L;
        }
        if (loaded!=null && loaded.matches(track,online) && (song!=null || System.nanoTime()<retry)) return song;
        var query=new Request(HudSettings.CONFIG.resolve("lyrics"),track.artist(),track.title(),track.length(),online);
        pending=query;
        job=Workers.POOL.submit(()->{
            var result=read(query);
            return result==null?null:new Song(result.lines,LyricStrip.measure(result.lines));
        });
        return null;
    }

    static void clear() {
        if (job!=null) job.cancel(true);
        job=null;
        pending=loaded=null;
        song=null;
    }

    private static Song read(Request q) throws IOException {
        if (q.title.isBlank()) return null;
        String name=(q.artist.isBlank()?q.title:q.artist+" - "+q.title).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_");
        if (name.length()<=245 && !name.equals(".") && !name.equals("..")) {
            var root=q.folder.toAbsolutePath().normalize();
            var file=root.resolve(name+".lrc").normalize();
            if (file.startsWith(root) && Files.isRegularFile(file)) {
                try (var in=Files.newInputStream(file)) {
                    var data=in.readNBytes(LIMIT+1);
                    if (data.length<=LIMIT) return parse(new String(data,UTF_8));
                }
            }
        }
        if (!q.online || q.artist.isBlank() || name.length()>512 || Thread.currentThread().isInterrupted()) return null;
        var url=URI.create("https://lrclib.net/api/search?track_name="+URLEncoder.encode(q.title,UTF_8)
                +"&artist_name="+URLEncoder.encode(q.artist,UTF_8));
        var http=(HttpURLConnection)url.toURL().openConnection();
        http.setConnectTimeout(3000);
        http.setReadTimeout(5000);
        http.setInstanceFollowRedirects(false);
        http.setRequestProperty("User-Agent","Nova Visuals (https://github.com/bangtony/nova-visuals)");
        try (var in=http.getInputStream()) {
            byte[] bytes=in.readNBytes(LIMIT+1);
            if (bytes.length>LIMIT) return null;
            String best=null;
            double delta=4;
            for (var result:JsonParser.parseString(new String(bytes,UTF_8)).getAsJsonArray()) {
                var item=result.getAsJsonObject();
                var text=item.get("syncedLyrics");
                if (text==null || text.isJsonNull() || text.getAsString().isBlank()
                        || !q.title.equalsIgnoreCase(item.get("trackName").getAsString())
                        || !q.artist.equalsIgnoreCase(item.get("artistName").getAsString())) continue;
                double diff=q.length<=0?0:Math.abs(item.get("duration").getAsDouble()-q.length);
                if (diff<delta) {
                    best=text.getAsString();
                    delta=diff;
                }
            }
            if (best==null) return null;
            var parsed=parse(best);
            if (parsed!=null && name.length()<=245 && !name.equals(".") && !name.equals("..")) cache(q.folder,name,best);
            return parsed;
        } finally { http.disconnect(); }
    }

    /** Cache fetched LRCLIB synced lyrics locally so repeat plays never hit the network. */
    static void cache(Path folder,String sanitizedName,String lrc) {
        try {
            var root=folder.toAbsolutePath().normalize();
            var file=root.resolve(sanitizedName+".lrc").normalize();
            if (!file.startsWith(root) || Files.exists(file)) return;
            Files.createDirectories(root);
            var tmp=Files.createTempFile(root,".nova-lyric-",".tmp");
            try {
                Files.writeString(tmp,lrc,UTF_8);
                Files.move(tmp,file);
            } catch (IOException e) {
                Files.deleteIfExists(tmp);
                throw e;
            }
        } catch (IOException ignored) {}
    }

    static Song parse(String lrc) {
        var stamp=Pattern.compile("\\[(\\d{1,4}):([0-5]\\d)(?:[.:](\\d{1,3}))?\\]");
        var syllable=Pattern.compile("<(\\d{1,4}):([0-5]\\d)(?:[.:](\\d{1,3}))?>");
        var offset=Pattern.compile("(?i)\\[offset:([+-]?\\d{1,7})\\]").matcher(lrc);
        double adjust=offset.find()?Integer.parseInt(offset.group(1))*.001:0;
        var lines=new ArrayList<Line>();
        for (String row:lrc.split("\\R")) {
            var m=stamp.matcher(row);
            int end=-1;
            while (m.find()) end=m.end()-1;
            if (end<0) continue;
            String raw=row.substring(end+1).strip();
            if (raw.length()>4096) continue;
            var tags=syllable.matcher(raw);
            var marks=new ArrayList<Mark>();
            var plain=new StringBuilder();
            while (tags.find()) {
                tags.appendReplacement(plain,"");
                double t=60*Integer.parseInt(tags.group(1))+Integer.parseInt(tags.group(2));
                if (tags.group(3)!=null) t+=Double.parseDouble("0."+tags.group(3));
                if (marks.isEmpty() || t-adjust>=marks.getLast().time) marks.add(new Mark(plain.length(),t-adjust));
            }
            String words=tags.appendTail(plain).toString().stripTrailing();
            if (words.length()>512) continue;
            var cues=marks.toArray(Mark[]::new);
            m.reset();
            double first=Double.NaN;
            while (m.find() && lines.size()<4096) {
                double seconds=60*Integer.parseInt(m.group(1))+Integer.parseInt(m.group(2));
                if (m.group(3)!=null) seconds+=Double.parseDouble("0."+m.group(3));
                if (Double.isNaN(first)) first=seconds;
                Mark[] shifted=cues;
                if (seconds!=first && cues.length!=0) {
                    shifted=new Mark[cues.length];
                    for (int i=0;i<cues.length;i++) shifted[i]=new Mark(cues[i].offset,cues[i].time+(seconds-first));
                }
                lines.add(new Line(seconds-adjust,words,shifted));
            }
        }
        if (lines.isEmpty()) return null;
        lines.sort(Comparator.comparingDouble(Line::time));
        return new Song(lines.toArray(Line[]::new),LyricStrip.W);
    }
}
