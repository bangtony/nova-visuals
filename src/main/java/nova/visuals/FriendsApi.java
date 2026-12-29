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
    /** An older service does not send the last five. The title is the name of the world. */
    record Contact(String name,String kind,String status,String note,int unread,long seen,String place,String game,String title,Message last) {
        boolean friend() { return kind.equals("friends"); }
        boolean online() { return friend() && !status.equals("Offline"); }
        String server() { return place==null?"":place; }
        boolean world() { return "world".equals(game); }
        /** In a world or on a server that friends may see. */
        boolean plays() { return online() && (world() || !server().isEmpty()); }
    }
    record Message(long id,String text,boolean mine,long stamp,boolean read) {}
    /** What a friend plays. With the same mark as before only the mark comes. The picture is a small JPEG or PNG in Base64. */
    record Place(String peer,String mark,boolean same,String kind,String title,String address,String icon,String player,String skin,boolean slim,
                 String version,int count,int most,String look,boolean full) {
        Place {
            kind=text(kind);
            title=text(title);
            address=text(address);
            icon=text(icon);
            player=text(player);
            skin=text(skin);
            version=text(version);
            look=text(look);
        }
    }
    private static String text(String value) { return value==null?"":value; }
    /** The own question at the door of a friend, or the answer to somebody else's. */
    record Visit(String id,String state,String ticket,String address) {}
    /** Somebody who wants to come here. */
    record Knock(String id,String name,String player,boolean offline,String skin,boolean slim,int left) {}
    /** A friend who asks the player into the own lobby, where so many already stand. */
    record Call(String id,String name,String player,String skin,boolean slim,int count,int left) {}
    /** What a friend wears, see Outfit. The player is the name in the game. */
    record Worn(String player,String look) {}
    /** Somebody who stands in the same lobby. */
    record Mate(String name,String status,String player,String skin,boolean slim,String look) {}
    record Response(String error,String ticket,String state,String url,String userCode,@com.google.gson.annotations.SerializedName("wait") int delay,
                    String session,boolean register,String name,String status,String note,List<Contact> contacts,
                    String peer,List<Message> messages,boolean older,
                    String mark,String fresh,List<Knock> knocks,Place lobby,Visit visit,String worn,List<Worn> looks,String party,List<Mate> crew,
                    List<Call> calls,Map<String,String> called,int picture,int capes,String art,String data,List<Worn> near,Scene scene,List<Waypoints.Signal> signals,List<Graffiti.Spray> sprays,
                    String code,Map<String,String> config) {}
    /** The background of a lobby, see LobbyStage, and whether this player is its host. */
    record Scene(int id,boolean own) {}
    static final class Failure extends IOException {
        final boolean expired;
        Failure(String message,boolean expired) { super(message); this.expired=expired; }
    }

    /** Short questions that can be asked twice without harm. */
    private static final java.util.Set<String> AGAIN=java.util.Set.of("ping","sync","place","lobby","looks","crew","out","visit","knock","leave","send","status","peek","call","uncall","answer","art","scene","config","publish_config");
    /**
     * Some networks swallow a connection after a few seconds, and nobody hears of it. So every question has a connection of its own, and
     * a short one that stays without an answer is asked once more.
     */
    static Response post(String session,Map<String,?> fields) throws IOException {
        if (!AGAIN.contains(String.valueOf(fields.get("op")))) return send(session,fields,5500,22000);
        try { return send(session,fields,3500,5000); }
        catch (Failure e) { throw e; }
        catch (IOException e) { return send(session,fields,5000,8000); }
    }
    private static Response send(String session,Map<String,?> fields,int connect,int read) throws IOException {
        var http=(HttpURLConnection)ROOT.toURL().openConnection();
        http.setInstanceFollowRedirects(false);
        http.setConnectTimeout(connect);
        http.setReadTimeout(read);
        http.setRequestProperty("Connection","close");
        http.setUseCaches(false);
        http.setRequestMethod("POST");
        http.setRequestProperty("User-Agent","NovaVisuals/1.0");
        http.setRequestProperty("Content-Type","application/json; charset=utf-8");
        if (session!=null) http.setRequestProperty("Authorization","Bearer "+session);
        http.setDoOutput(true);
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
                var reply=JSON.fromJson(new String(text,UTF_8),Response.class);
                if (reply==null) throw new IOException();
                if (code!=200 || reply.error()!=null)
                    throw new Failure(reply.error()==null?"Service unavailable":reply.error(),code==401);
                return reply;
            }
        } catch (com.google.gson.JsonParseException e) { throw new IOException(e);
        } finally { http.disconnect(); }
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
