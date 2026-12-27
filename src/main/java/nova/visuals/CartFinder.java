package nova.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import org.joml.Matrix3x2f;

/** Shows the way to minecarts and monuments nearby: a tag over what is on the screen, an arrow to everything else. */
final class CartFinder extends Panel {
    private static final int CARTS=0,CHESTS=1,MONUMENTS=2,MOST=8;
    private final Options what=add(new Options("what",names("Minecarts","With chests","Monuments"),icons(MenuIcon.CART,MenuIcon.INVENTORY,MenuIcon.GEM),true,true,true));
    private final Slider range=add(new Slider("range","Distance"," m",16,256,128,8));
    private final Slider size=add(new Slider("size","Size","%",60,180,100,5));
    private final Tint tint=add(new Tint("color"));

    /** One of them on the screen. It goes softly when it is gone or not needed any more. */
    private static final class Mark {
        final Entity entity;
        final MenuIcon icon;
        final HudTag tag=new HudTag();
        final ArrowMotion motion=new ArrowMotion();
        double far;
        int metres=-1;
        String text="";
        boolean wanted;
        Mark(Entity entity,MenuIcon icon) {
            this.entity=entity;
            this.icon=icon;
        }
        void metres(double far) {
            this.far=far;
            int now=(int)Math.round(far);
            if (now==metres) return;
            metres=now;
            text=now+(Lang.cyrillic()?" м":" m");
        }
    }
    private final ArrayList<Mark> marks=new ArrayList<>();
    private final HudSpace.Spot spot=new HudSpace.Spot();
    private final Quads pen=new Quads();
    private Mark sample;
    private int ticks;
    private long last;

    CartFinder() {
        super("cart_finder","Cart Finder",MenuIcon.CART,
                "Show the way to minecarts and monuments near you.",
                "minecart chest monument arrow вагонетка монумент стрілка стрелка сундук скриня поиск пошук");
    }
    @Override void switched() { closed(); }
    @Override void changed() { ticks=0; }
    @Override void closed() {
        marks.clear();
        last=0;
        ticks=0;
    }

    /** What it is, or null when it is not looked for. */
    private MenuIcon kind(Entity entity) {
        if (entity instanceof AbstractMinecart) {
            boolean chest=entity instanceof AbstractMinecartContainer;
            return what.on(chest?CHESTS:CARTS)?chest?MenuIcon.INVENTORY:MenuIcon.CART:null;
        }
        if (!what.on(MONUMENTS)) return null;
        String name=entity instanceof Display.TextDisplay text && text.textRenderState()!=null?text.textRenderState().text().getString()
                :entity.hasCustomName()?entity.getCustomName().getString():null;
        if (name==null) return null;
        name=name.toLowerCase(Locale.ROOT);
        return name.contains("\u043c\u043e\u043d\u0443\u043c\u0435\u043d\u0442") || name.contains("monument")?MenuIcon.GEM:null;
    }
    @Override void tick(Minecraft game) {
        if (game.level==null || game.player==null || ticks++%5!=0) return;
        for (var mark:marks) mark.wanted=false;
        double most=(double)range.value*range.value;
        for (var entity:game.level.entitiesForRendering()) {
            var icon=kind(entity);
            if (icon==null || entity.isRemoved() || entity==game.player.getVehicle()) continue;
            double far=entity.distanceToSqr(game.player);
            if (far>most || ServerPolicy.limited(TrackerDialog.Widget.CART_FINDER) && (entity.isInvisibleTo(game.player) || !game.player.hasLineOfSight(entity))) continue;
            Mark mark=null;
            for (var old:marks) if (old.entity==entity) mark=old;
            if (mark==null) marks.add(mark=new Mark(entity,icon));
            mark.wanted=true;
            mark.far=Math.sqrt(far);
        }
        if (marks.size()<=MOST) return;
        marks.sort(Comparator.comparingDouble(mark->mark.far));
        for (int i=MOST;i<marks.size();i++) marks.get(i).wanted=false;
    }

    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var game=Minecraft.getInstance();
        if (marks.isEmpty() || game.player==null || game.level==null || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || game.gui.screen() instanceof NovaScreen || game.gui.screen() instanceof EnemyEditor) return;
        int w=g.guiWidth(),h=g.guiHeight();
        if (!HudSpace.begin(w,h)) return;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        float partial=delta.getGameTimeDeltaPartialTick(false),unit=EnemyHud.unit(w,h)*size.value/100f;
        var camera=game.gameRenderer.mainCamera();
        for (int i=marks.size()-1;i>=0;i--) {
            var mark=marks.get(i);
            if (ServerPolicy.limited(TrackerDialog.Widget.CART_FINDER) && (mark.entity.isInvisibleTo(game.player) || !game.player.hasLineOfSight(mark.entity))) {
                marks.remove(i);
                continue;
            }
            var at=mark.entity.getPosition(partial);
            boolean live=mark.wanted && !mark.entity.isRemoved() && mark.entity.level()==game.level;
            boolean seen=HudSpace.at(at.x,at.y+mark.entity.getBbHeight()+.35,at.z,.94f,spot);
            mark.metres(spot.far);
            double turn=ArrowMotion.bearing(at.x-camera.position().x,at.z-camera.position().z,camera.yRot());
            float tag=1.15f*unit*(float)Math.clamp(16/Math.max(spot.far,1),.8,1);
            if (!draw(g,mark,live,seen,spot.x,spot.y-HudTag.H*tag,tag,w*.5f,h*.5f,Math.min(w,h)*.31f,Math.min(w,h)*.026f*size.value/100f,turn,dt,1,now) && !live) marks.remove(i);
        }
    }
    /** The tag where the thing is, or the arrow on the circle. False when nothing of both can be seen. */
    private boolean draw(GuiGraphicsExtractor g,Mark mark,boolean live,boolean seen,float x,float y,float s,float cx,float cy,float radius,float arrow,
                         double turn,double dt,double opacity,long now) {
        var style=HudSettings.style();
        int color=HudTag.accent(style,tint.rgb());
        boolean tagged=mark.tag.follow(live && seen);
        if (tagged && seen) mark.tag.draw(g,mark.icon,mark.text,null,color,HudPaint.ink(style.light()),x,y,s,opacity,0);
        double fade=mark.motion.fade(live && !seen,dt)*opacity,angle=mark.motion.follow(turn,dt,100);
        if (fade<=0) return tagged;
        float px=cx+(float)Math.sin(angle)*radius,py=cy-(float)Math.cos(angle)*radius;
        PlayerArrows.draw(new Matrix3x2f(g.pose()).translate(px,py).rotate((float)angle),ArrowPanel.shape.ordinal(),arrow*(float)(.8+.2*fade),tint.rgb(),
                (int)Math.round(255*fade),0,0,0,false,now);
        if (!HudText.ready()) return true;
        // The distance stands on the inner side of the arrow.
        float zoom=arrow/14f,in=radius-arrow*1.75f,tx=cx+(float)Math.sin(angle)*in,ty=cy-(float)Math.cos(angle)*in;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(tx,ty).scale(zoom,zoom);
        float wide=HudText.width(mark.text,11);
        pen.clear();
        // A dark copy below keeps it readable before the sky.
        HudText.put(pen,mark.text,-wide*.5f+.8f,.9f,11,Quads.fade(0,.45));
        HudText.put(pen,mark.text,-wide*.5f,0,11,Quads.fade(0xffffff,.96));
        HudText.draw(g,pen.shape(),-30,-10,60,20,fade);
        pose.popMatrix();
        return true;
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CART; }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (sample==null) sample=new Mark(null,MenuIcon.CART);
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        boolean seen=MiniWorld.place(MiniWorld.CART_X,MiniWorld.CART_Y+1.05,MiniWorld.CART_Z,.94f,spot);
        sample.metres(spot.far);
        float s=1.05f*size.value/100f,cy=Menu.STAGE_Y+STAGE_H*.5f;
        draw(g,sample,what.on(CARTS),seen,spot.x,Math.max(Menu.STAGE_Y+6,spot.y-HudTag.H*s),s,TrackerDialog.W*.5f,cy,66,17*size.value/100f,
                MiniWorld.turn(MiniWorld.CART_X,MiniWorld.CART_Z),dt,opacity,now);
    }
    @Override void previewClosed() { sample=null; }
}
