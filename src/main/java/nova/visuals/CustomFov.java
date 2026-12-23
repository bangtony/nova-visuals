package nova.visuals;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FogType;

/** An own angle for the camera, another one for the hands, and what may still change it. */
final class CustomFov extends Panel {
    static final int SPEED=0,BOW=1,WATER=2;
    final Slider angle=add(new Slider("angle","Field of view","°",30,150,90,1));
    final Slider hands=add(new Slider("hands","Hands","°",30,130,70,1));
    final Options effects=add(new Options("effects",names("Speed effect","Bow effect","Water effect"),icons(MenuIcon.SPEED,MenuIcon.BOW,MenuIcon.BUCKET),true,true,true));

    CustomFov() {
        super("custom_fov","Custom FOV",MenuIcon.ANGLE,
                "Choose how much you see, how big your hands are, and what may change it.",
                "field of view angle camera hands viewmodel sprint поле зору огляд поле зрения угол обзора фов");
    }

    // ---- The camera ----
    float camera(Camera camera,float value) {
        if (camera.isPanoramicMode()) return value;
        var options=Minecraft.getInstance().options;
        value*=angle.value/(float)Math.max(1,options.fov().get());
        if (!effects.on(WATER)) {
            var fluid=camera.getFluidInCamera();
            if (fluid==FogType.WATER || fluid==FogType.LAVA) value/=1-options.fovEffectScale().get().floatValue()*(1-.85714287f);
        }
        return Math.clamp(value,1,170);
    }
    float hand(float value) { return Math.clamp(value*hands.value/Camera.BASE_HUD_FOV,1,170); }
    /** The part that running, potions, flying and the bow have in the angle. The spyglass always works. */
    float modifier(AbstractClientPlayer player,boolean first,float scale) {
        float value=player.getFieldOfViewModifier(first,scale);
        boolean speed=effects.on(SPEED),bow=effects.on(BOW);
        if (speed && bow || scale<.001f || first && player.isScoping()) return value;
        float drawn=1;
        if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
            float t=Math.min(player.getTicksUsingItem()/20f,1);
            drawn-=t*t*.15f;
        }
        float all=1+(value-1)/scale,rest=speed?all/drawn:bow?drawn:1;
        return 1+(rest-1)*scale;
    }

    // ---- The preview ----
    /** The angle after some seconds in the window. Now and then the player runs. */
    static float shown(double time) {
        var fov=Panels.CUSTOM_FOV;
        double t=time%6;
        float run=fov.effects.on(SPEED)?(float)(MiniWorld.smooth((t-2.6)/.35)*(1-MiniWorld.smooth((t-4.6)/.35))):0;
        return Math.min(170,fov.angle.value*(1+.15f*run));
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.ANGLE; }
}
