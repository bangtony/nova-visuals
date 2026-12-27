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
    /** The width of the own picture of a world, and the longest one in Base64 that a service from before these pictures takes. */
    static final int ICON=192;
    private static final int OLD_PICTURE=5600;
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
    private record Here(String kind,String title,String address,Object picture,int later,String player,String skin,boolean slim,int count,int most,Outfit look,String room,int scene) {
        boolean same(Here o) {
            return o!=null && kind.equals(o.kind) && title.equals(o.title) && address.equals(o.address) && later==o.later && skin.equals(o.skin) && look.equals(o.look) && room.equals(o.room) && scene==o.scene;
        }
    }
    private Here sent;
    private String mark="";
    /** What the service said last. Null while it is one from before the lobby. */
    private String heard;
    private Future<Response> placing;
    private long placeAt,looked,entered;
    private int refused;
    private Object world;
    /** The longest picture that the service takes. */
    private int picture=OLD_PICTURE;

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
                picture=this.picture>OLD_PICTURE?WorldShot.of(game,now-entered):null;
                if (picture==null) picture=server.getWorldScreenshotFile().orElse(null);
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
        // Friends always get the real skin, whatever Name Protect shows here.
        var skin=Panels.NAME_PROTECT.hidesSkin()?real(game):mine(game);
        // The game takes the picture of a new world some time after one has entered it.
        return new Here(kind,line(title),address,picture,picture instanceof byte[]?2:game.level!=null && now-entered>45*SECOND?1:0,game.getUser().getName(),hash(skin),
                skin.model()==PlayerModelType.SLIM,count,most,owner.alerts[Friends.COSMETICS]?Outfit.own().sent(kept):Outfit.NOTHING,
                capeMost>0 && owner.alerts[Friends.COSMETICS] && kind.equals("server")?room(game):"",HudSettings.lobby());
    }
    /**
     * Players on the same server see the capes of each other. The service compares only this: a digest of the address, without the first
     * part of a longer name, because many servers have several. It is empty where nobody else can come.
     */
    private static String room(Minecraft game) {
        String server=Friends.here(game);
        if (server==null) return "";
        String host=server.replaceFirst(":\\d+$","");
        if (!host.matches("[0-9.]+")) {
            var parts=host.split("\\.");
            if (parts.length>2) host=parts[parts.length-2]+"."+parts[parts.length-1];
        } else host=server;
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(host.getBytes(UTF_8)),0,8); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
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
                refused=0;
            } catch (Exception e) {
                // Friends wait for this. It goes again soon, and less often while there is no network at all.
                sent=null;
                placeAt=now+Math.min(20,2<<Math.min(refused++,4))*SECOND;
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
        int room=picture;
        placing=owner.ask(()->{
            var fields=new HashMap<String,Object>();
            fields.put("op","place");
            fields.put("kind",next.kind);
            fields.put("title",next.title);
            fields.put("address",next.address);
            fields.put("icon",pack(next.picture,room));
            fields.put("player",next.player);
            fields.put("skin",next.skin);
            fields.put("slim",next.slim);
            fields.put("version",version);
            fields.put("count",next.count);
            fields.put("most",next.most);
            fields.put("look",next.look.pack());
            fields.put("room",next.room);
            fields.put("scene",next.scene);
            return fields;
        });
    }
    /** A worker. The picture of a world or a server, small enough to travel with every change. Small ones keep every pixel. */
    private static String pack(Object picture,int room) {
        try {
            byte[] bytes=picture instanceof byte[] own?own:picture instanceof Path path && Files.isRegularFile(path) && Files.size(path)<1<<20?Files.readAllBytes(path):null;
            var image=bytes==null?null:decode(bytes,512);
            if (image==null) return "";
            boolean old=room<=OLD_PICTURE;
            int most=old?4000:room/4*3;
            // The own picture of a world is ready to go.
            if (!old && bytes.length<=most && (bytes[0]&255)==0xff) return Base64.getEncoder().encodeToString(bytes);
            var small=square(image,old?64:Math.min(ICON,Math.max(image.getWidth(),image.getHeight())));
            if (!old && small.getWidth()<=64) {
                var out=new ByteArrayOutputStream();
                ImageIO.write(small,"png",out);
                if (out.size()<=most) return Base64.getEncoder().encodeToString(out.toByteArray());
            }
            var packed=jpeg(small,most);
            if (packed!=null) return Base64.getEncoder().encodeToString(packed);
        } catch (IOException | RuntimeException ignored) { /* Then there is no picture. */ }
        return "";
    }
    static BufferedImage square(BufferedImage image,int size) {
        var small=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
        var g=small.createGraphics();
        g.setColor(new Color(0x24222b));
        g.fillRect(0,0,size,size);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image,0,0,size,size,null);
        g.dispose();
        return small;
    }
    /** As good as it fits into so many bytes. Null when it does not fit at all. */
    static byte[] jpeg(BufferedImage image,int most) throws IOException {
        for (float quality=.92f;quality>.3f;quality-=.08f) {
            var out=new ByteArrayOutputStream();
            var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
            try (var stream=ImageIO.createImageOutputStream(out)) {
                var how=writer.getDefaultWriteParam();
                how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                how.setCompressionQuality(quality);
                writer.setOutput(stream);
                writer.write(null,new IIOImage(image,null,null),how);
            } finally { writer.dispose(); }
            if (out.size()<=most) return out.toByteArray();
        }
        return null;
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
        var skin=game.player==null?null:game.player.getSkin();
        // Many servers do not tell the game which skin the player has.
        return Skins.own(skin) || skin!=null && Panels.NAME_PROTECT.hidesSkin()?skin:real(game);
    }
    static PlayerSkin real(Minecraft game) {
        var profile=game.getGameProfile();
        if (own==null || !profile.equals(known)) {
            known=profile;
            own=game.getSkinManager().createLookup(profile,false);
        }
        var skin=own.get();
        // Without a license, or when the game has not reached the service at its start, the profile is empty.
        return Skins.own(skin) || profile.properties().containsKey("textures")?skin:Skins.of(profile.name(),profile.id(),skin);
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
            // The launcher or the account of this name may know more.
            return ()->Skins.of(player,null,plain);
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
    private Outfit look=Outfit.NOTHING;
    private State state=State.IDLE;
    private String visit="",problem="";
    /** The friend whose world the visit is about, and what was known of it. */
    private String aim="";
    private Place aimed;
    private Future<Response> looking,asking;
    private CompletableFuture<Tunnel> opening;
    private long lookAt,askAt,stateAt,seenAt;

    Place place() { return place; }
    State state(String friend) { return friend.equals(aim)?state:State.IDLE; }
    String problem() { return problem; }
    /** The service on the other side does not know lobbies yet. */
    boolean missing() { return owner.known() && heard==null && placing==null; }
    /** All six places are taken, so nobody else sees you there. */
    boolean full() { return full; }
    PlayerSkin friendSkin() { return skin==null?null:skin.get(); }
    /** The cosmetics of the friend. */
    Outfit friendLook() { return owner.alerts[Friends.COSMETICS]?look:Outfit.NOTHING; }

    // ---- Everybody else in the same lobby ----
    /** So many stand in one lobby together with you. */
    static final int ROOM=6;
    /** Whoever has come to you, and the others who have come to the friend. It never changes, only the skin comes later. */
    record Mate(String name,String status,Supplier<PlayerSkin> skin,Outfit look,String key) {}
    private List<Mate> crew=List.of();
    /** The mark at the service and the one of what is already here. Null while the service does not know lobbies of six. */
    private String party,met="";
    private Future<Response> meeting;
    /** The friend in whose lobby the player still stands during a conversation. */
    private String stay="";
    private long meetAt,openAt,stayAt;
    private boolean full;
    List<Mate> crew() { return crew; }
    private void meet(Minecraft game,long now) {
        // After a break nobody knows who is still there.
        if (now-openAt>10*SECOND) forgetCrew();
        openAt=now;
        if (!stay.isEmpty() && party!=null && now>stayAt) {
            stayAt=now+4*SECOND;
            String host=stay,known=place==null || place.mark()==null?"":place.mark();
            owner.ask(()->Map.of("op","lobby","peer",host,"mark",known)).thenAcceptAsync(r->{ if (stay.equals(host)) scene(r.scene()); },game);
        }
        if (meeting!=null) {
            if (!meeting.isDone()) return;
            try {
                var r=meeting.get();
                var next=new ArrayList<Mate>();
                if (r.crew()!=null) for (var mate:r.crew()) {
                    if (mate.name()==null || mate.player()==null || next.size()==ROOM-1) continue;
                    String key=mate.player()+" "+mate.skin()+" "+mate.slim();
                    Mate old=null;
                    for (var one:crew) if (one.name.equals(mate.name()) && one.key.equals(key)) old=one;
                    next.add(new Mate(mate.name(),mate.status()==null?"Online":mate.status(),old!=null?old.skin:skin(game,mate.player(),mate.skin(),mate.slim()),
                            Outfit.read(mate.look()),key));
                }
                crew=List.copyOf(next);
                met=r.party()==null?"":r.party();
                party=met;
                owner.changed();
            } catch (Exception e) { meetAt=now+3*SECOND; }
            meeting=null;
            return;
        }
        if (party==null || party.equals(met) || now<meetAt) return;
        meetAt=now+SECOND/2;
        meeting=owner.ask(()->Map.of("op","crew"));
    }
    // ---- The background: the host chooses it, and all guests see the same one ----
    /** The one of the host, or -1 while nobody knows it. */
    private int scene=-1;
    /** Friends can visit each other. Then the one who was visited first is still the host. */
    private boolean hosts;
    private boolean visits() { return !peer.isEmpty() || !stay.isEmpty(); }
    /** Only the host has the setting. */
    boolean chooses() { return !visits() || hosts; }
    int scene() { return chooses() || scene<0?HudSettings.lobby():scene; }
    private void scene(Scene now) {
        if (now==null) return;
        int next=now.id()<0 || now.id()>LobbyStage.GALAXY?LobbyStage.WINTER:now.id();
        if (next==scene && now.own()==hosts) return;
        scene=next;
        hosts=now.own();
        owner.changed();
    }
    /** The guests should not wait for the next place. */
    void chosen() {
        int own=HudSettings.lobby();
        if (!crew.isEmpty()) owner.ask(()->Map.of("op","scene","scene",own));
    }
    private void forgetScene() {
        scene=-1;
        hosts=false;
    }

    private void forgetCrew() {
        if (!crew.isEmpty()) owner.changed();
        crew=List.of();
        met="";
        meeting=null;
    }

    void enter(String friend) {
        cancel();
        peek("");
        full=false;
        stay="";
        peer=friend;
        forgetScene();
        place=null;
        skin=null;
        look=Outfit.NOTHING;
        // An answer about somebody else is not worth waiting for.
        looking=null;
        lookAt=0;
        seenAt=System.nanoTime();
    }
    /** The player goes away from the lobby. A question that nobody waits for any more is taken back. */
    void leave() { leave(false); }
    /** For a conversation the player only turns away. The others still see them there. */
    void leave(boolean talks) {
        cancel();
        peek("");
        if (talks && !peer.isEmpty()) stay=peer;
        else if (visits()) {
            stay="";
            forgetScene();
            if (party!=null) {
                owner.ask(()->Map.of("op","out"));
                forgetCrew();
            }
        }
        peer="";
        full=false;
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
        aim="";
        aimed=null;
    }
    private void turn(State next,String why) {
        if (state==next && problem.equals(why)) return;
        state=next;
        problem=why;
        stateAt=System.nanoTime();
        owner.changed();
    }

    // ---- A short look at what somebody else in the lobby plays ----
    private String peeked="";
    private Place peek;
    private Future<Response> peeking;
    private long peekAt;
    /** The friend whose window is open, or nobody. */
    String peeked() { return peeked; }
    Place peek() { return peek; }
    void peek(String friend) {
        if (peeked.equals(friend)) return;
        // A question at a door without a window is taken back.
        if (!peeked.isEmpty() && peeked.equals(aim) && state!=State.OPENING) cancel();
        peeked=friend;
        peek=null;
        peeking=null;
        peekAt=0;
        owner.changed();
    }
    private void peek(long now) {
        if (peeking!=null) {
            if (!peeking.isDone()) return;
            try {
                var fresh=peeking.get().lobby();
                if (fresh!=null && peeked.equals(fresh.peer()) && !fresh.same()) {
                    peek=fresh;
                    owner.changed();
                }
            } catch (Exception ignored) { /* What the list knows stays. */ }
            peeking=null;
            peekAt=now+2*SECOND;
        }
        if (now<peekAt || heard==null) return;
        String person=peeked,known=peek==null || peek.mark()==null?"":peek.mark();
        peeking=owner.ask(()->Map.of("op","peek","peer",person,"mark",known));
    }

    /** Why there is no way to this friend right now. Null when there is one. */
    String obstacle(Minecraft game) { return obstacle(game,peer,place); }
    String obstacle(Minecraft game,String peer,Place place) {
        var friend=owner.find(peer);
        if (friend==null || !friend.online()) return "Offline now";
        if (missing()) return friend.server().isEmpty()?"Not available yet":friend.server().equals(Friends.here(game))?"You are already here":null;
        if (place==null) return "";
        return switch(place.kind()) {
            case "server" -> !place.address().isEmpty() && place.address().equals(Friends.here(game))?"You are already here":null;
            case "world" -> !SharedConstants.getCurrentVersion().name().equals(place.version())?Lang.with("Needs Minecraft {0}",place.version()):friend.status().equals("Busy")?"Busy right now":null;
            case "private" -> Worlds.here(game,place.player())?"In your world":"A private game";
            case "menu" -> "Not in a world yet";
            default -> "Offline now";
        };
    }
    /** The large button. While the friend decides, it takes the question back. */
    void connect(Minecraft game) { connect(game,peer,place); }
    void connect(Minecraft game,String peer,Place place) {
        if (state==State.WAITING) {
            boolean same=peer.equals(aim);
            cancel();
            if (same) return;
        }
        if (state==State.OPENING || asking!=null || obstacle(game,peer,place)!=null) return;
        if (missing()) {
            Friends.join(owner.find(peer).server(),"",game);
            return;
        }
        if (place==null) return;
        if (place.kind().equals("server") && !place.address().isEmpty()) {
            Friends.join(place.address(),place.icon(),game);
            return;
        }
        aim=peer;
        aimed=place;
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
                var answer=looking.get();
                var fresh=answer.lobby();
                if (fresh!=null && peer.equals(fresh.peer())) scene(answer.scene());
                if (fresh!=null && peer.equals(fresh.peer()) && fresh.full()!=full) {
                    full=fresh.full();
                    owner.changed();
                }
                if (fresh!=null && fresh.peer()!=null && fresh.peer().equals(peer) && !fresh.same()) {
                    if (place==null || !fresh.player().equals(place.player()) || !fresh.skin().equals(place.skin()) || fresh.slim()!=place.slim())
                        skin=fresh.player().isEmpty()?skin:skin(game,fresh.player(),fresh.skin(),fresh.slim());
                    place=fresh;
                    // The mark also changes with things that take no part in the look.
                    var worn=Outfit.read(fresh.look());
                    if (!worn.equals(look)) look=worn;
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
        if (state==State.IDLE) return;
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
                String address="127.0.0.1:"+tunnel.port(),name=Lang.with("World of {0}",aim);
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
                    String address=v.address(),icon=aimed==null?"":aimed.icon();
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

    // ---- Who asks to come here, and who asks the player to come ----
    /** A friend in front of the door or one with an invitation, until the time is over. */
    static final class Guest {
        final Knock knock;
        /** So many stand in the lobby of the friend. 0 for somebody at the door. */
        final int company;
        final long since=System.nanoTime(),until;
        final Supplier<PlayerSkin> skin;
        boolean answered;
        Guest(Knock knock,int company,Minecraft game) {
            this.knock=knock;
            this.company=company;
            until=since+Math.clamp(knock.left(),1,60)*SECOND;
            skin=skin(game,knock.player(),knock.skin(),knock.slim());
        }
    }
    private List<Guest> guests=List.of();
    /** How the own invitations stand. Null while the service does not know any. */
    private Map<String,String> called;
    /** Nothing, "waiting", "accepted" or "declined". */
    String called(String friend) { return called==null?"":called.getOrDefault(friend,""); }
    boolean calls() { return called!=null; }
    private void called(Map<String,String> next) {
        if (java.util.Objects.equals(next,called)) return;
        var before=called;
        called=next;
        owner.changed();
        if (before==null || next==null) return;
        for (var one:next.entrySet()) {
            if (one.getValue().equals("waiting") || one.getValue().equals(before.get(one.getKey()))) continue;
            boolean yes=one.getValue().equals("accepted");
            owner.tell(yes?MenuIcon.CHECK:MenuIcon.CROSS,one.getKey(),yes?"Comes to your lobby":"Cannot come right now");
        }
    }
    void call(String friend,boolean wanted) {
        owner.ask(()->Map.of("op",wanted?"call":"uncall","peer",friend)).whenCompleteAsync((r,e)->{
            if (e==null) {
                var next=new HashMap<>(called==null?Map.of():called);
                if (wanted) next.put(friend,"waiting");
                else next.remove(friend);
                called=next;
                owner.said(wanted?Lang.with("Invited {0}",friend):"Invitation taken back",false);
            } else owner.said((e.getCause()==null?e:e.getCause()) instanceof Failure f?f.getMessage():"No connection. Try again",true);
        },Minecraft.getInstance());
    }

    /** After every answer of the service. */
    void heard(Response r) {
        if (placing==null) heard=r.mark();
        worn=r.worn();
        // Only the answers for the open page have it.
        if (r.party()!=null && meeting==null) party=r.party();
        if (r.picture()>0) picture=r.picture();
        capeMost=r.capes();
        called(r.called());
        var knocks=r.knocks()==null?List.<Knock>of():r.knocks();
        var calls=r.calls()==null?List.<Call>of():r.calls();
        if (knocks.isEmpty() && calls.isEmpty()) {
            guests=List.of();
            return;
        }
        var game=Minecraft.getInstance();
        var next=new ArrayList<Guest>();
        for (var knock:knocks) next.add(guest(knock,0,game));
        for (var c:calls) next.add(guest(new Knock(c.id(),c.name(),c.player(),false,c.skin(),c.slim(),c.left()),Math.max(1,c.count()),game));
        guests=next;
    }
    private Guest guest(Knock knock,int company,Minecraft game) {
        for (var old:guests) if (old.knock.id().equals(knock.id())) return old;
        return new Guest(knock,company,game);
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
        if (guest.company>0) {
            owner.ask(()->Map.of("op","answer","id",id,"yes",yes));
            if (yes) owner.visit(name,game);
            return;
        }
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

    // ---- What friends wear in the same world ----
    /** The mark at the service, and the one of what is already here. Null while the service does not know looks. */
    private String worn,dressed="";
    private Future<Response> dressing;
    private long dressAt;
    private void dress(Minecraft game,long now) {
        if (dressing!=null) {
            if (!dressing.isDone()) return;
            try {
                var r=dressing.get();
                var looks=new HashMap<String,Outfit>();
                if (r.looks()!=null) for (var one:r.looks()) {
                    var look=Outfit.read(one.look());
                    if (one.player()!=null && !look.empty()) looks.put(one.player(),look);
                }
                FriendLooks.wear(looks);
                dressed=r.worn()==null?"":r.worn();
            } catch (Exception e) { dressAt=now+5*SECOND; }
            dressing=null;
        }
        String wanted=worn==null || !owner.alerts[Friends.COSMETICS]?"":worn;
        if (wanted.equals(dressed) || now<dressAt) return;
        if (wanted.isEmpty()) {
            dressed="";
            FriendLooks.wear(Map.of());
        } else if (game.level!=null) {
            dressAt=now+SECOND;
            dressing=owner.ask(()->Map.of("op","looks"));
        }
    }

    // ---- Pictures on capes, and the capes of strangers ----
    /** The largest file that the service takes, or 0 while it is one from before the pictures. */
    private int capeMost;
    /** The picture that the service has. */
    private long kept;
    private Future<Response> keeping;
    private boolean asked;
    private long keepAt;
    private int unkept;
    boolean keepsCapes() { return capeMost>0; }
    long kept() { return kept; }
    /** The service gets the own picture before anybody hears of it. First it says whether it already has the file. */
    private void keep(long now) {
        if (keeping!=null) {
            if (!keeping.isDone()) return;
            try {
                long has=CapeArt.id(keeping.get().art());
                if (has!=0) {
                    kept=has;
                    asked=false;
                } else asked=true;
                unkept=0;
            } catch (Exception e) {
                asked=false;
                keepAt=now+Math.min(300,5L<<Math.min(unkept++,6))*SECOND;
            }
            keeping=null;
        }
        long art=Capes.art;
        if (capeMost==0 || art==0 || art==kept || !Capes.enabled || !Capes.own() || !owner.alerts[Friends.COSMETICS] || now<keepAt) return;
        String id=Long.toHexString(art);
        boolean whole=asked;
        keeping=owner.ask(()->whole?Map.of("op","cape","id",id,"data",Base64.getEncoder().encodeToString(CapeArt.own(art))):Map.of("op","cape","id",id));
    }
    private Future<Response> nearing;
    private long nearAt,nearAgain;
    private java.util.Set<String> beside=java.util.Set.of();
    private boolean strangers;
    /** Asks for the capes of the players who are here: soon when somebody new has come, and now and then for new capes. */
    private void near(Minecraft game,long now) {
        if (nearing!=null) {
            if (!nearing.isDone()) return;
            try {
                var looks=new HashMap<String,Outfit>();
                var all=nearing.get().near();
                if (all!=null) for (var one:all) {
                    var look=Outfit.read(one.look()).onlyCape();
                    if (one.player()!=null && !look.empty()) looks.put(one.player(),look);
                }
                FriendLooks.strangers(looks);
                strangers=true;
            } catch (Exception e) { nearAt=now+10*SECOND; }
            nearing=null;
        }
        if (now<nearAt) return;
        nearAt=now+2*SECOND;
        String room=capeMost==0 || !Capes.everyone || !owner.alerts[Friends.COSMETICS] || game.level==null || game.player==null?"":room(game);
        if (room.isEmpty()) {
            if (strangers) FriendLooks.strangers(Map.of());
            strangers=false;
            beside=java.util.Set.of();
            return;
        }
        var names=new java.util.HashSet<String>();
        for (var player:game.level.players()) if (player!=game.player && names.size()<60) names.add(player.getGameProfile().name());
        if (names.isEmpty() || beside.containsAll(names) && now<nearAgain) return;
        beside=names;
        nearAgain=now+20*SECOND;
        nearing=owner.ask(()->Map.of("op","looks","room",room,"near",names));
    }

    // ---- Every tick, and every frame of the page ----
    void update(Minecraft game,long now,boolean seen,boolean stage) {
        keep(now);
        place(game,now);
        dress(game,now);
        near(game,now);
        if (stage) {
            seenAt=now;
            meet(game,now);
            if (!peeked.isEmpty()) peek(now);
        }
        if (seen && !peer.isEmpty()) look(game,now);
        visit(game,now);
    }
    /** The account has gone. */
    void reset() {
        cancel();
        peer=stay="";
        forgetScene();
        full=false;
        party=null;
        forgetCrew();
        guests=List.of();
        called=null;
        picture=OLD_PICTURE;
        peek("");
        WorldShot.release();
        sent=null;
        mark="";
        heard=null;
        place=null;
        worn=null;
        dressed="";
        dressing=null;
        FriendLooks.wear(Map.of());
        capeMost=unkept=0;
        kept=keepAt=0;
        keeping=nearing=null;
        asked=strangers=false;
        beside=java.util.Set.of();
        FriendLooks.strangers(Map.of());
    }
}
