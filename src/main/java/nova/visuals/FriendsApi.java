package nova.visuals;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static java.nio.charset.StandardCharsets.UTF_8;

/** All blocking work here runs on a worker. No session or provider data goes into settings, FriendsVault keeps the session. */
final class FriendsApi {
    /** Another address is only for tests on this computer, like the ones of Updater. */
    private static final URI ROOT=URI.create(System.getProperty("nova.friends.api","https://nova-hub.fun/api/nova-friends/v1/"));
    /** A session belongs to the service that has given it. */
    static String service() { return ROOT.toString(); }
    /** Where the two sides of a visit meet, see Tunnel. */
    static URI worlds() { return URI.create("ws"+ROOT.toString().substring(4)+"world"); }
    static final String MICROSOFT="https://www.microsoft.com/link";
    private static final Gson JSON=new Gson();
    /** An older service does not send the last four. */
    record Contact(String name,String kind,String status,String note,int unread,long seen,String place,String game,Message last) {
        boolean friend() { return kind.equals("friends"); }
        boolean online() { return friend() && !status.equals("Offline"); }
        String server() { return place==null?"":place; }
        boolean world() { return "world".equals(game); }
    }
    record Message(long id,String text,boolean mine,long stamp,boolean read) {}
    /** What a friend plays. With the same mark as before only the mark comes. The picture is a small JPEG in Base64. */
    record Place(String peer,String mark,boolean same,String kind,String title,String address,String icon,String player,String skin,boolean slim,
                 String version,int count,int most) {
        Place {
            kind=text(kind);
            title=text(title);
            address=text(address);
            icon=text(icon);
            player=text(player);
            skin=text(skin);
            version=text(version);
        }
    }
    private static String text(String value) { return value==null?"":value; }
    /** The own question at the door of a friend, or the answer to somebody else's. */
    record Visit(String id,String state,String ticket,String address) {}
    /** Somebody who wants to come here. */
    record Knock(String id,String name,String player,boolean offline,String skin,boolean slim,int left) {}
    record Response(String error,String ticket,String state,String url,String userCode,@com.google.gson.annotations.SerializedName("wait") int delay,
                    String session,boolean register,String name,String status,String note,List<Contact> contacts,
                    String peer,List<Message> messages,boolean older,
                    String mark,String fresh,List<Knock> knocks,Place lobby,Visit visit) {}
    static final class Failure extends IOException {
        final boolean expired;
        Failure(String message,boolean expired) { super(message); this.expired=expired; }
    }

    static Response post(String session,Map<String,?> fields) throws IOException {
        var http=(HttpURLConnection)ROOT.toURL().openConnection();
        http.setInstanceFollowRedirects(false);
        http.setConnectTimeout(5500);
        http.setReadTimeout(22000);
        http.setUseCaches(false);
        http.setRequestMethod("POST");
        http.setRequestProperty("User-Agent","NovaVisuals/1.0");
        http.setRequestProperty("Content-Type","application/json; charset=utf-8");
        if (session!=null) http.setRequestProperty("Authorization","Bearer "+session);
        http.setDoOutput(true);
        boolean done=false;
        try {
            byte[] body=JSON.toJson(fields).getBytes(UTF_8);
            http.setFixedLengthStreamingMode(body.length);
            try (var out=http.getOutputStream()) { out.write(body); }
            int code=http.getResponseCode();
            if (code==401) throw new Failure("Please sign in again",true);
            if (code==429) throw new Failure("Please wait a moment",false);
            try (var in=code==200?http.getInputStream():http.getErrorStream()) {
                if (in==null) throw new IOException();
                byte[] text=in.readNBytes(1024*1024);
                done=text.length<1024*1024;
                var reply=JSON.fromJson(new String(text,UTF_8),Response.class);
                if (reply==null) throw new IOException();
                if (code!=200 || reply.error()!=null)
                    throw new Failure(reply.error()==null?"Service unavailable":reply.error(),code==401);
                return reply;
            }
        } catch (com.google.gson.JsonParseException e) { throw new IOException(e);
        } finally {
            // After a whole answer Java keeps the connection for the next question a few seconds later.
            if (!done) http.disconnect();
        }
    }

    static void open(String address) throws IOException {
        if (!address.startsWith("https://accounts.google.com/o/oauth2/v2/auth?") && !address.equals(MICROSOFT))
            throw new IOException();
        String url=URI.create(address).toASCIIString();
        String os=System.getProperty("os.name");
        ProcessBuilder browser=os.startsWith("Windows")?new ProcessBuilder("rundll32.exe","url.dll,FileProtocolHandler",url)
                :new ProcessBuilder(os.startsWith("Mac")?"open":"xdg-open",url);
        browser.redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    /** The loopback listener is bound before requesting the authorization URL. */
    static final class Callback implements AutoCloseable {
        private volatile ServerSocket listener;
        private volatile boolean closed;
        int bind() throws IOException {
            listener=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
            if (closed) { close(); throw new IOException(); }
            return listener.getLocalPort();
        }
        @Override public void close() {
            closed=true;
            if (listener!=null) try { listener.close(); } catch (IOException ignored) {}
        }
        String code(String expected) throws IOException {
            long end=System.nanoTime()+300_000_000_000L;
            while (System.nanoTime()<end) {
                listener.setSoTimeout((int)Math.clamp((end-System.nanoTime())/1_000_000,1,300000));
                try (var client=listener.accept()) {
                    client.setSoTimeout(2500);
                    var in=client.getInputStream();
                    var line=new StringBuilder();
                    for (int c; line.length()<8192 && (c=in.read())>=0 && c!='\n';) line.append((char)c);
                    if (!line.toString().startsWith("GET /nova/google-callback?")) continue;
                    URI target=URI.create(line.toString().split(" ",3)[1]);
                    var params=new HashMap<String,String>();
                    for (String pair:target.getRawQuery().split("&")) {
                        int mark=pair.indexOf('=');
                        if (mark>0) params.put(pair.substring(0,mark),URLDecoder.decode(pair.substring(mark+1),UTF_8));
                    }
                    if (!expected.equals(params.get("state"))) continue;
                    String code=params.get("code");
                    var out=client.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\n"+
                            "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\nNova Visuals | "+
                            (code==null?"Sign-in cancelled.":"Return to Friends to finish signing in.")).getBytes(StandardCharsets.UTF_8));
                    if (code==null) throw new Failure("Sign-in cancelled",false);
                    return code;
                } catch (IllegalArgumentException | SocketTimeoutException ignored) {}
            }
            throw new Failure("Sign-in expired",false);
        }
    }
}
