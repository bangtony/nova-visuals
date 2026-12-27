package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;

/** Shows where a chorus fruit can take the player. ChorusZone finds the places and draws them. */
final class ChorusPreview extends Panel {
    private static final int MAIN=0,OFF=1,ALWAYS=2;
    static final int SPOTS=0,BORDER=1;
    static final int DISTANCE=0,CHANCE=1,OWN=2;

    private final Options when=add(new Options("when",names("Main hand","Off hand","Always"),
            icons(MenuIcon.HANDS,MenuIcon.SWAP,MenuIcon.EYE),true,true,false));
    final Options shape=add(new Options("shape",names("Landing spots","Border"),
            icons(MenuIcon.CHORUS,MenuIcon.REGION),true,true));
    final Choice colors=add(new Choice("colors",names("Distance","Chance","Own color"),
            icons(MenuIcon.RADIUS,MenuIcon.DICE,MenuIcon.BRUSH),DISTANCE));
    private final Slider opacity=add(new Slider("opacity","Opacity","%",10,80,40,5));
    private final Tint tint=only(()->colors.value==OWN,add(new Tint("color")));
    private final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova chorus zone");
    private final ChorusZone.Look look=new ChorusZone.Look();

    private ClientLevel world;
    private int bx,by,bz;
    private double x,y,z,time;
    private long last;

    ChorusPreview() {
        super("chorus_preview","Chorus Preview",MenuIcon.CHORUS,
                "See every place where a chorus fruit can take you. The colors show how far or how likely it is.",
                "chorus fruit preview teleport tp range zone landing хорус предпросмотр телепорт радиус зона плод");
        shape.restrict(SPOTS);
    }

    @Override void switched() { closed(); }
    @Override void closed() {
        layer.close();
        look.forget();
        world=null;
        last=0;
    }

    private boolean holding(Minecraft game) {
        if (when.on(ALWAYS)) return true;
        var p=game.player;
        return when.on(MAIN) && p.getMainHandItem().is(Items.CHORUS_FRUIT)
                || when.on(OFF) && p.getOffhandItem().is(Items.CHORUS_FRUIT);
    }

    private record Place(ClientLevel level,int x,int y,int z,long revision) {}
    @Override void draw(LevelRenderState state,RenderTarget target) {
        var game=Minecraft.getInstance();
        var player=game.player;
        var level=game.level;
        if (player==null || level==null) return;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        boolean on=player.isAlive() && !player.isSpectator() && holding(game);
        if (!on && look.hidden()) return;
        time+=dt;
        var at=player.getPosition(game.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        // After a jump the tiles come out at the new place.
        if (world!=level || Math.abs(at.x-x)+Math.abs(at.y-y)+Math.abs(at.z-z)>4) look.again();
        x=at.x;
        y=at.y;
        z=at.z;
        boolean moved=world!=level || Math.max(Math.abs(x-bx),Math.max(Math.abs(y-by),Math.abs(z-bz)))>ChorusZone.SLACK;
        if (moved) {
            world=level;
            bx=Mth.floor(x+.5);
            by=Mth.floor(y+.5);
            bz=Mth.floor(z+.5);
        }
        if (on && (layer.due(now) || moved)) {
            int cx=bx,cy=by,cz=bz;
            layer.request(new Place(level,cx,cy,cz,ZoneOverlay.revision(cx,cz,11)),now,()->ChorusZone.build(level,cx,cy,cz));
        }
        var mesh=layer.current();
        boolean near=mesh!=null && Math.abs(mesh.x()-x)<=4 && Math.abs(mesh.y()-y)<=4 && Math.abs(mesh.z()-z)<=4;
        if (look.step(this,on,dt,!near) && mesh!=null) ChorusZone.draw(state,target,layer,mesh,this,look,x,y,z,time);
    }

    int rgb() { return tint.rgb(); }
    int strength() { return opacity.value; }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CHORUS; }
}