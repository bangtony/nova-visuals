package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Sets a home after a long teleport, in a new world or by a key. */
final class AutoSetHome extends Panel {
    private static final int TELEPORT=0,WORLD=1;
    private final Options when=add(new Options("when",names("After a teleport","In a new world"),icons(MenuIcon.PIN,MenuIcon.WORLD),true,false));
    private final Slider from=add(only(()->when.on(TELEPORT),new Slider("from","From"," m",50,3000,200,50)));
    private final Slider delay=add(Helper.time("delay","Delay",0,30,2,1));
    private final Text command=add(new Text("text","Command",MenuIcon.COMMAND,"/sethome home","/sethome home",256));
    private final Key key=add(new Key("key","By a key",0));
    private final Helper.Pause due=new Helper.Pause();
    private ClientLevel level;
    private Vec3 last;
    private int ticks;

    AutoSetHome() {
        super("auto_sethome","Auto Set Home",MenuIcon.HOME,
                "Set a home by itself after a teleport, or when you press a key.",
                "sethome rtp teleport дім телепорт точка дом хоум ртп");
        when.restrict(TELEPORT,WORLD);
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        due.stop();
        level=null;
        last=null;
        ticks=0;
    }
    @Override void pressed(Key pressed) { Helper.send(command.value); }
    @Override void tick(Minecraft game) {
        if (ServerPolicy.limited(widget)) { closed(); return; }
        var player=Helper.player(game);
        // A respawn is a jump as well, but nobody wants a home there.
        if (player==null) {
            closed();
            return;
        }
        var now=player.position();
        if (last!=null && ++ticks>60
                && (level!=game.level?when.on(WORLD):when.on(TELEPORT) && Math.hypot(now.x-last.x,now.z-last.z)>=from.value)) due.begin(delay.value);
        level=game.level;
        last=now;
        if (due.running() && due.over()) {
            due.stop();
            Helper.send(command.value);
        }
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        float reach=Math.max(from.value*1.6f,400);
        var trigger=when.on(TELEPORT)?new HelperStage.Trigger(MenuIcon.PIN,0,.86f,from.value/reach,way->Lang.unit(Math.round(way*reach)+" m"))
                :when.on(WORLD)?new HelperStage.Trigger(MenuIcon.WORLD,0,1,-1,way->Math.round(way*100)+"%")
                :HelperStage.Trigger.key(key.name(false));
        HelperStage.draw(g,opacity,style,trigger,command.value,false);
    }
}
