package nova.visuals;

import com.mojang.authlib.GameProfile;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * The skin of a player by the name. A world that does not check licenses, like one that is open for friends, tells nobody which skins its
 * players have, so the game shows everybody with one of its own. The skin then comes from the launcher, if it knows one, or from the account
 * of that name, the way the game itself asks for it. Main thread.
 */
final class Skins {
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final int MOST=128;
    private static final long AGAIN=300_000_000_000L;
    private static final Map<String,Skins> known=new LinkedHashMap<>(32,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Skins> oldest) { return size()>MOST; }
    };

    /** Not one of those that the game gives to everybody. */
    static boolean own(PlayerSkin skin) { return skin!=null && skin.body() instanceof ClientAsset.DownloadedTexture; }

    /** This skin until a better one is there. The mark of a licensed account finds it even after a change of the name. */
    static PlayerSkin of(String name,UUID id,PlayerSkin plain) {
        if (name==null || !NAME.matcher(name).matches()) return plain;
        var one=known.get(name);
        if (one==null) known.put(name,one=new Skins(name,id!=null && id.version()==4?id:null));
        var found=one.get();
        return found==null?plain:found;
    }
    /** For a player with a plain skin in the world. */
    static PlayerSkin of(PlayerInfo player,PlayerSkin plain) {
        var game=Minecraft.getInstance();
        if (!game.isSameThread()) return plain;
        var profile=player.getProfile();
        if (profile.name().equals(game.getUser().getName())) return Lobby.real(game);
        // On a server of strangers the skins are up to the server.
        var server=game.getCurrentServer();
        return game.hasSingleplayerServer() || server!=null && server.isLan()?of(profile.name(),profile.id(),plain):plain;
    }

    private final String name;
    private final UUID id;
    private final Supplier<PlayerSkin> launcher;
    private Supplier<PlayerSkin> account;
    private CompletableFuture<GameProfile> asked;
    private long askedAt;
    private Skins(String name,UUID id) {
        this.name=name;
        this.id=id;
        launcher=Minecraft.getInstance().getSkinManager().createLookup(new GameProfile(UUIDUtil.createOfflinePlayerUUID(name),name),false);
    }
    private PlayerSkin get() {
        var skin=launcher.get();
        if (own(skin)) return skin;
        if (account!=null) {
            skin=account.get();
            return own(skin)?skin:null;
        }
        var game=Minecraft.getInstance();
        long now=System.nanoTime();
        if (asked==null) {
            // Later again: there may have been no connection.
            if (askedAt!=0 && now-askedAt<AGAIN) return null;
            askedAt=now;
            var resolver=game.services().profileResolver();
            asked=CompletableFuture.supplyAsync(()->(id!=null?resolver.fetchById(id):resolver.fetchByName(name)).orElse(null),Util.nonCriticalIoPool());
        }
        if (!asked.isDone()) return null;
        GameProfile found=null;
        try { found=asked.getNow(null); }
        catch (RuntimeException failed) { /* Asked again later. */ }
        asked=null;
        if (found!=null) account=game.getSkinManager().createLookup(found,false);
        return null;
    }
}
