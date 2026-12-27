package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Small things that the helpers have in common. Main thread. */
final class Helper {
    private Helper() {}

    /** The player when they can do something: alive, in a world, connected. */
    static LocalPlayer player(Minecraft game) {
        var player=game.player;
        return player==null || game.level==null || player.connection==null || !player.isAlive()?null:player;
    }
    /** A line that begins with a slash is a command. An empty one is not sent. */
    static boolean send(String line) {
        var player=Minecraft.getInstance().player;
        line=line.strip();
        if (player==null || player.connection==null || line.isEmpty() || line.equals("/")) return false;
        if (line.length()>256) line=line.substring(0,256);
        if (line.startsWith("/")) player.connection.sendCommand(line.substring(1));
        else player.connection.sendChat(line);
        return true;
    }
    /** A card of the notifications, or the line above the hotbar when they are off. */
    static void tell(String title,String words) {
        if (NotificationsHud.enabled) NotificationsHud.info(title,words);
        else Minecraft.getInstance().gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(Lang.of(title)+": "+Lang.of(words)),false);
    }
    /** 45 s, 1:30. */
    static String time(int seconds) { return seconds<60?Lang.unit(seconds+" s"):seconds/60+(seconds%60<10?":0":":")+seconds%60; }
    static int seconds(double left) { return (int)Math.ceil(Math.max(0,left)-1e-3); }

    /** A slider with a time. */
    static Panel.Slider time(String key,String label,int min,int max,int initial,int step) {
        return new Panel.Slider(key,label," s",min,max,initial,step) {
            @Override String display() { return time(value); }
        };
    }

    /** Something that may only happen again after a while. */
    static final class Pause {
        private long until;
        boolean over() { return until==0 || System.nanoTime()-until>=0; }
        void begin(double seconds) {
            until=System.nanoTime()+(long)(seconds*1e9);
            if (until==0) until=1;
        }
        boolean running() { return until!=0; }
        double left() { return until==0?0:(until-System.nanoTime())*1e-9; }
        void stop() { until=0; }
    }
}
