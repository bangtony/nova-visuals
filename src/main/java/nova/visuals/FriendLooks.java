package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The cosmetics of friends in the world, on a server or in a world of one of them. The service tells what they wear, see Lobby, and the
 * same code draws it as for the own player. Nobody is given away: what is invisible stays so, and walls hide everything.
 */
final class FriendLooks {
    /** So many of the nearest friends wear something, up to this distance in blocks, and so many of them throw light. */
    private static final int MOST=8,LAMPS=4;
    private static final double RANGE=80;
    private static final Friend[] NOBODY={};

    /** By the name of the player in the game. */
    private static Map<String,Outfit> worn=Map.of();
    /** Other players with the mod on the same server. Only their capes are shown, and only as long as the player wants to see them. */
    private static Map<String,Outfit> strangers=Map.of();
    private static Friend[] around=NOBODY;
    private static final ArrayList<Friend> found=new ArrayList<>();
    private static boolean lit;

    private FriendLooks() {}

    static void wear(Map<String,Outfit> looks) { worn=looks; }
    static void strangers(Map<String,Outfit> looks) { strangers=looks; }

    /** One friend near you. */
    private static final class Friend {
        final AbstractClientPlayer entity;
        final WingRenderer.Wearer wing=new WingRenderer.Wearer();
        final CapeRenderer.Wearer cape=new CapeRenderer.Wearer();
        final PlayerAuras aura=new PlayerAuras();
        final PlayerTrails trail=new PlayerTrails();
        final Matrix4f back=new Matrix4f();
        Outfit look;
        double distance;
        /** Only while the model is on the screen in this frame. */
        AvatarRenderState seen;
        boolean shown;
        // The jumps. Whoever is far away moves smoothly, but touches the ground at once.
        private Vec3 origin;
        private double peak=Double.NEGATIVE_INFINITY;
        private int landed;
        Friend(AbstractClientPlayer entity) { this.entity=entity; }

        void jumps() {
            var pulse=look.pulse();
            if (pulse==null || !shown || !entity.isAlive() || entity.isPassenger() || entity.isInWater() || entity.isInLava() || entity.isFallFlying()) {
                origin=null;
                peak=Double.NEGATIVE_INFINITY;
                landed=0;
                return;
            }
            if (!entity.onGround()) {
                landed=0;
                if (origin!=null && entity.getY()>origin.y+.05) {
                    if (!pulse.landing()) JumpPulseRenderer.trigger(entity.level(),origin,pulse,false);
                    origin=null;
                }
                peak=Math.max(peak,entity.getY());
                return;
            }
            origin=entity.position();
            if (peak==Double.NEGATIVE_INFINITY) return;
            // The body reaches the ground up to three ticks later.
            if (++landed<3) return;
            if (pulse.landing() && peak-entity.getY()>.08) JumpPulseRenderer.trigger(entity.level(),origin,pulse,false);
            peak=Double.NEGATIVE_INFINITY;
            landed=0;
        }
        void frame(LevelRenderState state,boolean hidden) {
            var model=seen;
            seen=null;
            shown=!hidden && !entity.isRemoved() && !entity.isSpectator() && !entity.isInvisible();
            if (!shown) {
                hide();
                return;
            }
            float part=state.worldPartialTicks;
            double x=model!=null?model.x:Mth.lerp(part,entity.xOld,entity.getX()),y=model!=null?model.y:Mth.lerp(part,entity.yOld,entity.getY()),
                    z=model!=null?model.z:Mth.lerp(part,entity.zOld,entity.getZ());
            if (look.wing()!=null && model!=null) wing.prepare(state,look.wing(),x,y,z);
            else wing.hide();
            if (look.cape()!=null && model!=null) cape.prepare(state,look.cape());
            else cape.hide();
            boolean alive=entity.deathTime==0;
            var view=state.cameraRenderState.cullFrustum;
            if (look.aura()!=null && alive && view.isVisible(new AABB(x-3,y-1,z-3,x+3,y+4,z+3))) {
                EffectQuads.prepare(6*2048);
                aura.prepare(state,look.aura(),x,y,z);
            } else aura.hide();
            if (look.trail()!=null && alive) {
                // The way behind the friend can still be on the screen.
                double far=3+look.trail().length()*.012;
                trail.prepare(state,look.trail(),entity.getId(),x,y,z,model!=null?model.bodyRot:entity.yBodyRot,
                        view.isVisible(new AABB(x-far,y-far,z-far,x+far,y+far,z+far)));
            } else trail.hide();
        }
        void hide() {
            wing.hide();
            cape.hide();
            aura.hide();
            trail.hide();
        }
        void close() {
            hide();
            cape.close();
            wing.dark();
            trail.close();
        }
    }

    /** Every tick of the game: who is near. */
    static void tick(Minecraft game) {
        if (worn.isEmpty() && strangers.isEmpty() || game.level==null || game.player==null) {
            if (around.length>0) close();
            return;
        }
        found.clear();
        for (var player:game.level.players()) {
            if (player==game.player) continue;
            var look=worn.get(player.getGameProfile().name());
            boolean friends=look!=null;
            if (!friends && Capes.everyone) look=strangers.get(player.getGameProfile().name());
            if (look==null) continue;
            double distance=player.distanceToSqr(game.player);
            if (distance>RANGE*RANGE) continue;
            // Friends come first when there are too many.
            if (!friends) distance+=RANGE*RANGE;
            Friend friend=null;
            for (var old:around) if (old.entity==player) friend=old;
            if (friend==null) friend=new Friend(player);
            friend.look=look;
            friend.distance=distance;
            found.add(friend);
        }
        if (found.size()>1) {
            found.sort(Comparator.comparingDouble(friend->friend.distance));
            while (found.size()>MOST) found.removeLast();
        }
        for (var old:around) if (!found.contains(old)) old.close();
        if (found.size()!=around.length || !Arrays.asList(around).equals(found)) around=found.toArray(NOBODY);
        for (var friend:around) friend.jumps();
    }
    static void close() {
        for (var friend:around) friend.close();
        around=NOBODY;
        found.clear();
        if (lit) ConstellationLight.close();
        lit=false;
    }

    /** The game takes its own cape off. */
    static boolean wearsCape(int id) {
        for (var friend:around) if (friend.shown && friend.look.cape()!=null && friend.entity.getId()==id) return true;
        return false;
    }
    /** Somebody is going to be drawn in this frame. */
    static void extracted(Entity entity,EntityRenderState state) {
        if (around.length==0 || !(state instanceof AvatarRenderState player)) return;
        for (var friend:around) if (friend.entity==entity) friend.seen=player;
    }
    static void frame(LevelRenderState state) {
        if (around.length==0) return;
        var camera=state.cameraRenderState;
        boolean blind=camera.entityRenderState.doesMobEffectBlockSky;
        var eyes=camera.isFirstPerson?Minecraft.getInstance().getCameraEntity():null;
        for (var friend:around) friend.frame(state,blind || friend.entity==eyes);
    }
    static void capture(LivingEntityRenderState state,EntityModel<?> model,PoseStack poses) {
        if (around.length==0 || !(state instanceof AvatarRenderState player) || !(model instanceof HumanoidModel<?> human)) return;
        for (var friend:around) if (friend.entity.getId()==player.id) {
            // An elytra takes the place of both.
            if (!friend.shown || player.isInvisible || friend.look.wing()==null && friend.look.cape()==null
                    || player.chestEquipment.has(DataComponents.GLIDER)) return;
            WingRenderer.back(player,human,poses,friend.back);
            friend.wing.pose(player,friend.back);
            friend.cape.pose(player,human,friend.back);
            return;
        }
    }

    static void solid(RenderPass pass) {
        for (var friend:around) {
            friend.wing.world(pass);
            friend.cape.world(pass);
            friend.trail.draw(pass,true);
        }
    }
    static void translucent(LevelRenderState state,RenderPass pass) {
        for (var friend:around) {
            friend.trail.draw(pass,false);
            friend.aura.draw(state,pass);
        }
    }
    static void afterOit(LevelRenderState state,RenderTarget target) {
        for (var friend:around) {
            friend.trail.drawAfterOit(target);
            friend.aura.drawAfterOit(state,target);
        }
    }
    /** The light of wings and auras on the blocks. All of it reads one copy of the scene. */
    static void lightBlocks(LevelRenderState state,RenderTarget target) {
        boolean copied=false;
        if (around.length>0 && target.getDepthTextureView()!=null) {
            int lamps=0;
            for (var friend:around) {
                boolean aura=friend.aura.lights(),wing=friend.wing.glows();
                if (!aura && !wing) continue;
                if (++lamps>LAMPS) break;
                if (wing) friend.wing.prepareHalo();
                if (!copied) ConstellationLight.capture(target);
                copied=true;
                if (aura) friend.aura.light(state,target);
                if (wing) {
                    friend.wing.light(state,target);
                    friend.wing.halo(target);
                }
            }
        }
        if (lit && !copied) ConstellationLight.close();
        lit=copied;
    }
    static void frameEnd() {
        for (var friend:around) friend.trail.finish();
    }
}
