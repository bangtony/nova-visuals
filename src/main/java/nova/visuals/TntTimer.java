package nova.visuals;

import java.util.ArrayList;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;

/** A card of glass over lit TNT with the time until it explodes. */
final class TntTimer extends Panel {
    private static final int MERGE=0,FAR=1,MOST=12;
    /** Blocks that lie this close to each other share one card. */
    private static final double NEAR=1.6;
    private final Options show=add(new Options("show",names("Merge close ones","Distance"),icons(MenuIcon.TNT,MenuIcon.RADIUS),true,false));
    private final Slider range=add(new Slider("range","Range"," m",8,96,48,4));
    private final Slider size=add(new Slider("size","Size","%",60,180,100,5));

    private static final class Fuse {
        final Entity entity;
        final HudTag tag=new HudTag();
        int fuse,count;
        /** What the card says right now. The words are only made anew when a number changes. */
        int tenths=-1,extra=-1;
        String time="",more;
        boolean live,shown;
        Fuse(Entity entity) { this.entity=entity; }
        void words(int tenths,int extra,boolean many) {
            if (tenths!=this.tenths) {
                this.tenths=tenths;
                time=tenths/10+"."+tenths%10+(Lang.cyrillic()?" с":" s");
            }
            int key=many?-extra-2:extra;
            if (key!=this.extra || extra<0) {
                this.extra=key;
                more=extra<0?null:many?"\u00d7"+extra:extra+(Lang.cyrillic()?" м":" m");
            }
        }
    }
    private final ArrayList<Fuse> fuses=new ArrayList<>();
    private final HudSpace.Spot spot=new HudSpace.Spot();
    private Fuse sample;

    TntTimer() {
        super("tnt_timer","TNT Timer",MenuIcon.TNT,
                "Show over lit TNT how much time is left until it explodes.",
                "tnt fuse explosion timer динаміт динамит тнт таймер вибух взрыв");
    }
    @Override void switched() { closed(); }
    @Override void closed() { fuses.clear(); }

    private static int fuse(Entity entity) {
        return entity instanceof PrimedTnt tnt?tnt.getFuse():entity instanceof MinecartTNT cart && cart.isPrimed()?cart.getFuse():-1;
    }
    @Override void tick(Minecraft game) {
        if (game.level==null || game.player==null) return;
        for (var one:fuses) one.live=false;
        double most=(double)range.value*range.value;
        for (var entity:game.level.entitiesForRendering()) {
            int left=fuse(entity);
            if (left<0 || entity.isRemoved() || entity.distanceToSqr(game.player)>most) continue;
            if (ServerPolicy.limited(TrackerDialog.Widget.TNT_TIMER) && (entity.isInvisibleTo(game.player) || !game.player.hasLineOfSight(entity))) continue;
            Fuse fuse=null;
            for (var old:fuses) if (old.entity==entity) fuse=old;
            if (fuse==null) {
                // A chain of hundreds needs no card of its own for each one.
                if (fuses.size()>=256) continue;
                fuses.add(fuse=new Fuse(entity));
            }
            fuse.live=true;
            fuse.fuse=left;
        }
        for (var one:fuses) {
            one.shown=one.live;
            one.count=1;
        }
        if (!show.on(MERGE)) return;
        // The one that explodes first speaks for its neighbours.
        for (int i=0;i<fuses.size();i++) {
            var a=fuses.get(i);
            if (!a.shown) continue;
            for (int k=0;k<fuses.size();k++) {
                var b=fuses.get(k);
                if (k==i || !b.shown || b.fuse<a.fuse || b.fuse==a.fuse && k<i || a.entity.distanceToSqr(b.entity)>NEAR*NEAR) continue;
                b.shown=false;
                a.count+=b.count;
            }
        }
    }

    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        if (fuses.isEmpty()) return;
        var game=Minecraft.getInstance();
        if (game.player==null || game.level==null || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || game.gui.screen() instanceof NovaScreen || game.gui.screen() instanceof EnemyEditor) return;
        int w=g.guiWidth(),h=g.guiHeight();
        if (!HudSpace.begin(w,h)) return;
        float partial=delta.getGameTimeDeltaPartialTick(false),unit=EnemyHud.unit(w,h)*size.value/100f;
        int drawn=0;
        for (int i=fuses.size()-1;i>=0;i--) {
            var one=fuses.get(i);
            boolean gone=!one.live || one.entity.isRemoved(),wanted=one.shown && !gone && drawn<MOST;
            if (ServerPolicy.limited(TrackerDialog.Widget.TNT_TIMER) && (gone || !game.player.hasLineOfSight(one.entity))) { fuses.remove(i); continue; }
            boolean visible=one.tag.follow(wanted);
            if (wanted) drawn++;
            if (!visible) {
                if (gone) fuses.remove(i);
                continue;
            }
            var at=one.entity.getPosition(partial);
            if (!HudSpace.at(at.x,at.y+one.entity.getBbHeight()+.30,at.z,1.15f,spot)) continue;
            float s=unit*(float)Math.clamp(11/Math.max(spot.far,1),.8,1.4);
            // Between two ticks the time goes on.
            double left=one.live?Math.max(0,one.fuse-partial)/20.:0;
            draw(g,one,left,one.count>1?one.count:show.on(FAR)?(int)Math.round(spot.far):-1,one.count>1,spot.x,spot.y-HudTag.H*s,s,1);
        }
    }
    private static void draw(GuiGraphicsExtractor g,Fuse one,double left,int extra,boolean many,float x,float y,float s,double opacity) {
        var style=HudSettings.style();
        one.words((int)Math.ceil(left*10-1e-3),extra,many);
        // The last second and a half turn red, and every half second there is a beat.
        float hot=(float)Math.clamp((1.6-left)/.7,0.,1.),beat=hot*(float)IconMotion.arch(1-left%.5/.5);
        int warning=HudPaint.warning(style.light());
        one.tag.draw(g,MenuIcon.TNT,one.time,one.more,Wings.mix(HudTag.accent(style),warning,hot),Wings.mix(HudPaint.ink(style.light()),warning,hot),x,y,s,opacity,beat);
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.TNT; }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (sample==null) sample=new Fuse(null);
        double time=System.nanoTime()*1e-9%5.2,left=4-time;
        if (!sample.tag.follow(left>0) || !MiniWorld.place(MiniWorld.TNT_X,MiniWorld.TNT_Y+1.3,MiniWorld.TNT_Z,1.2f,spot)) return;
        float s=1.3f*size.value/100f;
        draw(g,sample,Math.max(0,left),show.on(FAR)?(int)Math.round(spot.far):-1,false,spot.x,Math.max(Menu.STAGE_Y+6,spot.y-HudTag.H*s),s,opacity);
    }
    @Override void previewClosed() { sample=null; }
}
