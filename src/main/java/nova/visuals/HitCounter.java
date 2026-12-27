package nova.visuals;

import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

/** The hits in a row and the distance of the last one, under the crosshair. A hit from somebody else ends the row. */
final class HitCounter extends Panel {
    private static final int COMBO=0,REACH=1;
    private static final long ANSWER=700_000_000L;
    private final Options show=add(new Options("show",names("Combo","Distance"),icons(MenuIcon.COMBO,MenuIcon.RADIUS),true,true));
    private final Slider rest=add(Helper.time("rest","Reset after",1,15,3,1));
    private final Slider size=add(new Slider("size","Size","%",60,180,100,5));
    private final HudTag tag=new HudTag(),sample=new HudTag();

    private int combo,target;
    private double far;
    private long asked,hit;
    private String row="",reach="";

    HitCounter() {
        super("hit_counter","Hit Counter",MenuIcon.COMBO,
                "Count your hits in a row and show the distance of the last one.",
                "combo hits reach distance pvp комбо удари удары дистанція дистанция счетчик лічильник");
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        combo=0;
        asked=hit=0;
        tag.rest();
        sample.rest();
    }

    @Override void attacked(LocalPlayer player,Entity other) {
        if (!(other instanceof LivingEntity)) return;
        target=other.getId();
        asked=System.nanoTime();
        var eye=player.getEyePosition();
        far=Minecraft.getInstance().hitResult instanceof EntityHitResult result && result.getEntity()==other
                ?result.getLocation().distanceTo(eye):Math.sqrt(other.getBoundingBox().distanceToSqr(eye));
    }
    /** The server tells which hits have counted. */
    @Override void damaged(ClientboundDamageEventPacket packet) {
        var player=Minecraft.getInstance().player;
        if (player==null) return;
        long now=System.nanoTime();
        if (packet.entityId()==player.getId()) {
            if (packet.sourceCauseId()>=0 && packet.sourceCauseId()!=player.getId()) combo=0;
        } else if (asked!=0 && packet.entityId()==target && now-asked<ANSWER) {
            asked=0;
            combo=now-hit<rest.value*1_000_000_000L?combo+1:1;
            hit=now;
            row="\u00d7"+combo;
            reach=Lang.unit(String.format(Locale.ROOT,"%.2f m",far));
        }
    }

    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var game=Minecraft.getInstance();
        if (game.player==null || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden || game.gui.screen() instanceof NovaScreen) return;
        long now=System.nanoTime();
        if (!tag.follow(combo>0 && now-hit<rest.value*1_000_000_000L && (show.on(COMBO) || show.on(REACH)))) return;
        int w=g.guiWidth(),h=g.guiHeight();
        float unit=EnemyHud.unit(w,h),s=1.35f*size.value/100f;
        draw(g,tag,row,reach,w*.5f,HudTag.place(h,unit,s),unit*s,1,(now-hit)*1e-9);
    }
    private void draw(GuiGraphicsExtractor g,HudTag tag,String row,String reach,float x,float y,float s,double opacity,double since) {
        var style=HudSettings.style();
        boolean both=show.on(COMBO) && show.on(REACH);
        tag.draw(g,show.on(COMBO)?MenuIcon.COMBO:MenuIcon.RADIUS,show.on(COMBO)?row:reach,both?reach:null,HudTag.accent(style),
                HudPaint.ink(style.light()),x,y,s,opacity,(float)IconMotion.arch(since/.34));
    }

    // ---- The window ----
    private static final double BEAT=.62,QUIET=2.2;
    private static final int ROW=6;
    private static final double[] SAMPLES={2.94,2.71,2.98,2.83,2.66,2.90};
    /** The seconds since the last hit of the scene, see MiniWorld. */
    static double struck() {
        double t=System.nanoTime()*1e-9%(ROW*BEAT+QUIET);
        return t<ROW*BEAT?t%BEAT:t-(ROW-1)*BEAT;
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.HIT; }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        int x=TrackerDialog.W/2,y=Menu.STAGE_Y+STAGE_H/2;
        MaceHelper.cross(g,x,y,opacity);
        double t=System.nanoTime()*1e-9%(ROW*BEAT+QUIET);
        int count=Math.min(ROW-1,(int)(t/BEAT));
        boolean visible=t<(ROW-1)*BEAT+Math.min(rest.value,1.5) && (show.on(COMBO) || show.on(REACH));
        if (!sample.follow(visible)) return;
        float s=1.2f*size.value/100f;
        draw(g,sample,"\u00d7"+(count+1),Lang.unit(String.format(Locale.ROOT,"%.2f m",SAMPLES[count])),x,Math.min(y+18,Menu.STAGE_Y+STAGE_H-8-HudTag.H*s),s,opacity,struck());
    }
    @Override void previewClosed() { sample.rest(); }
}
