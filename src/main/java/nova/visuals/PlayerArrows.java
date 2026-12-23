package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

public final class PlayerArrows {
    private static final class Marker {
        final ArrowMotion motion=new ArrowMotion();
        double bearing,angle,offset,elevation,range,alpha;
        long seen;
        int lane;
    }
    private static final LinkedHashMap<UUID,Marker> markers=new LinkedHashMap<>();
    private static ClientLevel level;
    private static long last;
    private PlayerArrows() {}

    public static void reset() {
        level=null;
        markers.clear();
        last=0;
    }

    public static void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if (!HudSettings.playerArrows() || mc.level==null || mc.player==null || !mc.player.isAlive()
                || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity()!=mc.player
                || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.gui.screen() instanceof NovaScreen || mc.gui.screen() instanceof EnemyEditor) {
            if (level!=null) reset();
            return;
        }
        long now=System.nanoTime();
        if (level!=mc.level || now-last>500_000_000L) {
            reset();
            level=mc.level;
        }
        double dt=last==0?0:Math.min(.1,(now-last)*1e-9);
        last=now;
        var camera=mc.gameRenderer.mainCamera();
        var origin=camera.position();
        float partial=delta.getGameTimeDeltaPartialTick(false);
        boolean volume=ArrowPanel.volume;
        var self=mc.player.getPosition(partial);
        double playerY=self.y;
        int near=ArrowPanel.Param.NEAR.value,far=ArrowPanel.Param.FAR.value;
        boolean limited=near>0 || far<ArrowPanel.Param.FAR.max;
        for (var player:level.players()) {
            if (player==mc.player || player.isRemoved() || !player.isAlive()
                    || player.isSpectator() || player.isInvisibleTo(mc.player)) continue;
            var point=player.getPosition(partial);
            double dx=point.x-origin.x,dz=point.z-origin.z;
            if (dx*dx+dz*dz<.0025 && (!volume || Math.abs(point.y-playerY)<.05)) continue;
            double alpha=limited?ArrowMotion.distanceAlpha(self.distanceTo(point),near,far):1;
            if (alpha<=0) {
                markers.remove(player.getUUID());
                continue;
            }
            var marker=markers.computeIfAbsent(player.getUUID(),id->new Marker());
            marker.alpha=alpha;
            if (dx*dx+dz*dz>=.0025) marker.bearing=ArrowMotion.bearing(dx,dz,0);
            else if (marker.seen==0) marker.bearing=Math.toRadians(camera.yRot())+(point.y>playerY?0:Math.PI);
            double dy=point.y-playerY, distance=Math.sqrt(dx*dx+dz*dz+dy*dy);
            double blend=marker.seen==0?1:1-Math.exp(-14*dt);
            marker.elevation+=(dy/Math.max(.05,distance)-marker.elevation)*blend;
            marker.range+=(distance-marker.range)*blend;
            marker.seen=now;
        }

        float w=g.guiWidth(),h=g.guiHeight(),unit=Math.min(w,h);
        float radius=unit*.25f*ArrowPanel.Param.RADIUS.value/100;
        float spacing=unit*.026f*ArrowPanel.Param.SIZE.value/100;
        float size=volume?spacing*(.034f/.026f):spacing;
        int color=ArrowPanel.color(HudSettings.style().accent());
        var iterator=markers.values().iterator();
        while (iterator.hasNext()) {
            Marker marker=iterator.next();
            double fade=marker.motion.fade(marker.seen==now,dt)*marker.alpha;
            if (fade==0 && marker.seen!=now) { iterator.remove(); continue; }
            double targetAngle=Math.IEEEremainder(marker.bearing-Math.toRadians(camera.yRot()),Math.TAU);
            marker.angle=marker.motion.follow(targetAngle,dt,ArrowPanel.Param.FOLLOW.value);
            // Separate players on the same bearing without changing their direction.
            int occupied=0;
            for (Marker other:markers.values()) {
                if (other==marker) break;
                if (Math.abs(Math.IEEEremainder(marker.angle-other.angle,Math.TAU))*radius<spacing*1.1)
                    occupied|=1<<other.lane;
            }
            marker.lane=Math.min(2,Integer.numberOfTrailingZeros(~occupied));
            double target=marker.lane==0?0:marker.lane==1?spacing*1.18:-spacing*1.18;
            marker.offset+=(target-marker.offset)*(1-Math.exp(-18*dt));
            // Both modes use the same centre, bearing, radius and lane. Only
            // the local model rotates in depth, never its position on the HUD.
            double r=radius+marker.offset;
            var pose=new Matrix3x2f(g.pose()).translate(w/2+(float)(Math.sin(marker.angle)*r),
                    h/2-(float)(Math.cos(marker.angle)*r));
            float span=size*(float)(.8+.2*fade);
            int alpha=(int)Math.round(255*fade);
            if (volume) {
                var tilt=ArrowMotion.tilt(marker.angle,marker.range,marker.elevation);
                draw(pose,ArrowPanel.shape.ordinal(),span,color,alpha,
                        tilt.heading(),tilt.bank(),tilt.pitch(),false,now);
            } else {
                draw(pose.rotate((float)marker.angle),ArrowPanel.shape.ordinal(),span,color,alpha,0,0,0,false,now);
            }
        }
    }

    static void previews(GuiGraphicsExtractor g,int alpha,int accent) {
        long now=System.nanoTime();
        double time=now*1e-9;
        var tilt=ArrowMotion.tilt(.38*Math.sin(time*1.07),8+6.5*Math.sin(time*1.32),.32*Math.sin(time*.95));
        for (int i=0;i<ArrowPanel.SHAPES.length;i++) {
            var pose=new Matrix3x2f(g.pose()).translate(ArrowPanel.center(i),ArrowPanel.TOP+70);
            draw(pose,i,ArrowPanel.volume?64:57,ArrowPanel.color(accent),alpha,
                    tilt.heading(),tilt.bank(),tilt.pitch(),true,now);
        }
    }

    static void draw(Matrix3x2f pose,int style,float size,int color,int alpha,
                             double angle,double roll,double pitch,boolean preview,long now) {
        if (alpha<=0) return;
        int radius=ArrowPanel.Param.GLOW_RADIUS.value, exposure=ArrowPanel.Param.EXPOSURE.value;
        // Grow the quad with the bloom, keeping the model and its pixel scale
        // fixed. In the menu leave room for the title and neighbouring cards.
        int extent=(int)Math.ceil(16*(1.4+(exposure==0?0:radius*.0095)));
        if (preview) extent=Math.min(extent,32);
        pose.scale(size*extent/32f);
        // UV signs identify corners. Groups of 8 carry inclination and time.
        long phase=Math.floorMod(now/1_500_000L,2048);
        float u=(float)(4+8*Math.round(pitch*512+512)+angle);
        float v=(float)(phase*8+(ArrowPanel.volume?1.3+roll:7));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
                new ArrowQuad(pose,u,v,alpha<<24|color,radius|(style<<8),exposure|(extent<<9),
                        ArrowQuad.UNIT.transformMaxBounds(pose)));
    }

    // The two signed shorts in UV2 preserve exact slider values independently
    // of the floating-point pose. Their high bits hold style and quad extent.
    private record ArrowQuad(Matrix3x2f pose,float u,float v,int color,int styleRadius,
                             int extentExposure,ScreenRectangle bounds) implements GuiElementRenderState {
        static final ScreenRectangle UNIT=new ScreenRectangle(-1,-1,2,2);
        @Override public RenderPipeline pipeline() { return TrackerPipelines.arrows; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            vertex(out,-1,-1);
            vertex(out,-1,1);
            vertex(out,1,1);
            vertex(out,1,-1);
        }
        private void vertex(VertexConsumer out,int x,int y) {
            out.addVertexWith2DPose(pose,x,y).setColor(color).setUv(u*x,v*y).setUv2(styleRadius,extentExposure);
        }
    }
}
