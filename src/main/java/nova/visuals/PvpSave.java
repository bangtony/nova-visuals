package nova.visuals;

import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Keeps the player from leaving in a fight by accident. Whoever really wants to leave does it a second time. */
final class PvpSave extends Panel {
    private static final int BUTTON=0,COMMANDS=1,TIMER=2;
    private static final long AGAIN=3_000_000_000L;
    private final Options what=add(new Options("what",names("Leave button","Commands","Timer"),icons(MenuIcon.LOCK,MenuIcon.COMMAND,MenuIcon.CLOCK),true,true,true));
    private final Slider lasts=add(Helper.time("time","Fight lasts",5,60,15,1));
    private final Text commands=add(only(()->what.on(COMMANDS),new Text("commands","Commands",MenuIcon.COMMAND,"hub lobby spawn leave","hub lobby spawn",200)));
    private final Helper.Pause fight=new Helper.Pause();
    private final HudTag tag=new HudTag();
    /** What was held back last, and when. Only the same once more goes through. */
    private long asked;
    private String held="";
    private String left="";
    private int shown=-1;

    PvpSave() {
        super("pvp_save","PvP Save",MenuIcon.LOCK,
                "Do not leave the server or go to the hub by accident while you fight. Do it twice to leave anyway.",
                "fight leave quit combat hub пвп бій вихід выход бой хаб лив");
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        fight.stop();
        tag.rest();
        asked=0;
    }

    private void fight() { fight.begin(lasts.value); }
    /** Only people count, not a doll or a bot. */
    static boolean person(Entity other) {
        var player=Minecraft.getInstance().player;
        return other instanceof Player && other!=player && player.connection.getPlayerInfo(other.getUUID())!=null;
    }
    @Override void attacked(LocalPlayer player,Entity target) { if (person(target)) fight(); }
    @Override void damaged(ClientboundDamageEventPacket packet) {
        var game=Minecraft.getInstance();
        if (game.player!=null && packet.entityId()==game.player.getId() && person(game.level.getEntity(packet.sourceCauseId()))) fight();
    }
    private boolean fighting() {
        var game=Minecraft.getInstance();
        return effective() && Helper.player(game)!=null && fight.running() && !fight.over();
    }
    /** True when the player has to ask again. */
    private boolean stop(String word) {
        long now=System.nanoTime();
        if (asked!=0 && now-asked<AGAIN && held.equals(word)) {
            asked=0;
            return false;
        }
        asked=now;
        held=word;
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(Lang.of("You are fighting.")+" "+Lang.of(word+" again to leave")).withColor(HudSettings.style().visibleAccent()&0xffffff),false);
        NotificationsHud.info(title,word+" again to leave");
        return true;
    }
    /** The game is about to leave the world. */
    boolean leaving() {
        var game=Minecraft.getInstance();
        if (!what.on(BUTTON) || !fighting() || !(game.gui.screen() instanceof PauseScreen)) return false;
        if (!stop("Click")) return false;
        // The button of the old one has switched itself off.
        game.gui.setScreen(new PauseScreen(true));
        return true;
    }
    boolean command(String line) {
        if (!what.on(COMMANDS) || !fighting()) return false;
        String word=word(line);
        for (var one:commands.value.split("[\\s,;]+")) if (!one.isEmpty() && word(one).equals(word)) return stop("Send it");
        return false;
    }
    private static String word(String line) {
        line=line.strip().toLowerCase(Locale.ROOT);
        if (line.startsWith("/")) line=line.substring(1);
        int end=line.indexOf(' ');
        return end<0?line:line.substring(0,end);
    }

    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var game=Minecraft.getInstance();
        if (game.gameRenderer.gameRenderState().guiRenderState.isHudHidden || game.gui.screen() instanceof NovaScreen) return;
        boolean visible=what.on(TIMER) && fighting();
        if (!tag.follow(visible)) return;
        int now=visible?Helper.seconds(fight.left()):shown;
        if (now!=shown) {
            shown=now;
            left=Helper.time(now);
        }
        var style=HudSettings.style();
        int w=g.guiWidth(),h=g.guiHeight();
        float unit=EnemyHud.unit(w,h);
        tag.draw(g,MenuIcon.LOCK,left,null,HudTag.accent(style),HudPaint.ink(style.light()),w*.5f,HudTag.place(h,unit,1.1f),unit*1.1f,1,0);
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        String first="hub";
        for (var one:commands.value.split("[\\s,;]+")) if (!one.isEmpty()) { first=word(one); break; }
        HelperStage.draw(g,opacity,style,new HelperStage.Trigger(MenuIcon.SWORDS,1,.4f,-1,now->Helper.time(Helper.seconds(now*lasts.value))),"/"+first,what.on(COMMANDS));
    }
}
