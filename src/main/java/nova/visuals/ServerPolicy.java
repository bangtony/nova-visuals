package nova.visuals;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import nova.visuals.TrackerDialog.Widget;

/** Local precautions, not a server attestation. Never write restrictions into a profile. */
enum ServerPolicy {
    DEFAULT, FUNTIME, HOLYWORLD;

    private record Match(String address,ServerPolicy policy) {}
    private static volatile Match last=new Match(null,DEFAULT);

    static ServerPolicy current() {
        var game=Minecraft.getInstance();
        var server=game==null?null:game.getCurrentServer();
        if (server==null || game.isLocalServer()) return DEFAULT;
        String address=server.ip;
        var match=last;
        if (match.address!=address) last=match=new Match(address,resolve(address));
        return match.policy;
    }

    static ServerPolicy resolve(String address) {
        if (address==null) return DEFAULT;
        String host=address.strip().toLowerCase(Locale.ROOT);
        int colon=host.indexOf(':');
        if (colon>=0) host=host.substring(0,colon).strip();
        if (host.endsWith(".")) host=host.substring(0,host.length()-1);
        if (domain(host,"funtime.su") || domain(host,"funtime.ru")) return FUNTIME;
        if (domain(host,"holyworld.me") || domain(host,"holyworld.ru")) return HOLYWORLD;
        return DEFAULT;
    }

    private static boolean domain(String host,String root) {
        return host.equals(root) || host.endsWith("."+root);
    }

    enum Access { ALLOWED, LIMITED, BLOCKED }

    static boolean limited(Widget widget) { return current().access(widget)==Access.LIMITED; }

    Access access(Widget widget) {
        if (this==DEFAULT || widget==null) return Access.ALLOWED;
        return switch (widget) {
            case AUCTION_HELPER, AUCTION_FILTER, AUCTION_SELL, AUTO_SELL, AUTO_HEAL,
                 AUTO_FIX, AUTO_COMMAND, AUTO_TOOL, AUTO_REFILL,
                 KEY_COMMAND, ACCOUNT_SWITCHER -> Access.BLOCKED;
            case AUTO_SETHOME, KIT_COLLECTOR, FT_EVENTS, NO_RENDER, FULLBRIGHT, PREDICTION,
                 CART_FINDER, ITEM_RADIUS, SPAWNER_ZONE, ENEMY, MINIMAP, ARROWS,
                 NAMETAG, CHORUS_PREVIEW, TNT_TIMER, BEACON_RANGE, PEARL, SLOT_TIMER -> Access.LIMITED;
            case AUTO_SPRINT, COORD_DROPPER, QUICK_REPORT, REGION_HELPER, PVP_SAVE,
                 SHARED_MARKS, TARGET_ESP, CUSTOM_HITBOX, MACE_HELPER, FREELOOK -> Access.ALLOWED;
            case COOLDOWNS -> this==FUNTIME?Access.BLOCKED:Access.ALLOWED;
            default -> Access.ALLOWED;
        };
    }

    boolean blocks(Widget widget) { return access(widget)==Access.BLOCKED; }
}
