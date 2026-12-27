package nova.visuals;

import java.util.EnumSet;
import nova.visuals.TrackerDialog.Widget;
import static nova.visuals.TrackerDialog.Widget.*;
import static nova.visuals.ServerPolicy.Access.*;

public final class ServerPolicyTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var blocked=EnumSet.of(AUCTION_HELPER,AUCTION_FILTER,AUCTION_SELL,AUTO_SELL,AUTO_HEAL,
                AUTO_FIX,AUTO_COMMAND,AUTO_TOOL,AUTO_REFILL,KEY_COMMAND,ACCOUNT_SWITCHER);
        var limited=EnumSet.of(AUTO_SETHOME,KIT_COLLECTOR,FT_EVENTS,NO_RENDER,FULLBRIGHT,PREDICTION,
                CART_FINDER,ITEM_RADIUS,SPAWNER_ZONE,ENEMY,MINIMAP,ARROWS,NAMETAG,CHORUS_PREVIEW,
                TNT_TIMER,BEACON_RANGE,PEARL,SLOT_TIMER);
        for (String root:new String[]{"funtime.su","funtime.ru","holyworld.me","holyworld.ru"}) {
            var policy=root.startsWith("fun")?ServerPolicy.FUNTIME:ServerPolicy.HOLYWORLD;
            for (String host:new String[]{root,"play."+root,"  MC."+root.toUpperCase(java.util.Locale.ROOT)+".:25565 "})
                check(ServerPolicy.resolve(host)==policy,host);
            for (String host:new String[]{"fake"+root,root+".example.org","127.0.0.1:25565","[::1]:25565","",null})
                check(ServerPolicy.resolve(host)==ServerPolicy.DEFAULT,host);
            for (Widget widget:Widget.values()) {
                check(ServerPolicy.DEFAULT.access(widget)==ALLOWED,widget.name());
                boolean deny=blocked.contains(widget) || widget==COOLDOWNS && policy==ServerPolicy.FUNTIME;
                check(policy.blocks(widget)==deny,widget.name());
                check(policy.access(widget)==(deny?BLOCKED:limited.contains(widget)?LIMITED:ALLOWED),widget.name());
            }
        }
        System.out.println("PASS: domains, boundaries, all "+Widget.values().length+" widgets across three policies");
    }
}
