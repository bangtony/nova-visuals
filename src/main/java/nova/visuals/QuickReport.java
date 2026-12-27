package nova.visuals;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.player.Player;

/** A button on the death screen that reports the killer. A key does the same later. */
final class QuickReport extends Panel {
    private static final long FRESH=20_000_000_000L;
    private static final VarHandle CAUSE;
    static {
        try {
            CAUSE=MethodHandles.privateLookupIn(DeathScreen.class,MethodHandles.lookup()).findVarHandle(DeathScreen.class,"causeOfDeath",Component.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read the cause of the death",e);
        }
    }
    private final Text text=add(new Text("text","Command",MenuIcon.COMMAND,"/report {killer} cheats","/report {killer} cheats",200));
    private final Key key=add(new Key("key","By a key",0));
    private final HudTag tag=new HudTag();
    /** The last one who hit the player, and the last killer. */
    private String attacker,killer;
    private long attacked;
    private DeathScreen screen;
    private boolean sent;
    private float hover;
    private long last;
    private float left,top,right,bottom;

    QuickReport() {
        super("quick_report","Quick Report",MenuIcon.REPORT,
                "Get a button that reports your killer on the death screen, and a key for later.",
                "report cheater killer death скарга репорт жалоба убийца вбивця читер смерть");
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        attacker=killer=null;
        screen=null;
        tag.rest();
    }
    @Override void damaged(ClientboundDamageEventPacket packet) {
        var game=Minecraft.getInstance();
        if (game.player==null || packet.entityId()!=game.player.getId()) return;
        if (game.level.getEntity(packet.sourceCauseId()) instanceof Player other && other!=game.player) {
            attacker=other.getScoreboardName();
            attacked=System.nanoTime();
        }
    }
    @Override void pressed(Key pressed) { report(); }
    private boolean report() {
        String name=killer!=null?killer:attacker;
        if (name==null || !Helper.send(text.value.replace("{killer}",name))) return false;
        NotificationsHud.info(title,name);
        return true;
    }

    /** Who is named in the message of the death. Null when it was nobody. */
    private String who(DeathScreen screen) {
        var player=Minecraft.getInstance().player;
        if (player==null) return null;
        String own=player.getScoreboardName();
        if (CAUSE.get(screen) instanceof Component cause) {
            if (cause.getContents() instanceof TranslatableContents words && words.getArgs().length>1) {
                String name=words.getArgs()[1] instanceof Component other?other.getString():String.valueOf(words.getArgs()[1]);
                if (online(name)) return name;
            }
            // Servers write their own messages, but the name is in them.
            String all=cause.getString();
            for (var info:player.connection.getOnlinePlayers()) {
                String name=info.getProfile().name();
                if (!name.equals(own) && all.matches("(?s).*(?<![A-Za-z0-9_])"+java.util.regex.Pattern.quote(name)+"(?![A-Za-z0-9_]).*")) return name;
            }
        }
        return attacker!=null && System.nanoTime()-attacked<FRESH?attacker:null;
    }
    private static boolean online(String name) {
        var player=Minecraft.getInstance().player;
        return !name.equals(player.getScoreboardName()) && player.connection.getPlayerInfo(name)!=null;
    }

    /** Below the buttons of the death screen. */
    void draw(DeathScreen on,GuiGraphicsExtractor g,int mouseX,int mouseY) {
        if (screen!=on) {
            screen=on;
            killer=who(on);
            sent=false;
            hover=0;
            tag.rest();
        }
        if (killer==null || !tag.follow(true)) return;
        long now=System.nanoTime();
        double dt=Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        boolean over=inside(mouseX,mouseY);
        hover=HudText.toward(hover,over && !sent,dt,.12,.16);
        var style=HudSettings.style();
        int w=g.guiWidth(),h=g.guiHeight(),accent=HudTag.accent(style);
        float s=EnemyHud.unit(w,h)*1.15f*(1+.04f*HudText.smooth(hover)),y=Math.min(h/4f+124,h-HudTag.H*s-6);
        String words=sent?Lang.of("Report sent"):Lang.with("Report {0}",killer);
        float wide=HudText.ready()?(HudText.width(words,17.5f)+56)*s:0;
        left=w*.5f-wide*.5f;
        right=w*.5f+wide*.5f;
        top=y;
        bottom=y+HudTag.H*s;
        tag.draw(g,MenuIcon.REPORT,words,null,accent,Wings.mix(HudPaint.ink(style.light()),accent,sent?1:HudText.smooth(hover)),w*.5f,y,s,1,0);
    }
    private boolean inside(double x,double y) { return x>=left && x<right && y>=top && y<bottom; }
    boolean click(DeathScreen on,double x,double y) {
        if (screen!=on || killer==null || sent || !inside(x,y)) return false;
        UiSounds.play(UiSounds.Kind.CLICK);
        // The player is not alive here, but the chat works.
        sent=report();
        return true;
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        HelperStage.draw(g,opacity,style,HelperStage.Trigger.key(Lang.with("Report {0}","Steve")),text.value.replace("{killer}","Steve"),false);
    }
}
