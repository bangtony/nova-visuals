package nova.visuals;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import nova.visuals.FriendsApi.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The lobby: what this game tells friends about itself, what a friend plays right now, the way to them, and who stands in front of
 * the own world. The game thread alone changes it.
 */
final class Lobby {
    private static final long SECOND=1_000_000_000L;
    static final int ICON=64;
    private static final Pattern HASH=Pattern.compile("[0-9a-f]{16,64}");

    enum State {
        /** Nothing is asked yet. */ IDLE,
        /** The friend sees the card and has not answered. */ WAITING,
        /** The friend has said yes. */ OPENING,
        DECLINED,
        FAILED
    }

    private final Friends owner;
    Lobby(Friends owner) { this.owner=owner; }

    // ---- What friends see of this game ----
    /** Everything that is known without reading a file. The picture is a path or the bytes that the game already has. */
    private record Here(String kind,String title,String address,Object picture,boolean later,String player,String skin,boolean slim,int count,int most) {
        boolean same(Here o) { return o!=null && kind.equals(o.kind) && title.equals(o.title) && address.equals(o.address) && later==o.later && skin.equals(o.skin); }
    }
    private Here sent;
    private String mark="";
    /** What the service said last. Null while it is one from before the lobby. */
    private String heard;
    private Future<Response> placing;
    private long placeAt,looked,entered;
    private Object world;

    private Here here(Minecraft game,long now) {
        if (world!=game.level) {
            if (world==null || game.level==null) entered=now;
            world=game.level;
        }
        String kind="menu",title="",address="";
        Object picture=null;
        int count=0,most=0;
        boolean shares=owner.alerts[Friends.SERVER];
        if (game.level!=null && game.isLocalServer()) {
            var server=game.getSingleplayerServer();
            kind="world";
            if (shares && server!=null) {
                title=server.getWorldData().getLevelName();
                picture=server.getWorldScreenshotFile().orElse(null);
                count=server.getPlayerCount();
                most=server.getMaxPlayers();
            }
        } else if (game.level!=null) {
            String server=Friends.here(game);
            kind=server==null?"private":"server";
            if (shares && server!=null) {
                title=address=server;
                picture=game.getCurrentServer().getIconBytes();
                if (game.getConnection()!=null) count=game.getConnection().getListedOnlinePlayers().size();
            }
        }
        var skin=mine(game);
        // The game takes the picture of a new world some time after one has entered it.
        return new Here(kind,line(title),address,picture,game.level!=null && now-entered>45*SECOND,game.getUser().getName(),hash(skin),
                skin.model()==PlayerModelType.SLIM,count,most);
    }
    /** One line that the service accepts. */
    private static String line(String text) {
        var out=new StringBuilder();
        text.codePoints().filter(c->!Character.isISOControl(c) && Character.isDefined(c) && Character.getType(c)!=Character.FORMAT && Character.getType(c)!=Character.PRIVATE_USE
                && Character.getType(c)!=Character.SURROGATE).limit(48).forEach(out::appendCodePoint);
        return out.toString().strip();
    }
    private void place(Minecraft game,long now) {
        if (placing!=null) {
            if (!placing.isDone()) return;
            try {
                String answer=placing.get().mark();
                heard=mark=answer==null?"":answer;
            } catch (Exception e) {
                sent=null;
                placeAt=now+20*SECOND;
            }
            placing=null;
        }
        if (heard==null || now<placeAt || now-looked<SECOND) return;
        looked=now;
        var next=here(game,now);
        // Somebody who joins or leaves is no reason to hurry.
        boolean lost=!heard.equals(mark);
        if (!lost && next.same(sent) && (next.count==sent.count || now-placeAt<25*SECOND)) return;
        sent=next;
        placeAt=now+4*SECOND;
        // The answer of the service that is on its way does not know this place yet.
        heard=mark="";
        String version=SharedConstants.getCurrentVersion().name();
        placing=owner.ask(()->{
            var fields=new HashMap<String,Object>();
            fields.put("op","place");
            fields.put("kind",next.kind);
            fields.put("title",next.title);
            fields.put("address",next.address);
            fields.put("icon",pack(next.picture));
            fields.put("player",next.player);
            fields.put("skin",next.skin);
            fields.put("slim",next.slim);
            fields.put("version",version);
            fields.put("count",next.count);
            fields.put("most",next.most);
            return fields;
        });
    }
    /** A worker. The picture of a world or a server, small enough to travel with every change. */
    private static String pack(Object picture) {
        try {
            byte[] bytes=picture instanceof byte[] own?own:picture instanceof Path path && Files.isRegularFile(path) && Files.size(path)<1<<20?Files.readAllBytes(path):null;
            var image=bytes==null?null:decode(bytes,512);
            if (image==null) return "";
            var small=new BufferedImage(ICON,ICON,BufferedImage.TYPE_INT_RGB);
            var g=small.createGraphics();
            g.setColor(new Color(0x24222b));
            g.fillRect(0,0,ICON,ICON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image,0,0,ICON,ICON,null);
            g.dispose();
            for (float quality=.88f;quality>.3f;quality-=.14f) {
                var out=new ByteArrayOutputStream();
                var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
                try (var stream=ImageIO.createImageOutputStream(out)) {
                    var how=writer.getDefaultWriteParam();
                    how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    how.setCompressionQuality(quality);
                    writer.setOutput(stream);
                    writer.write(null,new IIOImage(small,null,null),how);
                } finally { writer.dispose(); }
                if (out.size()<=4000) return Base64.getEncoder().encodeToString(out.toByteArray());
            }
        } catch (IOException | RuntimeException ignored) { /* Then there is no picture. */ }
        return "";
    }
    /** A picture that somebody else has sent: its size is read before anything is unpacked. */
    static BufferedImage decode(byte[] bytes,int most) throws IOException {
        try (var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            var reader=readers.next();
            try {
                reader.setInput(in,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                return w<1 || h<1 || w>most || h>most?null:reader.read(0);
            } finally { reader.dispose(); }
        }
    }

    // ---- Skins ----
    private static GameProfile known;
    private static Supplier<PlayerSkin> own;
    static PlayerSkin mine(Minecraft game) {
        if (game.player!=null) return game.player.getSkin();
        var profile=game.getGameProfile();
        if (own==null || !profile.equals(known)) {
            known=profile;
            own=game.getSkinManager().createLookup(profile,false);
        }
        return own.get();
    }
    private static String hash(PlayerSkin skin) {
        if (!(skin.body() instanceof ClientAsset.DownloadedTexture t)) return "";
        String name=t.url().substring(t.url().lastIndexOf('/')+1);
        return HASH.matcher(name).matches()?name:"";
    }
    /** The skin of a friend comes from the server of Minecraft, like the ones of all players. The service knows only its name. */
    static Supplier<PlayerSkin> skin(Minecraft game,String player,String hash,boolean slim) {
        var id=UUIDUtil.createOfflinePlayerUUID(player==null?"":player);
        if (hash==null || !HASH.matcher(hash).matches()) {
            var plain=DefaultPlayerSkin.get(id);
            return ()->plain;
        }
        String json="{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/"+hash+"\""+(slim?",\"metadata\":{\"model\":\"slim\"}":"")+"}}}";
        var textures=new Property("textures",Base64.getEncoder().encodeToString(json.getBytes(UTF_8)));
        return game.getSkinManager().createLookup(new GameProfile(UUID.nameUUIDFromBytes((hash+slim).getBytes(UTF_8)),player,
                new PropertyMap(ImmutableMultimap.of("textures",textures))),false);
    }

    // ---- The lobby with a friend ----
    private String peer="";
    private Place place;
    private Supplier<PlayerSkin> skin;
    private State state=State.IDLE;
    private String visit="",problem="";
    private Future<Response> looking,asking;
    private CompletableFuture<Tunnel> opening;
    private long lookAt,askAt,stateAt,seenAt;

    Place place() { return place; }
    State state() { return state; }
    String problem() { return problem; }
    /** The service on the other side does not know lobbies yet. */
    boolean missing() { return owner.known() && heard==null && placing==null; }
    PlayerSkin friendSkin() { return skin==null?null:skin.get(); }

    void enter(String friend) {
        leave();
        peer=friend;
        place=null;
        skin=null;
        lookAt=0;
        seenAt=System.nanoTime();
    }
    /** The player goes away from the lobby. A question that nobody waits for any more is taken back. */
    void leave() {
        cancel();
        peer="";
    }
    private void cancel() {
        if (state==State.WAITING && !visit.isEmpty()) {
            String id=visit;
            owner.ask(()->Map.of("op","leave","id",id));
        }
        if (opening!=null) opening.thenAccept(Tunnel::close);
        opening=null;
        asking=null;
        visit="";
        turn(State.IDLE,"");
    }
    private void turn(State next,String why) {
        if (state==next && problem.equals(why)) return;
        state=next;
        problem=why;
        stateAt=System.nanoTime();
        owner.changed();
    }

    /** Why there is no way to this friend right now. Null when there is one. */
    String obstacle(Minecraft game) {
        var friend=owner.find(peer);
        if (friend==null || !friend.online()) return "Offline now";
        if (missing()) return friend.server().isEmpty()?"Not available yet":friend.server().equals(Friends.here(game))?"You are already here":null;
        if (place==null) return "";
        return switch(place.kind()) {
            case "server" -> !place.address().isEmpty() && place.address().equals(Friends.here(game))?"You are already here":null;
            case "world" -> !SharedConstants.getCurrentVersion().name().equals(place.version())?"Needs Minecraft "+place.version():friend.status().equals("Busy")?"Busy right now":null;
            case "private" -> Worlds.here(game,place.player())?"In your world":"A private game";
            case "menu" -> "Not in a world yet";
            default -> "Offline now";
        };
    }
    /** The large button. While the friend decides, it takes the question back. */
    void connect(Minecraft game) {
        if (state==State.WAITING) {
            cancel();
            return;
        }
        if (state==State.OPENING || asking!=null || obstacle(game)!=null) return;
        if (missing()) {
            Friends.join(owner.find(peer).server(),"",game);
            return;
        }
        if (place==null) return;
        if (place.kind().equals("server") && !place.address().isEmpty()) {
            Friends.join(place.address(),place.icon(),game);
            return;
        }
        String person=peer,player=game.getUser().getName();
        // Without a licence the servers of Minecraft cannot confirm the player, so the world has to know it.
        boolean offline=game.getUser().getAccessToken().length()<100;
        asking=owner.ask(()->Map.of("op","knock","peer",person,"player",player,"offline",offline));
        turn(State.WAITING,"");
    }

    private void look(Minecraft game,long now) {
        if (looking!=null) {
            if (!looking.isDone()) return;
            try {
                var fresh=looking.get().lobby();
                if (fresh!=null && fresh.peer()!=null && fresh.peer().equals(peer) && !fresh.same()) {
                    if (place==null || !fresh.player().equals(place.player()) || !fresh.skin().equals(place.skin()) || fresh.slim()!=place.slim())
                        skin=fresh.player().isEmpty()?skin:skin(game,fresh.player(),fresh.skin(),fresh.slim());
                    place=fresh;
                    owner.changed();
                }
            } catch (Exception ignored) { /* Friends already says that there is no connection. */ }
            looking=null;
            lookAt=now+2*SECOND;
        }
        if (now<lookAt || heard==null) return;
        String person=peer,known=place==null || place.mark()==null?"":place.mark();
        looking=owner.ask(()->Map.of("op","lobby","peer",person,"mark",known));
    }
    private void visit(Minecraft game,long now) {
        if (state==State.WAITING && now-seenAt>4*SECOND) {
            // Whoever has closed the menu does not want to be pulled out of the game a minute later.
            cancel();
            return;
        }
        if ((state==State.DECLINED || state==State.FAILED) && now-stateAt>6*SECOND) turn(State.IDLE,"");
        if (state==State.OPENING && opening!=null && opening.isDone()) {
            var done=opening;
            opening=null;
            try {
                var tunnel=done.join();
                turn(State.IDLE,"");
                String address="127.0.0.1:"+tunnel.port(),name="World of "+peer;
                // This may be in the middle of a frame of the menu, which has to end before its screen goes.
                game.schedule(()->{
                    Worlds.leave(tunnel);
                    if (!Friends.connect(address,new ServerData(name,address,ServerData.Type.LAN),game)) tunnel.close();
                });
            } catch (RuntimeException e) { turn(State.FAILED,"This world did not open"); }
            return;
        }
        if (asking!=null) {
            if (!asking.isDone()) return;
            var done=asking;
            asking=null;
            askAt=now+SECOND;
            try { answer(done.get().visit()); }
            catch (Exception e) {
                if (e.getCause() instanceof Failure f) turn(State.FAILED,f.getMessage());
                else if (visit.isEmpty()) turn(State.FAILED,"No connection. Try again");
            }
            return;
        }
        if (state!=State.WAITING || now<askAt) return;
        String id=visit;
        asking=owner.ask(()->Map.of("op","visit","id",id));
    }
    private void answer(Visit v) {
        switch(v==null?"gone":v.state()) {
            case "waiting" -> visit=v.id();
            case "approved" -> {
                visit="";
                if (v.address()!=null && !v.address().isEmpty()) {
                    turn(State.IDLE,"");
                    String address=v.address(),icon=place==null?"":place.icon();
                    var game=Minecraft.getInstance();
                    game.schedule(()->Friends.join(address,icon,game));
                    return;
                }
                turn(State.OPENING,"");
                opening=Tunnel.guest(FriendsApi.worlds(),v.ticket());
            }
            case "declined" -> {
                visit="";
                turn(State.DECLINED,"");
            }
            default -> {
                visit="";
                turn(State.FAILED,"No answer this time");
            }
        }
    }

    // ---- Who asks to come here ----
    /** A friend in front of the door, until the time is over. */
    static final class Guest {
        final Knock knock;
        final long since=System.nanoTime(),until;
        final Supplier<PlayerSkin> skin;
        boolean answered;
        Guest(Knock knock,Minecraft game) {
            this.knock=knock;
            until=since+Math.clamp(knock.left(),1,60)*SECOND;
            skin=skin(game,knock.player(),knock.skin(),knock.slim());
        }
    }
    private List<Guest> guests=List.of();

    /** After every answer of the service. */
    void heard(String serviceMark,List<Knock> knocks) {
        if (placing==null) heard=serviceMark;
        if (knocks==null || knocks.isEmpty()) {
            guests=List.of();
            return;
        }
        var game=Minecraft.getInstance();
        var next=new ArrayList<Guest>();
        for (var knock:knocks) {
            Guest guest=null;
            for (var old:guests) if (old.knock.id().equals(knock.id())) guest=old;
            next.add(guest==null?new Guest(knock,game):guest);
        }
        guests=next;
    }
    /** The one whose card is on the screen. */
    Guest guest() {
        if (guests.isEmpty()) return null;
        long now=System.nanoTime();
        for (var guest:guests) if (!guest.answered && now<guest.until) return guest;
        return null;
    }
    void decide(Guest guest,boolean yes,Minecraft game) {
        if (guest.answered) return;
        guest.answered=true;
        String id=guest.knock.id(),name=guest.knock.name();
        if (!yes) {
            owner.ask(()->Map.of("op","reply","id",id,"yes",false));
            return;
        }
        String server=game.isLocalServer()?null:Friends.here(game);
        if (server!=null) {
            owner.ask(()->Map.of("op","reply","id",id,"yes",true,"address",server));
            NotificationsHud.friend(MenuIcon.SIGN_IN,name,"Is on the way to you");
            return;
        }
        var who=new Worlds.Guest(guest.knock.player(),guest.knock.offline());
        Worlds.open(game).thenCompose(port->owner.ask(()->Map.of("op","reply","id",id,"yes",true)).thenCompose(r->{
            var v=r.visit();
            if (v==null || v.ticket()==null || v.ticket().isEmpty()) throw new IllegalStateException("The guest has gone");
            return Worlds.admit(port,v.ticket(),who);
        })).whenCompleteAsync((tunnel,e)->{
            if (e==null) {
                Worlds.keep(tunnel);
                NotificationsHud.friend(MenuIcon.SIGN_IN,name,"Is on the way to you");
            } else {
                System.err.println("[Nova Visuals] A guest could not come in: "+(e.getCause()==null?e:e.getCause()));
                NotificationsHud.friend(MenuIcon.SIGN_IN,name,"Could not come in");
            }
        },game);
    }

    // ---- Every tick, and every frame of the page ----
    void update(Minecraft game,long now,boolean seen) {
        place(game,now);
        if (peer.isEmpty()) return;
        if (seen) {
            seenAt=now;
            look(game,now);
        }
        visit(game,now);
    }
    /** The account has gone. */
    void reset() {
        leave();
        guests=List.of();
        sent=null;
        mark="";
        heard=null;
        place=null;
    }
}
