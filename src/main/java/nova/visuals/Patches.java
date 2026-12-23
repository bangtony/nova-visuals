package nova.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Camera;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * New places where the mod connects to the game. The mixins stay in the game until it closes, and a change to them needs
 * a restart. These methods come and go with an update of the running game, so everything new belongs here.
 */
final class Patches {
    private static final MethodHandle SET_ROTATION;
    static {
        try {
            SET_ROTATION=MethodHandles.privateLookupIn(Camera.class,MethodHandles.lookup())
                    .findVirtual(Camera.class,"setRotation",MethodType.methodType(void.class,float.class,float.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind Camera.setRotation",e);
        }
    }

    private Patches() {}

    /** Rain and thunder that one does not see. */
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="play")
    static Object sound(SoundEngine engine,SoundInstance sound) {
        return TimeWeather.overrideWeather() && TimeWeather.hides(sound)?SoundEngine.PlayResult.NOT_STARTED:null;
    }

    /** Fullbright: override lightmap state directly before upload. */
    @Patch(in="net.minecraft.client.renderer.Lightmap",method="render")
    static void lightmap(Lightmap lightmap,LightmapRenderState state) {
        Fullbright.apply(state);
    }

    /** Smooth zoom: scale calculated camera FOV. */
    @Patch(in="net.minecraft.client.Camera",method="calculateFov",at=Patch.At.RETURN)
    static float fov(Camera camera,float value) {
        return Zoom.fov(value);
    }

    /** Smooth zoom: intercept mouse wheel while zooming. */
    @Patch(in="net.minecraft.client.MouseHandler",method="onScroll")
    static boolean scroll(MouseHandler handler,long window,double horizontal,double vertical) {
        return Zoom.scroll(vertical);
    }

    /** Freelook & Zoom: divert camera rotation or scale look sensitivity cleanly. */
    @Patch(in="net.minecraft.world.entity.Entity",method="turn")
    static boolean turn(Entity entity,double dyaw,double dpitch) {
        if (Freelook.turn(entity,dyaw,dpitch)) return true;
        float scale=Zoom.sensitivityScale();
        if (scale<1f && entity==net.minecraft.client.Minecraft.getInstance().player) {
            float yRot=entity.getYRot()+(float)(dyaw*0.15*scale);
            float xRot=Math.clamp(entity.getXRot()+(float)(dpitch*0.15*scale),-90f,90f);
            entity.setYRot(yRot);
            entity.setXRot(xRot);
            entity.yRotO=yRot;
            entity.xRotO=xRot;
            return true;
        }
        return false;
    }

    /** NameTag: hide the vanilla player nametag when our frosted-glass NameTag replaces it. */
    @Patch(in="net.minecraft.client.renderer.entity.player.AvatarRenderer",
           method="submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    static boolean hidePlayerNameTag(AvatarRenderer<?> renderer,AvatarRenderState state,PoseStack poses,
                                     SubmitNodeCollector collector,CameraRenderState camera) {
        return NameTagHud.hidesVanilla(state);
    }

    /** Freelook: override camera angles applied inside alignWithEntity. */
    @Patch(in="net.minecraft.client.Camera",method="alignWithEntity",at=Patch.At.REPLACE,call="net.minecraft.client.Camera.setRotation")
    static void cameraRotation(Camera self,Camera target,float yaw,float pitch) {
        if (Freelook.active()) {
            yaw=Freelook.yaw(yaw);
            pitch=Freelook.pitch(pitch);
        }
        try {
            SET_ROTATION.invokeExact(target,yaw,pitch);
        } catch (Throwable e) {
            throw new IllegalStateException("Camera.setRotation failed",e);
        }
    }

    /** EnchantHelper: numeric levels and highlight colors in enchantment tooltips. */
    @Patch(in="net.minecraft.world.item.enchantment.Enchantment",method="getFullname",at=Patch.At.RETURN)
    static Component enchantmentName(Component result) {
        return EnchantHelper.format(result);
    }
}
